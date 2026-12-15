package com.a0soft.gphone.camonitor.webrtc

import com.a0soft.gphone.camonitor.data.webrtc.MatrixAudioProcessingPolicy
import org.junit.Assert.assertTrue
import org.junit.Test

class MatrixAudioProcessingPolicyTest {

    @Test
    fun ambientCameraMicrophoneUsesSoftwareEchoAndNoiseSuppressionWithAgc() {
        val policy = MatrixAudioProcessingPolicy.ambientMonitor()

        assertTrue(policy.echoCancellation)
        assertTrue(policy.noiseSuppression)
        assertTrue(policy.automaticGainControl)
    }

    @Test
    fun viewerPttMicrophoneKeepsEchoAndNoiseProcessingWithAgc() {
        val policy = MatrixAudioProcessingPolicy.intercom()

        assertTrue(policy.echoCancellation)
        assertTrue(policy.noiseSuppression)
        assertTrue(policy.automaticGainControl)
    }
}
