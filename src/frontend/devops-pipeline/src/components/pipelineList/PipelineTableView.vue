<template>
    <bk-table
        ext-cls="pipeline-list-table"
        v-bkloading="{ isLoading }"
        ref="pipelineTable"
        row-key="pipelineId"
        :max-height="maxHeight"
        row-auto-height
        :data="pipelineList"
        :size="tableSize"
        :pagination="pagination"
        @page-change="handlePageChange"
        @page-limit-change="handlePageLimitChange"
        :row-class-name="setRowCls"
        @sort-change="handleSort"
        :default-sort="sortField"
        @selection-change="handleSelectChange"
        @header-dragend="handelHeaderDragend"
        v-on="$listeners"
        :key="viewId"
    >
        <PipelineListEmpty
            slot="empty"
            :is-patch="isPatchView"
        ></PipelineListEmpty>
        <div
            v-if="selectionLength > 0"
            slot="prepend"
            class="selected-all-indicator"
        >
            <span v-html="$t('selectedCount', [selectionLength])"></span>
            <bk-button
                theme="primary"
                text
                @click="clearSelection"
            >
                {{ $t('clearSelection') }}
            </bk-button>
        </div>
        <bk-table-column
            v-if="isPatchView"
            type="selection"
            width="60"
            fixed="left"
            :selectable="checkSelecteable"
        ></bk-table-column>
        <bk-table-column
            v-if="!isPatchView && !isDeleteView && !isArchiveView"
            width="30"
            fixed="left"
        >
            <template slot-scope="{ row }">
                <bk-button
                    text
                    :class="{
                        'icon-star-btn': true,
                        'is-collect': row.hasCollect
                    }"
                    :theme="row.hasCollect ? 'warning' : ''"
                    @click="collectHandler(row)"
                >
                    <i
                        :class="{
                            'devops-icon': true,
                            'icon-star': !row.hasCollect,
                            'icon-star-shape': row.hasCollect
                        }"
                    />
                </bk-button>
            </template>
        </bk-table-column>
        <bk-table-column
            v-if="allRenderColumnMap.pipelineName"
            :width="tableWidthMap.pipelineName"
            min-width="250"
            fixed="left"
            sortable="custom"
            :label="$t('pipelineName')"
            prop="pipelineName"
        >
            <template slot-scope="props">
                <!-- hack disabled event -->
                <div
                    class="pipeline-name-wrapper"
                    :key="props.row.pipelineName"
                >
                    <div
                        class="pipeline-name"
                        v-bk-overflow-tips
                    >
                        <span
                            v-if="props.row.permissions && !props.row.permissions.canView"
                            class="pointer"
                            @click="applyPermission(props.row)"
                        >
                            {{ props.row.pipelineName }}
                        </span>
                        <router-link
                            v-else-if="!props.row.delete && !isDeleteView && props.row.historyRoute"
                            class="pipeline-cell-link"
                            :disabled="props.row.permissions && !props.row.permissions.canView"
                            :to="props.row.historyRoute"
                        >
                            {{ props.row.pipelineName }}
                        </router-link>
                        <span v-else>{{ props.row.pipelineName }}</span>
                    </div>
                    <logo
                        v-if="props.row.templateId"
                        class="ml5 template-mode-icon"
                        name="template-mode"
                        size="12"
                        v-bk-tooltips.right="$t('pipelineConstraintModeTips')"
                    />
                    <bk-tag
                        v-if="props.row.onlyDraftVersion"
                        theme="success"
                        class="draft-tag"
                    >
                        {{ $t('draft') }}
                    </bk-tag>
                    <bk-tag
                        v-else-if="props.row.onlyBranchVersion"
                        theme="warning"
                        class="draft-tag"
                    >
                        {{ $t('history.branch') }}
                    </bk-tag>
                </div>
            </template>
        </bk-table-column>
        <bk-table-column
            v-if="allRenderColumnMap.ownGroupName && (isAllPipelineView || isPatchView || isDeleteView) && !isArchiveView"
            :width="tableWidthMap.viewNames"
            min-width="300"
            :label="$t('ownGroupName')"
            prop="viewNames"
        >
            <div
                :ref="`belongsGroupBox_${props.$index}`"
                class="pipeline-group-box-cell"
                slot-scope="props"
            >
                <template v-if="pipelineGroups[props.$index].visibleGroups">
                    <bk-tag
                        ext-cls="pipeline-group-name-tag"
                        :ref="`groupName_${props.$index}`"
                        v-for="(viewName, index) in pipelineGroups[props.$index].visibleGroups"
                        :key="index"
                        v-bk-overflow-tips="{ delay: [500, 0], interactive: false }"
                        @click="goGroup(viewName)"
                    >
                        {{ viewName }}
                    </bk-tag>
                    <bk-popover
                        theme="light"
                        placement="bottom-end"
                        max-width="250"
                        v-if="pipelineGroups[props.$index].showMore"
                    >
                        <bk-tag
                            :ref="`groupNameMore_${props.$index}`"
                        >
                            +{{ pipelineGroups[props.$index].showMore }}
                        </bk-tag>
                        <div slot="content">
                            <bk-tag
                                v-for="hiddenGroup in pipelineGroups[props.$index].hiddenGroups"
                                ext-cls="pipeline-group-name-tag pipeline-group-more-tag"
                                :key="hiddenGroup"
                                v-bk-overflow-tips="{ delay: [500, 0], interactive: false }"
                                @click="goGroup(hiddenGroup)"
                            >
                                {{ hiddenGroup }}
                            </bk-tag>
                        </div>
                    </bk-popover>
                </template>
            </div>
        </bk-table-column>
        <bk-table-column
            v-if="allRenderColumnMap.label && !isArchiveView"
            :label="$t('label')"
            :width="tableWidthMap.groupLabel"
            min-width="200"
            prop="groupLabel"
        >
            <div
                :ref="`belongsLabelBox_${props.$index}`"
                slot-scope="props"
                class="group-label-warpper"
            >
                <template v-if="labelGroups[props.$index].visibleLabels">
                    <span
                        class="group-tag"
                        v-for="(item, index) in labelGroups[props.$index].visibleLabels"
                        :key="index"
                        :ref="`labelName_${props.$index}`"
                    >
                        <span class="key">
                            {{ item.groupName }}
                        </span>
                        <span
                            class="value"
                            v-bk-overflow-tips
                        >
                            {{ item.labelName.join(',') }}
                        </span>
                    </span>

                    <bk-popover
                        placement="top"
                        theme="light"
                        ext-cls="group-tag-popover"
                        v-if="labelGroups[props.$index].showMore"
                    >
                        <bk-tag
                            :ref="`labelMore_${props.$index}`"
                        >
                            +{{ labelGroups[props.$index].showMore }}
                        </bk-tag>
                        <div slot="content">
                            <div
                                v-for="(item, index) in labelGroups[props.$index].hiddenLabels"
                                class="group-tag"
                                :key="index"
                                v-bk-overflow-tips
                            >
                                <span class="key">
                                    {{ item.groupName }}
                                </span>
                                <span
                                    class="value"
                                    v-bk-overflow-tips
                                >
                                    {{ item.labelName.join(',') }}
                                </span>
                            </div>
                        </div>
                    </bk-popover>
                </template>
            </div>
        </bk-table-column>
        <template v-if="isPatchView">
            <bk-table-column
                :width="tableWidthMap.latestBuildNum"
                :label="$t('latestExec')"
                prop="latestBuildNum"
            >
                <span slot-scope="props">{{ props.row.latestBuildNum ? `#${props.row.latestBuildNum}` : '--' }}</span>
            </bk-table-column>
            <bk-table-column
                :width="tableWidthMap.latestBuildStartDate"
                sortable="custom"
                :label="$t('lastExecTime')"
                prop="latestBuildStartDate"
            >
                <template slot-scope="props">
                    <time-display :value="props.row.latestBuildStartTime" />
                </template>
            </bk-table-column>
            <bk-table-column
                :width="tableWidthMap.createTime"
                sortable="custom"
                :label="$t('createTime')"
                prop="createTime"
            >
                <template v-slot="props">
                    <time-display :value="props.row.createTime" />
                </template>
            </bk-table-column>
            <bk-table-column
                :width="tableWidthMap.creator"
                :label="$t('creator')"
                prop="creator"
            >
                <template slot-scope="props">
                    <bk-user-display-name :user-id="props.row.creator" />
                </template>
            </bk-table-column>
        </template>
        <template v-else-if="isDeleteView">
            <bk-table-column
                :width="tableWidthMap.createTime"
                key="createTime"
                :label="$t('createTime')"
                sortable="custom"
                prop="createTime"
                sort
            >
                <template v-slot="props">
                    <time-display :value="props.row.createTime" />
                </template>
            </bk-table-column>
            <bk-table-column
                :width="tableWidthMap.deleteTime"
                key="updateTime"
                :label="$t('restore.deleteTime')"
                sortable="custom"
                prop="updateTime"
            >
                <template v-slot="props">
                    <time-display :value="props.row.updateTime" />
                </template>
            </bk-table-column>
            <bk-table-column
                :width="tableWidthMap.lastModifyUser"
                key="lastModifyUser"
                :label="$t('restore.deleter')"
                prop="lastModifyUser"
            >
                <template slot-scope="props">
                    <bk-user-display-name :user-id="props.row.lastModifyUser" />
                </template>
            </bk-table-column>
        </template>
        <template v-else>
            <!-- 最近执行 -->
            <bk-table-column
                v-if="allRenderColumnMap.latestExec"
                :width="tableWidthMap.latestExec"
                min-width="180"
                :label="$t('latestExec')"
                :render-header="latestExecHeader"
                prop="latestExec"
            >
                <span
                    v-if="props.row.delete"
                    slot-scope="props"
                >
                    {{ $t('deleteAlready') }}
                </span>
                <div
                    v-else
                    slot-scope="props"
                    class="pipeline-latest-exec-cell"
                >
                    <pipeline-status-icon :status="props.row.latestBuildStatus" />
                    <div class="pipeline-exec-msg">
                        <template v-if="props.row.latestBuildNum">
                            <span
                                class="pipeline-exec-msg-title"
                                :disabled="props.row.permissions && !props.row.permissions.canView"
                                v-perm="{
                                    hasPermission: (props.row.permissions && props.row.permissions.canView) || isArchiveView,
                                    disablePermissionApi: true,
                                    permissionData: {
                                        projectId,
                                        resourceType: RESOURCE_TYPE.PIPELINE,
                                        resourceCode: props.row.pipelineId,
                                        action: RESOURCE_ACTION.VIEW
                                    }
                                }"
                                :event="props.row.permissions && props.row.permissions.canView ? 'click' : ''"
                                @click="$router.push(props.row.latestBuildRoute)"
                            >
                                <b class="pipeline-cell-link">#{{ props.row.latestBuildNum }}</b>
                                <b
                                    class="pipeline-cell-link"
                                    style="width: 10px; text-align: center;"
                                >|</b>
                                <span
                                    v-if="!latestExecIsStageProgress || isArchiveView"
                                    class="last-build-msg"
                                >{{ props.row.lastBuildMsg }}</span>
                                <span
                                    v-else
                                    style="display: inline-block;"
                                >
                                    <stage-steps
                                        class="latest-stage-status"
                                        v-if="props.row.latestBuildStageStatus"
                                        :steps="props.row.latestBuildStageStatus"
                                        :build-id="props.row.latestBuildId"
                                    ></stage-steps>
                                    <span v-else>--</span>
                                </span>
                            </span>
                            <p class="pipeline-exec-msg-desc">
                                <span class="desc">
                                    <logo
                                        :name="props.row.startType"
                                        size="16"
                                    />
                                    <bk-user-display-name :user-id="props.row.latestBuildUserId" />
                                </span>
                                <span
                                    v-if="props.row.webhookAliasName"
                                    class="desc"
                                >
                                    <logo
                                        name="branch"
                                        size="16"
                                    />
                                    <span>{{ props.row.webhookAliasName }}</span>
                                </span>
                                <span
                                    v-if="props.row.webhookMessage"
                                    class="desc"
                                >
                                    <span>{{ props.row.webhookMessage }}</span>
                                </span>
                            </p>
                        </template>
                        <p
                            v-else
                            class="desc"
                        >
                            {{ $t('unexecute') }}
                        </p>
                    </div>
                </div>
            </bk-table-column>
            <!-- 最近执行时间 -->
            <bk-table-column
                v-if="allRenderColumnMap.lastExecTime"
                :width="tableWidthMap.latestBuildStartDate"
                sortable="custom"
                :label="$t('lastExecTime')"
                prop="latestBuildStartDate"
            >
                <div
                    class="latest-build-multiple-row"
                    v-if="!props.row.delete || isArchiveView"
                    slot-scope="props"
                >
                    <p><time-display :value="props.row.latestBuildStartTime" /></p>
                    <p
                        v-if="props.row.progress"
                        class="primary"
                    >
                        {{ props.row.progress }}
                    </p>
                    <p
                        v-else
                        class="desc"
                    >
                        {{ props.row.duration }}
                    </p>
                </div>
            </bk-table-column>
            <!-- 最近修改时间 -->
            <bk-table-column
                v-if="allRenderColumnMap.lastModify"
                :width="tableWidthMap.updateTime"
                :label="$t('lastModify')"
                sortable="custom"
                prop="updateTime"
                sort
            >
                <div
                    class="latest-build-multiple-row"
                    v-if="!props.row.delete || isArchiveView"
                    slot-scope="props"
                >
                    <p><bk-user-display-name :user-id="props.row.updater" /></p>
                    <p class="desc">
                        <time-display :value="props.row.updateTime" />
                    </p>
                </div>
            </bk-table-column>
            <bk-table-column
                v-if="allRenderColumnMap.creator"
                :width="tableWidthMap.creator"
                :label="$t('creator')"
                prop="creator"
            >
                <template slot-scope="props">
                    <bk-user-display-name :user-id="props.row.creator" />
                </template>
            </bk-table-column>
            <bk-table-column
                v-if="allRenderColumnMap.createTime"
                :width="tableWidthMap.createTime"
                :label="$t('created')"
                sortable="custom"
                prop="createTime"
            >
                <template slot-scope="props">
                    <time-display :value="props.row.createTime" />
                </template>
            </bk-table-column>
        </template>
        <bk-table-column
            v-if="!isPatchView"
            :width="tableWidthMap.pipelineId"
            fixed="right"
            :label="$t('operate')"
            prop="pipelineId"
        >
            <div
                class="pipeline-operation-cell"
                slot-scope="props"
            >
                <bk-button
                    v-if="isDeleteView"
                    text
                    theme="primary"
                    v-perm="{
                        hasPermission: props.row.permissions && props.row.permissions.canManage,
                        disablePermissionApi: true,
                        permissionData: {
                            projectId: projectId,
                            resourceType: 'project',
                            resourceCode: projectId,
                            action: PROJECT_RESOURCE_ACTION.MANAGE
                        }
                    }"
                    @click="handleRestore(props.row)"
                >
                    {{ $t('restore.restore') }}
                </bk-button>
                <bk-button
                    v-else-if="props.row.delete && !isRecentView"
                    text
                    theme="primary"
                    :disabled="!isManage"
                    v-perm="{
                        hasPermission: isManage,
                        disablePermissionApi: true,
                        permissionData: {
                            projectId: projectId,
                            resourceType: 'project',
                            resourceCode: projectId,
                            action: PROJECT_RESOURCE_ACTION.MANAGE
                        }
                    }"
                    @click="removeHandler(props.row)"
                >
                    {{ $t('removeFromGroup') }}
                </bk-button>
                <bk-button
                    v-else-if="props.row.permissions && !props.row.permissions.canView && !props.row.delete"
                    outline
                    theme="primary"
                    @click="applyPermission(props.row)"
                >
                    {{ $t('apply') }}
                </bk-button>
                <template
                    v-else-if="props.row.hasPermission && !props.row.delete"
                >
                    <span v-if="!(props.row.released || props.row.onlyBranchVersion)">
                        <bk-button
                            text
                            class="exec-pipeline-btn"
                            @click="goEdit(props.row)"
                            v-perm="{
                                hasPermission: props.row.permissions && props.row.permissions.canEdit,
                                disablePermissionApi: true,
                                permissionData: {
                                    projectId: projectId,
                                    resourceType: RESOURCE_TYPE.PIPELINE,
                                    resourceCode: props.row.pipelineId,
                                    action: RESOURCE_ACTION.EDIT
                                }
                            }"
                        >
                            {{ $t('edit') }}
                        </bk-button>
                    </span>
                    <bk-popover
                        v-else-if="props.row.lock || props.row.yamlLocked"
                        theme="light"
                        placement="bottom-end"
                        :width="320"
                        :tippy-options="{ delay: [300, 0] }"
                    >
                        <bk-button
                            text
                            theme="primary"
                            class="exec-pipeline-btn"
                            :disabled="props.row.disabled"
                            v-perm="{
                                hasPermission: props.row.permissions && props.row.permissions.canExecute,
                                disablePermissionApi: true,
                                permissionData: {
                                    projectId: projectId,
                                    resourceType: RESOURCE_TYPE.PIPELINE,
                                    resourceCode: props.row.pipelineId,
                                    action: RESOURCE_ACTION.EXECUTE
                                }
                            }"
                            @click="execPipeline(props.row)"
                        >
                            {{ $t('disabled') }}
                        </bk-button>
                        <div
                            slot="content"
                            class="pipeline-disabled-tooltip"
                        >
                            <p class="disabled-tooltip-title">{{ $t('pacPipelineLockTips') }}</p>
                            <p
                                v-if="props.row.lock && props.row.yamlLocked"
                                class="disabled-tooltip-sub-title"
                            >
                                {{ $t('resolveBothDisabledTips') }}
                            </p>
                            <div
                                v-for="(group, gIdx) in getPipelineDisabledTooltipGroups(props.row)"
                                :key="gIdx"
                                class="disabled-tooltip-group"
                            >
                                <p
                                    v-if="group.title"
                                    class="disabled-tooltip-group-title"
                                >
                                    {{ group.title }}
                                </p>
                                <p
                                    v-for="(item, iIdx) in group.items"
                                    :key="iIdx"
                                    class="disabled-tooltip-item"
                                >
                                    <span class="item-label">{{ item.label }}</span>
                                    <span class="item-value">
                                        <bk-user-display-name
                                            v-if="item.isUser && item.value"
                                            :user-id="item.value"
                                        />
                                        <template v-else>{{ item.value || '--' }}</template>
                                    </span>
                                </p>
                            </div>
                        </div>
                    </bk-popover>
                    <span
                        v-else
                        v-bk-tooltips="getExecBtnTooltips(props.row)"
                    >
                        <bk-button
                            text
                            theme="primary"
                            class="exec-pipeline-btn"
                            :disabled="props.row.disabled"
                            v-perm="{
                                hasPermission: props.row.permissions && props.row.permissions.canExecute,
                                disablePermissionApi: true,
                                permissionData: {
                                    projectId: projectId,
                                    resourceType: RESOURCE_TYPE.PIPELINE,
                                    resourceCode: props.row.pipelineId,
                                    action: RESOURCE_ACTION.EXECUTE
                                }
                            }"
                            @click="execPipeline(props.row)"
                        >
                            {{ props.row.canManualStartup ? $t('exec') : $t('nonManual') }}
                        </bk-button>
                    </span>
                    <ext-menu
                        :data="props.row"
                        :config="props.row.pipelineActions"
                    ></ext-menu>
                </template>
                <bk-button
                    v-if="isArchiveView"
                    text
                    theme="primary"
                    @click="handleDelete(props.row)"
                >
                    {{ $t('delete') }}
                </bk-button>
            </div>
        </bk-table-column>
        <bk-table-column
            v-if="!isPatchView && !isDeleteView && !isArchiveView"
            type="setting"
        >
            <bk-table-setting-content
                :fields="tableColumn"
                :selected="selectedTableColumn"
                :size="tableSize"
                @setting-change="handleSettingChange"
            />
        </bk-table-column>
    </bk-table>
