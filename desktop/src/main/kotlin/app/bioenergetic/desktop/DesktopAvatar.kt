package app.bioenergetic.desktop

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.skiaCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.bioenergetic.Guide
import app.bioenergetic.avatar.AvatarLook
import app.bioenergetic.avatar.Performance
import app.bioenergetic.avatar.rememberReducedMotion
import app.bioenergetic.data.ContentFiles
import org.jetbrains.skia.Rect
import org.jetbrains.skia.SamplingMode

/** Pass this to `DesktopApp` as its avatar. */
fun desktopGuide(files: ContentFiles): Guide = { look, performance, description, visible, modifier ->
    DesktopAvatar(files, look, performance, description, visible, modifier)
}

/** The guide in 3D, on a transparent background. Drag to turn. */
@Composable
fun DesktopAvatar(
    files: ContentFiles,
    look: AvatarLook,
    performance: Performance,
    description: String,
    visible: Boolean,
    modifier: Modifier = Modifier,
    stage: DesktopStage = remember { DesktopStage(files) },
) {
    val still = rememberReducedMotion()
    val owner = LocalLifecycleOwner.current
    val doing by rememberUpdatedState(performance)

    DisposableEffect(stage) { onDispose { stage.release() } }
    SideEffect {
        stage.lively = !still
        stage.show(look, performance)
    }
    // Started, not resumed: a window that is open but not in front still shows the guide moving.
    val open = owner.lifecycle.currentStateFlow.collectAsState().value.isAtLeast(Lifecycle.State.STARTED)
    LaunchedEffect(stage, visible && open) {
        if (!visible || !open) return@LaunchedEffect
        stage.wake()
        while (true) withFrameNanos { stage.frame(it, doing.seconds?.invoke()) }
    }

    Box(
        modifier.semantics { contentDescription = description }
            .clipToBounds()
            .onSizeChanged { stage.resize(it.width, it.height) }
            .pointerInput(stage) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    drag(down.id) {
                        val moved = it.positionChange()
                        stage.turn(moved.x / density, moved.y / density)
                        it.consume()
                    }
                }
            }
            .drawBehind {
                val picture = stage.picture ?: return@drawBehind
                // While the window is being resized the last picture keeps its shape: only the height sets the framing.
                val width = size.height * picture.width / picture.height
                drawIntoCanvas {
                    it.skiaCanvas.drawImageRect(
                        picture, Rect.makeWH(picture.width.toFloat(), picture.height.toFloat()),
                        Rect.makeXYWH((size.width - width) / 2, 0f, width, size.height), SamplingMode.LINEAR, null, true,
                    )
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        if (stage.failed) Text("The guide cannot be shown on this computer.", color = MaterialTheme.colorScheme.onBackground)
    }
}
