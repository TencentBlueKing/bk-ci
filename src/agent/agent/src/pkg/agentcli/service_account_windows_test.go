//go:build windows
// +build windows

package agentcli

import (
	"encoding/base64"
	"encoding/json"
	"errors"
	"os"
	"path/filepath"
	"strings"
	"testing"

	"golang.org/x/sys/windows"
	"golang.org/x/sys/windows/svc"
	"golang.org/x/sys/windows/svc/mgr"
)

func TestServiceCredentials(t *testing.T) {
	encode := func(c serviceCredentials) string {
		data, err := json.Marshal(c)
		if err != nil {
			t.Fatal(err)
		}
		return base64.StdEncoding.EncodeToString(data) + "\r\n"
	}
	want := serviceCredentials{"DOMAIN\\构建", " $'\"&|密碼 "}
	for _, prefix := range []string{"", "\ufeff"} {
		if got, err := readServiceCredentials(strings.NewReader(prefix + encode(want))); err != nil || got != want {
			t.Fatal("credentials did not round trip")
		}
	}
	for _, bad := range []string{
		"", "secret!", strings.Repeat("a", 65537),
		encode(serviceCredentials{"  ", "secret"}), encode(serviceCredentials{"user", ""}),
		encode(serviceCredentials{"user", "secret\x00"}), encode(serviceCredentials{"user\n", "secret"}),
	} {
		got, err := readServiceCredentials(strings.NewReader(bad))
		if err == nil || got != (serviceCredentials{}) || strings.Contains(err.Error(), "secret") {
			t.Fatal("invalid or partial credentials should fail without leaking input")
		}
	}
	if err := handleInstall(t.TempDir(), []string{"service-account", "secret"}); err == nil || strings.Contains(err.Error(), "secret") {
		t.Fatal("service credentials on the command line should be rejected")
	}
}

func TestServiceAccountConfig(t *testing.T) {
	for in, want := range map[string]string{
		"runner": "HOST\\runner", ".\\runner": "HOST\\runner",
		"DOM\\runner": "DOM\\runner", "runner@example.org": "runner@example.org",
	} {
		if got := serviceLookupName(in, "HOST"); got != want {
			t.Errorf("lookup %s = %s, want %s", in, got, want)
		}
	}
	for _, tc := range []struct {
		domain, name string
		delay        bool
	}{{"host", ".\\runner", false}, {"DOM", "DOM\\runner", true}} {
		cfg := accountServiceConfig("HOST", tc.domain, "runner", "test")
		if cfg.ServiceStartName != tc.name || cfg.Password != "test" || cfg.StartType != mgr.StartAutomatic || cfg.DelayedAutoStart != tc.delay {
			t.Errorf("incorrect service configuration for %s", tc.name)
		}
	}
}

func TestReuseAccountService(t *testing.T) {
	dir := t.TempDir()
	cfg := mgr.Config{ServiceStartName: ".\\runner", BinaryPathName: "\"" + filepath.Join(dir, daemonBinary()) + "\""}
	if reuse, err := canReuseAccountService(dir, cfg); !reuse || err != nil {
		t.Fatalf("should keep service account on reinstall: %v", err)
	}
	if _, err := canReuseAccountService(t.TempDir(), cfg); err == nil {
		t.Fatal("must not replace or start an unrelated named service")
	}
	cfg.ServiceStartName = "LocalSystem"
	if reuse, err := canReuseAccountService(dir, cfg); reuse || err != nil {
		t.Fatal("unexpected change to the default install path")
	}
}

func TestServiceLogon(t *testing.T) {
	denied := windows.ERROR_LOGON_TYPE_NOT_GRANTED
	badPassword := windows.ERROR_LOGON_FAILURE
	failed := errors.New("failed")
	for _, tc := range []struct {
		name                                  string
		first, grant, retry, install, wantErr error
		wantOps                               string
	}{
		{"already allowed", nil, nil, nil, nil, nil, "check install"},
		{"new grant", denied, nil, nil, nil, nil, "check grant check install"},
		{"bad password", badPassword, nil, nil, nil, badPassword, "check"},
		{"grant failed", denied, failed, nil, nil, failed, "check grant"},
		{"deny policy", denied, nil, denied, nil, denied, "check grant check undo"},
		{"rollback grant", denied, nil, nil, failed, failed, "check grant check install undo"},
		{"preserve existing grant", nil, nil, nil, failed, failed, "check install"},
	} {
		t.Run(tc.name, func(t *testing.T) {
			var ops []string
			check := func() error {
				ops = append(ops, "check")
				if len(ops) == 1 {
					return tc.first
				}
				return tc.retry
			}
			grant := func() (func() error, error) {
				ops = append(ops, "grant")
				return func() error { ops = append(ops, "undo"); return nil }, tc.grant
			}
			err := withServiceLogon(check, grant, func() error {
				ops = append(ops, "install")
				return tc.install
			})
			if !errors.Is(err, tc.wantErr) || strings.Join(ops, " ") != tc.wantOps {
				t.Errorf("got operations %v, err %v", ops, err)
			}
		})
	}
}

type fakeAccountService struct {
	dir                       string
	startErr                  error
	state                     svc.State
	started, stopped, deleted bool
}

func (s *fakeAccountService) Start(...string) error {
	s.started = true
	if readInstallTypeFile(s.dir) != "SERVICE" {
		return errors.New("SERVICE marker missing at startup")
	}
	return s.startErr
}

func (s *fakeAccountService) Query() (svc.Status, error) {
	state := s.state
	s.state = svc.Running
	return svc.Status{State: state}, nil
}

func (s *fakeAccountService) Control(cmd svc.Cmd) (svc.Status, error) {
	s.stopped = cmd == svc.Stop
	return svc.Status{}, nil
}

func (s *fakeAccountService) Delete() error {
	s.deleted = true
	return nil
}

func TestStartNewAccountService(t *testing.T) {
	for _, tc := range []struct {
		name, initial, final string
		startErr             error
		state                svc.State
		success              bool
	}{
		{"running", "", "SERVICE", nil, svc.Running, true},
		{"pending", "", "SERVICE", nil, svc.StartPending, true},
		{"logon failure", "", "", windows.ERROR_SERVICE_LOGON_FAILED, 0, false},
		{"exited", "", "", nil, svc.Stopped, false},
		{"preserve existing marker", "SESSION", "SESSION", nil, svc.Running, false},
	} {
		t.Run(tc.name, func(t *testing.T) {
			dir := t.TempDir()
			if tc.initial != "" {
				writeInstallType(dir, tc.initial)
			}
			s := &fakeAccountService{dir: dir, startErr: tc.startErr, state: tc.state}
			err := startNewAccountService(dir, s)
			if (err == nil) != tc.success || s.deleted == tc.success || s.started != (tc.initial == "") || s.stopped != (s.started && !tc.success) {
				t.Fatalf("wrong service lifecycle: %+v err=%v", s, err)
			}
			data, err := os.ReadFile(filepath.Join(dir, installTypeFile))
			if string(data) != tc.final || (tc.final == "") != os.IsNotExist(err) {
				t.Errorf("marker=%s err=%v", data, err)
			}
		})
	}
}
