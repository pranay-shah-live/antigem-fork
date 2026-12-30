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
	want, err := os.Stat(target)
	if err != nil {
		return
	}
	pids := runningFrom(want)
	if len(pids) == 0 {
		return
	}
	for _, pid := range pids {
		_ = syscall.Kill(pid, syscall.SIGTERM)
	}
	deadline := time.Now().Add(staleAgyStopWait)
	for len(runningFrom(want)) > 0 && time.Now().Before(deadline) {
		time.Sleep(100 * time.Millisecond)
	}
	for _, pid := range runningFrom(want) {
		_ = syscall.Kill(pid, syscall.SIGKILL)
	}
}

// runningFrom lists the other processes running the same file as want. It compares the file itself (device and
// inode), not its path text: the hub's path and the path the kernel reports can differ for one file (an app's home
// folder seen through another name), so a text match missed the old agy.
func runningFrom(want os.FileInfo) []int {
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
		exe, err := os.Stat(filepath.Join("/proc", e.Name(), "exe"))
		if err == nil && os.SameFile(exe, want) {
			pids = append(pids, pid)
		}
	}
	return pids
}
