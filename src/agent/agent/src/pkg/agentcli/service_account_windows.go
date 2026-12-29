//go:build windows
// +build windows

package agentcli

import (
	"bytes"
	"encoding/base64"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"os"
	"path/filepath"
	"strings"
	"time"
	"unsafe"

	"golang.org/x/sys/windows"
	"golang.org/x/sys/windows/svc"
	"golang.org/x/sys/windows/svc/mgr"
)

type serviceCredentials struct {
	Username string
	Password string
}

// PowerShell 5.1 的原生管道默认使用 ASCII。只接受一个 Base64 编码的 UTF-8 JSON 对象，
// 不将原始输入或解析错误（可能包含密码片段）写入日志。
func readServiceCredentials(in io.Reader) (serviceCredentials, error) {
	const maxEncoded = 64 * 1024
	var c serviceCredentials
	data, err := io.ReadAll(io.LimitReader(in, maxEncoded+1))
	if err == nil && len(data) <= maxEncoded {
		// Windows PowerShell 5.1 在 UTF-8 控制台中有时会给原生管道加 BOM。
		data = bytes.TrimPrefix(data, []byte("\xef\xbb\xbf"))
		raw, err := base64.StdEncoding.DecodeString(string(bytes.TrimSpace(data)))
		if err == nil && json.Unmarshal(raw, &c) == nil && strings.TrimSpace(c.Username) != "" &&
			c.Password != "" && !strings.ContainsAny(c.Username+c.Password, "\x00\r\n") {
			return c, nil
		}
	}
	return serviceCredentials{}, errors.New(msg("invalid service credentials on stdin", "标准输入中的服务账号或密码无效"))
}

// 本机账号要显式限定到本机，避免与域内同名账号混淆。UPN 通过 SID 解析为 SCM 要求的 DOMAIN\user。
func serviceLookupName(account, computer string) string {
	if strings.HasPrefix(account, ".\\") || !strings.ContainsAny(account, "\\@") {
		return computer + "\\" + strings.TrimPrefix(account, ".\\")
	}
	return account
}

func (c serviceCredentials) resolve() (mgr.Config, *windows.SID, error) {
	computer, err := windows.ComputerName()
	if err != nil {
		return mgr.Config{}, nil, err
	}
	sid, _, kind, err := windows.LookupSID("", serviceLookupName(c.Username, computer))
	if err != nil {
		return mgr.Config{}, nil, fmt.Errorf(msg("resolve service account: %w", "解析服务账号失败: %w"), err)
	}
	if kind != windows.SidTypeUser {
		return mgr.Config{}, nil, errors.New(msg("service account must be a user", "服务登录账号必须是用户"))
	}
	user, domain, _, err := sid.LookupAccount("")
	if err != nil {
		return mgr.Config{}, nil, fmt.Errorf("resolve service logon name: %w", err)
	}
	return accountServiceConfig(computer, domain, user, c.Password), sid, nil
}

func accountServiceConfig(computer, domain, user, password string) mgr.Config {
	local := strings.EqualFold(domain, computer)
	if local {
		domain = "."
	}
	return mgr.Config{
		ServiceStartName: domain + "\\" + user,
		Password:         password,
		StartType:        mgr.StartAutomatic,
		ErrorControl:     mgr.ErrorNormal,
		DelayedAutoStart: !local,
	}
}

func checkServiceLogon(cfg mgr.Config, sid *windows.SID) error {
	const logon32LogonService = 5
	domain, user, _ := strings.Cut(cfg.ServiceStartName, "\\")
	var token windows.Token
	ok, _, err := procLogonUserW.Call(
		uintptr(unsafe.Pointer(windows.StringToUTF16Ptr(user))),
		uintptr(unsafe.Pointer(windows.StringToUTF16Ptr(domain))),
		uintptr(unsafe.Pointer(windows.StringToUTF16Ptr(cfg.Password))),
		logon32LogonService, logon32ProviderDefault, uintptr(unsafe.Pointer(&token)),
	)
	if ok == 0 {
		return err
	}
	defer token.Close()
	tu, err := token.GetTokenUser()
	if err != nil {
		return err
	}
	if !tu.User.Sid.Equals(sid) {
		return errors.New("service logon SID does not match the requested account")
	}
	return nil
}

func installServiceAccount(workDir string, in io.Reader) error {
	credentials, err := readServiceCredentials(in)
	if err != nil {
		return err
	}
	name, err := getServiceName(workDir)
	if err != nil {
		return err
	}
	path := filepath.Join(workDir, daemonBinary())
	if _, err := os.Stat(path); err != nil {
		return err
	}
	// 下载脚本只用于新安装。保留原注册及安装标记，避免误覆盖另一个账号或桌面任务。
	if _, err := os.Stat(filepath.Join(workDir, installTypeFile)); !os.IsNotExist(err) || serviceExists(name) || schtasksExists(name) {
		return errors.New(msg("existing installation found, check the installation directory, service and scheduled task",
			"检测到已有安装，请检查安装目录、同名服务和计划任务"))
	}
	cfg, sid, err := credentials.resolve()
	if err != nil {
		return err
	}
	scm, err := mgr.Connect()
	if err != nil {
		return fmt.Errorf(msg("open service manager as administrator: %w", "无法连接服务管理器，请用管理员身份安装: %w"), err)
	}
	defer scm.Disconnect()
	prepareWorkDir(workDir)

	return withServiceLogon(
		func() error { return checkServiceLogon(cfg, sid) },
		func() (func() error, error) { return grantServiceLogon(sid) },
		func() error {
			// 在首次启动前交给 SCM 保存凭据，绝不先用 LocalSystem 启动。
			service, err := scm.CreateService(name, path, cfg)
			if err != nil {
				return fmt.Errorf(msg("create service %s: %w", "创建服务 %s 失败: %w"), name, err)
			}
			defer service.Close()
			configureSCMRecovery(name)
			if err := startNewAccountService(workDir, service); err != nil {
				return err
			}
			printStep(msgf("Service %s is running under the specified account", "服务 %s 已使用指定账号启动", name))
			return nil
		},
	)
}

