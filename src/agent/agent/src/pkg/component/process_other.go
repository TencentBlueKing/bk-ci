//go:build !windows && !linux

package component

import (
	"os/exec"
	"syscall"
)

type containment struct{}

func prepare(cmd *exec.Cmd, _ Limits) (*containment, error) {
	cmd.SysProcAttr = &syscall.SysProcAttr{Setpgid: true}
	return &containment{}, nil
}
func (*containment) attach(cmd *exec.Cmd) error {
	return syscall.Setpriority(syscall.PRIO_PROCESS, cmd.Process.Pid, 10)
}
func (*containment) kill(cmd *exec.Cmd) {
	if cmd.Process != nil {
		_ = syscall.Kill(-cmd.Process.Pid, syscall.SIGKILL)
	}
}
func (*containment) close() {}
