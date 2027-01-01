package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.rounded.AddToHomeScreen
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.PendingActions
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.TrendingUp
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.model.AdminDashboardStats
import com.example.model.DailyMetricPoint
import com.example.ui.components.GlassSurface
import com.example.ui.theme.StatusSuccess
import com.example.ui.theme.StatusWarning
import com.example.ui.theme.StoreAccent
import com.example.ui.theme.StorePrimary
import com.example.ui.theme.StoreSecondary
import com.example.util.MediaImageHelper
import com.example.util.StoreText

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AdminOverviewTab(
    stats: AdminDashboardStats?,
    customLogoPath: String,
    pendingCount: Int,
    onSelectTab: (Int) -> Unit,
    onPinStatsWidget: () -> Unit
) {
    var rangeDays by remember { mutableIntStateOf(7) }
    var metricFilter by remember { mutableIntStateOf(0) } // 0=All, 1=Downloads, 2=Logins, 3=Uploads
    val series = if (rangeDays == 7) stats?.series7Days.orEmpty() else stats?.series30Days.orEmpty()
    val resolvedLogo = remember(customLogoPath) { MediaImageHelper.resolveCoilModel(customLogoPath) }

    val quickActions = listOf(
        Triple(1, "Pending ($pendingCount)", Icons.Rounded.PendingActions),
        Triple(2, "Users (${stats?.totalUsers ?: 0})", Icons.Rounded.Group),
        Triple(3, "Developers", Icons.Rounded.Person),
        Triple(4, "Store & Banners", Icons.Rounded.Tune),
        Triple(5, "Logo Studio", Icons.Rounded.AutoAwesome),
        Triple(6, "AI Engine", Icons.Rounded.Psychology),
        Triple(7, "Cloud Storage", Icons.Rounded.CloudDone)
    )

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Cosmic Hero Command Center Card
        item {
            Surface(
                shape = RoundedCornerShape(26.dp),
                color = Color.Transparent,
                border = BorderStroke(
                    1.dp,
                    Brush.linearGradient(
                        listOf(
                            StoreSecondary.copy(alpha = 0.65f),
                            StorePrimary.copy(alpha = 0.65f)
                        )
                    )
                )
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.linearGradient(
                                listOf(
                                    Color(0xFF120F34),
                                    Color(0xFF1F174D),
                                    Color(0xFF0E293C)
                                )
                            )
                        )
                        .padding(18.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .border(1.5.dp, StoreSecondary.copy(alpha = 0.7f), RoundedCornerShape(14.dp))
                            ) {
                                if (resolvedLogo != null) {
                                    AsyncImage(
                                        model = resolvedLogo,
                                        contentDescription = "ROX STORE",
                                        modifier = Modifier.fillMaxSize(),
                                        contentScale = ContentScale.Crop
                                    )
                                } else {
                                    Image(
                                        painter = painterResource(id = R.drawable.ic_launcher_art),
                                        contentDescription = "ROX STORE",
                                        modifier = Modifier.fillMaxSize(),
                                        contentScale = ContentScale.Crop
                                    )
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        Icons.Rounded.Shield,
                                        contentDescription = null,
                                        tint = StoreSecondary,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = "ADMIN COMMAND CENTER",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = StoreSecondary
                                    )
                                }
                                Text(
                                    text = "ROX STORE Live",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = Color.White
                                )
                            }
                            Surface(
                                shape = CircleShape,
                                color = StatusSuccess.copy(alpha = 0.2f),
                                border = BorderStroke(1.dp, StatusSuccess.copy(alpha = 0.5f))
                            ) {
                                Text(
                                    text = "LIVE",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = StatusSuccess,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            HeroHighlightPill(
                                label = "Total Users",
                                value = StoreText.formatCount((stats?.totalUsers ?: 0).toLong()),
                                sub = "+${stats?.newUsersToday ?: 0} today",
                                accent = StoreSecondary,
                                modifier = Modifier.weight(1f)
                            )
                            HeroHighlightPill(
                                label = "Total Downloads",
                                value = StoreText.formatCount(stats?.totalDownloads ?: 0L),
                                sub = "${stats?.totalApps ?: 0} apps live",
                                accent = StatusSuccess,
                                modifier = Modifier.weight(1f)
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Button(
                                onClick = onPinStatsWidget,
                                shape = RoundedCornerShape(16.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = StorePrimary,
                                    contentColor = Color.White
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("admin_pin_stats_widget_button")
                            ) {
                                Icon(
                                    Icons.Rounded.AddToHomeScreen,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "Add Live Stats Widget to Home",
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }

        // Quick Console Shortcuts
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(quickActions) { (tabIndex, label, icon) ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (tabIndex == 1 && pendingCount > 0) {
                            StatusWarning.copy(alpha = 0.16f)
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f)
                        },
                        border = BorderStroke(
                            1.dp,
                            if (tabIndex == 1 && pendingCount > 0) StatusWarning.copy(alpha = 0.55f)
                            else StorePrimary.copy(alpha = 0.2f)
                        ),
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { onSelectTab(tabIndex) }
                            .testTag("admin_quick_tab_$tabIndex")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = icon,
                                contentDescription = null,
                                tint = if (tabIndex == 1 && pendingCount > 0) StatusWarning else StorePrimary,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }

        // 2x2 Bento KPI Grid
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                AdminBentoKpiCard(
                    title = "Registered Users",
                    value = "${stats?.totalUsers ?: 0}",
                    badge = "${stats?.loginsToday ?: 0} active today",
                    icon = Icons.Rounded.Group,
                    accent = StorePrimary,
                    modifier = Modifier.weight(1f),
                    onClick = { onSelectTab(2) }
                )
                AdminBentoKpiCard(
                    title = "App Downloads",
                    value = StoreText.formatCount(stats?.totalDownloads ?: 0L),
                    badge = "Verified APK flow",
                    icon = Icons.Rounded.Download,
                    accent = StatusSuccess,
                    modifier = Modifier.weight(1f),
                    onClick = { onSelectTab(4) }
                )
            }
        }
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                AdminBentoKpiCard(
                    title = "Catalog & Queue",
                    value = "${stats?.totalApps ?: 0}",
                    badge = "${stats?.pendingApps ?: 0} pending review",
                    icon = Icons.Rounded.Apps,
                    accent = if ((stats?.pendingApps ?: 0) > 0) StatusWarning else StoreAccent,
                    modifier = Modifier.weight(1f),
                    onClick = { onSelectTab(1) }
                )
                AdminBentoKpiCard(
                    title = "APK Storage Used",
                    value = StoreText.formatBytes(stats?.storageUsedBytes ?: 0L),
                    badge = "Manage R2 Cloud Storage",
                    icon = Icons.Rounded.CloudDone,
                    accent = StoreSecondary,
                    modifier = Modifier.weight(1f),
                    onClick = { onSelectTab(7) }
                )
            }
        }

        // Upgraded Store Telemetry Chart
        item {
            GlassSurface(shape = RoundedCornerShape(24.dp)) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.TrendingUp,
                                contentDescription = null,
                                tint = StoreSecondary,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = "Store Activity ($rangeDays Days)",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            FilterChip(selected = rangeDays == 7, onClick = { rangeDays = 7 }, label = { Text("7D") })
                            FilterChip(selected = rangeDays == 30, onClick = { rangeDays = 30 }, label = { Text("30D") })
                        }
                    }

                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("All", "Downloads", "Logins", "Uploads").forEachIndexed { idx, label ->
                            FilterChip(
                                selected = metricFilter == idx,
                                onClick = { metricFilter = idx },
                                label = { Text(label) }
                            )
                        }
                    }

                    EnhancedTelemetryChart(
                        series = series,
                        metricFilter = metricFilter
                    )

                    if (series.isNotEmpty()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = series.first().label,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (series.size > 2) {
                                Text(
                                    text = series[series.size / 2].label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text(
                                text = series.last().label,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        TelemetryLegendDot("Downloads", StorePrimary)
                        TelemetryLegendDot("Logins", StoreSecondary)
                        TelemetryLegendDot("Uploads", StoreAccent)
                    }
                }
            }
        }
    }
}

