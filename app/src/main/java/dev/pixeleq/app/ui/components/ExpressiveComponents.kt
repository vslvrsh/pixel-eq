package dev.pixeleq.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButtonShapes
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun <T> ExpressiveConnectedToggleRow(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)
    ) {
        options.forEachIndexed { index, (value, label) ->
            val shapes = when {
                options.size == 1 -> ToggleButtonShapes(CircleShape, CircleShape, CircleShape)
                index == 0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                index == options.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
            }
            FilledTonalToggleButton(
                checked = value == selected,
                onCheckedChange = { if (it) onSelect(value) },
                shapes = shapes,
                modifier = Modifier.weight(1f)
            ) {
                Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
fun ExpressiveLabeledSlider(
    label: String,
    valueText: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    snapToZero: Boolean = false,
    enabled: Boolean = true,
    onValueChange: (Float) -> Unit
) {
    val haptics = LocalHapticFeedback.current
    val cs = MaterialTheme.colorScheme
    val labelAlpha = if (enabled) 1f else 0.45f
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant.copy(alpha = labelAlpha))
            Text(valueText, style = MaterialTheme.typography.labelLarge, color = cs.primary.copy(alpha = labelAlpha))
        }
        Slider(
            value = value.coerceIn(valueRange.start, valueRange.endInclusive),
            enabled = enabled,
            onValueChange = { raw ->
                val snapped = if (snapToZero && abs(raw) < 0.35f) {
                    if (value != 0f) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    0f
                } else (raw * 10f).roundToInt() / 10f
                onValueChange(snapped)
            },
            valueRange = valueRange
        )
    }
}

@Composable
fun MiniFrequencyCurve(
    gainsDb: List<Float>,
    maxDb: Float,
    modifier: Modifier = Modifier
) {
    val lineColor = MaterialTheme.colorScheme.primary
    val zeroColor = MaterialTheme.colorScheme.outlineVariant
    val fillTop = MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)
    val fillBottom = MaterialTheme.colorScheme.primary.copy(alpha = 0.02f)

    Canvas(modifier = modifier.fillMaxWidth().height(56.dp)) {
        val midY = size.height / 2f
        drawLine(zeroColor, Offset(0f, midY), Offset(size.width, midY), strokeWidth = 1.5f)
        if (gainsDb.size < 2) return@Canvas
        val path = Path()
        val fill = Path()
        val stepX = size.width / (gainsDb.size - 1).coerceAtLeast(1)
        val pts = gainsDb.mapIndexed { i, g ->
            val norm = (g / maxDb.coerceAtLeast(1f)).coerceIn(-1f, 1f)
            Offset(i * stepX, midY - norm * (size.height * 0.44f))
        }
        path.moveTo(pts.first().x, pts.first().y)
        fill.moveTo(pts.first().x, midY)
        fill.lineTo(pts.first().x, pts.first().y)
        for (i in 0 until pts.lastIndex) {
            val mid = Offset((pts[i].x + pts[i + 1].x) / 2f, (pts[i].y + pts[i + 1].y) / 2f)
            path.quadraticTo(pts[i].x, pts[i].y, mid.x, mid.y)
            fill.quadraticTo(pts[i].x, pts[i].y, mid.x, mid.y)
        }
        path.lineTo(pts.last().x, pts.last().y)
        fill.lineTo(pts.last().x, pts.last().y)
        fill.lineTo(pts.last().x, midY)
        fill.close()
        drawPath(fill, brush = Brush.verticalGradient(listOf(fillTop, fillBottom)))
        drawPath(path, color = lineColor, style = Stroke(width = 4.5f, cap = StrokeCap.Round))
    }
}

@Composable
fun AttenuationSlider(
    label: String,
    valueText: String,
    attenuationDb: Float,
    maxAttenuationDb: Float = 12f,
    onAttenuationDbChange: (Float) -> Unit
) {
    val appliedAmount = (-attenuationDb).coerceIn(0f, maxAttenuationDb)
    val cs = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
            Text(valueText, style = MaterialTheme.typography.labelLarge, color = cs.primary)
        }
        Slider(
            value = appliedAmount,
            onValueChange = { raw ->
                val snapped = (raw * 10f).roundToInt() / 10f
                onAttenuationDbChange(if (snapped < 0.05f) 0f else -snapped)
            },
            valueRange = 0f..maxAttenuationDb
        )
    }
}

@Composable
fun BipolarBalanceSlider(
    label: String,
    valueText: String,
    value: Float,
    maxAbsDb: Float = 12f,
    onValueChange: (Float) -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val clamped = value.coerceIn(-maxAbsDb, maxAbsDb)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
            Text(valueText, style = MaterialTheme.typography.labelLarge, color = cs.primary)
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "L",
                style = MaterialTheme.typography.labelLarge,
                color = if (clamped < -0.1f) cs.primary else cs.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.width(16.dp)
            )
            BipolarBalanceTrack(clamped, maxAbsDb, onValueChange, Modifier.weight(1f).height(36.dp))
            Text(
                text = "R",
                style = MaterialTheme.typography.labelLarge,
                color = if (clamped > 0.1f) cs.primary else cs.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.width(16.dp)
            )
        }
    }
}

@Composable
private fun BipolarBalanceTrack(
    clamped: Float,
    maxAbsDb: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier
) {
    val haptics = LocalHapticFeedback.current
    val cs = MaterialTheme.colorScheme
    Canvas(
        modifier = modifier
            .pointerInput(maxAbsDb, clamped) {
                detectTapGestures { pos ->
                    val norm = ((pos.x / size.width.coerceAtLeast(1)) * 2f - 1f).coerceIn(-1f, 1f)
                    val raw = norm * maxAbsDb
                    val snapped = if (abs(raw) < 0.45f) {
                        if (clamped != 0f) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        0f
                    } else (raw * 10f).roundToInt() / 10f
                    onValueChange(snapped)
                }
            }
            .pointerInput(maxAbsDb) {
                var lastVal = clamped
                detectHorizontalDragGestures { change, _ ->
                    change.consume()
                    val norm = ((change.position.x / size.width.coerceAtLeast(1)) * 2f - 1f).coerceIn(-1f, 1f)
                    val raw = norm * maxAbsDb
                    val snapped = if (abs(raw) < 0.45f) {
                        if (lastVal != 0f) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        0f
                    } else (raw * 10f).roundToInt() / 10f
                    lastVal = snapped
                    onValueChange(snapped)
                }
            }
    ) {
        val trackH = 12.dp.toPx()
        val trackR = trackH / 2f
        val cy = size.height / 2f
        val midX = size.width / 2f
        val thumbX = midX + (clamped / maxAbsDb) * (size.width / 2f - 6.dp.toPx())
        drawRoundRect(cs.surfaceContainerHighest, Offset(0f, cy - trackH / 2f), Size(size.width, trackH), CornerRadius(trackR, trackR))
        val fillW = abs(thumbX - midX)
        if (fillW > 1f) {
            drawRoundRect(cs.primary, Offset(min(midX, thumbX), cy - trackH / 2f), Size(fillW, trackH), CornerRadius(trackR, trackR))
        }
        drawLine(cs.outline, Offset(midX, cy - trackH * 0.85f), Offset(midX, cy + trackH * 0.85f), 2.dp.toPx(), StrokeCap.Round)
        val thumbW = 4.dp.toPx()
        val thumbH = 28.dp.toPx()
        drawRoundRect(cs.primary, Offset(thumbX - thumbW / 2f, cy - thumbH / 2f), Size(thumbW, thumbH), CornerRadius(thumbW / 2f, thumbW / 2f))
    }
}
