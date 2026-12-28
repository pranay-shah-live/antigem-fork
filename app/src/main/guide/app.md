# Using AntiGem for Android

## Getting around
Open the sidebar from chat to see conversation history. The gear opens Settings. Use search there to find a page or jump to a particular control. Search follows the app language. The reference uses English. A result may point to a prerequisite when a feature is off.
Use the navigation pills, bottom bar or page overview to switch between chat and tools. Back follows the pages you actually visited. In a floating chat, a shortcut opens in that window.

## Try the side handle
Open Settings → Chat & navigation → Navigation pills → Main pill & icons. Choose Right edge handle, then pick Half-moon or another shape under Handle design.
With Page icons only or Two pills selected under Tap action & overview, tap Try handle to open the sample. Tap an icon to highlight it without leaving Settings. Tap Collapse Switcher to see the handle again.

## Bottom navigation
Open Settings → Chat & navigation → Bottom navigation. Set Navigation style to Bottom bar or Both. Choose Floating pills to turn the bar off and return to your saved pills. This setting controls the main Android window.
Under Pinned pages and chats, choose at least three pages. You can pin every available page. Drag the handles to change their order.
With Floating pills selected, tap **Try the bottom bar** to see the bar without changing your navigation style. Tap or drag across the sample to try a tab. The preview stays in Settings.
Tap an icon to open a page. Swipe sideways to see more icons. To select by dragging, hold an icon first, slide across the row and release on the page you want.
In chat, the icons share the message box. The sidebar slides over them. Tap outside the three-dot menu to dismiss it before switching pages.
In Browser, use the upper row for browser controls and the lower row to switch app pages. Tap the tab count to see open web pages. The app icons stay below the tab overview controls.
Settings uses the full screen and hides both the bar and floating pills. Use Back to return.
To reach unpinned tools, tap with two fingers to open Pages. With TalkBack, focus a tab and choose Pages from its actions. To enable the gesture, open Settings → Chat & navigation → Navigation pills → Tap action & overview → Two-finger tap. Drag a page in the overview to change its order independently of the bar.
Turn off Hide with keyboard to keep the bar above the keyboard when space permits. Glass effects and Liquid glass follow Settings → Appearance → Glass & motion. The bar stays solid over private content and native editors, terminals and browser pages.

## Pin a chat to the bottom bar
With Bottom bar or Both enabled, long-press a conversation in the sidebar or open its three-dot menu. Tap **Pin to bottom navigation bar**, select an icon or **Choose picture**, then tap **Save**. Pictures are cropped to a square. Tap the new icon to open that conversation. Switch between pinned chats, then tap **Chat** to return to your last regular conversation or unsent draft. If there’s no regular conversation to return to, Chat opens a new draft. **Pin to top** only changes the sidebar order.

To remove a shortcut, long-press the chat in the sidebar or open its three-dot menu and tap **Unpin from bottom navigation bar**. The conversation and its sidebar pin stay in place.

Open Settings → Chat & navigation → Bottom navigation → Pinned pages and chats. Drag a handle to move a shortcut among the pages. Tap its icon to change it. Uncheck the chat to remove just the shortcut. Chats do not count toward the three required pages.

## Battery and background work
During setup, **Allow unrestricted battery use** is optional. Later, open Settings → Battery & background → Manage battery optimization. Approve Android’s request or select AntiGem in the system list. To undo it, return there, select AntiGem and enable optimization. Device administrator protection is separate.
If a reply stalls when you switch apps, also check AntiGem’s app info under Battery or Background power. On vivo, look for **Allow high background power consumption**. Settings → About & help → Troubleshoot offers the battery request when agents run on this phone. A connection abort can also come from a VPN or network change.

**Keep working with the screen off** gives agent replies, Teams work, on-device generation, Jarvis tasks and Read Aloud a CPU wake lock when you switch apps or lock the phone. **Keep the screen on during work** controls the visible display separately. Automatic timeout defaults to 10 minutes. The display timer starts when work begins. The background timer starts the first time you leave or lock the screen. Returning to the same work does not reset either timer. Finishing work or pausing reading releases its request.
For longer work, use **Hold a manual CPU wake lock**, **Acquire wakelock** in the ongoing notification or `termux-wake-lock`. Release it there or use `termux-wake-unlock`. The manual timeout defaults to one hour. Releasing a manual lock leaves independent work running. Both timeouts allow 1 minute to 24 hours. Use the minus and plus buttons for exact minutes. Confirm the battery cost above two hours.
The Wi-Fi performance lock can increase battery use. On Android 10 and later, low latency requires a Wi-Fi connection, a visible app and the screen on. Battery access and wake locks cannot guarantee that a phone will keep a process or network connection alive.

## Android stops child processes
If terminal programs or X11 are killed, open Settings → Battery & background → Open Developer options. If needed, enable Developer options by tapping Build number seven times in About phone. Look for **Disable child process restrictions** and turn it on if available. Turn the same switch off to undo it. This affects all apps and addresses process limits separately from background pauses.
For ADB, use **Device access** to connect to this phone, return and tap **Check ADB tools**. Choose **Turn off the limit** and confirm the device. The same action appears under X11. **Remove the ADB override** clears the relevant setting, including a custom value. It does not undo other DeviceConfig changes. Some phones may ignore or reset the override.

## Running commands
A counter above the composer shows commands running for at least five seconds in the selected chat. Tap it to see elapsed time and whether each command is in the foreground or background. When available, Stop targets that command. Stop turn interrupts the assistant and can affect other commands in the turn. A background command may keep running. Review the confirmation before proceeding.

## Checking command exits
Tap the tool count in chat to show the steps. Tap a command to inspect its output. **Ran command** with an amber exit code means the command returned a non-zero code. A search can return `exit 1` when it finds no matches. The **non-zero** count includes commands the agent moved past, even if it never retried them.

Check **Failed** for tool errors and commands left unresolved at the end of a reply. For long results, tap **Open full output** to read the complete result.

## Read a wide table in chat
Tables open in **Grid**. Swipe sideways to scroll all columns together, including the first. On wide tables with three or more columns, tap the stacked cards icon above the table to switch to **Cards**. Tap the grid icon to switch back.

