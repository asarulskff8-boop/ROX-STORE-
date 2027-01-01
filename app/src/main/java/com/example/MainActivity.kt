package com.example

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.auth.configureAppCheck
import com.example.model.AppLanguage
import com.example.model.ThemeMode
import com.example.ui.StoreViewModel
import com.example.ui.navigation.StoreAppRoot
import com.example.ui.theme.Store3DTheme
import com.example.widget.AdminStatsWidgetUpdater

class MainActivity : ComponentActivity() {
    private var pendingDeepLinkAppId by mutableStateOf<String?>(null)
    private var pendingDeepLinkRoute by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Configure Firebase App Check with launch intent before UI or ViewModels
        configureAppCheck(this, intent)
        pendingDeepLinkAppId = extractAppIdFromIntent(intent)
        pendingDeepLinkRoute = extractRouteFromIntent(intent)

        enableEdgeToEdge()
        runCatching {
            startService(Intent(this, com.example.notifications.AppCleanupService::class.java))
        }
        setContent {
            val viewModel: StoreViewModel = viewModel(
                factory = StoreViewModel.factory(applicationContext)
            )
            val themeMode by viewModel.themeMode.collectAsStateWithLifecycle()
            val language by viewModel.language.collectAsStateWithLifecycle()

            val darkTheme = when (themeMode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }

            Store3DTheme(
                darkTheme = darkTheme,
                isBengali = language == AppLanguage.BN
            ) {
                StoreAppRoot(
                    viewModel = viewModel,
                    deepLinkAppId = pendingDeepLinkAppId,
                    deepLinkRoute = pendingDeepLinkRoute,
                    onConsumeDeepLink = { pendingDeepLinkAppId = null },
                    onConsumeDeepLinkRoute = { pendingDeepLinkRoute = null }
                )
            }
        }
    }

    override fun onDestroy() {
        com.example.notifications.NotificationHelper.cancelAllProgressNotifications(applicationContext)
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        extractAppIdFromIntent(intent)?.let { appId ->
            pendingDeepLinkAppId = appId
        }
        extractRouteFromIntent(intent)?.let { route ->
            pendingDeepLinkRoute = route
        }
    }

    private fun extractAppIdFromIntent(intent: Intent?): String? {
        val extraId = intent?.getStringExtra(com.example.notifications.NotificationHelper.EXTRA_DEEP_LINK_APP_ID)
            ?.takeIf { it.isNotBlank() }
        if (extraId != null) return extraId

        val data: Uri = intent?.data ?: return null
        return when {
            data.scheme == "sweetapp" && data.host == "app" -> {
                data.pathSegments.firstOrNull()?.takeIf { it.isNotBlank() }
            }
            data.scheme == "https" && (data.host == "sweetapp.store" || data.host == "www.sweetapp.store") -> {
                val segments = data.pathSegments
                if (segments.size >= 2 && segments[0] == "app") segments[1].takeIf { it.isNotBlank() } else null
            }
            else -> null
        }
    }

    private fun extractRouteFromIntent(intent: Intent?): String? {
        val extraRoute = intent?.getStringExtra(AdminStatsWidgetUpdater.EXTRA_OPEN_ROUTE)
            ?.takeIf { it.isNotBlank() }
        if (extraRoute != null) return extraRoute

        val data: Uri = intent?.data ?: return null
        if (data.scheme == "sweetapp" && data.host == "route") {
            return data.pathSegments.firstOrNull()?.takeIf { it.isNotBlank() }
        }
        return null
    }
}
