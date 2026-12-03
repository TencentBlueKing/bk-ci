//go:build windows

package component

import (
	"errors"
	"fmt"
	"os/exec"
	"runtime"
	"syscall"
	"unsafe"

	"golang.org/x/sys/windows"
)

type containment struct{ job windows.Handle }

func prepare(cmd *exec.Cmd, limits Limits) (*containment, error) {
	job, err := windows.CreateJobObject(nil, nil)
	if err != nil {
		return nil, err
	}
	fail := func(err error) (*containment, error) { windows.CloseHandle(job); return nil, err }
	flags := uint32(windows.JOB_OBJECT_LIMIT_KILL_ON_JOB_CLOSE)
	info := windows.JOBOBJECT_EXTENDED_LIMIT_INFORMATION{}
	if limits.MemoryBytes > 0 {
		flags |= windows.JOB_OBJECT_LIMIT_JOB_MEMORY
		info.JobMemoryLimit = uintptr(limits.MemoryBytes)
	}
	if limits.Processes > 0 {
		flags |= windows.JOB_OBJECT_LIMIT_ACTIVE_PROCESS
		info.BasicLimitInformation.ActiveProcessLimit = limits.Processes
	}
	info.BasicLimitInformation.LimitFlags = flags
	if _, err := windows.SetInformationJobObject(job, windows.JobObjectExtendedLimitInformation, uintptr(unsafe.Pointer(&info)), uint32(unsafe.Sizeof(info))); err != nil {
		return fail(err)
	}
	if limits.CPUPercent > 0 {
		// JOB_OBJECT_CPU_RATE_CONTROL_ENABLE|HARD_CAP. The rate is in 1/100 % of
		// the whole machine; convert "percent of one core" so Linux cpu.max and
		// Windows mean the same thing.
		rate := limits.CPUPercent * 100 / uint32(max(runtime.NumCPU(), 1))
		cpu := struct{ Flags, Rate uint32 }{1 | 4, min(max(rate, 1), 10000)}
		if _, err := windows.SetInformationJobObject(job, windows.JobObjectCpuRateControlInformation, uintptr(unsafe.Pointer(&cpu)), uint32(unsafe.Sizeof(cpu))); err != nil {
			return fail(err)
		}
	}
	// Start suspended so the collector cannot run, or spawn children, before it
	// is inside the job; attach resumes it after AssignProcessToJobObject.
	cmd.SysProcAttr = &syscall.SysProcAttr{HideWindow: true, CreationFlags: windows.BELOW_NORMAL_PRIORITY_CLASS | windows.CREATE_SUSPENDED}
	return &containment{job: job}, nil
}

func (c *containment) attach(cmd *exec.Cmd) error {
	pid := uint32(cmd.Process.Pid)
	h, err := windows.OpenProcess(windows.PROCESS_SET_QUOTA|windows.PROCESS_TERMINATE, false, pid)
	if err != nil {
		return err
	}
	defer windows.CloseHandle(h)
	if err := windows.AssignProcessToJobObject(c.job, h); err != nil {
		return fmt.Errorf("assign component job: %w", err)
	}
	return resumeProcess(pid)
}

// resumeProcess resumes the initial thread of a CREATE_SUSPENDED process.
// os/exec does not expose the thread handle, so locate it via a snapshot.
func resumeProcess(pid uint32) error {
	snapshot, err := windows.CreateToolhelp32Snapshot(windows.TH32CS_SNAPTHREAD, 0)
	if err != nil {
		return fmt.Errorf("snapshot component threads: %w", err)
	}
	defer windows.CloseHandle(snapshot)
	entry := windows.ThreadEntry32{Size: uint32(unsafe.Sizeof(windows.ThreadEntry32{}))}
	resumed := false
	for err = windows.Thread32First(snapshot, &entry); err == nil; err = windows.Thread32Next(snapshot, &entry) {
		if entry.OwnerProcessID != pid {
			continue
		}
		thread, err := windows.OpenThread(windows.THREAD_SUSPEND_RESUME, false, entry.ThreadID)
		if err != nil {
			return fmt.Errorf("open component thread: %w", err)
		}
		_, err = windows.ResumeThread(thread)
		windows.CloseHandle(thread)
		if err != nil {
			return fmt.Errorf("resume component thread: %w", err)
		}
		resumed = true
	}
	if !resumed {
		return errors.New("component main thread not found")
	}
	return nil
}

func (c *containment) kill(_ *exec.Cmd) { _ = windows.TerminateJobObject(c.job, 1) }
func (c *containment) close()           { _ = windows.CloseHandle(c.job) }
