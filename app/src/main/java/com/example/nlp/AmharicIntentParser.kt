package com.example.nlp

import com.example.model.AppCandidate
import com.example.model.ContactCandidate
import com.example.model.VoiceCommand

class AmharicIntentParser {

    fun parse(input: String, isAwaitingConfirmation: Boolean = false): VoiceCommand {
        val text = input.trim()

        if (isAwaitingConfirmation) {
            return when {
                isAffirmative(text) -> VoiceCommand.ConfirmYes
                isNegative(text) -> VoiceCommand.ConfirmNo
                else -> VoiceCommand.Unknown(text)
            }
        }

        if (text.contains("ሰራው") || text.contains("አዘጋጅ") || text.contains("አበረታታ") ||
            text.contains("ድጋፍ") || text.contains("ቴሌብር") || text.contains("አካውንት")
        ) {
            return VoiceCommand.TellDeveloperAndSupport
        }

        if (text.contains("መወዝወዝ") || text.contains("ሸክ") || text.lowercase().contains("shake")) {
            return when {
                text.contains("አጥፋ") || text.contains("ዝጋ") || text.contains("አቁም") ->
                    VoiceCommand.ToggleShakeToWakeOff
                text.contains("አብራ") || text.contains("አንቃ") || text.contains("ክፈት") ->
                    VoiceCommand.ToggleShakeToWakeOn
                else -> VoiceCommand.Unknown(text)
            }
        }

        if (text.contains("ሰዓት አቆጣጠር") || text.contains("የሰዓት ቅርጸት")) {
            return when {
                text.contains("24") || text.contains("ሃያ አራት") ->
                    VoiceCommand.UseStandard24hClock
                else ->
                    VoiceCommand.UseEthiopianClock
            }
        }

        if (text.contains("ፍጥነት") || text.contains("ፍጥነቱን") || text.contains("ቀስ")) {
            return when {
                text.contains("ጨምር") || text.contains("ከፍ") || text.contains("በፍጥነት") ->
                    VoiceCommand.IncreaseSpeechRate
                text.contains("ቀንስ") || text.contains("ዝቅ") || text.contains("ቀስ") ->
                    VoiceCommand.DecreaseSpeechRate
                else -> VoiceCommand.Unknown(text)
            }
        }

        if (text.contains("ፍላሽ") || text.contains("መብራት") || text.contains("ቶርች")) {
            return when {
                text.contains("አጥፋ") || text.contains("ዝጋ") -> VoiceCommand.ToggleFlashlightOff
                text.contains("አብራ") || text.contains("ክፈት") -> VoiceCommand.ToggleFlashlightOn
                else -> VoiceCommand.Unknown(text)
            }
        }

        if (text.contains("ድምጽ") || text.contains("ቮልዩም")) {
            return when {
                text.contains("ጨምር") || text.contains("ከፍ") || text.contains("አብዛ") -> VoiceCommand.VolumeUp
                text.contains("ቀንስ") || text.contains("ዝቅ") || text.contains("አሳንስ") -> VoiceCommand.VolumeDown
                else -> VoiceCommand.Unknown(text)
            }
        }

        if (text.contains("ዋይፋይ") || text.lowercase().contains("wifi") || text.contains("ዋይ ፋይ")) {
            return when {
                text.contains("አብራ") || text.contains("አጥፋ") || text.contains("ቅንብር") || text.contains("ክፈት") ->
                    VoiceCommand.OpenWifiSettings
                else -> VoiceCommand.TellWifiStatus
            }
        }

        if (text.contains("መልዕክት") && (text.contains("አንብብ") || text.contains("ንገር") || text.contains("የገባ"))) {
            return VoiceCommand.ReadLatestSms
        }

        if (text.contains("ላክ") || text.contains("መልዕክት") || text.contains("ኤስኤምኤስ")) {
            val parsedSms = extractRecipientAndMessage(text)
            if (parsedSms != null) {
                return VoiceCommand.SendSms(
                    recipientQuery = parsedSms.first,
                    messageBody = parsedSms.second
                )
            }
        }

        if (text.contains("ክፈት") || text.contains("አስጀምር") || text.contains("ከፍት")) {
            val appName = text
                .replace("ክፈት", "")
                .replace("አስጀምር", "")
                .replace("ከፍት", "")
                .replace("እባክህ", "")
                .replace("እባክሽ", "")
                .replace("ልኝ", "")
                .trim()
            if (appName.isNotEmpty()) {
                return VoiceCommand.OpenApp(appName)
            }
        }

        if (text.contains("ደውል") || text.contains("ጥራ") || text.contains("ስልክ")) {
            val contact = text
                .replace("ደውልልኝ", "")
                .replace("ደውል", "")
                .replace("ጥራልኝ", "")
                .replace("ጥራ", "")
                .replace("በስልክ", "")
                .trim()
                .removePrefix("ለ")
                .trim()
            if (contact.isNotEmpty()) return VoiceCommand.CallContact(contact)
        }

        return when {
            text.contains("ቀን") || text.contains("ዛሬ ስንት") || text.contains("ወር") || text.contains("ዓመት") ->
                VoiceCommand.TellDate
            text.contains("ሰዓት") -> VoiceCommand.TellTime
            text.contains("ባትሪ") || text.contains("ቻርጅ") -> VoiceCommand.TellBattery
            text.contains("እርዳታ") || text.contains("ምን ማድረግ እችላለሁ") -> VoiceCommand.Help
            else -> VoiceCommand.Unknown(text)
        }
    }

