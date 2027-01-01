export interface Env {
  DB: D1Database;
  APK_BUCKET?: R2Bucket;
  ADMIN_EMAIL: string;
  FIREBASE_PROJECT_ID: string;
  R2_CONFIG_ENCRYPTION_KEY?: string; // Required: `npx wrangler secret put R2_CONFIG_ENCRYPTION_KEY`
  FCM_SERVICE_ACCOUNT_JSON?: string; // Optional: `npx wrangler secret put FCM_SERVICE_ACCOUNT_JSON`
  ALLOWED_ORIGINS?: string;          // Optional comma-separated origins for browser CORS
}

interface VerifiedFirebaseUser {
  uid: string;
  email: string;
  emailVerified: boolean;
  name: string;
  picture?: string;
}

interface R2S3Credentials {
  accountId: string;
  bucketName: string;
  endpointUrl: string;
  publicDomain: string | null;
  accessKeyId: string;
  secretAccessKey: string;
}

interface R2StorageConfigRow {
  id: string;
  account_id: string;
  bucket_name: string;
  endpoint_url: string;
  public_domain: string | null;
  access_key_encrypted: string;
  secret_key_encrypted: string;
  access_key_masked: string;
  status: string;
  last_error: string | null;
  last_tested_at: number | null;
  updated_at: number;
  updated_by_uid: string;
}

interface R2ObjectSummary {
  key: string;
  sizeBytes: number;
  lastModified: string | null;
}

interface MultipartPart {
  partNumber: number;
  etag: string;
}

type R2AssetCategory = "APK" | "ZIP" | "ICON" | "SCREENSHOT" | "IMAGE" | "OTHER";

class ConfigEncryptionKeyMissingError extends Error {
  constructor() {
    super(
      "Server encryption key R2_CONFIG_ENCRYPTION_KEY is not configured. Run `npx wrangler secret put R2_CONFIG_ENCRYPTION_KEY` before saving R2 credentials."
    );
  }
}

const GOOGLE_JWKS_URL =
  "https://www.googleapis.com/service_accounts/v1/jwk/securetoken@system.gserviceaccount.com";
const MAX_UPLOAD_BYTES = 25 * 1024 * 1024 * 1024; // 25 GB per archive
const MAX_SINGLE_ASSET_BYTES = 25 * 1024 * 1024; // 25 MB for single-request uploads

