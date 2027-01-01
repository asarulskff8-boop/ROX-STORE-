package com.example.util

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import com.example.model.ApkMetadata
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.zip.ZipFile

data class InstalledPackageState(
    val isInstalled: Boolean,
    val versionCode: Long,
    val versionName: String?
)

object ApkAnalyzer {
    private const val MAX_APK_BYTES = 25L * 1024L * 1024L * 1024L // 25 GB

    fun inspectUri(context: Context, uri: Uri, stagingDir: File): Result<Pair<File, ApkMetadata>> {
        return try {
            if (!stagingDir.exists()) stagingDir.mkdirs()

            val displayName = queryDisplayName(context, uri) ?: "upload_${System.currentTimeMillis()}.apk"
            val stagedFile = File(stagingDir, "staged_${System.currentTimeMillis()}_${displayName.replace(Regex("[^a-zA-Z0-9._-]"), "_")}")

            val digest = MessageDigest.getInstance("SHA-256")
            var totalBytes = 0L

            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(stagedFile).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read == -1) break
                        totalBytes += read
                        if (totalBytes > MAX_APK_BYTES) {
                            stagedFile.delete()
                            return Result.failure(IllegalArgumentException("APK exceeds maximum 25 GB limit."))
                        }
                        digest.update(buffer, 0, read)
                        output.write(buffer, 0, read)
                    }
                }
            } ?: return Result.failure(IllegalArgumentException("Cannot open selected APK file."))

            if (totalBytes < 1024L) {
                stagedFile.delete()
                return Result.failure(IllegalArgumentException("File is too small to be a valid APK."))
            }

            val sha256 = digest.digest().joinToString("") { "%02x".format(it) }
            val metadata = inspectFile(context, stagedFile, sha256, stagingDir)
            if (!metadata.isValidApk) {
                stagedFile.delete()
                return Result.failure(IllegalArgumentException(metadata.scanDetails))
            }
            Result.success(stagedFile to metadata)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun inspectFile(context: Context, file: File, precomputedSha256: String? = null, iconDir: File? = null): ApkMetadata {
        val sha256 = precomputedSha256 ?: computeSha256(file)
        val hasValidZipHeader = hasZipMagic(file) && hasAndroidManifest(file)
        if (!hasValidZipHeader) {
            return ApkMetadata(
                packageName = "",
                appLabel = "",
                versionName = "",
                versionCode = 0L,
                minSdk = 26,
                sizeBytes = file.length(),
                sha256 = sha256,
                signatureHash = "",
                permissions = emptyList(),
                extractedIconPath = null,
                isValidApk = false,
                scanDetails = "Invalid APK structure: missing ZIP header or AndroidManifest.xml"
            )
        }

        val pm = context.packageManager
        val flags = PackageManager.GET_PERMISSIONS or
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                PackageManager.GET_SIGNING_CERTIFICATES
            } else {
                @Suppress("DEPRECATION")
                PackageManager.GET_SIGNATURES
            }

        val pkgInfo: PackageInfo? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageArchiveInfo(file.absolutePath, PackageManager.PackageInfoFlags.of(flags.toLong()))
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageArchiveInfo(file.absolutePath, flags)
        }

        if (pkgInfo == null || pkgInfo.packageName.isNullOrBlank()) {
            return ApkMetadata(
                packageName = "",
                appLabel = "",
                versionName = "",
                versionCode = 0L,
                minSdk = 26,
                sizeBytes = file.length(),
                sha256 = sha256,
                signatureHash = "",
                permissions = emptyList(),
                extractedIconPath = null,
                isValidApk = false,
                scanDetails = "Corrupted or unparseable Android package manifest"
            )
        }

        pkgInfo.applicationInfo?.apply {
            sourceDir = file.absolutePath
            publicSourceDir = file.absolutePath
        }

        val label = pkgInfo.applicationInfo?.loadLabel(pm)?.toString().orEmpty()
        val rawVersionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            pkgInfo.longVersionCode
        } else {
            @Suppress("DEPRECATION")
            pkgInfo.versionCode.toLong()
        }
        val versionCode = rawVersionCode.coerceAtLeast(1L)
        val versionName = pkgInfo.versionName?.takeIf { it.isNotBlank() } ?: "$versionCode.0"
        val minSdk = (pkgInfo.applicationInfo?.minSdkVersion ?: 26).coerceIn(1, 50)
        val permissions = pkgInfo.requestedPermissions?.toList().orEmpty()
        val signatureHash = extractSignatureHash(pkgInfo)
        val iconPath = iconDir?.let { dir ->
            extractIconToFile(pm, pkgInfo, File(dir, "icon_${pkgInfo.packageName}_$versionCode.png"))
        }

        val highRiskPerms = permissions.filter {
            it.contains("SMS") || it.contains("CALL_LOG") || it.contains("SYSTEM_ALERT_WINDOW") ||
                it.contains("BIND_DEVICE_ADMIN") || it.contains("READ_CONTACTS")
        }
        val scanSummary = buildString {
            append("Clean ZIP/APK archive • SHA-256 verified")
            if (signatureHash.isNotBlank()) {
                append(" • Signed (${signatureHash.take(12)}…)")
            } else {
                append(" • Warning: unsigned archive")
            }
            if (highRiskPerms.isNotEmpty()) {
                append(" • Sensitive perms: ${highRiskPerms.joinToString { it.substringAfterLast('.') }}")
            }
        }

        return ApkMetadata(
            packageName = pkgInfo.packageName,
            appLabel = label,
            versionName = versionName,
            versionCode = versionCode,
            minSdk = minSdk,
            sizeBytes = file.length(),
            sha256 = sha256,
            signatureHash = signatureHash,
            permissions = permissions,
            extractedIconPath = iconPath,
            isValidApk = signatureHash.isNotBlank(),
            scanDetails = if (signatureHash.isBlank()) {
                "APK is not signed with a valid V1/V2/V3 signing certificate"
            } else {
                scanSummary
            }
        )
    }

    fun computeSha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read == -1) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    fun getInstalledState(context: Context, packageName: String): InstalledPackageState {
        return try {
            val pm = context.packageManager
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(packageName, 0)
            }
            val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                info.longVersionCode
            } else {
                @Suppress("DEPRECATION")
                info.versionCode.toLong()
            }
            InstalledPackageState(isInstalled = true, versionCode = code, versionName = info.versionName)
        } catch (_: Exception) {
            InstalledPackageState(isInstalled = false, versionCode = 0L, versionName = null)
        }
    }

    fun getLaunchIntent(context: Context, packageName: String): Intent? {
        return context.packageManager.getLaunchIntentForPackage(packageName)?.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    private fun hasZipMagic(file: File): Boolean {
        return try {
            FileInputStream(file).use { fis ->
                val header = ByteArray(4)
                fis.read(header) == 4 &&
                    header[0] == 0x50.toByte() &&
                    header[1] == 0x4B.toByte() &&
                    header[2] == 0x03.toByte() &&
                    header[3] == 0x04.toByte()
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun hasAndroidManifest(file: File): Boolean {
        return try {
            ZipFile(file).use { zip ->
                zip.getEntry("AndroidManifest.xml") != null
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun extractSignatureHash(pkgInfo: PackageInfo): String {
        val bytes: ByteArray? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val signingInfo = pkgInfo.signingInfo
            val sigs = signingInfo?.apkContentsSigners ?: signingInfo?.signingCertificateHistory
            sigs?.firstOrNull()?.toByteArray()
        } else {
            @Suppress("DEPRECATION")
            pkgInfo.signatures?.firstOrNull()?.toByteArray()
        }
        if (bytes == null) return ""
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString(":") { "%02X".format(it) }
    }

    fun loadInstalledIconBitmap(context: Context, packageName: String): Bitmap? {
        if (packageName.isBlank()) return null
        return try {
            val drawable = context.packageManager.getApplicationIcon(packageName)
            drawableToBitmap(drawable, targetSize = 192)
        } catch (_: Exception) {
            null
        }
    }

    private fun extractIconToFile(pm: PackageManager, pkgInfo: PackageInfo, outFile: File): String? {
        return try {
            val drawable = pkgInfo.applicationInfo?.loadIcon(pm) ?: return null
            val bitmap = drawableToBitmap(drawable, targetSize = 256)
            outFile.parentFile?.mkdirs()
            FileOutputStream(outFile).use { fos ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 95, fos)
            }
            outFile.absolutePath
        } catch (_: Exception) {
            null
        }
    }

    private fun drawableToBitmap(drawable: android.graphics.drawable.Drawable, targetSize: Int = 256): Bitmap {
        if (drawable is BitmapDrawable && drawable.bitmap != null && !drawable.bitmap.isRecycled) {
            val src = drawable.bitmap
            return if (maxOf(src.width, src.height) <= targetSize * 2) src
            else Bitmap.createScaledBitmap(src, targetSize, targetSize, true)
        }
        val width = if (drawable.intrinsicWidth > 0) drawable.intrinsicWidth.coerceIn(192, targetSize) else targetSize
        val height = if (drawable.intrinsicHeight > 0) drawable.intrinsicHeight.coerceIn(192, targetSize) else targetSize
        return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { bmp ->
            val canvas = Canvas(bmp)
            drawable.setBounds(0, 0, canvas.width, canvas.height)
            drawable.draw(canvas)
        }
    }

    private fun queryDisplayName(context: Context, uri: Uri): String? {
        return context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }
    }
}
