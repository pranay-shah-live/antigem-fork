package claude

import (
	"bytes"
	"context"
	"encoding/json"
	"net/http"
	"strings"
	"time"

	"github.com/google/uuid"
)

// The live CLI owns the context. Never start, resume or write a user turn to
// answer a side question. The HTTP caller alone receives its control reply.
const sidePrefix = "antigem_btw_"

type sideQuestion struct {
	id    string
	reply chan string
}

type sideExchange struct {
	Question string `json:"question"`
	Response string `json:"response"`
}

func (m *Manager) sideQuestion(w http.ResponseWriter, r *http.Request, id string) {
	w.Header().Set("Cache-Control", "no-store")
	var body struct {
		ProcessID string         `json:"process_id"`
		Question  string         `json:"question"`
		History   []sideExchange `json:"history"`
	}
	if json.NewDecoder(http.MaxBytesReader(w, r.Body, 256<<10)).Decode(&body) != nil ||
		strings.TrimSpace(body.Question) == "" || len(body.History) > 20 || body.ProcessID == "" {
		http.Error(w, "Invalid side question", http.StatusBadRequest)
		return
	}
	s := m.Existing(id)
	if s == nil {
		http.Error(w, "Claude session unavailable", http.StatusConflict)
		return
	}
	q := &sideQuestion{id: sidePrefix + uuid.NewString(), reply: make(chan string, 1)}
	request := map[string]any{"subtype": "side_question", "question": body.Question}
	if len(body.History) > 0 {
		request["history"] = body.History
	}
	req, _ := json.Marshal(map[string]any{"type": "control_request", "request_id": q.id, "request": request})
	s.mu.Lock()
	if !s.sideSupported || s.cmd == nil || s.processID != body.ProcessID || s.side != nil || s.quietExit {
		s.mu.Unlock()
		http.Error(w, "Side question unavailable or already running", http.StatusConflict)
		return
	}
	n, err := s.stdin.Write(append(req, '\n'))
	if err != nil || n != len(req)+1 {
		s.mu.Unlock()
		http.Error(w, "Could not send side question", http.StatusBadGateway)
		return
	}
	s.side = q
	s.lastActivity = time.Now()
	s.mu.Unlock()

	ctx, cancel := context.WithTimeout(r.Context(), 2*time.Minute)
	defer cancel()
	select {
	case answer := <-q.reply:
		if strings.TrimSpace(answer) == "" {
			http.Error(w, "Claude could not answer the side question", http.StatusBadGateway)
			return
		}
		writeJSON(w, http.StatusOK, map[string]string{"answer": answer})
	case <-ctx.Done():
		s.mu.Lock()
		if s.side == q {
			s.side = nil
			stop, _ := json.Marshal(map[string]string{"type": "control_cancel_request", "request_id": q.id})
			_, _ = s.stdin.Write(append(stop, '\n'))
		}
		s.mu.Unlock()
		http.Error(w, "Side question cancelled", http.StatusGatewayTimeout)
	}
}

// Filter before live snapshots, replay numbering and broadcast, even if the
// caller has gone away. Never consume another control request's response.
func (s *Session) sideLineLocked(line []byte) bool {
	if !bytes.Contains(line, []byte(sidePrefix)) && (s.sideSupported || !bytes.Contains(line, []byte("claude_code_version"))) {
		return false
	}
	var frame struct {
		Type      string `json:"type"`
		Subtype   string `json:"subtype"`
		Version   string `json:"claude_code_version"`
		RequestID string `json:"request_id"`
		Response  struct {
			RequestID string          `json:"request_id"`
			Subtype   string          `json:"subtype"`
			Result    json.RawMessage `json:"response"`
		} `json:"response"`
	}
	if json.Unmarshal(line, &frame) != nil {
		return false
	}
	if frame.Type == "system" && frame.Subtype == "init" && !s.sideSupported && s.cmd != nil {
		// Conservative floor for the SDK control request including history.
		if nativeVersionRe.MatchString(frame.Version) && !versionLess(frame.Version, "2.1.302") {
			s.sideSupported = true
			s.broadcastLocked(stateMessage(s.stateLocked(), "capabilities", nil, ""))
		}
	}
	if frame.Type == "system" && frame.Subtype == "control_request_progress" && strings.HasPrefix(frame.RequestID, sidePrefix) {
		return true
	}
	if frame.Type != "control_response" || !strings.HasPrefix(frame.Response.RequestID, sidePrefix) {
		return false
	}
	if q := s.side; q != nil && frame.Response.RequestID == q.id {
		if frame.Response.Subtype == "success" {
			var result struct {
				Text string `json:"response"`
			}
			if json.Unmarshal(frame.Response.Result, &result) == nil {
				q.reply <- result.Text
			}
		}
		close(q.reply)
		s.side = nil
	}
	return true
}
