package ai.antigem.ui.navigation

import ai.antigem.ui.drawer.HistoryFilter
import ai.antigem.ui.drawer.HistoryListState
import ai.antigem.ui.drawer.HistoryPaneState

/** In-memory position only. Do not keep list snapshots or save history search text in the Bundle. */
internal class DrawerAnchor(pane: HistoryPaneState) {
    private class Position(state: HistoryListState) {
        val filter: HistoryFilter = state.filter
        val query = state.query
        val groups = state.groups
        val parents = state.parents
        val archived = state.archiveOverride
        val grouped = state.groupedOverride
        val target = state.lastTarget
        val index = state.list.firstVisibleItemIndex
        val offset = state.list.firstVisibleItemScrollOffset

        fun applyTo(state: HistoryListState) {
            state.filter = filter
            state.query = query
            state.groups = groups
            state.parents = parents
            state.archiveOverride = archived
            state.groupedOverride = grouped
            state.lastTarget = target
            if (state.list.firstVisibleItemIndex != index || state.list.firstVisibleItemScrollOffset != offset) {
                state.list.requestScrollToItem(index, offset)
            }
        }
    }

    private val history = Position(pane.history)
    private val search = pane.search?.let { Position(it) }

    fun restore(pane: HistoryPaneState) {
        history.applyTo(pane.history)
        pane.search = search?.let { position ->
            (pane.search ?: pane.history.search()).also { position.applyTo(it) }
        }
    }
}
