//go:build !out && !loong64
// +build !out,!loong64

package monitor

import (
	"context"
	"encoding/json"
	"strings"
	"testing"
	"time"
)

func TestReporter_Report_PostCIProjectJSON(t *testing.T) {
	setupTestGAgentConfig(t, "bkci-demo", "http://bkci.example.com")

	var capturedURL string
	var capturedHeaders map[string]string
	var capturedBody []byte
	r := &Reporter{
		nowFn: func() time.Time { return fixedNow },
		doPost: func(ctx context.Context, url string, headers map[string]string, body []byte) (int, []byte, error) {
			capturedURL = url
			capturedHeaders = headers
			capturedBody = body
			return 200, nil, nil
		},
	}
	err := r.Report(context.Background(), []Metric{{
		Name:      MeasurementCPU,
		Fields:    map[string]interface{}{RenamedFieldUser: 1.0},
		Timestamp: fixedNow,
	}})
	if err != nil {
		t.Fatalf("Report: %v", err)
	}

	if !strings.HasSuffix(capturedURL, ReportPathMetrics) {
		t.Errorf("ci project should POST to %s, got %s", ReportPathMetrics, capturedURL)
	}
	if capturedHeaders["Content-Type"] != ContentTypeJSON {
		t.Errorf("Content-Type = %q", capturedHeaders["Content-Type"])
	}
	// 认证 header 必须在
	for _, k := range []string{HeaderBuildType, HeaderProjectID, HeaderAgentID, HeaderSecretKey} {
		if _, ok := capturedHeaders[k]; !ok {
			t.Errorf("missing header %q, have %v", k, capturedHeaders)
		}
	}
	// body 合法 JSON 对象 {"metrics":[...]}（对齐后端 TelegrafMulData）
	var env metricsEnvelope
	if err := json.Unmarshal(capturedBody, &env); err != nil {
		t.Errorf("body not JSON envelope: %v, body=%s", err, string(capturedBody))
	}
	if len(env.Metrics) != 1 || env.Metrics[0].Name != MeasurementCPU {
		t.Errorf("envelope.metrics unexpected: %+v", env.Metrics)
	}
}

func TestReporter_Report_PostCIProjectJSON_GlobalTagsInjected(t *testing.T) {
	setupTestGAgentConfig(t, "bkci-demo", "http://bkci.example.com")

	var capturedBody []byte
	r := &Reporter{
		nowFn: func() time.Time { return fixedNow },
		doPost: func(ctx context.Context, url string, headers map[string]string, body []byte) (int, []byte, error) {
			capturedBody = body
			return 200, nil, nil
		},
	}
	// 模拟 doOneGather 流程：rename -> injectGlobalTags -> report
	metrics := []Metric{{
		Name:      MeasurementMem,
		Tags:      map[string]string{TagHost: "h1"},
		Fields:    map[string]interface{}{RenamedFieldPctUsed: 42.5},
		Timestamp: fixedNow,
	}}
	injectGlobalTags(metrics)

	err := r.Report(context.Background(), metrics)
	if err != nil {
		t.Fatalf("Report: %v", err)
	}

	var env metricsEnvelope
	if err := json.Unmarshal(capturedBody, &env); err != nil {
		t.Fatalf("unmarshal: %v", err)
	}
	if len(env.Metrics) != 1 {
		t.Fatalf("want 1 metric, got %d", len(env.Metrics))
	}
	m := env.Metrics[0]

	// global tags from setupTestGAgentConfig should be injected
	if m.Tags[TagProjectID] != "bkci-demo" {
		t.Errorf("projectId tag = %q, want %q", m.Tags[TagProjectID], "bkci-demo")
	}
	if m.Tags[TagAgentID] != "agt-001" {
		t.Errorf("agentId tag = %q, want %q", m.Tags[TagAgentID], "agt-001")
	}
	// original tag should still be present
	if m.Tags[TagHost] != "h1" {
		t.Errorf("original host tag lost, got %q", m.Tags[TagHost])
	}
}
