package com.example.data.remote

import android.content.Context
import android.util.Base64
import android.util.Log
import androidx.annotation.Keep
import com.example.R
import com.example.data.auth.ADMIN_EMAIL
import com.example.data.auth.isFirebaseConfigured
import com.example.data.local.AppEntity
import com.example.data.local.BannerEntity
import com.example.data.local.CategoryEntity
import com.example.data.local.DeveloperEntity
import com.example.data.local.DownloadRecordEntity
import com.example.data.local.NotificationEntity
import com.example.data.local.PreferencesManager
import com.example.data.local.ReviewEntity
import com.example.data.local.StoreDao
import com.example.data.local.UserEntity
import com.example.data.local.WishlistEntity
import com.example.model.AppStatus
import com.example.model.ScanStatus
import com.example.model.UserProfile
import com.example.notifications.NotificationHelper
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.Timestamp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.QuerySnapshot
import com.google.firebase.firestore.ServerTimestamp
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.Source
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.ConnectionPool
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

private const val TAG = "FirestoreSync"

enum class OperationType {
    CREATE,
    UPDATE,
    DELETE,
    LIST,
    GET,
    WRITE
}

@Keep
@IgnoreExtraProperties
data class FsAppDoc(
    val packageName: String = "",
    val name: String = "",
    val shortDesc: String = "",
    val fullDesc: String = "",
    val whatsNew: String = "",
    val developerId: String = "",
    val developerName: String = "",
    val isGame: Boolean = false,
    val categoryId: String = "",
    val versionName: String = "1.0.0",
    val versionCode: Long = 1L,
    val sizeBytes: Long = 1L,
    val minSdk: Int = 26,
    val sha256: String = "",
    val signatureHash: String = "",
    val permissions: List<String> = emptyList(),
    val iconPath: String = "",
    val screenshotPaths: List<String> = emptyList(),
    val videoPath: String? = null,
    val apkPath: String = "",
    val status: String = AppStatus.PENDING.name,
    val rejectionReason: String? = null,
    val scanResult: String = ScanStatus.CLEAN.name,
    val scanDetails: String = "",
    val isFeatured: Boolean = false,
    val ratingAvg: Double = 0.0,
    val ratingCount: Int = 0,
    val downloadsCount: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

class FirestoreStoreSync(
    private val context: Context,
    private val dao: StoreDao,
    private val prefs: PreferencesManager? = null,
    private val cloudEnabled: Boolean = true
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val registrations = mutableListOf<ListenerRegistration>()
    private var activeUid: String? = null
    private val sessionStartedAtMs = System.currentTimeMillis()
    private val notifiedNewAppIds = mutableSetOf<String>()
    private val notifiedAlertIds = mutableSetOf<String>()
    @Volatile
    private var bannersCustomizedRemote = false
    @Volatile
    private var categoriesCustomizedRemote = false

    private val _isInitialCatalogSynced = MutableStateFlow(!cloudEnabled)
    val isInitialCatalogSynced: StateFlow<Boolean> = _isInitialCatalogSynced.asStateFlow()

    private val _catalogSyncError = MutableStateFlow<String?>(null)
    val catalogSyncError: StateFlow<String?> = _catalogSyncError.asStateFlow()

    private val restClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .protocols(listOf(Protocol.HTTP_2, Protocol.HTTP_1_1))
            .connectionPool(ConnectionPool(8, 2, TimeUnit.MINUTES))
            .connectTimeout(15, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .callTimeout(45, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    private fun dbOrNull(): FirebaseFirestore? {
        if (!cloudEnabled) return null
        if (!isFirebaseConfigured(context)) return null
        return try {
            val databaseId = context.getString(R.string.firestore_database_id)
            FirebaseFirestore.getInstance(databaseId)
        } catch (e: Exception) {
            Log.w(TAG, "Unable to get named Firestore instance: ${e.message}")
            null
        }
    }

    private fun requireDbForWrite(): FirebaseFirestore? {
        if (!cloudEnabled) return null
        return dbOrNull() ?: throw IllegalStateException("Cloud database is not configured.")
    }

    private fun firestoreProjectAndDbOrNull(): Pair<String, String>? {
        if (!cloudEnabled || !isFirebaseConfigured(context)) return null
        val projectId = runCatching { FirebaseApp.getInstance().options.projectId }.getOrNull()
            ?.takeIf { it.isNotBlank() } ?: return null
        val dbId = runCatching { context.getString(R.string.firestore_database_id) }.getOrNull()
            ?.takeIf { it.isNotBlank() } ?: return null
        return projectId to dbId
    }

    private suspend fun getFirebaseIdToken(forceRefresh: Boolean = false): String? {
        if (!cloudEnabled || !isFirebaseConfigured(context)) return null
        return withTimeoutOrNull(8_000L) {
            runCatching { Firebase.auth.currentUser?.getIdToken(forceRefresh)?.await()?.token }.getOrNull()
        }
    }

    private suspend fun getAppCheckTokenQuick(): String? {
        if (!cloudEnabled || !isFirebaseConfigured(context)) return null
        return withTimeoutOrNull(800L) {
            runCatching { FirebaseAppCheck.getInstance().getAppCheckToken(false).await().token }.getOrNull()
        }
    }

    private suspend fun restCommitWrite(writes: JSONArray) {
        val (projectId, dbId) = firestoreProjectAndDbOrNull()
            ?: throw IllegalStateException("Cloud database is not configured.")
        val url = "https://firestore.googleapis.com/v1/projects/$projectId/databases/$dbId/documents:commit"
        val jsonMedia = "application/json; charset=utf-8".toMediaType()
        val bodyStr = JSONObject().put("writes", writes).toString()

        var token = getFirebaseIdToken(false)
            ?: throw IllegalStateException("Sign-in session expired. Please sign in again.")
        val appCheckToken = getAppCheckTokenQuick()

        var lastError: Exception? = null
        for (attempt in 1..5) {
            try {
                val reqBuilder = Request.Builder()
                    .url(url)
                    .post(bodyStr.toRequestBody(jsonMedia))
                    .header("Authorization", "Bearer $token")
                if (!appCheckToken.isNullOrBlank()) {
                    reqBuilder.header("X-Firebase-AppCheck", appCheckToken)
                }
                restClient.newCall(reqBuilder.build()).execute().use { resp ->
                    if (resp.isSuccessful) return
                    val errBody = resp.body?.string().orEmpty()
                    if (resp.code == 401 && attempt < 5) {
                        token = getFirebaseIdToken(true) ?: token
                        throw IOException("Auth refreshed after 401")
                    }
                    if (resp.code == 429) {
                        val isDailyOrProjectQuota = errBody.contains("daily", ignoreCase = true) ||
                            errBody.contains("free tier", ignoreCase = true) ||
                            errBody.contains("Quota limit exceeded", ignoreCase = true) ||
                            errBody.contains("enable billing", ignoreCase = true)
                        if (isDailyOrProjectQuota || attempt >= 5) {
                            throw CloudQuotaExceededException(
                                "Daily database write quota exceeded on this Firebase project. Enable Firebase Storage (5 GB free) or Cloudflare R2 Worker for unlimited APK uploads, or retry after daily reset."
                            )
                        }
                        throw IOException("Rate limited (HTTP 429)")
                    }
                    if (resp.code in listOf(408, 500, 502, 503, 504) && attempt < 5) {
                        throw IOException("HTTP ${resp.code}: ${errBody.take(220)}")
                    }
                    throw IllegalStateException("Cloud write rejected (HTTP ${resp.code}): ${errBody.take(260)}")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: CloudQuotaExceededException) {
                throw e
            } catch (e: IllegalStateException) {
                throw e
            } catch (e: Exception) {
                lastError = e
                if (attempt >= 5) throw e
                val isRateErr = e.message?.contains("429") == true
                val backoffMs = if (isRateErr) (1500L * attempt).coerceAtMost(5000L) else (350L * attempt).coerceAtMost(2000L)
                delay(backoffMs)
            }
        }
        throw (lastError ?: IllegalStateException("Cloud write failed"))
    }

    private suspend fun restGetDocument(docRelPath: String): JSONObject? {
        val (projectId, dbId) = firestoreProjectAndDbOrNull() ?: return null
        val url = "https://firestore.googleapis.com/v1/projects/$projectId/databases/$dbId/documents/$docRelPath"
        var token = getFirebaseIdToken(false) ?: return null
        val appCheckToken = getAppCheckTokenQuick()

        var lastError: Exception? = null
        for (attempt in 1..4) {
            try {
                val reqBuilder = Request.Builder()
                    .url(url)
                    .get()
                    .header("Authorization", "Bearer $token")
                if (!appCheckToken.isNullOrBlank()) {
                    reqBuilder.header("X-Firebase-AppCheck", appCheckToken)
                }
                restClient.newCall(reqBuilder.build()).execute().use { resp ->
                    if (resp.code == 404) return null
                    if (resp.isSuccessful) {
                        val txt = resp.body?.string().orEmpty()
                        return JSONObject(txt)
                    }
                    if (resp.code == 401 && attempt < 4) {
                        token = getFirebaseIdToken(true) ?: token
                        throw IOException("Auth refreshed after 401")
                    }
                    if (resp.code in listOf(408, 429, 500, 502, 503, 504) && attempt < 4) {
                        throw IOException("HTTP ${resp.code}")
                    }
                    val errBody = resp.body?.string().orEmpty()
                    throw IllegalStateException("Cloud read failed (HTTP ${resp.code}): ${errBody.take(200)}")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: IllegalStateException) {
                throw e
            } catch (e: Exception) {
                lastError = e
                if (attempt >= 4) throw e
                delay((300L * attempt).coerceAtMost(1500L))
            }
        }
        throw (lastError ?: IllegalStateException("Cloud read failed"))
    }

    private fun isCurrentUserVerifiedAdmin(): Boolean {
        val u = runCatching { Firebase.auth.currentUser }.getOrNull() ?: return false
        return u.email.equals(ADMIN_EMAIL, ignoreCase = true) && u.isEmailVerified
    }

    private suspend fun <T> retryTransient(attempts: Int = 6, block: suspend () -> T): T {
        var lastError: Exception? = null
        for (attempt in 1..attempts) {
            try {
                return block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                lastError = e
                val code = generateSequence<Throwable>(e) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()?.code
                val nonRetryable = code == FirebaseFirestoreException.Code.PERMISSION_DENIED ||
                    code == FirebaseFirestoreException.Code.INVALID_ARGUMENT ||
                    code == FirebaseFirestoreException.Code.UNAUTHENTICATED
                if (nonRetryable || attempt >= attempts) throw e
                delay((400L * attempt).coerceAtMost(3500L))
            }
        }
        throw (lastError ?: IllegalStateException("Cloud operation failed"))
    }

    fun handleFirestoreError(
        error: Exception,
        operationType: OperationType,
        path: String
    ) {
        val fsEx = generateSequence<Throwable>(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        val user = runCatching { Firebase.auth.currentUser }.getOrNull()
        val providerArray = JSONArray().apply {
            user?.providerData?.forEach { info ->
                put(
                    JSONObject().apply {
                        put("providerId", info.providerId)
                        put("displayName", info.displayName)
                        put("email", info.email)
                    }
                )
            }
        }
        val payload = JSONObject().apply {
            put("error", fsEx?.message ?: error.message ?: "Unknown Firestore error")
            put("code", fsEx?.code?.name ?: "UNKNOWN")
            put("operationType", operationType.name.lowercase())
            put("path", path)
            put("authInfo", JSONObject().apply {
                put("userId", user?.uid)
                put("email", user?.email)
                put("emailVerified", user?.isEmailVerified)
                put("providerInfo", providerArray)
            })
        }
        Log.e(TAG, "Firestore Error: $payload", error)
    }

    fun startListenersForUser(user: UserProfile) {
        if (activeUid == user.uid && registrations.isNotEmpty()) return
        stopAllListeners()
        val db = dbOrNull() ?: run {
            _isInitialCatalogSynced.value = true
            return
        }
        activeUid = user.uid
        _isInitialCatalogSynced.value = false
        _catalogSyncError.value = null

        scope.launch {
            refreshPublishedCatalogNow(user.uid)
        }

        // 1. Published apps catalog (matches allow list: status == 'PUBLISHED')
        var publishedSnapshotCount = 0
        registrations += db.collection("apps")
            .whereEqualTo("status", AppStatus.PUBLISHED.name)
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    handleFirestoreError(err, OperationType.LIST, "apps[published]")
                    _catalogSyncError.value = err.localizedMessage ?: "Failed to sync catalog"
                    _isInitialCatalogSynced.value = true
                    return@addSnapshotListener
                }
                val docs = snap?.documents ?: return@addSnapshotListener
                if (snap.metadata.isFromCache && docs.isEmpty()) {
                    // Wait for server confirmation before marking initial sync done or clearing Room
                    return@addSnapshotListener
                }
                val isSubsequentUpdate = publishedSnapshotCount > 0
                publishedSnapshotCount++
                scope.launch {
                    val entities = docs.mapNotNull { doc -> doc.toAppEntityOrNull() }
                    entities.forEach { entity ->
                        val isNewSinceSession = entity.updatedAt > sessionStartedAtMs &&
                            entity.developerId != user.uid &&
                            notifiedNewAppIds.add(entity.id)
                        if (isSubsequentUpdate && isNewSinceSession) {
                            val existingLocal = dao.getAppById(entity.id)
                            if (existingLocal == null || existingLocal.status != AppStatus.PUBLISHED.name) {
                                NotificationHelper.showAlertNotification(
                                    context = context,
                                    channelId = NotificationHelper.CHANNEL_ANNOUNCEMENTS,
                                    notificationId = ("new_${entity.id}").hashCode(),
                                    title = "New on Sweet App: ${entity.name}",
                                    body = "${entity.shortDesc.ifBlank { "Tap to view & install on Sweet App" }} • By ${entity.developerName}",
                                    targetAppId = entity.id,
                                    iconPath = entity.iconPath
                                )
                            }
                        }
                    }
                    dao.syncPublishedApps(entities)
                    _catalogSyncError.value = null
                    _isInitialCatalogSynced.value = true
                }
            }

        // 2. Developer own apps (or all apps if verified Admin)
        val devQuery = if (user.isAdmin) {
            db.collection("apps")
        } else {
            db.collection("apps").whereEqualTo("developerId", user.uid)
        }
        registrations += devQuery.addSnapshotListener { snap, err ->
            if (err != null) {
                handleFirestoreError(err, OperationType.LIST, "apps[scope]")
                return@addSnapshotListener
            }
            val docs = snap?.documents ?: return@addSnapshotListener
            scope.launch {
                val entities = docs.mapNotNull { it.toAppEntityOrNull() }
                if (entities.isNotEmpty()) dao.upsertApps(entities)
            }
        }

        // 3. Store taxonomy: Categories & Banners
        registrations += db.collection("categories").addSnapshotListener { snap, err ->
            if (err != null) {
                handleFirestoreError(err, OperationType.LIST, "categories")
                return@addSnapshotListener
            }
            val docs = snap?.documents ?: return@addSnapshotListener
            if (snap.metadata.isFromCache && docs.isEmpty()) return@addSnapshotListener
            scope.launch {
                val items = docs.mapNotNull { doc ->
                    val nameEn = doc.getString("nameEn") ?: return@mapNotNull null
                    CategoryEntity(
                        id = doc.id,
                        nameEn = nameEn,
                        nameBn = doc.getString("nameBn") ?: nameEn,
                        isGame = doc.getBoolean("isGame") ?: false,
                        iconKey = doc.getString("iconKey") ?: "apps"
                    )
                }
                if (items.isNotEmpty() || categoriesCustomizedRemote) {
                    dao.replaceCategories(items)
                }
            }
        }

        registrations += db.collection("banners").addSnapshotListener { snap, err ->
            if (err != null) {
                handleFirestoreError(err, OperationType.LIST, "banners")
                return@addSnapshotListener
            }
            val docs = snap?.documents ?: return@addSnapshotListener
            if (snap.metadata.isFromCache && docs.isEmpty()) return@addSnapshotListener
            scope.launch {
                val items = docs.mapNotNull { doc ->
                    val drawableKey = doc.getString("drawableKey") ?: return@mapNotNull null
                    val titleEn = doc.getString("titleEn").orEmpty()
                    BannerEntity(
                        id = doc.id,
                        titleEn = titleEn,
                        titleBn = doc.getString("titleBn") ?: titleEn,
                        subtitleEn = doc.getString("subtitleEn").orEmpty(),
                        subtitleBn = doc.getString("subtitleBn").orEmpty(),
                        badgeEn = doc.getString("badgeEn").orEmpty(),
                        badgeBn = doc.getString("badgeBn").orEmpty(),
                        drawableKey = drawableKey,
                        targetAppId = doc.getString("targetAppId"),
                        active = doc.getBoolean("active") ?: true
                    )
                }
                if (items.isNotEmpty() || bannersCustomizedRemote) {
                    dao.replaceBanners(items)
                }
            }
        }

        registrations += db.collection("store_config").document("branding")
            .addSnapshotListener { doc, err ->
                if (err != null) {
                    handleFirestoreError(err, OperationType.GET, "store_config/branding")
                    return@addSnapshotListener
                }
                if (doc != null) {
                    val customLogoPath = if (doc.exists()) doc.getString("customLogoPath").orEmpty() else ""
                    val workerUrl = if (doc.exists()) doc.getString("workerBaseUrl") else null
                    val remoteBannersCustom = doc.exists() && (doc.getBoolean("bannersCustomized") == true)
                    val remoteCategoriesCustom = doc.exists() && (doc.getBoolean("categoriesCustomized") == true)
                    bannersCustomizedRemote = remoteBannersCustom
                    categoriesCustomizedRemote = remoteCategoriesCustom
                    scope.launch {
                        if (customLogoPath.isBlank()) {
                            prefs?.clearCustomStoreLogoPath()
                        } else {
                            prefs?.saveCustomStoreLogoPath(customLogoPath)
                        }
                        if (workerUrl != null) {
                            prefs?.setWorkerBaseUrl(workerUrl)
                        }
                        if (remoteBannersCustom && !hasRemoteBanners()) {
                            dao.replaceBanners(emptyList())
                        }
                        if (remoteCategoriesCustom && !hasRemoteCategories()) {
                            dao.replaceCategories(emptyList())
                        }
                    }
                }
            }

        // 4. User-scoped subcollections: Wishlist, Downloads, Notifications, Developer Profile
        registrations += db.collection("users").document(user.uid).collection("wishlist")
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    handleFirestoreError(err, OperationType.LIST, "users/${user.uid}/wishlist")
                    return@addSnapshotListener
                }
                val docs = snap?.documents ?: return@addSnapshotListener
                scope.launch {
                    docs.forEach { doc ->
                        val appId = doc.getString("appId") ?: doc.id
                        val addedAt = doc.getTimestamp("addedAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                            ?.toDate()?.time ?: System.currentTimeMillis()
                        dao.addToWishlist(WishlistEntity(user.uid, appId, addedAt))
                    }
                }
            }

        registrations += db.collection("users").document(user.uid).collection("downloads")
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    handleFirestoreError(err, OperationType.LIST, "users/${user.uid}/downloads")
                    return@addSnapshotListener
                }
                val docs = snap?.documents ?: return@addSnapshotListener
                scope.launch {
                    docs.forEach { doc ->
                        val appId = doc.getString("appId") ?: doc.id
                        val versionCode = (doc.get("downloadedVersionCode") as? Number)?.toLong() ?: 1L
                        val downloadedAt = doc.getTimestamp("downloadedAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                            ?.toDate()?.time ?: System.currentTimeMillis()
                        val existing = dao.getDownloadRecord(user.uid, appId)
                        dao.upsertDownloadRecord(
                            DownloadRecordEntity(
                                userId = user.uid,
                                appId = appId,
                                downloadedVersionCode = versionCode,
                                localApkPath = existing?.localApkPath.orEmpty(),
                                downloadedAt = downloadedAt
                            )
                        )
                    }
                }
            }

        var notifSnapshotCount = 0
        registrations += db.collection("users").document(user.uid).collection("notifications")
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    handleFirestoreError(err, OperationType.LIST, "users/${user.uid}/notifications")
                    return@addSnapshotListener
                }
                val docs = snap?.documents ?: return@addSnapshotListener
                val isSubsequentUpdate = notifSnapshotCount > 0
                notifSnapshotCount++
                scope.launch {
                    docs.forEach { doc ->
                        val title = doc.getString("title") ?: return@forEach
                        val body = doc.getString("body").orEmpty()
                        val targetAppId = doc.getString("targetAppId")
                        val isRead = doc.getBoolean("isRead") ?: false
                        val createdAt = doc.getTimestamp("createdAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                            ?.toDate()?.time ?: System.currentTimeMillis()
                        dao.insertNotification(
                            NotificationEntity(
                                id = doc.id,
                                userId = user.uid,
                                title = title,
                                body = body,
                                type = doc.getString("type") ?: "INFO",
                                targetAppId = targetAppId,
                                isRead = isRead,
                                createdAt = createdAt
                            )
                        )
                        if (!isRead && isSubsequentUpdate && createdAt >= sessionStartedAtMs - 10_000L && notifiedAlertIds.add(doc.id)) {
                            val appIcon = targetAppId?.let { dao.getAppById(it)?.iconPath }
                            NotificationHelper.showAlertNotification(
                                context = context,
                                channelId = NotificationHelper.CHANNEL_ANNOUNCEMENTS,
                                notificationId = doc.id.hashCode(),
                                title = title,
                                body = body,
                                targetAppId = targetAppId,
                                iconPath = appIcon
                            )
                        }
                    }
                }
            }

        registrations += db.collection("developers").document(user.uid)
            .addSnapshotListener { doc, err ->
                if (err != null) {
                    handleFirestoreError(err, OperationType.GET, "developers/${user.uid}")
                    return@addSnapshotListener
                }
                if (doc != null && doc.exists()) {
                    scope.launch { doc.toDeveloperEntityOrNull()?.let { dao.upsertDeveloper(it) } }
                }
            }

        // 5. Admin-only real-time collections
        if (user.isAdmin) {
            registrations += db.collection("users").addSnapshotListener { snap, err ->
                if (err != null) {
                    handleFirestoreError(err, OperationType.LIST, "users")
                    return@addSnapshotListener
                }
                val docs = snap?.documents ?: return@addSnapshotListener
                scope.launch {
                    docs.forEach { doc ->
                        val email = doc.getString("email") ?: return@forEach
                        val createdAt = doc.getTimestamp("createdAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                            ?.toDate()?.time ?: System.currentTimeMillis()
                        val lastLogin = doc.getTimestamp("lastLoginAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                            ?.toDate()?.time ?: createdAt
                        dao.upsertUser(
                            UserEntity(
                                uid = doc.getString("uid") ?: doc.id,
                                email = email,
                                displayName = doc.getString("displayName") ?: email.substringBefore("@"),
                                photoUrl = doc.getString("photoUrl"),
                                emailVerified = doc.getBoolean("emailVerified") ?: false,
                                isAdmin = email.equals("asarulsk8695@gmail.com", ignoreCase = true) &&
                                    (doc.getBoolean("emailVerified") == true),
                                isBlocked = doc.getBoolean("isBlocked") ?: false,
                                createdAt = createdAt,
                                lastLoginAt = lastLogin
                            )
                        )
                    }
                }
            }

            registrations += db.collection("developers").addSnapshotListener { snap, err ->
                if (err != null) {
                    handleFirestoreError(err, OperationType.LIST, "developers")
                    return@addSnapshotListener
                }
                val docs = snap?.documents ?: return@addSnapshotListener
                scope.launch {
                    docs.forEach { doc -> doc.toDeveloperEntityOrNull()?.let { dao.upsertDeveloper(it) } }
                }
            }

            registrations += db.collection("admin_settings").document("ai_config")
                .addSnapshotListener { doc, err ->
                    if (err != null) {
                        handleFirestoreError(err, OperationType.GET, "admin_settings/ai_config")
                        return@addSnapshotListener
                    }
                    if (doc != null && doc.exists()) {
                        val useCustom = doc.getBoolean("useCustomApi") ?: false
                        val key = doc.getString("apiKey").orEmpty()
                        val model = doc.getString("modelName")?.takeIf { it.isNotBlank() } ?: "sweet-neural-pro"
                        if (key.isNotBlank() || !useCustom) {
                            scope.launch {
                                prefs?.saveCustomAiSettings(useCustom, key, model)
                            }
                        }
                    }
                }
        }
    }

    fun stopAllListeners() {
        registrations.forEach { runCatching { it.remove() } }
        registrations.clear()
        activeUid = null
        _isInitialCatalogSynced.value = !cloudEnabled
        _catalogSyncError.value = null
    }

    suspend fun refreshPublishedCatalogNow(currentUid: String? = activeUid) {
        val db = dbOrNull() ?: run {
            _isInitialCatalogSynced.value = true
            return
        }
        try {
            _catalogSyncError.value = null
            val snap: QuerySnapshot = retryTransient(attempts = 2) {
                db.collection("apps")
                    .whereEqualTo("status", AppStatus.PUBLISHED.name)
                    .get(Source.SERVER)
                    .await()
            }
            val entities = snap.documents.mapNotNull { it.toAppEntityOrNull() }
            dao.syncPublishedApps(entities)

            if (isCurrentUserVerifiedAdmin()) {
                runCatching {
                    val allSnap = db.collection("apps").get(Source.SERVER).await()
                    val allEntities = allSnap.documents.mapNotNull { it.toAppEntityOrNull() }
                    if (allEntities.isNotEmpty()) dao.upsertApps(allEntities)
                }
            } else if (!currentUid.isNullOrBlank()) {
                runCatching {
                    val ownSnap = db.collection("apps")
                        .whereEqualTo("developerId", currentUid)
                        .get(Source.SERVER)
                        .await()
                    val ownEntities = ownSnap.documents.mapNotNull { it.toAppEntityOrNull() }
                    if (ownEntities.isNotEmpty()) dao.upsertApps(ownEntities)
                }
            }
            _isInitialCatalogSynced.value = true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, "apps[refresh]")
            val fsEx = generateSequence<Throwable>(e) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            _catalogSyncError.value = fsEx?.localizedMessage ?: e.localizedMessage ?: "Unable to reach cloud catalog."
            _isInitialCatalogSynced.value = true
        }
    }

    suspend fun findAppByPackageName(packageName: String): AppEntity? {
        val local = dao.getAppByPackageName(packageName)
        if (local != null) return local
        val db = dbOrNull() ?: return null
        return try {
            val publishedSnap = db.collection("apps")
                .whereEqualTo("status", AppStatus.PUBLISHED.name)
                .whereEqualTo("packageName", packageName)
                .limit(1)
                .get()
                .await()
            publishedSnap.documents.firstOrNull()?.toAppEntityOrNull()?.also { dao.upsertApp(it) }
                ?: run {
                    val uid = activeUid ?: return@run null
                    val devSnap = db.collection("apps")
                        .whereEqualTo("developerId", uid)
                        .whereEqualTo("packageName", packageName)
                        .limit(1)
                        .get()
                        .await()
                    devSnap.documents.firstOrNull()?.toAppEntityOrNull()?.also { dao.upsertApp(it) }
                }
                ?: if (isCurrentUserVerifiedAdmin()) {
                    val adminSnap = db.collection("apps")
                        .whereEqualTo("packageName", packageName)
                        .limit(1)
                        .get()
                        .await()
                    adminSnap.documents.firstOrNull()?.toAppEntityOrNull()?.also { dao.upsertApp(it) }
                } else null
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    suspend fun fetchAppById(appId: String) {
        val db = dbOrNull() ?: return
        val path = "apps/$appId"
        try {
            val doc = db.collection("apps").document(appId).get().await()
            if (doc.exists()) {
                doc.toAppEntityOrNull()?.let { dao.upsertApp(it) }
            }
            val revSnap = db.collection("apps").document(appId).collection("reviews").get().await()
            val reviews = revSnap.documents.mapNotNull { revDoc ->
                val comment = revDoc.getString("comment") ?: return@mapNotNull null
                val createdAt = revDoc.getTimestamp("createdAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    ?.toDate()?.time ?: System.currentTimeMillis()
                ReviewEntity(
                    id = revDoc.id,
                    appId = appId,
                    userId = revDoc.getString("userId").orEmpty(),
                    userName = revDoc.getString("userName") ?: "Sweet App User",
                    rating = (revDoc.getLong("rating") ?: 5L).toInt().coerceIn(1, 5),
                    comment = comment,
                    createdAt = createdAt
                )
            }
            if (reviews.isNotEmpty()) dao.upsertReviews(reviews)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, path)
        }
    }

    suspend fun saveDeveloperProfile(dev: DeveloperEntity) {
        val db = requireDbForWrite() ?: return
        val path = "developers/${dev.userId}"
        try {
            val ref = db.collection("developers").document(dev.userId)
            val snap = ref.get().await()
            if (snap.exists()) {
                ref.update(
                    mapOf(
                        "mobileNumber" to dev.mobileNumber,
                        "fullName" to dev.fullName,
                        "dateOfBirth" to dev.dateOfBirth,
                        "address" to dev.address,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                ref.set(
                    mapOf(
                        "userId" to dev.userId,
                        "mobileNumber" to dev.mobileNumber,
                        "fullName" to dev.fullName,
                        "dateOfBirth" to dev.dateOfBirth,
                        "address" to dev.address,
                        "privacyAccepted" to dev.privacyAccepted,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            throw e
        }
    }

    suspend fun saveUploadedApp(app: AppEntity, isUpdate: Boolean) {
        if (!cloudEnabled) return
        val path = "apps/${app.id}"
        try {
            val perms = if (app.permissionsJoined.isBlank()) emptyList() else app.permissionsJoined.split("\n").filter { it.isNotBlank() }
            val shots = if (app.screenshotsJoined.isBlank()) emptyList() else app.screenshotsJoined.split("\n").filter { it.isNotBlank() }

            val restCoords = firestoreProjectAndDbOrNull()
            val restToken = if (restCoords != null) getFirebaseIdToken(false) else null
            if (restCoords != null && restToken != null) {
                val (projectId, dbId) = restCoords
                val docName = "projects/$projectId/databases/$dbId/documents/apps/${app.id}"
                val existsRemote = if (isUpdate) restGetDocument("apps/${app.id}") != null else false

                fun strArrayField(items: List<String>): JSONObject {
                    val vals = JSONArray()
                    items.forEach { vals.put(JSONObject().put("stringValue", it)) }
                    return JSONObject().put(
                        "arrayValue",
                        if (items.isEmpty()) JSONObject() else JSONObject().put("values", vals)
                    )
                }

                val fields = JSONObject().apply {
                    put("name", JSONObject().put("stringValue", app.name))
                    put("shortDesc", JSONObject().put("stringValue", app.shortDesc))
                    put("fullDesc", JSONObject().put("stringValue", app.fullDesc))
                    put("whatsNew", JSONObject().put("stringValue", app.whatsNew))
                    put("developerName", JSONObject().put("stringValue", app.developerName))
                    put("categoryId", JSONObject().put("stringValue", app.categoryId))
                    put("versionName", JSONObject().put("stringValue", app.versionName))
                    put("versionCode", JSONObject().put("integerValue", app.versionCode.toString()))
                    put("sizeBytes", JSONObject().put("integerValue", app.sizeBytes.toString()))
                    put("minSdk", JSONObject().put("integerValue", app.minSdk.toString()))
                    put("sha256", JSONObject().put("stringValue", app.sha256))
                    put("signatureHash", JSONObject().put("stringValue", app.signatureHash))
                    put("permissions", strArrayField(perms))
                    put("iconPath", JSONObject().put("stringValue", app.iconPath))
                    put("screenshotPaths", strArrayField(shots))
                    if (!app.videoPath.isNullOrBlank()) {
                        put("videoPath", JSONObject().put("stringValue", app.videoPath))
                    }
                    put("apkPath", JSONObject().put("stringValue", app.apkPath))
                    put("status", JSONObject().put("stringValue", app.status))
                    put("scanResult", JSONObject().put("stringValue", app.scanResult))
                    put("scanDetails", JSONObject().put("stringValue", app.scanDetails))
                    if (!existsRemote) {
                        put("packageName", JSONObject().put("stringValue", app.packageName))
                        put("developerId", JSONObject().put("stringValue", app.developerId))
                        put("isGame", JSONObject().put("booleanValue", app.isGame))
                        if (!app.rejectionReason.isNullOrBlank()) {
                            put("rejectionReason", JSONObject().put("stringValue", app.rejectionReason))
                        }
                        put("isFeatured", JSONObject().put("booleanValue", false))
                        put("ratingAvg", JSONObject().put("doubleValue", 0.0))
                        put("ratingCount", JSONObject().put("integerValue", "0"))
                        put("downloadsCount", JSONObject().put("integerValue", "0"))
                    }
                }

                val transforms = JSONArray().apply {
                    if (!existsRemote) {
                        put(JSONObject().put("fieldPath", "createdAt").put("setToServerValue", "REQUEST_TIME"))
                    }
                    put(JSONObject().put("fieldPath", "updatedAt").put("setToServerValue", "REQUEST_TIME"))
                }

                val writeObj = JSONObject().apply {
                    put(
                        "update",
                        JSONObject()
                            .put("name", docName)
                            .put("fields", fields)
                    )
                    if (existsRemote) {
                        val maskPaths = JSONArray(
                            listOf(
                                "name", "developerName", "shortDesc", "fullDesc", "whatsNew", "categoryId",
                                "versionName", "versionCode", "sizeBytes", "minSdk",
                                "sha256", "signatureHash", "permissions", "iconPath",
                                "screenshotPaths", "videoPath", "apkPath", "status",
                                "scanResult", "scanDetails"
                            )
                        )
                        put("updateMask", JSONObject().put("fieldPaths", maskPaths))
                        put("currentDocument", JSONObject().put("exists", true))
                    } else {
                        put("currentDocument", JSONObject().put("exists", false))
                    }
                    put("updateTransforms", transforms)
                }

                restCommitWrite(JSONArray().put(writeObj))
                return
            }

            val db = requireDbForWrite() ?: return
            val ref = db.collection("apps").document(app.id)
            withTimeout(25_000L) {
                val exists = if (isUpdate) ref.get().await().exists() else false
                if (exists) {
                    val updateMap = mutableMapOf<String, Any?>(
                        "name" to app.name,
                        "developerName" to app.developerName,
                        "shortDesc" to app.shortDesc,
                        "fullDesc" to app.fullDesc,
                        "whatsNew" to app.whatsNew,
                        "categoryId" to app.categoryId,
                        "versionName" to app.versionName,
                        "versionCode" to app.versionCode,
                        "sizeBytes" to app.sizeBytes,
                        "minSdk" to app.minSdk,
                        "sha256" to app.sha256,
                        "signatureHash" to app.signatureHash,
                        "permissions" to perms,
                        "iconPath" to app.iconPath,
                        "screenshotPaths" to shots,
                        "videoPath" to app.videoPath,
                        "apkPath" to app.apkPath,
                        "status" to app.status,
                        "scanResult" to app.scanResult,
                        "scanDetails" to app.scanDetails,
                        "updatedAt" to FieldValue.serverTimestamp()
                    ).filterValues { it != null }
                    ref.update(updateMap).await()
                } else {
                    val createMap = mutableMapOf<String, Any?>(
                        "packageName" to app.packageName,
                        "name" to app.name,
                        "shortDesc" to app.shortDesc,
                        "fullDesc" to app.fullDesc,
                        "whatsNew" to app.whatsNew,
                        "developerId" to app.developerId,
                        "developerName" to app.developerName,
                        "isGame" to app.isGame,
                        "categoryId" to app.categoryId,
                        "versionName" to app.versionName,
                        "versionCode" to app.versionCode,
                        "sizeBytes" to app.sizeBytes,
                        "minSdk" to app.minSdk,
                        "sha256" to app.sha256,
                        "signatureHash" to app.signatureHash,
                        "permissions" to perms,
                        "iconPath" to app.iconPath,
                        "screenshotPaths" to shots,
                        "videoPath" to app.videoPath,
                        "apkPath" to app.apkPath,
                        "status" to app.status,
                        "rejectionReason" to app.rejectionReason,
                        "scanResult" to app.scanResult,
                        "scanDetails" to app.scanDetails,
                        "isFeatured" to false,
                        "ratingAvg" to 0.0,
                        "ratingCount" to 0,
                        "downloadsCount" to 0L,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    ).filterValues { it != null }
                    ref.set(createMap).await()
                }
                val verifySnap = ref.get(Source.SERVER).await()
                check(verifySnap.exists()) { "Cloud publish could not be verified on server." }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            throw e
        }
    }

    suspend fun updateAppListingMetadata(app: AppEntity) {
        val db = requireDbForWrite() ?: return
        val path = "apps/${app.id}"
        try {
            db.collection("apps").document(app.id).update(
                mapOf(
                    "name" to app.name,
                    "shortDesc" to app.shortDesc,
                    "fullDesc" to app.fullDesc,
                    "whatsNew" to app.whatsNew,
                    "categoryId" to app.categoryId,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            throw e
        }
    }

    suspend fun updateAppStatusByAdmin(
        appId: String,
        status: AppStatus,
        rejectionReason: String? = null,
        isFeatured: Boolean? = null,
        scanResult: ScanStatus? = null,
        scanDetails: String? = null
    ) {
        val db = requireDbForWrite() ?: return
        val path = "apps/$appId"
        try {
            val updates = mutableMapOf<String, Any?>(
                "status" to status.name,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (status == AppStatus.PUBLISHED) {
                updates["rejectionReason"] = null
                updates["scanResult"] = (scanResult ?: ScanStatus.CLEAN).name
            } else {
                if (rejectionReason != null) {
                    updates["rejectionReason"] = rejectionReason
                }
                if (scanResult != null) {
                    updates["scanResult"] = scanResult.name
                }
            }
            if (!scanDetails.isNullOrBlank()) {
                updates["scanDetails"] = scanDetails
            }
            if (isFeatured != null) {
                updates["isFeatured"] = isFeatured
            }
            db.collection("apps").document(appId).update(updates).await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            throw e
        }
    }

    suspend fun toggleAppFeatured(appId: String, featured: Boolean) {
        val db = requireDbForWrite() ?: return
        val path = "apps/$appId"
        try {
            db.collection("apps").document(appId).update(
                mapOf(
                    "isFeatured" to featured,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            throw e
        }
    }

    suspend fun setWishlist(userId: String, appId: String, saved: Boolean) {
        val db = dbOrNull() ?: return
        val path = "users/$userId/wishlist/$appId"
        try {
            val ref = db.collection("users").document(userId).collection("wishlist").document(appId)
            if (saved) {
                ref.set(mapOf("appId" to appId, "addedAt" to FieldValue.serverTimestamp())).await()
            } else {
                ref.delete().await()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
        }
    }

    suspend fun recordDownload(userId: String, appId: String, versionCode: Long, incrementCounter: Boolean) {
        val db = dbOrNull() ?: return
        val path = "users/$userId/downloads/$appId"
        try {
            db.collection("users").document(userId).collection("downloads").document(appId)
                .set(
                    mapOf(
                        "appId" to appId,
                        "downloadedVersionCode" to versionCode,
                        "downloadedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            if (incrementCounter) {
                db.collection("apps").document(appId).update(
                    mapOf(
                        "downloadsCount" to FieldValue.increment(1L),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
        }
    }

    suspend fun submitReview(review: ReviewEntity, newAvg: Double, newCount: Int) {
        val db = dbOrNull() ?: return
        val path = "apps/${review.appId}/reviews/${review.id}"
        try {
            db.collection("apps").document(review.appId).collection("reviews").document(review.id)
                .set(
                    mapOf(
                        "appId" to review.appId,
                        "userId" to review.userId,
                        "userName" to review.userName,
                        "rating" to review.rating,
                        "comment" to review.comment,
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            db.collection("apps").document(review.appId).update(
                mapOf(
                    "ratingAvg" to newAvg,
                    "ratingCount" to newCount,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
        }
    }

    suspend fun submitReport(id: String, appId: String, reporterId: String, reason: String, details: String) {
        val db = dbOrNull() ?: return
        val path = "reports/$id"
        try {
            db.collection("reports").document(id)
                .set(
                    mapOf(
                        "appId" to appId,
                        "reporterId" to reporterId,
                        "reason" to reason,
                        "details" to details,
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                ).await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
        }
    }

    suspend fun pushNotification(notif: NotificationEntity) {
        val db = dbOrNull() ?: return
        val path = "users/${notif.userId}/notifications/${notif.id}"
        try {
            val data = mutableMapOf<String, Any?>(
                "userId" to notif.userId,
                "title" to notif.title,
                "body" to notif.body,
                "type" to notif.type,
                "targetAppId" to notif.targetAppId,
                "isRead" to notif.isRead,
                "createdAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }
            db.collection("users").document(notif.userId).collection("notifications").document(notif.id)
                .set(data, SetOptions.merge()).await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
        }
    }

    suspend fun broadcastNotificationToAllUsers(
        title: String,
        body: String,
        type: String,
        targetAppId: String? = null,
        excludeUid: String? = null
    ): Int {
        val db = dbOrNull() ?: return 0
        return try {
            val userDocs = db.collection("users").get().await().documents
            var sent = 0
            userDocs.forEach { doc ->
                val uid = doc.getString("uid") ?: doc.id
                if (uid == excludeUid) return@forEach
                val notifId = "bcast_${System.currentTimeMillis()}_${sent}"
                val data = mutableMapOf<String, Any?>(
                    "userId" to uid,
                    "title" to title.take(150),
                    "body" to body.take(900),
                    "type" to type,
                    "targetAppId" to targetAppId,
                    "isRead" to false,
                    "createdAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
                runCatching {
                    db.collection("users").document(uid).collection("notifications").document(notifId)
                        .set(data, SetOptions.merge()).await()
                    sent++
                }
            }
            sent
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "users/*/notifications")
            0
        }
    }

    suspend fun setUserBlocked(targetUid: String, blocked: Boolean) {
        val db = requireDbForWrite() ?: return
        try {
            db.collection("users").document(targetUid).update("isBlocked", blocked).await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "users/$targetUid")
            throw e
        }
    }

    suspend fun saveCategory(cat: CategoryEntity) {
        val db = requireDbForWrite() ?: return
        try {
            db.collection("categories").document(cat.id).set(
                mapOf(
                    "nameEn" to cat.nameEn,
                    "nameBn" to cat.nameBn,
                    "isGame" to cat.isGame,
                    "iconKey" to cat.iconKey
                )
            ).await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "categories/${cat.id}")
            throw e
        }
    }

    suspend fun deleteCategory(categoryId: String) {
        val db = requireDbForWrite() ?: return
        try {
            db.collection("categories").document(categoryId).delete().await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "categories/$categoryId")
            throw e
        }
    }

    suspend fun saveBanner(banner: BannerEntity) {
        val db = requireDbForWrite() ?: return
        try {
            val data = mutableMapOf<String, Any?>(
                "titleEn" to banner.titleEn,
                "titleBn" to banner.titleBn,
                "subtitleEn" to banner.subtitleEn,
                "subtitleBn" to banner.subtitleBn,
                "badgeEn" to banner.badgeEn,
                "badgeBn" to banner.badgeBn,
                "drawableKey" to banner.drawableKey,
                "targetAppId" to banner.targetAppId,
                "active" to banner.active
            ).filterValues { it != null }
            db.collection("banners").document(banner.id).set(data).await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "banners/${banner.id}")
            throw e
        }
    }

    suspend fun deleteBanner(bannerId: String) {
        val db = requireDbForWrite() ?: return
        try {
            db.collection("banners").document(bannerId).delete().await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "banners/$bannerId")
            throw e
        }
    }

    suspend fun saveStoreBranding(customLogoPath: String) {
        val db = requireDbForWrite() ?: return
        val path = "store_config/branding"
        try {
            db.collection("store_config").document("branding").set(
                mapOf(
                    "customLogoPath" to customLogoPath.trim(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ),
                SetOptions.merge()
            ).await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            throw e
        }
    }

    suspend fun saveWorkerUrlConfig(workerBaseUrl: String) {
        val db = requireDbForWrite() ?: return
        val path = "store_config/branding"
        try {
            db.collection("store_config").document("branding").set(
                mapOf(
                    "workerBaseUrl" to workerBaseUrl.trim().trimEnd('/'),
                    "updatedAt" to FieldValue.serverTimestamp()
                ),
                SetOptions.merge()
            ).await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            throw e
        }
    }

    suspend fun markBannersCustomized() {
        bannersCustomizedRemote = true
        val db = requireDbForWrite() ?: return
        try {
            db.collection("store_config").document("branding").set(
                mapOf(
                    "bannersCustomized" to true,
                    "updatedAt" to FieldValue.serverTimestamp()
                ),
                SetOptions.merge()
            ).await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "store_config/branding")
            throw e
        }
    }

    suspend fun markCategoriesCustomized() {
        categoriesCustomizedRemote = true
        val db = requireDbForWrite() ?: return
        try {
            db.collection("store_config").document("branding").set(
                mapOf(
                    "categoriesCustomized" to true,
                    "updatedAt" to FieldValue.serverTimestamp()
                ),
                SetOptions.merge()
            ).await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "store_config/branding")
            throw e
        }
    }

    suspend fun hasRemoteBanners(): Boolean {
        val db = dbOrNull() ?: return false
        return try {
            db.collection("banners").limit(1).get().await().documents.isNotEmpty()
        } catch (_: Exception) {
            false
        }
    }

    suspend fun hasRemoteCategories(): Boolean {
        val db = dbOrNull() ?: return false
        return try {
            db.collection("categories").limit(1).get().await().documents.isNotEmpty()
        } catch (_: Exception) {
            false
        }
    }

    /**
     * High-speed HTTP/2 Firestore REST chunked cloud storage (400 KB raw -> ~546 KB Base64 strings).
     * Bypasses the Firestore Android SDK's local SQLite mutation queue completely so large APKs
     * never stall at 2% behind jammed offline writes and always stream smoothly across mobile data.
     */
    suspend fun uploadBlobChunks(
        appId: String,
        developerId: String,
        blobType: String,
        file: File,
        sha256: String,
        checkpointId: String? = null,
        isPaused: () -> Boolean = { false },
        isCancelled: () -> Boolean = { false },
        onProgress: (uploadedBytes: Long, totalBytes: Long, part: Int, totalParts: Int) -> Unit = { _, _, _, _ -> }
    ) {
        if (!cloudEnabled) return
        require(file.exists() && file.length() > 0L) {
            "APK file is missing or empty (${file.name}). Please re-select the APK file."
        }
        val totalBytes = file.length().coerceAtLeast(1L)
        val chunkSize = CLOUD_BLOB_CHUNK_BYTES // 640 KB raw stored as native Firestore bytes (< 900,000 rules limit)
        val totalChunks = ((totalBytes + chunkSize - 1) / chunkSize).toInt().coerceAtLeast(1)

        val restCoords = firestoreProjectAndDbOrNull()
        val hasRestAuth = restCoords != null && getFirebaseIdToken(false) != null
        val dbFallback = if (!hasRestAuth) requireDbForWrite() else null

        val checkpointKey = "${appId}_${sha256}"
        val resumeFromChunk = if (!checkpointId.isNullOrBlank()) {
            val cp = runCatching { dao.getUploadCheckpoint(checkpointId) }.getOrNull()
            if (cp != null &&
                cp.stagedFilePath == checkpointKey &&
                cp.chunkSize == chunkSize &&
                cp.totalBytes == totalBytes &&
                cp.completedParts in 1 until totalChunks
            ) {
                cp.completedParts
            } else {
                0
            }
        } else {
            0
        }

        val skippedBytes = (resumeFromChunk.toLong() * chunkSize.toLong()).coerceAtMost(totalBytes)
        val uploadedCounter = AtomicLong(skippedBytes)
        val completedCounter = AtomicInteger(resumeFromChunk)
        val completedChunkSet = java.util.Collections.synchronizedSet(
            HashSet<Int>().apply { for (c in 0 until resumeFromChunk) add(c) }
        )
        var contiguousAck = resumeFromChunk
        val semaphore = Semaphore(4)

        if (resumeFromChunk > 0) {
            onProgress(skippedBytes, totalBytes, resumeFromChunk, totalChunks)
        }

        FileInputStream(file).use { input ->
            if (skippedBytes > 0L) {
                var remainingSkip = skippedBytes
                while (remainingSkip > 0L) {
                    val skipped = input.skip(remainingSkip)
                    if (skipped <= 0L) break
                    remainingSkip -= skipped
                }
            }
            val buf = ByteArray(chunkSize)
            coroutineScope {
                var idx = resumeFromChunk
                while (idx < totalChunks) {
                    while (isPaused()) {
                        if (isCancelled()) throw CancellationException("Upload cancelled")
                        delay(200)
                    }
                    if (isCancelled()) throw CancellationException("Upload cancelled")

                    semaphore.acquire()
                    val chunkIdx = idx
                    val rawBytes: ByteArray = try {
                        var filled = 0
                        while (filled < buf.size) {
                            val read = input.read(buf, filled, buf.size - filled)
                            if (read <= 0) break
                            filled += read
                        }
                        if (filled <= 0) {
                            semaphore.release()
                            break
                        }
                        idx++
                        buf.copyOf(filled)
                    } catch (e: Throwable) {
                        semaphore.release()
                        throw e
                    }

                    launch {
                        try {
                            val encoded = Base64.encodeToString(rawBytes, Base64.NO_WRAP)
                            if (hasRestAuth && restCoords != null) {
                                val (projectId, dbId) = restCoords
                                val docName = "projects/$projectId/databases/$dbId/documents/apps/$appId/blobs/${blobType}_$chunkIdx"
                                val fields = JSONObject().apply {
                                    put("appId", JSONObject().put("stringValue", appId))
                                    put("developerId", JSONObject().put("stringValue", developerId))
                                    put("blobType", JSONObject().put("stringValue", blobType))
                                    put("chunkIndex", JSONObject().put("integerValue", chunkIdx.toString()))
                                    put("totalChunks", JSONObject().put("integerValue", totalChunks.toString()))
                                    // Store as native Firestore bytesValue to avoid +33% Base64 write-unit overhead
                                    put("data", JSONObject().put("bytesValue", encoded))
                                    put("sha256", JSONObject().put("stringValue", sha256))
                                }
                                val writeObj = JSONObject().apply {
                                    put(
                                        "update",
                                        JSONObject()
                                            .put("name", docName)
                                            .put("fields", fields)
                                    )
                                    put(
                                        "updateTransforms",
                                        JSONArray().put(
                                            JSONObject()
                                                .put("fieldPath", "updatedAt")
                                                .put("setToServerValue", "REQUEST_TIME")
                                        )
                                    )
                                }
                                restCommitWrite(JSONArray().put(writeObj))
                            } else if (dbFallback != null) {
                                val blobsCol = dbFallback.collection("apps").document(appId).collection("blobs")
                                val payload = mapOf(
                                    "appId" to appId,
                                    "developerId" to developerId,
                                    "blobType" to blobType,
                                    "chunkIndex" to chunkIdx,
                                    "totalChunks" to totalChunks,
                                    "data" to com.google.firebase.firestore.Blob.fromBytes(rawBytes),
                                    "sha256" to sha256,
                                    "updatedAt" to FieldValue.serverTimestamp()
                                )
                                retryTransient(attempts = 4) {
                                    withTimeout(25_000L) {
                                        blobsCol.document("${blobType}_$chunkIdx").set(payload).await()
                                    }
                                }
                            }
                            val doneBytes = uploadedCounter.addAndGet(rawBytes.size.toLong()).coerceAtMost(totalBytes)
                            val doneParts = completedCounter.incrementAndGet().coerceAtMost(totalChunks)
                            if (!checkpointId.isNullOrBlank()) {
                                val newContiguous = synchronized(completedChunkSet) {
                                    completedChunkSet.add(chunkIdx)
                                    while (completedChunkSet.contains(contiguousAck)) {
                                        contiguousAck++
                                    }
                                    contiguousAck
                                }
                                runCatching {
                                    dao.saveUploadCheckpoint(
                                        com.example.data.local.UploadCheckpointEntity(
                                            uploadId = checkpointId,
                                            developerId = developerId,
                                            sourceUri = blobType,
                                            stagedFilePath = checkpointKey,
                                            totalBytes = totalBytes,
                                            uploadedBytes = (newContiguous.toLong() * chunkSize.toLong()).coerceAtMost(totalBytes),
                                            chunkSize = chunkSize,
                                            completedParts = newContiguous,
                                            totalParts = totalChunks,
                                            updatedAt = System.currentTimeMillis()
                                        )
                                    )
                                }
                            }
                            onProgress(doneBytes, totalBytes, doneParts, totalChunks)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            handleFirestoreError(e, OperationType.WRITE, "apps/$appId/blobs/${blobType}_$chunkIdx")
                            throw e
                        } finally {
                            semaphore.release()
                        }
                    }
                }
            }
        }
    }

    private fun extractBlobBytesFromRestFields(fields: JSONObject?): ByteArray {
        val dataField = fields?.optJSONObject("data") ?: return ByteArray(0)
        val rawB64 = dataField.optString("bytesValue")
            .ifBlank { dataField.optString("stringValue") }
        return if (rawB64.isEmpty()) ByteArray(0) else Base64.decode(rawB64, Base64.DEFAULT)
    }

    suspend fun downloadBlobToFile(
        appId: String,
        blobType: String,
        destFile: File,
        expectedTotalBytes: Long = 0L,
        isPaused: () -> Boolean = { false },
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit = { _, _ -> }
    ): Boolean {
        if (!cloudEnabled) return false
        val path = "apps/$appId/blobs[$blobType]"
        return try {
            // 1. Fast pipelined HTTP/2 REST streaming download
            val chunk0Doc = runCatching { restGetDocument("apps/$appId/blobs/${blobType}_0") }.getOrNull()
            if (chunk0Doc != null) {
                val fields0 = chunk0Doc.optJSONObject("fields")
                val totalChunks = fields0?.optJSONObject("totalChunks")
                    ?.optString("integerValue")?.toIntOrNull()?.coerceAtLeast(1) ?: 1
                val estTotal = expectedTotalBytes.coerceAtLeast(totalChunks.toLong() * CLOUD_BLOB_CHUNK_BYTES.toLong())
                destFile.parentFile?.mkdirs()

                var downloaded = 0L
                FileOutputStream(destFile, false).use { out ->
                    val raw0 = extractBlobBytesFromRestFields(fields0)
                    if (raw0.isNotEmpty()) {
                        out.write(raw0)
                        downloaded += raw0.size
                        onProgress(downloaded, maxOf(estTotal, downloaded))
                    }

                    val batchSize = 4
                    var nextIdx = 1
                    while (nextIdx < totalChunks) {
                        while (isPaused()) {
                            delay(220)
                        }
                        val endIdx = minOf(nextIdx + batchSize, totalChunks)
                        val chunkBytesBatch = coroutineScope {
                            (nextIdx until endIdx).map { partIdx ->
                                async {
                                    val doc = restGetDocument("apps/$appId/blobs/${blobType}_$partIdx")
                                        ?: throw IllegalStateException("Missing chunk $partIdx/$totalChunks for $path")
                                    extractBlobBytesFromRestFields(doc.optJSONObject("fields"))
                                }
                            }.awaitAll()
                        }
                        chunkBytesBatch.forEach { raw ->
                            if (raw.isNotEmpty()) {
                                out.write(raw)
                                downloaded += raw.size
                                onProgress(downloaded, maxOf(estTotal, downloaded))
                            }
                        }
                        nextIdx = endIdx
                    }
                }
                return destFile.exists() && destFile.length() > 0L
            }

            // 2. Legacy SDK fallback if chunk docs weren't stored with predictable ${blobType}_0 keys
            val db = dbOrNull() ?: return false
            var snap = retryTransient(attempts = 3) {
                withTimeout(30_000L) {
                    db.collection("apps").document(appId).collection("blobs")
                        .whereEqualTo("blobType", blobType)
                        .get(Source.SERVER)
                        .await()
                }
            }
            if (snap.documents.isEmpty()) {
                snap = db.collection("apps").document(appId).collection("blobs")
                    .whereEqualTo("blobType", blobType)
                    .get()
                    .await()
            }
            if (snap.documents.isEmpty()) return false

            val sorted = snap.documents.sortedBy { it.getLong("chunkIndex") ?: 0L }
            val expectedChunks = (sorted.first().getLong("totalChunks") ?: sorted.size.toLong()).toInt()
            if (sorted.size < expectedChunks) {
                Log.w(TAG, "Incomplete cloud blob $path: ${sorted.size}/$expectedChunks chunks")
                return false
            }

            destFile.parentFile?.mkdirs()
            val estTotal = expectedTotalBytes.coerceAtLeast(sorted.size.toLong() * CLOUD_BLOB_CHUNK_BYTES.toLong())
            var downloaded = 0L
            FileOutputStream(destFile, false).use { out ->
                for (doc in sorted) {
                    while (isPaused()) {
                        delay(250)
                    }
                    val raw = doc.getBlob("data")?.toBytes() ?: run {
                        val b64 = doc.getString("data").orEmpty()
                        if (b64.isEmpty()) ByteArray(0) else Base64.decode(b64, Base64.DEFAULT)
                    }
                    if (raw.isEmpty()) continue
                    out.write(raw)
                    downloaded += raw.size
                    onProgress(downloaded, maxOf(estTotal, downloaded))
                }
            }
            destFile.exists() && destFile.length() > 0L
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, path)
            false
        }
    }

    companion object {
        const val CLOUD_BLOB_CHUNK_BYTES = 640 * 1024
    }

    suspend fun saveAdminAiConfig(useCustomApi: Boolean, apiKey: String, modelName: String) {
        val db = requireDbForWrite() ?: return
        val path = "admin_settings/ai_config"
        try {
            db.collection("admin_settings").document("ai_config").set(
                mapOf(
                    "useCustomApi" to useCustomApi,
                    "apiKey" to apiKey.trim(),
                    "modelName" to modelName.trim().ifBlank { "sweet-neural-pro" },
                    "updatedAt" to FieldValue.serverTimestamp()
                ),
                SetOptions.merge()
            ).await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            throw e
        }
    }

    suspend fun deleteUserCloudData(userId: String) {
        val db = dbOrNull() ?: return
        try {
            val devApps = db.collection("apps").whereEqualTo("developerId", userId).get().await()
            devApps.documents.forEach { it.reference.delete().await() }
            db.collection("developers").document(userId).delete().await()
            db.collection("users").document(userId).delete().await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "users/$userId")
        }
    }

    private suspend fun DocumentSnapshot.toAppEntityOrNull(): AppEntity? {
        val pkg = getString("packageName") ?: return null
        val name = getString("name") ?: return null
        val existingLocal = dao.getAppById(id)
        val permsList = (get("permissions") as? List<*>)?.mapNotNull { it as? String } ?: emptyList()
        val shotsList = (get("screenshotPaths") as? List<*>)?.mapNotNull { it as? String } ?: emptyList()
        val createdAt = getTimestamp("createdAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            ?.toDate()?.time ?: System.currentTimeMillis()
        val updatedAt = getTimestamp("updatedAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            ?.toDate()?.time ?: createdAt

        // Preserve local cached APK/video files if present on device; otherwise keep remote cloud reference
        val remoteApk = getString("apkPath").orEmpty()
        val sha = getString("sha256").orEmpty()
        val resolvedApk = if (existingLocal != null &&
            existingLocal.apkPath.isNotBlank() &&
            !existingLocal.apkPath.startsWith("http") &&
            !existingLocal.apkPath.startsWith("firestore://") &&
            File(existingLocal.apkPath).exists() &&
            existingLocal.sha256.equals(sha, ignoreCase = true)
        ) {
            existingLocal.apkPath
        } else {
            remoteApk
        }

        val remoteVideo = getString("videoPath")
        val resolvedVideo = if (!remoteVideo.isNullOrBlank() &&
            existingLocal?.videoPath?.isNotBlank() == true &&
            !existingLocal.videoPath.startsWith("http") &&
            !existingLocal.videoPath.startsWith("firestore://") &&
            File(existingLocal.videoPath).exists()
        ) {
            existingLocal.videoPath
        } else {
            remoteVideo
        }

        return AppEntity(
            id = id,
            packageName = pkg,
            name = name,
            shortDesc = getString("shortDesc").orEmpty(),
            fullDesc = getString("fullDesc").orEmpty(),
            whatsNew = getString("whatsNew").orEmpty(),
            developerId = getString("developerId").orEmpty(),
            developerName = getString("developerName").orEmpty(),
            isGame = getBoolean("isGame") ?: false,
            categoryId = getString("categoryId").orEmpty(),
            versionName = getString("versionName") ?: "1.0.0",
            versionCode = (get("versionCode") as? Number)?.toLong() ?: 1L,
            sizeBytes = (get("sizeBytes") as? Number)?.toLong() ?: 1L,
            minSdk = (get("minSdk") as? Number)?.toInt() ?: 26,
            sha256 = sha,
            signatureHash = getString("signatureHash").orEmpty(),
            permissionsJoined = permsList.joinToString("\n"),
            iconPath = getString("iconPath").orEmpty(),
            screenshotsJoined = shotsList.joinToString("\n"),
            videoPath = resolvedVideo,
            apkPath = resolvedApk,
            status = getString("status") ?: AppStatus.PENDING.name,
            rejectionReason = getString("rejectionReason"),
            scanResult = getString("scanResult") ?: ScanStatus.CLEAN.name,
            scanDetails = getString("scanDetails").orEmpty(),
            isFeatured = getBoolean("isFeatured") ?: false,
            ratingAvg = (get("ratingAvg") as? Number)?.toDouble() ?: 0.0,
            ratingCount = (get("ratingCount") as? Number)?.toInt() ?: 0,
            downloadsCount = (get("downloadsCount") as? Number)?.toLong() ?: 0L,
            createdAt = createdAt,
            updatedAt = updatedAt
        )
    }

    private fun DocumentSnapshot.toDeveloperEntityOrNull(): DeveloperEntity? {
        val fullName = getString("fullName") ?: return null
        val createdAt = getTimestamp("createdAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            ?.toDate()?.time ?: System.currentTimeMillis()
        val updatedAt = getTimestamp("updatedAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            ?.toDate()?.time ?: createdAt
        return DeveloperEntity(
            userId = getString("userId") ?: id,
            mobileNumber = getString("mobileNumber").orEmpty(),
            fullName = fullName,
            dateOfBirth = getString("dateOfBirth").orEmpty(),
            address = getString("address").orEmpty(),
            privacyAccepted = getBoolean("privacyAccepted") ?: true,
            createdAt = createdAt,
            updatedAt = updatedAt
        )
    }
}
