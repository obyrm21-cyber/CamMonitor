package com.a0soft.gphone.camonitor.data.webrtc

/**
 * Processing is selected for the microphone that is physically near the loudspeaker.
 * The camera endpoint plays received PTT audio through its speaker while its ambient
 * microphone remains active, so echo cancellation stays enabled on that capture path.
 *
 * Ambient software noise suppression and WebRTC software AGC are enabled in this
 * isolated audio candidate. NS may suppress faint environmental sounds; AGC can raise
 * quiet speech but may also raise the room-noise floor. Validate both on target phones.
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
            automaticGainControl = false
        )
    }
}
