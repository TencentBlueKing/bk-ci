package com.tencent.devops.dispatch.exception

/** 重复派发或取消后到达的换机请求，不能上报为 Job 失败。 */
class StaleDockerAssignment : RuntimeException()
