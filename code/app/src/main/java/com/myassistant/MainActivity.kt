package com.myassistant

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope
import com.myassistant.ui.MainScreen
import com.myassistant.ui.theme.MyAssistantTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val app: MyAssistantApplication
        get() = application as MyAssistantApplication

    private var assistTriggerCounter by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )

        app.speechManager.reset()
        handleAssistIntent(intent)

        setContent {
            MyAssistantTheme {
                MainScreen(
                    repository = app.reminderRepository,
                    speechManager = app.speechManager,
                    ttsHelper = app.ttsHelper,
                    launchAssistTrigger = assistTriggerCounter
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        app.speechManager.reset()
        handleAssistIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        lifecycleScope.launch(Dispatchers.IO) {
            app.reminderRepository.reconcile()
        }
    }

    override fun onStop() {
        super.onStop()
        app.speechManager.reset()
    }

    override fun onDestroy() {
        app.speechManager.reset()
        super.onDestroy()
    }

    private fun handleAssistIntent(intent: Intent?) {
        val action = intent?.action ?: return
        if (action == Intent.ACTION_ASSIST || action == Intent.ACTION_VOICE_COMMAND) {
            assistTriggerCounter += 1
        }
    }
}
