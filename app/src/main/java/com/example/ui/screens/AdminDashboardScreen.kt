package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Campaign
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Crop
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.GppBad
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.PendingActions
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import androidx.compose.ui.res.painterResource
import com.example.R
import com.example.data.auth.ADMIN_EMAIL
import com.example.model.AdminDashboardStats
import com.example.model.AiSecurityCheckResult
import com.example.model.AiSettingsConfig
import com.example.model.AppCategory
import com.example.model.AppStatus
import com.example.model.BannerItem
import com.example.model.CloudStorageConfig
import com.example.model.CloudStorageStats
import com.example.model.DailyMetricPoint
import com.example.model.DeveloperProfile
import com.example.model.R2AssetCategory
import com.example.model.StoreApp
import com.example.model.UserProfile
import com.example.ui.components.AppIconThumb
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.GlassSurface
import com.example.ui.components.ImageCropperDialog
import com.example.ui.components.LocalSweetClickLoader
import com.example.ui.theme.StatusError
import com.example.ui.theme.StatusSuccess
import com.example.ui.theme.StatusWarning
import com.example.ui.theme.StoreAccent
import com.example.ui.theme.StorePrimary
import com.example.ui.theme.StoreSecondary
import com.example.util.CropTarget
import com.example.util.InstallLaunchResult
import com.example.util.MediaImageHelper
import com.example.util.StoreText
import kotlinx.coroutines.delay
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun AdminDashboardScreen(
    currentUser: UserProfile?,
    stats: AdminDashboardStats?,
    allUsers: List<UserProfile>,
    allDevelopers: List<DeveloperProfile>,
    pendingApps: List<StoreApp>,
    allApps: List<StoreApp>,
    banners: List<BannerItem>,
    categories: List<AppCategory>,
    aiSettings: AiSettingsConfig,
    customLogoPath: String = "",
    workerBaseUrl: String = "",
    cloudStorageConfig: CloudStorageConfig = CloudStorageConfig(),
    cloudStorageStats: CloudStorageStats = CloudStorageStats(),
    cloudStorageBusy: Boolean = false,
    cloudStorageUploadProgress: Float? = null,
    cloudStorageStatusMessage: Pair<Boolean, String>? = null,
    onBack: () -> Unit,
    onApproveApp: (String, (Result<Unit>) -> Unit) -> Unit,
    onAiReviewApp: (String, (Result<AiSecurityCheckResult>) -> Unit) -> Unit,
    onAiReviewAllPending: ((Result<Pair<Int, Int>>) -> Unit) -> Unit,
    onRejectApp: (String, String, (Result<Unit>) -> Unit) -> Unit,
    onTestDownloadInstall: (StoreApp, (InstallLaunchResult) -> Unit) -> Unit,
    onToggleFeatured: (String, Boolean) -> Unit,
    onRemoveApp: (String) -> Unit,
    onSetUserBlocked: (String, Boolean) -> Unit,
    onPersistBannerMedia: (Uri, String) -> String?,
    onSaveBanner: (bannerId: String?, title: String, subtitle: String, badge: String, drawableKey: String, targetAppId: String?, active: Boolean) -> Unit,
    onToggleBannerActive: (BannerItem, Boolean) -> Unit,
    onDeleteBanner: (String) -> Unit,
    onSendAnnouncement: (title: String, body: String, targetAppId: String?, (Result<Int>) -> Unit) -> Unit,
    onAddCategory: (String, String, Boolean) -> Unit,
    onDeleteCategory: (String) -> Unit,
    onToggleAiSecurity: (Boolean) -> Unit,
    onTestAiConnection: (Boolean, String, String, (Result<String>) -> Unit) -> Unit,
    onSaveAndActivateAi: (Boolean, String, String, (Result<String>) -> Unit) -> Unit,
    onResetAiSettings: ((Result<String>) -> Unit) -> Unit,
    onSaveCustomLogo: (String) -> Unit = {},
    onResetCustomLogo: () -> Unit = {},
    onPinCustomShortcut: (Boolean) -> Unit = {},
    onPinStatsWidget: () -> Unit = {},
    onSaveWorkerUrl: (String) -> Unit = {},
    onRefreshCloudStorage: () -> Unit = {},
    onSaveCloudStorageConfig: (String, String, String, String, String, String, String) -> Unit = { _, _, _, _, _, _, _ -> },
    onTestCloudStorageConnection: (String, String, String, String, String, String, String) -> Unit = { _, _, _, _, _, _, _ -> },
    onRemoveCloudStorageCredentials: () -> Unit = {},
    onUploadFileToR2: (Uri, R2AssetCategory) -> Unit = { _, _ -> },
    onDeleteR2File: (String) -> Unit = {},
    onNotifyMessage: (String) -> Unit = {},
    onClearCloudStorageMessage: () -> Unit = {}
) {
    if (currentUser?.isAdmin != true || !currentUser.email.equals(ADMIN_EMAIL, ignoreCase = true)) {
        Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            EmptyStateCard(
                icon = Icons.Rounded.GppBad,
                title = "Admin Access Required",
                subtitle = "Only verified administrator ($ADMIN_EMAIL) can access this console.",
                actionLabel = "Go Back",
                onAction = onBack
            )
        }
        return
    }

    var selectedTab by remember { mutableIntStateOf(if (pendingApps.isNotEmpty()) 1 else 0) }
    var approveSuccessName by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(approveSuccessName) {
        if (approveSuccessName != null) {
            delay(1800)
            approveSuccessName = null
        }
    }

    val tabs = listOf(
        "Overview",
        "Pending (${pendingApps.size})",
        "Users (${allUsers.size})",
        "Developers (${allDevelopers.size})",
        "Manage Store",
        "Customize",
        "AI Settings",
        "Cloud Storage"
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
            }
            Column {
                Text("Admin Dashboard", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold)
                Text(currentUser.email, style = MaterialTheme.typography.labelSmall, color = StoreSecondary)
            }
        }

        AnimatedVisibility(visible = approveSuccessName != null, enter = fadeIn(), exit = fadeOut()) {
            Surface(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                shape = RoundedCornerShape(16.dp),
                color = StatusSuccess.copy(alpha = 0.16f)
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = StatusSuccess)
                    Text(
                        text = "${approveSuccessName.orEmpty()} approved! Live on Home & Search; developer notified.",
                        style = MaterialTheme.typography.labelLarge,
                        color = StatusSuccess,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        ScrollableTabRow(selectedTabIndex = selectedTab, edgePadding = 12.dp) {
            tabs.forEachIndexed { idx, title ->
                Tab(
                    selected = selectedTab == idx,
                    onClick = { selectedTab = idx },
                    text = { Text(title, fontWeight = FontWeight.SemiBold) }
                )
            }
        }

        when (selectedTab) {
            0 -> AdminOverviewTab(
                stats = stats,
                customLogoPath = customLogoPath,
                pendingCount = pendingApps.size,
                onSelectTab = { selectedTab = it },
                onPinStatsWidget = onPinStatsWidget
            )
            1 -> AdminPendingReviewTab(
                pendingApps = pendingApps,
                onApprove = { app ->
                    onApproveApp(app.id) { res ->
                        res.onSuccess { approveSuccessName = app.name }
                    }
                },
                onAiReviewApp = { app, done ->
                    onAiReviewApp(app.id) { res ->
                        res.onSuccess { verdict ->
                            if (verdict.isSafe && verdict.riskLevel != "HIGH") {
                                approveSuccessName = "${app.name} (AI)"
                            }
                        }
                        done(res)
                    }
                },
                onAiReviewAllPending = onAiReviewAllPending,
                onReject = onRejectApp,
                onTestInstall = onTestDownloadInstall
            )
            2 -> AdminUsersTab(users = allUsers, onSetBlocked = onSetUserBlocked)
            3 -> AdminDevelopersTab(developers = allDevelopers, allApps = allApps)
            4 -> AdminStoreControlTab(
                allApps = allApps,
                banners = banners,
                categories = categories,
                workerBaseUrl = workerBaseUrl,
                onToggleFeatured = onToggleFeatured,
                onRemoveApp = onRemoveApp,
                onPersistBannerMedia = onPersistBannerMedia,
                onSaveBanner = onSaveBanner,
                onToggleBannerActive = onToggleBannerActive,
                onDeleteBanner = onDeleteBanner,
                onSendAnnouncement = onSendAnnouncement,
                onAddCategory = onAddCategory,
                onDeleteCategory = onDeleteCategory,
                onSaveWorkerUrl = onSaveWorkerUrl
            )
            5 -> AdminCustomizeTab(
                customLogoPath = customLogoPath,
                onSaveCustomLogo = onSaveCustomLogo,
                onResetCustomLogo = onResetCustomLogo,
                onPinShortcutResult = onPinCustomShortcut
            )
            6 -> AdminAiSettingsTab(
                aiSettings = aiSettings,
                onToggleAiSecurity = onToggleAiSecurity,
                onTestAiConnection = onTestAiConnection,
                onSaveAndActivateAi = onSaveAndActivateAi,
                onResetAiSettings = onResetAiSettings
            )
            7 -> AdminCloudStorageTab(
                workerBaseUrl = workerBaseUrl,
                config = cloudStorageConfig,
                stats = cloudStorageStats,
                busy = cloudStorageBusy,
                uploadProgress = cloudStorageUploadProgress,
                statusMessage = cloudStorageStatusMessage,
                onRefresh = onRefreshCloudStorage,
                onSaveConfig = onSaveCloudStorageConfig,
                onTestConnection = onTestCloudStorageConnection,
                onRemoveCredentials = onRemoveCloudStorageCredentials,
                onUploadFile = onUploadFileToR2,
                onDeleteFile = onDeleteR2File,
                onNotify = onNotifyMessage,
                onClearMessage = onClearCloudStorageMessage
            )
        }
    }
}



