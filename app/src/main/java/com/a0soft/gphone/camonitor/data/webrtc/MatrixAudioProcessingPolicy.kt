package com.a0soft.gphone.camonitor.data.webrtc

/**
 * Processing is selected for the microphone that is physically near the loudspeaker.
 * The camera endpoint plays received PTT audio through its speaker while its ambient
 * microphone remains active, so echo cancellation stays enabled on that capture path.
 *
 * Ambient software noise suppression is enabled in this isolated audio candidate to
 * improve speech intelligibility. It may suppress faint environmental sounds and must
 * be validated on the target phones. AGC remains off to avoid pumping room noise.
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
            automaticGainControl = false
        )

        fun intercom() = MatrixAudioProcessingPolicy(
            echoCancellation = true,
            noiseSuppression = true,
            automaticGainControl = false
        )
    }
}
