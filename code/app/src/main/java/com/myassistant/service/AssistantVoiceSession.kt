package com.myassistant.service

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.service.voice.VoiceInteractionSession
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.ComposeView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.example.R
import com.myassistant.MyAssistantApplication
import com.myassistant.speech.SpeechUiState
import com.myassistant.ui.components.AssistantOverlayContent
import com.myassistant.ui.theme.MyAssistantTheme

class AssistantVoiceSession(context: Context) :
    VoiceInteractionSession(context),
    LifecycleOwner,
    ViewModelStoreOwner,
    SavedStateRegistryOwner {

    private val lifecycleRegistry = LifecycleRegistry(this)
    private val savedStateRegistryController = SavedStateRegistryController.create(this)
    private val store = ViewModelStore()

    override val lifecycle: Lifecycle
        get() = lifecycleRegistry

    override val viewModelStore: ViewModelStore
        get() = store

    override val savedStateRegistry: SavedStateRegistry
        get() = savedStateRegistryController.savedStateRegistry

    private val app: MyAssistantApplication
        get() = context.applicationContext as MyAssistantApplication

    override fun onCreate() {
        super.onCreate()
        savedStateRegistryController.performAttach()
        savedStateRegistryController.performRestore(null)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
    }

    override fun onCreateContentView(): View {
        window?.window?.let { w ->
            w.setGravity(Gravity.BOTTOM)
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            w.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            w.decorView.setViewTreeLifecycleOwner(this)
            w.decorView.setViewTreeViewModelStoreOwner(this)
            w.decorView.setViewTreeSavedStateRegistryOwner(this)
        }

        val speechManager = app.speechManager
        val ttsHelper = app.ttsHelper

        val composeView = ComposeView(context).apply {
            setViewTreeLifecycleOwner(this@AssistantVoiceSession)
            setViewTreeViewModelStoreOwner(this@AssistantVoiceSession)
            setViewTreeSavedStateRegistryOwner(this@AssistantVoiceSession)
            setContent {
                val uiState by speechManager.uiState.collectAsState()
                val isMuted by ttsHelper.isMuted.collectAsState()

                MyAssistantTheme {
                    AssistantOverlayContent(
                        uiState = uiState,
                        isMuted = isMuted,
                        onToggleMute = { ttsHelper.toggleMute() },
                        onMicClick = {
                            if (uiState is SpeechUiState.Listening) {
                                speechManager.stopListening()
                            } else if (hasAudioPermission()) {
                                speechManager.startListening()
                            } else {
                                speechManager.emitPermissionError(
                                    context.getString(R.string.permission_audio_denied)
                                )
                            }
                        },
                        onClose = {
                            speechManager.reset()
                            hide()
                            finish()
                        }
                    )
                }
            }
        }

        return FrameLayout(context).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            addView(composeView)
        }
    }

    override fun onShow(args: Bundle?, showFlags: Int) {
        super.onShow(args, showFlags)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_START)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)

        val speechManager = app.speechManager
        speechManager.reset()
        if (hasAudioPermission()) {
            speechManager.startListening()
        } else {
            speechManager.emitPermissionError(context.getString(R.string.permission_audio_denied))
        }
    }

    override fun onHide() {
        super.onHide()
        app.speechManager.reset()
        if (lifecycleRegistry.currentState.isAtLeast(Lifecycle.State.STARTED)) {
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
        }
    }

    override fun onBackPressed() {
        app.speechManager.reset()
        super.onBackPressed()
        finish()
    }

    override fun onDestroy() {
        app.speechManager.reset()
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        store.clear()
        super.onDestroy()
    }

    private fun hasAudioPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
    }
}
