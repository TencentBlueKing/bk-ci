package systemutil

import "sync"

var exitHooks struct {
	sync.Mutex
	callbacks []func()
}

// RegisterExitHook registers bounded cleanup for optional runtime components.
func RegisterExitHook(fn func()) {
	exitHooks.Lock()
	defer exitHooks.Unlock()
	exitHooks.callbacks = append(exitHooks.callbacks, fn)
}
func runExitHooks() {
	exitHooks.Lock()
	callbacks := exitHooks.callbacks
	exitHooks.callbacks = nil
	exitHooks.Unlock()
	for i := len(callbacks) - 1; i >= 0; i-- {
		callbacks[i]()
	}
}
