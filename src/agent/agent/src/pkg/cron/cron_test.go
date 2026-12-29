package cron

import (
	"os"
	"path/filepath"
	"runtime"
	"strings"
	"testing"
	"time"

	"github.com/TencentBlueKing/bk-ci/agent/src/pkg/common/logs"
	"github.com/TencentBlueKing/bk-ci/agent/src/pkg/config"
	"github.com/TencentBlueKing/bk-ci/agent/src/pkg/constant"
)

func TestCleanDebugContainerScansBothRuntimes(t *testing.T) {
	if runtime.GOOS == "windows" {
		t.Skip("fake container CLIs require /bin/sh")
	}
	logs.UNTestDebugInit()
	oldConfig := config.GAgentConfig
	t.Cleanup(func() { config.GAgentConfig = oldConfig })
	config.GAgentConfig = &config.AgentConfig{EnableDockerBuild: true}

	dir := t.TempDir()
	t.Setenv("PATH", dir)
	t.Setenv(constant.DevopsAgentContainerRuntime, "docker")
	t.Setenv("RECENT", time.Now().Format(time.RFC3339))
	const cli = `#!/bin/sh
engine=${0##*/}
case "$1" in
  ps)
    [ "$engine" != "$UNAVAILABLE" ] || exit 1
    [ "$3" = '{{.ID}}|{{.Names}}|{{.CreatedAt}}|{{.State}}|{{.Status}}' ] || exit 2
    state=running
    [ "$engine" != podman ] || state='Up 2 days'
    old='2020-01-01 00:00:00 +0000 UTC'
    [ "$engine" != podman ] || old='2020-01-01 00:00:00.123456789 -0700 -0700'
    printf '%s-old|bkcidebug-b-old|%s|%s|Up\n' "$engine" "$old" "$state"
    case " $* " in
      *" -a "*) printf '%s-stopped|bkcidebug-b-stopped|%s|exited|Exited\n' "$engine" "$old" ;;
    esac
    printf 'new|bkcidebug-b-new|%s|running|Up\n' "$RECENT"
    printf 'build|dispatch-b-old|%s|running|Up\n' "$old"
    printf 'other|unrelated-bkcidebug-b-old|%s|running|Up\n' "$old"
    ;;
  *) echo "$engine $*" >> "$CALLS" ;;
esac
`
	for _, engine := range []string{"docker", "podman"} {
		if err := os.WriteFile(filepath.Join(dir, engine), []byte(cli), 0755); err != nil {
			t.Fatal(err)
		}
	}

	for _, unavailable := range []string{"", "docker", "podman"} {
		t.Run("unavailable="+unavailable, func(t *testing.T) {
			calls := filepath.Join(t.TempDir(), "calls")
			t.Setenv("CALLS", calls)
			t.Setenv("UNAVAILABLE", unavailable)
			cleanDebugContainer()
			got, err := os.ReadFile(calls)
			if err != nil {
				t.Fatal(err)
			}
			var want []string
			for _, engine := range []string{"docker", "podman"} {
				if engine != unavailable {
					want = append(want, engine+" stop -t 0 "+engine+"-old", engine+" rm -f "+engine+"-old",
						engine+" rm -f "+engine+"-stopped")
				}
			}
			if strings.TrimSpace(string(got)) != strings.Join(want, "\n") {
				t.Fatalf("unexpected cleanup commands:\n%s", got)
			}
		})
	}
}