In Cards, tap the chevron beside the number of extra fields to open one row. Tap the double arrow above the cards to **Expand all rows and fields** or **Collapse all cards**. Tables show up to five rows at first. For a seven-row table, tap **Show all 7 rows** to see the rest or **Show fewer rows** to fold them again.

## Zoom in on a chat image

Open the image and pinch or double-tap to zoom. Drag to inspect details. Tap once to hide the controls and again to bring them back. With TalkBack on, the controls stay visible. Use **Reset Zoom** beside **Download** to fit the image back on screen.

## Chat wallpaper
Chat starts with no wallpaper. Open Settings → Appearance → Chat wallpaper and scroll below Fade. Tap a scene to apply it immediately. The selected scene has a checkmark. Choose None for a plain chat or Follow light and dark mode for Mountain Mist in light mode and Nebula in dark mode.
Use Choose picture to pick a photo. AntiGem keeps a local copy that you can select again with My picture. Adjust Fade below the preview to make text easier to read. Photos and built-in scenes have separate fade settings. Soften the picture blurs the whole photo. For blur behind the chat controls, use Settings → Appearance → Glass & motion → Glass effects on a supported device.

In **Glass & motion**, set **Blur strength** to 0% to turn **Glass effects** off. Turning it back on restores a nonzero strength. **Translucent chat header** and **Translucent message box** let the wallpaper show through independently, even with glass off. Turn either off for a solid background. The expanded editor is always solid.

## Menu expansion

Open Settings → Appearance → Glass & motion. Turn off **Menu expansion** for a lighter fade and zoom, then tap **Try menu** to preview it. Devices without full expansion support use the lighter effect automatically. Turning off animations in Android skips both effects.

## Crop a Jarvis picture or shortcut icon

Use the zoom slider to adjust the crop. TalkBack calls it **Picture zoom**. Focus the image and choose **Move left**, **Move right**, **Move up** or **Move down** in its actions. Only directions with room to move are available. A keyboard’s arrow keys also move the picture. Tap **Save** when finished.

## Preview pet actions

Open Settings → Appearance → Pets → Customize. Under **Try action**, tap any button to preview a reaction. Tap it again to replay it, or tap another button to switch reactions. For imported pets, **What it does while agents work** also lets you preview each animation state.

## Talk to Jarvis from a floating pet

In **Settings → Appearance → Pets**, turn on **Show pet**. Open **Outside the app** and turn on **Show over other apps**. If **Allow** appears, tap it and grant overlay access in Android. Long-press the pet over another app and tap **Talk**. For a shortcut, set **Double-tap** to **Talk to Jarvis** on the same page.

If Jarvis settings open, enable **Turn on Jarvis** and **Floating button & voice**, then try again. Tap **Allow** on the microphone notice and grant access in Android. You can leave the separate Jarvis overlay off. Finish any active voice call before talking to Jarvis.

## New chat, agent and project
Start a new chat with the new conversation button or the sidebar. Choose the agent before sending the first message. A conversation keeps its agent. To enable a missing one, open Settings → Agents → Manage agents. Open Settings → Chat & navigation → Agent picker. Choose **Compact** for a menu or **Icon row** to switch agents directly. Swipe the row sideways for more agents. Turn on **Use color in the icon row** for full-color agent badges. The Compact menu always uses color. The examples show both layouts without switching your chat. Status dots keep their colors in either style.
Choose the project from the header before starting. In an existing chat the project row can show status instead. Changing a folder in the editor does not move a running conversation. Check the project and execution host before suggesting file paths.

## Sidebar filters and chat details
Open Settings → Chat & navigation → Sidebar. Turn on **Show agent filter row** to tap an agent directly. The icons start in monochrome. Turn on **Use color in the agent filter row** to show agent colors. Swipe the row to see more agents. The first icon restores **All chats** and keeps the current project filter. The dropdown still includes workspace grouping and archived chats.

Turn on **Show agent icons on chats** to add an icon beside each title. Turn on **Use color for chat icons** to show agent colors independently of the new-chat picker. Agent names, project names and time since last activity have separate switches. Project names are omitted when the workspace is already selected or chats are grouped by workspace. **Icons in the All chats menu** affects only the dropdown.

## Organize chats in folders

Open the sidebar, tap the folder icon next to **All projects** and choose **Manage folders**. You can also find it in **All chats**. Tap **New folder**, enter a name, choose an icon and color, then save. Use the arrows in **Manage folders** to reorder folders. Long-press a folder heading in **By folder** to edit or delete it, or to open **Manage folders**.

From an open chat’s ⋮ menu or a long press on a sidebar chat, choose **Move to folder**. Choose **General** to remove the assignment. You can do this while a reply runs. A folder only organizes the list. The agent, files, host and project stay the same. Subagents follow their parent. Pinned chats remain at the top and keep their folder membership.

For several chats, long-press a chat, choose **Select chats**, select more titles and tap **Move to folder**. In **By folder**, hold the drag handle beside a chat and drop it on a visible folder heading. Tap the handle for the full picker. Tap **Undo** while the notice is visible to reverse a move or deletion. Another folder edit ends the undo period. Deleting a folder returns its chats to **General**.

## Filter by project and folder

Use **All projects** to choose a working directory. Tap the folder icon or the selected folder name to filter by folder. Choose **All folders** to reset it. Both filters apply together, including in search. Reset each independently. Choose **By date**, **By project** or **By folder** to change how matching chats are grouped. Tap a folder heading to collapse or expand it.

Choose **New chat** in **Manage folders** to start a draft inside a folder. The sidebar’s top **+** uses the selected folder filter. Choose the actual project from the new chat header before sending. The project filter only limits the list. Use **Folder** in the new chat’s ⋮ menu to change the draft’s folder.

## Folder appearance and backup

Open **Settings → Chat & navigation → Sidebar**. **Group chats by** sets the normal sidebar view. You can hide the folder filter, icons, colors, counts, running indicators and drag handles, or show folder names under titles. When the filter is hidden, open **All chats → Folder filter**.

