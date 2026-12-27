// Package termuxmirrors is a local, one-shot command of the bundled Android bridge.
// IDs are relative to Termux's own catalog. Callers never supply a repository URL.
package termuxmirrors

import (
	"bufio"
	"encoding/json"
	"errors"
	"io"
	"net/url"
	"os"
	"path/filepath"
	"regexp"
	"runtime"
	"strconv"
	"strings"
)

type mirror struct {
	ID     string `json:"id"`
	Main   string `json:"main"`
	Host   string `json:"host"`
	Region string `json:"region"`
}

type catalog struct {
	Selected string   `json:"selected"`
	Current  string   `json:"current"`
	Mirrors  []mirror `json:"mirrors"`
}

var safeName = regexp.MustCompile(`^[A-Za-z0-9][A-Za-z0-9._-]*$`)

func validName(s string) bool {
	return safeName.MatchString(s) && !strings.Contains(s, ".dpkg-")
}

func regular(path string) bool {
	info, err := os.Lstat(path)
	return err == nil && info.Mode().IsRegular()
}

// Read literal assignments only. Discovery and speed checks must never source a script.
func definition(path, id, region string, required []string) (mirror, bool) {
	file, err := os.Open(path)
	if err != nil {
		return mirror{}, false
	}
	defer file.Close()
	fields := make(map[string]string)
	scan := bufio.NewScanner(io.LimitReader(file, 16<<10))
	for scan.Scan() {
		line := strings.TrimSpace(scan.Text())
		if line == "" || strings.HasPrefix(line, "#") {
			continue
		}
		k, v, ok := strings.Cut(line, "=")
		if !ok {
			return mirror{}, false
		}
		v = strings.TrimSpace(v)
		if len(v) >= 2 && (v[0] == '"' || v[0] == '\'') && v[len(v)-1] == v[0] {
			v = v[1 : len(v)-1]
		}
		fields[k] = v
	}
	weight, err := strconv.Atoi(fields["WEIGHT"])
	if scan.Err() != nil || err != nil || weight <= 0 {
		return mirror{}, false
	}
	var entry mirror
	for _, k := range required {
		u, err := url.Parse(fields[k])
		if err != nil || u.Hostname() == "" || u.User != nil || u.RawQuery != "" || u.Fragment != "" ||
			(u.Scheme != "https" && u.Scheme != "http") || strings.ContainsAny(fields[k], " $\t`\\") {
			return mirror{}, false
		}
		if k == "MAIN" {
			entry = mirror{id, strings.TrimRight(u.String(), "/"), u.Host, region}
		}
	}
	return entry, true
}

func currentSource(prefix string) string {
	file, err := os.Open(filepath.Join(prefix, "etc/apt/sources.list"))
	if err != nil {
		return ""
	}
	defer file.Close()
	scan := bufio.NewScanner(file)
	for scan.Scan() {
		parts := strings.Fields(scan.Text())
		if len(parts) < 2 || parts[0] != "deb" {
			continue
		}
		for _, part := range parts[1:] {
			if u, err := url.Parse(part); err == nil && u.Host != "" {
				return u.Host // no credentials or query parameters
			}
		}
	}
	return ""
}

func discover(prefix string) (catalog, error) {
	base := filepath.Join(prefix, "etc/termux/mirrors")
	c := catalog{Current: currentSource(prefix)}
	required := []string{"MAIN"}
	for _, repo := range []string{"x11", "root"} {
		if _, err := os.Stat(filepath.Join(prefix, "etc/apt/sources.list.d", repo+".list")); err == nil {
			required = append(required, strings.ToUpper(repo))
		}
	}
	add := func(id, region string) {
		path := filepath.Join(base, id)
		if !regular(path) {
			return
		}
		if m, ok := definition(path, id, region, required); ok {
			c.Mirrors = append(c.Mirrors, m)
		}
	}
	add("default", "")
	groups, err := os.ReadDir(base)
	if err != nil {
		return c, err
	}
	for _, dir := range groups {
		group := dir.Name()
		if !dir.IsDir() || !validName(group) || group == "all" || group == "default" {
			continue
		}
		files, err := os.ReadDir(filepath.Join(base, group))
		if err != nil {
			continue
		}
		for _, file := range files {
			if validName(file.Name()) && file.Type().IsRegular() {
				add(group+"/"+file.Name(), group)
			}
		}
	}
	if len(c.Mirrors) == 0 {
		return c, errors.New("no compatible mirrors")
	}
	link := filepath.Join(prefix, "etc/termux/chosen_mirrors")
	target, err := os.Readlink(link)
	if os.IsNotExist(err) {
		c.Selected = "all"
	} else if err == nil {
		if !filepath.IsAbs(target) {
			target = filepath.Join(filepath.Dir(link), target)
		}
		// Android /data/data and /data/user/0 can name the same installation.
		if rel, err := relTarget(base, target); err == nil && c.allows(rel) {
			c.Selected = rel
		}
	}
	return c, nil
}

func samePath(a, b string) bool {
	x, err := os.Stat(a)
	y, err2 := os.Stat(b)
	return err == nil && err2 == nil && os.SameFile(x, y)
}

func relTarget(base, target string) (string, error) {
	// A valid choice is either a direct child (default or region) or a region's child.
	dir, name := filepath.Dir(target), filepath.Base(target)
	if samePath(dir, base) {
		return name, nil
	}
	if samePath(filepath.Dir(dir), base) {
		return filepath.Base(dir) + "/" + name, nil
	}
	return "", errors.New("unknown selection")
}

func (c catalog) allows(id string) bool {
	if id == "all" {
		return true
	}
	for _, m := range c.Mirrors {
		if id == m.ID || (id != "" && id == m.Region) {
			return true
		}
	}
	return false
}

func executable(path string) bool {
	info, err := os.Stat(path)
	return err == nil && info.Mode().IsRegular() && info.Mode().Perm()&0111 != 0
}

// Main is the local command adapter. The installer uses terminal output and Settings uses JSON.
func Main(args []string) int {
	prefix := os.Getenv("PREFIX")
	if runtime.GOOS != "android" || !filepath.IsAbs(prefix) || len(args) == 0 {
		return 2
	}
	c, err := discover(prefix)
	if err != nil || !executable(filepath.Join(prefix, "bin/pkg")) || !executable(filepath.Join(prefix, "bin/apt")) {
		return 2
	}
	out := json.NewEncoder(os.Stdout)
	switch args[0] {
	case "list":
		if out.Encode(c) == nil {
			return 0
		}
	case "test":
		if len(args) >= 2 && benchmark(c, args[1:], out) == nil {
			return 0
		}
	case "apply":
		if len(args) < 2 || !c.allows(args[1]) {
			return 3
		}
		terminal := len(args) == 3 && args[2] == "--terminal"
		code := apply(prefix, args[1], terminal)
		if code == 0 && !terminal {
			if err := out.Encode(map[string]string{"current": currentSource(prefix)}); err != nil {
				return 2
			}
		}
		return code
	}
	return 2
}
