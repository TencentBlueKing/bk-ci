package agent

import (
	"bytes"
	"os"
	"path/filepath"
	"strings"
	"testing"

	"github.com/TencentBlueKing/bk-ci/agent/src/pkg/api"
	"github.com/TencentBlueKing/bk-ci/agent/src/pkg/config"
	"github.com/TencentBlueKing/bk-ci/agent/src/pkg/constant"
	"github.com/TencentBlueKing/bk-ci/agent/src/pkg/envs"
)

func TestHeartbeatRetriesCollectorManifestAfterSaveFailure(t *testing.T) {
	for _, tc := range []struct {
		name string
		next string
	}{
		{name: "replace", next: "https://repo.test/inner/manifest.json"},
		{name: "clear", next: ""},
	} {
		t.Run(tc.name, func(t *testing.T) {
			oldConfig, oldEnvs := config.GAgentConfig, envs.GApiEnvVars
			t.Cleanup(func() { config.GAgentConfig = oldConfig; envs.GApiEnvVars = oldEnvs })
			t.Chdir(t.TempDir())
			envs.Init()
			t.Setenv(constant.DevopsAgentEnableMCP, "false")
			const previous = "https://local.test/manifest.json"
			config.GAgentConfig = &config.AgentConfig{
				ProjectId: "fixture", AgentId: "fixture-agent", SecretKey: "fixture-key", Gateway: "https://gateway.test",
				CollectorOn: false, CollectorManifestURL: previous,
				CollectorConfigFile: "my/local.conf", CollectorCgroupParent: "/delegated/local",
			}
			if err := config.GAgentConfig.SaveConfig(); err != nil {
				t.Fatal(err)
			}
			const properties = ".agent.properties"
			const saved = ".agent.properties.saved"
			before, err := os.ReadFile(properties)
			if err != nil {
				t.Fatal(err)
			}
			if err := os.Rename(properties, saved); err != nil {
				t.Fatal(err)
			}
			// A nonempty directory makes atomic replacement fail on every platform,
			// including Windows and privileged test accounts where chmod is unreliable.
			if err := os.Mkdir(properties, 0700); err != nil {
				t.Fatal(err)
			}
			blocker := filepath.Join(properties, "write-blocker")
			if err := os.WriteFile(blocker, []byte("fixture"), 0600); err != nil {
				t.Fatal(err)
			}
			response := &api.AgentHeartbeatResponse{CollectorManifestURL: &tc.next}
			for attempt := 0; attempt < 2; attempt++ {
				agentHeartbeat(response, nil)
				if config.GAgentConfig.CollectorManifestURL != previous {
					t.Fatal("failed write kept the new URL in memory and disabled future retry")
				}
			}
			unchanged, err := os.ReadFile(saved)
			if err != nil || !bytes.Equal(unchanged, before) {
				t.Fatalf("failed write changed the saved original: %v", err)
			}
			if err := os.Remove(blocker); err != nil {
				t.Fatal(err)
			}
			if err := os.Remove(properties); err != nil {
				t.Fatal(err)
			}
			if err := os.Rename(saved, properties); err != nil {
				t.Fatal(err)
			}

			agentHeartbeat(response, nil)
			if config.GAgentConfig.CollectorManifestURL != tc.next {
				t.Fatal("same heartbeat was not applied after storage recovered")
			}
			data, err := os.ReadFile(properties)
			if err != nil {
				t.Fatal(err)
			}
			for _, line := range []string{
				"devops.agent.collector.manifest.url=" + tc.next + "\n",
				"devops.agent.collectorOn=false\n",
				"devops.agent.collector.config=my/local.conf\n",
				"devops.agent.collector.cgroup.parent=/delegated/local\n",
			} {
				if !strings.Contains(string(data), line) {
					t.Errorf("missing persisted setting %q", line)
				}
			}
		})
	}
}
