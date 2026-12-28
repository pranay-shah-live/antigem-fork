package ai.antigem.ui.settings.chat

import ai.antigem.i18n.L
import ai.antigem.theme.LocalChatScheme
import ai.antigem.ui.components.FloatingSwitcherItem
import ai.antigem.ui.components.SwitcherPageStrip
import ai.antigem.ui.components.fitOverviewColumns
import ai.antigem.ui.components.largeOverviewColumns
import ai.antigem.ui.components.navigationPillGlass
import ai.antigem.ui.settings.components.SettingsActions
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** A non-scrolling excerpt. Keep the count outside the scaled content so it stays legible. */
@Composable
internal fun IconStripExample(pages: List<String>, vertical: Boolean, scale: Float) {
    val density = LocalDensity.current
    val zoom = .72f * scale
    BoxWithConstraints(Modifier.fillMaxWidth().heightIn(min = if (vertical) 108.dp else 56.dp)
        .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(10.dp)).padding(4.dp),
        contentAlignment = Alignment.Center) {
        val length = if (vertical) 100.dp else maxWidth
        val item = 40.dp * zoom // 36 dp page, 4 dp gap
        val endSpace = 8.dp * zoom
        val more = !vertical && item * pages.size + endSpace > length
        val reserve = if (more) with(density) { 26.sp.toDp() } + 8.dp else 0.dp
        val count = ((length - endSpace - reserve) / item).toInt().coerceAtLeast(1).coerceAtMost(pages.size)
        // A very narrow window can put the count below the strip instead of dropping every icon.
        SettingsActions(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
            if (count > 0) CompositionLocalProvider(LocalDensity provides Density(density.density * zoom, density.fontScale)) {
                val strip = Modifier.navigationPillGlass(RoundedCornerShape(24.dp), null)
                    .padding(horizontal = if (vertical) 4.dp else 6.dp, vertical = if (vertical) 6.dp else 4.dp)
                SwitcherPageStrip(vertical, null, strip) {
                    repeat(count) { i ->
                        FloatingSwitcherItem(pillPageIcon(pages[i]), null, i == 0, Modifier.size(36.dp))
                    }
                }
            }
            if (count < pages.size) MorePages(pages.size - count)
        }
    }
}

@Composable
private fun MorePages(count: Int) {
    Text(L.settings.personal.morePages(count), style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** Mirrors PageOverview's column choices and idle placeholders, never screen captures or status. */
@Composable
internal fun OverviewThumbnail(layout: String, pages: List<String>, compact: Boolean = false) {
    val list = layout == "LIST"
    val fit = layout == "FIT"
    val config = LocalConfiguration.current
    val window = LocalWindowInfo.current.containerSize
    val density = LocalDensity.current
    val width = with(density) { window.width.toDp() }
    val columns = when {
        list -> 1
        fit -> {
            val insets = WindowInsets.statusBars.getTop(density) + WindowInsets.navigationBars.getBottom(density)
            // Allow for the overview header and content padding in the full-size window.
            val height = with(density) { (window.height - insets).toDp() - maxOf(48.dp, 36.sp.toDp()) - 28.dp }
            fitOverviewColumns(pages.size, width - 24.dp, height,
                config.screenWidthDp.coerceAtLeast(1).toFloat(), config.screenHeightDp.coerceAtLeast(1).toFloat())
        }
        else -> largeOverviewColumns(width)
    }
    val rows = when {
        list -> 3
        fit -> ((pages.size + columns - 1) / columns).coerceAtLeast(1)
        else -> 2
    }
    val capacity = rows * columns
    val colors = LocalChatScheme.current.material
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Column(
            Modifier.weight(1f).height(if (compact) 64.dp else 88.dp)
                .background(colors.surface, RoundedCornerShape(10.dp)).padding(5.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            repeat(rows) { row ->
                Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    repeat(columns) { col ->
                        val i = row * columns + col
                        val cell = Modifier.weight(1f).fillMaxHeight()
                        if (i < pages.size) OverviewCell(pages[i], list, i == 0, cell) else Spacer(cell)
                    }
                }
            }
        }
        if (!compact && pages.size > capacity) MorePages(pages.size - capacity)
    }
}

@Composable
private fun OverviewCell(id: String, list: Boolean, current: Boolean, modifier: Modifier) {
    val colors = LocalChatScheme.current.material
    val shape = RoundedCornerShape(5.dp)
    val ink = if (current) colors.primary else colors.onSurfaceVariant
    if (list) {
        Row(modifier.clip(shape).background(if (current) colors.primary.copy(.12f) else Color.Transparent)
            .padding(horizontal = 5.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Icon(pillPageIcon(id), null, Modifier.size(13.dp), tint = ink)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Spacer(Modifier.fillMaxWidth(.54f).height(3.dp).background(ink.copy(.64f), CircleShape))
                Spacer(Modifier.fillMaxWidth(.75f).height(2.dp).background(ink.copy(.22f), CircleShape))
            }
            if (current) Icon(Icons.Outlined.Check, null, Modifier.size(12.dp), tint = ink)
        }
    } else {
        Column(modifier.clip(shape).background(colors.onSurface.copy(.06f))
            .border(if (current) 1.dp else .5.dp, if (current) ink else colors.onSurface.copy(.08f), shape)) {
            Box(Modifier.fillMaxWidth().weight(1f).background(colors.onSurface.copy(.04f)), contentAlignment = Alignment.Center) {
                Icon(pillPageIcon(id), null, Modifier.size(17.dp), tint = ink)
            }
            Spacer(Modifier.padding(horizontal = 4.dp, vertical = 2.dp).fillMaxWidth(.55f)
                .height(2.dp).background(ink.copy(.4f), CircleShape))
        }
    }
}
