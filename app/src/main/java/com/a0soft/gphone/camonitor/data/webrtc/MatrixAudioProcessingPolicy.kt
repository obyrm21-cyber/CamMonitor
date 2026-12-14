package com.a0soft.gphone.camonitor.data.webrtc

/**
 * Processing is selected for the microphone that is physically near the loudspeaker.
 * The camera endpoint plays received PTT audio through its speaker while its ambient
 * microphone remains active, so echo cancellation stays enabled on that capture path.
 *
 * Noise suppression is enabled for both profiles as a conservative first-pass echo/noise
 * mitigation. It can reduce faint environmental sounds; validate against the device matrix
 * before changing this default. AGC remains off to avoid pumping room noise and feedback.
 */
internal data class MatrixAudioProcessingPolicy(
    val echoCancellation: Boolean,
    val noiseSuppression: Boolean,
    val automaticGainControl: Boolean = false
) {
    companion object {
        fun ambientMonitor() = MatrixAudioProcessingPolicy(
            echoCancellation = true,
            noiseSuppression = false,
            automaticGainControl = false
        )

        fun intercom() = MatrixAudioProcessingPolicy(
            echoCancellation = true,
            noiseSuppression = true,
            automaticGainControl = false
        )
    }
}
