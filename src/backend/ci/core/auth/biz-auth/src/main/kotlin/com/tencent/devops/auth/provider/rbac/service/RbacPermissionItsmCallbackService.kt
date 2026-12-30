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
 *
 */

package com.tencent.devops.auth.provider.rbac.service

import com.tencent.devops.auth.pojo.ItsmCallBackInfo
import com.tencent.devops.auth.provider.rbac.pojo.enums.AuthItsmApprovalType
import com.tencent.devops.auth.provider.rbac.pojo.event.AuthItsmCallbackEvent
import com.tencent.devops.auth.service.iam.PermissionItsmCallbackService
import com.tencent.devops.common.event.dispatcher.trace.TraceEventDispatcher
import com.tencent.devops.common.service.tenant.TenantUtils
import org.slf4j.LoggerFactory

class RbacPermissionItsmCallbackService constructor(
    private val traceEventDispatcher: TraceEventDispatcher,
    private val itsmCreateCallbackService: ItsmCreateCallbackService,
    private val itsmService: ItsmService
) : PermissionItsmCallbackService {

    companion object {
        private val logger = LoggerFactory.getLogger(RbacPermissionItsmCallbackService::class.java)
    }

    override fun createProjectCallBack(itsmCallBackInfo: ItsmCallBackInfo) {
        val sn = itsmCallBackInfo.sn
        logger.info("itsm create|sn=$sn|step=verify|start")
        try {
            if (TenantUtils.disableEsb()) {
                itsmService.verifyItsmTicket(itsmCallBackInfo.sn)
            } else {
                itsmService.verifyItsmToken(itsmCallBackInfo.token)
            }
        } catch (e: Exception) {
            logger.error("itsm create|sn=$sn|step=verify|failed", e)
            throw e
        }
        itsmCreateCallbackService.cacheVerifiedCallbackResult(itsmCallBackInfo)
        logger.info(
            "itsm create|sn=$sn|step=dispatch|status=${itsmCallBackInfo.currentStatus}|" +
                "approved=${itsmCallBackInfo.approveResult.toBoolean()}"
        )
        traceEventDispatcher.dispatch(
            AuthItsmCallbackEvent(
                approveType = AuthItsmApprovalType.CREATE.name,
                itsmCallBackInfo = itsmCallBackInfo.copy(token = "")
            )
        )
    }

    override fun updateProjectCallback(itsmCallBackInfo: ItsmCallBackInfo) {
        logger.info("auth itsm update callback|sn=${itsmCallBackInfo.sn}")
        // 校验itsm回调token
        if (TenantUtils.disableEsb()) {
            itsmService.verifyItsmTicket(itsmCallBackInfo.sn)
        } else {
            itsmService.verifyItsmToken(itsmCallBackInfo.token)
        }
        traceEventDispatcher.dispatch(
            AuthItsmCallbackEvent(
                approveType = AuthItsmApprovalType.UPDATE.name,
                itsmCallBackInfo = itsmCallBackInfo.copy(token = "")
            )
        )
    }
}
