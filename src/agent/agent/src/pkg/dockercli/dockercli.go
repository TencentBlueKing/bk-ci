package dockercli

import (
	"bytes"
	"context"
	"fmt"
	"os"
	"os/exec"
	"path/filepath"
	"runtime"
	"strconv"
	"strings"
	"time"

	"github.com/TencentBlueKing/bk-ci/agent/src/pkg/constant"
	"github.com/TencentBlueKing/bk-ci/agent/src/pkg/envs"
)

type LogFunc func(format string, args ...interface{})

type LogLevel string

const (
	LogLevelDebug LogLevel = "DEBUG"
	LogLevelInfo  LogLevel = "INFO"
	LogLevelWarn  LogLevel = "WARN"
	LogLevelError LogLevel = "ERROR"
)

type LogEntry struct {
	Level   LogLevel
	Message string
}

type EventLogFunc func(LogEntry)

type Runner struct {
	workDir string
	binary  string
	logf    LogFunc
	eventf  EventLogFunc
}

type ContainerInfo struct {
	ID        string
	Name      string
	CreatedAt string
	State     string
	Status    string
}

func RuntimeBinary() string {
	if envs.GApiEnvVars != nil {
		if v, ok := envs.FetchEnv(constant.DevopsAgentContainerRuntime); ok && strings.TrimSpace(v) != "" {
			return strings.TrimSpace(v)
		}
	}
	if v := strings.TrimSpace(os.Getenv(constant.DevopsAgentContainerRuntime)); v != "" {
		return v
	}
	return "docker"
}

func NewRunner(workDir string, logf LogFunc) *Runner {
	return &Runner{
		workDir: workDir,
		binary:  RuntimeBinary(),
		logf:    logf,
	}
}

func NewRunnerWithEvent(workDir string, eventf EventLogFunc) *Runner {
	return &Runner{
		workDir: workDir,
		binary:  RuntimeBinary(),
		eventf:  eventf,
	}
}

// WithRuntime pins this runner to the task's engine. Empty retains compatibility
// with older servers; explicit Docker/Podman overrides machine environment variables.
// A runner belongs to one task, so changing node settings cannot switch a running task.
func (r *Runner) WithRuntime(binary string) *Runner {
	if binary != "" {
		r.binary = binary
	}
	return r
}

func (r *Runner) Binary() string {
	return r.binary
}

func (r *Runner) ServerOS(ctx context.Context) (string, error) {
	stdout, _, err := r.run(ctx, nil, "version", "--format", "{{.Server.Os}}")
	return strings.TrimSpace(stdout), err
}

// ImageExists checks whether a container image exists locally by running
// "image inspect". It relies solely on the exit code (0 = exists) rather
// than parsing stderr text, which varies across Docker/Podman versions.
// If the daemon is unreachable, this returns (false, nil) and the
// subsequent pull or create will surface the real error.
func (r *Runner) ImageExists(ctx context.Context, image string) (bool, error) {
	_, _, err := r.run(ctx, nil, "image", "inspect", image)
	return err == nil, nil
}

func (r *Runner) PullImage(ctx context.Context, image, user, password string) (string, error) {
	if user == "" || password == "" {
		stdout, stderr, err := r.run(ctx, nil, "pull", image)
		return stdout + stderr, err
	}

	cfgDir, err := os.MkdirTemp("", "bkci-docker-config-*")
	if err != nil {
		return "", err
	}
	defer os.RemoveAll(cfgDir)

	registry := registryFromImage(image)
	loginArgs := []string{"--config", cfgDir, "login", "-u", user, "--password-stdin"}
	if registry != "" {
		loginArgs = append(loginArgs, registry)
	}
	if _, _, err := r.run(ctx, []byte(password), loginArgs...); err != nil {
		return "", err
	}

	pullArgs := []string{"--config", cfgDir, "pull", image}
	stdout, stderr, err := r.run(ctx, nil, pullArgs...)
	return stdout + stderr, err
}

func (r *Runner) CreateContainer(ctx context.Context, args []string) (string, error) {
	stdout, _, err := r.run(ctx, nil, append([]string{"create"}, args...)...)
	if err != nil {
		return "", err
	}
	lines := strings.Split(strings.TrimSpace(stdout), "\n")
	if len(lines) == 0 || strings.TrimSpace(lines[len(lines)-1]) == "" {
		return "", fmt.Errorf("empty container id returned from %s create", r.binary)
	}
	return strings.TrimSpace(lines[len(lines)-1]), nil
}

