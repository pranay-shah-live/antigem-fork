package ai.antigem.ui.homescreen

import ai.antigem.R
import ai.antigem.data.homescreen.HomeIcons
import ai.antigem.ui.components.AppIconImage
import ai.antigem.ui.components.AppDropdownMenu
import ai.antigem.ui.settings.components.SettingsActions
import ai.antigem.ui.settings.components.SettingsCardRow
import ai.antigem.ui.settings.components.SettingsPreview
import ai.antigem.ui.settings.components.SettingsRule
import ai.antigem.ui.settings.components.settingsFocusRing
import ai.antigem.ui.settings.homeValue
import ai.antigem.ui.settings.setupForeground
import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.outlined.CheckBox
import androidx.compose.material.icons.outlined.CheckBoxOutlineBlank
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AddToHomeScreen
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.semantics.Role
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.outlined.AppShortcut
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.TouchApp
import androidx.compose.material.icons.outlined.Widgets
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.material3.ColorProviders
import ai.antigem.data.homescreen.HomeAction
import ai.antigem.data.homescreen.HomeChat
import ai.antigem.data.homescreen.HomeLinks
import ai.antigem.data.homescreen.HomePrefs
import ai.antigem.data.homescreen.HomeScripts
import ai.antigem.data.homescreen.HomeShortcuts
import ai.antigem.data.homescreen.HomeSnapshot
import ai.antigem.domain.model.AgentKind
import ai.antigem.ui.chat.ChatViewModelHolder
import ai.antigem.ui.components.AppToastHelper
import ai.antigem.ui.components.ChatToastType
import ai.antigem.i18n.L
import ai.antigem.ui.settings.SettingsSection
import ai.antigem.ui.settings.search.SearchableSetting
import ai.antigem.ui.settings.search.searchableSetting

