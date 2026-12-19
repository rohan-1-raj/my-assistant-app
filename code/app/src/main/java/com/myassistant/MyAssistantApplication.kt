package com.myassistant

import android.app.Application
import com.myassistant.data.AppDatabase
import com.myassistant.data.ReminderReconcileWorker
import com.myassistant.data.ReminderRepository
import com.myassistant.intent.ActionDispatcher
import com.myassistant.intent.RegexIntentMatcher
import com.myassistant.speech.SpeechManager
import com.myassistant.speech.TextToSpeechHelper

class MyAssistantApplication : Application() {

    lateinit var database: AppDatabase
        private set

    lateinit var reminderRepository: ReminderRepository
        private set

    lateinit var regexIntentMatcher: RegexIntentMatcher
        private set

    lateinit var actionDispatcher: ActionDispatcher
        private set

    lateinit var ttsHelper: TextToSpeechHelper
        private set

    lateinit var speechManager: SpeechManager
        private set

    override fun onCreate() {
        super.onCreate()
        database = AppDatabase.getInstance(this)
        reminderRepository = ReminderRepository(this, database.reminderDao())
        regexIntentMatcher = RegexIntentMatcher()
        actionDispatcher = ActionDispatcher(this, reminderRepository)
        ttsHelper = TextToSpeechHelper(this)
        speechManager = SpeechManager(
            context = this,
            matcher = regexIntentMatcher,
            dispatcher = actionDispatcher,
            ttsHelper = ttsHelper
        )
        ReminderReconcileWorker.enqueuePeriodic(this)
    }
}
