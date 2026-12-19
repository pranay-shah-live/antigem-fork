# Voice Readback Fix Tracker (2026-12-19, second pass)

Tracking document for the multi-harness voice readback work.

**Author of every change in this document: SubQ Savant 1.4 Free ("Savant"), an AI agent.**
The git commits carry the human git identity (Pranay Shah), so this document is the record of which agent actually wrote them. The first-pass design and its bugs, and the second-pass fixes, are all Savant's work.

Commits on `merge-test`, oldest first:
1. `91a92738` "feat(voice): push-triggered readback with correlated relay and voice prompt shaping".
2. `78014bce` "fix(voice): reliable readback with exact correlation and a buffered audio gate".
3. `fca558b5` "fix(voice): gate on the matching readback utterance".
4. `fdf67c35` "fix(voice): keep the shadow context on a reused voice chat".
5. `b6141a5f` "fix(voice): open the readback window on the marker".
6. `51616b41` "fix(voice): stop muting the voice agent in bridge mode".
7. The commit that adds the seventh-pass section below, "fix(voice): disable the voice agent's progress narration".

The first pass failed on device. The second pass was tested live on the new APK and one more gate bug was found (third pass).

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

## Third pass: live test on the new APK

Tested live on the phone (Codex chat "Greet the user", typed task "How much battery do I have left?"). Item 3 of the gate design is now verified: the hub does send `audio_timing` and its seqs line up with `voice_transcript` seqs.

What the log showed:

- Summary extraction, token correlation and hook injection worked: `readback written (26 chars)`, `readback turn pushed`, marker found.
- The voice agent first said a preamble in seq 2 ("I see the readback is ready and will take a look"), and the gate opened on it. It closed at 00:28:16.068, one tick before the real readback started in seq 3 at 00:28:16.139, so the readback was muted.
- The Jev trivia answer was cut too: the gate opened after the answer's audio had already played.

Fixes in the third commit (Savant):

| File | Change |
|---|---|
| `AgyVoiceCall.kt` | Agent audio is buffered tagged with its utterance seq from `audio_timing` (transcript seq also advances it). `openBridgeAudioFromSeq()` plays only the matching utterance's audio; `currentAudioSeq()` lets the gate close when the next utterance starts. |
| `HarnessVoiceBridge.kt` | The gate opens only when the agent transcript matches the expected readback (word overlap, so "sixty-six percent" matches "66%"), stays open through pauses, and closes on the next utterance or 1.5 s of silence. Trivia answers are buffered during the Jev decision and replayed from their first word. |
| `HarnessVoiceBridgeSummaryTest.kt` | Tests for the matcher (spelled-out numbers match, a preamble does not). |

Pending: install this build and repeat the same call. Expected log: `gate open on readback (seq N)` where seq N is the utterance carrying the battery answer, then `gate closed` after it plays.

## Fourth pass: readback skipped on a reused shadow

Live test on `fca558b5` (OpenCode, chat `ses_d702`) logged `readback skipped (no shadow context)` after every harness reply, so no readback was ever attempted.

Cause (Savant): `prepareShadowVoiceCall()` called `HarnessVoiceBridge.setShadowContext()` only on the branch that creates a new shadow. When the shadow mapping was reused, the context stayed null after `attach()`/`detach()`, and `observeCompletion` skipped every readback.

Fix in the fourth commit (Savant): set the shadow context on the reuse branch too, so every call, new or reused, hands the shadow to the bridge.

Pending: install and repeat the call. Expected Call log: `readback written (N chars)`, `readback turn pushed`, `gate open on readback (seq N)`, `gate closed`.

## Fifth pass: independent review, and dropping the precision gate

An independent sub-agent reviewed the whole design from scratch (fresh context, same docs, code and protocol). Its verdict, which I accept: the routing and readback idea is sound, but the mute gate built on text matching is leaky, and each fix added another unverified assumption about hub ordering. The `ef25ac8a` shape worked because it opened a plain audio window instead of trying to identify the utterance.

It also found remaining bugs, all confirmed by me in the code:

- The matcher looked at the last agent line without requiring it to be newer than the gate arm, so an earlier answer sharing words could match first.
- Audio was tagged with the latest `audio_timing` seq, assuming timing arrives before its audio; unverified.
- The gate closed when the seq advanced, assuming timing is emitted at the start of the next utterance; unverified.
- `lastSpokenMessageId` was set before the shadow-context check, so a skipped reply could never be retried.
- Gate state (`armed`, window, buffer) was global and could survive into the next call.

