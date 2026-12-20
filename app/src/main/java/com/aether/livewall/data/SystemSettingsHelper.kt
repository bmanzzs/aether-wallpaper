package com.aether.livewall.data

import android.app.WallpaperManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import com.aether.livewall.service.AetherWallpaperService

object SystemSettingsHelper {

    fun isAetherActiveWallpaper(context: Context): Boolean =
        isAetherHomeActive(context) || isAetherLockActive(context)

    fun isAetherHomeActive(context: Context): Boolean {
        val wm = context.getSystemService(Context.WALLPAPER_SERVICE) as? WallpaperManager ?: return false
        val info = runCatching {
            if (Build.VERSION.SDK_INT >= 34) wm.getWallpaperInfo(WallpaperManager.FLAG_SYSTEM)
            else wm.wallpaperInfo
        }.getOrNull() ?: return false
        return info.packageName == context.packageName &&
            info.serviceName == AetherWallpaperService::class.java.name
    }

    fun isAetherLockActive(context: Context): Boolean {
        val wm = context.getSystemService(Context.WALLPAPER_SERVICE) as? WallpaperManager ?: return false
        if (Build.VERSION.SDK_INT < 34) {
            // Pre-API 34: Android only exposes the system/shared live wallpaper info.
            return isAetherHomeActive(context)
        }
        val lockInfo = runCatching { wm.getWallpaperInfo(WallpaperManager.FLAG_LOCK) }.getOrNull()
        if (lockInfo != null) {
            return lockInfo.packageName == context.packageName &&
                lockInfo.serviceName == AetherWallpaperService::class.java.name
        }
        // If a separate static lock wallpaper is set, getWallpaperId(FLAG_LOCK) >= 0.
        val separateLockId = runCatching { wm.getWallpaperId(WallpaperManager.FLAG_LOCK) }.getOrDefault(-1)
        if (separateLockId >= 0) return false
        return isAetherHomeActive(context)
    }

    fun isIgnoringBatteryOptimizations(context: Context): Boolean {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return true
        return pm.isIgnoringBatteryOptimizations(context.packageName)
    }

    fun isPowerSaveModeOn(context: Context): Boolean {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return false
        return pm.isPowerSaveMode
    }

    fun openLiveWallpaperPreview(context: Context): Boolean {
        val component = ComponentName(context, AetherWallpaperService::class.java)
        val direct = Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER).apply {
            putExtra(WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT, component)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return startSafe(context, direct) || openLiveWallpaperChooser(context)
    }

    fun openLiveWallpaperChooser(context: Context): Boolean {
        val chooser = Intent(WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return startSafe(context, chooser)
    }

    fun openBatteryOptimizationDirect(context: Context): Boolean {
        if (!isIgnoringBatteryOptimizations(context)) {
            val request = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                data = Uri.parse("package:${context.packageName}")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (startSafe(context, request)) return true
        }
        val list = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return startSafe(context, list) || openAppInfo(context)
    }

    fun openAppInfo(context: Context): Boolean {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", context.packageName, null)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return startSafe(context, intent)
    }

    fun openDisplaySettings(context: Context): Boolean {
        val intent = Intent(Settings.ACTION_DISPLAY_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return startSafe(context, intent)
    }

    fun openBatterySaverSettings(context: Context): Boolean {
        val intent = Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return startSafe(context, intent)
    }

    private fun startSafe(context: Context, intent: Intent): Boolean =
        runCatching {
            context.startActivity(intent)
            true
        }.getOrDefault(false)
}
