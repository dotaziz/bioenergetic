package app.bioenergetic.session

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import app.bioenergetic.MainActivity
import app.bioenergetic.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Keeps a session going by voice while the screen is off. Its controls are on the lock screen and on headphones. */
class Listening : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private lateinit var media: MediaSession
    private lateinit var awake: PowerManager.WakeLock
    private lateinit var voice: Voice
    private var running: Job? = null

    private val focus by lazy {
        AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
            // A call or another app speaking pauses the session. The person decides when to go on.
            .setOnAudioFocusChangeListener { if (it < 0 && it != AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK) lesson?.session?.paused = true }
            .build()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        voice = AndroidVoice(this)
        awake = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "bioenergetic:session")
        media = MediaSession(this, "Bioenergetic Exercises").apply {
            setCallback(object : MediaSession.Callback() {
                override fun onPlay() = pause(false)
                override fun onPause() = pause(true)
                override fun onStop() = finish()
                override fun onSkipToNext() { lesson?.session?.let { if (it.phase != Phase.Finished) it.advance() } }
            })
            isActive = true
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val now = lesson
        show(now?.session)
        when {
            now == null -> stopSelf()
            intent?.action == PAUSE -> pause(!now.session.paused)
            intent?.action == END -> finish()
            running == null -> running = scope.launch { lead(now) }
        }
        return START_NOT_STICKY
    }

    private suspend fun lead(now: Lesson) {
        val session = now.session
        voice.level = now.sounds.voice.coerceAtLeast(0.5f)
        voice.speaker = now.sounds.speaker
        voice.pace = now.sounds.pace
        getSystemService(AudioManager::class.java).requestAudioFocus(focus)
        val narrator = Narrator(session, now.ending, voice::say) { voice.speaking }
        var nature: Job? = null
        var shown: Any? = null
        var last = SystemClock.elapsedRealtime()
        while (true) {
            val time = SystemClock.elapsedRealtime()
            if (!narrator.tick(((time - last) / 1000f).coerceAtMost(1f))) break
            last = time
            val state = session.index to session.paused
            if (state != shown) {
                shown = state
                show(session)
                if (session.paused) {
                    voice.hush()
                    nature?.cancel()
                    nature = null
                    if (awake.isHeld) awake.release()
                } else {
                    awake.acquire(LONGEST)
                    nature = nature ?: scope.launch { playNature(this@Listening, now.sounds.nature) { now.sounds.level } }
                }
            }
            delay(100)
        }
        session.look()
        stopSelf()
    }

    private fun pause(on: Boolean) {
        val session = lesson?.session ?: return
        session.paused = on
        if (!on) getSystemService(AudioManager::class.java).requestAudioFocus(focus)
    }

    private fun finish() {
        lesson?.session?.end()
        stopSelf()
    }

    /** Swiping the app away ends the session, as with any player. */
    override fun onTaskRemoved(rootIntent: Intent?) = finish()

    override fun onDestroy() {
        scope.cancel()
        voice.hush()
        if (awake.isHeld) awake.release()
        getSystemService(AudioManager::class.java).abandonAudioFocusRequest(focus)
        media.release()
        lesson = null
        super.onDestroy()
    }

    private fun show(session: Session?) {
        val paused = session?.paused == true
        val title = session?.exercise?.title ?: getString(R.string.app_name)
        val place = session?.let { "Exercise ${it.index + 1} of ${it.count}" }.orEmpty()
        media.setMetadata(MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, title).putString(MediaMetadata.METADATA_KEY_ARTIST, place).build())
        media.setPlaybackState(
            PlaybackState.Builder()
                .setActions(PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_PAUSE or PlaybackState.ACTION_STOP or PlaybackState.ACTION_SKIP_TO_NEXT)
                .setState(if (paused) PlaybackState.STATE_PAUSED else PlaybackState.STATE_PLAYING, PlaybackState.PLAYBACK_POSITION_UNKNOWN, 1f).build(),
        )
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, "Voice only practice", NotificationManager.IMPORTANCE_LOW),
        )
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = Notification.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_reminder).setContentTitle(title).setContentText(place)
            .setContentIntent(open).setOngoing(true).setVisibility(Notification.VISIBILITY_PUBLIC)
            .addAction(action(if (paused) R.drawable.ic_play else R.drawable.ic_pause, if (paused) "Resume" else "Pause", PAUSE))
            .addAction(action(R.drawable.ic_stop, "End session", END))
            .setStyle(Notification.MediaStyle().setMediaSession(media.sessionToken).setShowActionsInCompactView(0, 1)).build()
        if (Build.VERSION.SDK_INT >= 29) startForeground(ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK) else startForeground(ID, notification)
    }

    private fun action(icon: Int, label: String, name: String) = Notification.Action.Builder(
        Icon.createWithResource(this, icon), label,
        PendingIntent.getService(this, 0, Intent(this, Listening::class.java).setAction(name), PendingIntent.FLAG_IMMUTABLE),
    ).build()

    private class Lesson(val session: Session, val sounds: Sounds, val ending: String)

    companion object {
        private const val CHANNEL = "listening"
        private const val ID = 2
        private const val PAUSE = "pause"
        private const val END = "end"
        private const val LONGEST = 5 * 60 * 60 * 1000L
        private var lesson: Lesson? = null

        fun start(context: Context, session: Session, sounds: Sounds, ending: String) {
            session.listening = true
            session.paused = false
            lesson = Lesson(session, sounds, ending)
            context.startForegroundService(Intent(context, Listening::class.java))
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, Listening::class.java))
        }
    }
}