Folders stay on this Android device. Assignments match the agent and host, plus the account when available. Reconnect to the original host and account if a chat is missing. **Back up chat folders** saves folder names, icons, order and assignments to a file. Keep the file private. **Restore chat folders** replaces this device’s folder organization for all hosts and accounts. It does not restore deleted chats, messages or files.

## Export a chat
Open the chat’s ⋮ menu or long-press it in the sidebar. Choose **Export Markdown (.md)** or **Export Standalone HTML**. When the export finishes, tap **Open** or find the file in **Downloads/AntiGem/Exports**.

For large chats, stay connected to the same host and leave enough free space for a temporary copy and the saved file. Very long replies can span several assistant blocks. In HTML, very large text blocks keep their original text and line breaks. If a single history record exceeds the transfer limit, the export stops without saving a partial file.

## Preview math and diagrams
Open Settings → Chat & navigation → Math & diagrams. Choose **Preview format** to inspect an example without changing any switches. A disabled format shows its source. Turn on the matching format to see a small illustration. For the full renderer, open **Syntax & examples**. Formats marked **Requires the offline bundle** need the download on this device.

## Find Codex subagents
Open the chat sidebar and find the Codex chat that started the work. Tap the number and arrow beside its title to expand its subagents. Tap a child to open its conversation. A child with its own number can also be expanded. If a filter hides the parent, switch to **All chats**, **All projects** and **All folders**.

In the parent chat, a tool card that identifies one spawned thread also offers **Open subagent chat**. If you missed a live update, reopen the parent chat to load its saved subagent activity.

## Ask a side question with /btw

In an existing chat, type **/btw** followed by a question and send it, even while the agent works. You can also choose **/btw** from the slash menu. The answer uses the chat context without joining the main queue or adding a turn to the main chat. Model usage still counts. Remove attachments before asking.

On supported Codex versions, the side chat starts from a copy of the current conversation. Follow-ups use the same temporary thread. Codex can run tools and change files under the current permissions. Review requests in the side panel. Clearing the panel does not undo changes.

Use **Copy answer** to keep a reply. **Stop side question** stops only the side request. Dismiss the sheet and send **/btw** alone to reopen it. **Clear side questions** or switching chats clears the temporary panel.

Available for supported Antigravity hub chats, OpenCode sessions and active Claude Code sessions with a compatible bridge. In a new chat, send a regular message first. Claude can refer to recent side answers. OpenCode and Antigravity start each question from the main chat. If the command is missing, check the connected host’s agent and bridge versions. Antigravity cloud chats do not offer it.

## Quick chat controls
Open Settings → Chat & navigation → Agent picker and turn on **Show control chips above the message box**. Swipe the chips sideways to see more. Tap a level to choose another, a switch such as Thinking to toggle it, or Context to inspect usage. Available chips depend on the agent and model. The sliders beside the model still open the full menu.

## Chat notification sound
Open **Settings → Notifications & alerts** and turn on **Chat notifications**. Under **Presentation**, **Notification sound** is on by default. Turn it off to keep chat alerts quiet. The two vibration switches are independent.

An approval, question, completed reply or error in another chat can play a short chime. With **Banner while AntiGem is open** enabled, you hear it with the banner. In the background, Android handles the notification. Opening a chat or moving an existing request to the notification shade does not play it again.

If alerts stay silent, check notification volume, silent mode and Do Not Disturb. Tap **Android notification settings** on the same page to check the sound assigned to each channel. AntiGem keeps your existing channel choices.

## Copy part of a thinking block

Once a thinking step finishes, tap its heading to expand it. Long-press a word and drag the handles to include paragraphs or code. **Select all** stays inside that step. Selecting the surrounding reply skips thinking and tool cards. Live previews become selectable after the step finishes and you expand it.

## Model, thinking, permissions and context
Tap the model name in the composer to search models, filter providers and see usage when the provider reports it. A missing model can mean the wrong agent, provider, account or an unfinished download. If an agent is busy, it may require waiting for the reply to finish before switching.
Tap the sliders beside the model name for thinking, effort, mode, permissions, context or prompts. Available controls depend on the agent and model. A two-way choice may be a switch. For agent setup use Settings at the bottom of this menu, equivalent to Settings → Agents → the current agent. Back returns to chat.
Approvals apply to the requested operation. Read the target and scope before allowing anything. A model's context window is the amount of conversation it can use. A provider's usage quota is a separate limit. Compact summarizes earlier messages and can lose detail. Preserve important instructions before compacting.

## Context and prompt cache
Tap **Context** above the message box or open the sliders beside the model and choose **Context**. The latest request shows how much of the model’s window the conversation uses. A reply that made several requests can have a larger total in its footer. In Codex, **Compacting** means the summary is still being prepared. After compaction the meter may wait for another request.

Choose **Prompt cache** to see reported reads and writes. When a lifetime is available, the remaining time is an estimate. Reopening the chat does not restart it. **Expiry unknown** means the agent reported cache activity without enough timing information. Some agents provide no cache report.

## Antigravity Turbo and MCP tools
In a local Antigravity chat, open the sliders and choose **Permissions** → **Turbo**. Check the host shown. **Turbo only** keeps the existing MCP rules. **Also allow all MCP tools** adds a global rule for current and future MCP tools across projects on that host. Only choose this if you trust the tools. Host and administrator restrictions can still require approval.

If Turbo was already on, choose **Keep current rules** to decline the one-time offer. To review or remove a rule, open Antigravity’s **Commands & Permissions** → **Permission rules**. Leaving Turbo removes the rule AntiGem added only if the grant lists are unchanged. A pre-existing or edited rule can stay active. If the hub cannot supply the full configuration, reconnect and refresh before changing permissions.

## Open an Antigravity chat in a browser
In a non-cloud Antigravity chat, open the sliders and tap **Browser**. Turn on access if needed. Choose **In the app's browser**, **In your browser** or **Copy the link**. When the agent runs on another machine, copy the link and open it on that machine. Each sign-in link works once for two minutes. If it expires, reopen **Browser** to get a fresh link. Keep the link private.