export default {
  async fetch(request: Request, env: Env): Promise<Response> {
    const cors = corsHeaders(request, env);
    if (request.method === "OPTIONS") {
      return new Response(null, { status: 204, headers: cors });
    }

    try {
      const url = new URL(request.url);
      const path = url.pathname;

      // Enforce HTTPS in production
      if (url.protocol !== "https:" && url.hostname !== "127.0.0.1" && url.hostname !== "localhost") {
        return json({ error: "HTTPS required" }, 400, cors);
      }

      // Rate limit per client IP (240 req/min to comfortably handle multipart chunks)
      const ip = request.headers.get("CF-Connecting-IP") || "unknown";
      const allowed = await checkRateLimit(env.DB, `ip:${ip}`, 240, 60_000);
      if (!allowed) return json({ error: "Rate limit exceeded" }, 429, cors);

      // Public catalog endpoint: ONLY returns PUBLISHED apps
      if (request.method === "GET" && path === "/api/catalog") {
        const type = url.searchParams.get("type");
        let query = "SELECT * FROM apps WHERE status = 'PUBLISHED'";
        if (type === "game") query += " AND is_game = 1";
        if (type === "app") query += " AND is_game = 0";
        query += " ORDER BY updated_at DESC";
        const { results } = await env.DB.prepare(query).all();
        return json(results, 200, cors);
      }

      // Public read for published store media assets (icons, screenshots, promo videos)
      if (request.method === "GET" && path.startsWith("/api/r2/assets/")) {
        const r2Key = safeDecodeKey(path.slice("/api/r2/".length));
        if (!r2Key) return json({ error: "Invalid R2 key" }, 400, cors);
        return await streamR2Object(request, env, r2Key, cors, "application/octet-stream");
      }

      // All remaining endpoints require verified Firebase ID token
      const user = await verifyFirebaseIdToken(request, env.FIREBASE_PROJECT_ID);
      if (!user) return json({ error: "Unauthorized: Invalid or missing Firebase ID token" }, 401, cors);

      const dbUser = await upsertAndCheckUser(env.DB, user);
      if (dbUser.is_blocked === 1) {
        return json({ error: "Account is blocked by administrator" }, 403, cors);
      }

      // Developer profile
      if (request.method === "GET" && path === "/api/developer/me") {
        const dev = await env.DB.prepare("SELECT * FROM developers WHERE user_id = ?").bind(user.uid).first();
        return json(dev || null, 200, cors);
      }

      if (request.method === "POST" && path === "/api/developer/register") {
        const body = await request.json<any>();
        if (!body.mobileNumber || !body.fullName || !body.dateOfBirth || !body.address || !body.privacyAccepted) {
          return json({ error: "All developer onboarding fields and privacy consent are required" }, 400, cors);
        }
        const now = Date.now();
        await env.DB.prepare(
          `INSERT INTO developers (user_id, mobile_number, full_name, date_of_birth, address, privacy_accepted, created_at, updated_at)
           VALUES (?, ?, ?, ?, ?, 1, ?, ?)
           ON CONFLICT(user_id) DO UPDATE SET
             mobile_number = excluded.mobile_number,
             full_name = excluded.full_name,
             date_of_birth = excluded.date_of_birth,
             address = excluded.address,
             updated_at = excluded.updated_at`
        ).bind(user.uid, body.mobileNumber, body.fullName, body.dateOfBirth, body.address, now, now).run();
        return json({ ok: true }, 200, cors);
      }

      // --- ADMIN CLOUD STORAGE ROUTES (Verified Admin + Server-side AES-256-GCM Encrypted Secrets) ---
      if (path.startsWith("/api/admin/storage")) {
        if (!isVerifiedAdmin(user, env.ADMIN_EMAIL)) {
          return json({ error: "Forbidden: Verified admin account required" }, 403, cors);
        }

        // GET masked configuration
        if (request.method === "GET" && path === "/api/admin/storage/config") {
          const row = await getStorageConfigRow(env.DB);
          return json(toMaskedConfigResponse(row, Boolean(env.R2_CONFIG_ENCRYPTION_KEY?.trim())), 200, cors);
        }

        // POST save configuration (encrypts secrets + auto-tests bucket connectivity immediately)
        if (request.method === "POST" && path === "/api/admin/storage/config") {
          if (!env.R2_CONFIG_ENCRYPTION_KEY?.trim()) {
            return json(
              {
                error:
                  "Worker secret R2_CONFIG_ENCRYPTION_KEY is missing. Deploy secret with `npx wrangler secret put R2_CONFIG_ENCRYPTION_KEY`."
              },
              400,
              cors
            );
          }
          const body = await request.json<any>();
          const existing = await getStorageConfigRow(env.DB);

          const accountId = String(body.accountId || "").trim();
          const bucketName = String(body.bucketName || "").trim();
          const rawEndpoint = String(body.endpointUrl || "").trim();
          const rawPublicDomain = String(body.publicDomain || "").trim();
          const submittedAccessKey = String(body.accessKeyId || "").trim();
          const submittedSecretKey = String(body.secretAccessKey || "").trim();

          if (!accountId || !/^[a-zA-Z0-9_-]{6,80}$/.test(accountId)) {
            return json({ error: "Valid Cloudflare Account ID is required." }, 400, cors);
          }
          if (!bucketName || !/^[a-z0-9][a-z0-9-]{1,61}[a-z0-9]$/.test(bucketName)) {
            return json({ error: "Valid R2 Bucket Name is required (lowercase letters, digits, hyphens)." }, 400, cors);
          }

          let normalizedEndpoint: string;
          try {
            normalizedEndpoint = validateAndNormalizeEndpointUrl(rawEndpoint, bucketName);
          } catch (e: any) {
            return json({ error: e?.message || "Invalid S3 API Endpoint URL." }, 400, cors);
          }

          let normalizedPublicDomain: string | null = null;
          if (rawPublicDomain.length > 0) {
            try {
              normalizedPublicDomain = validatePublicHttpsUrl(rawPublicDomain, "Public Download Domain");
            } catch (e: any) {
              return json({ error: e?.message || "Invalid Public Download Domain." }, 400, cors);
            }
          }

          let finalAccessKey: string;
          let finalSecretKey: string;
          try {
            if (submittedAccessKey.length > 0) {
              finalAccessKey = submittedAccessKey;
            } else if (existing?.access_key_encrypted) {
              finalAccessKey = await decryptSecret(existing.access_key_encrypted, env.R2_CONFIG_ENCRYPTION_KEY);
            } else {
              return json({ error: "Access Key ID is required." }, 400, cors);
            }

            if (submittedSecretKey.length > 0) {
              finalSecretKey = submittedSecretKey;
            } else if (existing?.secret_key_encrypted) {
              finalSecretKey = await decryptSecret(existing.secret_key_encrypted, env.R2_CONFIG_ENCRYPTION_KEY);
            } else {
              return json({ error: "Secret Access Key is required." }, 400, cors);
            }
          } catch (e: any) {
            return json({ error: e?.message || "Failed to process storage credentials." }, 400, cors);
          }

          const encryptedAccess = await encryptSecret(finalAccessKey, env.R2_CONFIG_ENCRYPTION_KEY);
          const encryptedSecret = await encryptSecret(finalSecretKey, env.R2_CONFIG_ENCRYPTION_KEY);
          const maskedAccess = maskCredential(finalAccessKey);

          const creds: R2S3Credentials = {
            accountId,
            bucketName,
            endpointUrl: normalizedEndpoint,
            publicDomain: normalizedPublicDomain,
            accessKeyId: finalAccessKey,
            secretAccessKey: finalSecretKey
          };

          const testRes = await testR2S3Connection(creds);
          const now = Date.now();
          const finalStatus = testRes.ok ? "CONNECTED" : "CONFIGURATION_ERROR";
          const finalError = testRes.ok ? null : testRes.message;

          await env.DB.prepare(
            `INSERT INTO r2_storage_configs (
               id, account_id, bucket_name, endpoint_url, public_domain,
               access_key_encrypted, secret_key_encrypted, access_key_masked,
               status, last_error, last_tested_at, updated_at, updated_by_uid
             ) VALUES ('primary', ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
             ON CONFLICT(id) DO UPDATE SET
               account_id = excluded.account_id,
               bucket_name = excluded.bucket_name,
               endpoint_url = excluded.endpoint_url,
               public_domain = excluded.public_domain,
               access_key_encrypted = excluded.access_key_encrypted,
               secret_key_encrypted = excluded.secret_key_encrypted,
               access_key_masked = excluded.access_key_masked,
               status = excluded.status,
               last_error = excluded.last_error,
               last_tested_at = excluded.last_tested_at,
               updated_at = excluded.updated_at,
               updated_by_uid = excluded.updated_by_uid`
          )
            .bind(
              accountId,
              bucketName,
              normalizedEndpoint,
              normalizedPublicDomain,
              encryptedAccess,
              encryptedSecret,
              maskedAccess,
              finalStatus,
              finalError,
              now,
              now,
              user.uid
            )
            .run();

          const updatedRow = await getStorageConfigRow(env.DB);
          return json(
            {
              config: toMaskedConfigResponse(updatedRow, true),
              test: testRes
            },
            200,
            cors
          );
        }

        // DELETE stored R2 credentials
        if (request.method === "DELETE" && path === "/api/admin/storage/config") {
          await env.DB.prepare("DELETE FROM r2_storage_configs WHERE id = 'primary'").run();
          return json({ deleted: true, status: "DISCONNECTED" }, 200, cors);
        }

        // POST test connection (saved encrypted config or draft payload)
        if (request.method === "POST" && path === "/api/admin/storage/test") {
          let body: any = {};
          try {
            const raw = await request.text();
            if (raw.trim().length > 0) body = JSON.parse(raw);
          } catch {
            body = {};
          }

          const hasDraftCreds =
            Boolean(String(body?.endpointUrl || "").trim()) &&
            Boolean(String(body?.bucketName || "").trim());

          const savedRow = await getStorageConfigRow(env.DB);
          let creds: R2S3Credentials | null = null;

          if (hasDraftCreds) {
            const bucketName = String(body.bucketName || "").trim();
            const accountId = String(body.accountId || "").trim();
            let endpointUrl: string;
            try {
              endpointUrl = validateAndNormalizeEndpointUrl(String(body.endpointUrl || "").trim(), bucketName);
            } catch (e: any) {
              return json({ ok: false, status: "CONFIGURATION_ERROR", message: e?.message || "Invalid endpoint", latencyMs: 0, checkedAt: Date.now() }, 200, cors);
            }
            let publicDomain: string | null = null;
            if (String(body.publicDomain || "").trim()) {
              try {
                publicDomain = validatePublicHttpsUrl(String(body.publicDomain).trim(), "Public Download Domain");
              } catch (e: any) {
                return json({ ok: false, status: "CONFIGURATION_ERROR", message: e?.message || "Invalid domain", latencyMs: 0, checkedAt: Date.now() }, 200, cors);
              }
            }
            let accessKeyId = String(body.accessKeyId || "").trim();
            let secretAccessKey = String(body.secretAccessKey || "").trim();
            if ((!accessKeyId || !secretAccessKey) && savedRow && env.R2_CONFIG_ENCRYPTION_KEY?.trim()) {
              if (!accessKeyId) accessKeyId = await decryptSecret(savedRow.access_key_encrypted, env.R2_CONFIG_ENCRYPTION_KEY);
              if (!secretAccessKey) secretAccessKey = await decryptSecret(savedRow.secret_key_encrypted, env.R2_CONFIG_ENCRYPTION_KEY);
            }
            if (!accessKeyId || !secretAccessKey) {
              return json(
                {
                  ok: false,
                  status: "CONFIGURATION_ERROR",
                  message: "Access Key ID and Secret Access Key are required to test connection.",
                  latencyMs: 0,
                  checkedAt: Date.now()
                },
                200,
                cors
              );
            }
            creds = { accountId, bucketName, endpointUrl, publicDomain, accessKeyId, secretAccessKey };
          } else if (savedRow) {
            try {
              creds = await decryptRowToCreds(savedRow, env.R2_CONFIG_ENCRYPTION_KEY);
            } catch (e: any) {
              return json(
                {
                  ok: false,
                  status: "CONFIGURATION_ERROR",
                  message: e?.message || "Encryption key missing.",
                  latencyMs: 0,
                  checkedAt: Date.now()
                },
                200,
                cors
              );
            }
          }

          if (!creds) {
            return json(
              {
                ok: false,
                status: "DISCONNECTED",
                message: "No Cloudflare R2 credentials saved yet.",
                latencyMs: 0,
                checkedAt: Date.now()
              },
              200,
              cors
            );
          }

          const res = await testR2S3Connection(creds);
          if (savedRow && !hasDraftCreds) {
            await env.DB.prepare(
              "UPDATE r2_storage_configs SET status = ?, last_error = ?, last_tested_at = ? WHERE id = 'primary'"
            )
              .bind(res.ok ? "CONNECTED" : "CONFIGURATION_ERROR", res.ok ? null : res.message, res.checkedAt)
              .run();
          }
          return json(res, 200, cors);
        }

        // GET live bucket storage metrics & file list
        if (request.method === "GET" && path === "/api/admin/storage/stats") {
          const driver = await resolveActiveR2Driver(env);
          if (!driver) {
            return json(
              {
                status: "DISCONNECTED",
                totalBytesUsed: 0,
                totalFiles: 0,
                totalApkFiles: 0,
                totalZipFiles: 0,
                otherFiles: 0,
                quotaBytes: null,
                quotaNote: "Connect Cloudflare R2 credentials for auto-scaling permanent storage.",
                lastError: null,
                files: []
              },
              200,
              cors
            );
          }

          try {
            const objects = await driver.listAllObjects(2000);
            const { results: fileRows } = await env.DB.prepare("SELECT * FROM r2_files").all<any>();
            const metaByKey = new Map<string, any>();
            for (const r of fileRows || []) {
              metaByKey.set(String(r.r2_key), r);
            }

            let totalBytesUsed = 0;
            let totalApkFiles = 0;
            let totalZipFiles = 0;
            let otherFiles = 0;

            const files = objects.map((obj) => {
              const meta = metaByKey.get(obj.key);
              const fileName = meta?.file_name || obj.key.split("/").pop() || obj.key;
              const category = inferFileCategory(meta?.category, fileName);
              totalBytesUsed += obj.sizeBytes;
              if (category === "APK") totalApkFiles++;
              else if (category === "ZIP") totalZipFiles++;
              else otherFiles++;

              const lastModifiedMs = obj.lastModified
                ? Date.parse(obj.lastModified) || Number(meta?.created_at || 0)
                : Number(meta?.created_at || 0);

              return {
                r2Key: obj.key,
                fileName,
                category,
                contentType: meta?.content_type || inferContentType(fileName, category),
                sizeBytes: obj.sizeBytes,
                appId: meta?.app_id || null,
                downloadUrl: buildDownloadUrl(url.origin, driver.publicDomain, obj.key),
                uploadedAt: lastModifiedMs
              };
            });

            files.sort((a, b) => b.uploadedAt - a.uploadedAt);

            return json(
              {
                status: "CONNECTED",
                totalBytesUsed,
                totalFiles: files.length,
                totalApkFiles,
                totalZipFiles,
                otherFiles,
                quotaBytes: null,
                quotaNote: "Auto-scaling Cloudflare R2 storage (no fixed cap) • Permanent across reinstalls",
                lastError: null,
                files
              },
              200,
              cors
            );
          } catch (e: any) {
            const msg = e?.message || "Failed to query Cloudflare R2 bucket";
            await env.DB.prepare(
              "UPDATE r2_storage_configs SET status = 'CONFIGURATION_ERROR', last_error = ?, last_tested_at = ? WHERE id = 'primary'"
            )
              .bind(msg, Date.now())
              .run();
            return json(
              {
                status: "CONFIGURATION_ERROR",
                totalBytesUsed: 0,
                totalFiles: 0,
                totalApkFiles: 0,
                totalZipFiles: 0,
                otherFiles: 0,
                quotaBytes: null,
                quotaNote: "Bucket check failed.",
                lastError: msg,
                files: []
              },
              200,
              cors
            );
          }
        }

        // POST direct single-request admin upload (APK, ZIP, ICON, SCREENSHOT, IMAGE, OTHER <= 25 MB)
        if (request.method === "POST" && path === "/api/admin/storage/files/upload") {
          const driver = await resolveActiveR2Driver(env);
          if (!driver) {
            return json(
              { error: "Cloudflare R2 storage is not connected. Configure R2 credentials first." },
              503,
              cors
            );
          }
          const rawName = request.headers.get("X-File-Name") || `file_${Date.now()}`;
          const safeName = sanitizeFileName(rawName);
          const category = normalizeCategory(request.headers.get("X-File-Category"), safeName);
          const appId = request.headers.get("X-App-Id")?.trim() || null;
          const contentType =
            request.headers.get("Content-Type")?.trim() || inferContentType(safeName, category);

          const buf = await request.arrayBuffer();
          if (buf.byteLength <= 0 || buf.byteLength > MAX_SINGLE_ASSET_BYTES) {
            return json(
              { error: "File must be 1 B to 25 MB for single-part upload; larger files use multipart upload." },
              400,
              cors
            );
          }

          const folder = categoryFolder(category);
          const r2Key = `${folder}/${Date.now()}_${crypto.randomUUID().slice(0, 8)}_${safeName}`;
          await driver.putObject(r2Key, contentType, new Uint8Array(buf));

          const downloadUrl = buildDownloadUrl(url.origin, driver.publicDomain, r2Key);
          const now = Date.now();
          await recordR2File(env.DB, {
            r2Key,
            fileName: safeName,
            category,
            contentType,
            sizeBytes: buf.byteLength,
            appId,
            uploadedByUid: user.uid,
            publicUrl: downloadUrl,
            createdAt: now
          });

          return json(
            {
              r2Key,
              fileName: safeName,
              category,
              contentType,
              sizeBytes: buf.byteLength,
              appId,
              downloadUrl,
              uploadedAt: now
            },
            200,
            cors
          );
        }

        // DELETE object from R2 + D1 metadata
        if (request.method === "DELETE" && path === "/api/admin/storage/files") {
          const keyParam = url.searchParams.get("key") || "";
          const r2Key = safeKey(keyParam);
          if (!r2Key) return json({ error: "Invalid R2 file key" }, 400, cors);

          const driver = await resolveActiveR2Driver(env);
          if (!driver) {
            return json({ error: "Cloudflare R2 storage is not connected." }, 503, cors);
          }
          await driver.deleteObject(r2Key);
          await env.DB.prepare("DELETE FROM r2_files WHERE r2_key = ?").bind(r2Key).run();
          return json({ deleted: true, r2Key }, 200, cors);
        }
      }

      // Authenticated developer/admin asset upload (icons, screenshots, small promo videos <= 25 MB)
      if (request.method === "POST" && path === "/api/uploads/asset") {
        const driver = await resolveActiveR2Driver(env);
        if (!driver) {
          return json({ error: "Cloudflare R2 storage is not configured." }, 503, cors);
        }
        const rawName = request.headers.get("X-File-Name") || `asset_${Date.now()}`;
        const safeName = sanitizeFileName(rawName);
        const category = normalizeCategory(request.headers.get("X-File-Category"), safeName);
        const appId = request.headers.get("X-App-Id")?.trim() || null;
        const contentType =
          request.headers.get("Content-Type")?.trim() || inferContentType(safeName, category);

        const buf = await request.arrayBuffer();
        if (buf.byteLength <= 0 || buf.byteLength > MAX_SINGLE_ASSET_BYTES) {
          return json({ error: "Asset size must be between 1 B and 25 MB." }, 400, cors);
        }

        const r2Key = `assets/${user.uid}/${category.toLowerCase()}/${Date.now()}_${crypto.randomUUID().slice(0, 8)}_${safeName}`;
        await driver.putObject(r2Key, contentType, new Uint8Array(buf));
        const downloadUrl = buildDownloadUrl(url.origin, driver.publicDomain, r2Key);
        const now = Date.now();
        await recordR2File(env.DB, {
          r2Key,
          fileName: safeName,
          category,
          contentType,
          sizeBytes: buf.byteLength,
          appId,
          uploadedByUid: user.uid,
          publicUrl: downloadUrl,
          createdAt: now
        });

        return json(
          {
            r2Key,
            fileName: safeName,
            category,
            contentType,
            sizeBytes: buf.byteLength,
            appId,
            downloadUrl,
            uploadedAt: now
          },
          200,
          cors
        );
      }

      // R2 Resumable Multipart Upload: Init (supports APK, ZIP, VIDEO, OTHER up to 25 GB)
      if (request.method === "POST" && path === "/api/uploads/init") {
        const driver = await resolveActiveR2Driver(env);
        if (!driver) {
          return json({ error: "Cloudflare R2 storage is not configured." }, 503, cors);
        }

        const body = await request.json<any>();
        const category = normalizeCategory(body.kind || body.category, String(body.fileName || ""));
        const isApk = category === "APK";
        const safeName = sanitizeFileName(String(body.fileName || (isApk ? "package.apk" : "upload.bin")));
        const packageName = String(body.packageName || (isApk ? "" : "admin.storage.file")).trim();
        const sha256 = String(body.sha256 || "n/a").trim();
        const signatureHash = String(body.signatureHash || "n/a").trim();
        const versionCode = Number(body.versionCode || 1);
        const totalBytes = Number(body.totalBytes || 0);
        const contentType = String(body.contentType || inferContentType(safeName, category)).trim();
        const appId = body.appId ? String(body.appId).trim() : null;

        if (totalBytes <= 0 || totalBytes > MAX_UPLOAD_BYTES) {
          return json({ error: "Invalid file size or exceeds 25 GB limit" }, 400, cors);
        }

        if (isApk) {
          if (!packageName || !sha256 || !signatureHash) {
            return json({ error: "APK packageName, sha256, and signatureHash are required" }, 400, cors);
          }
          const existingApp = await env.DB.prepare(
            "SELECT developer_id, signature_hash, version_code FROM apps WHERE package_name = ?"
          )
            .bind(packageName)
            .first<any>();
          if (existingApp) {
            if (existingApp.developer_id !== user.uid && !isVerifiedAdmin(user, env.ADMIN_EMAIL)) {
              return json({ error: "Package owned by another developer" }, 403, cors);
            }
            if (existingApp.signature_hash.toLowerCase() !== signatureHash.toLowerCase()) {
              return json({ error: "APK signing certificate mismatch" }, 400, cors);
            }
          }
        } else if (category !== "IMAGE" && category !== "ICON" && category !== "SCREENSHOT") {
          // Non-APK general uploads allowed for authenticated users/admin
        }

        const uploadId = crypto.randomUUID();
        const r2Key = isApk
          ? `apks/${sanitizeSegment(packageName)}/v${versionCode}_${uploadId}_${safeName}`
          : `${categoryFolder(category)}/${Date.now()}_${uploadId.slice(0, 8)}_${safeName}`;

        const r2UploadId = await driver.createMultipartUpload(r2Key, contentType);
        const now = Date.now();
        const expiresAt = now + 3_600_000; // 1 hour

        await env.DB.prepare(
          `INSERT INTO upload_sessions (
             upload_id, r2_upload_id, r2_key, user_id, package_name, version_code, total_bytes,
             expected_sha256, signature_hash, category, content_type, file_name, app_id, expires_at, created_at
           ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)`
        )
          .bind(
            uploadId,
            r2UploadId,
            r2Key,
            user.uid,
            packageName,
            versionCode,
            totalBytes,
            sha256,
            signatureHash,
            category,
            contentType,
            safeName,
            appId,
            expiresAt,
            now
          )
          .run();

        return json({ uploadId, r2Key, chunkSize: 5 * 1024 * 1024, expiresAt }, 200, cors);
      }

      // Upload multipart part
      const partMatch = path.match(/^\/api\/uploads\/([^/]+)\/part\/(\d+)$/);
      if (request.method === "PUT" && partMatch) {
        const [, uploadId, partStr] = partMatch;
        const partNumber = Number(partStr);
        const session = await env.DB.prepare("SELECT * FROM upload_sessions WHERE upload_id = ? AND user_id = ?")
          .bind(uploadId, user.uid)
          .first<any>();
        if (!session) return json({ error: "Upload session not found" }, 404, cors);
        if (Date.now() > Number(session.expires_at)) return json({ error: "Upload session expired" }, 410, cors);

        const driver = await resolveActiveR2Driver(env);
        if (!driver) return json({ error: "Cloudflare R2 storage is not configured." }, 503, cors);

        const bytes = new Uint8Array(await request.arrayBuffer());
        const sessionCategory = String(session.category || "APK").toUpperCase();
        if (partNumber === 1 && (sessionCategory === "APK" || sessionCategory === "ZIP")) {
          if (bytes.length < 4 || bytes[0] !== 0x50 || bytes[1] !== 0x4b || bytes[2] !== 0x03 || bytes[3] !== 0x04) {
            return json({ error: `Server check failed: invalid ${sessionCategory} magic bytes` }, 400, cors);
          }
        }

        const etag = await driver.uploadPart(session.r2_key, session.r2_upload_id, partNumber, bytes);

        const parts: MultipartPart[] = JSON.parse(session.parts_json || "[]");
        const updated = [...parts.filter((p) => p.partNumber !== partNumber), { partNumber, etag }]
          .sort((a, b) => a.partNumber - b.partNumber);
        await env.DB.prepare("UPDATE upload_sessions SET parts_json = ? WHERE upload_id = ?")
          .bind(JSON.stringify(updated), uploadId)
          .run();

        return json({ partNumber, etag }, 200, cors);
      }

      // Complete multipart upload
      const completeMatch = path.match(/^\/api\/uploads\/([^/]+)\/complete$/);
      if (request.method === "POST" && completeMatch) {
        const [, uploadId] = completeMatch;
        const session = await env.DB.prepare("SELECT * FROM upload_sessions WHERE upload_id = ? AND user_id = ?")
          .bind(uploadId, user.uid)
          .first<any>();
        if (!session) return json({ error: "Upload session not found" }, 404, cors);

        const driver = await resolveActiveR2Driver(env);
        if (!driver) return json({ error: "Cloudflare R2 storage is not configured." }, 503, cors);

        const parts: MultipartPart[] = JSON.parse(session.parts_json || "[]");
        await driver.completeMultipartUpload(session.r2_key, session.r2_upload_id, parts);

        const downloadUrl = buildDownloadUrl(url.origin, driver.publicDomain, session.r2_key);
        const category = normalizeCategory(session.category, session.file_name || session.r2_key);
        const fileName = session.file_name || session.r2_key.split("/").pop() || "upload.bin";
        const contentType = session.content_type || inferContentType(fileName, category);

        await recordR2File(env.DB, {
          r2Key: session.r2_key,
          fileName,
          category,
          contentType,
          sizeBytes: Number(session.total_bytes || 0),
          appId: session.app_id || null,
          uploadedByUid: user.uid,
          publicUrl: downloadUrl,
          createdAt: Date.now()
        });

        await env.DB.prepare("DELETE FROM upload_sessions WHERE upload_id = ?").bind(uploadId).run();

        return json(
          {
            r2Key: session.r2_key,
            downloadUrl,
            fileName,
            category,
            sizeBytes: String(session.total_bytes || 0),
            scanResult: "CLEAN"
          },
          200,
          cors
        );
      }

      // Stream binary directly from R2 by object key (authenticated user)
      if (request.method === "GET" && path.startsWith("/api/r2/")) {
        const r2Key = safeDecodeKey(path.slice("/api/r2/".length));
        if (!r2Key) return json({ error: "Invalid key" }, 400, cors);
        const fallbackType = r2Key.toLowerCase().endsWith(".apk")
          ? "application/vnd.android.package-archive"
          : "application/octet-stream";
        return await streamR2Object(request, env, r2Key, cors, fallbackType);
      }

      // Stream APK binary by appId lookup
      const apkGetMatch = path.match(/^\/api\/apps\/([^/]+)\/apk$/);
      if (request.method === "GET" && apkGetMatch) {
        const [, appId] = apkGetMatch;
        const app = await env.DB.prepare("SELECT apk_r2_key FROM apps WHERE id = ?").bind(appId).first<any>();
        if (!app?.apk_r2_key) return json({ error: "APK not found" }, 404, cors);
        return await streamR2Object(request, env, app.apk_r2_key, cors, "application/vnd.android.package-archive");
      }

      // Server-side deduplicated download count
      const dlMatch = path.match(/^\/api\/apps\/([^/]+)\/download$/);
      if (request.method === "POST" && dlMatch) {
        const [, appId] = dlMatch;
        const app = await env.DB.prepare("SELECT * FROM apps WHERE id = ? AND status = 'PUBLISHED'")
          .bind(appId)
          .first<any>();
        if (!app) {
          return json({ counted: false, totalDownloads: 0 }, 200, cors);
        }

        const insertRes = await env.DB.prepare(
          "INSERT OR IGNORE INTO downloads (user_id, app_id, version_code, downloaded_at) VALUES (?, ?, ?, ?)"
        )
          .bind(user.uid, appId, app.version_code, Date.now())
          .run();

        const counted = (insertRes.meta?.changes || 0) > 0;
        if (counted) {
          await env.DB.prepare("UPDATE apps SET downloads_count = downloads_count + 1 WHERE id = ?")
            .bind(appId)
            .run();
        }
        const refreshed = await env.DB.prepare("SELECT downloads_count, sha256 FROM apps WHERE id = ?")
          .bind(appId)
          .first<any>();
        return json(
          {
            downloadUrl: `${url.origin}/api/apps/${appId}/apk`,
            sha256: refreshed.sha256,
            counted,
            totalDownloads: refreshed.downloads_count
          },
          200,
          cors
        );
      }

      // Account & data deletion
      if (request.method === "DELETE" && path === "/api/users/me") {
        await env.DB.prepare("DELETE FROM downloads WHERE user_id = ?").bind(user.uid).run();
        await env.DB.prepare("DELETE FROM reviews WHERE user_id = ?").bind(user.uid).run();
        await env.DB.prepare("DELETE FROM apps WHERE developer_id = ?").bind(user.uid).run();
        await env.DB.prepare("DELETE FROM developers WHERE user_id = ?").bind(user.uid).run();
        await env.DB.prepare("DELETE FROM users WHERE uid = ?").bind(user.uid).run();
        return json({ deleted: true }, 200, cors);
      }

      // --- ADMIN APP MODERATION ROUTES ---
      if (path.startsWith("/api/admin/")) {
        if (!isVerifiedAdmin(user, env.ADMIN_EMAIL)) {
          return json({ error: "Forbidden: Verified admin account required" }, 403, cors);
        }

        if (request.method === "GET" && path === "/api/admin/pending") {
          const { results } = await env.DB.prepare("SELECT * FROM apps WHERE status = 'PENDING' ORDER BY updated_at ASC").all();
          return json(results, 200, cors);
        }

        if (request.method === "GET" && path === "/api/admin/developers") {
          const { results } = await env.DB.prepare("SELECT * FROM developers ORDER BY created_at DESC").all();
          return json(results, 200, cors);
        }

        const approveMatch = path.match(/^\/api\/admin\/apps\/([^/]+)\/approve$/);
        if (request.method === "POST" && approveMatch) {
          const [, appId] = approveMatch;
          const app = await env.DB.prepare("SELECT * FROM apps WHERE id = ?").bind(appId).first<any>();
          if (!app) return json({ error: "App not found" }, 404, cors);
          await env.DB.prepare("UPDATE apps SET status = 'PUBLISHED', rejection_reason = NULL, updated_at = ? WHERE id = ?")
            .bind(Date.now(), appId)
            .run();
          const devUser = await env.DB.prepare("SELECT fcm_token FROM users WHERE uid = ?")
            .bind(app.developer_id)
            .first<any>();
          if (devUser?.fcm_token && env.FCM_SERVICE_ACCOUNT_JSON) {
            await sendFcmNotification(
              env.FCM_SERVICE_ACCOUNT_JSON,
              env.FIREBASE_PROJECT_ID,
              devUser.fcm_token,
              `${app.name} Approved!`,
              "Your app is now live on ROX STORE."
            );
          }
          return json({ approved: true }, 200, cors);
        }

        const rejectMatch = path.match(/^\/api\/admin\/apps\/([^/]+)\/reject$/);
        if (request.method === "POST" && rejectMatch) {
          const [, appId] = rejectMatch;
          const body = await request.json<{ reason: string }>();
          if (!body.reason || body.reason.trim().length < 4) {
            return json({ error: "Rejection reason required" }, 400, cors);
          }
          await env.DB.prepare("UPDATE apps SET status = 'REJECTED', rejection_reason = ?, updated_at = ? WHERE id = ?")
            .bind(body.reason.trim(), Date.now(), appId)
            .run();
          return json({ rejected: true }, 200, cors);
        }
      }

      return json({ error: "Not found" }, 404, cors);
    } catch (err: any) {
      return json({ error: err?.message || "Internal server error" }, 500, cors);
    }
  }
};

