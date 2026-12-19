# AGY Voice Call Architecture

Verified from source inspection (`AgyVoiceCall.kt`, `AgyVoicePreferences.kt`, `AgyVoiceChats.kt`, `AgyVoicePreview.kt`, `AgyVoiceDiagnostics.kt`, `Voice.proto`, `AgyChatBackend.kt`) and a live test call logged on 2026-12-19 (`cli.log`, `rap.go:2066`).

## High-Level Overview

AGY Voice Call does not run on the Android device. The app acts as a thin WebSocket client connected to the **Antigravity (`agy` 1.5+) hub**, which proxies the session to Google's closed-source **`JetskiRemoteAgentProxyService.StreamVoice`** backend.

```mermaid
flowchart LR
    App["Android App (AgyVoiceCall.kt)"] -- "WS /voice/ws (jetski-voice-proto)" --> Hub["agy hub (rap.go :1239)"]
    Hub -- "StreamVoice RPC" --> Talker["Google Live Talker (jetski_voice_talker / Gemini Live)"]
    Talker -- "Simple chat / barge-in" --> Hub
    Talker -- "voice_handoff (transcript + raw audio)" --> Cascade["SEND_USER_CASCADE_MESSAGE"]
    Cascade --> Model["Selected plan_model (streamGenerateContent + MCP tools)"]
    Model -- "Reply text" --> Talker
```

## Key Source Files

| File | Role |
| --- | --- |
| `app/src/main/java/ai/antigem/data/voice/AgyVoiceCall.kt` | WebSocket client, 16 kHz mic capture, 48 kHz playback, reconnects, call state, `sendText()` fork hook |
| `app/src/main/java/ai/antigem/data/voice/AgyVoicePreferences.kt` | Persists `voice`, `language`, `speed`, `speaker`, `captions` in Android `SharedPreferences` |
| `app/src/main/java/ai/antigem/data/voice/AgyVoiceChats.kt` | Fetches saved call transcripts (`GET /voice/chats?conversation_id=...`) |
| `app/src/main/java/ai/antigem/data/voice/AgyVoicePreview.kt` | Builds `agyHubHeaders()` and caches voice sample MP3s from `/voices/<name>_<1..3>.mp3` |
| `app/src/main/java/ai/antigem/data/voice/AgyVoiceDiagnostics.kt` | Collects call failure diagnostics and queries bridge `/api/agy/hub/diag?voice=25` |
| `app/src/main/java/ai/antigem/data/agent/agy/AgyChatBackend.kt` | `prepareVoiceCall()` and `planModelNumber()` (resolves chat model to `exa.language_server_pb.Model`) |
| `app/src/main/proto/Voice.proto` | Binary protobuf definitions (`VoiceClientMessage`, `VoiceServerMessage`) |

## Hub Endpoints

- `GET /voice/health`: Readiness check before dialing (`200` ready, `404` unsupported/older `agy`, `503` warming up).
- `WS /voice/ws`: Live call stream.
  - Subprotocol: `jetski-voice-proto`
  - Query params: `conversation_id`, `plan_model`, `sample_rate=16000`, `voice`
  - Headers: `Accept-Language` (from `AgyVoicePreferences.acceptLanguage()`), plus hub CSRF/edge headers via `agyHubHeaders()`
  - Local chats only: cloud chats return HTTP `404`.
- `GET /voice/chats?conversation_id=...`: Returns saved call records containing `ROLE_USER`, `ROLE_VOICE`, and `ROLE_HANDOFF` lines.
- `GET /voices/<name>_<1..3>.mp3`: Voice preview audio samples cached locally in `cacheDir/agy_voices`.

## Wire Protocol & Audio Pipeline

Every WebSocket frame is a binary protobuf message from `exa.remote_agent_proxy_pb` (`Voice.proto`):

- **Uplink (`VoiceClientMessage`):**
  - `mic_audio`: 16 kHz, 16-bit little-endian mono PCM in 40 ms chunks (640 samples). Uses `VOICE_COMMUNICATION` with AEC and NS enabled, AGC disabled.
  - `settings_update`: `plan_model` (`exa.language_server_pb.Model`) and `playback_speed` (`0.75` to `2.0`).
  - `user_transcript`: Typed commands (`is_final = true`). In this fork, `AgyVoiceCall.sendText()` also forwards typed text directly to `ChatViewModel.sendMessage()`.
