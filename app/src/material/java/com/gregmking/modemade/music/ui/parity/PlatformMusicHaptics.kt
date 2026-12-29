// Signature magnetic haptics adapted from Refrain (MIT), v1.9.3
// commit 711d7d3b56832b8f6f97a116242ef65b163a1960, core/haptics/Haptics.kt.
package com.gregmking.modemade.music.ui.parity

import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import com.gregmking.modemade.design.api.ProvideUiHaptics
import com.gregmking.modemade.design.api.UiHaptic
import com.gregmking.modemade.design.api.UiSlot

/** Only the Material skin gets Refrain's magnetic signatures; other threshold events stay standard. */
@Composable
internal fun PlatformMusicHaptics(content: UiSlot) {
    val feedback = LocalHapticFeedback.current
    val local = LocalContext.current
    val context = local.applicationContext ?: local
    val haptics = remember(feedback,context) {
        val vibrator = runCatching { context.getSystemService(VibratorManager::class.java)?.defaultVibrator }.getOrNull()
        MagneticHaptics(feedback,vibrator)
    }
    ProvideUiHaptics(haptics::perform,content)
}

private class MagneticHaptics(private val feedback: HapticFeedback,private val vibrator: Vibrator?) {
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

    fun perform(event: UiHaptic) {
        // USAGE_TOUCH respects Android's touch-feedback preference and power policy.
        // No platform fallback is emitted when direct vibration succeeded (including OS suppression).
        when(event) {
            UiHaptic.Detach -> if (!signature(detach)) feedback.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
            UiHaptic.Reattach -> if (!signature(reattach)) feedback.performHapticFeedback(HapticFeedbackType.SegmentTick)
            UiHaptic.Select -> feedback.performHapticFeedback(HapticFeedbackType.SegmentTick)
            UiHaptic.ScrubTick -> feedback.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
            UiHaptic.Threshold -> feedback.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
            UiHaptic.Press -> feedback.performHapticFeedback(HapticFeedbackType.VirtualKey)
            UiHaptic.Reject -> feedback.performHapticFeedback(HapticFeedbackType.Reject)
            UiHaptic.Confirm -> feedback.performHapticFeedback(HapticFeedbackType.Confirm)
        }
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
