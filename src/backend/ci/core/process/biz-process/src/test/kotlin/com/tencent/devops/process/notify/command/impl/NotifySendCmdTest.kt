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
 * The above copyright notice and this permission notice shall be included in all copies or substantial portions
 * of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR IMPLIED, INCLUDING BUT NOT
 * LIMITED TO THE WARRANTIES OF MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN
 * NO EVENT SHALL THE AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER LIABILITY,
 * WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM, OUT OF OR IN CONNECTION WITH THE
 * SOFTWARE OR THE USE OR OTHER DEALINGS IN THE SOFTWARE.
 */

package com.tencent.devops.process.notify.command.impl

import com.tencent.devops.common.pipeline.enums.BuildStatus
import com.tencent.devops.common.pipeline.pojo.setting.PipelineSetting
import com.tencent.devops.common.pipeline.pojo.setting.PipelineSubscriptionType
import com.tencent.devops.common.pipeline.pojo.setting.Subscription
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class NotifySendCmdTest {

    private fun setting(cancelSubscriptionList: List<Subscription>? = null) = PipelineSetting(
        cancelSubscriptionList = cancelSubscriptionList,
        pipelineAsCodeSettings = null
    )

    private val configured = setting(listOf(Subscription(types = setOf(PipelineSubscriptionType.EMAIL))))

    @Test
    fun manualCancelAlwaysNotifiesAsCancel() {
        assertTrue(NotifySendCmd.isCancelNotify(setting(), BuildStatus.CANCELED))
        assertTrue(NotifySendCmd.isCancelNotify(configured, BuildStatus.CANCELED))
    }

    @Test
    fun timeoutNotifiesAsCancelOnlyWhenSubscriptionHasTypes() {
        listOf(BuildStatus.QUEUE_TIMEOUT, BuildStatus.EXEC_TIMEOUT, BuildStatus.HEARTBEAT_TIMEOUT).forEach { status ->
            assertTrue(NotifySendCmd.isCancelNotify(configured, status), status.name)
            assertFalse(NotifySendCmd.isCancelNotify(setting(), status), status.name)
        }
    }

    @Test
    fun timeoutWithEmptyNotifyTypesKeepsFailureNotification() {
        val emptyTypes = setting(listOf(Subscription()))
        assertFalse(NotifySendCmd.isCancelNotify(emptyTypes, BuildStatus.EXEC_TIMEOUT))
    }

    @Test
    fun failureAndSuccessNeverNotifyAsCancel() {
        assertFalse(NotifySendCmd.isCancelNotify(configured, BuildStatus.FAILED))
        assertFalse(NotifySendCmd.isCancelNotify(configured, BuildStatus.SUCCEED))
        assertFalse(NotifySendCmd.isCancelNotify(configured, BuildStatus.QUOTA_FAILED))
    }
}
