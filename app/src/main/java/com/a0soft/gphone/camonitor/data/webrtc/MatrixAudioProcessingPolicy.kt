package com.a0soft.gphone.camonitor.data.webrtc

/**
 * Use Android's built-in AEC/NS when available and enable the corresponding WebRTC software
 * processor only as a fallback. Software AGC is deliberately not requested for ambient audio.
 */
internal data class MatrixAudioProcessingPolicy(
    val useSoftwareAec: Boolean,
    val useSoftwareNs: Boolean,
    val useSoftwareAgc: Boolean = false
) {
    companion object {
        fun forHardwareSupport(
            hardwareAecSupported: Boolean,
            hardwareNsSupported: Boolean
        ) = MatrixAudioProcessingPolicy(
            useSoftwareAec = !hardwareAecSupported,
            useSoftwareNs = !hardwareNsSupported,
            useSoftwareAgc = false
        )
    }
}
