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
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.gregmking.modemade.design.api.*
import com.gregmking.modemade.music.R
import kotlin.math.roundToInt

/** Actual system music stream and audio route, not an independent in-app player or volume. */
@Composable
internal fun MusicDeviceAudioControls() {
    val context = LocalContext.current
    val audio = remember(context) { context.getSystemService(AudioManager::class.java) } ?: return
    val main = remember { Handler(Looper.getMainLooper()) }
    var touching by remember(audio) { mutableStateOf(false) }
    // Follows the finger smoothly between whole volume steps.
    var dragged by remember(audio) { mutableStateOf<Float?>(null) }
    var volume by remember(audio) { mutableIntStateOf(readMediaVolume(audio)) }
    var minimum by remember(audio) { mutableIntStateOf(audio.getStreamMinVolume(AudioManager.STREAM_MUSIC)) }
    var maximum by remember(audio) { mutableIntStateOf(audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)) }
    var fixed by remember(audio) { mutableStateOf(audio.isVolumeFixed) }
    var output by remember(audio) { mutableStateOf(readOutput(audio)) }
    var outputFailed by remember { mutableStateOf(false) }
    fun sync() {
        minimum = audio.getStreamMinVolume(AudioManager.STREAM_MUSIC)
        maximum = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        fixed = audio.isVolumeFixed
        if (!touching) volume = readMediaVolume(audio)
        output = readOutput(audio)
    }
    DisposableEffect(context, audio) {
        val changes = IntentFilter().apply {
            addAction("android.media.VOLUME_CHANGED_ACTION")
            addAction("android.media.STREAM_MUTE_CHANGED_ACTION")
            addAction("android.media.STREAM_DEVICES_CHANGED_ACTION")
        }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) { sync() }
        }
        ContextCompat.registerReceiver(context, receiver, changes, ContextCompat.RECEIVER_NOT_EXPORTED)
        val callback = object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) { sync() }
            override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) { sync() }
        }
        audio.registerAudioDeviceCallback(callback, main)
        onDispose {
            context.unregisterReceiver(receiver)
            audio.unregisterAudioDeviceCallback(callback)
        }
    }
    LifecycleResumeEffect(audio) {
        sync()
        onPauseOrDispose { }
    }
    val canAdjust = !fixed && maximum > minimum
    val volumeValue = if (maximum > minimum) ((volume - minimum).toFloat() / (maximum - minimum)).coerceIn(0f,1f) else 0f
    fun setFraction(fraction: Float) {
        if (!canAdjust) return
        val step = (minimum + fraction.coerceIn(0f,1f) * (maximum - minimum)).roundToInt().coerceIn(minimum, maximum)
        if (step != volume) {
            try {
                audio.setStreamVolume(AudioManager.STREAM_MUSIC, step, 0)
                volume = step
            } catch (_: SecurityException) { sync() }
        }
    }
    val volumeSlot: @Composable (Modifier) -> Unit = { modifier ->
        if (canAdjust) Row(modifier, verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            AppSymbol(UiSymbol.Volume, modifier = Modifier.size(22.dp))
            // A slider, not a seek bar: a seek bar previews on touch-down, so a page scroll that
            // began here would jump the volume. The slider reports nothing until it's really dragged.
            // Hardware key/broadcast updates follow the system except while this finger owns it.
            AppSlider(dragged ?: volumeValue, stringResource(R.string.ui_parity_volume), {
                if (touching) dragged = it
                setFraction(it)
            }, Modifier.weight(1f).pointerInput(audio) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    touching = true
                    try {
                        do { val event = awaitPointerEvent(PointerEventPass.Initial) } while (event.changes.any { it.pressed })
                    } finally {
                        touching = false
                        dragged = null
                        sync()
                    }
                }
            })
        }
    }
    val outputSlot: @Composable (Modifier) -> Unit = { modifier ->
        val label = output.name ?: stringResource(output.fallback)
        AppButton(label, onClick = {
            outputFailed = try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    !MediaRouter2.getInstance(context).showSystemOutputSwitcher()
                } else {
                    context.startActivity(Intent(Settings.Panel.ACTION_VOLUME))
                    false
                }
            } catch (_: ActivityNotFoundException) { true } catch (_: SecurityException) { true }
        }, modifier = modifier, kind = ButtonKind.Secondary)
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            if (maxWidth < 320.dp || LocalDensity.current.fontScale >= 1.3f) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    volumeSlot(Modifier.fillMaxWidth())
                    outputSlot(Modifier.fillMaxWidth())
                }
            } else Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (canAdjust) volumeSlot(Modifier.weight(1f))
                outputSlot(Modifier.widthIn(max = if (canAdjust) 148.dp else 320.dp))
            }
        }
        if (outputFailed) AppText(stringResource(R.string.ui_parity_output_unavailable), role = TextRole.Supporting, tone = TextTone.Error)
    }
}

private fun readMediaVolume(audio: AudioManager): Int =
    if (audio.isStreamMute(AudioManager.STREAM_MUSIC)) audio.getStreamMinVolume(AudioManager.STREAM_MUSIC)
    else audio.getStreamVolume(AudioManager.STREAM_MUSIC)

private data class Output(val name: String?, val fallback: Int)

private fun readOutput(audio: AudioManager): Output {
    val media = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build()
    val device = audio.getAudioDevicesForAttributes(media).firstOrNull()
        ?: return Output(null, R.string.ui_parity_output_phone)
    val name = device.productName?.toString()?.removePrefix("USB-Audio - ")?.trim()?.takeIf { it.isNotEmpty() }
    return when (device.type) {
        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER, AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> Output(null, R.string.ui_parity_output_phone)
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_USB_HEADSET ->
            Output(name, R.string.ui_parity_output_headphones)
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLE_HEADSET, AudioDeviceInfo.TYPE_BLE_SPEAKER, AudioDeviceInfo.TYPE_HEARING_AID ->
            Output(name, R.string.ui_parity_output_bluetooth)
        else -> Output(name, R.string.ui_parity_output_speaker)
    }
}
