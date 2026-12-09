package dev.pixeleq.app.domain.dsp

import dev.pixeleq.app.domain.model.DeviceProfile
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

data class BandSpec(
    val centerHz: Float,
    val cutoffHz: Float,
    val gainDb: Float
)

data class ChannelInputGains(
    val leftDb: Float,
    val rightDb: Float,
    val autoHeadroomDb: Float
)

private data class Biquad(
    val b0: Double, val b1: Double, val b2: Double,
    val a1: Double, val a2: Double
) {
    fun magnitudeDb(freqHz: Double, sampleRateHz: Double): Double {
        val w = 2.0 * PI * freqHz / sampleRateHz
        val cosW = cos(w)
        val sinW = sin(w)
        val cos2W = cos(2.0 * w)
        val sin2W = sin(2.0 * w)
        val numRe = b0 + b1 * cosW + b2 * cos2W
        val numIm = -b1 * sinW - b2 * sin2W
        val denRe = 1.0 + a1 * cosW + a2 * cos2W
        val denIm = -a1 * sinW - a2 * sin2W
        val mag = hypot(numRe, numIm) / hypot(denRe, denIm).coerceAtLeast(1e-12)
        return 20.0 * log10(mag.coerceAtLeast(1e-12))
    }
}

object AutoEqParserAndResampler {
    private val PARAM_REGEX = Regex(
        """Filter\s+\d+\s*:\s*ON\s+(PK|LSC|HSC)\s+Fc\s+([0-9.,]+)\s*Hz\s+Gain\s+([+\-0-9.,]+)\s*dB\s+Q\s+([0-9.,]+)""",
        RegexOption.IGNORE_CASE
    )

    fun parseAndResample(
        rawSpec: String,
        maxBands: Int,
        strength: Float = 1f,
        sampleRateHz: Float = 48000f
    ): List<BandSpec> {
        val targetCount = maxBands.coerceIn(1, 31)
        val targetCenters = logSpacedCenters(targetCount)
        val cutoffs = IsoFrequencyGrid.upperCutoffFrequenciesHz(targetCenters)
        val clampedStrength = strength.coerceIn(0f, 1.5f)

        val graphicPoints = parseGraphicEqPoints(rawSpec)
        val biquads = if (graphicPoints.isEmpty()) parseParametricBiquads(rawSpec, sampleRateHz.toDouble()) else emptyList()
        if (graphicPoints.isEmpty() && biquads.isEmpty()) {
            return targetCenters.indices.map { i -> BandSpec(targetCenters[i], cutoffs[i], 0f) }
        }

        val denseFreqs = DoubleArray(256) { i -> 20.0 * 1000.0.pow(i / 255.0) }
        val denseDb = DoubleArray(256) { i ->
            val f = denseFreqs[i]
            val raw = if (graphicPoints.isNotEmpty()) {
                interpolateLogPoints(graphicPoints, f)
            } else {
                biquads.sumOf { it.magnitudeDb(f, sampleRateHz.toDouble()) }
            }
            if (raw.isFinite()) raw * clampedStrength else 0.0
        }

        return targetCenters.indices.map { i ->
            val lowEdge = if (i == 0) 20.0 else cutoffs[i - 1].toDouble()
            val highEdge = cutoffs[i].toDouble()
            var sum = 0.0
            var count = 0
            for (k in denseFreqs.indices) {
                if (denseFreqs[k] in lowEdge..highEdge) {
                    sum += denseDb[k]
                    count++
                }
            }
            val avg = if (count > 0) (sum / count).toFloat() else {
                val nearest = denseFreqs.indices.minBy { abs(denseFreqs[it] - targetCenters[i]) }
                denseDb[nearest].toFloat()
            }
            val safe = if (avg.isFinite()) avg.coerceIn(-24f, 24f) else 0f
            BandSpec(targetCenters[i], cutoffs[i], safe)
        }
    }

    fun computeChannelInputGains(
        profile: DeviceProfile,
        preEqBands: List<BandSpec>,
        postEqCentersHz: FloatArray,
        postEqGainsDb: List<Float>
    ): ChannelInputGains {
        val prePeakDb = if (profile.autoEq.enabled && preEqBands.isNotEmpty()) {
            preEqBands.maxOf { g -> if (g.gainDb.isFinite()) g.gainDb.coerceAtLeast(0f) else 0f }
        } else 0f
        val postPeakDb = if (profile.graphicEq.enabled && postEqCentersHz.isNotEmpty() && postEqGainsDb.isNotEmpty()) {
            postEqGainsDb.maxOf { g -> if (g.isFinite()) g.coerceAtLeast(0f) else 0f }
        } else 0f
        val bassBoostDb = if (profile.bassTuner.enabled && profile.bassTuner.boostDb.isFinite()) {
            profile.bassTuner.boostDb.coerceIn(0f, 12f)
        } else 0f

        val worstCasePositiveGainDb = prePeakDb + postPeakDb + bassBoostDb
        val autoHeadroom = if (profile.autoHeadroomEnabled) {
            (-worstCasePositiveGainDb).coerceIn(-36f, 0f)
        } else 0f
        val manualAttenuation = if (profile.manualPreGainDb.isFinite()) {
            profile.manualPreGainDb.coerceIn(-18f, 0f)
        } else 0f
        val baseGain = (autoHeadroom + manualAttenuation).let {
            if (it.isFinite()) it.coerceIn(-40f, 0f) else 0f
        }
        val bal = profile.channelBalanceDb.let { if (it.isFinite()) it.coerceIn(-12f, 12f) else 0f }
        val left = if (bal > 0f) baseGain - bal else baseGain
        val right = if (bal < 0f) baseGain + bal else baseGain
        return ChannelInputGains(leftDb = left, rightDb = right, autoHeadroomDb = autoHeadroom)
    }

