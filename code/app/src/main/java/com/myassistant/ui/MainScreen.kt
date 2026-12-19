package com.myassistant.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.myassistant.data.DeliveryHealthState
import com.myassistant.data.ReminderEntity
import com.myassistant.data.ReminderRepository
import com.myassistant.intent.ItemType
import com.myassistant.service.AssistantVoiceInteractionService
import com.myassistant.speech.SpeechManager
import com.myassistant.speech.SpeechUiState
import com.myassistant.speech.TextToSpeechHelper
import com.myassistant.ui.components.AssistantOverlayContent
import com.myassistant.ui.theme.AmberWarning
import com.myassistant.ui.theme.BackgroundDark
import com.myassistant.ui.theme.CyanAccent
import com.myassistant.ui.theme.GreenSuccess
import com.myassistant.ui.theme.PurpleSecondary
import com.myassistant.ui.theme.RedError
import com.myassistant.ui.theme.SurfaceDark
import com.myassistant.ui.theme.SurfaceElevated
import com.myassistant.ui.theme.SurfaceStroke
import com.myassistant.ui.theme.TextMuted
import com.myassistant.ui.theme.TextPrimary
import com.myassistant.ui.theme.TextSecondary
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private val SAMPLE_COMMANDS = listOf(
    "Remind me in 10 mins to stretch",
    "Set a 5 minute timer",
    "Wake me up at 7 am"
)

private var batteryPromptRequestedInProcess = false

