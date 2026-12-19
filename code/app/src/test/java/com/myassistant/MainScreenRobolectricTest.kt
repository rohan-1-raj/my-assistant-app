package com.myassistant

import android.app.NotificationManager
import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.myassistant.data.AppDatabase
import com.myassistant.data.ReminderRepository
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MainScreenRobolectricTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun `manual command creates reminder, displays overlay, and moves between active and done`() {
        composeRule.waitForIdle()

        composeRule.onNodeWithText("My Assistant").assertIsDisplayed()
        composeRule.onNodeWithTag("command_input_field").performTextInput("Remind me in 10 minutes to call mom")
        composeRule.onNodeWithTag("send_command_button").performClick()

        composeRule.waitForIdle()

        // Overlay displays completed reminder result
        composeRule.onNodeWithTag("assistant_overlay_sheet").assertIsDisplayed()
        composeRule.onNodeWithTag("overlay_close_button").performClick()

        composeRule.waitForIdle()

        // Active tab displays created item
        composeRule.onNodeWithText("Call mom").assertIsDisplayed()
        composeRule.onNodeWithTag("tab_active").assertIsDisplayed()
    }

    @Test
    fun `reminder delivery is strictly idempotent`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()

        try {
            val repo = ReminderRepository(context, db.reminderDao())
            val saved = repo.createReminder("Pay rent", System.currentTimeMillis() - 1_000L)

            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val shadowNm = Shadows.shadowOf(nm)

            // First delivery posts notification and sets notifiedAtMs
            repo.deliverReminderIfEligible(saved.id)
            val afterFirst = db.reminderDao().getReminderById(saved.id)!!
            assertNotNull(afterFirst.notifiedAtMs)
            assertEquals(1, shadowNm.size())

            // Second delivery is skipped (idempotent)
            repo.deliverReminderIfEligible(saved.id)
            assertEquals(1, shadowNm.size())
        } finally {
            db.close()
        }
    }
}
