package component

import (
	"bufio"
	"bytes"
	"context"
	"crypto/sha256"
	"encoding/hex"
	"encoding/json"
	"io"
	"net/http"
	"net/http/httptest"
	"os"
	"os/exec"
	"path/filepath"
	"runtime"
	"strings"
	"sync/atomic"
	"testing"
	"time"
)

func platformKey() string { return runtime.GOOS + "/" + runtime.GOARCH }

type releaseServer struct {
	*httptest.Server
	version   atomic.Value
	payload   atomic.Value
	downloads atomic.Int32
}

func newReleaseServer(t *testing.T, version string, payload []byte) *releaseServer {
	r := &releaseServer{}
	r.version.Store(version)
	r.payload.Store(payload)
	r.Server = httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, req *http.Request) {
		switch req.URL.Path {
		case "/manifest.json":
			_ = json.NewEncoder(w).Encode(Manifest{Version: r.version.Load().(string), Artifacts: map[string]Artifact{
				platformKey(): {URL: "bin/devopsCollector"},
			}})
		case "/bin/devopsCollector":
			r.downloads.Add(1)
			_, _ = w.Write(r.payload.Load().([]byte))
		default:
			http.NotFound(w, req)
		}
	}))
	t.Cleanup(r.Close)
	return r
}

func newStore(t *testing.T) *Store {
	return &Store{WorkDir: t.TempDir(), Executable: "devopsCollector", Terminate: func(string) int { return 0 }}
}

func TestDownloadToUpgradeDirThenInstallNextToAgent(t *testing.T) {
	srv := newReleaseServer(t, "1.0.0", []byte("collector-v1"))
	s := newStore(t)
	if changed, err := s.Download(context.Background(), srv.URL+"/manifest.json"); err != nil || !changed {
		t.Fatalf("changed=%v err=%v", changed, err)
	}
	if got, _ := os.ReadFile(filepath.Join(s.WorkDir, "tmp", "devopsCollector")); string(got) != "collector-v1" {
		t.Fatalf("upgrade dir content %q", got)
	}
	if _, err := os.Stat(s.Path()); !os.IsNotExist(err) {
		t.Fatal("download must not touch the executable in use")
	}
	if err := s.Install(); err != nil {
		t.Fatal(err)
	}
	if got, _ := os.ReadFile(filepath.Join(s.WorkDir, "devopsCollector")); string(got) != "collector-v1" {
		t.Fatalf("installed content %q", got)
	}

	// Same version: no second download, nothing to replace.
	if changed, err := s.Download(context.Background(), srv.URL+"/manifest.json"); err != nil || changed {
		t.Fatalf("same version changed=%v err=%v", changed, err)
	}
	if srv.downloads.Load() != 1 {
		t.Fatalf("downloads=%d", srv.downloads.Load())
	}

	// New version replaces the executable in use.
	srv.version.Store("1.1.0")
	srv.payload.Store([]byte("collector-v2"))
	if changed, err := s.Download(context.Background(), srv.URL+"/manifest.json"); err != nil || !changed {
		t.Fatalf("new version changed=%v err=%v", changed, err)
	}
	if err := s.Install(); err != nil {
		t.Fatal(err)
	}
	if got, _ := os.ReadFile(s.Path()); string(got) != "collector-v2" {
		t.Fatalf("replaced content %q", got)
	}
}

func TestInstallSkipsIdenticalExecutable(t *testing.T) {
	s := newStore(t)
	called := false
	s.Terminate = func(string) int { called = true; return 0 }
	_ = os.MkdirAll(filepath.Dir(s.UpgradePath()), 0755)
	_ = os.WriteFile(s.UpgradePath(), []byte("same"), 0755)
	_ = os.WriteFile(s.Path(), []byte("same"), 0755)
	if err := s.Install(); err != nil || called {
		t.Fatalf("identical executable replaced: err=%v terminate=%v", err, called)
	}
}

func TestAbsoluteBinaryURLWithOptionalChecks(t *testing.T) {
	payload := []byte("raw-binary-with-signature")
	sum := sha256.Sum256(payload)
	bin := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		if r.URL.Query().Get("download") != "1" {
			http.NotFound(w, r)
			return
		}
		_, _ = w.Write(payload)
	}))
	defer bin.Close()
	manifest := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		_ = json.NewEncoder(w).Encode(Manifest{Version: "2.0.0", Artifacts: map[string]Artifact{platformKey(): {
			URL: bin.URL + "/releases/devopsCollector?download=1", SHA256: strings.ToUpper(hex.EncodeToString(sum[:])), Size: int64(len(payload)),
		}}})
	}))
	defer manifest.Close()
	s := newStore(t)
	if _, err := s.Download(context.Background(), manifest.URL); err != nil {
		t.Fatal(err)
	}
	if got, _ := os.ReadFile(s.UpgradePath()); !bytes.Equal(got, payload) {
		t.Fatal("binary bytes changed")
	}
}

