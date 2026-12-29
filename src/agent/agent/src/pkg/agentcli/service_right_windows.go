//go:build windows
// +build windows

package agentcli

import (
	"errors"
	"fmt"
	"strings"
	"unsafe"

	"golang.org/x/sys/windows"
)

const (
	serviceLogonRight   = "SeServiceLogonRight"
	policyCreateAccount = 0x10
	policyLookupNames   = 0x800
)

var (
	procLsaEnumerateAccountRights = modadvapi32.NewProc("LsaEnumerateAccountRights")
	procLsaAddAccountRights       = modadvapi32.NewProc("LsaAddAccountRights")
	procLsaRemoveAccountRights    = modadvapi32.NewProc("LsaRemoveAccountRights")
)

// 仅在服务登录返回 1385 后执行。已有直接授权仍登录失败时，不能通过重复授权解决，
// 更不能在回滚时撤销其他服务依赖的权限。
func grantServiceLogon(sid *windows.SID) (func() error, error) {
	policy, err := lsaOpenPolicy(policyLookupNames | policyCreateAccount)
	if err != nil {
		return nil, err
	}
	defer procLsaClose.Call(policy)
	var rights *windows.NTUnicodeString
	var count uint32
	status, _, _ := procLsaEnumerateAccountRights.Call(policy, uintptr(unsafe.Pointer(sid)),
		uintptr(unsafe.Pointer(&rights)), uintptr(unsafe.Pointer(&count)))
	switch windows.NTStatus(status) {
	case windows.STATUS_OBJECT_NAME_NOT_FOUND:
		// 从未分配过任何本地权限的账号还没有 LSA 记录。
	case 0:
		defer procLsaFreeMemory.Call(uintptr(unsafe.Pointer(rights)))
		for _, right := range unsafe.Slice(rights, count) {
			if strings.EqualFold(right.String(), serviceLogonRight) || strings.EqualFold(right.String(), "SeDenyServiceLogonRight") {
				return nil, errors.New("service logon denied, check local and domain deny policies")
			}
		}
	default:
		return nil, fmt.Errorf("query account rights: %w", windows.NTStatus(status).Errno())
	}
	right := toLsaString(serviceLogonRight)
	status, _, _ = procLsaAddAccountRights.Call(policy, uintptr(unsafe.Pointer(sid)),
		uintptr(unsafe.Pointer(&right)), 1)
	if status != 0 {
		return nil, windows.NTStatus(status).Errno()
	}
	return func() error {
		handle, err := lsaOpenPolicy(policyLookupNames)
		if err != nil {
			return err
		}
		defer procLsaClose.Call(handle)
		// AllRights=false，只移除本次安装新增的一项。
		result, _, _ := procLsaRemoveAccountRights.Call(handle, uintptr(unsafe.Pointer(sid)), 0,
			uintptr(unsafe.Pointer(&right)), 1)
		if result != 0 {
			return windows.NTStatus(result).Errno()
		}
		return nil
	}, nil
}
