package com.example.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.VoiceState
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun VoiceOrbButton(
    voiceState: VoiceState,
    rmsLevel: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    orbSize: Dp = 200.dp,
) {
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    val tertiary = MaterialTheme.colorScheme.tertiary
    val surfaceHigh = MaterialTheme.colorScheme.surfaceContainerHigh

    val infiniteTransition = rememberInfiniteTransition(label = "voice_orb")
    val pulse by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = when (voiceState) {
                    VoiceState.LISTENING -> 1100
                    VoiceState.THINKING -> 850
                    VoiceState.SPEAKING -> 1000
                    VoiceState.IDLE -> 3200
                },
                easing = FastOutSlowInEasing,
            ),
            repeatMode = RepeatMode.Restart,
        ),
        label = "orb_pulse",
    )
    val rotation by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = if (voiceState == VoiceState.THINKING) 2600 else 12000,
                easing = LinearEasing,
            ),
            repeatMode = RepeatMode.Restart,
        ),
        label = "orb_rotation",
    )
    val animatedRms by animateFloatAsState(
        targetValue = when (voiceState) {
            VoiceState.LISTENING -> rmsLevel.coerceIn(0.15f, 1f)
            VoiceState.SPEAKING -> 0.55f
            VoiceState.THINKING -> 0.4f
            VoiceState.IDLE -> 0.08f
        },
        animationSpec = spring(stiffness = 280f, dampingRatio = 0.72f),
        label = "orb_rms",
    )

    val coreColor = when (voiceState) {
        VoiceState.LISTENING -> secondary
        VoiceState.THINKING -> primary
        VoiceState.SPEAKING -> primary
        VoiceState.IDLE -> primary
    }
    val secondaryRing = when (voiceState) {
        VoiceState.LISTENING -> primary
        VoiceState.SPEAKING -> secondary
        VoiceState.THINKING -> tertiary
        VoiceState.IDLE -> secondary
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(orbSize)
            .clip(CircleShape)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(bounded = true, color = primary),
                role = Role.Button,
                onClickLabel = stringResource(R.string.cd_voice_orb),
                onClick = onClick,
            )
            .testTag("voice_orb_button"),
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val maxRadius = size.minDimension / 2f

            // Ambient radial halo
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        coreColor.copy(alpha = 0.24f + animatedRms * 0.2f),
                        secondaryRing.copy(alpha = 0.08f),
                        Color.Transparent,
                    ),
                    center = center,
                    radius = maxRadius,
                ),
                radius = maxRadius,
                center = center,
            )

            // Bright neon acoustic halo ring
            val neonCyan = Color(0xFF35E8FF)
            val neonViolet = Color(0xFFB388FF)
            val activeGlow = if (voiceState == VoiceState.IDLE) 0.48f else 0.96f
            drawCircle(
                color = neonCyan.copy(alpha = activeGlow * (0.55f + pulse * 0.35f)),
                radius = maxRadius * 0.91f,
                center = center,
                style = Stroke(width = (2.4f + animatedRms * 1.8f).dp.toPx()),
            )
            drawCircle(
                color = neonViolet.copy(alpha = activeGlow * 0.34f),
                radius = maxRadius * 0.84f,
                center = center,
                style = Stroke(width = 1.2.dp.toPx()),
            )

            // Orbiting audio dots react to voice activity
            val dotOrbit = maxRadius * 0.91f
            for (i in 0 until 10) {
                val angle = (rotation * (if (voiceState == VoiceState.THINKING) 1.4f else 1f) + i * 36f) * (PI / 180f)
                val wave = (sin(pulse * 2f * PI + i * 0.8f) + 1f) / 2f
                val dotRadius = (2.0f + wave.toFloat() * (1.8f + animatedRms * 1.6f)).dp.toPx()
                val dotCenter = Offset(
                    x = center.x + cos(angle).toFloat() * dotOrbit,
                    y = center.y + sin(angle).toFloat() * dotOrbit,
                )
                drawCircle(
                    color = if (i % 2 == 0) neonCyan.copy(alpha = activeGlow) else neonViolet.copy(alpha = activeGlow * 0.9f),
                    radius = dotRadius,
                    center = dotCenter,
                )
            }

            // Expanding wave rings
            val ringCount = if (voiceState == VoiceState.IDLE) 2 else 3
            for (i in 0 until ringCount) {
                val phase = (pulse + i.toFloat() / ringCount) % 1f
                val radius = maxRadius * (0.48f + phase * 0.48f)
                val alpha = ((1f - phase) * (if (voiceState == VoiceState.IDLE) 0.22f else 0.55f))
                    .coerceIn(0f, 1f)
                drawCircle(
                    color = (if (i % 2 == 0) coreColor else secondaryRing).copy(alpha = alpha),
                    radius = radius,
                    center = center,
                    style = Stroke(width = if (voiceState == VoiceState.IDLE) 1.5.dp.toPx() else 2.5.dp.toPx()),
                )
            }

            // Rotating precision acoustic arc ring
            val arcRadius = maxRadius * (0.62f + animatedRms * 0.07f)
            rotate(degrees = rotation, pivot = center) {
                val arcSize = Size(arcRadius * 2f, arcRadius * 2f)
                val topLeft = Offset(center.x - arcRadius, center.y - arcRadius)
                drawArc(
                    brush = Brush.sweepGradient(
                        colors = listOf(
                            primary.copy(alpha = 0.9f),
                            secondary.copy(alpha = 0.85f),
                            primary.copy(alpha = 0.1f),
                            primary.copy(alpha = 0.9f),
                        ),
                        center = center,
                    ),
                    startAngle = 0f,
                    sweepAngle = 220f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = 3.dp.toPx()),
                )
                drawArc(
                    color = secondaryRing.copy(alpha = 0.65f),
                    startAngle = 245f,
                    sweepAngle = 70f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = 2.dp.toPx()),
                )
            }

            // Core glowing disc
            val coreRadius = maxRadius * (0.44f + animatedRms * 0.06f)
            drawCircle(
                brush = Brush.linearGradient(
                    colors = listOf(
                        surfaceHigh,
                        coreColor.copy(alpha = 0.35f),
                    ),
                    start = Offset(center.x - coreRadius, center.y - coreRadius),
                    end = Offset(center.x + coreRadius, center.y + coreRadius),
                ),
                radius = coreRadius,
                center = center,
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        coreColor.copy(alpha = 0.92f),
                        secondaryRing.copy(alpha = 0.78f),
                    ),
                    center = Offset(center.x - coreRadius * 0.25f, center.y - coreRadius * 0.25f),
                    radius = coreRadius * 1.4f,
                ),
                radius = coreRadius * 0.82f,
                center = center,
            )
        }

        val icon = when (voiceState) {
            VoiceState.LISTENING -> Icons.Rounded.Stop
            VoiceState.THINKING -> Icons.Rounded.GraphicEq
            VoiceState.SPEAKING -> Icons.AutoMirrored.Rounded.VolumeUp
            VoiceState.IDLE -> Icons.Rounded.Mic
        }
        Icon(
            imageVector = icon,
            contentDescription = stringResource(R.string.cd_voice_orb),
            tint = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier.size(44.dp),
        )
    }
}

