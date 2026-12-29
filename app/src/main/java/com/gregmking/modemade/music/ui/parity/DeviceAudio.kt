package com.gregmking.modemade.music.ui.parity

import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaRouter2
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.gregmking.modemade.design.api.*
import com.gregmking.modemade.music.R

/** Where the sound comes out, and the system's own switcher for it. The switcher has the volume too. */
@Stable
internal class MusicOutput(val name: String, val open: () -> Unit)

@Composable
internal fun rememberMusicOutput(onUnavailable: () -> Unit): MusicOutput? {
    val context = LocalContext.current
    val audio = remember(context) { context.getSystemService(AudioManager::class.java) } ?: return null
    val main = remember { Handler(Looper.getMainLooper()) }
    var output by remember(audio) { mutableStateOf(readOutput(audio)) }
    DisposableEffect(context, audio) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) { output = readOutput(audio) }
        }
        ContextCompat.registerReceiver(context, receiver, IntentFilter("android.media.STREAM_DEVICES_CHANGED_ACTION"),
            ContextCompat.RECEIVER_NOT_EXPORTED)
        val callback = object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) { output = readOutput(audio) }
            override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) { output = readOutput(audio) }
        }
        audio.registerAudioDeviceCallback(callback, main)
        onDispose {
            context.unregisterReceiver(receiver)
            audio.unregisterAudioDeviceCallback(callback)
        }
    }
    LifecycleResumeEffect(audio) {
        output = readOutput(audio)
        onPauseOrDispose { }
    }
    val name = output.name ?: stringResource(output.fallback)
    val unavailable by rememberUpdatedState(onUnavailable)
    return remember(name, context) {
        MusicOutput(name) {
            val opened = try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) MediaRouter2.getInstance(context).showSystemOutputSwitcher()
                else { context.startActivity(Intent(Settings.Panel.ACTION_VOLUME)); true }
            } catch (_: ActivityNotFoundException) { false } catch (_: SecurityException) { false }
            if (!opened) unavailable()
        }
    }
}

private data class Output(val name: String?, val fallback: Int)

private fun readOutput(audio: AudioManager): Output {
    val media = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build()
    val device = audio.getAudioDevicesForAttributes(media).firstOrNull()
        ?: return Output(null, R.string.ui_parity_output_phone)
    val name = device.productName?.toString()?.removePrefix("USB-Audio - ")?.trim()?.takeIf { it.isNotEmpty() }
    return when (device.type) {
        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER, AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> Output(null, R.string.ui_parity_output_phone)
        // On the headphone jack, Android gives the phone's own name.
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET -> Output(null, R.string.ui_parity_output_headphones)
        AudioDeviceInfo.TYPE_USB_HEADSET -> Output(name, R.string.ui_parity_output_headphones)
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLE_HEADSET, AudioDeviceInfo.TYPE_BLE_SPEAKER, AudioDeviceInfo.TYPE_HEARING_AID ->
            Output(name, R.string.ui_parity_output_bluetooth)
        else -> Output(name, R.string.ui_parity_output_speaker)
    }
}
