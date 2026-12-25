package app.vellum.launcher.util

import android.app.Activity
import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import kotlin.math.roundToInt

data class MemorySnapshot(
    val usedMb: Long,
    val totalMb: Long,
    val usedPercent: Int
) {
    val usedGbText: String get() = String.format("%.1f", usedMb / 1024f)
    val totalGbText: String get() = String.format("%.1f", totalMb / 1024f)
}

data class BatterySnapshot(
    val percent: Int,
    val tempC: Int
)

object SystemStats {

    fun readMemory(context: Context): MemorySnapshot {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val info = ActivityManager.MemoryInfo()
        am.getMemoryInfo(info)
        val totalMb = (info.totalMem / (1024L * 1024L)).coerceAtLeast(1L)
        val availMb = (info.availMem / (1024L * 1024L)).coerceIn(0L, totalMb)
        val usedMb = totalMb - availMb
        val pct = ((usedMb * 100f) / totalMb).roundToInt().coerceIn(0, 100)
        return MemorySnapshot(usedMb, totalMb, pct)
    }

    fun readBattery(context: Context): BatterySnapshot {
        val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val pct = if (level >= 0 && scale > 0) (level * 100) / scale else -1
        val rawTemp = intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0
        val tempC = (rawTemp / 10f).roundToInt()
        return BatterySnapshot(pct, tempC)
    }

    fun readRefreshRateHz(activity: Activity): Int {
        val display = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            activity.display
        } else {
            @Suppress("DEPRECATION")
            activity.windowManager.defaultDisplay
        }
        return display?.refreshRate?.roundToInt()?.coerceAtLeast(60) ?: 60
    }

    /**
     * Performs honest, safe Android-friendly cleanup:
     * 1. Asks ActivityManager to release idle cached background processes.
     * 2. Trims our own launcher's caches and hints GC.
     * Returns the actual observed MB freed (never fabricated).
     */
    fun performSafeTrim(context: Context, knownPackages: List<String>, onTrimSelf: () -> Unit): Long {
        val before = readMemory(context)
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val selfPkg = context.packageName

        for (pkg in knownPackages) {
            if (pkg == selfPkg) continue
            try {
                am.killBackgroundProcesses(pkg)
            } catch (_: Exception) {
                // Ignore protected system packages silently
            }
        }
        onTrimSelf()
        System.gc()

        val after = readMemory(context)
        return (before.usedMb - after.usedMb).coerceAtLeast(0L)
    }
}
