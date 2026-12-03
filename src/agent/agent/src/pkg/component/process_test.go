package component

import (
	"bufio"
	"context"
	"fmt"
	"io"
	"os"
	"os/exec"
	"runtime"
	"testing"
	"time"
)

func TestComponentHelper(t *testing.T) {
	mode := os.Getenv("BKCI_COMPONENT_TEST")
	if mode == "" {
		return
	}
	if mode == "hold-stderr" {
		time.Sleep(30 * time.Second)
		os.Exit(0)
	}
	if _, err := bufio.NewReader(os.Stdin).ReadBytes('\n'); err != nil {
		os.Exit(2)
	}
	if mode == "invalid" {
		fmt.Println("invalid ready")
	} else {
		if mode == "spawn" {
			child := exec.Command(os.Args[0], "-test.run=^TestComponentHelper$")
			child.Env = append(os.Environ(), "BKCI_COMPONENT_TEST=hold-stderr")
			child.Stderr = os.Stderr
			if err := child.Start(); err != nil {
				os.Exit(2)
			}
		}
		fmt.Println("{\"ready\":true}")
	}
	_, _ = io.Copy(io.Discard, os.Stdin)
	os.Exit(0)
}

func TestCollectorExitWithInheritedStderr(t *testing.T) {
	p, err := Start(t.Context(), os.Args[0], t.TempDir(), []string{"-test.run=^TestComponentHelper$"},
		[]string{"BKCI_COMPONENT_TEST=spawn"}, nil, Limits{Processes: 8}, nil)
	if err != nil {
		t.Fatal(err)
	}
	defer p.Stop()
	if err := p.WaitReady(t.Context()); err != nil {
		t.Fatal(err)
	}
	// EOF makes the collector exit while its child still owns stderr.
	if err := p.input.Close(); err != nil {
		t.Fatal(err)
	}
	select {
	case <-p.Done():
		if err := p.Err(); err != nil {
			t.Fatal(err)
		}
	case <-time.After(5 * time.Second):
		t.Fatal("collector exit blocked on descendant stderr")
	}
}
func TestProcessReadyAndStop(t *testing.T) {
	if runtime.GOOS != "windows" {
		t.Skip("resource containment requires an explicitly delegated Linux cgroup on CI")
	}
	ctx, cancel := context.WithTimeout(context.Background(), 30*time.Second)
	defer cancel()
	p, err := Start(ctx, os.Args[0], t.TempDir(), []string{"-test.run=^TestComponentHelper$"}, []string{"BKCI_COMPONENT_TEST=ready"}, map[string]any{"schema": 1}, Limits{MemoryBytes: 256 << 20, CPUPercent: 10, Processes: 8}, nil)
	if err != nil {
		t.Fatal(err)
	}
	defer p.Stop()
	if err := p.WaitReady(ctx); err != nil {
		t.Fatal(err)
	}
	p.Stop()
	select {
	case <-p.Done():
	case <-time.After(time.Second):
		t.Fatal("child remains after Stop")
	}
}
func TestInvalidReadyRejected(t *testing.T) {
	if runtime.GOOS != "windows" {
		t.Skip("requires delegated resource controller")
	}
	ctx, cancel := context.WithTimeout(context.Background(), 30*time.Second)
	defer cancel()
	p, err := Start(ctx, os.Args[0], t.TempDir(), []string{"-test.run=^TestComponentHelper$"}, []string{"BKCI_COMPONENT_TEST=invalid"}, map[string]any{}, Limits{MemoryBytes: 256 << 20, Processes: 8}, nil)
	if err != nil {
		t.Fatal(err)
	}
	defer p.Stop()
	if err := p.WaitReady(ctx); err == nil {
		t.Fatal("invalid readiness accepted")
	}
}
