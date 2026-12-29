package imagedebug

import (
	"context"
	"errors"
	"fmt"
	"net"
	"testing"
	"time"

	"github.com/TencentBlueKing/bk-ci/agent/src/pkg/common/logs"
)

func Test_checkPortRangeFormat(t *testing.T) {
	type args struct {
		rg string
	}
	tests := []struct {
		name  string
		args  args
		want  int
		want1 int
		want2 bool
	}{
		{
			name: "not numb",
			args: args{
				rg: "a-b",
			},
			want:  0,
			want1: 0,
			want2: false,
		},
		{
			name: "not format",
			args: args{
				rg: "1=2",
			},
			want:  0,
			want1: 0,
			want2: false,
		},
		{
			name: "overflow",
			args: args{
				rg: "1333-1222",
			},
			want:  0,
			want1: 0,
			want2: false,
		},
		{name: "single port", args: args{rg: "30123-30123"}, want: 30123, want1: 30123, want2: true},
		{name: "ephemeral port", args: args{rg: "0-30000"}},
		{
			name: "ok",
			args: args{
				rg: "30000-32767",
			},
			want:  30000,
			want1: 32767,
			want2: true,
		},
	}
	for _, tt := range tests {
		t.Run(tt.name, func(t *testing.T) {
			got, got1, got2 := checkPortRangeFormat(tt.args.rg)
			if got != tt.want {
				t.Errorf("checkPortRangeFormat() got = %v, want %v", got, tt.want)
			}
			if got1 != tt.want1 {
				t.Errorf("checkPortRangeFormat() got1 = %v, want %v", got1, tt.want1)
			}
			if got2 != tt.want2 {
				t.Errorf("checkPortRangeFormat() got2 = %v, want %v", got2, tt.want2)
			}
		})
	}
}

func TestRouterKeepsOnlyDebugPort(t *testing.T) {
	logs.UNTestDebugInit()
	Init()
	ctx := context.Background()
	const host = "127.0.0.1"
	pa := &PortAllocator{nodePortRangeStart: 30000, nodePortRangeSize: 2048}
	conf := &ConsoleProxyConfig{Address: host}
	server, err := pa.startRouter(ctx, &fakeManager{}, conf, make(chan error, 1))
	if err != nil {
		t.Fatal(err)
	}
	defer server.Close()
	if conf.Port < 30000 || conf.Port >= 32048 {
		t.Fatalf("port out of range: %d", conf.Port)
	}
	conn, err := net.DialTimeout("tcp", fmt.Sprintf("%s:%d", host, conf.Port), time.Second)
	if err != nil {
		t.Fatalf("reported port is not listening: %v", err)
	}
	conn.Close()

	// A second session restricted to the same port must not take it over.
	only := &PortAllocator{nodePortRangeStart: conf.Port, nodePortRangeSize: 1}
	if s, err := only.startRouter(ctx, &fakeManager{}, &ConsoleProxyConfig{Address: host}, make(chan error, 1)); !debugPortInUse(err) {
		if s != nil {
			s.Close()
		}
		t.Fatalf("expected an occupied port error, got %v", err)
	}
}

func TestRouterPortErrors(t *testing.T) {
	ctx, cancel := context.WithCancel(context.Background())
	cancel()
	pa := &PortAllocator{nodePortRangeStart: 30000, nodePortRangeSize: 2}
	conf := &ConsoleProxyConfig{Address: "127.0.0.1"}
	errCh := make(chan error, 1)
	if s, err := pa.startRouter(ctx, &fakeManager{}, conf, errCh); !errors.Is(err, context.Canceled) {
		if s != nil {
			s.Close()
		}
		t.Fatalf("expected cancellation, got %v", err)
	}

	// A port outside the TCP range must fail immediately, without trying the rest.
	pa.nodePortRangeStart = 65536
	if _, err := pa.startRouter(context.Background(), &fakeManager{}, conf, errCh); err == nil || debugPortInUse(err) {
		t.Fatalf("expected invalid port error, got %v", err)
	}
}
