package io.github.ekkus93.wavelink.audio

import kotlin.math.roundToInt

/**
 * One update per approximately one second of active playout. Filtered PI control,
 * bounded integral and slew rate, no shared wall-clock assumptions. Hardware
 * calibration still required: Android AudioTrack playback-rate support varies.
 */
internal class AdaptiveDriftController {
    private var filteredError = 0.0
    private var integral = 0.0
    private var output = 0

    fun update(bufferedMs: Double, targetMs: Int): Int {
        require(bufferedMs.isFinite() && bufferedMs >= 0.0 && targetMs in 30..150)
        val error = bufferedMs - targetMs
        filteredError += 0.125 * (error - filteredError)
        val proportional = 12.0 * filteredError
        val candidate = (integral + 0.65 * filteredError).coerceIn(-500.0,500.0)
        val raw = proportional + candidate
        // Anti-windup: don't accumulate deeper into saturation.
        if (raw in -500.0..500.0 || raw > 500 && filteredError < 0 || raw < -500 && filteredError > 0)
            integral = candidate
        val desired = (proportional + integral).roundToInt().coerceIn(-500,500)
        output += (desired-output).coerceIn(-40,40)
        return output
    }

    fun reset() {
        filteredError=0.0
        integral=0.0
        output=0
    }
}
