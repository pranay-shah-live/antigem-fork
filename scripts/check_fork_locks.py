#!/usr/bin/env python3
"""Verify the fork locks after an upstream import or merge (see AGENTS.md section 4).

Fails (exit 1) if the package ID antigem.ai was changed in any of the three locked
places, or if this fork's updater URLs in the four updater files were overwritten
with upstream's. Run before committing an import, on merge-test or the import branch:

    python3 scripts/check_fork_locks.py [repo-root]
"""

import os
import sys

PACKAGE_FILES = [
    ("app/build.gradle.kts", ("applicationId", "antigem.ai")),
    ("termux-am-build/build.gradle.kts", ("TERMUX_PACKAGE_NAME", "antigem.ai")),
    (
        "app/src/main/java/ai/antigem/data/local/TermuxRelocation.kt",
        ('RELEASE_PACKAGE = "antigem.ai"',),
    ),
]

UPDATER_FILES = [
    "app/src/main/java/ai/antigem/data/updater/AppUpdateManager.kt",
    "app/src/main/java/ai/antigem/ui/updater/AppUpdateDialog.kt",
    "app/src/main/java/ai/antigem/crash/CrashActivity.kt",
    "app/src/main/java/ai/antigem/ui/settings/system/AboutHelp.kt",
]

FORK_URL = "pranay-shah-live/antigem-fork"
UPSTREAM_URLS = ("SantoshKurmi/antigem", "github.com/antigem/antigem/")

# [FORK-UNSHACKLE] edits (see the "unshackle Jarvis" plan). Each file must still hold at least this many markers; an
# upstream import that overwrites our edits drops the count and fails here. Counts are minimums (add more is fine).
MARKER = "// [FORK-UNSHACKLE]"
MARKER_FILES = {
    "app/src/main/java/ai/antigem/MainActivity.kt": 1,
    "app/src/main/java/ai/antigem/data/jarvis/fork/JarvisForkDefaults.kt": 1,
    "app/src/main/java/ai/antigem/data/jarvis/JarvisManagers.kt": 1,
    "app/src/main/java/ai/antigem/data/jarvis/JarvisGuest.kt": 3,
    "app/src/main/java/ai/antigem/data/jarvis/JarvisController.kt": 2,
    "app/src/main/java/ai/antigem/data/jarvis/JarvisMcp.kt": 1,
    "app/src/main/java/ai/antigem/data/jarvis/TurnCoordinator.kt": 1,
    "app/src/main/java/ai/antigem/data/jarvis/AutopilotRunner.kt": 1,
    "app/src/main/java/ai/antigem/ui/chat/ChatViewModel.kt": 2,
    "app/src/main/java/ai/antigem/data/teams/JarvisTeams.kt": 1,
    "app/src/main/java/ai/antigem/data/remote/SlashCommandsCache.kt": 1,
    "app/src/main/java/ai/antigem/ui/components/MessageBubble.kt": 1,
}

# Cross-harness chat nesting: fork-owned CrossHarnessLinks storage + 3 one-line hooks (single-point hydration in
# ChatViewModel.allConversations, link persistence in JarvisMcp, refresh in AgyChatBackend).
CROSS_HARNESS_LOCKS = [
    ("app/src/main/java/ai/antigem/data/agent/CrossHarnessLinks.kt", ("fun hydrate(",)),
    ("app/src/main/java/ai/antigem/ui/chat/ChatViewModel.kt", ("CrossHarnessLinks.hydrate(", "CrossHarnessLinks.parentByChild")),
    ("app/src/main/java/ai/antigem/data/jarvis/JarvisMcp.kt", ("CrossHarnessLinks.addLink(",)),
    ("app/src/main/java/ai/antigem/data/agent/agy/AgyChatBackend.kt", ("CrossHarnessLinks.refresh(",)),
]


