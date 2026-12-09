package dev.pixeleq.app.ui.eq

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import dev.pixeleq.app.domain.dsp.IsoFrequencyGrid
import dev.pixeleq.app.domain.model.EqBandMode
import dev.pixeleq.app.domain.model.EqGainRange
import java.util.Locale
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

@Composable
fun VerticalSliderStripEq(
    centersHz: FloatArray,
    gainsDb: List<Float>,
    maxDb: Float,
    activeIndex: Int,
    onBandChange: (Int, Float) -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val scroll = rememberScrollState()
    Row(
        modifier = Modifier.fillMaxSize().horizontalScroll(scroll).padding(horizontal = 12.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        centersHz.indices.forEach { i ->
            val gain = gainsDb.getOrElse(i) { 0f }
            val active = i == activeIndex
            Column(
                modifier = Modifier.width(46.dp).fillMaxHeight(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    "%+.1f".format(Locale.US, gain),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (active) cs.primary else cs.onSurfaceVariant
                )
                VerticalBandTrack(i, gain, maxDb, active, onBandChange, Modifier.width(34.dp).weight(1f).padding(vertical = 8.dp))
                Text(
                    IsoFrequencyGrid.formatFrequencyLabel(centersHz[i]),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (active) cs.primary else cs.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun VerticalBandTrack(
    index: Int,
    gain: Float,
    maxDb: Float,
    active: Boolean,
    onBandChange: (Int, Float) -> Unit,
    modifier: Modifier
) {
    val cs = MaterialTheme.colorScheme
    Canvas(
        modifier = modifier
            .pointerInput(index, maxDb) {
                detectTapGestures { pos ->
                    val norm = ((size.height / 2f - pos.y) / (size.height * 0.46f).coerceAtLeast(1f)).coerceIn(-1f, 1f)
                    onBandChange(index, ((norm * maxDb) * 2f).roundToInt() / 2f)
                }
            }
            .pointerInput(index, maxDb) {
                detectVerticalDragGestures { change, _ ->
                    change.consume()
                    val norm = ((size.height / 2f - change.position.y) / (size.height * 0.46f).coerceAtLeast(1f)).coerceIn(-1f, 1f)
                    onBandChange(index, ((norm * maxDb) * 2f).roundToInt() / 2f)
                }
            }
    ) {
        val midY = size.height / 2f
        val trackW = 10.dp.toPx()
        val trackR = trackW / 2f
        val cx = size.width / 2f
        drawRoundRect(cs.surfaceContainerHighest, Offset(cx - trackW / 2f, 0f), Size(trackW, size.height), CornerRadius(trackR, trackR))
        val norm = (gain / maxDb.coerceAtLeast(1f)).coerceIn(-1f, 1f)
        val tipY = midY - norm * (size.height * 0.46f)
        drawRoundRect(
            color = if (active) cs.tertiary else cs.primary,
            topLeft = Offset(cx - trackW / 2f, min(midY, tipY)),
            size = Size(trackW, abs(tipY - midY).coerceAtLeast(4.dp.toPx())),
            cornerRadius = CornerRadius(trackR, trackR)
        )
        val thumbW = 20.dp.toPx()
        val thumbH = 6.dp.toPx()
        drawRoundRect(
            color = if (active) cs.onTertiary else cs.onPrimary,
            topLeft = Offset(cx - thumbW / 2f, tipY - thumbH / 2f),
            size = Size(thumbW, thumbH),
            cornerRadius = CornerRadius(thumbH / 2f, thumbH / 2f)
        )
    }
}

object BuiltInEqPresets {
    private val TEN_CENTER = IsoFrequencyGrid.centerFrequenciesHz(EqBandMode.TEN)

    fun all(mode: EqBandMode): List<Pair<String, List<Float>>> {
        val rawTen = listOf(
            "Harman V-Shape" to listOf(4.5f, 4.0f, 2.0f, 0f, -0.5f, 0f, 1.5f, 3.0f, 3.5f, 2.5f),
            "Deep Bass Boost" to listOf(8.0f, 6.5f, 4.0f, 1.5f, 0f, 0f, 0.5f, 1.0f, 1.5f, 1.0f),
            "Vocal Clarity" to listOf(-1.5f, -1.0f, -0.5f, 1.0f, 2.5f, 3.5f, 4.0f, 2.5f, 1.0f, 0f),
            "Treble Sparkle" to listOf(0f, 0f, 0f, 0f, 0f, 0.5f, 2.0f, 4.0f, 5.5f, 6.0f),
            "Warm & Smooth" to listOf(3.0f, 2.5f, 1.5f, 1.0f, 0.5f, 0f, -1.0f, -2.0f, -2.5f, -3.0f)
        )
        return rawTen.map { (name, tenGains) ->
            name to IsoFrequencyGrid.interpolateGains(TEN_CENTER, tenGains, EqBandMode.TEN, EqGainRange.DB_12)
        }
    }
}
