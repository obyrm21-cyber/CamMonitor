package com.a0soft.gphone.camonitor.data.webrtc

import android.media.AudioFormat
import android.os.SystemClock
import org.webrtc.audio.AudioRecordDataCallback
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.sqrt

internal data class MatrixAudioCaptureSnapshot(
    val frames: Long,
    val samples: Long,
    val sampleRate: Int,
    val channels: Int,
    val encoding: Int,
    val rmsDbfsTenths: Int,
    val peakDbfsTenths: Int,
    val ageMs: Long
)

/**
 * Alfred's inspected APK injects a custom AudioRecord into JavaAudioDeviceModule and fans out
 * timestamped PCM buffers to sinks. Matrix uses Stream WebRTC's supported pre-APM PCM callback
 * instead: it is sampled for lightweight diagnostics and the original buffer is never modified.
 */
internal class MatrixAudioCaptureMonitor(
    private val clockMs: () -> Long = { SystemClock.elapsedRealtime() }
) : AudioRecordDataCallback {
    private val frames = AtomicLong()
    private val samples = AtomicLong()
    private val sampleRate = AtomicInteger()
    private val channels = AtomicInteger()
    private val encoding = AtomicInteger()
    private val rmsDbfsTenths = AtomicInteger(MIN_DBFS_TENTHS)
    private val peakDbfsTenths = AtomicInteger(MIN_DBFS_TENTHS)
    private val lastSampleAtMs = AtomicLong()

    override fun onAudioDataRecorded(
        audioFormat: Int,
        channelCount: Int,
        sampleRate: Int,
        audioBuffer: ByteBuffer
    ) {
        val frameNumber = frames.incrementAndGet()
        this.sampleRate.set(sampleRate)
        channels.set(channelCount)
        encoding.set(audioFormat)

        // One in ten 10 ms callbacks is sufficient for input-level diagnostics and keeps
        // work on WebRTC's real-time AudioRecord thread deliberately small.
        if (audioFormat != AudioFormat.ENCODING_PCM_16BIT || frameNumber % ANALYZE_EVERY_N_FRAMES != 0L) {
            return
        }

        val pcm = audioBuffer.duplicate().order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        val count = pcm.remaining()
        if (count <= 0) return

        var peak = 0
        var sumSquares = 0.0
        while (pcm.hasRemaining()) {
            val value = pcm.get().toInt()
            val magnitude = abs(value)
            if (magnitude > peak) peak = magnitude
            sumSquares += value.toDouble() * value.toDouble()
        }

        val rms = sqrt(sumSquares / count.toDouble())
        samples.addAndGet(count.toLong())
        rmsDbfsTenths.set(toDbfsTenths(rms))
        peakDbfsTenths.set(toDbfsTenths(peak.toDouble()))
        lastSampleAtMs.set(clockMs())
    }

    fun snapshot(): MatrixAudioCaptureSnapshot {
        val last = lastSampleAtMs.get()
        val age = if (last == 0L) -1L else (clockMs() - last).coerceAtLeast(0L)
        return MatrixAudioCaptureSnapshot(
            frames = frames.get(),
            samples = samples.get(),
            sampleRate = sampleRate.get(),
            channels = channels.get(),
            encoding = encoding.get(),
            rmsDbfsTenths = rmsDbfsTenths.get(),
            peakDbfsTenths = peakDbfsTenths.get(),
            ageMs = age
        )
    }

    private fun toDbfsTenths(amplitude: Double): Int {
        if (amplitude <= 0.0) return MIN_DBFS_TENTHS
        val dbfs = 20.0 * log10(amplitude / PCM16_MAX_AMPLITUDE)
        return (dbfs * 10.0).toInt().coerceIn(MIN_DBFS_TENTHS, 0)
    }

    private companion object {
        const val ANALYZE_EVERY_N_FRAMES = 10L
        const val PCM16_MAX_AMPLITUDE = 32767.0
        const val MIN_DBFS_TENTHS = -900
    }
}