func withServiceLogon(check func() error, grant func() (func() error, error), install func() error) (err error) {
	err = check()
	if errors.Is(err, windows.ERROR_LOGON_TYPE_NOT_GRANTED) {
		undo, grantErr := grant()
		if grantErr != nil {
			return fmt.Errorf(msg("grant SeServiceLogonRight: %w", "授予“作为服务登录”权限失败: %w"), grantErr)
		}
		defer func() {
			if err != nil {
				if rollbackErr := undo(); rollbackErr != nil {
					err = fmt.Errorf("%w (undo SeServiceLogonRight: %v)", err, rollbackErr)
				}
			}
		}()
		err = check()
	}
	if err != nil {
		if errors.Is(err, windows.ERROR_LOGON_TYPE_NOT_GRANTED) {
			return fmt.Errorf(msg("service logon denied, check SeDenyServiceLogonRight and Group Policy: %w",
				"服务登录被拒绝，请检查“拒绝作为服务登录”和域策略: %w"), err)
		}
		return fmt.Errorf(msg("service logon failed: %w", "服务登录失败: %w"), err)
	}
	return install()
}

// reinstall 保留 .install_type。指定账号的密码仅由 SCM 保存，删除注册后无法恢复。
func reuseAccountService(workDir string) (bool, error) {
	name, err := getServiceName(workDir)
	if err != nil {
		return false, err
	}
	scm, err := mgr.Connect()
	if err != nil {
		return false, err
	}
	defer scm.Disconnect()
	s, err := scm.OpenService(name)
	if errors.Is(err, windows.ERROR_SERVICE_DOES_NOT_EXIST) {
		return false, nil
	}
	if err != nil {
		return false, err
	}
	defer s.Close()
	cfg, err := s.Config()
	if err != nil {
		return false, err
	}
	reuse, err := canReuseAccountService(workDir, cfg)
	if err != nil || !reuse {
		return false, err
	}
	prepareWorkDir(workDir)
	return true, startAccountService(s)
}

func canReuseAccountService(workDir string, cfg mgr.Config) (bool, error) {
	if strings.EqualFold(cfg.ServiceStartName, "LocalSystem") {
		return false, nil
	}
	path := filepath.Clean(strings.Trim(cfg.BinaryPathName, "\""))
	if !strings.EqualFold(path, filepath.Join(workDir, daemonBinary())) {
		return false, errors.New(msg("existing service points to a different executable", "已有服务的程序路径与安装目录不匹配"))
	}
	return true, nil
}

type accountService interface {
	Start(...string) error
	Query() (svc.Status, error)
	Control(svc.Cmd) (svc.Status, error)
	Delete() error
}

func startNewAccountService(dir string, service accountService) (err error) {
	marker := filepath.Join(dir, installTypeFile)
	written := false
	defer func() {
		if err == nil {
			return
		}
		if written {
			if _, e := service.Control(svc.Stop); e != nil && !errors.Is(e, windows.ERROR_SERVICE_NOT_ACTIVE) {
				err = fmt.Errorf("%w (stop new service: %v)", err, e)
			}
			if e := os.Remove(marker); e != nil {
				err = fmt.Errorf("%w (remove SERVICE marker: %v)", err, e)
			}
		}
		if e := service.Delete(); e != nil {
			err = fmt.Errorf("%w (delete new service: %v)", err, e)
		}
	}()
	f, err := os.OpenFile(marker, os.O_CREATE|os.O_EXCL|os.O_WRONLY, 0600)
	if err != nil {
		return err
	}
	written = true
	_, err = f.WriteString("SERVICE")
	closeErr := f.Close()
	if err != nil {
		return err
	}
	if closeErr != nil {
		return closeErr
	}
	return startAccountService(service)
}

func startAccountService(service accountService) error {
	if err := service.Start(); err != nil && !errors.Is(err, windows.ERROR_SERVICE_ALREADY_RUNNING) {
		return fmt.Errorf(msg("start service, check Service Control Manager events 7041/7038: %w",
			"启动服务失败，请检查系统日志中的 Service Control Manager 事件 7041/7038: %w"), err)
	}
	deadline := time.Now().Add(30 * time.Second)
	for time.Now().Before(deadline) {
		state, err := service.Query()
		if err != nil {
			return fmt.Errorf("query service: %w", err)
		}
		switch state.State {
		case svc.Running:
			return nil
		case svc.StartPending:
			time.Sleep(250 * time.Millisecond)
		default:
			return fmt.Errorf(msg("service did not start (state %d, Win32 %d), check directory permissions and devopsDaemon.log",
				"服务未启动 (状态 %d, Win32 %d)，请检查安装目录权限和 devopsDaemon.log"), state.State, state.Win32ExitCode)
		}
	}
	return errors.New(msg("timed out waiting for the service to reach RUNNING", "等待服务进入运行状态超时"))
}