## Variables in global context
Open Settings → Agents → Global context. Under Your context, tap Add or open an entry. Place the cursor in the title or instructions, then tap Insert variable to see built-in examples and saved variables. Tap a name to insert it or replace selected text. You can also type `{{` and start a name for suggestions.
Choose Add variable in the picker to create text or a Bash script reference. Save and insert saves the variable for all entries, even if you later discard the draft. Edit or delete saved variables under Context variables.
Fill context variables applies to all regular chats. With it off, placeholders stay as written. Jarvis keeps placeholders. Tap Preview draft to see current values before saving the entry. Scripts run on send when enabled. To include a script’s output in the preview, tap Run script preview only for a script you trust. Tap Close, then Save to keep the entry.

## Switch Antigravity accounts
Open Settings → Agents → Antigravity → Saved accounts. The checkmark and **Signed in now** identify the active account. Tap **Switch** beside another account to use it immediately. On narrow screens the account switch icon replaces the label. The trash icon deletes the saved copy. Deleting the active copy leaves you signed in.

## Which agent to configure
Antigravity uses the agy hub. Check the account, CLI and connection. Its cloud chats run on a separate machine. A phone file path alone cannot give that machine a file.
Claude Code uses the Claude CLI. Check sign-in or provider credentials, chat defaults, permission rules and memory in its own settings.
Codex has account, usage, providers and permission settings. Plan mode and reasoning effort, when offered, are in the sliders menu.
OpenCode uses its own server and providers. Build and Plan are modes inside OpenCode. They do not switch the chat to a different coding agent.
DeepSeek Harness uses dsh and its own installation, providers and permissions. It is unavailable on x86_64 builds.
On-device runs downloaded models locally. Check the runtime and installed model first. Chat settings in the sliders menu opens generation controls. Settings opens the full On-device page. On-device lacks coding-agent tools, shell access and live account information.

## Environment variables
Open Settings → Agents → Environment variables → Add variable. Choose Global for local terminals, runs and agents or select one agent under Scope. Enter the name and value, choose whether to keep Private on and tap Save. Tap an existing name to edit or delete it. An agent’s value overrides a global variable with the same name. These settings stay on this phone.
Private is on by default. It encrypts the saved value and hides it in Settings. A running program can read its variables and may pass them to child processes. To change a private value, enter a replacement. Leave it blank to keep it private and unchanged.

## Check a Codex MCP server
Open Settings → Agents → Codex → MCP servers. Choose a preset or tap **Edit** beside a server. For a slow server, enter a positive whole number in **Startup timeout (seconds)**, for example 60. Clear the field to use the Codex default. This affects only that server’s startup, not how long a tool can run.

Tap **Save** and check the server’s status. If the connection check fails, the saved entry stays available. Tap **Details** to read a longer error, **Edit** to correct the settings or **Retry** to check again. If Codex couldn’t reload the saved changes, tap **Retry MCP reload**. A successful check applies to the selected Codex host. Open a new chat if an existing chat still lacks the tools.

## Use a saved variable in an MCP server
Open the agent’s MCP servers page on this phone and tap **Use saved variable** in the server editor. Private entries are locked because saving the server creates a plain-text copy. Copying from another agent asks for confirmation.
- For Stdio, choose a variable under Environment to add its name and value.
- For SSE or HTTP, enter the server URL first. Under Headers, choose a variable and select Authorization, X-API-Key or enter a custom Header name. For Authorization, leave Add Bearer prefix on if the server expects a bearer token. Check the destination before tapping Copy into form.
- In Antigravity’s Raw editor, start with a valid JSON server object. A nonempty `serverUrl` puts the value in `headers`. A command server uses `env`. Review the result before saving.

Changing, deleting or making the original variable private leaves saved MCP copies unchanged. To refresh a copy, choose the variable again, select the same header if applicable, tap Replace and save the server. To remove a copy, delete its line or JSON entry and save. Repeat for every server that uses it.

## When environment changes take effect
Running processes keep their old values. Open a new terminal, start a new run or restart the affected agent. For an MCP server, first update the copied value in its configuration and save. Restart the MCP server if it still uses the old value.
If old values persist, finish active work first. In the chat sidebar, tap Options → Exit App. If shown, select Also stop the Ubuntu chroot so its agents stop too. Confirm Exit App and reopen AntiGem. Switching apps leaves background processes running.

## Support AntiGem
Open Settings → About & help → Support AntiGem. The same donation options appear after you tap **Love it** in the feedback prompt.

For Nepal and international donations, tap **Buy Me a Momo**. In India, tap **UPI (India)** to show the QR code. Tap **Open UPI app** to pay on this phone. Check the recipient and enter the amount in your UPI app before confirming.

If the app won’t open the link, scan the code from another device or tap **Save QR code** and choose where to save it. If your UPI app can scan saved images, select the saved picture there. In the prompt, **Back** returns to the choices and **Done** closes the prompt. AntiGem cannot confirm payment status.

## Check for app updates
Open Settings → About & help → Updates and tap **Check for Updates**. AntiGem reads the release information in its GitHub repository. Tap **Update** to download the APK for your installed build and open the Android installer.

If a release has just appeared on GitHub, allow time for its APK to finish uploading, then check again.

## Choose beta app updates
Open Settings → About & help → Updates. Turn on **Get beta updates** for the current release cycle or **Always get beta updates** to stay on the beta channel across stable releases. Tap **Turn on** to confirm and check for an update. Tapping outside the dialog leaves it open.

When AntiGem finds a newer release, tap **Update** and confirm installation in Android. You can dismiss the offer unless the release is marked critical.

Turning off **Always get beta updates** keeps the temporary setting on until the next stable release. On a stable build, you can also turn off **Get beta updates** immediately. On an installed beta, wait for the next stable release to switch back without losing data. Alpha builds hide both switches.

## Check for agent updates
Open Settings → Agents → Agent updates or Settings → About & help → Updates. Automatic checks are on by default and repeat every 30 days. Select which agents to check, change **Check every (days)** to any number from 1 to 365, or turn off **Automatically check for agent updates**. Tap **Check agents now** for a manual check. Each phone environment and server has its own settings. Manage a connected computer’s agents on that computer.

