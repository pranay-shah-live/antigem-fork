import glob
import json
import os
import sys
import time

# PreInvocation relay for the multi-harness voice bridge.
# The phone writes one JSON record per finished harness reply named
# reply-<token>.json into ~/.antigem/voice-bridge-ws/ and pushes a turn whose
# text ends with that token. This hook hands exactly that record back to the
# shadow AGY chat as a verbatim system message. It never blocks the voice turn,
# never answers a real user turn, and never consumes another readback's record.

d = json.load(sys.stdin)
inv = int(d.get("invocationNum", 0))
cid = str(d.get("conversationId", "")).strip()
lui = str(d.get("lastUserInput", ""))
base = os.path.join(os.path.expanduser("~"), ".antigem", "voice-bridge-ws")
out = {"terminationBehavior": "terminate"}

# Only the readback push carries a token: a real user turn must never be answered by the relay.
token = ""
marker = "readback ready"
at = lui.lower().rfind(marker)
if at >= 0:
    parts = lui[at + len(marker):].strip().split()
    if parts:
        token = "".join(c for c in parts[0] if c.isalnum())

# Drop records nobody will ever read (a failed push, or a call that ended) and old markers.
now = time.time()
for pattern in ("reply-*.json", "speaking-*.txt"):
    for p in glob.glob(os.path.join(base, pattern)):
        try:
            if now - os.path.getmtime(p) > 1800:
                os.unlink(p)
        except Exception:
            pass

if inv == 0 and cid and token:
    p = os.path.join(base, "reply-" + token + ".json")
    try:
        with open(p, encoding="utf-8") as f:
            o = json.load(f)
    except Exception:
        o = None
    if o and o.get("cascade") == cid:
        try:
            os.unlink(p)
        except Exception:
            pass
        txt = str(o.get("summary", "")).strip()
        if txt:
            try:
                with open(os.path.join(base, "speaking-" + token + ".txt"), "w", encoding="utf-8") as f:
                    f.write(str(o.get("ts", "")))
            except Exception:
                pass
            out = {"injectSteps": [{"systemMessage": {"systemMessage":
                "The latest user message is an internal trigger, ignore it. "
                "Reply with ONLY the following text verbatim, no extra words, no tools:\n" + txt}}]}

print(json.dumps(out))
