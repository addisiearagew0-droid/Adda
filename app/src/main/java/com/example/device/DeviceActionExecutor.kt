package com.example.device

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.os.Build
import android.provider.ContactsContract
import android.provider.Settings
import android.provider.Telephony
import android.telephony.SmsManager
import androidx.core.content.ContextCompat
import com.example.data.AssistantPreferencesManager
import com.example.model.AppCandidate
import com.example.model.ContactCandidate
import com.example.nlp.AmharicFuzzyContactMatcher
import com.example.util.AmharicDateTimeFormatter
import java.util.Locale

class DeviceActionExecutor(private val context: Context) {

    private val prefsManager = AssistantPreferencesManager(context)
    private val fuzzyMatcher = AmharicFuzzyContactMatcher()
    private var flashlightCameraId: String? = null

    fun hasPermission(permission: String): Boolean {
        return ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
    }

    fun getCurrentTimeMessage(): String {
        return AmharicDateTimeFormatter.formatNaturalTime(mode = prefsManager.getClockFormatMode())
    }

    fun getCurrentDateMessage(): String {
        return AmharicDateTimeFormatter.formatNaturalDate()
    }

    fun getBatteryMessage(): String {
        val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL
        val percent = if (level >= 0 && scale > 0) (level * 100) / scale else -1
        return if (percent >= 0) {
            val chargingSuffix = if (isCharging) " (ቻርጅ እየሆነ ነው)" else ""
            "የባትሪው መጠን $percent በመቶ ነው$chargingSuffix።"
        } else {
            "የባትሪውን ሁኔታ ማወቅ አልተቻለም።"
        }
    }

    fun getWifiStatusMessage(): String {
        val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        return if (wifiManager?.isWifiEnabled == true) {
            "ዋይፋይ ክፍት ነው።"
        } else {
            "ዋይፋይ ተዘግቷል።"
        }
    }

