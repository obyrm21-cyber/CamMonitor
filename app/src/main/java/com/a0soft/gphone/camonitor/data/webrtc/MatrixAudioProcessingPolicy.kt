package com.a0soft.gphone.camonitor.data.webrtc

/**
 * Capture processing for Matrix's two microphone paths.
 *
 * The ambient camera microphone remains open while the camera endpoint plays received
 * audio through its speaker. Keep echo cancellation enabled and enable software noise
 * suppression to reduce steady room noise and residual echo. Hardware NS stays disabled
 * in JavaAudioDeviceModule so the same signal is not passed through two NS stages.
 *
 * AGC deliberately remains off: automatic gain can pump background noise and make
 * speaker-to-microphone feedback more noticeable. Alfred's private AudioRecord
 * implementation is not copied; only the independently validated processing goals
 * are applied to WebRTC's supported Android audio path.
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
