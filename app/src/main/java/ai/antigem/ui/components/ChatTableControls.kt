package ai.antigem.ui.components

import ai.antigem.i18n.L
import ai.antigem.theme.LocalChatType
import ai.antigem.ui.foundation.LocalReducedMotion
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.TableChart
import androidx.compose.material.icons.outlined.UnfoldLess
import androidx.compose.material.icons.outlined.UnfoldMore
import androidx.compose.material.icons.outlined.ViewAgenda
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ChatTableToolbar(
    rows: Int, columns: Int, cards: Boolean, allExpanded: Boolean,
    onMode: (Boolean) -> Unit, onToggleAll: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val hasDetails = columns > TableSummaryColumns && rows > 1
    val count = L.components.markdown.tableRows(rows) + " · " + L.components.markdown.tableColumns(columns)
    DisableSelection {
        FlowRow(
            Modifier.fillMaxWidth().padding(bottom = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            itemVerticalAlignment = Alignment.CenterVertically
        ) {
            Text(count, Modifier.padding(end = 6.dp), color = colors.onSurfaceVariant,
                style = LocalChatType.current!!.table.copy(fontSize = 12.sp, lineHeight = 17.sp))
            // Reserve the same width in Grid so the switch cannot jump a line when tapped.
            FlowRow(Modifier.widthIn(min = if (hasDetails) 144.dp else 96.dp),
                horizontalArrangement = Arrangement.End, itemVerticalAlignment = Alignment.CenterVertically) {
                if (cards && hasDetails) {
                    IconButton(onToggleAll, Modifier.size(48.dp)) {
                        Icon(
                            if (allExpanded) Icons.Outlined.UnfoldLess else Icons.Outlined.UnfoldMore,
                            if (allExpanded) L.components.markdown.tableCollapseAll else L.components.markdown.tableExpandAll,
                            Modifier.size(21.dp), tint = colors.primary
                        )
                    }
                }
                TableModeSwitch(cards, onMode)
            }
        }
    }
}

@Composable
private fun TableModeSwitch(cards: Boolean, onMode: (Boolean) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val offset = animateDpAsState(
        targetValue = if (cards) 0.dp else 48.dp,
        animationSpec = if (LocalReducedMotion.current) snap() else tween(160),
        label = "Table view"
    )
    // The visible pill is slimmer than its two 48 dp touch targets.
    Box(contentAlignment = Alignment.CenterStart) {
        Box(Modifier.width(96.dp).height(36.dp).background(colors.surfaceContainerHigh, CircleShape)) {
            Box(Modifier.padding(3.dp).offset { IntOffset(offset.value.roundToPx(), 0) }
                .size(42.dp, 30.dp).background(colors.primaryContainer, CircleShape))
        }
        Row(Modifier.selectableGroup()) {
            for (isCard in listOf(true, false)) {
                val selected = cards == isCard
                Box(
                    Modifier.size(48.dp).clip(CircleShape)
                        .selectable(selected, role = Role.RadioButton, onClick = { onMode(isCard) }),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        if (isCard) Icons.Outlined.ViewAgenda else Icons.Outlined.TableChart,
                        if (isCard) L.components.markdown.tableCards else L.components.markdown.tableGrid,
                        Modifier.size(19.dp),
                        tint = if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
internal fun TableDisclosure(
    label: String, expanded: Boolean, talkBack: Boolean, onClick: () -> Unit,
    row: Int? = null, centered: Boolean = false
) {
    val color = MaterialTheme.colorScheme.primary
    val angle = animateFloatAsState(
        if (expanded) 180f else 0f,
        if (LocalReducedMotion.current) snap() else spring(stiffness = Spring.StiffnessMediumLow),
        label = "Table disclosure"
    )
    DisableSelection {
        Row(
            Modifier.fillMaxWidth().heightIn(min = if (centered || talkBack) 48.dp else 38.dp)
                .clip(RoundedCornerShape(10.dp))
                .semantics { stateDescription = if (expanded) L.components.a11y.expanded else L.components.a11y.collapsed }
                .clickable(role = Role.Button, onClickLabel = if (expanded) L.common.collapse else L.common.expand,
                    onClick = onClick)
                .padding(vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = if (centered) Arrangement.Center else Arrangement.Start
        ) {
            Text(label, modifier = Modifier.weight(1f, fill = false).clearAndSetSemantics {
                contentDescription = if (row == null) label else L.components.markdown.tableRow(row) + ", " + label
            }, color = color, style = LocalChatType.current!!.table.copy(
                fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium
            ))
            Icon(Icons.Outlined.ExpandMore, null,
                Modifier.padding(start = 3.dp).size(18.dp).graphicsLayer { rotationZ = angle.value }, tint = color)
        }
    }
}