Automatic checks start no earlier than two minutes after launch while AntiGem is open, connected and idle. Checks read versions only. When updates are available, review the device and versions, select agents and tap **Update selected**. **Later** waits until the next scheduled check. **Skip these versions** hides those releases from automatic reminders. A manual check still shows them. Finish active work first. Antigravity updates restart the server.

For one agent, open its CLI settings and tap **Check for updates**. If a newer compatible release is available, tap **Update**, then **Update selected**. DeepSeek Harness uses the version supported by AntiGem. Use **Repair DeepSeek Harness** to repair the supported installation. Termux checks the local Codex package list, which can be out of date. If checks report an old IDE bridge, update the bridge first.

## Codex cannot find OpenSSL on this phone
If Codex runs in Termux and reports a missing `libssl.so.4` or `libcrypto.so.4`, open Settings → Agents → Codex → Account & CLI and tap **Refresh and update Codex and OpenSSL**. This requests both OpenSSL and Codex even if Codex is already current. You can also run `pkg install openssl codex` in the phone's Termux terminal.

## Sending and revisiting work
After Send, the outgoing message and Stop can appear while the app is still preparing the request. To cancel, tap **Stop** and confirm. If preparation was cancelled before submission, check the message box for your returned draft and files. If delivery was uncertain, check the conversation before sending again.

To see an image Codex inspected, expand the group of steps and then the file tool. Close either to hide the preview. Generated images remain visible on their own.

Tap **+** to open **Add to chat**. Choose **Camera** to take a picture or **Photos** to pick one. **Files** copies a file from your phone to the agent’s machine. Wait for the upload to finish. **From workspace** shares a reference to the original file, which the agent can read or change if it has access. You can also type @ to find a project file.
While an answer is running, queue controls can hold a follow-up. Stop affects the running work. Review the queue separately. Use the prompt list to revisit earlier questions.
Conversation history, model context, agent memory and project files are separate. For persistent instructions look under Settings → Agents → Global context. Agent memory and Teams member knowledge have their own scopes. Project checkpoints concern files. Before restoring one, review the affected files and preserve later work.

## Send a queued message early
Tap **↑** beside the message you want to send. In an active Antigravity chat, a regular follow-up goes to the agent’s next step. A running tool may finish first. You can also tap **↑** on a message already waiting in Antigravity’s own queue. If delivery has started, check the chat before trying again.

Codex can take a regular follow-up during its current reply. If **Stop and send** appears, confirm only if you want to interrupt the current work. The other messages stay queued.

If the message can’t go yet, tap **↑** for the reason. **Review request** shows a pending approval or question. **Show agent queue** takes you to messages the agent already has. **Check again** checks the active reply and **Retry** reloads a failed chat read. Neither resends your message.

## Browse Codex plugins
Open Settings → Agents → Codex → Plugins. Installed shows your installed plugins. In Discover, type a name to search local and remote plugins. With the search box empty, browsing starts with local marketplaces. Turn on Include remote catalog when browsing to request the full remote list from Codex. This can take longer than searching.

Use Next page and Previous page to move through results. In Marketplaces, expand a marketplace to see its plugins. If the page asks for a bridge update, update and restart the bridge where Codex runs.

## Skills, slash commands, plugins and MCP
A skill supplies instructions. An MCP server exposes tools. A plugin can bundle capabilities. Installing a skill alone cannot grant camera, filesystem, browser or shell access.
Type / at the start of a message. For help with the app, tap /antigem at the top of the list and enter your question. Browse the sections below for the active agent's commands, skills and app shortcuts, or continue typing a name to search across sections. Exact names appear first. Use /plu: to browse enabled AntiGem plugins and their skills. Manage text expansions under Settings → Extensions → Custom commands.
If a tool is missing, check the active agent's MCP page, whether the server is enabled and connected, and any required Android permission. Refresh tools or start a fresh chat after setup if needed. A browser tool controls the supported browser. Android Automation controls the phone through separate permissions.
Settings → Extensions → Agent tools groups shortcuts by enabled agent. Use it to compare MCP servers, skills and supported plugins across agents. Configuring one agent does not automatically configure the rest.

## Stop an Antigravity MCP server
Open **Settings → Agents → Antigravity → MCP Servers** and turn off the server. AntiGem keeps disabled global commands separately on the agent host so they can’t start another sign-in. Turn the server back on here to restore its command. **Test & Refresh** asks Antigravity to reload its servers.

If a sign-in keeps opening, check that the bridge on the agent host is up to date. Also check for another copy of the server in a workspace or plugin. After active work finishes, restart the agent host’s bridge if a previous connection is still running.

## Examples of common requests
“Where can I change Codex approvals?” For the current chat use the sliders menu and look for Permissions. For new chats open Settings → Agents → Codex → Permissions → Approvals.
“How can I get a different default answer style?” For shared instructions see Settings → Agents → Global context. For one tool or agent, check its own instructions and defaults first. For a reusable prompt you choose when to run, create a custom command.
“Where do I change the icons above chat?” Open Settings → Chat & navigation → Header shortcuts. To change the floating handles instead, open Navigation pills in that same category.
“Why is Thinking missing?” Check the model and agent first. Compatible controls can be called Thinking or Effort. Check the sliders menu, then look for a model that supports the desired option.

## Startup commands
Open Settings → Terminal → Startup commands → Add command, or tap Edit on an existing command. Check where new tabs open. Enter the command as you would type it in Terminal and optionally name the tab. Set Start after (seconds), leave Run on startup on and tap Save. Use environment variables for secrets. Commands follow the current terminal connection, including SSH.
Each delay counts from the next fresh app launch. The default is 3 seconds. Enter 0 to open a tab immediately. With delays of 3 and 10 seconds, the second tab is due 10 seconds after startup. Shell setup or SSH can take additional time.
Each enabled command gets its own interactive tab. Returning to the app or rotating the phone does not start another copy. Open Terminal to see the output, answer a prompt or press Ctrl+C. Turning a command off or deleting it leaves an open tab alone.
An SSH startup tab can survive in tmux. AntiGem reconnects to an existing tab without sending the command again. Close that tab in Terminal to allow a fresh run on the next start.

