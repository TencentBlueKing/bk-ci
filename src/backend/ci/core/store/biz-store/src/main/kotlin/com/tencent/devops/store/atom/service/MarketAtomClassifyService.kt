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

package com.tencent.devops.store.atom.service

import com.tencent.devops.common.api.pojo.Result
import com.tencent.devops.store.pojo.atom.AtomClassifyInfo
import com.tencent.devops.store.pojo.atom.AtomUpdateRequest
import com.tencent.devops.store.pojo.atom.MarketAtomClassify
import com.tencent.devops.store.pojo.atom.MarketAtomUpdateRequest
import com.tencent.devops.store.pojo.common.enums.ServiceScopeEnum
import org.jooq.DSLContext

/**
 * 插件市场-插件分类业务逻辑类
 *
 * since: 2019-01-15
 */
interface MarketAtomClassifyService {

    /**
     * 获取所有插件分类信息
     */
    fun getAllAtomClassify(serviceScope: ServiceScopeEnum?): Result<List<MarketAtomClassify>>

    /**
     * 获取插件分类信息
     * @param atomCode 插件标识
     * @return 插件分类信息
     */
    fun getAtomClassifyInfo(atomCode: String): Result<AtomClassifyInfo?>

    /**
     * 查询所有归属 AI Agent 分类的插件标识列表
     */
    fun listAiAtomCodes(): List<String>

    /**
     * 判断 task.json 的 props 是否声明了交互式 AI 能力（config.interactive）
     */
    fun hasInteractiveConfig(propsJson: String?): Boolean

    /**
     * 解析插件发布/升级请求分类：若 props 声明了交互式 AI 能力，则自动归到 AI Agent 分类（aiAgent）
     */
    fun resolveMarketUpdateRequestWithAiClassify(
        context: DSLContext,
        request: MarketAtomUpdateRequest,
        propsJson: String?
    ): MarketAtomUpdateRequest

    /**
     * 解析 OP 更新插件请求分类：若 props 声明了交互式 AI 能力，则自动归到 AI Agent 分类（aiAgent）
     */
    fun resolveAtomUpdateRequestWithAiClassify(
        context: DSLContext,
        request: AtomUpdateRequest
    ): AtomUpdateRequest
}
