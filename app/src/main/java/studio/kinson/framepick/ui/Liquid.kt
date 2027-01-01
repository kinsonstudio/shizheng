package studio.kinson.framepick.ui

import studio.kinson.framepick.tr
import studio.kinson.framepick.R
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.*
import com.kyant.backdrop.catalog.components.*

val Solid = staticCompositionLocalOf { false }
val base @Composable get() = if (Night.current) Color.Black else Color(0xFFF2F2F7)

// Use a sibling layer beneath a control. The navigation backdrop captures the entire
// scrolling screen, so a child must never draw that same layer into itself.
@Composable private fun SurfaceLayer(
    modifier: Modifier,
    brush: Brush,
    control: @Composable (Backdrop) -> Unit
) {
    val layer = rememberLayerBackdrop()
    Box(modifier, contentAlignment = Alignment.Center) {
        Box(Modifier.matchParentSize().layerBackdrop(layer).background(brush, CircleShape))
        control(layer)
    }
}

@Composable fun LiquidAction(label: String, icon: G, action: () -> Unit) {
    val tint = if (icon == G.Trash) Color(0xFFC63134) else Color(0xFF0064D9)
    val colors = if (Solid.current || icon == G.Trash) listOf(tint, tint)
        else listOf(Color(0xFF0874E0), Color(0xFF0055C8))
    val height = maxOf(52.dp, with(LocalDensity.current) { 24.sp.toDp() } + 24.dp)
    SurfaceLayer(Modifier.fillMaxWidth(), Brush.horizontalGradient(colors)) { layer ->
        LiquidButton(action, layer, Modifier.fillMaxWidth().height(height),
            surfaceColor = if (Solid.current) tint else tint.copy(alpha = .23f)) {
            Glyph(icon, Color.White, 21)
            Text(label, color = Color.White, fontSize = 17.sp, lineHeight = 22.sp,
                fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable fun GlassCircle(icon: G, label: String, action: () -> Unit) {
    val fill = paper
    SurfaceLayer(Modifier.size(48.dp), Brush.verticalGradient(listOf(fill, fill))) { layer ->
        LiquidButton(action, layer, Modifier.size(48.dp).semantics { contentDescription = label },
            surfaceColor = fill.copy(if (Solid.current) 1f else .32f)) {
            Box(Modifier.wrapContentSize(unbounded = true)) { Glyph(icon, ink, 24) }
        }
    }
}

@Composable fun GlassSwitch(checked: Boolean, change: (Boolean) -> Unit) {
    val current = rememberUpdatedState(checked)
    val latest = rememberUpdatedState(change)
    val fill = paper
    SurfaceLayer(Modifier.size(64.dp, 48.dp), Brush.verticalGradient(listOf(fill, fill))) { layer ->
        LiquidToggle(selected = { current.value }, onSelect = { latest.value(it) },
            backdrop = layer, modifier = Modifier.clearAndSetSemantics {})
    }
}

@Composable fun FrameSlider(position: Float, modifier: Modifier, change: (Float) -> Unit) {
    val current = rememberUpdatedState(position)
    val latest = rememberUpdatedState(change)
    val fill = paper
    SurfaceLayer(modifier.height(48.dp).semantics {
        contentDescription = tr(R.string.preview_position)
        progressBarRangeInfo = ProgressBarRangeInfo(position, 0f..1f)
        setProgress { latest.value(it.coerceIn(0f, 1f)); true }
    }, Brush.horizontalGradient(listOf(fill, fill))) { layer ->
        LiquidSlider(value = { current.value }, onValueChange = { latest.value(it) },
            valueRange = 0f..1f, visibilityThreshold = .001f, backdrop = layer)
    }
}

@Composable fun Nav(back: Backdrop, current: Int, count: Int, onChoose: (Int) -> Unit) {
    val index = rememberUpdatedState(current)
    val getIndex = remember { { index.value } }
    val latest = rememberUpdatedState(onChoose)
    val labels = listOf(tr(R.string.extract), tr(R.string.downloads), tr(R.string.settings))
    val icons = listOf(G.Home, G.Down, G.Gear)
    val color = if (Night.current) Color.White else Color.Black
    val flat = rememberLayerBackdrop()
    val reduced = Solid.current
    val scaled = LocalDensity.current.fontScale > 1.4f
    Box(Modifier.navigationBarsPadding().padding(bottom = 12.dp)
        .widthIn(max = 520.dp).fillMaxWidth(), contentAlignment = Alignment.Center) {
        if (reduced) Box(Modifier.padding(horizontal = 36.dp).fillMaxWidth().height(64.dp)
            .layerBackdrop(flat).background(paper, CircleShape))
        LiquidBottomTabs(
            selectedTabIndex = getIndex, onTabSelected = { latest.value(it) },
            backdrop = if (reduced) flat else back, tabsCount = labels.size,
            modifier = Modifier.padding(horizontal = 36.dp).selectableGroup()
        ) {
            labels.forEachIndexed { i, label ->
                LiquidBottomTab(onClick = { latest.value(i) }, modifier = Modifier.semantics {
                    selected = current == i
                    if (i == 1 && count > 0) stateDescription = tr(R.string.running_count, count)
                }) {
                    Box {
                        Glyph(icons[i], color, if (scaled) 22 else 28)
                        if (i == 1 && count > 0) Box(Modifier.align(Alignment.TopEnd)
                            .size(7.dp).background(Color(0xFFFF3B30), CircleShape))
                    }
                    BasicText(label, style = TextStyle(color, 12.sp, fontWeight = FontWeight.Medium),
                        maxLines = 1)
                }
            }
        }
    }
}
