/*
 * Tencent is pleased to support the open source community by making BK-CI 蓝鲸持续集成平台 available.
 *
 * Copyright (C) 2019 Tencent.  All rights reserved.
 *
 * BK-CI 蓝鲸持续集成平台 is licensed under the MIT license.
 *
 * A copy of the MIT License is included in this file.
 *
 *
 * Terms of the MIT License:
 * ---------------------------------------------------
 * Permission is hereby granted, free of charge, to any person obtaining a copy of this software and associated
 * documentation files (the "Software"), to deal in the Software without restriction, including without limitation the
 * rights to use, copy, modify, merge, publish, distribute, sublicense, and/or sell copies of the Software, and to
 * permit persons to whom the Software is furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in all copies or substantial portions of
 * the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR IMPLIED, INCLUDING BUT NOT
 * LIMITED TO THE WARRANTIES OF MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN
 * NO EVENT SHALL THE AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER LIABILITY,
 * WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM, OUT OF OR IN CONNECTION WITH THE
 * SOFTWARE OR THE USE OR OTHER DEALINGS IN THE SOFTWARE.
 */

package com.tencent.devops.ai.interact.service

import com.tencent.devops.model.ai.tables.records.TAiInteractCardRecord
import com.tencent.devops.model.ai.tables.records.TAiInteractSessionRecord
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component

enum class AiInteractNotifyStage(val code: Int) {
    WAITING_ENTER(1),
    REMAINING_30_PCT(2),
    REMAINING_10_PCT(3),
    TIMEOUT_FAILED(4)
}

/**
 * 交互式 AI 插件决策提醒扩展点（四时点：进入等待 / 剩30% / 剩10% / 超时失败）。
 *
 * 默认挂载 [NoOpAiInteractNotifier] 仅记录脱敏审计日志；
 * 后续对接蓝盾 notify 微服务时注册自定义 Bean 即可无侵入替换。
 */
interface AiInteractNotifier {
    fun notify(
        session: TAiInteractSessionRecord,
        roundNo: Int,
        cards: List<TAiInteractCardRecord>,
        stage: AiInteractNotifyStage,
        decisionUrl: String
    )
}

@Component
class NoOpAiInteractNotifier : AiInteractNotifier {

    override fun notify(
        session: TAiInteractSessionRecord,
        roundNo: Int,
        cards: List<TAiInteractCardRecord>,
        stage: AiInteractNotifyStage,
        decisionUrl: String
    ) {
        val summary = cards.firstOrNull()?.title?.take(60).orEmpty()
        logger.info(
            "[AiInteractNotify] stage={}, sessionId={}, buildId={}, taskId={}, execCount={}, " +
                "roundNo={}, cardCount={}, channels={}, summary={}, decisionUrl={}",
            stage.name,
            session.sessionId,
            session.buildId,
            session.taskId,
            session.executeCount,
            roundNo,
            cards.size,
            session.notifyChannels,
            summary,
            decisionUrl
        )
    }

    companion object {
        private val logger = LoggerFactory.getLogger(NoOpAiInteractNotifier::class.java)
    }
}
