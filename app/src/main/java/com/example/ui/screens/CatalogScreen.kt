package com.example.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.util.ApkAnalyzer
import java.io.File
import com.example.model.AppCategory
import com.example.model.AppLanguage
import com.example.model.BannerItem
import com.example.model.StoreApp
import com.example.model.UserProfile
import com.example.ui.CatalogUiState
import com.example.ui.components.AppIconThumb
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.ErrorStateCard
import com.example.ui.components.GlassSurface
import com.example.ui.components.OfflineBanner
import com.example.ui.components.PressToTiltCard
import com.example.ui.components.ShimmerAppRow
import com.example.ui.components.ShimmerBox
import com.example.ui.components.StoreAppCompactCard
import com.example.ui.theme.StoreAccent
import com.example.ui.theme.StorePrimary
import com.example.ui.theme.StoreSecondary
import com.example.util.MediaImageHelper
import com.example.util.StoreText
import kotlinx.coroutines.delay

enum class CatalogFilterMode {
    HOME,
    GAMES,
    APPS
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun StoreTopBar(
    currentUser: UserProfile?,
    unreadNotifications: Int,
    customLogoPath: String = "",
    onOpenSearch: () -> Unit,
    onVoiceSearch: () -> Unit,
    onOpenNotifications: () -> Unit,
    onOpenProfile: () -> Unit,
    onLongPressLogo: () -> Unit = {}
) {
    val resolvedStoreLogo = remember(customLogoPath) { MediaImageHelper.resolveCoilModel(customLogoPath) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Surface(
            modifier = Modifier
                .size(42.dp)
                .clip(RoundedCornerShape(13.dp))
                .border(
                    width = 1.5.dp,
                    brush = Brush.linearGradient(listOf(StoreSecondary, StorePrimary)),
                    shape = RoundedCornerShape(13.dp)
                )
                .combinedClickable(
                    onClick = {},
                    onLongClick = onLongPressLogo
                )
                .testTag("top_store_logo"),
            shape = RoundedCornerShape(13.dp),
            color = Color(0xFF050F1B)
        ) {
            if (resolvedStoreLogo != null) {
                AsyncImage(
                    model = resolvedStoreLogo,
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
        GlassSurface(
            modifier = Modifier
                .weight(1f)
                .height(50.dp)
                .clip(RoundedCornerShape(25.dp))
                .clickable(onClick = onOpenSearch)
                .testTag("top_ai_search_bar"),
            shape = RoundedCornerShape(25.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.AutoAwesome,
                    contentDescription = "Search",
                    tint = StorePrimary,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = "Search apps & games",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    onClick = onVoiceSearch,
                    modifier = Modifier.size(48.dp).testTag("voice_search_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Mic,
                        contentDescription = "Voice search",
                        tint = StoreSecondary
                    )
                }
            }
        }

        IconButton(
            onClick = onOpenNotifications,
            modifier = Modifier.size(48.dp).testTag("notifications_button")
        ) {
            BadgedBox(
                badge = {
                    if (unreadNotifications > 0) {
                        Badge { Text(unreadNotifications.coerceAtMost(99).toString()) }
                    }
                }
            ) {
                Icon(
                    imageVector = Icons.Rounded.Notifications,
                    contentDescription = "Notifications"
                )
            }
        }

        Surface(
            modifier = Modifier
                .size(46.dp)
                .clip(CircleShape)
                .border(
                    width = 2.dp,
                    brush = Brush.linearGradient(listOf(StorePrimary, StoreSecondary)),
                    shape = CircleShape
                )
                .clickable(onClick = onOpenProfile)
                .testTag("top_avatar_button"),
            shape = CircleShape,
            color = StorePrimary.copy(alpha = 0.16f)
        ) {
            val avatarModel = remember(currentUser?.photoUrl) {
                MediaImageHelper.resolveCoilModel(currentUser?.photoUrl)
            }
            if (avatarModel != null) {
                AsyncImage(
                    model = avatarModel,
                    contentDescription = "Profile avatar",
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop
                )
            } else {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = currentUser?.displayName?.firstOrNull()?.uppercase() ?: "R",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = StorePrimary
                    )
                }
            }
        }
    }
}

@Composable
fun CatalogScreen(
    mode: CatalogFilterMode,
    isOnline: Boolean,
    catalogState: CatalogUiState,
    categories: List<AppCategory>,
    banners: List<BannerItem>,
    onRetry: () -> Unit,
    onAppClick: (String) -> Unit,
    onUploadClick: () -> Unit
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    var selectedCategoryId by remember { mutableStateOf<String?>(null) }

    val tabTitles = listOf("For You", "Top Charts", "New", "Categories")

    val filteredCategories = remember(categories, mode) {
        when (mode) {
            CatalogFilterMode.HOME -> categories
            CatalogFilterMode.GAMES -> categories.filter { it.isGame }
            CatalogFilterMode.APPS -> categories.filter { !it.isGame }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        if (!isOnline) {
            OfflineBanner(language = AppLanguage.EN)
        }

        TabRow(
            selectedTabIndex = selectedTab,
            containerColor = Color.Transparent
        ) {
            tabTitles.forEachIndexed { index, title ->
                Tab(
                    selected = selectedTab == index,
                    onClick = { selectedTab = index },
                    text = {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                )
            }
        }

        when (catalogState) {
            is CatalogUiState.Loading -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(20.dp)
                ) {
                    item {
                        ShimmerBox(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp)
                                .height(180.dp),
                            shape = RoundedCornerShape(24.dp)
                        )
                    }
                    item { ShimmerAppRow() }
                    item { ShimmerAppRow() }
                }
            }

            is CatalogUiState.Error -> {
                Box(
                    modifier = Modifier.fillMaxSize().padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    ErrorStateCard(message = catalogState.message, onRetry = onRetry)
                }
            }

            is CatalogUiState.Ready -> {
                val baseApps = remember(catalogState.apps, mode, selectedCategoryId) {
                    catalogState.apps.filter { app ->
                        val matchesMode = when (mode) {
                            CatalogFilterMode.HOME -> true
                            CatalogFilterMode.GAMES -> app.isGame
                            CatalogFilterMode.APPS -> !app.isGame
                        }
                        val matchesCategory = selectedCategoryId == null || app.categoryId == selectedCategoryId
                        matchesMode && matchesCategory
                    }
                }

                when (selectedTab) {
                    0 -> ForYouCatalogView(
                        apps = baseApps,
                        banners = banners,
                        onAppClick = onAppClick,
                        onUploadClick = onUploadClick,
                        onRefresh = onRetry
                    )
                    1 -> TopChartsView(
                        apps = baseApps.sortedByDescending { it.downloadsCount * 10 + (it.ratingAvg * 20).toLong() },
                        onAppClick = onAppClick,
                        onUploadClick = onUploadClick,
                        onRefresh = onRetry
                    )
                    2 -> TopChartsView(
                        apps = baseApps.sortedByDescending { it.createdAt },
                        onAppClick = onAppClick,
                        onUploadClick = onUploadClick,
                        onRefresh = onRetry
                    )
                    3 -> CategoriesView(
                        categories = filteredCategories,
                        apps = catalogState.apps.filter {
                            when (mode) {
                                CatalogFilterMode.HOME -> true
                                CatalogFilterMode.GAMES -> it.isGame
                                CatalogFilterMode.APPS -> !it.isGame
                            }
                        },
                        selectedCategoryId = selectedCategoryId,
                        onSelectCategory = {
                            selectedCategoryId = if (selectedCategoryId == it) null else it
                        },
                        onAppClick = onAppClick,
                        onUploadClick = onUploadClick,
                        onRefresh = onRetry
                    )
                }
            }
        }
    }
}

