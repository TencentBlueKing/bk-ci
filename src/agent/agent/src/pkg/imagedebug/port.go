package imagedebug

import (
	"context"
	"math/rand"
	"net/http"
	"runtime"
	"strconv"
	"strings"
	"syscall"

	"github.com/pkg/errors"

	"github.com/TencentBlueKing/bk-ci/agent/src/pkg/config"
)

const (
	MIN_PORT = 1
	MAX_PORT = 65535
)

type PortAllocator struct {
	nodePortRangeSize  int
	nodePortRangeStart int
}

func NewPortAllocator() *PortAllocator {
	fi, si, ok := checkPortRangeFormat(config.GAgentConfig.ImageDebugPortRange)
	if !ok {
		fi, si, _ = checkPortRangeFormat(config.DEFAULT_IMAGE_DEBUG_PORT_RANGE)
	}

	return &PortAllocator{
		nodePortRangeSize:  si - fi + 1,
		nodePortRangeStart: fi,
	}
}

func checkPortRangeFormat(rg string) (int, int, bool) {
	rgsub := strings.Split(rg, "-")
	if len(rgsub) != 2 {
		return 0, 0, false
	}

	fi, err := strconv.Atoi(rgsub[0])
	if err != nil {
		return 0, 0, false
	}

	if fi < MIN_PORT {
		return 0, 0, false
	}

	si, err := strconv.Atoi(rgsub[1])
	if err != nil {
		return 0, 0, false
	}

	if si > MAX_PORT {
		return 0, 0, false
	}

	if fi > si {
		return 0, 0, false
	}

	return fi, si, true
}

// startRouter binds each candidate once. Keep the successful listener in the HTTP
// server so a concurrent process cannot claim the port between probe and bind.
func (p *PortAllocator) startRouter(
	ctx context.Context, backend Manager, conf *ConsoleProxyConfig, errCh chan error,
) (*http.Server, error) {
	if p.nodePortRangeSize < 1 {
		return nil, errors.New("empty debug port range")
	}
	first := rand.Intn(p.nodePortRangeSize)
	var lastErr error
	for i := 0; i < p.nodePortRangeSize; i++ {
		if err := ctx.Err(); err != nil {
			return nil, err
		}
		conf.Port = p.nodePortRangeStart + (first+i)%p.nodePortRangeSize
		server, err := InitRouter(ctx, backend, conf, errCh)
		if err == nil {
			return server, nil
		}
		if !debugPortInUse(err) {
			return nil, err
		}
		lastErr = err
	}
	return nil, errors.Wrap(lastErr, "no available debug port")
}

func debugPortInUse(err error) bool {
	if runtime.GOOS == "windows" {
		// Winsock reports WSAEADDRINUSE for a busy socket.
		const wsaAddrInUse syscall.Errno = 10048
		return errors.Is(err, wsaAddrInUse)
	}
	return errors.Is(err, syscall.EADDRINUSE)
}
