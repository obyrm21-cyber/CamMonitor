package com.a0soft.gphone.camonitor.webrtc

import android.media.AudioFormat
import com.a0soft.gphone.camonitor.data.webrtc.MatrixAudioCaptureMonitor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class MatrixAudioCaptureMonitorTest {

    @Test
    fun sampledPcm16BufferProducesLevelAndFormatMetrics() {
        var nowMs = 1_000L
        val monitor = MatrixAudioCaptureMonitor { nowMs }
        val pcm = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN)
            .putShort(16_384.toShort())
            .putShort((-16_384).toShort())
            .apply { flip() }

        repeat(10) {
            monitor.onAudioDataRecorded(
                AudioFormat.ENCODING_PCM_16BIT,
                channelCount = 1,
                sampleRate = 48_000,
                audioBuffer = pcm
            )
        }
        nowMs += 500L

        val snapshot = monitor.snapshot()
        assertEquals(10L, snapshot.frames)
        assertEquals(2L, snapshot.samples)
        assertEquals(48_000, snapshot.sampleRate)
        assertEquals(1, snapshot.channels)
        assertEquals(AudioFormat.ENCODING_PCM_16BIT, snapshot.encoding)
        assertTrue("Half-scale PCM should be close to -6 dBFS", snapshot.rmsDbfsTenths in -610..-590)
        assertEquals(snapshot.rmsDbfsTenths, snapshot.peakDbfsTenths)
        assertEquals(500L, snapshot.ageMs)
    }

    @Test
    fun unsupportedPcmFormatIsCountedButNotDecoded() {
        val monitor = MatrixAudioCaptureMonitor { 2_000L }
        val buffer = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(0x12345678)
            .apply { flip() }

        monitor.onAudioDataRecorded(
            audioFormat = AudioFormat.ENCODING_PCM_8BIT,
            channelCount = 1,
            sampleRate = 16_000,
            audioBuffer = buffer
        )

        val snapshot = monitor.snapshot()
        assertEquals(1L, snapshot.frames)
        assertEquals(0L, snapshot.samples)
        assertEquals(16_000, snapshot.sampleRate)
        assertEquals(AudioFormat.ENCODING_PCM_8BIT, snapshot.encoding)
        assertEquals(-900, snapshot.rmsDbfsTenths)
        assertEquals(-1L, snapshot.ageMs)
    }
}
