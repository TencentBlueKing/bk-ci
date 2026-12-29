//go:build windows

package wintask

import (
	"errors"
	"fmt"
	"path/filepath"
	"strings"
	"time"

	"golang.org/x/sys/windows"
	"golang.org/x/sys/windows/svc"
	"golang.org/x/sys/windows/svc/mgr"
)

// OpenDesktopService 在切换到 TASK 前一次性取得停启、删除和回滚所需的权限。
// 只接管本安装目录的 Daemon 服务。
func OpenDesktopService(dir, name string) (*mgr.Service, error) {
	scm, err := windows.OpenSCManager(nil, nil, windows.SC_MANAGER_CONNECT)
	if err != nil {
		return nil, err
	}
	defer windows.CloseServiceHandle(scm)
	ptr, err := windows.UTF16PtrFromString(name)
	if err != nil {
		return nil, err
	}
	h, err := windows.OpenService(scm, ptr, windows.SERVICE_QUERY_CONFIG|windows.SERVICE_QUERY_STATUS|
		windows.SERVICE_STOP|windows.SERVICE_START|windows.DELETE)
	if err != nil {
		return nil, err
	}
	service := &mgr.Service{Name: name, Handle: h}
	cfg, err := service.Config()
	if err != nil {
		service.Close()
		return nil, fmt.Errorf("query service %s: %w", name, err)
	}
	if !strings.EqualFold(filepath.Clean(strings.Trim(cfg.BinaryPathName, `"`)), filepath.Join(dir, "devopsDaemon.exe")) {
		service.Close()
		return nil, errors.New("service path does not match this installation")
	}
	return service, nil
}

// WaitServiceState 等待 SCM 确认状态，避免把已受理的请求当作服务已完成停启。
func WaitServiceState(service *mgr.Service, state svc.State) error {
	deadline := time.Now().Add(15 * time.Second)
	for time.Now().Before(deadline) {
		status, err := service.Query()
		if err != nil {
			return err
		}
		if status.State == state {
			return nil
		}
		time.Sleep(200 * time.Millisecond)
	}
	return fmt.Errorf("timeout waiting for service %s to reach state %d", service.Name, state)
}

// WithRollbackError keeps the original error and reports cleanup failures on Go 1.19.
func WithRollbackError(cause, rollback error) error {
	if rollback == nil {
		return cause
	}
	if cause == nil {
		return rollback
	}
	return fmt.Errorf("%w (rollback: %v)", cause, rollback)
}