func TestFailedDownloadKeepsExistingFiles(t *testing.T) {
	good := []byte("good-binary")
	sum := sha256.Sum256(good)
	for _, tc := range []struct {
		name     string
		manifest string
		body     []byte
		status   int
	}{
		{name: "manifest-unreachable", status: http.StatusNotFound},
		{name: "no-platform", manifest: `{"version":"2","artifacts":{}}`},
		{name: "binary-404", manifest: `{"version":"2","artifacts":{"` + platformKey() + `":{"url":"missing"}}}`},
		{name: "empty-binary", manifest: `{"version":"2","artifacts":{"` + platformKey() + `":{"url":"bin"}}}`, body: []byte{}},
		{name: "size-mismatch", manifest: `{"version":"2","artifacts":{"` + platformKey() + `":{"url":"bin","size":3}}}`, body: good},
		{name: "sha-mismatch", manifest: `{"version":"2","artifacts":{"` + platformKey() + `":{"url":"bin","sha256":"` + hex.EncodeToString(sum[:]) + `"}}}`, body: []byte("tampered")},
	} {
		t.Run(tc.name, func(t *testing.T) {
			srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
				switch r.URL.Path {
				case "/manifest.json":
					if tc.status != 0 {
						w.WriteHeader(tc.status)
						return
					}
					_, _ = w.Write([]byte(tc.manifest))
				case "/bin":
					_, _ = w.Write(tc.body)
				default:
					http.NotFound(w, r)
				}
			}))
			defer srv.Close()
			s := newStore(t)
			_ = os.MkdirAll(filepath.Dir(s.UpgradePath()), 0755)
			_ = os.WriteFile(s.UpgradePath(), []byte("previous-download"), 0755)
			_ = os.WriteFile(s.Path(), []byte("in-use"), 0755)
			if _, err := s.Download(context.Background(), srv.URL+"/manifest.json"); err == nil {
				t.Fatal("failure reported as success")
			}
			if got, _ := os.ReadFile(s.UpgradePath()); string(got) != "previous-download" {
				t.Fatalf("previous download overwritten: %q", got)
			}
			if got, _ := os.ReadFile(s.Path()); string(got) != "in-use" {
				t.Fatalf("executable in use modified: %q", got)
			}
			if _, err := os.Stat(s.UpgradePath() + ".download"); !os.IsNotExist(err) {
				t.Fatal("partial download left behind")
			}
		})
	}
}

// Starts a copy of the test binary as the installed collector, then installs a
// different release over it: the running copy must be killed and replaced.
func TestInstallKillsRunningCollectorAndReplaces(t *testing.T) {
	name := "devopsCollector"
	if runtime.GOOS == "windows" {
		name += ".exe"
	}
	self, err := os.ReadFile(os.Args[0])
	if err != nil {
		t.Fatal(err)
	}
	s := &Store{WorkDir: t.TempDir(), Executable: name}
	if err := os.WriteFile(s.Path(), self, 0755); err != nil {
		t.Fatal(err)
	}
	if err := os.MkdirAll(filepath.Dir(s.UpgradePath()), 0755); err != nil {
		t.Fatal(err)
	}
	if err := os.WriteFile(s.UpgradePath(), append(append([]byte(nil), self...), "release-2"...), 0755); err != nil {
		t.Fatal(err)
	}

	cmd := exec.Command(s.Path(), "-test.run=^TestComponentHelper$")
	cmd.Env = append(os.Environ(), "BKCI_COMPONENT_TEST=ready")
	stdin, _ := cmd.StdinPipe()
	stdout, _ := cmd.StdoutPipe()
	if err := cmd.Start(); err != nil {
		t.Fatal(err)
	}
	exited := make(chan struct{})
	go func() { _ = cmd.Wait(); close(exited) }()
	t.Cleanup(func() { _ = cmd.Process.Kill(); <-exited })
	_, _ = io.WriteString(stdin, "{}\n")
	if line, err := bufio.NewReader(stdout).ReadString('\n'); err != nil || !strings.Contains(line, "ready") {
		t.Fatalf("helper not running: %q %v", line, err)
	}

	if err := s.Install(); err != nil {
		t.Fatal(err)
	}
	select {
	case <-exited:
	case <-time.After(10 * time.Second):
		t.Fatal("running collector was not killed")
	}
	want, _ := fileMd5(s.UpgradePath())
	if got, _ := fileMd5(s.Path()); got != want {
		t.Fatal("executable in use was not replaced")
	}
}
