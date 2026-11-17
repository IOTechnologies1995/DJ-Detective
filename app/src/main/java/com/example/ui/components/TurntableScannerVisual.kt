package com.example.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.InvestigatingStage
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun TurntableScannerVisual(
    stage: InvestigatingStage,
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "scanner_transition")
    val sweepAngle by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "sweep_angle"
    )
    val pulseFraction by infiniteTransition.animateFloat(
        initialValue = 0.25f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse_fraction"
    )

    val cyan = MaterialTheme.colorScheme.primary
    val onSurface = MaterialTheme.colorScheme.onSurface
    val subtleGrey = MaterialTheme.colorScheme.outline

    val stageLabel = when (stage) {
        InvestigatingStage.SCANNING_LYRICS_DB -> stringResource(R.string.stage_lyrics_db)
        InvestigatingStage.ANALYZING_CLUES_AI -> stringResource(R.string.stage_ai_analysis)
        InvestigatingStage.ANALYZING_AUDIO_AI -> stringResource(R.string.stage_analyzing_audio)
        InvestigatingStage.VERIFYING_CATALOG -> stringResource(R.string.stage_catalog_verify)
        InvestigatingStage.FETCHING_STREAMING_LINKS -> stringResource(R.string.stage_streaming_links)
    }

    val stageStep = when (stage) {
        InvestigatingStage.SCANNING_LYRICS_DB -> "01 / 04"
        InvestigatingStage.ANALYZING_CLUES_AI -> "02 / 04"
        InvestigatingStage.ANALYZING_AUDIO_AI -> "02 / 04"
        InvestigatingStage.VERIFYING_CATALOG -> "03 / 04"
        InvestigatingStage.FETCHING_STREAMING_LINKS -> "04 / 04"
    }

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer
        ),
        border = BorderStroke(1.dp, cyan.copy(alpha = 0.45f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier.size(84.dp),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.size(84.dp)) {
                    val center = Offset(size.width / 2f, size.height / 2f)
                    val maxRadius = size.minDimension / 2f - 4.dp.toPx()

                    // Vinyl grooves
                    listOf(0.95f, 0.75f, 0.55f).forEach { factor ->
                        drawCircle(
                            color = subtleGrey.copy(alpha = 0.35f),
                            radius = maxRadius * factor,
                            center = center,
                            style = Stroke(width = 1.2.dp.toPx())
                        )
                    }

                    // Pulsing sonar ring
                    drawCircle(
                        color = cyan.copy(alpha = 0.35f * (1.1f - pulseFraction)),
                        radius = maxRadius * (0.4f + 0.55f * pulseFraction),
                        center = center,
                        style = Stroke(width = 2.dp.toPx())
                    )

                    // Rotating cyan radar arc
                    rotate(degrees = sweepAngle, pivot = center) {
                        drawArc(
                            brush = Brush.sweepGradient(
                                0f to Color.Transparent,
                                0.35f to cyan,
                                0.4f to onSurface,
                                0.42f to Color.Transparent
                            ),
                            startAngle = 0f,
                            sweepAngle = 150f,
                            useCenter = false,
                            style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
                        )
                    }

                    // Center spindle
                    drawCircle(
                        color = cyan,
                        radius = 6.dp.toPx(),
                        center = center
                    )
                    drawCircle(
                        color = onSurface,
                        radius = 2.2.dp.toPx(),
                        center = center
                    )

                    // Equalizer blips on outer ring
                    for (i in 0 until 8) {
                        val rad = Math.toRadians((i * 45.0) + sweepAngle)
                        val r = maxRadius * 0.88f
                        val pt = Offset(
                            x = center.x + (r * cos(rad)).toFloat(),
                            y = center.y + (r * sin(rad)).toFloat()
                        )
                        drawCircle(
                            color = cyan.copy(alpha = if (i % 2 == 0) 0.7f else 0.25f),
                            radius = 1.8.dp.toPx(),
                            center = pt
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.width(18.dp))

            Column(
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "SIGNAL TRACE • $stageStep",
                    style = MaterialTheme.typography.labelMedium,
                    color = cyan,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = stageLabel,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "Cross-referencing internet lyrics & streaming catalogs",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
