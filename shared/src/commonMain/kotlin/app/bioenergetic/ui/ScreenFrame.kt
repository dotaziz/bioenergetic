package app.bioenergetic.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/** How much of the screen, from the top, belongs to the guide on each kind of screen. */
object Share {
    const val MOVING = 0.6f
    const val HOME = 0.42f
    const val READING = 0.42f
    const val NONE = 0f
}

val STAGE_TOP = 88.dp

/** A computer or tablet has room for the guide beside the words. A phone on its side does not: it is wide but too low. */
fun isWide(width: Dp, height: Dp) = width >= 840.dp && height >= 560.dp

/** True when the guide stands beside the page instead of above it. */
val LocalWide = compositionLocalOf { false }

enum class Tab(val label: String, outline: String) {
    /** A sun coming up. */
    Today("Today", "M3 18.5 H21 M6.5 18.5 A5.5 5.5 0 0 1 17.5 18.5 M12 5.5 V8.5 M4.8 9.7 L6.9 11.6 M19.2 9.7 L17.1 11.6"),

    /** A person standing with open arms. */
    Exercises("Exercises", "M9.9 4.6 A2.1 2.1 0 1 0 14.1 4.6 A2.1 2.1 0 1 0 9.9 4.6 M4.5 7.5 Q12 12 19.5 7.5 M12 9.8 V14.5 L8.5 21 M12 14.5 L15.5 21"),

    /** An open book. */
    Read("Read", "M12 6.5 C10 5 7 4.5 3.5 5 V18.5 C7 18 10 18.5 12 20 C14 18.5 17 18 20.5 18.5 V5 C17 4.5 14 5 12 6.5 V20"),

    /** Head and shoulders. */
    You("You", "M8.3 8 A3.7 3.7 0 1 0 15.7 8 A3.7 3.7 0 1 0 8.3 8 M4.5 20.5 C4.5 16.8 7.8 15 12 15 C16.2 15 19.5 16.8 19.5 20.5");

    val icon = lineIcon(label, outline)
}

val Plus = lineIcon("Plus", "M12 5.5 V18.5 M5.5 12 H18.5")
val Minus = lineIcon("Minus", "M5.5 12 H18.5")
val Tick = lineIcon("Tick", "M5.5 12.5 L10 17 L18.5 7.5")
val Forward = lineIcon("Forward", "M9.5 6 L15.5 12 L9.5 18")
val Up = lineIcon("Up", "M6 14.5 L12 8.5 L18 14.5")
val Down = lineIcon("Down", "M6 9.5 L12 15.5 L18 9.5")
val Cross = lineIcon("Cross", "M7 7 L17 17 M17 7 L7 17")

private fun lineIcon(name: String, outline: String) = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).addPath(
    addPathNodes(outline), stroke = SolidColor(Color.Black), strokeLineWidth = 1.6f,
    strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round,
).build()

@Composable
private fun Header(title: String, modifier: Modifier = Modifier, seen: () -> Float = { 1f }, action: @Composable () -> Unit) {
    Row(
        modifier.fillMaxWidth().statusBarsPadding().padding(start = 24.dp, end = 12.dp, top = 8.dp).heightIn(min = 56.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            title, Modifier.weight(1f).graphicsLayer { alpha = seen() }.semantics { heading() },
            style = if (title.length > 16) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.displaySmall,
            color = MaterialTheme.colorScheme.onBackground,
        )
        action()
    }
}

/** A heading above the guide and a panel below. The guide itself is drawn once, behind every screen. */
@Composable
fun ScreenFrame(
    title: String,
    share: Float,
    side: Dp = 24.dp,
    titleSeen: () -> Float = { 1f },
    action: @Composable () -> Unit = {},
    tabs: @Composable (() -> Unit)? = null,
    panel: @Composable ColumnScope.() -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val lift = LocalLift.current
        Header(title, Modifier.offset { IntOffset(0, -(lift.px).roundToInt()) }, titleSeen, action)
        val wide = LocalWide.current
        val top = if (wide) 76.dp else maxHeight * share + 12.dp
        val clock = WindowInsets.statusBars.getTop(LocalDensity.current)
        // Read while laying out, so scrolling does not recompose the page.
        val place = Modifier.layout { measurable, limits ->
            lift.limit = if (wide) 0f else (top.toPx() - clock - 8.dp.toPx()).coerceAtLeast(0f)
            val y = (top.toPx() - (lift.px)).roundToInt()
            val panelHeight = (limits.maxHeight - y).coerceAtLeast(0)
            val placed = measurable.measure(limits.copy(minHeight = panelHeight, maxHeight = panelHeight))
            layout(placed.width, limits.maxHeight) { placed.place(0, y) }
        }
        Column(place.fillMaxWidth().navigationBarsPadding()) {
            Column(
                Modifier.weight(1f).padding(horizontal = side).padding(bottom = if (tabs == null) 12.dp else 4.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                content = panel,
            )
            tabs?.invoke()
        }
    }
}

/** A full page of words or rows, without the guide. */
@Composable
fun PageFrame(
    title: String,
    action: @Composable () -> Unit = {},
    footer: @Composable (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface).navigationBarsPadding()) {
        Header(title, action = action)
        Column(Modifier.weight(1f).fillMaxWidth(), content = content)
        footer?.invoke()
    }
}

@Composable
fun Tabs(selected: Tab, onSelect: (Tab) -> Unit) {
    val colours = MaterialTheme.colorScheme
    Column(Modifier.background(colours.surface)) {
        Rule()
        Row(Modifier.fillMaxWidth().height(72.dp).padding(horizontal = 8.dp).selectableGroup()) {
            Tab.entries.forEach { tab ->
                val on = tab == selected
                val press = remember { MutableInteractionSource() }
                Column(
                    Modifier.weight(1f).fillMaxSize().selectable(on, press, indication = null, role = Role.Tab) { onSelect(tab) },
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
                ) {
                    Box(
                        Modifier.size(56.dp, 30.dp).clip(CircleShape).background(if (on) colours.secondaryContainer else Color.Transparent)
                            .indication(press, ripple()),
                        contentAlignment = Alignment.Center,
                    ) {
                        // The label below already names the tab.
                        Icon(tab.icon, contentDescription = null, tint = if (on) colours.primary else colours.onSurfaceVariant)
                    }
                    Spacer(Modifier.height(3.dp))
                    Text(tab.label, style = MaterialTheme.typography.labelMedium, color = if (on) colours.primary else colours.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
fun Rule() = Box(Modifier.fillMaxWidth().height(1.dp).background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)))
