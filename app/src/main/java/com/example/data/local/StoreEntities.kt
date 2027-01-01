package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.TypeConverter

@Entity(tableName = "users")
data class UserEntity(
    @PrimaryKey val uid: String,
    val email: String,
    val displayName: String,
    val photoUrl: String?,
    val emailVerified: Boolean,
    val isAdmin: Boolean,
    val isBlocked: Boolean,
    val createdAt: Long,
    val lastLoginAt: Long
)

@Entity(tableName = "developers")
data class DeveloperEntity(
    @PrimaryKey val userId: String,
    val mobileNumber: String,
    val fullName: String,
    val dateOfBirth: String,
    val address: String,
    val privacyAccepted: Boolean,
    val createdAt: Long,
    val updatedAt: Long
)

@Entity(tableName = "categories")
data class CategoryEntity(
    @PrimaryKey val id: String,
    val nameEn: String,
    val nameBn: String,
    val isGame: Boolean,
    val iconKey: String
)

@Entity(tableName = "banners")
data class BannerEntity(
    @PrimaryKey val id: String,
    val titleEn: String,
    val titleBn: String,
    val subtitleEn: String,
    val subtitleBn: String,
    val badgeEn: String,
    val badgeBn: String,
    val drawableKey: String,
    val targetAppId: String?,
    val active: Boolean
)

@Entity(tableName = "apps")
data class AppEntity(
    @PrimaryKey val id: String,
    val packageName: String,
    val name: String,
    val shortDesc: String,
    val fullDesc: String,
    val whatsNew: String,
    val developerId: String,
    val developerName: String,
    val isGame: Boolean,
    val categoryId: String,
    val versionName: String,
    val versionCode: Long,
    val sizeBytes: Long,
    val minSdk: Int,
    val sha256: String,
    val signatureHash: String,
    val permissionsJoined: String,
    val iconPath: String,
    val screenshotsJoined: String,
    val videoPath: String?,
    val apkPath: String,
    val status: String,
    val rejectionReason: String?,
    val scanResult: String,
    val scanDetails: String,
    val isFeatured: Boolean,
    val ratingAvg: Double,
    val ratingCount: Int,
    val downloadsCount: Long,
    val createdAt: Long,
    val updatedAt: Long
)

@Entity(tableName = "reviews")
data class ReviewEntity(
    @PrimaryKey val id: String,
    val appId: String,
    val userId: String,
    val userName: String,
    val rating: Int,
    val comment: String,
    val createdAt: Long
)

@Entity(tableName = "reports")
data class ReportEntity(
    @PrimaryKey val id: String,
    val appId: String,
    val reporterId: String,
    val reason: String,
    val details: String,
    val createdAt: Long
)

@Entity(tableName = "wishlist", primaryKeys = ["userId", "appId"])
data class WishlistEntity(
    val userId: String,
    val appId: String,
    val addedAt: Long
)

@Entity(tableName = "downloads", primaryKeys = ["userId", "appId"])
data class DownloadRecordEntity(
    val userId: String,
    val appId: String,
    val downloadedVersionCode: Long,
    val localApkPath: String,
    val downloadedAt: Long
)

@Entity(tableName = "notifications")
data class NotificationEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val title: String,
    val body: String,
    val type: String,
    val targetAppId: String?,
    val isRead: Boolean,
    val createdAt: Long
)

@Entity(tableName = "upload_checkpoints")
data class UploadCheckpointEntity(
    @PrimaryKey val uploadId: String,
    val developerId: String,
    val sourceUri: String,
    val stagedFilePath: String,
    val totalBytes: Long,
    val uploadedBytes: Long,
    val chunkSize: Int,
    val completedParts: Int,
    val totalParts: Int,
    val updatedAt: Long
)

class StoreTypeConverters {
    @TypeConverter
    fun fromStringList(value: List<String>): String = value.joinToString("\n")

    @TypeConverter
    fun toStringList(value: String): List<String> =
        if (value.isBlank()) emptyList() else value.split("\n").filter { it.isNotBlank() }
}
