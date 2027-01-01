package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.model.AppLanguage
import com.example.model.DownloadStatus
import com.example.model.StoreApp
import com.example.ui.theme.LocalStoreExtraColors
import com.example.ui.theme.StoreAccent
import com.example.ui.theme.StorePrimary
import com.example.ui.theme.StoreSecondary
import android.graphics.Bitmap
import androidx.compose.material3.OutlinedButton
import androidx.compose.runtime.produceState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import com.example.util.ApkAnalyzer
import com.example.util.MediaImageHelper
import com.example.util.StoreText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.abs

class SweetClickLoaderController(
    private val onTrigger: (Long) -> Unit = {}
) {
    // Loading popups on clicks/navigation intentionally disabled in ROX STORE for instant UX
    fun pulse(@Suppress("UNUSED_PARAMETER") durationMs: Long = 0L) = Unit
}

val LocalSweetClickLoader = staticCompositionLocalOf { SweetClickLoaderController {} }

@Composable
fun PressToTiltCard(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(22.dp),
    containerColor: Color = MaterialTheme.colorScheme.surface,
    elevation: Dp = 10.dp,
    content: @Composable () -> Unit
) {
    val extra = LocalStoreExtraColors.current
    var pressed by remember { mutableStateOf(false) }

    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.96f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "tiltScale"
    )
    val tiltX by animateFloatAsState(
        targetValue = if (pressed) 5f else 0f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "tiltX"
    )
    val tiltY by animateFloatAsState(
        targetValue = if (pressed) -4f else 0f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "tiltY"
    )

    Surface(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                rotationX = tiltX
                rotationY = tiltY
                cameraDistance = 12f * density
            }
            .shadow(
                elevation = elevation,
                shape = shape,
                ambientColor = extra.shadowGlow,
                spotColor = extra.shadowGlow
            )
            .pointerInput(onClick) {
                detectTapGestures(
                    onPress = {
                        pressed = true
                        try {
                            tryAwaitRelease()
                        } finally {
                            pressed = false
                        }
                    },
                    onTap = { onClick() }
                )
            },
        shape = shape,
        color = containerColor,
        border = BorderStroke(1.dp, extra.glassBorder)
    ) {
        content()
    }
}

@Composable
fun GlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(20.dp),
    content: @Composable () -> Unit
) {
    val extra = LocalStoreExtraColors.current
    Surface(
        modifier = modifier.shadow(
            elevation = 6.dp,
            shape = shape,
            ambientColor = extra.shadowGlow.copy(alpha = 0.25f),
            spotColor = extra.shadowGlow.copy(alpha = 0.25f)
        ),
        shape = shape,
        color = extra.glassSurface,
        border = BorderStroke(
            width = 1.dp,
            brush = Brush.linearGradient(
                listOf(
                    Color.White.copy(alpha = 0.45f),
                    extra.glassBorder
                )
            )
        ),
        tonalElevation = 4.dp
    ) {
        content()
    }
}

