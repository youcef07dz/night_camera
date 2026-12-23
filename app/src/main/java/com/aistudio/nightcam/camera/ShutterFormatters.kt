package com.aistudio.nightcam.camera

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.roundToLong

object ShutterFormatters {

    val STANDARD_SHUTTER_NS: List<Long> = listOf(
        1_000_000_000L / 4000L, // 1/4000
        1_000_000_000L / 2000L, // 1/2000
        1_000_000_000L / 1000L, // 1/1000
        1_000_000_000L / 500L,  // 1/500
        1_000_000_000L / 250L,  // 1/250
        1_000_000_000L / 125L,  // 1/125
        1_000_000_000L / 60L,   // 1/60
        1_000_000_000L / 30L,   // 1/30
        1_000_000_000L / 15L,   // 1/15
        1_000_000_000L / 8L,    // 1/8
        1_000_000_000L / 4L,    // 1/4
        1_000_000_000L / 2L,    // 1/2
        1_000_000_000L,         // 1"
        2_000_000_000L,         // 2"
        4_000_000_000L,         // 4"
        8_000_000_000L,         // 8"
        15_000_000_000L,        // 15"
        30_000_000_000L         // 30"
    )

    val STANDARD_ISOS: List<Int> = listOf(
        50, 100, 200, 400, 800, 1600, 3200, 6400, 12800
    )

    fun formatShutter(ns: Long?): String {
        if (ns == null || ns <= 0L) return "AUTO"
        val sec = ns / 1_000_000_000.0
        return when {
            sec >= 0.95 -> {
                val rounded = if (sec >= 10.0) sec.roundToInt().toString()
                else {
                    val tenths = (sec * 10.0).roundToInt() / 10.0
                    if (abs(tenths - tenths.roundToInt()) < 0.05) tenths.roundToInt().toString()
                    else String.format(java.util.Locale.US, "%.1f", tenths)
                }
                "${rounded}s"
            }
            sec >= 0.2 -> {
                val denom = (1.0 / sec).roundToInt().coerceAtLeast(2)
                "1/$denom"
            }
            else -> {
                val denom = (1.0 / sec).roundToInt().coerceAtLeast(1)
                "1/$denom"
            }
        }
    }

    fun formatIso(iso: Int?): String = iso?.toString() ?: "AUTO"

    fun formatZoom(zoom: Float): String {
        return String.format(java.util.Locale.US, "%.1f×", zoom)
    }

    fun formatLightEnhance(level: Float): String {
        if (level <= 0.01f) return "OFF"
        val gain = lightLevelToGain(level)
        return String.format(java.util.Locale.US, "+%.1f×", gain)
    }

    fun formatLightEv(level: Float): String {
        if (level <= 0.01f) return "0.0 EV"
        val ev = ln(lightLevelToGain(level).toDouble()) / ln(2.0)
        return String.format(java.util.Locale.US, "+%.1f EV", ev)
    }

    /**
     * Maps normalized slider [0..1] to live GPU linear gain [1.0..6.5].
     * Smooth exponential curve gives fine precision at low boosts and dramatic visibility in pitch dark.
     */
    fun lightLevelToGain(level: Float): Float {
        val clamped = level.coerceIn(0f, 1f)
        if (clamped <= 0.005f) return 1.0f
        return 1.0f + (clamped.pow(1.35f) * 5.5f)
    }

    /**
     * Maps normalized slider [0..1] to shadow gamma exponent [1.0..2.35].
     */
    fun lightLevelToGamma(level: Float): Float {
        val clamped = level.coerceIn(0f, 1f)
        return 1.0f + clamped * 1.25f
    }

    fun shutterToFraction(ns: Long, minNs: Long, maxNs: Long): Float {
        val safeMin = minNs.coerceAtLeast(1L).toDouble()
        val safeMax = maxNs.coerceAtLeast(minNs + 1L).toDouble()
        val clamped = ns.toDouble().coerceIn(safeMin, safeMax)
        return ((ln(clamped) - ln(safeMin)) / (ln(safeMax) - ln(safeMin))).toFloat().coerceIn(0f, 1f)
    }