    fun isCancel(input: String): Boolean {
        return isNegative(input.trim())
    }

    fun parseNumericSelectionIndex(input: String, candidateCount: Int): Int? {
        val text = input.trim().lowercase()
        val index = when {
            text.contains("አንድ") || text == "1" || text.contains("መጀመሪያ") -> 0
            text.contains("ሁለት") || text == "2" || text.contains("ሁለተኛ") -> 1
            text.contains("ሶስት") || text.contains("ሦስት") || text == "3" || text.contains("ሶስተኛ") -> 2
            text.contains("አራት") || text == "4" || text.contains("አራተኛ") -> 3
            text.contains("አምስት") || text == "5" || text.contains("አምስተኛ") -> 4
            else -> null
        }
        return if (index != null && index in 0 until candidateCount) index else null
    }

    fun parseContactSelectionIndex(input: String, candidates: List<ContactCandidate>): Int? {
        parseNumericSelectionIndex(input, candidates.size)?.let { return it }
        val text = input.trim().lowercase()
        val matched = candidates.indexOfFirst { contact ->
            val parts = contact.displayName.lowercase().split(" ").filter { it.length >= 2 }
            parts.any { part -> text.contains(part) } || text.contains(contact.displayName.lowercase())
        }
        return if (matched >= 0) matched else null
    }

    fun parseAppSelectionIndex(input: String, candidates: List<AppCandidate>): Int? {
        parseNumericSelectionIndex(input, candidates.size)?.let { return it }
        val text = input.trim().lowercase()
        val matchedIndex = candidates.indexOfFirst { app ->
            val labelParts = app.label.lowercase().split(" ", "-", "_").filter { it.length >= 2 }
            labelParts.any { part -> text.contains(part) } || text.contains(app.label.lowercase())
        }
        return if (matchedIndex >= 0) matchedIndex else null
    }

    private fun isAffirmative(text: String): Boolean {
        val yesKeywords = listOf("አዎ", "አዎን", "እሺ", "ላክ", "ልክ ነው", "አረጋግጥ", "በል")
        return yesKeywords.any { text.contains(it) }
    }

    private fun isNegative(text: String): Boolean {
        val noKeywords = listOf("አይደለም", "አይ", "ሰርዝ", "ተው", "አትላክ", "አቆም")
        return noKeywords.any { text.contains(it) }
    }

    private fun extractRecipientAndMessage(text: String): Pair<String, String>? {
        val cleaned = text.removePrefix("ለ").trim()

        val quoteRegex = Regex("[\"']([^\"']+)[\"']")
        val quoteMatch = quoteRegex.find(cleaned)
        if (quoteMatch != null) {
            val message = quoteMatch.groupValues[1].trim()
            val beforeQuote = cleaned.substring(0, quoteMatch.range.first).trim()
            val recipient = beforeQuote.split(" ").firstOrNull()?.trim().orEmpty()
            if (recipient.isNotEmpty() && message.isNotEmpty()) {
                return recipient to message
            }
        }

        val markers = listOf("ብለህ ላክላት", "ብለህ ላክለት", "ብለህ ላክ", "ብላ ላክላት", "ብላ ላክለት", "ብላ ላክ", "ላክ")
        for (marker in markers) {
            val idx = cleaned.indexOf(marker)
            if (idx > 0) {
                val prefixPart = cleaned.substring(0, idx).trim()
                val parts = prefixPart.split(" ").filter { it.isNotBlank() }
                if (parts.size >= 2) {
                    val recipient = parts.first()
                    val message = parts.drop(1).joinToString(" ").trim()
                    if (recipient.isNotEmpty() && message.isNotEmpty()) {
                        return recipient to message
                    }
                }
            }
        }

        return null
    }
}
