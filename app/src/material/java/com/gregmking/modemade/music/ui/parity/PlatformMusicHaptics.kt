// Signature magnetic haptics adapted from Refrain (MIT), v1.9.3
// commit 711d7d3b56832b8f6f97a116242ef65b163a1960, core/haptics/Haptics.kt.
package com.gregmking.modemade.music.ui.parity

import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import com.gregmking.modemade.design.api.ProvideUiHaptics
import com.gregmking.modemade.design.api.UiHaptic
import com.gregmking.modemade.design.api.UiSlot
import com.gregmking.modemade.design.api.perform
import com.gregmking.modemade.music.SelectedSkin
import kotlinx.coroutines.CoroutineScope

/** Only the Material skin gets Refrain's magnetic signatures; other threshold events stay standard. */
@Composable
internal fun PlatformMusicHaptics(content: UiSlot) {
    val feedback = LocalHapticFeedback.current
    val local = LocalContext.current
    val scope = rememberCoroutineScope()
    val context = local.applicationContext ?: local
    val haptics = remember(feedback,context,scope) {
        val vibrator = runCatching { context.getSystemService(VibratorManager::class.java)?.defaultVibrator }.getOrNull()
        MagneticHaptics(feedback,vibrator,scope)
    }
    ProvideUiHaptics(haptics::perform,content)
}

private class MagneticHaptics(private val feedback: HapticFeedback,private val vibrator: Vibrator?,private val scope: CoroutineScope) {
    private val detach = runCatching {
        vibrator?.takeIf { it.hasVibrator() && it.areAllPrimitivesSupported(
            VibrationEffect.Composition.PRIMITIVE_LOW_TICK,VibrationEffect.Composition.PRIMITIVE_CLICK) }?.let {
            VibrationEffect.startComposition()
                .addPrimitive(VibrationEffect.Composition.PRIMITIVE_LOW_TICK,.40f)
                .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK,.80f,10)
                .compose()
        }
    }.getOrNull()
    private val reattach = runCatching {
        vibrator?.takeIf { it.hasVibrator() && it.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_LOW_TICK) }?.let {
            VibrationEffect.startComposition().addPrimitive(VibrationEffect.Composition.PRIMITIVE_LOW_TICK,.45f).compose()
        }
    }.getOrNull()

    /** Sound starting: a rise, then the click. */
    private val play = runCatching {
        vibrator?.takeIf { it.hasVibrator() && it.areAllPrimitivesSupported(
            VibrationEffect.Composition.PRIMITIVE_QUICK_RISE,VibrationEffect.Composition.PRIMITIVE_CLICK) }?.let {
            VibrationEffect.startComposition()
                .addPrimitive(VibrationEffect.Composition.PRIMITIVE_QUICK_RISE,.35f)
                .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK,.70f)
                .compose()
        }
    }.getOrNull()

    fun perform(event: UiHaptic) {
        // USAGE_TOUCH respects Android's touch-feedback preference and power policy.
        // No platform fallback is emitted when direct vibration succeeded (including OS suppression).
        val drawn = when (event) {
            UiHaptic.Detach -> detach
            UiHaptic.Reattach -> reattach
            UiHaptic.Play -> play
            else -> null
        }
        if (!signature(drawn)) feedback.perform(SelectedSkin.haptics(event), scope)
    }

    private fun signature(effect: VibrationEffect?): Boolean {
        val v = vibrator ?: return false
        if (effect == null) return false
        return runCatching { v.vibrate(effect,TOUCH_ATTRIBUTES); true }.getOrDefault(false)
    }

    private companion object {
        val TOUCH_ATTRIBUTES = VibrationAttributes.Builder().setUsage(VibrationAttributes.USAGE_TOUCH).build()
    }
}