func (r *Runner) StartContainer(ctx context.Context, containerID string) error {
	_, _, err := r.run(ctx, nil, "start", containerID)
	return err
}

func (r *Runner) StopContainer(ctx context.Context, containerID string) error {
	_, _, err := r.run(ctx, nil, "stop", "-t", "0", containerID)
	return err
}

func (r *Runner) RemoveContainer(ctx context.Context, containerID string) error {
	_, _, err := r.run(ctx, nil, "rm", "-f", containerID)
	return err
}

func (r *Runner) WaitContainer(ctx context.Context, containerID string) (int64, error) {
	stdout, _, err := r.run(ctx, nil, "wait", containerID)
	if err != nil {
		return 0, err
	}
	code, parseErr := strconv.ParseInt(strings.TrimSpace(stdout), 10, 64)
	if parseErr != nil {
		return 0, parseErr
	}
	return code, nil
}

func (r *Runner) ContainerLogs(ctx context.Context, containerID string) (string, error) {
	stdout, stderr, err := r.run(ctx, nil, "logs", containerID)
	return stdout + stderr, err
}

// Podman 3.x renders tabs as padding. Use an explicit delimiter outside the
// character set for IDs and names. The final status field may contain spaces.
const containerListFormat = "{{.ID}}|{{.Names}}|{{.CreatedAt}}|{{.State}}|{{.Status}}"

func (r *Runner) ListContainers(ctx context.Context, all bool) ([]ContainerInfo, error) {
	args := []string{"ps", "--format", containerListFormat}
	if all {
		args = append(args, "-a")
	}
	stdout, _, err := r.run(ctx, nil, args...)
	if err != nil {
		return nil, err
	}
	return parseContainerList(stdout), nil
}

func parseContainerList(stdout string) []ContainerInfo {
	var result []ContainerInfo
	for _, line := range strings.Split(strings.TrimSpace(stdout), "\n") {
		line = strings.TrimSpace(line)
		if line == "" {
			continue
		}
		parts := strings.SplitN(line, "|", 5)
		if len(parts) < 5 {
			continue
		}
		// Podman 3.x may report "Up 2 days" in both State and Status.
		state := parts[3]
		if state == "Up" || strings.HasPrefix(state, "Up ") {
			state = "running"
		}
		result = append(result, ContainerInfo{
			ID:        parts[0],
			Name:      parts[1],
			CreatedAt: parts[2],
			State:     state,
			Status:    parts[4],
		})
	}
	return result
}

func (r *Runner) InspectContainerMountSource(ctx context.Context, containerID, target string) (string, error) {
	stdout, _, err := r.run(ctx, nil,
		"inspect", "-f",
		fmt.Sprintf("{{range .Mounts}}{{if eq .Destination %q}}{{.Source}}{{end}}{{end}}", target),
		containerID,
	)
	return strings.TrimSpace(stdout), err
}

func (r *Runner) run(ctx context.Context, stdin []byte, args ...string) (string, string, error) {
	if ctx == nil {
		ctx = context.Background()
	}
	r.log(classifyCommandLevel(args), "%s", formatCommand(r.binary, args))
	cmd := exec.CommandContext(ctx, r.binary, args...)
	cmd.Dir = r.workDir
	cmd.Env = envs.Envs()
	var stdoutBuf bytes.Buffer
	var stderrBuf bytes.Buffer
	cmd.Stdout = &stdoutBuf
	cmd.Stderr = &stderrBuf
	if stdin != nil {
		cmd.Stdin = bytes.NewReader(stdin)
	}
	var err error
	err = cmd.Run()
	stdout := stdoutBuf.String()
	stderr := stderrBuf.String()
	if strings.TrimSpace(stdout) != "" {
		r.log(classifyStreamLevel(false, err, stdout, args), "[stdout]\n%s", strings.TrimSpace(stdout))
	}
	if strings.TrimSpace(stderr) != "" {
		r.log(classifyStreamLevel(true, err, stderr, args), "[stderr]\n%s", strings.TrimSpace(stderr))
	}
	if err != nil {
		return stdout, stderr, fmt.Errorf("%s failed: %w", formatCommand(r.binary, args), err)
	}
	return stdout, stderr, nil
}