@Composable
private fun HeroHighlightPill(
    label: String,
    value: String,
    sub: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        color = Color.White.copy(alpha = 0.08f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.35f))
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = Color(0xFFC5CEF5)
            )
            Text(
                text = value,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.ExtraBold,
                color = Color.White
            )
            Text(
                text = sub,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = accent
            )
        }
    }
}

@Composable
private fun AdminBentoKpiCard(
    title: String,
    value: String,
    badge: String,
    icon: ImageVector,
    accent: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    GlassSurface(
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(20.dp)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(accent.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Text(
                    text = value,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.ExtraBold,
                    color = accent
                )
            }
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Surface(
                shape = CircleShape,
                color = accent.copy(alpha = 0.12f)
            ) {
                Text(
                    text = badge,
                    style = MaterialTheme.typography.labelSmall,
                    color = accent,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun EnhancedTelemetryChart(
    series: List<DailyMetricPoint>,
    metricFilter: Int
) {
    if (series.isEmpty()) return
    val maxVal = series.maxOfOrNull {
        when (metricFilter) {
            1 -> maxOf(it.downloads, 1)
            2 -> maxOf(it.logins, 1)
            3 -> maxOf(it.uploads, 1)
            else -> maxOf(it.downloads, it.logins, it.uploads, 1)
        }
    } ?: 1

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(170.dp)
            .padding(vertical = 6.dp)
    ) {
        val gridCount = 3
        for (i in 0..gridCount) {
            val y = size.height * (i.toFloat() / gridCount.toFloat())
            drawLine(
                color = Color.White.copy(alpha = 0.08f),
                start = Offset(0f, y),
                end = Offset(size.width, y),
                strokeWidth = 1.5f
            )
        }

        val groupWidth = size.width / series.size.coerceAtLeast(1)
        val barWidth = (if (metricFilter == 0) groupWidth * 0.22f else groupWidth * 0.42f).coerceAtLeast(4f)

        val linePath = Path()
        series.forEachIndexed { idx, pt ->
            val xStart = idx * groupWidth + groupWidth * 0.14f
            fun drawMetricBar(value: Int, offsetIdx: Int, color: Color) {
                val h = ((value.toFloat() / maxVal.toFloat()) * size.height).coerceAtLeast(6f)
                drawRoundRect(
                    brush = Brush.verticalGradient(listOf(color, color.copy(alpha = 0.45f))),
                    topLeft = Offset(xStart + offsetIdx * (barWidth + 2f), size.height - h),
                    size = Size(barWidth, h),
                    cornerRadius = CornerRadius(6f, 6f)
                )
            }
            when (metricFilter) {
                1 -> drawMetricBar(pt.downloads, 0, StorePrimary)
                2 -> drawMetricBar(pt.logins, 0, StoreSecondary)
                3 -> drawMetricBar(pt.uploads, 0, StoreAccent)
                else -> {
                    drawMetricBar(pt.downloads, 0, StorePrimary)
                    drawMetricBar(pt.logins, 1, StoreSecondary)
                    drawMetricBar(pt.uploads, 2, StoreAccent)
                }
            }

            val focusValue = when (metricFilter) {
                2 -> pt.logins
                3 -> pt.uploads
                else -> pt.downloads
            }
            val cx = idx * groupWidth + groupWidth * 0.5f
            val cy = size.height - ((focusValue.toFloat() / maxVal.toFloat()) * size.height).coerceIn(4f, size.height)
            if (idx == 0) linePath.moveTo(cx, cy) else linePath.lineTo(cx, cy)
        }

        val curveColor = when (metricFilter) {
            2 -> StoreSecondary
            3 -> StoreAccent
            else -> StorePrimary
        }
        drawPath(
            path = linePath,
            color = curveColor.copy(alpha = 0.9f),
            style = Stroke(width = 4f, cap = StrokeCap.Round)
        )
    }
}

@Composable
private fun TelemetryLegendDot(label: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Surface(modifier = Modifier.size(10.dp), shape = CircleShape, color = color) {}
        Text(label, style = MaterialTheme.typography.labelSmall)
    }
}
