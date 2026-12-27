package config

import (
	"bytes"
	"encoding/json"
	"errors"
	"os"
	"runtime"
	"testing"
)

const mixedMCP = `{
	"custom": {"keep":true},
	"mcpServers": {
		"posthog": {"command":"npx","args":["mcp-remote"],"env":{"KEY":"test"},"disabled":true,"extension":42},
		"other": {"command":"other","disabled":false},
		"url": {"serverUrl":"https://example.org","disabled":true}
	}
}`

func checkMCPFiles(t *testing.T, home string, wantCommand, wantSaved bool) {
	t.Helper()
	for _, path := range mcpPaths(home) {
		data, err := os.ReadFile(path)
		if err != nil {
			t.Fatal(err)
		}
		root, servers, err := parseMCP(data)
		if err != nil || root["custom"] == nil || servers["other"] == nil || servers["url"] == nil {
			t.Fatalf("unrelated settings lost in %s: %v", path, err)
		}
		if (servers["posthog"] != nil) != wantCommand {
			t.Fatalf("unexpected command in %s", path)
		}
		saved, err := readDisabled(path)
		if err != nil || (saved["posthog"] != nil) != wantSaved {
			t.Fatalf("unexpected saved definition for %s: %v", path, err)
		}
		if wantSaved && runtime.GOOS != "windows" {
			info, err := os.Stat(disabledPath(path))
			if err != nil || info.Mode().Perm() != 0600 {
				t.Fatalf("disabled commands must remain private: %v", err)
			}
		}
	}
}

func TestMCPDisableEditEnableDelete(t *testing.T) {
	home := t.TempDir()
	save := func(data []byte) {
		t.Helper()
		if _, err := SaveMCP(home, data); err != nil {
			t.Fatal(err)
		}
	}
	save([]byte(mixedMCP))
	checkMCPFiles(t, home, false, true)
	merged, _, err := ReadMCP(home)
	if err != nil {
		t.Fatal(err)
	}
	root, servers, err := parseMCP(merged)
	if err != nil || !disabledCommand(servers["posthog"]) || !bytes.Contains(servers["posthog"], []byte("mcp-remote")) {
		t.Fatalf("editor lost disabled server: %v", err)
	}
	save(merged)
	checkMCPFiles(t, home, false, true)
	var spec mcpObject
	if err := json.Unmarshal(servers["posthog"], &spec); err != nil || string(spec["extension"]) != "42" {
		t.Fatal("lost custom command settings")
	}
	delete(spec, "disabled")
	servers["posthog"], _ = json.Marshal(spec)
	root["mcpServers"], _ = json.Marshal(servers)
	enabled, _ := json.Marshal(root)
	save(enabled)
	checkMCPFiles(t, home, true, false)
	save(merged)
	delete(servers, "posthog")
	root["mcpServers"], _ = json.Marshal(servers)
	deleted, _ := json.Marshal(root)
	save(deleted)
	checkMCPFiles(t, home, false, false)
}

func TestMCPStartupPreservesDisabledCommandsAcrossRestarts(t *testing.T) {
	home := t.TempDir()
	if err := PrepareMCP(home); err != nil {
		t.Fatal(err)
	}
	for _, path := range mcpPaths(home) {
		if _, err := os.Stat(path); !errors.Is(err, os.ErrNotExist) {
			t.Fatal("startup created an unsolicited config")
		}
		if err := WritePrivateFile(path, []byte(mixedMCP)); err != nil {
			t.Fatal(err)
		}
	}
	for range 2 {
		if err := PrepareMCP(home); err != nil {
			t.Fatal(err)
		}
		checkMCPFiles(t, home, false, true)
	}
}

func TestMCPInvalidSaveAndUnreadableDisabledList(t *testing.T) {
	home := t.TempDir()
	if _, err := SaveMCP(home, []byte(mixedMCP)); err != nil {
		t.Fatal(err)
	}
	if _, err := SaveMCP(home, []byte(`{"mcpServers":[]}`)); err == nil {
		t.Fatal("accepted invalid servers")
	}
	checkMCPFiles(t, home, false, true)
	path := disabledPath(mcpPaths(home)[0])
	if err := os.WriteFile(path, []byte("{"), 0600); err != nil {
		t.Fatal(err)
	}
	if _, _, err := ReadMCP(home); err == nil {
		t.Fatal("read silently dropped disabled commands")
	}
	if _, err := SaveMCP(home, []byte(mixedMCP)); err == nil {
		t.Fatal("save silently overwrote an unreadable file")
	}
}
