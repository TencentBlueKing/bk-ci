import store from '../store'
import SockJS from 'sockjs-client'
import { getCookie } from '@/utils'
import { getWSpath } from './index'
import register from './websocket-register'
const Stomp = require('stompjs/lib/stomp.js').Stomp

function uuid () {
    let id = ''
    for (let i = 0; i < 7; i++) {
        const randomNum = Math.floor((1 + Math.random()) * 0x10000).toString(16).substring(1)
        id += randomNum
    }
    return id
}

class StreamWebSocket {
    constructor () {
        this.connectErrTime = 1
        this.currentRoute = null
        this.hasConnected = false
        this.isConnecting = false
        this.hasConnect = false
        this.uuid = uuid()
        this.stompClient = {}

        this.connect()
        this.closePageDisconnect()
        this.onlineConnect()
        this.offlineDisconnect()
    }

    connect () {
        if (this.isConnecting || this.stompClient?.connected || !navigator.onLine) return
        clearTimeout(this.retryTimer)
        const socket = new SockJS(`${WEBSOCKET_URL_PREFIX}/websocket/ws/user?sessionId=${this.uuid}`)
        const client = Stomp.over(socket)
        this.stompClient = client
        client.debug = null
        this.isConnecting = true
        client.connect({}, () => {
            if (client !== this.stompClient) return
            this.isConnecting = false
            client.subscribe(`/topic/bk/notify/${this.uuid}`, (res) => {
                this.handleMessage(res)
            })
            this.connectErrTime = 1
            if (this.registerRoute() && this.hasConnected) {
                Object.values(register.refreshTasks).forEach(task => task.refresh())
            }
            this.hasConnected = true
        }, () => {
            if (client !== this.stompClient) return
            this.stompClient = {}
            this.hasConnect = false
            this.isConnecting = false
            clearTimeout(this.retryTimer)
            const delay = Math.min(60000, 1000 * 2 ** Math.min(this.connectErrTime++, 6))
            this.retryTimer = setTimeout(() => this.connect(), delay * (0.8 + Math.random() * 0.4))
        })
    }

    handleMessage (res) {
        try {
            const data = JSON.parse(res.body) || {}
            window.postMessage(data, window.location.origin)
        } catch (_) {}
    }

    changeRoute (router) {
        this.currentRoute = router
        if (!router.meta?.websocket) return
        if (this.stompClient.connected) this.registerRoute()
        else this.connect()
    }

    registerRoute () {
        const router = this.currentRoute
        const state = store.state || {}
        if (!router?.meta?.websocket || !state.projectId) return false
        const data = {
            sessionId: this.uuid,
            userId: (state.user || {}).username,
            page: getWSpath(router.path),
            showProjectList: false,
            projectId: state.projectId
        }

        this.stompClient.send('/app/changePage', {}, JSON.stringify(data))
        this.hasConnect = true
        return true
    }

    loginOut (from) {
        this.currentRoute = null
        const data = {
            sessionId: this.uuid,
            userId: (store.state.user || {}).username,
            page: getWSpath(from.path)
        }
        if (this.hasConnect && this.stompClient.connected) {
            this.stompClient.send('/app/loginOut', {}, JSON.stringify(data))
        }
        this.hasConnect = false
    }

    disconnect () {
        clearTimeout(this.retryTimer)
        const client = this.stompClient
        this.stompClient = {}
        this.isConnecting = false
        this.hasConnect = false
        if (client.connected) client.disconnect()
        else client.ws?.close()
    }

    closePageDisconnect () {
        window.addEventListener('beforeunload', (event = {}) => {
            const target = event.target || {}
            const activeElement = target.activeElement || {}
            const tagName = activeElement.tagName || ''
            // a标签也会触发这个事件，需要屏蔽
            if (tagName === 'A') return
            navigator.sendBeacon(`/websocket/api/user/websocket/sessions/${this.uuid}/userIds/${getCookie('bk_uid')}/clear`)
            this.disconnect()
        })
    }

    offlineDisconnect () {
        window.addEventListener('offline', () => this.disconnect())
    }

    onlineConnect () {
        window.addEventListener('online', () => {
            if (!this.isConnecting) this.connect()
        })
    }
}

export default new StreamWebSocket()
