package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.InstallMobile
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil.compose.AsyncImage
import com.example.R
import com.example.model.AppLanguage
import com.example.model.StoreApp
import com.example.model.StoreNotification
import com.example.model.ThemeMode
import com.example.model.UserProfile
import com.example.ui.components.AppIconThumb
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.GlassSurface
import com.example.ui.components.ImageCropperDialog
import com.example.ui.theme.StatusError
import com.example.ui.theme.StatusSuccess
import com.example.ui.theme.StorePrimary
import com.example.ui.theme.StoreSecondary
import com.example.util.ApkAnalyzer
import com.example.util.ApkInstaller
import com.example.util.CropTarget
import com.example.util.MediaImageHelper

@Composable
fun ProfileScreen(
    currentUser: UserProfile?,
    downloadedCount: Int,
    updatesCount: Int,
    wishlistCount: Int,
    pendingReviewCount: Int,
    onOpenMyDownloads: () -> Unit,
    onOpenUpdates: () -> Unit,
    onOpenWishlist: () -> Unit,
    onOpenUploadApp: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenAdminDashboard: () -> Unit,
    onLogout: () -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 92.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Surface(
                shape = RoundedCornerShape(26.dp),
                color = Color.Transparent,
                border = BorderStroke(
                    width = 1.dp,
                    brush = Brush.linearGradient(
                        listOf(StorePrimary.copy(alpha = 0.55f), StoreSecondary.copy(alpha = 0.55f))
                    )
                )
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.linearGradient(
                                listOf(
                                    Color(0xFF050F1B),
                                    Color(0xFF0B1430),
                                    Color(0xFF061D2C)
                                )
                            )
                        )
                        .padding(18.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Surface(
                                modifier = Modifier
                                    .size(66.dp)
                                    .clip(CircleShape)
                                    .border(
                                        2.dp,
                                        Brush.linearGradient(listOf(StoreSecondary, StorePrimary)),
                                        CircleShape
                                    ),
                                shape = CircleShape,
                                color = StorePrimary.copy(alpha = 0.22f)
                            ) {
                                val avatarModel = remember(currentUser?.photoUrl) {
                                    MediaImageHelper.resolveCoilModel(currentUser?.photoUrl)
                                }
                                if (avatarModel != null) {
                                    AsyncImage(
                                        model = avatarModel,
                                        contentDescription = "Avatar",
                                        modifier = Modifier.fillMaxSize(),
                                        contentScale = ContentScale.Crop
                                    )
                                } else {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(
                                            text = currentUser?.displayName?.firstOrNull()?.uppercase() ?: "U",
                                            style = MaterialTheme.typography.headlineMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = Color.White
                                        )
                                    }
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = currentUser?.displayName ?: "ROX Member",
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = Color.White
                                )
                                Text(
                                    text = currentUser?.email.orEmpty(),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color(0xFFB9C2E8)
                                )
                                if (currentUser?.isAdmin == true) {
                                    Spacer(Modifier.height(6.dp))
                                    Surface(shape = RoundedCornerShape(8.dp), color = StoreSecondary.copy(alpha = 0.22f)) {
                                        Text(
                                            text = "VERIFIED ADMIN",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = StoreSecondary,
                                            fontWeight = FontWeight.ExtraBold,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf(
                                "Downloads" to downloadedCount,
                                "Updates" to updatesCount,
                                "Wishlist" to wishlistCount
                            ).forEach { (label, count) ->
                                Surface(
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(14.dp),
                                    color = Color.White.copy(alpha = 0.08f)
                                ) {
                                    Column(
                                        modifier = Modifier.padding(vertical = 8.dp, horizontal = 10.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        Text(
                                            text = "$count",
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = Color.White
                                        )
                                        Text(
                                            text = label,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color(0xFFB9C2E8)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        item {
            ProfileMenuItem(
                icon = Icons.Rounded.Download,
                title = "Downloads",
                badge = downloadedCount.takeIf { it > 0 }?.toString(),
                onClick = onOpenMyDownloads,
                testTag = "profile_downloads"
            )
        }
        item {
            ProfileMenuItem(
                icon = Icons.Rounded.SystemUpdate,
                title = "Updates",
                badge = updatesCount.takeIf { it > 0 }?.toString(),
                onClick = onOpenUpdates,
                testTag = "profile_updates"
            )
        }
        item {
            ProfileMenuItem(
                icon = Icons.Rounded.Bookmark,
                title = "Wishlist",
                badge = wishlistCount.takeIf { it > 0 }?.toString(),
                onClick = onOpenWishlist,
                testTag = "profile_wishlist"
            )
        }
        item {
            ProfileMenuItem(
                icon = Icons.Rounded.Upload,
                title = "Upload",
                subtitle = "Publish APK",
                onClick = onOpenUploadApp,
                testTag = "profile_upload_app"
            )
        }
        item {
            ProfileMenuItem(
                icon = Icons.Rounded.Settings,
                title = "Settings",
                subtitle = "Theme & language",
                onClick = onOpenSettings,
                testTag = "profile_settings"
            )
        }
        if (currentUser?.isAdmin == true) {
            item {
                ProfileMenuItem(
                    icon = Icons.Rounded.AdminPanelSettings,
                    title = "Admin",
                    subtitle = "Cloud R2 & approvals",
                    badge = pendingReviewCount.takeIf { it > 0 }?.toString(),
                    accent = StoreSecondary,
                    onClick = onOpenAdminDashboard,
                    testTag = "profile_admin_dashboard"
                )
            }
        }
        item {
            ProfileMenuItem(
                icon = Icons.AutoMirrored.Rounded.Logout,
                title = "Sign out",
                accent = StatusError,
                onClick = onLogout,
                testTag = "profile_logout"
            )
        }
    }
}

@Composable
private fun ProfileMenuItem(
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    badge: String? = null,
    accent: Color = StorePrimary,
    testTag: String,
    onClick: () -> Unit
) {
    GlassSurface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .testTag(testTag),
        shape = RoundedCornerShape(18.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Icon(icon, contentDescription = null, tint = accent)
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                if (subtitle != null) {
                    Text(subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (badge != null) {
                Surface(shape = CircleShape, color = accent) {
                    Text(
                        text = badge,
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun AppCollectionListScreen(
    title: String,
    emptyTitle: String,
    emptySubtitle: String,
    apps: List<StoreApp>,
    onBack: () -> Unit,
    onAppClick: (String) -> Unit
) {
    Column(modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        Row(modifier = Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
            }
            Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        }
        if (apps.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                EmptyStateCard(icon = Icons.Rounded.Download, title = emptyTitle, subtitle = emptySubtitle)
            }
        } else {
            LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                items(apps, key = { it.id }) { app ->
                    AppRankedRowCard(rank = null, app = app, onClick = { onAppClick(app.id) })
                }
            }
        }
    }
}

@Composable
fun UpdatesScreen(
    publishedApps: List<StoreApp>,
    onBack: () -> Unit,
    onAppClick: (String) -> Unit
) {
    val context = LocalContext.current
    val updatable = remember(publishedApps) {
        publishedApps.filter { app ->
            val installed = ApkAnalyzer.getInstalledState(context, app.packageName)
            installed.isInstalled && app.versionCode > installed.versionCode
        }
    }
    AppCollectionListScreen(
        title = "Available Updates",
        emptyTitle = "All apps are up to date",
        emptySubtitle = "New app updates appear here.",
        apps = updatable,
        onBack = onBack,
        onAppClick = onAppClick
    )
}

@Composable
fun NotificationsScreen(
    notifications: List<StoreNotification>,
    allApps: List<StoreApp> = emptyList(),
    onMarkAllRead: () -> Unit,
    onBack: () -> Unit,
    onAppClick: (String) -> Unit
) {
    val appsById = remember(allApps) { allApps.associateBy { it.id } }
    LaunchedEffect(Unit) {
        onMarkAllRead()
    }
    Column(modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        Row(modifier = Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
            }
            Text("Notifications", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        }
        if (notifications.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                EmptyStateCard(
                    icon = Icons.Rounded.Notifications,
                    title = "No notifications yet",
                    subtitle = "App approvals, rejections, and update alerts appear here."
                )
            }
        } else {
            LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(notifications, key = { it.id }) { notif ->
                    val targetApp = notif.targetAppId?.let { appsById[it] }
                    GlassSurface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = notif.targetAppId != null) {
                                notif.targetAppId?.let(onAppClick)
                            },
                        shape = RoundedCornerShape(18.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            if (targetApp != null) {
                                AppIconThumb(
                                    iconPath = targetApp.iconPath,
                                    appName = targetApp.name,
                                    size = 46.dp,
                                    cornerRadius = 13.dp,
                                    packageName = targetApp.packageName
                                )
                            } else {
                                Image(
                                    painter = painterResource(id = R.drawable.ic_launcher_art),
                                    contentDescription = "ROX STORE",
                                    modifier = Modifier
                                        .size(46.dp)
                                        .clip(RoundedCornerShape(13.dp)),
                                    contentScale = ContentScale.Crop
                                )
                            }
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(notif.title, fontWeight = FontWeight.Bold)
                                Text(
                                    notif.body,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SettingsScreen(
    currentUser: UserProfile?,
    themeMode: ThemeMode,
    language: AppLanguage,
    onThemeChange: (ThemeMode) -> Unit,
    onLanguageChange: (AppLanguage) -> Unit,
    onUpdateProfilePhoto: (String?) -> Unit,
    onDeleteAccount: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var pendingPhotoUri by remember { mutableStateOf<Uri?>(null) }
    var resumeTick by remember { mutableIntStateOf(0) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) resumeTick++
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val unknownAppsGranted = remember(resumeTick) {
        ApkInstaller.canInstallUnknownApps(context)
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) pendingPhotoUri = uri
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
            }
            Text(
                text = if (language == AppLanguage.BN) "সেটিংস" else "Settings",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
        }

        // Profile Photo Card
        GlassSurface(shape = RoundedCornerShape(22.dp)) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = if (language == AppLanguage.BN) "প্রোফাইল ফটো" else "Profile Photo",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Surface(
                        modifier = Modifier
                            .size(64.dp)
                            .clip(CircleShape)
                            .border(
                                2.dp,
                                Brush.linearGradient(listOf(StorePrimary, StoreSecondary)),
                                CircleShape
                            ),
                        shape = CircleShape,
                        color = StorePrimary.copy(alpha = 0.16f)
                    ) {
                        val avatarModel = remember(currentUser?.photoUrl) {
                            MediaImageHelper.resolveCoilModel(currentUser?.photoUrl)
                        }
                        if (avatarModel != null) {
                            AsyncImage(
                                model = avatarModel,
                                contentDescription = "Profile photo",
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Crop
                            )
                        } else {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = currentUser?.displayName?.firstOrNull()?.uppercase() ?: "R",
                                    style = MaterialTheme.typography.headlineSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = StorePrimary
                                )
                            }
                        }
                    }
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = currentUser?.displayName ?: "ROX Member",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = currentUser?.email.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = {
                            photoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = StorePrimary),
                        modifier = Modifier.weight(1f).height(48.dp).testTag("change_profile_photo_button")
                    ) {
                        Icon(Icons.Rounded.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (language == AppLanguage.BN) "ফটো পরিবর্তন করুন" else "Change Photo", fontWeight = FontWeight.Bold)
                    }
                    if (!currentUser?.photoUrl.isNullOrBlank()) {
                        OutlinedButton(
                            onClick = { onUpdateProfilePhoto(null) },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.height(48.dp)
                        ) {
                            Text(if (language == AppLanguage.BN) "রিসেট" else "Clear")
                        }
                    }
                }
            }
        }

        // Appearance / Theme Mode
        GlassSurface(shape = RoundedCornerShape(20.dp)) {
            Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.Palette, contentDescription = null, tint = StorePrimary)
                    Text(
                        text = if (language == AppLanguage.BN) "থিম ও ডার্ক মোড" else "Theme & Dark Mode",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ThemeMode.entries.forEach { mode ->
                        FilterChip(
                            selected = themeMode == mode,
                            onClick = { onThemeChange(mode) },
                            label = { Text(mode.name.lowercase().replaceFirstChar { it.uppercase() }) }
                        )
                    }
                }
            }
        }

        // Language Selection
        GlassSurface(shape = RoundedCornerShape(20.dp)) {
            Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.Language, contentDescription = null, tint = StoreSecondary)
                    Text(
                        text = if (language == AppLanguage.BN) "অ্যাপের ভাষা (Language)" else "App Language",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = language == AppLanguage.EN,
                        onClick = { onLanguageChange(AppLanguage.EN) },
                        label = { Text("English") },
                        modifier = Modifier.testTag("lang_en_chip")
                    )
                    FilterChip(
                        selected = language == AppLanguage.BN,
                        onClick = { onLanguageChange(AppLanguage.BN) },
                        label = { Text("বাংলা") },
                        modifier = Modifier.testTag("lang_bn_chip")
                    )
                }
            }
        }

        // App Install Permission
        GlassSurface(shape = RoundedCornerShape(20.dp)) {
            Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(
                        imageVector = if (unknownAppsGranted) Icons.Rounded.CheckCircle else Icons.Rounded.InstallMobile,
                        contentDescription = null,
                        tint = if (unknownAppsGranted) StatusSuccess else StorePrimary
                    )
                    Text(
                        text = if (language == AppLanguage.BN) "অ্যাপ ইনস্টল পারমিশন" else "App Install Permission",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                }
                Text(
                    text = if (unknownAppsGranted) {
                        if (language == AppLanguage.BN) "অনুমোদিত — ডাউনলোড শেষে সরাসরি ইনস্টলার চালু হবে।"
                        else "Granted — downloaded APKs launch the Android installer smoothly."
                    } else {
                        if (language == AppLanguage.BN) "সেটিংস থেকে \"Install unknown apps\" চালু করুন যেন সরাসরি অ্যাপ ইনস্টল হয়।"
                        else "Enable \"Install unknown apps\" in Android Settings so downloaded apps install seamlessly."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (!unknownAppsGranted) {
                    Button(
                        onClick = { ApkInstaller.openUnknownSourcesSettings(context) },
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = StoreSecondary),
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("settings_install_perm_button")
                    ) {
                        Text(if (language == AppLanguage.BN) "পারমিশন চালু করুন" else "Allow Install Permission", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        // Privacy & Account Deletion
        GlassSurface(shape = RoundedCornerShape(20.dp)) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = if (language == AppLanguage.BN) "অ্যাকাউন্ট ডিলিট ও প্রাইভেসি" else "Privacy & Account Deletion",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = StatusError
                )
                Text(
                    text = if (language == AppLanguage.BN) {
                        "আপনার ROX STORE প্রোফাইল ও ডেভেলপার তথ্য স্থায়ীভাবে মুছে যাবে।"
                    } else {
                        "Erase your ROX STORE profile & account data."
                    },
                    style = MaterialTheme.typography.bodySmall
                )
                Button(
                    onClick = { showDeleteConfirm = true },
                    colors = ButtonDefaults.buttonColors(containerColor = StatusError),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("delete_account_button")
                ) {
                    Icon(Icons.Rounded.DeleteForever, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text(if (language == AppLanguage.BN) "অ্যাকাউন্ট ও ডেটা ডিলিট করুন" else "Delete Account & Data")
                }
            }
        }
    }

    val cropUri = pendingPhotoUri
    if (cropUri != null) {
        ImageCropperDialog(
            imageUri = cropUri,
            target = CropTarget.APP_ICON,
            onDismiss = { pendingPhotoUri = null },
            onCropped = { cropped ->
                pendingPhotoUri = null
                onUpdateProfilePhoto(cropped.syncPayload)
            }
        )
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("Delete Account & All Data?") },
            text = { Text("This action cannot be undone. All your developer apps, profile details, and saved data will be deleted.") },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteConfirm = false
                        onDeleteAccount()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = StatusError)
                ) { Text("Delete Permanently") }
            },
            dismissButton = { TextButton(onClick = { showDeleteConfirm = false }) { Text("Cancel") } }
        )
    }
}
