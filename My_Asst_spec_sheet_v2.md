# My Assistant — Spec Sheet

## 1. App Purpose & Core Rules

### Goal

Personal voice assistant that sets reminders, alarms and timers; can be launched like a native assistant (long-press of the side/power button is the primary launch mechanism).

My Assistant is an offline-first, deterministic Android voice assistant built with Kotlin and Jetpack Compose. It converts spoken or typed natural-language commands into device Alarms, Timers, and Reminders using a pure regular-expression intent engine, native Android Clock integration (alarms and timers), exact local `AlarmManager` scheduling (reminders only), and a Room-backed task dashboard.

### Target & Build Assumptions

- **Device:** Samsung Galaxy M34 5G, Android 16 (API 36), One UI Clock app. Personal use, sideloaded; not published on Play Store.
- **SDK:** `minSdk 33`, `targetSdk 36` *(assumption, adjust if needed)*.
- **Language:** English-only speech and text parsing. Speech recognition language is `en-IN` (English, India), matching the offline pack installed on the device.
- **App name:** "My Assistant" everywhere (UI strings, manifest label, class names, package).

### Non-Negotiable Core Rules

- **Pure Offline Regex Parsing:** All command interpretation must execute locally and deterministically without external AI/LLM APIs or network dependencies.

- **Strict Intent Isolation:** The three primary intents (`CREATE_REMINDER`, `SET_TIMER`, `SET_ALARM`) must never leak into or override one another:
  - **Priority 1 — Reminder:** Any utterance containing "remind" routes exclusively to the Reminder parser (e.g., "Remind me to set an alarm for 7 am" must create a Reminder, never an Alarm).
  - **Priority 2 — Timer:** Utterances containing "timer" (without "remind") route exclusively to the Timer parser.
  - **Priority 3 — Alarm:** Utterances containing "alarm", "wake me up", "wake up", or "wake me" (without "remind" or "timer") route exclusively to the Alarm parser.
  - **Fallback Pass:** Only when none of the explicit keywords appear does the matcher run secondary structural checks (Timer -> Alarm -> Reminder), returning `null` (`UNKNOWN`) if nothing matches.

- **Order-Independent Phrasing (Redundancy):** The time/duration phrase and the task phrase may appear in either order, and common synonyms must be accepted, so one intent has many valid phrasings (see the Phrasing Variants table below).
  - The parser extracts the time/duration phrase first, removes it from the utterance, and treats the remainder (after the trigger words such as "remind me") as the title. Do not write one rigid regex per word order.
  - Duration lead-ins: "in", "after", "from now". Task lead-ins: "to", "that", "for", "about".
  - Examples: "remind me after 10 minutes for the meeting" and "remind me for the meeting after 10 minutes" must give the same result.

- **Duration vs. Clock Time Disambiguation:**
  - Relative durations on alarms (e.g., "set an alarm for 30 minutes", "alarm 10 mins", "set an alarm for an hour", "10 minute alarm") must resolve to `now + durationSeconds`, never as a clock hour.
  - Clock-time parsing must reject matches whose trailing label begins with time units (minutes, hours, seconds).

- **Day Anchoring & Time Resolution:**
  - **Input normalization:** Strips trailing punctuation (`.,?!`), collapses whitespace, and converts "a.m." / "p.m." to "am" / "pm". Time formats accept both `:` and `.` separators (e.g., `7:30 am`, `7.30 am`) and "o'clock" / "oclock". Spelled-out numbers ("ten", "forty five") are converted to digits, and unit abbreviations ("min", "mins", "hr", "hrs", "sec", "secs") are accepted, before matching.
  - **Relative reminders** ("in 10 minutes", "after an hour", "in half an hour"): resolve to `now + duration`.
  - **Reminders with "today" / "tonight":** Remain anchored to the current calendar date. If no AM/PM is given and the AM hour has passed today, promote to PM today if still in the future. If no hour/period is specified (e.g., "remind me today to buy milk"), default to 18:00 (or now + 1 hour, capped at 23:59, if 18:00 has already passed).
  - **Reminders with "tomorrow":** Shift +1 day (default 09:00 if no time/period is specified).
  - **Reminders with calendar dates** (e.g., "on 19 october [at 5pm]", "on october 19"): Default to 09:00 if no time is provided, advancing +1 year if the resolved date has already passed.
  - **General Reminders** without a date/time default to now + 1 hour.
  - **Clock Alarms:** Bare commands ("set an alarm", "alarm", "wake me up") default to 07:00 AM. If the resolved clock time is already in the past, roll forward +1 day (or apply explicit "tomorrow").
  - **Flexible Duration Grammar:** Supports compound units (hours, minutes, seconds), "an hour", "a minute", "half an hour" (1800s), and "an hour and a half" (5400s).
  - **Title Cleanup:** Leading prepositions (to, that, for, about) and trailing day words (today, tomorrow, tonight) are stripped from extracted reminder titles, with sentence-case capitalization and "Reminder" as the default fallback.

