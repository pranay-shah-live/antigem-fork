package termuxmirrors

import (
	"bytes"
	"context"
	"encoding/json"
	"io"
	"net/http"
	"os"
	"path/filepath"
	"sync/atomic"
	"testing"
)

func fixture(t *testing.T, prefix, name, contents string) {
	t.Helper()
	path := filepath.Join(prefix, name)
	if err := os.MkdirAll(filepath.Dir(path), 0700); err != nil {
		t.Fatal(err)
	}
	if err := os.WriteFile(path, []byte(contents), 0600); err != nil {
		t.Fatal(err)
	}
}

const sample = `# Mirror by a local university
WEIGHT=1
MAIN="https://repo.example/termux-main/"
X11="https://repo.example/termux-x11/"
ROOT="https://repo.example/termux-root/"
`

func TestReadInstalledCatalog(t *testing.T) {
	p := t.TempDir()
	base := "etc/termux/mirrors/"
	fixture(t, p, base+"default", sample)
	fixture(t, p, base+"new_region/repo.example", sample)
	fixture(t, p, base+"new_region/old.dpkg-new", sample)
	fixture(t, p, base+"new_region/old~", sample)
	fixture(t, p, base+"new_region/invalid", "WEIGHT=1\nMAIN=file:///tmp")
	fixture(t, p, base+"asia/main-only", "WEIGHT=1\nMAIN='https://other.example/main'")
	fixture(t, p, "etc/apt/sources.list", "deb https://repo.example/termux-main/ stable main")
	c, err := discover(p)
	if err != nil || c.Selected != "all" || c.Current != "repo.example" || len(c.Mirrors) != 3 {
		t.Fatalf("unexpected catalog %+v: %v", c, err)
	}
	for _, id := range []string{"", "../default", "/tmp", "new_region/old.dpkg-new", "https://other.example/main"} {
		if c.allows(id) {
			t.Errorf("accepted invalid id %q", id)
		}
	}
	fixture(t, p, "etc/apt/sources.list.d/root.list", "")
	c, err = discover(p)
	if err != nil || c.allows("asia") || !c.allows("new_region") || !c.allows("new_region/repo.example") || !c.allows("default") {
		t.Fatal("did not respect installed repositories")
	}
}

type transfer func(*http.Request) (*http.Response, error)

func (f transfer) RoundTrip(r *http.Request) (*http.Response, error) { return f(r) }

func TestOnlySampleThreeUniqueFilteredHTTPSMirrors(t *testing.T) {
	var c catalog
	for _, name := range []string{"a", "b", "c", "d", "excluded"} {
		c.Mirrors = append(c.Mirrors, mirror{ID: name, Main: "https://" + name + ".example"})
	}
	c.Mirrors = append(c.Mirrors, mirror{ID: "duplicate", Main: "https://a.example"},
		mirror{ID: "plain", Main: "http://plain.example"})
	var checks, downloads atomic.Int32
	client := &http.Client{Transport: transfer(func(r *http.Request) (*http.Response, error) {
		if r.URL.Scheme != "https" || r.URL.Host == "excluded.example" {
			t.Errorf("unexpected destination %s", r.URL)
		}
		var data []byte
		if r.Method == http.MethodHead {
			checks.Add(1)
		} else {
			downloads.Add(1)
			data = make([]byte, sampleBytes)
			data[0], data[1] = 0x1f, 0x8b
		}
		return &http.Response{StatusCode: 200, Body: io.NopCloser(bytes.NewReader(data))}, nil
	})}
	ids := []string{"a", "b", "c", "d", "duplicate", "plain", "unknown"}
	err := runTest(context.Background(), client, c, ids, json.NewEncoder(io.Discard))
	if err != nil || checks.Load() != 4 || downloads.Load() != 3 {
		t.Fatalf("checks=%d samples=%d err=%v", checks.Load(), downloads.Load(), err)
	}
}

func TestSpeedSampleBoundedWhenServerIgnoresRange(t *testing.T) {
	body := bytes.NewBuffer([]byte{0x1f, 0x8b})
	body.Write(make([]byte, sampleBytes))
	client := &http.Client{Transport: transfer(func(r *http.Request) (*http.Response, error) {
		if r.Header.Get("Range") != "bytes=0-262143" || r.Method != http.MethodGet {
			t.Fatal("sample must request a bounded range")
		}
		return &http.Response{StatusCode: 200, Body: io.NopCloser(body)}, nil
	})}
	if measure(context.Background(), client, "https://example.org", true) <= 0 || body.Len() != 2 {
		t.Fatal("sample was not capped")
	}
	body.Reset()
	body.WriteString("<!doctype html>")
	if measure(context.Background(), client, "https://example.org", true) != 0 {
		t.Fatal("counted a captive portal as a sample")
	}
}