    private fun logSpacedCenters(count: Int): FloatArray = when (count) {
        31 -> IsoFrequencyGrid.centerFrequenciesHz(dev.pixeleq.app.domain.model.EqBandMode.THIRTY_ONE)
        15 -> IsoFrequencyGrid.centerFrequenciesHz(dev.pixeleq.app.domain.model.EqBandMode.FIFTEEN)
        10 -> IsoFrequencyGrid.centerFrequenciesHz(dev.pixeleq.app.domain.model.EqBandMode.TEN)
        1 -> floatArrayOf(1000f)
        else -> FloatArray(count) { i -> (20.0 * 1000.0.pow(i.toDouble() / (count - 1))).toFloat() }
    }

    private fun parseGraphicEqPoints(raw: String): List<Pair<Double, Double>> {
        val idx = raw.indexOf("GraphicEQ:", ignoreCase = true)
        if (idx < 0) return emptyList()
        val body = raw.substring(idx + "GraphicEQ:".length).lineSequence().firstOrNull().orEmpty()
        return body.split(';')
            .mapNotNull { token ->
                val parts = token.trim().split(Regex("\\s+"))
                if (parts.size < 2) return@mapNotNull null
                val f = parts[0].replace(',', '.').toDoubleOrNull() ?: return@mapNotNull null
                val g = parts[1].replace(',', '.').toDoubleOrNull() ?: return@mapNotNull null
                if (f.isFinite() && g.isFinite() && f > 0.0) f.coerceIn(10.0, 24000.0) to g.coerceIn(-30.0, 30.0) else null
            }
            .sortedBy { it.first }
    }

    private fun parseParametricBiquads(raw: String, fs: Double): List<Biquad> =
        PARAM_REGEX.findAll(raw).mapNotNull { m ->
            val type = m.groupValues[1].uppercase()
            val fc = m.groupValues[2].replace(',', '.').toDoubleOrNull() ?: return@mapNotNull null
            val gainDb = m.groupValues[3].replace(',', '.').toDoubleOrNull() ?: return@mapNotNull null
            val q = m.groupValues[4].replace(',', '.').toDoubleOrNull() ?: return@mapNotNull null
            if (fc !in 10.0..(fs * 0.49) || q <= 0.01 || !gainDb.isFinite()) return@mapNotNull null
            designRbjBiquad(type, fc, gainDb.coerceIn(-30.0, 30.0), q, fs)
        }.toList()

    private fun designRbjBiquad(type: String, fc: Double, gainDb: Double, q: Double, fs: Double): Biquad {
        val a = 10.0.pow(gainDb / 40.0)
        val w0 = 2.0 * PI * fc / fs
        val cosW0 = cos(w0)
        val sinW0 = sin(w0)
        val alpha = sinW0 / (2.0 * q)
        val twoSqrtAAlpha = 2.0 * sqrt(a) * alpha
        val c = when (type) {
            "PK" -> doubleArrayOf(1 + alpha * a, -2 * cosW0, 1 - alpha * a, 1 + alpha / a, -2 * cosW0, 1 - alpha / a)
            "LSC" -> doubleArrayOf(
                a * ((a + 1) - (a - 1) * cosW0 + twoSqrtAAlpha),
                2 * a * ((a - 1) - (a + 1) * cosW0),
                a * ((a + 1) - (a - 1) * cosW0 - twoSqrtAAlpha),
                (a + 1) + (a - 1) * cosW0 + twoSqrtAAlpha,
                -2 * ((a - 1) + (a + 1) * cosW0),
                (a + 1) + (a - 1) * cosW0 - twoSqrtAAlpha
            )
            else -> doubleArrayOf(
                a * ((a + 1) + (a - 1) * cosW0 + twoSqrtAAlpha),
                -2 * a * ((a - 1) + (a + 1) * cosW0),
                a * ((a + 1) + (a - 1) * cosW0 - twoSqrtAAlpha),
                (a + 1) - (a - 1) * cosW0 + twoSqrtAAlpha,
                2 * ((a - 1) - (a + 1) * cosW0),
                (a + 1) - (a - 1) * cosW0 - twoSqrtAAlpha
            )
        }
        return Biquad(c[0] / c[3], c[1] / c[3], c[2] / c[3], c[4] / c[3], c[5] / c[3])
    }

    private fun interpolateLogPoints(points: List<Pair<Double, Double>>, freqHz: Double): Double {
        if (points.isEmpty()) return 0.0
        if (freqHz <= points.first().first) return points.first().second
        if (freqHz >= points.last().first) return points.last().second
        var lo = 0
        var hi = points.lastIndex
        while (hi - lo > 1) {
            val mid = (lo + hi) ushr 1
            if (points[mid].first <= freqHz) lo = mid else hi = mid
        }
        val (f0, g0) = points[lo]
        val (f1, g1) = points[hi]
        val denom = ln(f1 / f0).coerceAtLeast(1e-9)
        val t = (ln(freqHz / f0) / denom).coerceIn(0.0, 1.0)
        return g0 + (g1 - g0) * t
    }
}
