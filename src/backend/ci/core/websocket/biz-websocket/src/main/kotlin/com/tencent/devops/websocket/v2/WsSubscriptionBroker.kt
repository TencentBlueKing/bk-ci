package com.tencent.devops.websocket.v2

import com.tencent.devops.common.websocket.v2.WsInvalidation

interface WsSubscriptionBroker {
    val ready: Boolean
    fun bindingCount(): Int = 0
    fun bind(keys: Set<String>)
    fun unbind(keys: Set<String>)
    fun bindBatch(keyCounts: Map<String, Int>) {
        keyCounts.forEach { (key, count) ->
            repeat(count) { bind(setOf(key)) }
        }
    }
    fun unbindAsync(keyCounts: Map<String, Int>) {
        keyCounts.forEach { (key, count) ->
            repeat(count) { unbind(setOf(key)) }
        }
    }
    fun listen(onMessage: (String, WsInvalidation) -> Unit, onReset: () -> Unit)
}
