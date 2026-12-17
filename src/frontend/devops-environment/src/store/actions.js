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
 * Permission is hereby granted, free of charge, to any person obtaining a copy of this software and associated documentation files (the "Software"), to deal in the Software without restriction, including without limitation the rights to use, copy, modify, merge, publish, distribute, sublicense, and/or sell copies of the Software, and to permit persons to whom the Software is furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in all copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM, OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE SOFTWARE.
 */

import Vue from 'vue'
import { SERVICE_RESOURCE_TYPE } from './constants'

const prefix = 'environment/api'
const dispatchPrefix = 'dispatch/api'
const authPrefix = 'auth/api'
const vue = new Vue()

const withDevopsChannel = (config = {}) => {
    const resType = window.devops?.$route?.params?.resType
    if (resType !== SERVICE_RESOURCE_TYPE.CREATE) {
        return config
    }

    return {
        ...config,
        headers: {
            ...(config.headers || {}),
            'X-DEVOPS-CHANNEL': 'CREATIVE_STREAM'
        }
    }
}

const NODE_FETCH_BODY_KEYS = ['parallelTaskCount', 'dockerParallelTaskCount', 'ncpus', 'memTotal']

const splitNodeFetchParams = (params = {}, tags) => {
    const query = { ...params }
    const body = {}
    if (tags) body.tags = tags
    NODE_FETCH_BODY_KEYS.forEach((key) => {
        const value = query[key]
        if (value === undefined || value === null || value === '') return
        if (key === 'ncpus') {
            const cores = Number(value)
            if (!Number.isInteger(cores)) return
            body[key] = cores
        } else {
            body[key] = String(value)
        }
        delete query[key]
    })
    return { query, body }
}

const request = {
    get (url, config) {
        return vue.$ajax.get(url, withDevopsChannel(config))
    },
    post (url, data, config) {
        return vue.$ajax.post(url, data, withDevopsChannel(config))
    },
    put (url, data, config) {
        return vue.$ajax.put(url, data, withDevopsChannel(config))
    },
    delete (url, config) {
        return vue.$ajax.delete(url, withDevopsChannel(config))
    }
}

