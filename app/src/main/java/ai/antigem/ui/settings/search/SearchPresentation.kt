package ai.antigem.ui.settings.search

import ai.antigem.i18n.L
import ai.antigem.ui.components.moveTalkBackFocus
import ai.antigem.ui.components.LocalTalkBackOn
import ai.antigem.ui.settings.navigation.SettingsNavigation
import ai.antigem.ui.settings.navigation.SettingsRoute
import android.widget.Toast
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.*

@Composable
internal fun SearchReturnFocus(
    nav: SettingsNavigation, presented: Boolean, settled: Boolean, button: FocusRequester
) {
    val id = nav.visit.id
    val searching = nav.searchOpen
    val talkBack = LocalTalkBackOn.current
    val view = LocalView.current
    var caller by rememberSaveable { mutableStateOf<Long?>(null) }
    val visit = nav.search.titleVisit
    LaunchedEffect(id, searching, presented, settled, visit, nav.confirmingLeave, talkBack) {
        if (!presented || nav.confirmingLeave) return@LaunchedEffect
        if (searching) {
            caller = id
            return@LaunchedEffect
        }
        if (!settled) return@LaunchedEffect
        withFrameNanos { }
        if (nav.visit.id != id || nav.searchOpen) return@LaunchedEffect
        if (visit == id) {
            if (nav.search.unavailableVisit == id) {
                Toast.makeText(view.context, L.settings.home.missing, Toast.LENGTH_SHORT).show()
                nav.search.unavailableVisit = null
            }
            if (!talkBack) nav.search.titleFocus.requestFocus()
            if (talkBack && !moveTalkBackFocus(view, SettingsSearchNav.PAGE_TITLE_MARK)) {
                @Suppress("DEPRECATION")
                view.announceForAccessibility(nav.current.title)
            }
            nav.search.titleVisit = null
        } else if (caller == id) {
            if (!talkBack || !moveTalkBackFocus(view, SettingsSearchNav.SEARCH_MARK)) button.requestFocus()
        }
        caller = null
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SettingsSearchOverlay(
    nav: SettingsNavigation, state: SettingsSearchState, load: IndexLoad, settled: Boolean,
    petSettings: kotlinx.coroutines.flow.Flow<String>, retry: () -> Unit
) {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    val keyboard = LocalSoftwareKeyboardController.current
    val ime = WindowInsets.isImeVisible
    val id = nav.visit.id
    fun close() {
        if (nav.visit.id == id && nav.searchOpen && !nav.confirmingLeave) {
            if (ime) keyboard?.hide() else nav.closeSearch()
        }
    }
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)
        .pointerInput(Unit) { detectTapGestures { } }
        .onPreviewKeyEvent {
            if (it.key != Key.Escape) false else {
                if (it.type == KeyEventType.KeyUp) close()
                true
            }
        }.windowInsetsPadding(WindowInsets.safeDrawing).imePadding(), contentAlignment = androidx.compose.ui.Alignment.TopCenter
    ) {
        SettingsSearchScreen(state, load.index, nav.search, settled, load.failed, retry,
            onOpen = { entry ->
                val petSetting = entry.section == ai.antigem.ui.settings.SettingsSection.PET_EDIT && entry.page == null
                val query = state.query.text
                fun open(pet: ai.antigem.ui.components.pet.PetSettings? = null) {
                    if (nav.visit.id != id || !nav.searchOpen || nav.confirmingLeave || query != state.query.text) return
                    val route = if (pet != null) {
                        val packOnly = entry.id.substringAfter('/') !in setOf("common.name", "settings.alpha.tryAction", "pets.settings.resetLook", "pets.settings.colors")
                        val selected = if (pet.usesPack) "pack:" + pet.packId else pet.kind.id
                        if (packOnly && !pet.usesPack) SettingsRoute.of(ai.antigem.ui.settings.SettingsSection.MY_PETS)
                        else SettingsRoute.fromSearch(entry.section, selected)
                    } else SettingsRoute.fromSearch(entry.section, entry.page)
                    nav.openResult(route) {
                        state.lastOpenedId = entry.id
                        val page = entry.kind == SettingsIndexEntry.Kind.PAGE || entry.id.startsWith("pet:")
                        if (petSetting && route?.section != entry.section) {
                            nav.search.titleVisit = nav.visit.id
                            Toast.makeText(context, L.settings.alpha.choosePack, Toast.LENGTH_SHORT).show()
                        } else if (page) nav.search.titleVisit = nav.visit.id
                        else nav.search.target = SearchTarget(entry.section, entry.id, entry.page,
                            entry.title, nav.visit.id, generatedRow = entry.generatedRow,
                            keywords = entry.keywords.takeIf { entry.generatedRow != null })
                        state.record(context, entry.id)
                    }
                }
                // Only a static pet-edit hit needs the active pet. Never route via an empty
                // initial preference while DataStore is still delivering the saved selection.
                if (!petSetting) open() else scope.launch {
                    try {
                        open(ai.antigem.ui.components.pet.PetSettings.fromJson(petSettings.first()))
                    } catch (_: java.io.IOException) {
                        Toast.makeText(context, L.settings.dialog.pageUnavailable, Toast.LENGTH_SHORT).show()
                    }
                }
            }, onClose = ::close)
    }
}
