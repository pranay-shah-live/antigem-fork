package config

import (
	"bytes"
	"encoding/json"
	"errors"
	"maps"
	"os"
	"path/filepath"
	"sync"
)

// Some agy versions start stdio commands even with disabled:true. Keep these definitions
// beside each config, outside agy's launch list. The app edits the merged document as before.
var mcpMu sync.Mutex

type mcpObject = map[string]json.RawMessage

func mcpPaths(home string) []string {
	return []string{
		filepath.Join(home, ".gemini", "config", "mcp_config.json"),
		filepath.Join(home, ".gemini", "antigravity", "mcp_config.json"),
	}
}

func disabledCommand(raw json.RawMessage) bool {
	var spec struct {
		Disabled bool   `json:"disabled"`
		Command  string `json:"command"`
	}
	return json.Unmarshal(raw, &spec) == nil && spec.Disabled && spec.Command != ""
}

func parseMCP(data []byte) (mcpObject, mcpObject, error) {
	var root mcpObject
	servers := make(mcpObject)
	if json.Unmarshal(data, &root) != nil || root == nil {
		return nil, nil, errors.New("invalid MCP configuration")
	}
	if raw, ok := root["mcpServers"]; ok && (json.Unmarshal(raw, &servers) != nil || servers == nil) {
		return nil, nil, errors.New("invalid mcpServers")
	}
	return root, servers, nil
}

func disabledPath(path string) string {
	return filepath.Join(filepath.Dir(path), "antigem_disabled_mcp.json")
}

func readDisabled(path string) (mcpObject, error) {
	data, err := os.ReadFile(disabledPath(path))
	if errors.Is(err, os.ErrNotExist) {
		return make(mcpObject), nil
	}
	if err != nil {
		return nil, err
	}
	var entries mcpObject
	if json.Unmarshal(data, &entries) != nil || entries == nil {
		return nil, errors.New("invalid disabled MCP configuration")
	}
	for _, raw := range entries {
		if !disabledCommand(raw) {
			return nil, errors.New("invalid disabled MCP command")
		}
	}
	return entries, nil
}

// ReadMCP prefers the current global file, falling back to the legacy file only when absent or empty.
func ReadMCP(home string) ([]byte, string, error) {
	mcpMu.Lock()
	defer mcpMu.Unlock()
	paths := mcpPaths(home)
	for _, path := range paths {
		data, err := os.ReadFile(path)
		if err != nil && !errors.Is(err, os.ErrNotExist) {
			return nil, path, err
		}
		disabled, err := readDisabled(path)
		if err != nil {
			return nil, path, err
		}
		if len(bytes.TrimSpace(data)) == 0 {
			if len(disabled) == 0 {
				continue
			}
			data = []byte("{}")
		}
		root, servers, err := parseMCP(data)
		if err != nil || len(disabled) == 0 {
			return data, path, err
		}
		// A definition explicitly added outside AntiGem takes precedence over a saved copy.
		maps.Copy(disabled, servers)
		root["mcpServers"], _ = json.Marshal(disabled)
		merged, err := json.MarshalIndent(root, "", "  ")
		return merged, path, err
	}
	return []byte(`{"mcpServers":{}}`), paths[0], nil
}

func splitMCP(root, servers mcpObject) ([]byte, mcpObject, error) {
	disabled := make(mcpObject)
	for name, raw := range servers {
		if disabledCommand(raw) {
			disabled[name] = raw
			delete(servers, name)
		}
	}
	root["mcpServers"], _ = json.Marshal(servers)
	active, err := json.MarshalIndent(root, "", "  ")
	return active, disabled, err
}

func writeMCP(path string, data []byte, disabled mcpObject, migrating bool) error {
	// Preserve an existing link between the legacy and current config files.
	dest := path
	if info, err := os.Lstat(path); err == nil && info.Mode()&os.ModeSymlink != 0 {
		dest, err = filepath.EvalSymlinks(path)
		if err != nil {
			return err
		}
	}
	old, err := readDisabled(path)
	if err != nil {
		return err
	}
	// Store a disabled command before removing it. Keep the old copy until re-enabling succeeds.
	maps.Copy(old, disabled)
	if len(disabled) != 0 {
		saved, err := json.MarshalIndent(old, "", "  ")
		if err != nil {
			return err
		}
		if err := WritePrivateFile(disabledPath(path), saved); err != nil {
			return err
		}
	}
	if err := WritePrivateFile(dest, data); err != nil {
		return err
	}
	if migrating || len(old) == len(disabled) {
		return nil
	}
	if len(disabled) == 0 {
		return os.Remove(disabledPath(path))
	}
	saved, err := json.MarshalIndent(disabled, "", "  ")
	if err != nil {
		return err
	}
	return WritePrivateFile(disabledPath(path), saved)
}

// SaveMCP applies the same split to both paths, including raw JSON edits and catalog installs.
func SaveMCP(home string, data []byte) (string, error) {
	mcpMu.Lock()
	defer mcpMu.Unlock()
	root, servers, err := parseMCP(data)
	if err != nil {
		return "", err
	}
	active, disabled, err := splitMCP(root, servers)
	if err != nil {
		return "", err
	}
	paths := mcpPaths(home)
	return paths[0], errors.Join(
		writeMCP(paths[0], active, disabled, false),
		writeMCP(paths[1], active, disabled, false),
	)
}

// PrepareMCP moves already-disabled commands before a managed hub can launch them on first startup.
// Do not copy settings between independent files or rewrite files without disabled commands.
func PrepareMCP(home string) error {
	mcpMu.Lock()
	defer mcpMu.Unlock()
	for _, path := range mcpPaths(home) {
		data, err := os.ReadFile(path)
		if errors.Is(err, os.ErrNotExist) || (err == nil && len(bytes.TrimSpace(data)) == 0) {
			continue
		}
		if err != nil {
			return err
		}
		root, servers, err := parseMCP(data)
		if err != nil {
			continue // Leave unrecognized formats to agy.
		}
		active, disabled, err := splitMCP(root, servers)
		if err != nil {
			return err
		}
		if len(disabled) == 0 {
			continue
		}
		if err := writeMCP(path, active, disabled, true); err != nil {
			return err
		}
	}
	return nil
}