- **Native Clock for Alarms & Timers:** Alarms and timers are set **only** through the native Samsung Clock app (via `AlarmClock` intents). The app never schedules its own alarm, notification or ringtone for them; it only keeps a record of the action for the dashboard (like Google Assistant did). Reminders are the only items the app schedules and notifies for itself.

- **Single Delivery (Idempotency):** Every reminder must produce **at least one and exactly one** notification. The mechanism is defined in Section 4, "Reminder Delivery Guarantee".

- **No Spoken Talkback on Failure:** Text-to-Speech (TTS) confirmation speaks only when a command succeeds (`isSuccess == true`) and `intent != IntentType.UNKNOWN` (and TTS is unmuted). Unrecognized commands display a visual notice without speaking.

- **Zero Session Residue:** Navigating back, stopping/destroying the activity, dismissing the overlay, or re-launching via launcher or hardware assist must reset speech recognition and overlay state so every invocation starts clean.

- **System Bar Safe Bounds:** All screen content must respect status bar and navigation bar window insets so interactive controls never render underneath system bars.

### Phrasing Variants (seed test cases)

Each row must pass as a unit test on the JVM. Add more rows whenever a real utterance is misparsed.

| Utterance | Intent | Title | Resolves to |
|---|---|---|---|
| Remind me in 10 minutes to call mom | REMINDER | Call mom | now + 10 min |
| Remind me to call mom in 10 minutes | REMINDER | Call mom | now + 10 min |
| Remind me after 10 minutes for the meeting | REMINDER | The meeting | now + 10 min |
| Remind me for the meeting after 10 minutes | REMINDER | The meeting | now + 10 min |
| Remind me about the meeting in an hour | REMINDER | The meeting | now + 60 min |
| Remind me tomorrow at 5 pm to submit report | REMINDER | Submit report | tomorrow 17:00 |
| Remind me to submit report tomorrow at 5 pm | REMINDER | Submit report | tomorrow 17:00 |
| Remind me today to buy milk | REMINDER | Buy milk | today 18:00 (or now + 1 h, capped 23:59) |
| Remind me on 19 october at 5pm to pay rent | REMINDER | Pay rent | 19 Oct 17:00 (next year if past) |
| Remind me to drink water | REMINDER | Drink water | now + 1 h |
| Remind me in 2 hours | REMINDER | Reminder | now + 2 h |
| Set an alarm for 7 am | ALARM | — | next 07:00 |
| Alarm 7.30 am | ALARM | — | next 07:30 |
| 7 am alarm | ALARM | — | next 07:00 |
| Wake me up at 6 am tomorrow | ALARM | — | tomorrow 06:00 |
| Wake me up | ALARM | — | next 07:00 |
| Set an alarm for 30 minutes | ALARM | — | now + 30 min (duration, not 30:00) |
| Set a timer for 5 minutes | TIMER | — | 300 s |
| 5 minute timer | TIMER | — | 300 s |
| Timer 1 hour 30 minutes | TIMER | — | 5400 s |
| Start a timer for an hour and a half | TIMER | — | 5400 s |
| What's the weather | UNKNOWN | — | no action, no speech |

---

## 2. Screens & User Flows

The app uses a dark-only Material 3 aesthetic:

| Role | Color |
|---|---|
| Background | `#0A0E1A` |
| Surface | `#141A29` |
| Cyan accent | `#00F0FF` |
| Purple secondary | `#8A2BE2` |
| Green success | `#00E676` |
| Amber warning/alarm | `#FFB300` |
| Red error | `#FF5252` |

### A. Main Dashboard (`MainScreen`)

One screen. Edge-to-edge layout constrained by status and navigation bar padding.

- **Top ~1/3:** logo and name, 2–3 example commands, text box for manual commands, and the direct settings bar for setting the default assistant.
- **Bottom ~2/3:** the Active / Done tabs.
- **Floating small mic icon** at the bottom, over the content.

