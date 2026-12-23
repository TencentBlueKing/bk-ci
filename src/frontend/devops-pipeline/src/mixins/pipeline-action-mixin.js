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

import { statusAlias } from '@/utils/pipelineStatus'
import { convertMStoStringByRule, convertMStoString, convertTime, isShallowEqual, navConfirm } from '@/utils/util'
import { mapActions, mapGetters, mapMutations, mapState } from 'vuex'
import { watchRealtime } from '../../../common-lib/websocket/bridge'
import { beginStatusRequest, loadStatusBatches, pipelineStatusPatch } from '../../../common-lib/websocket/pipelineStatus'

import {
    ALL_PIPELINE_VIEW_ID,
    ARCHIVE_VIEW_ID,
    COLLECT_VIEW_ID,
    DELETED_VIEW_ID,
    MY_PIPELINE_VIEW_ID,
    RECENT_USED_VIEW_ID,
    UNCLASSIFIED_PIPELINE_VIEW_ID
} from '@/store/constants'
import {
    handleProjectNoPermission,
    PROJECT_RESOURCE_ACTION,
    RESOURCE_ACTION,
    RESOURCE_TYPE,
    TEMPLATE_RESOURCE_ACTION
} from '@/utils/permission'

import { ORDER_ENUM, PIPELINE_SORT_FILED, pipelineTabIdMap, VERSION_STATUS_ENUM } from '@/utils/pipelineConst'

const buildDescriptionKeys = ['lastBuildMsg', 'latestBuildUserId', 'startType', 'webhookAliasName', 'webhookMessage']

