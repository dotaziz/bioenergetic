package app.bioenergetic

import android.content.Context
import android.util.Log
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.compositionLocalWithComputedDefaultOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import app.bioenergetic.data.AssetFiles
import app.bioenergetic.session.AndroidSound
import app.bioenergetic.session.PlayVoicePack
import app.bioenergetic.session.Speaker
import app.bioenergetic.session.VoicePack
import app.bioenergetic.session.pulse

actual val LocalPlatform: ProvidableCompositionLocal<Platform> = compositionLocalWithComputedDefaultOf { AndroidPlatform(LocalContext.currentValue) }

/** Made anew at each reading, so it is equal to any other one of the same context. */
private data class AndroidPlatform(private val context: Context) : Platform {
    override val device get() = "phone"
    override val files get() = AssetFiles(context)
    override val sound get() = AndroidSound(context)
    override val pulse get() = { pulse(context) }

    @Composable
    override fun rememberVoicePack(speaker: Speaker): VoicePack {
        val activity = LocalActivity.current
        val pack = remember(speaker) { PlayVoicePack(context, speaker, activity) }
        DisposableEffect(pack) {
            pack.follow()
            onDispose { pack.forget() }
        }
        return pack
    }
}

internal actual fun warn(tag: String, message: String, error: Throwable?) {
    Log.w(tag, message, error)
}
