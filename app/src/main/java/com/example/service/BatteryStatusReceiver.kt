package com.example.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager

class BatteryStatusReceiver(
    private val lowBatteryThresholdPercent: Int = 15,
    private val onBatterySpokenMessage: (String) -> Unit
) : BroadcastReceiver() {

    private var lastAnnouncedLowPercent: Int? = null
    private var lastLowAlertTimestampMs: Long = 0L

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return

        when (action) {
            Intent.ACTION_POWER_CONNECTED -> {
                lastAnnouncedLowPercent = null
                onBatterySpokenMessage("ቻርጀር ተሰክቷል። ባትሪው በመሙላት ላይ ነው።")
            }

            Intent.ACTION_POWER_DISCONNECTED -> {
                onBatterySpokenMessage("ቻርጀር ተነቅሏል።")
            }

            Intent.ACTION_BATTERY_LOW -> {
                val percent = readCurrentBatteryPercent(context)
                announceLowBatteryIfNeeded(percent, isCharging = isCurrentlyCharging(context))
            }

            Intent.ACTION_BATTERY_CHANGED -> {
                val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
                val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
                val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
                val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                    status == BatteryManager.BATTERY_STATUS_FULL

                if (level >= 0 && scale > 0) {
                    val percent = (level * 100) / scale
                    if (isCharging) {
                        lastAnnouncedLowPercent = null
                        return
                    }

                    if (percent <= lowBatteryThresholdPercent) {
                        announceLowBatteryIfNeeded(percent, isCharging = false)
                    }
                }
            }
        }
    }

    private fun announceLowBatteryIfNeeded(percent: Int?, isCharging: Boolean) {
        if (isCharging) return
        val currentPercent = percent ?: return
        val now = System.currentTimeMillis()

        val cooldownElapsed = (now - lastLowAlertTimestampMs) >= COOLDOWN_MS
        val droppedFurther = lastAnnouncedLowPercent == null ||
            (lastAnnouncedLowPercent!! - currentPercent) >= 5

        if (cooldownElapsed || droppedFurther) {
            lastAnnouncedLowPercent = currentPercent
            lastLowAlertTimestampMs = now
            onBatterySpokenMessage("ማስጠንቀቂያ፡ የባትሪ መጠን $currentPercent በመቶ ብቻ ነው። እባክዎን ስልኩን ይሙሉ።")
        }
    }

    private fun readCurrentBatteryPercent(context: Context): Int? {
        val sticky = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = sticky?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = sticky?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        return if (level >= 0 && scale > 0) (level * 100) / scale else null
    }

    private fun isCurrentlyCharging(context: Context): Boolean {
        val sticky = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val status = sticky?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        return status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL
    }

    companion object {
        private const val COOLDOWN_MS = 5 * 60 * 1000L

        fun createIntentFilter(): IntentFilter = IntentFilter().apply {
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_POWER_DISCONNECTED)
            addAction(Intent.ACTION_BATTERY_LOW)
            addAction(Intent.ACTION_BATTERY_CHANGED)
        }
    }
}
