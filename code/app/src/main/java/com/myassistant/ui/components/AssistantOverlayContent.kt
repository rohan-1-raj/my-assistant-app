package com.myassistant.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.myassistant.intent.CommandResult
import com.myassistant.intent.IntentType
import com.myassistant.speech.SpeechUiState
import com.myassistant.ui.theme.AmberWarning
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

@Composable
fun AssistantOverlayContent(
    uiState: SpeechUiState,
    isMuted: Boolean,
    onToggleMute: () -> Unit,
    onMicClick: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isListening = uiState is SpeechUiState.Listening
    val rmsLevel = (uiState as? SpeechUiState.Listening)?.rmsLevel ?: 0.08f

    val statusDotColor by animateColorAsState(
        targetValue = when (uiState) {
            is SpeechUiState.Listening -> CyanAccent
            is SpeechUiState.Processing -> PurpleSecondary
            is SpeechUiState.Completed -> if (uiState.result.isSuccess) GreenSuccess else AmberWarning
            is SpeechUiState.Error -> RedError
            is SpeechUiState.Idle -> TextMuted
        },
        label = "status_dot_color"
    )

    val statusLabel = when (uiState) {
        is SpeechUiState.Listening -> stringResource(R.string.status_listening)
        is SpeechUiState.Processing -> stringResource(R.string.status_processing)
        is SpeechUiState.Completed -> if (uiState.result.isSuccess) {
            stringResource(R.string.status_completed)
        } else {
            stringResource(R.string.status_notice)
        }
        is SpeechUiState.Error -> stringResource(R.string.status_error)
        is SpeechUiState.Idle -> stringResource(R.string.status_ready)
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .widthIn(max = 600.dp)
            .testTag("assistant_overlay_sheet"),
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        color = SurfaceDark,
        border = BorderStroke(1.dp, SurfaceStroke),
        tonalElevation = 8.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Drag handle pill
            Box(
                modifier = Modifier
                    .width(36.dp)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(SurfaceStroke)
            )

            Spacer(modifier = Modifier.height(12.dp))

            // Header bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(statusDotColor)
                    )
                    Text(
                        text = statusLabel,
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onToggleMute,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("overlay_mute_button")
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

                    IconButton(
                        onClick = onClose,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("overlay_close_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = stringResource(R.string.close_overlay_cd),
                            tint = TextSecondary
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Audio waveform
            WaveformVisualizer(
                isListening = isListening,
                rmsLevel = rmsLevel
            )

            Spacer(modifier = Modifier.height(14.dp))

            // Transcript / Status Card
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = SurfaceElevated,
                border = BorderStroke(1.dp, SurfaceStroke)
            ) {
                Box(modifier = Modifier.padding(16.dp)) {
                    when (uiState) {
                        is SpeechUiState.Idle -> {
                            Text(
                                text = stringResource(R.string.idle_prompt),
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextSecondary
                            )
                        }

                        is SpeechUiState.Listening -> {
                            val text = if (uiState.partialText.isNotBlank()) {
                                "\"${uiState.partialText}\""
                            } else {
                                stringResource(R.string.listening_hint)
                            }
                            Text(
                                text = text,
                                style = MaterialTheme.typography.bodyLarge,
                                color = if (uiState.partialText.isNotBlank()) TextPrimary else TextSecondary
                            )
                        }

                        is SpeechUiState.Processing -> {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.dp,
                                    color = CyanAccent
                                )
                                Text(
                                    text = "\"${uiState.transcribedText}\"",
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = TextPrimary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        is SpeechUiState.Completed -> {
                            CompletedResultCard(result = uiState.result)
                        }

                        is SpeechUiState.Error -> {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.ErrorOutline,
                                    contentDescription = null,
                                    tint = RedError
                                )
                                Text(
                                    text = uiState.message,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = RedError
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            // Central Mic Orb Button
            MicOrbButton(
                isListening = isListening,
                onClick = onMicClick
            )
        }
    }
}

@Composable
private fun CompletedResultCard(result: CommandResult) {
    val intentLabel = when (result.actionType) {
        IntentType.SET_TIMER -> "TIMER"
        IntentType.SET_ALARM -> "ALARM"
        IntentType.CREATE_REMINDER -> "REMINDER"
        IntentType.UNKNOWN -> "GENERAL"
    }
    val intentColor = when (result.actionType) {
        IntentType.SET_TIMER -> PurpleSecondary
        IntentType.SET_ALARM -> AmberWarning
        IntentType.CREATE_REMINDER -> CyanAccent
        IntentType.UNKNOWN -> TextMuted
    }
    val intentIcon = when (result.actionType) {
        IntentType.SET_TIMER -> Icons.Default.Timer
        IntentType.SET_ALARM -> Icons.Default.Alarm
        IntentType.CREATE_REMINDER -> Icons.Default.Schedule
        IntentType.UNKNOWN -> Icons.Default.ErrorOutline
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                OverlayBadge(text = intentLabel, color = intentColor)
                OverlayBadge(text = stringResource(R.string.fast_regex_badge), color = GreenSuccess)
            }
            Icon(
                imageVector = if (result.isSuccess) Icons.Default.CheckCircle else intentIcon,
                contentDescription = null,
                tint = if (result.isSuccess) GreenSuccess else AmberWarning,
                modifier = Modifier.size(20.dp)
            )
        }

        Text(
            text = result.message,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            color = if (result.isSuccess) TextPrimary else AmberWarning
        )

        val heard = result.command?.rawQuery
        if (!heard.isNullOrBlank()) {
            Text(
                text = stringResource(R.string.heard_prefix, heard),
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )
        }
    }
}

@Composable
private fun OverlayBadge(text: String, color: Color) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(color.copy(alpha = 0.16f))
            .border(1.dp, color.copy(alpha = 0.45f), RoundedCornerShape(6.dp))
            .padding(horizontal = 8.dp, vertical = 3.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = color
        )
    }
}

@Composable
private fun MicOrbButton(
    isListening: Boolean,
    onClick: () -> Unit
) {
    val transition = rememberInfiniteTransition(label = "mic_pulse")
    val pulseScale by transition.animateFloat(
        initialValue = 1f,
        targetValue = if (isListening) 1.12f else 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 750),
            repeatMode = RepeatMode.Reverse
        ),
        label = "mic_pulse_scale"
    )

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.size(80.dp)
    ) {
        if (isListening) {
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .scale(pulseScale)
                    .clip(CircleShape)
                    .background(CyanAccent.copy(alpha = 0.2f))
            )
        }
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(62.dp)
                .clip(CircleShape)
                .background(
                    brush = if (isListening) {
                        Brush.linearGradient(listOf(RedError, PurpleSecondary))
                    } else {
                        Brush.linearGradient(listOf(CyanAccent, PurpleSecondary))
                    }
                )
                .clickable(onClick = onClick)
                .testTag("mic_orb_button")
        ) {
            Icon(
                imageVector = if (isListening) Icons.Default.Stop else Icons.Default.Mic,
                contentDescription = stringResource(R.string.mic_fab_cd),
                tint = Color.White,
                modifier = Modifier.size(28.dp)
            )
        }
    }
}
