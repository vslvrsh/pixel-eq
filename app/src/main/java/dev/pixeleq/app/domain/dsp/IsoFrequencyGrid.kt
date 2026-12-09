package dev.pixeleq.app.domain.dsp

import dev.pixeleq.app.domain.model.EqBandMode
import dev.pixeleq.app.domain.model.EqGainRange
import kotlin.math.hypot
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlin.math.sqrt

object IsoFrequencyGrid {
    private val GRID_10 = floatArrayOf(
        31.5f, 63f, 125f, 250f, 500f, 1000f, 2000f, 4000f, 8000f, 16000f
    )
    private val GRID_15 = floatArrayOf(
        25f, 40f, 63f, 100f, 160f, 250f, 400f, 630f,
        1000f, 1600f, 2500f, 4000f, 6300f, 10000f, 16000f
    )
    private val GRID_31 = floatArrayOf(
        20f, 25f, 31.5f, 40f, 50f, 63f, 80f, 100f, 125f, 160f,
        200f, 250f, 315f, 400f, 500f, 630f, 800f, 1000f, 1250f, 1600f,
        2000f, 2500f, 3150f, 4000f, 5000f, 6300f, 8000f, 10000f, 12500f, 16000f, 20000f
    )

    fun centerFrequenciesHz(mode: EqBandMode): FloatArray = when (mode) {
        EqBandMode.TEN -> GRID_10.copyOf()
        EqBandMode.FIFTEEN -> GRID_15.copyOf()
        EqBandMode.THIRTY_ONE -> GRID_31.copyOf()
    }

    fun upperCutoffFrequenciesHz(centersHz: FloatArray, nyquistCapHz: Float = 20000f): FloatArray {
        require(centersHz.isNotEmpty()) { "centersHz must not be empty" }
        val cutoffs = FloatArray(centersHz.size)
        for (i in 0 until centersHz.lastIndex) {
            cutoffs[i] = sqrt(centersHz[i] * centersHz[i + 1])
        }
        cutoffs[centersHz.lastIndex] = max(nyquistCapHz, centersHz.last())
        return cutoffs
    }

    fun interpolateGains(
        sourceCentersHz: FloatArray,
        sourceGainsDb: List<Float>,
        targetMode: EqBandMode,
        gainRange: EqGainRange
    ): List<Float> {
        val targetCenters = centerFrequenciesHz(targetMode)
        if (sourceCentersHz.isEmpty() || sourceGainsDb.isEmpty()) return List(targetCenters.size) { 0f }
        val n = minOf(sourceCentersHz.size, sourceGainsDb.size)
        if (n == 1) {
            val v = sourceGainsDb[0].coerceIn(-gainRange.maxDb, gainRange.maxDb)
            return List(targetCenters.size) { if (v.isFinite()) v else 0f }
        }
        val xs = DoubleArray(n) { log10(sourceCentersHz[it].toDouble().coerceAtLeast(1.0)) }
        val ys = DoubleArray(n) { sourceGainsDb[it].toDouble().let { v -> if (v.isFinite()) v else 0.0 } }
        val tangents = computeFritschCarlsonTangents(xs, ys)
        return targetCenters.map { hz ->
            val x = log10(hz.toDouble().coerceAtLeast(1.0))
            val raw = evaluateSpline(xs, ys, tangents, x).toFloat()
            if (raw.isFinite()) raw.coerceIn(-gainRange.maxDb, gainRange.maxDb) else 0f
        }
    }

    fun formatFrequencyLabel(hz: Float): String = when {
        hz >= 1000f -> {
            val k = hz / 1000f
            val rounded = (k * 10f).roundToInt() / 10f
            if (rounded == rounded.toInt().toFloat()) "${rounded.toInt()}k" else "${rounded}k"
        }
        hz == hz.toInt().toFloat() -> hz.toInt().toString()
        else -> "%.1f".format(java.util.Locale.US, hz)
    }

    private fun computeFritschCarlsonTangents(xs: DoubleArray, ys: DoubleArray): DoubleArray {
        val n = xs.size
        val slopes = DoubleArray(n - 1) { i -> (ys[i + 1] - ys[i]) / (xs[i + 1] - xs[i]).coerceAtLeast(1e-9) }
        val m = DoubleArray(n)
        m[0] = slopes[0]
        m[n - 1] = slopes[n - 2]
        for (i in 1 until n - 1) {
            m[i] = if (slopes[i - 1].sign != slopes[i].sign || slopes[i - 1] == 0.0 || slopes[i] == 0.0) {
                0.0
            } else {
                0.5 * (slopes[i - 1] + slopes[i])
            }
        }
        for (i in 0 until n - 1) {
            if (slopes[i] == 0.0) {
                m[i] = 0.0; m[i + 1] = 0.0
            } else {
                val a = m[i] / slopes[i]
                val b = m[i + 1] / slopes[i]
                val h = hypot(a, b)
                if (h > 3.0) {
                    val t = 3.0 / h
                    m[i] = t * a * slopes[i]; m[i + 1] = t * b * slopes[i]
                }
            }
        }
        return m
    }

    private fun evaluateSpline(xs: DoubleArray, ys: DoubleArray, m: DoubleArray, x: Double): Double {
        if (x <= xs.first()) return ys.first()
        if (x >= xs.last()) return ys.last()
        var lo = 0
        var hi = xs.lastIndex
        while (hi - lo > 1) {
            val mid = (lo + hi) ushr 1
            if (xs[mid] <= x) lo = mid else hi = mid
        }
        val h = (xs[hi] - xs[lo]).coerceAtLeast(1e-9)
        val t = (x - xs[lo]) / h
        val t2 = t * t
        val t3 = t2 * t
        return (2 * t3 - 3 * t2 + 1) * ys[lo] + (t3 - 2 * t2 + t) * h * m[lo] +
            (-2 * t3 + 3 * t2) * ys[hi] + (t3 - t2) * h * m[hi]
    }
}
