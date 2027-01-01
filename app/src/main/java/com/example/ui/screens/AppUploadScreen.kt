package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.model.ApkMetadata
import com.example.model.AppCategory
import com.example.model.AppStatus
import com.example.model.StoreApp
import com.example.model.UploadStatus
import com.example.model.UploadTaskState
import com.example.notifications.NotificationHelper
import com.example.ui.components.AppIconThumb
import com.example.ui.components.GlassSurface
import com.example.ui.components.LocalSweetClickLoader
import com.example.ui.theme.StatusError
import com.example.ui.theme.StatusSuccess
import com.example.ui.theme.StorePrimary
import com.example.ui.theme.StoreSecondary
import com.example.util.MediaImageHelper
import com.example.util.StoreText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun AppUploadScreen(
    isAdmin: Boolean,
    defaultDeveloperName: String,
    categories: List<AppCategory>,
    uploadState: UploadTaskState,
    stagedUploadApk: Pair<File, ApkMetadata>? = null,
    updatingApp: StoreApp?,
    workerBaseUrl: String = "",
    onBack: () -> Unit,
    onInspectApk: (Uri, (Result<Pair<File, ApkMetadata>>) -> Unit) -> Unit,
    onClearStagedApk: () -> Unit = {},
    onPersistMedia: (Uri, String) -> String?,
    onStartUpload: (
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
        existingAppId: String?,
        externalApkUrl: String?,
        onComplete: (Result<StoreApp>) -> Unit
    ) -> Unit,
    onPauseUpload: () -> Unit,
    onResumeUpload: () -> Unit,
    onResetUpload: () -> Unit,
    onPublishCompleted: (StoreApp?) -> Unit = {},
    onShowMessage: (String) -> Unit = {},
    onFinishedNavigateBack: () -> Unit
) {
    val stagedApkFile = stagedUploadApk?.first
    val apkMetadata = stagedUploadApk?.second
    var appName by rememberSaveable(updatingApp?.id) { mutableStateOf(updatingApp?.name ?: "") }
    var developerName by remember(updatingApp, defaultDeveloperName) {
        mutableStateOf(updatingApp?.developerName ?: defaultDeveloperName)
    }
    var versionNameInput by rememberSaveable(updatingApp?.id) { mutableStateOf(updatingApp?.versionName ?: "") }
    var versionCodeInput by rememberSaveable(updatingApp?.id) { mutableStateOf(updatingApp?.versionCode?.toString() ?: "") }
    var shortDesc by rememberSaveable(updatingApp?.id) { mutableStateOf(updatingApp?.shortDesc ?: "") }
    var fullDesc by rememberSaveable(updatingApp?.id) { mutableStateOf(updatingApp?.fullDesc ?: "") }
    var whatsNew by rememberSaveable(updatingApp?.id) { mutableStateOf(updatingApp?.whatsNew ?: "") }
    var isGame by rememberSaveable(updatingApp?.id) { mutableStateOf(updatingApp?.isGame ?: false) }

    val matchingCategories = remember(categories, isGame) {
        categories.filter { it.isGame == isGame }
    }
    var selectedCategoryId by rememberSaveable(updatingApp?.id) {
        mutableStateOf(
            updatingApp?.categoryId ?: matchingCategories.firstOrNull()?.id ?: ""
        )
    }
    LaunchedEffect(matchingCategories) {
        if (matchingCategories.isNotEmpty() && matchingCategories.none { it.id == selectedCategoryId }) {
            selectedCategoryId = matchingCategories.first().id
        }
    }

    var iconPath by rememberSaveable(updatingApp?.id) { mutableStateOf(updatingApp?.iconPath ?: "") }
    var screenshotPaths by rememberSaveable(updatingApp?.id) { mutableStateOf(updatingApp?.screenshotPaths ?: emptyList()) }
    var videoPath by rememberSaveable(updatingApp?.id) { mutableStateOf(updatingApp?.videoPath) }
    var youtubeUrlInput by rememberSaveable(updatingApp?.id) {
        mutableStateOf(
            updatingApp?.videoPath?.takeIf { MediaImageHelper.isYouTubeUrl(it) }.orEmpty()
        )
    }
    var externalApkUrlInput by rememberSaveable(updatingApp?.id) {
        mutableStateOf(
            updatingApp?.apkPath?.takeIf {
                it.startsWith("https://", ignoreCase = true) || it.startsWith("http://", ignoreCase = true)
            }.orEmpty()
        )
    }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var completedApp by remember { mutableStateOf<StoreApp?>(null) }
    var handledCompletion by remember { mutableStateOf(false) }
    val uploadContext = LocalContext.current
    val scrollState = rememberScrollState()
    val uiScope = rememberCoroutineScope()

    LaunchedEffect(uploadState.status) {
        if (uploadState.status == UploadStatus.COMPLETED && !handledCompletion) {
            handledCompletion = true
            NotificationHelper.playSuccessChime(uploadContext)
            runCatching { scrollState.animateScrollTo(scrollState.maxValue) }
            if (isAdmin) {
                delay(1150L)
                val published = uploadState.completedApp ?: completedApp
                completedApp = null
                onPublishCompleted(published)
                onResetUpload()
                onFinishedNavigateBack()
            }
        } else if (uploadState.status == UploadStatus.IDLE || uploadState.status == UploadStatus.UPLOADING) {
            handledCompletion = false
        }
    }

    val apkPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            errorMessage = null
            onInspectApk(uri) { result ->
                result.onSuccess { (_, meta) ->
                    if (updatingApp != null) {
                        if (meta.packageName != updatingApp.packageName) {
                            onClearStagedApk()
                            val msg = "Update APK must keep package name ${updatingApp.packageName} (got ${meta.packageName})."
                            errorMessage = msg
                            onShowMessage(msg)
                            return@onSuccess
                        }
                        if (!meta.signatureHash.equals(updatingApp.signatureHash, ignoreCase = true)) {
                            onClearStagedApk()
                            val msg = "Update APK signing certificate does not match existing app signature!"
                            errorMessage = msg
                            onShowMessage(msg)
                            return@onSuccess
                        }
                    }
                    versionNameInput = meta.versionName
                    versionCodeInput = meta.versionCode.toString()
                    if (appName.isBlank()) appName = meta.appLabel
                    if (iconPath.isBlank() && !meta.extractedIconPath.isNullOrBlank()) {
                        iconPath = meta.extractedIconPath
                    }
                }.onFailure { err ->
                    val msg = err.localizedMessage ?: "Invalid APK file"
                    errorMessage = msg
                    onShowMessage(msg)
                }
            }
        }
    }

    val iconPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            onPersistMedia(uri, "icon")?.let { iconPath = it }
        }
    }

    val screenshotsPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(10)) { uris ->
        if (uris.isNotEmpty()) {
            val saved = uris.mapNotNull { onPersistMedia(it, "shot") }
            if (saved.isNotEmpty()) screenshotPaths = (screenshotPaths + saved).take(10)
        }
    }

    val videoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            youtubeUrlInput = ""
            videoPath = onPersistMedia(uri, "video") ?: uri.toString()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(scrollState)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(
                onClick = {
                    onResetUpload()
                    onBack()
                },
                modifier = Modifier.size(48.dp)
            ) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
            }
            Spacer(Modifier.width(6.dp))
            Column {
                Text(
                    text = if (updatingApp != null) "Update ${updatingApp.name}" else if (isAdmin) "Publish App" else "Upload App",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                val usesR2Backend = workerBaseUrl.trim().startsWith("https://", ignoreCase = true)
                Text(
                    text = when {
                        isAdmin && usesR2Backend -> "Admin Direct Publish • Cloudflare R2 Storage"
                        isAdmin -> "Admin Direct Publish • Permanent Cloud Storage"
                        usesR2Backend -> "Submit App • Cloudflare R2 Storage (Admin Approval)"
                        else -> "Submit App • Goes live after Admin approval"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = StorePrimary
                )
            }
        }

        // 1. APK File Picker & Parsed Manifest Info
        GlassSurface(shape = RoundedCornerShape(20.dp)) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "1. APK Package (Permanent Cloud Storage)",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                Button(
                    onClick = {
                        apkPicker.launch(arrayOf("application/vnd.android.package-archive", "application/octet-stream", "*/*"))
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("pick_apk_button")
                ) {
                    Icon(Icons.Rounded.Android, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(if (apkMetadata == null) "Select APK File (.apk)" else "Change APK File")
                }
                apkMetadata?.let { meta ->
                    Surface(shape = RoundedCornerShape(12.dp), color = StatusSuccess.copy(alpha = 0.12f)) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("Package: ${meta.packageName}", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                            Text("Version: ${meta.versionName} (code ${meta.versionCode}) • ${StoreText.formatBytes(meta.sizeBytes)}", style = MaterialTheme.typography.bodySmall)
                            Text("Permissions: ${meta.permissions.size} • Signature: ${meta.signatureHash.take(18)}…", style = MaterialTheme.typography.bodySmall)
                            Text("Package verified: ${meta.scanDetails}", style = MaterialTheme.typography.labelSmall, color = StatusSuccess)
                        }
                    }
                }
                val trimmedExternalUrl = externalApkUrlInput.trim()
                val isValidExternalUrl = trimmedExternalUrl.isEmpty() ||
                    trimmedExternalUrl.startsWith("https://", ignoreCase = true) ||
                    trimmedExternalUrl.startsWith("http://", ignoreCase = true)
                OutlinedTextField(
                    value = externalApkUrlInput,
                    onValueChange = { externalApkUrlInput = it },
                    label = { Text("Optional: Direct APK Cloud Link (HTTPS)") },
                    placeholder = { Text("https://.../app-release.apk") },
                    leadingIcon = { Icon(Icons.Rounded.Link, contentDescription = null) },
                    trailingIcon = {
                        if (externalApkUrlInput.isNotEmpty()) {
                            IconButton(onClick = { externalApkUrlInput = "" }) {
                                Icon(Icons.Rounded.Close, contentDescription = "Clear direct APK link")
                            }
                        }
                    },
                    supportingText = {
                        when {
                            trimmedExternalUrl.isEmpty() -> Text("Leave blank for auto cloud upload, or paste a direct .apk HTTPS link for instant 0-quota publish.")
                            isValidExternalUrl -> Text("Direct HTTPS APK link ready — publishes instantly with zero database quota!", color = StatusSuccess)
                            else -> Text("Enter a valid https:// direct APK link.", color = StatusError)
                        }
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("external_apk_url_input")
                )
            }
        }

        // 2. App Icon (512x512) & Screenshots (min 2) & Optional Video
        GlassSurface(shape = RoundedCornerShape(20.dp)) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("2. Media Assets", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    AppIconThumb(iconPath = iconPath, appName = appName.ifBlank { "App" }, size = 64.dp)
                    OutlinedButton(
                        onClick = {
                            iconPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        },
                        modifier = Modifier.weight(1f).height(48.dp).testTag("pick_icon_button"),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(Icons.Rounded.Image, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Pick App Icon (512×512)")
                    }
                }

                OutlinedButton(
                    onClick = {
                        screenshotsPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("pick_screenshots_button"),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Rounded.Image, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Pick Screenshots (${screenshotPaths.size}/10 • min 2 required)")
                }

                if (screenshotPaths.isNotEmpty()) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        itemsIndexed(screenshotPaths) { idx, path ->
                            val shotModel = remember(path) {
                                MediaImageHelper.resolveCoilModel(path) ?: File(path)
                            }
                            Box(
                                modifier = Modifier
                                    .width(98.dp)
                                    .height(160.dp)
                            ) {
                                AsyncImage(
                                    model = shotModel,
                                    contentDescription = "Screenshot ${idx + 1}",
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(MaterialTheme.colorScheme.surfaceVariant),
                                    contentScale = ContentScale.Crop
                                )
                                IconButton(
                                    onClick = {
                                        screenshotPaths = screenshotPaths.filterIndexed { i, _ -> i != idx }
                                    },
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .size(48.dp)
                                        .testTag("remove_screenshot_$idx")
                                ) {
                                    Surface(
                                        shape = CircleShape,
                                        color = Color.Black.copy(alpha = 0.72f),
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = Icons.Rounded.Close,
                                                contentDescription = "Delete screenshot ${idx + 1}",
                                                tint = Color.White,
                                                modifier = Modifier.size(17.dp)
                                            )
                                        }
                                    }
                                }
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = Color.Black.copy(alpha = 0.65f),
                                    modifier = Modifier
                                        .align(Alignment.BottomStart)
                                        .padding(6.dp)
                                ) {
                                    Text(
                                        text = "#${idx + 1}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color.White,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                OutlinedButton(
                    onClick = { videoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)) },
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("pick_video_button"),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Rounded.VideoLibrary, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text(if (videoPath == null) "Optional Promo Video File (Plays 1st)" else "Replace Promo Video File")
                }

                val typedYtId = remember(youtubeUrlInput) {
                    MediaImageHelper.extractYouTubeVideoId(youtubeUrlInput)
                }
                OutlinedTextField(
                    value = youtubeUrlInput,
                    onValueChange = { raw ->
                        youtubeUrlInput = raw
                        val id = MediaImageHelper.extractYouTubeVideoId(raw)
                        if (id != null) {
                            videoPath = MediaImageHelper.normalizeVideoUrlOrPath(raw)
                        } else if (raw.isBlank() && MediaImageHelper.isYouTubeUrl(videoPath)) {
                            videoPath = null
                        }
                    },
                    label = { Text("Or Paste YouTube Promo URL (Optional)") },
                    placeholder = { Text("https://youtu.be/... or youtube.com/watch?v=...") },
                    leadingIcon = { Icon(Icons.Rounded.Link, contentDescription = null) },
                    trailingIcon = {
                        if (youtubeUrlInput.isNotEmpty()) {
                            IconButton(
                                onClick = {
                                    youtubeUrlInput = ""
                                    if (MediaImageHelper.isYouTubeUrl(videoPath)) {
                                        videoPath = null
                                    }
                                }
                            ) {
                                Icon(Icons.Rounded.Close, contentDescription = "Clear YouTube URL")
                            }
                        }
                    },
                    supportingText = {
                        when {
                            youtubeUrlInput.isBlank() -> Text("Supports YouTube watch, Shorts, live & youtu.be links — plays inside ROX STORE")
                            typedYtId != null -> Text("Valid YouTube video detected ($typedYtId)", color = StatusSuccess)
                            else -> Text("Paste a complete youtube.com or youtu.be link", color = StatusError)
                        }
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("promo_video_url_input")
                )

                if (!videoPath.isNullOrBlank()) {
                    val activeYtId = remember(videoPath) { MediaImageHelper.extractYouTubeVideoId(videoPath) }
                    var videoPreview by remember(videoPath) { mutableStateOf<MediaImageHelper.VideoPreviewInfo?>(null) }
                    LaunchedEffect(videoPath, activeYtId) {
                        val src = videoPath.orEmpty()
                        videoPreview = if (activeYtId == null) {
                            withContext(Dispatchers.IO) {
                                MediaImageHelper.extractVideoPreview(src)
                            }
                        } else {
                            null
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(88.dp)
                                    .height(54.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color.Black),
                                contentAlignment = Alignment.Center
                            ) {
                                if (activeYtId != null) {
                                    AsyncImage(
                                        model = MediaImageHelper.youTubeThumbnailUrl(activeYtId),
                                        contentDescription = "YouTube promo thumbnail",
                                        modifier = Modifier.fillMaxSize(),
                                        contentScale = ContentScale.Crop
                                    )
                                } else {
                                    val thumb = videoPreview?.thumbnail
                                    if (thumb != null) {
                                        Image(
                                            bitmap = thumb.asImageBitmap(),
                                            contentDescription = "Promo video thumbnail",
                                            modifier = Modifier.fillMaxSize(),
                                            contentScale = ContentScale.Crop
                                        )
                                    }
                                }
                                Surface(
                                    shape = CircleShape,
                                    color = Color.Black.copy(alpha = 0.65f),
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (activeYtId != null) "YouTube Promo Attached" else "Promo Video Attached",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold
                                )
                                val durMs = videoPreview?.durationMs ?: 0L
                                val durLabel = if (durMs > 0L) "${durMs / 1000}s • " else ""
                                Text(
                                    text = if (activeYtId != null) "Plays inside Store • 1st in gallery" else "${durLabel}Appears 1st before screenshots",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = StoreSecondary
                                )
                            }
                            TextButton(
                                onClick = {
                                    videoPath = null
                                    youtubeUrlInput = ""
                                },
                                modifier = Modifier.testTag("remove_video_button")
                            ) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Remove promo video", tint = StatusError, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Delete", color = StatusError)
                            }
                        }
                    }
                }
            }
        }

        // 3. Listing Metadata
        GlassSurface(shape = RoundedCornerShape(20.dp)) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("3. Store Listing Details", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    FilterChip(
                        selected = !isGame,
                        onClick = { isGame = false },
                        label = { Text("App") }
                    )
                    FilterChip(
                        selected = isGame,
                        onClick = { isGame = true },
                        label = { Text("Game") }
                    )
                }

                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(vertical = 2.dp)
                ) {
                    items(matchingCategories, key = { it.id }) { cat ->
                        FilterChip(
                            selected = selectedCategoryId == cat.id,
                            onClick = { selectedCategoryId = cat.id },
                            label = { Text(cat.nameEn) }
                        )
                    }
                }

                OutlinedTextField(
                    value = appName,
                    onValueChange = { appName = it },
                    label = { Text("App Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("upload_app_name")
                )
                OutlinedTextField(
                    value = developerName,
                    onValueChange = { developerName = it },
                    label = { Text("Developer / Studio Name") },
                    leadingIcon = { Icon(Icons.Rounded.VerifiedUser, contentDescription = null) },
                    supportingText = { Text("Displayed under your app listing so users trust who built it") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("upload_developer_name")
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = versionNameInput,
                        onValueChange = { versionNameInput = it },
                        label = { Text("Version Name") },
                        placeholder = { Text("1.0, 5.0, 10.0") },
                        singleLine = true,
                        modifier = Modifier.weight(1f).testTag("upload_version_name")
                    )
                    OutlinedTextField(
                        value = versionCodeInput,
                        onValueChange = { val filtered = it.filter { ch -> ch.isDigit() }; versionCodeInput = filtered },
                        label = { Text("Version Code") },
                        placeholder = { Text("1, 2, 5, 10, 15") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f).testTag("upload_version_code")
                    )
                }
                OutlinedTextField(
                    value = shortDesc,
                    onValueChange = { shortDesc = it },
                    label = { Text("Short Description") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("upload_short_desc")
                )
                OutlinedTextField(
                    value = fullDesc,
                    onValueChange = { fullDesc = it },
                    label = { Text("Full Description") },
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth().testTag("upload_full_desc")
                )
                OutlinedTextField(
                    value = whatsNew,
                    onValueChange = { whatsNew = it },
                    label = { Text("What's New in this version") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth().testTag("upload_whats_new")
                )
            }
        }

        // Upload Progress Panel
        if (uploadState.status != UploadStatus.IDLE) {
            GlassSurface(shape = RoundedCornerShape(20.dp)) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    val pct = (uploadState.progress * 100).toInt()
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = when (uploadState.status) {
                                UploadStatus.IDLE -> ""
                                UploadStatus.UPLOADING -> "Uploading $pct% • ${StoreText.formatSpeed(uploadState.speedBytesPerSec)}"
                                UploadStatus.PAUSED -> "Upload Paused ($pct%)"
                                UploadStatus.SCANNING -> "Saving to Cloud…"
                                UploadStatus.COMPLETED -> "Success!"
                                UploadStatus.FAILED -> "Upload Failed"
                            },
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        if (uploadState.status == UploadStatus.UPLOADING) {
                            Text(
                                text = "High-Speed Sync",
                                style = MaterialTheme.typography.labelSmall,
                                color = StoreSecondary,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                    LinearProgressIndicator(
                        progress = { uploadState.progress },
                        modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp))
                    )
                    Text(
                        text = "Part ${uploadState.currentPart}/${uploadState.totalParts} • ${StoreText.formatBytes(uploadState.uploadedBytes)} / ${StoreText.formatBytes(uploadState.totalBytes)}",
                        style = MaterialTheme.typography.labelSmall
                    )

                    if (uploadState.status == UploadStatus.UPLOADING || uploadState.status == UploadStatus.PAUSED) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (uploadState.status == UploadStatus.UPLOADING) {
                                OutlinedButton(
                                    onClick = onPauseUpload,
                                    modifier = Modifier.weight(1f).height(46.dp)
                                ) {
                                    Icon(Icons.Rounded.Pause, contentDescription = null)
                                    Spacer(Modifier.width(6.dp))
                                    Text("Pause")
                                }
                            } else {
                                Button(
                                    onClick = onResumeUpload,
                                    modifier = Modifier.weight(1f).height(46.dp)
                                ) {
                                    Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                                    Spacer(Modifier.width(6.dp))
                                    Text("Resume")
                                }
                            }
                        }
                    }

                    if (uploadState.status == UploadStatus.COMPLETED) {
                        val publishedApp = uploadState.completedApp ?: completedApp
                        val publishedLive = isAdmin || publishedApp?.status == AppStatus.PUBLISHED
                        var checkShown by remember { mutableStateOf(false) }
                        LaunchedEffect(Unit) { checkShown = true }
                        val checkScale by animateFloatAsState(
                            targetValue = if (checkShown) 1f else 0.35f,
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioMediumBouncy,
                                stiffness = Spring.StiffnessMediumLow
                            ),
                            label = "uploadSuccessCheckScale"
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(22.dp))
                                .background(
                                    Brush.verticalGradient(
                                        listOf(Color(0xFF00E676), Color(0xFF00B248))
                                    )
                                )
                                .padding(horizontal = 20.dp, vertical = 22.dp)
                                .testTag("upload_bright_green_card")
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = Color.White.copy(alpha = 0.22f)
                                ) {
                                    Text(
                                        text = "100% COMPLETE",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = Color.White,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                                    )
                                }
                                Surface(
                                    shape = CircleShape,
                                    color = Color.White,
                                    shadowElevation = 10.dp,
                                    modifier = Modifier
                                        .size(74.dp)
                                        .scale(checkScale)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Rounded.Check,
                                            contentDescription = "Success Checkmark",
                                            tint = Color(0xFF00B248),
                                            modifier = Modifier.size(44.dp)
                                        )
                                    }
                                }
                                Text(
                                    text = if (publishedLive) "Published Successfully!" else "Submitted Successfully!",
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = Color.White,
                                    textAlign = TextAlign.Center
                                )
                                Text(
                                    text = if (publishedLive) {
                                        "Saved permanently in Cloud and live on ROX STORE."
                                    } else {
                                        "Saved in Cloud as Pending. It will go live after Admin approval."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color.White.copy(alpha = 0.94f),
                                    textAlign = TextAlign.Center
                                )
                                Spacer(Modifier.height(4.dp))
                                Button(
                                    onClick = {
                                        val published = uploadState.completedApp ?: completedApp
                                        completedApp = null
                                        if (isAdmin) onPublishCompleted(published)
                                        onResetUpload()
                                        onFinishedNavigateBack()
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(50.dp)
                                        .testTag("upload_success_button"),
                                    shape = RoundedCornerShape(14.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = Color.White,
                                        contentColor = Color(0xFF00963D)
                                    )
                                ) {
                                    Icon(Icons.Rounded.CheckCircle, contentDescription = null)
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = if (publishedLive) "Success • Go to Home" else "Done",
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        val err = errorMessage ?: uploadState.errorMessage
        if (err != null) {
            val isQuotaErr = err.contains("429", ignoreCase = true) ||
                err.contains("quota", ignoreCase = true) ||
                err.contains("free daily write", ignoreCase = true)
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = StatusError.copy(alpha = 0.12f),
                modifier = Modifier.fillMaxWidth().testTag("upload_error_card")
            ) {
                if (isQuotaErr) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "Daily Cloud Database Write Quota Reached",
                            color = StatusError,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Your Firebase project used today's free database write limit for large APK files. Instant ways to publish right now:",
                            color = MaterialTheme.colorScheme.onSurface,
                            style = MaterialTheme.typography.bodySmall
                        )
                        Text(
                            text = "• Enable Storage (Build -> Storage -> Get Started) in your Firebase Console for 5 GB free permanent APK storage.\n• Or paste a Direct APK HTTPS link in Section 1 above for instant 0-quota publish.\n• Or configure a Cloudflare R2 Worker URL in Admin Dashboard, or retry after the daily quota resets.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                } else {
                    Text(
                        text = err,
                        color = StatusError,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }
        }

        if (uploadState.status == UploadStatus.IDLE || uploadState.status == UploadStatus.FAILED) {
            Button(
                onClick = {
                    val file = stagedApkFile
                    val meta = apkMetadata
                    val cleanExternalUrl = externalApkUrlInput.trim().ifBlank { null }
                    val validationErr = when {
                        file == null || meta == null -> "Please select a valid APK file first."
                        cleanExternalUrl != null &&
                            !cleanExternalUrl.startsWith("https://", ignoreCase = true) &&
                            !cleanExternalUrl.startsWith("http://", ignoreCase = true) ->
                            "Direct APK Cloud Link must start with https:// or http://"
                        iconPath.isBlank() -> "App icon is required."
                        screenshotPaths.size < 2 -> "Please attach at least 2 screenshots."
                        developerName.trim().length < 2 -> "Developer / Studio name is required so users know who built this app."
                        appName.isBlank() || shortDesc.isBlank() -> "App name and short description are required."
                        else -> null
                    }
                    if (validationErr != null) {
                        errorMessage = validationErr
                        onShowMessage(validationErr)
                        uiScope.launch { scrollState.animateScrollTo(scrollState.maxValue) }
                    } else if (file != null && meta != null) {
                        errorMessage = null
                        val resolvedVersionCode = versionCodeInput.trim().toLongOrNull()?.coerceAtLeast(1L) ?: meta.versionCode
                        val resolvedVersionName = versionNameInput.trim().ifBlank { meta.versionName }
                        val finalMeta = meta.copy(
                            versionName = resolvedVersionName,
                            versionCode = resolvedVersionCode
                        )
                        onStartUpload(
                            file,
                            finalMeta,
                            appName,
                            developerName,
                            shortDesc,
                            fullDesc.ifBlank { shortDesc },
                            whatsNew,
                            isGame,
                            selectedCategoryId,
                            iconPath,
                            screenshotPaths,
                            videoPath,
                            updatingApp?.id,
                            cleanExternalUrl
                        ) { res ->
                            res.onSuccess { saved ->
                                completedApp = saved
                            }.onFailure {
                                val msg = it.localizedMessage ?: "Upload failed"
                                errorMessage = msg
                                onShowMessage(msg)
                            }
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth().height(56.dp).testTag("submit_upload_button"),
                shape = RoundedCornerShape(18.dp),
                colors = ButtonDefaults.buttonColors(containerColor = StorePrimary)
            ) {
                Icon(Icons.Rounded.CloudUpload, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                val submitLabel = when {
                    isAdmin && updatingApp != null -> "Publish Update Now"
                    isAdmin -> "Publish App Now"
                    updatingApp != null -> "Upload Update"
                    else -> "Upload & Submit App"
                }
                Text(
                    text = submitLabel,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}
