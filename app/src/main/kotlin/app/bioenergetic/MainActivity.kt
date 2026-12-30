package app.bioenergetic

import android.Manifest
import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import app.bioenergetic.avatar.Avatar
import app.bioenergetic.data.SettingsStore
import app.bioenergetic.session.Listening
import app.bioenergetic.session.Session
import app.bioenergetic.session.Sounds
import app.bioenergetic.session.VoiceOnly
import java.time.LocalTime

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { App() }
    }
}

/** The shared app with Android's own parts. Tests replace the [avatar], because 3D needs a real phone. */
@Composable
internal fun App(
    avatar: Guide = { look, performance, description, visible, modifier -> Avatar(look, performance, description, visible, modifier) },
) {
    val context = LocalContext.current
    App(
        remember { SettingsStore(context.applicationContext) },
        remember { AlarmReminders(context) }, remember { ListeningService(context) }, avatar,
    )
}

private class AlarmReminders(private val context: Context) : Reminders {
    override fun plan(time: LocalTime?) = Reminder.plan(context.applicationContext, time)

    @Composable
    override fun rememberAsk(onAnswer: (Boolean) -> Unit): () -> Unit {
        val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission(), onAnswer)
        return { if (Reminder.allowed(context)) onAnswer(true) else launcher.launch(Manifest.permission.POST_NOTIFICATIONS) }
    }
}

private class ListeningService(private val context: Context) : VoiceOnly {
    override fun start(session: Session, sounds: Sounds, ending: String) = Listening.start(context, session, sounds, ending)
    override fun stop() = Listening.stop(context)
}