const actions = {
    /**
     * 环境列表
     */
    requestEnvList ({ commit }, { projectId, params }) {
        const query = new URLSearchParams(params).toString()
        return request.get(`${prefix}/user/environment/${projectId}?${query}`).then(response => {
            return response
        })
    },
    /**
     * 获取环境数量
     */
    requestEnvCount ({ commit }, { projectId, createEnv = false }) {
        return request.get(`${prefix}/user/environment/${projectId}/envCount?createEnv=${createEnv}`).then(response => {
            return response
        })
    },
    /**
     * 区域集群
     */
    requestClusterList ({ commit }) {
        return request.get(`${prefix}/user/cluster/getClusterList`).then(response => {
            return response
        })
    },
    /**
     * 是否拥有创建环境权限
     */
    requestPermission ({ commit }, { projectId }) {
        return request.get(`${prefix}/user/environment/${projectId}/hasCreatePermission`).then(response => {
            return response
        })
    },
    /**
     * 创建环境
     */
    createNewEnv ({ commit }, { projectId, params }) {
        return request.post(`${prefix}/user/environment/${projectId}`, params).then(response => {
            return response
        })
    },
    /**
     * 修改环境
     */
    toModifyEnv ({ commit }, { projectId, envHashId, params }) {
        return request.post(`${prefix}/user/environment/${projectId}/${envHashId}`, params).then(response => {
            return response
        })
    },
    /**
     * 导入节点到环境
     */
    importEnvNode ({ commit }, { projectId, envHashId, params }) {
        return request.post(`${prefix}/user/environment/${projectId}/${envHashId}/addNodesNew`, params).then(response => {
            return response
        })
    },
    /**
     * 删除环境
     */
    toDeleteEnv ({ commit }, { projectId, envHashId }) {
        return request.delete(`${prefix}/user/environment/${projectId}/${envHashId}`).then(response => {
            return response
        })
    },
    /**
     * 节点列表
     */
    requestNodeList ({ commit }, { projectId, params, tags, ipListSearch }) {
        const { query, body } = splitNodeFetchParams(params, tags)
        if (ipListSearch) body.ipListSearch = ipListSearch
        const queryString = new URLSearchParams(query).toString()
        return request.post(`${prefix}/user/envnode/${projectId}/fetchNodes?${queryString}`, body).then(response => {
            return response
        })
    },
    /**
     * 预览动态环境按标签匹配到的节点列表
     */
    previewTagEnvNodes ({ commit }, { projectId, page, pageSize, tags, createMode = false, nodeSource }) {
        const query = new URLSearchParams({
            projectId,
            page,
            pageSize,
            createMode,
            // nodeSource 仅创作流生效
            ...(createMode && nodeSource ? { nodeSource } : {})
        }).toString()
        return request.post(`${prefix}/user/environment/previewTagEnvNodes?${query}`, tags).then(response => {
            return response
        })
    },
    /**
     * 节点标签列表
     */
    async requestNodeTagList ({ commit }, { projectId, createMode }) {
        try {
            const res = await request.get(`${prefix}/user/nodetag/fetchTag?projectId=${projectId}&createMode=${createMode}`)
            commit('setNodeTagList', res || [])
            return res
        } catch (err) {
            console.error(err)
            return []
        }
    },
    /**
     * 节点数量；payload 兼容旧的 projectId 字符串，或 { projectId, createMode }
     */
    async requestGetCounts ({ commit }, payload) {
        const { projectId, createMode = false } = typeof payload === 'string' ? { projectId: payload } : (payload || {})
        try {
            const query = createMode ? '?createMode=true' : ''
            const res = await request.get(`${prefix}/user/envnode/${projectId}/nodesCount${query}`)
            commit('setNodeCount', res || {})
            return res
        } catch (err) {
            console.error(err)
        }
    },
    /**
     * 创作流各节点来源（数字分身/云桌面）数量
     */
    async requestNodeSourceCounts ({ commit }, projectId) {
        try {
            const res = await request.get(`${prefix}/user/envnode/${projectId}/nodeSourceCounts`)
            commit('setNodeSourceCount', res || {})
            return res
        } catch (err) {
            console.error(err)
            commit('setNodeSourceCount', {})
            return {}
        }
    },
    createdNodeTag ({ commit }, { projectId, params }) {
        return request.post(`${prefix}/user/nodetag/create?projectId=${projectId}`, params).then(response => {
            return response
        })
    },
    deleteNodeTag ({ commit }, { projectId, tagKeyId }) {
        return request.delete(`${prefix}/user/nodetag/deleteTag?projectId=${projectId}&tagKeyId=${tagKeyId}`).then(response => {
            return response
        })
    },
    editNodeTag ({ commit }, { projectId, params }) {
        return request.put(`${prefix}/user/nodetag/updateTag?projectId=${projectId}`, params).then(response => {
            return response
        })
    },
    setNodeTag ({ commit }, { projectId, params }) {
        return request.post(`${prefix}/user/nodetag/editTag?projectId=${projectId}`, params).then(response => {
            return response
        })
    },
    batchEditTag ({ commit }, { projectId, params }) {
        return request.post(`${prefix}/user/nodetag/batchEditTag?projectId=${projectId}`, params).then(response => {
            return response
        })
    },
    /**
     * 单个环境信息
     */
    requestEnvDetail ({ commit }, { projectId, envHashId }) {
        return request.get(`${prefix}/user/environment/${projectId}/${envHashId}`).then(response => {
            return response
        })
    },
    /**
     * 删除环境节点
     */
    toDeleteEnvNode ({ commit }, { projectId, envHashId, params }) {
        return request.post(`${prefix}/user/environment/${projectId}/${envHashId}/deleteNodes`, params).then(response => {
            return response
        })
    },
    /**
     * 是否拥有创建(导入)节点权限
     */
    requestNodePermission ({ commit }, { projectId }) {
        return request.get(`${prefix}/user/envnode/${projectId}/hasCreatePermission`).then(response => {
            return response
        })
    },
    /**
     * 删除节点
     */
    toDeleteNode ({ commit }, { projectId, params }) {
        return request.post(`${prefix}/user/envnode/${projectId}/deleteNodes`, params).then(response => {
            return response
        })
    },
    /**
     * 生成构建机命令
     */
    requestDevCommand ({ commit }, { projectId, model, params }) {
        const queryString = new URLSearchParams(params).toString()

        return request.get(`${prefix}/user/environment/thirdPartyAgent/projects/${projectId}/os/${model}/generateBatchInstallLink?${queryString}`).then(response => {
            return response
        })
    },
    /**
     * 构建机Agent信息
     */
    requetConstructNode ({ commit }, { projectId, agentId }) {
        return request.get(`${prefix}/user/environment/thirdPartyAgent/projects/${projectId}/agents/${agentId}/status`).then(response => {
            return response
        })
    },
    /**
     * 导入第三方构建机
     */
    importConstructNode ({ commit }, { projectId, agentId }) {
        let params
        return request.post(`${prefix}/user/environment/thirdPartyAgent/projects/${projectId}/agents/${agentId}/import`, params).then(response => {
            return response
        })
    },
    /**
     * 是否启动第三方构建机接入
     */
    hasConstructPermission ({ commit }, { projectId, agentId }) {
        return request.get(`${prefix}/user/environment/thirdPartyAgent/projects/${projectId}/enable`).then(response => {
            return response
        })
    },
    /**
     * 获取网关列表
     */
    requestGateway ({ commit }, { projectId, model }) {
        return request.get(`${prefix}/user/environment/thirdPartyAgent/projects/${projectId}/os/${model}/gateway`).then(response => {
            return response
        })
    },
    /**
     * 修改节点名称
     */
    updateDisplayName ({ commit }, { projectId, nodeHashId, params }) {
        return request.post(`${prefix}/user/envnode/${projectId}/${nodeHashId}/updateDisplayName`, params).then(response => {
            return response
        })
    },
    /**
     * 获取节点详情
     */
    requestNodeDetail ({ commit }, { projectId, nodeHashId }) {
        return request.get(`${prefix}/user/environment/thirdPartyAgent/projects/${projectId}/nodes/${nodeHashId}/thirdPartyAgentDetail`).then(response => {
            return response
        })
    },

    /**
     * 获取agent环境变量
     */
    requestEnvs ({ commit }, { projectId, nodeHashId, params }) {
        return request.get(`${prefix}/user/environment/thirdPartyAgent/projects/${projectId}/nodes/${nodeHashId}/envs`, { params }).then(response => {
            return response
        })
    },

    /**
     * 保存agent环境变量
     */
    saveEnvs ({ commit }, { projectId, nodeHashId, params }) {
        return request.post(`${prefix}/user/environment/thirdPartyAgent/projects/${projectId}/nodes/${nodeHashId}/envs`, params).then(response => {
            return response
        })
    },

    /**
    * 获取第三方构建机任务
    */
    requestBuildList ({ commit }, { projectId, nodeHashId, page, pageSize }) {
        return request.get(`${prefix}/user/environment/thirdPartyAgent/projects/${projectId}/nodes/${nodeHashId}/listAgentBuilds?page=${page}&pageSize=${pageSize}`).then(response => {
            return response
        })
    },

    /**
    * 获取第三方构建机活动
    */
    requestActionList ({ commit }, { projectId, nodeHashId, page, pageSize }) {
        return request.get(`${prefix}/user/environment/thirdPartyAgent/projects/${projectId}/nodes/${nodeHashId}/listAgentActions?page=${page}&pageSize=${pageSize}`).then(response => {
            return response
        })
    },

    /**
    * 设置agent构建并发数
    */
    saveParallelTaskCount ({ commit }, { projectId, nodeHashId, count }) {
        return request.post(`${prefix}/user/environment/thirdPartyAgent/projects/${projectId}/nodes/${nodeHashId}/parallelTaskCount?parallelTaskCount=${count}`).then(response => {
            return response
        })
    },

    /**
    * 获取 CPU 使用率图表数据
    */
    getNodeCpuMetrics ({ commit }, { params }) {
        return request.get(`${prefix}/user/environment/thirdPartyAgent/projects/${params.projectId}/nodes/${params.nodeHashId}/queryCpuUsageMetrix?timeRange=${params.timeRange}`).then(response => {
            return response
        })
    },

    /**
    * 获取内存使用率图表数据
    */
    getNodeMemoryMetrics ({ commit }, { params }) {
        return request.get(`${prefix}/user/environment/thirdPartyAgent/projects/${params.projectId}/nodes/${params.nodeHashId}/queryMemoryUsageMetrix?timeRange=${params.timeRange}`).then(response => {
            return response
        })
    },

    /**
    * 获取网络图表数据
    */
    getNodeNetworkMetrics ({ commit }, { params }) {
        return request.get(`${prefix}/user/environment/thirdPartyAgent/projects/${params.projectId}/nodes/${params.nodeHashId}/queryNetMetrix?timeRange=${params.timeRange}`).then(response => {
            return response
        })
    },

    /**
    * 获取磁盘IO图表数据
    */
    getNodeDiskioMetrics ({ commit }, { params }) {
        return request.get(`${prefix}/user/environment/thirdPartyAgent/projects/${params.projectId}/nodes/${params.nodeHashId}/queryDiskioMetrix?timeRange=${params.timeRange}`).then(response => {
            return response
        })
    },

    requestShareEnvProjectList (_, { projectId, envHashId, params }) {
        return request.get(`${prefix}/user/environment/${projectId}/${envHashId}/list`, { params })
    },

    requestProjects (_, { projectId, envHashId, page, pageSize, search }) {
        return request.get(`${prefix}/user/environment/${projectId}/${envHashId}/list_user_project?page=${page}&pageSize=${pageSize}&search=${search}`)
    },

    shareEnv (_, { projectId, envHashId, body }) {
        return request.post(`${prefix}/user/environment/${projectId}/${envHashId}/share`, body)
    },

    removeProjectShare (_, { projectId, envHashId, sharedProjectId }) {
        return request.delete(`${prefix}/user/environment/${projectId}/${envHashId}/${sharedProjectId}/sharedProject`)
    },
    enableNode (_, { projectId, envHashId, nodeHashId, enableNode, reason, nodeHashIds }) {
        const body = { reason }
        const hashIds = Array.isArray(nodeHashIds) ? nodeHashIds.filter(Boolean) : []
        if (hashIds.length) body.nodeHashIds = hashIds
        return request.put(
            `${prefix}/user/environment/${projectId}/${envHashId}/enableNode/${nodeHashId}?enableNode=${enableNode}`,
            body,
            hashIds.length ? { originalResponse: true } : undefined
        )
    },
    /**
    * 设置docker构建并发数
    */
    saveDockerParallelTaskCount ({ commit }, { projectId, nodeHashId, count }) {
        return request.post(`${prefix}/user/environment/thirdPartyAgent/projects/${projectId}/nodes/${nodeHashId}/dockerParallelTaskCount?count=${count}`).then(response => {
            return response
        })
    },
    /**
     * 查询节点或环境的容器配置。scope 为 ENV 或 NODE，resourceId 为 hashId。
     * 没有记录时后端返回 docker，cpus、memory 为 null。
     */
    requestDockerConfig ({ commit }, { projectId, scope, resourceId }) {
        return request.get(`${prefix}/user/environment/dockerConfig/${projectId}/${scope}/${resourceId}`).then(response => {
            return response
        })
    },
    /**
     * 保存容器配置。未出现的字段保持不变。
     * 环境不能带 containerRuntime；创作节点不能带 cpus、memory。
     */
    saveDockerConfig ({ commit }, { projectId, scope, resourceId, params }) {
        return request.post(`${prefix}/user/environment/dockerConfig/${projectId}/${scope}/${resourceId}`, params).then(response => {
            return response
        })
    },
    /**
     * 批量保存节点容器 CPU、内存。缺省字段保持不变，空字符串表示不限。不能带 containerRuntime。
     */
    batchSaveNodeDockerConfig ({ commit }, { projectId, nodeIds, config }) {
        return request.post(`${prefix}/user/environment/dockerConfig/${projectId}/nodes/batch`, {
            nodeIds,
            config
        }).then(response => {
            return response
        })
    },
    /**
     * 获取构建机最近执行记录
     */
    getLatestBuildPipelineList ({ commit }, { projectId }) {
        return request.get(`${prefix}/user/environment/thirdPartyAgent/projects/${projectId}/listLatestBuildPipelines`)
    },

    exportNodeListCSV ({ commit }, { projectId, params }) {
        const { query, body } = splitNodeFetchParams(params)
        const queryString = new URLSearchParams(query).toString()
        return request.post(`${prefix}/user/envnode/${projectId}/listNew_export?${queryString}`, body, {
            originalResponse: true
        }).then(response => {
            return response
        })
    },
    batchChangeImportUser ({ commit }, { projectId, nodeHashIds }) {
        return request.post(`${prefix}/user/envnode/${projectId}/batchChangeImportUser`, nodeHashIds).then(response => {
            return response
        })
    },
    batchUpdateParallelTaskCount ({ commit }, { projectId, params }) {
        return request.post(`${prefix}/user/environment/thirdPartyAgent/projects/${projectId}/nodes/batchUpdateParallelTaskCount`, params).then(response => {
            return response
        })
    },
    requestEnvNodeList ({ commit }, { projectId, envHashId, params }) {
        const queryString = new URLSearchParams(params).toString()
        return request.get(`${prefix}/user/environment/${projectId}/${envHashId}/listNodesNew?${queryString}`).then(response => {
            return response
        })

    },
    // 获取环境的环境变量列表
    requestEnvParamsList ({ commit }, { projectId, envHashId, params }) {
        const queryString = new URLSearchParams(params).toString()
        return request.get(`${prefix}/user/environment/${projectId}/${envHashId}/envs?${queryString}`).then(response => {
            return response
        })
    },

    // 获取agent任务详情列表（视图：PIPELINE / JOB / BUILD）
    requestAgentPipelineList ({ commit }, { projectId, body }) {
        return vue.$ajax.post(`${dispatchPrefix}/user/agents/listAgentPipeline?projectId=${projectId}`, body).then(response => {
            return response
        })
    },

    // 根据 PipelineId 获取 Agent 构建记录（流水线视图展开）
    fetchAgentBuildsByPipeline ({ commit }, { projectId, pipelineId, body }) {
        return vue.$ajax.post(`${dispatchPrefix}/user/agents/fetchAgentBuildsByPipeline?projectId=${projectId}&pipelineId=${pipelineId}`, body).then(response => {
            return response
        })
    },

    // 根据 JobId 获取 Agent 构建记录（Job 视图展开）
    fetchAgentBuildsByJob ({ commit }, { projectId, body }) {
        return vue.$ajax.post(`${dispatchPrefix}/user/agents/fetchAgentBuildsByJob?projectId=${projectId}`, body).then(response => {
            return response
        })
    },

    // 根据 BuildId 获取 Agent 构建记录（构建视图展开）
    fetchAgentBuildsByBuild ({ commit }, { projectId, buildId, executeCount, body }) {
        const query = new URLSearchParams(
            Object.entries({ projectId, buildId, executeCount }).filter(([, v]) => v !== undefined)
        ).toString()
        return vue.$ajax.post(`${dispatchPrefix}/user/agents/fetchAgentBuildsByBuild?${query}`, body).then(response => {
            return response
        })
    },

    /**
     * 根据Job名称搜索
     * @param {Object} params - 查询参数
     * @param {string} params.projectId - 项目ID
     * @param {string} params.agentId - Agent ID (可选)
     * @param {string} params.envId - 环境ID
     * @param {string} params.jobName - Job名称
     */
    searchJobByName ({ commit }, { params }) {
        const queryString = new URLSearchParams(params).toString()
        return request.get(`${dispatchPrefix}/user/agents/listAgentPipelineJobs/searchByJobName?${queryString}`).then(response => {
            return response
        })
    },

    /**
     * 根据流水线名称搜索
     * @param {Object} params - 查询参数
     * @param {string} params.projectId - 项目ID
     * @param {string} params.agentId - Agent ID (可选)
     * @param {string} params.envId - 环境ID
     * @param {string} params.pipelineName - 流水线名称
     */
    searchPipelineByName ({ commit }, { params }) {
        const queryString = new URLSearchParams(params).toString()
        return request.get(`${dispatchPrefix}/user/agents/listAgentPipelineJobs/searchByPipelineName?${queryString}`).then(response => {
            return response
        })
    },

    /**
     * 根据触发人搜索
     * @param {Object} params - 查询参数
     * @param {string} params.projectId - 项目ID
     * @param {string} params.agentId - Agent ID (可选)
     * @param {string} params.envId - 环境ID
     * @param {string} params.creator - 触发人
     */
    searchByCreator ({ commit }, { params }) {
        const queryString = new URLSearchParams(params).toString()
        return request.get(`${dispatchPrefix}/user/agents/listAgentPipelineJobs/searchByCreator?${queryString}`).then(response => {
            return response
        })
    },

    /**
     * 获取Agent离线记录
     * @param {Object} params - 查询参数
     * @param {string} params.projectId - 项目ID
     * @param {string} params.agentHashId - Agent Hash ID
     * @param {number} params.page - 页码
     * @param {number} params.pageSize - 每页条数
     */
    requestAgentOfflinePeriod ({ commit }, { projectId, agentHashId, page, pageSize }) {
        return request.get(`${prefix}/user/environment/thirdPartyAgent/projects/${projectId}/nodes/${agentHashId}/listAgentOfflinePeriod?page=${page}&pageSize=${pageSize}`).then(response => {
            return response
        })
    },
    /**
     * 获取操作日志列表
     * GET /api/user/environment/{projectId}/operateLog/list
     * @param {string} projectId - 项目ID
     * @param {Object} params - 查询参数
     * @param {string} params.envHashId - 环境HashID
     * @param {string} params.operator - 操作人（可选）
     * @param {number} params.page - 页码
     * @param {number} params.pageSize - 每页条数
     */
    requestOperateLogList (_, { params }) {
        const queryString = new URLSearchParams(params).toString()
        return request.get(`${prefix}/user/environment//operateLog?${queryString}`).then(response => {
            return response
        })
    },

    /**
     * 获取项目成员列表
     * GET /api/user/auth/resource/member/{projectId}/listProjectMembers?memberType=user
     * @param {string} projectId - 项目ID
     */
    requestProjectMembers (_, { projectId, page, pageSize }) {
        return request.get(`${authPrefix}/user/auth/resource/member/${projectId}/listProjectMembers?memberType=user&page=${page}&pageSize=${pageSize}`).then(response => {
            return response
        })
    },

    /**
     * 创建或复用构建机安装会话（后端 PR #13584）
     * 同一份配置（configFingerprint）+ 同一创建人在有效期内重复创建返回同一条命令（reused: true）
     * @param {string} projectId - 项目ID
     * @param {Object} params - AgentInstallSessionRequest
     * @param {string} params.mode - 安装模式 FIRST_IMPORT / REINSTALL
     * @param {string} params.os - 操作系统 LINUX / MACOS / WINDOWS
     * @param {string} [params.zone] - 接入点（地区）
     * @param {string} [params.installType] - Windows 安装模式 SERVICE / TASK
     * @param {number} params.parallelTaskCount - 最大构建并发数（0 表示无限制）
     * @param {number} [params.dockerParallelTaskCount] - Docker 最大构建并发数（0 表示无限制，仅支持 Docker 的操作系统生效）
     * @param {Array<{tagKeyId: string, tagValueId: string}>} [params.tags] - 初始标签
     * @param {string} [params.targetAgentId] - 重装目标 Agent Hash ID（REINSTALL 必填）
     * @returns {Promise<{sessionId: string, command: string, expiredAt: string, reused: boolean, preview: Object, summary: Object}>}
     */
    requestCreateInstallSession ({ commit }, { projectId, params }) {
        return request.post(`${prefix}/user/environment/thirdPartyAgent/projects/${projectId}/installSessions`, params).then(response => {
            return response
        })
    },

    /**
     * 预览构建机安装会话配置（环境匹配预览等，请求体同创建会话）
     * 导入态返回 matchedEnvironments / pendingEnvironments；
     * 重装态返回 associated / willJoin / willLeave / pending（diff 由后端计算）
     * @param {string} projectId - 项目ID
     * @param {Object} params - AgentInstallSessionRequest（同 requestCreateInstallSession，含 dockerParallelTaskCount）
     * @returns {Promise<AgentInstallSessionPreview>}
     */
    requestInstallSessionPreview ({ commit }, { projectId, params }) {
        return request.post(`${prefix}/user/environment/thirdPartyAgent/projects/${projectId}/installSessions/preview`, params).then(response => {
            return response
        })
    },

    /**
     * 获取安装会话详情（含 status / command / expiredAt / summary）
     * @param {string} projectId - 项目ID
     * @param {string} sessionId - 会话ID，由 requestCreateInstallSession 返回
     * @returns {Promise<{sessionId: string, status: string, command: string, expiredAt: string, summary: Object}>}
     */
    requestInstallSessionDetail ({ commit }, { projectId, sessionId }) {
        return request.get(`${prefix}/user/environment/thirdPartyAgent/projects/${projectId}/installSessions/${sessionId}`).then(response => {
            return response
        })
    },

    /**
     * 获取安装会话下节点结果（状态机：PENDING / INSTALLING / IMPORTING / SUCCEEDED / FAILED）
     * @param {string} projectId - 项目ID
     * @param {string} sessionId - 会话ID
     * @returns {Promise<Array<{agentId: string, nodeId: string, status: string, displayName: string, hostname: string, ip: string, errorMessage: string, startedAt: string, finishedAt: string, agentVersion: string}>>}
     */
    requestInstallSessionNodes ({ commit }, { projectId, sessionId }) {
        return request.get(`${prefix}/user/environment/thirdPartyAgent/projects/${projectId}/installSessions/${sessionId}/nodes`).then(response => {
            return response
        })
    },

    /**
     * 重新生成已过期的安装会话（返回新 sessionId，previousSessionId 串联历史）
     * @param {string} projectId - 项目ID
     * @param {string} sessionId - 已过期的会话ID
     * @returns {Promise<{sessionId: string, command: string, expiredAt: string, reused: boolean}>}
     */
    requestRegenerateInstallSession ({ commit }, { projectId, sessionId }) {
        return request.post(`${prefix}/user/environment/thirdPartyAgent/projects/${projectId}/installSessions/${sessionId}/regenerate`).then(response => {
            return response
        })
    },

    /**
     * 获取构建机重装上下文（回填当前并发数、标签快照与环境预览）
     * @param {string} projectId - 项目ID
     * @param {string} agentId - Agent Hash ID
     * @returns {Promise<{agentId: string, displayName: string, os: string, zone: string, installType: string, parallelTaskCount: number, tags: Array, preview: Object, canReinstall: boolean, denyReason: string}>}
     */
    requestReinstallContext ({ commit }, { projectId, agentId }) {
        return request.get(`${prefix}/user/environment/thirdPartyAgent/projects/${projectId}/agents/${agentId}/reinstallContext`).then(response => {
            return response
        })
    }
}

export default actions
