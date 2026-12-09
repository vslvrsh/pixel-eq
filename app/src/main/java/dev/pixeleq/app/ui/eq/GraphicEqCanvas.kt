package dev.pixeleq.app.ui.eq

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import dev.pixeleq.app.domain.dsp.IsoFrequencyGrid
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

@Composable
fun DrawCurveEqCanvas(
    centersHz: FloatArray,
    gainsDb: List<Float>,
    maxDb: Float,
    activeIndex: Int,
    onBandChange: (Int, Float) -> Unit,
    onBandStroke: (Int, Float, Int, Float) -> Unit = { _, _, toIdx, toDb -> onBandChange(toIdx, toDb) }
) {
    val cs = MaterialTheme.colorScheme
    Column(modifier = Modifier.fillMaxSize().padding(start = 10.dp, end = 14.dp, top = 14.dp, bottom = 10.dp)) {
        Row(modifier = Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val halfDb = (maxDb / 2f).roundToInt()
            Column(
                modifier = Modifier.width(34.dp).fillMaxHeight().padding(vertical = 6.dp),
                verticalArrangement = Arrangement.SpaceBetween,
                horizontalAlignment = Alignment.End
            ) {
                Text("+${maxDb.toInt()}", style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
                Text("+$halfDb", style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant.copy(alpha = 0.72f))
                Text("0", style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
                Text("−$halfDb", style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant.copy(alpha = 0.72f))
                Text("−${maxDb.toInt()}", style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
            }
            EqCurvePlotCanvas(
                centersHz = centersHz,
                gainsDb = gainsDb,
                maxDb = maxDb,
                activeIndex = activeIndex,
                onBandChange = onBandChange,
                onBandStroke = onBandStroke,
                modifier = Modifier.weight(1f).fillMaxHeight()
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 42.dp, top = 6.dp),
            horizontalArrangement = Arrangement.SpaceAround
        ) {
            val labels = if (centersHz.size <= 10) centersHz.toList() else listOf(31.5f, 125f, 500f, 2000f, 8000f, 16000f)
            labels.forEachIndexed { idx, hz ->
                val isSelected = centersHz.size <= 10 && idx == activeIndex
                Text(
                    text = IsoFrequencyGrid.formatFrequencyLabel(hz),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (isSelected) cs.primary else cs.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun EqCurvePlotCanvas(
    centersHz: FloatArray,
    gainsDb: List<Float>,
    maxDb: Float,
    activeIndex: Int,
    onBandChange: (Int, Float) -> Unit,
    onBandStroke: (Int, Float, Int, Float) -> Unit,
    modifier: Modifier
) {
    val cs = MaterialTheme.colorScheme
    Canvas(
        modifier = modifier
            .pointerInput(centersHz.size, maxDb) {
                detectTapGestures { pos ->
                    val n = centersHz.size
                    if (n == 0) return@detectTapGestures
                    val idx = ((pos.x / size.width.coerceAtLeast(1)) * n).toInt().coerceIn(0, n - 1)
                    val norm = ((size.height / 2f - pos.y) / (size.height * 0.45f).coerceAtLeast(1f)).coerceIn(-1f, 1f)
                    onBandChange(idx, ((norm * maxDb) * 2f).roundToInt() / 2f)
                }
            }
            .pointerInput(centersHz.size, maxDb) {
                var lastIdx = -1
                var lastDb = 0f
                detectDragGestures(
                    onDragStart = { pos ->
                        val n = centersHz.size
                        if (n == 0) return@detectDragGestures
                        lastIdx = ((pos.x / size.width.coerceAtLeast(1)) * n).toInt().coerceIn(0, n - 1)
                        val norm = ((size.height / 2f - pos.y) / (size.height * 0.45f).coerceAtLeast(1f)).coerceIn(-1f, 1f)
                        lastDb = ((norm * maxDb) * 2f).roundToInt() / 2f
                        onBandChange(lastIdx, lastDb)
                    },
                    onDragEnd = { lastIdx = -1 },
                    onDragCancel = { lastIdx = -1 }
                ) { change, _ ->
                    change.consume()
                    val n = centersHz.size
                    if (n == 0) return@detectDragGestures
                    val idx = ((change.position.x / size.width.coerceAtLeast(1)) * n).toInt().coerceIn(0, n - 1)
                    val norm = ((size.height / 2f - change.position.y) / (size.height * 0.45f).coerceAtLeast(1f)).coerceIn(-1f, 1f)
                    val db = ((norm * maxDb) * 2f).roundToInt() / 2f
                    if (lastIdx >= 0) onBandStroke(lastIdx, lastDb, idx, db) else onBandChange(idx, db)
                    lastIdx = idx
                    lastDb = db
                }
            }
    ) {
        if (gainsDb.isEmpty()) return@Canvas
        val midY = size.height / 2f
        val topY = midY - size.height * 0.45f
        val botY = midY + size.height * 0.45f
        val n = gainsDb.size
        val slotW = size.width / n
        val barW = (slotW * 0.48f).coerceIn(2.5.dp.toPx(), 10.dp.toPx())
        listOf(topY, (topY + midY) / 2f, (midY + botY) / 2f, botY).forEach { y ->
            drawLine(cs.outlineVariant.copy(alpha = 0.25f), Offset(0f, y), Offset(size.width, y), 0.75.dp.toPx())
        }
        drawLine(cs.outlineVariant.copy(alpha = 0.75f), Offset(0f, midY), Offset(size.width, midY), 1.dp.toPx())
        val pts = ArrayList<Offset>(n)
        for (i in 0 until n) {
            val norm = (gainsDb[i] / maxDb.coerceAtLeast(1f)).coerceIn(-1f, 1f)
            val cx = (i + 0.5f) * slotW
            val tipY = midY - norm * (size.height * 0.45f)
            pts.add(Offset(cx, tipY))
            drawRoundRect(
                color = if (i == activeIndex) cs.tertiary.copy(alpha = 0.85f) else cs.primary.copy(alpha = 0.36f),
                topLeft = Offset(cx - barW / 2f, min(midY, tipY)),
                size = Size(barW, abs(tipY - midY).coerceAtLeast(2.dp.toPx())),
                cornerRadius = CornerRadius(barW / 2f, barW / 2f)
            )
        }
        val curve = Path().apply {
            moveTo(pts.first().x, pts.first().y)
            for (i in 0 until pts.lastIndex) {
                val mid = Offset((pts[i].x + pts[i + 1].x) / 2f, (pts[i].y + pts[i + 1].y) / 2f)
                quadraticTo(pts[i].x, pts[i].y, mid.x, mid.y)
            }
            lineTo(pts.last().x, pts.last().y)
        }
        val fill = Path().apply {
            addPath(curve)
            lineTo(pts.last().x, midY)
            lineTo(pts.first().x, midY)
            close()
        }
        drawPath(fill, Brush.verticalGradient(listOf(cs.primary.copy(alpha = 0.24f), cs.primary.copy(alpha = 0.02f))))
        drawPath(curve, color = cs.primary, style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round))
    }
}
