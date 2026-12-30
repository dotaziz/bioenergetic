package app.bioenergetic.session

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.util.Log
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import kotlin.math.PI
import kotlin.math.sin

class AndroidSound(private val context: Context) : Sound {
    override fun voice() = AndroidVoice(context)
    override suspend fun playNature(nature: Nature, level: () -> Float) = playNature(context, nature, level)
}

/** Plays a nature sound until cancelled. Each pass fades into the next, so the loop has no seam. */
suspend fun playNature(context: Context, nature: Nature, level: () -> Float) {
    val file = nature.file ?: return
    coroutineScope {
        while (true) {
            val player = open(context, file) ?: return@coroutineScope
            launch { player.playOnce(level) }
            delay((player.duration - FADE).toLong().coerceAtLeast(1_000))
        }
    }
}

private suspend fun MediaPlayer.playOnce(level: () -> Float) {
    var gain = 0f
    fun apply() = (gain * level() * level()).let { setVolume(it, it) }
    try {
        apply()
        start()
        val length = duration
        while (isPlaying) {
            val at = currentPosition
            // Equal power, so two overlapping passes stay as loud as one.
            gain = sin(minOf(at / FADE, (length - at) / FADE, 1f).coerceAtLeast(0f) * PI.toFloat() / 2)
            apply()
            delay(STEP)
        }
    } finally {
        withContext(NonCancellable) {
            while (gain > 0.02f && isPlaying) {
                gain *= 0.8f
                apply()
                delay(STEP)
            }
            release()
        }
    }
}

private fun open(context: Context, file: String): MediaPlayer? {
    val player = MediaPlayer()
    return try {
        context.assets.openFd("sound/$file.ogg").use { player.setDataSource(it) }
        player.setAudioAttributes(
            AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build(),
        )
        player.prepare()
        player
    } catch (error: IOException) {
        Log.w("Ambience", "Cannot play $file", error)
        player.release()
        null
    }
}

private const val FADE = 4_000f
private const val STEP = 60L
