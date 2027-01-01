package com.example.util

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileInputStream

sealed interface InstallLaunchResult {
    data object LaunchedInstaller : InstallLaunchResult
    data object NeedsUnknownSourcesPermission : InstallLaunchResult
    data class VerificationFailed(val reason: String) : InstallLaunchResult
}

object ApkInstaller {
    fun canInstallUnknownApps(context: Context): Boolean {
        return context.packageManager.canRequestPackageInstalls()
    }

    fun openUnknownSourcesSettings(context: Context) {
        val intent = Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${context.packageName}")
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    fun launchUninstall(context: Context, packageName: String): Boolean {
        if (packageName.isBlank()) return false
        val uninstallIntent = Intent(Intent.ACTION_DELETE, Uri.parse("package:$packageName")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(uninstallIntent)
            true
        }.getOrDefault(false)
    }

    fun verifyAndLaunchInstaller(
        context: Context,
        apkFile: File,
        expectedSha256: String
    ): InstallLaunchResult {
        if (!apkFile.exists()) {
            return InstallLaunchResult.VerificationFailed("Downloaded APK file not found.")
        }
        val actualSha256 = ApkAnalyzer.computeSha256(apkFile)
        if (!actualSha256.equals(expectedSha256, ignoreCase = true)) {
            return InstallLaunchResult.VerificationFailed(
                "SHA-256 mismatch! Expected ${expectedSha256.take(12)}…, got ${actualSha256.take(12)}…"
            )
        }
        if (!canInstallUnknownApps(context)) {
            return InstallLaunchResult.NeedsUnknownSourcesPermission
        }

        // Prefer Android PackageInstaller Session for streamlined Play Store confirmation sheet
        val sessionLaunched = runCatching {
            launchPackageInstallerSession(context, apkFile)
        }.getOrDefault(false)

        if (sessionLaunched) {
            return InstallLaunchResult.LaunchedInstaller
        }

        val contentUri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile
        )
        val installIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(contentUri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(installIntent)
        return InstallLaunchResult.LaunchedInstaller
    }

    private fun launchPackageInstallerSession(context: Context, apkFile: File): Boolean {
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setSize(apkFile.length())
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            }
        }
        val sessionId = installer.createSession(params)
        installer.openSession(sessionId).use { session ->
            FileInputStream(apkFile).use { input ->
                session.openWrite("base.apk", 0, apkFile.length()).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read == -1) break
                        output.write(buffer, 0, read)
                    }
                    session.fsync(output)
                }
            }
            val callbackIntent = Intent(context, PackageInstallerStatusReceiver::class.java)
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
            val statusPendingIntent = PendingIntent.getBroadcast(context, sessionId, callbackIntent, flags)
            session.commit(statusPendingIntent.intentSender)
        }
        return true
    }
}
