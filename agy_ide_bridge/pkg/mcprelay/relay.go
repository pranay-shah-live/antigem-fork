// Package mcprelay keeps the phone's MCP address alive on a remote server. Agents talk to the relay; the relay
// passes each request on to the app through the SSH reverse forward. While the phone is away, the saved
// initialize / tool list answers still load and a tool call fails with a plain message, so no agent marks the server
// as dead. Nothing polls: the relay only works when a request arrives.
package mcprelay

import (
	"bytes"
	"context"
	"crypto/sha256"
	"encoding/hex"
	"encoding/json"
	"fmt"
	"io"
	"net"
	"net/http"
	"net/http/httputil"
	"net/url"
	"os"
	"path/filepath"
	"strconv"
	"strings"
	"sync"
	"time"
)

// ProbePath answers with Marker and the port the app must forward to.
const (
	ProbePath = "/.antigem-mcp-relay"
	Marker    = "antigem-mcp-relay"
)

const (
	maxBody     = 32 << 20
	listTimeout = 4 * time.Second
)

var cacheable = map[string]bool{
	"initialize": true, "tools/list": true, "prompts/list": true,
	"resources/list": true, "resources/templates/list": true,
}

type relay struct {
	upstream  string
	port      int
	cacheFile string
	client    *http.Client
	proxy     *httputil.ReverseProxy

	mu    sync.Mutex
	cache map[string]json.RawMessage
}

// Start listens on loopback as told by spec ("listenPort:phonePort").
func Start(spec, cacheFile string) (io.Closer, error) {
	a, b, _ := strings.Cut(spec, ":")
	listen, err1 := strconv.Atoi(a)
	up, err2 := strconv.Atoi(b)
	if err1 != nil || err2 != nil || listen == up || listen <= 0 || up <= 0 {
		return nil, fmt.Errorf("bad MCP relay ports %q", spec)
	}
	l, err := net.Listen("tcp", net.JoinHostPort("127.0.0.1", a))
	if err != nil {
		return nil, err
	}
	srv := &http.Server{Handler: newRelay(up, cacheFile), ReadHeaderTimeout: 30 * time.Second}
	go func() { _ = srv.Serve(l) }()
	return srv, nil
}

func newRelay(port int, cacheFile string) *relay {
	host := net.JoinHostPort("127.0.0.1", strconv.Itoa(port))
	// a fresh connection per request: one opened before a network change is dead
	tr := &http.Transport{DisableKeepAlives: true, DisableCompression: true,
		DialContext: (&net.Dialer{Timeout: listTimeout}).DialContext}
	rl := &relay{upstream: "http://" + host, port: port, cacheFile: cacheFile,
		client: &http.Client{Transport: tr}, cache: map[string]json.RawMessage{}}
	target := &url.URL{Scheme: "http", Host: host}
	rl.proxy = &httputil.ReverseProxy{
		Transport:     tr,
		FlushInterval: -1,
		Rewrite: func(pr *httputil.ProxyRequest) {
			pr.SetURL(target)
			pr.Out.Host = pr.In.Host
		},
		ErrorHandler: func(w http.ResponseWriter, _ *http.Request, _ error) {
			http.Error(w, "Phone unreachable", http.StatusBadGateway)
		},
	}
	if data, err := os.ReadFile(cacheFile); err == nil {
		_ = json.Unmarshal(data, &rl.cache)
		if rl.cache == nil {
			rl.cache = map[string]json.RawMessage{}
		}
	}
	return rl
}

type rpc struct {
	ID     json.RawMessage `json:"id,omitempty"`
	Method string          `json:"method"`
	Params json.RawMessage `json:"params,omitempty"`
}

