// Package components wires independently versioned executables to Agent
// runtime settings. It does not collect, parse, transform or report metrics.
package components

import (
	"context"
	"fmt"
	"maps"
	"os"
	"path/filepath"
	"runtime"
	"sync"
	"time"

	"github.com/TencentBlueKing/bk-ci/agent/src/pkg/common/logs"
	"github.com/TencentBlueKing/bk-ci/agent/src/pkg/component"
	"github.com/TencentBlueKing/bk-ci/agent/src/pkg/config"
	"github.com/TencentBlueKing/bk-ci/agent/src/pkg/util/httputil"
)

func store(workDir string) *component.Store {
	exe := "devopsCollector"
	if runtime.GOOS == "windows" {
		exe += ".exe"
	}
	// Same layout as devopsAgent: in use at the install root, downloads in tmp/.
	return &component.Store{WorkDir: workDir, Executable: exe, Client: httputil.NewClientWithProxy()}
}
func limits() *component.Limits {
	l := &component.Limits{MemoryBytes: 256 << 20, CPUPercent: 10, Processes: 16, Warn: logs.Warnf}
	if config.GAgentConfig != nil {
		l.CgroupParent = config.GAgentConfig.CollectorCgroupParent
	}
	return l
}

// Start returns immediately so that downloading does not block builds.
func Start(workDir string) *Collector {
	if config.GAgentConfig == nil || !config.GAgentConfig.CollectorOn {
		return nil
	}
	ctx, cancel := context.WithCancel(context.Background())
	done := make(chan struct{})
	cfg, env := config.GAgentConfig, config.GAgentEnv
	payload := map[string]any{"schema": 1, "work_dir": workDir, "gateway": cfg.Gateway, "project_id": cfg.ProjectId, "agent_id": cfg.AgentId, "headers": cfg.GetAuthHeaderMap(), "config_file": cfg.CollectorConfigFile}
	if env != nil {
		payload["host_name"], payload["host_ip"] = env.HostName, env.GetAgentIp()
		payload["cpu_product_info"], payload["gpu_product_info"] = env.CPUProductInfo, env.GPUProductInfo
	}
	ca := filepath.Join(workDir, config.CertFilePath)
	if st, err := os.Stat(ca); err == nil && !st.IsDir() {
		payload["ca_file"] = ca
	}
	c := &Collector{
		payload: payload, changed: make(chan struct{}, 1), manifestURL: cfg.CollectorManifestURL,
		proxy:     httputil.ProxyEnvs(),
		manifests: make(chan string, 1), cancel: cancel, done: done,
	}
	ipEvents := config.EBus.Subscribe(config.IpEvent, "IndependentComponents", 1)
	go func() {
		defer config.EBus.Unsubscribe(config.IpEvent, "IndependentComponents")
		for {
			select {
			case <-ctx.Done():
				return
			case event, ok := <-ipEvents.DChan:
				if !ok {
					return
				}
				c.mu.Lock()
				c.setBootstrapValue("host_ip", event.Data)
				c.mu.Unlock()
			}
		}
	}()
	opts := component.Options{
		Store: store(workDir), ManifestURL: c.manifestURL, ManifestUpdates: c.manifests,
		WorkDir: workDir, Changed: c.changed,
		Limits: *limits(), Log: logs.Infof, Bootstrap: c.bootstrap,
	}
	go func() {
		defer close(done)
		defer cancel()
		if err := component.Run(ctx, opts); err != nil && ctx.Err() == nil {
			logs.Warnf("independent collector disabled: %v", err)
		}
	}()
	return c
}

type Collector struct {
	mu          sync.Mutex
	payload     map[string]any
	proxy       map[string]string
	changed     chan struct{}
	manifestURL string
	manifests   chan string
	cancel      context.CancelFunc
	done        <-chan struct{}
}

func (c *Collector) bootstrap() (any, []string) {
	c.mu.Lock()
	defer c.mu.Unlock()
	// This snapshot includes all changes queued before launch.
	select {
	case <-c.changed:
	default:
	}
	env := []string{"GOMAXPROCS=1", "GOMEMLIMIT=128MiB"}
	for k, v := range c.proxy {
		env = append(env, k+"="+v)
	}
	return maps.Clone(c.payload), env
}

// The caller holds mu. A pending restart will use the latest payload.
func (c *Collector) setBootstrapValue(key string, value any) {
	if c.payload[key] == value {
		return
	}
	c.payload[key] = value
	c.requestRestart()
}

func (c *Collector) requestRestart() {
	select {
	case c.changed <- struct{}{}:
	default:
	}
}

// Heartbeat updates the reporting destination immediately. Only a missing
// executable consumes manifest updates; installed collectors check at startup.
func (c *Collector) Heartbeat(gateway string, manifest *string) {
	if c == nil {
		return
	}
	c.mu.Lock()
	defer c.mu.Unlock()
	c.setBootstrapValue("gateway", gateway)
	if proxy := httputil.ProxyEnvs(); !maps.Equal(c.proxy, proxy) {
		c.proxy = proxy
		c.requestRestart()
	}
	if manifest == nil || c.manifestURL == *manifest {
		return
	}
	c.manifestURL = *manifest
	select {
	case <-c.manifests:
	default:
	}
	c.manifests <- *manifest
}

func (c *Collector) Stop() {
	if c == nil {
		return
	}
	c.cancel()
	select {
	case <-c.done:
	case <-time.After(15 * time.Second):
		logs.Warn("component shutdown deadline reached")
	}
}

// Diagnose delegates to an already installed collector; it never downloads or
// initializes Agent identity, and does not interfere with the running collector.
func Diagnose(ctx context.Context, workDir string, duration time.Duration) error {
	path := store(workDir).Path()
	if st, err := os.Stat(path); err != nil || st.IsDir() {
		return fmt.Errorf("collector %s is not installed; start Agent with a manifest URL or ship it with the Agent package", path)
	}
	// The collector itself caps -d at 30s; allow startup and shutdown on top.
	ctx, cancel := context.WithTimeout(ctx, duration+45*time.Second)
	defer cancel()
	p, err := component.Start(ctx, path, workDir, []string{"--test", "-d", duration.String()}, []string{"GOMAXPROCS=1", "GOMEMLIMIT=128MiB"}, map[string]any{"schema": 1, "work_dir": workDir}, *limits(), os.Stdout)
	if err != nil {
		return err
	}
	defer p.Stop()
	select {
	case <-ctx.Done():
		return ctx.Err()
	case <-p.Done():
		return p.Err()
	}
}
