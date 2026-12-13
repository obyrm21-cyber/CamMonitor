package com.a0soft.gphone.camonitor.webrtc

import com.a0soft.gphone.camonitor.data.webrtc.MatrixAudioProcessingPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MatrixAudioProcessingPolicyTest {

    @Test
    fun ambientMonitorMatchesAlfredAudioCaptureProfile() {
        val policy = MatrixAudioProcessingPolicy.ambientMonitor()

        assertFalse(policy.echoCancellation)
        assertEquals(null, policy.noiseSuppression)
        assertFalse(policy.automaticGainControl)
    }

    @Test
    fun intercomKeepsEchoAndNoiseProcessingWithoutForcingAgc() {
        val policy = MatrixAudioProcessingPolicy.intercom()

        assertTrue(policy.echoCancellation)
        assertEquals(true, policy.noiseSuppression)
        assertFalse(policy.automaticGainControl)
    }
}
