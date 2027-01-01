package com.example.model

enum class AppStatus {
    PENDING,
    PUBLISHED,
    REJECTED,
    REMOVED
}

enum class ScanStatus {
    CLEAN,
    SCANNING,
    FLAGGED
}

enum class ThemeMode {
    SYSTEM,
    LIGHT,
    DARK
}

enum class AppLanguage {
    EN,
    BN
}

enum class DownloadStatus {
    IDLE,
    DOWNLOADING,
    PAUSED,
    VERIFYING,
    READY_TO_INSTALL,
    INSTALLED,
    FAILED
}

enum class UploadStatus {
    IDLE,
    UPLOADING,
    PAUSED,
    SCANNING,
    COMPLETED,
    FAILED
}

data class UserProfile(
    val uid: String,
    val email: String,
    val displayName: String,
    val photoUrl: String? = null,
    val emailVerified: Boolean = true,
    val isAdmin: Boolean = false,
    val isBlocked: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val lastLoginAt: Long = System.currentTimeMillis()
)

data class DeveloperProfile(
    val userId: String,
    val mobileNumber: String,
    val fullName: String,
    val dateOfBirth: String,
    val address: String,
    val privacyAccepted: Boolean,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

data class AppCategory(
    val id: String,
    val nameEn: String,
    val nameBn: String,
    val isGame: Boolean,
    val iconKey: String
)

data class BannerItem(
    val id: String,
    val titleEn: String,
    val titleBn: String,
    val subtitleEn: String,
    val subtitleBn: String,
    val badgeEn: String,
    val badgeBn: String,
    val drawableKey: String,
    val targetAppId: String? = null,
    val active: Boolean = true
)

data class StoreApp(
    val id: String,
    val packageName: String,
    val name: String,
    val shortDesc: String,
    val fullDesc: String,
    val whatsNew: String,
    val developerId: String,
    val developerName: String,
    val isGame: Boolean,
    val categoryId: String,
    val versionName: String,
    val versionCode: Long,
    val sizeBytes: Long,
    val minSdk: Int = 26,
    val sha256: String,
    val signatureHash: String,
    val permissions: List<String>,
    val iconPath: String,
    val screenshotPaths: List<String>,
    val videoPath: String? = null,
    val apkPath: String,
    val status: AppStatus,
    val rejectionReason: String? = null,
    val scanResult: ScanStatus = ScanStatus.CLEAN,
    val scanDetails: String = "AI Safety & SHA-256 verified",
    val isFeatured: Boolean = false,
    val ratingAvg: Double = 0.0,
    val ratingCount: Int = 0,
    val downloadsCount: Long = 0L,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

data class AppReview(
    val id: String,
    val appId: String,
    val userId: String,
    val userName: String,
    val rating: Int,
    val comment: String,
    val createdAt: Long = System.currentTimeMillis()
)

data class AppReport(
    val id: String,
    val appId: String,
    val reporterId: String,
    val reason: String,
    val details: String,
    val createdAt: Long = System.currentTimeMillis()
)

data class DownloadTaskState(
    val appId: String,
    val status: DownloadStatus = DownloadStatus.IDLE,
    val progress: Float = 0f,
    val speedBytesPerSec: Long = 0L,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val localApkPath: String? = null,
    val errorMessage: String? = null
)

data class UploadTaskState(
    val uploadId: String = "",
    val status: UploadStatus = UploadStatus.IDLE,
    val progress: Float = 0f,
    val speedBytesPerSec: Long = 0L,
    val etaSeconds: Long = 0L,
    val uploadedBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val currentPart: Int = 0,
    val totalParts: Int = 0,
    val completedApp: StoreApp? = null,
    val errorMessage: String? = null
)

data class StoreNotification(
    val id: String,
    val userId: String,
    val title: String,
    val body: String,
    val type: String,
    val targetAppId: String? = null,
    val isRead: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
)

data class DailyMetricPoint(
    val label: String,
    val downloads: Int,
    val logins: Int,
    val uploads: Int
)

data class AdminDashboardStats(
    val totalUsers: Int,
    val newUsersToday: Int,
    val loginsToday: Int,
    val totalApps: Int,
    val pendingApps: Int,
    val totalDownloads: Long,
    val storageUsedBytes: Long,
    val series7Days: List<DailyMetricPoint>,
    val series30Days: List<DailyMetricPoint>
)

data class ApkMetadata(
    val packageName: String,
    val appLabel: String,
    val versionName: String,
    val versionCode: Long,
    val minSdk: Int,
    val sizeBytes: Long,
    val sha256: String,
    val signatureHash: String,
    val permissions: List<String>,
    val extractedIconPath: String?,
    val isValidApk: Boolean,
    val scanDetails: String
)

data class AiSearchMatch(
    val app: StoreApp,
    val reason: String,
    val score: Float
)

data class AiSearchResult(
    val matches: List<AiSearchMatch>,
    val usedAi: Boolean,
    val fallbackReason: String? = null
)

data class AiSecurityCheckResult(
    val isSafe: Boolean,
    val riskLevel: String,
    val summary: String,
    val usedAi: Boolean
)

data class AiSettingsConfig(
    val useCustomApi: Boolean = false,
    val apiKey: String = "",
    val modelName: String = "sweet-neural-pro",
    val aiSecurityEnabled: Boolean = true
)

data class BotSourceLink(
    val title: String,
    val uri: String,
    val domain: String
)

data class BotChatMessage(
    val id: String,
    val isUser: Boolean,
    val text: String,
    val recommendedAppIds: List<String> = emptyList(),
    val sources: List<BotSourceLink> = emptyList(),
    val isStreaming: Boolean = false,
    val timestamp: Long = System.currentTimeMillis()
)

enum class R2ConnectionStatus(val label: String) {
    DISCONNECTED("Disconnected"),
    CONNECTED("Connected"),
    CONFIGURATION_ERROR("Configuration Error");

    companion object {
        fun fromWire(raw: String?): R2ConnectionStatus = when (raw?.trim()?.uppercase()) {
            "CONNECTED" -> CONNECTED
            "CONFIGURATION_ERROR" -> CONFIGURATION_ERROR
            else -> DISCONNECTED
        }
    }
}

enum class R2AssetCategory(val wireName: String, val label: String) {
    APK("APK", "APK"),
    ZIP("ZIP", "ZIP"),
    ICON("ICON", "App Icon"),
    SCREENSHOT("SCREENSHOT", "Screenshot"),
    IMAGE("IMAGE", "Image"),
    OTHER("OTHER", "Other");

    companion object {
        fun fromWire(raw: String?): R2AssetCategory =
            enumValues<R2AssetCategory>().firstOrNull { it.wireName.equals(raw?.trim(), ignoreCase = true) }
                ?: OTHER
    }
}

data class CloudStorageConfig(
    val configured: Boolean = false,
    val accountId: String = "",
    val bucketName: String = "",
    val endpointUrl: String = "",
    val publicDomain: String = "",
    val accessKeyIdMasked: String = "",
    val hasSecretKey: Boolean = false,
    val status: R2ConnectionStatus = R2ConnectionStatus.DISCONNECTED,
    val lastError: String? = null,
    val lastTestedAt: Long? = null,
    val updatedAt: Long? = null,
    val encryptionSecretReady: Boolean = true
)

data class CloudStorageTestResult(
    val ok: Boolean,
    val status: R2ConnectionStatus,
    val message: String,
    val latencyMs: Long = 0L,
    val checkedAt: Long = System.currentTimeMillis()
)

data class CloudStorageFileItem(
    val r2Key: String,
    val fileName: String,
    val category: R2AssetCategory,
    val contentType: String,
    val sizeBytes: Long,
    val appId: String? = null,
    val downloadUrl: String,
    val uploadedAt: Long
)

data class CloudStorageStats(
    val status: R2ConnectionStatus = R2ConnectionStatus.DISCONNECTED,
    val totalBytesUsed: Long = 0L,
    val totalFiles: Int = 0,
    val totalApkFiles: Int = 0,
    val totalZipFiles: Int = 0,
    val otherFiles: Int = 0,
    val quotaBytes: Long? = null,
    val quotaNote: String = "Connect Cloudflare R2 credentials for auto-scaling permanent storage.",
    val lastError: String? = null,
    val files: List<CloudStorageFileItem> = emptyList()
)

