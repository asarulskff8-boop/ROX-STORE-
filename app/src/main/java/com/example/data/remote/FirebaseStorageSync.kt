package com.example.data.remote

import android.content.Context
import android.util.Log
import com.example.data.auth.isFirebaseConfigured
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.ConnectionPool
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.net.URLEncoder
import java.util.UUID
import java.util.concurrent.TimeUnit

class CloudQuotaExceededException(message: String) : IllegalStateException(message)

class FirebaseStorageSync(private val context: Context) {

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .protocols(listOf(Protocol.HTTP_2, Protocol.HTTP_1_1))
            .connectionPool(ConnectionPool(6, 2, TimeUnit.MINUTES))
            .connectTimeout(15, TimeUnit.SECONDS)
            .writeTimeout(60, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .callTimeout(120, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    private fun candidateBuckets(): List<String> {
        if (!isFirebaseConfigured(context)) return emptyList()
        val opts = runCatching { FirebaseApp.getInstance().options }.getOrNull() ?: return emptyList()
        val configured = opts.storageBucket?.trim()?.takeIf { it.isNotBlank() }
        val projectId = opts.projectId?.trim()?.takeIf { it.isNotBlank() }
        return listOfNotNull(
            configured,
            projectId?.let { "$it.firebasestorage.app" },
            projectId?.let { "$it.appspot.com" }
        ).distinct()
    }

    private suspend fun getIdToken(): String? {
        if (!isFirebaseConfigured(context)) return null
        return withTimeoutOrNull(8_000L) {
            runCatching { Firebase.auth.currentUser?.getIdToken(false)?.await()?.token }.getOrNull()
        }
    }

    /**
     * Attempts to upload [file] to Firebase Storage using the Google Resumable Upload protocol.
     * Returns the permanent HTTPS download URL on success, or `null` if Firebase Storage
     * is not yet enabled on the project (e.g. HTTP 404 bucket not found) so the caller can fall back.
     */
    suspend fun uploadFileResumable(
        objectPath: String,
        contentType: String,
        file: File,
        isPaused: () -> Boolean = { false },
        isCancelled: () -> Boolean = { false },
        onProgress: (uploadedBytes: Long, totalBytes: Long, part: Int, totalParts: Int) -> Unit = { _, _, _, _ -> }
    ): String? {
        if (!file.exists() || file.length() <= 0L) return null
        val buckets = candidateBuckets()
        if (buckets.isEmpty()) return null
        val token = getIdToken() ?: return null

        val encodedName = URLEncoder.encode(objectPath, "UTF-8").replace("+", "%20")
        val downloadToken = UUID.randomUUID().toString()
        val totalBytes = file.length().coerceAtLeast(1L)
        val chunkSize = 1024 * 1024 // 1 MB per resumable chunk
        val totalParts = ((totalBytes + chunkSize - 1) / chunkSize).toInt().coerceAtLeast(1)

        var chosenBucket: String? = null
        var uploadUrl: String? = null

        val startPayload = JSONObject().apply {
            put("name", objectPath)
            put("contentType", contentType)
            put("metadata", JSONObject().put("firebaseStorageDownloadTokens", downloadToken))
        }.toString()

        for (bucket in buckets) {
            val initUrl = "https://firebasestorage.googleapis.com/v0/b/$bucket/o?uploadType=resumable&name=$encodedName"
            val initReq = Request.Builder()
                .url(initUrl)
                .post(startPayload.toRequestBody("application/json; charset=UTF-8".toMediaType()))
                .header("Authorization", "Firebase $token")
                .header("X-Goog-Upload-Protocol", "resumable")
                .header("X-Goog-Upload-Command", "start")
                .header("X-Goog-Upload-Header-Content-Length", totalBytes.toString())
                .header("X-Goog-Upload-Header-Content-Type", contentType)
                .build()

            val started = runCatching {
                client.newCall(initReq).execute().use { resp ->
                    if (resp.isSuccessful) {
                        resp.header("X-Goog-Upload-URL")
                    } else {
                        Log.i(TAG, "Storage bucket $bucket unavailable (HTTP ${resp.code})")
                        null
                    }
                }
            }.getOrNull()

            if (!started.isNullOrBlank()) {
                chosenBucket = bucket
                uploadUrl = started
                break
            }
        }

        if (chosenBucket == null || uploadUrl == null) {
            return null
        }

        var offset = 0L
        var part = 0
        FileInputStream(file).use { input ->
            val buf = ByteArray(chunkSize)
            while (offset < totalBytes) {
                while (isPaused()) {
                    if (isCancelled()) throw CancellationException("Upload cancelled")
                    delay(200)
                }
                if (isCancelled()) throw CancellationException("Upload cancelled")

                var filled = 0
                while (filled < buf.size) {
                    val read = input.read(buf, filled, buf.size - filled)
                    if (read <= 0) break
                    filled += read
                }
                if (filled <= 0) break

                val isLast = offset + filled >= totalBytes
                val command = if (isLast) "upload, finalize" else "upload"
                val chunkBytes = if (filled == buf.size) buf else buf.copyOf(filled)

                var committed = false
                var lastErr: Exception? = null
                for (attempt in 1..4) {
                    try {
                        val req = Request.Builder()
                            .url(uploadUrl)
                            .put(chunkBytes.toRequestBody(contentType.toMediaType()))
                            .header("X-Goog-Upload-Offset", offset.toString())
                            .header("X-Goog-Upload-Command", command)
                            .build()
                        client.newCall(req).execute().use { resp ->
                            if (resp.isSuccessful) {
                                committed = true
                                return@use
                            }
                            val errText = resp.body?.string().orEmpty()
                            if (resp.code in listOf(408, 500, 502, 503, 504) && attempt < 4) {
                                throw IllegalStateException("Transient Storage HTTP ${resp.code}")
                            }
                            throw IllegalStateException("Storage upload failed (HTTP ${resp.code}): ${errText.take(180)}")
                        }
                        if (committed) break
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        lastErr = e
                        if (attempt >= 4) throw e
                        delay(450L * attempt)
                    }
                }
                if (!committed) throw (lastErr ?: IllegalStateException("Storage chunk upload failed"))

                offset += filled
                part++
                onProgress(offset.coerceAtMost(totalBytes), totalBytes, part.coerceAtMost(totalParts), totalParts)
            }
        }

        return "https://firebasestorage.googleapis.com/v0/b/$chosenBucket/o/$encodedName?alt=media&token=$downloadToken"
    }

    suspend fun uploadSmallBytes(
        objectPath: String,
        contentType: String,
        bytes: ByteArray
    ): String? {
        if (bytes.isEmpty()) return null
        val buckets = candidateBuckets()
        if (buckets.isEmpty()) return null
        val token = getIdToken() ?: return null
        val encodedName = URLEncoder.encode(objectPath, "UTF-8").replace("+", "%20")

        for (bucket in buckets) {
            val url = "https://firebasestorage.googleapis.com/v0/b/$bucket/o?uploadType=media&name=$encodedName"
            val req = Request.Builder()
                .url(url)
                .post(bytes.toRequestBody(contentType.toMediaType()))
                .header("Authorization", "Firebase $token")
                .build()
            val downloadUrl = runCatching {
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use null
                    val bodyJson = JSONObject(resp.body?.string().orEmpty())
                    val dlTokens = bodyJson.optString("downloadTokens")
                        .split(",")
                        .firstOrNull { it.isNotBlank() }
                    if (!dlTokens.isNullOrBlank()) {
                        "https://firebasestorage.googleapis.com/v0/b/$bucket/o/$encodedName?alt=media&token=$dlTokens"
                    } else {
                        "https://firebasestorage.googleapis.com/v0/b/$bucket/o/$encodedName?alt=media"
                    }
                }
            }.getOrNull()
            if (!downloadUrl.isNullOrBlank()) return downloadUrl
        }
        return null
    }

    companion object {
        private const val TAG = "FirebaseStorageSync"
    }
}