@Composable
fun Animated3DCubeLogo(
    size: Dp = 96.dp,
    animateFloat: Boolean = true,
    customLogoPath: String = ""
) {
    val infinite = rememberInfiniteTransition(label = "sweetLogoFloat")
    val offsetY by infinite.animateFloat(
        initialValue = -6f,
        targetValue = 6f,
        animationSpec = infiniteRepeatable(
            animation = tween(1800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "floatY"
    )
    val rotation by infinite.animateFloat(
        initialValue = -2.5f,
        targetValue = 2.5f,
        animationSpec = infiniteRepeatable(
            animation = tween(2400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "rot"
    )

    Box(
        modifier = Modifier.size(size + 18.dp),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(size + 16.dp)
                .clip(RoundedCornerShape(30.dp))
                .background(
                    Brush.radialGradient(
                        listOf(
                            StoreSecondary.copy(alpha = 0.34f),
                            StorePrimary.copy(alpha = 0.18f),
                            Color.Transparent
                        )
                    )
                )
        )
        Box(
            modifier = Modifier
                .size(size)
                .graphicsLayer {
                    if (animateFloat) {
                        translationY = offsetY
                        rotationZ = rotation
                    }
                }
                .shadow(
                    elevation = 22.dp,
                    shape = RoundedCornerShape(26.dp),
                    ambientColor = StorePrimary,
                    spotColor = StoreSecondary
                )
                .clip(RoundedCornerShape(26.dp))
                .background(Color(0xFF050F1B))
                .border(
                    width = 1.8.dp,
                    brush = Brush.linearGradient(
                        listOf(
                            Color(0xFF00E5FF).copy(alpha = 0.90f),
                            StorePrimary.copy(alpha = 0.90f),
                            Color(0xFF00C896).copy(alpha = 0.72f)
                        )
                    ),
                    shape = RoundedCornerShape(26.dp)
                ),
            contentAlignment = Alignment.Center
        ) {
            val customModel = remember(customLogoPath) { MediaImageHelper.resolveCoilModel(customLogoPath) }
            if (customModel != null) {
                AsyncImage(
                    model = customModel,
                    contentDescription = "ROX STORE logo",
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop
                )
            } else {
                Image(
                    painter = painterResource(id = R.drawable.ic_launcher_art),
                    contentDescription = "ROX STORE logo",
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop
                )
            }
        }
    }
}

@Composable
fun PlayStoreIconLoader(
    iconPath: String,
    appName: String,
    downloadStatus: DownloadStatus?,
    progress: Float,
    size: Dp = 88.dp,
    packageName: String = ""
) {
    val isActive = downloadStatus == DownloadStatus.DOWNLOADING ||
        downloadStatus == DownloadStatus.PAUSED ||
        downloadStatus == DownloadStatus.VERIFYING

    val infinite = rememberInfiniteTransition(label = "ringSpin")
    val spinAngle by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(1400, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "spin"
    )

    val animatedProgress by animateFloatAsState(
        targetValue = progress.coerceIn(0.05f, 1f),
        animationSpec = tween(220),
        label = "ringProgress"
    )

    val iconScale by animateFloatAsState(
        targetValue = if (isActive) 0.78f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "iconShrink"
    )

    Box(
        modifier = Modifier.size(size),
        contentAlignment = Alignment.Center
    ) {
        if (isActive) {
            val ringColor = if (downloadStatus == DownloadStatus.PAUSED) StoreAccent else StoreSecondary
            val trackColor = MaterialTheme.colorScheme.surfaceVariant
            Canvas(modifier = Modifier.fillMaxSize()) {
                val strokeWidth = 4.dp.toPx()
                drawArc(
                    color = trackColor,
                    startAngle = 0f,
                    sweepAngle = 360f,
                    useCenter = false,
                    style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                )
                if (downloadStatus == DownloadStatus.VERIFYING) {
                    drawArc(
                        color = StorePrimary,
                        startAngle = spinAngle,
                        sweepAngle = 110f,
                        useCenter = false,
                        style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                    )
                } else {
                    drawArc(
                        color = ringColor,
                        startAngle = -90f,
                        sweepAngle = 360f * animatedProgress,
                        useCenter = false,
                        style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                    )
                }
            }
        }

        Box(
            modifier = Modifier
                .size(size * iconScale)
                .clip(if (isActive) CircleShape else RoundedCornerShape(22.dp))
        ) {
            AppIconThumb(
                iconPath = iconPath,
                appName = appName,
                size = size * iconScale,
                cornerRadius = if (isActive) size / 2 else 22.dp,
                packageName = packageName
            )
        }
    }
}

@Composable
fun BotAiFloatingButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val infinite = rememberInfiniteTransition(label = "botPulse")
    val pulse by infinite.animateFloat(
        initialValue = 1f,
        targetValue = 1.07f,
        animationSpec = infiniteRepeatable(
            animation = tween(1600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "botScale"
    )

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Surface(
            modifier = Modifier
                .size(62.dp)
                .graphicsLayer {
                    scaleX = pulse
                    scaleY = pulse
                }
                .shadow(
                    elevation = 16.dp,
                    shape = CircleShape,
                    ambientColor = StorePrimary,
                    spotColor = StoreSecondary
                )
                .clip(CircleShape)
                .border(
                    width = 2.dp,
                    brush = Brush.linearGradient(listOf(Color(0xFF00E5FF), StorePrimary, Color(0xFF00C896))),
                    shape = CircleShape
                )
                .clickable(onClick = onClick)
                .testTag("bot_ai_fab"),
            shape = CircleShape,
            color = Color(0xFF050F1B)
        ) {
            Image(
                painter = painterResource(id = R.drawable.img_bot_ai),
                contentDescription = "Open ROX AI",
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop
            )
        }
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = Color(0xFF0B1328),
            border = BorderStroke(1.dp, Color(0xFF00E5FF).copy(alpha = 0.6f))
        ) {
            Text(
                text = "ROX AI",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.ExtraBold,
                color = Color(0xFF00E5FF),
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
            )
        }
    }
}

private val MonogramPalettes = listOf(
    listOf(Color(0xFF6D28D9), Color(0xFF0EA5E9)),
    listOf(Color(0xFFEC4899), Color(0xFF8B5CF6)),
    listOf(Color(0xFF059669), Color(0xFF06B6D4)),
    listOf(Color(0xFFF59E0B), Color(0xFFEF4444)),
    listOf(Color(0xFF2563EB), Color(0xFF7C3AED)),
    listOf(Color(0xFF0D9488), Color(0xFF3B82F6))
)

@Composable
fun AppIconThumb(
    iconPath: String,
    appName: String,
    size: Dp = 64.dp,
    cornerRadius: Dp = 18.dp,
    packageName: String = ""
) {
    val context = LocalContext.current
    val model: Any? = remember(iconPath) {
        MediaImageHelper.resolveCoilModel(iconPath)
    }
    val installedBitmap by produceState<Bitmap?>(initialValue = null, key1 = model, key2 = packageName) {
        value = if (model == null && packageName.isNotBlank()) {
            withContext(Dispatchers.IO) {
                ApkAnalyzer.loadInstalledIconBitmap(context, packageName)
            }
        } else {
            null
        }
    }
    val palette = remember(appName, packageName) {
        val seed = (packageName.ifBlank { appName }).ifBlank { "ROX" }
        MonogramPalettes[abs(seed.hashCode()) % MonogramPalettes.size]
    }
    val initialChar = remember(appName) {
        appName.trim().firstOrNull { it.isLetterOrDigit() }?.uppercaseChar()?.toString() ?: "R"
    }

    Box(
        modifier = Modifier
            .size(size)
            .shadow(6.dp, RoundedCornerShape(cornerRadius), ambientColor = StorePrimary.copy(alpha = 0.25f))
            .clip(RoundedCornerShape(cornerRadius))
            .background(Brush.linearGradient(palette)),
        contentAlignment = Alignment.Center
    ) {
        when {
            model != null -> {
                AsyncImage(
                    model = model,
                    contentDescription = "$appName icon",
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop
                )
            }
            installedBitmap != null -> {
                Image(
                    bitmap = installedBitmap!!.asImageBitmap(),
                    contentDescription = "$appName icon",
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop
                )
            }
            else -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.radialGradient(
                                listOf(Color.White.copy(alpha = 0.24f), Color.Transparent)
                            )
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = initialChar,
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color.White
                    )
                }
            }
        }
    }
}

