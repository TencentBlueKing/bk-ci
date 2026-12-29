package com.tencent.devops.dispatch.pojo

/** 仅供 Worker 首次报到和报到重试使用。 */
data class DockerWorkerRequest(
    val buildId: String,
    val vmSeqId: String,
    val executeCount: Int,
    val attemptId: String
) {
    companion object {
        // The gateway derives VM_NAME from the authenticated Docker credentials, not the client request body.
        const val PREFIX = "bkci-tpa-"
        const val VM_PREFIX = "@$PREFIX"

        fun vmName(id: String, executeCount: Int, original: String) = "@$id:$executeCount:$original"
    }
}
