package com.a0soft.gphone.camonitor.webrtc

import com.a0soft.gphone.camonitor.data.webrtc.MatrixAudioProcessingPolicy
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MatrixAudioProcessingPolicyTest {

    @Test
    fun ambientCameraMicrophoneEnablesAgcForQuietSpeech() {
        val policy = MatrixAudioProcessingPolicy.ambientMonitor()

        assertTrue(policy.echoCancellation)
        assertTrue(policy.noiseSuppression)
        assertTrue(policy.automaticGainControl)
    }

    @Test
    fun viewerPttMicrophoneEnablesAgcForSpeech() {
        val policy = MatrixAudioProcessingPolicy.intercom()

        assertTrue(policy.echoCancellation)
        assertTrue(policy.noiseSuppression)
        assertFalse(policy.automaticGainControl)
    }
}
