package component

import (
	"bufio"
	"context"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"os"
	"os/exec"
	"sync"
	"time"

	"github.com/TencentBlueKing/bk-ci/agent/src/pkg/util/codesign"
	"github.com/TencentBlueKing/bk-ci/agent/src/pkg/util/process"
)

type Limits struct {
	MemoryBytes  uint64
	CPUPercent   uint32
	Processes    uint32
	CgroupParent string
	// Warn reports degraded containment, e.g. Linux without usable cgroup v2.
	Warn func(string, ...any) `json:"-"`
}
type Process struct {
	cmd         *exec.Cmd
	input       io.WriteCloser
	done        chan struct{}
	ready       chan error
	err         error
	containment *containment
	stopOnce    sync.Once
}

// Start never places identities or credentials on the command line. The child
// must wait for a single newline-delimited JSON message before doing any work.
func Start(ctx context.Context, path, workDir string, args, env []string, bootstrap any, limits Limits, stdout io.Writer) (*Process, error) {
	data, err := json.Marshal(bootstrap)
	if err != nil {
		return nil, err
	}
	if len(data) > 64<<10 {
		return nil, errors.New("component bootstrap exceeds 64 KiB")
	}
	// Covers packaged binaries, supervisor restarts and diagnostic sessions.
	if err := codesign.Verify(path); err != nil {
		return nil, fmt.Errorf("verify installed collector: %w", err)
	}
	cmd := exec.Command(path, args...)
	cmd.Dir, cmd.Env = workDir, append(os.Environ(), env...)
	group, err := prepare(cmd, limits)
	if err != nil {
		return nil, err
	}
	input, err := cmd.StdinPipe()
	if err != nil {
		group.close()
		return nil, err
	}
	var output io.ReadCloser
	if stdout == nil {
		output, err = cmd.StdoutPipe()
		if err != nil {
			input.Close()
			group.close()
			return nil, err
		}
	} else {
		cmd.Stdout = stdout
	}
	// Leave Stderr nil so os/exec opens the null device. A descendant holding
	// stderr open must not keep cmd.Wait blocked after the collector exits.
	// 采集器属于观测组件而非控制面：以普通优先级启动，不继承控制面的负 nice / OOM 保护，
	// 资源上限由 limits（cgroup / Job Object）约束。
	if err := process.StartCmd(cmd); err != nil {
		input.Close()
		if output != nil {
			output.Close()
		}
		group.close()
		return nil, err
	}
	p := &Process{cmd: cmd, input: input, done: make(chan struct{}), ready: make(chan error, 1), containment: group}
	if err := group.attach(cmd); err != nil {
		_ = cmd.Process.Kill()
		_ = cmd.Wait()
		input.Close()
		if output != nil {
			output.Close()
		}
		group.close()
		return nil, err
	}
	go func() { p.err = cmd.Wait(); close(p.done) }()
	if output != nil {
		go func() {
			defer output.Close()
			reader := bufio.NewReaderSize(output, 4096)
			line, err := reader.ReadSlice('\n')
			if err == nil && string(line) != "{\"ready\":true}\n" {
				err = errors.New("invalid component readiness response")
			}
			p.ready <- err
			// Native Telegraf outputs do not write metrics here; drain bounded chunks.
			_, _ = io.Copy(io.Discard, reader)
		}()
	} else {
		p.ready <- nil
	}
	written := make(chan error, 1)
	go func() { _, err := input.Write(append(data, '\n')); written <- err }()
	timer := time.NewTimer(15 * time.Second)
	defer timer.Stop()
	select {
	case err := <-written:
		if err != nil {
			p.Stop()
			return nil, err
		}
	case <-p.done:
		p.Stop()
		return nil, errors.New("component exited before bootstrap")
	case <-ctx.Done():
		p.Stop()
		return nil, ctx.Err()
	case <-timer.C:
		p.Stop()
		return nil, errors.New("component bootstrap timeout")
	}
	return p, nil
}
func (p *Process) WaitReady(ctx context.Context) error {
	timer := time.NewTimer(20 * time.Second)
	defer timer.Stop()
	select {
	case err := <-p.ready:
		return err
	case <-p.done:
		return fmt.Errorf("component exited during startup: %v", p.err)
	case <-ctx.Done():
		return ctx.Err()
	case <-timer.C:
		return errors.New("component readiness timeout")
	}
}
func (p *Process) Done() <-chan struct{} { return p.done }
func (p *Process) Err() error            { <-p.done; return p.err }
func (p *Process) Stop() {
	p.stopOnce.Do(func() {
		_ = p.input.Close()
		select {
		case <-p.done:
		case <-time.After(10 * time.Second):
			p.containment.kill(p.cmd)
			_ = p.cmd.Process.Kill()
			<-p.done
		}
		// Also kill background descendants after the executable has exited normally.
		p.containment.kill(p.cmd)
		p.containment.close()
	})
}
