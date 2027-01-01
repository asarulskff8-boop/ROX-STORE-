package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.CloudStorageConfig
import com.example.model.CloudStorageFileItem
import com.example.model.CloudStorageStats
import com.example.model.R2AssetCategory
import com.example.model.R2ConnectionStatus
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.GlassSurface
import com.example.ui.theme.StatusError
import com.example.ui.theme.StatusSuccess
import com.example.ui.theme.StatusWarning
import com.example.ui.theme.StoreAccent
import com.example.ui.theme.StorePrimary
import com.example.ui.theme.StoreSecondary
import com.example.util.StoreText
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AdminCloudStorageTab(
    workerBaseUrl: String,
    config: CloudStorageConfig,
    stats: CloudStorageStats,
    busy: Boolean,
    uploadProgress: Float?,
    statusMessage: Pair<Boolean, String>?,
    onRefresh: () -> Unit,
    onSaveConfig: (
        workerUrl: String,
        accountId: String,
        bucketName: String,
        accessKeyId: String,
        secretAccessKey: String,
        endpointUrl: String,
        publicDomain: String
    ) -> Unit,
    onTestConnection: (
        workerUrl: String,
        accountId: String,
        bucketName: String,
        accessKeyId: String,
        secretAccessKey: String,
        endpointUrl: String,
        publicDomain: String
    ) -> Unit,
    onRemoveCredentials: () -> Unit,
    onUploadFile: (Uri, R2AssetCategory) -> Unit,
    onDeleteFile: (String) -> Unit,
    onNotify: (String) -> Unit,
    onClearMessage: () -> Unit
) {
    val clipboard = LocalClipboardManager.current
    var workerUrlInput by remember(workerBaseUrl) { mutableStateOf(workerBaseUrl) }
    var accountIdInput by remember(config.accountId) { mutableStateOf(config.accountId) }
    var bucketNameInput by remember(config.bucketName) { mutableStateOf(config.bucketName) }
    var accessKeyInput by remember { mutableStateOf("") }
    var secretKeyInput by remember { mutableStateOf("") }
    var endpointInput by remember(config.endpointUrl) { mutableStateOf(config.endpointUrl) }
    var publicDomainInput by remember(config.publicDomain) { mutableStateOf(config.publicDomain) }
    var endpointEditedManually by remember(config.endpointUrl) { mutableStateOf(config.endpointUrl.isNotBlank()) }
    var showSecretKey by remember { mutableStateOf(false) }

    var confirmRemoveCreds by remember { mutableStateOf(false) }
    var pendingDeleteFile by remember { mutableStateOf<CloudStorageFileItem?>(null) }

    var selectedUploadCategory by remember { mutableStateOf(R2AssetCategory.APK) }
    var fileFilterCategory by remember { mutableStateOf<String>("ALL") }
    var fileSearchQuery by remember { mutableStateOf("") }

    // Clear in-memory plain secret inputs automatically once server acknowledges save
    LaunchedEffect(config.updatedAt) {
        if (config.configured) {
            accessKeyInput = ""
            secretKeyInput = ""
        }
    }

    LaunchedEffect(workerBaseUrl) {
        if (workerBaseUrl.startsWith("https://", ignoreCase = true) && !config.configured && !busy) {
            onRefresh()
        }
    }

    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            onUploadFile(uri, selectedUploadCategory)
        }
    }

    val filteredFiles = remember(stats.files, fileFilterCategory, fileSearchQuery) {
        stats.files.filter { item ->
            val matchesCat = when (fileFilterCategory) {
                "ALL" -> true
                "APK" -> item.category == R2AssetCategory.APK
                "ZIP" -> item.category == R2AssetCategory.ZIP
                "IMAGES" -> item.category == R2AssetCategory.ICON ||
                    item.category == R2AssetCategory.SCREENSHOT ||
                    item.category == R2AssetCategory.IMAGE
                else -> item.category == R2AssetCategory.OTHER
            }
            val matchesQuery = fileSearchQuery.isBlank() ||
                item.fileName.contains(fileSearchQuery, ignoreCase = true) ||
                item.r2Key.contains(fileSearchQuery, ignoreCase = true)
            matchesCat && matchesQuery
        }
    }

    val statusColor = when (config.status) {
        R2ConnectionStatus.CONNECTED -> StatusSuccess
        R2ConnectionStatus.CONFIGURATION_ERROR -> StatusError
        R2ConnectionStatus.DISCONNECTED -> Color(0xFF94A3B8)
    }

    val dateFormatter = remember { SimpleDateFormat("MMM dd, HH:mm", Locale.US) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("admin_cloud_storage_list"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Connection Status Hero Card
        item {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = Color.Transparent,
                border = BorderStroke(
                    1.dp,
                    Brush.linearGradient(listOf(statusColor.copy(alpha = 0.7f), StorePrimary.copy(alpha = 0.55f)))
                )
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.linearGradient(
                                listOf(
                                    Color(0xFF101734),
                                    Color(0xFF191B49),
                                    Color(0xFF0D2B3E)
                                )
                            )
                        )
                        .padding(18.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(CircleShape)
                                    .background(statusColor.copy(alpha = 0.2f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = when (config.status) {
                                        R2ConnectionStatus.CONNECTED -> Icons.Rounded.CloudDone
                                        R2ConnectionStatus.CONFIGURATION_ERROR -> Icons.Rounded.ErrorOutline
                                        R2ConnectionStatus.DISCONNECTED -> Icons.Rounded.CloudOff
                                    },
                                    contentDescription = config.status.label,
                                    tint = statusColor
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "CLOUDFLARE R2 STORAGE",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = StoreSecondary
                                )
                                Text(
                                    text = if (config.bucketName.isNotBlank()) "Bucket: ${config.bucketName}" else "Not Configured",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Surface(
                                shape = CircleShape,
                                color = statusColor.copy(alpha = 0.2f),
                                border = BorderStroke(1.dp, statusColor.copy(alpha = 0.55f)),
                                modifier = Modifier.testTag("r2_status_badge")
                            ) {
                                Text(
                                    text = config.status.label.uppercase(),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = statusColor,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                )
                            }
                        }

                        Text(
                            text = "Permanent R2 + Cloud backup • Auto-scaling up to 25 GB per archive • Safe even if ROX STORE is uninstalled",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFFB3F6FF)
                        )

                        if (config.configured) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = Color.White.copy(alpha = 0.08f)
                            ) {
                                Column(
                                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = "Access Key: ${config.accessKeyIdMasked.ifBlank { "••••••••" }}  •  Secret: Encrypted on Server",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color(0xFFDCE2FF),
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    if (config.endpointUrl.isNotBlank()) {
                                        Text(
                                            text = "S3 Endpoint: ${config.endpointUrl}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color(0xFFB4C0EB),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    if (config.publicDomain.isNotBlank()) {
                                        Text(
                                            text = "Public Domain: ${config.publicDomain}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = StoreSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    config.lastTestedAt?.let { ts ->
                                        Text(
                                            text = "Last verified: ${dateFormatter.format(Date(ts))}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color(0xFF9AA7D8)
                                        )
                                    }
                                }
                            }
                        }

                        config.lastError?.takeIf { it.isNotBlank() }?.let { err ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = StatusError.copy(alpha = 0.18f),
                                border = BorderStroke(1.dp, StatusError.copy(alpha = 0.5f))
                            ) {
                                Text(
                                    text = err,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color(0xFFFFD5D5),
                                    modifier = Modifier.padding(10.dp)
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = onRefresh,
                                enabled = !busy,
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.35f)),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                                modifier = Modifier.weight(1f).height(48.dp).testTag("r2_refresh_button")
                            ) {
                                Icon(Icons.Rounded.Refresh, contentDescription = "Refresh", modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Refresh")
                            }
                            Button(
                                onClick = {
                                    onTestConnection(
                                        workerUrlInput,
                                        accountIdInput,
                                        bucketNameInput,
                                        accessKeyInput,
                                        secretKeyInput,
                                        endpointInput,
                                        publicDomainInput
                                    )
                                },
                                enabled = !busy,
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = StorePrimary),
                                modifier = Modifier.weight(1.2f).height(48.dp).testTag("r2_test_connection_top")
                            ) {
                                if (busy) {
                                    CircularProgressIndicator(modifier = Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp)
                                } else {
                                    Icon(Icons.Rounded.Bolt, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Test Connection", fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }
        }

        // Feedback Banner
        statusMessage?.let { (isOk, msg) ->
            item {
                val accent = if (isOk) StatusSuccess else StatusError
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = accent.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, accent.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth().testTag("r2_feedback_banner")
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = if (isOk) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
                            contentDescription = null,
                            tint = accent
                        )
                        Text(
                            text = msg,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            color = accent,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = onClearMessage) {
                            Text("OK")
                        }
                    }
                }
            }
        }

        // 2. Real Storage Usage & Telemetry Grid
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Storage Usage & Capacity",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.ExtraBold
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    R2StatCard(
                        title = "Total Storage Used",
                        value = StoreText.formatBytes(stats.totalBytesUsed),
                        subtitle = stats.status.label,
                        icon = Icons.Rounded.Storage,
                        accent = StoreSecondary,
                        modifier = Modifier.weight(1f).testTag("r2_stat_used")
                    )
                    R2StatCard(
                        title = "Total Files Uploaded",
                        value = "${stats.totalFiles}",
                        subtitle = "${stats.otherFiles} media/other",
                        icon = Icons.Rounded.FolderOpen,
                        accent = StorePrimary,
                        modifier = Modifier.weight(1f).testTag("r2_stat_files")
                    )
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    R2StatCard(
                        title = "Total APK Files",
                        value = "${stats.totalApkFiles}",
                        subtitle = "Android packages",
                        icon = Icons.Rounded.Android,
                        accent = StatusSuccess,
                        modifier = Modifier.weight(1f).testTag("r2_stat_apks")
                    )
                    R2StatCard(
                        title = "Total ZIP Files",
                        value = "${stats.totalZipFiles}",
                        subtitle = "Archives & bundles",
                        icon = Icons.Rounded.Archive,
                        accent = StoreAccent,
                        modifier = Modifier.weight(1f).testTag("r2_stat_zips")
                    )
                }
                GlassSurface(shape = RoundedCornerShape(18.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(StorePrimary.copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Rounded.Dns, contentDescription = null, tint = StorePrimary)
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Available Storage Quota",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = stats.quotaBytes?.let {
                                    "${StoreText.formatBytes((it - stats.totalBytesUsed).coerceAtLeast(0L))} remaining of ${StoreText.formatBytes(it)}"
                                } ?: stats.quotaNote,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        // 3. Direct File Upload to R2
        item {
            GlassSurface(shape = RoundedCornerShape(22.dp)) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Rounded.CloudUpload, contentDescription = null, tint = StoreSecondary)
                        Text(
                            text = "Direct Upload to R2 Bucket",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Text(
                        text = "Upload APKs, ZIP archives, app icons, screenshots, or general files straight to your connected Cloudflare R2 bucket.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(R2AssetCategory.entries) { cat ->
                            FilterChip(
                                selected = selectedUploadCategory == cat,
                                onClick = { selectedUploadCategory = cat },
                                label = { Text(cat.label) }
                            )
                        }
                    }
                    if (uploadProgress != null) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "Uploading to R2… ${(uploadProgress * 100).toInt()}%",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = StoreSecondary
                            )
                            LinearProgressIndicator(
                                progress = { uploadProgress },
                                modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp))
                            )
                        }
                    }
                    Button(
                        onClick = { filePicker.launch(arrayOf("*/*")) },
                        enabled = !busy && uploadProgress == null && config.status == R2ConnectionStatus.CONNECTED,
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = StoreSecondary),
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("r2_direct_upload_button")
                    ) {
                        Icon(Icons.Rounded.CloudUpload, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = if (config.status == R2ConnectionStatus.CONNECTED) {
                                "Select & Upload ${selectedUploadCategory.label} to R2"
                            } else {
                                "Connect R2 Configuration First"
                            },
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        // 4. R2 Credentials & Endpoint Configuration Form
        item {
            GlassSurface(shape = RoundedCornerShape(22.dp)) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Rounded.Security, contentDescription = null, tint = StorePrimary)
                        Text(
                            text = "Cloudflare R2 Configuration",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = StorePrimary.copy(alpha = 0.1f),
                        border = BorderStroke(1.dp, StorePrimary.copy(alpha = 0.25f))
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Rounded.Lock, contentDescription = null, tint = StorePrimary, modifier = Modifier.size(18.dp))
                            Text(
                                text = "Credentials are encrypted server-side (AES-256-GCM) on your Cloudflare Worker and never saved on this device or exposed to users.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    OutlinedTextField(
                        value = workerUrlInput,
                        onValueChange = { workerUrlInput = it },
                        label = { Text("Cloudflare Worker Backend URL (HTTPS)") },
                        placeholder = { Text("https://store3d-api.your-subdomain.workers.dev") },
                        leadingIcon = { Icon(Icons.Rounded.Link, contentDescription = null) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("r2_worker_url_input")
                    )

                    OutlinedTextField(
                        value = accountIdInput,
                        onValueChange = { raw ->
                            accountIdInput = raw
                            if (!endpointEditedManually) {
                                val clean = raw.trim()
                                endpointInput = if (clean.isNotBlank()) "https://$clean.r2.cloudflarestorage.com" else ""
                            }
                        },
                        label = { Text("Cloudflare Account ID") },
                        placeholder = { Text("32-character Cloudflare Account ID") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("r2_account_id_input")
                    )

                    OutlinedTextField(
                        value = bucketNameInput,
                        onValueChange = { bucketNameInput = it },
                        label = { Text("R2 Bucket Name") },
                        placeholder = { Text("store3d-apks") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("r2_bucket_name_input")
                    )

                    OutlinedTextField(
                        value = accessKeyInput,
                        onValueChange = { accessKeyInput = it },
                        label = { Text("Access Key ID") },
                        placeholder = {
                            Text(
                                if (config.configured && config.accessKeyIdMasked.isNotBlank()) {
                                    "Saved (${config.accessKeyIdMasked}) — leave blank to keep"
                                } else {
                                    "Paste R2 Access Key ID"
                                }
                            )
                        },
                        leadingIcon = { Icon(Icons.Rounded.Key, contentDescription = null) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("r2_access_key_input")
                    )

                    OutlinedTextField(
                        value = secretKeyInput,
                        onValueChange = { secretKeyInput = it },
                        label = { Text("Secret Access Key") },
                        placeholder = {
                            Text(
                                if (config.hasSecretKey) {
                                    "Encrypted on server — leave blank to keep"
                                } else {
                                    "Paste R2 Secret Access Key"
                                }
                            )
                        },
                        leadingIcon = { Icon(Icons.Rounded.Lock, contentDescription = null) },
                        trailingIcon = {
                            IconButton(onClick = { showSecretKey = !showSecretKey }) {
                                Icon(
                                    imageVector = if (showSecretKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                    contentDescription = "Toggle Secret Key visibility"
                                )
                            }
                        },
                        visualTransformation = if (showSecretKey) VisualTransformation.None else PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("r2_secret_key_input")
                    )

                    OutlinedTextField(
                        value = endpointInput,
                        onValueChange = {
                            endpointInput = it
                            endpointEditedManually = true
                        },
                        label = { Text("S3 API Endpoint") },
                        placeholder = { Text("https://<account-id>.r2.cloudflarestorage.com") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("r2_endpoint_input")
                    )

                    OutlinedTextField(
                        value = publicDomainInput,
                        onValueChange = { publicDomainInput = it },
                        label = { Text("Optional Public Download Domain (HTTPS)") },
                        placeholder = { Text("https://downloads.yourdomain.com") },
                        supportingText = {
                            Text("Optional custom domain / r2.dev URL. Leave blank to stream securely via your Worker.")
                        },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("r2_public_domain_input")
                    )

                    Button(
                        onClick = {
                            onSaveConfig(
                                workerUrlInput,
                                accountIdInput,
                                bucketNameInput,
                                accessKeyInput,
                                secretKeyInput,
                                endpointInput,
                                publicDomainInput
                            )
                        },
                        enabled = !busy,
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = StorePrimary),
                        modifier = Modifier.fillMaxWidth().height(50.dp).testTag("r2_save_config_button")
                    ) {
                        if (busy) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp))
                            Text("Encrypting & Connecting…")
                        } else {
                            Icon(Icons.Rounded.CheckCircle, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = if (config.configured) "Update & Reconnect Configuration" else "Save Configuration",
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                onTestConnection(
                                    workerUrlInput,
                                    accountIdInput,
                                    bucketNameInput,
                                    accessKeyInput,
                                    secretKeyInput,
                                    endpointInput,
                                    publicDomainInput
                                )
                            },
                            enabled = !busy,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1f).height(48.dp).testTag("r2_test_connection_form")
                        ) {
                            Icon(Icons.Rounded.Bolt, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Test")
                        }

                        if (config.configured) {
                            OutlinedButton(
                                onClick = { confirmRemoveCreds = true },
                                enabled = !busy,
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = StatusError),
                                modifier = Modifier.weight(1f).height(48.dp).testTag("r2_remove_credentials_button")
                            ) {
                                Icon(Icons.Rounded.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Remove Keys")
                            }
                        }
                    }
                }
            }
        }

        // 5. Recent Uploads & File Manager Header
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Recent Uploads & File Manager (${filteredFiles.size})",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.ExtraBold
                )
                OutlinedTextField(
                    value = fileSearchQuery,
                    onValueChange = { fileSearchQuery = it },
                    label = { Text("Search files by name or R2 key") },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("r2_file_search_input")
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        "ALL" to "All (${stats.totalFiles})",
                        "APK" to "APKs (${stats.totalApkFiles})",
                        "ZIP" to "ZIPs (${stats.totalZipFiles})",
                        "IMAGES" to "Images",
                        "OTHER" to "Other"
                    ).forEach { (key, label) ->
                        FilterChip(
                            selected = fileFilterCategory == key,
                            onClick = { fileFilterCategory = key },
                            label = { Text(label) }
                        )
                    }
                }
            }
        }

        if (filteredFiles.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.Rounded.FolderOpen,
                    title = if (config.status == R2ConnectionStatus.CONNECTED) "No Matching R2 Files" else "No Connected Bucket Files",
                    subtitle = if (config.status == R2ConnectionStatus.CONNECTED) {
                        "Upload an APK, ZIP, or image above to store it directly in Cloudflare R2."
                    } else {
                        "Save and connect your Cloudflare R2 credentials above to inspect and manage bucket files."
                    }
                )
            }
        } else {
            items(filteredFiles, key = { it.r2Key }) { file ->
                GlassSurface(shape = RoundedCornerShape(18.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        val catAccent = when (file.category) {
                            R2AssetCategory.APK -> StatusSuccess
                            R2AssetCategory.ZIP -> StoreAccent
                            R2AssetCategory.ICON, R2AssetCategory.SCREENSHOT, R2AssetCategory.IMAGE -> StoreSecondary
                            R2AssetCategory.OTHER -> StorePrimary
                        }
                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(catAccent.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = when (file.category) {
                                    R2AssetCategory.APK -> Icons.Rounded.Android
                                    R2AssetCategory.ZIP -> Icons.Rounded.Archive
                                    R2AssetCategory.ICON, R2AssetCategory.SCREENSHOT, R2AssetCategory.IMAGE -> Icons.Rounded.Image
                                    R2AssetCategory.OTHER -> Icons.Rounded.FolderOpen
                                },
                                contentDescription = file.category.label,
                                tint = catAccent
                            )
                        }
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = catAccent.copy(alpha = 0.16f)
                                ) {
                                    Text(
                                        text = file.category.wireName,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = catAccent,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                                Text(
                                    text = file.fileName,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Text(
                                text = "${StoreText.formatBytes(file.sizeBytes)} • ${
                                    if (file.uploadedAt > 0L) dateFormatter.format(Date(file.uploadedAt)) else "Synced"
                                }",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = file.r2Key,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(
                            onClick = {
                                if (file.downloadUrl.isNotBlank()) {
                                    clipboard.setText(AnnotatedString(file.downloadUrl))
                                    onNotify("Copied download URL for ${file.fileName}")
                                }
                            },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy file URL", tint = StorePrimary)
                        }
                        IconButton(
                            onClick = { pendingDeleteFile = file },
                            modifier = Modifier.size(48.dp).testTag("r2_delete_file_${file.r2Key}")
                        ) {
                            Icon(Icons.Rounded.Delete, contentDescription = "Delete file", tint = StatusError)
                        }
                    }
                }
            }
        }
    }

    if (confirmRemoveCreds) {
        AlertDialog(
            onDismissRequest = { confirmRemoveCreds = false },
            title = { Text("Remove R2 Credentials?") },
            text = {
                Text("This deletes your encrypted Cloudflare R2 keys from the backend database. Existing files remain safely in your R2 bucket until you reconnect.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        confirmRemoveCreds = false
                        onRemoveCredentials()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = StatusError)
                ) { Text("Remove") }
            },
            dismissButton = {
                TextButton(onClick = { confirmRemoveCreds = false }) { Text("Cancel") }
            }
        )
    }

    pendingDeleteFile?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingDeleteFile = null },
            title = { Text("Delete ${target.fileName}?") },
            text = {
                Text("Permanently delete \"${target.r2Key}\" (${StoreText.formatBytes(target.sizeBytes)}) from your Cloudflare R2 bucket?")
            },
            confirmButton = {
                Button(
                    onClick = {
                        pendingDeleteFile = null
                        onDeleteFile(target.r2Key)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = StatusError)
                ) { Text("Delete File") }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteFile = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun R2StatCard(
    title: String,
    value: String,
    subtitle: String,
    icon: ImageVector,
    accent: Color,
    modifier: Modifier = Modifier
) {
    GlassSurface(modifier = modifier, shape = RoundedCornerShape(18.dp)) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(accent.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
                }
                Text(
                    text = value,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.ExtraBold,
                    color = accent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