- **Downlink (`VoiceServerMessage`):**
  - `voice_audio`: 24 kHz, 16-bit mono PCM (upsampled 2x to 48 kHz for `voip_rx` playback).
  - `clear_audio`: Barge-in cutoff signal when the user interrupts.
  - `user_speech` / `voice_transcript`: Live captions with `seq` and `interim` flags.
  - `status`: `STARTING`, `LISTENING`, `RETRYING`, `STOPPING`, `FAILED` (with `FailureReason` including `THROTTLED`, `ACCESS_DENIED`, `CONVERSATION_GONE`, etc.).
  - `event`: Telemetry events (`VoiceEvent`).

## Two-Stage Execution Model

1. **Live Talker (`jetski_voice_talker` / Gemini Live):**
   - Handles fast conversational turns, VAD (`SPEECH_STARTED` / `SPEECH_ENDED` via `mic_rms`), barge-in (`threshold_rms: 500.0`), and speech output.
   - Seeded with recent chat history on connect (`seed_turns`).
   - Language follows the spoken input in practice; simple replies stay inside the talker with zero handoff to the chat model.
2. **Cascade Handoff (`voice_handoff` -> `SEND_USER_CASCADE_MESSAGE`):**
   - Triggered when the user asks for real work, lookups, or tool calls.
   - Injects the user's transcript **plus raw audio clips** (`media_count`, `saved_media_count`) directly into the chat cascade.
   - Runs the selected `plan_model` via `streamGenerateContent` and MCP tools (e.g., `android_torch`).
   - Returns the reply to the talker to speak aloud.

## Settings Storage & Behavior

- All voice preferences (`voice`, `language`, `speed`, `speaker`, `captions`) are stored on the Android device in `SharedPreferences` (`AgyVoicePreferences.kt`), not on the hub.
- `voice` and `language` are fixed per WebSocket session. Changing either reconnects `/voice/ws`, and the hub seeds the new session with the current chat history (`seed_turns`).
- `playback_speed` and `plan_model` are updated live over the open WebSocket via `settings_update`.
- **Observability gap:** `agy`'s `cli.log` only logs session lifecycle events (`voice_session_start`, `voice_activity`, `voice_barge_in`, `voice_handoff`, `voice_session_end`). It does **not** log `Accept-Language` or `settings_update` (`playback_speed`) values.

## Live Test Measurements (2026-12-19)

Captured from `/home/antigem/.gemini/antigravity-cli/cli.log` (`rap.go:2066`):

- **Session start (`Fola`):** `318 ms` (`create_ms: 235`, `history_ms: 81`, `seed_turns: 8`)
- **Voice switch (`Fola` -> `Cleo`):** clean close (`ws_close_code: 1000`), restarted in `291 ms` (`seed_turns: 16`)
- **Speech-to-speech TTFA (`Fola` session, 192 s, 4 handoffs):** median `884 ms`, p95 `1,132 ms`
- **Barge-in cutoff:** `played_ms: 745`, `sent_ms: 1169`, `threshold_rms: 500.0`
- **Cascade handoff injection (`SEND_USER_CASCADE_MESSAGE`):** `12 to 14 ms` (with `save_media_latency_ms: 6`)
- **End-to-end handoff latencies:**
  - Explanation query (1177 chars): `12.3 s`
  - Flashlight ON (`android_torch`, 22 chars): `18.7 s`
  - Flashlight OFF (`android_torch`, 23 chars): `11.9 s`

## Quota & Billing

- Voice Mode uses **Gemini Live** integration under your **Google Antigravity** plan quota (Free, Google AI Pro, Ultra, or Workspace Team), with rolling 5-hour and weekly rate limits shared with text-based agent workflows.
- Remaining usage can be checked in the Antigravity CLI via `/usage` or `agy usage`.
- From the hub logs, there are no per-call token counts or quota deductions reported for the live voice session itself; only rate-limit and access outcomes (`THROTTLED`, `ACCESS_DENIED`, `throttles: 0`) appear.
- Linking a personal Gemini API key in Antigravity settings shifts billing to direct Gemini Developer API pricing.
