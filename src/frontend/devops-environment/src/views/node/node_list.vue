<template>
    <div class="node-list-wrapper">
        <router-view />
        <section
            class="sub-view-port"
            v-bkloading="{
                isLoading: loading.isLoading,
                title: loading.title
            }"
        >
            <template>
                <section class="filter-bar">
                    <div class="btn-part">
                        <bk-button
                            v-if="!isCreateResType"
                            :key="projectId"
                            class="mr10"
                            v-perm="{
                                permissionData: {
                                    projectId: projectId,
                                    resourceType: currentResourceType,
                                    resourceCode: projectId,
                                    action: currentResourceAction.CREATE
                                }
                            }"
                            theme="primary"
                            @click="toImportNode('construct')"
                        >
                            <span class="import-btn">
                                <i class="devops-icon icon-plus"></i>
                                {{ $t('environment.nodeInfo.importNode') }}
                            </span>
                        </bk-button>
                        <bk-dropdown-menu
                            trigger="click"
                            ext-cls="batch-menu"
                            :font-size="'medium'"
                            @show="batchDropdown"
                            @hide="batchDropdown"
                        >
                            <bk-button
                                key="batchOperation"
                                slot="dropdown-trigger"
                            >
                                {{ $t('environment.batchOperation') }}
                                <i :class="['bk-icon icon-angle-down',{ 'icon-flip': isBatchDropdownShow }]"></i>
                            </bk-button>
                            <ul
                                class="bk-dropdown-list"
                                slot="dropdown-content"
                            >
                                <li
                                    v-for="item in batchMenuItems"
                                    :key="item.key"
                                >
                                    <a
                                        href="javascript:;"
                                        :class="item.disabled ? 'disabled' : ''"
                                        v-bk-tooltips="{
                                            content: item.tooltips,
                                            disabled: !item.disabled
                                        }"
                                        v-perm="item.perm || { hasPermission: true, disablePermissionApi: true }"
                                        @click="!item.disabled && item.handler()"
                                        :key="item.key"
                                    >
                                        {{ $t(item.textKey) }}
                                    </a>
                                </li>
                            </ul>
                        </bk-dropdown-menu>
                        <bk-button
                            
                            @click="handleExportCSV"
                        >
                            {{ $t('environment.export') }}
                        </bk-button>
                    </div>
                    <div class="search-part">
                        <SearchSelect
                            class="search-input ml15"
                            v-model="searchValue"
                            :placeholder="filterPlaceHolder"
                            :data="filterData"
                            :show-condition="false"
                            clearable
                            key="search"
                        ></SearchSelect>
                        <bk-search-select
                            class="tag-search"
                            v-model="tagSearchValue"
                            :placeholder="$t('environment.pleaseEnterTag')"
                            :data="tagFilterData"
                            :show-condition="false"
                            clearable
                            @change="handleTagChange"
                            @clear="handleClearTagSearch"
                        ></bk-search-select>
                        <bk-date-picker
                            ref="dateTimeRangeRef"
                            v-model="dateTimeRange"
                            :placeholder="$t('environment.selectRecentExecutionTimeRange')"
                            :type="'datetimerange'"
                            @clear="handleClearDateRange"
                            @pick-success="handleDateRangeChange"
                        >
                        </bk-date-picker>
                    </div>
                </section>

                <CollapseLayout
                    class="mt20"
                    storage-key="node_list"
                >
                    <list-table
                        ref="listTable"
                        :node-list="nodeList"
                        :table-loading="tableLoading"
                        :pagination="pagination"
                        :search-value="searchValue"
                        :tag-search-value="tagSearchValue"
                        :date-time-range="dateTimeRange"
                        :node-tag-list="nodeTagList"
                        :is-flod="flod"
                        :default-sort="defaultSort"
                        @page-change="handlePageChange"
                        @page-limit-change="handlePageLimitChange"
                        @sort-change="handleSortChange"
                        @refresh="requestList"
                        @updataCurEditNodeItem="updataCurEditNodeItem"
                        @install-agent="installAgent"
                        @clear-filter="clearFilter"
                        @selected-change="handleSelectedChange"
                        @toggle-fold="toggleFlod"
                        @show-detail="handleShowNodeDetail"
                    />
                    <template slot="flod">
                        <node-detail
                            :install-agent="installAgent"
                            :list-node="detailListNode"
                            @deleted="handleDetailNodeDeleted"
                            @refresh="handleDetailNodeRefresh"
                        />
                    </template>
                </CollapseLayout>
            </template>
        </section>
        <ImportThirdPartyDialog
            :is-show.sync="importDialog.isShow"
            :mode="importDialog.mode"
            :node="importDialog.node"
            :default-os="importDialog.defaultOs"
        />

        <bk-dialog
            v-model="isShowEditMaxConcurrency"
            :width="480"
            :mask-close="false"
            :loading="dialogLoading.isLoading"
            header-position="left"
            ext-cls="max-concurrency"
            :ok-text="$t('environment.save')"
            :title="$t('environment.bulkEditMaxConcurrency')"
            @confirm="handleSetMaxConcurrency"
        >
            <div>
                <p class="tag">
                    <i18n
                        tag="span"
                        path="environment.已选X个节点"
                    >
                        <span class="third">
                            {{ selectNodeCounts.total }}
                        </span>
                    </i18n>
                    <i18n
                        tag="span"
                        v-if="selectNodeCounts.cmdb"
                        path="environment.其中X个非构建节点已忽略"
                    >
                        <span class="ignored blod">
                            {{ selectNodeCounts.cmdb }}
                        </span>
                        <span class="ignored">
                            {{ $t('environment.ignored') }}
                        </span>
                    </i18n>
                </p>
                <div class="content">
                    <div>
                        <p>{{ $t('environment.最大构建并发数') }}</p>
                        <bk-input
                            type="number"
                            size="small"
                            :min="0"
                            :precision="0"
                            :placeholder="$t('environment.保持不变')"
                            v-model="parallelTaskCount"
                        ></bk-input>
                    </div>
                    <div>
                        <p>docker {{ $t('environment.最大构建并发数') }}</p>
                        <bk-input
                            type="number"
                            size="small"
                            :min="0"
                            :precision="0"
                            :placeholder="$t('environment.保持不变')"
                            v-model="dockerParallelTaskCount"
                        ></bk-input>
                    </div>
                </div>
            </div>
        </bk-dialog>
        <bk-dialog
            v-model="isShowResetImportUser"
            :width="480"
            :mask-close="false"
            :loading="dialogLoading.isLoading"
            footer-position="center"
            ext-cls="reset-import-user"
            :title="$t('environment.confirmBulkResetImportUser')"
        >
            <div class="content">
                <div class="top">
                    <i18n
                        v-if="selectNodeCounts.thirdParty || selectNodeCounts.noPermission"
                        tag="p"
                        path="environment.已选X个节点，其中"
                    >
                        <span class="third">
                            {{ selectNodeCounts.total }}
                        </span>
                    </i18n>
                    <i18n
                        v-else
                        tag="p"
                        path="environment.已选X个节点"
                    >
                        <span class="third">
                            {{ selectNodeCounts.total }}
                        </span>
                    </i18n>
                    <i18n
                        v-if="selectNodeCounts.thirdParty"
                        tag="p"
                        path="environment.X个非部署节点已忽略"
                    >
                        <span class="ignored blod">
                            {{ selectNodeCounts.thirdParty }}
                        </span>
                        <span class="ignored">
                            {{ $t('environment.ignored') }}
                        </span>
                    </i18n>
                    <i18n
                        v-if="selectNodeCounts.noPermission"
                        tag="p"
                        path="environment.X个节点你无权限（主备负责人不是你）已忽略"
                    >
                        <span class="ignored blod">
                            {{ selectNodeCounts.noPermission }}
                        </span>
                        <span class="ignored">
                            {{ $t('environment.ignored') }}
                        </span>
                    </i18n>
                </div>
                <div class="bottom">{{ $t('environment.重置后，「作业平台-脚本执行」和「 作业平台-构件分发 」插件运行时将以你的授权执行，请谨慎操作，避免流水线越权。') }}</div>
            </div>
            <div slot="footer">
                <p
                    v-bk-tooltips="{
                        content: $t('environment.没有能导入的节点'),
                        disabled: hasPermissionCMDBCount
                    }"
                    style="display: inline-block;"
                >
                    <bk-button
                        theme="primary"
                        :disabled="!hasPermissionCMDBCount"
                        @click="handleChangeImportUser"
                    >
                        {{ $t('environment.reset') }}
                    </bk-button>
                </p>
                <bk-button
                    @click="cancelFn"
                >
                    {{ $t('environment.cancel') }}
                </bk-button>
            </div>
        </bk-dialog>
        <batch-container-limit-dialog
            v-model="isShowBatchContainerLimit"
            :nodes="selectedNodes"
            @saved="requestList"
        />
    </div>