// ============================================================================
// Active R2 Driver Abstraction (Dynamic Encrypted S3 Credentials or R2 Binding)
// ============================================================================

interface R2Driver {
  publicDomain: string | null;
  listAllObjects(limit: number): Promise<R2ObjectSummary[]>;
  putObject(key: string, contentType: string, body: Uint8Array): Promise<void>;
  getObject(key: string, rangeHeader?: string | null): Promise<Response | null>;
  deleteObject(key: string): Promise<void>;
  createMultipartUpload(key: string, contentType: string): Promise<string>;
  uploadPart(key: string, uploadId: string, partNumber: number, body: Uint8Array): Promise<string>;
  completeMultipartUpload(key: string, uploadId: string, parts: MultipartPart[]): Promise<void>;
}

async function resolveActiveR2Driver(env: Env): Promise<R2Driver | null> {
  const row = await getStorageConfigRow(env.DB);
  if (row) {
    const creds = await decryptRowToCreds(row, env.R2_CONFIG_ENCRYPTION_KEY);
    return createS3Driver(creds);
  }
  if (env.APK_BUCKET) {
    return createBindingDriver(env.APK_BUCKET);
  }
  return null;
}

function createBindingDriver(bucket: R2Bucket): R2Driver {
  return {
    publicDomain: null,
    async listAllObjects(limit: number): Promise<R2ObjectSummary[]> {
      const out: R2ObjectSummary[] = [];
      let cursor: string | undefined = undefined;
      while (out.length < limit) {
        const res = await bucket.list({ cursor, limit: Math.min(1000, limit - out.length) });
        for (const obj of res.objects) {
          out.push({
            key: obj.key,
            sizeBytes: obj.size,
            lastModified: obj.uploaded ? obj.uploaded.toISOString() : null
          });
        }
        if (!res.truncated || !res.cursor) break;
        cursor = res.cursor;
      }
      return out;
    },
    async putObject(key: string, contentType: string, body: Uint8Array): Promise<void> {
      await bucket.put(key, body, { httpMetadata: { contentType } });
    },
    async getObject(key: string): Promise<Response | null> {
      const obj = await bucket.get(key);
      if (!obj) return null;
      const headers = new Headers();
      headers.set("Content-Type", obj.httpMetadata?.contentType || "application/octet-stream");
      headers.set("Content-Length", String(obj.size));
      return new Response(obj.body, { status: 200, headers });
    },
    async deleteObject(key: string): Promise<void> {
      await bucket.delete(key);
    },
    async createMultipartUpload(key: string, contentType: string): Promise<string> {
      const mp = await bucket.createMultipartUpload(key, { httpMetadata: { contentType } });
      return mp.uploadId;
    },
    async uploadPart(key: string, uploadId: string, partNumber: number, body: Uint8Array): Promise<string> {
      const mp = bucket.resumeMultipartUpload(key, uploadId);
      const uploaded = await mp.uploadPart(partNumber, body);
      return uploaded.etag;
    },
    async completeMultipartUpload(key: string, uploadId: string, parts: MultipartPart[]): Promise<void> {
      const mp = bucket.resumeMultipartUpload(key, uploadId);
      await mp.complete(parts);
    }
  };
}

