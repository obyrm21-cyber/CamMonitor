package com.a0soft.gphone.camonitor.data.webrtc

/**
 * Processing is selected for the microphone that is physically near the loudspeaker.
 * The camera endpoint plays received PTT audio through its speaker while its ambient
 * microphone remains active, so echo cancellation stays enabled on that capture path.
 *
 * Noise suppression is enabled for both profiles to improve speech intelligibility in noisy rooms.
 * It can suppress very faint environmental sounds, so this is a test profile to validate on the
 * target phones. AGC is enabled in this isolated comparison profile; it may raise background noise or cause pumping.
 */
internal data class MatrixAudioProcessingPolicy(
    val echoCancellation: Boolean,
    val noiseSuppression: Boolean,
    val automaticGainControl: Boolean = false
) {
    companion object {
        fun ambientMonitor() = MatrixAudioProcessingPolicy(
            echoCancellation = true,
            noiseSuppression = true,
            automaticGainControl = true
        )

        fun intercom() = MatrixAudioProcessingPolicy(
            echoCancellation = true,
            noiseSuppression = true,
            automaticGainControl = true
        )
    }
}
