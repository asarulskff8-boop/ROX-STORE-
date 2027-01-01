package com.example.ui.screens

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.MediaPlayer
import android.net.Uri
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.VideoView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.InstallMobile
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil.compose.AsyncImage
import com.example.model.AppReview
import com.example.model.DownloadStatus
import com.example.model.DownloadTaskState
import com.example.model.StoreApp
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.LocalSweetClickLoader
import com.example.ui.components.PlayStoreIconLoader
import com.example.ui.theme.StatusError
import com.example.ui.theme.StatusSuccess
import com.example.ui.theme.StoreAccent
import com.example.ui.theme.StorePrimary
import com.example.ui.theme.StoreSecondary
import com.example.ui.theme.StoreSecondaryDark
import com.example.util.ApkAnalyzer
import com.example.util.ApkInstaller
import com.example.util.InstallLaunchResult
import com.example.util.MediaImageHelper
import com.example.util.StoreText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AppDetailScreen(
    app: StoreApp?,
    isWishlisted: Boolean,
    downloadState: DownloadTaskState?,
    reviews: List<AppReview>,
    onBack: () -> Unit,
    onToggleWishlist: () -> Unit,
    onStartOrResumeDownload: () -> Unit,
    onPauseDownload: () -> Unit,
    onCancelDownload: () -> Unit,
    onInstallApk: ((InstallLaunchResult) -> Unit) -> Unit,
    onPackageUninstalled: () -> Unit = {},
    onResolveVideo: suspend (StoreApp) -> String? = { it.videoPath },
    onSubmitReview: (rating: Int, comment: String, (Result<Unit>) -> Unit) -> Unit,
    onReportApp: (reason: String, details: String) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var showPermissions by remember { mutableStateOf(false) }
    var expandAbout by remember { mutableStateOf(false) }
    var showUnknownAppsGuide by remember { mutableStateOf(false) }
    var pendingDownloadAfterPermission by rememberSaveable(app?.id) { mutableStateOf(false) }
    var installError by remember { mutableStateOf<String?>(null) }
    var showReviewDialog by remember { mutableStateOf(false) }
    var showReportDialog by remember { mutableStateOf(false) }
    var resumeTick by remember { mutableIntStateOf(0) }

    var showVideoPlayer by remember { mutableStateOf(false) }
    var activeScreenshotIndex by remember { mutableStateOf<Int?>(null) }

    DisposableEffect(lifecycleOwner, app?.id) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                resumeTick++
                if (pendingDownloadAfterPermission && ApkInstaller.canInstallUnknownApps(context)) {
                    pendingDownloadAfterPermission = false
                    installError = null
                    onStartOrResumeDownload()
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val targetPkg = app?.packageName.orEmpty()
    DisposableEffect(context, targetPkg) {
        if (targetPkg.isBlank()) {
            onDispose {}
        } else {
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(ctx: Context?, intent: Intent?) {
                    val pkg = intent?.data?.schemeSpecificPart
                    if (pkg.equals(targetPkg, ignoreCase = true)) {
                        resumeTick++
                        if (intent?.action == Intent.ACTION_PACKAGE_REMOVED &&
                            !intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)
                        ) {
                            onPackageUninstalled()
                        }
                    }
                }
            }
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_PACKAGE_ADDED)
                addAction(Intent.ACTION_PACKAGE_REPLACED)
                addAction(Intent.ACTION_PACKAGE_REMOVED)
                addDataScheme("package")
            }
            ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_EXPORTED)
            onDispose { runCatching { context.unregisterReceiver(receiver) } }
        }
    }

    if (app == null) {
        Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            EmptyStateCard(
                icon = Icons.Rounded.InstallMobile,
                title = "App not found",
                subtitle = "This app may have been removed or unpublished.",
                actionLabel = "Go Back",
                onAction = onBack
            )
        }
        return
    }

    // Resolve cloud promo video source & thumbnail aspect ratio cleanly
    var resolvedVideoPath by remember(app.id, app.videoPath) { mutableStateOf<String?>(null) }
    var videoPreview by remember(app.id, app.videoPath) { mutableStateOf<MediaImageHelper.VideoPreviewInfo?>(null) }
    LaunchedEffect(app.id, app.videoPath) {
        val rawVideo = app.videoPath
        if (!rawVideo.isNullOrBlank()) {
            if (MediaImageHelper.isYouTubeUrl(rawVideo)) {
                resolvedVideoPath = rawVideo
                videoPreview = null
            } else {
                val playable = onResolveVideo(app)
                resolvedVideoPath = playable
                if (!playable.isNullOrBlank()) {
                    videoPreview = withContext(Dispatchers.IO) {
                        MediaImageHelper.extractVideoPreview(playable)
                    }
                }
            }
        } else {
            resolvedVideoPath = null
            videoPreview = null
        }
    }

    val installedState = remember(app.packageName, downloadState?.status, resumeTick) {
        ApkAnalyzer.getInstalledState(context, app.packageName)
    }

    var autoLaunchedInstaller by rememberSaveable(app.id, app.versionCode) { mutableStateOf(false) }

    fun launchAndroidInstaller() {
        onInstallApk { result ->
            when (result) {
                is InstallLaunchResult.LaunchedInstaller -> installError = null
                is InstallLaunchResult.NeedsUnknownSourcesPermission -> showUnknownAppsGuide = true
                is InstallLaunchResult.VerificationFailed -> installError = result.reason
            }
        }
    }

    // Play Store behavior: launch system installer automatically when verified APK is ready
    LaunchedEffect(downloadState?.status) {
        if (downloadState?.status == DownloadStatus.READY_TO_INSTALL && !autoLaunchedInstaller &&
            !(installedState.isInstalled && installedState.versionCode >= app.versionCode)
        ) {
            autoLaunchedInstaller = true
            launchAndroidInstaller()
        } else if (downloadState?.status == DownloadStatus.IDLE || downloadState?.status == DownloadStatus.DOWNLOADING) {
            autoLaunchedInstaller = false
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Play Store Top Navigation Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.size(48.dp)
            ) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = {
                        val encodedId = Uri.encode(app.id)
                        val shareUrl = "https://sweetapp.store/app/$encodedId"
                        val deepUri = "sweetapp://app/$encodedId"
                        val shareText = buildString {
                            append("${app.name} by ${app.developerName}\n")
                            append("Version ${app.versionName} • ${StoreText.formatBytes(app.sizeBytes)}\n\n")
                            append("Open in ROX STORE:\n$shareUrl\n\n")
                            append("App Link: $deepUri")
                        }
                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_SUBJECT, "${app.name} on ROX STORE")
                            putExtra(Intent.EXTRA_TITLE, "${app.name} — ROX STORE")
                            putExtra(Intent.EXTRA_TEXT, shareText)
                        }
                        context.startActivity(Intent.createChooser(shareIntent, "Share ${app.name}"))
                    },
                    modifier = Modifier.size(48.dp).testTag("share_app_button")
                ) {
                    Icon(Icons.Rounded.Share, contentDescription = "Share app")
                }
                IconButton(
                    onClick = onToggleWishlist,
                    modifier = Modifier.size(48.dp).testTag("wishlist_button")
                ) {
                    Icon(
                        imageVector = if (isWishlisted) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                        contentDescription = "Wishlist",
                        tint = if (isWishlisted) StorePrimary else MaterialTheme.colorScheme.onSurface
                    )
                }
                IconButton(
                    onClick = { showReportDialog = true },
                    modifier = Modifier.size(48.dp).testTag("report_app_button")
                ) {
                    Icon(Icons.Rounded.Flag, contentDescription = "Report app")
                }
            }
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            // 1. Google Play Store Header (Icon + Title + Verified Developer + Download Telemetry)
            item {
                val dl = downloadState
                val isDownloadingFlow = dl?.status == DownloadStatus.DOWNLOADING ||
                    dl?.status == DownloadStatus.PAUSED ||
                    dl?.status == DownloadStatus.VERIFYING
                Row(
                    horizontalArrangement = Arrangement.spacedBy(18.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    PlayStoreIconLoader(
                        iconPath = app.iconPath,
                        appName = app.name,
                        downloadStatus = dl?.status,
                        progress = dl?.progress ?: 0f,
                        size = 80.dp,
                        packageName = app.packageName
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = app.name,
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = app.developerName,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = StoreSecondaryDark
                            )
                            Icon(
                                imageVector = Icons.Rounded.VerifiedUser,
                                contentDescription = "Verified Developer",
                                tint = StoreSecondaryDark,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                        if (isDownloadingFlow && dl != null) {
                            val pct = (dl.progress * 100).toInt()
                            val statusText = when (dl.status) {
                                DownloadStatus.VERIFYING -> "Verifying SHA-256 & safety…"
                                DownloadStatus.PAUSED -> "Paused ($pct%) • ${StoreText.formatBytes(dl.downloadedBytes)} / ${StoreText.formatBytes(dl.totalBytes)}"
                                else -> "$pct% of ${StoreText.formatBytes(dl.totalBytes)} • ${StoreText.formatSpeed(dl.speedBytesPerSec)}"
                            }
                            Text(
                                text = statusText,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = StoreSecondaryDark
                            )
                        } else {
                            Text(
                                text = "Verified APK • v${app.versionName} (${app.versionCode})",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // 2. Google Play Store Horizontal Metrics Strip with Vertical Dividers
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    PlayStatColumn(
                        value = if (app.ratingCount > 0) String.format("%.1f ★", app.ratingAvg) else "New",
                        label = "${app.ratingCount} reviews"
                    )
                    VerticalDivider(
                        modifier = Modifier.height(26.dp),
                        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)
                    )
                    PlayStatColumn(
                        value = StoreText.formatBytes(app.sizeBytes),
                        label = "Size"
                    )
                    VerticalDivider(
                        modifier = Modifier.height(26.dp),
                        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)
                    )
                    PlayStatColumn(
                        value = StoreText.formatCount(app.downloadsCount),
                        label = "Downloads"
                    )
                    VerticalDivider(
                        modifier = Modifier.height(26.dp),
                        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)
                    )
                    PlayStatColumn(
                        value = "SDK ${app.minSdk}+",
                        label = app.categoryId.removePrefix("cat_").replaceFirstChar { it.uppercase() }
                    )
                }
            }

            // 3. Google Play Store Pill Action Buttons
            item {
                InstallControlPanel(
                    app = app,
                    installedState = installedState,
                    downloadState = downloadState,
                    installError = installError,
                    onStartOrResume = {
                        if (!ApkInstaller.canInstallUnknownApps(context)) {
                            pendingDownloadAfterPermission = true
                            showUnknownAppsGuide = true
                        } else {
                            installError = null
                            onStartOrResumeDownload()
                        }
                    },
                    onPause = onPauseDownload,
                    onCancel = onCancelDownload,
                    onInstallNow = {
                        launchAndroidInstaller()
                    },
                    onOpenInstalled = {
                        ApkAnalyzer.getLaunchIntent(context, app.packageName)?.let { context.startActivity(it) }
                    },
                    onUninstall = {
                        ApkInstaller.launchUninstall(context, app.packageName)
                    }
                )
            }

            // 4. Unified Google Play Store Media Gallery (Promo Video FIRST at exact aspect ratio, then clickable Screenshots)
            if (!app.videoPath.isNullOrBlank() || app.screenshotPaths.isNotEmpty()) {
                item {
                    val galleryHeight = 224.dp
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(vertical = 2.dp)
                    ) {
                        if (!app.videoPath.isNullOrBlank()) {
                            item(key = "promo_video_first") {
                                val ytId = remember(app.videoPath) {
                                    MediaImageHelper.extractYouTubeVideoId(app.videoPath)
                                }
                                val aspect = (videoPreview?.aspectRatio ?: (16f / 9f)).coerceIn(0.5625f, 1.95f)
                                val cardWidth = galleryHeight * aspect
                                val durMs = videoPreview?.durationMs ?: 0L
                                val durLabel = if (durMs > 0L) formatDuration(durMs) else "PROMO"

                                Box(
                                    modifier = Modifier
                                        .width(cardWidth)
                                        .height(galleryHeight)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(
                                            Brush.linearGradient(
                                                listOf(
                                                    StorePrimary.copy(alpha = 0.85f),
                                                    StoreSecondaryDark.copy(alpha = 0.85f)
                                                )
                                            )
                                        )
                                        .clickable { showVideoPlayer = true }
                                        .testTag("promo_video_card"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (ytId != null) {
                                        AsyncImage(
                                            model = MediaImageHelper.youTubeThumbnailUrl(ytId),
                                            contentDescription = "${app.name} YouTube promo thumbnail",
                                            modifier = Modifier.fillMaxSize(),
                                            contentScale = ContentScale.Crop
                                        )
                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .background(Color.Black.copy(alpha = 0.22f))
                                        )
                                    } else {
                                        val thumb = videoPreview?.thumbnail
                                        if (thumb != null) {
                                            Image(
                                                bitmap = thumb.asImageBitmap(),
                                                contentDescription = "${app.name} promo video preview",
                                                modifier = Modifier.fillMaxSize(),
                                                contentScale = ContentScale.Crop
                                            )
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .background(Color.Black.copy(alpha = 0.22f))
                                            )
                                        }
                                    }

                                    // Play circle overlay
                                    Surface(
                                        shape = CircleShape,
                                        color = Color.Black.copy(alpha = 0.68f),
                                        border = BorderStroke(1.5.dp, Color.White.copy(alpha = 0.85f)),
                                        modifier = Modifier.size(58.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = Icons.Rounded.PlayArrow,
                                                contentDescription = "Play promo video",
                                                tint = Color.White,
                                                modifier = Modifier.size(34.dp)
                                            )
                                        }
                                    }

                                    // Play Store style bottom-left Trailer badge
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = Color.Black.copy(alpha = 0.72f),
                                        modifier = Modifier
                                            .align(Alignment.BottomStart)
                                            .padding(10.dp)
                                    ) {
                                        Text(
                                            text = when {
                                                ytId != null -> "YouTube Promo"
                                                durMs > 0L -> "Promo • $durLabel"
                                                else -> "Promo Video"
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = Color.White,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                        )
                                    }
                                }
                            }
                        }

                        itemsIndexed(app.screenshotPaths) { index, path ->
                            val shotModel = remember(path) {
                                MediaImageHelper.resolveCoilModel(path) ?: File(path)
                            }
                            AsyncImage(
                                model = shotModel,
                                contentDescription = "${app.name} screenshot ${index + 1}",
                                modifier = Modifier
                                    .width(136.dp)
                                    .height(galleryHeight)
                                    .clip(RoundedCornerShape(14.dp))
                                    .border(
                                        width = 0.8.dp,
                                        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f),
                                        shape = RoundedCornerShape(14.dp)
                                    )
                                    .background(MaterialTheme.colorScheme.surfaceVariant)
                                    .clickable { activeScreenshotIndex = index }
                                    .testTag("detail_screenshot_$index"),
                                contentScale = ContentScale.Crop
                            )
                        }
                    }
                }
            }

            // 5. Google Play Store "About this app ->" Section
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { expandAbout = !expandAbout }
                            .padding(vertical = 4.dp)
                            .testTag("about_app_header"),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "About this app",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Icon(
                            imageVector = if (expandAbout) Icons.Rounded.ExpandLess else Icons.AutoMirrored.Rounded.ArrowForward,
                            contentDescription = "Expand about app",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Text(
                        text = app.fullDesc.ifBlank { app.shortDesc },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = if (expandAbout) Int.MAX_VALUE else 4,
                        overflow = TextOverflow.Ellipsis
                    )

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        AssistChip(
                            onClick = {},
                            label = { Text(if (app.isGame) "Game" else "App") }
                        )
                        AssistChip(
                            onClick = {},
                            label = { Text(app.categoryId.removePrefix("cat_").replaceFirstChar { it.uppercase() }) }
                        )
                        AssistChip(
                            onClick = {},
                            label = { Text("v${app.versionName}") }
                        )
                    }

                    if (app.whatsNew.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = "What's new",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = StorePrimary
                                )
                                Text(
                                    text = app.whatsNew,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
            }

            // 6. Google Play Store "Data safety & AI Guard" Section
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { showPermissions = !showPermissions },
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Rounded.Security, contentDescription = null, tint = StoreSecondaryDark)
                                Column {
                                    Text(
                                        text = "Data safety & AI Guard",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = "${app.permissions.size} permissions • ${app.scanResult.name}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = StatusSuccess
                                    )
                                }
                            }
                            Icon(
                                imageVector = if (showPermissions) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                contentDescription = "Toggle permissions"
                            )
                        }

                        Text(
                            text = "${app.scanDetails}\nPackage: ${app.packageName}\nSHA-256: ${app.sha256.take(24)}…",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        if (showPermissions) {
                            app.permissions.ifEmpty { listOf("No special permissions requested") }.forEach { perm ->
                                Text(
                                    text = "• ${perm.substringAfterLast('.')}",
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                    }
                }
            }

            // 7. Google Play Store "Ratings and reviews" Histogram & Review Cards
            item {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Ratings and reviews",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        TextButton(
                            onClick = { showReviewDialog = true },
                            modifier = Modifier.testTag("write_review_button")
                        ) {
                            Text("Write a review", fontWeight = FontWeight.SemiBold)
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(20.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(horizontalAlignment = Alignment.Start) {
                            Text(
                                text = if (app.ratingCount > 0) String.format("%.1f", app.ratingAvg) else "0.0",
                                style = MaterialTheme.typography.displaySmall,
                                fontWeight = FontWeight.Bold
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                val filled = kotlin.math.round(app.ratingAvg).toInt()
                                (1..5).forEach { s ->
                                    Icon(
                                        imageVector = if (s <= filled) Icons.Rounded.Star else Icons.Rounded.StarOutline,
                                        contentDescription = null,
                                        tint = StoreSecondaryDark,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = "${app.ratingCount} reviews",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            val totalRevs = reviews.size.coerceAtLeast(1)
                            (5 downTo 1).forEach { star ->
                                val countForStar = reviews.count { it.rating == star }
                                val fraction = if (reviews.isEmpty()) 0f else countForStar.toFloat() / totalRevs.toFloat()
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = star.toString(),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.width(12.dp)
                                    )
                                    LinearProgressIndicator(
                                        progress = { fraction },
                                        color = StoreSecondaryDark,
                                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(7.dp)
                                            .clip(RoundedCornerShape(4.dp))
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (reviews.isEmpty()) {
                item {
                    Text(
                        text = "No reviews yet. Tap \"Write a review\" to share your experience!",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                items(reviews, key = { it.id }) { rev ->
                    val dateLabel = remember(rev.createdAt) {
                        SimpleDateFormat("MMM d, yyyy", Locale.US).format(Date(rev.createdAt))
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = StorePrimary.copy(alpha = 0.16f),
                                modifier = Modifier.size(34.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = rev.userName.firstOrNull()?.uppercase() ?: "U",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = StorePrimary
                                    )
                                }
                            }
                            Text(
                                text = rev.userName,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(1.dp)) {
                                (1..5).forEach { s ->
                                    Icon(
                                        imageVector = if (s <= rev.rating) Icons.Rounded.Star else Icons.Rounded.StarOutline,
                                        contentDescription = null,
                                        tint = StoreSecondaryDark,
                                        modifier = Modifier.size(13.dp)
                                    )
                                }
                            }
                            Text(
                                text = dateLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            text = rev.comment,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }
    }

    // Full-Screen In-App Video Player Dialog
    if (showVideoPlayer && !app.videoPath.isNullOrBlank()) {
        InAppVideoPlayerDialog(
            appName = app.name,
            videoPath = resolvedVideoPath ?: app.videoPath,
            onDismiss = { showVideoPlayer = false }
        )
    }

    // Full-Screen Swipeable & Pinch-Zoomable Screenshot Lightbox Dialog
    activeScreenshotIndex?.let { initialIdx ->
        if (app.screenshotPaths.isNotEmpty()) {
            FullScreenScreenshotLightbox(
                appName = app.name,
                screenshotPaths = app.screenshotPaths,
                initialIndex = initialIdx.coerceIn(0, app.screenshotPaths.lastIndex),
                onDismiss = { activeScreenshotIndex = null }
            )
        }
    }

    if (showUnknownAppsGuide) {
        AlertDialog(
            onDismissRequest = {
                showUnknownAppsGuide = false
                pendingDownloadAfterPermission = false
            },
            title = { Text("Allow \"Install unknown apps\"") },
            text = {
                Text(
                    "Allow \"Install from this source\" once so ROX STORE can launch app installs automatically."
                )
            },
            confirmButton = {
                Button(onClick = {
                    showUnknownAppsGuide = false
                    ApkInstaller.openUnknownSourcesSettings(context)
                }) {
                    Text("Open Settings")
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    showUnknownAppsGuide = false
                    pendingDownloadAfterPermission = false
                }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showReviewDialog) {
        var rating by remember { mutableIntStateOf(5) }
        var comment by remember { mutableStateOf("") }
        var error by remember { mutableStateOf<String?>(null) }

        AlertDialog(
            onDismissRequest = { showReviewDialog = false },
            title = { Text("Rate ${app.name}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(horizontalArrangement = Arrangement.Center, modifier = Modifier.fillMaxWidth()) {
                        (1..5).forEach { star ->
                            IconButton(onClick = { rating = star }) {
                                Icon(
                                    imageVector = if (star <= rating) Icons.Rounded.Star else Icons.Rounded.StarOutline,
                                    contentDescription = "$star stars",
                                    tint = StoreAccent
                                )
                            }
                        }
                    }
                    OutlinedTextField(
                        value = comment,
                        onValueChange = { comment = it },
                        label = { Text("Your review") },
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (error != null) {
                        Text(error!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    onSubmitReview(rating, comment) { res ->
                        res.onSuccess { showReviewDialog = false }
                            .onFailure { error = it.localizedMessage }
                    }
                }) { Text("Submit") }
            },
            dismissButton = { TextButton(onClick = { showReviewDialog = false }) { Text("Cancel") } }
        )
    }

    if (showReportDialog) {
        var reason by remember { mutableStateOf("Malware / Suspicious behavior") }
        var details by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showReportDialog = false },
            title = { Text("Report ${app.name}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = reason, onValueChange = { reason = it }, label = { Text("Reason") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = details, onValueChange = { details = it }, label = { Text("Details") }, minLines = 2, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                Button(onClick = {
                    onReportApp(reason, details)
                    showReportDialog = false
                }) { Text("Submit Report") }
            },
            dismissButton = { TextButton(onClick = { showReportDialog = false }) { Text("Cancel") } }
        )
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun InAppVideoPlayerDialog(
    appName: String,
    videoPath: String?,
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        val context = LocalContext.current
        val ytId = remember(videoPath) { MediaImageHelper.extractYouTubeVideoId(videoPath) }
        var isPrepared by remember { mutableStateOf(false) }
        var isPlaying by remember { mutableStateOf(true) }
        var isMuted by remember { mutableStateOf(false) }
        var durationMs by remember { mutableIntStateOf(0) }
        var positionMs by remember { mutableIntStateOf(0) }
        var playerError by remember { mutableStateOf<String?>(null) }
        var videoViewRef by remember { mutableStateOf<VideoView?>(null) }
        var mediaPlayerRef by remember { mutableStateOf<MediaPlayer?>(null) }
        var webViewRef by remember { mutableStateOf<WebView?>(null) }

        DisposableEffect(ytId) {
            onDispose {
                runCatching {
                    webViewRef?.apply {
                        stopLoading()
                        loadUrl("about:blank")
                        destroy()
                    }
                    webViewRef = null
                }
            }
        }

        LaunchedEffect(isPrepared, isPlaying, videoViewRef, ytId) {
            while (ytId == null && isPrepared && isPlaying) {
                val vv = videoViewRef
                if (vv != null) {
                    runCatching {
                        positionMs = vv.currentPosition.coerceAtLeast(0)
                        if (vv.duration > 0) durationMs = vv.duration
                    }
                }
                delay(250)
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            if (videoPath.isNullOrBlank()) {
                Column(
                    modifier = Modifier.align(Alignment.Center),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CircularProgressIndicator(color = Color.White)
                    Text("Loading promo video from cloud…", color = Color.White)
                }
            } else if (ytId != null) {
                AndroidView(
                    factory = { ctx ->
                        WebView(ctx).apply {
                            webViewRef = this
                            setBackgroundColor(android.graphics.Color.BLACK)
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.mediaPlaybackRequiresUserGesture = false
                            settings.useWideViewPort = true
                            settings.loadWithOverviewMode = true
                            webChromeClient = WebChromeClient()
                            webViewClient = WebViewClient()
                            val html = """
                                <!DOCTYPE html>
                                <html>
                                <head>
                                  <meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0">
                                  <style>
                                    html, body { margin: 0; padding: 0; width: 100%; height: 100%; background: #000; display: flex; align-items: center; justify-content: center; }
                                    iframe { width: 100%; height: 100%; border: 0; }
                                  </style>
                                </head>
                                <body>
                                  <iframe
                                    src="https://www.youtube-nocookie.com/embed/$ytId?autoplay=1&rel=0&playsinline=1&modestbranding=1"
                                    allow="autoplay; encrypted-media; picture-in-picture; fullscreen"
                                    allowfullscreen>
                                  </iframe>
                                </body>
                                </html>
                            """.trimIndent()
                            loadDataWithBaseURL("https://www.youtube-nocookie.com", html, "text/html", "utf-8", null)
                        }
                    },
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(top = 64.dp, bottom = 72.dp)
                )
            } else if (playerError != null) {
                Column(
                    modifier = Modifier.align(Alignment.Center).padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(playerError!!, color = Color.White, style = MaterialTheme.typography.bodyMedium)
                    Button(onClick = onDismiss) { Text("Close") }
                }
            } else {
                AndroidView(
                    factory = { ctx ->
                        VideoView(ctx).apply {
                            videoViewRef = this
                            val uri = if (videoPath.startsWith("http://", true) || videoPath.startsWith("https://", true)) {
                                Uri.parse(videoPath)
                            } else {
                                Uri.fromFile(File(videoPath))
                            }
                            setVideoURI(uri)
                            setOnPreparedListener { mp ->
                                mediaPlayerRef = mp
                                isPrepared = true
                                durationMs = mp.duration.coerceAtLeast(0)
                                val vol = if (isMuted) 0f else 1f
                                mp.setVolume(vol, vol)
                                mp.isLooping = true
                                start()
                                isPlaying = true
                            }
                            setOnErrorListener { _, _, _ ->
                                playerError = "Unable to play this video format on your device."
                                true
                            }
                        }
                    },
                    modifier = Modifier
                        .fillMaxSize()
                        .clickable {
                            val vv = videoViewRef ?: return@clickable
                            if (vv.isPlaying) {
                                vv.pause()
                                isPlaying = false
                            } else {
                                vv.start()
                                isPlaying = true
                            }
                        }
                )

                if (!isPrepared && playerError == null) {
                    CircularProgressIndicator(
                        color = Color.White,
                        modifier = Modifier.align(Alignment.Center)
                    )
                }
            }

            // Top Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Black.copy(alpha = 0.72f), Color.Transparent)
                        )
                    )
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "$appName • Promo Video",
                    color = Color.White,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(48.dp).testTag("close_video_player")
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close video player", tint = Color.White)
                }
            }

            if (ytId != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f))
                            )
                        )
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Playing in ROX STORE",
                        color = Color.White.copy(alpha = 0.82f),
                        style = MaterialTheme.typography.labelMedium
                    )
                    OutlinedButton(
                        onClick = {
                            runCatching {
                                context.startActivity(
                                    Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/watch?v=$ytId"))
                                )
                            }
                        },
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.6f))
                    ) {
                        Icon(Icons.Rounded.OpenInNew, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Open in YouTube", color = Color.White)
                    }
                }
            } else if (!videoPath.isNullOrBlank() && playerError == null) {
                // Bottom Scrubber & Audio Controls for MP4 videos
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, Color.Black.copy(alpha = 0.82f))
                            )
                        )
                        .padding(horizontal = 14.dp, vertical = 12.dp)
                ) {
                    if (durationMs > 0) {
                        Slider(
                            value = positionMs.toFloat().coerceIn(0f, durationMs.toFloat()),
                            onValueChange = { newPos ->
                                positionMs = newPos.toInt()
                                videoViewRef?.seekTo(positionMs)
                            },
                            valueRange = 0f..durationMs.toFloat(),
                            colors = SliderDefaults.colors(
                                thumbColor = StoreSecondary,
                                activeTrackColor = StoreSecondary,
                                inactiveTrackColor = Color.White.copy(alpha = 0.35f)
                            )
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = {
                                    val vv = videoViewRef ?: return@IconButton
                                    if (vv.isPlaying) {
                                        vv.pause()
                                        isPlaying = false
                                    } else {
                                        vv.start()
                                        isPlaying = true
                                    }
                                },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(
                                    imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                    contentDescription = if (isPlaying) "Pause video" else "Play video",
                                    tint = Color.White
                                )
                            }
                            Text(
                                text = "${formatDuration(positionMs.toLong())} / ${formatDuration(durationMs.toLong())}",
                                color = Color.White,
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                        IconButton(
                            onClick = {
                                isMuted = !isMuted
                                val vol = if (isMuted) 0f else 1f
                                runCatching { mediaPlayerRef?.setVolume(vol, vol) }
                            },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(
                                imageVector = if (isMuted) Icons.Rounded.VolumeOff else Icons.Rounded.VolumeUp,
                                contentDescription = if (isMuted) "Unmute" else "Mute",
                                tint = Color.White
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FullScreenScreenshotLightbox(
    appName: String,
    screenshotPaths: List<String>,
    initialIndex: Int,
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        val pagerState = rememberPagerState(initialPage = initialIndex) { screenshotPaths.size }
        val scope = rememberCoroutineScope()

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxSize()
            ) { page ->
                var scale by remember(page) { mutableFloatStateOf(1f) }
                var offset by remember(page) { mutableStateOf(Offset.Zero) }
                val shotModel = remember(screenshotPaths[page]) {
                    MediaImageHelper.resolveCoilModel(screenshotPaths[page]) ?: File(screenshotPaths[page])
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(page) {
                            detectTapGestures(
                                onDoubleTap = {
                                    if (scale > 1.2f) {
                                        scale = 1f
                                        offset = Offset.Zero
                                    } else {
                                        scale = 2.2f
                                    }
                                }
                            )
                        }
                        .pointerInput(page) {
                            detectTransformGestures { _, pan, zoom, _ ->
                                val nextScale = (scale * zoom).coerceIn(1f, 3.2f)
                                scale = nextScale
                                offset = if (nextScale > 1.02f) {
                                    offset + pan
                                } else {
                                    Offset.Zero
                                }
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    AsyncImage(
                        model = shotModel,
                        contentDescription = "$appName screenshot ${page + 1}",
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 8.dp, vertical = 56.dp)
                            .graphicsLayer {
                                scaleX = scale
                                scaleY = scale
                                translationX = offset.x
                                translationY = offset.y
                            },
                        contentScale = ContentScale.Fit
                    )
                }
            }

            // Header bar with counter + Close button
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .background(Color.Black.copy(alpha = 0.55f))
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "${pagerState.currentPage + 1} / ${screenshotPaths.size}",
                    color = Color.White,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(48.dp).testTag("close_screenshot_viewer")
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close screenshot viewer", tint = Color.White)
                }
            }

            // Bottom thumbnail strip
            if (screenshotPaths.size > 1) {
                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                        .background(Color.Black.copy(alpha = 0.65f))
                        .padding(vertical = 10.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    itemsIndexed(screenshotPaths) { idx, path ->
                        val isSelected = idx == pagerState.currentPage
                        val thumbModel = remember(path) {
                            MediaImageHelper.resolveCoilModel(path) ?: File(path)
                        }
                        AsyncImage(
                            model = thumbModel,
                            contentDescription = "Thumbnail ${idx + 1}",
                            modifier = Modifier
                                .size(width = 46.dp, height = 64.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .border(
                                    width = if (isSelected) 2.dp else 0.5.dp,
                                    color = if (isSelected) StoreSecondary else Color.White.copy(alpha = 0.4f),
                                    shape = RoundedCornerShape(8.dp)
                                )
                                .clickable {
                                    scope.launch { pagerState.animateScrollToPage(idx) }
                                },
                            contentScale = ContentScale.Crop
                        )
                    }
                }
            }
        }
    }
}

private fun formatDuration(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val mins = totalSec / 60L
    val secs = totalSec % 60L
    return String.format(Locale.US, "%d:%02d", mins, secs)
}

@Composable
private fun PlayStatColumn(value: String, label: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun InstallControlPanel(
    app: StoreApp,
    installedState: com.example.util.InstalledPackageState,
    downloadState: DownloadTaskState?,
    installError: String?,
    onStartOrResume: () -> Unit,
    onPause: () -> Unit,
    onCancel: () -> Unit,
    onInstallNow: () -> Unit,
    onOpenInstalled: () -> Unit,
    onUninstall: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (installedState.isInstalled && installedState.versionCode >= app.versionCode) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onUninstall,
                    modifier = Modifier.weight(1f).height(50.dp).testTag("uninstall_app_button"),
                    shape = RoundedCornerShape(25.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = StatusError)
                ) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Uninstall", fontWeight = FontWeight.Bold)
                }
                Button(
                    onClick = onOpenInstalled,
                    modifier = Modifier.weight(1f).height(50.dp).testTag("open_app_button"),
                    shape = RoundedCornerShape(25.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFF00C896),
                        contentColor = Color.White
                    )
                ) {
                    Icon(Icons.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Open", fontWeight = FontWeight.ExtraBold)
                }
            }
        } else {
            when (downloadState?.status) {
                DownloadStatus.DOWNLOADING -> {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedButton(
                            onClick = onCancel,
                            modifier = Modifier.weight(1f).height(48.dp).testTag("cancel_download_button"),
                            shape = RoundedCornerShape(24.dp)
                        ) {
                            Icon(Icons.Rounded.Cancel, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Cancel", fontWeight = FontWeight.SemiBold)
                        }
                        FilledTonalButton(
                            onClick = onPause,
                            modifier = Modifier.weight(1f).height(48.dp).testTag("pause_download_button"),
                            shape = RoundedCornerShape(24.dp)
                        ) {
                            Icon(Icons.Rounded.Pause, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Pause", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }

                DownloadStatus.PAUSED -> {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedButton(
                            onClick = onCancel,
                            modifier = Modifier.weight(1f).height(48.dp).testTag("cancel_download_button"),
                            shape = RoundedCornerShape(24.dp)
                        ) {
                            Icon(Icons.Rounded.Cancel, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Cancel", fontWeight = FontWeight.SemiBold)
                        }
                        Button(
                            onClick = onStartOrResume,
                            modifier = Modifier.weight(1f).height(48.dp).testTag("resume_download_button"),
                            shape = RoundedCornerShape(24.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = StoreSecondaryDark)
                        ) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Resume", fontWeight = FontWeight.Bold)
                        }
                    }
                }

                DownloadStatus.VERIFYING -> {
                    OutlinedButton(
                        onClick = {},
                        enabled = false,
                        modifier = Modifier.fillMaxWidth().height(48.dp),
                        shape = RoundedCornerShape(24.dp)
                    ) {
                        Text("Verifying APK…", fontWeight = FontWeight.SemiBold)
                    }
                }

                DownloadStatus.READY_TO_INSTALL -> {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Button(
                            onClick = onInstallNow,
                            modifier = Modifier.fillMaxWidth().height(50.dp).testTag("launch_installer_button"),
                            shape = RoundedCornerShape(25.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color(0xFF00C896),
                                contentColor = Color.White
                            )
                        ) {
                            Icon(Icons.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Open", fontWeight = FontWeight.ExtraBold)
                        }
                        Text(
                            text = "Confirm once in Android installer to open",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                else -> {
                    if (installedState.isInstalled) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                OutlinedButton(
                                    onClick = onOpenInstalled,
                                    modifier = Modifier.weight(1f).height(50.dp).testTag("open_app_button"),
                                    shape = RoundedCornerShape(25.dp)
                                ) {
                                    Icon(Icons.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Open", fontWeight = FontWeight.Bold)
                                }
                                Button(
                                    onClick = onStartOrResume,
                                    modifier = Modifier.weight(1.2f).height(50.dp).testTag("install_app_button"),
                                    shape = RoundedCornerShape(25.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = StoreSecondaryDark)
                                ) {
                                    Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Update (${StoreText.formatBytes(app.sizeBytes)})", fontWeight = FontWeight.Bold)
                                }
                            }
                            OutlinedButton(
                                onClick = onUninstall,
                                modifier = Modifier.fillMaxWidth().height(48.dp).testTag("uninstall_app_button"),
                                shape = RoundedCornerShape(24.dp),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = StatusError)
                            ) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Uninstall", fontWeight = FontWeight.Bold)
                            }
                        }
                    } else {
                        Button(
                            onClick = onStartOrResume,
                            modifier = Modifier.fillMaxWidth().height(50.dp).testTag("install_app_button"),
                            shape = RoundedCornerShape(25.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = StoreSecondaryDark)
                        ) {
                            Icon(Icons.Rounded.Download, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Install (${StoreText.formatBytes(app.sizeBytes)})", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        val err = installError ?: downloadState?.errorMessage
        if (err != null) {
            Text(text = err, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
    }
}
