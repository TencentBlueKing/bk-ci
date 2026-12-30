import SockJS from 'sockjs-client'
import { Stomp } from 'stompjs/lib/stomp.js'
import type { RouteLocationNormalized, Router } from 'vue-router'
import { useAuthStore } from '@/stores/auth'
import { watchRealtime } from '../../../common-lib/websocket/bridge'

type MessageCallback = (data: any) => void
type RealtimeRefreshCallback = (dirtyTopics?: string[] | null) => unknown

interface WebSocketMessage {
  webSocketType?: string
  message?: string
}

const MAX_RECONNECT_TIMES = 8

function createSessionId() {
  return Array.from({ length: 7 }, () =>
    Math.floor((1 + Math.random()) * 0x10000)
      .toString(16)
      .slice(1),
  ).join('')
}

function getWebSocketPage(route: RouteLocationNormalized) {
  return `/console/creative-stream${route.fullPath}`
}

function isRealtimeV2Enabled() {
  return (window as { BK_CI_WEBSOCKET_V2?: boolean }).BK_CI_WEBSOCKET_V2 !== false
}

class FlowWebSocket {
  private readonly sessionId = createSessionId()
  private readonly callbacks: Record<string, MessageCallback> = {}
  private readonly reconnectCallbacks: Record<string, () => void> = {}
  private readonly realtimeCallbacks: Record<string, RealtimeRefreshCallback> = {}
  private socket?: InstanceType<typeof SockJS>
  private stompClient?: import('stompjs/lib/stomp.js').StompClient
  private currentRoute?: RouteLocationNormalized
  private reconnectTimes = 0
  private retryTimer?: number
  private isConnecting = false
  private hasConnected = false
  private shouldReconnect = true
  private isRegistered = false
  private readonly realtimeTasks: Record<string, { dispose: () => void }> = {}
  private readonly activeRealtime = new Set<string>()
  private readonly explicitTopics: Record<string, string[]> = {}

  private refreshTask(id: string) {
    this.activeRealtime.delete(id)
    this.realtimeTasks[id]?.dispose()
    delete this.realtimeTasks[id]
    const route = this.currentRoute
    const callback = this.realtimeCallbacks[id] || this.reconnectCallbacks[id]
    if (!route || !callback || !isRealtimeV2Enabled()) return
    const { projectId, flowId, buildNo } = route.params
    const count = Number(route.query.executeCount)
    const topics =
      this.explicitTopics[id] ||
      (buildNo
        ? [`pr:${projectId}:${flowId}:${buildNo}:${count > 0 ? `attempt:${count}` : 'latest'}`]
        : flowId
          ? [`ph:${projectId}:${flowId}`]
          : [])
    if (!topics.length) return
    const task = watchRealtime({
      topics,
      load: (dirtyTopics) => callback(dirtyTopics),
      interval: buildNo ? 1000 : 3000,
      immediate: false,
      onReady: () => {
        this.activeRealtime.add(id)
        this.disconnect(false)
      },
      onFallback: () => {
        this.activeRealtime.delete(id)
        delete this.realtimeTasks[id]
        this.ensureLegacy()
      },
    })
    if (task) this.realtimeTasks[id] = task
  }

  private ensureLegacy() {
    if (this.activeRealtime.size || !this.currentRoute?.meta.websocket) return
    this.shouldReconnect = true
    this.connect()
    if (!this.isRegistered) this.registerCurrentRoute()
  }

  setTopics(id: string, topics: string[]) {
    this.explicitTopics[id] = topics
    this.refreshTask(id)
    if (!Object.keys(this.realtimeTasks).length) this.ensureLegacy()
  }

  initialize(router: Router) {
    let initialSynced = false
    router.afterEach((to, from) => {
      initialSynced = true
      this.syncRoute(to, from)
    })
    router.isReady().then(() => {
      if (!initialSynced) this.syncRoute(router.currentRoute.value)
    })

    window.addEventListener('beforeunload', () => this.disconnect(true))
    window.addEventListener('offline', () => this.disconnect(false))
    window.addEventListener('online', () => {
      this.shouldReconnect = true
      this.connect()
    })
  }

  installWsMessage(callback: MessageCallback, id: string) {
    this.callbacks[id] = callback
  }

  registerOnReconnect(callback: () => void, id: string) {
    this.reconnectCallbacks[id] = callback
    this.refreshTask(id)
  }

  registerRealtimeRefresh(callback: RealtimeRefreshCallback, id: string) {
    this.realtimeCallbacks[id] = callback
    this.refreshTask(id)
  }

  unInstallWsMessage(id: string) {
    this.activeRealtime.delete(id)
    this.realtimeTasks[id]?.dispose()
    delete this.realtimeTasks[id]
    delete this.explicitTopics[id]
    delete this.callbacks[id]
    delete this.reconnectCallbacks[id]
    delete this.realtimeCallbacks[id]
  }

  private syncRoute(to: RouteLocationNormalized, from?: RouteLocationNormalized) {
    if (to.meta.websocket) {
      if (this.currentRoute !== to) this.isRegistered = false
      this.currentRoute = to
      const ids = new Set([
        ...Object.keys(this.reconnectCallbacks),
        ...Object.keys(this.realtimeCallbacks),
      ])
      ids.forEach((id) => this.refreshTask(id))
      if (!Object.keys(this.realtimeTasks).length) {
        this.shouldReconnect = true
        this.connect()
        this.registerCurrentRoute()
      }
      return
    }

    if (from?.meta.websocket) this.logout(from)
    this.currentRoute = undefined
    this.activeRealtime.clear()
    Object.values(this.realtimeTasks).forEach((task) => task.dispose())
    Object.keys(this.realtimeTasks).forEach((id) => delete this.realtimeTasks[id])
    this.disconnect(false)
    this.isRegistered = false
  }

