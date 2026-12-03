package config

import (
	"encoding/json"
	"testing"
)

func TestCollectorManifestHeartbeatCompatibility(t *testing.T) {
	for _, tc := range []struct {
		name, payload, want string
		changed             bool
	}{
		{"old server", `{}`, "https://local.test/manifest.json", false},
		{"gateway not configured", `{"collectorManifestUrl":null}`, "https://local.test/manifest.json", false},
		{"gateway value", `{"collectorManifestUrl":"https://remote.test/manifest.json"}`, "https://remote.test/manifest.json", true},
		{"stored without validation", `{"collectorManifestUrl":"remote.test/manifest"}`, "remote.test/manifest", true},
		{"empty value", `{"collectorManifestUrl":""}`, "", true},
		{"unchanged", `{"collectorManifestUrl":"https://local.test/manifest.json"}`, "https://local.test/manifest.json", false},
		{"line breaks removed", `{"collectorManifestUrl":"https://repo.test/x\ndevops.agent.collectorOn=false"}`, "https://repo.test/xdevops.agent.collectorOn=false", true},
	} {
		t.Run(tc.name, func(t *testing.T) {
			var reply struct {
				URL *string `json:"collectorManifestUrl"`
			}
			if err := json.Unmarshal([]byte(tc.payload), &reply); err != nil {
				t.Fatal(err)
			}
			cfg := AgentConfig{CollectorManifestURL: "https://local.test/manifest.json", CollectorOn: false,
				CollectorConfigFile: "local.conf", CollectorCgroupParent: "/local/cgroup"}
			changed := cfg.SyncCollectorManifestURL(reply.URL)
			if changed != tc.changed || cfg.CollectorManifestURL != tc.want {
				t.Fatalf("changed=%v url=%q", changed, cfg.CollectorManifestURL)
			}
			if cfg.CollectorOn || cfg.CollectorConfigFile != "local.conf" || cfg.CollectorCgroupParent != "/local/cgroup" {
				t.Fatal("heartbeat changed local collection settings")
			}
		})
	}
}
