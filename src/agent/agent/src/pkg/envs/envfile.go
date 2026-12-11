package envs

import (
	"os"
	"path/filepath"
	"strings"

	"github.com/TencentBlueKing/bk-ci/agent/src/pkg/common/logs"
)

const (
	envFileName  = ".env"
	pathFileName = ".path"
)

// LoadEnvFiles reads .env and .path files from workDir and merges them into the
// current process environment. Missing files are silently skipped.
// This is called early in daemon startup, before InitEnvPolling.
func LoadEnvFiles(workDir string) {
	envPath := filepath.Join(workDir, envFileName)
	pathPath := filepath.Join(workDir, pathFileName)

	loaded := 0

	envVars, err := loadEnvFile(envPath)
	if err != nil {
		logs.Warnf("[envfile] load %s error: %v", envPath, err)
	}
	for k, v := range envVars {
		os.Setenv(k, v)
		loaded++
	}

	savedPath, err := loadPathFile(pathPath)
	if err != nil {
		logs.Warnf("[envfile] load %s error: %v", pathPath, err)
	}
	if savedPath != "" {
		merged := mergePath(savedPath, os.Getenv("PATH"))
		os.Setenv("PATH", merged)
		loaded++
	}

	if loaded > 0 {
		logs.Infof("[envfile] loaded %d env entries from %s and %s", loaded, envFileName, pathFileName)
	}
}

// ApplyEnvFileKeys 仅把 workDir/.env 中指定的 key 合并进当前进程环境（与 LoadEnvFiles 相同，.env 优先）。
// 供 Daemon 在启动早期读取少量开关（如 DEVOPS_AGENT_DISABLE_PRIORITY_BOOST）使用：
// systemd/launchd/Windows 服务模式下进程没有用户环境变量，.env 是唯一的配置入口，
// 但 Daemon 不应整体加载 .env/.path（会改变其拉起 Agent 时的 PATH 等环境）。
func ApplyEnvFileKeys(workDir string, keys ...string) {
	envPath := filepath.Join(workDir, envFileName)
	envVars, err := loadEnvFile(envPath)
	if err != nil {
		logs.Warnf("[envfile] load %s error: %v", envPath, err)
		return
	}
	for _, key := range keys {
		if v, ok := envVars[key]; ok {
			_ = os.Setenv(key, v)
		}
	}
}

// loadEnvFile parses a KEY=VALUE file (systemd EnvironmentFile compatible).
// Lines starting with '#' and blank lines are skipped.
func loadEnvFile(path string) (map[string]string, error) {
	data, err := os.ReadFile(path)
	if err != nil {
		if os.IsNotExist(err) {
			return nil, nil
		}
		return nil, err
	}

	result := make(map[string]string)
	for _, line := range strings.Split(string(data), "\n") {
		line = strings.TrimSpace(line)
		if line == "" || strings.HasPrefix(line, "#") {
			continue
		}
		parts := strings.SplitN(line, "=", 2)
		if len(parts) != 2 {
			continue
		}
		key := strings.TrimSpace(parts[0])
		if key == "" {
			continue
		}
		result[key] = parts[1]
	}
	return result, nil
}

// loadPathFile reads a single-line PATH value from the given file.
func loadPathFile(path string) (string, error) {
	data, err := os.ReadFile(path)
	if err != nil {
		if os.IsNotExist(err) {
			return "", nil
		}
		return "", err
	}
	return strings.TrimSpace(string(data)), nil
}

// mergePath combines savedPath (from .path file, higher priority) with
// currentPath (from process env), deduplicating entries while preserving order.
func mergePath(savedPath, currentPath string) string {
	seen := make(map[string]bool)
	var merged []string

	for _, p := range strings.Split(savedPath, ":") {
		p = strings.TrimSpace(p)
		if p == "" || seen[p] {
			continue
		}
		seen[p] = true
		merged = append(merged, p)
	}

	for _, p := range strings.Split(currentPath, ":") {
		p = strings.TrimSpace(p)
		if p == "" || seen[p] {
			continue
		}
		seen[p] = true
		merged = append(merged, p)
	}

	return strings.Join(merged, ":")
}
