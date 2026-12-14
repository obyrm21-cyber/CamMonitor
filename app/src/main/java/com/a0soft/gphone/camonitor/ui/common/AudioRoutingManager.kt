package com.a0soft.gphone.camonitor.ui.common

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import com.a0soft.gphone.camonitor.log.AppLogger

/**
 * Routes communication audio without changing the user's chosen volume.
 *
 * Automatically forcing STREAM_VOICE_CALL to a high level can create an acoustic
 * feedback loop when the camera speaker is close to its microphone. Prefer a
 * connected communication headset; otherwise use the built-in speaker at the
 * volume selected by the user.
 */
object AudioRoutingManager {
    private const val TAG = "AudioRoutingManager"

    fun routeToSpeaker(context: Context, @Suppress("UNUSED_PARAMETER") adjustVolume: Boolean = false) {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        try {
            am.mode = AudioManager.MODE_IN_COMMUNICATION

            val communicationDevices = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                am.availableCommunicationDevices
            } else {
                emptyList()
            }
            val headsetTypes = setOf(
                AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
                AudioDeviceInfo.TYPE_BLE_HEADSET,
                AudioDeviceInfo.TYPE_WIRED_HEADSET,
                AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
                AudioDeviceInfo.TYPE_USB_HEADSET,
                AudioDeviceInfo.TYPE_USB_DEVICE,
                AudioDeviceInfo.TYPE_HEARING_AID
            )

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val preferred = communicationDevices.firstOrNull { it.type in headsetTypes }
                    ?: communicationDevices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
                if (preferred != null) {
                    val success = am.setCommunicationDevice(preferred)
                    AppLogger.i(TAG, "Selected communication device: ${preferred.productName} (type=${preferred.type}), success=$success")
                } else {
                    AppLogger.w(TAG, "No communication device available; leaving system routing unchanged")
                }
            } else {
                @Suppress("DEPRECATION")
                val headsetConnected = am.isWiredHeadsetOn || am.isBluetoothScoOn
                @Suppress("DEPRECATION")
                am.isSpeakerphoneOn = !headsetConnected
                AppLogger.i(TAG, "Legacy route selected; headsetConnected=$headsetConnected")
            }

            AppLogger.i(TAG, "Voice-call volume left unchanged at user-selected level")
        } catch (e: Exception) {
            AppLogger.e(TAG, "Failed to route audio", e)
        }
    }

    fun restoreNormalMode(context: Context) {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                am.clearCommunicationDevice()
            }
            @Suppress("DEPRECATION")
            am.isSpeakerphoneOn = false
            am.mode = AudioManager.MODE_NORMAL
            AppLogger.i(TAG, "Restored audio routing and mode to NORMAL")
        } catch (e: Exception) {
            AppLogger.e(TAG, "Failed to restore audio mode", e)
        }
    }
}
