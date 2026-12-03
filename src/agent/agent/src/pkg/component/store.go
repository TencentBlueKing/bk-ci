// Package component distributes and supervises independent executables.
// It has no dependency on telemetry formats or collection implementations.
//
// Layout follows the Agent/worker upgrade convention:
//
//	<workDir>/devopsCollector[.exe]          executable in use
//	<workDir>/tmp/devopsCollector[.exe]      last downloaded release
//	<workDir>/tmp/devopsCollector[.exe].version  manifest version of that download
package component

import (
	"context"
	"crypto/md5"
	"crypto/sha256"
	"encoding/hex"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"net/http"
	"net/url"
	"os"
	"path/filepath"
	"runtime"
	"strings"
	"time"

	"github.com/TencentBlueKing/bk-ci/agent/src/pkg/util/codesign"
)

// Artifact describes a raw executable. sha256/size are optional.
type Artifact struct {
	URL    string `json:"url"`
	SHA256 string `json:"sha256"`
	Size   int64  `json:"size"`
}

type Manifest struct {
	Version   string              `json:"version"`
	Artifacts map[string]Artifact `json:"artifacts"`
}

type Store struct {
	WorkDir    string
	Executable string
	Client     *http.Client
	// Terminate kills processes running the installed executable; nil uses
	// terminateExecutable. Replaced in tests.
	Terminate func(path string) int
	// Log reports non-fatal events such as killing an occupying process.
	Log func(string, ...any)
}

// Path is the executable in use, next to devopsAgent.
func (s *Store) Path() string { return filepath.Join(s.WorkDir, s.Executable) }

// UpgradePath is where releases are downloaded, like other Agent upgrade files.
func (s *Store) UpgradePath() string { return filepath.Join(s.WorkDir, "tmp", s.Executable) }

func (s *Store) versionPath() string { return s.UpgradePath() + ".version" }

func (s *Store) previousPath() string { return s.Path() + ".previous" }

func (s *Store) log(format string, args ...any) {
	if s.Log != nil {
		s.Log(format, args...)
	}
}

func executableExists(path string) bool {
	st, err := os.Stat(path)
	return err == nil && st.Mode().IsRegular() && st.Size() > 0
}

func (s *Store) get(ctx context.Context, address string) (*http.Response, error) {
	req, err := http.NewRequestWithContext(ctx, http.MethodGet, address, nil)
	if err != nil {
		return nil, err
	}
	client := s.Client
	if client == nil {
		client = &http.Client{Timeout: 2 * time.Minute}
	}
	resp, err := client.Do(req)
	if err != nil {
		return nil, err
	}
	if resp.StatusCode != http.StatusOK {
		resp.Body.Close()
		return nil, fmt.Errorf("HTTP status %d from %s", resp.StatusCode, address)
	}
	return resp, nil
}

// Download reads the manifest and, when its version differs from the last
// downloaded one, downloads the executable into the upgrade directory. It never
// touches the executable in use.
func (s *Store) Download(ctx context.Context, address string) (bool, error) {
	manifestCtx, cancel := context.WithTimeout(ctx, 10*time.Second)
	defer cancel()
	resp, err := s.get(manifestCtx, address)
	if err != nil {
		return false, fmt.Errorf("read manifest: %w", err)
	}
	data, err := io.ReadAll(io.LimitReader(resp.Body, 1<<20))
	resp.Body.Close()
	if err != nil {
		return false, fmt.Errorf("read manifest: %w", err)
	}
	var m Manifest
	if err := json.Unmarshal(data, &m); err != nil {
		return false, fmt.Errorf("parse manifest: %w", err)
	}
	a, ok := m.Artifacts[runtime.GOOS+"/"+runtime.GOARCH]
	if !ok || a.URL == "" {
		return false, fmt.Errorf("manifest has no artifact for %s/%s", runtime.GOOS, runtime.GOARCH)
	}
	// The manifest version identifies the artifact, even across URL changes.
	// Publishers must change it when switching binaries or editions.
	if old, err := os.ReadFile(s.versionPath()); err == nil &&
		strings.TrimSpace(string(old)) == m.Version && executableExists(s.UpgradePath()) {
		return false, nil
	}
	base, err := url.Parse(address)
	if err != nil {
		return false, err
	}
	ref, err := url.Parse(a.URL)
	if err != nil {
		return false, err
	}
	if err := s.fetch(ctx, base.ResolveReference(ref).String(), a); err != nil {
		return false, err
	}
	if err := os.WriteFile(s.versionPath(), []byte(m.Version), 0600); err != nil {
		return true, err
	}
	s.log("collector %s downloaded to %s", m.Version, s.UpgradePath())
	return true, nil
}

