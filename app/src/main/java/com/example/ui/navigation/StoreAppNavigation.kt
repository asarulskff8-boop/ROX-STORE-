package com.example.ui.navigation

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.os.Build
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.model.StoreApp
import com.example.ui.CatalogUiState
import com.example.ui.StoreViewModel
import com.example.ui.components.BotAiFloatingButton
import com.example.ui.screens.AdminDashboardScreen
import com.example.ui.screens.AiSearchScreen
import com.example.ui.screens.AppCollectionListScreen
import com.example.ui.screens.AppDetailScreen
import com.example.ui.screens.AppUploadScreen
import com.example.ui.screens.BotAiChatScreen
import com.example.ui.screens.CatalogFilterMode
import com.example.ui.screens.CatalogScreen
import com.example.ui.screens.DeveloperDashboardScreen
import com.example.ui.screens.DeveloperOnboardingScreen
import com.example.ui.screens.LoginScreen
import com.example.ui.screens.NotificationsScreen
import com.example.ui.screens.ProfileScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.SplashScreen
import com.example.ui.screens.StoreTopBar
import com.example.ui.screens.UpdatesScreen
import com.example.util.ApkAnalyzer
import com.example.util.ApkInstaller
import com.example.util.MediaImageHelper
import com.example.widget.AdminStatsWidgetUpdater
import java.util.Locale

object StoreRoutes {
    const val HOME = "home"
    const val GAMES = "games"
    const val APPS = "apps"
    const val PROFILE = "profile"
    const val SEARCH = "search"
    const val BOT_AI = "bot_ai"
    const val APP_DETAIL = "app_detail/{appId}"
    const val DEV_ONBOARDING = "dev_onboarding"
    const val DEV_DASHBOARD = "dev_dashboard"
    const val APP_UPLOAD = "app_upload"
    const val ADMIN_DASHBOARD = "admin_dashboard"
    const val MY_DOWNLOADS = "my_downloads"
    const val UPDATES = "updates"
    const val WISHLIST = "wishlist"
    const val SETTINGS = "settings"
    const val NOTIFICATIONS = "notifications"

    fun appDetail(appId: String) = "app_detail/$appId"
}

@Composable
fun StoreAppRoot(
    viewModel: StoreViewModel,
    deepLinkAppId: String? = null,
    deepLinkRoute: String? = null,
    onConsumeDeepLink: () -> Unit = {},
    onConsumeDeepLinkRoute: () -> Unit = {}
) {
    val context = LocalContext.current
    val currentUser by viewModel.currentUser.collectAsStateWithLifecycle()
    val authBootstrapping by viewModel.authBootstrapping.collectAsStateWithLifecycle()
    val authError by viewModel.authError.collectAsStateWithLifecycle()
    val customLogoPath by viewModel.customStoreLogoPath.collectAsStateWithLifecycle()

    var splashDone by remember { mutableStateOf(false) }

    if (!splashDone) {
        SplashScreen(
            authBootstrapping = authBootstrapping,
            customLogoPath = customLogoPath,
            onSplashFinished = { splashDone = true }
        )
        return
    }

    val user = currentUser
    if (user == null) {
        LoginScreen(
            authError = authError,
            customLogoPath = customLogoPath,
            onContinueWithGoogle = { ctx -> viewModel.signInWithGoogle(ctx) }
        )
        return
    }

    key(user.uid) {
        MainAuthenticatedShell(
            viewModel = viewModel,
            context = context,
            deepLinkAppId = deepLinkAppId,
            deepLinkRoute = deepLinkRoute,
            onConsumeDeepLink = onConsumeDeepLink,
            onConsumeDeepLinkRoute = onConsumeDeepLinkRoute
        )
    }
}

