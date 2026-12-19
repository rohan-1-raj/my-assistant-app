package com.myassistant.service

import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import android.service.voice.VoiceInteractionService

class AssistantVoiceInteractionService : VoiceInteractionService() {

    companion object {
        fun isActiveAssistant(context: Context): Boolean {
            return try {
                val active = Settings.Secure.getString(
                    context.contentResolver,
                    "voice_interaction_service"
                ) ?: return false

                val component = ComponentName(context, AssistantVoiceInteractionService::class.java)
                active == component.flattenToString() || active == component.flattenToShortString()
            } catch (_: Throwable) {
                false
            }
        }
    }
}