@Composable
private fun FeaturedBannerPager(
    banners: List<BannerItem>,
    onBannerClick: (BannerItem) -> Unit
) {
    if (banners.isEmpty()) return
    val pagerState = rememberPagerState(pageCount = { banners.size })

    LaunchedEffect(banners.size) {
        while (banners.size > 1) {
            delay(4000)
            val next = (pagerState.currentPage + 1) % banners.size
            pagerState.animateScrollToPage(next)
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        HorizontalPager(
            state = pagerState,
            contentPadding = PaddingValues(horizontal = 16.dp),
            pageSpacing = 12.dp
        ) { page ->
            val banner = banners[page]
            val presetDrawableId = when (banner.drawableKey) {
                "img_banner_games" -> R.drawable.img_banner_games
                "img_banner_creator" -> R.drawable.img_banner_creator
                "img_banner_apps" -> R.drawable.img_banner_apps
                else -> null
            }

            PressToTiltCard(
                onClick = { onBannerClick(banner) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(188.dp),
                shape = RoundedCornerShape(24.dp),
                elevation = 14.dp
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    val hasOverlayText = banner.badgeEn.isNotBlank() ||
                        banner.titleEn.isNotBlank() ||
                        banner.subtitleEn.isNotBlank()

                    if (presetDrawableId != null) {
                        Image(
                            painter = painterResource(id = presetDrawableId),
                            contentDescription = banner.titleEn.ifBlank { "Featured banner" },
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Crop
                        )
                    } else {
                        val imageModel = remember(banner.drawableKey) {
                            MediaImageHelper.resolveCoilModel(banner.drawableKey)
                        }
                        if (imageModel != null) {
                            AsyncImage(
                                model = imageModel,
                                contentDescription = banner.titleEn.ifBlank { "Featured banner" },
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Crop
                            )
                        } else {
                            Image(
                                painter = painterResource(id = R.drawable.img_banner_apps),
                                contentDescription = banner.titleEn.ifBlank { "Featured banner" },
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Crop
                            )
                        }
                    }

                    if (hasOverlayText) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.verticalGradient(
                                        listOf(
                                            Color.Transparent,
                                            Color.Transparent,
                                            Color(0x99100E24)
                                        )
                                    )
                                )
                        )
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(18.dp),
                            verticalArrangement = if (banner.badgeEn.isNotBlank()) Arrangement.SpaceBetween else Arrangement.Bottom
                        ) {
                            if (banner.badgeEn.isNotBlank()) {
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = StoreAccent
                                ) {
                                    Text(
                                        text = banner.badgeEn,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = Color(0xFF1A1200),
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                    )
                                }
                            }
                            if (banner.titleEn.isNotBlank() || banner.subtitleEn.isNotBlank()) {
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    if (banner.titleEn.isNotBlank()) {
                                        Text(
                                            text = banner.titleEn,
                                            style = MaterialTheme.typography.titleLarge,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = Color.White,
                                            maxLines = 2
                                        )
                                    }
                                    if (banner.subtitleEn.isNotBlank()) {
                                        Text(
                                            text = banner.subtitleEn,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = Color(0xFFE0E5FF),
                                            maxLines = 2
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            repeat(banners.size) { idx ->
                val selected = pagerState.currentPage == idx
                Box(
                    modifier = Modifier
                        .padding(horizontal = 3.dp)
                        .height(6.dp)
                        .width(if (selected) 20.dp else 6.dp)
                        .clip(CircleShape)
                        .background(if (selected) StorePrimary else MaterialTheme.colorScheme.outline)
                )
            }
        }
    }
}

@Composable
private fun ForYouCatalogView(
    apps: List<StoreApp>,
    banners: List<BannerItem>,
    onAppClick: (String) -> Unit,
    onUploadClick: () -> Unit,
    onRefresh: () -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 14.dp, bottom = 92.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        item {
            FeaturedBannerPager(
                banners = banners,
                onBannerClick = { banner ->
                    val target = banner.targetAppId ?: apps.firstOrNull()?.id
                    if (target != null) onAppClick(target) else onUploadClick()
                }
            )
        }

        when {
            apps.isEmpty() -> {
                item {
                    Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                        EmptyStateCard(
                            icon = Icons.Rounded.Upload,
                            title = "No apps yet",
                            subtitle = "Upload an APK or sync cloud catalog.",
                            actionLabel = "Upload",
                            onAction = onUploadClick,
                            secondaryActionLabel = "Sync",
                            onSecondaryAction = onRefresh
                        )
                    }
                }
            }

            apps.size <= 3 -> {
                val sorted = apps.sortedByDescending { (if (it.isFeatured) 100 else 0) + it.downloadsCount + it.ratingAvg * 10 }
                item {
                    AppCarouselSection(
                        title = "Featured & Available",
                        apps = sorted,
                        onAppClick = onAppClick,
                        onRefresh = onRefresh
                    )
                }
                item {
                    Text(
                        text = "Explore Details",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )
                }
                items(sorted, key = { "detail_row_${it.id}" }) { app ->
                    Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                        AppRankedRowCard(rank = null, app = app, onClick = { onAppClick(app.id) })
                    }
                }
            }

            apps.size <= 6 -> {
                val recommended = apps.sortedByDescending { (if (it.isFeatured) 100 else 0) + it.ratingAvg * 10 }
                val trending = apps.sortedByDescending { it.downloadsCount + it.ratingCount * 5 }
                item {
                    AppCarouselSection(
                        title = "Recommended for You",
                        apps = recommended,
                        onAppClick = onAppClick,
                        onRefresh = onRefresh
                    )
                }
                item {
                    Text(
                        text = "Trending & Popular",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )
                }
                itemsIndexed(trending, key = { _, app -> "trend_${app.id}" }) { idx, app ->
                    Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                        AppRankedRowCard(rank = idx + 1, app = app, onClick = { onAppClick(app.id) })
                    }
                }
            }

            else -> {
                val recommended = apps.sortedByDescending { (if (it.isFeatured) 100 else 0) + it.ratingAvg * 10 }
                val trending = apps.sortedByDescending { it.downloadsCount + it.ratingCount * 5 }
                val newReleases = apps.sortedByDescending { it.createdAt }
                val mostDownloaded = apps.sortedByDescending { it.downloadsCount }
                val recentlyUpdated = apps.sortedByDescending { it.updatedAt }

                item {
                    AppCarouselSection(
                        title = "Recommended",
                        apps = recommended,
                        onAppClick = onAppClick,
                        onRefresh = onRefresh
                    )
                }
                item {
                    AppCarouselSection(
                        title = "Trending",
                        apps = trending,
                        onAppClick = onAppClick
                    )
                }
                item {
                    AppCarouselSection(
                        title = "New Releases",
                        apps = newReleases,
                        onAppClick = onAppClick
                    )
                }
                item {
                    AppCarouselSection(
                        title = "Most Downloaded",
                        apps = mostDownloaded,
                        onAppClick = onAppClick
                    )
                }
                item {
                    AppCarouselSection(
                        title = "Recently Updated",
                        apps = recentlyUpdated,
                        onAppClick = onAppClick
                    )
                }
            }
        }
    }
}