| UI Element | Behavior & User Flow |
|---|---|
| Top App Bar | Displays the app icon badge (logo), title (My Assistant), engine label (Regex Voice Engine), and a Mute/Unmute Toggle (`IconButton`) that reactively updates TTS mute state across the app and overlay. |
| Default Assistant Settings Bar | Queries Android's active `voice_interaction_service`. Shows "Default Assistant Active" (green) if active, or "Set as Default Assistant" (cyan) if inactive. Tapping navigates **directly** to `Settings.ACTION_VOICE_INPUT_SETTINGS` (falling back to `Settings.ACTION_SETTINGS`) so the app can be set as default assistant and launched with a side-button long press. No intermediate dialog. |
| Voice Command Examples (`LazyRow`) | Horizontal scrollable chips of 2–3 sample commands (reminders with durations/dates, timers, alarms). Tapping any chip resets speech state, opens the Voice Overlay, and executes the text command immediately. |
| Command Input Bar (`OutlinedTextField`) | Single-line text field with `ImeAction.Send` and a trailing Send (`IconButton`) enabled when non-blank. Submitting clears the field, opens the Voice Overlay, and runs the command through the regex pipeline. |
| Active / Done Tabs & `HorizontalPager` | Two-page pager synced with a `TabRow` showing live counts: **ACTIVE (N)** and **DONE (N)**. Users can tap tab headers or swipe horizontally between pages. |
| Active Tab | Lists every reminder/alarm/timer record not marked done, **including late ones**. Upcoming and late items use different colors (upcoming = cyan accent, late = red). |
| Scheduled Item Card | One rectangular card per item. **Mark Done** button on the left, **Delete** button on the right, inside the same card as the title. Title in **bold**; the scheduled time in small text below it (`Today at h:mm a` or `EEE, MMM d at h:mm a`). Scheduled icon (Alarm / Timer / Schedule), optional category badge (ALARM / TIMER), and a Past Due badge when incomplete and `triggerTimeMs < now`. For **reminders**, Done/Delete also cancel the pending system alarm and any posted notification. For **ALARM/TIMER** records they only change the record and do not touch the Clock app. |
| Done Tab | Lists completed items, each with a green tick and its own Delete button. |
| Empty States | Active Tab: prompts user with an example utterance and a "Try Sample Reminder" button that executes "Remind me today at 8:30 am to drink water". Done Tab: explains where completed items appear. |
| Clear All Completed (`TextButton`) | Shown at the bottom of the Done list when non-empty; deletes all completed items from storage. |
| Microphone FAB (small) | Visible when the overlay is closed. Floats over the windows. Checks `RECORD_AUDIO` permission (requesting it if needed), resets `SpeechManager`, opens the Voice Overlay in voice mode, and begins listening. Same assistant that the side-button long press launches. |
| Health Banner | Shown at the top of the list only when something prevents reliable delivery: notifications blocked, exact alarms unavailable, or battery optimization not exempted (see Section 4). |

### B. Voice Assistant Overlay (`AssistantOverlayContent`)

A reusable bottom-sheet UI presented in two contexts:

- **In-App Overlay:** Animated bottom-aligned sheet inside `MainScreen` (dismissible via Close button or system `BackHandler`).
- **System Assist Overlay:** Hosted inside `VoiceInteractionSession` (BOTTOM gravity, MATCH_PARENT width, WRAP_CONTENT height, transparent window) when invoked via hardware power/home long-press or `ACTION_ASSIST`. Automatically begins listening in `onShow` and resets in `onHide` / `onBackPressed`.

| Overlay State & Control | Behavior |
|---|---|
| Header Bar | Reactive status dot + label (Listening..., Matching command..., Command Complete / Notice, Assistant Ready), Mute Toggle, and Close (X) Button (cancels/resets speech and dismisses overlay). |
| Audio Waveform (`WaveformVisualizer`) | 28-bar animated gradient canvas reacting in real time to microphone RMS dB levels while listening, settling to a low idle baseline otherwise. |
| Transcript / Status Card | • **Idle:** Prompts user to tap the mic orb.<br>• **Listening:** Shows live partial speech transcript in quotes, or hint examples if blank.<br>• **Processing:** Shows indeterminate progress spinner + final recognized text.<br>• **Completed:** Displays `CompletedResultCard` with Intent badge (TIMER, ALARM, REMINDER, GENERAL), Fast Regex badge, confirmation/notice message, and `Heard: "..."`.<br>• **Error:** Displays localized speech recognition error message. |
| Mic Orb Button | Central circular button: starts listening if idle/completed/error, or calls `stopListening()` if currently listening. |