  private connect() {
    if (
      this.activeRealtime.size > 0 ||
      this.isConnecting ||
      this.stompClient?.connected ||
      !this.shouldReconnect ||
      !navigator.onLine
    )
      return

    this.isConnecting = true
    const socket = new SockJS(`/websocket/ws/user?sessionId=${this.sessionId}`)
    const client = Stomp.over(socket)
    client.debug = null
    this.socket = socket
    this.stompClient = client

    client.connect(
      {},
      () => {
        if (this.stompClient !== client) return
        const isReconnect = this.hasConnected
        this.hasConnected = true
        this.isConnecting = false
        this.reconnectTimes = 0
        client.subscribe(`/topic/bk/notify/${this.sessionId}`, (frame) =>
          this.handleMessage(frame.body),
        )
        this.registerCurrentRoute()
        if (isReconnect) Object.values(this.reconnectCallbacks).forEach((callback) => callback())
      },
      () => {
        if (this.stompClient !== client) return
        this.isConnecting = false
        this.socket = undefined
        this.stompClient = undefined
        this.scheduleReconnect()
      },
    )

    const stompOnClose = socket.onclose
    socket.onclose = (event) => {
      stompOnClose?.call(socket, event)
      if (this.stompClient !== client) return
      this.isConnecting = false
      this.socket = undefined
      this.stompClient = undefined
      this.scheduleReconnect()
    }
  }

  private scheduleReconnect() {
    if (!this.shouldReconnect || this.retryTimer || this.reconnectTimes >= MAX_RECONNECT_TIMES)
      return

    this.reconnectTimes += 1
    this.retryTimer = window.setTimeout(() => {
      this.retryTimer = undefined
      this.connect()
    }, Math.random() * 60000)
  }

  private async registerCurrentRoute() {
    const route = this.currentRoute
    const client = this.stompClient
    if (!route || !client?.connected) return

    const userId = await this.getUserId()
    if (!userId || route !== this.currentRoute || client !== this.stompClient || !client.connected)
      return

    try {
      client.send(
        '/app/changePage',
        {},
        JSON.stringify({
          sessionId: this.sessionId,
          userId,
          page: getWebSocketPage(route),
          showProjectList: false,
          projectId: route.params.projectId,
        }),
      )
      this.isRegistered = true
    } catch {
      this.isRegistered = false
    }
  }

  private async logout(route: RouteLocationNormalized) {
    const client = this.stompClient
    if (!this.isRegistered || !client?.connected) return

    const userId = await this.getUserId()
    if (
      !userId ||
      client !== this.stompClient ||
      !client.connected ||
      this.currentRoute?.meta.websocket
    )
      return

    try {
      client.send(
        '/app/loginOut',
        {},
        JSON.stringify({ sessionId: this.sessionId, userId, page: getWebSocketPage(route) }),
      )
    } catch {
      // Ignore send errors when socket is closing
    }
    this.isRegistered = false
  }

  private async getUserId() {
    const authStore = useAuthStore()
    return authStore.username || (await authStore.fetchUserInfo())?.username || ''
  }

  private handleMessage(body: string) {
    try {
      const data = JSON.parse(body) as WebSocketMessage
      if (data.webSocketType !== 'IFRAME' || !data.message) return

      const message = JSON.parse(data.message)
      if (message === 'WEBSOCKET_RECONNECT') {
        Object.values(this.reconnectCallbacks).forEach((callback) => callback())
        return
      }

      Object.values(this.callbacks).forEach((callback) => callback(message))
    } catch (error) {
      console.error('[websocketRegister] Failed to parse message:', error)
    }
  }

  private disconnect(isPageClosing: boolean) {
    this.shouldReconnect = false
    this.isConnecting = false
    this.isRegistered = false
    if (this.retryTimer) window.clearTimeout(this.retryTimer)
    this.retryTimer = undefined

    if (isPageClosing) {
      const userId = useAuthStore().username
      if (userId) {
        navigator.sendBeacon(
          `/websocket/api/user/websocket/sessions/${this.sessionId}/userIds/${userId}/clear`,
        )
      }
    }

    const client = this.stompClient
    const socket = this.socket
    this.stompClient = undefined
    this.socket = undefined

    try {
      if (client?.connected) {
        client.disconnect()
      } else {
        socket?.close()
      }
    } catch {
      try {
        socket?.close()
      } catch {
        // Ignore close errors when socket is not yet open or already closed
      }
    }
  }
}

const flowWebSocket = new FlowWebSocket()

/**
 * Register a callback that receives parsed WebSocket push data.
 *
 * @param callback  Invoked with the parsed `message` payload on each push.
 * @param id        Unique key so the registration can be removed later.
 */
export const websocketRegister = {
  setTopics: (id: string, topics: string[]) => flowWebSocket.setTopics(id, topics),
  initialize: (router: Router) => flowWebSocket.initialize(router),
  installWsMessage: (callback: MessageCallback, id: string) =>
    flowWebSocket.installWsMessage(callback, id),
  registerOnReconnect: (callback: () => void, id: string) =>
    flowWebSocket.registerOnReconnect(callback, id),
  registerRealtimeRefresh: (callback: RealtimeRefreshCallback, id: string) =>
    flowWebSocket.registerRealtimeRefresh(callback, id),
  unInstallWsMessage: (id: string) => flowWebSocket.unInstallWsMessage(id),
}