@Composable
private fun MainAuthenticatedShell(
    viewModel: StoreViewModel,
    context: android.content.Context,
    deepLinkAppId: String?,
    deepLinkRoute: String?,
    onConsumeDeepLink: () -> Unit,
    onConsumeDeepLinkRoute: () -> Unit
) {
    val navController = rememberNavController()
    val backStack by navController.currentBackStackEntryAsState()
    val currentRoute = backStack?.destination?.route

    val currentUser by viewModel.currentUser.collectAsStateWithLifecycle()
    val themeMode by viewModel.themeMode.collectAsStateWithLifecycle()
    val language by viewModel.language.collectAsStateWithLifecycle()
    val aiSettings by viewModel.aiSettings.collectAsStateWithLifecycle()
    val workerUrl by viewModel.workerBaseUrl.collectAsStateWithLifecycle()
    val isOnline by viewModel.isOnline.collectAsStateWithLifecycle()
    val catalogState by viewModel.catalogState.collectAsStateWithLifecycle()
    val categories by viewModel.categories.collectAsStateWithLifecycle()
    val activeBanners by viewModel.activeBanners.collectAsStateWithLifecycle()
    val allBanners by viewModel.allBanners.collectAsStateWithLifecycle()
    val allApps by viewModel.allApps.collectAsStateWithLifecycle()
    val pendingApps by viewModel.pendingApps.collectAsStateWithLifecycle()
    val developerProfile by viewModel.developerProfile.collectAsStateWithLifecycle()
    val developerApps by viewModel.developerApps.collectAsStateWithLifecycle()
    val wishlistIds by viewModel.wishlistIds.collectAsStateWithLifecycle()
    val downloadedApps by viewModel.downloadedApps.collectAsStateWithLifecycle()
    val notifications by viewModel.notifications.collectAsStateWithLifecycle()
    val unreadNotifications by viewModel.unreadNotificationCount.collectAsStateWithLifecycle()
    val downloads by viewModel.downloads.collectAsStateWithLifecycle()
    val uploadState by viewModel.uploadState.collectAsStateWithLifecycle()
    val searchState by viewModel.searchState.collectAsStateWithLifecycle()
    val botMessages by viewModel.botMessages.collectAsStateWithLifecycle()
    val isBotResponding by viewModel.isBotResponding.collectAsStateWithLifecycle()
    val adminStats by viewModel.adminStats.collectAsStateWithLifecycle()
    val allUsers by viewModel.allUsers.collectAsStateWithLifecycle()
    val allDevelopers by viewModel.allDevelopers.collectAsStateWithLifecycle()
    val uiMessage by viewModel.uiMessage.collectAsStateWithLifecycle()
    val customLogoPath by viewModel.customStoreLogoPath.collectAsStateWithLifecycle()
    val stagedUploadApk by viewModel.stagedUploadApk.collectAsStateWithLifecycle()
    val publishedSuccessApp by viewModel.publishedSuccessApp.collectAsStateWithLifecycle()
    val cloudStorageConfig by viewModel.cloudStorageConfig.collectAsStateWithLifecycle()
    val cloudStorageStats by viewModel.cloudStorageStats.collectAsStateWithLifecycle()
    val cloudStorageBusy by viewModel.cloudStorageBusy.collectAsStateWithLifecycle()
    val cloudStorageUploadProgress by viewModel.cloudStorageUploadProgress.collectAsStateWithLifecycle()
    val cloudStorageStatusMessage by viewModel.cloudStorageStatusMessage.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    var voiceQuery by remember { mutableStateOf("") }
    var updatingAppTarget by remember { mutableStateOf<StoreApp?>(null) }
    var showLogoPinDialog by remember { mutableStateOf(false) }

    // Upfront runtime permissions & Install-Unknown-Apps guidance
    var permissionsRequestedOnce by rememberSaveable { mutableStateOf(false) }
    var showUnknownAppsPrompt by rememberSaveable { mutableStateOf(false) }

    val upfrontPermissionsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        if (!ApkInstaller.canInstallUnknownApps(context)) {
            showUnknownAppsPrompt = true
        }
    }

    LaunchedEffect(currentUser?.uid) {
        if (!permissionsRequestedOnce) {
            permissionsRequestedOnce = true
            val needed = buildList {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    add(Manifest.permission.POST_NOTIFICATIONS)
                }
                add(Manifest.permission.RECORD_AUDIO)
            }
            upfrontPermissionsLauncher.launch(needed.toTypedArray())
        }
    }

    LaunchedEffect(deepLinkAppId) {
        val targetId = deepLinkAppId?.takeIf { it.isNotBlank() } ?: return@LaunchedEffect
        viewModel.fetchDeepLinkedApp(targetId)
        navController.navigate(StoreRoutes.appDetail(targetId)) {
            launchSingleTop = true
        }
        onConsumeDeepLink()
    }

    LaunchedEffect(uiMessage) {
        uiMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearUiMessage()
        }
    }

    val voiceLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val spoken = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
            if (!spoken.isNullOrBlank()) {
                voiceQuery = spoken
                viewModel.runAiSearch(spoken)
                navController.navigate(StoreRoutes.SEARCH) { launchSingleTop = true }
            }
        }
    }

    fun launchVoiceSearch() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag())
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Search ROX STORE…")
        }
        val resolved = context.packageManager.resolveActivity(intent, 0)
        if (resolved != null) {
            voiceLauncher.launch(intent)
        } else {
            viewModel.postUiMessage("Voice recognition service not available on this device.")
            navController.navigate(StoreRoutes.SEARCH) { launchSingleTop = true }
        }
    }

    val bottomRoutes = setOf(StoreRoutes.HOME, StoreRoutes.GAMES, StoreRoutes.APPS, StoreRoutes.PROFILE)
    val showMainChrome = currentRoute in bottomRoutes

    fun openUploadFlow() {
        if (developerProfile == null && currentUser?.isAdmin != true) {
            navController.navigate(StoreRoutes.DEV_ONBOARDING)
        } else {
            navController.navigate(StoreRoutes.DEV_DASHBOARD)
        }
    }

    LaunchedEffect(deepLinkRoute, currentUser?.isAdmin) {
        val targetRoute = deepLinkRoute?.takeIf { it.isNotBlank() } ?: return@LaunchedEffect
        when (targetRoute) {
            StoreRoutes.ADMIN_DASHBOARD -> {
                if (currentUser?.isAdmin == true) {
                    navController.navigate(StoreRoutes.ADMIN_DASHBOARD) { launchSingleTop = true }
                } else {
                    viewModel.postUiMessage("Admin Dashboard requires verified admin account.")
                }
            }
            StoreRoutes.APP_UPLOAD -> openUploadFlow()
            StoreRoutes.BOT_AI -> navController.navigate(StoreRoutes.BOT_AI) { launchSingleTop = true }
        }
        onConsumeDeepLinkRoute()
    }

    val navItems = listOf(
        Triple(StoreRoutes.HOME, "Home", Icons.Rounded.Home),
        Triple(StoreRoutes.GAMES, "Games", Icons.Rounded.SportsEsports),
        Triple(StoreRoutes.APPS, "Apps", Icons.Rounded.Apps),
        Triple(StoreRoutes.PROFILE, "Profile", Icons.Rounded.Person)
    )

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Box(modifier = Modifier.fillMaxSize()) {
            Scaffold(
                snackbarHost = { SnackbarHost(snackbarHostState) },
                contentWindowInsets = WindowInsets.navigationBars,
                bottomBar = {
                    if (showMainChrome && !useRail) {
                        NavigationBar {
                            navItems.forEach { (route, label, icon) ->
                                NavigationBarItem(
                                    selected = currentRoute == route,
                                    onClick = {
                                        navController.navigate(route) {
                                            popUpTo(StoreRoutes.HOME) { saveState = true }
                                            launchSingleTop = true
                                            restoreState = true
                                        }
                                    },
                                    icon = { Icon(icon, contentDescription = label) },
                                    label = { Text(label) },
                                    modifier = Modifier.testTag("nav_$route")
                                )
                            }
                        }
                    }
                }
            ) { innerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    if (showMainChrome && useRail) {
                        NavigationRail(modifier = Modifier.statusBarsPadding()) {
                            navItems.forEach { (route, label, icon) ->
                                NavigationRailItem(
                                    selected = currentRoute == route,
                                    onClick = {
                                        navController.navigate(route) {
                                            popUpTo(StoreRoutes.HOME) { saveState = true }
                                            launchSingleTop = true
                                            restoreState = true
                                        }
                                    },
                                    icon = { Icon(icon, contentDescription = label) },
                                    label = { Text(label) }
                                )
                            }
                        }
                    }

                    Column(modifier = Modifier.weight(1f).fillMaxSize()) {
                        if (showMainChrome) {
                            Column(modifier = Modifier.statusBarsPadding()) {
                                StoreTopBar(
                                    currentUser = currentUser,
                                    unreadNotifications = unreadNotifications,
                                    customLogoPath = customLogoPath,
                                    onOpenSearch = {
                                        voiceQuery = ""
                                        navController.navigate(StoreRoutes.SEARCH)
                                    },
                                    onVoiceSearch = {
                                        launchVoiceSearch()
                                    },
                                    onOpenNotifications = {
                                        navController.navigate(StoreRoutes.NOTIFICATIONS)
                                    },
                                    onOpenProfile = {
                                        navController.navigate(StoreRoutes.PROFILE) {
                                            popUpTo(StoreRoutes.HOME) { saveState = true }
                                            launchSingleTop = true
                                            restoreState = true
                                        }
                                    },
                                    onLongPressLogo = { showLogoPinDialog = true }
                                )
                            }
                        }

                        NavHost(
                            navController = navController,
                            startDestination = StoreRoutes.HOME,
                            modifier = Modifier.weight(1f),
                            enterTransition = {
                                fadeIn(animationSpec = tween(110, easing = FastOutSlowInEasing))
                            },
                            exitTransition = {
                                fadeOut(animationSpec = tween(90, easing = FastOutSlowInEasing))
                            },
                            popEnterTransition = {
                                fadeIn(animationSpec = tween(110, easing = FastOutSlowInEasing))
                            },
                            popExitTransition = {
                                fadeOut(animationSpec = tween(90, easing = FastOutSlowInEasing))
                            }
                        ) {
                            composable(StoreRoutes.HOME) {
                                Column(modifier = Modifier.fillMaxSize()) {
                                    val successApp = publishedSuccessApp
                                    if (successApp != null) {
                                        Surface(
                                            shape = RoundedCornerShape(18.dp),
                                            color = com.example.ui.theme.StatusSuccess.copy(alpha = 0.14f),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 16.dp, vertical = 6.dp)
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                                            ) {
                                                Surface(
                                                    shape = CircleShape,
                                                    color = com.example.ui.theme.StatusSuccess,
                                                    modifier = Modifier.size(36.dp)
                                                ) {
                                                    Box(contentAlignment = Alignment.Center) {
                                                        Icon(
                                                            imageVector = Icons.Rounded.CheckCircle,
                                                            contentDescription = "Published Successfully",
                                                            tint = Color.White,
                                                            modifier = Modifier.size(22.dp)
                                                        )
                                                    }
                                                }
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = "${successApp.name} Published!",
                                                        style = MaterialTheme.typography.titleSmall,
                                                        fontWeight = FontWeight.Bold,
                                                        color = com.example.ui.theme.StatusSuccess
                                                    )
                                                    Text(
                                                        text = "Saved permanently in Cloud and live for everyone.",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                                TextButton(
                                                    onClick = {
                                                        viewModel.clearPublishedSuccess()
                                                        navController.navigate(StoreRoutes.appDetail(successApp.id))
                                                    }
                                                ) {
                                                    Text("Open", fontWeight = FontWeight.Bold)
                                                }
                                                IconButton(
                                                    onClick = { viewModel.clearPublishedSuccess() },
                                                    modifier = Modifier.size(36.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.Close,
                                                        contentDescription = "Dismiss success message"
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    CatalogScreen(
                                        mode = CatalogFilterMode.HOME,
                                        isOnline = isOnline,
                                        catalogState = catalogState,
                                        categories = categories,
                                        banners = activeBanners,
                                        onRetry = viewModel::refreshCatalog,
                                        onAppClick = {
                                            viewModel.clearPublishedSuccess()
                                            navController.navigate(StoreRoutes.appDetail(it))
                                        },
                                        onUploadClick = ::openUploadFlow
                                    )
                                }
                            }
                            composable(StoreRoutes.GAMES) {
                                CatalogScreen(
                                    mode = CatalogFilterMode.GAMES,
                                    isOnline = isOnline,
                                    catalogState = catalogState,
                                    categories = categories,
                                    banners = activeBanners,
                                    onRetry = viewModel::refreshCatalog,
                                    onAppClick = { navController.navigate(StoreRoutes.appDetail(it)) },
                                    onUploadClick = ::openUploadFlow
                                )
                            }
                            composable(StoreRoutes.APPS) {
                                CatalogScreen(
                                    mode = CatalogFilterMode.APPS,
                                    isOnline = isOnline,
                                    catalogState = catalogState,
                                    categories = categories,
                                    banners = activeBanners,
                                    onRetry = viewModel::refreshCatalog,
                                    onAppClick = { navController.navigate(StoreRoutes.appDetail(it)) },
                                    onUploadClick = ::openUploadFlow
                                )
                            }
                            composable(StoreRoutes.PROFILE) {
                                val publishedList = (catalogState as? CatalogUiState.Ready)?.apps ?: emptyList()
                                ProfileScreen(
                                    currentUser = currentUser,
                                    downloadedCount = downloadedApps.size,
                                    updatesCount = publishedList.count {
                                        val st = ApkAnalyzer.getInstalledState(context, it.packageName)
                                        st.isInstalled && it.versionCode > st.versionCode
                                    },
                                    wishlistCount = wishlistIds.size,
                                    pendingReviewCount = pendingApps.size,
                                    onOpenMyDownloads = { navController.navigate(StoreRoutes.MY_DOWNLOADS) },
                                    onOpenUpdates = { navController.navigate(StoreRoutes.UPDATES) },
                                    onOpenWishlist = { navController.navigate(StoreRoutes.WISHLIST) },
                                    onOpenUploadApp = ::openUploadFlow,
                                    onOpenSettings = { navController.navigate(StoreRoutes.SETTINGS) },
                                    onOpenAdminDashboard = { navController.navigate(StoreRoutes.ADMIN_DASHBOARD) },
                                    onLogout = { viewModel.signOut() }
                                )
                            }
                            composable(StoreRoutes.SEARCH) {
                                AiSearchScreen(
                                    initialQuery = voiceQuery,
                                    searchState = searchState,
                                    onSearch = viewModel::runAiSearch,
                                    onVoiceSearch = ::launchVoiceSearch,
                                    onAppClick = { navController.navigate(StoreRoutes.appDetail(it)) },
                                    onBack = {
                                        viewModel.clearSearch()
                                        navController.popBackStack()
                                    }
                                )
                            }
                            composable(StoreRoutes.BOT_AI) {
                                val publishedList = (catalogState as? CatalogUiState.Ready)?.apps ?: emptyList()
                                val friendlyEngine = when (aiSettings.modelName.trim().lowercase()) {
                                    "gemini-2.5-flash", "sweet-fast", "sweet-fast-2.5" -> "ROX Fast"
                                    "gemini-2.5-pro", "gemini-4-argon", "sweet-pro", "sweet-pro-2.5" -> "ROX Pro"
                                    "gemini-3.5-flash-lite", "gemini-2.5-flash-lite", "sweet-lite", "sweet-lite-2.5" -> "ROX Lite"
                                    "gemini-2.0-flash", "sweet-core-2.0" -> "ROX Core"
                                    "gemini-3-flash-preview", "gemini-3.8-flash", "sweet-next-3.0" -> "ROX Next"
                                    "gemini-4-hydrogen", "sweet-neural-pro", "" -> "ROX Neural Pro"
                                    else -> aiSettings.modelName.replace("gemini", "ROX", ignoreCase = true)
                                }
                                val modelBadge = if (aiSettings.useCustomApi && aiSettings.apiKey.isNotBlank()) {
                                    "Custom $friendlyEngine"
                                } else {
                                    friendlyEngine
                                }
                                BotAiChatScreen(
                                    messages = botMessages,
                                    isResponding = isBotResponding,
                                    publishedApps = publishedList,
                                    activeAiModelLabel = modelBadge,
                                    onSendMessage = viewModel::sendBotMessage,
                                    onClearChat = viewModel::clearBotChat,
                                    onAppClick = { navController.navigate(StoreRoutes.appDetail(it)) },
                                    onBack = { navController.popBackStack() }
                                )
                            }
                            composable(
                                route = StoreRoutes.APP_DETAIL,
                                arguments = listOf(navArgument("appId") { type = NavType.StringType })
                            ) { entry ->
                                val appId = entry.arguments?.getString("appId").orEmpty()
                                val app by viewModel.observeApp(appId).collectAsStateWithLifecycle(initialValue = null)
                                val reviews by viewModel.observeReviews(appId).collectAsStateWithLifecycle(initialValue = emptyList())
                                AppDetailScreen(
                                    app = app,
                                    isWishlisted = wishlistIds.contains(appId),
                                    downloadState = downloads[appId],
                                    reviews = reviews,
                                    onBack = { navController.popBackStack() },
                                    onToggleWishlist = { viewModel.toggleWishlist(appId) },
                                    onStartOrResumeDownload = { app?.let(viewModel::startOrResumeDownload) },
                                    onPauseDownload = { viewModel.pauseDownload(appId) },
                                    onCancelDownload = { viewModel.cancelDownload(appId) },
                                    onInstallApk = { cb -> app?.let { viewModel.installDownloadedApk(it, cb) } },
                                    onPackageUninstalled = {
                                        app?.let { viewModel.onAppUninstalled(it.id, it.packageName) }
                                    },
                                    onResolveVideo = viewModel::resolvePlayableVideo,
                                    onSubmitReview = { rating, comment, cb -> viewModel.submitReview(appId, rating, comment, cb) },
                                    onReportApp = { reason, details -> viewModel.submitReport(appId, reason, details) }
                                )
                            }
                            composable(StoreRoutes.DEV_ONBOARDING) {
                                DeveloperOnboardingScreen(
                                    onBack = { navController.popBackStack() },
                                    onSubmitProfile = viewModel::registerDeveloper,
                                    onCompleted = {
                                        navController.navigate(StoreRoutes.DEV_DASHBOARD) {
                                            popUpTo(StoreRoutes.DEV_ONBOARDING) { inclusive = true }
                                        }
                                    }
                                )
                            }
                            composable(StoreRoutes.DEV_DASHBOARD) {
                                DeveloperDashboardScreen(
                                    developerProfile = developerProfile,
                                    developerApps = developerApps,
                                    categories = categories,
                                    onBack = { navController.popBackStack() },
                                    onUploadNewApp = {
                                        updatingAppTarget = null
                                        viewModel.resetUploadState()
                                        navController.navigate(StoreRoutes.APP_UPLOAD)
                                    },
                                    onUploadNewVersion = { app ->
                                        updatingAppTarget = app
                                        viewModel.resetUploadState()
                                        navController.navigate(StoreRoutes.APP_UPLOAD)
                                    },
                                    onEditAppListing = viewModel::updateAppListing
                                )
                            }
                            composable(StoreRoutes.APP_UPLOAD) {
                                AppUploadScreen(
                                    isAdmin = currentUser?.isAdmin == true,
                                    defaultDeveloperName = developerProfile?.fullName
                                        ?: currentUser?.displayName.orEmpty(),
                                    categories = categories,
                                    uploadState = uploadState,
                                    stagedUploadApk = stagedUploadApk,
                                    updatingApp = updatingAppTarget,
                                    workerBaseUrl = workerUrl,
                                    onBack = {
                                        viewModel.resetUploadState()
                                        navController.popBackStack()
                                    },
                                    onInspectApk = viewModel::inspectApkUri,
                                    onClearStagedApk = viewModel::clearStagedUploadApk,
                                    onPersistMedia = viewModel::persistMediaUri,
                                    onStartUpload = viewModel::startAppUpload,
                                    onPauseUpload = viewModel::pauseUpload,
                                    onResumeUpload = viewModel::resumeUpload,
                                    onResetUpload = { viewModel.resetUploadState(clearStagedApk = true) },
                                    onPublishCompleted = { savedApp ->
                                        viewModel.notifyPublishedSuccess(savedApp)
                                    },
                                    onShowMessage = viewModel::postUiMessage,
                                    onFinishedNavigateBack = {
                                        if (currentUser?.isAdmin == true) {
                                            navController.navigate(StoreRoutes.HOME) {
                                                popUpTo(StoreRoutes.HOME) { inclusive = false }
                                                launchSingleTop = true
                                            }
                                        } else {
                                            navController.popBackStack()
                                        }
                                    }
                                )
                            }
                            composable(StoreRoutes.ADMIN_DASHBOARD) {
                                AdminDashboardScreen(
                                    currentUser = currentUser,
                                    stats = adminStats,
                                    allUsers = allUsers,
                                    allDevelopers = allDevelopers,
                                    pendingApps = pendingApps,
                                    allApps = allApps,
                                    banners = allBanners,
                                    categories = categories,
                                    aiSettings = aiSettings,
                                    customLogoPath = customLogoPath,
                                    workerBaseUrl = workerUrl,
                                    cloudStorageConfig = cloudStorageConfig,
                                    cloudStorageStats = cloudStorageStats,
                                    cloudStorageBusy = cloudStorageBusy,
                                    cloudStorageUploadProgress = cloudStorageUploadProgress,
                                    cloudStorageStatusMessage = cloudStorageStatusMessage,
                                    onBack = { navController.popBackStack() },
                                    onApproveApp = viewModel::approveApp,
                                    onAiReviewApp = viewModel::aiReviewPendingApp,
                                    onAiReviewAllPending = viewModel::aiReviewAllPending,
                                    onRejectApp = viewModel::rejectApp,
                                    onTestDownloadInstall = viewModel::installDownloadedApk,
                                    onToggleFeatured = viewModel::toggleFeatured,
                                    onRemoveApp = viewModel::removeApp,
                                    onSetUserBlocked = viewModel::setUserBlocked,
                                    onPersistBannerMedia = viewModel::persistMediaUri,
                                    onSaveBanner = viewModel::saveBanner,
                                    onToggleBannerActive = viewModel::toggleBannerActive,
                                    onDeleteBanner = viewModel::deleteBanner,
                                    onSendAnnouncement = viewModel::sendAdminAnnouncement,
                                    onAddCategory = viewModel::addCategory,
                                    onDeleteCategory = viewModel::deleteCategory,
                                    onToggleAiSecurity = viewModel::setAiSecurityEnabled,
                                    onTestAiConnection = viewModel::testAiConnection,
                                    onSaveAndActivateAi = viewModel::saveAndActivateAiSettings,
                                    onResetAiSettings = viewModel::resetAiSettingsToDefault,
                                    onSaveCustomLogo = viewModel::updateCustomStoreLogo,
                                    onResetCustomLogo = viewModel::resetCustomStoreLogo,
                                    onPinCustomShortcut = { ok ->
                                        viewModel.postUiMessage(
                                            if (ok) "Home screen shortcut pinned with your custom icon!"
                                            else "Your launcher does not support pinned shortcuts."
                                        )
                                    },
                                    onPinStatsWidget = {
                                        adminStats?.let { AdminStatsWidgetUpdater.syncAndRefresh(context, it) }
                                        val ok = AdminStatsWidgetUpdater.requestPinAdminStatsWidget(context)
                                        viewModel.postUiMessage(
                                            if (ok) "Live Stats widget requested on Home Screen!"
                                            else "Widgets > ROX STORE to add Live Stats."
                                        )
                                    },
                                    onSaveWorkerUrl = viewModel::setWorkerBaseUrl,
                                    onRefreshCloudStorage = { viewModel.refreshCloudStorage(silent = false) },
                                    onSaveCloudStorageConfig = viewModel::saveCloudStorageConfiguration,
                                    onTestCloudStorageConnection = viewModel::testCloudStorageConnection,
                                    onRemoveCloudStorageCredentials = viewModel::removeCloudStorageCredentials,
                                    onUploadFileToR2 = viewModel::uploadAdminFileToR2,
                                    onDeleteR2File = viewModel::deleteR2File,
                                    onNotifyMessage = viewModel::postUiMessage,
                                    onClearCloudStorageMessage = viewModel::clearCloudStorageMessage
                                )
                            }
                            composable(StoreRoutes.MY_DOWNLOADS) {
                                AppCollectionListScreen(
                                    title = "Downloads",
                                    emptyTitle = "No downloads yet",
                                    emptySubtitle = "Downloaded apps appear here.",
                                    apps = downloadedApps,
                                    onBack = { navController.popBackStack() },
                                    onAppClick = { navController.navigate(StoreRoutes.appDetail(it)) }
                                )
                            }
                            composable(StoreRoutes.UPDATES) {
                                val publishedList = (catalogState as? CatalogUiState.Ready)?.apps ?: emptyList()
                                UpdatesScreen(
                                    publishedApps = publishedList,
                                    onBack = { navController.popBackStack() },
                                    onAppClick = { navController.navigate(StoreRoutes.appDetail(it)) }
                                )
                            }
                            composable(StoreRoutes.WISHLIST) {
                                val publishedList = (catalogState as? CatalogUiState.Ready)?.apps ?: emptyList()
                                val savedApps = publishedList.filter { wishlistIds.contains(it.id) }
                                AppCollectionListScreen(
                                    title = "Wishlist",
                                    emptyTitle = "Your wishlist is empty",
                                    emptySubtitle = "Tap the bookmark icon on any app to save it here.",
                                    apps = savedApps,
                                    onBack = { navController.popBackStack() },
                                    onAppClick = { navController.navigate(StoreRoutes.appDetail(it)) }
                                )
                            }
                            composable(StoreRoutes.SETTINGS) {
                                SettingsScreen(
                                    currentUser = currentUser,
                                    themeMode = themeMode,
                                    language = language,
                                    onThemeChange = viewModel::setThemeMode,
                                    onLanguageChange = viewModel::setLanguage,
                                    onUpdateProfilePhoto = viewModel::updateUserProfilePhoto,
                                    onDeleteAccount = viewModel::deleteMyAccount,
                                    onBack = { navController.popBackStack() }
                                )
                            }
                            composable(StoreRoutes.NOTIFICATIONS) {
                                NotificationsScreen(
                                    notifications = notifications,
                                    allApps = allApps,
                                    onMarkAllRead = viewModel::markNotificationsRead,
                                    onBack = { navController.popBackStack() },
                                    onAppClick = { navController.navigate(StoreRoutes.appDetail(it)) }
                                )
                            }
                        }
                    }
                }
            }

            AnimatedVisibility(
                visible = showMainChrome,
                enter = fadeIn(tween(150)) + scaleIn(initialScale = 0.9f, animationSpec = tween(150)),
                exit = fadeOut(tween(110)),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(
                        end = 16.dp,
                        bottom = if (useRail) 24.dp else 94.dp
                    )
            ) {
                BotAiFloatingButton(
                    onClick = {
                        navController.navigate(StoreRoutes.BOT_AI) {
                            launchSingleTop = true
                        }
                    }
                )
            }
        }
    }

    if (showLogoPinDialog) {
        val isAdminUser = currentUser?.isAdmin == true
        AlertDialog(
            onDismissRequest = { showLogoPinDialog = false },
            title = { Text(if (isAdminUser) "Add to Home Screen" else "ROX STORE Shortcut") },
            text = {
                Text(
                    if (isAdminUser) {
                        "Pin Live Stats widget or a ROX STORE shortcut to your Home Screen."
                    } else {
                        "Pin a ROX STORE shortcut to your Home Screen."
                    }
                )
            },
            confirmButton = {
                Button(onClick = {
                    showLogoPinDialog = false
                    if (isAdminUser) {
                        adminStats?.let { AdminStatsWidgetUpdater.syncAndRefresh(context, it) }
                        val ok = AdminStatsWidgetUpdater.requestPinAdminStatsWidget(context)
                        viewModel.postUiMessage(
                            if (ok) "Live Stats widget pinned!"
                            else "Widgets > ROX STORE to place Live Stats."
                        )
                    } else {
                        val ok = MediaImageHelper.pinCustomStoreShortcut(context, customLogoPath)
                        viewModel.postUiMessage(
                            if (ok) "ROX STORE shortcut pinned!"
                            else "Launcher does not support pinned shortcuts."
                        )
                    }
                }) {
                    Text(if (isAdminUser) "Add Stats Widget" else "Add Shortcut")
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (isAdminUser) {
                        TextButton(onClick = {
                            showLogoPinDialog = false
                            val ok = MediaImageHelper.pinCustomStoreShortcut(context, customLogoPath)
                            viewModel.postUiMessage(
                                if (ok) "ROX STORE icon pinned!"
                                else "Launcher does not support pinned shortcuts."
                            )
                        }) {
                            Text("Pin Icon")
                        }
                    }
                    TextButton(onClick = { showLogoPinDialog = false }) {
                        Text("Close")
                    }
                }
            }
        )
    }

    if (showUnknownAppsPrompt) {
        AlertDialog(
            onDismissRequest = { showUnknownAppsPrompt = false },
            title = { Text("Enable Installs") },
            text = {
                Text("Allow \"Install unknown apps\" for ROX STORE for instant app installation.")
            },
            confirmButton = {
                Button(onClick = {
                    showUnknownAppsPrompt = false
                    ApkInstaller.openUnknownSourcesSettings(context)
                }) {
                    Text("Allow Now")
                }
            },
            dismissButton = {
                TextButton(onClick = { showUnknownAppsPrompt = false }) {
                    Text("Later")
                }
            }
        )
    }
}
