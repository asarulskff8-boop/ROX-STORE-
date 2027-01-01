package com.example.data.repository

import android.content.Context
import android.net.Uri
import android.util.Log
import com.example.data.ai.AiSearchRepository
import com.example.data.auth.ADMIN_EMAIL
import com.example.data.auth.AuthRepository
import com.example.data.local.AppEntity
import com.example.data.local.BannerEntity
import com.example.data.local.CategoryEntity
import com.example.data.local.DeveloperEntity
import com.example.data.local.DownloadRecordEntity
import com.example.data.local.NotificationEntity
import com.example.data.local.PreferencesManager
import com.example.data.local.ReportEntity
import com.example.data.local.ReviewEntity
import com.example.data.local.StoreDao
import com.example.data.local.UploadCheckpointEntity
import com.example.data.local.WishlistEntity
import android.provider.OpenableColumns
import com.example.data.remote.CloudflareApiService
import com.example.data.remote.FirebaseStorageSync
import com.example.data.remote.FirestoreStoreSync
import com.example.data.remote.MultipartInitRequest
import com.example.data.remote.R2ConfigDto
import com.example.data.remote.R2ConnectionTestDto
import com.example.data.remote.R2FileItemDto
import com.example.data.remote.R2StorageStatsDto
import com.example.data.remote.RejectAppRequest
import com.example.data.remote.SaveR2ConfigRequest
import com.example.data.remote.TestR2ConfigRequest
import com.example.model.AdminDashboardStats
import com.example.model.AiSecurityCheckResult
import com.example.model.ApkMetadata
import com.example.model.AppCategory
import com.example.model.AppReport
import com.example.model.AppReview
import com.example.model.AppStatus
import com.example.model.BannerItem
import com.example.model.CloudStorageConfig
import com.example.model.CloudStorageFileItem
import com.example.model.CloudStorageStats
import com.example.model.CloudStorageTestResult
import com.example.model.DailyMetricPoint
import com.example.model.DeveloperProfile
import com.example.model.DownloadStatus
import com.example.model.DownloadTaskState
import com.example.model.R2AssetCategory
import com.example.model.R2ConnectionStatus
import com.example.model.ScanStatus
import com.example.model.StoreApp
import com.example.model.StoreNotification
import com.example.model.UploadStatus
import com.example.model.UploadTaskState
import com.example.model.UserProfile
import com.example.notifications.NotificationHelper
import org.json.JSONObject
import com.example.util.ApkAnalyzer
import com.example.util.MediaImageHelper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.TimeUnit