# Protected fork features beyond package ID, updater, unshackle markers, and cross-harness nesting.
# Each entry is (feature_name, relative_path, tuple_of_required_substrings).
FEATURE_LOCKS = [
    ("web-sync", "app/src/main/java/ai/antigem/data/websync/WebSyncManager.kt", ("fun startIfEnabled",)),
    ("web-sync", "app/src/main/java/ai/antigem/data/service/AntiGemService.kt", ("WebSyncManager.startIfEnabled", "WebSyncManager.stop()")),
    ("jev", "app/src/main/java/ai/antigem/data/jev/JevMcp.kt", ("fun call(",)),
    ("jev", "app/src/main/java/ai/antigem/data/agent/jev/JevOrchestrator.kt", ("class JevOrchestrator",)),
    ("jev", "app/src/main/java/ai/antigem/data/remote/AndroidLocalBridgeServer.kt", ('path == "/jev"', "JevMcp.call(")),
    ("jev", "app/src/main/java/ai/antigem/data/agent/agy/AgyChatBackend.kt", ("JevOrchestrator",)),
    ("jarvis-locked", "app/src/main/java/ai/antigem/data/jarvis/JarvisPreferences.kt", ("val allowAgentWhenLocked",)),
    ("jarvis-locked", "app/src/main/java/ai/antigem/data/jarvis/JarvisController.kt", ("allowAgentWhenLocked",)),
    ("jarvis-locked", "app/src/main/java/ai/antigem/data/jarvis/JarvisMcp.kt", ("allowAgentWhenLocked",)),
    ("jarvis-locked", "app/src/main/java/ai/antigem/ui/jarvis/JarvisDisplaySettings.kt", ("allowAgentWhenLocked",)),
    ("jarvis-floating", "app/src/main/java/ai/antigem/ui/jarvis/JarvisFloating.kt", ("SOFT_INPUT_ADJUST_RESIZE",)),
    ("voice-sendtext", "app/src/main/java/ai/antigem/data/voice/AgyVoiceCall.kt", ("fun sendText(", "UserTranscript(")),
    ("voice-sendtext", "app/src/main/java/ai/antigem/ui/voice/AgyVoiceCallUi.kt", ("AgyVoiceCall.sendText(",)),
    ("android-auto", "app/src/main/java/ai/antigem/data/automation/AndroidAutomation.kt", ("android_run_steps", "fun maybeWithTree(", "AutomationNotificationListenerService")),
    ("shizuku-forks", "app/src/main/java/ai/antigem/data/adb/ShizukuShell.kt", ("com.krishna.omnishizuku.permission.API_V23",)),
    ("ux-restart", "app/src/main/java/ai/antigem/ui/settings/connections/ServerControl.kt", ("LocalServerManager.restartServer(",)),
    ("ux-markdown-paths", "app/src/main/java/ai/antigem/ui/components/MarkdownContent.kt", ('"file://"',)),
    ("ux-prompt-search", "app/src/main/java/ai/antigem/data/search/ChatSearchCache.kt", ("fun promptsOf(",)),
    ("web-sync", "app/src/main/java/ai/antigem/ui/websync/WebSyncScreen.kt", ("fun WebSyncScreen()",)),
    ("jev", "app/src/main/java/ai/antigem/data/agent/jev/JevEngine.kt", ("object JevEngine {",)),
    ("jev", "app/src/main/java/ai/antigem/data/agent/jev/JevMcpSeeder.kt", ("object JevMcpSeeder {",)),
    ("jev", "app/src/main/java/ai/antigem/data/agent/jev/JevResult.kt", ("object JevResult {",)),
    ("jev", "app/src/main/java/ai/antigem/data/agent/jev/JevToolSchema.kt", ("object JevToolSchema {",)),
    ("voice-bubble", "app/src/main/java/ai/antigem/ui/voice/AgyVoiceBubble.kt", ("object AgyVoiceBubble",)),
    ("voice-directtask", "app/src/main/java/ai/antigem/data/voice/DirectTaskBridge.kt", ("object DirectTaskBridge",)),
    ("voice-prefs", "app/src/main/java/ai/antigem/data/voice/AgyVoicePreferences.kt", ("object AgyVoicePreferences {",)),
    ("android-auto-listener", "app/src/main/java/ai/antigem/data/automation/AutomationNotificationListenerService.kt", ("class AutomationNotificationListenerService",)),
    ("battery", "app/src/main/java/ai/antigem/data/power/WorkPower.kt", ("PowerOptions(automatic = false, keepDisplay = false)",)),
    ("ux-sidebar-search", "app/src/main/java/ai/antigem/ui/drawer/ChatHistoryDrawer.kt", ("fun startSearch()",)),
    ("ux-jump-direction", "app/src/main/java/ai/antigem/ui/chat/ChatJumpButton.kt", ("lastScrolledBackward", "jumpToTop", "scrollToItem(0)")),
    ("sidebar-groups", "app/src/main/java/ai/antigem/ui/drawer/ChatHistoryDrawer.kt", ("groupByCategory",)),
    ("claude-usage", "app/src/main/java/ai/antigem/data/agent/claude/ClaudeChatBackend.kt", ("showFetchedRateLimits",)),
    ("claude-usage", "app/src/main/java/ai/antigem/ui/chat/ChatViewModel.kt", ("onFreshUsage",)),
]

