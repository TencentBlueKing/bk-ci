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

package com.tencent.devops.repository.config

import com.tencent.devops.repository.service.ScmApiManager
import com.tencent.devops.scm.spring.manager.ScmProviderManager
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration

@Configuration
class ScmApiAutoConfiguration {

    init {
        // SVNKit 默认的 trilead 客户端无法解析 OPENSSH PRIVATE KEY 格式私钥, 使用 apache sshd 实现
        if (System.getProperty(SVNKIT_SSH_CLIENT).isNullOrBlank()) {
            System.setProperty(SVNKIT_SSH_CLIENT, APACHE_SSH_CLIENT)
        }
    }

    @Bean
    @ConditionalOnMissingBean
    fun scmApiManager(scmProviderManager: ScmProviderManager): ScmApiManager {
        return ScmApiManager(scmProviderManager)
    }

    companion object {
        private const val SVNKIT_SSH_CLIENT = "svnkit.ssh.client"
        private const val APACHE_SSH_CLIENT = "apache"
    }
}