func (r *Runner) log(level LogLevel, format string, args ...interface{}) {
	if r.eventf != nil {
		r.eventf(LogEntry{
			Level:   level,
			Message: fmt.Sprintf(format, args...),
		})
		return
	}
	if r.logf != nil {
		r.logf(format, args...)
	}
}

// sensitiveEnvKeys lists lowercase substrings that, when found in an
// environment-variable name passed via docker "-e", indicate the value
// should be masked in log output.
var sensitiveEnvKeys = []string{"secret", "password", "token", "credential"}

func formatCommand(binary string, args []string) string {
	parts := []string{binary}
	maskNext := false
	for _, arg := range args {
		display := arg
		if maskNext {
			display = maskEnvValue(arg)
			maskNext = false
		} else if arg == "-e" || arg == "--env" {
			maskNext = true
		}
		if strings.ContainsAny(display, " \t\n\"'") {
			parts = append(parts, strconv.Quote(display))
		} else {
			parts = append(parts, display)
		}
	}
	return strings.Join(parts, " ")
}

// maskEnvValue masks the value portion of a "KEY=VALUE" string when KEY
// contains a sensitive substring.  If the argument is not in KEY=VALUE
// form or the key is not sensitive, it is returned unchanged.
func maskEnvValue(env string) string {
	eqIdx := strings.Index(env, "=")
	if eqIdx < 0 {
		return env
	}
	key := strings.ToLower(env[:eqIdx])
	for _, s := range sensitiveEnvKeys {
		if strings.Contains(key, s) {
			return env[:eqIdx+1] + "******"
		}
	}
	return env
}

func registryFromImage(image string) string {
	s := strings.TrimSpace(strings.TrimPrefix(strings.TrimPrefix(image, "http://"), "https://"))
	first, _, ok := strings.Cut(s, "/")
	if !ok {
		return ""
	}
	if strings.Contains(first, ".") || strings.Contains(first, ":") || first == "localhost" {
		return first
	}
	return ""
}

func classifyCommandLevel(args []string) LogLevel {
	if len(args) >= 2 && args[0] == "image" && args[1] == "inspect" {
		return LogLevelDebug
	}
	return LogLevelInfo
}

func classifyStreamLevel(isStderr bool, runErr error, output string, args []string) LogLevel {
	if runErr != nil {
		// image inspect failure is expected (image not found locally),
		// not a real error — downstream will pull the image.
		if isExpectedFailure(args) {
			return LogLevelInfo
		}
		if isStderr {
			return LogLevelError
		}
		return LogLevelWarn
	}
	if isStderr && looksLikeWarning(output) {
		return LogLevelWarn
	}
	return LogLevelInfo
}

func isExpectedFailure(args []string) bool {
	return len(args) >= 2 && args[0] == "image" && args[1] == "inspect"
}

func looksLikeWarning(output string) bool {
	s := strings.ToLower(output)
	return strings.Contains(s, "warning") ||
		strings.Contains(s, "warn:") ||
		strings.Contains(s, "deprecated")
}

func DebugContainerCreatedLongAgo(createdAt string, maxAge time.Duration) bool {
	for _, layout := range []string{
		"2006-01-02 15:04:05 -0700 MST",
		"2006-01-02 15:04:05 -0700 -0700", // Podman 未提供时区名称时会重复输出偏移量
		time.RFC3339,
		time.RFC3339Nano,
	} {
		if t, err := time.Parse(layout, createdAt); err == nil {
			return time.Since(t) > maxAge
		}
	}
	return false
}

func RuntimeSocketFromBinary(binary string) string {
	if host := strings.TrimSpace(os.Getenv("DOCKER_HOST")); host != "" {
		return host
	}
	if strings.Contains(strings.ToLower(filepath.Base(binary)), "podman") {
		if runtime.GOOS == "windows" {
			return "npipe:////./pipe/podman-machine-default"
		}
		return "unix:///run/podman/podman.sock"
	}
	if runtime.GOOS == "windows" {
		return "npipe:////./pipe/docker_engine"
	}
	return "unix:///var/run/docker.sock"
}
