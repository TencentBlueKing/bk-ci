package component

import (
	"context"
	"encoding/json"
	"net/http"
	"net/http/httptest"
	"os"
	"path/filepath"
	"testing"
	"time"
)

// Explicit opt-in: this launches only the local test artifact and sends metrics
// exclusively to a loopback HTTP fixture, never to the real BK-CI backend.
func TestRealCollectorDirectHTTP(t *testing.T) {
	exe := os.Getenv("BKCI_TEST_COLLECTOR")
	if exe == "" {
		t.Skip("set BKCI_TEST_COLLECTOR to a locally built executable")
	}
	ctx, cancel := context.WithTimeout(context.Background(), 90*time.Second)
	defer cancel()
	received := make(chan []byte, 4)
	srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		if r.URL.Path == "/custom" {
			_, _ = w.Write([]byte("custom_load value=7.5\n"))
			return
		}
		if r.URL.Path != "/ms/environment/api/buildAgent/agent/thirdPartyAgent/agents/metrics" {
			t.Errorf("unexpected path %s", r.URL.Path)
		}
		var msg json.RawMessage
		if err := json.NewDecoder(r.Body).Decode(&msg); err != nil {
			t.Error(err)
		}
		select {
		case received <- msg:
		default:
		}
		w.WriteHeader(204)
	}))
	defer srv.Close()
	dir := t.TempDir()
	ext := "[[inputs.bkci_external]]\nurl = " + string(mustJSON(srv.URL+"/custom")) + "\ndata_format = \"influx\"\nfield_prefix = \"custom_\"\n"
	if err := os.WriteFile(filepath.Join(dir, "collector.conf"), []byte(ext), 0600); err != nil {
		t.Fatal(err)
	}
	p, err := Start(ctx, exe, dir, nil, nil, map[string]any{"schema": 1, "work_dir": dir, "gateway": srv.URL, "project_id": "test", "agent_id": "a1"}, Limits{MemoryBytes: 256 << 20, CPUPercent: 10, Processes: 16}, nil)
	if err != nil {
		t.Fatal(err)
	}
	defer p.Stop()
	if err := p.WaitReady(ctx); err != nil {
		t.Fatal(err)
	}
	found, builtin := false, false
	for !found || !builtin {
		select {
		case <-ctx.Done():
			t.Fatal("no expected metrics received before deadline")
		case <-p.Done():
			t.Fatalf("collector exited early: %v", p.Err())
		case data := <-received:
			var body struct {
				Metrics []struct {
					Name   string
					Fields map[string]any
				}
			}
			if err := json.Unmarshal(data, &body); err != nil {
				t.Fatal(err)
			}
			for _, m := range body.Metrics {
				if m.Name == "mem" && m.Fields["total"] != nil {
					builtin = true
				}
				if m.Name == "env" && m.Fields["custom_value"] == 7.5 {
					found = true
				}
			}
		}
	}
	t.Log("native HTTP output received built-in and third-party metrics directly from child")
	p.Stop()
	if err := p.Err(); err != nil {
		t.Fatalf("collector did not stop cleanly on stdin EOF: %v", err)
	}
}
func mustJSON(v any) []byte {
	b, err := json.Marshal(v)
	if err != nil {
		panic(err)
	}
	return b
}