</template>

<script>
    import ImportThirdPartyDialog from '@/components/devops/environment/ImportThirdPartyDialog.vue'
    import BatchContainerLimitDialog from './components/BatchContainerLimitDialog.vue'
    import { BATCH_LIMIT_MAX, isLinuxBuildNode } from '@/utils/containerLimit'
    import { getQueryString } from '@/utils/util'
    import webSocketMessage from '@/utils/webSocketMessage.js'
    import {
        NODE_RESOURCE_ACTION,
        NODE_RESOURCE_TYPE,
        CREATIVE_STREAM_NODE_RESOURCE_ACTION,
        CREATIVE_NODE_RESOURCE_TYPE
    } from '@/utils/permission'
    import SearchSelect from '@blueking/search-select'
    import '@blueking/search-select/dist/styles/index.css'
    import ListTable from './list_table.vue'
    import { mapState, mapActions } from 'vuex'
    const ENV_NODE_TABLE_LIMIT_CACHE = 'env_node_table_limit_cache'
    // 表格行高 / 表头高度 / 分页栏高度 / 表格上边距，用于按容器高度自适应每页条数
    const ROW_HEIGHT = 42
    const TABLE_HEADER_HEIGHT = 42
    const PAGINATION_HEIGHT = 64
    const TABLE_MARGIN_TOP = 20
    import {
        ENV_ACTIVE_NODE_TYPE,
        ALLNODE,
        NODE_SOURCE,
        CREATE_NODE_SOURCE_FILTERS,
        isCreateResourceType
    } from '@/store/constants'
    import useResourceType from '@/hooks/useResourceType'
    import CollapseLayout from '@/components/CollapseLayout'
    import useCollapseLayout from '@/hooks/useCollapseLayout'
    import useUrlQuery from '@/hooks/useUrlQuery'
    import NodeDetail from './node_detail.vue'
    export default {
        components: {
            ListTable,
            ImportThirdPartyDialog,
            BatchContainerLimitDialog,
            SearchSelect,
            CollapseLayout,
            NodeDetail
        },
        setup () {
            const { flod, toggleFlod: originalToggleFlod, setFlod } = useCollapseLayout('node_list', false)
            const {
                queryParams,
                updateSearchValue,
                updateTagSearchValue,
                updateDateTimeRange,
                updatePagination,
                updateSort,
                updateNodeHashId,
                getRequestParams,
                getTagRequestParams
            } = useUrlQuery()
            
            // 包装 toggleFlod，在折叠时清除 nodeHashId
            const toggleFlod = () => {
                originalToggleFlod()
                // 如果是展开状态（flod.value === true），则清除 nodeHashId
                if (!flod.value) {
                    updateNodeHashId(null)
                }
            }
            
            return {
                flod,
                toggleFlod,
                setFlod,
                queryParams,
                updateSearchValue,
                updateTagSearchValue,
                updateDateTimeRange,
                updatePagination,
                updateSort,
                updateNodeHashId,
                getRequestParams,
                getTagRequestParams
            }
        },
        data () {
            const urlParams = this.queryParams
            
            return {
                ENV_ACTIVE_NODE_TYPE,
                ALLNODE,
                curEditNodeItem: '',
                curEditNodeDisplayName: '',
                isMultipleBtn: false,
                isEditNodeStatus: false,
                isDropdownShow: false, // 导入菜单
                showContent: false, // 内容显示
                showTooltip: false,
                curNodeDialog: '', // 当前弹窗节点
                lastCliCKNode: {},
                nodeList: [], // 节点列表
                runningStatus: ['CREATING', 'STARTING', 'STOPPING', 'RESTARTING', 'DELETING', 'BUILDING_IMAGE'],
                successStatus: ['NORMAL', 'BUILD_IMAGE_SUCCESS'],
                failStatus: ['ABNORMAL', 'DELETED', 'LOST', 'BUILD_IMAGE_FAILED', 'UNKNOWN', 'RUNNING'],
                tableLoading: false,
                isNodeTypeChanging: false, // 节点类型切换标志位，防止重复请求
                // 页面loading
                loading: {
                    isLoading: false,
                    title: this.$t('environment.loadingTitle')
                },
                // 弹窗loading
                dialogLoading: {
                    isLoading: false,
                    title: ''
                },
                emptyInfo: {
                    title: this.$t('environment.nodeInfo.emptyNode'),
                    desc: this.$t('environment.nodeInfo.emptyNodeTips')
                },
                // 导入第三方构建机弹窗（import = 导入节点，reinstall = 重装 Agent）
                importDialog: {
                    isShow: false,
                    mode: 'import',
                    node: null,
                    defaultOs: ''
                },
                searchValue: urlParams.searchValue || [],
                paginationData: {
                    current: urlParams.page || 1,
                    count: 0,
                    limit: urlParams.pageSize || Number(localStorage.getItem(ENV_NODE_TABLE_LIMIT_CACHE)) || 10,
                    limitList: [10, 50, 100, 200],
                    showTotalCount: true
                },
                requestParams: {},
                // 将时间戳转换为 Date 对象给日期组件使用
                dateTimeRange: urlParams.startTime && urlParams.endTime
                    ? [new Date(Number(urlParams.startTime)), new Date(Number(urlParams.endTime))]
                    : [],
                currentNodeType: '',
                currentTags: [],
                tagSearchValue: urlParams.tagSearchValue || [],
                isBatchDropdownShow: false,
                selectedNodes: [],
                isShowEditMaxConcurrency: false,
                isShowBatchContainerLimit: false,
                isShowResetImportUser: false,
                parallelTaskCount: 0,
                dockerParallelTaskCount: 0
            }
        },
        computed: {
            ...mapState('environment', ['nodeTagList']),
            projectId () {
                return this.$route.params.projectId
            },
            pagination () {
                return {
                    ...this.paginationData,
                    small: this.flod,
                    showLimit: !this.flod
                }
            },
            userInfo () {
                return window.userInfo
            },
            filterData () {
                const data = [
                    {
                        name: this.$t('environment.keywords'),
                        id: 'keywords',
                        default: true
                    },
                    {
                        name: 'IP',
                        id: 'ipListSearch',
                        default: true
                    },
                    {
                        name: this.$t('environment.alias'),
                        id: 'displayName'
                    },
                    {
                        name: this.$t('environment.nodeInfo.os'),
                        id: 'osName'
                    },
                    ...(!this.isCreateResType ? [
                        {
                            name: this.$t('environment.nodeInfo.usage'),
                            id: 'nodeType',
                            children: [
                                {
                                    id: 'CMDB',
                                    name: this.$t('environment.deploy')
                                },
                                {
                                    id: 'THIRDPARTY',
                                    name: this.$t('environment.build')
                                }
                            ]
                        },
                        {
                            name: this.$t('environment.nodeInfo.importer'),
                            id: 'createdUser'
                        }
                    ] : [
                        {
                            name: this.$t('environment.nodeSourceType'),
                            id: 'nodeSource',
                            children: [
                                {
                                    id: NODE_SOURCE.IEG_IMATE,
                                    name: this.$t('environment.digitalTwin')
                                },
                                {
                                    id: NODE_SOURCE.CLOUD_DESKTOP_NODE,
                                    name: this.$t('environment.cloudDesktop')
                                }
                            ]
                        }
                    ]),
                    {
                        name: this.$t('environment.status'),
                        id: 'nodeStatus',
                        children: [
                            {
                                id: 'NORMAL',
                                name: this.$t('environment.nodeStatusMap.NORMAL')
                            },
                            {
                                id: 'ABNORMAL',
                                name: this.$t('environment.nodeStatusMap.ABNORMAL')
                            },
                            {
                                id: 'NOT_INSTALLED',
                                name: this.$t('environment.nodeStatusMap.NOT_INSTALLED')
                            }
                        ]
                    },
                    {
                        name: this.$t('environment.nodeInfo.agentVersion'),
                        id: 'agentVersion'
                    },
                    ...(this.showAgentCapacity ? [
                        {
                            name: this.$t('environment.buildConcurrencyLimit'),
                            id: 'parallelTaskCount',
                            remoteMethod: (keyword) => this.limitSearchOptions(keyword)
                        },
                        {
                            name: this.$t('environment.dockerBuildConcurrencyLimit'),
                            id: 'dockerParallelTaskCount',
                            remoteMethod: (keyword) => this.limitSearchOptions(keyword)
                        },
                        {
                            name: this.$t('environment.cpuCores'),
                            id: 'ncpus'
                        },
                        {
                            name: this.$t('environment.nodeInfo.ram'),
                            id: 'memTotal'
                        }
                    ] : []),
                    {
                        name: this.$t('environment.lastModifier'),
                        id: 'lastModifiedUser'
                    },
                    ...(!this.isCreateResType ? [
                        {
                            name: this.$t('environment.nodeInfo.lastRunPipeline'),
                            id: 'latestBuildPipelineId',
                            remoteMethod:
                                async (search) => {
                                    const res = await this.$store.dispatch('environment/getLatestBuildPipelineList', {
                                        projectId: this.projectId
                                    })
                                    return res.records.map(item => ({
                                        name: item.pipelineName,
                                        id: item.pipelineId
                                    }))
                                }
                        }
                    ] : [])
                ]
                return data.filter(data => {
                    return !this.searchValue.find(val => val.id === data.id)
                })
            },
            tagFilterData () {
                const data = this.nodeTagList.map(item => ({
                    name: item.tagKeyName,
                    id: item.tagKeyId,
                    multiable: true,
                    children: item.tagValues.map(i => ({
                        name: i.tagValueName,
                        id: i.tagValueId
                    }))
                }))
                return data.filter(data => {
                    return !this.tagSearchValue.find(val => val.id === data.id)
                })
            },
            filterPlaceHolder () {
                const str = this.filterData.filter((i, index) => index < 7).map(item => item.name).join(' / ')
                return this.$t('environment.filterNodeBy', [str])
            },
            batchMenuItems () {
                const cannotDeleteNodes = this.selectedNodes.filter(node => !node.canDelete)
                const cannotDeleteNames = cannotDeleteNodes.map(node => node.displayName).filter(Boolean).join('、')
                const cannotEditNodes = this.selectedNodes.filter(node => !node.canEdit)
                const cannotEditNames = cannotEditNodes.map(node => node.displayName).filter(Boolean).join('、')
                return [
                    {
                        key: 'thirdPartyBuildMachine',
                        textKey: 'environment.batchSetTag',
                        tooltips: cannotEditNodes.length
                            ? this.$t('environment.cannotEditNodesTips', [cannotEditNames])
                            : '',
                        disabled: cannotEditNodes.length > 0,
                        handler: () => this.batchSetTag()
                    },
                    {
                        key: 'bulkEditMaxConcurrency',
                        textKey: 'environment.bulkEditMaxConcurrency',
                        tooltips: cannotEditNodes.length
                            ? this.$t('environment.cannotEditNodesTips', [cannotEditNames])
                            : this.$t('environment.未选择构建节点，不支持修改'),
                        disabled: (this.selectedNodes.length && this.selectedNodes.every(i => i.nodeType !== 'THIRDPARTY')) || cannotEditNodes.length > 0,
                        handler: () => this.batchSetMaxConcurrency()
                    },
                    ...(!this.isCreateResType ? [this.containerLimitMenuItem()] : []),
                    ...(!this.isCreateResType ? [
                        {
                            key: 'bulkResetImportUser',
                            textKey: 'environment.bulkResetImportUser',
                            tooltips: cannotEditNodes.length
                                ? this.$t('environment.cannotEditNodesTips', [cannotEditNames])
                                : this.$t('environment.未选择部署节点，不支持重置'),
                            disabled: (this.selectedNodes.length && this.selectedNodes.every(i => i.nodeType !== 'CMDB')) || cannotEditNodes.length > 0,
                            handler: () => this.batchResetImportUser()
                        },
                        {
                            key: 'idcTestMachine',
                            textKey: 'environment.batchDeleteNode',
                            tooltips: cannotDeleteNodes.length
                                ? this.$t('environment.cannotDeleteNodesTips', [cannotDeleteNames])
                                : '',
                            disabled: cannotDeleteNodes.length > 0,
                            handler: () => this.batchDeleteNode()
                        }
                    ] : [])
                ]
            },
            username (){
                return window.top.userInfo.username
            },
            selectNodeCounts () {
                const count = this.selectedNodes.reduce(
                    (acc, node) => {
                        acc.total++

                        if (node.nodeType === 'THIRDPARTY') acc.thirdParty++

                        if (node.nodeType === 'CMDB') acc.cmdb++

                        if (node.nodeType === 'CMDB' && !(node.bakOperator?.split(';').includes(this.username) || node.operator === this.username)) {
                            acc.noPermission++
                        }
      
                        return acc
                    },
                    { total: 0, cmdb: 0, thirdParty: 0, noPermission: 0 }
                )
                return count
            },
            hasPermissionCMDBCount () {
                const { total = 0, thirdParty = 0, noPermission = 0 } = this.selectNodeCounts
                return total - thirdParty - noPermission
            },
            // 从 URL 参数生成表格默认排序
            defaultSort () {
                const { sortType, collation } = this.queryParams
                if (!sortType || !collation) {
                    return {}
                }
                
                const orderMap = {
                    ASC: 'ascending',
                    DESC: 'descending'
                }
                
                return {
                    prop: sortType,
                    order: orderMap[collation] || 'ascending'
                }
            },
            isCreateResType () {
                return isCreateResourceType(this.$route.params.resType)
            },
            showAgentCapacity () {
                if (this.isCreateResType) return true
                return (this.$route.params.nodeType || ALLNODE) !== 'CMDB'
            },
            // 当前详情对应的列表行（补齐详情接口缺失的 createWorkspaceSource）
            detailListNode () {
                const id = this.queryParams?.nodeHashId
                if (!id || !this.nodeList?.length) return null
                return this.nodeList.find(n => n.nodeHashId === id) || null
            },
            currentResourceType () {
                return this.isCreateResType ? CREATIVE_NODE_RESOURCE_TYPE : NODE_RESOURCE_TYPE
            },
            currentResourceAction () {
                return this.isCreateResType ? CREATIVE_STREAM_NODE_RESOURCE_ACTION : NODE_RESOURCE_ACTION
            }
        },
        watch: {
            projectId: function () {
                this.$router.push({
                    name: 'envDetail',
                    params: {
                        resType: this.$route.params.resType,
                        envType: 'ALL',
                        envId: undefined,
                        tabName: undefined
                    }
                })
            },
            nodeTagList: {
                immediate: true,
                handler () {
                    this.syncCurrentTags()
                }
            },
            // 将 URL 解析得到的标签 ID 还原为可读名称
            'queryParams.tagSearchValue': {
                immediate: true,
                handler (val) {
                    this.tagSearchValue = this.resolveTagNames(val || [])
                }
            },
            '$route.params.nodeType' (newVal, oldVal) {
                // 只有当 nodeType 真正发生变化时才处理
                if (newVal !== oldVal) {
                    this.handleNodeTypeChange()
                }
            },
            // 监听整个路由变化，确保从其他页面跳转回来时刷新数据
            '$route' (to, from) {
                // 如果是从 setNodeTag 页面跳转回来，或者 nodeType 参数发生变化
                if (from.name === 'setNodeTag' && to.name === 'nodeList') {
                    // 延迟执行，确保组件已经完全加载
                    this.$nextTick(async () => {
                        await this.requestList()
                        // 同时刷新计数数据
                        await this.requestGetCounts({ projectId: this.projectId, createMode: this.isCreateResType })
                    })
                }
            },
            // 监听 queryParams 分页参数变化，同步到 paginationData
            'queryParams.page' (newVal) {
                if (newVal && newVal !== this.paginationData.current) {
                    this.paginationData.current = newVal
                }
            },
            'queryParams.pageSize' (newVal) {
                if (newVal && newVal !== this.paginationData.limit) {
                    this.paginationData.limit = newVal
                }
            },
            // 监听 URL 中的 nodeHashId 参数，控制 CollapseLayout 的展开/折叠状态
            'queryParams.nodeHashId': {
                handler (newVal) {
                    // 如果 URL 有 nodeHashId，展开详情页；否则折叠
                    this.setFlod(!!newVal)
                },
                immediate: true
            },
            // 导入弹窗关闭后刷新列表与计数（弹窗打开期间可能有新节点接入）
            'importDialog.isShow' (v) {
                if (!v) {
                    this.requestList()
                    this.requestGetCounts({ projectId: this.projectId, createMode: this.isCreateResType })
                }
            },
            searchValue (val) {
                // 如果是 handleNodeTypeChange 触发的清空，跳过请求
                if (this.isNodeTypeChanging) return

                // IP 支持批量输入（空格、中英文逗号/分号、| 分隔），拆分、去重并过滤空串
                const normalized = this.normalizeIpSearchValue(val)
                if (normalized !== val) {
                    this.searchValue = normalized
                    return
                }

                if (val.length) {
                    val.forEach(i => {
                        if (i.values) {
                            this.requestParams[i.id] = i.values.map(v => v.id.trim()).filter(Boolean).join(',')
                        } else {
                            this.requestParams[i.id] = i.id
                        }
                    })
                    this.paginationData.current = 1
                    this.updatePagination(1, this.paginationData.limit)
                } else {
                    this.requestParams = {}
                }
                // 同步到 URL
                this.updateSearchValue(val)
                this.requestList(this.requestParams)
            },
            isCreateResType: {
                handler (val) {
                    this.init()
                }
            }
        },
        created () {
            const urlParams = getQueryString('type')
            if (urlParams) {
                // URL 携带 OS 时透传给导入弹窗作为默认操作系统
                this.importDialog.defaultOs = urlParams
                this.toImportNode('construct')
            }
            webSocketMessage.installWsMessage(this.requestList)
            this.$once('hook:beforeDestroy', webSocketMessage.unInstallWsMessage)
        },
        async mounted () {
            await this.$nextTick()
            // URL 与 localStorage 均无 pageSize 时，按容器高度自适应每页条数
            this.applyAutoSizeLimit()
            await this.init()
        },
        methods: {
            ...mapActions('environment', ['requestGetCounts']),
            // 将 IP 筛选（ipListSearch）中的批量输入按分隔符（空格、中英文逗号/分号、|）拆分为多个值，去重并过滤空字符串
            normalizeIpSearchValue (val) {
                let changed = false
                const result = val
                    .map(item => {
                        if (item.id !== 'ipListSearch' || !item.values || item.values.length !== 1) return item
                        const raw = item.values[0].id
                        if (typeof raw !== 'string' || !/[\s,，;；|]/.test(raw)) return item
                        const tokens = [...new Set(
                            raw.split(/[\s,，;；|]+/).map(token => token.trim()).filter(Boolean)
                        )]
                        // 解析结果为空（仅分隔符）时移除该筛选条件
                        if (!tokens.length) {
                            changed = true
                            return null
                        }
                        if (tokens.length === 1 && tokens[0] === raw) return item
                        changed = true
                        return { ...item, values: tokens.map(token => ({ id: token, name: token })) }
                    })
                    .filter(Boolean)
                return changed ? result : val
            },
            batchDropdown () {
                this.isBatchDropdownShow = !this.isBatchDropdownShow
            },
            limitSearchOptions (keyword) {
                const presets = [
                    { id: '0', name: this.$t('environment.concurrencyUnlimited') },
                    { id: 'default', name: this.$t('environment.concurrencyDefault') }
                ]
                const text = String(keyword || '').trim()
                if (/^\d+$/.test(text)) {
                    if (text === '0') return Promise.resolve(presets)
                    return Promise.resolve([{ id: text, name: text }, ...presets])
                }
                if (!text) return Promise.resolve(presets)
                return Promise.resolve(presets.filter(item => item.name.includes(text)))
            },
            hasSelectedNode (){
                if (!this.selectedNodes.length) {
                    this.$bkMessage({
                        message: this.$t('environment.placeSelectNode'),
                        theme: 'error'
                    })
                    return false
                }
                return true
            },
            batchSetTag () {
                if (!this.hasSelectedNode()) return
                if (this.selectedNodes.some(node => !node.canEdit)) return
                const currentNodeType = this.$route.params.nodeType || ALLNODE
                localStorage.setItem(ENV_ACTIVE_NODE_TYPE, currentNodeType)
                this.$store.commit('environment/setSelectionTagList', this.selectedNodes)
                this.$router.push({
                    name: 'setNodeTag',
                    params: {
                        ...this.$route.params,
                        nodeType: currentNodeType
                    }
                })
            },
            batchSetMaxConcurrency (){
                if (!this.hasSelectedNode() || this.selectedNodes.every(i => i.nodeType !== 'THIRDPARTY')) return
                if (this.selectedNodes.some(node => !node.canEdit)) return
                this.isShowEditMaxConcurrency = true
            },
            containerLimitMenuItem () {
                const selected = this.selectedNodes
                const linuxNodes = selected.filter(isLinuxBuildNode)
                const editable = linuxNodes.filter(node => node.canEdit)
                let disabled = false
                let tooltips = ''
                if (selected.length && !linuxNodes.length) {
                    disabled = true
                    tooltips = this.$t('environment.noLinuxBuildNodeTip')
                } else if (selected.length && linuxNodes.length && !editable.length) {
                    disabled = true
                    tooltips = this.$t('environment.noEditableNodeTip')
                }
                return {
                    key: 'batchContainerLimit',
                    textKey: 'environment.batchEditContainerLimit',
                    tooltips,
                    disabled,
                    handler: () => this.openBatchContainerLimit()
                }
            },
            openBatchContainerLimit () {
                if (!this.hasSelectedNode()) return
                const item = this.containerLimitMenuItem()
                if (item.disabled) return
                const editable = this.selectedNodes.filter(node => node.canEdit && isLinuxBuildNode(node))
                if (editable.length > BATCH_LIMIT_MAX) {
                    this.$bkMessage({
                        theme: 'error',
                        message: this.$t('environment.batchLimitMax')
                    })
                    return
                }
                this.isShowBatchContainerLimit = true
            },
            async handleSetMaxConcurrency () {
                try {
                    this.dialogLoading.isLoading = true
                    const {parallelTaskCount, dockerParallelTaskCount} = this
                    const nodeHashIds = this.selectedNodes.filter(node => node.nodeType === 'THIRDPARTY').map(node => node.nodeHashId)
                    const params = {
                        nodeHashIds,
                        parallelTaskCount: Number(parallelTaskCount),
                        dockerParallelTaskCount: Number(dockerParallelTaskCount)
                    }
                    const res = await this.$store.dispatch('environment/batchUpdateParallelTaskCount', {
                        projectId: this.projectId,
                        params
                    })
                    if (res) {
                        this.$bkMessage({
                            message: this.$t('environment.successfullySaved'),
                            theme: 'success'
                        })
                        this.requestList()
                        await this.requestGetCounts({ projectId: this.projectId, createMode: this.isCreateResType })
                    }
                } catch (err) {
                    const message = err.message ? err.message : err
                    const theme = 'error'
                    this.$bkMessage({
                        message,
                        theme
                    })
                } finally {
                    this.dialogLoading.isLoading = false
                    this.isShowEditMaxConcurrency = false
                    this.parallelTaskCount = 0
                    this.dockerParallelTaskCount = 0
                }
            },
            batchResetImportUser (){
                if (!this.hasSelectedNode() || this.selectedNodes.every(i => i.nodeType !== 'CMDB')) return
                if (this.selectedNodes.some(node => !node.canEdit)) return
                this.isShowResetImportUser = true
            },
            async handleChangeImportUser () {
                try {
                    this.dialogLoading.isLoading = true
                    const nodeHashIds = this.selectedNodes
                        .filter(node => node.nodeType === 'CMDB' && (node.bakOperator?.split(';').includes(this.username) || node.operator === this.username))
                        .map(node => node.nodeHashId)
                    const res = await this.$store.dispatch('environment/batchChangeImportUser', {
                        projectId: this.projectId,
                        nodeHashIds
                    })
                    if (res) {
                        this.$bkMessage({
                            message: this.$t('environment.successfullyModified'),
                            theme: 'success'
                        })
                        this.requestList()
                        await this.requestGetCounts({ projectId: this.projectId, createMode: this.isCreateResType })
                    }
                } catch (err) {
                    const message = err.message ? err.message : err
                    const theme = 'error'
                    this.$bkMessage({
                        message,
                        theme
                    })
                } finally {
                    this.dialogLoading.isLoading = false
                    this.isShowResetImportUser = false
                }
            },
            cancelFn () {
                this.isShowResetImportUser = false
            },
            async batchDeleteNode () {
                if (!this.hasSelectedNode()) return
                if (this.selectedNodes.some(node => !node.canDelete)) return
                this.$bkInfo({
                    title: `${this.$t('environment.deleteNodetips', [this.selectedNodes.length])}`,
                    extCls: 'info-content',
                    theme: 'danger',
                    confirmFn: async () => {
                        try {
                            const params = this.selectedNodes.map(i=>i.nodeHashId)
                            await this.$store.dispatch('environment/toDeleteNode', {
                                projectId: this.projectId,
                                params
                            })

                            this.$bkMessage({
                                message: this.$t('environment.successfullyDeleted'),
                                theme: 'success'
                            })
                        } catch (err) {
                            console.log(err)
                        } finally {
                            this.requestList()
                            await this.requestGetCounts({ projectId: this.projectId, createMode: this.isCreateResType })
                        }
                    }
                })
            },
            findTagByValueId (tagValueId) {
                if (!this.nodeTagList?.length) return []
                
                for (const tagGroup of this.nodeTagList) {
                    const foundTag = tagGroup.tagValues?.find(tag => String(tag.tagValueId) === String(tagValueId))

                    if (foundTag) {
                        this.tagSearchValue = [{
                            id: tagGroup.tagKeyId,
                            name: tagGroup.tagKeyName,
                            values: [{
                                id: foundTag.tagValueId,
                                name: foundTag.tagValueName
                            }]
                        }]
                        return [{
                            tagKeyId: tagGroup.tagKeyId,
                            tagValues: [foundTag.tagValueId]
                        }]
                    }
                }
                return []
            },
            syncCurrentTags () {
                if (!this.$route.params.nodeType) return
            
                const nodeType = this.$route.params.nodeType
                const typeFilters = this.isCreateResType
                    ? ['allNode', ...CREATE_NODE_SOURCE_FILTERS]
                    : ['allNode', 'THIRDPARTY', 'CMDB']
                if (typeFilters.includes(nodeType)) {
                    // 创作流分类走 nodeSource，不写入 currentNodeType
                    this.currentNodeType = (!this.isCreateResType && nodeType !== ALLNODE) ? nodeType : ''
                    this.currentTags = []
                } else {
                    this.currentTags = this.findTagByValueId(nodeType)
                    this.currentNodeType = ''
                }
            },
            // 将标签搜索中以 ID 表示的名称还原为 nodeTagList 中的可读名称
            resolveTagNames (tagArr) {
                if (!tagArr?.length) return tagArr
                if (!this.nodeTagList?.length) return tagArr

                return tagArr.map(item => {
                    const group = this.nodeTagList.find(g => String(g.tagKeyId) === String(item.id))
                    if (!group) return item

                    const values = (item.values || []).map(v => {
                        const found = group.tagValues?.find(t => String(t.tagValueId) === String(v.id))
                        return found ? { id: v.id, name: found.tagValueName } : v
                    })

                    return {
                        id: item.id,
                        name: group.tagKeyName,
                        values
                    }
                })
            },
            handleTagChange (val) {
                if (val.length) {
                    const tags = val.map(item => {
                        return {
                            tagKeyId: item.id,
                            tagValues: item.values.map(value => value.id)
                        }
                    })
                    this.currentTags = tags
                    this.paginationData.current = 1
                } else {
                    this.syncCurrentTags()
                }
                // 同步到 URL
                this.updateTagSearchValue(val)
                this.requestList(this.requestParams)
            },
            async handleNodeTypeChange () {
                // 设置标志位，避免 searchValue watcher 触发额外请求
                this.isNodeTypeChanging = true
                
                // 清除搜索条件
                this.searchValue = []
                this.requestParams = {}
                
                // 重置分页到第一页
                this.paginationData.current = 1
                this.updatePagination(1, this.paginationData.limit)
                
                // 同步当前标签和节点类型
                await this.syncCurrentTags()
                
                // 与侧边栏选中标签联动：将选中标签回填到标签搜索框，并同步到 URL，
                // 避免被 queryParams.tagSearchValue 的 watcher 重置为空
                if (this.currentTags.length) {
                    const syncedTag = this.resolveTagNames([{
                        id: this.currentTags[0].tagKeyId,
                        values: this.currentTags[0].tagValues.map(id => ({ id }))
                    }])
                    this.tagSearchValue = syncedTag
                    this.updateTagSearchValue(syncedTag)
                } else {
                    this.tagSearchValue = []
                    this.updateTagSearchValue(null)
                }
                
                // 更新 URL 参数
                this.updateSearchValue([])
                
                // 重新请求数据
                await this.requestList()
                
                // 重置标志位
                this.isNodeTypeChanging = false
            },

            handleClearTagSearch () {
                this.tagSearchValue = []
                this.currentTags = []
                this.updateTagSearchValue(null)
                const routeNodeType = this.$route.params.nodeType
                const isTypeFilter = (this.isCreateResType
                    ? ['allNode', ...CREATE_NODE_SOURCE_FILTERS]
                    : ['allNode', 'THIRDPARTY', 'CMDB']
                ).includes(routeNodeType)
                // 仅当当前路由是「标签值」而非节点类型/分类时，才回退到全部节点
                if (!this.currentNodeType && !isTypeFilter) {
                    this.$router.push({ name: 'nodeList', params: { nodeType: ALLNODE } })
                } else {
                    this.requestList()
                }
            },

            async init () {
                const {
                    loading
                } = this

                loading.isLoading = true
                loading.title = this.$t('environment.loadingTitle')

                try {
                    await this.syncCurrentTags()
                    // 确保分页参数始终同步到 URL（包括首次加载）
                    this.updatePagination(this.paginationData.current, this.paginationData.limit)
                    setTimeout(() => {
                        // 首次加载时使用 URL 参数
                        const urlRequestParams = this.getRequestParams()
                        this.requestList(urlRequestParams)
                    }, 500)
                } catch (err) {
                    this.$bkMessage({
                        message: err.message ? err.message : err,
                        theme: 'error'
                    })
                } finally {
                    setTimeout(() => {
                        this.loading.isLoading = false
                    }, 1000)
                }
            },
            /**
             * 节点列表
             */
            async requestList (params = this.requestParams) {
                try {
                    this.tableLoading = true

                    // 获取标签参数（优先使用 URL 参数）
                    const tagParams = this.getTagRequestParams()

                    // IP 搜索统一走 ipListSearch（请求体，后端按分隔符解析后精确 IN 查询）
                    const { ipListSearch, ...restParams } = params
                    const { toListQuery } = useResourceType()
                    const typeQuery = toListQuery(this.$route.params.nodeType, this.isCreateResType)
                    const listParams = {
                        ...restParams,
                        ...(this.currentNodeType ? { nodeType: this.currentNodeType } : {}),
                        page: this.paginationData.current,
                        pageSize: this.paginationData.limit,
                        ...typeQuery
                    }
                    if (!this.showAgentCapacity) {
                        ['parallelTaskCount', 'dockerParallelTaskCount', 'ncpus', 'memTotal'].forEach((key) => {
                            delete listParams[key]
                        })
                    }
                    const res = await this.$store.dispatch('environment/requestNodeList', {
                        projectId: this.projectId,
                        params: listParams,
                        ...(tagParams.length ? { tags: tagParams } : this.currentTags.length ? { tags: this.currentTags } : {}),
                        ipListSearch
                    })

                    this.paginationData.count = res.count
                    this.nodeList = res.records.map(i => {
                        return {
                            isEnableEdit: i.nodeHashId === this.curEditNodeItem,
                            isMore: i.nodeHashId === this.lastCliCKNode.nodeHashId,
                            ...i
                        }
                    })
                } catch (err) {
                    const message = err.message ? err.message : err
                    const theme = 'error'
                    this.nodeList = []
                    this.$bkMessage({
                        message,
                        theme
                    })
                } finally {
                    this.tableLoading = false
                }
            },
            dropdownIsShow (isShow) {
                if (isShow === 'show') {
                    this.isDropdownShow = true
                } else {
                    this.isDropdownShow = false
                }
            },
            updataCurEditNodeItem (item) {
                this.curEditNodeItem = item
            },
            
            /**
             * 是否启动了构建机（权限校验通过后打开导入第三方构建机弹窗）
             * @param {Object} [node] 传入则为重装 Agent（reinstall），否则为导入节点（import）
             */
            async switchConstruct (node) {
                let message, theme
                try {
                    const res = await this.$store.dispatch('environment/hasConstructPermission', {
                        projectId: this.projectId
                    })

                    if (res) {
                        this.importDialog.mode = node ? 'reinstall' : 'import'
                        this.importDialog.node = node || null
                        this.importDialog.isShow = true
                    } else {
                        message = this.$t('environment.nodeInfo.grayscalePublicBeta')
                        theme = 'warning'

                        this.$bkMessage({
                            message,
                            theme
                        })
                    }
                } catch (err) {
                    message = err.message ? err.message : err
                    theme = 'error'

                    this.$bkMessage({
                        message,
                        theme
                    })
                }
            },
            installAgent (node) {
                if (['THIRDPARTY'].includes(node.nodeType)) {
                    this.switchConstruct(node)
                }
            },
            toImportNode (type) {
                this.switchConstruct()
            },
            handleSelectedChange (selection) {
                this.selectedNodes = selection
            },
            handlePageChange (page) {
                this.paginationData.current = page
                // 同步到 URL
                this.updatePagination(page, this.paginationData.limit)
                this.requestList(this.requestParams)
            },
            
            handlePageLimitChange (limit) {
                localStorage.setItem(ENV_NODE_TABLE_LIMIT_CACHE, limit)
                this.paginationData.current = 1
                this.paginationData.limit = limit
                // 同步到 URL
                this.updatePagination(1, limit)
                this.requestList(this.requestParams)
            },

            /**
             * 按容器高度计算每页可展示条数（行高 42px）
             * 容器为 .sub-view-port，需扣除筛选栏高度、表格上边距、表头及分页栏高度
             */
            calcPageSizeByHeight () {
                const container = document.querySelector('.sub-view-port')
                if (!container) return 0
                const containerHeight = container.clientHeight
                const filterEl = container.querySelector('.filter-bar')
                const filterHeight = filterEl?.offsetHeight || 0
                const calculatedHeight = containerHeight - filterHeight - TABLE_MARGIN_TOP
                if (calculatedHeight <= 200) return 0
                const tableBodyHeight = calculatedHeight - TABLE_HEADER_HEIGHT - PAGINATION_HEIGHT
                return Math.max(1, Math.floor(tableBodyHeight / ROW_HEIGHT))
            },

            /**
             * URL 与 localStorage 均无 pageSize 时，按窗口/容器高度自适应每页条数
             */
            applyAutoSizeLimit () {
                if (this.queryParams.pageSize || localStorage.getItem(ENV_NODE_TABLE_LIMIT_CACHE)) return
                const rowCount = this.calcPageSizeByHeight()
                if (rowCount && rowCount !== this.paginationData.limit) {
                    this.paginationData.limit = rowCount
                    // 将计算出的条数插入分页选项，保证下拉框能正确回显
                    this.paginationData.limitList = [rowCount, ...this.paginationData.limitList.filter(item => item !== rowCount)]
                        .sort((a, b) => a - b)
                }
            },

            handleSortChange ({ column, prop, order }) {
                const orderMap = {
                    ascending: 'ASC',
                    descending: 'DESC'
                }
                this.paginationData.current = 1
                this.requestParams.sortType = prop
                this.requestParams.collation = orderMap[order]
                // 同步到 URL
                this.updateSort(prop, orderMap[order])
                this.requestList()
            },
        
            clearFilter () {
                this.$refs.dateTimeRangeRef?.handleClear()
                this.searchValue = []
                this.tagSearchValue = []
                this.currentTags = []
                this.requestParams = {}
                // 同步清空搜索/标签/时间筛选条件到 URL，否则标签筛选仍残留在 URL 中，
                // 接口会继续按标签过滤，导致清空后列表仍然无数据返回
                this.updateSearchValue([])
                this.updateTagSearchValue([])
                this.updateDateTimeRange('', '')
                // 如果是 CreateResType，保持当前 nodeType 不变
                if (this.isCreateResType) {
                    this.requestList()
                } else if (this.$route.params.nodeType !== ALLNODE) {
                    // 切换到全部节点会触发 handleNodeTypeChange 重新拉取列表
                    this.$router.push({ name: 'nodeList', params: { nodeType: ALLNODE } })
                } else {
                    this.requestList()
                }
            },

            handleShowNodeDetail (nodeHashId) {
                this.updateNodeHashId(nodeHashId)
                this.toggleFlod()
            },
            // 详情页点刷新：同步左侧列表该行状态
            handleDetailNodeRefresh () {
                this.requestList()
            },

            // 详情页清理/删除成功：刷新列表、节点计数及创作流分类计数
            async handleDetailNodeDeleted () {
                this.requestList()
                const tasks = [this.requestGetCounts({ projectId: this.projectId, createMode: this.isCreateResType })]
                if (this.isCreateResType) {
                    tasks.push(this.$store.dispatch('environment/requestNodeSourceCounts', this.projectId))
                }
                await Promise.all(tasks)
            },

            handleToPipelineDetail (param) {
                if (!param.projectId) return
                window.open(`${window.location.origin}${window.getRoutePrefix()}/pipeline/${param.projectId}/${param.pipelineId}/detail/${param.buildId}/executeDetail`, '_blank')
            },

            formatTime (date) {
                try {
                    return +new Date(date)
                } catch (e) {
                    return ''
                }
            },

            handleClearDateRange () {
                this.dateTimeRange = []
                this.requestParams.latestBuildTimeStart = ''
                this.requestParams.latestBuildTimeEnd = ''
                this.paginationData.current = 1
                this.updatePagination(1, this.paginationData.limit)
                this.updateDateTimeRange('', '')
                this.requestList()
            },
            handleDateRangeChange () {
                const startTime = this.formatTime(this.dateTimeRange[0])
                const endTime = this.formatTime(this.dateTimeRange[1])
                if (startTime && endTime) {
                    this.requestParams.latestBuildTimeStart = startTime
                    this.requestParams.latestBuildTimeEnd = endTime
                } else {
                    delete this.requestParams.latestBuildTimeStart
                    delete this.requestParams.latestBuildTimeEnd
                }
                this.paginationData.current = 1
                // 同步到 URL
                this.updateDateTimeRange(startTime, endTime)
                this.requestList()
            },

            async handleExportCSV () {
                try {
                    // 导出接口使用 nodeIp 参数（支持逗号分隔多 IP），这里做字段映射
                    const { ipListSearch, ...restParams } = this.requestParams
                    const params = { ...restParams, ...(ipListSearch ? { nodeIp: ipListSearch } : {}) }
                    const res = await this.$store.dispatch('environment/exportNodeListCSV', {
                        projectId: this.projectId,
                        params
                    })
                    this.downloadCsv(res)
                } catch (e) {
                    console.error(e)
                }
            },

            downloadCsv (response) {
                if (!response) return
                const csvContent = response.split(',')
                const bom = new Uint8Array([0xEF, 0xBB, 0xBF])
                const blob = new Blob([bom, csvContent], { type: 'text/csv;charset=utf-8;' })
                const link = document.createElement('a')
                link.href = URL.createObjectURL(blob)
                link.download = 'data.csv'
                document.body.appendChild(link)
                link.click()
                document.body.removeChild(link)
            }
        }
    }