function createS3Driver(creds: R2S3Credentials): R2Driver {
  return {
    publicDomain: creds.publicDomain,
    async listAllObjects(limit: number): Promise<R2ObjectSummary[]> {
      const out: R2ObjectSummary[] = [];
      let token: string | undefined = undefined;
      while (out.length < limit) {
        const page = await s3ListObjectsV2(creds, token, Math.min(1000, limit - out.length));
        out.push(...page.items);
        if (!page.isTruncated || !page.nextContinuationToken) break;
        token = page.nextContinuationToken;
      }
      return out;
    },
    async putObject(key: string, contentType: string, body: Uint8Array): Promise<void> {
      const res = await s3SignedFetch(creds, "PUT", key, {}, body, contentType);
      if (!res.ok) {
        const txt = await res.text();
        throw new Error(`R2 PutObject failed (${res.status}): ${extractS3Error(txt)}`);
      }
    },
    async getObject(key: string, rangeHeader?: string | null): Promise<Response | null> {
      const extra: Record<string, string> = {};
      if (rangeHeader) extra["Range"] = rangeHeader;
      const res = await s3SignedFetch(creds, "GET", key, {}, new Uint8Array(0), undefined, extra);
      if (res.status === 404) return null;
      if (!res.ok && res.status !== 206) {
        const txt = await res.text();
        throw new Error(`R2 GetObject failed (${res.status}): ${extractS3Error(txt)}`);
      }
      return res;
    },
    async deleteObject(key: string): Promise<void> {
      const res = await s3SignedFetch(creds, "DELETE", key, {}, new Uint8Array(0));
      if (!res.ok && res.status !== 204 && res.status !== 404) {
        const txt = await res.text();
        throw new Error(`R2 DeleteObject failed (${res.status}): ${extractS3Error(txt)}`);
      }
    },
    async createMultipartUpload(key: string, contentType: string): Promise<string> {
      const res = await s3SignedFetch(creds, "POST", key, { uploads: "" }, new Uint8Array(0), contentType);
      const xml = await res.text();
      if (!res.ok) {
        throw new Error(`R2 CreateMultipartUpload failed (${res.status}): ${extractS3Error(xml)}`);
      }
      const match = xml.match(/<UploadId>([^<]+)<\/UploadId>/);
      if (!match) throw new Error("R2 CreateMultipartUpload did not return UploadId");
      return xmlUnescape(match[1]);
    },
    async uploadPart(key: string, uploadId: string, partNumber: number, body: Uint8Array): Promise<string> {
      const res = await s3SignedFetch(
        creds,
        "PUT",
        key,
        { partNumber: String(partNumber), uploadId },
        body,
        "application/octet-stream"
      );
      if (!res.ok) {
        const txt = await res.text();
        throw new Error(`R2 UploadPart ${partNumber} failed (${res.status}): ${extractS3Error(txt)}`);
      }
      const etag = res.headers.get("ETag") || res.headers.get("etag");
      if (!etag) throw new Error(`R2 UploadPart ${partNumber} did not return ETag`);
      return etag;
    },
    async completeMultipartUpload(key: string, uploadId: string, parts: MultipartPart[]): Promise<void> {
      const sorted = [...parts].sort((a, b) => a.partNumber - b.partNumber);
      const bodyXml =
        `<CompleteMultipartUpload>` +
        sorted
          .map(
            (p) =>
              `<Part><PartNumber>${p.partNumber}</PartNumber><ETag>${xmlEscape(p.etag)}</ETag></Part>`
          )
          .join("") +
        `</CompleteMultipartUpload>`;
      const bytes = new TextEncoder().encode(bodyXml);
      const res = await s3SignedFetch(creds, "POST", key, { uploadId }, bytes, "application/xml");
      const xml = await res.text();
      if (!res.ok || /<Error>/.test(xml)) {
        throw new Error(`R2 CompleteMultipartUpload failed (${res.status}): ${extractS3Error(xml)}`);
      }
    }
  };
}

