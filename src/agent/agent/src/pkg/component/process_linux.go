//go:build linux

package component

import (
	"errors"
	"fmt"
	"io/fs"
	"os"
	"os/exec"
	"path/filepath"
	"strconv"
	"strings"
	"syscall"
	"time"
)

// containment uses a delegated cgroup v2 group when available. Without one it
// degrades to a process group: low priority, parent-death signal and group kill,
// but no aggregate CPU/memory/pids limits.
type containment struct {
	path string
	fd   *os.File
}

func prepare(cmd *exec.Cmd, limits Limits) (*containment, error) {
	c, err := prepareCgroup(cmd, limits)
	if err == nil {
		return c, nil
	}
	if limits.Warn != nil {
		limits.Warn("component cgroup unavailable, falling back to process group without resource limits: %v", err)
	}
	cmd.SysProcAttr = &syscall.SysProcAttr{Setpgid: true, Pdeathsig: syscall.SIGTERM}
	return &containment{}, nil
}

func prepareCgroup(cmd *exec.Cmd, limits Limits) (*containment, error) {
	// Only use an explicitly delegated parent (e.g. a systemd unit with
	// Delegate=yes). Creating groups in the root hierarchy behind systemd's back
	// is fragile: it needs root and conflicts with the service manager.
	parent := limits.CgroupParent
	if parent == "" {
		return nil, errors.New("devops.agent.collector.cgroup.parent not configured")
	}
	// Reap empty groups left after abrupt parent/host shutdown, but never touch
	// a populated group belonging to another Agent installation.
	entries, _ := os.ReadDir(parent)
	for _, entry := range entries {
		if entry.IsDir() && strings.HasPrefix(entry.Name(), "bkci-component-") {
			parts := strings.Split(entry.Name(), "-")
			if len(parts) != 4 {
				continue
			}
			pid, err := strconv.Atoi(parts[2])
			if err != nil || pid <= 0 || pidOwnsGroups(pid) {
				continue
			}
			path := filepath.Join(parent, entry.Name())
			events, err := os.ReadFile(filepath.Join(path, "cgroup.events"))
			if err == nil && strings.Contains(string(events), "populated 0") {
				removeEmptyGroups(path)
			}
		}
	}
	group := filepath.Join(parent, fmt.Sprintf("bkci-component-%d-%d", os.Getpid(), time.Now().UnixNano()))
	if err := os.Mkdir(group, 0700); err != nil {
		return nil, fmt.Errorf("create cgroup under %s: %w", parent, err)
	}
	c := &containment{path: group}
	fail := func(err error) (*containment, error) { c.close(); return nil, err }
	if _, err := os.Stat(filepath.Join(group, "cgroup.kill")); err != nil {
		return fail(fmt.Errorf("cgroup.kill unsupported: %w", err))
	}
	memory := limits.MemoryBytes
	if memory == 0 {
		memory = 256 << 20
	}
	cpu := limits.CPUPercent
	if cpu == 0 {
		cpu = 10
	}
	// pids.max counts tasks (OS threads), not processes; a Go program needs
	// several threads, so allow tasksPerProcess for each permitted process.
	processes := limits.Processes
	if processes == 0 {
		processes = 16
	}
	// cpu.max is "quota period": CPUPercent of one core.
	for key, value := range map[string]string{
		"memory.max": strconv.FormatUint(memory, 10), "memory.swap.max": "0",
		"cpu.max":  fmt.Sprintf("%d 100000", cpu*1000),
		"pids.max": strconv.FormatUint(uint64(processes)*tasksPerProcess, 10),
	} {
		if err := os.WriteFile(filepath.Join(group, key), []byte(value), 0600); err != nil {
			return fail(fmt.Errorf("set %s: %w", key, err))
		}
	}
	f, err := os.Open(group)
	if err != nil {
		return fail(err)
	}
	c.fd = f
	cmd.SysProcAttr = &syscall.SysProcAttr{Setpgid: true, Pdeathsig: syscall.SIGTERM, UseCgroupFD: true, CgroupFD: int(f.Fd())}
	cmd.Env = append(cmd.Env, "BKCI_COMPONENT_CGROUP="+group)
	return c, nil
}

func (c *containment) attach(cmd *exec.Cmd) error {
	if c.path != "" {
		return nil
	}
	// Process-group fallback: at least keep the collector below build priority.
	return syscall.Setpriority(syscall.PRIO_PROCESS, cmd.Process.Pid, 10)
}

func (c *containment) kill(cmd *exec.Cmd) {
	if c.path != "" {
		_ = os.WriteFile(filepath.Join(c.path, "cgroup.kill"), []byte("1"), 0600)
		return
	}
	if cmd.Process != nil {
		_ = syscall.Kill(-cmd.Process.Pid, syscall.SIGKILL)
	}
}

func (c *containment) close() {
	if c.path == "" {
		return
	}
	if c.fd != nil {
		c.fd.Close()
	}
	for i := 0; i < 20; i++ {
		removeEmptyGroups(c.path)
		if _, err := os.Stat(c.path); os.IsNotExist(err) {
			return
		}
		time.Sleep(50 * time.Millisecond)
	}
}

const tasksPerProcess = 8

// pidOwnsGroups reports whether pid is still an Agent that may own groups. A
// reused pid belonging to another program does not keep stale groups alive.
func pidOwnsGroups(pid int) bool {
	if syscall.Kill(pid, 0) == syscall.ESRCH {
		return false
	}
	exe, err := os.Readlink(fmt.Sprintf("/proc/%d/exe", pid))
	if err != nil {
		return true
	}
	self, err := os.Executable()
	return err != nil || filepath.Base(strings.TrimSuffix(exe, " (deleted)")) == filepath.Base(self)
}

func removeEmptyGroups(root string) {
	var dirs []string
	_ = filepath.WalkDir(root, func(path string, d fs.DirEntry, err error) error {
		if err == nil && d.IsDir() {
			dirs = append(dirs, path)
		}
		return nil
	})
	for i := len(dirs) - 1; i >= 0; i-- {
		_ = os.Remove(dirs[i])
	}
}
