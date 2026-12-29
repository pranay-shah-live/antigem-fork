package codex

import (
	"encoding/json"
	"testing"
	"time"
)

func TestOnlyTemporaryForkUsesSidePanel(t *testing.T) {
	m := &Manager{threads: make(map[string]time.Time)}
	m.trackResult("thread/fork", json.RawMessage(`{"thread":{"id":"normal","ephemeral":false}}`))
	m.trackResult("thread/start", json.RawMessage(`{"thread":{"id":"title","ephemeral":true}}`))
	m.trackResult("thread/fork", json.RawMessage(`{"thread":{"id":"side","ephemeral":true}}`))
	if len(m.sideThreads) != 1 || !m.sideThreads["side"] || !m.subscribed("side") {
		t.Fatal("only an ephemeral fork should be routed to the side panel")
	}
	m.onNotification(&process{}, wireMessage{Method: "thread/closed", Params: json.RawMessage(`{"threadId":"side"}`)}, []byte("{}"))
	if m.sideThreads["side"] || m.subscribed("side") {
		t.Fatal("closed child still registered")
	}
}
