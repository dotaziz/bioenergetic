package app.bioenergetic.session

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File
import java.io.IOException

/** Plays the cues recorded by tools/voice. Cues always stay on screen as well. */
class AndroidVoice(private val context: Context) : Voice {
    override var available by mutableStateOf(true)
        private set
    private var player: MediaPlayer? = null

    override var speaker = Speaker.Warm
    override var pace = 1f

    /** True from the moment a line is asked for until it has been said. */
    override var speaking = false
        private set

    /** From 0 to 1. Takes effect at once. */
    override var level = 1f
        set(value) {
            field = value
            player?.setVolume(value, value)
        }

    override fun say(text: String) {
        hush()
        val next = MediaPlayer()
        player = next
        speaking = true
        next.setVolume(level, level)
        try {
            val name = "${recordingName(text)}.ogg"
            // A voice that has been removed from the phone gives way to the one that is always there.
            val delivered = PlayVoicePack.folder(context, speaker)?.let { File(it, name) }?.takeIf(File::exists)
            if (delivered != null) next.setDataSource(delivered.path)
            else context.assets.openFd("${Speaker.Warm.folder}/$name").use { next.setDataSource(it) }
            next.setAudioAttributes(
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build(),
            )
            next.setOnErrorListener { _, what, extra ->
                Log.w(TAG, "Playback failed ($what, $extra): $text")
                available = false
                speaking = false
                true
            }
            next.setOnCompletionListener { speaking = false }
            next.setOnPreparedListener {
                it.start()
                if (pace != 1f) it.playbackParams = it.playbackParams.setSpeed(pace)
            }
            next.prepareAsync()
            available = true
        } catch (error: IOException) {
            Log.w(TAG, "No recording for: $text", error)
            available = false
            hush()
        }
    }

    override fun hush() {
        speaking = false
        player?.release()
        player = null
    }

    private companion object {
        const val TAG = "Voice"
    }
}
