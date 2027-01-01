package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.ai.AiSearchRepository
import com.example.data.auth.ADMIN_EMAIL
import com.example.data.auth.AuthRepository
import com.example.data.local.PreferencesManager
import com.example.data.local.StoreDao
import com.example.data.local.StoreDatabase
import com.example.data.local.UserEntity
import com.example.data.remote.CloudQuotaExceededException
import com.example.data.remote.CloudflareApiService
import com.example.data.remote.FirestoreStoreSync
import com.example.data.remote.R2ConfigDto
import com.example.data.remote.R2ConnectionTestDto
import com.example.data.remote.R2FileItemDto
import com.example.data.remote.R2StorageStatsDto
import com.example.data.remote.SaveR2ConfigResponseDto
import com.example.data.repository.StoreRepository
import com.example.model.AdminDashboardStats
import com.example.model.ApkMetadata
import com.example.model.AppLanguage
import com.example.model.AppStatus
import com.example.model.BotChatMessage
import com.example.model.DownloadStatus
import com.example.model.R2AssetCategory
import com.example.model.R2ConnectionStatus
import com.example.model.UserProfile
import com.squareup.moshi.Moshi
import com.example.util.ApkAnalyzer
import com.example.util.MediaImageHelper
import com.example.widget.AdminStatsWidgetUpdater
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.Timeout
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Store3DEndToEndTest {

    @get:Rule
    val globalTimeout: Timeout = Timeout.seconds(30)

    private lateinit var context: Context
    private lateinit var db: StoreDatabase
    private lateinit var dao: StoreDao
    private lateinit var prefs: PreferencesManager
    private lateinit var authRepo: AuthRepository
    private lateinit var firestoreSync: FirestoreStoreSync
    private lateinit var storeRepo: StoreRepository
    private lateinit var aiSearchRepo: AiSearchRepository

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, StoreDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        prefs = PreferencesManager(context)
        dao = db.storeDao()
        authRepo = AuthRepository(context, dao)
        firestoreSync = FirestoreStoreSync(context, dao, prefs, cloudEnabled = false)
        aiSearchRepo = AiSearchRepository(context, prefs)
        storeRepo = StoreRepository(context, dao, prefs, authRepo, firestoreSync, aiSearchRepo)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun taxonomySeeded_containsCategoriesAndBanners_andZeroFakeApps() = runBlocking {
        storeRepo.ensureStoreTaxonomySeeded()
        val categories = storeRepo.observeCategories().first()
        val banners = storeRepo.observeActiveBanners().first()
        val publishedApps = storeRepo.observePublishedApps().first()

        assertTrue("Expected default categories", categories.isNotEmpty())
        assertEquals(3, banners.size)
        assertTrue("Store must not pre-populate fake apps", publishedApps.isEmpty())
    }

    @Test
    fun adminCustomAiSettings_persistAndResetCleanly() = runBlocking {
        prefs.saveCustomAiSettings(
            useCustomApi = true,
            apiKey = "AIzaTestCustomKey123",
            modelName = "gemini-2.5-pro"
        )
        val saved = prefs.aiSettings.first()
        assertTrue(saved.useCustomApi)
        assertEquals("AIzaTestCustomKey123", saved.apiKey)
        assertEquals("gemini-2.5-pro", saved.modelName)

        prefs.clearCustomAiSettings()
        val reset = prefs.aiSettings.first()
        assertFalse(reset.useCustomApi)
        assertEquals("", reset.apiKey)
        assertEquals("sweet-neural-pro", reset.modelName)
    }

    @Test
    fun adminBannerManagement_savesTogglesDeletes_andBlocksNonAdmin() = runBlocking {
        storeRepo.ensureStoreTaxonomySeeded()
        val adminUser = UserProfile(
            uid = "admin_uid",
            email = ADMIN_EMAIL,
            displayName = "Store Admin",
            emailVerified = true,
            isAdmin = true
        )
        val regularUser = UserProfile(
            uid = "user_uid",
            email = "user@example.com",
            displayName = "Regular User",
            emailVerified = true,
            isAdmin = false
        )

        var blockedNonAdmin = false
        try {
            storeRepo.saveBanner(
                adminUser = regularUser,
                bannerId = null,
                titleEn = "Unauthorized",
                subtitleEn = "Should fail",
                badgeEn = "TEST",
                drawableKey = "img_banner_apps",
                targetAppId = null,
                active = true
            )
        } catch (_: IllegalStateException) {
            blockedNonAdmin = true
        }
        assertTrue("Non-admin must not create banners", blockedNonAdmin)

        storeRepo.saveBanner(
            adminUser = adminUser,
            bannerId = "b_promo_1",
            titleEn = "Sweet Summer Update",
            subtitleEn = "Explore fresh featured tools & games.",
            badgeEn = "new",
            drawableKey = "/data/user/0/com.example/files/media/banner_custom_123.jpg",
            targetAppId = "app_123",
            active = true
        )
        val activeAfterCreate = storeRepo.observeActiveBanners().first()
        val created = activeAfterCreate.firstOrNull { it.id == "b_promo_1" }
        assertNotNull(created)
        assertEquals("NEW", created?.badgeEn)
        assertEquals("app_123", created?.targetAppId)

        storeRepo.toggleBannerActive(adminUser, created!!, false)
        assertTrue(storeRepo.observeActiveBanners().first().none { it.id == "b_promo_1" })
        assertTrue(storeRepo.observeAllBanners().first().any { it.id == "b_promo_1" && !it.active })

        storeRepo.saveBanner(
            adminUser = adminUser,
            bannerId = "b_pure_bright",
            titleEn = "",
            subtitleEn = "",
            badgeEn = "",
            drawableKey = "data:image/jpeg;base64,abc123",
            targetAppId = null,
            active = true
        )
        val pureBanner = storeRepo.observeActiveBanners().first().firstOrNull { it.id == "b_pure_bright" }
        assertNotNull(pureBanner)
        assertEquals("", pureBanner?.titleEn)
        assertEquals("", pureBanner?.badgeEn)
        assertEquals("data:image/jpeg;base64,abc123", pureBanner?.drawableKey)

        storeRepo.deleteBanner(adminUser, "b_promo_1")
        storeRepo.deleteBanner(adminUser, "b_pure_bright")
        assertTrue(storeRepo.observeAllBanners().first().none { it.id == "b_promo_1" })
    }

    @Test
    fun adminCustomStoreLogo_savesResetsAndBlocksNonAdmin() = runBlocking {
        val adminUser = UserProfile(
            uid = "admin_uid",
            email = ADMIN_EMAIL,
            displayName = "Store Admin",
            emailVerified = true,
            isAdmin = true
        )
        val regularUser = UserProfile(
            uid = "user_uid",
            email = "user@example.com",
            displayName = "Regular User",
            emailVerified = true,
            isAdmin = false
        )
        var nonAdminBlocked = false
        try {
            storeRepo.updateCustomStoreLogo(regularUser, "data:image/jpeg;base64,evil")
        } catch (_: IllegalStateException) {
            nonAdminBlocked = true
        }
        assertTrue("Non-admin must not change store logo", nonAdminBlocked)

        storeRepo.updateCustomStoreLogo(adminUser, "data:image/jpeg;base64,customLogoData")
        assertEquals("data:image/jpeg;base64,customLogoData", storeRepo.customStoreLogoPath.first())

        storeRepo.resetCustomStoreLogo(adminUser)
        assertEquals("", storeRepo.customStoreLogoPath.first())
    }

    @Test
    fun aiModelRouting_separatesFirebaseAiAndCustomRest() {
        val fbDefault = aiSearchRepo.resolveModelForFirebaseAi("sweet-neural-pro")
        assertEquals("gemini-4-hydrogen", fbDefault)
        val fbUpgraded = aiSearchRepo.resolveModelForFirebaseAi("sweet-fast-2.5")
        assertFalse("Firebase AI must not route to deprecated 2.5", fbUpgraded.contains("2.5"))
        assertFalse("Firebase AI must not route to deprecated 2.0", aiSearchRepo.resolveModelForFirebaseAi("sweet-core-2.0").contains("2.0"))

        val restDefault = aiSearchRepo.resolveModelForCustomRest("sweet-neural-pro")
        assertEquals("gemini-2.5-flash", restDefault)
        assertFalse("Custom REST must not emit gemini-4-hydrogen", restDefault == "gemini-4-hydrogen")
        assertEquals("gemini-2.5-pro", aiSearchRepo.resolveModelForCustomRest("sweet-pro"))
    }

    @Test
    fun neutralAiBranding_neverExposesForbiddenProviderNames() {
        val sampleInputs = listOf(
            "",
            "sweet-neural-pro",
            "sweet-fast",
            "sweet-fast-2.5",
            "sweet-pro-2.5",
            "gemini-2.5-flash",
            "gemini-2.5-pro",
            "gemini-4-hydrogen"
        )
        sampleInputs.forEach { raw ->
            val label = aiSearchRepo.friendlyEngineTitle(raw)
            assertFalse("Label '$label' must not contain Gemini", label.contains("gemini", ignoreCase = true))
            assertFalse("Label '$label' must not contain AI Studio", label.contains("ai studio", ignoreCase = true))
        }
    }

    @Test
    fun botAiHistorySanitizer_enforcesStrictAlternation_andDropsErrorBubbles() {
        val rawHistory = listOf(
            BotChatMessage(id = "0", isUser = false, text = "Leading welcome message"),
            BotChatMessage(id = "1", isUser = true, text = "Hello"),
            BotChatMessage(id = "2", isUser = true, text = "Latest cricket score?"),
            BotChatMessage(id = "3", isUser = false, text = "Custom AI Engine error: HTTP 400"),
            BotChatMessage(id = "4", isUser = false, text = "Unable to connect to live Sweet AI right now"),
            BotChatMessage(id = "5", isUser = false, text = "India won by 5 wickets."),
            BotChatMessage(id = "6", isUser = true, text = "Unpaired final question")
        )
        val sanitized = aiSearchRepo.sanitizeChatHistory(rawHistory)
        assertEquals(2, sanitized.size)
        assertTrue(sanitized[0].isUser)
        assertEquals("Hello\n\nLatest cricket score?", sanitized[0].text)
        assertFalse(sanitized[1].isUser)
        assertEquals("India won by 5 wickets.", sanitized[1].text)
    }

    @Test
    fun languagePreference_andUserProfilePhoto_persistCleanly() = runBlocking {
        assertEquals(AppLanguage.EN, prefs.language.first())
        prefs.setLanguage(AppLanguage.BN)
        assertEquals(AppLanguage.BN, prefs.language.first())

        val user = UserProfile(
            uid = "photo_user_uid",
            email = "photo.user@example.com",
            displayName = "Photo Tester",
            emailVerified = true,
            isAdmin = false
        )
        dao.upsertUser(
            UserEntity(
                uid = user.uid,
                email = user.email,
                displayName = user.displayName,
                photoUrl = null,
                emailVerified = true,
                isAdmin = false,
                isBlocked = false,
                createdAt = user.createdAt,
                lastLoginAt = user.lastLoginAt
            )
        )
        val avatarPayload = "data:image/jpeg;base64,/9j/4AAQSkZJRgABAQAAAQABAAD"
        val updated = storeRepo.updateUserProfilePhoto(user, avatarPayload)
        assertEquals(avatarPayload, updated?.photoUrl)
        assertEquals(avatarPayload, dao.getUser(user.uid)?.photoUrl)

        val cleared = storeRepo.updateUserProfilePhoto(user, null)
        assertEquals(null, cleared?.photoUrl)
        assertEquals(null, dao.getUser(user.uid)?.photoUrl)
    }

    @Test
    fun anyAppVersion_uploadsSuccessfully_evenLowerOrDifferentNumbers() = runBlocking {
        storeRepo.ensureStoreTaxonomySeeded()
        val user = UserProfile(
            uid = "dev_ver_uid",
            email = "ver.dev@example.com",
            displayName = "Version Tester",
            emailVerified = true,
            isAdmin = false
        )
        dao.upsertUser(
            UserEntity(
                uid = user.uid,
                email = user.email,
                displayName = user.displayName,
                photoUrl = null,
                emailVerified = true,
                isAdmin = false,
                isBlocked = false,
                createdAt = user.createdAt,
                lastLoginAt = user.lastLoginAt
            )
        )
        val iconFile = createDummyPngFile("ver_icon.png")
        val s1File = createDummyPngFile("ver_s1.png")
        val s2File = createDummyPngFile("ver_s2.png")
        val versionsToTest = listOf(10L, 5L, 8L, 12L, 15L, 1L, 2L, 3L, 4L)
        for (vc in versionsToTest) {
            val apk = createDummyApkFile("ver_${vc}.apk")
            val meta = ApkMetadata(
                packageName = "com.dev.anyversion",
                appLabel = "Any Version App",
                versionName = "$vc.0",
                versionCode = vc,
                minSdk = 21,
                sizeBytes = apk.length(),
                sha256 = ApkAnalyzer.computeSha256(apk),
                signatureHash = "CC:DD:EE:FF:00:11",
                permissions = listOf("android.permission.INTERNET"),
                extractedIconPath = null,
                isValidApk = true,
                scanDetails = "Clean ZIP/APK archive • SHA-256 verified"
            )
            val res = storeRepo.startOrResumeUpload(
                currentUser = user,
                stagedApkFile = apk,
                apkMetadata = meta,
                appName = "Any Version App",
                developerName = "AnyVersion Studio",
                shortDesc = "Supports any version",
                fullDesc = "Version $vc",
                whatsNew = "v$vc.0",
                isGame = false,
                categoryId = "cat_tools",
                iconPath = iconFile.absolutePath,
                screenshotPaths = listOf(s1File.absolutePath, s2File.absolutePath),
                videoPath = null
            )
            assertTrue("Version $vc upload should succeed", res.isSuccess)
            assertEquals(vc, res.getOrThrow().versionCode)
        }
    }

    @Test
    fun endToEnd_uploadPending_adminApprove_searchAndDownload_enforcesSecurityAndDeduplication() = runBlocking {
        storeRepo.ensureStoreTaxonomySeeded()

        // 1. Developer user exists and completes 3-step onboarding (requires privacy consent)
        val devUser = UserProfile(
            uid = "dev_creator_uid",
            email = "dev.creator@example.com",
            displayName = "Dev Creator",
            emailVerified = true,
            isAdmin = false
        )
        dao.upsertUser(
            UserEntity(
                uid = devUser.uid,
                email = devUser.email,
                displayName = devUser.displayName,
                photoUrl = null,
                emailVerified = true,
                isAdmin = false,
                isBlocked = false,
                createdAt = devUser.createdAt,
                lastLoginAt = devUser.lastLoginAt
            )
        )

        val failedOnboarding = storeRepo.registerDeveloperProfile(
            userId = devUser.uid,
            mobileNumber = "+8801711000000",
            fullName = "Dev Creator",
            dateOfBirth = "1998-05-12",
            address = "Dhaka, Bangladesh",
            privacyAccepted = false
        )
        assertTrue("Privacy consent must be mandatory", failedOnboarding.isFailure)

        val validOnboarding = storeRepo.registerDeveloperProfile(
            userId = devUser.uid,
            mobileNumber = "+8801711000000",
            fullName = "Dev Creator",
            dateOfBirth = "1998-05-12",
            address = "Dhaka, Bangladesh",
            privacyAccepted = true
        )
        assertTrue(validOnboarding.isSuccess)

        // 2a. Admin direct upload publishes immediately without any AI scan
        val adminUser = UserProfile(
            uid = "admin_uid",
            email = ADMIN_EMAIL,
            displayName = "Store Admin",
            emailVerified = true,
            isAdmin = true
        )
        val autoStagedApk = createDummyApkFile("sweet_notes_v1.apk")
        val autoMeta = ApkMetadata(
            packageName = "com.dev.sweetnotes",
            appLabel = "Sweet Notes",
            versionName = "1.0.0",
            versionCode = 1L,
            minSdk = 26,
            sizeBytes = autoStagedApk.length(),
            sha256 = ApkAnalyzer.computeSha256(autoStagedApk),
            signatureHash = "12:34:56:78:90:AB",
            permissions = listOf("android.permission.INTERNET"),
            extractedIconPath = null,
            isValidApk = true,
            scanDetails = "Clean ZIP/APK archive • SHA-256 verified"
        )
        val iconPng = createDummyPngFile("e2e_icon.png")
        val shot1Png = createDummyPngFile("e2e_s1.png")
        val shot2Png = createDummyPngFile("e2e_s2.png")
        val autoResult = storeRepo.startOrResumeUpload(
            currentUser = adminUser,
            stagedApkFile = autoStagedApk,
            apkMetadata = autoMeta,
            appName = "Sweet Notes",
            developerName = "Nebula Dev Studio",
            shortDesc = "Fast offline notes",
            fullDesc = "Clean notes app with dark mode.",
            whatsNew = "Initial release",
            isGame = false,
            categoryId = "cat_productivity",
            iconPath = iconPng.absolutePath,
            screenshotPaths = listOf(shot1Png.absolutePath, shot2Png.absolutePath),
            videoPath = null
        )
        assertTrue("Admin upload should publish immediately", autoResult.isSuccess)
        val autoApp = autoResult.getOrThrow()
        assertEquals(AppStatus.PUBLISHED, autoApp.status)
        assertEquals("Nebula Dev Studio", autoApp.developerName)
        assertTrue(autoApp.iconPath.startsWith("data:image/jpeg;base64,"))
        assertEquals(2, autoApp.screenshotPaths.size)

        // 2b. Regular user upload always goes to PENDING until Admin approves (even if AI guard flag is true)
        prefs.setAiSecurityEnabled(true)
        val stagedApk = createDummyApkFile("nebula_racer_v1.apk")
        val sha256 = ApkAnalyzer.computeSha256(stagedApk)
        val metadataV1 = ApkMetadata(
            packageName = "com.dev.nebularacer",
            appLabel = "Nebula Racer 3D",
            versionName = "1.0.0",
            versionCode = 1L,
            minSdk = 26,
            sizeBytes = stagedApk.length(),
            sha256 = sha256,
            signatureHash = "AA:BB:CC:DD:EE:FF",
            permissions = listOf("android.permission.INTERNET"),
            extractedIconPath = null,
            isValidApk = true,
            scanDetails = "Clean ZIP/APK archive • SHA-256 verified"
        )

        val uploadResult = storeRepo.startOrResumeUpload(
            currentUser = devUser,
            stagedApkFile = stagedApk,
            apkMetadata = metadataV1,
            appName = "Nebula Racer 3D",
            developerName = "Nebula Dev Studio",
            shortDesc = "Fast 3D arcade racing game",
            fullDesc = "Race across neon tracks with 60fps physics and offline mode.",
            whatsNew = "Initial launch",
            isGame = true,
            categoryId = "cat_racing",
            iconPath = iconPng.absolutePath,
            screenshotPaths = listOf(shot1Png.absolutePath, shot2Png.absolutePath),
            videoPath = null
        )
        assertTrue("Upload should succeed", uploadResult.isSuccess)
        val uploadedApp = uploadResult.getOrThrow()
        assertEquals(AppStatus.PENDING, uploadedApp.status)
        assertTrue(
            "Pending app must NOT appear on Home catalog",
            storeRepo.observePublishedApps().first().none { it.id == uploadedApp.id }
        )

        // 3. Non-admin cannot approve
        var nonAdminBlocked = false
        try {
            storeRepo.approveApp(devUser, uploadedApp.id)
        } catch (_: IllegalStateException) {
            nonAdminBlocked = true
        }
        assertTrue("Non-admin must be blocked from approving", nonAdminBlocked)

        // 4. Admin approves -> immediately published + developer gets notification + searchable
        val approveResult = storeRepo.approveApp(adminUser, uploadedApp.id)
        assertTrue(approveResult.isSuccess)

        val published = storeRepo.observePublishedApps().first()
        assertEquals(2, published.size)
        val racerPublished = published.first { it.id == uploadedApp.id }
        assertEquals(AppStatus.PUBLISHED, racerPublished.status)

        val notifications = storeRepo.observeNotifications(devUser.uid).first()
        assertTrue(notifications.any { it.type == "APP_APPROVED" && it.targetAppId == uploadedApp.id })

        // Natural language AI/keyword search in English, Bengali, and Banglish
        val enSearch = aiSearchRepo.searchPublishedApps("racing", published)
        val bnSearch = aiSearchRepo.searchPublishedApps("গেম", published)
        val banglishSearch = aiSearchRepo.searchPublishedApps("khela", published)
        assertEquals(uploadedApp.id, enSearch.matches.firstOrNull()?.app?.id)
        assertEquals(uploadedApp.id, bnSearch.matches.firstOrNull()?.app?.id)
        assertEquals(uploadedApp.id, banglishSearch.matches.firstOrNull()?.app?.id)

        // 5. Another user downloads the published app -> SHA-256 verified + deduplicated count
        val buyer = UserProfile(
            uid = "buyer_phone_uid",
            email = "buyer.phone@example.com",
            displayName = "Buyer User",
            emailVerified = true,
            isAdmin = false
        )
        dao.upsertUser(
            UserEntity(
                uid = buyer.uid,
                email = buyer.email,
                displayName = buyer.displayName,
                photoUrl = null,
                emailVerified = true,
                isAdmin = false,
                isBlocked = false,
                createdAt = buyer.createdAt,
                lastLoginAt = buyer.lastLoginAt
            )
        )
        storeRepo.startOrResumeDownload(racerPublished, buyer.uid)
        withTimeout(10_000) {
            while (storeRepo.downloads.value[uploadedApp.id]?.status != DownloadStatus.READY_TO_INSTALL) {
                delay(50)
            }
        }
        val dlState = storeRepo.downloads.value[uploadedApp.id]
        assertNotNull(dlState?.localApkPath)
        assertTrue(File(dlState!!.localApkPath!!).exists())
        assertEquals(1L, storeRepo.observeAppById(uploadedApp.id).first()?.downloadsCount)

        // Duplicate download by same buyer must not increment downloadsCount
        storeRepo.cancelDownload(uploadedApp.id)
        storeRepo.startOrResumeDownload(storeRepo.observeAppById(uploadedApp.id).first()!!, buyer.uid)
        withTimeout(10_000) {
            while (storeRepo.downloads.value[uploadedApp.id]?.status != DownloadStatus.READY_TO_INSTALL) {
                delay(50)
            }
        }
        assertEquals(1L, storeRepo.observeAppById(uploadedApp.id).first()?.downloadsCount)

        // 6. Update signature mismatch must be rejected
        val badSigApk = createDummyApkFile("nebula_racer_bad_sig.apk")
        val badSigMeta = metadataV1.copy(
            versionName = "2.0.0",
            versionCode = 2L,
            sizeBytes = badSigApk.length(),
            sha256 = ApkAnalyzer.computeSha256(badSigApk),
            signatureHash = "11:22:33:44:55:66"
        )
        val badUpdate = storeRepo.startOrResumeUpload(
            currentUser = devUser,
            stagedApkFile = badSigApk,
            apkMetadata = badSigMeta,
            appName = "Nebula Racer 3D",
            developerName = "Nebula Dev Studio",
            shortDesc = "Fast 3D arcade racing game",
            fullDesc = "Updated",
            whatsNew = "v2",
            isGame = true,
            categoryId = "cat_racing",
            iconPath = iconPng.absolutePath,
            screenshotPaths = listOf(shot1Png.absolutePath, shot2Png.absolutePath),
            videoPath = null
        )
        assertTrue("Signature mismatch update must fail", badUpdate.isFailure)
        badSigApk.delete()

        // 7. Uninstall cleanup clears download state and cached APK file
        val cachedApkPath = checkNotNull(dlState.localApkPath)
        val cachedApkFile = File(cachedApkPath)
        assertTrue(cachedApkFile.exists())
        storeRepo.onPackageUninstalled(uploadedApp.id, uploadedApp.packageName)
        assertEquals(null, storeRepo.downloads.value[uploadedApp.id])
        assertFalse("Cached APK must be deleted when uninstalled", cachedApkFile.exists())

        // 8. Account & data deletion removes developer & their apps
        storeRepo.deleteAccountAndData(devUser.uid)
        assertFalse(storeRepo.observePublishedApps().first().any { it.developerId == devUser.uid })
    }

    @Test
    fun adminStatsWidgetUpdater_persistsLiveUsersAndDownloadsSnapshot() {
        val sample = AdminDashboardStats(
            totalUsers = 128,
            newUsersToday = 9,
            loginsToday = 42,
            totalApps = 34,
            pendingApps = 3,
            totalDownloads = 4590L,
            storageUsedBytes = 512_000_000L,
            series7Days = emptyList(),
            series30Days = emptyList()
        )
        AdminStatsWidgetUpdater.syncAndRefresh(context, sample)
        val snap = AdminStatsWidgetUpdater.readSnapshot(context)
        assertEquals(128, snap.totalUsers)
        assertEquals(4590L, snap.totalDownloads)
        assertEquals(34, snap.totalApps)
        assertEquals(3, snap.pendingApps)
    }

    @Test
    fun cloudSync_replaceBannersAndSyncPublishedApps_keepsCloudAsSourceOfTruth() = runBlocking {
        storeRepo.ensureStoreTaxonomySeeded()
        val customBanner = com.example.data.local.BannerEntity(
            id = "b_live_1",
            titleEn = "Custom Hero",
            titleBn = "কাস্টম",
            subtitleEn = "Cloud synced",
            subtitleBn = "ক্লাউড",
            badgeEn = "NEW",
            badgeBn = "নতুন",
            drawableKey = "data:image/jpeg;base64,abc",
            targetAppId = null,
            active = true
        )
        dao.replaceBanners(listOf(customBanner))
        val afterReplace = dao.getAllBanners()
        assertEquals(1, afterReplace.size)
        assertEquals("b_live_1", afterReplace.first().id)

        val stalePublished = com.example.data.local.AppEntity(
            id = "app_stale",
            packageName = "com.test.stale",
            name = "Stale App",
            shortDesc = "Old",
            fullDesc = "Old desc",
            whatsNew = "v1",
            developerId = "dev_1",
            developerName = "Dev",
            isGame = false,
            categoryId = "cat_tools",
            versionName = "1.0",
            versionCode = 1L,
            sizeBytes = 1000L,
            minSdk = 24,
            sha256 = "0123456789abcdef0123456789abcdef",
            signatureHash = "AA:BB:CC:DD",
            permissionsJoined = "",
            iconPath = "data:image/jpeg;base64,abc",
            screenshotsJoined = "data:image/jpeg;base64,def\ndata:image/jpeg;base64,ghi",
            videoPath = null,
            apkPath = "firestore://blob/apk",
            status = AppStatus.PUBLISHED.name,
            rejectionReason = null,
            scanResult = "CLEAN",
            scanDetails = "OK",
            isFeatured = false,
            ratingAvg = 0.0,
            ratingCount = 0,
            downloadsCount = 0L,
            createdAt = 1L,
            updatedAt = 1L
        )
        val pendingOwn = stalePublished.copy(id = "app_pending", packageName = "com.test.pending", status = AppStatus.PENDING.name)
        val livePublished = stalePublished.copy(id = "app_live", packageName = "com.test.live", name = "Live App")
        dao.upsertApps(listOf(stalePublished, pendingOwn))

        dao.syncPublishedApps(listOf(livePublished))
        val all = dao.observeAllApps().first()
        assertTrue("Stale deleted published app must be removed", all.none { it.id == "app_stale" })
        assertTrue("Live cloud published app must be kept", all.any { it.id == "app_live" })
        assertTrue("Non-published dev app must remain preserved", all.any { it.id == "app_pending" })
    }

    @Test
    fun mediaImageHelper_resolvesCloudDataUriAndUrlsSafely() {
        val dataUri = "data:image/jpeg;base64,/9j/4AAQSkZJRg=="
        val resolved = MediaImageHelper.resolveCoilModel(dataUri)
        assertTrue("Expected decoded ByteArray for data URI", resolved is ByteArray)
        assertEquals("https://example.com/icon.png", MediaImageHelper.resolveCoilModel("https://example.com/icon.png"))
        assertEquals(dataUri, MediaImageHelper.encodePathToCloudDataUri(dataUri))
    }

    @Test
    fun botAiOutputSanitizer_stripsHashesStarsAndForbiddenBranding() {
        val dirty = """
            ### **Hello User!**
            * Powered by Gemini and Google AI Studio
            * Check *important* link: https://example.com/page#section2
            #Cricket #Update
        """.trimIndent()
        val clean = aiSearchRepo.sanitizeBotOutput(dirty)
        assertFalse("Must remove markdown * characters", clean.contains("*"))
        assertFalse("Must remove markdown # outside URLs", clean.replace("https://example.com/page#section2", "").contains("#"))
        assertTrue("Must preserve URL fragment", clean.contains("https://example.com/page#section2"))
        assertFalse("Must scrub forbidden Gemini word", clean.contains("gemini", ignoreCase = true))
        assertFalse("Must scrub forbidden AI Studio phrase", clean.contains("google ai studio", ignoreCase = true))
    }

    @Test
    fun mediaImageHelper_parsesYouTubeUrls_andEncodesLargeBitmapWithinBudget() {
        assertEquals("dQw4w9WgXcQ", MediaImageHelper.extractYouTubeVideoId("https://www.youtube.com/watch?v=dQw4w9WgXcQ"))
        assertEquals("dQw4w9WgXcQ", MediaImageHelper.extractYouTubeVideoId("https://youtu.be/dQw4w9WgXcQ?si=test"))
        assertEquals("dQw4w9WgXcQ", MediaImageHelper.extractYouTubeVideoId("https://youtube.com/shorts/dQw4w9WgXcQ"))
        assertTrue(MediaImageHelper.isYouTubeUrl("youtube.com/live/dQw4w9WgXcQ"))
        assertEquals(
            "https://img.youtube.com/vi/dQw4w9WgXcQ/hqdefault.jpg",
            MediaImageHelper.youTubeThumbnailUrl("dQw4w9WgXcQ")
        )
        assertEquals(
            "https://www.youtube.com/watch?v=dQw4w9WgXcQ",
            MediaImageHelper.normalizeVideoUrlOrPath("youtu.be/dQw4w9WgXcQ")
        )

        val imgFile = File(context.cacheDir, "test_large_icon.png")
        val bmp = android.graphics.Bitmap.createBitmap(1200, 1200, android.graphics.Bitmap.Config.ARGB_8888)
        bmp.eraseColor(android.graphics.Color.MAGENTA)
        FileOutputStream(imgFile).use { fos ->
            bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, fos)
        }
        bmp.recycle()

        val encoded = MediaImageHelper.encodePathToCloudDataUri(
            pathOrUri = imgFile.absolutePath,
            maxDimension = 512,
            maxPayloadBytes = 40_000,
            context = context
        )
        assertTrue("Expected cloud data URI", encoded.startsWith("data:image/jpeg;base64,"))
        assertTrue("Encoded length ${encoded.length} must fit budget", encoded.length <= 40_000)

        // Also test oversized data:image URI gets re-compressed within smaller budget
        val uncompressedBaos = java.io.ByteArrayOutputStream()
        val bigBmp = android.graphics.Bitmap.createBitmap(1024, 1024, android.graphics.Bitmap.Config.ARGB_8888)
        bigBmp.eraseColor(android.graphics.Color.CYAN)
        bigBmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, uncompressedBaos)
        bigBmp.recycle()
        val oversizedDataUri = "data:image/png;base64," +
            android.util.Base64.encodeToString(uncompressedBaos.toByteArray(), android.util.Base64.NO_WRAP) +
            ""
        val recompressed = MediaImageHelper.encodePathToCloudDataUri(
            pathOrUri = oversizedDataUri,
            maxDimension = 512,
            maxPayloadBytes = 25_000,
            context = context
        )
        assertTrue("Expected recompressed data URI", recompressed.startsWith("data:image/jpeg;base64,"))
        assertTrue("Recompressed length ${recompressed.length} must fit budget", recompressed.length <= 25_000)

        imgFile.delete()
    }

    @Test
    fun notificationHelper_separatesProgressAndAlertIds_decodesIcons_andClearsAllOnExit() {
        val upId = "up_com.example_1"
        val appId = "app_123"
        assertFalse(
            "Upload progress and alert IDs must differ",
            com.example.notifications.NotificationHelper.uploadProgressId(upId) ==
                com.example.notifications.NotificationHelper.uploadAlertId(upId)
        )
        assertFalse(
            "Download progress and alert IDs must differ",
            com.example.notifications.NotificationHelper.downloadProgressId(appId) ==
                com.example.notifications.NotificationHelper.downloadAlertId(appId)
        )

        val pngFile = createDummyPngFile("notif_icon.png")
        val decodedFromFile = com.example.notifications.NotificationHelper.decodeLargeIconBitmap(
            context,
            pngFile.absolutePath
        )
        assertNotNull("Expected decoded app icon bitmap for file path", decodedFromFile)
        val fallbackIcon = com.example.notifications.NotificationHelper.decodeLargeIconBitmap(context, null)
        assertNotNull("Expected Sweet App fallback bitmap when iconPath is null", fallbackIcon)
        pngFile.delete()

        val progId = com.example.notifications.NotificationHelper.downloadProgressId("app_active_test")
        com.example.notifications.NotificationHelper.showProgressNotification(
            context = context,
            channelId = com.example.notifications.NotificationHelper.CHANNEL_DOWNLOADS,
            notificationId = progId,
            title = "Downloading Test",
            subtitle = "45%",
            progressPercent = 45,
            ongoing = true,
            iconPath = null
        )
        com.example.notifications.NotificationHelper.cancelAllProgressNotifications(context)
        assertTrue(
            "All progress notification IDs must clear on app close/cleanup",
            com.example.notifications.NotificationHelper.activeProgressNotificationIds().isEmpty()
        )
    }

    @Test
    fun cloudBlobChunkSize_fitsFirestoreRulesNativeBytesLimit() {
        val rawChunk = FirestoreStoreSync.CLOUD_BLOB_CHUNK_BYTES
        assertTrue(
            "Native bytes chunk size $rawChunk must stay well below 900,000 rules ceiling",
            rawChunk in (100_000..700_000)
        )
    }

    @Test
    fun cloudQuotaExceededException_carriesActionableQuotaMessage() {
        val ex = CloudQuotaExceededException(
            "Daily database write quota exceeded. Enable Firebase Storage or paste a direct APK link."
        )
        val msg = ex.message.orEmpty()
        assertTrue(msg.contains("Daily database write quota", ignoreCase = true))
        assertTrue(msg.contains("Firebase Storage", ignoreCase = true))
    }

    @Test
    fun externalApkUrl_uploadSkipsBlobChunking_andPersistsDownloadLink() = runBlocking {
        storeRepo.ensureStoreTaxonomySeeded()
        val adminUser = UserProfile(
            uid = "admin_ext_uid",
            email = ADMIN_EMAIL,
            displayName = "Admin Publisher",
            emailVerified = true,
            isAdmin = true
        )
        dao.upsertUser(
            UserEntity(
                uid = adminUser.uid,
                email = adminUser.email,
                displayName = adminUser.displayName,
                photoUrl = null,
                emailVerified = true,
                isAdmin = true,
                isBlocked = false,
                createdAt = adminUser.createdAt,
                lastLoginAt = adminUser.lastLoginAt
            )
        )
        val apkFile = createDummyApkFile("direct_link_app.apk")
        val iconPng = createDummyPngFile("direct_icon.png")
        val shot1Png = createDummyPngFile("direct_shot1.png")
        val shot2Png = createDummyPngFile("direct_shot2.png")
        val meta = ApkMetadata(
            packageName = "com.example.directlink.app",
            appLabel = "Direct Cloud App",
            versionName = "2.3",
            versionCode = 5L,
            minSdk = 26,
            sizeBytes = apkFile.length(),
            sha256 = ApkAnalyzer.computeSha256(apkFile),
            signatureHash = "AA:BB:CC:DD:EE:FF",
            permissions = emptyList(),
            extractedIconPath = iconPng.absolutePath,
            isValidApk = true,
            scanDetails = "Verified test package"
        )
        val directUrl = "https://cdn.example.com/releases/direct_link_app_v5.apk"
        val res = storeRepo.startOrResumeUpload(
            currentUser = adminUser,
            stagedApkFile = apkFile,
            apkMetadata = meta,
            appName = "Direct Cloud App",
            developerName = "Sweet Studio",
            shortDesc = "Fast direct HTTPS cloud publish",
            fullDesc = "Published using direct HTTPS link with zero database chunk quota.",
            whatsNew = "v2.3 release",
            isGame = false,
            categoryId = "cat_tools",
            iconPath = iconPng.absolutePath,
            screenshotPaths = listOf(shot1Png.absolutePath, shot2Png.absolutePath),
            videoPath = null,
            externalApkUrl = directUrl
        )
        assertTrue("Expected direct HTTPS upload to succeed: ${res.exceptionOrNull()?.message}", res.isSuccess)
        val saved = res.getOrThrow()
        assertFalse("Direct URL upload must skip Firestore blob chunks", saved.apkPath.startsWith("firestore://"))
        assertTrue(saved.apkPath.endsWith("com.example.directlink.app_v5.apk"))
        assertEquals(AppStatus.PUBLISHED, saved.status)
    }

    @Test
    fun cloudflareApiService_enforcesHttpsOnly() {
        assertEquals(null, CloudflareApiService.create(""))
        assertEquals(null, CloudflareApiService.create("http://insecure.workers.dev"))
        assertEquals(null, CloudflareApiService.create("ftp://files.example.com"))
        assertNotNull(CloudflareApiService.create("https://sweet-store-worker.example.workers.dev/"))
    }

    @Test
    fun r2CloudStorageDtos_serializeMaskedCredentials_andPreserveNullQuota() {
        val moshi = Moshi.Builder().build()
        val saveAdapter = moshi.adapter(SaveR2ConfigResponseDto::class.java)
        val savePayload = SaveR2ConfigResponseDto(
            config = R2ConfigDto(
                configured = true,
                accountId = "acct_1234567890",
                bucketName = "sweet-apks",
                endpointUrl = "https://acct_1234567890.r2.cloudflarestorage.com",
                publicDomain = "https://cdn.sweetapp.dev",
                accessKeyIdMasked = "AKIA••••WXYZ",
                hasSecretKey = true,
                status = "CONNECTED",
                encryptionSecretReady = true
            ),
            test = R2ConnectionTestDto(
                ok = true,
                status = "CONNECTED",
                message = "Connected to R2 bucket",
                latencyMs = 42L,
                checkedAt = 1_700_000_000_000L
            )
        )
        val encodedSave = saveAdapter.toJson(savePayload)
        val decodedSave = saveAdapter.fromJson(encodedSave)
        assertNotNull(decodedSave)
        assertEquals("AKIA••••WXYZ", decodedSave?.config?.accessKeyIdMasked)
        assertTrue(decodedSave?.config?.hasSecretKey == true)
        assertEquals(R2ConnectionStatus.CONNECTED, R2ConnectionStatus.fromWire(decodedSave?.test?.status))
        assertEquals(R2ConnectionStatus.CONFIGURATION_ERROR, R2ConnectionStatus.fromWire("CONFIGURATION_ERROR"))
        assertEquals(R2ConnectionStatus.DISCONNECTED, R2ConnectionStatus.fromWire("unknown"))

        val statsAdapter = moshi.adapter(R2StorageStatsDto::class.java)
        val statsPayload = R2StorageStatsDto(
            status = "CONNECTED",
            totalBytesUsed = 12_582_912L,
            totalFiles = 3,
            totalApkFiles = 2,
            totalZipFiles = 1,
            otherFiles = 0,
            quotaBytes = null,
            quotaNote = "Metered Cloudflare R2 storage (no fixed quota cap reported by S3 API).",
            files = listOf(
                R2FileItemDto(
                    r2Key = "apks/sweet_v2.apk",
                    fileName = "sweet_v2.apk",
                    category = "APK",
                    contentType = "application/vnd.android.package-archive",
                    sizeBytes = 10_485_760L,
                    downloadUrl = "https://cdn.sweetapp.dev/apks/sweet_v2.apk",
                    uploadedAt = 1_700_000_000_000L
                )
            )
        )
        val decodedStats = statsAdapter.fromJson(statsAdapter.toJson(statsPayload))
        assertNotNull(decodedStats)
        assertEquals(null, decodedStats?.quotaBytes)
        assertEquals(12_582_912L, decodedStats?.totalBytesUsed)
        assertEquals(R2AssetCategory.APK, R2AssetCategory.fromWire(decodedStats?.files?.firstOrNull()?.category))
    }

    @Test
    fun cloudStorageAdminActions_blockNonAdminUsers() = runBlocking {
        val regularUser = UserProfile(
            uid = "regular_r2_user",
            email = "normal.user@example.com",
            displayName = "Normal User",
            emailVerified = true,
            isAdmin = false
        )

        val fetchRes = storeRepo.fetchCloudStorageConfig(regularUser)
        assertTrue(fetchRes.isFailure)
        assertTrue(fetchRes.exceptionOrNull() is IllegalStateException)

        val saveRes = storeRepo.saveCloudStorageConfig(
            adminUser = regularUser,
            workerUrl = "https://worker.example.workers.dev",
            accountId = "acct_123",
            bucketName = "bucket-1",
            accessKeyId = "AKIA1234567890",
            secretAccessKey = "secret1234567890",
            endpointUrl = "https://acct_123.r2.cloudflarestorage.com",
            publicDomain = ""
        )
        assertTrue(saveRes.isFailure)
        assertTrue(saveRes.exceptionOrNull() is IllegalStateException)

        val testRes = storeRepo.testCloudStorageConnection(
            adminUser = regularUser,
            workerUrl = "https://worker.example.workers.dev",
            accountId = "acct_123",
            bucketName = "bucket-1",
            accessKeyId = "",
            secretAccessKey = "",
            endpointUrl = "",
            publicDomain = ""
        )
        assertTrue(testRes.isFailure)
        assertTrue(testRes.exceptionOrNull() is IllegalStateException)

        val deleteConfigRes = storeRepo.deleteCloudStorageConfig(regularUser)
        assertTrue(deleteConfigRes.isFailure)
        assertTrue(deleteConfigRes.exceptionOrNull() is IllegalStateException)

        val statsRes = storeRepo.fetchCloudStorageStats(regularUser)
        assertTrue(statsRes.isFailure)
        assertTrue(statsRes.exceptionOrNull() is IllegalStateException)

        val deleteFileRes = storeRepo.deleteR2File(regularUser, "apks/test.apk")
        assertTrue(deleteFileRes.isFailure)
        assertTrue(deleteFileRes.exceptionOrNull() is IllegalStateException)
    }

    private fun createDummyApkFile(fileName: String): File {
        val dir = File(context.cacheDir, "test_apks").apply { mkdirs() }
        val file = File(dir, fileName)
        ZipOutputStream(FileOutputStream(file)).use { zip ->
            zip.putNextEntry(ZipEntry("AndroidManifest.xml"))
            zip.write("manifest-binary-payload-store3d".repeat(64).toByteArray())
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("classes.dex"))
            zip.write("dex-payload".repeat(128).toByteArray())
            zip.closeEntry()
        }
        return file
    }

    private fun createDummyPngFile(fileName: String): File {
        val dir = File(context.cacheDir, "test_images").apply { mkdirs() }
        val file = File(dir, fileName)
        val bmp = android.graphics.Bitmap.createBitmap(128, 128, android.graphics.Bitmap.Config.ARGB_8888)
        bmp.eraseColor(android.graphics.Color.BLUE)
        FileOutputStream(file).use { fos ->
            bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, fos)
        }
        bmp.recycle()
        return file
    }
}