class StoreRepository(
    private val context: Context,
    private val dao: StoreDao,
    private val prefs: PreferencesManager,
    private val authRepo: AuthRepository,
    private val firestoreSync: FirestoreStoreSync,
    private val aiSearchRepo: AiSearchRepository
) {
    private val repoScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val storageSync = FirebaseStorageSync(context)

    fun startCloudSync(user: UserProfile) = firestoreSync.startListenersForUser(user)
    fun stopCloudSync() = firestoreSync.stopAllListeners()
    val isInitialCatalogSynced: StateFlow<Boolean> = firestoreSync.isInitialCatalogSynced
    val catalogSyncError: StateFlow<String?> = firestoreSync.catalogSyncError
    suspend fun refreshCatalogFromCloud() = firestoreSync.refreshPublishedCatalogNow()
    suspend fun fetchAppFromCloud(appId: String) = firestoreSync.fetchAppById(appId)
    val customStoreLogoPath: Flow<String> = prefs.customStoreLogoPath

    suspend fun updateCustomStoreLogo(adminUser: UserProfile, logoPayload: String) {
        requireAdmin(adminUser)
        val trimmed = logoPayload.trim()
        firestoreSync.saveStoreBranding(trimmed)
        prefs.saveCustomStoreLogoPath(trimmed)
    }

    suspend fun resetCustomStoreLogo(adminUser: UserProfile) {
        requireAdmin(adminUser)
        firestoreSync.saveStoreBranding("")
        prefs.clearCustomStoreLogoPath()
    }

    suspend fun syncWorkerBaseUrl(adminUser: UserProfile, url: String) {
        requireAdmin(adminUser)
        firestoreSync.saveWorkerUrlConfig(url)
        prefs.setWorkerBaseUrl(url)
    }

    suspend fun syncAdminAiConfig(user: UserProfile, useCustomApi: Boolean, apiKey: String, modelName: String) {
        if (!user.isAdmin) return
        firestoreSync.saveAdminAiConfig(useCustomApi, apiKey, modelName)
    }

    suspend fun updateUserProfilePhoto(user: UserProfile, photoPayload: String?): UserProfile? =
        authRepo.updateCustomProfilePhoto(user.uid, photoPayload)

    private val _downloads = MutableStateFlow<Map<String, DownloadTaskState>>(emptyMap())
    val downloads: StateFlow<Map<String, DownloadTaskState>> = _downloads.asStateFlow()

    private val _uploadState = MutableStateFlow(UploadTaskState())
    val uploadState: StateFlow<UploadTaskState> = _uploadState.asStateFlow()

    private val activeDownloadJobs = mutableMapOf<String, Job>()
    private var activeUploadJob: Job? = null

    private val storeMediaDir: File
        get() = File(context.filesDir, "store_media").apply {
            if (exists() && !isDirectory) delete()
            if (!exists()) mkdirs()
        }

    private val storeApkDir: File
        get() = File(context.filesDir, "apks").apply {
            if (exists() && !isDirectory) delete()
            if (!exists()) mkdirs()
        }

    suspend fun ensureStoreTaxonomySeeded() {
        if (dao.countCategories() == 0) {
            dao.upsertCategories(
                listOf(
                    CategoryEntity("cat_action", "Action", "অ্যাকশন", true, "sports_esports"),
                    CategoryEntity("cat_puzzle", "Puzzle", "পাজল", true, "extension"),
                    CategoryEntity("cat_arcade", "Arcade", "আর্কেড", true, "videogame_asset"),
                    CategoryEntity("cat_strategy", "Strategy", "কৌশল", true, "psychology"),
                    CategoryEntity("cat_racing", "Racing", "রেসিং", true, "directions_car"),
                    CategoryEntity("cat_tools", "Tools", "টুলস", false, "build"),
                    CategoryEntity("cat_productivity", "Productivity", "প্রোডাক্টিভিটি", false, "bolt"),
                    CategoryEntity("cat_social", "Social", "সোশ্যাল", false, "forum"),
                    CategoryEntity("cat_education", "Education", "শিক্ষা", false, "school"),
                    CategoryEntity("cat_finance", "Finance", "ফাইন্যান্স", false, "account_balance_wallet")
                )
            )
        }
        if (dao.countBanners() == 0) {
            dao.upsertBanners(
                listOf(
                    BannerEntity(
                        id = "banner_games_3d",
                        titleEn = "Next-Gen Games",
                        titleBn = "সেরা গেমস",
                        subtitleEn = "Verified APKs • Fast installs",
                        subtitleBn = "যাচাইকৃত APK • দ্রুত ইনস্টল",
                        badgeEn = "GAMES",
                        badgeBn = "গেমস",
                        drawableKey = "img_banner_games",
                        targetAppId = null,
                        active = true
                    ),
                    BannerEntity(
                        id = "banner_apps_3d",
                        titleEn = "Explore ROX STORE",
                        titleBn = "ROX STORE এক্সপ্লোর",
                        subtitleEn = "Smart search & ROX AI built in",
                        subtitleBn = "স্মার্ট সার্চ ও ROX AI সহ",
                        badgeEn = "ROX AI",
                        badgeBn = "ROX AI",
                        drawableKey = "img_banner_apps",
                        targetAppId = null,
                        active = true
                    ),
                    BannerEntity(
                        id = "banner_creator_3d",
                        titleEn = "Publish Forever",
                        titleBn = "স্থায়ীভাবে পাবলিশ",
                        subtitleEn = "Auto-scaling R2 cloud • Up to 25 GB",
                        subtitleBn = "অটো-স্কেলিং R2 ক্লাউড • ২৫ জিবি",
                        badgeEn = "R2 CLOUD",
                        badgeBn = "R2 ক্লাউড",
                        drawableKey = "img_banner_creator",
                        targetAppId = null,
                        active = true
                    )
                )
            )
        }
    }

    fun observePublishedApps(): Flow<List<StoreApp>> =
        dao.observePublishedApps().map { list -> list.map { it.toDomain() } }

    fun observeAllApps(): Flow<List<StoreApp>> =
        dao.observeAllApps().map { list -> list.map { it.toDomain() } }

    fun observePendingApps(): Flow<List<StoreApp>> =
        dao.observePendingApps().map { list -> list.map { it.toDomain() } }

    fun observeDeveloperApps(developerId: String): Flow<List<StoreApp>> =
        dao.observeDeveloperApps(developerId).map { list -> list.map { it.toDomain() } }

    fun observeAppById(appId: String): Flow<StoreApp?> =
        dao.observeAppById(appId).map { it?.toDomain() }

    fun observeCategories(): Flow<List<AppCategory>> =
        dao.observeCategories().map { list -> list.map { it.toDomain() } }

    fun observeActiveBanners(): Flow<List<BannerItem>> =
        dao.observeActiveBanners().map { list -> list.map { it.toDomain() } }

    fun observeAllBanners(): Flow<List<BannerItem>> =
        dao.observeAllBanners().map { list -> list.map { it.toDomain() } }

    fun observeDeveloperProfile(userId: String): Flow<DeveloperProfile?> =
        dao.observeDeveloper(userId).map { it?.toDomain() }

    fun observeAllDevelopers(): Flow<List<DeveloperProfile>> =
        dao.observeAllDevelopers().map { list -> list.map { it.toDomain() } }

    fun observeReviews(appId: String): Flow<List<AppReview>> =
        dao.observeReviews(appId).map { list -> list.map { it.toDomain() } }

    fun observeWishlistIds(userId: String): Flow<Set<String>> =
        dao.observeWishlistIds(userId).map { it.toSet() }

    fun observeUserDownloadedApps(userId: String): Flow<List<StoreApp>> =
        combine(dao.observeUserDownloads(userId), dao.observePublishedApps()) { records, apps ->
            val appMap = apps.associateBy { it.id }
            records.mapNotNull { rec -> appMap[rec.appId]?.toDomain() }
        }

    fun observeNotifications(userId: String): Flow<List<StoreNotification>> =
        dao.observeNotifications(userId).map { list -> list.map { it.toDomain() } }

    fun observeUnreadNotificationCount(userId: String): Flow<Int> =
        dao.observeUnreadNotificationCount(userId)

    suspend fun markAllNotificationsRead(userId: String) {
        dao.markAllNotificationsRead(userId)
    }

    suspend fun toggleWishlist(userId: String, appId: String, currentlySaved: Boolean) {
        if (currentlySaved) {
            dao.removeFromWishlist(userId, appId)
        } else {
            dao.addToWishlist(WishlistEntity(userId, appId, System.currentTimeMillis()))
        }
        firestoreSync.setWishlist(userId, appId, !currentlySaved)
    }

    suspend fun registerDeveloperProfile(
        userId: String,
        mobileNumber: String,
        fullName: String,
        dateOfBirth: String,
        address: String,
        privacyAccepted: Boolean
    ): Result<DeveloperProfile> = withContext(Dispatchers.IO) {
        if (mobileNumber.trim().length < 7) {
            return@withContext Result.failure(IllegalArgumentException("Enter a valid mobile number."))
        }
        if (fullName.trim().length < 2) {
            return@withContext Result.failure(IllegalArgumentException("Enter your full legal name."))
        }
        if (dateOfBirth.trim().length < 6) {
            return@withContext Result.failure(IllegalArgumentException("Enter your date of birth (YYYY-MM-DD)."))
        }
        if (address.trim().length < 6) {
            return@withContext Result.failure(IllegalArgumentException("Enter your complete address."))
        }
        if (!privacyAccepted) {
            return@withContext Result.failure(IllegalArgumentException("Privacy policy consent is required."))
        }

        val now = System.currentTimeMillis()
        val existing = dao.getDeveloper(userId)
        val entity = DeveloperEntity(
            userId = userId,
            mobileNumber = mobileNumber.trim(),
            fullName = fullName.trim(),
            dateOfBirth = dateOfBirth.trim(),
            address = address.trim(),
            privacyAccepted = true,
            createdAt = existing?.createdAt ?: now,
            updatedAt = now
        )
        return@withContext try {
            firestoreSync.saveDeveloperProfile(entity)
            dao.upsertDeveloper(entity)
            Result.success(entity.toDomain())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun persistUriToStoreMedia(uri: Uri, prefix: String): String? {
        return try {
            val outFile = File(storeMediaDir, "${prefix}_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}")
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(outFile).use { output ->
                    input.copyTo(output)
                }
            } ?: return null
            outFile.absolutePath
        } catch (_: Exception) {
            null
        }
    }

    suspend fun inspectApkForUpload(uri: Uri): Result<Pair<File, ApkMetadata>> = withContext(Dispatchers.IO) {
        val stagingDir = File(context.filesDir, "upload_staging").apply {
            if (exists() && !isDirectory) delete()
            if (!exists()) mkdirs()
        }
        ApkAnalyzer.inspectUri(context, uri, stagingDir)
    }

    suspend fun startOrResumeUpload(
        currentUser: UserProfile,
        stagedApkFile: File,
        apkMetadata: ApkMetadata,
        appName: String,
        developerName: String,
        shortDesc: String,
        fullDesc: String,
        whatsNew: String,
        isGame: Boolean,
        categoryId: String,
        iconPath: String,
        screenshotPaths: List<String>,
        videoPath: String?,
        existingAppId: String? = null,
        externalApkUrl: String? = null
    ): Result<StoreApp> = withContext(Dispatchers.IO) {
        val uploadId = "up_${apkMetadata.packageName}_${apkMetadata.versionCode}"
        try {
            if (currentUser.isBlocked) {
                return@withContext Result.failure(IllegalStateException("Your account is blocked from uploading."))
            }
            if (screenshotPaths.size < 2) {
                return@withContext Result.failure(IllegalArgumentException("At least 2 screenshots are required."))
            }
            val developerProfile = dao.getDeveloper(currentUser.uid)
            val finalDevName = developerName.trim()
                .ifBlank { developerProfile?.fullName?.takeIf { it.isNotBlank() } ?: currentUser.displayName }
            if (finalDevName.length < 2) {
                return@withContext Result.failure(IllegalArgumentException("Developer / Studio name is required."))
            }
            val existingByPackage = firestoreSync.findAppByPackageName(apkMetadata.packageName)
                ?: dao.getAppByPackageName(apkMetadata.packageName)
            if (existingByPackage != null) {
                if (existingByPackage.developerId != currentUser.uid && !currentUser.isAdmin) {
                    return@withContext Result.failure(
                        IllegalStateException("Package ${apkMetadata.packageName} belongs to another developer.")
                    )
                }
                if (!currentUser.isAdmin && !existingByPackage.signatureHash.equals(apkMetadata.signatureHash, ignoreCase = true)) {
                    return@withContext Result.failure(
                        IllegalStateException("APK signing certificate mismatch! Updates must keep the exact same package name and signature.")
                    )
                }
            }

            val appId = existingByPackage?.id ?: existingAppId ?: "app_${UUID.randomUUID().toString().take(10)}"
            val destApkFile = File(storeApkDir, "${apkMetadata.packageName}_v${apkMetadata.versionCode}.apk")
            destApkFile.parentFile?.let { dir ->
                if (dir.exists() && !dir.isDirectory) dir.delete()
                if (!dir.exists()) dir.mkdirs()
            }

            val resolvedSourceFile = when {
                stagedApkFile.exists() && stagedApkFile.length() > 0L -> stagedApkFile
                destApkFile.exists() && destApkFile.length() > 0L -> destApkFile
                else -> return@withContext Result.failure(
                    IllegalArgumentException("APK file not found. Please select the APK file again.")
                )
            }

            val totalBytes = resolvedSourceFile.length().coerceAtLeast(1L)
            val blobChunkSize = FirestoreStoreSync.CLOUD_BLOB_CHUNK_BYTES
            val totalParts = ((totalBytes + blobChunkSize - 1) / blobChunkSize).toInt().coerceAtLeast(1)

            val baseUrl = prefs.workerBaseUrl.first()
            val remoteApi = CloudflareApiService.create(baseUrl)
            val idToken = authRepo.getFirebaseIdToken()
            val maxBuiltInApkBytes = 155L * 1024L * 1024L
            val normalizedExternalApk = externalApkUrl?.trim()?.takeIf {
                it.startsWith("https://", ignoreCase = true) || it.startsWith("http://", ignoreCase = true)
            }

            _uploadState.value = UploadTaskState(
                uploadId = uploadId,
                status = UploadStatus.UPLOADING,
                progress = 0.02f,
                uploadedBytes = 0L,
                totalBytes = totalBytes,
                currentPart = 0,
                totalParts = totalParts
            )
            NotificationHelper.showProgressNotification(
                context = context,
                channelId = NotificationHelper.CHANNEL_UPLOADS,
                notificationId = NotificationHelper.uploadProgressId(uploadId),
                title = "Uploading $appName",
                subtitle = "2% • Starting fast cloud transfer…",
                progressPercent = 2,
                ongoing = true,
                iconPath = iconPath
            )

            if (resolvedSourceFile.absolutePath != destApkFile.absolutePath) {
                if (destApkFile.exists()) destApkFile.delete()
                FileInputStream(resolvedSourceFile).use { input ->
                    FileOutputStream(destApkFile, false).use { output ->
                        val copyBuf = ByteArray(64 * 1024)
                        while (true) {
                            val read = input.read(copyBuf)
                            if (read <= 0) break
                            output.write(copyBuf, 0, read)
                        }
                    }
                }
            }

            val verifiedSha = ApkAnalyzer.computeSha256(destApkFile)
            if (!verifiedSha.equals(apkMetadata.sha256, ignoreCase = true)) {
                return@withContext Result.failure(
                    IllegalStateException("SHA-256 verification failed. Please re-select the APK file.")
                )
            }

            val ownerDeveloperId = existingByPackage?.developerId ?: currentUser.uid
            var useR2Edge = remoteApi != null && idToken != null && normalizedExternalApk == null
            var usedR2Storage = false
            var usedFirebaseStorage = false
            var cloudApkPath = ""
            val cloudStartMs = System.currentTimeMillis()

            if (normalizedExternalApk != null) {
                cloudApkPath = normalizedExternalApk.take(2048)
                _uploadState.value = UploadTaskState(
                    uploadId = uploadId,
                    status = UploadStatus.UPLOADING,
                    progress = 0.90f,
                    uploadedBytes = totalBytes,
                    totalBytes = totalBytes,
                    currentPart = totalParts,
                    totalParts = totalParts
                )
            }

            if (cloudApkPath.isBlank() && useR2Edge && remoteApi != null && idToken != null) {
                try {
                    val initResp = remoteApi.initMultipartUpload(
                        bearerToken = "Bearer $idToken",
                        body = MultipartInitRequest(
                            packageName = apkMetadata.packageName,
                            fileName = destApkFile.name,
                            totalBytes = totalBytes,
                            sha256 = verifiedSha,
                            signatureHash = apkMetadata.signatureHash,
                            versionCode = apkMetadata.versionCode
                        )
                    )
                    val remoteUploadId = initResp.uploadId
                    val r2ChunkSize = initResp.chunkSize.coerceIn(256 * 1024, 5 * 1024 * 1024)
                    val r2TotalParts = ((totalBytes + r2ChunkSize - 1) / r2ChunkSize).toInt().coerceAtLeast(1)
                    var r2Uploaded = 0L
                    FileInputStream(destApkFile).use { input ->
                        val buf = ByteArray(r2ChunkSize)
                        for (part in 1..r2TotalParts) {
                            while (_uploadState.value.status == UploadStatus.PAUSED) {
                                delay(200)
                            }
                            if (_uploadState.value.status == UploadStatus.IDLE) {
                                throw CancellationException("Upload cancelled")
                            }
                            val bytesRead = input.read(buf)
                            if (bytesRead <= 0) break
                            val body = buf.copyOf(bytesRead)
                                .toRequestBody("application/octet-stream".toMediaType())
                            val partResp = remoteApi.uploadPart("Bearer $idToken", remoteUploadId, part, body)
                            if (!partResp.isSuccessful) {
                                throw IllegalStateException("R2 part $part failed: HTTP ${partResp.code()}")
                            }
                            r2Uploaded += bytesRead
                            val elapsed = (System.currentTimeMillis() - cloudStartMs).coerceAtLeast(1L)
                            val speed = (r2Uploaded * 1000L) / elapsed
                            val rem = (totalBytes - r2Uploaded).coerceAtLeast(0L)
                            val eta = if (speed > 0) rem / speed else 0L
                            val pct = (0.02f + 0.88f * (r2Uploaded.toFloat() / totalBytes.toFloat())).coerceIn(0.02f, 0.90f)
                            _uploadState.value = UploadTaskState(
                                uploadId = uploadId,
                                status = UploadStatus.UPLOADING,
                                progress = pct,
                                speedBytesPerSec = speed,
                                etaSeconds = eta,
                                uploadedBytes = r2Uploaded,
                                totalBytes = totalBytes,
                                currentPart = part,
                                totalParts = r2TotalParts
                            )
                            NotificationHelper.showProgressNotification(
                                context = context,
                                channelId = NotificationHelper.CHANNEL_UPLOADS,
                                notificationId = NotificationHelper.uploadProgressId(uploadId),
                                title = "Uploading $appName",
                                subtitle = "${(pct * 100).toInt()}% • Part $part/$r2TotalParts",
                                progressPercent = (pct * 100).toInt(),
                                ongoing = true,
                                iconPath = iconPath
                            )
                        }
                    }
                    val completeResp = remoteApi.completeMultipartUpload("Bearer $idToken", remoteUploadId)
                    if (!completeResp.isSuccessful) {
                        throw IllegalStateException("R2 complete failed: HTTP ${completeResp.code()}")
                    }
                    cloudApkPath = completeResp.body()?.get("downloadUrl")
                        ?.takeIf { it.startsWith("https://", ignoreCase = true) }
                        ?: "${baseUrl.trim().trimEnd('/')}/api/apps/$appId/apk"
                    usedR2Storage = true
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w("StoreRepo", "R2 Worker upload failed, trying Firebase Storage / built-in cloud: ${e.message}")
                    useR2Edge = false
                }
            }

            if (cloudApkPath.isBlank()) {
                val storageUrl = runCatching {
                    storageSync.uploadFileResumable(
                        objectPath = "apps/$appId/apk_v${apkMetadata.versionCode}.apk",
                        contentType = "application/vnd.android.package-archive",
                        file = destApkFile,
                        isPaused = { _uploadState.value.status == UploadStatus.PAUSED },
                        isCancelled = { _uploadState.value.status == UploadStatus.IDLE }
                    ) { upBytes, totBytes, part, parts ->
                        val elapsed = (System.currentTimeMillis() - cloudStartMs).coerceAtLeast(1L)
                        val speed = (upBytes * 1000L) / elapsed
                        val rem = (totBytes - upBytes).coerceAtLeast(0L)
                        val eta = if (speed > 0) rem / speed else 0L
                        val rawPct = (0.02f + 0.90f * (upBytes.toFloat() / totBytes.toFloat())).coerceIn(0.02f, 0.92f)
                        _uploadState.update { cur ->
                            UploadTaskState(
                                uploadId = uploadId,
                                status = UploadStatus.UPLOADING,
                                progress = maxOf(cur.progress, rawPct),
                                speedBytesPerSec = speed,
                                etaSeconds = eta,
                                uploadedBytes = maxOf(cur.uploadedBytes, upBytes),
                                totalBytes = totBytes,
                                currentPart = maxOf(cur.currentPart, part),
                                totalParts = parts
                            )
                        }
                        NotificationHelper.showProgressNotification(
                            context = context,
                            channelId = NotificationHelper.CHANNEL_UPLOADS,
                            notificationId = NotificationHelper.uploadProgressId(uploadId),
                            title = "Uploading $appName",
                            subtitle = "${(rawPct * 100).toInt()}% • Part $part/$parts",
                            progressPercent = (rawPct * 100).toInt(),
                            ongoing = true,
                            iconPath = iconPath
                        )
                    }
                }.onFailure {
                    if (it is CancellationException) throw it
                    Log.w("StoreRepo", "Firebase Storage upload skipped: ${it.message}")
                }.getOrNull()

                if (!storageUrl.isNullOrBlank()) {
                    cloudApkPath = storageUrl
                    usedFirebaseStorage = true
                }
            }

            if (cloudApkPath.isBlank()) {
                if (totalBytes > maxBuiltInApkBytes) {
                    throw IllegalArgumentException(
                        "APK exceeds 155 MB database fallback limit. Enable Firebase Storage, configure Cloudflare R2 Worker in Admin Dashboard, or provide a Direct APK HTTPS link."
                    )
                }
                firestoreSync.uploadBlobChunks(
                    appId = appId,
                    developerId = ownerDeveloperId,
                    blobType = "apk",
                    file = destApkFile,
                    sha256 = verifiedSha,
                    checkpointId = uploadId,
                    isPaused = { _uploadState.value.status == UploadStatus.PAUSED },
                    isCancelled = { _uploadState.value.status == UploadStatus.IDLE }
                ) { upBytes, totBytes, part, parts ->
                    val elapsed = (System.currentTimeMillis() - cloudStartMs).coerceAtLeast(1L)
                    val speed = (upBytes * 1000L) / elapsed
                    val rem = (totBytes - upBytes).coerceAtLeast(0L)
                    val eta = if (speed > 0) rem / speed else 0L
                    val rawPct = (0.02f + 0.90f * (upBytes.toFloat() / totBytes.toFloat())).coerceIn(0.02f, 0.92f)
                    var appliedPct = rawPct
                    _uploadState.update { cur ->
                        val nextProg = maxOf(cur.progress, rawPct)
                        appliedPct = nextProg
                        UploadTaskState(
                            uploadId = uploadId,
                            status = UploadStatus.UPLOADING,
                            progress = nextProg,
                            speedBytesPerSec = speed,
                            etaSeconds = eta,
                            uploadedBytes = maxOf(cur.uploadedBytes, upBytes),
                            totalBytes = totBytes,
                            currentPart = maxOf(cur.currentPart, part),
                            totalParts = parts
                        )
                    }
                    NotificationHelper.showProgressNotification(
                        context = context,
                        channelId = NotificationHelper.CHANNEL_UPLOADS,
                        notificationId = NotificationHelper.uploadProgressId(uploadId),
                        title = "Uploading $appName",
                        subtitle = "${(appliedPct * 100).toInt()}% • Part $part/$parts",
                        progressPercent = (appliedPct * 100).toInt(),
                        ongoing = true,
                        iconPath = iconPath
                    )
                }
                cloudApkPath = "firestore://blob/apk"
            }

            // Encode icon and screenshots into compact cloud-synced data URIs (or upload to Firebase Storage if active)
            var cloudIconPath = MediaImageHelper.encodePathToCloudDataUri(
                pathOrUri = iconPath,
                maxDimension = 512,
                maxPayloadBytes = 90_000,
                context = context
            )
            val isIconCloudReady = cloudIconPath.startsWith("data:image", true) ||
                cloudIconPath.startsWith("http://", true) ||
                cloudIconPath.startsWith("https://", true)
            if (!isIconCloudReady) {
                val reExtracted = runCatching {
                    ApkAnalyzer.inspectFile(context, destApkFile, verifiedSha, storeMediaDir).extractedIconPath
                }.getOrNull()
                if (!reExtracted.isNullOrBlank()) {
                    cloudIconPath = MediaImageHelper.encodePathToCloudDataUri(
                        pathOrUri = reExtracted,
                        maxDimension = 512,
                        maxPayloadBytes = 90_000,
                        context = context
                    )
                }
            }
            if ((usedR2Storage || usedFirebaseStorage) && cloudIconPath.startsWith("data:image", true)) {
                val rawIconBytes = runCatching {
                    val b64 = cloudIconPath.substringAfter("base64,", "")
                    if (b64.isNotBlank()) android.util.Base64.decode(b64, android.util.Base64.DEFAULT) else null
                }.getOrNull()
                if (rawIconBytes != null && rawIconBytes.isNotEmpty()) {
                    var r2IconUrl: String? = null
                    if (usedR2Storage && remoteApi != null && idToken != null) {
                        r2IconUrl = runCatching {
                            val resp = remoteApi.uploadAppAsset(
                                bearerToken = "Bearer $idToken",
                                fileName = "${apkMetadata.packageName}_icon.jpg",
                                category = R2AssetCategory.ICON.wireName,
                                appId = appId,
                                body = rawIconBytes.toRequestBody("image/jpeg".toMediaType())
                            )
                            resp.body()?.downloadUrl?.takeIf { it.startsWith("https://", true) }
                        }.getOrNull()
                    }
                    if (!r2IconUrl.isNullOrBlank()) {
                        cloudIconPath = r2IconUrl
                    } else if (usedFirebaseStorage) {
                        storageSync.uploadSmallBytes("apps/$appId/icon.jpg", "image/jpeg", rawIconBytes)
                            ?.let { cloudIconPath = it }
                    }
                }
            }

            val clampedShots = screenshotPaths.take(10)
            val shotBudget = (460_000 / clampedShots.size.coerceAtLeast(1)).coerceIn(32_000, 85_000)
            val cloudScreenshots = clampedShots.mapIndexed { sIdx, shot ->
                val encodedShot = MediaImageHelper.encodePathToCloudDataUri(
                    pathOrUri = shot,
                    maxDimension = 720,
                    maxPayloadBytes = shotBudget,
                    context = context
                )
                if ((usedR2Storage || usedFirebaseStorage) && encodedShot.startsWith("data:image", true)) {
                    val rawShotBytes = runCatching {
                        val b64 = encodedShot.substringAfter("base64,", "")
                        if (b64.isNotBlank()) android.util.Base64.decode(b64, android.util.Base64.DEFAULT) else null
                    }.getOrNull()
                    if (rawShotBytes != null && rawShotBytes.isNotEmpty()) {
                        var r2ShotUrl: String? = null
                        if (usedR2Storage && remoteApi != null && idToken != null) {
                            r2ShotUrl = runCatching {
                                val resp = remoteApi.uploadAppAsset(
                                    bearerToken = "Bearer $idToken",
                                    fileName = "${apkMetadata.packageName}_shot_$sIdx.jpg",
                                    category = R2AssetCategory.SCREENSHOT.wireName,
                                    appId = appId,
                                    body = rawShotBytes.toRequestBody("image/jpeg".toMediaType())
                                )
                                resp.body()?.downloadUrl?.takeIf { it.startsWith("https://", true) }
                            }.getOrNull()
                        }
                        when {
                            !r2ShotUrl.isNullOrBlank() -> r2ShotUrl
                            usedFirebaseStorage -> storageSync.uploadSmallBytes("apps/$appId/shot_$sIdx.jpg", "image/jpeg", rawShotBytes) ?: encodedShot
                            else -> encodedShot
                        }
                    } else encodedShot
                } else {
                    encodedShot
                }
            }.filter {
                it.startsWith("data:image", true) ||
                    it.startsWith("http://", true) ||
                    it.startsWith("https://", true)
            }
            if (cloudScreenshots.size < 2) {
                throw IllegalArgumentException("Could not read screenshots for cloud storage. Please re-select at least 2 screenshots.")
            }

            // Persist optional promo video (YouTube/HTTP URL, Cloudflare R2, Firebase Storage, or Firestore chunked MP4)
            var localVideoCache: File? = null
            val normalizedVideo = MediaImageHelper.normalizeVideoUrlOrPath(videoPath)
            val cloudVideoPath: String? = if (!normalizedVideo.isNullOrBlank()) {
                if (normalizedVideo.startsWith("http://", true) ||
                    normalizedVideo.startsWith("https://", true) ||
                    normalizedVideo.startsWith("firestore://blob/")
                ) {
                    normalizedVideo.take(2048)
                } else {
                    val srcVid = File(normalizedVideo)
                    if (srcVid.exists()) {
                        val destVid = File(storeMediaDir, "video_${appId}.mp4")
                        if (srcVid.absolutePath != destVid.absolutePath) {
                            srcVid.copyTo(destVid, overwrite = true)
                        }
                        localVideoCache = destVid
                        val r2VideoUrl = if (usedR2Storage && remoteApi != null && idToken != null && destVid.length() <= 20L * 1024L * 1024L) {
                            runCatching {
                                val bytes = destVid.readBytes()
                                val resp = remoteApi.uploadAppAsset(
                                    bearerToken = "Bearer $idToken",
                                    fileName = "promo_${appId}.mp4",
                                    category = R2AssetCategory.OTHER.wireName,
                                    appId = appId,
                                    body = bytes.toRequestBody("video/mp4".toMediaType())
                                )
                                resp.body()?.downloadUrl?.takeIf { it.startsWith("https://", true) }
                            }.getOrNull()
                        } else null
                        if (!r2VideoUrl.isNullOrBlank()) {
                            r2VideoUrl
                        } else if (usedFirebaseStorage) {
                            storageSync.uploadFileResumable(
                                objectPath = "apps/$appId/promo_video.mp4",
                                contentType = "video/mp4",
                                file = destVid
                            ) ?: run {
                                if (destVid.length() > 35L * 1024L * 1024L) {
                                    throw IllegalArgumentException("Promo video exceeds 35 MB limit.")
                                }
                                firestoreSync.uploadBlobChunks(
                                    appId = appId,
                                    developerId = ownerDeveloperId,
                                    blobType = "video",
                                    file = destVid,
                                    sha256 = verifiedSha
                                )
                                "firestore://blob/video"
                            }
                        } else {
                            if (destVid.length() > 35L * 1024L * 1024L) {
                                throw IllegalArgumentException("Promo video exceeds 35 MB cloud limit. Please select a shorter/smaller video.")
                            }
                            firestoreSync.uploadBlobChunks(
                                appId = appId,
                                developerId = ownerDeveloperId,
                                blobType = "video",
                                file = destVid,
                                sha256 = verifiedSha
                            )
                            "firestore://blob/video"
                        }
                    } else null
                }
            } else null

            _uploadState.value = _uploadState.value.copy(progress = 0.96f)

            val isDirectAdminPublish = currentUser.isAdmin && currentUser.email.equals(ADMIN_EMAIL, ignoreCase = true)
            val targetStatus = if (isDirectAdminPublish) AppStatus.PUBLISHED else AppStatus.PENDING
            val finalScanResult = ScanStatus.CLEAN
            val finalScanDetails = if (isDirectAdminPublish) "Direct Admin Publish" else "Pending Admin Approval"

            val safeCategoryId = categoryId.trim().ifBlank {
                if (isGame) "cat_action" else "cat_tools"
            }.take(128)
            val safePerms = apkMetadata.permissions.take(200)
            val safeShortDesc = shortDesc.trim().ifBlank { appName.trim() }.take(300)
            val safeFullDesc = fullDesc.trim().ifBlank { safeShortDesc }.take(8000)
            val safeWhatsNew = whatsNew.trim().ifBlank { "Initial release on ROX STORE" }.take(2000)
            val safeScanDetails = finalScanDetails.trim().ifBlank { "SHA-256 verified" }.take(1000)

            val now = System.currentTimeMillis()
            val cloudEntity = AppEntity(
                id = appId,
                packageName = apkMetadata.packageName.take(200),
                name = appName.trim().take(120),
                shortDesc = safeShortDesc,
                fullDesc = safeFullDesc,
                whatsNew = safeWhatsNew,
                developerId = ownerDeveloperId,
                developerName = finalDevName.take(120),
                isGame = isGame,
                categoryId = safeCategoryId,
                versionName = apkMetadata.versionName.ifBlank { "1.0" }.take(64),
                versionCode = apkMetadata.versionCode.coerceAtLeast(1L),
                sizeBytes = totalBytes.coerceAtLeast(1L),
                minSdk = apkMetadata.minSdk.coerceIn(1, 50),
                sha256 = verifiedSha,
                signatureHash = apkMetadata.signatureHash.ifBlank { verifiedSha }.take(256),
                permissionsJoined = safePerms.joinToString("\n"),
                iconPath = cloudIconPath.take(259_000),
                screenshotsJoined = cloudScreenshots.joinToString("\n"),
                videoPath = cloudVideoPath,
                apkPath = cloudApkPath,
                status = targetStatus.name,
                rejectionReason = null,
                scanResult = finalScanResult.name,
                scanDetails = safeScanDetails,
                isFeatured = existingByPackage?.isFeatured ?: false,
                ratingAvg = existingByPackage?.ratingAvg ?: 0.0,
                ratingCount = existingByPackage?.ratingCount ?: 0,
                downloadsCount = existingByPackage?.downloadsCount ?: 0L,
                createdAt = existingByPackage?.createdAt ?: now,
                updatedAt = now
            )
            // Persist to Firestore cloud first so upload never reports false success
            firestoreSync.saveUploadedApp(cloudEntity, isUpdate = existingByPackage != null)

            val localEntity = cloudEntity.copy(
                apkPath = destApkFile.absolutePath,
                videoPath = localVideoCache?.absolutePath ?: cloudVideoPath
            )
            dao.upsertApp(localEntity)
            dao.deleteUploadCheckpoint(uploadId)

            NotificationHelper.cancelProgressNotification(context, NotificationHelper.uploadProgressId(uploadId))

            val isNowPublished = targetStatus == AppStatus.PUBLISHED
            NotificationHelper.showAlertNotification(
                context = context,
                channelId = if (isNowPublished) NotificationHelper.CHANNEL_ANNOUNCEMENTS else NotificationHelper.CHANNEL_APPROVALS,
                notificationId = NotificationHelper.uploadAlertId(uploadId),
                title = if (isNowPublished) "$appName Published!" else "$appName Submitted for Approval",
                body = if (isNowPublished) {
                    "Live on ROX STORE by $finalDevName."
                } else {
                    "Pending Admin approval."
                },
                targetAppId = appId,
                iconPath = cloudIconPath
            )
            if (isNowPublished && isDirectAdminPublish) {
                repoScope.launch {
                    firestoreSync.broadcastNotificationToAllUsers(
                        title = "New App: ${appName.trim()}",
                        body = "${shortDesc.trim()} — Released by $finalDevName on ROX STORE.",
                        type = "NEW_APP",
                        targetAppId = appId,
                        excludeUid = currentUser.uid
                    )
                }
            }

            val domainApp = localEntity.toDomain()
            _uploadState.value = _uploadState.value.copy(
                status = UploadStatus.COMPLETED,
                progress = 1f,
                completedApp = domainApp
            )
            if (resolvedSourceFile.absolutePath != destApkFile.absolutePath) {
                resolvedSourceFile.delete()
            }
            Result.success(domainApp)
        } catch (e: CancellationException) {
            _uploadState.value = UploadTaskState(status = UploadStatus.IDLE)
            NotificationHelper.cancelProgressNotification(context, NotificationHelper.uploadProgressId(uploadId))
            throw e
        } catch (e: Exception) {
            Log.e("StoreRepo", "Upload failed", e)
            _uploadState.value = _uploadState.value.copy(
                status = UploadStatus.FAILED,
                errorMessage = e.localizedMessage ?: "Upload failed"
            )
            NotificationHelper.cancelProgressNotification(context, NotificationHelper.uploadProgressId(uploadId))
            Result.failure(e)
        }
    }

    fun pauseUpload() {
        if (_uploadState.value.status == UploadStatus.UPLOADING) {
            _uploadState.value = _uploadState.value.copy(status = UploadStatus.PAUSED)
        }
    }

    fun resumeUpload() {
        if (_uploadState.value.status == UploadStatus.PAUSED) {
            _uploadState.value = _uploadState.value.copy(status = UploadStatus.UPLOADING)
        }
    }

    fun resetUploadState() {
        val currentUploadId = _uploadState.value.uploadId
        if (currentUploadId.isNotBlank()) {
            NotificationHelper.cancelProgressNotification(context, NotificationHelper.uploadProgressId(currentUploadId))
        }
        activeUploadJob?.cancel()
        _uploadState.value = UploadTaskState()
    }

    fun cancelAllActiveProgressNotifications() {
        NotificationHelper.cancelAllProgressNotifications(context)
    }

    suspend fun updateAppListingDetails(
        appId: String,
        requesterId: String,
        isAdmin: Boolean,
        name: String,
        shortDesc: String,
        fullDesc: String,
        whatsNew: String,
        categoryId: String
    ): Result<Unit> {
        val existing = dao.getAppById(appId) ?: return Result.failure(IllegalArgumentException("App not found"))
        if (existing.developerId != requesterId && !isAdmin) {
            return Result.failure(SecurityException("Only the app owner or admin can edit this listing."))
        }
        val updated = existing.copy(
            name = name.trim(),
            shortDesc = shortDesc.trim(),
            fullDesc = fullDesc.trim(),
            whatsNew = whatsNew.trim(),
            categoryId = categoryId,
            updatedAt = System.currentTimeMillis()
        )
        return try {
            firestoreSync.updateAppListingMetadata(updated)
            dao.updateApp(updated)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // Download with pause, resume, cancel, SHA-256 verification, and duplicate-blocked server counter
    fun startOrResumeDownload(app: StoreApp, userId: String) {
        if (activeDownloadJobs[app.id]?.isActive == true) {
            _downloads.update { map ->
                val cur = map[app.id] ?: DownloadTaskState(app.id)
                if (cur.status == DownloadStatus.PAUSED) {
                    map + (app.id to cur.copy(status = DownloadStatus.DOWNLOADING))
                } else map
            }
            return
        }

        activeDownloadJobs[app.id] = repoScope.launch {
            val destFile = File(storeApkDir, "dl_${app.packageName}_v${app.versionCode}.apk")
            val sourceFile = File(app.apkPath)
            val totalBytes = app.sizeBytes.coerceAtLeast(if (sourceFile.exists()) sourceFile.length() else 1L)

            try {
                val baseUrl = prefs.workerBaseUrl.first()
                val remoteApi = CloudflareApiService.create(baseUrl)
                val idToken = authRepo.getFirebaseIdToken()

                // Reuse verified downloaded APK immediately instead of re-downloading
                if (destFile.exists() && ApkAnalyzer.computeSha256(destFile).equals(app.sha256, ignoreCase = true)) {
                    _downloads.update {
                        it + (app.id to DownloadTaskState(
                            appId = app.id,
                            status = DownloadStatus.READY_TO_INSTALL,
                            progress = 1f,
                            downloadedBytes = destFile.length(),
                            totalBytes = destFile.length(),
                            localApkPath = destFile.absolutePath
                        ))
                    }
                    return@launch
                }

                var downloaded = if (_downloads.value[app.id]?.status == DownloadStatus.PAUSED && destFile.exists()) {
                    destFile.length()
                } else {
                    destFile.delete()
                    0L
                }

                val initPct = ((downloaded.toFloat() / totalBytes) * 100).toInt().coerceIn(0, 99)
                _downloads.update {
                    it + (app.id to DownloadTaskState(
                        appId = app.id,
                        status = DownloadStatus.DOWNLOADING,
                        progress = (downloaded.toFloat() / totalBytes).coerceIn(0f, 1f),
                        downloadedBytes = downloaded,
                        totalBytes = totalBytes
                    ))
                }
                NotificationHelper.showProgressNotification(
                    context = context,
                    channelId = NotificationHelper.CHANNEL_DOWNLOADS,
                    notificationId = NotificationHelper.downloadProgressId(app.id),
                    title = "Downloading ${app.name}",
                    subtitle = "$initPct%",
                    progressPercent = initPct,
                    ongoing = true,
                    iconPath = app.iconPath
                )

                val startMs = System.currentTimeMillis()
                when {
                    app.apkPath.startsWith("firestore://blob/") -> {
                        val ok = firestoreSync.downloadBlobToFile(
                            appId = app.id,
                            blobType = "apk",
                            destFile = destFile,
                            expectedTotalBytes = totalBytes,
                            isPaused = { _downloads.value[app.id]?.status == DownloadStatus.PAUSED }
                        ) { dlBytes, estTot ->
                            updateDownloadProgress(app, dlBytes, estTot, startMs)
                        }
                        if (!ok) {
                            throw IllegalStateException("Cloud APK download failed. Please check your connection and try again.")
                        }
                    }
                    sourceFile.exists() -> {
                        FileInputStream(sourceFile).use { input ->
                            if (downloaded > 0) input.skip(downloaded)
                            FileOutputStream(destFile, downloaded > 0).use { output ->
                                val buf = ByteArray(128 * 1024)
                                while (true) {
                                    while (_downloads.value[app.id]?.status == DownloadStatus.PAUSED) {
                                        delay(250)
                                    }
                                    val read = input.read(buf)
                                    if (read == -1) break
                                    output.write(buf, 0, read)
                                    downloaded += read
                                    updateDownloadProgress(app, downloaded, totalBytes, startMs)
                                    delay(25)
                                }
                            }
                        }
                    }
                    app.apkPath.startsWith("http://", ignoreCase = true) ||
                        app.apkPath.startsWith("https://", ignoreCase = true) -> {
                        val http = OkHttpClient.Builder()
                            .connectTimeout(25, TimeUnit.SECONDS)
                            .readTimeout(120, TimeUnit.SECONDS)
                            .build()
                        val normalizedWorker = baseUrl.trim().trimEnd('/')
                        val reqBuilder = Request.Builder().url(app.apkPath).get()
                        if (normalizedWorker.startsWith("https://", ignoreCase = true) &&
                            app.apkPath.startsWith(normalizedWorker, ignoreCase = true) &&
                            idToken != null
                        ) {
                            reqBuilder.header("Authorization", "Bearer $idToken")
                        } else if (app.apkPath.contains("firebasestorage.googleapis.com", ignoreCase = true) &&
                            !app.apkPath.contains("token=", ignoreCase = true) &&
                            idToken != null
                        ) {
                            reqBuilder.header("Authorization", "Firebase $idToken")
                        }
                        http.newCall(reqBuilder.build()).execute().use { resp ->
                            if (!resp.isSuccessful) {
                                throw IllegalStateException("APK download failed: HTTP ${resp.code}")
                            }
                            val body = resp.body ?: throw IllegalStateException("Empty APK response")
                            val contentLen = body.contentLength().takeIf { it > 0L } ?: totalBytes
                            body.byteStream().use { input ->
                                FileOutputStream(destFile, false).use { output ->
                                    val buf = ByteArray(64 * 1024)
                                    while (true) {
                                        while (_downloads.value[app.id]?.status == DownloadStatus.PAUSED) {
                                            delay(250)
                                        }
                                        val read = input.read(buf)
                                        if (read == -1) break
                                        output.write(buf, 0, read)
                                        downloaded += read
                                        updateDownloadProgress(app, downloaded, contentLen, startMs)
                                    }
                                }
                            }
                        }
                    }
                    remoteApi != null && idToken != null -> {
                        val body = remoteApi.downloadApkStream("Bearer $idToken", app.id)
                        body.byteStream().use { input ->
                            FileOutputStream(destFile, false).use { output ->
                                val buf = ByteArray(64 * 1024)
                                while (true) {
                                    while (_downloads.value[app.id]?.status == DownloadStatus.PAUSED) {
                                        delay(250)
                                    }
                                    val read = input.read(buf)
                                    if (read == -1) break
                                    output.write(buf, 0, read)
                                    downloaded += read
                                    updateDownloadProgress(app, downloaded, totalBytes, startMs)
                                }
                            }
                        }
                    }
                    else -> {
                        val ok = firestoreSync.downloadBlobToFile(
                            appId = app.id,
                            blobType = "apk",
                            destFile = destFile,
                            expectedTotalBytes = totalBytes,
                            isPaused = { _downloads.value[app.id]?.status == DownloadStatus.PAUSED }
                        ) { dlBytes, estTot ->
                            updateDownloadProgress(app, dlBytes, estTot, startMs)
                        }
                        if (!ok) {
                            throw IllegalStateException("APK source file is unavailable in cloud storage.")
                        }
                    }
                }

                _downloads.update {
                    it + (app.id to it[app.id]!!.copy(status = DownloadStatus.VERIFYING, progress = 1f))
                }
                val verifiedSha = ApkAnalyzer.computeSha256(destFile)
                if (!verifiedSha.equals(app.sha256, ignoreCase = true)) {
                    destFile.delete()
                    throw IllegalStateException("SHA-256 verification failed. File may be corrupted.")
                }

                // Count download only once per user+app (server-side duplicate block)
                val existingDownload = dao.getDownloadRecord(userId, app.id)
                val isFirstDownload = existingDownload == null
                if (isFirstDownload) {
                    val latest = dao.getAppById(app.id)
                    if (latest != null) {
                        dao.updateApp(latest.copy(downloadsCount = latest.downloadsCount + 1))
                    }
                }
                dao.upsertDownloadRecord(
                    DownloadRecordEntity(
                        userId = userId,
                        appId = app.id,
                        downloadedVersionCode = app.versionCode,
                        localApkPath = destFile.absolutePath,
                        downloadedAt = System.currentTimeMillis()
                    )
                )
                firestoreSync.recordDownload(userId, app.id, app.versionCode, isFirstDownload)
                if (remoteApi != null && idToken != null) {
                    try {
                        remoteApi.recordDownload("Bearer $idToken", app.id)
                    } catch (_: Exception) {
                    }
                }

                NotificationHelper.cancelProgressNotification(context, NotificationHelper.downloadProgressId(app.id))
                NotificationHelper.showAlertNotification(
                    context = context,
                    channelId = NotificationHelper.CHANNEL_APPROVALS,
                    notificationId = NotificationHelper.downloadAlertId(app.id),
                    title = "${app.name} Ready to Install",
                    body = "SHA-256 verified (${verifiedSha.take(10)}…). Tap to install.",
                    targetAppId = app.id,
                    iconPath = app.iconPath
                )

                _downloads.update {
                    it + (app.id to DownloadTaskState(
                        appId = app.id,
                        status = DownloadStatus.READY_TO_INSTALL,
                        progress = 1f,
                        downloadedBytes = destFile.length(),
                        totalBytes = destFile.length(),
                        localApkPath = destFile.absolutePath
                    ))
                }
            } catch (e: CancellationException) {
                destFile.delete()
                NotificationHelper.cancelProgressNotification(context, NotificationHelper.downloadProgressId(app.id))
                _downloads.update { it - app.id }
            } catch (e: Exception) {
                NotificationHelper.cancelProgressNotification(context, NotificationHelper.downloadProgressId(app.id))
                _downloads.update {
                    it + (app.id to DownloadTaskState(
                        appId = app.id,
                        status = DownloadStatus.FAILED,
                        errorMessage = e.localizedMessage ?: "Download failed"
                    ))
                }
            }
        }
    }

    private fun updateDownloadProgress(app: StoreApp, downloaded: Long, totalBytes: Long, startMs: Long) {
        val elapsed = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
        val speed = (downloaded * 1000L) / elapsed
        val progress = (downloaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
        _downloads.update {
            it + (app.id to DownloadTaskState(
                appId = app.id,
                status = DownloadStatus.DOWNLOADING,
                progress = progress,
                speedBytesPerSec = speed,
                downloadedBytes = downloaded,
                totalBytes = totalBytes
            ))
        }
        NotificationHelper.showProgressNotification(
            context = context,
            channelId = NotificationHelper.CHANNEL_DOWNLOADS,
            notificationId = NotificationHelper.downloadProgressId(app.id),
            title = "Downloading ${app.name}",
            subtitle = "${(progress * 100).toInt()}%",
            progressPercent = (progress * 100).toInt(),
            ongoing = true,
            iconPath = app.iconPath
        )
    }

    fun pauseDownload(appId: String) {
        _downloads.update { map ->
            val cur = map[appId] ?: return@update map
            if (cur.status == DownloadStatus.DOWNLOADING) {
                map + (appId to cur.copy(status = DownloadStatus.PAUSED))
            } else map
        }
    }

    fun cancelDownload(appId: String) {
        activeDownloadJobs[appId]?.cancel()
        activeDownloadJobs.remove(appId)
        NotificationHelper.cancelProgressNotification(context, NotificationHelper.downloadProgressId(appId))
        _downloads.update { it - appId }
    }

    fun onPackageUninstalled(appId: String, packageName: String? = null) {
        activeDownloadJobs[appId]?.cancel()
        activeDownloadJobs.remove(appId)
        NotificationHelper.cancelProgressNotification(context, NotificationHelper.downloadProgressId(appId))
        _downloads.update { it - appId }
        if (!packageName.isNullOrBlank()) {
            storeApkDir.listFiles { _, name ->
                name.startsWith("dl_${packageName}_") && name.endsWith(".apk")
            }?.forEach { it.delete() }
        }
    }

    suspend fun getLocalApkForInstall(userId: String, app: StoreApp): File? {
        val inState = _downloads.value[app.id]?.localApkPath?.let { File(it) }
        if (inState != null && inState.exists()) return inState
        val record = dao.getDownloadRecord(userId, app.id)
        val recFile = record?.localApkPath?.let { File(it) }
        if (recFile != null && recFile.exists()) return recFile
        val direct = File(app.apkPath)
        return if (direct.exists()) direct else null
    }

    suspend fun resolvePlayableVideoSource(app: StoreApp): String? = withContext(Dispatchers.IO) {
        val raw = app.videoPath?.trim().orEmpty()
        if (raw.isEmpty()) return@withContext null
        if (raw.startsWith("http://", ignoreCase = true) || raw.startsWith("https://", ignoreCase = true)) {
            return@withContext raw
        }
        val localDirect = File(raw)
        if (!raw.startsWith("firestore://") && localDirect.exists() && localDirect.length() > 0L) {
            return@withContext localDirect.absolutePath
        }
        val cacheDir = File(context.cacheDir, "videos").apply { mkdirs() }
        val cachedFile = File(cacheDir, "${app.id}.mp4")
        if (cachedFile.exists() && cachedFile.length() > 0L) {
            return@withContext cachedFile.absolutePath
        }
        val ok = firestoreSync.downloadBlobToFile(app.id, "video", cachedFile)
        if (ok) cachedFile.absolutePath else null
    }

    suspend fun submitReview(appId: String, user: UserProfile, rating: Int, comment: String): Result<Unit> {
        if (rating !in 1..5) return Result.failure(IllegalArgumentException("Rating must be 1 to 5 stars."))
        if (comment.trim().length < 2) return Result.failure(IllegalArgumentException("Please write a brief review."))
        val review = ReviewEntity(
            id = "rev_${UUID.randomUUID().toString().take(10)}",
            appId = appId,
            userId = user.uid,
            userName = user.displayName,
            rating = rating,
            comment = comment.trim(),
            createdAt = System.currentTimeMillis()
        )
        dao.insertReview(review)
        val avg = dao.getAverageRating(appId) ?: rating.toDouble()
        val count = dao.getReviewCount(appId)
        dao.getAppById(appId)?.let { app ->
            dao.updateApp(app.copy(ratingAvg = avg, ratingCount = count))
        }
        firestoreSync.submitReview(review, avg, count)
        return Result.success(Unit)
    }

    suspend fun submitReport(appId: String, userId: String, reason: String, details: String) {
        val reportId = "rep_${UUID.randomUUID().toString().take(10)}"
        dao.insertReport(
            ReportEntity(
                id = reportId,
                appId = appId,
                reporterId = userId,
                reason = reason.trim(),
                details = details.trim(),
                createdAt = System.currentTimeMillis()
            )
        )
        firestoreSync.submitReport(reportId, appId, userId, reason.trim(), details.trim())
    }

    // --- ADMIN OPERATIONS (Strictly guarded by admin identity) ---
    private fun requireAdmin(adminUser: UserProfile) {
        check(adminUser.isAdmin && adminUser.email.equals(ADMIN_EMAIL, ignoreCase = true) && adminUser.emailVerified) {
            "Unauthorized: Admin privileges required ($ADMIN_EMAIL)."
        }
    }

    suspend fun approveApp(adminUser: UserProfile, appId: String): Result<Unit> {
        requireAdmin(adminUser)
        val app = dao.getAppById(appId) ?: return Result.failure(IllegalArgumentException("App not found"))
        val now = System.currentTimeMillis()
        try {
            firestoreSync.updateAppStatusByAdmin(appId, AppStatus.PUBLISHED)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return Result.failure(e)
        }
        dao.updateApp(
            app.copy(
                status = AppStatus.PUBLISHED.name,
                rejectionReason = null,
                scanResult = ScanStatus.CLEAN.name,
                updatedAt = now
            )
        )
        val notif = NotificationEntity(
            id = "notif_${UUID.randomUUID().toString().take(10)}",
            userId = app.developerId,
            title = "${app.name} Approved & Live!",
            body = "Your app passed review and is now live on ROX STORE.",
            type = "APP_APPROVED",
            targetAppId = app.id,
            isRead = false,
            createdAt = now
        )
        dao.insertNotification(notif)
        firestoreSync.pushNotification(notif)
        NotificationHelper.showAlertNotification(
            context = context,
            channelId = NotificationHelper.CHANNEL_APPROVALS,
            notificationId = app.id.hashCode(),
            title = "${app.name} Approved!",
            body = "Now live on ROX STORE.",
            targetAppId = app.id,
            iconPath = app.iconPath
        )
        repoScope.launch {
            firestoreSync.broadcastNotificationToAllUsers(
                title = "New on ROX STORE: ${app.name}",
                body = "${app.shortDesc} • Tap to check it out!",
                type = "NEW_APP",
                targetAppId = app.id,
                excludeUid = adminUser.uid
            )
        }
        return Result.success(Unit)
    }

    suspend fun rejectApp(adminUser: UserProfile, appId: String, reason: String): Result<Unit> {
        requireAdmin(adminUser)
        if (reason.trim().length < 4) {
            return Result.failure(IllegalArgumentException("Rejection reason is required."))
        }
        val app = dao.getAppById(appId) ?: return Result.failure(IllegalArgumentException("App not found"))
        val now = System.currentTimeMillis()
        try {
            firestoreSync.updateAppStatusByAdmin(appId, AppStatus.REJECTED, rejectionReason = reason.trim())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return Result.failure(e)
        }
        dao.updateApp(
            app.copy(
                status = AppStatus.REJECTED.name,
                rejectionReason = reason.trim(),
                updatedAt = now
            )
        )
        val notif = NotificationEntity(
            id = "notif_${UUID.randomUUID().toString().take(10)}",
            userId = app.developerId,
            title = "${app.name} Needs Changes",
            body = "Rejected: ${reason.trim()}",
            type = "APP_REJECTED",
            targetAppId = app.id,
            isRead = false,
            createdAt = now
        )
        dao.insertNotification(notif)
        firestoreSync.pushNotification(notif)
        return Result.success(Unit)
    }

    suspend fun aiReviewPendingApp(adminUser: UserProfile, appId: String): Result<AiSecurityCheckResult> =
        withContext(Dispatchers.IO) {
            requireAdmin(adminUser)
            val app = dao.getAppById(appId)
                ?: return@withContext Result.failure(IllegalArgumentException("App not found"))
            val perms = if (app.permissionsJoined.isBlank()) emptyList()
            else app.permissionsJoined.split("\n").filter { it.isNotBlank() }

            val verdict = aiSearchRepo.verifyUploadWithAiSecurity(
                appName = app.name,
                developerName = app.developerName,
                packageName = app.packageName,
                shortDesc = app.shortDesc,
                fullDesc = app.fullDesc,
                permissions = perms,
                scanDetails = app.scanDetails,
                sha256 = app.sha256
            )

            val now = System.currentTimeMillis()
            if (verdict.isSafe && verdict.riskLevel != "HIGH") {
                val details = "AI Approved • ${verdict.summary}"
                try {
                    firestoreSync.updateAppStatusByAdmin(
                        appId = appId,
                        status = AppStatus.PUBLISHED,
                        scanResult = ScanStatus.CLEAN,
                        scanDetails = details
                    )
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    return@withContext Result.failure(e)
                }
                dao.updateApp(
                    app.copy(
                        status = AppStatus.PUBLISHED.name,
                        rejectionReason = null,
                        scanResult = ScanStatus.CLEAN.name,
                        scanDetails = details,
                        updatedAt = now
                    )
                )
                val notif = NotificationEntity(
                    id = "notif_${UUID.randomUUID().toString().take(10)}",
                    userId = app.developerId,
                    title = "${app.name} AI Approved & Live!",
                    body = "Cleared and published on ROX STORE.",
                    type = "APP_APPROVED",
                    targetAppId = app.id,
                    isRead = false,
                    createdAt = now
                )
                dao.insertNotification(notif)
                firestoreSync.pushNotification(notif)
            } else {
                try {
                    firestoreSync.updateAppStatusByAdmin(
                        appId = appId,
                        status = AppStatus.REJECTED,
                        rejectionReason = verdict.summary,
                        scanResult = ScanStatus.FLAGGED,
                        scanDetails = verdict.summary
                    )
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    return@withContext Result.failure(e)
                }
                dao.updateApp(
                    app.copy(
                        status = AppStatus.REJECTED.name,
                        rejectionReason = verdict.summary,
                        scanResult = ScanStatus.FLAGGED.name,
                        scanDetails = verdict.summary,
                        updatedAt = now
                    )
                )
                val notif = NotificationEntity(
                    id = "notif_${UUID.randomUUID().toString().take(10)}",
                    userId = app.developerId,
                    title = "${app.name} Flagged by AI Guard",
                    body = "Rejected: ${verdict.summary}",
                    type = "APP_REJECTED",
                    targetAppId = app.id,
                    isRead = false,
                    createdAt = now
                )
                dao.insertNotification(notif)
                firestoreSync.pushNotification(notif)
            }
            Result.success(verdict)
        }

    suspend fun aiReviewAllPending(adminUser: UserProfile): Result<Pair<Int, Int>> = withContext(Dispatchers.IO) {
        requireAdmin(adminUser)
        val pending = dao.observePendingApps().first()
        var approved = 0
        var rejected = 0
        pending.forEach { app ->
            aiReviewPendingApp(adminUser, app.id).onSuccess { verdict ->
                if (verdict.isSafe && verdict.riskLevel != "HIGH") approved++ else rejected++
            }
        }
        Result.success(approved to rejected)
    }

    suspend fun toggleAppFeatured(adminUser: UserProfile, appId: String, featured: Boolean) {
        requireAdmin(adminUser)
        firestoreSync.toggleAppFeatured(appId, featured)
        dao.getAppById(appId)?.let { dao.updateApp(it.copy(isFeatured = featured)) }
    }

    suspend fun removeApp(adminUser: UserProfile, appId: String) {
        requireAdmin(adminUser)
        firestoreSync.updateAppStatusByAdmin(appId, AppStatus.REMOVED, isFeatured = false)
        dao.getAppById(appId)?.let { dao.updateApp(it.copy(status = AppStatus.REMOVED.name, isFeatured = false)) }
    }

    suspend fun setUserBlocked(adminUser: UserProfile, targetUid: String, blocked: Boolean) {
        requireAdmin(adminUser)
        if (targetUid == adminUser.uid) return
        firestoreSync.setUserBlocked(targetUid, blocked)
        dao.setUserBlocked(targetUid, blocked)
    }

    private suspend fun syncSeededBannersToCloudIfFirstCustomization(excludeBannerId: String? = null) {
        if (!firestoreSync.hasRemoteBanners()) {
            dao.getAllBanners()
                .filter { it.id != excludeBannerId }
                .forEach { firestoreSync.saveBanner(it) }
        }
        firestoreSync.markBannersCustomized()
    }

    private suspend fun syncSeededCategoriesToCloudIfFirstCustomization(excludeCategoryId: String? = null) {
        if (!firestoreSync.hasRemoteCategories()) {
            dao.getAllCategories()
                .filter { it.id != excludeCategoryId }
                .forEach { firestoreSync.saveCategory(it) }
        }
        firestoreSync.markCategoriesCustomized()
    }

    suspend fun saveBanner(
        adminUser: UserProfile,
        bannerId: String?,
        titleEn: String,
        subtitleEn: String,
        badgeEn: String,
        drawableKey: String,
        targetAppId: String?,
        active: Boolean
    ) {
        requireAdmin(adminUser)
        syncSeededBannersToCloudIfFirstCustomization()
        val cleanTitle = titleEn.trim()
        val cleanSubtitle = subtitleEn.trim()
        val cleanBadge = badgeEn.trim().uppercase()
        val id = bannerId?.takeIf { it.isNotBlank() } ?: "banner_${UUID.randomUUID().toString().take(8)}"
        val banner = BannerEntity(
            id = id,
            titleEn = cleanTitle,
            titleBn = cleanTitle,
            subtitleEn = cleanSubtitle,
            subtitleBn = cleanSubtitle,
            badgeEn = cleanBadge,
            badgeBn = cleanBadge,
            drawableKey = drawableKey.ifBlank { "img_banner_apps" },
            targetAppId = targetAppId?.takeIf { it.isNotBlank() },
            active = active
        )
        firestoreSync.saveBanner(banner)
        dao.upsertBanner(banner)
    }

    suspend fun toggleBannerActive(adminUser: UserProfile, banner: BannerItem, active: Boolean) {
        requireAdmin(adminUser)
        syncSeededBannersToCloudIfFirstCustomization()
        val updated = BannerEntity(
            id = banner.id,
            titleEn = banner.titleEn,
            titleBn = banner.titleBn,
            subtitleEn = banner.subtitleEn,
            subtitleBn = banner.subtitleBn,
            badgeEn = banner.badgeEn,
            badgeBn = banner.badgeBn,
            drawableKey = banner.drawableKey,
            targetAppId = banner.targetAppId,
            active = active
        )
        firestoreSync.saveBanner(updated)
        dao.upsertBanner(updated)
    }

    suspend fun deleteBanner(adminUser: UserProfile, bannerId: String) {
        requireAdmin(adminUser)
        syncSeededBannersToCloudIfFirstCustomization(excludeBannerId = bannerId)
        firestoreSync.deleteBanner(bannerId)
        dao.deleteBanner(bannerId)
    }

    suspend fun sendAdminAnnouncement(
        adminUser: UserProfile,
        title: String,
        body: String,
        targetAppId: String?
    ): Result<Int> {
        requireAdmin(adminUser)
        val cleanTitle = title.trim()
        val cleanBody = body.trim()
        if (cleanTitle.length < 3 || cleanBody.length < 4) {
            return Result.failure(IllegalArgumentException("Enter a notification title and message."))
        }
        val cleanAppId = targetAppId?.takeIf { it.isNotBlank() }
        val now = System.currentTimeMillis()
        val localNotif = NotificationEntity(
            id = "notif_${UUID.randomUUID().toString().take(10)}",
            userId = adminUser.uid,
            title = cleanTitle,
            body = cleanBody,
            type = "FEATURE_ALERT",
            targetAppId = cleanAppId,
            isRead = false,
            createdAt = now
        )
        dao.insertNotification(localNotif)
        firestoreSync.pushNotification(localNotif)
        val targetIcon = cleanAppId?.let { dao.getAppById(it)?.iconPath }
        NotificationHelper.showAlertNotification(
            context = context,
            channelId = NotificationHelper.CHANNEL_ANNOUNCEMENTS,
            notificationId = localNotif.id.hashCode(),
            title = cleanTitle,
            body = cleanBody,
            targetAppId = cleanAppId,
            iconPath = targetIcon
        )
        val sentCount = firestoreSync.broadcastNotificationToAllUsers(
            title = cleanTitle,
            body = cleanBody,
            type = "FEATURE_ALERT",
            targetAppId = cleanAppId,
            excludeUid = adminUser.uid
        )
        return Result.success(sentCount + 1)
    }

    suspend fun addCategory(adminUser: UserProfile, nameEn: String, nameBn: String, isGame: Boolean) {
        requireAdmin(adminUser)
        syncSeededCategoriesToCloudIfFirstCustomization()
        val slug = nameEn.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_')
        val category = CategoryEntity(
            id = "cat_${slug}_${System.currentTimeMillis() % 1000}",
            nameEn = nameEn.trim(),
            nameBn = nameBn.trim().ifBlank { nameEn.trim() },
            isGame = isGame,
            iconKey = if (isGame) "sports_esports" else "apps"
        )
        firestoreSync.saveCategory(category)
        dao.upsertCategory(category)
    }

    suspend fun deleteCategory(adminUser: UserProfile, categoryId: String) {
        requireAdmin(adminUser)
        syncSeededCategoriesToCloudIfFirstCustomization(excludeCategoryId = categoryId)
        firestoreSync.deleteCategory(categoryId)
        dao.deleteCategory(categoryId)
    }

    fun observeAdminStats(): Flow<AdminDashboardStats> {
        return combine(dao.observeAllUsers(), dao.observeAllApps()) { users, apps ->
            val calStart = Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }.timeInMillis

            val newUsersToday = users.count { it.createdAt >= calStart }
            val loginsToday = users.count { it.lastLoginAt >= calStart }
            val pendingApps = apps.count { it.status == AppStatus.PENDING.name }
            val totalDownloads = apps.sumOf { it.downloadsCount }
            val storageUsed = apps.sumOf { it.sizeBytes }

            val dateFmt = SimpleDateFormat("MM/dd", Locale.US)
            fun buildSeries(days: Int): List<DailyMetricPoint> {
                return (days - 1 downTo 0).map { offset ->
                    val dayStart = calStart - offset * 86_400_000L
                    val dayEnd = dayStart + 86_400_000L
                    val dayApps = apps.filter { it.createdAt in dayStart until dayEnd }
                    val dayLogins = users.count { it.lastLoginAt in dayStart until dayEnd }
                    val dayDownloads = dayApps.sumOf { it.downloadsCount }.toInt() +
                        if (offset == 0) apps.sumOf { it.downloadsCount }.toInt() else 0
                    DailyMetricPoint(
                        label = dateFmt.format(Date(dayStart)),
                        downloads = dayDownloads,
                        logins = dayLogins,
                        uploads = dayApps.size
                    )
                }
            }

            AdminDashboardStats(
                totalUsers = users.size,
                newUsersToday = newUsersToday,
                loginsToday = loginsToday,
                totalApps = apps.size,
                pendingApps = pendingApps,
                totalDownloads = totalDownloads,
                storageUsedBytes = storageUsed,
                series7Days = buildSeries(7),
                series30Days = buildSeries(30)
            )
        }
    }

    // --- ADMIN CLOUDFLARE R2 STORAGE MANAGEMENT ---

    private suspend fun requireR2ApiAndToken(overrideWorkerUrl: String? = null): Pair<CloudflareApiService, String> {
        val rawUrl = (overrideWorkerUrl?.trim()?.takeIf { it.isNotBlank() } ?: prefs.workerBaseUrl.first())
            .trim()
            .trimEnd('/')
        require(rawUrl.startsWith("https://", ignoreCase = true)) {
            "Enter a valid HTTPS Cloudflare Worker URL first (e.g. https://store3d-api.workers.dev)."
        }
        val api = CloudflareApiService.create(rawUrl)
            ?: throw IllegalArgumentException("Invalid Cloudflare Worker HTTPS URL.")
        val token = authRepo.getFirebaseIdToken(forceRefresh = true)
            ?: authRepo.getFirebaseIdToken(forceRefresh = false)
            ?: throw IllegalStateException("Admin Firebase authentication token is missing. Please sign in again.")
        return api to "Bearer $token"
    }

    private fun parseApiError(errorJson: String?, code: Int): String {
        val parsed = runCatching {
            errorJson?.let { JSONObject(it).optString("error") }
        }.getOrNull()?.takeIf { it.isNotBlank() }
        return parsed ?: "Cloudflare Worker request failed (HTTP $code)."
    }

    suspend fun fetchCloudStorageConfig(adminUser: UserProfile): Result<CloudStorageConfig> = withContext(Dispatchers.IO) {
        runCatching {
            requireAdmin(adminUser)
            val (api, bearer) = requireR2ApiAndToken()
            val resp = api.getCloudStorageConfig(bearer)
            if (!resp.isSuccessful || resp.body() == null) {
                throw IllegalStateException(parseApiError(resp.errorBody()?.string(), resp.code()))
            }
            resp.body()!!.toDomain()
        }
    }

    suspend fun saveCloudStorageConfig(
        adminUser: UserProfile,
        workerUrl: String,
        accountId: String,
        bucketName: String,
        accessKeyId: String,
        secretAccessKey: String,
        endpointUrl: String,
        publicDomain: String
    ): Result<Pair<CloudStorageConfig, CloudStorageTestResult>> = withContext(Dispatchers.IO) {
        runCatching {
            requireAdmin(adminUser)
            val cleanWorkerUrl = workerUrl.trim().trimEnd('/')
            require(cleanWorkerUrl.startsWith("https://", ignoreCase = true)) {
                "Cloudflare Worker URL must start with https://"
            }
            val cleanAccountId = accountId.trim()
            val cleanBucket = bucketName.trim()
            val cleanEndpoint = endpointUrl.trim().ifBlank {
                if (cleanAccountId.isNotBlank()) "https://$cleanAccountId.r2.cloudflarestorage.com" else ""
            }
            require(cleanAccountId.isNotBlank()) { "Cloudflare Account ID is required." }
            require(cleanBucket.isNotBlank()) { "R2 Bucket Name is required." }
            require(cleanEndpoint.startsWith("https://", ignoreCase = true)) { "S3 API Endpoint must start with https://" }

            val (api, bearer) = requireR2ApiAndToken(cleanWorkerUrl)
            // Persist only the non-secret Worker URL to prefs/Firestore; secrets go strictly to the Worker over HTTPS
            syncWorkerBaseUrl(adminUser, cleanWorkerUrl)

            val resp = api.saveCloudStorageConfig(
                bearerToken = bearer,
                body = SaveR2ConfigRequest(
                    accountId = cleanAccountId,
                    bucketName = cleanBucket,
                    accessKeyId = accessKeyId.trim(),
                    secretAccessKey = secretAccessKey.trim(),
                    endpointUrl = cleanEndpoint,
                    publicDomain = publicDomain.trim()
                )
            )
            if (!resp.isSuccessful || resp.body() == null) {
                throw IllegalStateException(parseApiError(resp.errorBody()?.string(), resp.code()))
            }
            val payload = resp.body()!!
            payload.config.toDomain() to payload.test.toDomain()
        }
    }

    suspend fun testCloudStorageConnection(
        adminUser: UserProfile,
        workerUrl: String,
        accountId: String,
        bucketName: String,
        accessKeyId: String,
        secretAccessKey: String,
        endpointUrl: String,
        publicDomain: String
    ): Result<CloudStorageTestResult> = withContext(Dispatchers.IO) {
        runCatching {
            requireAdmin(adminUser)
            val (api, bearer) = requireR2ApiAndToken(workerUrl)
            val cleanAccount = accountId.trim()
            val cleanEndpoint = endpointUrl.trim().ifBlank {
                if (cleanAccount.isNotBlank() && bucketName.isNotBlank()) "https://$cleanAccount.r2.cloudflarestorage.com" else ""
            }
            val resp = api.testCloudStorageConnection(
                bearerToken = bearer,
                body = TestR2ConfigRequest(
                    accountId = cleanAccount,
                    bucketName = bucketName.trim(),
                    accessKeyId = accessKeyId.trim(),
                    secretAccessKey = secretAccessKey.trim(),
                    endpointUrl = cleanEndpoint,
                    publicDomain = publicDomain.trim()
                )
            )
            if (!resp.isSuccessful || resp.body() == null) {
                throw IllegalStateException(parseApiError(resp.errorBody()?.string(), resp.code()))
            }
            resp.body()!!.toDomain()
        }
    }

    suspend fun deleteCloudStorageConfig(adminUser: UserProfile): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            requireAdmin(adminUser)
            val (api, bearer) = requireR2ApiAndToken()
            val resp = api.deleteCloudStorageConfig(bearer)
            if (!resp.isSuccessful) {
                throw IllegalStateException(parseApiError(resp.errorBody()?.string(), resp.code()))
            }
            Unit
        }
    }

    suspend fun fetchCloudStorageStats(adminUser: UserProfile): Result<CloudStorageStats> = withContext(Dispatchers.IO) {
        runCatching {
            requireAdmin(adminUser)
            val (api, bearer) = requireR2ApiAndToken()
            val resp = api.getCloudStorageStats(bearer)
            if (!resp.isSuccessful || resp.body() == null) {
                throw IllegalStateException(parseApiError(resp.errorBody()?.string(), resp.code()))
            }
            resp.body()!!.toDomain()
        }
    }

    suspend fun uploadAdminFileToR2(
        adminUser: UserProfile,
        uri: Uri,
        category: R2AssetCategory,
        onProgress: (Float) -> Unit
    ): Result<CloudStorageFileItem> = withContext(Dispatchers.IO) {
        requireAdmin(adminUser)
        val (api, bearer) = runCatching { requireR2ApiAndToken() }.getOrElse { return@withContext Result.failure(it) }
        val fileName = resolveDisplayName(uri) ?: "upload_${System.currentTimeMillis()}"
        val mime = context.contentResolver.getType(uri) ?: inferMimeType(fileName, category)
        val tempFile = File(context.cacheDir, "r2_up_${System.currentTimeMillis()}_${fileName.replace(Regex("[^a-zA-Z0-9._-]"), "_")}")

        return@withContext try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(tempFile).use { output ->
                    input.copyTo(output)
                }
            } ?: throw IllegalArgumentException("Unable to open selected file.")

            val totalBytes = tempFile.length()
            if (totalBytes <= 0L) throw IllegalArgumentException("Selected file is empty.")
            onProgress(0.05f)

            val item = if (totalBytes <= 5L * 1024L * 1024L) {
                val bytes = tempFile.readBytes()
                onProgress(0.45f)
                val resp = api.uploadAdminFileToR2(
                    bearerToken = bearer,
                    fileName = fileName,
                    category = category.wireName,
                    appId = null,
                    body = bytes.toRequestBody(mime.toMediaType())
                )
                if (!resp.isSuccessful || resp.body() == null) {
                    throw IllegalStateException(parseApiError(resp.errorBody()?.string(), resp.code()))
                }
                onProgress(1f)
                resp.body()!!.toDomain()
            } else {
                val sha = ApkAnalyzer.computeSha256(tempFile)
                val initResp = api.initMultipartUpload(
                    bearerToken = bearer,
                    body = MultipartInitRequest(
                        packageName = "admin.storage.file",
                        fileName = fileName,
                        totalBytes = totalBytes,
                        sha256 = sha,
                        signatureHash = "admin-direct",
                        versionCode = 1L,
                        kind = category.wireName,
                        contentType = mime
                    )
                )
                val chunkSize = initResp.chunkSize.coerceIn(256 * 1024, 5 * 1024 * 1024)
                val totalParts = ((totalBytes + chunkSize - 1) / chunkSize).toInt().coerceAtLeast(1)
                var uploaded = 0L
                FileInputStream(tempFile).use { input ->
                    val buf = ByteArray(chunkSize)
                    for (part in 1..totalParts) {
                        val read = input.read(buf)
                        if (read <= 0) break
                        val partResp = api.uploadPart(
                            bearerToken = bearer,
                            uploadId = initResp.uploadId,
                            partNumber = part,
                            chunk = buf.copyOf(read).toRequestBody("application/octet-stream".toMediaType())
                        )
                        if (!partResp.isSuccessful) {
                            throw IllegalStateException(parseApiError(partResp.errorBody()?.string(), partResp.code()))
                        }
                        uploaded += read
                        onProgress((0.05f + 0.90f * (uploaded.toFloat() / totalBytes.toFloat())).coerceIn(0.05f, 0.95f))
                    }
                }
                val compResp = api.completeMultipartUpload(bearer, initResp.uploadId)
                if (!compResp.isSuccessful) {
                    throw IllegalStateException(parseApiError(compResp.errorBody()?.string(), compResp.code()))
                }
                val compMap = compResp.body().orEmpty()
                onProgress(1f)
                CloudStorageFileItem(
                    r2Key = compMap["r2Key"].orEmpty(),
                    fileName = compMap["fileName"] ?: fileName,
                    category = category,
                    contentType = mime,
                    sizeBytes = totalBytes,
                    appId = null,
                    downloadUrl = compMap["downloadUrl"].orEmpty(),
                    uploadedAt = System.currentTimeMillis()
                )
            }
            Result.success(item)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            tempFile.delete()
        }
    }

    suspend fun deleteR2File(adminUser: UserProfile, r2Key: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            requireAdmin(adminUser)
            val (api, bearer) = requireR2ApiAndToken()
            val resp = api.deleteCloudStorageFile(bearer, r2Key)
            if (!resp.isSuccessful) {
                throw IllegalStateException(parseApiError(resp.errorBody()?.string(), resp.code()))
            }
            Unit
        }
    }

    private fun resolveDisplayName(uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull()?.takeIf { it.isNotBlank() } ?: uri.lastPathSegment?.substringAfterLast('/')
    }

    private fun inferMimeType(fileName: String, category: R2AssetCategory): String {
        val lower = fileName.lowercase()
        return when {
            lower.endsWith(".apk") || category == R2AssetCategory.APK -> "application/vnd.android.package-archive"
            lower.endsWith(".zip") || category == R2AssetCategory.ZIP -> "application/zip"
            lower.endsWith(".png") -> "image/png"
            lower.endsWith(".webp") -> "image/webp"
            lower.endsWith(".jpg") || lower.endsWith(".jpeg") -> "image/jpeg"
            lower.endsWith(".mp4") -> "video/mp4"
            else -> "application/octet-stream"
        }
    }

    suspend fun deleteAccountAndData(userId: String) {
        val baseUrl = prefs.workerBaseUrl.first()
        val remoteApi = CloudflareApiService.create(baseUrl)
        val token = authRepo.getFirebaseIdToken()
        if (remoteApi != null && token != null) {
            try {
                remoteApi.deleteAccountAndData("Bearer $token")
            } catch (_: Exception) {
            }
        }
        firestoreSync.stopAllListeners()
        firestoreSync.deleteUserCloudData(userId)
        dao.clearWishlistForUser(userId)
        dao.clearDownloadsForUser(userId)
        dao.clearNotificationsForUser(userId)
        dao.deleteAppsByDeveloper(userId)
        dao.deleteDeveloper(userId)
        dao.deleteUser(userId)
        authRepo.signOut()
    }
}