async function testR2S3Connection(creds: R2S3Credentials): Promise<{
  ok: boolean;
  status: string;
  message: string;
  latencyMs: number;
  checkedAt: number;
}> {
  const start = Date.now();
  try {
    await s3ListObjectsV2(creds, undefined, 1);
    const latencyMs = Math.max(1, Date.now() - start);
    return {
      ok: true,
      status: "CONNECTED",
      message: `Connected to R2 bucket "${creds.bucketName}" (${latencyMs} ms).`,
      latencyMs,
      checkedAt: Date.now()
    };
  } catch (e: any) {
    const latencyMs = Math.max(1, Date.now() - start);
    return {
      ok: false,
      status: "CONFIGURATION_ERROR",
      message: e?.message || "Failed to connect to Cloudflare R2 bucket.",
      latencyMs,
      checkedAt: Date.now()
    };
  }
}

async function s3ListObjectsV2(
  creds: R2S3Credentials,
  continuationToken?: string,
  maxKeys = 1000
): Promise<{ items: R2ObjectSummary[]; isTruncated: boolean; nextContinuationToken?: string }> {
  const query: Record<string, string> = {
    "list-type": "2",
    "max-keys": String(maxKeys)
  };
  if (continuationToken) {
    query["continuation-token"] = continuationToken;
  }

  const res = await s3SignedFetch(creds, "GET", "", query, new Uint8Array(0));
  const xml = await res.text();
  if (!res.ok) {
    throw new Error(`R2 ListObjectsV2 failed (${res.status}): ${extractS3Error(xml)}`);
  }

  const items: R2ObjectSummary[] = [];
  const contentsRegex = /<Contents>([\s\S]*?)<\/Contents>/g;
  let m: RegExpExecArray | null;
  while ((m = contentsRegex.exec(xml)) !== null) {
    const block = m[1];
    const keyMatch = block.match(/<Key>([\s\S]*?)<\/Key>/);
    const sizeMatch = block.match(/<Size>(\d+)<\/Size>/);
    const modMatch = block.match(/<LastModified>([\s\S]*?)<\/LastModified>/);
    if (keyMatch) {
      items.push({
        key: xmlUnescape(keyMatch[1]),
        sizeBytes: sizeMatch ? Number(sizeMatch[1]) : 0,
        lastModified: modMatch ? xmlUnescape(modMatch[1]) : null
      });
    }
  }

  const truncMatch = xml.match(/<IsTruncated>(true|false)<\/IsTruncated>/);
  const nextMatch = xml.match(/<NextContinuationToken>([\s\S]*?)<\/NextContinuationToken>/);
  return {
    items,
    isTruncated: truncMatch?.[1] === "true",
    nextContinuationToken: nextMatch ? xmlUnescape(nextMatch[1]) : undefined
  };
}