---

## 3. Data & Storage

### Persistent Local Storage (Room SQLite)

- **Database Name:** `my_assistant_db` (Version 1, single-instance singleton via `Room.databaseBuilder`).
- **Table (`reminders`):** Stores all reminders, plus dashboard-only records of alarms and timers set through the Clock app.

| Column | Kotlin Field | Type | Constraints / Default | Purpose |
|---|---|---|---|---|
| `id` | `id` | `Long` | Primary Key (`autoGenerate = true`) | Unique item identifier; also used as the alarm request code and notification ID |
| `title` | `title` | `String` | Non-null | Clean display title (task, alarm label, or timer label) |
| `item_type` | `itemType` | `ItemType` (Enum: `REMINDER`, `ALARM`, `TIMER`) | Non-null, default `REMINDER` | Strongly typed category for UI badges and for deciding whether the app schedules/notifies (`REMINDER` only) |
| `trigger_time_ms` | `triggerTimeMs` | `Long` | Non-null | Epoch milliseconds when the alert should fire (for ALARM/TIMER: when the Clock app will ring) |
| `is_completed` | `isCompleted` | `Boolean` | Default `false` | Determines Active vs. Done tab placement |
| `notified_at_ms` | `notifiedAtMs` | `Long?` | Nullable, default `null` | **Idempotency key.** Set when the reminder notification has been posted; `null` = not yet delivered. Unused for ALARM/TIMER |
| `created_at_ms` | `createdAtMs` | `Long` | Default `System.currentTimeMillis()` | Creation audit timestamp |

**DAO Operations (`ReminderDao`):**

- `insert(entity): Long` (`OnConflictStrategy.REPLACE`)
- `update(entity)`
- `getAllReminders(): Flow<List<ReminderEntity>>` ordered by `trigger_time_ms ASC`
- `getReminderById(id): ReminderEntity?`
- `getPendingReminders(): List<ReminderEntity>` where `item_type = REMINDER`, `is_completed = 0`, `notified_at_ms IS NULL`
- `setCompleted(id, completed)`
- `setNotified(id, timeMs)`
- `deleteById(id)`
- `deleteCompleted()`

### In-Memory / Session State Models

- **`IntentType`:** `SET_TIMER`, `SET_ALARM`, `CREATE_REMINDER`, `UNKNOWN`
- **`ParsedCommand`:** `intent`, `title`, `durationSeconds`, `targetTimestampMs`, `rawQuery`
- **`CommandResult`:** `isSuccess`, `message`, `command`, `actionType`
- **`SpeechUiState`** (exposed as `StateFlow`): `Idle`, `Listening(partialText, rmsLevel)`, `Processing(transcribedText)`, `Completed(result)`, `Error(message)`
- **`isMuted`** (exposed as `StateFlow<Boolean>`): Session-level TTS mute flag observed reactively by UI components.

No external cloud storage, `SharedPreferences`, or `DataStore` preferences are used.

---

## 4. System & Device Integrations

### Permissions (`AndroidManifest.xml`)

- **Install-Time Permissions:**
  - `android.permission.SCHEDULE_EXACT_ALARM` & `android.permission.USE_EXACT_ALARM`: Exact timing for scheduled reminders.
  - `android.permission.VIBRATE` & `android.permission.WAKE_LOCK`: Notification vibration and wake delivery.
  - `android.permission.RECEIVE_BOOT_COMPLETED`: Re-arm reminders after reboot/app update.
  - `com.android.alarm.permission.SET_ALARM`: System Clock alarm/timer intent permission.
- **Runtime / One-Time Prompts:**
  - `android.permission.RECORD_AUDIO`: Requested on demand via `ActivityResultContracts.RequestPermission()` before starting `SpeechRecognizer`.
  - `android.permission.POST_NOTIFICATIONS`: Requested on dashboard startup (Android 13+).
  - Battery optimization exemption (`ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`) once on first run. On Samsung, the app should be set to "Unrestricted" and kept out of "Sleeping apps" / "Deep sleeping apps".
  - Exact alarm check: if `AlarmManager.canScheduleExactAlarms()` is false, show the Health Banner linking to `ACTION_REQUEST_SCHEDULE_EXACT_ALARM`.
