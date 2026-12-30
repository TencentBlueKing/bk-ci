//go:build !out && !loong64
// +build !out,!loong64

package monitor

import "strings"

// useLineProtocol 在内部版（!out）下按 projectId 区分上报通道：
//   - stream 项目（git_ 前缀）走 /agents/metrix（InfluxDB line protocol）
//   - 其余 CI 项目走 /agents/metrics（JSON）
//
// 对齐原 collector/telegrafConf/telegrafConf.go 的行为。
func useLineProtocol(projectID string) bool {
	return strings.HasPrefix(projectID, StreamProjectPrefix)
}