@Composable
private fun AppCarouselSection(
    title: String,
    apps: List<StoreApp>,
    onAppClick: (String) -> Unit,
    onRefresh: (() -> Unit)? = null
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .width(4.dp)
                        .height(20.dp)
                        .clip(CircleShape)
                        .background(Brush.verticalGradient(listOf(StorePrimary, StoreSecondary)))
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.ExtraBold
                )
            }
            if (onRefresh != null) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = StorePrimary.copy(alpha = 0.1f),
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .clickable(onClick = onRefresh)
                        .testTag("refresh_catalog_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Refresh cloud apps",
                            tint = StorePrimary,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = "Sync",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = StorePrimary
                        )
                    }
                }
            }
        }
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(apps, key = { "${title}_${it.id}" }) { app ->
                StoreAppCompactCard(app = app, onClick = { onAppClick(app.id) })
            }
        }
    }
}

@Composable
private fun TopChartsView(
    apps: List<StoreApp>,
    onAppClick: (String) -> Unit,
    onUploadClick: () -> Unit,
    onRefresh: () -> Unit
) {
    if (apps.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize().padding(20.dp), contentAlignment = Alignment.Center) {
            EmptyStateCard(
                icon = Icons.Rounded.Apps,
                title = "Empty chart",
                subtitle = "Published apps rank here.",
                actionLabel = "Upload",
                onAction = onUploadClick,
                secondaryActionLabel = "Sync",
                onSecondaryAction = onRefresh
            )
        }
        return
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 92.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        itemsIndexed(apps, key = { _, app -> app.id }) { idx, app ->
            AppRankedRowCard(rank = idx + 1, app = app, onClick = { onAppClick(app.id) })
        }
    }
}

