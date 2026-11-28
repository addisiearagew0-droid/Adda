package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.service.BatteryStatusReceiver
import com.example.service.VoiceAssistantForegroundService
import com.example.ui.HelpAndDeveloperBottomSheet
import com.example.ui.SettingsBottomSheet
import com.example.ui.VoiceAssistantViewModel
import com.example.ui.VoiceScreen
import com.example.ui.theme.VoiceAssistantTheme
import com.example.voice.ShakeDetector

class MainActivity : ComponentActivity() {

    private val viewModel: VoiceAssistantViewModel by viewModels()

    private var shakeDetector: ShakeDetector? = null
    private var batteryReceiver: BatteryStatusReceiver? = null
    private var isBatteryReceiverRegistered = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        shakeDetector = ShakeDetector(this) {
            if (viewModel.uiState.value.shakeToWakeEnabled) {
                runOnUiThread {
                    viewModel.startVoiceListening()
                }
            }
        }

        batteryReceiver = BatteryStatusReceiver { message ->
            viewModel.onSpokenBatteryAlert(message)
        }

        handleTriggerIntent(intent)

        setContent {
            VoiceAssistantTheme {
                val uiState by viewModel.uiState.collectAsStateWithLifecycle()

                val permissionLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestMultiplePermissions()
                ) { results ->
                    viewModel.onPermissionsResult(results)
                }

                LaunchedEffect(Unit) {
                    viewModel.permissionRequests.collect { request ->
                        permissionLauncher.launch(request.permissions)
                    }
                }

                VoiceScreen(
                    uiState = uiState,
                    onMicButtonClick = viewModel::onMicButtonClick,
                    onSubmitCommandText = viewModel::submitCommandText,
                    onSelectContact = viewModel::selectContactCandidate,
                    onSelectApp = viewModel::selectAppCandidate,
                    onConfirmSms = viewModel::confirmPendingSms,
                    onCancelPending = viewModel::cancelPendingSelection,
                    onReadLatestSmsClick = viewModel::onReadLatestSmsClick,
                    onHelpClick = viewModel::onHelpClick,
                    onSettingsClick = viewModel::openSettingsSheet
                )

                if (uiState.showSettingsSheet) {
                    SettingsBottomSheet(
                        uiState = uiState,
                        onDismiss = viewModel::dismissSettingsSheet,
                        onSpeechRateChange = viewModel::updateSpeechRate,
                        onClockFormatChange = viewModel::setClockFormatMode,
                        onShakeToWakeChange = viewModel::setShakeToWakeEnabled,
                        onBackgroundServiceChange = viewModel::setBackgroundServiceEnabled
                    )
                }

                if (uiState.showHelpSheet) {
                    HelpAndDeveloperBottomSheet(
                        onDismiss = viewModel::dismissHelpSheet,
                        onTryCommand = viewModel::submitCommandText
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleTriggerIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        shakeDetector?.start()
        if (!isBatteryReceiverRegistered && !viewModel.uiState.value.isBackgroundServiceRunning) {
            batteryReceiver?.let {
                registerReceiver(it, BatteryStatusReceiver.createIntentFilter())
                isBatteryReceiverRegistered = true
            }
        }
    }

    override fun onPause() {
        shakeDetector?.stop()
        if (isBatteryReceiverRegistered) {
            try {
                batteryReceiver?.let { unregisterReceiver(it) }
            } catch (_: Exception) {
            }
            isBatteryReceiverRegistered = false
        }
        super.onPause()
    }

    private fun handleTriggerIntent(intent: Intent?) {
        if (intent?.action == VoiceAssistantForegroundService.ACTION_TRIGGER_VOICE) {
            intent.action = null
            window.decorView.post {
                viewModel.startVoiceListening()
            }
        }
    }
}