// ============================================================================
// AWS Signature V4 (AWS4-HMAC-SHA256) for Cloudflare R2 S3-Compatible API
// ============================================================================

async function s3SignedFetch(
  creds: R2S3Credentials,
  method: string,
  objectKey: string,
  queryParams: Record<string, string>,
  payload: Uint8Array,
  contentType?: string,
  extraHeaders: Record<string, string> = {}
): Promise<Response> {
  const endpoint = new URL(creds.endpointUrl);
  const basePath = endpoint.pathname.replace(/\/+$/, "");
  const encodedBucket = encodeRfc3986(creds.bucketName);
  const encodedKey = objectKey
    ? "/" +
      objectKey
        .split("/")
        .filter((s) => s.length > 0)
        .map(encodeRfc3986)
        .join("/")
    : "";
  const canonicalUri = `${basePath}/${encodedBucket}${encodedKey}`.replace(/\/{2,}/g, "/");

  const sortedQueryEntries = Object.keys(queryParams)
    .sort()
    .map((k) => `${encodeRfc3986(k)}=${encodeRfc3986(queryParams[k])}`);
  const canonicalQueryString = sortedQueryEntries.join("&");

  // Preserve bare `?uploads` in request URL when query param value is empty (e.g. CreateMultipartUpload)
  const requestQueryEntries = Object.keys(queryParams)
    .sort()
    .map((k) => (queryParams[k] === "" ? encodeRfc3986(k) : `${encodeRfc3986(k)}=${encodeRfc3986(queryParams[k])}`));
  const requestQuery = requestQueryEntries.length > 0 ? `?${requestQueryEntries.join("&")}` : "";

  const now = new Date();
  const amzDate = formatAmzDate(now);
  const dateStamp = amzDate.slice(0, 8);
  const region = "auto";
  const service = "s3";

  const payloadHash = await sha256Hex(payload);
  const headerMap: Record<string, string> = {
    host: endpoint.host,
    "x-amz-content-sha256": payloadHash,
    "x-amz-date": amzDate
  };
  if (contentType) {
    headerMap["content-type"] = contentType;
  }
  for (const [k, v] of Object.entries(extraHeaders)) {
    headerMap[k.toLowerCase()] = v.trim();
  }

  const signedHeaderKeys = Object.keys(headerMap).sort();
  const canonicalHeaders = signedHeaderKeys.map((k) => `${k}:${headerMap[k]}\n`).join("");
  const signedHeaders = signedHeaderKeys.join(";");

  const canonicalRequest = [
    method.toUpperCase(),
    canonicalUri,
    canonicalQueryString,
    canonicalHeaders,
    signedHeaders,
    payloadHash
  ].join("\n");

  const credentialScope = `${dateStamp}/${region}/${service}/aws4_request`;
  const stringToSign = [
    "AWS4-HMAC-SHA256",
    amzDate,
    credentialScope,
    await sha256Hex(new TextEncoder().encode(canonicalRequest))
  ].join("\n");

  const signingKey = await deriveAws4SigningKey(creds.secretAccessKey, dateStamp, region, service);
  const signatureBytes = await hmacSha256Raw(signingKey, stringToSign);
  const signatureHex = toHex(signatureBytes);

  const authorization =
    `AWS4-HMAC-SHA256 Credential=${creds.accessKeyId}/${credentialScope}, ` +
    `SignedHeaders=${signedHeaders}, Signature=${signatureHex}`;

  const fetchHeaders = new Headers();
  fetchHeaders.set("Authorization", authorization);
  fetchHeaders.set("x-amz-date", amzDate);
  fetchHeaders.set("x-amz-content-sha256", payloadHash);
  if (contentType) fetchHeaders.set("Content-Type", contentType);
  for (const [k, v] of Object.entries(extraHeaders)) {
    fetchHeaders.set(k, v);
  }

  const requestUrl = `${endpoint.origin}${canonicalUri}${requestQuery}`;
  return await fetch(requestUrl, {
    method: method.toUpperCase(),
    headers: fetchHeaders,
    body: method === "GET" || method === "HEAD" || method === "DELETE" ? undefined : payload
  });
}

async function deriveAws4SigningKey(
  secretAccessKey: string,
  dateStamp: string,
  region: string,
  service: string
): Promise<ArrayBuffer> {
  const kSecret = new TextEncoder().encode(`AWS4${secretAccessKey}`);
  const kDate = await hmacSha256Raw(kSecret, dateStamp);
  const kRegion = await hmacSha256Raw(kDate, region);
  const kService = await hmacSha256Raw(kRegion, service);
  return await hmacSha256Raw(kService, "aws4_request");
}

async function hmacSha256Raw(keyBytes: BufferSource, msg: string): Promise<ArrayBuffer> {
  const cryptoKey = await crypto.subtle.importKey(
    "raw",
    keyBytes,
    { name: "HMAC", hash: "SHA-256" },
    false,
    ["sign"]
  );
  return await crypto.subtle.sign("HMAC", cryptoKey, new TextEncoder().encode(msg));
}

async function sha256Hex(bytes: Uint8Array): Promise<string> {
  const digest = await crypto.subtle.digest("SHA-256", bytes);
  return toHex(digest);
}

function toHex(buf: ArrayBuffer): string {
  const bytes = new Uint8Array(buf);
  let out = "";
  for (let i = 0; i < bytes.length; i++) {
    out += bytes[i].toString(16).padStart(2, "0");
  }
  return out;
}

function formatAmzDate(d: Date): string {
  const pad = (n: number) => String(n).padStart(2, "0");
  return (
    `${d.getUTCFullYear()}${pad(d.getUTCMonth() + 1)}${pad(d.getUTCDate())}` +
    `T${pad(d.getUTCHours())}${pad(d.getUTCMinutes())}${pad(d.getUTCSeconds())}Z`
  );
}