- **Android 11+ Package Visibility (`<queries>`):**
  - Declares intent queries for `android.intent.action.SET_ALARM` and `android.intent.action.SET_TIMER`.

### System Assistant & Activity Entry Points

- **`MainActivity`** (`launchMode="singleTop"`):
  - Handles `ACTION_MAIN` (LAUNCHER), `ACTION_ASSIST`, and `ACTION_VOICE_COMMAND`.
  - When launched with `ACTION_ASSIST` or `ACTION_VOICE_COMMAND`, triggers immediate voice overlay + microphone capture once audio permission is confirmed.
  - Resets `SpeechManager` in `onCreate`, `onNewIntent`, `onStop`, and `onDestroy`.
  - Runs reminder reconciliation (see below) in `onResume`.
- **Voice Interaction Services** (`BIND_VOICE_INTERACTION`):
  - **`AssistantVoiceInteractionService`** (configured with `res/xml/voice_interaction_service.xml`, `android:supportsAssist="true"`): Registers the app as an eligible system Digital Assistant and verifies active status via `Settings.Secure` (`"voice_interaction_service"`).
  - **`AssistantSessionService` -> `AssistantVoiceSession`:** Implements `LifecycleOwner`, `ViewModelStoreOwner`, and `SavedStateRegistryOwner` to host `ComposeView` directly in the system assist window.
  - **`AssistantRecognitionService`:** Minimal `RecognitionService` implementation declared in `voice_interaction_service.xml` to satisfy Android's assistant service contract.

### Speech & Audio APIs

- **`SpeechRecognizer`:**
  - Created via `SpeechRecognizer.createSpeechRecognizer(context)` using `RecognizerIntent.ACTION_RECOGNIZE_SPEECH`, `LANGUAGE_MODEL_FREE_FORM`, `EXTRA_PARTIAL_RESULTS = true`, `EXTRA_MAX_RESULTS = 3`, `EXTRA_LANGUAGE = "en-IN"` and `EXTRA_LANGUAGE_PREFERENCE = "en-IN"`. Never use `en-US`, bare `en`, or `Locale.getDefault()` for speech recognition.
  - Normalizes `onRmsChanged(rmsdB)` to `0.08f..1.0f` for live waveform animation and emits partial/final results or descriptive error states.
- **`TextToSpeech`:**
  - Initialized on application context using `Locale.getDefault()` (fallback `Locale.US`); outputs confirmations via `TextToSpeech.QUEUE_FLUSH`.

### Clock Interop (Alarms & Timers)

All alarm and timer ringing is handled by the native Clock app. The app schedules nothing and posts no notification for them.

- **Alarms (`ActionDispatcher`):** Launches `AlarmClock.ACTION_SET_ALARM` (`EXTRA_HOUR`, `EXTRA_MINUTES`, `EXTRA_MESSAGE`, `EXTRA_SKIP_UI = true`), falling back to the interactive Clock intent (without `EXTRA_SKIP_UI`) if suppressed/unsupported. Relative alarms ("alarm in 30 minutes") are converted to an absolute hour/minute before launching. On a successful launch, insert an `ALARM` record in `ReminderRepository` (record only, no `AlarmManager`).
- **Timers (`ActionDispatcher`):** Launches `AlarmClock.ACTION_SET_TIMER` (`EXTRA_LENGTH`, `EXTRA_MESSAGE`, `EXTRA_SKIP_UI = true`), falling back to the interactive Clock intent. On a successful launch, insert a `TIMER` record (record only).
- **Failure:** If no Clock activity can handle the intent, show a visual notice, insert no record, and do not fall back to an internal alarm.
- **Limitation:** The app cannot read back or cancel Clock-app alarms, so dashboard records for them are informational.

### Reminders: Scheduling & Notification

- **Scheduling (`ReminderRepository`):** Uses `AlarmManager.setExactAndAllowWhileIdle(RTC_WAKEUP, ...)`. On `SecurityException` (exact alarm privilege revoked) it falls back to `alarmManager.set(...)` **and** raises the Health Banner so the user knows reminders may be late.
- **Alarm PendingIntent:** Broadcast of `ACTION_FIRE_REMINDER` to `ReminderBroadcastReceiver`, with `requestCode = reminder.id` and `FLAG_UPDATE_CURRENT | FLAG_IMMUTABLE`, so re-scheduling the same reminder replaces instead of duplicating.
- **Notification:** `ReminderBroadcastReceiver` builds a high-priority notification on channel `my_assistant_reminders_channel` (`IMPORTANCE_HIGH`) with the default notification sound, `setOnlyAlertOnce(true)`, `notificationId = reminder.id`, a tap-to-open `MainActivity` intent, and an inline Mark Done action (`ACTION_COMPLETE_REMINDER`) that updates Room (`isCompleted = true`), cancels the pending alarm, and dismisses the notification in the background.