@Composable
fun AudioWaveformBars(
    voiceState: VoiceState,
    rmsLevel: Float,
    modifier: Modifier = Modifier,
) {
    val barCount = 14
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    val muted = MaterialTheme.colorScheme.outline

    val infiniteTransition = rememberInfiniteTransition(label = "waveform")
    val phase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "wave_phase",
    )

    Row(
        modifier = modifier
            .height(26.dp)
            .width(160.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val spacing = 4.dp.toPx()
            val barWidth = ((size.width - spacing * (barCount - 1)) / barCount).coerceAtLeast(2.dp.toPx())
            val midY = size.height / 2f

            for (i in 0 until barCount) {
                val centerWeight = 1f - (kotlin.math.abs(i - (barCount - 1) / 2f) / (barCount / 2f))
                val rawWave = (sin(phase + i * 0.65f) + 1f) / 2f
                val amplitude = when (voiceState) {
                    VoiceState.LISTENING -> (0.2f + (0.35f + rmsLevel * 0.65f) * rawWave * (0.4f + centerWeight * 0.8f))
                    VoiceState.SPEAKING -> (0.25f + 0.7f * rawWave * (0.45f + centerWeight * 0.6f))
                    VoiceState.THINKING -> (0.2f + 0.45f * rawWave)
                    VoiceState.IDLE -> 0.14f + 0.08f * centerWeight
                }.coerceIn(0.12f, 1f)

                val h = size.height * amplitude
                val x = i * (barWidth + spacing)
                val color = when (voiceState) {
                    VoiceState.IDLE -> muted.copy(alpha = 0.7f)
                    VoiceState.LISTENING -> if (i % 2 == 0) secondary else primary
                    VoiceState.SPEAKING -> primary
                    VoiceState.THINKING -> secondary
                }
                drawRoundRect(
                    color = color,
                    topLeft = Offset(x, midY - h / 2f),
                    size = Size(barWidth, h),
                    cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f),
                )
            }
        }
    }
}
