package com.example.ui

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.ai.AiSearchRepository
import com.example.data.auth.AuthRepository
import com.example.data.auth.toDomain
import com.example.data.local.PreferencesManager
import com.example.data.local.StoreDatabase
import com.example.data.remote.FirestoreStoreSync
import com.example.data.repository.StoreRepository
import com.example.model.AdminDashboardStats
import com.example.model.AiSearchResult
import com.example.model.AiSecurityCheckResult
import com.example.model.AiSettingsConfig
import com.example.model.ApkMetadata
import com.example.model.AppCategory
import com.example.model.AppLanguage
import com.example.model.AppReview
import com.example.model.BannerItem
import com.example.model.BotChatMessage
import com.example.model.CloudStorageConfig
import com.example.model.CloudStorageStats
import com.example.model.DeveloperProfile
import com.example.model.DownloadTaskState
import com.example.model.R2AssetCategory
import com.example.model.R2ConnectionStatus
import com.example.model.StoreApp
import com.example.model.StoreNotification
import com.example.model.ThemeMode
import com.example.model.UploadTaskState
import com.example.model.UserProfile
import com.example.util.ApkInstaller
import com.example.util.ConnectivityObserver
import com.example.util.InstallLaunchResult
import com.example.widget.AdminStatsWidgetUpdater
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID

sealed interface CatalogUiState {
    data object Loading : CatalogUiState
    data class Ready(val apps: List<StoreApp>) : CatalogUiState
    data class Error(val message: String) : CatalogUiState
}

sealed interface SearchUiState {
    data object Idle : SearchUiState
    data object Searching : SearchUiState
    data class Results(val query: String, val result: AiSearchResult) : SearchUiState
    data class Error(val message: String) : SearchUiState
}