export default {
    data () {
        return {
            pipelineMap: {}
        }
    },
    computed: {
        ...mapGetters('pipelines', [
            'groupMap'
        ]),
        ...mapState('pipelines', [
            'isManage'
        ]),
        currentGroup () {
            return this.groupMap?.[this.$route.params.viewId]
        },
        realtimePipelineKey () {
            return `${this.$route.params.projectId}:${Object.keys(this.pipelineMap).sort().join(',')}`
        },
        statusIconMap () {
            return {
                SUCCEED: 'check-circle-shape',
                FAILED: 'close-circle-shape',
                RUNNING: 'circle-2-1',
                PAUSE: 'play-circle-shape',
                CANCELED: 'abort',
                SKIP: 'redo-arrow'
            }
        }
    },
    watch: {
        realtimePipelineKey () { this.startRealtimeStatus() }
    },
    beforeDestroy () { this.realtimeStatus?.dispose() },
    methods: {
        async loadPipelineStatus (projectId, ids) {
            const isCurrent = beginStatusRequest(ids.map(id => this.pipelineMap[id]).filter(Boolean))
            const data = await loadStatusBatches(ids, pipelineIds =>
                this.$store.dispatch('pipelines/requestPipelineRuntimeStatus', { projectId, pipelineIds }))
            return { data, isCurrent, projectId }
        },
        applyPipelineStatus ({ data, isCurrent, projectId }) {
            if (this.$route.params.projectId === projectId) this.updatePipelineStatus(data, isCurrent)
        },
        refreshPipelineStatus () {
            return this.loadPipelineStatus(this.$route.params.projectId, Object.keys(this.pipelineMap))
                .then(this.applyPipelineStatus)
                .catch(console.error)
        },
        startRealtimeStatus () {
            this.realtimeStatus?.dispose()
            const projectId = this.$route.params.projectId
            const pipelineIds = Object.keys(this.pipelineMap)
            this.deniedPipelineIds = new Set()
            this.realtimeStatus = watchRealtime({
                topics: pipelineIds.map(id => `ps:${projectId}:${id}`),
                immediate: false,
                load: dirtyTopics => {
                    const ids = dirtyTopics?.length
                        ? dirtyTopics.map(topic => topic.split(':')[2]).filter(id => id && pipelineIds.includes(id))
                        : pipelineIds
                    return this.loadPipelineStatus(projectId, ids)
                },
                apply: this.applyPipelineStatus,
                onForbidden: topic => {
                    const id = topic.split(':')[2]
                    this.updatePipelineStatus({ [id]: { latestBuildId: null } })
                    this.deniedPipelineIds.add(id)
                    if (this.pipelineMap[id]) Object.assign(this.pipelineMap[id], {
                        latestBuildRoute: null, pipelineActions: [], disabled: true
                    })
                }
            })
        },
        ...mapMutations('pipelines', [
            'updatePipelineActionState',
            'addCollectViewPipelineCount'
        ]),
        ...mapActions('pipelines', [
            'requestAllPipelinesListByFilter',
            'requestRecyclePipelineList',
            'requestArchivePipelineList',
            'requestToggleCollect',
            'deletePipeline',
            'copyPipeline',
            'restorePipeline',
            'deleteMigrateArchive',
            'lockPipeline',
            'requestPipelineYamlInfo'
        ]),
        async getPipelines (query = {}) {
            try {
                const { viewId, ...restQuery } = query
                const queryParams = {
                    sortType: localStorage.getItem('pipelineSortType') ?? PIPELINE_SORT_FILED.createTime,
                    collation: localStorage.getItem('pipelineSortCollation') ?? ORDER_ENUM.descending,
                    ...this.$route.query,
                    ...restQuery
                }
                const otherViews = viewId !== DELETED_VIEW_ID && viewId !== ARCHIVE_VIEW_ID

                const requestParams = {
                    projectId: this.$route.params.projectId,
                    ...queryParams,
                    viewId,
                    ...(otherViews ? { showDelete: true } : {})
                }

                if (viewId === DELETED_VIEW_ID) {
                    return this.requestRecyclePipelineList(requestParams)
                }

                if (otherViews) {
                    if (!isShallowEqual(queryParams, this.$route.query)) {
                        this.$router.replace({ query: queryParams })
                    }
                }
                const apiRequest = viewId === ARCHIVE_VIEW_ID
                    ? this.requestArchivePipelineList
                    : this.requestAllPipelinesListByFilter
                const { page, count, records } = await apiRequest(requestParams)
                const pipelineList = records.map((item, index) => {
                    const isArchive = viewId === ARCHIVE_VIEW_ID
                    const archiveQuery = isArchive ? { archiveFlag: true } : {}
                    const isDraft = item.latestVersionStatus === VERSION_STATUS_ENUM.COMMITTING

                    const archiveObj = {
                        ...item,
                        latestBuildStartDate: this.getLatestBuildFromNow(item.latestBuildStartTime),
                        updater: item.lastModifyUser,
                        updateDate: convertTime(item.updateTime),
                        duration: this.calcDuration(item),
                        latestBuildUserId: item.lastModifyUser,
                        onlyDraftVersion: isDraft,
                        historyRoute: {
                            name: isDraft ? 'pipelinesEdit' : 'pipelinesHistory',
                            params: {
                                projectId: item.projectId,
                                pipelineId: item.pipelineId,
                                type: item.onlyDraftVersion ? pipelineTabIdMap.pipeline : 'history'
                            },
                            query: archiveQuery
                        },
                        latestBuildRoute: {
                            name: 'pipelinesDetail',
                            params: {
                                type: 'executeDetail',
                                projectId: item.projectId,
                                pipelineId: item.pipelineId,
                                buildNo: item.latestBuildId
                            },
                            query: archiveQuery
                        }
                    }

                    if (otherViews) {
                        return Object.assign(archiveObj, {
                            latestBuildUserId: item.latestBuildUserId,
                            progress: this.calcProgress(item),
                            pipelineActions: this.getPipelineActions(item, index),
                            disabled: this.isDisabledPipeline(item),
                            tooltips: this.disabledTips(item),
                            latestBuildStageStatus: this.getLatestBuildStageStatus(item),
                            released: item.latestVersionStatus === VERSION_STATUS_ENUM.RELEASED,
                            onlyBranchVersion: item.latestVersionStatus === VERSION_STATUS_ENUM.BRANCH
                        })
                    } else {
                        return archiveObj
                    }
                })

                if (otherViews) {
                    this.pipelineMap = pipelineList.reduce((acc, item) => {
                        acc[item.pipelineId] = item
                        return acc
                    }, {})
                }
                return {
                    page,
                    count,
                    records: pipelineList
                }
            } catch (e) {
                if (e.code === 403) {
                    handleProjectNoPermission({
                        projectId: this.$route.params.projectId,
                        resourceCode: this.$route.params.projectId,
                        action: PROJECT_RESOURCE_ACTION.MANAGE
                    })
                } else {
                    this.$showTips({
                        message: e.message || e,
                        theme: 'error'
                    })
                }
                return false
            }
        },
        getLatestBuildFromNow (latestBuildStartTime) {
            return latestBuildStartTime ? convertTime(latestBuildStartTime) : '--'
        },
        calcDuration ({ latestBuildEndTime, latestBuildStartTime, latestBuildNum }) {
            if (latestBuildNum && latestBuildEndTime && latestBuildStartTime) {
                const duration = convertMStoStringByRule(latestBuildEndTime - latestBuildStartTime)
                return this.$t('history.tableMap.totalTime', [duration])
            }
            return '--'
        },
        isDisabledPipeline (pipeline) {
            return pipeline.lock || pipeline.yamlLocked || !pipeline.canManualStartup
        },
        disabledTips (pipeline) {
            if (!this.isDisabledPipeline(pipeline)) return { disabled: true }
            return this.$t((pipeline.lock || pipeline.yamlLocked) ? 'pipelineLockTips' : 'pipelineManualDisable')
        },
        calcProgress ({ latestBuildStatus, lastBuildFinishCount = 0, lastBuildTotalCount = 1, currentTimestamp, latestBuildStartTime }) {
            if (latestBuildStatus === statusAlias.RUNNING && latestBuildStartTime && currentTimestamp) {
                const percent = lastBuildTotalCount ? Math.floor((lastBuildFinishCount / lastBuildTotalCount) * 100) : 0
                return `${this.$t('execedTimes')}${convertMStoStringByRule(currentTimestamp - latestBuildStartTime)}(${percent}%)`
            }
            return ''
        },
        getPipelineActions (pipeline) {
            const isShowRemovedAction = ![
                ALL_PIPELINE_VIEW_ID,
                COLLECT_VIEW_ID,
                MY_PIPELINE_VIEW_ID,
                UNCLASSIFIED_PIPELINE_VIEW_ID,
                RECENT_USED_VIEW_ID
            ].includes(this.$route.params.viewId)
            const removedActionAuthMap = this.currentGroup?.projected
                ? {
                    hasPermission: this.isManage,
                    disablePermissionApi: true,
                    permissionData: {
                        projectId: pipeline.projectId,
                        resourceType: 'project',
                        resourceCode: pipeline.projectId,
                        action: PROJECT_RESOURCE_ACTION.MANAGE
                    }
                }
                : {}
            const isDynamicGroup = this.currentGroup?.viewType === 1
            const isBuilding = pipeline.runningBuildCount > 0
            
            const isDraft = pipeline.latestVersionStatus === VERSION_STATUS_ENUM.COMMITTING
            let archiveTooltip
            if (isBuilding) {
                archiveTooltip = this.$t('archive.unableToFile')
            } else if (isDraft) {
                archiveTooltip = this.$t('archive.onlyDraftVersion')
            } else if (pipeline.archivingFlag) {
                archiveTooltip = this.$t('archive.archiving')
            } else {
                archiveTooltip = false
            }
            const editPermData = {
                projectId: pipeline.projectId,
                resourceType: RESOURCE_TYPE.PIPELINE,
                resourceCode: pipeline.pipelineId,
                action: RESOURCE_ACTION.EDIT
            }

            return [
                {
                    text: this.$t((pipeline.lock || pipeline.yamlLocked) ? 'enable' : 'disable'),
                    handler: this.lockPipelineHandler,
                    hasPermission: pipeline.permissions.canEdit,
                    disablePermissionApi: true,
                    permissionData: editPermData
                },
                {
                    text: this.$t('addTo'),
                    handler: this.addToHandler
                },
                ...(pipeline.templateId
                    ? [{
                        text: this.$t('copyAsTemplateInstance'),
                        handler: () => this.copyAsTemplateInstance(pipeline),
                        hasPermission: pipeline.permissions.canManage,
                        disablePermissionApi: true,
                        permissionData: {
                            projectId: pipeline.projectId,
                            resourceType: RESOURCE_TYPE.PROJECT,
                            resourceCode: pipeline.projectId,
                            action: RESOURCE_ACTION.CREATE
                        }
                    }]
                    : []),
                {
                    text: this.$t('newlist.copyAs'),
                    handler: this.copyAs,
                    hasPermission: pipeline.permissions.canEdit,
                    disablePermissionApi: true,
                    permissionData: editPermData
                },
                {
                    text: this.$t('newlist.saveAsTemp'),
                    handler: this.saveAsTempHandler,
                    hasPermission: this.isManage,
                    disablePermissionApi: true,
                    permissionData: {
                        projectId: pipeline.projectId,
                        resourceType: RESOURCE_TYPE.PROJECT,
                        resourceCode: pipeline.projectId,
                        action: TEMPLATE_RESOURCE_ACTION.CREATE
                    }
                },
                ...(pipeline.instanceFromTemplate
                    ? [{
                        text: this.$t('newlist.jumpToTemp'),
                        handler: this.jumpToTemplate
                    }]
                    : []),
                ...(isShowRemovedAction
                    ? [{
                        text: this.$t('removeFrom'),
                        disable: isDynamicGroup,
                        tooltips: isDynamicGroup ? this.$t('dynamicGroupRemoveDisableTips') : false,
                        handler: this.removeHandler,
                        ...removedActionAuthMap
                    }]
                    : []),
                {
                    text: this.$t('archive.archive'),
                    disable: isBuilding || isDraft || pipeline.archivingFlag,
                    tooltips: archiveTooltip,
                    handler: this.archiveHandler,
                    hasPermission: pipeline.permissions.canArchive,
                    disablePermissionApi: true,
                    permissionData: {
                        projectId: pipeline.projectId,
                        resourceType: RESOURCE_TYPE.PIPELINE,
                        resourceCode: pipeline.pipelineId,
                        action: RESOURCE_ACTION.ARCHIVED
                    }
                },
                {
                    text: this.$t('delete'),
                    handler: this.deleteHandler,
                    hasPermission: pipeline.permissions.canDelete,
                    disablePermissionApi: true,
                    permissionData: {
                        projectId: pipeline.projectId,
                        resourceType: RESOURCE_TYPE.PIPELINE,
                        resourceCode: pipeline.pipelineId,
                        action: RESOURCE_ACTION.DELETE
                    }
                }
            ]
        },
        async collectHandler (pipeline) {
            const isCollect = !pipeline.hasCollect
            try {
                await this.requestToggleCollect({
                    ...pipeline,
                    isCollect
                })

                pipeline.hasCollect = !pipeline.hasCollect
                this.pipelineMap[pipeline.pipelineId].hasCollect = isCollect
                this.addCollectViewPipelineCount(isCollect ? 1 : -1)

                this.$showTips({
                    message: isCollect ? this.$t('collectSuc') : this.$t('uncollectSuc'),
                    theme: 'success'
                })
            } catch (err) {
                this.$showTips({
                    message: err.message || err,
                    theme: 'error'
                })
            }
        },
        async lockPipelineHandler (pipeline) {
            // YAML 禁用的流水线需先获取 yaml 信息，成功后再打开弹窗；其余情况直接打开
            if (pipeline.yamlLocked) {
                try {
                    const { projectId, pipelineId, pipelineVersion } = pipeline
                    const activePipelineYamlInfo = await this.requestPipelineYamlInfo({
                        projectId,
                        pipelineId,
                        version: pipelineVersion
                    })
                    this.updatePipelineActionState({ activePipelineYamlInfo })
                } catch (e) {
                    this.$showTips({
                        message: e.message || e,
                        theme: 'error'
                    })
                    this.updatePipelineActionState({ activePipelineYamlInfo: null })
                }
            } else {
                this.updatePipelineActionState({ activePipelineYamlInfo: null })
            }
            this.updatePipelineActionState({
                isDisableDialogShow: true,
                activePipeline: pipeline
            })
        },
        addToHandler (pipeline) {
            this.updatePipelineActionState({
                addToDialogShow: true,
                activePipeline: pipeline
            })
        },
        copyAs (pipeline) {
            this.updatePipelineActionState({
                isCopyDialogShow: true,
                activePipeline: pipeline
            })
        },
        saveAsTempHandler (pipeline) {
            this.updatePipelineActionState({
                isSaveAsTemplateShow: true,
                activePipeline: pipeline
            })
        },
        removeHandler (pipeline) {
            this.updatePipelineActionState({
                confirmType: 'remove',
                isConfirmShow: true,
                activePipelineList: [pipeline]
            })
        },
        archiveHandler (pipeline) {
            this.updatePipelineActionState({
                isArchiveDialogShow: true,
                activePipelineList: [pipeline]
            })
        },
        deleteHandler (pipeline) {
            this.updatePipelineActionState({
                confirmType: 'delete',
                isConfirmShow: true,
                activePipelineList: [pipeline]
            })
        },
        closeDisableDialog () {
            this.updatePipelineActionState({
                isDisableDialogShow: false,
                activePipeline: null,
                activePipelineYamlInfo: null
            })
        },
        closeCopyDialog () {
            this.updatePipelineActionState({
                isCopyDialogShow: false,
                activePipeline: null
            })
        },
        closeAddToDialog () {
            this.updatePipelineActionState({
                addToDialogShow: false,
                activePipeline: null
            })
        },
        closeRemoveConfirmDialog () {
            this.updatePipelineActionState({
                isConfirmShow: false,
                confirmType: '',
                activePipelineList: []
            })
        },
        closeSaveAsDialog () {
            this.updatePipelineActionState({
                isSaveAsTemplateShow: false,
                activePipeline: null
            })
        },
        closeArchiveDialog () {
            this.updatePipelineActionState({
                isArchiveDialogShow: false,
                activePipelineList: []
            })
        },

        openDeleteArchivedDialog (pipeline) {
            this.updatePipelineActionState({
                isShowDeleteArchivedDialog: true,
                activePipelineList: [pipeline]
            })
        },

        closeDeleteArchiveDialog () {
            this.updatePipelineActionState({
                isShowDeleteArchivedDialog: false,
                activePipelineList: []
            })
        },

        jumpToTemplate ({ projectId, templateId }) {
            this.$router.push({
                name: 'TemplateOverview',
                params: {
                    projectId,
                    templateId
                },
            })
        },
        execPipeline ({ projectId, pipelineId, disabled, released, onlyBranchVersion, pipelineVersion }) {
            if (disabled || !(released || onlyBranchVersion)) return
            this.$router.push({
                name: 'executePreview',
                params: {
                    projectId,
                    pipelineId,
                    version: pipelineVersion
                }
            })
        },
        /**
         *  删除流水线
         */
        async delete ({ pipelineId, pipelineName, projectId }) {
            try {
                await this.deletePipeline({
                    projectId,
                    pipelineId
                })
                this.$showTips({
                    message: this.$t('deleteSuc'),
                    theme: 'success'
                })
                return true
            } catch (err) {
                this.handleError(
                    err,
                    {
                        projectId: projectId,
                        resourceCode: pipelineId,
                        action: this.$permissionResourceAction.DELETE
                    }
                )
            }
        },
        /**
         *  复制流水线弹窗的确认回调函数
         *  args 中的 copyAsDraft 为 true 时复制为草稿版本(发布前不会运行)
         */
        async copy (tempPipeline, { projectId, pipelineId, group, pipelineName }) {
            try {
                if (!tempPipeline.name) {
                    throw new Error(this.$t('subpage.nameNullTips'))
                }
                const { id } = await this.copyPipeline({
                    projectId,
                    pipelineId,
                    args: {
                        ...tempPipeline,
                        group,
                        hasCollect: false
                    }
                })

                return id
            } catch (err) {
                this.handleError(
                    err,
                    {
                        projectId: projectId,
                        resourceCode: projectId,
                        action: this.$permissionResourceAction.CREATE
                    }
                )
            }
        },
        /** *
         * 恢复流水线
         */
        async restore ({ projectId, pipelineId, pipelineName }) {
            const res = await navConfirm({
                content: this.$t('restorePipelineConfirm', [pipelineName])
            })
            if (!res) return
            try {
                await this.restorePipeline({
                    projectId,
                    pipelineId
                })
                this.$showTips({
                    message: this.$t('restore.restoreSuc'),
                    theme: 'success'
                })
                return true
            } catch (err) {
                if (err.code === 403) {
                    handleProjectNoPermission({
                        projectId: projectId,
                        resourceCode: projectId,
                        action: PROJECT_RESOURCE_ACTION.MANAGE
                    })
                } else {
                    this.$showTips({
                        message: err.message || err,
                        theme: 'error'
                    })
                }
                return false
            }
        },
        getStageTooltip (stage) {
            switch (true) {
                case !!stage.elapsed:
                    return `${stage.name}: ${convertMStoString(stage.elapsed)}`
                case stage.status === 'PAUSE':
                    return this.$t('editPage.toCheck')
                case stage.status === 'SKIP':
                    return this.$t('skipStageDesc')
            }
        },
        getLatestBuildStageStatus (item) {
            return item.latestBuildStageStatus ? item.latestBuildStageStatus.slice(1).map((stage) => ({
                ...stage,
                tooltip: this.getStageTooltip(stage),
                icon: this.statusIconMap[stage.status] || 'circle',
                statusCls: stage.status
            })) : null
        },
        scheduleBuildDescription (pipelineId, row, buildId) {
            const token = `${pipelineId}:${buildId}`
            if (!this.pendingBuildDescriptions) this.pendingBuildDescriptions = new Set()
            if (this.pendingBuildDescriptions.has(token)) return
            this.pendingBuildDescriptions.add(token)
            this.fillBuildDescription(pipelineId, row, buildId)
                .catch(console.error)
                .finally(() => this.pendingBuildDescriptions.delete(token))
        },
        async fillBuildDescription (pipelineId, row, buildId, attempt = 0) {
            const projectId = this.$route.params.projectId
            const data = await this.$store.dispatch('pipelines/requestPipelineRuntimeStatus', {
                projectId, pipelineIds: [pipelineId]
            })
            const status = data?.[pipelineId]
            const current = this.$route.params.projectId === projectId && this.pipelineMap[pipelineId] === row &&
                !this.deniedPipelineIds?.has(pipelineId) && row.latestBuildId === buildId
            if (!current) return
            // 回查期间可能已收到终态，只补展示字段，不回写运行状态。
            if (status?.latestBuildId === buildId) {
                for (const key of buildDescriptionKeys) {
                    if (row[key] == null && status[key] != null) this.$set(row, key, status[key])
                }
            }
            // 构建号推送可能早于描述落库，描述仍空时短暂重试。
            if (attempt < 2 && buildDescriptionKeys.some(key => row[key] == null)) {
                await new Promise(resolve => setTimeout(resolve, 1000))
                if (this.pipelineMap[pipelineId] !== row || row.latestBuildId !== buildId) return
                return this.fillBuildDescription(pipelineId, row, buildId, attempt + 1)
            }
        },
        updatePipelineStatus (data, isCurrent) {
            Object.keys(data || {}).forEach(pipelineId => {
                const row = this.pipelineMap[pipelineId]
                if (!row || this.deniedPipelineIds?.has(pipelineId) || (isCurrent && !isCurrent(row))) return
                const patch = pipelineStatusPatch(row, data[pipelineId], this.getLatestBuildStageStatus)
                if (!patch) return
                // 旧 STOMP 推送不含构建描述，同一构建的空字段不能覆盖已补齐的值。
                if (!isCurrent && patch.latestBuildId && buildDescriptionKeys.every(key => patch[key] == null)) {
                    const switched = patch.latestBuildId !== row.latestBuildId
                    const missing = buildDescriptionKeys.some(key => row[key] == null)
                    if (switched || missing) this.scheduleBuildDescription(pipelineId, row, patch.latestBuildId)
                    if (!switched) buildDescriptionKeys.forEach(key => delete patch[key])
                }
                Object.keys(patch).forEach(key => this.$set(row, key, patch[key]))
                Object.assign(row, {
                    latestBuildStartDate: this.getLatestBuildFromNow(row.latestBuildStartTime),
                    duration: this.calcDuration(row),
                    progress: this.calcProgress(row),
                    pipelineActions: this.getPipelineActions(row),
                    disabled: this.isDisabledPipeline(row),
                    tooltips: this.disabledTips(row)
                })
            })
        },
        copyAsTemplateInstance (pipeline) {
            const pipelineName = (pipeline.pipelineName + '_copy').substring(0, 128)
            const { templateId, pipelineId, projectId, version } = pipeline
            window.top.location.href = `${location.origin}/console/pipeline/${projectId}/template/${templateId}/${version}/instance/copy?pipelineName=${pipelineName}&pipelineId=${pipelineId}`
        }
    }
}
