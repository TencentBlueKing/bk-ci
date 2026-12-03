package agent

import (
	"encoding/json"
	"os"
	"path/filepath"
	"strings"
	"testing"

	"github.com/TencentBlueKing/bk-ci/agent/src/pkg/api"
	"github.com/TencentBlueKing/bk-ci/agent/src/pkg/config"
	"github.com/TencentBlueKing/bk-ci/agent/src/pkg/constant"
	"github.com/TencentBlueKing/bk-ci/agent/src/pkg/envs"
)

func TestHeartbeatPersistsOnlyCollectorManifestURL(t *testing.T) {
	oldConfig, oldEnvs := config.GAgentConfig, envs.GApiEnvVars
	t.Cleanup(func() { config.GAgentConfig = oldConfig; envs.GApiEnvVars = oldEnvs })
	t.Chdir(t.TempDir())
	envs.Init()
	t.Setenv(constant.DevopsAgentEnableMCP, "false")
	config.GAgentConfig = &config.AgentConfig{
		ProjectId: "fixture", AgentId: "fixture-agent", SecretKey: "fixture-key", Gateway: "https://gateway.test",
		CollectorOn: false, CollectorManifestURL: "https://local.test/manifest.json",
		CollectorConfigFile: "my/local.conf", CollectorCgroupParent: "/delegated/local",
	}
	if err := config.GAgentConfig.SaveConfig(); err != nil {
		t.Fatal(err)
	}
	apply := func(payload string) {
		t.Helper()
		var response api.AgentHeartbeatResponse
		if err := json.Unmarshal([]byte(payload), &response); err != nil {
			t.Fatal(err)
		}
		agentHeartbeat(&response, nil)
	}
	apply(`{"collectorManifestUrl":"https://repo.test/inner/manifest.json"}`)
	data, err := os.ReadFile(".agent.properties")
	if err != nil {
		t.Fatal(err)
	}
	for _, line := range []string{
		"devops.agent.collector.manifest.url=https://repo.test/inner/manifest.json",
		"devops.agent.collectorOn=false", "devops.agent.collector.config=my/local.conf",
		"devops.agent.collector.cgroup.parent=/delegated/local",
	} {
		if !strings.Contains(string(data), line) {
			t.Errorf("missing %s", line)
		}
	}
	before, _ := os.Stat(".agent.properties")
	apply(`{"collectorManifestUrl":"https://repo.test/inner/manifest.json"}`)
	after, _ := os.Stat(".agent.properties")
	if !before.ModTime().Equal(after.ModTime()) {
		t.Fatal("unchanged heartbeat rewrote properties")
	}
	apply(`{}`)
	if config.GAgentConfig.CollectorManifestURL != "https://repo.test/inner/manifest.json" {
		t.Fatal("legacy heartbeat cleared URL")
	}
	apply(`{"collectorManifestUrl":""}`)
	data, err = os.ReadFile(filepath.Join(".", ".agent.properties"))
	if err != nil || !strings.Contains(string(data), "devops.agent.collector.manifest.url=\n") {
		t.Fatalf("explicit clear not persisted: %v", err)
	}
}