func (s *Store) fetch(ctx context.Context, address string, a Artifact) error {
	if err := os.MkdirAll(filepath.Dir(s.UpgradePath()), 0755); err != nil {
		return err
	}
	partial := s.UpgradePath() + ".download"
	_ = os.Remove(partial)
	defer os.Remove(partial)
	out, err := os.OpenFile(partial, os.O_WRONLY|os.O_CREATE|os.O_TRUNC, 0755)
	if err != nil {
		return err
	}
	defer out.Close()
	resp, err := s.get(ctx, address)
	if err != nil {
		return fmt.Errorf("download collector: %w", err)
	}
	defer resp.Body.Close()
	hash := sha256.New()
	n, err := io.Copy(io.MultiWriter(out, hash), resp.Body)
	if err != nil {
		return fmt.Errorf("download collector: %w", err)
	}
	if n == 0 {
		return errors.New("downloaded collector is empty")
	}
	if a.Size > 0 && n != a.Size {
		return fmt.Errorf("downloaded collector size %d, manifest size %d", n, a.Size)
	}
	if a.SHA256 != "" && !strings.EqualFold(hex.EncodeToString(hash.Sum(nil)), a.SHA256) {
		return errors.New("downloaded collector sha256 differs from manifest")
	}
	if err := out.Close(); err != nil {
		return err
	}
	// An interrupted cache replacement must never pair new bytes with an old version.
	if err := os.Remove(s.versionPath()); err != nil && !os.IsNotExist(err) {
		return err
	}
	return renameWithRetry(partial, s.UpgradePath())
}

// renameWithRetry tolerates short-lived handles held by Windows antivirus or
// indexing on freshly written files.
func renameWithRetry(from, to string) error {
	var err error
	for attempt := 1; attempt <= 10; attempt++ {
		if err = os.Rename(from, to); err == nil {
			return nil
		}
		time.Sleep(time.Duration(attempt) * 100 * time.Millisecond)
	}
	return err
}

// Install copies the downloaded release over the executable in use when they
// differ. A running copy is killed first; on Windows a still-locked file is
// renamed to .old, which is deleted on the next startup.
func (s *Store) Install() error {
	_ = os.Remove(s.Path() + ".old")
	if !executableExists(s.UpgradePath()) {
		return nil
	}
	if err := codesign.Verify(s.UpgradePath()); err != nil {
		// Fetch a fresh copy on retry if the cached artifact is not trusted.
		_ = os.Remove(s.versionPath())
		return fmt.Errorf("verify downloaded collector: %w", err)
	}
	newSum, err := fileMd5(s.UpgradePath())
	if err != nil {
		return err
	}
	if oldSum, err := fileMd5(s.Path()); err == nil && oldSum == newSum {
		return nil
	}
	// Keep one complete backup until the replacement reports ready. Preserve
	// an existing backup if the Agent stopped during an earlier upgrade.
	if executableExists(s.Path()) && !executableExists(s.previousPath()) {
		if err := replaceFile(s.Path(), s.previousPath()); err != nil {
			return fmt.Errorf("back up installed collector: %w", err)
		}
	}
	terminate := s.Terminate
	if terminate == nil {
		terminate = terminateExecutable
	}
	if killed := terminate(s.Path()); killed > 0 {
		s.log("killed %d process(es) running %s before replacing it", killed, s.Path())
	}
	var lastErr error
	for attempt := 1; attempt <= 10; attempt++ {
		if lastErr = replaceFile(s.UpgradePath(), s.Path()); lastErr == nil {
			s.log("collector replaced: %s", s.Path())
			return nil
		}
		time.Sleep(time.Duration(attempt) * 200 * time.Millisecond)
	}
	return fmt.Errorf("replace %s: %w", s.Path(), lastErr)
}

// replaceFile writes src next to dst and renames it over dst. If dst is locked
// (a running Windows .exe), dst is renamed aside first; that is allowed even
// while the image is mapped.
func replaceFile(src, dst string) error {
	staged := dst + ".new"
	if err := copyFile(src, staged); err != nil {
		_ = os.Remove(staged)
		return err
	}
	if err := os.Rename(staged, dst); err == nil {
		return nil
	}
	old := dst + ".old"
	_ = os.Remove(old)
	if err := os.Rename(dst, old); err != nil && !os.IsNotExist(err) {
		_ = os.Remove(staged)
		return err
	}
	if err := os.Rename(staged, dst); err != nil {
		_ = os.Rename(old, dst)
		_ = os.Remove(staged)
		return err
	}
	return nil
}

func copyFile(src, dst string) error {
	in, err := os.Open(src)
	if err != nil {
		return err
	}
	defer in.Close()
	out, err := os.OpenFile(dst, os.O_WRONLY|os.O_CREATE|os.O_TRUNC, 0755)
	if err != nil {
		return err
	}
	if _, err := io.Copy(out, in); err != nil {
		out.Close()
		return err
	}
	if err := out.Sync(); err != nil {
		out.Close()
		return err
	}
	return out.Close()
}

func fileMd5(path string) (string, error) {
	f, err := os.Open(path)
	if err != nil {
		return "", err
	}
	defer f.Close()
	h := md5.New()
	if _, err := io.Copy(h, f); err != nil {
		return "", err
	}
	return hex.EncodeToString(h.Sum(nil)), nil
}
