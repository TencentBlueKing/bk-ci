//go:build out && !loong64
// +build out,!loong64

package monitor

import (
	"context"
	"strings"
	"testing"
	"time"
)

func TestReporter_Report_OutAlwaysPostsLineProtocolToMetrix(t *testing.T) {
	setupTestGAgentConfig(t, "system.demo", "https://bkci.example.com/")

	var capturedURL string
	var capturedHeaders map[string]string
	var capturedBody []byte
	r := &Reporter{
		nowFn: func() time.Time { return fixedNow },
		doPost: func(ctx context.Context, url string, headers map[string]string, body []byte) (int, []byte, error) {
			capturedURL = url
			capturedHeaders = headers
			capturedBody = body
			return 204, nil, nil
		},
	}

	// 模拟开源版完整流程：input -> Rename(out) -> injectGlobalTags -> Report
	metrics := Rename([]Metric{{
		Name:      RenamedCPUDetail,
		Tags:      map[string]string{TagCPU: "cpu-total"},
		Fields:    map[string]interface{}{RenamedFieldUser: 12.5, RenamedFieldIdle: 87.5},
		Timestamp: fixedNow,
	}})
	injectGlobalTags(metrics)

	if err := r.Report(context.Background(), metrics); err != nil {
		t.Fatalf("Report: %v", err)
	}

	wantURL := "https://bkci.example.com" + ReportPathMetrix
	if capturedURL != wantURL {
		t.Errorf("out build should POST to %s, got %s", wantURL, capturedURL)
	}
	if capturedHeaders["Content-Type"] != ContentTypeLineProtocol {
		t.Errorf("Content-Type = %q, want %q", capturedHeaders["Content-Type"], ContentTypeLineProtocol)
	}
	for _, k := range []string{HeaderBuildType, HeaderProjectID, HeaderAgentID, HeaderSecretKey} {
		if _, ok := capturedHeaders[k]; !ok {
			t.Errorf("missing header %q, have %v", k, capturedHeaders)
		}
	}

	line := string(capturedBody)
	if !strings.HasPrefix(line, "cpu,") && !strings.HasPrefix(line, "win_cpu,") {
		t.Errorf("unexpected line protocol measurement: %q", line)
	}
	if !strings.Contains(line, "agentId=agt-001") {
		t.Errorf("line protocol missing agentId tag: %q", line)
	}
	if !strings.Contains(line, "projectId=system.demo") {
		t.Errorf("line protocol missing projectId tag: %q", line)
	}
}
