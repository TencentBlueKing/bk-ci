package component

import (
	"os"
	"path/filepath"
	"runtime"
	"strings"
	"time"

	"github.com/shirou/gopsutil/v4/process"
)

// terminateExecutable kills every process whose image is exactly path and
// waits briefly for them to exit. Matching the full executable path, not a pid
// file or process name, never touches another installation's collector or a
// process that reused a recorded pid.
func terminateExecutable(path string) int {
	target := normalizePath(path)
	procs, err := process.Processes()
	if err != nil {
		return 0
	}
	self := int32(os.Getpid())
	var killed []*process.Process
	for _, p := range procs {
		if p.Pid == self {
			continue
		}
		exe, err := p.Exe()
		if err != nil || normalizePath(exe) != target {
			continue
		}
		if p.Kill() == nil {
			killed = append(killed, p)
		}
	}
	deadline := time.Now().Add(10 * time.Second)
	for _, p := range killed {
		for time.Now().Before(deadline) {
			if running, err := p.IsRunning(); err != nil || !running {
				break
			}
			time.Sleep(100 * time.Millisecond)
		}
	}
	return len(killed)
}

func normalizePath(path string) string {
	if resolved, err := filepath.EvalSymlinks(path); err == nil {
		path = resolved
	}
	if abs, err := filepath.Abs(path); err == nil {
		path = abs
	}
	path = filepath.Clean(path)
	if runtime.GOOS == "windows" {
		path = strings.ToLower(path)
	}
	return path
}