</template>

<script>
    import Logo from '@/components/Logo'
    import PipelineStatusIcon from '@/components/PipelineStatusIcon'
    import PipelineListEmpty from '@/components/pipelineList/PipelineListEmpty'
    import ExtMenu from '@/components/pipelineList/extMenu'
    import pipelineActionMixin from '@/mixins/pipeline-action-mixin'
    import {
        ALL_PIPELINE_VIEW_ID,
        ARCHIVE_VIEW_ID,
        CACHE_PIPELINE_TABLE_WIDTH_MAP,
        DELETED_VIEW_ID,
        PIPELINE_TABLE_COLUMN_CACHE,
        PIPELINE_TABLE_LIMIT_CACHE,
        RECENT_USED_VIEW_ID
    } from '@/store/constants'
    import {
        PROJECT_RESOURCE_ACTION,
        RESOURCE_ACTION,
        RESOURCE_TYPE,
        handlePipelineNoPermission
    } from '@/utils/permission'
    import { ORDER_ENUM, PIPELINE_SORT_FILED } from '@/utils/pipelineConst'
    import StageSteps from '@/components/StageSteps'
    import { convertTime, isShallowEqual, prettyDateTimeFormat } from '@/utils/util'
    import TimeDisplay from '../../../../common-lib/time-display'
    import { mapGetters, mapState } from 'vuex'

    export default {
        components: {
            Logo,
            ExtMenu,
            PipelineStatusIcon,
            StageSteps,
            PipelineListEmpty,
            TimeDisplay
        },
        mixins: [pipelineActionMixin],
        props: {
            isPatchView: Boolean,
            maxHeight: {
                type: [Number, String],
                default: 'auto'
            },
            filterParams: {
                type: Object,
                default: () => ({})
            }
        },
        data () {
            return {
                isLoading: false,
                pipelineList: [],
                selectionLength: 0,
                pagination: {
                    current: parseInt(this.$route.query.page ?? 1),
                    limit: 50,
                    count: 0
                },
                visibleTagCountList: {},
                RESOURCE_ACTION,
                RESOURCE_TYPE,
                PROJECT_RESOURCE_ACTION,
                tableWidthMap: {},
                tableSize: 'medium',
                tableColumn: [],
                selectedTableColumn: [],
                showCollectIndex: -1,
                visibleLabelCountList: {},
                isShowDeleteMigrateArchiveDialog: false,
                latestExecIsStageProgress: localStorage.getItem('latestExecIsStageProgress') === 'true' || false,
            }
        },
        computed: {
            ...mapGetters('pipelines', [
                'groupNamesMap'
            ]),
            ...mapState('pipelines', [
                'isManage'
            ]),
            viewId () {
                return this.$route.params.viewId
            },
            isAllPipelineView () {
                return this.viewId === ALL_PIPELINE_VIEW_ID
            },
            isDeleteView () {
                return this.viewId === DELETED_VIEW_ID
            },
            isArchiveView () {
                return this.viewId === ARCHIVE_VIEW_ID
            },
            isRecentView () {
                return this.viewId === RECENT_USED_VIEW_ID
            },
            pipelineGroups () {
                const res = this.pipelineList.map((pipeline, index) => {
                    const { viewNames } = pipeline
                    const visibleCount = this.visibleTagCountList[index]

                    if (visibleCount >= 1) {
                        return {
                            visibleGroups: viewNames.slice(0, visibleCount),
                            hiddenGroups: viewNames.slice(visibleCount),
                            showMore: viewNames.length - visibleCount
                        }
                    }

                    return {
                        visibleGroups: viewNames,
                        hiddenGroups: [],
                        showMore: viewNames?.length ?? 0
                    }
                })
                return res
            },
            labelGroups () {
                const res = this.pipelineList.map((pipeline, index) => {
                    const { groupLabel = [] } = pipeline
                    const visibleCount = this.visibleLabelCountList[index]
                    if (visibleCount >= 1) {
                        return {
                            visibleLabels: groupLabel.slice(0, visibleCount),
                            hiddenLabels: groupLabel.slice(visibleCount),
                            showMore: groupLabel.length - visibleCount
                        }
                    }

                    return {
                        visibleLabels: groupLabel,
                        hiddenLabels: [],
                        showMore: groupLabel?.length ?? 0
                    }
                })
                return res
            },
            sortField () {
                const { sortType, collation } = this.$route.query
                const prop = sortType ?? localStorage.getItem('pipelineSortType') ?? PIPELINE_SORT_FILED.createTime
                const order = collation ?? localStorage.getItem('pipelineSortCollation') ?? ORDER_ENUM.descending
                return {
                    prop: this.getkeyByValue(PIPELINE_SORT_FILED, prop),
                    order: this.getkeyByValue(ORDER_ENUM, order)
                }
            },
            projectId () {
                return this.$route.params.projectId
            },
            allRenderColumnMap () {
                return this.selectedTableColumn.reduce((result, item) => {
                    result[item.id] = true
                    return result
                }, {})
            }
        },

        watch: {
            '$route.params.viewId': function (viewId) {
                this.requestList({
                    viewId,
                    page: 1
                })
            },
            sortField: function (newSortField, oldSortField) {
                if (!isShallowEqual(newSortField, oldSortField)) {
                    this.$refs?.pipelineTable?.clearSort?.()
                    this.$refs?.pipelineTable?.sort?.(newSortField.prop, newSortField.order)
                    this.$nextTick(this.requestList)
                }
            },
            filterParams: function (filterMap, oldFilterMap) {
                if (!isShallowEqual(filterMap, oldFilterMap) && Object.keys(filterMap).length > 0) {
                    this.requestList({
                        ...filterMap,
                        page: 1
                    })
                }
            },
            isAllPipelineView (val) {
                this.setTableColumn(val)
            },
            isPatchView (val) {
                this.setTableColumn(val)
            },
            isDeleteView (val) {
                this.setTableColumn(val)
            }
        },
        mounted () {
            const { pageSize } = this.$route.query
            const tableLimit = JSON.parse(localStorage.getItem(PIPELINE_TABLE_LIMIT_CACHE)) || 50
            pageSize ? this.pagination.limit = parseInt(pageSize) : this.pagination.limit = tableLimit
            this.tableColumn = [
                {
                    id: 'pipelineName',
                    label: this.$t('pipelineName'),
                    disabled: true
                },
                {
                    id: 'ownGroupName',
                    label: this.$t('ownGroupName')
                },
                {
                    id: 'label',
                    label: this.$t('label')
                },
                {
                    id: 'latestExec',
                    label: this.$t('latestExec')
                },
                {
                    id: 'lastExecTime',
                    label: this.$t('lastExecTime')
                },
                {
                    id: 'lastModify',
                    label: this.$t('lastModify')
                },
                {
                    id: 'creator',
                    label: this.$t('creator')
                },
                {
                    id: 'createTime',
                    label: this.$t('created')
                },
                {
                    id: 'operate',
                    label: this.$t('operate'),
                    disabled: true
                }
            ]
            const columnsCache = JSON.parse(localStorage.getItem(PIPELINE_TABLE_COLUMN_CACHE))
            if (columnsCache) {
                this.selectedTableColumn = columnsCache.columns
                this.tableSize = columnsCache.size
            } else {
                this.selectedTableColumn = [
                    { id: 'pipelineName' },
                    { id: 'ownGroupName' },
                    { id: 'latestExec' },
                    { id: 'lastExecTime' },
                    { id: 'lastModify' },
                    { id: 'creator' },
                    { id: 'createTime' },
                    { id: 'operate' }
                ]
            }

            if (!(this.isAllPipelineView)) {
                this.tableColumn.splice(1, 1)
            }
            this.tableWidthMap = JSON.parse(localStorage.getItem(CACHE_PIPELINE_TABLE_WIDTH_MAP)) || {
                pipelineName: 192,
                viewNames: 192,
                latestBuildNum: 150,
                latestBuildStartDate: 154,
                createTime: 154,
                deleteTime: 154,
                creator: 154,
                updateTime: 154,
                lastModifyUser: '',
                latestExec: 484,
                pipelineId: 120,
                groupLabel: 200
            }
            this.requestList()
        },
        methods: {
            prettyDateTimeFormat,
            // 执行按钮 tooltip（非禁用态）
            getExecBtnTooltips (row) {
                return row.canManualStartup
                    ? { disabled: true }
                    : { content: this.$t('pipelineManualDisable'), delay: [300, 0] }
            },
            // 禁用 tooltip 分组：与 PipelineDisabledTooltip 的 disabledTooltipGroups 三种场景保持一致（列表为正式版本状态，无分支场景）
            getPipelineDisabledTooltipGroups (row) {
                // 存量页面禁用数据没有禁用人/时间/原因，跳过页面禁用明细
                const hasPageDisabledInfo = !!(row.lockUser || row.lockTime || row.lockReason)
                const pageItems = [
                    { label: this.$t('disabledByLabel'), value: row.lockUser, isUser: true },
                    { label: this.$t('disabledAtLabel'), value: convertTime(row.lockTime) },
                    { label: this.$t('disableReasonLabel'), value: row.lockReason || '--' }
                ]
                const yamlItems = [
                    { label: this.$t('submitterLabel'), value: row.yamlLockUser, isUser: true },
                    { label: this.$t('submitTimeLabel'), value: convertTime(row.yamlLockTime) }
                ]
                // 页面与 YAML 均禁用，分组展示两者明细
                if (row.lock && row.yamlLocked) {
                    return [
                        ...(hasPageDisabledInfo ? [{ title: this.$t('pageDisabledLabel'), items: pageItems }] : []),
                        { title: this.$t('yamlDisabledLabel'), items: yamlItems }
                    ]
                }
                // 仅 YAML 声明禁用，额外展示禁用来源
                if (row.yamlLocked) {
                    return [{
                        items: [
                            { label: this.$t('disabledSourceLabel'), value: this.$t('yamlDisabledSourceDesc') },
                            ...yamlItems
                        ]
                    }]
                }
                // 仅页面禁用；存量数据无禁用明细，只展示标题
                return hasPageDisabledInfo ? [{ items: pageItems }] : []
            },
            latestExecHeader () {
                const h = this.$createElement
                if (this.isArchiveView) {
                    return h('span',this.$t('latestExec'))
                }
                return h('div',{style: {
                    display: 'flex',
                    alignItems: 'center',
                }}, [
                    h('span',
                      this.$t('latestExec')
                    ),
                    h('p',{
                        on: {
                            click: this.switchExecView
                        },
                        style: {
                            display: 'flex',
                            alignItems: 'center',
                            color: '#3a84ff',
                            cursor: 'pointer',
                            margin: '0 10px'
                        }
                    },[
                        h('i', {
                            style: {
                                paddingBottom: '10px',
                                margin: '0 10px',
                                marginRight: '15px',
                                borderBottom: '1px solid #C4C6CC',
                                transform: 'rotate(90deg)',
                            },
                            attrs: {
                                class: 'bk-icon icon-sort'
                            }
                        }),
                        h('span', {}, `${!this.latestExecIsStageProgress ? this.$t('showStageProgress') : this.$t('showBuildInfo')}`)
                    ]
                    ),
                ])
            },
            async switchExecView () {
                this.latestExecIsStageProgress = !this.latestExecIsStageProgress
                localStorage.setItem('latestExecIsStageProgress', this.latestExecIsStageProgress)
            },
            getkeyByValue (obj, value) {
                return Object.keys(obj).find(key => obj[key] === value)
            },
            setRowCls ({ row }) {
                const clsObj = {
                    'has-delete': row.delete,
                    'no-permission': !row.hasPermission
                }
                return Object.keys(clsObj).filter(key => clsObj[key]).join(' ')
            },
            checkSelecteable (row) {
                return !row.delete
            },
            clearSelection () {
                this.$refs.pipelineTable?.clearSelection?.()
            },
            handleSelectChange (selection, ...args) {
                this.selectionLength = selection.length
                this.$emit('selection-change', selection, ...args)
                this.$nextTick(() => {
                    this.$refs?.pipelineTable?.doLayout?.()
                })
            },
            goGroup (groupName) {
                const group = this.groupNamesMap[groupName]
                if (group) {
                    this.$router.push({
                        params: {
                            viewId: group?.id
                        }
                    })
                }
            },
            handlePageLimitChange (limit) {
                localStorage.setItem(PIPELINE_TABLE_LIMIT_CACHE, JSON.stringify(limit))
                this.pagination.limit = limit
                this.$router.replace({
                    query: {
                        ...this.$route.query,
                        pageSize: limit
                    }
                })
                this.$nextTick(this.requestList)
            },
            handlePageChange (page) {
                this.pagination.current = page
                this.$router.replace({
                    query: {
                        ...this.$route.query,
                        page
                    }
                })
                this.$nextTick(this.requestList)
            },
            handleSort ({ prop, order }) {
                if (isShallowEqual(this.sortField, { prop, order })) return
                const sortType = PIPELINE_SORT_FILED[prop]
                if (sortType) {
                    const collation = prop ? ORDER_ENUM[order] : ORDER_ENUM.descending
                    localStorage.setItem('pipelineSortType', sortType)
                    localStorage.setItem('pipelineSortCollation', collation)
                    this.$router.replace({
                        query: {
                            ...this.$route.query,
                            sortType,
                            collation
                        }
                    })
                }
            },
            async requestList (query = {}) {
                this.isLoading = true

                try {
                    this.pipelineList = []
                    const { count, page, records } = await this.getPipelines({
                        page: String(this.pagination.current),
                        pageSize: String(this.pagination.limit),
                        viewId: this.viewId,
                        ...this.filterParams,
                        ...query
                    })
                    Object.assign(this.pagination, {
                        count,
                        current: page
                    })
                    this.pipelineList = records
                    if (this.isAllPipelineView || this.isPatchView || this.isDeleteView) {
                        this.visibleTagCountList = {}
                        setTimeout(this.calcOverPosGroup, 100)
                    }
                    this.visibleLabelCountList = {}
                    setTimeout(this.calcOverPosTable, 100)
                } catch (e) {
                    console.error(e)
                } finally {
                    this.isLoading = false
                }
            },
            refresh () {
                this.requestList()
            },
            async handleRestore (...args) {
                const res = await this.restore(...args)
                if (res) {
                    this.refresh()
                }
            },
            async handleDelete (row) {
                this.openDeleteArchivedDialog(row)
            },
            calcOverPosGroup () {
                const tagMargin = 6

                this.visibleTagCountList = this.pipelineList?.reduce((acc, pipeline, index) => {
                    if (Array.isArray(pipeline.viewNames)) {
                        const groupNameBoxWidth = this.$refs[`belongsGroupBox_${index}`]?.clientWidth * 2
                        const groupNameLength = pipeline.viewNames.length
                        const moreTag = this.$refs?.[`groupNameMore_${index}`]?.$el
                        const moreTagWidth = (moreTag?.clientWidth ?? 0) + tagMargin
                        const viewPortWidth = groupNameBoxWidth - (groupNameLength > 1 ? moreTagWidth : 0)
                        let sumTagWidth = 0
                        let tagVisbleCount = 0

                        this.$refs[`groupName_${index}`]?.every((groupName) => {
                            sumTagWidth += groupName.$el.offsetWidth + tagMargin
                            const isOverSize = sumTagWidth > viewPortWidth
                            !isOverSize && tagVisbleCount++
                            return !isOverSize
                        })

                        acc[index] = tagVisbleCount
                    }
                    return acc
                }, {})
            },
            calcOverPosTable () {
                const tagMargin = 6

                this.visibleLabelCountList = this.pipelineList?.reduce((acc, pipeline, index) => {
                    if (Array.isArray(pipeline?.groupLabel)) {
                        const labelBoxWidth = this.$refs[`belongsLabelBox_${index}`]?.clientWidth * 2
                        const labelLength = pipeline?.groupLabel.length
                        const moreTag = this.$refs?.[`labelMore_${index}`]?.$el
                        const moreTagWidth = (moreTag?.clientWidth ?? 0) + tagMargin
                        const viewPortWidth = labelBoxWidth - (labelLength > 1 ? moreTagWidth : 0)
                        let sumTagWidth = 0
                        let tagVisibleCount = 0
                        this.$refs[`labelName_${index}`]?.every((label) => {
                            sumTagWidth += label?.offsetWidth + tagMargin
                            const isOverSize = sumTagWidth > viewPortWidth
                            !isOverSize && tagVisibleCount++
                            return !isOverSize
                        })

                        acc[index] = tagVisibleCount
                    }
                    return acc
                }, {})
            },
            applyPermission (row) {
                handlePipelineNoPermission({
                    projectId: this.$route.params.projectId,
                    resourceCode: row.pipelineId,
                    action: RESOURCE_ACTION.VIEW
                })
            },
            handelHeaderDragend (newWidth, oldWidth, column) {
                this.tableWidthMap[column.property] = newWidth
                // this.tableWidthMap.pipelineName -= 1
                localStorage.setItem(CACHE_PIPELINE_TABLE_WIDTH_MAP, JSON.stringify(this.tableWidthMap))
            },
            setTableColumn (val) {
                if (val) {
                    this.tableColumn.splice(1, 0, {
                        id: 'ownGroupName',
                        label: this.$t('ownGroupName')
                    })
                } else {
                    this.tableColumn.splice(1, 1)
                }
            },
            handleSettingChange ({ fields, size }) {
                this.selectedTableColumn = fields
                this.tableSize = size
                localStorage.setItem(PIPELINE_TABLE_COLUMN_CACHE, JSON.stringify({
                    columns: fields,
                    size
                }))
            },
            goEdit (pipeline) {
                this.$router.push({
                    name: 'pipelinesEdit',
                    params: {
                        projectId: pipeline.projectId,
                        pipelineId: pipeline.pipelineId
                    }
                })
            },
            toggleSelection (list) {
                list.forEach(item => {
                    this.$refs.pipelineTable.toggleRowSelection(item, false)
                })
            }
        }
    }

