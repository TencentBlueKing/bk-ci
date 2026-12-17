export interface RealtimeHandle {
    refresh(type?: string, topic?: string): void
    dispose(): void
}

export interface WatchRealtimeOptions {
    topics?: string[]
    load?: (dirtyTopics?: string[] | null) => unknown
    apply?: (data: unknown, dirtyTopics?: string[] | null) => void
    onError?: (error: unknown) => void
    onForbidden?: (topic: string) => void
    onReady?: () => void
    onFallback?: () => void
    interval?: number
    liveInterval?: number
    pollingInterval?: number
    immediate?: boolean
    maxRetries?: number
}

export function subscribeRealtime(
    topics: string[],
    callback: (type: string, topic?: string) => void,
    onReady?: () => void,
): () => void

export function watchRealtime(options: WatchRealtimeOptions): RealtimeHandle | null

export function installRealtimeHost(options: {
    getFrame: () => HTMLIFrameElement | null
    onActive?: () => void
    onIdle?: () => void
}): {
    reset: () => void
    dispose: () => void
}