private fun R2ConfigDto.toDomain() = CloudStorageConfig(
    configured = configured,
    accountId = accountId,
    bucketName = bucketName,
    endpointUrl = endpointUrl,
    publicDomain = publicDomain,
    accessKeyIdMasked = accessKeyIdMasked,
    hasSecretKey = hasSecretKey,
    status = R2ConnectionStatus.fromWire(status),
    lastError = lastError,
    lastTestedAt = lastTestedAt,
    updatedAt = updatedAt,
    encryptionSecretReady = encryptionSecretReady
)

private fun R2ConnectionTestDto.toDomain() = CloudStorageTestResult(
    ok = ok,
    status = R2ConnectionStatus.fromWire(status),
    message = message,
    latencyMs = latencyMs,
    checkedAt = checkedAt
)

private fun R2FileItemDto.toDomain() = CloudStorageFileItem(
    r2Key = r2Key,
    fileName = fileName,
    category = R2AssetCategory.fromWire(category),
    contentType = contentType,
    sizeBytes = sizeBytes,
    appId = appId,
    downloadUrl = downloadUrl,
    uploadedAt = uploadedAt
)

private fun R2StorageStatsDto.toDomain() = CloudStorageStats(
    status = R2ConnectionStatus.fromWire(status),
    totalBytesUsed = totalBytesUsed,
    totalFiles = totalFiles,
    totalApkFiles = totalApkFiles,
    totalZipFiles = totalZipFiles,
    otherFiles = otherFiles,
    quotaBytes = quotaBytes,
    quotaNote = quotaNote.ifBlank { "Auto-scaling Cloudflare R2 storage (no fixed cap) • Permanent across reinstalls" },
    lastError = lastError,
    files = files.map { it.toDomain() }
)