## Choose a default shell
Open **Settings → Terminal → Default shell**. Set **Local shell** for Termux and Ubuntu, and **Server & SSH shell** for servers, SSH and connected PCs with terminal access. Both choices are available in either mode. Choose **System default**, **Bash**, **Zsh**, **Fish** or **Nushell (nu)**. Each selection saves immediately.

Open a new tab to use the selection. If the shell is missing on that device, AntiGem keeps your choice and opens the default shell. Install the shell there and open another tab to try again. Existing tabs, restored tmux windows and startup commands keep their previous behavior.

## Open local Termux alongside SSH
In Terminal, swipe in from the left to open the sessions drawer. Tap **+** for the configured connection. When using SSH or a server, long-press **+** to open a tab marked **Termux** on this phone. You can also long-press **New Session** in the floating tab menu. Tap **+** again for another remote session. The agent connection stays the same.

The local shortcut requires a 64-bit capable phone with AntiGem’s Termux setup complete. When using Termux as the default, long-press **+** for Bash.

## Files, IDE, terminal and Run
Use Files to browse folders and the IDE to edit a project, search files and review Git changes. Save editor buffers before comparing them with on-disk results. Run keeps a folder's commands and output together. For an interactive shell use Terminal.
Check where agents run under Settings → Connections → Where agents run. The phone's Termux environment, an Ubuntu chroot, a connected PC and a remote server can have different home directories, packages and file paths. The terminal connection can also differ from the chat host. Installing a tool on one machine does not install it on another.
To work with an existing PC session, use Settings → Connections → Connect to PC. For terminal-only access, look for Terminal connection. For keyboard layout, extra keys and shortcuts use Settings → Terminal → Keyboard & shortcuts.
Check Git identity and account sign-in separately. A successful sign-in does not select a repository, branch or commit author. Review the diff before committing, especially when the agent and editor have both modified a file.

## Choose a Termux package mirror
After the Termux download, open **Package mirror** on **Choose your tools**. Leave it alone to use Termux’s normal selection. To change it, select a region and choose **Automatic** for rotation within that region, or pick one server. Choose **Use for setup**, then **Upgrade and install**. If a download fails, you can change the mirror before **Retry**.

Later, open **Settings → Terminal → Change package mirror** on the phone running Termux. **Current source** shows the server in use, which can change under automatic selection. **Apply & refresh** saves the choice and refreshes package lists. To restore worldwide rotation, choose **All regions** and **Automatic**. This affects Termux packages only. Bootstrap downloads, GitHub downloads, Ubuntu and remote shells use their own sources.

**Test speed** is optional. It checks the listed HTTPS mirrors and samples up to three responsive ones on your current connection. Samples use up to 768 KiB plus connection overhead. **Stop** cancels the test. Choose a result yourself to use it. A test alone never changes the mirror.

## Read Linux update output with TalkBack
Open **Settings → Terminal → Update Linux system** and choose **Update**. TalkBack announces the update status. Choose **Read terminal output** to open the latest output as selectable text. Close the text view and open it again for newer lines. You can also use the terminal’s TalkBack actions menu.

## Termux package configuration prompts
In AntiGem’s built-in Termux environment, an agent or script running `pkg install -y` without terminal input uses dpkg’s default for changed configuration files. If there is no default, it keeps the current file. Explicit configuration choices take precedence.
To review a configuration change yourself, run the install in **Terminal**. If dpkg asks which version to keep, press Enter to accept the displayed default.

## Storage Analyzer
Open Files → Places → Storage Analyzer or Settings → Data & recovery → Storage Analyzer. Check the selected machine before starting. Files → More → Analyze this folder follows the current tab. Pick AntiGem · Termux, Internal storage or a mounted SD card to inspect this phone. Grant All files access when Android asks for shared storage.
When using Ubuntu, a connected PC or a server, select that host to inspect its storage. Ubuntu skips virtual filesystems and mounted phone folders. PC and server scans start in the host’s home folder. You can also analyze a configured project or workspace. Only unprotected items in the host’s home folder can be removed. If the bridge is outdated, update and restart it on that machine. After switching machines or reconnecting, refresh Files and select the items again.
Tap a category, a folder or a block in Storage map. Largest files, Largest folders and the map show ranked subsets. Show in Files opens the folder. Space on disk counts linked copies once. Inaccessible folders can make a scan partial. Cancel stops the scan. Refresh starts a new one.
Open What grew after another complete scan of the same location. To collect daily comparisons on this phone, turn on Scan this location daily while idle and charging in that location’s Overview. Review Cleanup suggestions before selecting files. Dependencies and caches can require downloads or a rebuild.
For Termux, open Installed packages. Clear package downloads removes cached archives. Select a package and choose Preview removal before Uninstall. Required packages and removals that would change other packages are blocked. Both package actions bypass the Recycle bin.

## Recycle bin
Long press an item in Files or Storage Analyzer, select items and tap Delete. Save open edits and stop work using the files. Move to Recycle bin keeps the items on the same drive. It does not free space. Tap Undo after the move or open Files → Places → Recycle bin and select items to Restore. If the original folder is missing or a name is taken, use Restore to… and pick another folder on the same drive.
Ubuntu, each connected PC and each server have separate bins. Reconnect to the same machine and open its Recycle bin to recover files. Items there stay until you restore them or empty that bin.
For phone storage, reconnect removable drives to access their items. The phone bin defaults to 30 days. Choose 7, 15 or 30 days or Never. The choice applies to existing items too. Empty Recycle bin affects all listed items in the current bin. Restore shared files before clearing AntiGem data or uninstalling. Delete permanently skips recovery. A failed move never switches to permanent deletion. Files removed by terminal commands, remote tools or other apps bypass this bin.

