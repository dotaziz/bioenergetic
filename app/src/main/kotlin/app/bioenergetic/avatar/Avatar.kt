package app.bioenergetic.avatar

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner

@Composable
fun Avatar(look: AvatarLook, performance: Performance, description: String, visible: Boolean, modifier: Modifier = Modifier) {
    val still = rememberReducedMotion()
    var stage by remember { mutableStateOf<AvatarStage?>(null) }
    val owner = LocalLifecycleOwner.current

    AndroidView(
        factory = { AvatarStage(it).also { created -> stage = created } },
        update = {
            it.lively = !still
            it.show(look, performance)
            it.shown = visible
        },
        onRelease = { it.release() },
        modifier = modifier.semantics { contentDescription = description },
    )
    DisposableEffect(owner, stage) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> stage?.resume()
                Lifecycle.Event.ON_PAUSE -> stage?.pause()
                else -> Unit
            }
        }
        owner.lifecycle.addObserver(observer)
        onDispose {
            owner.lifecycle.removeObserver(observer)
            stage?.pause()
        }
    }
}