@Composable
fun StoreAppCompactCard(
    app: StoreApp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    PressToTiltCard(
        onClick = onClick,
        modifier = modifier.width(152.dp),
        shape = RoundedCornerShape(22.dp),
        elevation = 10.dp
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                AppIconThumb(
                    iconPath = app.iconPath,
                    appName = app.name,
                    size = 66.dp,
                    cornerRadius = 18.dp,
                    packageName = app.packageName
                )
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (app.isGame) StoreSecondary.copy(alpha = 0.14f) else StorePrimary.copy(alpha = 0.12f)
                ) {
                    Text(
                        text = if (app.isGame) "GAME" else "APP",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.ExtraBold,
                        color = if (app.isGame) StoreSecondary else StorePrimary,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = app.name,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = app.developerName.ifBlank { "ROX Studio" },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Star,
                    contentDescription = null,
                    tint = StoreAccent,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = if (app.ratingCount > 0) String.format("%.1f", app.ratingAvg) else "New",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "• ${StoreText.formatBytes(app.sizeBytes)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
fun ShimmerBox(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(16.dp)
) {
    val transition = rememberInfiniteTransition(label = "shimmer")
    val translate by transition.animateFloat(
        initialValue = -300f,
        targetValue = 900f,
        animationSpec = infiniteRepeatable(
            animation = tween(1100, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "shimmerX"
    )
    val base = MaterialTheme.colorScheme.surfaceVariant
    val highlight = MaterialTheme.colorScheme.surface
    val brush = Brush.linearGradient(
        colors = listOf(base, highlight, base),
        start = Offset(translate, 0f),
        end = Offset(translate + 260f, 200f)
    )
    Box(
        modifier = modifier
            .clip(shape)
            .background(brush)
    )
}

@Composable
fun ShimmerAppRow() {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        items(4) {
            ShimmerBox(
                modifier = Modifier
                    .width(146.dp)
                    .height(148.dp),
                shape = RoundedCornerShape(20.dp)
            )
        }
    }
}

@Composable
fun OfflineBanner(language: AppLanguage) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        shape = RoundedCornerShape(14.dp),
        color = StoreAccent.copy(alpha = 0.16f),
        border = BorderStroke(1.dp, StoreAccent.copy(alpha = 0.5f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.CloudOff,
                contentDescription = "Offline",
                tint = StoreAccent
            )
            Text(
                text = "Offline • cached ROX STORE",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
fun EmptyStateCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    secondaryActionLabel: String? = null,
    onSecondaryAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    GlassSurface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp)
    ) {
        Column(
            modifier = Modifier.padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .clip(CircleShape)
                    .background(StorePrimary.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = StorePrimary,
                    modifier = Modifier.size(32.dp)
                )
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            if ((actionLabel != null && onAction != null) || (secondaryActionLabel != null && onSecondaryAction != null)) {
                Spacer(Modifier.height(4.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (secondaryActionLabel != null && onSecondaryAction != null) {
                        OutlinedButton(
                            onClick = onSecondaryAction,
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(secondaryActionLabel)
                        }
                    }
                    if (actionLabel != null && onAction != null) {
                        Button(
                            onClick = onAction,
                            shape = RoundedCornerShape(16.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = StorePrimary)
                        ) {
                            Text(actionLabel)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ErrorStateCard(
    message: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    GlassSurface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp)
    ) {
        Column(
            modifier = Modifier.padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.ErrorOutline,
                contentDescription = "Error",
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(40.dp)
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center
            )
            Button(
                onClick = onRetry,
                shape = RoundedCornerShape(14.dp)
            ) {
                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Retry")
            }
        }
    }
}

@Composable
fun SweetAppIconLoaderOverlay(
    @Suppress("UNUSED_PARAMETER") visible: Boolean,
    @Suppress("UNUSED_PARAMETER") customLogoPath: String = "",
    @Suppress("UNUSED_PARAMETER") modifier: Modifier = Modifier
) {
    // Removed per user request: no recurring click or navigation loading overlay in ROX STORE.
}