## Android device tools
Open Settings → Device tools for ADB Connect, Android Automation, Android Development, Network Interceptor and REA. Availability depends on the build and device. ADB Connect concerns shell access. Android Automation has its own permission and setup steps. Prefer the least access required for the task.
Android Development concerns building apps. REA handles inspection of app packages. Network Interceptor concerns traffic inspection. Captures can contain private data. Avoid asking for unredacted captures, tokens or logs.

## REA reports a missing JADX installation or a possible zip bomb
Open Settings → Device tools → REA → Setup files. Tap Check for update and install the offered update, or tap Download again. This refreshes installed launchers and can reuse an existing JADX download. In an Ubuntu chroot, tap Check Ubuntu environment to refresh the list.
If the log says “overlapped components (possible zip bomb)”, use setup files 1.1.4 or later and retry JADX decompiler. These versions check the download against the release SHA-256. If that check fails, leave the existing JAR in place and retry the download.
If JADX decompiler still shows Install, install it and make sure MCP launcher is installed. Open Check it works → Run health check. If verification fails, review the installation log before retrying.

## Virtual screen and phone sleep
Open **Settings → Device tools → Android Automation → Open virtual screen**. If Android refuses a separate display group, AntiGem uses the phone’s sleep state. The virtual screen can pause when your phone sleeps, and focus or the keyboard may move to your screen.

## Network Interceptor after an update
If you see “Unknown option: serve”, update AntiGem and open Settings → Device tools → Network Interceptor. Tap Download, Start engine or Try again, whichever appears. At startup AntiGem checks the engine and replaces an outdated or damaged copy. A download may require internet access. You can keep your app data.
In AntiGem's terminal, the engine command is `antigem-netcap`. Another package can provide `netcap`.

## Show or hide the Mini Apps developer menu
Open **Mini Apps** from the chat drawer and tap `</>`. With **Developer mode** on, turn on **Floating developer menu** to show a draggable `</>` button in development apps. Tap it for **Console**, **Reload** and other tools. Turn the switch off to hide the button while keeping Developer mode on. It starts hidden and never appears in signed apps.

## Browser, notes, private data and mini apps
Use Browser for websites and previews. For a quick interactive result in a chat, use a playground. For a reusable installable experience, open Mini Apps from the chat drawer. A mini app, an app plugin and a web page in a chat have different permissions.
Notes and to-dos are for everyday material. Private Space has separate protection. Never request passwords, API keys, recovery phrases or one-time codes in a chat. Direct the user to the relevant credential field.

## Voice, Jarvis and Teams
Read aloud plays an answer. Dictation turns speech into a draft. Live calls depend on agent and account support. Jarvis has separate voice, listening, wake and task preferences. When audio is missing check the relevant voice profile, quiet mode, microphone permission and playback route.
Teams groups AI members with roles, tasks and their own conversations. Member preferences and knowledge can differ from an ordinary chat. Jarvis can coordinate tasks when its tools are configured. Never assume a task finished without a result.

## Reopen an Antigravity cloud chat
Open the saved chat and let the cloud agent wake up. The last saved messages can appear before the live history arrives. If you already sent a follow-up, wait for the reply or an approval. If the chat shows **Retry**, tap it to reload the conversation without sending the message again.

## Follow an Antigravity cloud task with Jarvis
Ask Jarvis to send a follow-up to the existing cloud chat. While the cloud agent wakes up, the task can stay in **starting**. Open the chat to check for an approval before sending the same request again. A **no progress** alert leaves the watcher active. Jarvis can still report the result when the reply arrives.

## Wake Jarvis with earbuds
In **Settings → Jarvis → Wake Jarvis**, enable **Hands-free mode** and **Headset button**. Press once to talk or send. Double-tap to wake an idle Jarvis or stop an active one. Jarvis also recognizes earbuds that send **Next** for a double-tap. Another media app can receive these controls instead.

## Repeated microphone beeps in Jarvis
On Android 13 and later, Jarvis asks compatible speech services to keep listening across pauses for the wake phrase and follow-up replies. Some services still beep each time they restart. To stop listening for the wake phrase, go to **Settings → Jarvis → Wake Jarvis → Trigger** and choose **Button / tile / headset**.

Under **Jarvis → Listening & sending → Follow-up**, set **After Jarvis speaks, listen for your reply** to **Never** to stop automatic follow-ups. **Tones when the microphone opens and closes** controls only Jarvis’s own sounds. Android’s speech service can still play its own tone.

## When dictation stops
If Android can’t recognize your language, check the languages installed in your phone’s speech service. Check microphone permission and your connection, then start **Live Dictation** again. Text already visible in the draft stays there. For Jarvis, check **Listening & sending → Recognition → Language**. Turn **Hands-free mode** off and back on to retry a failed wake phrase.

## Listen to a team member’s reply
In a group, team or side chat, tap the play icon (**Read aloud**) beside the time under a member’s reply. Use the player above the message box to pause, resume, change speed or stop. Tap the text preview to open the full-screen reader.

## Inspect a team member’s work
In a group, team or side chat, tap the activity row above the composer to follow the current member. Tap the work summary under a new reply to see the steps recorded for that reply. Expand a tool to see its command and result. Thinking appears only when the agent provides it.
Choose Open full chat for a read-only view of the member’s session. Expand the group in the chat drawer to open a member directly or revisit Earlier sessions. Use Older messages, Newer messages and Latest to move through history. Previous steps and Next steps move within long pages. For a large result, use View output when available. Older replies without a work link can still be explored through the drawer.

## Missing options, errors and recovery
First identify the agent, model, connection and exact message. Check whether the relevant agent or feature is enabled. Some controls depend on installed components, the CPU architecture, release channel, account, permissions or server mode.
For display issues check Appearance for themes, fonts, text size and glass effects. Chat & navigation controls message details, shortcuts and layout. A solid menu can be a device fallback.
For recovery, open Settings → Data & recovery. Project checkpoints help restore project files. Backups concern the supported environment. Protection contains safeguards against accidental data loss. Confirm which data and which host are involved before choosing a recovery method.
For connection problems distinguish the IDE bridge, the agent process and the provider. A working terminal does not establish that the model is authenticated. Check About & help for app information, updates and troubleshooting. Avoid recommending a reset or reinstall as a first step. Check what a backup includes before removing any data.