private fun DeveloperEntity.toDomain() = DeveloperProfile(
    userId = userId,
    mobileNumber = mobileNumber,
    fullName = fullName,
    dateOfBirth = dateOfBirth,
    address = address,
    privacyAccepted = privacyAccepted,
    createdAt = createdAt,
    updatedAt = updatedAt
)

private fun CategoryEntity.toDomain() = AppCategory(
    id = id,
    nameEn = nameEn,
    nameBn = nameBn,
    isGame = isGame,
    iconKey = iconKey
)

private fun BannerEntity.toDomain() = BannerItem(
    id = id,
    titleEn = titleEn,
    titleBn = titleBn,
    subtitleEn = subtitleEn,
    subtitleBn = subtitleBn,
    badgeEn = badgeEn,
    badgeBn = badgeBn,
    drawableKey = drawableKey,
    targetAppId = targetAppId,
    active = active
)

private fun AppEntity.toDomain() = StoreApp(
    id = id,
    packageName = packageName,
    name = name,
    shortDesc = shortDesc,
    fullDesc = fullDesc,
    whatsNew = whatsNew,
    developerId = developerId,
    developerName = developerName,
    isGame = isGame,
    categoryId = categoryId,
    versionName = versionName,
    versionCode = versionCode,
    sizeBytes = sizeBytes,
    minSdk = minSdk,
    sha256 = sha256,
    signatureHash = signatureHash,
    permissions = if (permissionsJoined.isBlank()) emptyList() else permissionsJoined.split("\n").filter { it.isNotBlank() },
    iconPath = iconPath,
    screenshotPaths = if (screenshotsJoined.isBlank()) emptyList() else screenshotsJoined.split("\n").filter { it.isNotBlank() },
    videoPath = videoPath,
    apkPath = apkPath,
    status = enumValues<AppStatus>().firstOrNull { it.name == status } ?: AppStatus.PENDING,
    rejectionReason = rejectionReason,
    scanResult = enumValues<ScanStatus>().firstOrNull { it.name == scanResult } ?: ScanStatus.CLEAN,
    scanDetails = scanDetails,
    isFeatured = isFeatured,
    ratingAvg = ratingAvg,
    ratingCount = ratingCount,
    downloadsCount = downloadsCount,
    createdAt = createdAt,
    updatedAt = updatedAt
)

private fun ReviewEntity.toDomain() = AppReview(
    id = id,
    appId = appId,
    userId = userId,
    userName = userName,
    rating = rating,
    comment = comment,
    createdAt = createdAt
)

private fun NotificationEntity.toDomain() = StoreNotification(
    id = id,
    userId = userId,
    title = title,
    body = body,
    type = type,
    targetAppId = targetAppId,
    isRead = isRead,
    createdAt = createdAt
)