@Composable
private fun AdminPendingReviewTab(
    pendingApps: List<StoreApp>,
    onApprove: (StoreApp) -> Unit,
    onAiReviewApp: (StoreApp, (Result<AiSecurityCheckResult>) -> Unit) -> Unit,
    onAiReviewAllPending: ((Result<Pair<Int, Int>>) -> Unit) -> Unit,
    onReject: (String, String, (Result<Unit>) -> Unit) -> Unit,
    onTestInstall: (StoreApp, (InstallLaunchResult) -> Unit) -> Unit
) {
    var rejectingApp by remember { mutableStateOf<StoreApp?>(null) }
    var testMessage by remember { mutableStateOf<String?>(null) }
    var aiBusy by remember { mutableStateOf(false) }

    if (pendingApps.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            EmptyStateCard(
                icon = Icons.Rounded.PendingActions,
                title = "No Pending Apps",
                subtitle = "All submitted apps have been reviewed by AI or Admin."
            )
        }
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            GlassSurface(shape = RoundedCornerShape(18.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("AI Guard Batch Review", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Text(
                            "Let AI inspect permissions, metadata & SHA-256 to auto-publish clean apps.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Button(
                        onClick = {
                            if (!aiBusy) {
                                aiBusy = true
                                onAiReviewAllPending { res ->
                                    aiBusy = false
                                    res.onSuccess { (approved, rejected) ->
                                        testMessage = "AI Review complete: $approved approved & published, $rejected flagged."
                                    }.onFailure { err ->
                                        testMessage = err.localizedMessage
                                    }
                                }
                            }
                        },
                        enabled = !aiBusy,
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = StorePrimary)
                    ) {
                        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (aiBusy) "Scanning…" else "AI Approve All")
                    }
                }
            }
        }
        if (testMessage != null) {
            item {
                Text(testMessage!!, style = MaterialTheme.typography.bodySmall, color = StorePrimary)
            }
        }
        items(pendingApps, key = { it.id }) { app ->
            GlassSurface(shape = RoundedCornerShape(22.dp)) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        AppIconThumb(iconPath = app.iconPath, appName = app.name, size = 60.dp, packageName = app.packageName)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(app.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text("By ${app.developerName}", style = MaterialTheme.typography.bodySmall, color = StorePrimary)
                            Text("${app.packageName} • v${app.versionName} (${StoreText.formatBytes(app.sizeBytes)})", style = MaterialTheme.typography.labelSmall)
                        }
                    }

                    Surface(shape = RoundedCornerShape(12.dp), color = StatusSuccess.copy(alpha = 0.12f)) {
                        Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(Icons.Rounded.VerifiedUser, contentDescription = null, tint = StatusSuccess, modifier = Modifier.size(16.dp))
                            Text("Scan: ${app.scanResult.name} — ${app.scanDetails}", style = MaterialTheme.typography.labelSmall)
                        }
                    }

                    Text(app.fullDesc, style = MaterialTheme.typography.bodySmall)
                    Text("Permissions (${app.permissions.size}): ${app.permissions.joinToString { it.substringAfterLast('.') }.ifBlank { "None" }}", style = MaterialTheme.typography.labelSmall)

                    if (app.screenshotPaths.isNotEmpty()) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(app.screenshotPaths) { path ->
                                val shotModel = remember(path) {
                                    MediaImageHelper.resolveCoilModel(path) ?: File(path)
                                }
                                AsyncImage(
                                    model = shotModel,
                                    contentDescription = "Screenshot",
                                    modifier = Modifier.size(width = 90.dp, height = 140.dp),
                                    contentScale = ContentScale.Crop
                                )
                            }
                        }
                    }

                    OutlinedButton(
                        onClick = {
                            onTestInstall(app) { res ->
                                testMessage = when (res) {
                                    is InstallLaunchResult.LaunchedInstaller -> "Launched test installer for ${app.name}"
                                    is InstallLaunchResult.NeedsUnknownSourcesPermission -> "Enable 'Install unknown apps' in Settings to test APK"
                                    is InstallLaunchResult.VerificationFailed -> res.reason
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth().height(46.dp),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(Icons.Rounded.Download, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Test Download / Install APK")
                    }

                    OutlinedButton(
                        onClick = {
                            if (!aiBusy) {
                                aiBusy = true
                                onAiReviewApp(app) { res ->
                                    aiBusy = false
                                    res.onSuccess { verdict ->
                                        testMessage = "${app.name}: ${verdict.riskLevel} — ${verdict.summary}"
                                    }.onFailure { err ->
                                        testMessage = err.localizedMessage
                                    }
                                }
                            }
                        },
                        enabled = !aiBusy,
                        modifier = Modifier.fillMaxWidth().height(46.dp),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = StorePrimary)
                        Spacer(Modifier.width(6.dp))
                        Text("AI Scan & Auto-Decide")
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedButton(
                            onClick = { rejectingApp = app },
                            modifier = Modifier.weight(1f).height(48.dp).testTag("admin_reject_${app.id}"),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = StatusError)
                        ) {
                            Icon(Icons.Rounded.Close, contentDescription = null)
                            Spacer(Modifier.width(4.dp))
                            Text("Reject")
                        }
                        Button(
                            onClick = { onApprove(app) },
                            modifier = Modifier.weight(1f).height(48.dp).testTag("admin_approve_${app.id}"),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = StatusSuccess)
                        ) {
                            Icon(Icons.Rounded.CheckCircle, contentDescription = null)
                            Spacer(Modifier.width(4.dp))
                            Text("Approve")
                        }
                    }
                }
            }
        }
    }

    rejectingApp?.let { target ->
        var reason by remember { mutableStateOf("") }
        var err by remember { mutableStateOf<String?>(null) }
        AlertDialog(
            onDismissRequest = { rejectingApp = null },
            title = { Text("Reject ${target.name}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = reason,
                        onValueChange = { reason = it; err = null },
                        label = { Text("Rejection reason (sent to developer)") },
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (err != null) Text(err!!, color = StatusError, style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onReject(target.id, reason) { res ->
                            res.onSuccess { rejectingApp = null }
                                .onFailure { err = it.localizedMessage }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = StatusError)
                ) { Text("Confirm Reject") }
            },
            dismissButton = { TextButton(onClick = { rejectingApp = null }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun AdminUsersTab(
    users: List<UserProfile>,
    onSetBlocked: (String, Boolean) -> Unit
) {
    var search by remember { mutableStateOf("") }
    val fmt = remember { SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US) }
    val filtered = remember(users, search) {
        if (search.isBlank()) users else users.filter {
            it.displayName.contains(search, ignoreCase = true) || it.email.contains(search, ignoreCase = true)
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                label = { Text("Search users by name or email") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }
        items(filtered, key = { it.uid }) { user ->
            GlassSurface(shape = RoundedCornerShape(18.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(user.displayName + if (user.isAdmin) " (ADMIN)" else "", fontWeight = FontWeight.Bold)
                        Text(user.email, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            "Joined: ${fmt.format(Date(user.createdAt))} • Last: ${fmt.format(Date(user.lastLoginAt))}",
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                    if (!user.isAdmin) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Block, contentDescription = null, tint = if (user.isBlocked) StatusError else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Switch(
                                checked = user.isBlocked,
                                onCheckedChange = { onSetBlocked(user.uid, it) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AdminDevelopersTab(
    developers: List<DeveloperProfile>,
    allApps: List<StoreApp>
) {
    if (developers.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            EmptyStateCard(
                icon = Icons.Rounded.Person,
                title = "No Registered Developers",
                subtitle = "Users who complete Profile > Upload App onboarding appear here."
            )
        }
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        items(developers, key = { it.userId }) { dev ->
            val apps = allApps.filter { it.developerId == dev.userId }
            GlassSurface(shape = RoundedCornerShape(18.dp)) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(dev.fullName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text("Mobile: ${dev.mobileNumber} • DOB: ${dev.dateOfBirth}", style = MaterialTheme.typography.bodySmall)
                    Text("Address: ${dev.address}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("Apps (${apps.size}): ${apps.joinToString { "${it.name} [${it.status}]" }.ifBlank { "None" }}", style = MaterialTheme.typography.labelSmall, color = StorePrimary)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AdminStoreControlTab(
    allApps: List<StoreApp>,
    banners: List<BannerItem>,
    categories: List<AppCategory>,
    workerBaseUrl: String,
    onToggleFeatured: (String, Boolean) -> Unit,
    onRemoveApp: (String) -> Unit,
    onPersistBannerMedia: (Uri, String) -> String?,
    onSaveBanner: (bannerId: String?, title: String, subtitle: String, badge: String, drawableKey: String, targetAppId: String?, active: Boolean) -> Unit,
    onToggleBannerActive: (BannerItem, Boolean) -> Unit,
    onDeleteBanner: (String) -> Unit,
    onSendAnnouncement: (title: String, body: String, targetAppId: String?, (Result<Int>) -> Unit) -> Unit,
    onAddCategory: (String, String, Boolean) -> Unit,
    onDeleteCategory: (String) -> Unit,
    onSaveWorkerUrl: (String) -> Unit
) {
    var editingBanner by remember { mutableStateOf<BannerItem?>(null) }
    var showBannerEditor by remember { mutableStateOf(false) }
    var showAddCategory by remember { mutableStateOf(false) }
    var workerInput by remember(workerBaseUrl) { mutableStateOf(workerBaseUrl) }

    var alertTitle by remember { mutableStateOf("") }
    var alertBody by remember { mutableStateOf("") }
    var alertTargetAppId by remember { mutableStateOf<String?>(null) }
    var alertBusy by remember { mutableStateOf(false) }

    val activeApps = remember(allApps) { allApps.filter { it.status == AppStatus.PUBLISHED } }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Admin Push Feature / New Release Broadcast
        item {
            GlassSurface(shape = RoundedCornerShape(20.dp)) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.Campaign, contentDescription = null, tint = StoreSecondary)
                        Text("Broadcast Feature / Update Alert", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    }
                    Text(
                        text = "Send push alert to all ROX STORE users.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = alertTitle,
                        onValueChange = { alertTitle = it },
                        label = { Text("Alert Title (e.g. New Feature Live!)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("admin_broadcast_title")
                    )
                    OutlinedTextField(
                        value = alertBody,
                        onValueChange = { alertBody = it },
                        label = { Text("Message") },
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth().testTag("admin_broadcast_body")
                    )
                    if (activeApps.isNotEmpty()) {
                        Text("Link App (Optional)", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            item {
                                FilterChip(
                                    selected = alertTargetAppId == null,
                                    onClick = { alertTargetAppId = null },
                                    label = { Text("None") }
                                )
                            }
                            items(activeApps.take(8), key = { "bcast_${it.id}" }) { app ->
                                FilterChip(
                                    selected = alertTargetAppId == app.id,
                                    onClick = { alertTargetAppId = app.id },
                                    label = { Text(app.name) }
                                )
                            }
                        }
                    }
                    Button(
                        onClick = {
                            if (!alertBusy && alertTitle.isNotBlank() && alertBody.isNotBlank()) {
                                alertBusy = true
                                onSendAnnouncement(alertTitle, alertBody, alertTargetAppId) { res ->
                                    alertBusy = false
                                    if (res.isSuccess) {
                                        alertTitle = ""
                                        alertBody = ""
                                        alertTargetAppId = null
                                    }
                                }
                            }
                        },
                        enabled = !alertBusy && alertTitle.isNotBlank() && alertBody.isNotBlank(),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = StoreSecondary),
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("admin_send_broadcast_button")
                    ) {
                        if (alertBusy) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Rounded.Campaign, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Send Sound Notification to Users", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        // Home Banners Section (Add / Edit / Pick & Crop Custom Photo / Optional Text / Toggle Active / Delete)
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Home Banners (${banners.size})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Button(
                        onClick = {
                            editingBanner = null
                            showBannerEditor = true
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.testTag("admin_add_banner_button")
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("New Banner")
                    }
                }
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = StoreSecondary.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, StoreSecondary.copy(alpha = 0.4f))
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Rounded.AspectRatio, contentDescription = null, tint = StoreSecondary, modifier = Modifier.size(20.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = CropTarget.BANNER.recommendedLabel,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.ExtraBold,
                                color = StoreSecondary
                            )
                            Text(
                                text = "Crop any photo inside the app. Leave text blank for a pure bright banner with no dark overlay.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
        items(banners, key = { it.id }) { banner ->
            GlassSurface(shape = RoundedCornerShape(18.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    BannerPreviewThumb(drawableKey = banner.drawableKey, title = banner.titleEn.ifBlank { "Home banner" })
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        if (banner.badgeEn.isNotBlank()) {
                            Text(banner.badgeEn, style = MaterialTheme.typography.labelSmall, color = StoreAccent, fontWeight = FontWeight.Bold)
                        }
                        Text(
                            text = banner.titleEn.ifBlank { "Pure Bright Photo Banner (No Text)" },
                            fontWeight = FontWeight.Bold
                        )
                        if (banner.subtitleEn.isNotBlank()) {
                            Text(banner.subtitleEn, style = MaterialTheme.typography.bodySmall, maxLines = 2)
                        }
                    }
                    Switch(
                        checked = banner.active,
                        onCheckedChange = { onToggleBannerActive(banner, it) }
                    )
                    IconButton(
                        onClick = {
                            editingBanner = banner
                            showBannerEditor = true
                        },
                        modifier = Modifier.testTag("edit_banner_${banner.id}")
                    ) {
                        Icon(Icons.Rounded.Edit, contentDescription = "Edit banner", tint = StorePrimary)
                    }
                    IconButton(onClick = { onDeleteBanner(banner.id) }) {
                        Icon(Icons.Rounded.Delete, contentDescription = "Delete banner", tint = StatusError)
                    }
                }
            }
        }

        // Published & Featured Apps
        item {
            Text("Published & Featured Apps", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        }
        items(activeApps, key = { it.id }) { app ->
            GlassSurface(shape = RoundedCornerShape(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AppIconThumb(iconPath = app.iconPath, appName = app.name, size = 44.dp, packageName = app.packageName)
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(app.name, fontWeight = FontWeight.Bold)
                        Text("${app.downloadsCount} downloads", style = MaterialTheme.typography.labelSmall)
                    }
                    IconButton(onClick = { onToggleFeatured(app.id, !app.isFeatured) }) {
                        Icon(
                            if (app.isFeatured) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                            contentDescription = "Feature app",
                            tint = StoreAccent
                        )
                    }
                    IconButton(onClick = { onRemoveApp(app.id) }) {
                        Icon(Icons.Rounded.Delete, contentDescription = "Remove app", tint = StatusError)
                    }
                }
            }
        }

        // Categories
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Categories (${categories.size})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                TextButton(onClick = { showAddCategory = true }) {
                    Icon(Icons.Rounded.Add, contentDescription = null)
                    Text("Add Category")
                }
            }
        }
        items(categories, key = { it.id }) { cat ->
            GlassSurface(shape = RoundedCornerShape(14.dp)) {
                Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("${cat.nameEn} • ${if (cat.isGame) "Game" else "App"}", modifier = Modifier.weight(1f))
                    IconButton(onClick = { onDeleteCategory(cat.id) }) {
                        Icon(Icons.Rounded.Delete, contentDescription = "Delete category", tint = StatusError)
                    }
                }
            }
        }

        // Admin-only Backend Workers Endpoint
        item {
            GlassSurface(shape = RoundedCornerShape(20.dp)) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Cloudflare Workers Endpoint (HTTPS)",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Admin-only optional APK relay & storage edge URL. Leave blank to use built-in cloud sync.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = workerInput,
                        onValueChange = { workerInput = it },
                        label = { Text("https://sweetapp.workers.dev") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("admin_worker_url_input")
                    )
                    Button(
                        onClick = { onSaveWorkerUrl(workerInput) },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("admin_save_worker_url")
                    ) {
                        Text("Save Backend Endpoint", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }

    if (showBannerEditor) {
        val current = editingBanner
        var titleEn by remember(current) { mutableStateOf(current?.titleEn.orEmpty()) }
        var subtitle by remember(current) { mutableStateOf(current?.subtitleEn.orEmpty()) }
        var badge by remember(current) { mutableStateOf(current?.badgeEn.orEmpty()) }
        var drawableKey by remember(current) { mutableStateOf(current?.drawableKey ?: "img_banner_games") }
        var targetAppId by remember(current) { mutableStateOf(current?.targetAppId) }
        var isActive by remember(current) { mutableStateOf(current?.active ?: true) }
        var pendingBannerCropUri by remember { mutableStateOf<Uri?>(null) }

        val bannerPhotoPicker = rememberLauncherForActivityResult(
            ActivityResultContracts.PickVisualMedia()
        ) { uri ->
            if (uri != null) {
                pendingBannerCropUri = uri
            }
        }

        AlertDialog(
            onDismissRequest = { showBannerEditor = false },
            title = { Text(if (current == null) "Create Home Banner" else "Edit Home Banner") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = StoreSecondary.copy(alpha = 0.14f)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Rounded.AspectRatio, contentDescription = null, tint = StoreSecondary, modifier = Modifier.size(16.dp))
                            Text(
                                text = "${CropTarget.BANNER.recommendedLabel} • Text Optional",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = StoreSecondary
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(2f)
                            .clip(RoundedCornerShape(14.dp))
                    ) {
                        val presetId = when (drawableKey) {
                            "img_banner_games" -> R.drawable.img_banner_games
                            "img_banner_creator" -> R.drawable.img_banner_creator
                            "img_banner_apps" -> R.drawable.img_banner_apps
                            else -> null
                        }
                        if (presetId != null) {
                            Image(
                                painter = painterResource(id = presetId),
                                contentDescription = "Banner preview",
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Crop
                            )
                        } else {
                            val resolved = remember(drawableKey) { MediaImageHelper.resolveCoilModel(drawableKey) }
                            AsyncImage(
                                model = resolved ?: R.drawable.img_banner_apps,
                                contentDescription = "Banner preview",
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Crop
                            )
                        }
                    }

                    Button(
                        onClick = {
                            bannerPhotoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = StoreSecondary),
                        modifier = Modifier.fillMaxWidth().testTag("admin_pick_crop_banner")
                    ) {
                        Icon(Icons.Rounded.Crop, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Pick & Crop Banner Photo (2:1)", fontWeight = FontWeight.Bold)
                    }

                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(
                            "img_banner_games" to "Games Art",
                            "img_banner_apps" to "Apps Art",
                            "img_banner_creator" to "Creator Art"
                        ).forEach { (key, label) ->
                            FilterChip(
                                selected = drawableKey == key,
                                onClick = { drawableKey = key },
                                label = { Text(label) }
                            )
                        }
                        FilterChip(
                            selected = badge.isBlank() && titleEn.isBlank() && subtitle.isBlank(),
                            onClick = {
                                badge = ""
                                titleEn = ""
                                subtitle = ""
                            },
                            leadingIcon = { Icon(Icons.Rounded.Image, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            label = { Text("Pure Photo (No Text)") }
                        )
                    }

                    OutlinedTextField(
                        value = badge,
                        onValueChange = { badge = it },
                        label = { Text("Badge Label (Optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = titleEn,
                        onValueChange = { titleEn = it },
                        label = { Text("Banner Title (Optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = subtitle,
                        onValueChange = { subtitle = it },
                        label = { Text("Subtitle (Optional)") },
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (activeApps.isNotEmpty()) {
                        Text("On Tap Opens App:", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            item {
                                FilterChip(
                                    selected = targetAppId == null,
                                    onClick = { targetAppId = null },
                                    label = { Text("Default") }
                                )
                            }
                            items(activeApps.take(8), key = { "bnr_app_${it.id}" }) { app ->
                                FilterChip(
                                    selected = targetAppId == app.id,
                                    onClick = { targetAppId = app.id },
                                    label = { Text(app.name) }
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Show on Home Screen", style = MaterialTheme.typography.bodyMedium)
                        Switch(checked = isActive, onCheckedChange = { isActive = it })
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onSaveBanner(current?.id, titleEn, subtitle, badge, drawableKey, targetAppId, isActive)
                        showBannerEditor = false
                    },
                    modifier = Modifier.testTag("admin_save_banner_button")
                ) { Text("Save Banner") }
            },
            dismissButton = { TextButton(onClick = { showBannerEditor = false }) { Text("Cancel") } }
        )

        val cropUri = pendingBannerCropUri
        if (cropUri != null) {
            ImageCropperDialog(
                imageUri = cropUri,
                target = CropTarget.BANNER,
                onDismiss = { pendingBannerCropUri = null },
                onCropped = { cropped ->
                    pendingBannerCropUri = null
                    drawableKey = cropped.syncPayload
                }
            )
        }
    }

    if (showAddCategory) {
        var nameEn by remember { mutableStateOf("") }
        var isGame by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { showAddCategory = false },
            title = { Text("Add Category") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = nameEn, onValueChange = { nameEn = it }, label = { Text("Category Name") })
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = !isGame, onClick = { isGame = false }, label = { Text("App") })
                        FilterChip(selected = isGame, onClick = { isGame = true }, label = { Text("Game") })
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    if (nameEn.isNotBlank()) {
                        onAddCategory(nameEn, nameEn, isGame)
                        showAddCategory = false
                    }
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showAddCategory = false }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun BannerPreviewThumb(drawableKey: String, title: String) {
    val presetId = when (drawableKey) {
        "img_banner_games" -> R.drawable.img_banner_games
        "img_banner_creator" -> R.drawable.img_banner_creator
        "img_banner_apps" -> R.drawable.img_banner_apps
        else -> null
    }
    Box(
        modifier = Modifier
            .size(width = 84.dp, height = 42.dp)
            .clip(RoundedCornerShape(10.dp))
    ) {
        if (presetId != null) {
            Image(
                painter = painterResource(id = presetId),
                contentDescription = title,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop
            )
        } else {
            val resolved = remember(drawableKey) { MediaImageHelper.resolveCoilModel(drawableKey) }
            AsyncImage(
                model = resolved ?: R.drawable.img_banner_apps,
                contentDescription = title,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop
            )
        }
    }
}

private fun toNeutralEngineName(raw: String): String {
    val cleaned = raw.trim().lowercase()
    return when (cleaned) {
        "", "gemini-4-hydrogen", "sweet-neural-pro" -> "sweet-neural-pro"
        "gemini-2.5-flash", "sweet-fast", "sweet-fast-2.5" -> "sweet-fast"
        "gemini-2.5-pro", "gemini-4-argon", "sweet-pro", "sweet-pro-2.5" -> "sweet-pro"
        "gemini-3.5-flash-lite", "gemini-2.5-flash-lite", "sweet-lite", "sweet-lite-2.5" -> "sweet-lite"
        "gemini-2.0-flash", "sweet-core-2.0" -> "sweet-core-2.0"
        "gemini-3-flash-preview", "gemini-3.8-flash", "sweet-next-3.0" -> "sweet-next-3.0"
        else -> raw.trim().replace("gemini", "sweet", ignoreCase = true)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AdminAiSettingsTab(
    aiSettings: AiSettingsConfig,
    onToggleAiSecurity: (Boolean) -> Unit,
    onTestAiConnection: (Boolean, String, String, (Result<String>) -> Unit) -> Unit,
    onSaveAndActivateAi: (Boolean, String, String, (Result<String>) -> Unit) -> Unit,
    onResetAiSettings: ((Result<String>) -> Unit) -> Unit
) {
    var useCustomApi by remember(aiSettings.useCustomApi) { mutableStateOf(aiSettings.useCustomApi) }
    var apiKeyInput by remember(aiSettings.apiKey) { mutableStateOf(aiSettings.apiKey) }
    var modelInput by remember(aiSettings.modelName) { mutableStateOf(toNeutralEngineName(aiSettings.modelName)) }
    var showApiKey by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var probeSuccess by remember { mutableStateOf<String?>(null) }
    var probeError by remember { mutableStateOf<String?>(null) }

    val modelPresets = listOf(
        "Sweet Neural Pro" to "sweet-neural-pro",
        "Sweet Fast" to "sweet-fast",
        "Sweet Pro" to "sweet-pro",
        "Sweet Lite" to "sweet-lite",
        "Sweet Next 3.0" to "sweet-next-3.0"
    )

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            val isCustomActive = aiSettings.useCustomApi && aiSettings.apiKey.isNotBlank()
            val activeEngineDisplay = modelPresets.firstOrNull {
                it.second == toNeutralEngineName(aiSettings.modelName)
            }?.first ?: toNeutralEngineName(aiSettings.modelName)
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = Color.Transparent,
                border = BorderStroke(
                    1.dp,
                    Brush.linearGradient(listOf(StoreSecondary.copy(alpha = 0.65f), StorePrimary.copy(alpha = 0.65f)))
                )
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.linearGradient(
                                listOf(
                                    Color(0xFF16133B),
                                    Color(0xFF1F1B52),
                                    Color(0xFF0E2C3E)
                                )
                            )
                        )
                        .padding(18.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(42.dp)
                                    .clip(CircleShape)
                                    .background(StoreSecondary.copy(alpha = 0.2f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AutoAwesome,
                                    contentDescription = null,
                                    tint = StoreSecondary
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (isCustomActive) "CUSTOM AI ENGINE ACTIVE" else "BUILT-IN SWEET AI ACTIVE",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = StoreSecondary
                                )
                                Text(
                                    text = "Engine: $activeEngineDisplay",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = Color.White
                                )
                            }
                        }
                        Text(
                            text = "Controls ROX AI chat & smart search. Plug in a custom key anytime.",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFFD0D6F6)
                        )
                    }
                }
            }
        }

        item {
            GlassSurface(shape = RoundedCornerShape(22.dp)) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(Icons.Rounded.Tune, contentDescription = null, tint = StorePrimary)
                            Column {
                                Text(
                                    text = "Use Custom AI API Key",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "Route all AI answers through your own custom API key & engine.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Switch(
                            checked = useCustomApi,
                            onCheckedChange = {
                                useCustomApi = it
                                probeError = null
                            },
                            modifier = Modifier.testTag("admin_use_custom_ai_switch")
                        )
                    }

                    OutlinedTextField(
                        value = apiKeyInput,
                        onValueChange = {
                            apiKeyInput = it
                            probeError = null
                        },
                        label = { Text("AI API Key") },
                        placeholder = { Text("Paste your AI API key") },
                        leadingIcon = { Icon(Icons.Rounded.Key, contentDescription = null, tint = StorePrimary) },
                        trailingIcon = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(onClick = { showApiKey = !showApiKey }) {
                                    Icon(
                                        imageVector = if (showApiKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                        contentDescription = "Toggle key visibility"
                                    )
                                }
                                if (apiKeyInput.isNotEmpty()) {
                                    IconButton(onClick = { apiKeyInput = "" }) {
                                        Icon(Icons.Rounded.Close, contentDescription = "Clear key")
                                    }
                                }
                            }
                        },
                        visualTransformation = if (showApiKey) VisualTransformation.None else PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("admin_ai_api_key_input")
                    )

                    OutlinedTextField(
                        value = modelInput,
                        onValueChange = {
                            modelInput = it
                            probeError = null
                        },
                        label = { Text("AI Model Engine (Any Engine)") },
                        placeholder = { Text("Select a preset or enter engine ID") },
                        leadingIcon = { Icon(Icons.Rounded.Psychology, contentDescription = null, tint = StoreSecondary) },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("admin_ai_model_input")
                    )

                    Text(
                        text = "Quick Select AI Engines",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        modelPresets.forEach { (displayName, aliasCode) ->
                            FilterChip(
                                selected = modelInput.trim().equals(aliasCode, ignoreCase = true),
                                onClick = { modelInput = aliasCode },
                                label = { Text(displayName) }
                            )
                        }
                    }
                }
            }
        }

        item {
            GlassSurface(shape = RoundedCornerShape(20.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Rounded.Security, contentDescription = null, tint = StoreSecondary)
                        Column {
                            Text(
                                text = "AI Security Guard Auto-Approval",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Inspects permissions, malware signals & publishes clean APKs instantly.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Switch(
                        checked = aiSettings.aiSecurityEnabled,
                        onCheckedChange = onToggleAiSecurity,
                        modifier = Modifier.testTag("admin_ai_security_switch")
                    )
                }
            }
        }

        if (probeSuccess != null) {
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = StatusSuccess.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, StatusSuccess.copy(alpha = 0.4f))
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = StatusSuccess)
                        Text(
                            text = probeSuccess!!,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Bold,
                            color = StatusSuccess
                        )
                    }
                }
            }
        }

        if (probeError != null) {
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = StatusError.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, StatusError.copy(alpha = 0.4f))
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Rounded.GppBad, contentDescription = null, tint = StatusError)
                        Text(
                            text = probeError!!,
                            style = MaterialTheme.typography.bodySmall,
                            color = StatusError
                        )
                    }
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        if (!busy) {
                            busy = true
                            probeSuccess = null
                            probeError = null
                            onTestAiConnection(useCustomApi, apiKeyInput, modelInput) { res ->
                                busy = false
                                res.onSuccess { probeSuccess = it }
                                    .onFailure { probeError = it.localizedMessage ?: "Test failed" }
                            }
                        }
                    },
                    enabled = !busy,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.weight(1f).height(50.dp).testTag("admin_test_ai_button")
                ) {
                    if (busy) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Rounded.Bolt, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Test API")
                    }
                }

                Button(
                    onClick = {
                        if (!busy) {
                            busy = true
                            probeSuccess = null
                            probeError = null
                            onSaveAndActivateAi(useCustomApi, apiKeyInput, modelInput) { res ->
                                busy = false
                                res.onSuccess { probeSuccess = "Saved & Activated • $it" }
                                    .onFailure { probeError = it.localizedMessage ?: "Activation error" }
                            }
                        }
                    },
                    enabled = !busy,
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = StorePrimary),
                    modifier = Modifier.weight(1.3f).height(50.dp).testTag("admin_save_ai_settings")
                ) {
                    Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Save & Activate", fontWeight = FontWeight.Bold)
                }
            }
        }

        item {
            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                TextButton(
                    onClick = {
                        if (!busy) {
                            busy = true
                            probeSuccess = null
                            probeError = null
                            useCustomApi = false
                            apiKeyInput = ""
                            modelInput = "sweet-neural-pro"
                            onResetAiSettings { res ->
                                busy = false
                                res.onSuccess { probeSuccess = it }
                                    .onFailure { probeError = it.localizedMessage }
                            }
                        }
                    },
                    enabled = !busy,
                    modifier = Modifier.testTag("admin_reset_ai_settings")
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Reset to Built-in Sweet AI")
                }
            }
        }
    }
}