## Read a PDF and ask about a page

Open a PDF attachment or choose **View in AntiGem** in Files. Scroll vertically across page breaks. Tap the page counter, type a page number or drag the slider and tap **Go**. You can also use **Previous** and **Next**. AntiGem remembers your page on this phone.

Tap the sliders at the top to open **Reading mode**. Choose **Continuous vertical** or **Single page** for horizontal swipes. Choose **Original**, **Sepia** or **Night** under **Page color**. These choices apply to future PDFs on this device.

On Android 15 or later, tap the search icon, enter text and tap **Find next**. Search highlights the results on one page at a time and wraps at the end.

Tap **Ask about page** to share an image of a page. Pinch to zoom and pan to use **Ask about visible area**. Tap the crop icon (**Select area**) and drag over one page for a precise region. Drag again to adjust, then tap **Ask about selection**. Review the image before sending. Page colors and search highlights stay out of the export.

Use the external reader button for password-protected files, unsupported documents or files larger than 256 MB.

## Share into a chat

From Gallery, Files or another app, share text, links or files to AntiGem. Choose **Add to chat**. Edit the message, choose the current conversation, search by chat or project, or pick an agent for a new chat. Choosing a chat starts copying attachments to its host. Review the chips and message in the composer, then send. Existing draft text stays above the shared text.

## Listen to an audio file

Tap a voice attachment or choose **Play in AntiGem** for an audio file in Files. Tap the player title to expand it. Drag it vertically to move it. Scrub, skip ten seconds or change speed during playback. Use the notification to pause or close background playback. A paused player closes after five minutes.

For a local file, **Ask AI** and **Transcribe** prepare a share for review. Transcribe asks your chosen agent and requires a model or tool that can read audio. For streamed audio, open the file through Files for those actions.

## Record and recover voice notes

Open **+ → Voice notes → Record** and allow microphone access. Recording continues with the screen locked. Pause, resume, save or discard from the notification or Voice notes. The voice attachment mic also uses this recorder. Dictation and live calls stay separate. Each recording stops at 8 MB.

Saved and attached recordings stay in Voice notes on this device until deleted. Choose **Attach or save** to pick a chat or folder. Play a note to request transcription from an agent. After interruption, check Voice notes for recovered AAC audio. Only frames already written can be recovered. Keep the original until drafts and queued messages have been delivered.

## Review a Mini App chat request

**Prepare chat drafts** lets a Mini App propose text and files. Review the request, choose a conversation and check the composer. **Request an agent reply** separately allows an approved question in your current supported chat. Check the agent, conversation and question before tapping **Ask once**. This can use paid tokens. Review the answer for private information before tapping **Share reply**. Cancel to keep the answer out of the Mini App. Change permissions in the Mini App’s App info.

## Quick actions and Screenshot & ask

Add AntiGem’s **Quick actions** tile in Android Quick Settings. Open it, then choose what the tile opens. To change it later, use **+ → Quick actions** in chat or long-press the Jarvis orb and choose **Quick actions**. Voice notes opens the recorder without starting the microphone.

Use **Screenshot & ask** on an unlocked phone with Android 11 or later and the AntiGem Android Automation accessibility service already active. Check the preview before choosing **Add to chat**. Protected windows may be blank or unavailable. Without that service, take an Android screenshot and share it to AntiGem.

## Add a Mini App or voice shortcut to a widget

Add the **Quick actions** widget from the launcher. Choose individual Mini Apps, **Voice notes** or **Quick actions** in its setup. Move frequent buttons to the front. Resize the widget to fit more buttons. Reconfigure after renaming or removing a Mini App. Buttons open the selected destination and never grant permissions.

## Start a chat from a preset

In a non-cloud chat, select the intended model, project and agent permissions. Tap **+ → Chat presets → Create from current chat**. Name it, add instructions and optional tool preferences, and save. Remove a model, project or permission requirement with its × to follow the current choice. Tool preferences are visible instructions. They do not grant or revoke tool access.

Choose **Use → Open draft** or **Add to chat → Use a chat preset** when sharing. This selects the saved project and model for a new chat. Check the draft and send it yourself. If the host or required permissions differ, reconnect or review the controls first. Presets stay on this device. Choose **Pin** for a launcher shortcut or add a preset to the Quick actions widget.

## Queue a message while disconnected

With the message queue and persistence enabled, type a regular message in an offline chat and tap the queue button. **Notify when ready** is selected initially. Choose **Manual** for no notification or **Send automatically** to allow delivery when this chat is ready. Automatic delivery can use model credits and tools. Slash commands require a connection.

The queue uses the original chat, host, project, model and permission mode. Keep AntiGem running and the chat selected for automatic delivery or notification. Open **+ → Offline messages** to find pending messages. After a restart, review the queue and use the arrow beside a message to send. Check the transcript before retrying an unconfirmed delivery. Return to the original project and model if they have changed. A queued copy of a file not yet uploaded must fit the queue’s 8 MB encoded media limit. Keep original voice notes and project files available.

If a new chat disappeared before its first send, open an idle chat with the same agent, host and project and an empty queue. In **+ → Offline messages**, choose **Recover here**. This moves the message to that chat’s queue with its current model and permission mode. Review and send manually. An unconfirmed send must be resolved in its original chat.

Tap an incoming screenshot to inspect it at full size. In **Add to chat**, uncheck any files you want to leave out before selecting a destination. The same selection applies to chat presets.

For a Mini App question in Codex, close any open side conversation first. The temporary question runs read-only and stops if it needs an approval. Use a reviewed draft for tasks that need tools or changes. Stay on the Mini App page while waiting for the reply.

When adding many images, AntiGem keeps up to 16 MB of encoded previews in a draft. It copies additional resized images as file attachments to the chosen host. For a model that needs images directly, send smaller batches. If the destination changes while files are waiting, return to the intended host and retry any failed chips.

Search Settings for **Pin Quick actions** or **Pin Voice notes** to add a single launcher shortcut. Pinning does not start the microphone or take a screenshot.