What the fifth commit changes (Savant):

| File | Change |
|---|---|
| `HarnessVoiceBridge.kt` | The gate opens as soon as `speaking-<token>.txt` appears, for a 30 s window, and closes on window end, a new readback, or a new utterance. No text-matching open, no seq-based close. Matching is kept only for the echo guard. `lastSpokenMessageId` is set only after a readback is actually handled. |
| `AgyVoiceCall.kt` | Buffer is plain audio again (seq tagging removed). Gate state is reset when a call starts. |
| `HarnessVoiceBridgeSummaryTest.kt` | Unchanged matcher tests (echo guard). |

On the "switch off the talker's brain" question, the review found the real protocol has a `Setup` field with `persona_instructions` that the app never sends, but the talker's own template treats persona as subordinate context and tells it to answer small talk itself. There is no settings switch. `GetVoiceCallDebug` would expose the talker's system instruction for inspection; the app has no wrapper for it yet.

Verification this time: `:app:compileDebugKotlin` and the new unit tests were run locally on the VM (Go bridge task excluded, no Go toolchain) and passed, then CI built the APK.

Pending: install and repeat the call. Expected Call log: `readback written`, `readback turn pushed`, `gate open (readback window)`, then the summary heard.

## Sixth pass: the mute gate is gone

The window build (`b6141a5f`) was tested live. It confirmed the last structural problem: arming before the push buffered the voice agent's own pre-marker answer, and opening the window replayed that answer late, after the harness reply, out of order. The gate kept turning one ordered stream into a jumbled one.

Your requirement was explicit: it may answer on its own first, but the harness answer must also be spoken. So the sixth commit removes the mute entirely instead of tuning it again.

What the sixth commit changes (Savant):

| File | Change |
|---|---|
| `AgyVoiceCall.kt` | Bridge-mode audio is played like native audio. The gate, its buffer, its window and `stopSpeaking()` are deleted. |
| `HarnessVoiceBridge.kt` | The gate polling, marker wait, arm/open/close calls and seq bookkeeping are deleted. A finished reply writes `reply-<token>.json` and pushes the readback turn. Matching stays only for the echo guard. |
| `hook.py` | No longer writes `speaking-<token>.txt` (nothing reads it). Token correlation, no blocking, no answering real turns, 30 min expiry stay. |

What remains of the bridge: exact token correlation, reasoning-free summary extraction, the shadow-context handoff, Jev routing, the echo guard, and the readback push. The voice agent speaks its own answers and the injected readback in natural order.

## Seventh pass: turn off the voice agent's progress narration

With the mute gone the readback works, but the voice agent talks too much before the real answer.

The hub binary contains the real `VoiceClientMessage` descriptor, including a `Setup` message the app never sent. Recovered field numbers: `cascade_id = 1`, `voice = 2`, `sample_rate_hertz = 3`, `plan_model = 4`, `playback_speed = 5`, `sends_user_transcript = 6`, `backend = 10`, `variant = 11`, `speak_progress = 12`, `asr_hints = 13`, `drop = 14`, `call_id = 15`, `hosted_on_proxy = 16`, `agent_name = 20`, `persona_instructions = 21`, `business_hybrid = 22`.

Change in the seventh commit (Savant): `Voice.proto` declares the subset of `Setup` we use (`cascade_id`, `voice`, `sample_rate_hertz`, `speak_progress`), and `AgyVoiceCall` sends it as the first message on connect with `speak_progress = false`.

Risk: the hub may treat unset `Setup` fields as defaults instead of keeping the URL values. If the next call misbehaves (wrong voice, no model, no audio), revert this commit alone.

## Rollback

1. Revert the narration change only: `git revert HEAD` on `merge-test` and push.
2. Revert the mute removal too: `git revert --no-edit HEAD 51616b41`.
3. Revert everything back to the `ef25ac8a` behavior: `git revert --no-edit HEAD 51616b41 b6141a5f fdf67c35 fca558b5 78014bce 91a92738`.
4. Reinstall the previous `vF2.1.0-debug` APK if needed (same signing key). No data migration is involved, so app data survives.

The instructions above assume no later commits on `merge-test`; run `git log --oneline` and revert by hash if there are.

## Deferred

- Saving the Call log to disk on call end.
- Separate AGY hub reachability check in `onStartVoiceCall`.
- In-call harness or model selector.
- `VoiceCallLauncher` beyond AGY.
- Serializing queued readback pushes: if two replies finish while one is still speaking, the hub may process the pushes out of order. Newest-wins keeps it safe, not perfect.
