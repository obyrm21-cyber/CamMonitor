package com.a0soft.gphone.camonitor.data.webrtc

/**
 * Keeps ambient surveillance audio faithful to Alfred's inspected capture profile while
 * retaining echo/noise processing for the two-way intercom microphone.
 *
 * Hardware AEC/NS are enabled at the AudioDeviceModule. WebRTC automatically disables the
 * matching software processor when the Android hardware effect is successfully activated.
 */
internal data class MatrixAudioProcessingPolicy(
    val echoCancellation: Boolean,
    val noiseSuppression: Boolean?,
    val automaticGainControl: Boolean = false
) {
    companion object {
        fun ambientMonitor() = MatrixAudioProcessingPolicy(
            echoCancellation = false,
            noiseSuppression = null,
            automaticGainControl = false
        )

        fun intercom() = MatrixAudioProcessingPolicy(
            echoCancellation = true,
            noiseSuppression = true,
            automaticGainControl = false
        )
    }
}