# Battery-drain fix: things an upstream import must not bring back.
FORBIDDEN = [
    ("app/src/main/java/ai/antigem/data/jarvis/JarvisService.kt", "wakeLock"),
    ("app/src/main/java/ai/antigem/ui/voice/AgyVoiceBubble.kt", "FLAG_KEEP_SCREEN_ON"),
]


def read(root, rel):
    path = os.path.join(root, *rel.split("/"))
    if not os.path.isfile(path):
        return None
    with open(path, encoding="utf-8", errors="replace") as f:
        return f.read()


def main():
    root = sys.argv[1] if len(sys.argv) > 1 else os.path.join(os.path.dirname(os.path.abspath(__file__)), "..")
    failures = []

    for rel, needles in PACKAGE_FILES:
        text = read(root, rel)
        if text is None:
            failures.append(f"{rel}: file missing")
        elif not any(all(n in line for n in needles) for line in text.splitlines()):
            failures.append(f"{rel}: no line containing {needles} (package ID lock broken)")

    for rel in UPDATER_FILES:
        text = read(root, rel)
        if text is None:
            failures.append(f"{rel}: file missing")
            continue
        if FORK_URL not in text:
            failures.append(f"{rel}: fork URL {FORK_URL} not found (updater lock broken)")
        for upstream in UPSTREAM_URLS:
            if upstream in text:
                failures.append(f"{rel}: upstream URL {upstream} found (updater lock broken)")

    for rel, need in MARKER_FILES.items():
        text = read(root, rel)
        if text is None:
            failures.append(f"{rel}: file missing (unshackle marker lost)")
            continue
        have = text.count(MARKER)
        if have < need:
            failures.append(f"{rel}: {have} of {need} '{MARKER}' markers (an upstream import overwrote our unshackle edits)")

    for rel, needles in CROSS_HARNESS_LOCKS:
        text = read(root, rel)
        if text is None:
            failures.append(f"{rel}: file missing (cross-harness nesting lock broken)")
            continue
        for needle in needles:
            if needle not in text:
                failures.append(f"{rel}: missing '{needle}' (cross-harness nesting lock broken)")

    for feature, rel, needles in FEATURE_LOCKS:
        text = read(root, rel)
        if text is None:
            failures.append(f"[{feature}] {rel}: file missing (fork feature lock broken)")
            continue
        for needle in needles:
            if needle not in text:
                failures.append(f"[{feature}] {rel}: missing '{needle}' (fork feature lock broken)")

    for rel, needle in FORBIDDEN:
        text = read(root, rel)
        if text is not None and needle in text:
            failures.append(f"{rel}: found '{needle}' (battery-drain fix lost)")

    # the app message queue was removed from this fork on purpose
    for rel in ("data/agent/queue/MessageQueueManager.kt", "ui/components/AppQueueCard.kt",
                "ui/settings/chat/MessageQueueSettings.kt"):
        if os.path.exists(os.path.join(root, "app/src/main/java/ai/antigem", rel)):
            failures.append(f"{rel} is back: this fork has no app message queue")

    # upstream's update checker reads upstream's feed; the fork keeps its own version.json updater
    if os.path.exists(os.path.join(root, "app/src/main/java/ai/antigem/data/updater/PublishedUpdates.kt")):
        failures.append("PublishedUpdates.kt is back: it updates from upstream (fork updater lost)")

    if failures:
        print("Fork locks FAILED:")
        for failure in failures:
            print(f"  - {failure}")
        return 1
    print("Fork locks OK: package ID, updater URLs, unshackle markers, cross-harness hooks, and fork feature locks intact.")
    return 0


if __name__ == "__main__":
    sys.exit(main())
