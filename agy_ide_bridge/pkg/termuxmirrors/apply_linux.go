package termuxmirrors

import (
	"bytes"
	"context"
	"errors"
	"fmt"
	"os"
	"os/exec"
	"os/signal"
	"path/filepath"
	"syscall"
	"time"

	"gemini-server/pkg/procgroup"
	"golang.org/x/sys/unix"
)

// Distinguish a rejected choice from a failed update and a failed rollback in the UI.
const (
	invalidChoice = 3
	busy          = 4
	refreshFailed = 5
	restoreFailed = 6
)

func packageBusy(prefix string) bool {
	for _, name := range []string{"var/lib/dpkg/lock-frontend", "var/lib/dpkg/lock", "var/lib/apt/lists/lock"} {
		f, err := os.Open(filepath.Join(prefix, name))
		if os.IsNotExist(err) {
			continue
		}
		if err != nil {
			return true
		}
		lock := unix.Flock_t{Type: unix.F_WRLCK, Whence: 0}
		err = unix.FcntlFlock(f.Fd(), unix.F_GETLK, &lock)
		f.Close()
		if err != nil || lock.Type != unix.F_UNLCK {
			return true
		}
	}
	return false
}

type source struct {
	path string
	data []byte
}

// Only pkg writes sources during a switch. If apt subsequently fails, put the original bytes back.
func switchMirror(prefix, id string, refresh func() error) int {
	base := filepath.Join(prefix, "etc/termux")
	link := filepath.Join(base, "chosen_mirrors")
	previous, err := os.Readlink(link)
	if err != nil && !os.IsNotExist(err) {
		return invalidChoice // never replace a user's regular file or directory
	}
	var saved []source
	for _, name := range []string{"sources.list", "sources.list.d/x11.list", "sources.list.d/root.list"} {
		path := filepath.Join(prefix, "etc/apt", name)
		info, err := os.Lstat(path)
		if os.IsNotExist(err) && name != "sources.list" {
			continue
		}
		if err != nil || !info.Mode().IsRegular() || info.Size() > 1<<20 {
			return invalidChoice
		}
		data, err := os.ReadFile(path)
		if err != nil {
			return invalidChoice
		}
		saved = append(saved, source{path, data})
	}
	tmp, err := os.MkdirTemp(base, ".antigem-mirror-")
	if err != nil {
		return invalidChoice
	}
	defer os.RemoveAll(tmp)
	replace := func(target string) error {
		staged := filepath.Join(tmp, "link")
		if err := os.Symlink(target, staged); err != nil {
			return err
		}
		return os.Rename(staged, link)
	}
	// termux-change-repo uses mirrors/all (a sentinel, normally a dangling link).
	target := filepath.Join(base, "mirrors", id)
	if err := replace(target); err != nil {
		return invalidChoice
	}
	if refresh() == nil {
		return 0
	}
	if current, err := os.Readlink(link); err != nil || current != target {
		return restoreFailed // another writer took over
	}
	if previous == "" {
		err = os.Remove(link)
	} else {
		err = replace(previous)
	}
	for _, s := range saved {
		if data, readErr := os.ReadFile(s.path); readErr == nil && bytes.Equal(data, s.data) {
			continue
		}
		if !regular(s.path) {
			err = errors.New("source replaced")
			continue
		}
		err = errors.Join(err, os.WriteFile(s.path, s.data, 0600))
	}
	if err != nil {
		return restoreFailed
	}
	return refreshFailed
}

func apply(prefix, id string, terminal bool) int {
	lock, err := os.OpenFile(filepath.Join(prefix, "etc/termux/.antigem-mirror.lock"), os.O_CREATE|os.O_RDWR, 0600)
	if err != nil {
		return invalidChoice
	}
	defer lock.Close()
	if unix.Flock(int(lock.Fd()), unix.LOCK_EX|unix.LOCK_NB) != nil || packageBusy(prefix) {
		return busy
	}
	// apt can otherwise report success while reusing stale indexes after a network failure.
	conf, err := os.CreateTemp(filepath.Join(prefix, "tmp"), "mirror-*.conf")
	if err != nil {
		return invalidChoice
	}
	defer os.Remove(conf.Name())
	_, err = fmt.Fprintln(conf, `APT::Update::Error-Mode "any";`)
	if conf.Close() != nil || err != nil {
		return invalidChoice
	}
	stop, unsubscribe := signal.NotifyContext(context.Background(), os.Interrupt, syscall.SIGHUP, syscall.SIGTERM)
	defer unsubscribe()
	ctx, cancel := context.WithTimeout(stop, 3*time.Minute)
	defer cancel()
	return switchMirror(prefix, id, func() error {
		bin := filepath.Join(prefix, "bin")
		cmd := exec.CommandContext(ctx, filepath.Join(bin, "bash"), "--noprofile", "--norc",
			filepath.Join(bin, "pkg"), "--check-mirror", "update")
		cmd.Env = append(os.Environ(), "PATH="+bin+":"+bin+"/applets:/system/bin:/system/xbin",
			"TERMUX_APP_PACKAGE_MANAGER=apt", "TERMUX_PKG_NO_MIRROR_SELECT=", "APT_CONFIG="+conf.Name(),
			"BASH_ENV=", "DEBIAN_FRONTEND=noninteractive")
		if terminal {
			cmd.Stdout, cmd.Stderr = os.Stdout, os.Stderr
		}
		procgroup.Setup(cmd)
		cmd.Cancel = func() error {
			procgroup.Terminate(cmd.Process.Pid, true)
			return nil
		}
		if err := cmd.Run(); err != nil {
			return err
		}
		// Re-read the real files while the rollback snapshot and writer lock are still held.
		after, err := discover(prefix)
		if err != nil || after.Selected != id || after.Current == "" {
			return errors.New("mirror selection changed")
		}
		for _, m := range after.Mirrors {
			if m.Host == after.Current && (id == "all" || m.Region == id || m.ID == id) {
				return nil
			}
		}
		return errors.New("pkg did not select a matching source")
	})
}
