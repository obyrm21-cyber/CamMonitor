package com.a0soft.gphone.camonitor.data.webrtc

/**
 * Processing is selected for the microphone that is physically near the loudspeaker.
 * The camera endpoint plays received PTT audio through its speaker while its ambient
 * microphone remains active, so echo cancellation must stay enabled on that capture path.
 * Noise suppression is kept off for ambient monitoring to preserve room sounds and enabled
 * for the viewer's PTT microphone to make speech clearer.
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
