//go:build out && !loong64
// +build out,!loong64

package monitor

// useLineProtocol 在开源/外部版（-tags=out）下始终返回 true：
// 所有项目（不区分 git_ 前缀）统一以 InfluxDB line protocol 上报到
// /agents/metrix，由网关（influxdb.conf）代理写入 InfluxDB，
// 对齐原 collector/telegrafConf/telegrafConf_out*.go 的行为。
func useLineProtocol(_ string) bool {
	return true
}
