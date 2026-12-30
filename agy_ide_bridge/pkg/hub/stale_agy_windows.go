//go:build windows

package hub

// stopAgyRunningFrom does nothing on Windows: the desktop build replaces agy without this check.
func stopAgyRunningFrom(target string) {}
