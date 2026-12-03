package component

import (
	"context"
	"errors"
	"os"
	"sync/atomic"
	"testing"
	"testing/synctest"
	"time"
)

func TestFirstInstallAcceptsHeartbeatManifest(t *testing.T) {
	s := newStore(t)
	srv := newReleaseServer(t, "v1", []byte("first collector"))
	ctx, cancel := context.WithTimeout(t.Context(), 5*time.Second)
	defer cancel()
	updates := make(chan string, 1)
	updates <- srv.URL + "/manifest.json"
	opts := Options{Store: s, ManifestUpdates: updates, Log: t.Logf}
	if err := ensureInstalled(ctx, opts); err != nil {
		t.Fatal(err)
	}
	if got, err := os.ReadFile(s.Path()); err != nil || string(got) != "first collector" {
		t.Fatalf("installed %q, err=%v", got, err)
	}
	srv.version.Store("v2")
	updates <- srv.URL + "/manifest.json"
	if err := ensureInstalled(ctx, opts); err != nil {
		t.Fatal(err)
	}
	if srv.downloads.Load() != 1 || len(updates) != 1 {
		t.Fatal("installed collector consumed a runtime manifest change")
	}
}

func TestFailedUpdatePreservesInstalledCollector(t *testing.T) {
	s := newStore(t)
	srv := newReleaseServer(t, "v1", []byte("stale cache"))
	if _, err := s.Download(t.Context(), srv.URL+"/manifest.json"); err != nil {
		t.Fatal(err)
	}
	if err := os.WriteFile(s.Path(), []byte("working collector"), 0755); err != nil {
		t.Fatal(err)
	}
	srv.version.Store("v3")
	srv.payload.Store([]byte{})
	if err := ensureInstalled(t.Context(), Options{Store: s, ManifestURL: srv.URL + "/manifest.json", Log: t.Logf}); err != nil {
		t.Fatal(err)
	}
	if got, err := os.ReadFile(s.Path()); err != nil || string(got) != "working collector" {
		t.Fatalf("failed download replaced installed binary with %q, err=%v", got, err)
	}
}

type supervisedFixture struct {
	done     chan struct{}
	readyErr error
	stop     func()
}

func (p *supervisedFixture) WaitReady(context.Context) error { return p.readyErr }
func (p *supervisedFixture) Done() <-chan struct{}           { return p.done }
func (p *supervisedFixture) Err() error                      { return errors.New("fixture exit") }
func (p *supervisedFixture) Stop()                           { p.stop() }

func TestSutureBoundsFailuresAndWaitsForCleanup(t *testing.T) {
	synctest.Test(t, func(t *testing.T) {
		var active, calls atomic.Int32
		s := &componentService{options: Options{Log: func(string, ...any) {}}, path: "fixture"}
		s.start = func(context.Context, string) (managedProcess, error) {
			if active.Add(1) != 1 {
				t.Error("overlapping child instances")
			}
			calls.Add(1)
			return &supervisedFixture{done: make(chan struct{}), readyErr: errors.New("bad ready"), stop: func() {
				time.Sleep(time.Second)
				active.Add(-1)
			}}, nil
		}
		if err := supervise(context.Background(), s); err == nil {
			t.Fatal("expected exhausted budget")
		}
		if calls.Load() != 5 || active.Load() != 0 {
			t.Fatalf("calls=%d active=%d", calls.Load(), active.Load())
		}
	})
}

func TestSutureAdapterPanicAlsoConsumesBudget(t *testing.T) {
	synctest.Test(t, func(t *testing.T) {
		calls := 0
		s := &componentService{options: Options{Log: func(string, ...any) {}},
			start: func(context.Context, string) (managedProcess, error) { calls++; panic("fixture panic") },
		}
		if err := supervise(context.Background(), s); err == nil || calls != 5 {
			t.Fatalf("panic budget: calls=%d err=%v", calls, err)
		}
	})
}

func TestSutureCancellationDoesNotStartReplacement(t *testing.T) {
	synctest.Test(t, func(t *testing.T) {
		ctx, cancel := context.WithCancel(context.Background())
		calls, stopped := 0, false
		s := &componentService{options: Options{Log: func(string, ...any) {}}}
		s.start = func(context.Context, string) (managedProcess, error) {
			calls++
			cancel()
			return &supervisedFixture{done: make(chan struct{}), stop: func() {
				time.Sleep(20 * time.Second)
				stopped = true
			}}, nil
		}
		if err := supervise(ctx, s); err != nil {
			t.Fatal(err)
		}
		if calls != 1 || !stopped {
			t.Fatalf("cleanup not complete: calls=%d stopped=%v", calls, stopped)
		}
	})
}

func TestSutureRuntimeChangeReapsBeforeRestartWithoutFailure(t *testing.T) {
	synctest.Test(t, func(t *testing.T) {
		ctx, cancel := context.WithCancel(context.Background())
		defer cancel()
		changed := make(chan struct{}, 1)
		calls, stopped := 0, 0
		s := &componentService{options: Options{Log: func(string, ...any) {}, Changed: changed}}
		s.start = func(context.Context, string) (managedProcess, error) {
			if calls != stopped {
				t.Error("replacement before cleanup")
			}
			calls++
			if calls == 1 {
				changed <- struct{}{}
			} else {
				cancel()
			}
			return &supervisedFixture{done: make(chan struct{}), stop: func() { stopped++ }}, nil
		}
		if err := supervise(ctx, s); err != nil {
			t.Fatal(err)
		}
		if calls != 2 || stopped != 2 || s.failures != 0 {
			t.Fatalf("calls=%d stopped=%d failures=%d", calls, stopped, s.failures)
		}
	})
}
