package termuxmirrors

import (
	"errors"
	"os"
	"path/filepath"
	"testing"
)

func TestSelectionAndRollback(t *testing.T) {
	p := t.TempDir()
	fixture(t, p, "etc/termux/mirrors/asia/repo.example", sample)
	fixture(t, p, "etc/termux/mirrors/default", sample)
	sources := []string{"etc/apt/sources.list", "etc/apt/sources.list.d/root.list", "etc/apt/sources.list.d/x11.list"}
	for _, name := range sources {
		fixture(t, p, name, "original")
	}
	link := filepath.Join(p, "etc/termux/chosen_mirrors")
	fail := func() error {
		for _, name := range sources {
			fixture(t, p, name, "changed")
		}
		return errors.New("offline")
	}
	if switchMirror(p, "default", fail) != refreshFailed {
		t.Fatal("expected rollback")
	}
	if _, err := os.Lstat(link); !os.IsNotExist(err) {
		t.Fatal("created a selection despite failure")
	}
	for _, choice := range []string{"all", "default", "asia", "asia/repo.example"} {
		if switchMirror(p, choice, func() error { return nil }) != 0 {
			t.Fatal("could not switch")
		}
		if switchMirror(p, "all", fail) != refreshFailed {
			t.Fatal("failed to restore")
		}
		if c, err := discover(p); err != nil || c.Selected != choice {
			t.Fatalf("expected %s, got %s: %v", choice, c.Selected, err)
		}
		for _, name := range sources {
			if b, err := os.ReadFile(filepath.Join(p, name)); err != nil || string(b) != "original" {
				t.Fatal("lost previous source", name)
			}
		}
	}
}

func TestRefuseCustomSelectionFile(t *testing.T) {
	p := t.TempDir()
	fixture(t, p, "etc/termux/chosen_mirrors", "user file")
	fixture(t, p, "etc/apt/sources.list", "unchanged")
	if switchMirror(p, "all", func() error { t.Fatal("unexpected refresh"); return nil }) != invalidChoice {
		t.Fatal("replaced a regular file")
	}
}
