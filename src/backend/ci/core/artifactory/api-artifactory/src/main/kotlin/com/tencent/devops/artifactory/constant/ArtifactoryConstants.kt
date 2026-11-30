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

package com.tencent.devops.artifactory.constant

import com.tencent.devops.common.service.tenant.TenantUtils

const val BK_CI_ATOM_DIR = "bk-atom"
const val BK_CI_PLUGIN_FE_DIR = "bk-plugin-fe"

const val REALM_LOCAL = "local"
const val REALM_BK_REPO = "bkrepo"
const val BKREPO_DEFAULT_USER = "admin"

const val BKREPO_COMMOM_REPO = "common"
const val REPO_NAME_PIPELINE = "pipeline"
const val REPO_NAME_CUSTOM = "custom"
const val REPO_NAME_IMAGE = "image"
const val REPO_NAME_REPORT = "report"
const val REPO_NAME_PLUGIN = "plugin"
const val REPO_NAME_STATIC = "static"
const val REPO_NAME_CREATIVE = "creative_stream_repo"

private const val BKREPO_DEVOPS_PROJECT_ID = "devops"
const val BKREPO_STORE_PROJECT_ID = "bk-store"
private const val BKREPO_STATIC_PROJECT_ID = "bkcdn"

private val BKREPO_PLATFORM_PROJECT_IDS = setOf(
    BKREPO_DEVOPS_PROJECT_ID,
    BKREPO_STORE_PROJECT_ID,
    BKREPO_STATIC_PROJECT_ID
)

fun bkRepoDevopsProjectId() = TenantUtils.bkrepoPlatformProjectId(BKREPO_DEVOPS_PROJECT_ID)

fun bkRepoStoreProjectId() = TenantUtils.bkrepoPlatformProjectId(BKREPO_STORE_PROJECT_ID)

fun bkRepoStaticProjectId() = TenantUtils.bkrepoPlatformProjectId(BKREPO_STATIC_PROJECT_ID)

/**
 * 兜底规范化平台内置制品库项目名（devops / bk-store / bkcdn）。
 * 第三方构建机或旧版客户端未注入 BK_CI_BKREPO_PROJECT_PREFIX 时，可能传入无前缀的平台项目名；
 * 单租户前缀为空、普通业务项目或已带前缀（含 '.'）时原样返回。
 */
fun normalizeBkRepoPlatformProjectId(projectId: String): String {
    return if (projectId in BKREPO_PLATFORM_PROJECT_IDS) {
        TenantUtils.bkrepoPlatformProjectId(projectId)
    } else {
        projectId
    }
}
