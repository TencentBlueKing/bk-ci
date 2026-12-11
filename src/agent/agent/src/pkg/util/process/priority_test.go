package process

import (
	"testing"

	"github.com/TencentBlueKing/bk-ci/agent/src/pkg/common/logs"
	"github.com/TencentBlueKing/bk-ci/agent/src/pkg/constant"
)

func init() {
	logs.UNTestDebugInit()
}

func TestPriorityBoostDisabled(t *testing.T) {
	tests := []struct {
		name  string
		value string
		want  bool
	}{
		{"unset", "", false},
		{"false", "false", false},
		{"true_lower", "true", true},
		{"true_upper", "TRUE", true},
		{"true_whitespace", "  True \n", true},
		{"other", "1", false},
	}

	for _, tt := range tests {
		t.Run(tt.name, func(t *testing.T) {
			t.Setenv(constant.DevopsAgentDisablePriorityBoost, tt.value)
			if got := PriorityBoostDisabled(); got != tt.want {
				t.Errorf("PriorityBoostDisabled() with %q = %v, want %v", tt.value, got, tt.want)
			}
		})
	}
}

func TestElevateCurrentProcess_DisabledNoOp(t *testing.T) {
	t.Setenv(constant.DevopsAgentDisablePriorityBoost, "true")
	// 禁用时应直接返回且不 panic。
	ElevateCurrentProcess()
}