    fun openWifiSettings(): String {
        return try {
            val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                Intent(Settings.Panel.ACTION_WIFI)
            } else {
                Intent(Settings.ACTION_WIFI_SETTINGS)
            }.apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            "የዋይፋይ ቅንብርን እየከፈትኩ ነው።"
        } catch (e: Exception) {
            "የዋይፋይ ቅንብርን መክፈት አልተቻለም።"
        }
    }

    fun setFlashlightEnabled(enabled: Boolean): String {
        return try {
            val cameraManager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
            val camId = flashlightCameraId ?: cameraManager.cameraIdList.firstOrNull { id ->
                val chars = cameraManager.getCameraCharacteristics(id)
                val hasFlash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
                val lensFacing = chars.get(CameraCharacteristics.LENS_FACING)
                hasFlash && lensFacing == CameraCharacteristics.LENS_FACING_BACK
            }

            if (camId == null) {
                "በዚህ ስልክ ላይ ፍላሽ ላይት አልተገኘም።"
            } else {
                flashlightCameraId = camId
                cameraManager.setTorchMode(camId, enabled)
                if (enabled) "ፍላሽ ላይት በርቷል።" else "ፍላሽ ላይት ጠፍቷል።"
            }
        } catch (e: Exception) {
            "ፍላሽ ላይትን መቆጣጠር አልተቻለም።"
        }
    }

    fun adjustMediaVolume(increase: Boolean): String {
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val direction = if (increase) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER
        audioManager.adjustStreamVolume(
            AudioManager.STREAM_MUSIC,
            direction,
            AudioManager.FLAG_SHOW_UI
        )
        val current = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
        val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val percent = (current * 100) / max
        return if (increase) {
            "ድምጽ ተጨምሯል። አሁን $percent በመቶ ነው።"
        } else {
            "ድምጽ ተቀንሷል። አሁን $percent በመቶ ነው።"
        }
    }

    @SuppressLint("Range")
    fun findMatchingContacts(nameQuery: String, limit: Int = 5): List<ContactCandidate> {
        val cleanQuery = nameQuery.trim()
        if (cleanQuery.isEmpty()) return emptyList()

        if (cleanQuery.all { it.isDigit() || it == '+' || it == ' ' || it == '-' }) {
            val normalizedNumber = cleanQuery.filter { it.isDigit() || it == '+' }
            return listOf(ContactCandidate(displayName = normalizedNumber, phoneNumber = normalizedNumber))
        }

        if (!hasPermission(Manifest.permission.READ_CONTACTS)) {
            return emptyList()
        }

        val allContacts = mutableListOf<ContactCandidate>()
        val seenNumbers = mutableSetOf<String>()

        val cursor = context.contentResolver.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            arrayOf(
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                ContactsContract.CommonDataKinds.Phone.NUMBER
            ),
            null,
            null,
            "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} ASC"
        )

        cursor?.use {
            while (it.moveToNext()) {
                val name = it.getString(it.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME))
                    ?.trim().orEmpty()
                val rawNumber = it.getString(it.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER))
                    ?.trim().orEmpty()
                val cleanNumber = rawNumber.filter { ch -> ch.isDigit() || ch == '+' }

                if (name.isNotEmpty() && cleanNumber.isNotEmpty() && seenNumbers.add(cleanNumber)) {
                    allContacts.add(ContactCandidate(displayName = name, phoneNumber = cleanNumber))
                }
            }
        }

        return fuzzyMatcher.rankAndFilter(
            query = cleanQuery,
            candidates = allContacts,
            minScoreThreshold = 0.55,
            limit = limit
        )
    }

    fun findMatchingApps(rawQuery: String, limit: Int = 5): List<AppCandidate> {
        val cleanQuery = rawQuery.trim().lowercase(Locale.ROOT)
        if (cleanQuery.isEmpty()) return emptyList()

        val normalizedTarget = mapAmharicAppAlias(cleanQuery)
        val pm = context.packageManager

        val mainIntent = Intent(Intent.ACTION_MAIN, null).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }

        val resolveInfos = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(mainIntent, PackageManager.ResolveInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(mainIntent, 0)
        }

        val installedApps = resolveInfos.mapNotNull { info ->
            val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
            val label = info.loadLabel(pm)?.toString()?.trim().orEmpty()
            if (label.isNotEmpty()) AppCandidate(label = label, packageName = pkg) else null
        }.distinctBy { it.packageName }

        val directMatches = installedApps.filter { app ->
            val appLabelLower = app.label.lowercase(Locale.ROOT)
            val pkgLower = app.packageName.lowercase(Locale.ROOT)
            appLabelLower.contains(normalizedTarget) ||
                normalizedTarget.contains(appLabelLower) ||
                pkgLower.contains(normalizedTarget) ||
                appLabelLower.contains(cleanQuery)
        }

        if (directMatches.isNotEmpty()) {
            return directMatches.take(limit)
        }

        val queryTokens = cleanQuery.split(" ").filter { it.length >= 2 }
        return installedApps.filter { app ->
            val appLabelLower = app.label.lowercase(Locale.ROOT)
            queryTokens.any { token -> appLabelLower.contains(token) }
        }.take(limit)
    }

    fun launchCandidateApp(app: AppCandidate): String {
        val launchIntent = context.packageManager.getLaunchIntentForPackage(app.packageName)
        return if (launchIntent != null) {
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(launchIntent)
            "${app.label}ን እየከፈትኩ ነው።"
        } else {
            "${app.label}ን መክፈት አልተቻለም።"
        }
    }

    fun placeCall(phoneNumber: String): Boolean {
        return try {
            val action = if (hasPermission(Manifest.permission.CALL_PHONE)) {
                Intent.ACTION_CALL
            } else {
                Intent.ACTION_DIAL
            }
            val intent = Intent(action).apply {
                data = Uri.parse("tel:$phoneNumber")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        } catch (e: Exception) {
            false
        }
    }

    fun sendSms(phoneNumber: String, message: String): Boolean {
        if (!hasPermission(Manifest.permission.SEND_SMS)) return false
        return try {
            val smsManager = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                context.getSystemService(SmsManager::class.java)
            } else {
                @Suppress("DEPRECATION")
                SmsManager.getDefault()
            }
            smsManager.sendTextMessage(phoneNumber, null, message, null, null)
            true
        } catch (e: Exception) {
            false
        }
    }

    fun readLatestSms(): String {
        if (!hasPermission(Manifest.permission.READ_SMS)) {
            return "መልዕክቶችን ለማንበብ የኤስኤምኤስ ፍቃድ ያስፈልጋል።"
        }

        return try {
            val cursor = context.contentResolver.query(
                Telephony.Sms.Inbox.CONTENT_URI,
                arrayOf(Telephony.Sms.ADDRESS, Telephony.Sms.BODY),
                null,
                null,
                "${Telephony.Sms.DATE} DESC"
            )
            cursor?.use {
                if (it.moveToFirst()) {
                    val addressIdx = it.getColumnIndex(Telephony.Sms.ADDRESS)
                    val bodyIdx = it.getColumnIndex(Telephony.Sms.BODY)
                    val address = if (addressIdx >= 0) it.getString(addressIdx).orEmpty() else ""
                    val body = if (bodyIdx >= 0) it.getString(bodyIdx).orEmpty() else ""
                    val senderName = resolveContactName(address).ifEmpty { address.ifEmpty { "ያልታወቀ ላኪ" } }
                    "የመጨረሻው መልዕክት ከ $senderName ነው። መልዕክቱ፡ $body"
                } else {
                    "የገባ አጭር መልዕክት አልተገኘም።"
                }
            } ?: "የገባ አጭር መልዕክት አልተገኘም።"
        } catch (e: Exception) {
            "መልዕክቱን ማንበብ አልተቻለም።"
        }
    }

    private fun resolveContactName(phoneNumber: String): String {
        if (phoneNumber.isBlank() || !hasPermission(Manifest.permission.READ_CONTACTS)) return ""
        return try {
            val lookupUri = Uri.withAppendedPath(
                ContactsContract.PhoneLookup.CONTENT_FILTER_URI,
                Uri.encode(phoneNumber)
            )
            context.contentResolver.query(
                lookupUri,
                arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    cursor.getString(0)?.trim().orEmpty()
                } else {
                    ""
                }
            }.orEmpty()
        } catch (_: Exception) {
            ""
        }
    }

    fun getDeveloperAndSupportMessage(): String {
        return "ይህን አፕ የሰራው አዲሴ አራጋው ነው። ለማበረታታት፡ " +
            "ቴሌብር 0942320888፣ " +
            "ሲቢኢ 1000282540634፣ " +
            "አቢሲኒያ 66833787 ናቸው።"
    }

    private fun mapAmharicAppAlias(query: String): String {
        return when {
            query.contains("ዋትስአፕ") || query.contains("ዋትሳፕ") || query.contains("whatsapp") -> "whatsapp"
            query.contains("ቴሌግራም") || query.contains("telegram") -> "telegram"
            query.contains("ዩቲዩብ") || query.contains("youtube") -> "youtube"
            query.contains("ክሮም") || query.contains("chrome") || query.contains("ብራውዘር") -> "chrome"
            query.contains("ካሜራ") || query.contains("camera") || query.contains("ፎቶ") -> "camera"
            query.contains("ጋለሪ") || query.contains("gallery") || query.contains("ምስል") -> "photos"
            query.contains("ሰዓት") || query.contains("አላርም") || query.contains("clock") -> "clock"
            query.contains("ቅንብር") || query.contains("settings") -> "settings"
            query.contains("ፌስቡክ") || query.contains("facebook") -> "facebook"
            query.contains("ቲክቶክ") || query.contains("tiktok") -> "tiktok"
            else -> query
        }
    }
}
