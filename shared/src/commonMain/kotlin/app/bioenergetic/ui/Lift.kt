package app.bioenergetic.ui

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll

/** How far a page has been pushed up over the guide, who moves with it. Only as far as the words below need. */
@Stable
class Lift {
    var px by mutableFloatStateOf(0f)
        private set

    /** The furthest the page can go: its first line then sits just under the clock. */
    var limit = 0f
    val gone get() = limit > 0f && px >= limit

    fun reset() {
        px = 0f
    }

    fun with(scroll: ScrollState) = object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
            if (available.y >= 0f) return Offset.Zero
            return moveBy(minOf(-available.y, scroll.maxValue.toFloat()))
        }

        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource) =
            if (available.y > 0f) moveBy(-available.y) else Offset.Zero
    }

    private fun moveBy(up: Float): Offset {
        val before = px
        px = (px + up).coerceIn(0f, maxOf(limit, 0f))
        return Offset(0f, before - px)
    }
}

val LocalLift = compositionLocalOf { Lift() }

/** Scrolls a page's words. The guide above moves away first, so the words get the whole screen. */
@Composable
fun Modifier.scrollWithGuide(scroll: ScrollState = rememberScrollState()): Modifier {
    val lift = LocalLift.current
    // Other words, or another page, begin with the guide in view.
    DisposableEffect(lift, scroll) { onDispose { lift.reset() } }
    return nestedScroll(remember(lift, scroll) { lift.with(scroll) }).verticalScroll(scroll)
}