### Reminder Delivery Guarantee (Idempotency)

Goal: every active reminder produces **at least one and exactly one** notification, even if the process was killed, the phone was asleep, or the alarm fired late.

1. **Deterministic IDs:** Alarm request code and notification ID both equal `reminder.id`. Scheduling twice or posting twice for the same reminder can only replace, never stack.
2. **Fire path** (`ACTION_FIRE_REMINDER`, use `goAsync()` for the DB work):
   1. Load the reminder. If missing or `isCompleted`: stop.
   2. If `notifiedAtMs != null`: stop (already delivered).
   3. If notifications are blocked (`areNotificationsEnabled() == false` or the channel importance is `NONE`): do **not** mark delivered; raise the Health Banner; stop.
   4. Post the notification, then call `setNotified(id, now)`.
3. **Reconciliation (the safety net):** `ReminderRepository.reconcile()` runs on app `onResume`, on `BOOT_COMPLETED` / `MY_PACKAGE_REPLACED`, and from a periodic WorkManager job (every 15 minutes). For each reminder from `getPendingReminders()`:
   - `triggerTimeMs` in the future: re-schedule the alarm (idempotent by rule 1).
   - `triggerTimeMs` already passed: run the same fire path now, so a missed reminder is delivered late rather than lost.
4. **Completion / deletion:** Mark Done or Delete (from the dashboard or the notification) cancels the pending alarm and the notification. Repeating either action is harmless.
5. **Diagnostics:** Log every schedule, fire, skip (with reason) and post with the reminder ID, so a missed reminder can be traced from `logcat`.

---

## 5. Module Breakdown

Split the application into isolated packages so changes in voice parsing, UI, storage, or system services do not break unrelated features:

