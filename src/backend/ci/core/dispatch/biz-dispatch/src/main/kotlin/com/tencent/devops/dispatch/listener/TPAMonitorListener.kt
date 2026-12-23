package com.tencent.devops.dispatch.listener

import com.tencent.devops.dispatch.pojo.TPAMonitorEvent
import com.tencent.devops.dispatch.service.AgentReassignmentService
import com.tencent.devops.dispatch.service.ThirdPartyAgentMonitorService
import com.tencent.devops.dispatch.service.ThirdPartyDispatchService
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.stereotype.Service

@Service
class TPAMonitorListener @Autowired constructor(
    private val monitorService: ThirdPartyAgentMonitorService,
    private val reassignment: AgentReassignmentService,
    private val selector: ThirdPartyDispatchService
) {
    fun listenTPAMonitorEvent(event: TPAMonitorEvent) {
        if (event.reassignAttemptId == null) {
            monitorService.monitorQueue(event)
        } else {
            reassignment.retry(event, selector)
        }
    }
}