func (rl *relay) ServeHTTP(w http.ResponseWriter, r *http.Request) {
	if r.URL.Path == ProbePath {
		fmt.Fprintf(w, "%s %d", Marker, rl.port)
		return
	}
	// everything that is not an MCP message (device exec, browser and terminal REST) streams straight through
	if r.Method != http.MethodPost || strings.HasPrefix(r.URL.Path, "/api/") {
		rl.proxy.ServeHTTP(w, r)
		return
	}
	body, err := io.ReadAll(http.MaxBytesReader(w, r.Body, maxBody))
	if err != nil {
		http.Error(w, "Request too large", http.StatusRequestEntityTooLarge)
		return
	}
	var msg rpc
	_ = json.Unmarshal(body, &msg) // a batch stays empty here and is only passed on

	ctx := r.Context()
	if cacheable[msg.Method] || msg.Method == "ping" {
		var cancel context.CancelFunc
		ctx, cancel = context.WithTimeout(ctx, listTimeout)
		defer cancel()
	}
	status, header, reply, err := rl.forward(ctx, r, body)
	if err != nil {
		rl.offline(w, r, msg)
		return
	}
	if status == http.StatusOK && cacheable[msg.Method] {
		rl.remember(key(r, msg), reply)
	}
	for _, h := range []string{"Content-Type", "Mcp-Session-Id", "Allow"} {
		if v := header.Get(h); v != "" {
			w.Header().Set(h, v)
		}
	}
	w.WriteHeader(status)
	_, _ = w.Write(reply)
}

func (rl *relay) forward(ctx context.Context, r *http.Request, body []byte) (int, http.Header, []byte, error) {
	req, err := http.NewRequestWithContext(ctx, r.Method, rl.upstream+r.URL.RequestURI(), bytes.NewReader(body))
	if err != nil {
		return 0, nil, nil, err
	}
	req.Header = r.Header.Clone()
	req.Host = r.Host
	resp, err := rl.client.Do(req)
	if err != nil {
		return 0, nil, nil, err
	}
	defer resp.Body.Close()
	reply, err := io.ReadAll(io.LimitReader(resp.Body, maxBody))
	if err != nil {
		return 0, nil, nil, err
	}
	return resp.StatusCode, resp.Header, reply, nil
}

// key ties a saved answer to the endpoint, the page asked for and the caller's phone key (kept only as a hash).
func key(r *http.Request, msg rpc) string {
	var p struct {
		Cursor string `json:"cursor"`
	}
	_ = json.Unmarshal(msg.Params, &p)
	sum := sha256.Sum256([]byte(r.Header.Get("X-Device-Id") + "\n" + r.Header.Get("Authorization")))
	return r.URL.Path + " " + msg.Method + " " + p.Cursor + " " + hex.EncodeToString(sum[:])
}

func (rl *relay) remember(k string, reply []byte) {
	var res struct {
		Result json.RawMessage `json:"result"`
	}
	if json.Unmarshal(reply, &res) != nil || len(res.Result) == 0 {
		return
	}
	rl.mu.Lock()
	defer rl.mu.Unlock()
	if bytes.Equal(rl.cache[k], res.Result) {
		return
	}
	rl.cache[k] = res.Result
	data, err := json.Marshal(rl.cache)
	if err != nil {
		return
	}
	_ = os.MkdirAll(filepath.Dir(rl.cacheFile), 0o700)
	tmp := rl.cacheFile + ".tmp"
	if os.WriteFile(tmp, data, 0o600) == nil {
		_ = os.Rename(tmp, rl.cacheFile)
	}
}

// offline answers in the phone's place.
func (rl *relay) offline(w http.ResponseWriter, r *http.Request, msg rpc) {
	if msg.Method != "" && len(msg.ID) == 0 { // a notification gets no answer
		w.WriteHeader(http.StatusAccepted)
		return
	}
	var result interface{}
	switch {
	case msg.Method == "ping":
		result = map[string]interface{}{}
	case cacheable[msg.Method]:
		rl.mu.Lock()
		saved, ok := rl.cache[key(r, msg)]
		rl.mu.Unlock()
		if ok {
			result = saved
		}
	case msg.Method == "tools/call":
		result = map[string]interface{}{"isError": true, "content": []interface{}{map[string]string{
			"type": "text",
			"text": "Phone unreachable (network change or AntiGem closed). The action may not have run: check before repeating it, then try again.",
		}}}
	}
	if result == nil {
		http.Error(w, "Phone unreachable", http.StatusServiceUnavailable)
		return
	}
	w.Header().Set("Content-Type", "application/json")
	_ = json.NewEncoder(w).Encode(map[string]interface{}{"jsonrpc": "2.0", "id": msg.ID, "result": result})
}
