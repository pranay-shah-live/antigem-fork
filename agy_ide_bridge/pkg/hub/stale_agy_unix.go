//go:build unix

package hub

import (
	"os"
	"path/filepath"
	"strconv"
	"syscall"
	"time"
)

// staleAgyStopWait is how long an agy left running from an earlier hub gets to exit after SIGTERM.
const staleAgyStopWait = 3 * time.Second

// stopAgyRunningFrom ends every process still executing target: an agy left behind when the previous hub stopped
// without cleaning up (an app update or a kill). Linux refuses to write a file that a process runs ("text file
// busy"), so the hub could not patch the binary and failed to start. Only processes running this exact file are
// touched, and only for this app's user.
func stopAgyRunningFrom(target string) {
	resolved, err := filepath.EvalSymlinks(target)
	if err != nil {
		resolved = target
	}
	pids := runningFrom(resolved)
	if len(pids) == 0 {
		return
	}
	for _, pid := range pids {
		_ = syscall.Kill(pid, syscall.SIGTERM)
	}
	deadline := time.Now().Add(staleAgyStopWait)
	for len(runningFrom(resolved)) > 0 && time.Now().Before(deadline) {
		time.Sleep(100 * time.Millisecond)
	}
	for _, pid := range runningFrom(resolved) {
		_ = syscall.Kill(pid, syscall.SIGKILL)
	}
}

// runningFrom lists the other processes whose executable is path.
func runningFrom(path string) []int {
	entries, err := os.ReadDir("/proc")
	if err != nil {
		return nil
	}
	self := os.Getpid()
	var pids []int
	for _, e := range entries {
		pid, err := strconv.Atoi(e.Name())
		if err != nil || pid == self {
			continue
		}
		exe, err := os.Readlink(filepath.Join("/proc", e.Name(), "exe"))
		if err == nil && exe == path {
			pids = append(pids, pid)
		}
	}
	return pids
}