| Package / File | Responsibility | Allowed Dependencies |
|---|---|---|
| **`com.myassistant.intent`** | **Domain Parsing & Dispatching** | Only standard Java/Kotlin, `android.provider.AlarmClock`, and `ReminderRepository` interface |
| `IntentModel.kt` | Pure data structures: `IntentType`, `ItemType`, `ParsedCommand`, `CommandResult`. | None |
| `RegexIntentMatcher.kt` | Stateless pure-Kotlin regex engine for Reminders, Timers, Alarms, duration math, and date/time resolution, including order-independent phrasing. Unit-tested on JVM against the Phrasing Variants table without the Android framework. | `IntentModel` |
| `ActionDispatcher.kt` | Executes `ParsedCommand`: Clock intents for alarms/timers (+ record), `ReminderRepository` scheduling for reminders; formats user-facing confirmation strings. | `IntentModel`, `ReminderRepository` |
| **`com.myassistant.data`** | **Local Persistence & Alarm Scheduling** | Room, Coroutines, `AlarmManager`, WorkManager, `ReminderBroadcastReceiver` |
| `ReminderEntity.kt` | `@Entity` table definition (`reminders`) with `ItemType` type converter. | `IntentModel` (for `ItemType`) |
| `ReminderDao.kt` | Room `@Dao` queries and reactive `Flow` streams. | `ReminderEntity` |
| `AppDatabase.kt` | Room database configuration and singleton provider. | `ReminderEntity`, `ReminderDao` |
| `ReminderRepository.kt` | Single source of truth coordinating Room writes, `AlarmManager` `PendingIntent` scheduling/cancellation, and `reconcile()`. | `ReminderDao`, Android `AlarmManager` |
| `ReminderReconcileWorker.kt` | Periodic (15 min) WorkManager job that calls `ReminderRepository.reconcile()`. | `ReminderRepository`, WorkManager |
| **`com.myassistant.receiver`** | **Background Alert Delivery** | Android `NotificationManager`, `ReminderRepository` |
| `ReminderBroadcastReceiver.kt` | Handles `ACTION_FIRE_REMINDER` (idempotent fire path, builds notification) and `ACTION_COMPLETE_REMINDER` (marks done & cancels notification and alarm). | `ReminderRepository`, `MainActivity` |
| `BootReceiver.kt` | Handles `BOOT_COMPLETED` and `MY_PACKAGE_REPLACED` by running `reconcile()`. | `ReminderRepository` |
| **`com.myassistant.speech`** | **Audio Input / Output Engine** | Android `SpeechRecognizer`, `TextToSpeech`, `RegexIntentMatcher`, `ActionDispatcher` |
| `SpeechManager.kt` | Manages `SpeechRecognizer` lifecycle, `SpeechUiState` `StateFlow`, partial transcripts, RMS normalization, text query execution, and TTS trigger gating. | `RegexIntentMatcher`, `ActionDispatcher`, `TextToSpeechHelper` |
| `TextToSpeechHelper.kt` | Wraps `TextToSpeech` initialization, speaking (`QUEUE_FLUSH`), and reactive `StateFlow<Boolean>` mute state. | Android `TextToSpeech` |
| **`com.myassistant.service`** | **System Assistant Integration** | Android `VoiceInteraction*`, `SpeechManager`, `AssistantOverlayContent` |
| `AssistantVoiceInteractionService.kt` | System default-assistant entry point and active-assistant settings check. | Android `VoiceInteractionService` |
| `AssistantSessionService.kt` | Factory creating `AssistantVoiceSession`. | `AssistantVoiceSession` |
| `AssistantVoiceSession.kt` | Bridges `VoiceInteractionSession` window lifecycle (`LifecycleOwner`, `SavedStateRegistryOwner`, `ViewModelStoreOwner`) to Compose `AssistantOverlayContent`. | `SpeechManager`, `TextToSpeechHelper`, `AssistantOverlayContent` |
| `AssistantRecognitionService.kt` | System manifest-declared `RecognitionService` contract stub for `voice_interaction_service.xml`. | Android `RecognitionService` |
| **`com.myassistant.ui`** | **Presentation Layer (Jetpack Compose)** | ViewModels / state holders, theme, components |
| `theme/` (`Color.kt`, `Type.kt`, `Theme.kt`) | Centralized dark Material 3 palette, typography scale, and system bar configuration. | Compose Material 3 |
| `components/WaveformVisualizer.kt` | Pure stateless Canvas composable rendering 28 RMS-driven animated audio bars. | `theme` |
| `components/AssistantOverlayContent.kt` | Reusable voice sheet UI rendering `SpeechUiState` and forwarding user actions via callbacks. | `SpeechUiState`, `WaveformVisualizer`, `theme` |
| `MainScreen.kt` | Dashboard UI (Scaffold, settings bar, command chips, input bar, Active/Done `HorizontalPager`, item cards, health banner, mic FAB, overlay host). | `ReminderRepository`, `SpeechManager`, `TextToSpeechHelper`, `AssistantOverlayContent` |
| **`com.myassistant`** | **App Entry & Wiring** | All top-level modules |
| `MyAssistantApplication.kt` | Initializes and wires `AppDatabase`, `ReminderRepository`, `ActionDispatcher`, `TextToSpeechHelper`, and `SpeechManager`; enqueues the periodic reconcile worker. | `data`, `intent`, `speech` |
| `MainActivity.kt` | Single-top activity handling launcher and `ACTION_ASSIST`/`ACTION_VOICE_COMMAND` intents and resetting session state across lifecycle events. | `MyAssistantApplication`, `MainScreen` |

---

## Change Log

- **2026-12-16 (v2)**
  - Name unified to "My Assistant"; `AuraVoiceApplication` -> `MyAssistantApplication`; package `com.example` -> `com.myassistant`.
  - Added Target & Build Assumptions (Galaxy M34 5G, Android 16, personal use, English only).
  - Alarms and timers now use the native Clock app only; removed internal scheduling, notification and ringtone for them (record only).
  - Added Reminder Delivery Guarantee: `notified_at_ms`, deterministic IDs, idempotent fire path, reconciliation (resume, boot, 15-min worker), battery/exact-alarm/notification health banner, logging.
  - Parser: order-independent phrasing, relative-duration reminders, spelled-out numbers, unit abbreviations, "about" stripped from titles, seed test-case table.
  - UI aligned with the owner's layout notes: ~1/3 top and ~2/3 tabs, direct settings navigation (setup dialog removed), Done on the left and Delete on the right of each card, late items in a different color, small floating mic.
