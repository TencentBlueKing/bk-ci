package com.tencent.devops.repository.pojo.webhook

/**
 * 代码库补全webhook增量数据的结果状态
 */
enum class WebhookDeltaStatus {
    // 获取成功或有权限访问
    OK,

    // 授权身份没有仓库权限
    NO_PERMISSION,

    // 授权身份已过期
    AUTH_EXPIRED,

    // 超时、5xx等临时故障,不能缓存
    FETCH_FAILED;

    fun cacheable() = this != FETCH_FAILED
}
