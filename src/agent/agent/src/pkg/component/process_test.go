package component

import (
	"bufio"
	"context"
	"fmt"
	"io"
	"os"
	"runtime"
	"testing"
	"time"
)

func TestComponentHelper(t *testing.T) {
	mode := os.Getenv("BKCI_COMPONENT_TEST")
	if mode == "" {
		return
	}
	if _, err := bufio.NewReader(os.Stdin).ReadBytes('\n'); err != nil {
		os.Exit(2)
	}
	if mode == "invalid" {
		fmt.Println("invalid ready")
	} else {
		fmt.Println("{\"ready\":true}")
	}
	_, _ = io.Copy(io.Discard, os.Stdin)
	os.Exit(0)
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