</script>

<style lang="scss">
    @import '@/scss/conf.scss';
    @import '@/scss/mixins/ellipsis';
    .primary {
        color: $primaryColor;
    }
    .desc {
        color: #979BA5;
    }
    tr.no-permission {
        background-color: #FAFBFD;
    }
    tr.has-delete {
        color: #C4C6CC;
    }
    .selected-all-indicator {
        display: flex;
        align-items: center;
        justify-content: center;
        background: #EAEBF0;
        grid-gap: 10px;
        height: 32px;
        grid-gap: 10px;
    }
    .latest-build-multiple-row {
        display: flex;
        flex-direction: column;
    }
    .pipeline-list-table {
        &.bk-table-enable-row-transition .bk-table-body td {
            transition: none;
        }
        td {
            position: inherit;

        }
        .bk-table-body-wrapper {
            td {
                .bk-table-setting-content {
                    display: none;
                }
            }
        }
        .pipeline-name-wrapper {
            width: 100%;
            display: inline-flex;
            align-items: center;
            white-space: nowrap;
            overflow: hidden;
        }
        .pipeline-name {
            overflow: hidden;
            text-overflow: ellipsis;
        }
        .template-mode-icon {
            flex-shrink: 0;
            position: relative;
        }
        .exec-pipeline-btn {
            width: 55px;
            text-align: left;
            overflow: hidden;
        }
        .icon-star-btn {
            position: relative;
            font-size: 14px !important;
            z-index: 999;
            display: none;
        }
        .is-collect {
            display: block
        }
        .bk-table-row.hover-row {
            .icon-star-btn {
                display: block
            }
        }

        .pipeline-latest-exec-cell {
            display: flex;
            align-items: center;
            .pipeline-exec-status-icon {
                display: inline-flex;
                font-size: 22px;
                margin-right: 10px;

            }
            .pipeline-exec-msg {
                display: flex;
                flex-direction: column;
                font-size: 12px;
                line-height: 20px;
                margin-left: 12px;
                overflow: hidden;
                .desc {
                    color: #979BA5;
                }
                .pipeline-exec-msg-title {
                    @include ellipsis();
                    flex: 1;
                    cursor: pointer;
                    display: inline-flex;
                    align-items: center;
                    vertical-align: middle;
                    line-height: normal;

                    .last-build-msg {
                        color: #63656e;
                        &:hover {
                            color: $primaryColor;
                        }
                    }
                }
                .latest-stage-status {
                    line-height: 1;
                }
                .pipeline-exec-msg-desc {
                    display: grid;
                    column-gap: 16px;
                    grid-template-columns: auto auto auto;
                    > span {
                        display: flex;
                        align-items: center;
                        overflow: hidden;
                        > span {
                            display: flex;
                            @include ellipsis();
                            min-width: 0;
                            margin-left: 6px;
                        }
                    }
                }
            }
        }
        .pipeline-operation-cell {
            display: flex;
            align-items: center;
            text-wrap: nowrap;
            .more-action-menu {
                font-size: 0;
                cursor: pointer;
                .more-action-menu-trigger {
                    font-size: 18px;
                    padding: 0 6px;
                }
            }
        }
        .group-label-warpper {
            display: flex;
            width: 100%;
            flex-wrap: wrap;
            margin-top: 3px;
        }
        .group-tag {
            display: inline-flex;
            margin-right: 5px;
            margin-bottom: 5px;
            max-width: 95%;
            .key {
                flex-shrink: 0;
                display: inline-block;
                padding: 4px 8px;
                border: 1px solid #dfe0e6;
                background-color: #f0f1f5;
            }
            .value {
                display: inline-block;
                padding: 4px 8px;
                border: 1px solid #dfe0e6;
                background-color: #fff;
                border-left: none;
                -webkit-box-sizing: border-box;
                box-sizing: border-box;
                overflow: hidden;
                text-overflow: ellipsis;
                white-space: nowrap;
                max-width: 100%;
            }

        }
    }
    .hidden-count {
        display: inline-block;
        background-color: #f0f1f5;
        padding: 4px 8px;
    }
    .group-tag-popover {
        .group-tag {
            max-width: 300px;
            width: min-content;
            display: flex;
            margin-right: 5px;
            margin-bottom: 5px;
            &:last-child {
                margin-bottom: 0px;
            }
        }
        .key {
            flex-shrink: 0;
            display: inline-block;
            padding: 4px 8px;
            border: 1px solid #dfe0e6;
            background-color: #f0f1f5;
        }
        .value {
            display: inline-block;
            padding: 4px 8px;
            border: 1px solid #dfe0e6;
            background-color: #fff;
            border-left: none;
            -webkit-box-sizing: border-box;
            box-sizing: border-box;
            overflow: hidden;
            text-overflow: ellipsis;
            white-space: nowrap;
            max-width: 100%;
        }
    }

// 禁用流水线执行按钮的富文本 tooltip，样式与 HistoryHeader 保持一致
.pipeline-disabled-tooltip {
    font-size: 12px;
    line-height: 20px;
    text-align: left;
    .disabled-tooltip-title {
        font-weight: bold;
        color: #313238;
        margin-bottom: 4px;
    }
    .disabled-tooltip-sub-title {
        color: #63656e;
        margin-bottom: 8px;
    }
    .disabled-tooltip-group {
        margin-top: 8px;
        padding: 8px 12px;
        background: #f5f7fa;
        border-radius: 4px;
    }
    .disabled-tooltip-group-title {
        font-weight: bold;
        color: #313238;
        margin-bottom: 4px;
    }
    .disabled-tooltip-item {
        display: flex;
        .item-label {
            width: 64px;
            flex-shrink: 0;
            color: #979ba5;
        }
        .item-value {
            word-break: break-all;
            color: #313238;
        }
    }
}
</style>
