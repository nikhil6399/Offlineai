package com.example

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.example.ui.VaniApp
import com.example.ui.VaniViewModel
import com.example.wakeword.TaraWakeWordService
import com.example.wakeword.WakeWordRuntime
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val viewModel: VaniViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        if (savedInstanceState == null) {
            val app = application as VaniApplication
            lifecycleScope.launch {
                val settings = runCatching { app.preferences.settingsFlow.first() }.getOrNull()
                val hasMic = ContextCompat.checkSelfPermission(
                    this@MainActivity,
                    Manifest.permission.RECORD_AUDIO,
                ) == PackageManager.PERMISSION_GRANTED

                if (settings?.alwaysOnVoiceMode == true && hasMic) {
                    // User enabled Always-On Voice Mode: keep listening seamlessly until user stops!
                    if (!WakeWordRuntime.status.value.isServiceRunning) {
                        TaraWakeWordService.start(this@MainActivity, settings.wakeWordSensitivity)
                    }
                } else {
                    TaraWakeWordService.stop(this@MainActivity)
                    WakeWordRuntime.startNewAppSession()
                }
            }
        }

        val launchedByVoice = isVoiceLaunchIntent(intent)
        setContent {
            VaniApp(
                viewModel = viewModel,
                launchedFromVoiceIntent = launchedByVoice,
            )
        }
    }

    override fun onStart() {
        super.onStart()
        WakeWordRuntime.setUiActive(true)
    }

    override fun onStop() {
        WakeWordRuntime.setUiActive(false)
        super.onStop()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (isVoiceLaunchIntent(intent)) {
            viewModel.startVoiceListening()
        }
    }

    private fun isVoiceLaunchIntent(intent: Intent?): Boolean {
        val action = intent?.action ?: return false
        return action == Intent.ACTION_VOICE_COMMAND || action == Intent.ACTION_ASSIST
    }
}