@Composable
fun MainScreen(
    repository: ReminderRepository,
    speechManager: SpeechManager,
    ttsHelper: TextToSpeechHelper,
    launchAssistTrigger: Int
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val coroutineScope = rememberCoroutineScope()
    val keyboardController = LocalSoftwareKeyboardController.current

    val allItems by repository.allItems.collectAsStateWithLifecycle(initialValue = emptyList())
    val healthState by repository.healthState.collectAsStateWithLifecycle()
    val speechState by speechManager.uiState.collectAsStateWithLifecycle()
    val isMuted by ttsHelper.isMuted.collectAsStateWithLifecycle()

    var isOverlayVisible by remember { mutableStateOf(false) }
    var commandText by remember { mutableStateOf("") }
    var isDefaultAssistant by remember {
        mutableStateOf(AssistantVoiceInteractionService.isActiveAssistant(context))
    }

    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000L)
            nowMs = System.currentTimeMillis()
        }
    }

    // Refresh assistant status & health on resume
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                isDefaultAssistant = AssistantVoiceInteractionService.isActiveAssistant(context)
                repository.refreshHealthState()
                nowMs = System.currentTimeMillis()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Request POST_NOTIFICATIONS on Android 13+ and battery optimization exemption once
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        repository.refreshHealthState()
    }

    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        if (!batteryPromptRequestedInProcess && repository.isBatteryOptimizationActive()) {
            batteryPromptRequestedInProcess = true
            requestBatteryExemption(context)
        }
    }

    val audioPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        speechManager.reset()
        isOverlayVisible = true
        if (granted) {
            speechManager.startListening()
        } else {
            speechManager.emitPermissionError(context.getString(R.string.permission_audio_denied))
        }
    }

    val startVoiceCapture: () -> Unit = {
        val hasAudio = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (hasAudio) {
            speechManager.reset()
            isOverlayVisible = true
            speechManager.startListening()
        } else {
            audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    // Handle hardware ACTION_ASSIST / ACTION_VOICE_COMMAND launches
    LaunchedEffect(launchAssistTrigger) {
        if (launchAssistTrigger > 0) {
            startVoiceCapture()
        }
    }

    val runTextQuery: (String) -> Unit = { raw ->
        val trimmed = raw.trim()
        if (trimmed.isNotEmpty()) {
            keyboardController?.hide()
            speechManager.reset()
            isOverlayVisible = true
            speechManager.executeTextCommand(trimmed)
        }
    }

    val dismissOverlay: () -> Unit = {
        speechManager.reset()
        isOverlayVisible = false
    }

    if (isOverlayVisible) {
        BackHandler {
            dismissOverlay()
        }
    }

    val activeItems = remember(allItems) { allItems.filter { !it.isCompleted } }
    val doneItems = remember(allItems) { allItems.filter { it.isCompleted } }
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { 2 })

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = BackgroundDark,
        contentWindowInsets = WindowInsets.safeDrawing
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 600.dp)
            ) {
                // --- Top ~1/3: Logo, Assistant Settings Bar, Examples, Manual Command Box ---
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    TopHeaderBar(
                        isMuted = isMuted,
                        onToggleMute = { ttsHelper.toggleMute() }
                    )

                    DefaultAssistantSettingsBar(
                        isActive = isDefaultAssistant,
                        onClick = { openVoiceInputSettings(context) }
                    )

                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(vertical = 2.dp)
                    ) {
                        items(SAMPLE_COMMANDS) { example ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = SurfaceElevated,
                                border = BorderStroke(1.dp, SurfaceStroke),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { runTextQuery(example) }
                                    .testTag("sample_chip_${example.take(12)}")
                            ) {
                                Text(
                                    text = example,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = CyanAccent,
                                    maxLines = 1,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                )
                            }
                        }
                    }

                    OutlinedTextField(
                        value = commandText,
                        onValueChange = { commandText = it },
                        singleLine = true,
                        placeholder = {
                            Text(
                                text = stringResource(R.string.command_input_placeholder),
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        trailingIcon = {
                            IconButton(
                                onClick = {
                                    val query = commandText
                                    commandText = ""
                                    runTextQuery(query)
                                },
                                enabled = commandText.isNotBlank(),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("send_command_button")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.Send,
                                    contentDescription = stringResource(R.string.send_command_cd),
                                    tint = if (commandText.isNotBlank()) CyanAccent else TextMuted
                                )
                            }
                        },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(
                            onSend = {
                                if (commandText.isNotBlank()) {
                                    val query = commandText
                                    commandText = ""
                                    runTextQuery(query)
                                }
                            }
                        ),
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = SurfaceDark,
                            unfocusedContainerColor = SurfaceDark,
                            focusedBorderColor = CyanAccent,
                            unfocusedBorderColor = SurfaceStroke,
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary,
                            cursorColor = CyanAccent
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("command_input_field")
                    )
                }

                // --- Bottom ~2/3: Health Banner + Active/Done Tabs & Pager ---
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                ) {
                    if (healthState.hasIssues) {
                        HealthBanner(
                            healthState = healthState,
                            onFixNotifications = { openNotificationSettings(context) },
                            onFixExactAlarms = { openExactAlarmSettings(context) },
                            onFixBattery = { requestBatteryExemption(context) },
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                        )
                    }

                    TabRow(
                        selectedTabIndex = pagerState.currentPage,
                        containerColor = BackgroundDark,
                        contentColor = CyanAccent,
                        indicator = { tabPositions ->
                            TabRowDefaults.SecondaryIndicator(
                                modifier = Modifier.tabIndicatorOffset(tabPositions[pagerState.currentPage]),
                                height = 2.5.dp,
                                color = CyanAccent
                            )
                        },
                        divider = {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(1.dp)
                                    .background(SurfaceStroke)
                            )
                        }
                    ) {
                        Tab(
                            selected = pagerState.currentPage == 0,
                            onClick = { coroutineScope.launch { pagerState.animateScrollToPage(0) } },
                            modifier = Modifier.testTag("tab_active"),
                            text = {
                                Text(
                                    text = stringResource(R.string.tab_active, activeItems.size),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (pagerState.currentPage == 0) CyanAccent else TextSecondary
                                )
                            }
                        )
                        Tab(
                            selected = pagerState.currentPage == 1,
                            onClick = { coroutineScope.launch { pagerState.animateScrollToPage(1) } },
                            modifier = Modifier.testTag("tab_done"),
                            text = {
                                Text(
                                    text = stringResource(R.string.tab_done, doneItems.size),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (pagerState.currentPage == 1) GreenSuccess else TextSecondary
                                )
                            }
                        )
                    }

                    HorizontalPager(
                        state = pagerState,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    ) { page ->
                        if (page == 0) {
                            ActiveItemsList(
                                items = activeItems,
                                nowMs = nowMs,
                                onMarkDone = { item ->
                                    coroutineScope.launch { repository.markCompleted(item.id, true) }
                                },
                                onDelete = { item ->
                                    coroutineScope.launch { repository.deleteItem(item.id) }
                                },
                                onTrySample = {
                                    runTextQuery(context.getString(R.string.sample_reminder_command))
                                }
                            )
                        } else {
                            DoneItemsList(
                                items = doneItems,
                                onDelete = { item ->
                                    coroutineScope.launch { repository.deleteItem(item.id) }
                                },
                                onClearAll = {
                                    coroutineScope.launch { repository.deleteCompleted() }
                                }
                            )
                        }
                    }
                }
            }

            // Floating small microphone FAB when overlay is closed
            if (!isOverlayVisible) {
                SmallFloatingActionButton(
                    onClick = startVoiceCapture,
                    containerColor = CyanAccent,
                    contentColor = Color(0xFF03151A),
                    shape = CircleShape,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .navigationBarsPadding()
                        .padding(end = 20.dp, bottom = 20.dp)
                        .minimumInteractiveComponentSize()
                        .testTag("mic_fab")
                ) {
                    Icon(
                        imageVector = Icons.Default.Mic,
                        contentDescription = stringResource(R.string.mic_fab_cd),
                        modifier = Modifier.size(22.dp)
                    )
                }
            }

            // In-App Voice Overlay
            AnimatedVisibility(
                visible = isOverlayVisible,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.fillMaxSize()
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.6f))
                        .clickable(onClick = dismissOverlay)
                )
            }

            AnimatedVisibility(
                visible = isOverlayVisible,
                enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
                exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(),
                modifier = Modifier.align(Alignment.BottomCenter)
            ) {
                AssistantOverlayContent(
                    uiState = speechState,
                    isMuted = isMuted,
                    onToggleMute = { ttsHelper.toggleMute() },
                    onMicClick = {
                        if (speechState is SpeechUiState.Listening) {
                            speechManager.stopListening()
                        } else {
                            startVoiceCapture()
                        }
                    },
                    onClose = dismissOverlay
                )
            }
        }
    }
}

