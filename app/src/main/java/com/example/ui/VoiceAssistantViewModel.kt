package com.example.ui

import android.Manifest
import android.app.Application
import android.content.Intent
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AssistantPreferencesManager
import com.example.device.DeviceActionExecutor
import com.example.model.AppCandidate
import com.example.model.AssistantUiState
import com.example.model.ClockFormatMode
import com.example.model.ContactCandidate
import com.example.model.PendingAppDisambiguation
import com.example.model.PendingDisambiguation
import com.example.model.PendingSmsConfirmation
import com.example.model.VoiceCommand
import com.example.nlp.AmharicIntentParser
import com.example.service.VoiceAssistantForegroundService
import com.example.voice.AmharicSpeechRecognizerManager
import com.example.voice.AmharicTtsManager
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed class PermissionAction {
    data object StartVoiceListening : PermissionAction()
    data class CallContactAfterPermission(val query: String) : PermissionAction()
    data class PrepareSmsAfterPermission(val recipientQuery: String, val messageBody: String) : PermissionAction()
    data object ReadLatestSmsAfterPermission : PermissionAction()
    data object StartBackgroundServiceAfterPermission : PermissionAction()
}

data class PermissionRequestEvent(
    val permissions: Array<String>,
    val followUp: PermissionAction
)

class VoiceAssistantViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val prefsManager = AssistantPreferencesManager(appContext)
    private val intentParser = AmharicIntentParser()
    private val actionExecutor = DeviceActionExecutor(appContext)

    private val _uiState = MutableStateFlow(
        AssistantUiState(
            speechRate = prefsManager.getSpeechRate(),
            shakeToWakeEnabled = prefsManager.isShakeToWakeEnabled(),
            clockFormatMode = prefsManager.getClockFormatMode(),
            isBackgroundServiceRunning = prefsManager.isBackgroundServiceEnabled()
        )
    )
    val uiState: StateFlow<AssistantUiState> = _uiState.asStateFlow()

    private val _permissionRequests = MutableSharedFlow<PermissionRequestEvent>(extraBufferCapacity = 4)
    val permissionRequests: SharedFlow<PermissionRequestEvent> = _permissionRequests.asSharedFlow()

    private var pendingPermissionFollowUp: PermissionAction? = null

    private val ttsManager = AmharicTtsManager(appContext) { speaking ->
        _uiState.update { it.copy(isSpeaking = speaking) }
    }.apply {
        setSpeechRate(prefsManager.getSpeechRate())
    }

    private val speechRecognizerManager = AmharicSpeechRecognizerManager(
        context = appContext,
        onListeningStateChanged = { listening ->
            _uiState.update { it.copy(isListening = listening) }
        },
        onPartialResult = { partial ->
            _uiState.update { it.copy(lastRecognizedText = partial) }
        },
        onFinalResult = { spokenText ->
            handleSpokenInput(spokenText)
        },
        onErrorMessage = { errorMsg ->
            respond(errorMsg)
        }
    )

    fun onMicButtonClick() {
        if (_uiState.value.isListening) {
            speechRecognizerManager.stopListening()
            respond("ማዳመጥ ተቋርጧል።")
            return
        }
        startVoiceListening()
    }

    fun startVoiceListening() {
        ttsManager.stop()
        if (!actionExecutor.hasPermission(Manifest.permission.RECORD_AUDIO)) {
            requestPermissions(
                permissions = arrayOf(Manifest.permission.RECORD_AUDIO),
                followUp = PermissionAction.StartVoiceListening
            )
            return
        }
        _uiState.update { it.copy(statusText = "እያዳመጥኩ ነው... እባክዎን ይናገሩ።") }
        speechRecognizerManager.startListening()
    }

    fun submitCommandText(rawInput: String) {
        val cleaned = rawInput.trim()
        if (cleaned.isEmpty()) return
        handleSpokenInput(cleaned)
    }

    fun onReadLatestSmsClick() {
        if (!actionExecutor.hasPermission(Manifest.permission.READ_SMS)) {
            requestPermissions(
                permissions = arrayOf(Manifest.permission.READ_SMS, Manifest.permission.READ_CONTACTS),
                followUp = PermissionAction.ReadLatestSmsAfterPermission
            )
            return
        }
        val msg = actionExecutor.readLatestSms()
        respond(msg)
    }

    fun onHelpClick() {
        val helpSummary = "እንደሚከተሉት ያሉ ትዕዛዞችን መስጠት ይችላሉ፡ " +
            "ለአበበ ደውል፣ ሰዓት ስንት ነው፣ ቀኑ ስንት ነው፣ ባትሪ ስንት ነው፣ ፍላሽ አብራ፣ መልዕክት አንብብ፣ ዩቲዩብ ክፈት።"
        _uiState.update { it.copy(showHelpSheet = true) }
        respond(helpSummary)
    }

    fun dismissHelpSheet() {
        _uiState.update { it.copy(showHelpSheet = false) }
    }

    fun openSettingsSheet() {
        _uiState.update { it.copy(showSettingsSheet = true) }
    }

    fun dismissSettingsSheet() {
        _uiState.update { it.copy(showSettingsSheet = false) }
    }

    fun selectContactCandidate(candidate: ContactCandidate) {
        val pending = _uiState.value.pendingDisambiguation ?: return
        _uiState.update { it.copy(pendingDisambiguation = null) }
        when (pending.actionType) {
            PendingDisambiguation.ActionType.CALL -> executeCall(candidate)
            PendingDisambiguation.ActionType.SMS -> {
                val body = pending.pendingMessageBody.orEmpty()
                promptSmsConfirmation(candidate, body)
            }
        }
    }

    fun selectAppCandidate(candidate: AppCandidate) {
        _uiState.update { it.copy(pendingAppDisambiguation = null) }
        val result = actionExecutor.launchCandidateApp(candidate)
        respond(result)
    }

    fun cancelPendingSelection() {
        _uiState.update {
            it.copy(
                pendingDisambiguation = null,
                pendingAppDisambiguation = null,
                pendingSms = null
            )
        }
        respond("ተሰርዟል።")
    }

    fun confirmPendingSms() {
        val pending = _uiState.value.pendingSms ?: return
        _uiState.update { it.copy(pendingSms = null) }
        if (!actionExecutor.hasPermission(Manifest.permission.SEND_SMS)) {
            requestPermissions(
                permissions = arrayOf(Manifest.permission.SEND_SMS),
                followUp = PermissionAction.PrepareSmsAfterPermission(pending.phoneNumber, pending.messageBody)
            )
            return
        }
        val sent = actionExecutor.sendSms(pending.phoneNumber, pending.messageBody)
        if (sent) {
            respond("መልዕክቱ ለ${pending.recipientName} ተልኳል።")
        } else {
            respond("መልዕክቱን መላክ አልተቻለም።")
        }
    }

    fun updateSpeechRate(rate: Float) {
        prefsManager.setSpeechRate(rate)
        val savedRate = prefsManager.getSpeechRate()
        ttsManager.setSpeechRate(savedRate)
        _uiState.update { it.copy(speechRate = savedRate) }
    }

    fun setShakeToWakeEnabled(enabled: Boolean) {
        prefsManager.setShakeToWakeEnabled(enabled)
        _uiState.update { it.copy(shakeToWakeEnabled = enabled) }
        respond(if (enabled) "ስልኩን በመወዝወዝ መቀስቀስ በርቷል።" else "ስልኩን በመወዝወዝ መቀስቀስ ጠፍቷል።")
    }

    fun setClockFormatMode(mode: ClockFormatMode) {
        prefsManager.setClockFormatMode(mode)
        _uiState.update { it.copy(clockFormatMode = mode) }
        val msg = if (mode == ClockFormatMode.ETHIOPIAN_12H) {
            "የኢትዮጵያ 12 ሰዓት አቆጣጠር ተመርጧል።"
        } else {
            "24 ሰዓት አቆጣጠር ተመርጧል።"
        }
        respond(msg)
    }

    fun setBackgroundServiceEnabled(enabled: Boolean) {
        if (enabled) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                !actionExecutor.hasPermission(Manifest.permission.POST_NOTIFICATIONS)
            ) {
                requestPermissions(
                    permissions = arrayOf(Manifest.permission.POST_NOTIFICATIONS),
                    followUp = PermissionAction.StartBackgroundServiceAfterPermission
                )
                return
            }
            startForegroundServiceInternal()
        } else {
            stopForegroundServiceInternal()
        }
    }

    fun onPermissionsResult(results: Map<String, Boolean>) {
        val followUp = pendingPermissionFollowUp
        pendingPermissionFollowUp = null
        val anyDenied = results.values.any { !it }

        when (followUp) {
            PermissionAction.StartVoiceListening -> {
                if (actionExecutor.hasPermission(Manifest.permission.RECORD_AUDIO)) {
                    startVoiceListening()
                } else {
                    respond("የማይክሮፎን ፍቃድ አልተሰጠም። ከታች በጽሑፍ ትዕዛዝ መስጠት ይችላሉ።")
                }
            }

            is PermissionAction.CallContactAfterPermission -> {
                if (actionExecutor.hasPermission(Manifest.permission.READ_CONTACTS)) {
                    handleCallCommand(followUp.query)
                } else if (followUp.query.all { it.isDigit() || it == '+' || it == ' ' || it == '-' }) {
                    handleCallCommand(followUp.query)
                } else {
                    respond("ስም ለመፈለግ የእውቂያዎች (Contacts) ፍቃድ ያስፈልጋል።")
                }
            }

            is PermissionAction.PrepareSmsAfterPermission -> {
                if (actionExecutor.hasPermission(Manifest.permission.READ_CONTACTS) &&
                    actionExecutor.hasPermission(Manifest.permission.SEND_SMS)
                ) {
                    handleSendSmsCommand(followUp.recipientQuery, followUp.messageBody)
                } else if (anyDenied) {
                    respond("አጭር መልዕክት ለመላክ የእውቂያዎች እና የኤስኤምኤስ ፍቃድ ያስፈልጋል።")
                }
            }

            PermissionAction.ReadLatestSmsAfterPermission -> {
                if (actionExecutor.hasPermission(Manifest.permission.READ_SMS)) {
                    onReadLatestSmsClick()
                } else {
                    respond("መልዕክቶችን ለማንበብ የኤስኤምኤስ ንባብ ፍቃድ ያስፈልጋል።")
                }
            }

            PermissionAction.StartBackgroundServiceAfterPermission -> {
                startForegroundServiceInternal()
            }

            null -> Unit
        }
    }

    fun onSpokenBatteryAlert(message: String) {
        respond(message)
    }

    private fun startForegroundServiceInternal() {
        val serviceIntent = Intent(appContext, VoiceAssistantForegroundService::class.java)
        ContextCompat.startForegroundService(appContext, serviceIntent)
        prefsManager.setBackgroundServiceEnabled(true)
        _uiState.update { it.copy(isBackgroundServiceRunning = true) }
        respond("የጀርባ አገልግሎት ተጀምሯል።")
    }

    private fun stopForegroundServiceInternal() {
        val stopIntent = Intent(appContext, VoiceAssistantForegroundService::class.java).apply {
            action = VoiceAssistantForegroundService.ACTION_STOP_SERVICE
        }
        appContext.startService(stopIntent)
        prefsManager.setBackgroundServiceEnabled(false)
        _uiState.update { it.copy(isBackgroundServiceRunning = false) }
        respond("የጀርባ አገልግሎት ቆሟል።")
    }

    private fun handleSpokenInput(rawText: String) {
        _uiState.update { it.copy(lastRecognizedText = rawText) }
        val state = _uiState.value

        state.pendingDisambiguation?.let { pending ->
            if (intentParser.isCancel(rawText)) {
                cancelPendingSelection()
                return
            }
            val selectedIdx = intentParser.parseContactSelectionIndex(rawText, pending.candidates)
            if (selectedIdx != null) {
                selectContactCandidate(pending.candidates[selectedIdx])
            } else {
                respond("እባክዎን ከተዘረዘሩት ቁጥር አንድ እስከ ${pending.candidates.size} ይምረጡ ወይም ሰርዝ ይበሉ።")
            }
            return
        }

        state.pendingAppDisambiguation?.let { pending ->
            if (intentParser.isCancel(rawText)) {
                cancelPendingSelection()
                return
            }
            val selectedIdx = intentParser.parseAppSelectionIndex(rawText, pending.candidates)
            if (selectedIdx != null) {
                selectAppCandidate(pending.candidates[selectedIdx])
            } else {
                respond("እባክዎን ከተዘረዘሩት አፖች ቁጥሩን ወይም የአፑን ስም ይናገሩ።")
            }
            return
        }

        val command = intentParser.parse(
            input = rawText,
            isAwaitingConfirmation = state.isAwaitingSmsConfirmation
        )

        when (command) {
            is VoiceCommand.ConfirmYes -> confirmPendingSms()
            is VoiceCommand.ConfirmNo -> cancelPendingSelection()
            is VoiceCommand.CallContact -> handleCallCommand(command.query)
            is VoiceCommand.SendSms -> handleSendSmsCommand(command.recipientQuery, command.messageBody)
            is VoiceCommand.OpenApp -> handleOpenAppCommand(command.appQuery)
            VoiceCommand.ReadLatestSms -> onReadLatestSmsClick()
            VoiceCommand.TellTime -> respond(actionExecutor.getCurrentTimeMessage())
            VoiceCommand.TellDate -> respond(actionExecutor.getCurrentDateMessage())
            VoiceCommand.TellBattery -> respond(actionExecutor.getBatteryMessage())
            VoiceCommand.TellWifiStatus -> respond(actionExecutor.getWifiStatusMessage())
            VoiceCommand.OpenWifiSettings -> respond(actionExecutor.openWifiSettings())
            VoiceCommand.ToggleFlashlightOn -> respond(actionExecutor.setFlashlightEnabled(true))
            VoiceCommand.ToggleFlashlightOff -> respond(actionExecutor.setFlashlightEnabled(false))
            VoiceCommand.VolumeUp -> respond(actionExecutor.adjustMediaVolume(increase = true))
            VoiceCommand.VolumeDown -> respond(actionExecutor.adjustMediaVolume(increase = false))
            VoiceCommand.IncreaseSpeechRate -> {
                val next = (_uiState.value.speechRate + 0.2f).coerceAtMost(1.8f)
                updateSpeechRate(next)
                respond("የንግግር ፍጥነት ተጨምሯል።")
            }
            VoiceCommand.DecreaseSpeechRate -> {
                val next = (_uiState.value.speechRate - 0.2f).coerceAtLeast(0.6f)
                updateSpeechRate(next)
                respond("የንግግር ፍጥነት ተቀንሷል።")
            }
            VoiceCommand.ToggleShakeToWakeOn -> setShakeToWakeEnabled(true)
            VoiceCommand.ToggleShakeToWakeOff -> setShakeToWakeEnabled(false)
            VoiceCommand.UseEthiopianClock -> setClockFormatMode(ClockFormatMode.ETHIOPIAN_12H)
            VoiceCommand.UseStandard24hClock -> setClockFormatMode(ClockFormatMode.STANDARD_24H)
            VoiceCommand.TellDeveloperAndSupport -> respond(actionExecutor.getDeveloperAndSupportMessage())
            VoiceCommand.Help -> onHelpClick()
            is VoiceCommand.Unknown -> {
                if (state.isAwaitingSmsConfirmation) {
                    respond("መልዕክቱን ለመላክ 'አዎ'፣ ለመሰረዝ 'አይ' ይበሉ።")
                } else {
                    respond("«${command.rawText}» የሚለውን ትዕዛዝ አልተረዳሁትም። እባክዎን 'እርዳታ' ይበሉ ወይም በግልጽ ይድገሙ።")
                }
            }
        }
    }

    private fun handleCallCommand(query: String) {
        val isPhoneNumber = query.all { it.isDigit() || it == '+' || it == ' ' || it == '-' }
        if (!isPhoneNumber && !actionExecutor.hasPermission(Manifest.permission.READ_CONTACTS)) {
            requestPermissions(
                permissions = arrayOf(Manifest.permission.READ_CONTACTS, Manifest.permission.CALL_PHONE),
                followUp = PermissionAction.CallContactAfterPermission(query)
            )
            return
        }

        if (!actionExecutor.hasPermission(Manifest.permission.CALL_PHONE)) {
            requestPermissions(
                permissions = arrayOf(Manifest.permission.CALL_PHONE),
                followUp = PermissionAction.CallContactAfterPermission(query)
            )
            return
        }

        val matches = actionExecutor.findMatchingContacts(query)
        when {
            matches.isEmpty() -> respond("«$query» የተባለ እውቂያ አልተገኘም።")
            matches.size == 1 -> executeCall(matches.first())
            else -> {
                _uiState.update {
                    it.copy(
                        pendingDisambiguation = PendingDisambiguation(
                            candidates = matches,
                            actionType = PendingDisambiguation.ActionType.CALL
                        )
                    )
                }
                val optionsSpoken = matches.mapIndexed { index, c ->
                    "${index + 1}ኛ፣ ${c.displayName}"
                }.joinToString("። ")
                respond("ብዙ ተመሳሳይ ስሞች ተገኝተዋል። የትኛውን ልደውል? $optionsSpoken")
            }
        }
    }

    private fun executeCall(contact: ContactCandidate) {
        val started = actionExecutor.placeCall(contact.phoneNumber)
        if (started) {
            respond("ለ${contact.displayName} በመደወል ላይ ነኝ።")
        } else {
            respond("ለ${contact.displayName} መደወል አልተቻለም።")
        }
    }

    private fun handleSendSmsCommand(recipientQuery: String, messageBody: String) {
        val isPhoneNumber = recipientQuery.all { it.isDigit() || it == '+' || it == ' ' || it == '-' }
        val needed = mutableListOf<String>()
        if (!isPhoneNumber && !actionExecutor.hasPermission(Manifest.permission.READ_CONTACTS)) {
            needed.add(Manifest.permission.READ_CONTACTS)
        }
        if (!actionExecutor.hasPermission(Manifest.permission.SEND_SMS)) {
            needed.add(Manifest.permission.SEND_SMS)
        }
        if (needed.isNotEmpty()) {
            requestPermissions(
                permissions = needed.toTypedArray(),
                followUp = PermissionAction.PrepareSmsAfterPermission(recipientQuery, messageBody)
            )
            return
        }

        val matches = actionExecutor.findMatchingContacts(recipientQuery)
        when {
            matches.isEmpty() -> respond("«$recipientQuery» የተባለ ተቀባይ በእውቂያዎች ውስጥ አልተገኘም።")
            matches.size == 1 -> promptSmsConfirmation(matches.first(), messageBody)
            else -> {
                _uiState.update {
                    it.copy(
                        pendingDisambiguation = PendingDisambiguation(
                            candidates = matches,
                            actionType = PendingDisambiguation.ActionType.SMS,
                            pendingMessageBody = messageBody
                        )
                    )
                }
                val optionsSpoken = matches.mapIndexed { index, c ->
                    "${index + 1}ኛ፣ ${c.displayName}"
                }.joinToString("። ")
                respond("መልዕክቱን ለማን ልላክ? $optionsSpoken")
            }
        }
    }

    private fun promptSmsConfirmation(contact: ContactCandidate, messageBody: String) {
        _uiState.update {
            it.copy(
                pendingSms = PendingSmsConfirmation(
                    recipientName = contact.displayName,
                    phoneNumber = contact.phoneNumber,
                    messageBody = messageBody
                )
            )
        }
        respond("ለ${contact.displayName} «$messageBody» ብዬ ልላክ? አዎ ወይም አይ ይበሉ።")
    }

    private fun handleOpenAppCommand(appQuery: String) {
        val matches = actionExecutor.findMatchingApps(appQuery)
        when {
            matches.isEmpty() -> respond("«$appQuery» የተባለ አፕ በስልኩ ላይ አልተገኘም።")
            matches.size == 1 -> respond(actionExecutor.launchCandidateApp(matches.first()))
            else -> {
                _uiState.update {
                    it.copy(pendingAppDisambiguation = PendingAppDisambiguation(matches))
                }
                val optionsSpoken = matches.mapIndexed { index, app ->
                    "${index + 1}ኛ፣ ${app.label}"
                }.joinToString("። ")
                respond("ከተገኙት አፖች የትኛውን ልክፈት? $optionsSpoken")
            }
        }
    }

    private fun requestPermissions(permissions: Array<String>, followUp: PermissionAction) {
        pendingPermissionFollowUp = followUp
        viewModelScope.launch {
            _permissionRequests.emit(PermissionRequestEvent(permissions, followUp))
        }
    }

    private fun respond(message: String) {
        _uiState.update { it.copy(statusText = message) }
        ttsManager.speak(message)
    }

    override fun onCleared() {
        speechRecognizerManager.destroy()
        ttsManager.shutdown()
        super.onCleared()
    }
}
