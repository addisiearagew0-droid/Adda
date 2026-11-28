package com.example.model

data class ContactCandidate(
    val displayName: String,
    val phoneNumber: String
)

data class AppCandidate(
    val label: String,
    val packageName: String
)

data class PendingDisambiguation(
    val candidates: List<ContactCandidate>,
    val actionType: ActionType,
    val pendingMessageBody: String? = null
) {
    enum class ActionType {
        CALL,
        SMS
    }
}

data class PendingAppDisambiguation(
    val candidates: List<AppCandidate>
)

data class PendingSmsConfirmation(
    val recipientName: String,
    val phoneNumber: String,
    val messageBody: String
)

enum class ClockFormatMode(val code: String) {
    ETHIOPIAN_12H("ethiopian_12h"),
    STANDARD_24H("standard_24h");

    companion object {
        fun fromCode(code: String?): ClockFormatMode {
            return entries.firstOrNull { it.code == code } ?: ETHIOPIAN_12H
        }
    }
}

data class AssistantUiState(
    val statusText: String = "ዝግጁ ነው። ለመናገር መሃል ያለውን አዝራር ይጫኑ።",
    val lastRecognizedText: String? = null,
    val isListening: Boolean = false,
    val isSpeaking: Boolean = false,
    val pendingDisambiguation: PendingDisambiguation? = null,
    val pendingAppDisambiguation: PendingAppDisambiguation? = null,
    val pendingSms: PendingSmsConfirmation? = null,
    val speechRate: Float = 1.0f,
    val shakeToWakeEnabled: Boolean = true,
    val clockFormatMode: ClockFormatMode = ClockFormatMode.ETHIOPIAN_12H,
    val isBackgroundServiceRunning: Boolean = false,
    val showSettingsSheet: Boolean = false,
    val showHelpSheet: Boolean = false
) {
    val isAwaitingSelection: Boolean
        get() = pendingDisambiguation != null || pendingAppDisambiguation != null

    val isAwaitingSmsConfirmation: Boolean
        get() = pendingSms != null
}

sealed class VoiceCommand {
    data class CallContact(val query: String) : VoiceCommand()
    data class SendSms(val recipientQuery: String, val messageBody: String) : VoiceCommand()
    data class OpenApp(val appQuery: String) : VoiceCommand()
    data object ReadLatestSms : VoiceCommand()
    data object ConfirmYes : VoiceCommand()
    data object ConfirmNo : VoiceCommand()
    data object TellTime : VoiceCommand()
    data object TellDate : VoiceCommand()
    data object TellBattery : VoiceCommand()
    data object TellWifiStatus : VoiceCommand()
    data object OpenWifiSettings : VoiceCommand()
    data object ToggleFlashlightOn : VoiceCommand()
    data object ToggleFlashlightOff : VoiceCommand()
    data object VolumeUp : VoiceCommand()
    data object VolumeDown : VoiceCommand()
    data object IncreaseSpeechRate : VoiceCommand()
    data object DecreaseSpeechRate : VoiceCommand()
    data object ToggleShakeToWakeOn : VoiceCommand()
    data object ToggleShakeToWakeOff : VoiceCommand()
    data object UseEthiopianClock : VoiceCommand()
    data object UseStandard24hClock : VoiceCommand()
    data object TellDeveloperAndSupport : VoiceCommand()
    data object Help : VoiceCommand()
    data class Unknown(val rawText: String) : VoiceCommand()
}
