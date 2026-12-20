package com.example.core

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import com.example.data.local.ModelCatalogDefaults

enum class RamTier(
    val code: String,
    val label: String,
    val rangeLabel: String,
    val recommendedLlmId: String,
    val estimatedTotalMb: Int,
) {
    LITE_4GB(
        code = "LITE_4GB",
        label = "4 GB Lite Pack",
        rangeLabel = "≤ 4.8 GB RAM",
        recommendedLlmId = ModelCatalogDefaults.ID_LLM_SMOLLM2,
        estimatedTotalMb = 373,
    ),
    BALANCED_6GB(
        code = "BALANCED_6GB",
        label = "6 GB Balanced Pack",
        rangeLabel = "4.9 – 6.8 GB RAM",
        recommendedLlmId = ModelCatalogDefaults.ID_LLM_QWEN_LITE,
        estimatedTotalMb = 412,
    ),
    PRO_8GB(
        code = "PRO_8GB",
        label = "8 GB+ Pro Pack",
        rangeLabel = "≥ 6.9 GB RAM",
        recommendedLlmId = ModelCatalogDefaults.ID_LLM_QWEN_PRO,
        estimatedTotalMb = 487,
    ),
}

data class DeviceHardwareSnapshot(
    val totalRamGb: Double = 4.0,
    val availableRamGb: Double = 2.0,
    val isLowMemory: Boolean = false,
    val freeStorageMb: Long = 2048L,
    val totalStorageMb: Long = 32768L,
    val batteryPercent: Int = 100,
    val isCharging: Boolean = false,
    val deviceModel: String = Build.MODEL ?: "Android",
    val sdkInt: Int = Build.VERSION.SDK_INT,
    val recommendedTier: RamTier = RamTier.LITE_4GB,
)

class DeviceProfiler(private val context: Context) {

    fun snapshot(): DeviceHardwareSnapshot {
        val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        activityManager?.getMemoryInfo(memInfo)

        val totalRamGb = if (memInfo.totalMem > 0L) {
            memInfo.totalMem / (1024.0 * 1024.0 * 1024.0)
        } else {
            4.0
        }
        val availRamGb = if (memInfo.availMem > 0L) {
            memInfo.availMem / (1024.0 * 1024.0 * 1024.0)
        } else {
            1.5
        }

        val recommendedTier = when {
            totalRamGb >= 6.9 -> RamTier.PRO_8GB
            totalRamGb >= 4.9 -> RamTier.BALANCED_6GB
            else -> RamTier.LITE_4GB
        }

        val (freeMb, totalMb) = readInternalStorageMb()
        val (batteryPct, charging) = readBatteryStatus()

        return DeviceHardwareSnapshot(
            totalRamGb = totalRamGb,
            availableRamGb = availRamGb,
            isLowMemory = memInfo.lowMemory,
            freeStorageMb = freeMb,
            totalStorageMb = totalMb,
            batteryPercent = batteryPct,
            isCharging = charging,
            deviceModel = "${Build.MANUFACTURER?.replaceFirstChar { it.uppercase() } ?: ""} ${Build.MODEL ?: "Android"}".trim(),
            sdkInt = Build.VERSION.SDK_INT,
            recommendedTier = recommendedTier,
        )
    }

    private fun readInternalStorageMb(): Pair<Long, Long> {
        return runCatching {
            val stat = StatFs(Environment.getDataDirectory().path)
            val freeMb = (stat.availableBlocksLong * stat.blockSizeLong) / (1024L * 1024L)
            val totalMb = (stat.blockCountLong * stat.blockSizeLong) / (1024L * 1024L)
            freeMb to totalMb
        }.getOrDefault(0L to 0L)
    }

    private fun readBatteryStatus(): Pair<Int, Boolean> {
        return runCatching {
            val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
            val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
            val pct = if (level >= 0 && scale > 0) ((level * 100f) / scale).toInt().coerceIn(0, 100) else 100
            val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
            pct to charging
        }.getOrDefault(100 to false)
    }
}
