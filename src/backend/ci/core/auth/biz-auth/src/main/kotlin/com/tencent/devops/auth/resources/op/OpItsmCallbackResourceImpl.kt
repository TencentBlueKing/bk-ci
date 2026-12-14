package com.tencent.devops.auth.resources.op

import com.tencent.devops.auth.api.op.OpItsmCallbackResource
import com.tencent.devops.auth.pojo.vo.ItsmCreateCallbackReplayVO
import com.tencent.devops.auth.provider.rbac.service.ItsmCreateCallbackService
import com.tencent.devops.common.api.pojo.Result
import com.tencent.devops.common.web.RestResource
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty

@RestResource
@ConditionalOnProperty(prefix = "auth", name = ["idProvider"], havingValue = "rbac")
class OpItsmCallbackResourceImpl(
    private val itsmCreateCallbackService: ItsmCreateCallbackService
) : OpItsmCallbackResource {

    override fun replayCreateCallback(
        operator: String,
        projectCode: String,
        sn: String,
        confirm: Boolean,
        deleteManagerId: Int?
    ): Result<ItsmCreateCallbackReplayVO> {
        return Result(
            data = itsmCreateCallbackService.replayCreateCallback(
                operator = operator,
                projectCode = projectCode,
                sn = sn,
                confirm = confirm,
                deleteManagerId = deleteManagerId
            )
        )
    }
}
