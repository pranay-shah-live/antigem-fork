package termuxmirrors

import (
	"context"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"net/http"
	"runtime"
	"sort"
	"strings"
	"time"
)

const sampleBytes = 256 << 10

type measurement struct {
	ID      string `json:"id"`
	Latency int64  `json:"ms"` // zero if unreachable
	Speed   int64  `json:"bps,omitempty"`
	Sample  int    `json:"sample,omitempty"`
	Count   int    `json:"count,omitempty"`
}

func measure(ctx context.Context, client *http.Client, base string, sample bool) int64 {
	method, path := http.MethodHead, "/dists/stable/Release"
	if sample {
		arch := "aarch64"
		if runtime.GOARCH == "amd64" {
			arch = "x86_64"
		}
		method, path = http.MethodGet, "/dists/stable/main/binary-"+arch+"/Packages.gz"
	}
	req, err := http.NewRequestWithContext(ctx, method, base+path, nil)
	if err != nil {
		return 0
	}
	req.Header.Set("Accept-Encoding", "identity")
	if sample {
		req.Header.Set("Range", fmt.Sprintf("bytes=0-%d", sampleBytes-1))
	}
	start := time.Now()
	res, err := client.Do(req)
	if err != nil {
		return 0
	}
	defer res.Body.Close()
	if res.StatusCode != http.StatusOK && res.StatusCode != http.StatusPartialContent {
		return 0
	}
	if !sample {
		return max(1, time.Since(start).Milliseconds())
	}
	// Servers may ignore Range. Read only a bounded sample and reject captive portal HTML.
	var magic [2]byte
	if _, err := io.ReadFull(res.Body, magic[:]); err != nil || magic != [2]byte{0x1f, 0x8b} {
		return 0
	}
	if _, err := io.CopyN(io.Discard, res.Body, sampleBytes-2); err != nil {
		return 0
	}
	return int64(sampleBytes / time.Since(start).Seconds())
}

// Probe the filtered catalog, then sample serially so the downloads don't compete with one another.
func benchmark(c catalog, ids []string, out *json.Encoder) error {
	client := &http.Client{
		Timeout: 5 * time.Second,
		CheckRedirect: func(req *http.Request, via []*http.Request) error {
			if len(via) > 4 || req.URL.Scheme != "https" || req.URL.User != nil {
				return http.ErrUseLastResponse
			}
			return nil
		},
	}
	defer client.CloseIdleConnections()
	ctx, cancel := context.WithTimeout(context.Background(), 70*time.Second)
	defer cancel()
	return runTest(ctx, client, c, ids, out)
}

func runTest(ctx context.Context, client *http.Client, c catalog, ids []string, out *json.Encoder) error {
	wanted := make(map[string]bool)
	for _, id := range ids {
		wanted[id] = true
	}
	seen := make(map[string]bool)
	var candidates []mirror
	for _, m := range c.Mirrors {
		if wanted[m.ID] && strings.HasPrefix(m.Main, "https://") && !seen[m.Main] {
			candidates = append(candidates, m)
			seen[m.Main] = true
		}
	}
	if len(candidates) == 0 {
		return errors.New("no HTTPS mirrors")
	}

	jobs := make(chan mirror, len(candidates))
	results := make(chan measurement, len(candidates))
	urls := make(map[string]string)
	for _, m := range candidates {
		jobs <- m
		urls[m.ID] = m.Main
	}
	close(jobs)
	for i := 0; i < min(len(candidates), 8); i++ {
		go func() {
			for m := range jobs {
				results <- measurement{ID: m.ID, Latency: measure(ctx, client, m.Main, false)}
			}
		}()
	}
	var reachable []measurement
	for range candidates {
		m := <-results
		if err := out.Encode(m); err != nil {
			return err
		}
		if m.Latency > 0 {
			reachable = append(reachable, m)
		}
	}
	sort.SliceStable(reachable, func(i, j int) bool { return reachable[i].Latency < reachable[j].Latency })
	count := min(len(reachable), 3)
	for i, m := range reachable[:count] {
		m.Sample, m.Count = i+1, count
		m.Speed = measure(ctx, client, urls[m.ID], true)
		if err := out.Encode(m); err != nil {
			return err
		}
	}
	return ctx.Err()
}
