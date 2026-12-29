//go:build windows

package wintask

import (
	"os/exec"
	"testing"
)

// 只需与 sc query 相同的查询权限。普通服务账号不能以 ALL_ACCESS 打开 SCM。
func TestFindServiceWithQueryAccess(t *testing.T) {
	const name = "EventLog"
	if err := exec.Command("sc.exe", "query", name).Run(); err != nil {
		t.Skipf("cannot query Windows Event Log service: %v", err)
	}
	if !FindService(name) {
		t.Fatal("a readable service must be detected without administrator rights")
	}
	if FindService("devops_agent_missing_94ba7f98247a") {
		t.Fatal("nonexistent service reported as installed")
	}
}
