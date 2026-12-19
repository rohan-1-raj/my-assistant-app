package com.myassistant.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.unit.dp
import com.myassistant.ui.theme.CyanAccent
import com.myassistant.ui.theme.PurpleSecondary
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

@Composable
fun WaveformVisualizer(
    isListening: Boolean,
    rmsLevel: Float,
    modifier: Modifier = Modifier
) {
    var phaseTick by remember { mutableLongStateOf(0L) }

    LaunchedEffect(isListening) {
        if (isListening) {
            while (true) {
                phaseTick += 1L
                delay(45L)
            }
        }
    }

    val targetAmplitude = if (isListening) rmsLevel.coerceIn(0.12f, 1.0f) else 0.08f
    val animatedAmplitude by animateFloatAsState(
        targetValue = targetAmplitude,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "waveform_amplitude"
    )

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(52.dp)
    ) {
        val barCount = 28
        val totalWidth = size.width
        val totalHeight = size.height
        val slotWidth = totalWidth / barCount
        val barWidth = (slotWidth * 0.52f).coerceAtLeast(3.dp.toPx())
        val cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)

        val brush = Brush.horizontalGradient(
            colors = listOf(PurpleSecondary, CyanAccent, PurpleSecondary)
        )

        for (i in 0 until barCount) {
            val centerFactor = 1f - abs((i - (barCount - 1) / 2f) / (barCount / 2f)) * 0.45f
            val wave = if (isListening) {
                0.55f + 0.45f * sin((i * 0.55f) + (phaseTick * 0.35f)).toFloat()
            } else {
                0.22f + 0.12f * sin(i * (PI.toFloat() / 6f))
            }

            val barFraction = (animatedAmplitude * centerFactor * wave).coerceIn(0.10f, 1.0f)
            val barHeight = (totalHeight * barFraction).coerceAtLeast(4.dp.toPx())
            val left = i * slotWidth + (slotWidth - barWidth) / 2f
            val top = (totalHeight - barHeight) / 2f

            drawRoundRect(
                brush = brush,
                topLeft = Offset(left, top),
                size = Size(barWidth, barHeight),
                cornerRadius = cornerRadius,
                alpha = if (isListening) 0.95f else 0.45f
            )
        }
    }
}
