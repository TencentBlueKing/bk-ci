package component

import (
	"os"
	"strings"
	"testing"

	"github.com/TencentBlueKing/bk-ci/agent/src/pkg/config"
)

func TestUnsignedCollectorRejectedBeforeReplaceAndStart(t *testing.T) {
	previous := config.WinCertOrgName
	config.WinCertOrgName = "Test Publisher"
	t.Cleanup(func() { config.WinCertOrgName = previous })
	s := newStore(t)
	s.Executable += ".exe"
	s.Terminate = func(string) int { t.Fatal("stopped installed collector before checking signature"); return 0 }
	srv := newReleaseServer(t, "unsigned", []byte("unsigned download"))
	if _, err := s.Download(t.Context(), srv.URL+"/manifest.json"); err != nil {
		t.Fatal(err)
	}
	if err := os.WriteFile(s.Path(), []byte("current collector"), 0755); err != nil {
		t.Fatal(err)
	}
	if err := s.Install(); err == nil || !strings.Contains(err.Error(), "verify downloaded collector") {
		t.Fatalf("unexpected installation result: %v", err)
	}
	if got, err := os.ReadFile(s.Path()); err != nil || string(got) != "current collector" {
		t.Fatalf("installed bytes %q, err=%v", got, err)
	}
	for _, args := range [][]string{nil, {"--test"}} {
		if _, err := Start(t.Context(), s.Path(), s.WorkDir, args, nil, nil, Limits{}, nil); err == nil || !strings.Contains(err.Error(), "verify installed collector") {
			t.Fatalf("unexpected launch result for %v: %v", args, err)
		}
	}
}
