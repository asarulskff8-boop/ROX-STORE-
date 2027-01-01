# Sweet App Backend Setup (Cloudflare Workers + D1 + R2 S3 API + Firebase)

## 1. Create Cloudflare D1 & R2 Resources
1. Install dependencies / login to Cloudflare:
   ```bash
   cd backend
   npx wrangler login
   ```
2. Create the D1 database and R2 bucket:
   ```bash
   npx wrangler d1 create store3d_db
   npx wrangler r2 bucket create store3d-apks
   ```
3. Copy the returned `database_id` into `backend/wrangler.toml`, verify `FIREBASE_PROJECT_ID = "gen-lang-client-0048258181"`, and apply the D1 schema:
   ```bash
   npx wrangler d1 execute store3d_db --remote --file=./schema.sql
   ```

## 2. Configure Server-Side Encryption Secret & Deploy Worker
Generate a strong random 32+ character encryption key (`R2_CONFIG_ENCRYPTION_KEY`) used to encrypt your Cloudflare R2 Access Key ID and Secret Access Key with AES-256-GCM inside D1:
```bash
npx wrangler secret put R2_CONFIG_ENCRYPTION_KEY
# Optional for push notifications:
npx wrangler secret put FCM_SERVICE_ACCOUNT_JSON
npx wrangler deploy
```
Copy your deployed Worker HTTPS URL (for example: `https://store3d-api.<your-subdomain>.workers.dev`).

## 3. Generate Cloudflare R2 S3 API Credentials
1. Open the **Cloudflare Dashboard** → **R2 Object Storage** → **Manage R2 API Tokens**.
2. Click **Create API token** with **Object Read & Write** permissions for your bucket (or all R2 buckets).
3. Copy these values (never hardcode them in Android source code):
   - **Cloudflare Account ID** (shown on R2 Overview right sidebar)
   - **R2 Bucket Name** (e.g., `store3d-apks`)
   - **Access Key ID**
   - **Secret Access Key**
   - **S3 API Endpoint**: `https://<ACCOUNT_ID>.r2.cloudflarestorage.com`
   - **Optional Public Download Domain**: your connected R2 custom domain or `pub-*.r2.dev` domain if public bucket access is enabled.

## 4. Connect R2 Inside Sweet App Admin Dashboard
1. Sign into **Sweet App** as the verified administrator (`asarulsk8695@gmail.com`).
2. Open **Profile** → **Admin Dashboard** → **Cloud Storage** tab.
3. Paste your **Worker HTTPS URL**, **Account ID**, **Bucket Name**, **Access Key ID**, **Secret Access Key**, **S3 API Endpoint**, and optional **Public Download Domain**.
4. Tap **Save Configuration**. The backend encrypts your keys with AES-256-GCM, verifies bucket access live, and displays **Connected** alongside real-time storage usage and file management.
