package mcprelay

import (
	"io"
	"net"
	"net/http"
	"net/http/httptest"
	"path/filepath"
	"strconv"
	"strings"
	"testing"
)

func post(t *testing.T, url, key, body string) (int, string) {
	t.Helper()
	req, _ := http.NewRequest(http.MethodPost, url, strings.NewReader(body))
	req.Header.Set("X-Device-Id", key)
	res, err := http.DefaultClient.Do(req)
	if err != nil {
		t.Fatal(err)
	}
	defer res.Body.Close()
	out, _ := io.ReadAll(res.Body)
	return res.StatusCode, string(out)
}

func TestRelaySurvivesPhoneLoss(t *testing.T) {
	phone := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		_, _ = io.WriteString(w, `{"jsonrpc":"2.0","id":1,"result":{"tools":["torch"]}}`)
	}))
	_, p, _ := net.SplitHostPort(phone.Listener.Addr().String())
	port, _ := strconv.Atoi(p)
	cache := filepath.Join(t.TempDir(), "cache.json")
	front := httptest.NewServer(newRelay(port, cache))
	defer front.Close()

	list := `{"jsonrpc":"2.0","id":7,"method":"tools/list"}`
	if code, out := post(t, front.URL+"/android", "k", list); code != 200 || !strings.Contains(out, "torch") {
		t.Fatalf("online: %d %s", code, out)
	}
	phone.Close()

	// a restarted relay still has the list, under the caller's own request id
	again := httptest.NewServer(newRelay(port, cache))
	defer again.Close()
	if code, out := post(t, again.URL+"/android", "k", list); code != 200 || !strings.Contains(out, `"id":7`) || !strings.Contains(out, "torch") {
		t.Fatalf("offline list: %d %s", code, out)
	}
	if code, _ := post(t, again.URL+"/android", "other", list); code != 503 {
		t.Fatalf("another key got the saved list: %d", code)
	}
	if _, out := post(t, again.URL+"/android", "k", `{"jsonrpc":"2.0","id":8,"method":"tools/call"}`); !strings.Contains(out, `"isError":true`) {
		t.Fatalf("offline call: %s", out)
	}
	if code, _ := post(t, again.URL+"/android", "k", `{"jsonrpc":"2.0","method":"notifications/initialized"}`); code != 202 {
		t.Fatalf("notification: %d", code)
	}
	if code, _ := post(t, again.URL+"/api/device/exec", "k", ""); code != 502 {
		t.Fatalf("exec offline: %d", code)
	}
}
