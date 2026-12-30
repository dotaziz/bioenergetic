package app.bioenergetic.session

import android.content.Context
import android.os.VibrationEffect
import android.os.Vibrator

/** One soft pulse, long enough to feel through a mat, for people who close their eyes. */
fun pulse(context: Context) {
    val vibrator = context.getSystemService(Vibrator::class.java)?.takeIf { it.hasVibrator() } ?: return
    vibrator.vibrate(VibrationEffect.createOneShot(140, if (vibrator.hasAmplitudeControl()) 90 else VibrationEffect.DEFAULT_AMPLITUDE))
}
