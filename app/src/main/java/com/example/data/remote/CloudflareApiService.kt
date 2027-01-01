package com.example.data.remote

import com.squareup.moshi.JsonClass
import okhttp3.OkHttpClient
import okhttp3.RequestBody
import okhttp3.ResponseBody
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path
import retrofit2.http.Query
import retrofit2.http.Streaming
import java.util.concurrent.TimeUnit

@JsonClass(generateAdapter = true)
data class RemoteAppDto(
    val id: String,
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
    val permissions: List<String>,
    val iconUrl: String,
    val screenshotUrls: List<String>,
    val videoUrl: String?,
    val apkDownloadUrl: String,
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

@JsonClass(generateAdapter = true)
data class MultipartInitRequest(
    val packageName: String,
    val fileName: String,
    val totalBytes: Long,
    val sha256: String,
    val signatureHash: String,
    val versionCode: Long,
    val kind: String = "APK",
    val contentType: String = "application/vnd.android.package-archive",
    val appId: String? = null
)

@JsonClass(generateAdapter = true)
data class MultipartInitResponse(
    val uploadId: String,
    val r2Key: String? = null,
    val chunkSize: Int,
    val expiresAt: Long
)

@JsonClass(generateAdapter = true)
data class RejectAppRequest(val reason: String)

@JsonClass(generateAdapter = true)
data class DownloadCountResponse(
    val downloadUrl: String? = null,
    val sha256: String? = null,
    val counted: Boolean,
    val totalDownloads: Long
)

@JsonClass(generateAdapter = true)
data class SaveR2ConfigRequest(
    val accountId: String,
    val bucketName: String,
    val accessKeyId: String,
    val secretAccessKey: String,
    val endpointUrl: String,
    val publicDomain: String
)

@JsonClass(generateAdapter = true)
data class TestR2ConfigRequest(
    val accountId: String = "",
    val bucketName: String = "",
    val accessKeyId: String = "",
    val secretAccessKey: String = "",
    val endpointUrl: String = "",
    val publicDomain: String = ""
)

@JsonClass(generateAdapter = true)
data class R2ConfigDto(
    val configured: Boolean = false,
    val accountId: String = "",
    val bucketName: String = "",
    val endpointUrl: String = "",
    val publicDomain: String = "",
    val accessKeyIdMasked: String = "",
    val hasSecretKey: Boolean = false,
    val status: String = "DISCONNECTED",
    val lastError: String? = null,
    val lastTestedAt: Long? = null,
    val updatedAt: Long? = null,
    val encryptionSecretReady: Boolean = true
)

@JsonClass(generateAdapter = true)
data class R2ConnectionTestDto(
    val ok: Boolean = false,
    val status: String = "DISCONNECTED",
    val message: String = "",
    val latencyMs: Long = 0L,
    val checkedAt: Long = 0L
)

@JsonClass(generateAdapter = true)
data class SaveR2ConfigResponseDto(
    val config: R2ConfigDto,
    val test: R2ConnectionTestDto
)

@JsonClass(generateAdapter = true)
data class R2FileItemDto(
    val r2Key: String,
    val fileName: String,
    val category: String = "OTHER",
    val contentType: String = "application/octet-stream",
    val sizeBytes: Long = 0L,
    val appId: String? = null,
    val downloadUrl: String = "",
    val uploadedAt: Long = 0L
)

@JsonClass(generateAdapter = true)
data class R2StorageStatsDto(
    val status: String = "DISCONNECTED",
    val totalBytesUsed: Long = 0L,
    val totalFiles: Int = 0,
    val totalApkFiles: Int = 0,
    val totalZipFiles: Int = 0,
    val otherFiles: Int = 0,
    val quotaBytes: Long? = null,
    val quotaNote: String = "",
    val lastError: String? = null,
    val files: List<R2FileItemDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class R2DeleteResponseDto(
    val deleted: Boolean = false,
    val status: String? = null,
    val r2Key: String? = null
)

interface CloudflareApiService {
    @GET("api/catalog")
    suspend fun getPublishedCatalog(@Query("type") type: String? = null): List<RemoteAppDto>

    @POST("api/uploads/init")
    suspend fun initMultipartUpload(
        @Header("Authorization") bearerToken: String,
        @Body body: MultipartInitRequest
    ): MultipartInitResponse

    @PUT("api/uploads/{uploadId}/part/{partNumber}")
    suspend fun uploadPart(
        @Header("Authorization") bearerToken: String,
        @Path("uploadId") uploadId: String,
        @Path("partNumber") partNumber: Int,
        @Body chunk: RequestBody
    ): Response<Unit>

    @POST("api/uploads/{uploadId}/complete")
    suspend fun completeMultipartUpload(
        @Header("Authorization") bearerToken: String,
        @Path("uploadId") uploadId: String
    ): Response<Map<String, String>>

    @POST("api/uploads/asset")
    suspend fun uploadAppAsset(
        @Header("Authorization") bearerToken: String,
        @Header("X-File-Name") fileName: String,
        @Header("X-File-Category") category: String,
        @Header("X-App-Id") appId: String?,
        @Body body: RequestBody
    ): Response<R2FileItemDto>

    @POST("api/apps/{appId}/download")
    suspend fun recordDownload(
        @Header("Authorization") bearerToken: String,
        @Path("appId") appId: String
    ): DownloadCountResponse

    @Streaming
    @GET("api/apps/{appId}/apk")
    suspend fun downloadApkStream(
        @Header("Authorization") bearerToken: String,
        @Path("appId") appId: String
    ): ResponseBody

    @GET("api/admin/pending")
    suspend fun getAdminPendingApps(
        @Header("Authorization") bearerToken: String
    ): List<RemoteAppDto>

    @POST("api/admin/apps/{appId}/approve")
    suspend fun approveApp(
        @Header("Authorization") bearerToken: String,
        @Path("appId") appId: String
    ): Response<Unit>

    @POST("api/admin/apps/{appId}/reject")
    suspend fun rejectApp(
        @Header("Authorization") bearerToken: String,
        @Path("appId") appId: String,
        @Body body: RejectAppRequest
    ): Response<Unit>

    // --- Admin Cloud Storage Management (Cloudflare R2 S3-Compatible API) ---

    @GET("api/admin/storage/config")
    suspend fun getCloudStorageConfig(
        @Header("Authorization") bearerToken: String
    ): Response<R2ConfigDto>

    @POST("api/admin/storage/config")
    suspend fun saveCloudStorageConfig(
        @Header("Authorization") bearerToken: String,
        @Body body: SaveR2ConfigRequest
    ): Response<SaveR2ConfigResponseDto>

    @DELETE("api/admin/storage/config")
    suspend fun deleteCloudStorageConfig(
        @Header("Authorization") bearerToken: String
    ): Response<R2DeleteResponseDto>

    @POST("api/admin/storage/test")
    suspend fun testCloudStorageConnection(
        @Header("Authorization") bearerToken: String,
        @Body body: TestR2ConfigRequest
    ): Response<R2ConnectionTestDto>

    @GET("api/admin/storage/stats")
    suspend fun getCloudStorageStats(
        @Header("Authorization") bearerToken: String
    ): Response<R2StorageStatsDto>

    @POST("api/admin/storage/files/upload")
    suspend fun uploadAdminFileToR2(
        @Header("Authorization") bearerToken: String,
        @Header("X-File-Name") fileName: String,
        @Header("X-File-Category") category: String,
        @Header("X-App-Id") appId: String?,
        @Body body: RequestBody
    ): Response<R2FileItemDto>

    @DELETE("api/admin/storage/files")
    suspend fun deleteCloudStorageFile(
        @Header("Authorization") bearerToken: String,
        @Query("key") r2Key: String
    ): Response<R2DeleteResponseDto>

    @DELETE("api/users/me")
    suspend fun deleteAccountAndData(
        @Header("Authorization") bearerToken: String
    ): Response<Unit>

    companion object {
        fun create(baseUrl: String): CloudflareApiService? {
            val normalized = baseUrl.trim().trimEnd('/')
            if (!normalized.startsWith("https://", ignoreCase = true)) return null

            val logging = HttpLoggingInterceptor().apply {
                level = HttpLoggingInterceptor.Level.BASIC
            }
            val client = OkHttpClient.Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(90, TimeUnit.SECONDS)
                .writeTimeout(90, TimeUnit.SECONDS)
                .addInterceptor(logging)
                .build()

            return Retrofit.Builder()
                .baseUrl("$normalized/")
                .client(client)
                .addConverterFactory(MoshiConverterFactory.create())
                .build()
                .create(CloudflareApiService::class.java)
        }
    }
}