    fun fractionToShutter(fraction: Float, minNs: Long, maxNs: Long): Long {
        val safeMin = minNs.coerceAtLeast(1L).toDouble()
        val safeMax = maxNs.coerceAtLeast(minNs + 1L).toDouble()
        val logVal = ln(safeMin) + fraction.coerceIn(0f, 1f) * (ln(safeMax) - ln(safeMin))
        return exp(logVal).roundToLong().coerceIn(minNs, maxNs)
    }

    fun isoToFraction(iso: Int, minIso: Int, maxIso: Int): Float {
        val safeMin = minIso.coerceAtLeast(1).toDouble()
        val safeMax = maxIso.coerceAtLeast(minIso + 1).toDouble()
        val clamped = iso.toDouble().coerceIn(safeMin, safeMax)
        return ((ln(clamped) - ln(safeMin)) / (ln(safeMax) - ln(safeMin))).toFloat().coerceIn(0f, 1f)
    }

    fun fractionToIso(fraction: Float, minIso: Int, maxIso: Int): Int {
        val safeMin = minIso.coerceAtLeast(1).toDouble()
        val safeMax = maxIso.coerceAtLeast(minIso + 1).toDouble()
        val logVal = ln(safeMin) + fraction.coerceIn(0f, 1f) * (ln(safeMax) - ln(safeMin))
        val raw = exp(logVal).roundToInt()
        // Round to clean camera steps above 200
        val stepped = when {
            raw < 100 -> (raw / 5) * 5
            raw < 400 -> (raw / 10) * 10
            raw < 1600 -> (raw / 50) * 50
            else -> (raw / 100) * 100
        }
        return stepped.coerceIn(minIso, maxIso)
    }

    fun formatDuration(elapsedSec: Long): String {
        val mins = elapsedSec / 60
        val secs = elapsedSec % 60
        val hrs = mins / 60
        return if (hrs > 0) {
            String.format(java.util.Locale.US, "%d:%02d:%02d", hrs, mins % 60, secs)
        } else {
            String.format(java.util.Locale.US, "%02d:%02d", mins, secs)
        }
    }

    fun formatFileSize(bytes: Long): String {
        return when {
            bytes < 1024L -> "$bytes B"
            bytes < 1024L * 1024L -> String.format(java.util.Locale.US, "%.1f KB", bytes / 1024.0)
            else -> String.format(java.util.Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
        }
    }

    fun presetsForShutter(minNs: Long, maxNs: Long): List<Long> {
        val filtered = STANDARD_SHUTTER_NS.filter { it in minNs..maxNs }
        if (filtered.size >= 4) return filtered
        return listOf(minNs, (minNs + maxNs) / 4, (minNs + maxNs) / 2, maxNs).distinct().sorted()
    }

    fun presetsForIso(minIso: Int, maxIso: Int): List<Int> {
        val filtered = STANDARD_ISOS.filter { it in minIso..maxIso }
        if (filtered.isNotEmpty()) return filtered
        return listOf(minIso, maxIso).distinct().sorted()
    }

    fun stepShutter(currentNs: Long?, direction: Int, minNs: Long, maxNs: Long): Long {
        val presets = presetsForShutter(minNs, maxNs)
        if (currentNs == null) return presets[presets.size / 2]
        val closestIdx = presets.indices.minByOrNull { abs(ln(presets[it].toDouble()) - ln(currentNs.toDouble())) } ?: 0
        val nextIdx = (closestIdx + direction).coerceIn(0, presets.lastIndex)
        return presets[nextIdx]
    }

    fun stepIso(currentIso: Int?, direction: Int, minIso: Int, maxIso: Int): Int {
        val presets = presetsForIso(minIso, maxIso)
        if (currentIso == null) return presets[presets.size / 2]
        val closestIdx = presets.indices.minByOrNull { abs(presets[it] - currentIso) } ?: 0
        val nextIdx = (closestIdx + direction).coerceIn(0, presets.lastIndex)
        return presets[nextIdx]
    }
}
