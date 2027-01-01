package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface StoreDao {
    // Users
    @Query("SELECT * FROM users ORDER BY createdAt DESC")
    fun observeAllUsers(): Flow<List<UserEntity>>

    @Query("SELECT * FROM users WHERE uid = :uid LIMIT 1")
    suspend fun getUser(uid: String): UserEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertUser(user: UserEntity)

    @Query("UPDATE users SET isBlocked = :blocked WHERE uid = :uid")
    suspend fun setUserBlocked(uid: String, blocked: Boolean)

    @Query("DELETE FROM users WHERE uid = :uid")
    suspend fun deleteUser(uid: String)

    // Developers
    @Query("SELECT * FROM developers WHERE userId = :userId LIMIT 1")
    fun observeDeveloper(userId: String): Flow<DeveloperEntity?>

    @Query("SELECT * FROM developers WHERE userId = :userId LIMIT 1")
    suspend fun getDeveloper(userId: String): DeveloperEntity?

    @Query("SELECT * FROM developers ORDER BY createdAt DESC")
    fun observeAllDevelopers(): Flow<List<DeveloperEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDeveloper(developer: DeveloperEntity)

    @Query("DELETE FROM developers WHERE userId = :userId")
    suspend fun deleteDeveloper(userId: String)

    // Categories & Banners
    @Query("SELECT * FROM categories ORDER BY isGame ASC, nameEn ASC")
    fun observeCategories(): Flow<List<CategoryEntity>>

    @Query("SELECT * FROM categories ORDER BY isGame ASC, nameEn ASC")
    suspend fun getAllCategories(): List<CategoryEntity>

    @Query("SELECT COUNT(*) FROM categories")
    suspend fun countCategories(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCategories(items: List<CategoryEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCategory(item: CategoryEntity)

    @Query("DELETE FROM categories WHERE id = :categoryId")
    suspend fun deleteCategory(categoryId: String)

    @Query("DELETE FROM categories")
    suspend fun clearAllCategories()

    @Transaction
    suspend fun replaceCategories(items: List<CategoryEntity>) {
        clearAllCategories()
        if (items.isNotEmpty()) upsertCategories(items)
    }

    @Query("SELECT * FROM banners WHERE active = 1")
    fun observeActiveBanners(): Flow<List<BannerEntity>>

    @Query("SELECT * FROM banners")
    fun observeAllBanners(): Flow<List<BannerEntity>>

    @Query("SELECT * FROM banners")
    suspend fun getAllBanners(): List<BannerEntity>

    @Query("SELECT COUNT(*) FROM banners")
    suspend fun countBanners(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBanners(items: List<BannerEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBanner(item: BannerEntity)

    @Query("DELETE FROM banners WHERE id = :bannerId")
    suspend fun deleteBanner(bannerId: String)

    @Query("DELETE FROM banners")
    suspend fun clearAllBanners()

    @Transaction
    suspend fun replaceBanners(items: List<BannerEntity>) {
        clearAllBanners()
        if (items.isNotEmpty()) upsertBanners(items)
    }

    // Apps
    @Query("SELECT * FROM apps WHERE status = 'PUBLISHED' ORDER BY updatedAt DESC")
    fun observePublishedApps(): Flow<List<AppEntity>>

    @Query("SELECT * FROM apps ORDER BY updatedAt DESC")
    fun observeAllApps(): Flow<List<AppEntity>>

    @Query("SELECT * FROM apps WHERE developerId = :developerId ORDER BY updatedAt DESC")
    fun observeDeveloperApps(developerId: String): Flow<List<AppEntity>>

    @Query("SELECT * FROM apps WHERE status = 'PENDING' ORDER BY updatedAt ASC")
    fun observePendingApps(): Flow<List<AppEntity>>

    @Query("SELECT * FROM apps WHERE id = :appId LIMIT 1")
    fun observeAppById(appId: String): Flow<AppEntity?>

    @Query("SELECT * FROM apps WHERE id = :appId LIMIT 1")
    suspend fun getAppById(appId: String): AppEntity?

    @Query("SELECT * FROM apps WHERE packageName = :packageName LIMIT 1")
    suspend fun getAppByPackageName(packageName: String): AppEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertApp(app: AppEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertApps(apps: List<AppEntity>)

    @Query("DELETE FROM apps WHERE status = 'PUBLISHED' AND id NOT IN (:activePublishedIds)")
    suspend fun deleteStalePublishedApps(activePublishedIds: List<String>)

    @Query("DELETE FROM apps WHERE status = 'PUBLISHED'")
    suspend fun clearPublishedApps()

    @Transaction
    suspend fun syncPublishedApps(apps: List<AppEntity>) {
        if (apps.isEmpty()) {
            clearPublishedApps()
        } else {
            deleteStalePublishedApps(apps.map { it.id })
            upsertApps(apps)
        }
    }

    @Update
    suspend fun updateApp(app: AppEntity)

    @Query("DELETE FROM apps WHERE developerId = :developerId")
    suspend fun deleteAppsByDeveloper(developerId: String)

    // Reviews & Reports
    @Query("SELECT * FROM reviews WHERE appId = :appId ORDER BY createdAt DESC")
    fun observeReviews(appId: String): Flow<List<ReviewEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertReview(review: ReviewEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertReviews(reviews: List<ReviewEntity>)

    @Query("SELECT AVG(rating) FROM reviews WHERE appId = :appId")
    suspend fun getAverageRating(appId: String): Double?

    @Query("SELECT COUNT(*) FROM reviews WHERE appId = :appId")
    suspend fun getReviewCount(appId: String): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertReport(report: ReportEntity)

    @Query("SELECT * FROM reports ORDER BY createdAt DESC")
    fun observeReports(): Flow<List<ReportEntity>>

    // Wishlist
    @Query("SELECT appId FROM wishlist WHERE userId = :userId")
    fun observeWishlistIds(userId: String): Flow<List<String>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun addToWishlist(item: WishlistEntity)

    @Query("DELETE FROM wishlist WHERE userId = :userId AND appId = :appId")
    suspend fun removeFromWishlist(userId: String, appId: String)

    @Query("DELETE FROM wishlist WHERE userId = :userId")
    suspend fun clearWishlistForUser(userId: String)

    // Downloads (server/client deduplicated per userId + appId)
    @Query("SELECT * FROM downloads WHERE userId = :userId ORDER BY downloadedAt DESC")
    fun observeUserDownloads(userId: String): Flow<List<DownloadRecordEntity>>

    @Query("SELECT * FROM downloads WHERE userId = :userId AND appId = :appId LIMIT 1")
    suspend fun getDownloadRecord(userId: String, appId: String): DownloadRecordEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDownloadRecord(record: DownloadRecordEntity)

    @Query("DELETE FROM downloads WHERE userId = :userId")
    suspend fun clearDownloadsForUser(userId: String)

    // Notifications
    @Query("SELECT * FROM notifications WHERE userId = :userId ORDER BY createdAt DESC")
    fun observeNotifications(userId: String): Flow<List<NotificationEntity>>

    @Query("SELECT COUNT(*) FROM notifications WHERE userId = :userId AND isRead = 0")
    fun observeUnreadNotificationCount(userId: String): Flow<Int>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertNotification(notification: NotificationEntity)

    @Query("UPDATE notifications SET isRead = 1 WHERE userId = :userId")
    suspend fun markAllNotificationsRead(userId: String)

    @Query("DELETE FROM notifications WHERE userId = :userId")
    suspend fun clearNotificationsForUser(userId: String)

    // Upload checkpoints (resumable multipart upload)
    @Query("SELECT * FROM upload_checkpoints WHERE uploadId = :uploadId LIMIT 1")
    suspend fun getUploadCheckpoint(uploadId: String): UploadCheckpointEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveUploadCheckpoint(checkpoint: UploadCheckpointEntity)

    @Query("DELETE FROM upload_checkpoints WHERE uploadId = :uploadId")
    suspend fun deleteUploadCheckpoint(uploadId: String)
}
