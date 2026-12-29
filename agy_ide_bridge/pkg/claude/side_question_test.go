package claude

import (
	"context"
	"encoding/json"
	"fmt"
	"net/http"
	"net/http/httptest"
	"strings"
	"testing"
	"time"
)

type sideSink chan string

func (c sideSink) Write(line []byte) (int, error) {
	c <- string(line)
	return len(line), nil
}
func (c sideSink) Close() error { return nil }

func (c sideSink) read(t *testing.T) (string, string, string) {
	t.Helper()
	select {
	case raw := <-c:
		var msg struct {
			Type      string
			RequestID string `json:"request_id"`
			Request   struct{ Subtype string }
		}
		if json.Unmarshal([]byte(raw), &msg) != nil {
			t.Fatal("bad control frame")
		}
		return msg.Type, msg.RequestID, msg.Request.Subtype
	case <-time.After(2 * time.Second):
		t.Fatal("no control frame")
		return "", "", ""
	}
}

func TestSideQuestionPrivateDuringLiveTurn(t *testing.T) {
	for _, stop := range []bool{false, true} {
		t.Run(fmt.Sprintf("cancel=%v", stop), func(t *testing.T) {
			s := liveSession(t)
			sendLine(t, s, firstPrompt)
			s.appendLine([]byte(`{"type":"system","subtype":"init","claude_code_version":"2.1.322"}`), 0)
			before := s.State()
			sink := make(sideSink, 2)
			s.stdin = sink
			ctx, cancel := context.WithCancel(context.Background())
			defer cancel()
			request := httptest.NewRequest(http.MethodPost, "/api/claude/sessions/"+s.ID+"/side-question",
				strings.NewReader(`{"process_id":"`+before.ProcessID+`","question":"Why?"}`)).WithContext(ctx)
			out := httptest.NewRecorder()
			done := make(chan struct{})
			go func() {
				defer close(done)
				s.mgr.ServeHTTP(out, request)
			}()
			typ, id, sub := sink.read(t)
			if typ != "control_request" || sub != "side_question" || id == "" {
				t.Fatal("expected a native side question")
			}
			s.appendLine([]byte(`{"type":"system","subtype":"control_request_progress","request_id":"`+id+`"}`), 0)
			if stop {
				cancel()
				if typ, target, _ := sink.read(t); typ != "control_cancel_request" || target != id {
					t.Fatal("cancel must address only the side question")
				}
			}
			s.appendLine([]byte(`{"type":"control_response","response":{"request_id":"`+id+`","subtype":"success","response":{"response":"private"}}}`), 0)
			select {
			case <-done:
			case <-time.After(2 * time.Second):
				t.Fatal("side question did not finish")
			}
			if stop && out.Code != http.StatusGatewayTimeout || !stop && (out.Code != http.StatusOK || !strings.Contains(out.Body.String(), "private")) {
				t.Fatalf("unexpected side reply %d", out.Code)
			}
			if after := s.State(); after != before || !after.Busy {
				t.Fatal("side traffic changed the main session or its replay cursor")
			}
			s.appendLine([]byte(`{"type":"control_response","response":{"request_id":"app_normal","subtype":"success"}}`), 0)
			if s.State().NextSeq != before.NextSeq+1 {
				t.Fatal("unrelated control response lost")
			}
		})
	}
}

func TestSideQuestionRequiresCapableLiveOwner(t *testing.T) {
	s := liveSession(t)
	sink := make(sideSink, 2)
	s.stdin = sink
	deny := func(process string) {
		t.Helper()
		out := httptest.NewRecorder()
		s.mgr.ServeHTTP(out, httptest.NewRequest(http.MethodPost, "/api/claude/sessions/"+s.ID+"/side-question",
			strings.NewReader(`{"process_id":"`+process+`","question":"Why?"}`)))
		if out.Code != http.StatusConflict || len(sink) != 0 {
			t.Fatal("unsupported side request reached the CLI")
		}
	}
	s.appendLine([]byte(`{"type":"system","subtype":"init","claude_code_version":"2.1.1"}`), 0)
	deny(s.State().ProcessID)
	s.appendLine([]byte(`{"type":"system","subtype":"init","claude_code_version":"2.1.322"}`), 0)
	deny("stale")
}
