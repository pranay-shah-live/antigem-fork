# Voice Readback Fix Tracker (2026-12-19, second pass)

Tracking document for the multi-harness voice readback work.

**Author of every change in this document: SubQ Savant 1.4 Free ("Savant"), an AI agent.**
The git commits carry the human git identity (Pranay Shah), so this document is the record of which agent actually wrote them. The first-pass design and its bugs, and the second-pass fixes, are all Savant's work.

Two commits on `merge-test`:
1. `91a92738` "feat(voice): push-triggered readback with correlated relay and voice prompt shaping".
2. The commit that adds this section, "fix(voice): reliable readback with exact correlation and a buffered audio gate", directly on top of `91a92738`.

The first pass failed on device. The fixes below were made from the Codex and OpenCode call logs and their exported chats.

## What went wrong in the first pass

All five causes were introduced by Savant in the first pass.

| Symptom | Cause |
|---|---|
| OpenCode read back reasoning text (134 and 100 chars) | Summary extraction looked for `<voice>` before stripping thoughts and details, so it started inside the reasoning text, which mentions the tag. The thought regex also missed `<!-- thought -->` (space before `-->`). |
| Codex readback never heard | The gate closed on the playback tail of the previous answer. `closeBridgeAudio()` did not clear the player, and the gate closed when `agentSpeaking` went true then false for the earlier speech (00:07 open, 00:08 close, readback at 00:09 muted). |
| Battery answer spoken after the user asked about January | The relay was not correlated. The hook compared `lastUserInput` (the push trigger) with the record's harness prompt, never matched, and spoke the newest record. It also deleted all pending records. |
| Two readbacks fought over one gate and one marker | One `gatePollJob`, one `speaking-<shadowId>.txt`, 2 s marker tolerance. |
| Call felt dead, every fragment became a task | The Jev task/trivia split had been removed, so Gemini's normal conversation was muted and "Hi"/"January" went to a harness. |

## What this commit changes

Every row is Savant's change.

| File | Change |
|---|---|
| `app/src/main/java/ai/antigem/data/voice/HarnessVoiceBridge.kt` | Stops reasoning and details before extracting `<voice>`. Exact token per readback (`reply-<token>.json`, push trigger carries it, marker `speaking-<token>.txt`). Gate armed before the push: clears the previous answer, buffers the readback, opens once quiet, closes after its audio. One readback at a time, newest wins, a new utterance cancels the pending one. Echo guard. Jev task/trivia split restored. |
| `app/src/main/assets/voice-bridge/hook.py` | Consumes only the record named by the token in `lastUserInput`, never blocks, never answers a real user turn, never deletes another readback's record, expires old records and markers after 30 min. |
| `app/src/main/java/ai/antigem/data/voice/AgyVoiceCall.kt` | `armBridgeAudio()` / buffered `openBridgeAudio()` / `closeBridgeAudio()`. Muted agent audio is buffered while armed instead of dropped. `clear_audio` closes the gate. Teardown closes the gate. Denoising (`DFN`) diagnostics go to logcat only and no longer appear in the Call log. |
| `app/src/main/java/ai/antigem/data/agent/agy/AgyChatBackend.kt` | `VOICE_BRIDGE_HOOK_VERSION = 5`, so the new hook is redeployed. |
| `app/src/test/java/ai/antigem/data/voice/HarnessVoiceBridgeSummaryTest.kt` | Summary extraction tests: reasoning mentioning `<voice>`, thoughts without a voice block, unclosed tag, code-only reply, cap. |

## Behavior now

- Every utterance is classified by Jev. Trivia stays on the voice agent (gate opened for its answer). Tasks go to the harness.
- The harness prompt carries the voice directive and ends with a `<voice>` block.
- On completion the phone writes `reply-<token>.json`, arms the gate, pushes `[voice-bridge] readback ready <token>` into the shadow chat, and waits for `speaking-<token>.txt`.
- The hook injects the summary verbatim for exactly that token. Nothing else in the shadow chat is answered by the relay.
- The gate plays only the armed readback: the previous answer's tail is dropped, the readback's first words are buffered, and the gate closes after it plays.
- A new utterance cancels a waiting or playing readback. "Read that again" replays the last summary.

## Test checklist (new APK)

Call start
- [ ] Headphone button visible in Codex and OpenCode chats.
- [ ] Call connects; Call log shows `Bridge target: CODEX (chat ...)`.
- [ ] No `DFN:` lines in the Call log.

Task
- [ ] Spoken task plays the ack chime and logs `Bridge -> CODEX: "..."`.
- [ ] The prompt appears in the harness chat with the voice directive.
- [ ] Trivia ("what is 2 + 2") logs `Bridge (Jev): kept on Gemini` and is answered by Cleo without a harness call.

Readback
- [ ] On completion: `readback written (N chars)`, `readback turn pushed`, then `gate open (readback started)`.
- [ ] Cleo speaks exactly the `<voice>` text, never reasoning.
- [ ] `gate closed` only after the readback was heard.
- [ ] Codex: the first readback is heard even right after Cleo's greeting answer.

Interaction
- [ ] Barge-in stops the readback; "read that again" replays it.
- [ ] Two quick replies: only the newest is spoken.
- [ ] OpenCode: battery answer is read for the battery question, January's answer for January.
- [ ] Deleting the harness chat leaves no reusable shadow mapping.

## Rollback

1. Revert this fix only: `git revert HEAD` on `merge-test` and push (keeps the `91a92738` push design).
2. Revert both passes, back to the `ef25ac8a` behavior: `git revert --no-edit HEAD 91a92738` on `merge-test` and push (reverts this commit first, then the push design).
3. Reinstall the previous `vF2.1.0-debug` APK if needed (same signing key). No data migration is involved, so app data survives.

The instructions above assume no later commits on `merge-test`; run `git log --oneline` and revert the two commits by hash if there are.

## Deferred

- Saving the Call log to disk on call end.
- Separate AGY hub reachability check in `onStartVoiceCall`.
- In-call harness or model selector.
- `VoiceCallLauncher` beyond AGY.
- Serializing queued readback pushes: if two replies finish while one is still speaking, the hub may process the pushes out of order. Newest-wins keeps it safe, not perfect.