@OptIn(ExperimentalCoroutinesApi::class)
class StoreViewModel(
    private val appContext: Context,
    private val authRepo: AuthRepository,
    private val storeRepo: StoreRepository,
    private val aiSearchRepo: AiSearchRepository,
    private val prefs: PreferencesManager,
    connectivityObserver: ConnectivityObserver
) : ViewModel() {

    val currentUser: StateFlow<UserProfile?> = authRepo.currentUser
    val isGoogleSignInReady: Boolean get() = authRepo.isGoogleSignInReady

    private val _authBootstrapping = MutableStateFlow(true)
    val authBootstrapping: StateFlow<Boolean> = _authBootstrapping.asStateFlow()

    private val _authError = MutableStateFlow<String?>(null)
    val authError: StateFlow<String?> = _authError.asStateFlow()

    private val _uiMessage = MutableStateFlow<String?>(null)
    val uiMessage: StateFlow<String?> = _uiMessage.asStateFlow()

    val isOnline: StateFlow<Boolean> = connectivityObserver.observeIsOnline()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), true)

    val themeMode: StateFlow<ThemeMode> = prefs.themeMode
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), ThemeMode.SYSTEM)

    val language: StateFlow<AppLanguage> = prefs.language
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), AppLanguage.EN)

    val workerBaseUrl: StateFlow<String> = prefs.workerBaseUrl
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), "")

    val aiSecurityEnabled: StateFlow<Boolean> = prefs.aiSecurityEnabled
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), true)

    val aiSettings: StateFlow<AiSettingsConfig> = prefs.aiSettings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), AiSettingsConfig())

    val customStoreLogoPath: StateFlow<String> = storeRepo.customStoreLogoPath
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), "")

    val catalogState: StateFlow<CatalogUiState> = combine(
        storeRepo.observePublishedApps(),
        storeRepo.isInitialCatalogSynced,
        storeRepo.catalogSyncError,
        isOnline
    ) { apps, synced, syncError, online ->
        when {
            apps.isEmpty() && !synced -> CatalogUiState.Loading
            apps.isEmpty() && !syncError.isNullOrBlank() && online -> CatalogUiState.Error(syncError)
            else -> CatalogUiState.Ready(apps)
        }
    }
        .catch { e ->
            if (e is CancellationException) throw e
            val fsErr = generateSequence<Throwable>(e) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            emit(CatalogUiState.Error(fsErr?.localizedMessage ?: e.localizedMessage ?: "Failed to load catalog"))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), CatalogUiState.Loading)

    val categories: StateFlow<List<AppCategory>> = storeRepo.observeCategories()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val activeBanners: StateFlow<List<BannerItem>> = storeRepo.observeActiveBanners()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val allBanners: StateFlow<List<BannerItem>> = storeRepo.observeAllBanners()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val allApps: StateFlow<List<StoreApp>> = storeRepo.observeAllApps()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val pendingApps: StateFlow<List<StoreApp>> = storeRepo.observePendingApps()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val developerProfile: StateFlow<DeveloperProfile?> = currentUser
        .flatMapLatest { user ->
            if (user == null) flowOf(null) else storeRepo.observeDeveloperProfile(user.uid)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), null)

    val developerApps: StateFlow<List<StoreApp>> = currentUser
        .flatMapLatest { user ->
            if (user == null) flowOf(emptyList()) else storeRepo.observeDeveloperApps(user.uid)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val wishlistIds: StateFlow<Set<String>> = currentUser
        .flatMapLatest { user ->
            if (user == null) flowOf(emptySet()) else storeRepo.observeWishlistIds(user.uid)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptySet())

    val downloadedApps: StateFlow<List<StoreApp>> = currentUser
        .flatMapLatest { user ->
            if (user == null) flowOf(emptyList()) else storeRepo.observeUserDownloadedApps(user.uid)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val notifications: StateFlow<List<StoreNotification>> = currentUser
        .flatMapLatest { user ->
            if (user == null) flowOf(emptyList()) else storeRepo.observeNotifications(user.uid)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val unreadNotificationCount: StateFlow<Int> = currentUser
        .flatMapLatest { user ->
            if (user == null) flowOf(0) else storeRepo.observeUnreadNotificationCount(user.uid)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), 0)

    val downloads: StateFlow<Map<String, DownloadTaskState>> = storeRepo.downloads
    val uploadState: StateFlow<UploadTaskState> = storeRepo.uploadState

    val adminStats: StateFlow<AdminDashboardStats?> = currentUser
        .flatMapLatest { user ->
            if (user?.isAdmin == true) storeRepo.observeAdminStats() else flowOf(null)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), null)

    val allUsers: StateFlow<List<UserProfile>> = currentUser
        .flatMapLatest { user ->
            if (user?.isAdmin == true) authRepo.observeUsers().map { list -> list.map { it.toDomain() } }
            else flowOf(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val allDevelopers: StateFlow<List<DeveloperProfile>> = currentUser
        .flatMapLatest { user ->
            if (user?.isAdmin == true) storeRepo.observeAllDevelopers() else flowOf(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    private val _searchState = MutableStateFlow<SearchUiState>(SearchUiState.Idle)
    val searchState: StateFlow<SearchUiState> = _searchState.asStateFlow()

    private val _botMessages = MutableStateFlow<List<BotChatMessage>>(emptyList())
    val botMessages: StateFlow<List<BotChatMessage>> = _botMessages.asStateFlow()

    private val _isBotResponding = MutableStateFlow(false)
    val isBotResponding: StateFlow<Boolean> = _isBotResponding.asStateFlow()

    private val _stagedUploadApk = MutableStateFlow<Pair<File, ApkMetadata>?>(null)
    val stagedUploadApk: StateFlow<Pair<File, ApkMetadata>?> = _stagedUploadApk.asStateFlow()

    private val _publishedSuccessApp = MutableStateFlow<StoreApp?>(null)
    val publishedSuccessApp: StateFlow<StoreApp?> = _publishedSuccessApp.asStateFlow()

    private val _cloudStorageConfig = MutableStateFlow(CloudStorageConfig())
    val cloudStorageConfig: StateFlow<CloudStorageConfig> = _cloudStorageConfig.asStateFlow()

    private val _cloudStorageStats = MutableStateFlow(CloudStorageStats())
    val cloudStorageStats: StateFlow<CloudStorageStats> = _cloudStorageStats.asStateFlow()

    private val _cloudStorageBusy = MutableStateFlow(false)
    val cloudStorageBusy: StateFlow<Boolean> = _cloudStorageBusy.asStateFlow()

    private val _cloudStorageUploadProgress = MutableStateFlow<Float?>(null)
    val cloudStorageUploadProgress: StateFlow<Float?> = _cloudStorageUploadProgress.asStateFlow()

    private val _cloudStorageStatusMessage = MutableStateFlow<Pair<Boolean, String>?>(null)
    val cloudStorageStatusMessage: StateFlow<Pair<Boolean, String>?> = _cloudStorageStatusMessage.asStateFlow()

    private var uploadJob: Job? = null

    init {
        viewModelScope.launch {
            storeRepo.ensureStoreTaxonomySeeded()
            authRepo.restoreSession()
            _authBootstrapping.value = false
        }
        viewModelScope.launch {
            currentUser.collectLatest { user ->
                if (user != null) {
                    storeRepo.startCloudSync(user)
                    if (user.isAdmin && workerBaseUrl.value.startsWith("https://", ignoreCase = true)) {
                        refreshCloudStorage(silent = true)
                    } else if (!user.isAdmin) {
                        clearAdminCloudStorageMemory()
                    }
                } else {
                    storeRepo.stopCloudSync()
                    clearAdminCloudStorageMemory()
                }
            }
        }
        viewModelScope.launch {
            adminStats.collectLatest { stats ->
                if (stats != null) {
                    AdminStatsWidgetUpdater.syncAndRefresh(appContext, stats)
                }
            }
        }
    }

    fun clearAuthError() {
        _authError.value = null
    }

    fun clearUiMessage() {
        _uiMessage.value = null
    }

    fun postUiMessage(msg: String) {
        _uiMessage.value = msg
    }

    fun refreshCatalog() {
        viewModelScope.launch {
            storeRepo.refreshCatalogFromCloud()
            _uiMessage.value = storeRepo.catalogSyncError.value ?: "Store catalog refreshed from cloud."
        }
    }

    fun signInWithGoogle(activityContext: Context) {
        viewModelScope.launch {
            _authError.value = null
            val res = authRepo.signInWithGoogle(activityContext)
            res.onFailure { e ->
                if (e !is androidx.credentials.exceptions.GetCredentialCancellationException) {
                    _authError.value = e.localizedMessage ?: "Google Sign-In failed"
                }
            }
        }
    }

    fun signOut() {
        viewModelScope.launch {
            authRepo.signOut(beforeFirebaseSignOut = {
                storeRepo.stopCloudSync()
            })
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { prefs.setThemeMode(mode) }
    }

    fun setLanguage(language: AppLanguage) {
        viewModelScope.launch {
            prefs.setLanguage(language)
            _uiMessage.value = if (language == AppLanguage.BN) "ভাষা বাংলা নির্ধারিত হয়েছে" else "Language set to English"
        }
    }

    fun updateUserProfilePhoto(photoPayload: String?) {
        val user = currentUser.value ?: return
        viewModelScope.launch {
            storeRepo.updateUserProfilePhoto(user, photoPayload)
            _uiMessage.value = if (photoPayload.isNullOrBlank()) {
                "Profile photo cleared."
            } else {
                "Profile photo updated!"
            }
        }
    }

    fun setAiSecurityEnabled(enabled: Boolean) {
        if (currentUser.value?.isAdmin != true) {
            _uiMessage.value = "Only verified Admin can change AI Security Guard settings."
            return
        }
        viewModelScope.launch {
            prefs.setAiSecurityEnabled(enabled)
            _uiMessage.value = if (enabled) {
                "AI Security Guard enabled for all uploads."
            } else {
                "AI Security Guard paused. SHA-256 verification remains active."
            }
        }
    }

    fun updateCustomStoreLogo(logoPayload: String) {
        val user = currentUser.value ?: return
        viewModelScope.launch {
            runCatching {
                storeRepo.updateCustomStoreLogo(user, logoPayload)
            }.onSuccess {
                _uiMessage.value = "ROX STORE logo updated!"
            }.onFailure { err ->
                _uiMessage.value = err.localizedMessage ?: "Failed to update logo."
            }
        }
    }

    fun resetCustomStoreLogo() {
        val user = currentUser.value ?: return
        viewModelScope.launch {
            runCatching {
                storeRepo.resetCustomStoreLogo(user)
            }.onSuccess {
                _uiMessage.value = "Restored default ROX STORE icon."
            }.onFailure { err ->
                _uiMessage.value = err.localizedMessage ?: "Failed to reset logo."
            }
        }
    }

    fun testAiConnection(
        useCustomApi: Boolean,
        apiKey: String,
        modelName: String,
        onResult: (Result<String>) -> Unit
    ) {
        if (currentUser.value?.isAdmin != true) {
            onResult(Result.failure(IllegalStateException("Admin access required.")))
            return
        }
        val cleanKey = apiKey.trim()
        val cleanModel = modelName.trim().ifBlank { "sweet-neural-pro" }
        if (useCustomApi && cleanKey.isBlank()) {
            onResult(Result.failure(IllegalArgumentException("Enter a valid AI API Key first.")))
            return
        }
        viewModelScope.launch {
            val res = aiSearchRepo.testAiConfiguration(useCustomApi, cleanKey, cleanModel)
            onResult(res)
        }
    }

    fun saveAndActivateAiSettings(
        useCustomApi: Boolean,
        apiKey: String,
        modelName: String,
        onResult: (Result<String>) -> Unit
    ) {
        val user = currentUser.value
        if (user?.isAdmin != true) {
            onResult(Result.failure(IllegalStateException("Admin access required.")))
            return
        }
        val cleanKey = apiKey.trim()
        val cleanModel = modelName.trim().ifBlank { "sweet-neural-pro" }
        if (useCustomApi && cleanKey.isBlank()) {
            onResult(Result.failure(IllegalArgumentException("Please enter your AI API Key to enable custom API mode.")))
            return
        }
        viewModelScope.launch {
            prefs.saveCustomAiSettings(useCustomApi, cleanKey, cleanModel)
            runCatching { storeRepo.syncAdminAiConfig(user, useCustomApi, cleanKey, cleanModel) }
            val probe = aiSearchRepo.testAiConfiguration(useCustomApi, cleanKey, cleanModel)
            probe.onSuccess {
                _uiMessage.value = "AI Engine activated"
            }.onFailure { err ->
                _uiMessage.value = "Saved AI settings, but connection test failed: ${err.localizedMessage}"
            }
            onResult(probe)
        }
    }

    fun resetAiSettingsToDefault(onResult: (Result<String>) -> Unit) {
        val user = currentUser.value
        if (user?.isAdmin != true) {
            onResult(Result.failure(IllegalStateException("Admin access required.")))
            return
        }
        viewModelScope.launch {
            prefs.clearCustomAiSettings()
            runCatching { storeRepo.syncAdminAiConfig(user, false, "", "sweet-neural-pro") }
            val probe = aiSearchRepo.testAiConfiguration(false, "", "sweet-neural-pro")
            _uiMessage.value = "Restored built-in Sweet AI engine."
            onResult(probe)
        }
    }

    fun setWorkerBaseUrl(url: String) {
        val user = currentUser.value
        if (user?.isAdmin != true) {
            _uiMessage.value = "Only verified Admin can change backend endpoint."
            return
        }
        viewModelScope.launch {
            runCatching {
                storeRepo.syncWorkerBaseUrl(user, url)
            }.onSuccess {
                _uiMessage.value = "Backend endpoint saved & synced to cloud."
            }.onFailure { err ->
                _uiMessage.value = err.localizedMessage ?: "Failed to sync endpoint to cloud."
            }
        }
    }

    suspend fun resolvePlayableVideo(app: StoreApp): String? = storeRepo.resolvePlayableVideoSource(app)

    fun fetchDeepLinkedApp(appId: String) {
        if (appId.isBlank()) return
        viewModelScope.launch {
            storeRepo.fetchAppFromCloud(appId)
        }
    }

    fun observeApp(appId: String): Flow<StoreApp?> = storeRepo.observeAppById(appId)
    fun observeReviews(appId: String): Flow<List<AppReview>> = storeRepo.observeReviews(appId)

    fun toggleWishlist(appId: String) {
        val uid = currentUser.value?.uid ?: return
        val saved = wishlistIds.value.contains(appId)
        viewModelScope.launch { storeRepo.toggleWishlist(uid, appId, saved) }
    }

    fun startOrResumeDownload(app: StoreApp) {
        val uid = currentUser.value?.uid ?: return
        storeRepo.startOrResumeDownload(app, uid)
    }

    fun pauseDownload(appId: String) = storeRepo.pauseDownload(appId)
    fun cancelDownload(appId: String) = storeRepo.cancelDownload(appId)
    fun onAppUninstalled(appId: String, packageName: String) {
        storeRepo.onPackageUninstalled(appId, packageName)
    }

    fun installDownloadedApk(app: StoreApp, onResult: (InstallLaunchResult) -> Unit) {
        val uid = currentUser.value?.uid ?: return
        viewModelScope.launch {
            val file = storeRepo.getLocalApkForInstall(uid, app)
            if (file == null) {
                onResult(InstallLaunchResult.VerificationFailed("APK file not downloaded yet."))
            } else {
                val res = ApkInstaller.verifyAndLaunchInstaller(appContext, file, app.sha256)
                onResult(res)
            }
        }
    }

    fun runAiSearch(query: String) {
        val trimmed = query.trim()
        if (trimmed.isBlank()) {
            _searchState.value = SearchUiState.Idle
            return
        }
        val published = (catalogState.value as? CatalogUiState.Ready)?.apps ?: emptyList()
        viewModelScope.launch {
            _searchState.value = SearchUiState.Searching
            try {
                val res = aiSearchRepo.searchPublishedApps(trimmed, published)
                _searchState.value = SearchUiState.Results(trimmed, res)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _searchState.value = SearchUiState.Error(e.localizedMessage ?: "Search failed")
            }
        }
    }

    fun clearSearch() {
        _searchState.value = SearchUiState.Idle
    }

    fun sendBotMessage(text: String) {
        val trimmed = text.trim()
        if (trimmed.isBlank() || _isBotResponding.value) return

        val priorHistory = _botMessages.value
        val userMsg = BotChatMessage(
            id = "u_${UUID.randomUUID().toString().take(8)}",
            isUser = true,
            text = trimmed
        )
        val botId = "b_${UUID.randomUUID().toString().take(8)}"
        val placeholderBot = BotChatMessage(
            id = botId,
            isUser = false,
            text = "Thinking…",
            isStreaming = true
        )

        _botMessages.update { it + userMsg + placeholderBot }
        _isBotResponding.value = true

        val published = (catalogState.value as? CatalogUiState.Ready)?.apps ?: emptyList()
        val isAdmin = currentUser.value?.isAdmin == true

        viewModelScope.launch {
            try {
                aiSearchRepo.streamBotAssistantReply(
                    userMessage = trimmed,
                    history = priorHistory,
                    publishedApps = published,
                    isAdmin = isAdmin
                ).collect { update ->
                    _botMessages.update { list ->
                        list.map { msg ->
                            if (msg.id == botId) {
                                msg.copy(
                                    text = update.text,
                                    recommendedAppIds = update.recommendedAppIds,
                                    sources = update.sources,
                                    isStreaming = true
                                )
                            } else msg
                        }
                    }
                }
                _botMessages.update { list ->
                    list.map { msg -> if (msg.id == botId) msg.copy(isStreaming = false) else msg }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _botMessages.update { list ->
                    list.map { msg ->
                        if (msg.id == botId) {
                            msg.copy(
                                text = "Sorry, I ran into an issue answering that (${e.localizedMessage ?: "error"}). Please try again.",
                                isStreaming = false
                            )
                        } else msg
                    }
                }
            } finally {
                _isBotResponding.value = false
            }
        }
    }

    fun clearBotChat() {
        _botMessages.value = emptyList()
    }

    fun submitReview(appId: String, rating: Int, comment: String, onDone: (Result<Unit>) -> Unit) {
        val user = currentUser.value ?: return
        viewModelScope.launch {
            val res = storeRepo.submitReview(appId, user, rating, comment)
            onDone(res)
        }
    }

    fun submitReport(appId: String, reason: String, details: String) {
        val uid = currentUser.value?.uid ?: return
        viewModelScope.launch {
            storeRepo.submitReport(appId, uid, reason, details)
            _uiMessage.value = "Report submitted for admin review."
        }
    }

    fun markNotificationsRead() {
        val uid = currentUser.value?.uid ?: return
        viewModelScope.launch { storeRepo.markAllNotificationsRead(uid) }
    }

    fun registerDeveloper(
        mobile: String,
        fullName: String,
        dob: String,
        address: String,
        privacyAccepted: Boolean,
        onResult: (Result<DeveloperProfile>) -> Unit
    ) {
        val uid = currentUser.value?.uid ?: return
        viewModelScope.launch {
            onResult(storeRepo.registerDeveloperProfile(uid, mobile, fullName, dob, address, privacyAccepted))
        }
    }

    fun inspectApkUri(uri: Uri, onResult: (Result<Pair<File, ApkMetadata>>) -> Unit) {
        viewModelScope.launch {
            val res = storeRepo.inspectApkForUpload(uri)
            res.onSuccess { pair -> _stagedUploadApk.value = pair }
            onResult(res)
        }
    }

    fun clearStagedUploadApk() {
        _stagedUploadApk.value = null
    }

    fun notifyPublishedSuccess(app: StoreApp?) {
        _publishedSuccessApp.value = app
    }

    fun clearPublishedSuccess() {
        _publishedSuccessApp.value = null
    }

    fun persistMediaUri(uri: Uri, prefix: String): String? = storeRepo.persistUriToStoreMedia(uri, prefix)

    fun startAppUpload(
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
        externalApkUrl: String? = null,
        onComplete: (Result<StoreApp>) -> Unit
    ) {
        val user = currentUser.value ?: return
        if (uploadJob?.isActive == true) return
        uploadJob = viewModelScope.launch {
            val res = storeRepo.startOrResumeUpload(
                currentUser = user,
                stagedApkFile = stagedApkFile,
                apkMetadata = apkMetadata,
                appName = appName,
                developerName = developerName,
                shortDesc = shortDesc,
                fullDesc = fullDesc,
                whatsNew = whatsNew,
                isGame = isGame,
                categoryId = categoryId,
                iconPath = iconPath,
                screenshotPaths = screenshotPaths,
                videoPath = videoPath,
                existingAppId = existingAppId,
                externalApkUrl = externalApkUrl
            )
            onComplete(res)
        }
    }

    fun pauseUpload() = storeRepo.pauseUpload()
    fun resumeUpload() = storeRepo.resumeUpload()
    fun resetUploadState(clearStagedApk: Boolean = true) {
        uploadJob?.cancel()
        uploadJob = null
        if (clearStagedApk) {
            _stagedUploadApk.value = null
        }
        storeRepo.resetUploadState()
    }

    fun updateAppListing(
        appId: String,
        name: String,
        shortDesc: String,
        fullDesc: String,
        whatsNew: String,
        categoryId: String,
        onDone: (Result<Unit>) -> Unit
    ) {
        val user = currentUser.value ?: return
        viewModelScope.launch {
            onDone(storeRepo.updateAppListingDetails(appId, user.uid, user.isAdmin, name, shortDesc, fullDesc, whatsNew, categoryId))
        }
    }

    // Admin actions
    fun approveApp(appId: String, onDone: (Result<Unit>) -> Unit) {
        val user = currentUser.value ?: return
        viewModelScope.launch { onDone(storeRepo.approveApp(user, appId)) }
    }

    fun aiReviewPendingApp(appId: String, onDone: (Result<AiSecurityCheckResult>) -> Unit) {
        val user = currentUser.value ?: return
        viewModelScope.launch { onDone(storeRepo.aiReviewPendingApp(user, appId)) }
    }

    fun aiReviewAllPending(onDone: (Result<Pair<Int, Int>>) -> Unit) {
        val user = currentUser.value ?: return
        viewModelScope.launch { onDone(storeRepo.aiReviewAllPending(user)) }
    }

    fun rejectApp(appId: String, reason: String, onDone: (Result<Unit>) -> Unit) {
        val user = currentUser.value ?: return
        viewModelScope.launch { onDone(storeRepo.rejectApp(user, appId, reason)) }
    }

    fun toggleFeatured(appId: String, featured: Boolean) {
        val user = currentUser.value ?: return
        viewModelScope.launch {
            runCatching { storeRepo.toggleAppFeatured(user, appId, featured) }
                .onFailure { err -> _uiMessage.value = err.localizedMessage ?: "Failed to update featured state." }
        }
    }

    fun removeApp(appId: String) {
        val user = currentUser.value ?: return
        viewModelScope.launch {
            runCatching { storeRepo.removeApp(user, appId) }
                .onFailure { err -> _uiMessage.value = err.localizedMessage ?: "Failed to remove app." }
        }
    }

    fun setUserBlocked(uid: String, blocked: Boolean) {
        val user = currentUser.value ?: return
        viewModelScope.launch {
            runCatching { storeRepo.setUserBlocked(user, uid, blocked) }
                .onFailure { err -> _uiMessage.value = err.localizedMessage ?: "Failed to update user status." }
        }
    }

    fun saveBanner(
        bannerId: String?,
        titleEn: String,
        subtitleEn: String,
        badgeEn: String,
        drawableKey: String,
        targetAppId: String?,
        active: Boolean
    ) {
        val user = currentUser.value ?: return
        viewModelScope.launch {
            runCatching {
                storeRepo.saveBanner(user, bannerId, titleEn, subtitleEn, badgeEn, drawableKey, targetAppId, active)
            }.onSuccess {
                _uiMessage.value = if (bannerId == null) "Home banner added!" else "Home banner updated!"
            }.onFailure { err ->
                _uiMessage.value = err.localizedMessage ?: "Failed to save banner to cloud."
            }
        }
    }

    fun toggleBannerActive(banner: BannerItem, active: Boolean) {
        val user = currentUser.value ?: return
        viewModelScope.launch {
            runCatching { storeRepo.toggleBannerActive(user, banner, active) }
                .onFailure { err -> _uiMessage.value = err.localizedMessage ?: "Failed to update banner." }
        }
    }

    fun deleteBanner(bannerId: String) {
        val user = currentUser.value ?: return
        viewModelScope.launch {
            runCatching { storeRepo.deleteBanner(user, bannerId) }
                .onFailure { err -> _uiMessage.value = err.localizedMessage ?: "Failed to delete banner." }
        }
    }

    fun sendAdminAnnouncement(
        title: String,
        body: String,
        targetAppId: String?,
        onDone: (Result<Int>) -> Unit
    ) {
        val user = currentUser.value ?: return
        viewModelScope.launch {
            val res = storeRepo.sendAdminAnnouncement(user, title, body, targetAppId)
            res.onSuccess { count ->
                _uiMessage.value = "Announcement & sound alert sent ($count recipient(s))."
            }
            onDone(res)
        }
    }

    fun addCategory(nameEn: String, nameBn: String, isGame: Boolean) {
        val user = currentUser.value ?: return
        viewModelScope.launch {
            runCatching { storeRepo.addCategory(user, nameEn, nameBn, isGame) }
                .onSuccess { _uiMessage.value = "Category saved to cloud!" }
                .onFailure { err -> _uiMessage.value = err.localizedMessage ?: "Failed to add category." }
        }
    }

    fun deleteCategory(categoryId: String) {
        val user = currentUser.value ?: return
        viewModelScope.launch {
            runCatching { storeRepo.deleteCategory(user, categoryId) }
                .onFailure { err -> _uiMessage.value = err.localizedMessage ?: "Failed to delete category." }
        }
    }

    // --- ADMIN CLOUDFLARE R2 CLOUD STORAGE ACTIONS ---

    private fun clearAdminCloudStorageMemory() {
        _cloudStorageConfig.value = CloudStorageConfig()
        _cloudStorageStats.value = CloudStorageStats()
        _cloudStorageBusy.value = false
        _cloudStorageUploadProgress.value = null
        _cloudStorageStatusMessage.value = null
    }

    fun clearCloudStorageMessage() {
        _cloudStorageStatusMessage.value = null
    }

    fun refreshCloudStorage(silent: Boolean = false) {
        val user = currentUser.value
        if (user?.isAdmin != true) return
        viewModelScope.launch {
            if (!silent) _cloudStorageBusy.value = true
            val cfgRes = storeRepo.fetchCloudStorageConfig(user)
            cfgRes.onSuccess { cfg ->
                _cloudStorageConfig.value = cfg
                if (cfg.configured || cfg.status == R2ConnectionStatus.CONNECTED) {
                    storeRepo.fetchCloudStorageStats(user).onSuccess { stats ->
                        _cloudStorageStats.value = stats
                    }.onFailure { err ->
                        if (!silent) {
                            _cloudStorageStatusMessage.value = false to (err.localizedMessage ?: "Failed to load storage metrics.")
                        }
                    }
                } else {
                    _cloudStorageStats.value = CloudStorageStats(
                        status = cfg.status,
                        lastError = cfg.lastError
                    )
                }
            }.onFailure { err ->
                if (!silent) {
                    _cloudStorageStatusMessage.value = false to (err.localizedMessage ?: "Unable to connect to Cloudflare Worker backend.")
                }
            }
            if (!silent) _cloudStorageBusy.value = false
        }
    }

    fun saveCloudStorageConfiguration(
        workerUrl: String,
        accountId: String,
        bucketName: String,
        accessKeyId: String,
        secretAccessKey: String,
        endpointUrl: String,
        publicDomain: String
    ) {
        val user = currentUser.value
        if (user?.isAdmin != true) {
            _cloudStorageStatusMessage.value = false to "Admin privileges required."
            return
        }
        viewModelScope.launch {
            _cloudStorageBusy.value = true
            _cloudStorageStatusMessage.value = null
            val res = storeRepo.saveCloudStorageConfig(
                adminUser = user,
                workerUrl = workerUrl,
                accountId = accountId,
                bucketName = bucketName,
                accessKeyId = accessKeyId,
                secretAccessKey = secretAccessKey,
                endpointUrl = endpointUrl,
                publicDomain = publicDomain
            )
            res.onSuccess { (cfg, test) ->
                _cloudStorageConfig.value = cfg
                _cloudStorageStatusMessage.value = test.ok to test.message
                if (test.ok) {
                    storeRepo.fetchCloudStorageStats(user).onSuccess { stats ->
                        _cloudStorageStats.value = stats
                    }
                } else {
                    _cloudStorageStats.value = CloudStorageStats(
                        status = cfg.status,
                        lastError = test.message
                    )
                }
            }.onFailure { err ->
                _cloudStorageStatusMessage.value = false to (err.localizedMessage ?: "Failed to save R2 configuration.")
            }
            _cloudStorageBusy.value = false
        }
    }

    fun testCloudStorageConnection(
        workerUrl: String,
        accountId: String,
        bucketName: String,
        accessKeyId: String,
        secretAccessKey: String,
        endpointUrl: String,
        publicDomain: String
    ) {
        val user = currentUser.value
        if (user?.isAdmin != true) {
            _cloudStorageStatusMessage.value = false to "Admin privileges required."
            return
        }
        viewModelScope.launch {
            _cloudStorageBusy.value = true
            _cloudStorageStatusMessage.value = null
            val res = storeRepo.testCloudStorageConnection(
                adminUser = user,
                workerUrl = workerUrl,
                accountId = accountId,
                bucketName = bucketName,
                accessKeyId = accessKeyId,
                secretAccessKey = secretAccessKey,
                endpointUrl = endpointUrl,
                publicDomain = publicDomain
            )
            res.onSuccess { test ->
                _cloudStorageConfig.update { it.copy(status = test.status, lastError = if (test.ok) null else test.message, lastTestedAt = test.checkedAt) }
                _cloudStorageStatusMessage.value = test.ok to test.message
                if (test.ok) {
                    storeRepo.fetchCloudStorageStats(user).onSuccess { stats ->
                        _cloudStorageStats.value = stats
                    }
                }
            }.onFailure { err ->
                _cloudStorageConfig.update { it.copy(status = R2ConnectionStatus.CONFIGURATION_ERROR, lastError = err.localizedMessage) }
                _cloudStorageStatusMessage.value = false to (err.localizedMessage ?: "Connection test failed.")
            }
            _cloudStorageBusy.value = false
        }
    }

    fun removeCloudStorageCredentials() {
        val user = currentUser.value
        if (user?.isAdmin != true) return
        viewModelScope.launch {
            _cloudStorageBusy.value = true
            storeRepo.deleteCloudStorageConfig(user)
                .onSuccess {
                    _cloudStorageConfig.value = CloudStorageConfig(status = R2ConnectionStatus.DISCONNECTED)
                    _cloudStorageStats.value = CloudStorageStats(status = R2ConnectionStatus.DISCONNECTED)
                    _cloudStorageStatusMessage.value = true to "R2 credentials removed from backend."
                }
                .onFailure { err ->
                    _cloudStorageStatusMessage.value = false to (err.localizedMessage ?: "Failed to remove credentials.")
                }
            _cloudStorageBusy.value = false
        }
    }

    fun uploadAdminFileToR2(uri: Uri, category: R2AssetCategory) {
        val user = currentUser.value
        if (user?.isAdmin != true) return
        viewModelScope.launch {
            _cloudStorageUploadProgress.value = 0.02f
            _cloudStorageStatusMessage.value = null
            val res = storeRepo.uploadAdminFileToR2(user, uri, category) { pct ->
                _cloudStorageUploadProgress.value = pct
            }
            res.onSuccess { fileItem ->
                _cloudStorageStatusMessage.value = true to "Uploaded ${fileItem.fileName} to R2!"
                storeRepo.fetchCloudStorageStats(user).onSuccess { stats ->
                    _cloudStorageStats.value = stats
                }
            }.onFailure { err ->
                _cloudStorageStatusMessage.value = false to (err.localizedMessage ?: "Upload to R2 failed.")
            }
            _cloudStorageUploadProgress.value = null
        }
    }

    fun deleteR2File(r2Key: String) {
        val user = currentUser.value
        if (user?.isAdmin != true) return
        viewModelScope.launch {
            _cloudStorageBusy.value = true
            storeRepo.deleteR2File(user, r2Key)
                .onSuccess {
                    _cloudStorageStatusMessage.value = true to "File deleted from Cloudflare R2."
                    storeRepo.fetchCloudStorageStats(user).onSuccess { stats ->
                        _cloudStorageStats.value = stats
                    }
                }
                .onFailure { err ->
                    _cloudStorageStatusMessage.value = false to (err.localizedMessage ?: "Failed to delete R2 file.")
                }
            _cloudStorageBusy.value = false
        }
    }

    fun deleteMyAccount() {
        val uid = currentUser.value?.uid ?: return
        viewModelScope.launch { storeRepo.deleteAccountAndData(uid) }
    }

    override fun onCleared() {
        storeRepo.cancelAllActiveProgressNotifications()
        super.onCleared()
    }

    companion object {
        fun factory(context: Context): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val appCtx = context.applicationContext
                val db = StoreDatabase.getInstance(appCtx)
                val dao = db.storeDao()
                val prefs = PreferencesManager(appCtx)
                val authRepo = AuthRepository(appCtx, dao)
                val firestoreSync = FirestoreStoreSync(appCtx, dao, prefs)
                val aiSearchRepo = AiSearchRepository(appCtx, prefs)
                val storeRepo = StoreRepository(appCtx, dao, prefs, authRepo, firestoreSync, aiSearchRepo)
                val connectivity = ConnectivityObserver(appCtx)
                StoreViewModel(appCtx, authRepo, storeRepo, aiSearchRepo, prefs, connectivity)
            }
        }
    }
}