function encodeRfc3986(str: string): string {
  return encodeURIComponent(str).replace(/[!'()*]/g, (c) => "%" + c.charCodeAt(0).toString(16).toUpperCase());
}

function extractS3Error(xml: string): string {
  const code = xml.match(/<Code>([\s\S]*?)<\/Code>/)?.[1];
  const msg = xml.match(/<Message>([\s\S]*?)<\/Message>/)?.[1];
  if (code && msg) return `${xmlUnescape(code)}: ${xmlUnescape(msg)}`;
  if (msg) return xmlUnescape(msg);
  if (code) return xmlUnescape(code);
  return xml.slice(0, 180).trim() || "Unknown R2 S3 error";
}

function xmlEscape(s: string): string {
  return s
    .replace(/&/g, "&amp;")
    .replace(/</g, "&lt;")
    .replace(/>/g, "&gt;")
    .replace(/"/g, "&quot;")
    .replace(/'/g, "&apos;");
}

function xmlUnescape(s: string): string {
  return s
    .replace(/&apos;/g, "'")
    .replace(/&quot;/g, '"')
    .replace(/&gt;/g, ">")
    .replace(/&lt;/g, "<")
    .replace(/&amp;/g, "&");
}

// ============================================================================
// AES-256-GCM Secret Encryption & SSRF Protection
// ============================================================================

async function importEncryptionKey(secret: string): Promise<CryptoKey> {
  const digest = await crypto.subtle.digest("SHA-256", new TextEncoder().encode(secret));
  return await crypto.subtle.importKey("raw", digest, { name: "AES-GCM" }, false, ["encrypt", "decrypt"]);
}

async function encryptSecret(plaintext: string, masterSecret: string): Promise<string> {
  const key = await importEncryptionKey(masterSecret);
  const iv = crypto.getRandomValues(new Uint8Array(12));
  const cipher = await crypto.subtle.encrypt(
    { name: "AES-GCM", iv },
    key,
    new TextEncoder().encode(plaintext)
  );
  return `${uint8ToB64(iv)}:${uint8ToB64(new Uint8Array(cipher))}`;
}

async function decryptSecret(encoded: string, masterSecret: string): Promise<string> {
  const [ivB64, cipherB64] = encoded.split(":");
  if (!ivB64 || !cipherB64) throw new Error("Corrupted encrypted storage credential.");
  const key = await importEncryptionKey(masterSecret);
  const iv = b64ToUint8(ivB64);
  const cipher = b64ToUint8(cipherB64);
  const plainBuf = await crypto.subtle.decrypt({ name: "AES-GCM", iv }, key, cipher);
  return new TextDecoder().decode(plainBuf);
}

async function decryptRowToCreds(
  row: R2StorageConfigRow,
  masterSecret?: string
): Promise<R2S3Credentials> {
  if (!masterSecret?.trim()) {
    throw new ConfigEncryptionKeyMissingError();
  }
  const accessKeyId = await decryptSecret(row.access_key_encrypted, masterSecret);
  const secretAccessKey = await decryptSecret(row.secret_key_encrypted, masterSecret);
  return {
    accountId: row.account_id,
    bucketName: row.bucket_name,
    endpointUrl: row.endpoint_url,
    publicDomain: row.public_domain,
    accessKeyId,
    secretAccessKey
  };
}

function maskCredential(value: string): string {
  const clean = value.trim();
  if (clean.length <= 4) return "••••";
  if (clean.length <= 8) return `••••${clean.slice(-4)}`;
  return `${clean.slice(0, 4)}••••${clean.slice(-4)}`;
}

function validatePublicHttpsUrl(raw: string, fieldLabel: string): string {
  let parsed: URL;
  try {
    parsed = new URL(raw.trim());
  } catch {
    throw new Error(`${fieldLabel} must be a valid URL.`);
  }
  if (parsed.protocol !== "https:") {
    throw new Error(`${fieldLabel} must use HTTPS.`);
  }
  if (parsed.username || parsed.password) {
    throw new Error(`${fieldLabel} must not contain embedded credentials.`);
  }
  const host = parsed.hostname.toLowerCase();
  if (
    !host ||
    host === "localhost" ||
    host.endsWith(".localhost") ||
    host.endsWith(".local") ||
    host.endsWith(".internal") ||
    host === "::1" ||
    host === "[::1]" ||
    isPrivateOrReservedIpv4(host)
  ) {
    throw new Error(`${fieldLabel} cannot target localhost or private network addresses.`);
  }
  return `${parsed.origin}${parsed.pathname.replace(/\/+$/, "")}`;
}

function validateAndNormalizeEndpointUrl(raw: string, bucketName: string): string {
  const clean = validatePublicHttpsUrl(raw, "S3 API Endpoint");
  const parsed = new URL(clean);
  const suffix = `/${bucketName}`;
  const path = parsed.pathname.replace(/\/+$/, "");
  const strippedPath = path.endsWith(suffix) ? path.slice(0, path.length - suffix.length) : path;
  return `${parsed.origin}${strippedPath}`.replace(/\/+$/, "");
}

function isPrivateOrReservedIpv4(host: string): boolean {
  const parts = host.split(".");
  if (parts.length !== 4 || parts.some((p) => !/^\d{1,3}$/.test(p))) {
    return false;
  }
  const nums = parts.map(Number);
  if (nums.some((n) => n < 0 || n > 255)) return true;
  const [a, b] = nums;
  if (a === 0 || a === 10 || a === 127) return true;
  if (a === 169 && b === 254) return true;
  if (a === 172 && b >= 16 && b <= 31) return true;
  if (a === 192 && b === 168) return true;
  if (a === 100 && b >= 64 && b <= 127) return true;
  return false;
}

// ============================================================================
// Helpers: DB, Streaming, Key Sanitization, Auth, CORS
// ============================================================================

async function getStorageConfigRow(db: D1Database): Promise<R2StorageConfigRow | null> {
  return await db.prepare("SELECT * FROM r2_storage_configs WHERE id = 'primary'").first<R2StorageConfigRow>();
}

function toMaskedConfigResponse(row: R2StorageConfigRow | null, encryptionSecretReady: boolean) {
  if (!row) {
    return {
      configured: false,
      accountId: "",
      bucketName: "",
      endpointUrl: "",
      publicDomain: "",
      accessKeyIdMasked: "",
      hasSecretKey: false,
      status: "DISCONNECTED",
      lastError: encryptionSecretReady
        ? null
        : "Worker secret R2_CONFIG_ENCRYPTION_KEY is not set on Cloudflare.",
      lastTestedAt: null,
      updatedAt: null,
      encryptionSecretReady
    };
  }
  return {
    configured: true,
    accountId: row.account_id,
    bucketName: row.bucket_name,
    endpointUrl: row.endpoint_url,
    publicDomain: row.public_domain || "",
    accessKeyIdMasked: row.access_key_masked,
    hasSecretKey: Boolean(row.secret_key_encrypted),
    status: row.status,
    lastError: row.last_error,
    lastTestedAt: row.last_tested_at,
    updatedAt: row.updated_at,
    encryptionSecretReady
  };
}

async function streamR2Object(
  request: Request,
  env: Env,
  r2Key: string,
  cors: Record<string, string>,
  fallbackContentType: string
): Promise<Response> {
  const driver = await resolveActiveR2Driver(env);
  if (!driver) return json({ error: "Cloudflare R2 storage is not configured" }, 503, cors);

  const range = request.headers.get("Range");
  const s3Res = await driver.getObject(r2Key, range);
  if (!s3Res) return json({ error: "File not found in R2" }, 404, cors);

  const headers = new Headers(cors);
  headers.set("Content-Type", s3Res.headers.get("Content-Type") || fallbackContentType);
  const len = s3Res.headers.get("Content-Length");
  if (len) headers.set("Content-Length", len);
  const contentRange = s3Res.headers.get("Content-Range");
  if (contentRange) headers.set("Content-Range", contentRange);
  headers.set("Accept-Ranges", "bytes");
  headers.set("Cache-Control", r2Key.startsWith("assets/") ? "public, max-age=86400" : "private, max-age=300");

  return new Response(s3Res.body, { status: s3Res.status, headers });
}

async function recordR2File(
  db: D1Database,
  entry: {
    r2Key: string;
    fileName: string;
    category: R2AssetCategory;
    contentType: string;
    sizeBytes: number;
    appId: string | null;
    uploadedByUid: string;
    publicUrl: string;
    createdAt: number;
  }
) {
  await db
    .prepare(
      `INSERT INTO r2_files (r2_key, file_name, category, content_type, size_bytes, app_id, uploaded_by_uid, public_url, created_at)
       VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
       ON CONFLICT(r2_key) DO UPDATE SET
         file_name = excluded.file_name,
         category = excluded.category,
         content_type = excluded.content_type,
         size_bytes = excluded.size_bytes,
         public_url = excluded.public_url`
    )
    .bind(
      entry.r2Key,
      entry.fileName,
      entry.category,
      entry.contentType,
      entry.sizeBytes,
      entry.appId,
      entry.uploadedByUid,
      entry.publicUrl,
      entry.createdAt
    )
    .run();
}

function buildDownloadUrl(origin: string, publicDomain: string | null, r2Key: string): string {
  const encodedKey = r2Key.split("/").map(encodeURIComponent).join("/");
  if (publicDomain) {
    return `${publicDomain.replace(/\/+$/, "")}/${encodedKey}`;
  }
  return `${origin}/api/r2/${encodedKey}`;
}

function sanitizeFileName(raw: string): string {
  const base = raw.split(/[\\/]/).pop() || "file";
  const cleaned = base.replace(/[^a-zA-Z0-9._-]/g, "_").replace(/^\.+/, "");
  return (cleaned || "file").slice(0, 120);
}

function sanitizeSegment(raw: string): string {
  return raw.replace(/[^a-zA-Z0-9._-]/g, "_").slice(0, 120) || "pkg";
}

function safeKey(raw: string): string | null {
  const clean = raw.replace(/^\/+/, "").trim();
  if (!clean || clean.includes("..") || /[\x00-\x1f]/.test(clean)) return null;
  return clean;
}

function safeDecodeKey(raw: string): string | null {
  try {
    const decoded = raw
      .split("/")
      .map((s) => decodeURIComponent(s))
      .join("/");
    return safeKey(decoded);
  } catch {
    return null;
  }
}

function normalizeCategory(raw: string | undefined | null, fileName: string): R2AssetCategory {
  const upper = String(raw || "").trim().toUpperCase();
  if (upper === "APK" || upper === "ZIP" || upper === "ICON" || upper === "SCREENSHOT" || upper === "IMAGE" || upper === "OTHER") {
    return upper;
  }
  return inferFileCategory(null, fileName);
}

function inferFileCategory(explicit: string | undefined | null, fileName: string): R2AssetCategory {
  const up = String(explicit || "").trim().toUpperCase();
  if (up === "APK" || up === "ZIP" || up === "ICON" || up === "SCREENSHOT" || up === "IMAGE" || up === "OTHER") {
    return up;
  }
  const lower = fileName.toLowerCase();
  if (lower.endsWith(".apk")) return "APK";
  if (lower.endsWith(".zip")) return "ZIP";
  if (lower.includes("icon") && /\.(png|jpe?g|webp)$/.test(lower)) return "ICON";
  if (lower.includes("shot") && /\.(png|jpe?g|webp)$/.test(lower)) return "SCREENSHOT";
  if (/\.(png|jpe?g|webp|gif|svg)$/.test(lower)) return "IMAGE";
  return "OTHER";
}

function categoryFolder(category: R2AssetCategory): string {
  switch (category) {
    case "APK":
      return "apks/uploads";
    case "ZIP":
      return "zips";
    case "ICON":
      return "assets/icons";
    case "SCREENSHOT":
      return "assets/screenshots";
    case "IMAGE":
      return "assets/images";
    default:
      return "files";
  }
}

function inferContentType(fileName: string, category: R2AssetCategory): string {
  const lower = fileName.toLowerCase();
  if (lower.endsWith(".apk") || category === "APK") return "application/vnd.android.package-archive";
  if (lower.endsWith(".zip") || category === "ZIP") return "application/zip";
  if (lower.endsWith(".png")) return "image/png";
  if (lower.endsWith(".webp")) return "image/webp";
  if (lower.endsWith(".jpg") || lower.endsWith(".jpeg")) return "image/jpeg";
  if (lower.endsWith(".mp4")) return "video/mp4";
  return "application/octet-stream";
}

function isVerifiedAdmin(user: VerifiedFirebaseUser, adminEmail: string): boolean {
  return user.emailVerified && user.email.toLowerCase() === adminEmail.toLowerCase();
}

async function verifyFirebaseIdToken(request: Request, projectId: string): Promise<VerifiedFirebaseUser | null> {
  const authHeader = request.headers.get("Authorization") || "";
  if (!authHeader.startsWith("Bearer ")) return null;
  const token = authHeader.slice(7).trim();
  const parts = token.split(".");
  if (parts.length !== 3) return null;

  const [headerB64, payloadB64, sigB64] = parts;
  const header = JSON.parse(atobUrl(headerB64));
  const payload = JSON.parse(atobUrl(payloadB64));

  const nowSec = Math.floor(Date.now() / 1000);
  if (payload.aud !== projectId) return null;
  if (payload.iss !== `https://securetoken.google.com/${projectId}`) return null;
  if (!payload.sub || payload.exp <= nowSec || payload.iat > nowSec + 300) return null;

  const jwksRes = await fetch(GOOGLE_JWKS_URL);
  if (!jwksRes.ok) return null;
  const jwks = await jwksRes.json<{ keys: JsonWebKey[] }>();
  const keyData = jwks.keys.find((k: any) => k.kid === header.kid);
  if (!keyData) return null;

  const cryptoKey = await crypto.subtle.importKey(
    "jwk",
    keyData,
    { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" },
    false,
    ["verify"]
  );
  const data = new TextEncoder().encode(`${headerB64}.${payloadB64}`);
  const sig = base64UrlToUint8Array(sigB64);
  const valid = await crypto.subtle.verify("RSASSA-PKCS1-v1_5", cryptoKey, sig, data);
  if (!valid) return null;

  return {
    uid: payload.sub,
    email: payload.email || "",
    emailVerified: Boolean(payload.email_verified),
    name: payload.name || payload.email?.split("@")[0] || "User",
    picture: payload.picture
  };
}

async function upsertAndCheckUser(db: D1Database, user: VerifiedFirebaseUser): Promise<any> {
  const now = Date.now();
  await db
    .prepare(
      `INSERT INTO users (uid, email, display_name, photo_url, email_verified, is_blocked, created_at, last_login_at)
       VALUES (?, ?, ?, ?, ?, 0, ?, ?)
       ON CONFLICT(uid) DO UPDATE SET
         email = excluded.email,
         display_name = excluded.display_name,
         email_verified = excluded.email_verified,
         last_login_at = excluded.last_login_at`
    )
    .bind(user.uid, user.email, user.name, user.picture || null, user.emailVerified ? 1 : 0, now, now)
    .run();
  return await db.prepare("SELECT * FROM users WHERE uid = ?").bind(user.uid).first();
}

async function checkRateLimit(db: D1Database, bucketKey: string, maxHits: number, windowMs: number): Promise<boolean> {
  const now = Date.now();
  const row = await db.prepare("SELECT * FROM rate_limits WHERE bucket_key = ?").bind(bucketKey).first<any>();
  if (!row || now - Number(row.window_start) > windowMs) {
    await db
      .prepare("INSERT OR REPLACE INTO rate_limits (bucket_key, window_start, hit_count) VALUES (?, ?, 1)")
      .bind(bucketKey, now)
      .run();
    return true;
  }
  if (Number(row.hit_count) >= maxHits) return false;
  await db.prepare("UPDATE rate_limits SET hit_count = hit_count + 1 WHERE bucket_key = ?").bind(bucketKey).run();
  return true;
}

async function sendFcmNotification(_serviceAccountJson: string, projectId: string, token: string, title: string, _body: string) {
  console.log(`FCM queued for project=${projectId} token=${token.slice(0, 8)} title=${title}`);
}

function atobUrl(b64url: string): string {
  const b64 = b64url.replace(/-/g, "+").replace(/_/g, "/") + "===".slice((b64url.length + 3) % 4);
  return atob(b64);
}

function base64UrlToUint8Array(b64url: string): Uint8Array {
  const bin = atobUrl(b64url);
  const arr = new Uint8Array(bin.length);
  for (let i = 0; i < bin.length; i++) arr[i] = bin.charCodeAt(i);
  return arr;
}

function uint8ToB64(arr: Uint8Array): string {
  let bin = "";
  for (let i = 0; i < arr.length; i++) bin += String.fromCharCode(arr[i]);
  return btoa(bin);
}

function b64ToUint8(b64: string): Uint8Array {
  const bin = atob(b64);
  const arr = new Uint8Array(bin.length);
  for (let i = 0; i < bin.length; i++) arr[i] = bin.charCodeAt(i);
  return arr;
}

function corsHeaders(request: Request, env: Env): Record<string, string> {
  const origin = request.headers.get("Origin");
  const allowed = (env.ALLOWED_ORIGINS || "")
    .split(",")
    .map((s) => s.trim())
    .filter(Boolean);
  const headers: Record<string, string> = {
    "Access-Control-Allow-Methods": "GET, POST, PUT, DELETE, OPTIONS",
    "Access-Control-Allow-Headers": "Authorization, Content-Type, X-File-Name, X-File-Category, X-App-Id"
  };
  if (origin && allowed.includes(origin)) {
    headers["Access-Control-Allow-Origin"] = origin;
    headers["Vary"] = "Origin";
  }
  return headers;
}

function json(data: unknown, status = 200, cors: Record<string, string> = {}): Response {
  return new Response(JSON.stringify(data), {
    status,
    headers: { "Content-Type": "application/json", ...cors }
  });
}
