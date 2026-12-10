package com.example.ui.util

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import com.example.model.HapticStrength

class HapticController(
    private val context: Context?,
    private val view: View?,
    private val enabled: Boolean,
    private val strength: HapticStrength
) {
    fun tap() {
        if (!enabled) return
        view?.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
        vibrateOneShot(
            durationMs = when (strength) {
                HapticStrength.LIGHT -> 10L
                HapticStrength.MEDIUM -> 18L
                HapticStrength.STRONG -> 32L
            },
            amplitude = when (strength) {
                HapticStrength.LIGHT -> 60
                HapticStrength.MEDIUM -> 130
                HapticStrength.STRONG -> 220
            }
        )
    }

    fun confirm() {
        if (!enabled) return
        val constant = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            HapticFeedbackConstants.CONFIRM
        } else {
            HapticFeedbackConstants.LONG_PRESS
        }
        view?.performHapticFeedback(constant)
        vibrateOneShot(
            durationMs = when (strength) {
                HapticStrength.LIGHT -> 16L
                HapticStrength.MEDIUM -> 28L
                HapticStrength.STRONG -> 45L
            },
            amplitude = when (strength) {
                HapticStrength.LIGHT -> 90
                HapticStrength.MEDIUM -> 180
                HapticStrength.STRONG -> 255
            }
        )
    }

    private fun vibrateOneShot(durationMs: Long, amplitude: Int) {
        val ctx = context ?: return
        try {
            val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val manager = ctx.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                manager?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                ctx.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
            if (vibrator?.hasVibrator() == true) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    vibrator.vibrate(VibrationEffect.createOneShot(durationMs, amplitude))
                } else {
                    @Suppress("DEPRECATION")
                    vibrator.vibrate(durationMs)
                }
            }
        } catch (_: Exception) {
            // Ignore devices without vibrator hardware
        }
    }
}

val LocalHapticController = staticCompositionLocalOf {
    HapticController(context = null, view = null, enabled = true, strength = HapticStrength.MEDIUM)
}

@Composable
fun rememberHapticController(
    enabled: Boolean,
    strength: HapticStrength
): HapticController {
    val context = LocalContext.current
    val view = LocalView.current
    return remember(context, view, enabled, strength) {
        HapticController(context = context, view = view, enabled = enabled, strength = strength)
    }
}
