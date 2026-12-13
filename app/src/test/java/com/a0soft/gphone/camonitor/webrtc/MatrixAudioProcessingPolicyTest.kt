package com.a0soft.gphone.camonitor.webrtc

import com.a0soft.gphone.camonitor.data.webrtc.MatrixAudioProcessingPolicy
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MatrixAudioProcessingPolicyTest {

    @Test
    fun hardwareEffectsAvoidDuplicateSoftwareProcessing() {
        val policy = MatrixAudioProcessingPolicy.forHardwareSupport(
            hardwareAecSupported = true,
            hardwareNsSupported = true
        )

        assertFalse(policy.useSoftwareAec)
        assertFalse(policy.useSoftwareNs)
        assertFalse(policy.useSoftwareAgc)
    }

    @Test
    fun missingHardwareEffectsEnableOnlyRequiredSoftwareFallbacks() {
        val policy = MatrixAudioProcessingPolicy.forHardwareSupport(
            hardwareAecSupported = false,
            hardwareNsSupported = true
        )
        assertTrue(policy.useSoftwareAec)
        assertFalse(policy.useSoftwareNs)
        assertFalse(policy.useSoftwareAgc)

        val noHardwareEffects = MatrixAudioProcessingPolicy.forHardwareSupport(
            hardwareAecSupported = false,
            hardwareNsSupported = false
        )
        assertTrue(noHardwareEffects.useSoftwareAec)
        assertTrue(noHardwareEffects.useSoftwareNs)
        assertFalse(noHardwareEffects.useSoftwareAgc)
    }
}
