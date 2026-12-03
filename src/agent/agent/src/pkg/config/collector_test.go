package config

import (
	"os"
	"path/filepath"
	"strings"
	"testing"

	"github.com/TencentBlueKing/bk-ci/agent/src/pkg/util/systemutil"
)

func TestCollectorPropertiesRoundTrip(t *testing.T) {
	oldCfg, oldGateway := GAgentConfig, systemutil.DevopsGateway
	t.Cleanup(func() { GAgentConfig = oldCfg; systemutil.DevopsGateway = oldGateway })
	dir := t.TempDir()
	t.Chdir(dir)
	content := `devops.project.id=fixture
 devops.agent.id=fixture-agent
 devops.agent.secret.key=fixture-secret
 landun.gateway=http://127.0.0.1
 landun.env=test
 devops.parallel.task.count=1
 devops.slave.user=fixture-user
 devops.agent.collectorOn=false
 devops.agent.collector.manifest.url=https://repo.example.test/inner/manifest.json
 devops.agent.collector.config=conf/custom-collector.conf
 devops.agent.collector.cgroup.parent=/sys/fs/cgroup/bkci-delegated
 `
	if err := os.WriteFile(filepath.Join(dir, ".agent.properties"), []byte(content), 0600); err != nil {
		t.Fatal(err)
	}
	if err := LoadAgentConfig(); err != nil {
		t.Fatal(err)
	}
	if GAgentConfig.CollectorOn || GAgentConfig.CollectorManifestURL != "https://repo.example.test/inner/manifest.json" || GAgentConfig.CollectorConfigFile != "conf/custom-collector.conf" || GAgentConfig.CollectorCgroupParent != "/sys/fs/cgroup/bkci-delegated" {
		t.Fatal("collector properties lost during load")
	}
	saved, err := os.ReadFile(filepath.Join(dir, ".agent.properties"))
	if err != nil {
		t.Fatal(err)
	}
	for _, expected := range []string{
		KeyCollectorOn + "=false", KeyCollectorManifestURL + "=https://repo.example.test/inner/manifest.json",
		KeyCollectorConfigFile + "=conf/custom-collector.conf", KeyCollectorCgroupParent + "=/sys/fs/cgroup/bkci-delegated",
	} {
		if !strings.Contains(string(saved), expected) {
			t.Errorf("property not persisted: %s", expected)
		}
	}
}