@Composable
private fun CategoriesView(
    categories: List<AppCategory>,
    apps: List<StoreApp>,
    selectedCategoryId: String?,
    onSelectCategory: (String) -> Unit,
    onAppClick: (String) -> Unit,
    onUploadClick: () -> Unit,
    onRefresh: () -> Unit
) {
    val filteredApps = remember(apps, selectedCategoryId) {
        if (selectedCategoryId == null) apps else apps.filter { it.categoryId == selectedCategoryId }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 92.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(categories, key = { it.id }) { cat ->
                    FilterChip(
                        selected = selectedCategoryId == cat.id,
                        onClick = { onSelectCategory(cat.id) },
                        label = { Text(cat.nameEn) },
                        leadingIcon = {
                            Icon(
                                imageVector = if (cat.isGame) Icons.Rounded.SportsEsports else Icons.Rounded.Category,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    )
                }
            }
        }

        if (filteredApps.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.Rounded.Category,
                    title = "No apps here",
                    subtitle = "Pick another category or sync.",
                    actionLabel = "Upload",
                    onAction = onUploadClick,
                    secondaryActionLabel = "Sync",
                    onSecondaryAction = onRefresh
                )
            }
        } else {
            itemsIndexed(filteredApps, key = { _, app -> app.id }) { idx, app ->
                AppRankedRowCard(rank = idx + 1, app = app, onClick = { onAppClick(app.id) })
            }
        }
    }
}

