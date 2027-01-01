package com.example.ui.components

import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.ui.theme.StorePrimary
import com.example.ui.theme.StoreSecondary
import com.example.util.CropTarget
import com.example.util.CroppedMediaResult
import com.example.util.MediaImageHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun ImageCropperDialog(
    imageUri: Uri,
    target: CropTarget,
    onDismiss: () -> Unit,
    onCropped: (CroppedMediaResult) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var sourceBitmap by remember(imageUri) { mutableStateOf<Bitmap?>(null) }
    var loadFailed by remember(imageUri) { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }

    var zoom by remember { mutableFloatStateOf(1f) }
    var panX by remember { mutableFloatStateOf(0f) }
    var panY by remember { mutableFloatStateOf(0f) }
    var viewportSize by remember { mutableStateOf(IntSize.Zero) }

    LaunchedEffect(imageUri) {
        loadFailed = false
        val bmp = withContext(Dispatchers.IO) {
            MediaImageHelper.decodeSourceBitmapForCrop(context, imageUri)
        }
        sourceBitmap = bmp
        if (bmp == null) loadFailed = true
    }

    fun clampPan(rawX: Float, rawY: Float, currentZoom: Float): Pair<Float, Float> {
        val bmp = sourceBitmap ?: return rawX to rawY
        val vw = viewportSize.width.toFloat().coerceAtLeast(1f)
        val vh = viewportSize.height.toFloat().coerceAtLeast(1f)
        val baseScale = maxOf(vw / bmp.width.toFloat(), vh / bmp.height.toFloat())
        val scaledW = bmp.width * baseScale * currentZoom
        val scaledH = bmp.height * baseScale * currentZoom
        val maxDx = ((scaledW - vw) / 2f).coerceAtLeast(0f)
        val maxDy = ((scaledH - vh) / 2f).coerceAtLeast(0f)
        return rawX.coerceIn(-maxDx, maxDx) to rawY.coerceIn(-maxDy, maxDy)
    }

    Dialog(
        onDismissRequest = { if (!saving) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 24.dp),
            shape = RoundedCornerShape(26.dp),
            color = Color(0xFF14112B),
            border = BorderStroke(1.dp, StoreSecondary.copy(alpha = 0.45f))
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = target.dialogTitle,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White
                        )
                        Text(
                            text = target.recommendedLabel,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = StoreSecondary
                        )
                    }
                    IconButton(onClick = { if (!saving) onDismiss() }) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close cropper", tint = Color.White)
                    }
                }

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = StorePrimary.copy(alpha = 0.16f)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Rounded.AspectRatio, contentDescription = null, tint = StoreSecondary, modifier = Modifier.size(18.dp))
                        Text(
                            text = target.helperTip,
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFFD6DCFF)
                        )
                    }
                }

                // Crop Viewport
                val bmp = sourceBitmap
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(
                            if (target == CropTarget.BANNER) {
                                Modifier.aspectRatio(2f)
                            } else {
                                Modifier
                                    .padding(horizontal = 24.dp)
                                    .aspectRatio(1f)
                            }
                        )
                        .clip(RoundedCornerShape(if (target == CropTarget.APP_ICON) 28.dp else 18.dp))
                        .background(Color(0xFF0A0817))
                        .onSizeChanged { viewportSize = it }
                        .pointerInput(bmp) {
                            if (bmp != null) {
                                detectTransformGestures { _, pan, gestureZoom, _ ->
                                    val nextZoom = (zoom * gestureZoom).coerceIn(1f, 4f)
                                    val (cx, cy) = clampPan(panX + pan.x, panY + pan.y, nextZoom)
                                    zoom = nextZoom
                                    panX = cx
                                    panY = cy
                                }
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    when {
                        loadFailed -> {
                            Text(
                                text = "Could not load selected image.",
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        bmp == null -> {
                            CircularProgressIndicator(color = StoreSecondary)
                        }
                        else -> {
                            val imageBitmap = remember(bmp) { bmp.asImageBitmap() }
                            Image(
                                bitmap = imageBitmap,
                                contentDescription = "Crop preview",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .graphicsLayer {
                                        scaleX = zoom
                                        scaleY = zoom
                                        translationX = panX
                                        translationY = panY
                                    }
                            )

                            // Precision Rule-of-Thirds & Adaptive Safe-Zone overlay
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                val borderColor = Color.White.copy(alpha = 0.85f)
                                val gridColor = Color.White.copy(alpha = 0.25f)
                                drawLine(gridColor, Offset(size.width / 3f, 0f), Offset(size.width / 3f, size.height), 1.5f)
                                drawLine(gridColor, Offset(size.width * 2f / 3f, 0f), Offset(size.width * 2f / 3f, size.height), 1.5f)
                                drawLine(gridColor, Offset(0f, size.height / 3f), Offset(size.width, size.height / 3f), 1.5f)
                                drawLine(gridColor, Offset(0f, size.height * 2f / 3f), Offset(size.width, size.height * 2f / 3f), 1.5f)

                                if (target == CropTarget.APP_ICON) {
                                    drawCircle(
                                        color = StoreSecondary.copy(alpha = 0.7f),
                                        radius = minOf(size.width, size.height) * 0.44f,
                                        style = Stroke(width = 3f)
                                    )
                                }
                                drawRect(
                                    color = borderColor,
                                    style = Stroke(width = 4f)
                                )
                            }
                        }
                    }
                }

                // Zoom Slider + Reset
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Rounded.ZoomIn, contentDescription = "Zoom", tint = StoreSecondary)
                    Slider(
                        value = zoom,
                        onValueChange = { next ->
                            val (cx, cy) = clampPan(panX, panY, next)
                            zoom = next
                            panX = cx
                            panY = cy
                        },
                        valueRange = 1f..4f,
                        colors = SliderDefaults.colors(
                            thumbColor = StoreSecondary,
                            activeTrackColor = StorePrimary
                        ),
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = {
                            zoom = 1f
                            panX = 0f
                            panY = 0f
                        }
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Reset crop", tint = Color.White)
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = { if (!saving) onDismiss() },
                        enabled = !saving,
                        modifier = Modifier.weight(1f).height(48.dp),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Text("Cancel", color = Color.White)
                    }

                    Button(
                        onClick = {
                            val src = sourceBitmap ?: return@Button
                            if (saving || viewportSize.width <= 0 || viewportSize.height <= 0) return@Button
                            saving = true
                            scope.launch {
                                val res = withContext(Dispatchers.IO) {
                                    val croppedBmp = MediaImageHelper.renderCroppedBitmap(
                                        source = src,
                                        target = target,
                                        viewportWidthPx = viewportSize.width.toFloat(),
                                        viewportHeightPx = viewportSize.height.toFloat(),
                                        userZoom = zoom,
                                        panX = panX,
                                        panY = panY
                                    )
                                    val persisted = MediaImageHelper.persistCroppedBitmap(context, croppedBmp, target)
                                    croppedBmp.recycle()
                                    persisted
                                }
                                saving = false
                                onCropped(res)
                            }
                        },
                        enabled = sourceBitmap != null && !saving,
                        colors = ButtonDefaults.buttonColors(containerColor = StorePrimary),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1.3f).height(48.dp).testTag("crop_apply_button")
                    ) {
                        if (saving) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Crop & Apply", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}
