package ai.antigem.ui.settings.chat

import ai.antigem.i18n.L
import ai.antigem.ui.components.NavigationIcon
import ai.antigem.ui.components.LocalTalkBackOn
import ai.antigem.ui.components.moveTalkBackFocus
import ai.antigem.ui.components.talkBackFocusMark
import ai.antigem.ui.settings.LocalSettingsPresented
import ai.antigem.ui.settings.components.*
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DragHandle
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.compose.foundation.focusable
import androidx.compose.ui.focus.*
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.input.key.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalView
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester

internal data class OrderItem(
    val title: String, val icon: ImageVector, val modifier: Modifier,
    val image: String? = null, val editIcon: (() -> Unit)? = null
)

@Composable
internal fun OrderGroups(
    shown: List<String>, all: List<String>, minShown: Int, save: (List<String>) -> Unit,
    item: @Composable (String) -> OrderItem
) {
    // User shortcuts are removable even when the minimum number of pages is shown.
    val canRemovePage = shown.count { it in all } > minShown
    val bounds = remember { mutableMapOf<String, Rect>() }
    val commit by rememberUpdatedState(save)
    val talkBack = LocalTalkBackOn.current
    val view = LocalView.current
    val presented = LocalSettingsPresented.current
    var focus by remember { mutableStateOf<Pair<String, Int>?>(null) }
    listOf(shown, all - shown.toSet()).forEachIndexed { group, ids ->
        if (ids.isEmpty()) return@forEachIndexed
        val active = group == 0
        if (!active && shown.isNotEmpty()) Spacer(Modifier.height(SettingsGap))
        SettingsGroupLabel(if (active) L.settings.alpha.shown else L.settings.alpha.available)
        SettingsCardRow {
            Column(Modifier.semantics { collectionInfo = CollectionInfo(ids.size, 1) }) {
                ids.forEachIndexed { index, id -> key(id) {
                    val row = item(id)
                    val canToggle = !active || id !in all || canRemovePage
                    val movable = active && shown.size > 1
                    val requester = remember { FocusRequester() }
                    val reveal = remember { BringIntoViewRequester() }
                    val mark = "settings-order:$id"
                    var delta by remember(shown) { mutableFloatStateOf(0f) }
                    fun move(to: Int, restoreFocus: Boolean = true): Boolean {
                        if (!active || to == index || to !in shown.indices) return false
                        // A drag must not steal keyboard focus or scroll the list again on release.
                        focus = if (restoreFocus) id to to else null
                        commit(shown.toMutableList().apply { removeAt(index); add(to, id) })
                        return true
                    }
                    LaunchedEffect(focus, shown, presented) {
                        if (presented && focus == (id to index) && movable) {
                            withFrameNanos { }
                            reveal.bringIntoView()
                            if (talkBack) {
                                withFrameNanos { }
                                if (!moveTalkBackFocus(view, mark)) requester.requestFocus()
                            } else requester.requestFocus()
                            focus = null
                        }
                    }
                    val up = L.settings.dialog.moveUp
                    val down = L.settings.dialog.moveDown
                    val position = L.settings.alpha.itemPosition(index + 1, ids.size)
                    val actions = buildList {
                        if (active && index > 0) add(CustomAccessibilityAction(up) { move(index - 1) })
                        if (active && index < shown.lastIndex) add(CustomAccessibilityAction(down) { move(index + 1) })
                    }
                    Column(Modifier.zIndex(if (delta != 0f) 1f else 0f).onGloballyPositioned {
                        bounds[id] = Rect(it.positionInRoot(), androidx.compose.ui.geometry.Size(it.size.width.toFloat(), it.size.height.toFloat()))
                    }) {
                        if (index > 0) SettingsRule()
                        Row(row.modifier.fillMaxWidth().graphicsLayer { translationY = delta }.background(settingsCardColor()),
                            verticalAlignment = Alignment.CenterVertically) {
                            Row(Modifier.weight(1f).settingsFocusRing().semantics { collectionItemInfo = CollectionItemInfo(index, 1, 0, 1) }
                                .toggleable(active, enabled = canToggle, role = Role.Checkbox) { checked ->
                                    commit(if (checked) shown + id else shown - id)
                                }.heightIn(min = 52.dp).padding(start = 16.dp, end = if (movable) 4.dp else 16.dp,
                                    top = 10.dp, bottom = 10.dp),
                                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Checkbox(active, null, enabled = canToggle)
                                if (row.editIcon == null) Icon(row.icon, null, Modifier.size(24.dp))
                                Text(row.title, Modifier.weight(1f), fontWeight = FontWeight.Medium, fontSize = 16.sp, lineHeight = 21.sp)
                            }
                            // Editing an icon and dragging are separate actions, never part of the membership toggle.
                            if (row.editIcon != null) IconButton(onClick = row.editIcon, modifier = Modifier.size(48.dp)) {
                                NavigationIcon(row.icon, row.image, L.settings.bottomNav.changeIcon + " · " + row.title,
                                    Modifier.size(24.dp))
                            }
                            if (movable) Icon(Icons.Outlined.DragHandle,
                                L.settings.personal.move + " · " + row.title, Modifier.size(48.dp).focusRequester(requester)
                                    .bringIntoViewRequester(reveal).talkBackFocusMark(mark)
                                    .settingsFocusRing().onKeyEvent {
                                        if (it.type != KeyEventType.KeyDown) false else when (it.key) {
                                            Key.DirectionUp -> move(index - 1)
                                            Key.DirectionDown -> move(index + 1)
                                            else -> false
                                        }
                                    }.semantics { customActions = actions; stateDescription = position }.focusable()
                                    .pointerInput(shown, id) {
                                        detectDragGestures(onDragCancel = { delta = 0f }, onDragEnd = {
                                            val center = bounds[id]?.center?.y
                                            if (center != null) move(shown.count { other ->
                                                other != id && (bounds[other]?.center?.y ?: Float.MAX_VALUE) < center + delta
                                            }, restoreFocus = false)
                                            delta = 0f
                                        }) { change, drag ->
                                            change.consume()
                                            val here = bounds[id] ?: return@detectDragGestures
                                            // The drop test compares centers. A tall translated row must be able
                                            // to pass a shorter first/last row even when its own edge reaches the clip.
                                            val first = bounds[shown.first()]?.center?.y ?: here.center.y
                                            val last = bounds[shown.last()]?.center?.y ?: here.center.y
                                            delta = (delta + drag.y).coerceIn(
                                                minOf(0f, first - here.center.y - 1f),
                                                maxOf(0f, last - here.center.y + 1f))
                                        }
                                    }.padding(12.dp))
                        }
                    }
                } }
            }
        }
    }
}
