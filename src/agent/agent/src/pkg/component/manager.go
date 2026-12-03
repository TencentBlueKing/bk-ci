package component

import (
	"context"
	"errors"
	"fmt"
	"os"
	"path/filepath"
	"sync"
	"time"

	"github.com/gofrs/flock"
	"github.com/thejerf/suture/v4"
)

type Options struct {
	Store           *Store
	ManifestURL     string
	ManifestUpdates <-chan string
	WorkDir         string
	Bootstrap       func() (payload any, environment []string)
	Changed         <-chan struct{}
	Limits          Limits
	Log             func(string, ...any)
}

// Run installs the component next to devopsAgent and supervises it. When a
// startup update fails, the existing executable remains available.
func Run(ctx context.Context, o Options) error {
	if o.Log == nil {
		o.Log = func(string, ...any) {}
	}
	if o.Store.Log == nil {
		o.Store.Log = o.Log
	}
	lock := flock.New(filepath.Join(o.WorkDir, ".component-"+o.Store.Executable+".lock"))
	ok, err := lock.TryLock()
	if err != nil {
		return err
	}
	if !ok {
		return errors.New("component supervisor already running")
	}
	defer lock.Unlock()
	// Holding the lock means no other supervisor owns this installation, so any
	// process still running the executable is an orphan from a crashed Agent
	// (macOS has no parent-death signal or job object to reap it).
	terminate := o.Store.Terminate
	if terminate == nil {
		terminate = terminateExecutable
	}
	if killed := terminate(o.Store.Path()); killed > 0 {
		o.Log("killed %d orphaned process(es) running %s", killed, o.Store.Path())
	}
	path, previous := o.Store.Path(), o.Store.previousPath()
	if !executableExists(path) && executableExists(previous) {
		if err := renameWithRetry(previous, path); err != nil {
			return fmt.Errorf("recover interrupted collector replacement: %w", err)
		}
	}
	if err := ensureInstalled(ctx, o); err != nil {
		return err
	}
	service := &componentService{options: o, path: path}
	if executableExists(previous) {
		service.previous = previous
	}
	service.start = func(ctx context.Context, path string) (managedProcess, error) {
		payload, env := o.Bootstrap()
		p, err := Start(ctx, path, o.WorkDir, nil, env, payload, o.Limits, nil)
		if err != nil {
			return nil, err
		}
		return p, nil
	}
	return supervise(ctx, service)
}

// Installed components check the manifest only at Agent startup. An upgraded
// Agent without a local executable also accepts its first manifest from heartbeat.
func ensureInstalled(ctx context.Context, o Options) error {
	address := o.ManifestURL
	for ctx.Err() == nil {
		if address != "" {
			updateCtx, cancel := context.WithTimeout(ctx, 2*time.Minute)
			_, err := o.Store.Download(updateCtx, address)
			cancel()
			if err == nil && ctx.Err() == nil {
				// A successful manifest check also confirms an existing cached version.
				err = o.Store.Install()
			}
			if err != nil {
				o.Log("collector update failed: %v", err)
			}
		}
		if executableExists(o.Store.Path()) {
			return ctx.Err()
		}
		if o.ManifestUpdates == nil {
			return fmt.Errorf("collector %s is missing", o.Store.Path())
		}
		var retry <-chan time.Time
		if address != "" {
			retry = time.After(time.Minute)
		}
		select {
		case <-ctx.Done():
			return ctx.Err()
		case address = <-o.ManifestUpdates:
		case <-retry:
		}
	}
	return ctx.Err()
}

type managedProcess interface {
	WaitReady(context.Context) error
	Done() <-chan struct{}
	Err() error
	Stop()
}

type componentService struct {
	options    Options
	path       string
	previous   string
	start      func(context.Context, string) (managedProcess, error)
	failures   int
	lastErr    error
	mu         sync.Mutex
	closed     bool
	activeDone chan struct{}
}

func (*componentService) String() string { return "independent-collector" }

func supervise(ctx context.Context, service *componentService) error {
	supervisor := suture.New("optional-components", suture.Spec{
		// Every failure is throttled, including the first. Suture adds jitter;
		// our separate lifetime budget stops after five failures, even hours apart.
		FailureThreshold:         0.5,
		FailureBackoff:           2 * time.Second,
		Timeout:                  15 * time.Second,
		DontPropagateTermination: true,
		EventHook: func(event suture.Event) {
			service.options.Log("component supervisor: %s", event)
		},
	})
	supervisor.Add(service)
	err := supervisor.Serve(ctx)
	// Suture's shutdown timeout is diagnostic, not proof of process-tree exit.
	// Keep the file lock until Stop has completed; never overlap a replacement.
	service.mu.Lock()
	service.closed = true
	done := service.activeDone
	service.mu.Unlock()
	if done != nil {
		<-done
	}
	lastErr := service.lastErr
	if ctx.Err() != nil {
		return nil
	}
	if lastErr != nil {
		return lastErr
	}
	return err
}

func (s *componentService) Serve(ctx context.Context) (err error) {
	s.mu.Lock()
	if s.closed || ctx.Err() != nil {
		s.mu.Unlock()
		return suture.ErrDoNotRestart
	}
	done := make(chan struct{})
	s.activeDone = done
	s.mu.Unlock()
	defer close(done)
	defer func() {
		// Count adapter panics too; do not let panic recovery create an unlimited
		// restart loop. runInstance's defer has already reaped the process tree.
		if panicValue := recover(); panicValue != nil {
			err = fmt.Errorf("component supervisor adapter panic: %v", panicValue)
		}
		if ctx.Err() != nil {
			err = suture.ErrDoNotRestart
			return
		}
		s.failures++
		s.options.Log("component stopped (%d/5): %v", s.failures, err)
		if s.failures >= 5 {
			s.lastErr = errors.New("component restart budget exhausted; disabled until next agent startup")
			err = fmt.Errorf("%v: %w", s.lastErr, suture.ErrTerminateSupervisorTree)
		}
	}()
	for ctx.Err() == nil {
		changed, instanceErr := s.runInstance(ctx)
		if !changed {
			return instanceErr
		}
		// Runtime identity changes are not failures and do not recheck the manifest.
	}
	return nil
}

func (s *componentService) startReady(ctx context.Context) (managedProcess, error) {
	process, err := s.start(ctx, s.path)
	if err != nil {
		return nil, err
	}
	if err := process.WaitReady(ctx); err != nil {
		process.Stop()
		return nil, err
	}
	return process, nil
}

func (s *componentService) runInstance(ctx context.Context) (bool, error) {
	process, err := s.startReady(ctx)
	if err != nil {
		if s.previous != "" && ctx.Err() == nil {
			if restoreErr := renameWithRetry(s.previous, s.path); restoreErr != nil {
				return false, fmt.Errorf("collector startup failed (%v), restore previous collector: %w", err, restoreErr)
			}
			s.previous = ""
			s.options.Log("collector startup failed, restored previous executable: %v", err)
		}
		return false, err
	}
	defer process.Stop()
	if s.previous != "" {
		if err := os.Remove(s.previous); err != nil {
			s.options.Log("remove previous collector: %v", err)
		}
		s.previous = ""
	}
	s.options.Log("component ready: %s", s.path)
	select {
	case <-ctx.Done():
		return false, nil
	case <-s.options.Changed:
		return true, nil
	case <-process.Done():
		return false, fmt.Errorf("component exited: %v", process.Err())
	}
}
