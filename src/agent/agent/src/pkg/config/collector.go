package config

import "strings"

// SyncCollectorManifestURL stores the manifest URL configured on the Agent's
// gateway. nil (old server or no gateway value) keeps the local value. The URL
// is not validated here: the next startup simply tries it and logs failures.
func (a *AgentConfig) SyncCollectorManifestURL(value *string) bool {
	if value == nil {
		return false
	}
	// Keep the properties file one key per line.
	next := strings.TrimSpace(strings.NewReplacer("\r", "", "\n", "").Replace(*value))
	if a.CollectorManifestURL == next {
		return false
	}
	a.CollectorManifestURL = next
	return true
}