</script>

<style lang="scss">
    @import '@/scss/conf';

    %flex {
        display: flex;
        align-items: center;
    }

    .node-list-wrapper {
        height: 100%;
        overflow: hidden;

        .sub-view-port {
            height: calc(100% - 100px);
            margin: 24px;
            display: flex;
            flex-direction: column;
            min-height: 0;
        }

        .create-node-btn {
            margin-right: 6px;
        }

        .prompt-operator,
        .edit-operator {
            padding-right: 10px;
            color: #ffbf00;

            .devops-icon {
                margin-right: 6px;
            }
        }

        .edit-operator {
            cursor: pointer;
        }

        .over-handler {
            max-width: 100px;
            min-width: 90px;
        }

        .node-reset,
        .node-handle,
        .install-btn {
            color: $primaryColor;
            cursor: pointer;

            .icon-angle-down {
                display: inline-block;
                margin-left: 4px;
                transition: all ease 0.2s;

                &.icon-flip {
                    transform: rotate(180deg);
                }
            }
        }

        .more-handle {
            position: relative;
        }

        .install-btn {
            margin-left: 4px;
        }

        .node-reset {
            margin-right: 10px;
        }

        .normal-status-node {
            color: #30D878;
        }

        .abnormal-status-node {
            color: $failColor;
        }
    }

    .node-reset-info {
        .bk-dialog-body {
            padding: 15px 55px;
            color: $fontWeightColor;
        }
    }

    .filter-bar {
        display: flex;
        align-items: center;
        justify-content: space-between;

        .btn-part {
            display: flex;
        }

        .search-part {
            display: flex;
            flex: 1;
            justify-content: end;

            .bk-date-picker.long {
                max-width: 170px;
            }
        }
        
        .devops-icon.icon-plus {
            vertical-align: middle;
            font-size: 11px;
            margin-right: 8px;
        }
        .import-btn {
            display: flex;
            align-items: center;
        }
        .search-input {
            width: 50%;
            background: #fff;
            margin-right: 10px;
            ::placeholder {
                color: #c4c6cc;
            }
        }
        .tag-search {
            width: 140px;
            margin-right: 10px;
        }
    }

    .batch-menu {
        margin-right: 8px;

        .disabled {
            color: #C4C6CC !important;
            cursor: not-allowed;
        }
    }
    
    .info-content {
        .bk-dialog-header-inner {
            white-space: normal !important;
        }
    }
    .max-concurrency {

        .tag {
            display: inline-block;
            padding: 6px 16px;
            background: #F0F1F5;
            font-size: 12px;
            text-align: left;
            border-radius: 16px;

            .third {
                color: #3A84FF;
                font-weight: 700;
            }

            .ignored {
                color: #E38B02;
            }
            
            .blod {
                font-weight: 700;
            }
        }
        .content {
            display: flex;
            gap: 24px;
            justify-content: space-between;
            margin-top: 24px;
            div {
                flex:1;
                p {
                    text-align: left;
                    margin-bottom: 6px;
                    font-size: 12px;
                }
            }
        }
    }
    .reset-import-user {
        .content {
            padding: 12px 16px;
            background-color: #F5F7FA;
            font-size: 14px;
            color: #4D4F56;
            text-align: left;
            .top {
                padding-bottom: 12px;
                .third {
                    color: #3A84FF;
                    font-weight: 700;
                }

                .ignored {
                    color: #E38B02;
                }
                
                .blod {
                    font-weight: 700;
                }

                p {
                    text-align: left;

                }
            }
            .bottom {
                padding-top: 12px;
                border-top: 1px solid #DCDEE5;
            }
        }
    }
</style>
