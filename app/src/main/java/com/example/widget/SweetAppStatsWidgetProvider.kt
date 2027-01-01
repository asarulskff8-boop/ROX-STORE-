package com.example.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.widget.RemoteViews
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.example.MainActivity
import com.example.R
import com.example.model.AdminDashboardStats
import com.example.util.StoreText

class SweetAppStatsWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        appWidgetIds.forEach { appWidgetId ->
            updateSingleWidget(context, appWidgetManager, appWidgetId)
        }
    }

    companion object {
        fun updateAllWidgets(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val component = ComponentName(context, SweetAppStatsWidgetProvider::class.java)
            val ids = manager.getAppWidgetIds(component)
            ids.forEach { id -> updateSingleWidget(context, manager, id) }
        }

        private fun updateSingleWidget(
            context: Context,
            manager: AppWidgetManager,
            appWidgetId: Int
        ) {
            val snap = AdminStatsWidgetUpdater.readSnapshot(context)
            val views = RemoteViews(context.packageName, R.layout.widget_sweet_admin_stats).apply {
                setTextViewText(R.id.widget_total_users, StoreText.formatCount(snap.totalUsers.toLong()))
                setTextViewText(R.id.widget_total_downloads, StoreText.formatCount(snap.totalDownloads))
                setTextViewText(
                    R.id.widget_apps_summary,
                    "Apps: ${snap.totalApps} • Pending: ${snap.pendingApps}"
                )
                val openAdminIntent = Intent(context, MainActivity::class.java).apply {
                    action = Intent.ACTION_VIEW
                    putExtra(AdminStatsWidgetUpdater.EXTRA_OPEN_ROUTE, AdminStatsWidgetUpdater.ROUTE_ADMIN)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                }
                val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                val pendingIntent = PendingIntent.getActivity(context, 4201, openAdminIntent, flags)
                setOnClickPendingIntent(R.id.widget_root, pendingIntent)
            }
            manager.updateAppWidget(appWidgetId, views)
        }
    }
}

data class AdminWidgetSnapshot(
    val totalUsers: Int = 0,
    val totalDownloads: Long = 0L,
    val totalApps: Int = 0,
    val pendingApps: Int = 0
)

object AdminStatsWidgetUpdater {
    const val PREFS_NAME = "sweetapp_admin_widget_prefs"
    const val EXTRA_OPEN_ROUTE = "extra_open_route"
    const val ROUTE_ADMIN = "admin_dashboard"

    fun syncAndRefresh(context: Context, stats: AdminDashboardStats) {
        saveSnapshot(
            context = context,
            snapshot = AdminWidgetSnapshot(
                totalUsers = stats.totalUsers,
                totalDownloads = stats.totalDownloads,
                totalApps = stats.totalApps,
                pendingApps = stats.pendingApps
            )
        )
        runCatching { SweetAppStatsWidgetProvider.updateAllWidgets(context) }
    }

    fun saveSnapshot(context: Context, snapshot: AdminWidgetSnapshot) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putInt("total_users", snapshot.totalUsers)
            .putLong("total_downloads", snapshot.totalDownloads)
            .putInt("total_apps", snapshot.totalApps)
            .putInt("pending_apps", snapshot.pendingApps)
            .apply()
    }

    fun readSnapshot(context: Context): AdminWidgetSnapshot {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return AdminWidgetSnapshot(
            totalUsers = prefs.getInt("total_users", 0),
            totalDownloads = prefs.getLong("total_downloads", 0L),
            totalApps = prefs.getInt("total_apps", 0),
            pendingApps = prefs.getInt("pending_apps", 0)
        )
    }

    fun requestPinAdminStatsWidget(context: Context): Boolean {
        val manager = AppWidgetManager.getInstance(context)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && manager.isRequestPinAppWidgetSupported) {
            val provider = ComponentName(context, SweetAppStatsWidgetProvider::class.java)
            if (manager.requestPinAppWidget(provider, null, null)) {
                return true
            }
        }
        return pinAdminQuickShortcut(context)
    }

    fun pinAdminQuickShortcut(context: Context): Boolean {
        if (!ShortcutManagerCompat.isRequestPinShortcutSupported(context)) return false
        val snap = readSnapshot(context)
        val launchIntent = Intent(context, MainActivity::class.java).apply {
            action = Intent.ACTION_VIEW
            putExtra(EXTRA_OPEN_ROUTE, ROUTE_ADMIN)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        val shortcut = ShortcutInfoCompat.Builder(context, "roxstore_admin_live_shortcut")
            .setShortLabel("ROX Admin")
            .setLongLabel("ROX (${snap.totalUsers} Users • ${snap.totalDownloads} DL)")
            .setIcon(IconCompat.createWithResource(context, R.mipmap.ic_launcher))
            .setIntent(launchIntent)
            .build()
        return ShortcutManagerCompat.requestPinShortcut(context, shortcut, null)
    }
}
