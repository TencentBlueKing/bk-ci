//go:build !windows && !linux && !darwin
// +build !windows,!linux,!darwin

package process

import "os/exec"

func elevateCurrentProcess() {}

func revertCurrentProcess() {}

// StartCmd 在不支持优先级保护的平台上等价于 cmd.Start()。
func StartCmd(cmd *exec.Cmd) error { return cmd.Start() }

func ResetChildProcessPriority(_ int, _ bool) {}