@Composable
private fun TopHeaderBar(
    isMuted: Boolean,
    onToggleMute: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Image(
                painter = painterResource(id = R.drawable.ic_assistant_logo),
                contentDescription = stringResource(R.string.app_name),
                modifier = Modifier.size(40.dp)
            )

            Column {
                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.headlineSmall,
                    color = TextPrimary
                )
                Text(
                    text = stringResource(R.string.engine_label),
                    style = MaterialTheme.typography.labelSmall,
                    color = CyanAccent
                )
            }
        }

        IconButton(
            onClick = onToggleMute,
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .testTag("mute_toggle_button")
        ) {
            Icon(
                imageVector = if (isMuted) {
                    Icons.AutoMirrored.Filled.VolumeOff
                } else {
                    Icons.AutoMirrored.Filled.VolumeUp
                },
                contentDescription = stringResource(
                    if (isMuted) R.string.unmute_tts_cd else R.string.mute_tts_cd
                ),
                tint = if (isMuted) TextMuted else CyanAccent
            )
        }
    }
}

@Composable
private fun DefaultAssistantSettingsBar(
    isActive: Boolean,
    onClick: () -> Unit
) {
    val accent = if (isActive) GreenSuccess else CyanAccent
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = accent.copy(alpha = 0.09f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.35f)),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .testTag("default_assistant_bar")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(accent)
                )
                Column {
                    Text(
                        text = stringResource(
                            if (isActive) {
                                R.string.settings_assistant_active
                            } else {
                                R.string.settings_assistant_inactive
                            }
                        ),
                        style = MaterialTheme.typography.titleSmall,
                        color = accent
                    )
                    Text(
                        text = stringResource(
                            if (isActive) {
                                R.string.settings_assistant_subtitle_active
                            } else {
                                R.string.settings_assistant_subtitle_inactive
                            }
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Icon(
                imageVector = Icons.Default.Settings,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun HealthBanner(
    healthState: DeliveryHealthState,
    onFixNotifications: () -> Unit,
    onFixExactAlarms: () -> Unit,
    onFixBattery: () -> Unit,
    modifier: Modifier = Modifier
) {
    val (message, fixAction) = when {
        healthState.notificationsBlocked ->
            stringResource(R.string.health_notifications_blocked) to onFixNotifications
        healthState.exactAlarmsUnavailable ->
            stringResource(R.string.health_exact_alarm_disabled) to onFixExactAlarms
        else ->
            stringResource(R.string.health_battery_optimized) to onFixBattery
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("health_banner"),
        shape = RoundedCornerShape(12.dp),
        color = AmberWarning.copy(alpha = 0.12f),
        border = BorderStroke(1.dp, AmberWarning.copy(alpha = 0.45f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Default.WarningAmber,
                contentDescription = null,
                tint = AmberWarning,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = TextPrimary,
                modifier = Modifier.weight(1f)
            )
            TextButton(
                onClick = fixAction,
                modifier = Modifier.testTag("health_fix_button")
            ) {
                Text(
                    text = stringResource(R.string.health_fix_action),
                    style = MaterialTheme.typography.labelMedium,
                    color = AmberWarning
                )
            }
        }
    }
}

@Composable
private fun ActiveItemsList(
    items: List<ReminderEntity>,
    nowMs: Long,
    onMarkDone: (ReminderEntity) -> Unit,
    onDelete: (ReminderEntity) -> Unit,
    onTrySample: () -> Unit
) {
    if (items.isEmpty()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Schedule,
                    contentDescription = null,
                    tint = TextMuted,
                    modifier = Modifier.size(42.dp)
                )
                Text(
                    text = stringResource(R.string.empty_active_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary
                )
                Text(
                    text = stringResource(R.string.empty_active_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
                Button(
                    onClick = onTrySample,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CyanAccent.copy(alpha = 0.16f),
                        contentColor = CyanAccent
                    ),
                    border = BorderStroke(1.dp, CyanAccent.copy(alpha = 0.5f)),
                    modifier = Modifier.testTag("try_sample_button")
                ) {
                    Text(text = stringResource(R.string.try_sample_reminder))
                }
            }
        }
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 88.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        items(items, key = { it.id }) { item ->
            val isLate = item.triggerTimeMs < nowMs
            ScheduledItemCard(
                item = item,
                isLate = isLate,
                onMarkDone = { onMarkDone(item) },
                onDelete = { onDelete(item) }
            )
        }
    }
}

@Composable
private fun DoneItemsList(
    items: List<ReminderEntity>,
    onDelete: (ReminderEntity) -> Unit,
    onClearAll: () -> Unit
) {
    if (items.isEmpty()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.CheckCircle,
                    contentDescription = null,
                    tint = TextMuted,
                    modifier = Modifier.size(40.dp)
                )
                Text(
                    text = stringResource(R.string.empty_done_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary
                )
                Text(
                    text = stringResource(R.string.empty_done_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
            }
        }
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 88.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        items(items, key = { it.id }) { item ->
            ScheduledItemCard(
                item = item,
                isLate = false,
                onMarkDone = null,
                onDelete = { onDelete(item) }
            )
        }
        item {
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                TextButton(
                    onClick = onClearAll,
                    modifier = Modifier.testTag("clear_all_completed_button")
                ) {
                    Text(
                        text = stringResource(R.string.clear_all_completed),
                        style = MaterialTheme.typography.labelMedium,
                        color = RedError
                    )
                }
            }
        }
    }
}

@Composable
private fun ScheduledItemCard(
    item: ReminderEntity,
    isLate: Boolean,
    onMarkDone: (() -> Unit)?,
    onDelete: () -> Unit
) {
    val accent = when {
        item.isCompleted -> GreenSuccess
        isLate -> RedError
        else -> CyanAccent
    }

    val typeIcon = when (item.itemType) {
        ItemType.ALARM -> Icons.Default.Alarm
        ItemType.TIMER -> Icons.Default.Timer
        ItemType.REMINDER -> Icons.Default.Schedule
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("item_card_${item.id}"),
        shape = RoundedCornerShape(12.dp),
        color = SurfaceDark,
        border = BorderStroke(
            width = 1.dp,
            color = if (isLate && !item.isCompleted) RedError.copy(alpha = 0.65f) else SurfaceStroke
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Left: Mark Done button (or Green tick for completed)
            if (item.isCompleted) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Icon(
                        imageVector = Icons.Default.CheckCircle,
                        contentDescription = null,
                        tint = GreenSuccess,
                        modifier = Modifier.size(22.dp)
                    )
                }
            } else {
                IconButton(
                    onClick = { onMarkDone?.invoke() },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("mark_done_button_${item.id}")
                ) {
                    Icon(
                        imageVector = Icons.Default.RadioButtonUnchecked,
                        contentDescription = stringResource(R.string.mark_done_cd),
                        tint = accent,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.width(4.dp))

            // Middle: Bold title + scheduled time + badges
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = if (item.isCompleted) TextSecondary else TextPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (item.itemType != ItemType.REMINDER) {
                        val badgeColor = if (item.itemType == ItemType.ALARM) AmberWarning else PurpleSecondary
                        ItemBadge(text = item.itemType.name, color = badgeColor)
                    }
                    if (!item.isCompleted && isLate) {
                        ItemBadge(text = stringResource(R.string.past_due_badge), color = RedError)
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = typeIcon,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(13.dp)
                    )
                    Text(
                        text = formatCardTimestamp(item.triggerTimeMs),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (!item.isCompleted && isLate) RedError else TextSecondary
                    )
                }
            }

            // Right: Delete button
            IconButton(
                onClick = onDelete,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("delete_item_button_${item.id}")
            ) {
                Icon(
                    imageVector = Icons.Default.DeleteOutline,
                    contentDescription = stringResource(R.string.delete_item_cd),
                    tint = TextMuted,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
private fun ItemBadge(text: String, color: Color) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(5.dp))
            .background(color.copy(alpha = 0.15f))
            .border(1.dp, color.copy(alpha = 0.45f), RoundedCornerShape(5.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = color
        )
    }
}

private fun formatCardTimestamp(epochMs: Long): String {
    val targetCal = Calendar.getInstance().apply { timeInMillis = epochMs }
    val todayCal = Calendar.getInstance()
    val isToday = targetCal.get(Calendar.YEAR) == todayCal.get(Calendar.YEAR) &&
        targetCal.get(Calendar.DAY_OF_YEAR) == todayCal.get(Calendar.DAY_OF_YEAR)

    val timeStr = SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(epochMs))
    return if (isToday) {
        "Today at $timeStr"
    } else {
        val dateStr = SimpleDateFormat("EEE, MMM d", Locale.getDefault()).format(Date(epochMs))
        "$dateStr at $timeStr"
    }
}

private fun openVoiceInputSettings(context: Context) {
    val voiceIntent = Intent(Settings.ACTION_VOICE_INPUT_SETTINGS).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    try {
        context.startActivity(voiceIntent)
    } catch (_: Throwable) {
        val fallback = Intent(Settings.ACTION_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(fallback) }
    }
}

private fun openNotificationSettings(context: Context) {
    val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        }
    } else {
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.parse("package:${context.packageName}")
        }
    }.apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
    runCatching { context.startActivity(intent) }
}

private fun openExactAlarmSettings(context: Context) {
    val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
            data = Uri.parse("package:${context.packageName}")
        }
    } else {
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.parse("package:${context.packageName}")
        }
    }.apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
    runCatching { context.startActivity(intent) }
}

private fun requestBatteryExemption(context: Context) {
    val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
        data = Uri.parse("package:${context.packageName}")
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    try {
        context.startActivity(intent)
    } catch (_: Throwable) {
        val fallback = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(fallback) }
    }
}
