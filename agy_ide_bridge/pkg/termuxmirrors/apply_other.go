//go:build !linux

package termuxmirrors

func apply(string, string, bool) int { return 2 }
