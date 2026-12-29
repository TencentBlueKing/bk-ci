package imagedebug

import (
	"context"
	"testing"
	"time"

	"github.com/TencentBlueKing/bk-ci/agent/src/pkg/api"
	"github.com/TencentBlueKing/bk-ci/agent/src/pkg/common/logs"
	"github.com/TencentBlueKing/bk-ci/agent/src/pkg/config"
	"github.com/TencentBlueKing/bk-ci/agent/src/pkg/constant"
	"github.com/TencentBlueKing/bk-ci/agent/src/pkg/i18n"
)

func TestConsoleUsesTaskRuntimeWithoutChangingExistingSessions(t *testing.T) {
	logs.UNTestDebugInit()
	Init()
	t.Setenv(constant.DevopsAgentContainerRuntime, "docker")
	podman := NewManager(&ConsoleProxyConfig{ContainerRuntime: "podman"}, NewOnceChan[struct{}]()).(*manager)
	if err := podman.Start(); err != nil {
		t.Fatal(err)
	}
	docker := NewManager(&ConsoleProxyConfig{ContainerRuntime: "docker"}, NewOnceChan[struct{}]()).(*manager)
	if err := docker.Start(); err != nil {
		t.Fatal(err)
	}
	if podman.runner.Binary() != "podman" || docker.runner.Binary() != "docker" {
		t.Fatal("console must use the engine selected for its debug task")
	}
}

func TestDebugCredentialFailureClosesReady(t *testing.T) {
	logs.UNTestDebugInit()
	Init()
	i18n.InitAgentI18n()
	info := &api.ImageDebug{Credential: api.Credential{ErrMsg: "missing credentials"}}
	ready := NewOnceChan[string]()
	if err := CreateDebugContainer(context.Background(), info, ready, NewOnceChan[struct{}]()); err == nil {
		t.Fatal("expected credential error")
	}
	select {
	case id, ok := <-ready.C:
		if ok {
			t.Fatalf("unexpected container ID %q", id)
		}
	default:
		t.Fatal("container creation returned without closing the ready channel")
	}
}

func TestExecServerCanceledBeforeContainerReady(t *testing.T) {
	logs.UNTestDebugInit()
	Init()
	oldConfig := config.GAgentConfig
	t.Cleanup(func() { config.GAgentConfig = oldConfig })
	config.GAgentConfig = &config.AgentConfig{}
	ctx, cancel := context.WithCancel(context.Background())
	defer cancel()
	ready := NewOnceChan[string]()
	defer ready.SafeClose()
	result := make(chan error, 1)
	go func() {
		result <- CreateExecServer(ctx, &api.ImageDebug{}, ready, NewOnceChan[struct{}]())
	}()
	cancel()
	select {
	case err := <-result:
		if err != nil {
			t.Fatal(err)
		}
	case <-time.After(2 * time.Second):
		t.Fatal("exec server still waiting for a container after cancellation")
	}
}