/**
 * Settings → Home screen: AntiGem's widgets, shortcuts (pages, new chats, one chat, scripts), the app icon's menu and
 * how the widgets look.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun HomeScreenSettingsCard(
    section: SettingsSection, open: (SettingsSection) -> Unit, modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    remember(context) { HomePrefs.init(context) }
    val widgets = section == SettingsSection.HOME_WIDGETS || section == SettingsSection.HOME_LOOK
    val menu = section == SettingsSection.HOME_MENU
    val chats = section == SettingsSection.HOME_CHATS
    val colors = if (widgets) HomePrefs.colors.homeValue() else HomePrefs.colors.value
    val opacity = if (widgets) HomePrefs.opacity.homeValue() else HomePrefs.opacity.value
    val hideTitles = if (widgets) HomePrefs.hideTitles.homeValue() else HomePrefs.hideTitles.value
    val recentOn = menu && HomePrefs.recentInMenu.homeValue()
    val pinned = if (menu || section == SettingsSection.HOME_SCRIPTS) HomePrefs.menuScripts.homeValue() else emptySet()
    val needsScripts = section == SettingsSection.HOME_SCRIPTS || (menu && Build.VERSION.SDK_INT >= 25 && pinned.isNotEmpty())
    val scriptsTick = if (needsScripts) HomeScripts.changes.homeValue() else 0
    var listing by remember(context, section) { mutableStateOf<HomeScripts.Listing?>(null) }
    var readingScripts by remember { mutableStateOf(false) }
    var refreshed by remember { mutableStateOf(false) }
    if (needsScripts && setupForeground()) {
        // A listing can visit thousands of files. Keep the previous result visible during refresh.
        LaunchedEffect(context, scriptsTick) {
            listing = withContext(Dispatchers.IO) { HomeScripts.listing(context) }
        }
        // Only the first visit and an explicit refresh need to ask Ubuntu for a new snapshot.
        if (listing?.chroot == true) LaunchedEffect(context) {
            if (!refreshed) {
                readingScripts = true
                try {
                    withContext(Dispatchers.IO) { HomeScripts.refresh(context) }
                    refreshed = true
                } finally { readingScripts = false }
            }
        }
    }
    var addingScript by remember { mutableStateOf(false) }
    var counts by remember { mutableStateOf(emptyMap<WidgetKind, Int>()) }
    var canPinWidgets by remember { mutableStateOf<Boolean?>(null) }
    if (section == SettingsSection.HOME_WIDGETS && setupForeground(waitForTransition = false)) LaunchedEffect(context) {
        val (canPin, current) = withContext(Dispatchers.IO) {
            HomeWidgets.canPin(context) to WidgetKind.entries.associateWith { HomeWidgets.count(context, it) }
        }
        canPinWidgets = canPin
        counts = current
    }
    // Only the real chat picker needs the user's conversations. Widget and menu examples never do.
    var pickingChat by remember { mutableStateOf(false) }
    val agents = if (chats) ChatViewModelHolder.peek()?.enabledAgents else null
    val snap = if (chats && (agents == null || pickingChat)) HomeSnapshot.state.homeValue() else null
    if (chats && (agents == null || pickingChat) && snap == null && setupForeground()) LaunchedEffect(context) {
        withContext(Dispatchers.IO) { HomeSnapshot.load(context) }
    }
    var askNewKey by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (widgets) {
            ChatsWidgetPreview(colors, opacity, hideTitles)
            if (section == SettingsSection.HOME_WIDGETS) ai.antigem.ui.settings.home.DirectoryLinks(
                SettingsSection.HOME_LOOK to Icons.Outlined.Palette, open = open)
        }
        if (section == SettingsSection.HOME_WIDGETS) SearchableSetting(SettingsSection.HOME_WIDGETS, L.homescreen.settings.widgets, hint = L.homescreen.settings.liveAntigemOnYourHomeScreen, keywords = "launcher add pin live") {
            Section(Icons.Outlined.Widgets, L.homescreen.settings.widgets) { compact ->
                Hint(L.homescreen.settings.liveAntigemOnYourHomeScreen)
                Spacer(Modifier.height(8.dp))
                WidgetKind.entries.forEach { k ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}) {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp),
                                itemVerticalAlignment = Alignment.CenterVertically) {
                                Text(k.title, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                val n = counts[k] ?: 0
                                if (n > 0) Text(if (n == 1) L.homescreen.settings.onHomeScreen else L.homescreen.settings.nOnHomeScreen(n),
                                    fontSize = 12.sp, lineHeight = 16.sp, color = MaterialTheme.colorScheme.primary)
                            }
                            Hint(k.description)
                        }
                        if (canPinWidgets != false) {
                            val description = L.settings.shell.address(L.common.add, k.title)
                            Spacer(Modifier.width(8.dp))
                            if (compact) IconButton(onClick = { HomeWidgets.pin(context, k) }, enabled = canPinWidgets == true) {
                                Icon(Icons.Outlined.Add, description, tint = MaterialTheme.colorScheme.primary)
                            } else OutlinedButton(onClick = { HomeWidgets.pin(context, k) }, enabled = canPinWidgets == true) {
                                Text(L.common.add, Modifier.clearAndSetSemantics { contentDescription = description })
                            }
                        }
                    }
                }
                if (canPinWidgets == false) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        L.homescreen.settings.toAddOneLongPressAn,
                        fontSize = 12.5.sp, color = MaterialTheme.colorScheme.primary
                    )
                } else {
                    Hint(L.homescreen.settings.orLongPressTheHomeScreen)
                }
            }
        }

        if (section == SettingsSection.HOME_CHATS) SearchableSetting(SettingsSection.HOME_CHATS, L.homescreen.settings.shortcuts, hint = L.homescreen.settings.anIconThatOpensOneThing, keywords = "launcher icon pin quick") {
            Section(Icons.Outlined.AppShortcut, L.homescreen.settings.shortcuts) {
                Hint(L.homescreen.settings.anIconThatOpensOneThing)
                Spacer(Modifier.height(10.dp))
                val enabled = agents?.homeValue() ?: snap?.enabledAgents.orEmpty()
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
                    val columns = ((maxWidth + 6.dp) / (76.dp * scale + 6.dp)).toInt().coerceAtLeast(1)
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        HomeAction.entries.filter { it != HomeAction.VOICE_NOTES && it != HomeAction.QUICK && it.availableFor(enabled) }.chunked(columns).forEach { actions ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                actions.forEach { a ->
                                    Column(
                                        Modifier.weight(1f).settingsFocusRing().clickable(
                                            role = Role.Button, onClickLabel = L.common.addToHomeScreen
                                        ) { HomeShortcuts.pinAction(context, a) }.padding(vertical = 4.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        ActionDisc(a, 44)
                                        Text(a.label, fontSize = 12.sp, lineHeight = 16.sp, textAlign = TextAlign.Center,
                                            modifier = Modifier.padding(top = 4.dp))
                                    }
                                }
                                repeat(columns - actions.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }
                    }
                }
            }
        }

        if (section == SettingsSection.HOME_CHATS) {
            SettingsCardRow {
                Column(Modifier.fillMaxWidth()) {
                    SearchableSetting(SettingsSection.HOME_CHATS, L.capture.pinQuick, keywords = "launcher shortcut screenshot ask chat presets") {
                        CapturePinAction(Icons.Outlined.TouchApp, L.capture.pinQuick) { HomeShortcuts.pinAction(context, HomeAction.QUICK) }
                    }
                    SettingsRule()
                    SearchableSetting(SettingsSection.HOME_CHATS, L.capture.pinVoice, keywords = "launcher shortcut microphone record audio") {
                        CapturePinAction(Icons.Outlined.Mic, L.capture.pinVoice) { HomeShortcuts.pinAction(context, HomeAction.VOICE_NOTES) }
                    }
                }
            }
        }

        if (section == SettingsSection.HOME_CHATS) SearchableSetting(SettingsSection.HOME_CHATS, L.homescreen.settings.aChatOnTheHomeScreen, hint = L.homescreen.settings.anIconThatOpensOneChat, keywords = "pin shortcut icon conversation") {
            Section(Icons.AutoMirrored.Outlined.Chat, L.homescreen.settings.aChatOnTheHomeScreen) {
                val example = L.settings.personal.sampleTitle
                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp).clearAndSetSemantics {
                    contentDescription = L.settings.shell.address(L.settings.alpha.preview, example)
                }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ChatShortcutIcon(example, 44)
                    Column(Modifier.weight(1f)) {
                        Hint(L.settings.alpha.preview)
                        Text(example, style = MaterialTheme.typography.titleSmall)
                    }
                }
                Hint(L.homescreen.settings.anIconThatOpensOneChat)
                OutlinedButton(onClick = { pickingChat = true }) { Text(L.homescreen.settings.chooseAChat) }
                Spacer(Modifier.height(4.dp))
                Hint(L.homescreen.settings.alsoOnAChatInThe)
            }
        }

        if (menu && Build.VERSION.SDK_INT >= 25) LauncherMenuPreview(recentOn)
        if (section == SettingsSection.HOME_MENU) SearchableSetting(SettingsSection.HOME_MENU, L.homescreen.settings.appIconMenu, keywords = "long press launcher shortcuts") {
            Section(Icons.Outlined.TouchApp, L.homescreen.settings.appIconMenu) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.searchableSetting(
                        SettingsSection.HOME_MENU, L.homescreen.settings.newestChats, hint = L.homescreen.settings.longPressTheAntigemIconYour, keywords = "recent app icon menu"
                    ).settingsFocusRing().toggleable(recentOn, role = Role.Switch, onValueChange = HomePrefs::setRecentInMenu)
                        .heightIn(min = 48.dp)
                ) {
                    Column(Modifier.weight(1f).padding(end = 10.dp)) {
                        Text(L.homescreen.settings.newestChats, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                        Hint(L.homescreen.settings.longPressTheAntigemIconYour)
                    }
                    Switch(checked = recentOn, onCheckedChange = null)
                }
            }
        }

        if (section == SettingsSection.HOME_MENU && Build.VERSION.SDK_INT >= 25) {
            var capacity by remember(context) { mutableStateOf<Int?>(null) }
            if (setupForeground(waitForTransition = false)) LaunchedEffect(context) {
                capacity = withContext(Dispatchers.IO) {
                    runCatching {
                        val dynamic = androidx.core.content.pm.ShortcutManagerCompat.getDynamicShortcuts(context)
                        HomeShortcuts.menuScriptCapacity(context, dynamic)
                    }.getOrNull()
                }
            }
            val current = listing
            val selected = current?.scripts.orEmpty().filter { HomeShortcuts.scriptShortcutId(it) in pinned }
            val slots = capacity?.takeIf { pinned.isEmpty() || (current?.read == true && current.error == null) }
            if (slots != null || selected.isNotEmpty()) SettingsCardRow {
                if (slots != null) Box(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Hint(L.settings.personal.slots((slots - selected.size).coerceAtLeast(0)))
                }
                selected.forEachIndexed { index, script ->
                    if (slots != null || index > 0) SettingsRule()
                    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(script.label, Modifier.weight(1f))
                        TextButton({ HomeShortcuts.setInMenu(context, script, false) }) {
                            Text(L.common.remove, Modifier.clearAndSetSemantics {
                                contentDescription = L.settings.shell.address(L.common.remove, script.label)
                            })
                        }
                    }
                }
            }
            ai.antigem.ui.settings.home.DirectoryLinks(SettingsSection.HOME_SCRIPTS to Icons.Outlined.Terminal, open = open)
        }
        if (section == SettingsSection.HOME_SCRIPTS) SearchableSetting(SettingsSection.HOME_SCRIPTS, L.homescreen.settings.scriptsShortcuts, hint = L.homescreen.settings.likeTermuxWidgetFilesInShortcuts, keywords = "termux widget bash tasks") {
            Section(Icons.Outlined.Terminal, L.homescreen.settings.scriptsShortcuts) { compact ->
                Hint(L.homescreen.settings.likeTermuxWidgetFilesInShortcuts)
                val scriptList = listing ?: return@Section
                val scripts = scriptList.scripts
                if (scriptList.chroot) {
                    Spacer(Modifier.height(4.dp))
                    Hint(L.homescreen.settings.inTheUbuntuChrootTheScripts)
                }
                Spacer(Modifier.height(6.dp))
                when {
                    !scriptList.read -> Hint(L.homescreen.settings.readingUbuntusShortcuts)
                    scriptList.error != null -> Text(
                        L.homescreen.homeScripts.couldNotReadTheUbuntuChroot(scriptList.error),
                        fontSize = 12.5.sp, color = MaterialTheme.colorScheme.error
                    )
                    scriptList.read && !scriptList.hasFolder -> OutlinedButton(onClick = {
                        scope.launch {
                            if (HomeScripts.ensureFolders(context)) {
                                AppToastHelper.showToast(L.homescreen.settings.madeShortcutsAndShortcutsTasks, ChatToastType.SUCCESS)
                                HomeWidgets.refreshScripts(context)
                            } else {
                                AppToastHelper.showToast(L.homescreen.settings.setUpTheTerminalFirst, ChatToastType.INFO)
                            }
                        }
                    }) { Text(L.homescreen.settings.makeTheFolders) }
                    scripts.isEmpty() -> Text(L.homescreen.settings.noScriptsYet, fontSize = 12.5.sp, color = subtle())
                }
                // the app icon's long-press menu exists from Android 7.1
                val hasIconMenu = Build.VERSION.SDK_INT >= 25
                val sortBy = HomePrefs.scriptsSort.homeValue()
                val sortDesc = HomePrefs.scriptsSortDesc.homeValue()
                // name = Termux:Widget's order (files before folders, 2 before 10); ties keep it (sortedBy is stable)
                val shownScripts = remember(scripts, sortBy, sortDesc) {
                    when (sortBy) {
                        HomePrefs.SORT_DATE -> if (sortDesc) scripts.sortedByDescending { it.modified } else scripts.sortedBy { it.modified }
                        HomePrefs.SORT_SIZE -> if (sortDesc) scripts.sortedByDescending { it.size } else scripts.sortedBy { it.size }
                        else -> if (sortDesc) scripts.reversed() else scripts
                    }
                }
                if (scripts.size > 1) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                        listOf(
                            HomePrefs.SORT_NAME to L.common.name,
                            HomePrefs.SORT_DATE to L.homescreen.settings.date,
                            HomePrefs.SORT_SIZE to L.common.size
                        ).forEach { (id, label) ->
                            FilterChip(selected = sortBy == id, onClick = { HomePrefs.setScriptsSort(id, sortDesc) }, label = { Text(label) })
                        }
                        FilterChip(
                            selected = false,
                            onClick = { HomePrefs.setScriptsSort(sortBy, !sortDesc) },
                            leadingIcon = { Icon(if (sortDesc) Icons.Outlined.ArrowDownward else Icons.Outlined.ArrowUpward, null, Modifier.size(16.dp)) },
                            label = {
                                Text(
                                    when (sortBy) {
                                        HomePrefs.SORT_DATE -> if (sortDesc) L.homescreen.settings.newestFirst else L.homescreen.settings.oldestFirst
                                        HomePrefs.SORT_SIZE -> if (sortDesc) L.homescreen.settings.largestFirst else L.homescreen.settings.smallestFirst
                                        else -> if (sortDesc) L.homescreen.settings.zToA else L.homescreen.settings.aToZ
                                    }
                                )
                            }
                        )
                    }
                }
                shownScripts.forEach { s ->
                    val inMenu = HomeShortcuts.scriptShortcutId(s) in pinned
                    var moreOpen by remember(s.path, s.chroot) { mutableStateOf(false) }
                    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(s.label, fontWeight = FontWeight.Medium, fontSize = 13.5.sp, lineHeight = 18.sp,
                                maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(
                                (if (s.background) L.homescreen.settings.inTheBackground else L.homescreen.settings.inATerminalTab) +
                                    if (inMenu) " · " + L.homescreen.settings.appIconMenu else "",
                                fontSize = 12.sp, lineHeight = 16.sp, color = subtle()
                            )
                        }
                        val addLabel = L.settings.shell.address(L.homescreen.settings.addIcon, s.label)
                        val add = { HomeShortcuts.pinScript(context, s) }
                        if (compact) IconButton(onClick = add) {
                            Icon(Icons.Outlined.AddToHomeScreen, addLabel)
                        } else TextButton(onClick = add) {
                            Text(L.homescreen.settings.addIcon, Modifier.clearAndSetSemantics { contentDescription = addLabel })
                        }
                        if (hasIconMenu || s.link) {
                            Box {
                                IconButton(onClick = { moreOpen = true }) {
                                    Icon(Icons.Outlined.MoreVert, L.homescreen.settings.moreForName(s.label))
                                }
                                AppDropdownMenu(expanded = moreOpen, onDismissRequest = { moreOpen = false }) {
                                    if (hasIconMenu) {
                                        DropdownMenuItem(
                                            modifier = Modifier.semantics { toggleableState = ToggleableState(inMenu) },
                                            text = { Text(L.homescreen.settings.inAppIconMenu) },
                                            leadingIcon = {
                                                Icon(if (inMenu) Icons.Outlined.CheckBox else Icons.Outlined.CheckBoxOutlineBlank, null)
                                            },
                                            onClick = {
                                                moreOpen = false
                                                if (!HomeShortcuts.setInMenu(context, s, !inMenu)) {
                                                    AppToastHelper.showToast(
                                                        L.homescreen.settings.upToCountScriptsFitIn(HomeShortcuts.MENU_SCRIPTS_MAX), ChatToastType.INFO
                                                    )
                                                }
                                            }
                                        )
                                    }
                                    if (s.link) {
                                        // a link added here (or by ln -s): only the link goes, the script stays
                                        DropdownMenuItem(
                                            text = { Text(L.common.remove) },
                                            onClick = {
                                                moreOpen = false
                                                scope.launch {
                                                    if (HomeScripts.removeLink(context, s)) {
                                                        AppToastHelper.showToast(L.homescreen.settings.removedNameTheScriptItself(s.label), ChatToastType.SUCCESS)
                                                        HomeWidgets.refreshScripts(context)
                                                    } else {
                                                        AppToastHelper.showToast(L.homescreen.settings.couldNotRemoveName(s.label), ChatToastType.ERROR)
                                                    }
                                                }
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                if (scriptList.hasFolder || scriptList.chroot) {
                    Spacer(Modifier.height(4.dp))
                    SettingsActions(Modifier.fillMaxWidth()) {
                        if (scriptList.hasFolder) {
                            OutlinedButton(onClick = { addingScript = true }, modifier = Modifier.searchableSetting(SettingsSection.HOME_SCRIPTS, L.homescreen.settings.addAScript)) { Text(L.homescreen.settings.addAScript) }
                        }
                        IconButton(enabled = !readingScripts, onClick = {
                            // The widget refresher already reads ~/.shortcuts and notifies this page.
                            HomeWidgets.refreshScripts(context)
                        }) { Icon(Icons.Outlined.Refresh, L.homescreen.settings.lookAgain) }
                    }
                    Hint(L.homescreen.settings.addedOrRenamedScriptsLookAgain)
                }
                if (Build.VERSION.SDK_INT >= 30 && (scriptList.hasFolder || scriptList.chroot)) {
                    Spacer(Modifier.height(6.dp))
                    Hint(L.homescreen.settings.deviceControlsYourScriptsCanAlso)
                }
            }
        }

        if (section == SettingsSection.HOME_LOOK) SearchableSetting(SettingsSection.HOME_LOOK, L.homescreen.settings.widgetLook, keywords = "colors background opacity glass") {
            Section(Icons.Outlined.Palette, L.homescreen.settings.widgetLook) {
                Text(L.homescreen.settings.colors, modifier = Modifier.searchableSetting(SettingsSection.HOME_LOOK, L.homescreen.settings.colors), fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                FlowRow(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LookChoice(colors == HomePrefs.COLORS_APP, L.homescreen.settings.antigemTheme) {
                        HomePrefs.setColors(HomePrefs.COLORS_APP)
                        HomeWidgets.refreshAll(context)
                    }
                    if (Build.VERSION.SDK_INT >= 31) LookChoice(colors == HomePrefs.COLORS_WALLPAPER, L.homescreen.settings.wallpaperColors) {
                        HomePrefs.setColors(HomePrefs.COLORS_WALLPAPER)
                        HomeWidgets.refreshAll(context)
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(L.homescreen.settings.background, modifier = Modifier.searchableSetting(SettingsSection.HOME_LOOK, L.homescreen.settings.background), fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                FlowRow(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(100 to L.homescreen.settings.solid, 85 to L.homescreen.settings.glass, 60 to L.common.clear).forEach { (v, label) ->
                        LookChoice(opacity == v, label) {
                            HomePrefs.setOpacity(v)
                            HomeWidgets.refreshAll(context)
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.searchableSetting(
                        SettingsSection.HOME_LOOK, L.homescreen.settings.hideChatNames, hint = L.homescreen.settings.widgetsShowClaudeCodeChatAnd, keywords = "privacy titles widget"
                    ).settingsFocusRing().toggleable(hideTitles, role = Role.Switch) {
                        HomePrefs.setHideTitles(it)
                        HomeWidgets.refreshAll(context)
                    }.heightIn(min = 48.dp)
                ) {
                    Column(Modifier.weight(1f).padding(end = 10.dp)) {
                        Text(L.homescreen.settings.hideChatNames, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                        Hint(L.homescreen.settings.widgetsShowClaudeCodeChatAnd)
                    }
                    Switch(checked = hideTitles, onCheckedChange = null)
                }
            }
        }

        if (section == SettingsSection.HOME_SECURITY) SearchableSetting(SettingsSection.HOME_SECURITY, L.homescreen.settings.linkKey, hint = L.homescreen.settings.shortcutsAndWidgetsCarryAKey, keywords = "security new reset leaked") {
            Section(Icons.Outlined.Key, L.homescreen.settings.linkKey) {
                Hint(L.homescreen.settings.shortcutsAndWidgetsCarryAKey)
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = { askNewKey = true },
                    modifier = Modifier.searchableSetting(SettingsSection.HOME_SECURITY, L.homescreen.settings.newKey)) { Text(L.homescreen.settings.newKey) }
            }
        }
    }

    if (askNewKey) {
        AlertDialog(
            onDismissRequest = { askNewKey = false },
            title = { Text(L.homescreen.settings.makeANewKeyForHome, fontSize = 18.sp) },
            text = { Text(L.homescreen.settings.shortcutsAndWidgetsOnAndroid8) },
            confirmButton = {
                TextButton(onClick = {
                    askNewKey = false
                    scope.launch {
                        withContext(Dispatchers.IO) { HomeLinks.resetKey(context.applicationContext) }
                        AppToastHelper.showToast(L.homescreen.settings.newKeyMadeShortcutsAndWidgets, ChatToastType.SUCCESS)
                    }
                }) { Text(L.homescreen.settings.newKey) }
            },
            dismissButton = { TextButton(onClick = { askNewKey = false }) { Text(L.common.cancel) } }
        )
    }

    if (addingScript) {
        AddScriptDialog(onDismiss = { addingScript = false }) { name ->
            addingScript = false
            AppToastHelper.showToast(L.homescreen.settings.nameIsOnTheScriptsWidget(name), ChatToastType.SUCCESS)
            HomeWidgets.refreshScripts(context)
        }
    }

    if (pickingChat) {
        ChatPickerDialog(
            title = L.homescreen.settings.whichChatShouldGetAnIcon,
            chats = snap?.chats,
            onDismiss = { pickingChat = false }
        ) { c ->
            pickingChat = false
            HomeShortcuts.pinChat(context, c.id, c.agentKind, c.title)
        }
    }
}

/** A compact excerpt of ChatsWidget. Never ask Glance to bind a widget or load chat history. */
@Composable
private fun ChatsWidgetPreview(colors: String, opacity: Int, hide: Boolean) {
    val context = LocalContext.current
    val phoneDark = androidx.compose.foundation.isSystemInDarkTheme()
    val wallpaper = Build.VERSION.SDK_INT >= 31 && colors == HomePrefs.COLORS_WALLPAPER
    val palette = if (Build.VERSION.SDK_INT >= 31 && wallpaper) {
        remember(context, LocalConfiguration.current, phoneDark) {
            if (phoneDark) androidx.compose.material3.dynamicDarkColorScheme(context)
            else androidx.compose.material3.dynamicLightColorScheme(context)
        }
    } else {
        val dark = when (HomeWidgets.themeMode(context)) {
            "DARK" -> true
            "LIGHT" -> false
            else -> phoneDark
        }
        ai.antigem.theme.baseScheme(ai.antigem.theme.ThemeManager.appearance, dark, false).material
    }
    val background = ColorProviders(palette).widgetBackground.getColor(context)
    val alpha = opacity / 100f
    val chat = SAMPLE_CHATS.first { !it.running && !it.done }
    val title = shownTitle(chat, hide)
    val detail = listOf(HomeIcons.agentLabel(chat.agentKind), chat.project).filter(String::isNotBlank).joinToString(" · ")
    val description = listOf(L.homescreen.chatsWidget.chats, title, detail,
        if (wallpaper) L.homescreen.settings.wallpaperColors else L.homescreen.settings.antigemTheme,
        L.settings.shell.percent(opacity)).joinToString(" · ")
    SettingsPreview(description) {
        // A synthetic wallpaper makes the two Glance alpha levels visible even on a solid theme.
        BoxWithConstraints(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
            .background(Brush.linearGradient(listOf(palette.primary, palette.tertiary))).padding(8.dp)) {
            val compact = maxWidth < 210.dp || LocalDensity.current.fontScale >= 1.5f
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp))
                .background(background.copy(alpha = background.alpha * alpha)).padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 2.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppIconImage(null, Modifier.size(26.dp).clip(CircleShape))
                    Text(L.homescreen.chatsWidget.chats, Modifier.weight(1f), color = palette.onSurface,
                        fontSize = 15.sp, lineHeight = 19.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Default)
                    Box(Modifier.size(34.dp).background(palette.primary, CircleShape), contentAlignment = Alignment.Center) {
                        Icon(painterResource(R.drawable.ic_home_add), null, Modifier.size(20.dp), tint = palette.onPrimary)
                    }
                }
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                    .background(palette.surfaceVariant.copy(alpha = (alpha + .2f).coerceAtMost(1f)))
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(Modifier.size(34.dp).background(Color(HomeIcons.agentColor(chat.agentKind)), CircleShape),
                        contentAlignment = Alignment.Center) {
                        if (hide) Icon(painterResource(R.drawable.ic_home_chat), null, Modifier.size(17.dp), tint = Color.White)
                        else Text(HomeIcons.initials(chat.title), color = Color.White, fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Default, fontSize = with(LocalDensity.current) { 12.dp.toSp() }, maxLines = 1)
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(title, Modifier.weight(1f), color = palette.onSurface, fontFamily = FontFamily.Default,
                                fontWeight = FontWeight.Bold, fontSize = 14.sp, lineHeight = 17.sp,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (!compact) Text(ago(chat.updatedAt), color = palette.onSurfaceVariant,
                                fontFamily = FontFamily.Default, fontSize = 11.sp, lineHeight = 14.sp)
                        }
                        Text(detail, color = palette.onSurfaceVariant, fontFamily = FontFamily.Default, fontSize = 12.sp,
                            lineHeight = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

@Composable
private fun ChatShortcutIcon(title: String, size: Int) {
    val context = LocalContext.current
    val px = with(LocalDensity.current) { size.dp.roundToPx() }
    val icon = remember(context, title, px) { shortcutIconPreview(context, HomeIcons.chat(context, AgentKind.CODEX, title), px) }
    if (icon == null) Icon(Icons.AutoMirrored.Outlined.Chat, null, Modifier.size(size.dp))
    else Image(icon, null, Modifier.size(size.dp))
}

@Composable
private fun LauncherMenuPreview(recentOn: Boolean) {
    val title = L.settings.personal.sampleTitle
    val voice = L.voice.callLauncher.voiceCall
    val recent = L.settings.shell.address(L.homescreen.settings.newestChats, if (recentOn) title else L.common.off)
    SettingsPreview("$voice · $recent") {
        val itemHeight = with(LocalDensity.current) { 18.sp.toDp().coerceAtLeast(24.dp) + 12.dp }
        Row(Modifier.fillMaxWidth().heightIn(min = itemHeight * 2), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            AppIconImage(null, Modifier.size(44.dp).clip(CircleShape))
            Column(Modifier.weight(1f).background(MaterialTheme.colorScheme.surface, RoundedCornerShape(16.dp))) {
                @Composable fun item(label: String, icon: @Composable () -> Unit) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        icon()
                        Text(label, Modifier.weight(1f), fontSize = 14.sp, lineHeight = 18.sp,
                            fontFamily = FontFamily.Default, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                item(voice) { Image(painterResource(R.drawable.ic_shortcut_voice_call), null, Modifier.size(24.dp)) }
                if (recentOn) item(title) { ChatShortcutIcon(title, 24) }
            }
        }
    }
}

@Composable
private fun LookChoice(selected: Boolean, label: String, onSelect: () -> Unit) {
    FilterChip(selected, onClick = { if (!selected) onSelect() },
        modifier = Modifier.semantics { role = Role.RadioButton }, label = { Text(label) },
        leadingIcon = {
            if (selected) Icon(Icons.Outlined.Check, null, Modifier.size(16.dp))
            else Spacer(Modifier.size(16.dp))
        })
}

@Composable
private fun ChatPickerDialog(title: String, chats: List<HomeChat>?, onDismiss: () -> Unit, onPick: (HomeChat) -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, fontSize = 18.sp) },
        text = {
            if (chats == null) {
                Text(L.common.loading)
            } else if (chats.isEmpty()) {
                Text(L.homescreen.settings.noChatsYet)
            } else {
                LazyColumn(Modifier.heightIn(max = 440.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    items(chats, key = { it.id }) { c -> ChatPickRow(c) { onPick(c) } }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(L.common.cancel) } }
    )
}

/**
 * Picks a script anywhere in the home (AntiGem's, or the Ubuntu chroot's) and puts a link to it in ~/.shortcuts, or in
 * ~/.shortcuts/tasks to run in the background: the script stays where it is, no copy.
 */
@Composable
private fun AddScriptDialog(onDismiss: () -> Unit, onAdded: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val home = remember { HomeScripts.pickerHome(context) }
    // null: the home
    var dir by remember { mutableStateOf<String?>(null) }
    var browse by remember(dir) { mutableStateOf<HomeScripts.Browse?>(null) }
    var showHidden by remember { mutableStateOf(false) }
    var picked by remember { mutableStateOf<String?>(null) }
    var name by remember { mutableStateOf("") }
    var background by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    LaunchedEffect(dir) {
        browse = HomeScripts.browse(context, dir)
    }
    fun tilde(path: String): String =
        if (home != null && (path == home || path.startsWith("$home/"))) "~" + path.removePrefix(home) else path

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (picked == null) L.homescreen.settings.pickAScript else L.homescreen.settings.addToTheScriptsWidget, fontSize = 18.sp) },
        text = {
            val chosen = picked
            if (chosen == null) {
                val cur = browse?.dir ?: dir ?: home.orEmpty()
                Column {
                    Text(tilde(cur), fontSize = 12.5.sp, color = subtle(), maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Row(
                        Modifier.fillMaxWidth().toggleable(showHidden, role = Role.Switch) { showHidden = it }
                            .heightIn(min = 48.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(L.homescreen.settings.showHiddenFiles, fontSize = 13.sp, modifier = Modifier.weight(1f))
                        Switch(checked = showHidden, onCheckedChange = null)
                    }
                    val entries = browse?.entries.orEmpty().filter { showHidden || !it.name.startsWith(".") }
                    LazyColumn(Modifier.weight(1f, fill = false).heightIn(max = 380.dp)) {
                        if (home != null && cur != home && cur.startsWith("$home/")) {
                            item {
                                PickRow(Icons.Outlined.ArrowUpward, L.homescreen.settings.upOneFolder) { dir = cur.substringBeforeLast('/') }
                            }
                        }
                        items(entries, key = { (if (it.dir) "d:" else "f:") + it.name }) { e ->
                            PickRow(if (e.dir) Icons.Outlined.Folder else Icons.Outlined.Description, e.name + if (e.dir) "/" else "") {
                                if (e.dir) dir = "$cur/${e.name}"
                                else {
                                    picked = "$cur/${e.name}"
                                    name = e.name
                                    problem = null
                                }
                            }
                        }
                    }
                    when {
                        browse == null -> Hint(L.common.loading)
                        browse?.error != null -> Text(browse?.error.orEmpty(), fontSize = 12.5.sp, color = MaterialTheme.colorScheme.error)
                        entries.isEmpty() -> Hint(L.homescreen.settings.nothingHere)
                    }
                }
            } else {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(tilde(chosen), fontSize = 12.5.sp, color = subtle(), maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Hint(L.homescreen.settings.aLinkToItGoesIn)
                    OutlinedTextField(
                        value = name, onValueChange = { name = it; problem = null }, singleLine = true,
                        label = { Text(L.common.name) }, modifier = Modifier.fillMaxWidth()
                    )
                    listOf(false to L.homescreen.scriptsWidget.opensATerminalTab, true to L.homescreen.scriptsWidget.runsInTheBackground).forEach { (bg, label) ->
                        Row(
                            Modifier.fillMaxWidth().selectable(selected = background == bg, role = Role.RadioButton) { background = bg }
                                .heightIn(min = 48.dp).padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(selected = background == bg, onClick = null)
                            Spacer(Modifier.width(8.dp))
                            Text(label, fontSize = 13.5.sp)
                        }
                    }
                    problem?.let { Text(it, fontSize = 12.5.sp, color = MaterialTheme.colorScheme.error) }
                }
            }
        },
        confirmButton = {
            val chosen = picked
            if (chosen != null) {
                TextButton(
                    enabled = !busy && HomeScripts.isGoodName(name.trim()),
                    onClick = {
                        busy = true
                        scope.launch {
                            val n = name.trim()
                            val r = HomeScripts.addLink(context, chosen, n, background)
                            busy = false
                            if (r == null) onAdded(n) else problem = r
                        }
                    }
                ) { Text(L.common.add) }
            }
        },
        dismissButton = {
            TextButton(onClick = { if (picked != null) { picked = null; problem = null } else onDismiss() }) {
                Text(if (picked != null) L.common.back else L.common.cancel)
            }
        }
    )
}

@Composable
private fun PickRow(icon: ImageVector, text: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 48.dp).padding(vertical = 8.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Text(text, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun Section(icon: ImageVector, title: String, content: @Composable (compact: Boolean) -> Unit) {
    SettingsCardRow {
        BoxWithConstraints(Modifier.fillMaxWidth().padding(16.dp)) {
            val compact = maxWidth < 260.dp * LocalDensity.current.fontScale
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
                    Spacer(Modifier.width(12.dp))
                    Text(title, Modifier.semantics { heading() }, fontWeight = FontWeight.Medium, fontSize = 16.sp, lineHeight = 21.sp)
                }
                Spacer(Modifier.height(6.dp))
                content(compact)
            }
        }
    }
}

@Composable
private fun Hint(text: String) {
    Text(text, fontSize = 12.5.sp, lineHeight = 17.sp, color = subtle())
}

@Composable
private fun subtle() = MaterialTheme.colorScheme.onSurfaceVariant

@Composable
private fun CapturePinAction(icon: ImageVector, title: String, onPin: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().settingsFocusRing().clickable(role = Role.Button, onClick = onPin)
            .heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Icon(icon, null, Modifier.size(24.dp), tint = MaterialTheme.colorScheme.primary)
        Text(title, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.primary)
    }
}