@Composable
fun AppRankedRowCard(
    rank: Int?,
    app: StoreApp,
    onClick: () -> Unit
) {
    PressToTiltCard(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        elevation = 6.dp
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (rank != null) {
                val badgeBg = when (rank) {
                    1 -> StoreAccent.copy(alpha = 0.22f)
                    2 -> StoreSecondary.copy(alpha = 0.20f)
                    3 -> StorePrimary.copy(alpha = 0.18f)
                    else -> MaterialTheme.colorScheme.surfaceVariant
                }
                val badgeFg = when (rank) {
                    1 -> Color(0xFFB37400)
                    2 -> StoreSecondary
                    3 -> StorePrimary
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                }
                Surface(
                    modifier = Modifier.size(30.dp),
                    shape = CircleShape,
                    color = badgeBg
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = "$rank",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.ExtraBold,
                            color = badgeFg
                        )
                    }
                }
            }
            AppIconThumb(
                iconPath = app.iconPath,
                appName = app.name,
                size = 56.dp,
                cornerRadius = 16.dp,
                packageName = app.packageName
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = app.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = app.developerName.ifBlank { "ROX Studio" },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Star, contentDescription = null, tint = StoreAccent, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(2.dp))
                        Text(
                            text = if (app.ratingCount > 0) String.format("%.1f", app.ratingAvg) else "New",
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Download, contentDescription = null, tint = StoreSecondary, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(2.dp))
                        Text(
                            text = StoreText.formatCount(app.downloadsCount),
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                    Text(
                        text = StoreText.formatBytes(app.sizeBytes),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            val context = LocalContext.current
            val lifecycleOwner = LocalLifecycleOwner.current
            var resumeTick by remember { mutableIntStateOf(0) }
            DisposableEffect(lifecycleOwner) {
                val observer = LifecycleEventObserver { _, event ->
                    if (event == Lifecycle.Event.ON_RESUME) {
                        resumeTick++
                    }
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
            }
            val installedState = remember(app.packageName, resumeTick) {
                ApkAnalyzer.getInstalledState(context, app.packageName)
            }
            val isOpenReady = installedState.isInstalled && installedState.versionCode >= app.versionCode
            val isUpdateReady = installedState.isInstalled && app.versionCode > installedState.versionCode
            val pillLabel = when {
                isOpenReady -> "Open"
                isUpdateReady -> "Update"
                else -> "Get"
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .background(
                        if (isOpenReady) {
                            Color(0xFF00C896)
                        } else {
                            StorePrimary
                        }
                    )
                    .clickable {
                        if (isOpenReady) {
                            val launch = ApkAnalyzer.getLaunchIntent(context, app.packageName)
                            if (launch != null) context.startActivity(launch) else onClick()
                        } else {
                            onClick()
                        }
                    }
            ) {
                Text(
                    text = pillLabel,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.ExtraBold,
                    color = Color.White,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                )
            }
        }
    }
}
