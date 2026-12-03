<template>
  <section class="handover-wrapper">
    <div class="handover-main-header">
      <div class="left">
        <div class="handover-type-btn">
          <span
            v-for="item in handoverTypeMap"
            :key="item.value"
            :class="['item', {
              'active': item.value === isGiven
            }]"
            @click="handleChangeHandoverType(item.value)"
          >
            {{ item.label }}
          </span>
        </div>
        <bk-button v-if="!isGiven" @click="handleBatchProcess">{{ t('批量处理') }}</bk-button>
      </div>
      <div class="right">
        <bk-search-select
            v-model="searchValue"
            :data="searchData"
            :key="isGiven"
            unique-select
            class="search-select"
            :placeholder="filterTips"
            value-behavior="need-key"
          />
      </div>
    </div>
    <bk-dialog
      v-model:is-show="showBatchApproval"
      class="batch-approval-dialog"
      :width="600"
      :title="t('批量审批')"
      header-align="center"
      quick-close
    >
      <bk-form
        :model="batchApprovalData"
        label-width="100"
      >
        <bk-form-item
          :label="t('审批结果')" 
          property="name"
        >
          <bk-radio-group
            v-model="batchApprovalData.handoverAction"
          >
            <bk-radio label="AGREE">{{ t('通过') }}</bk-radio>
            <bk-radio label="REJECT">{{ t('拒绝') }}</bk-radio>
          </bk-radio-group>
          
        </bk-form-item>
        <bk-form-item
          :label="t('审批意见')"
        >
          <bk-input
            v-model="batchApprovalData.remark"
            :placeholder="t('请输入审核意见，拒绝时必填')"
            clearable
            type="textarea"
            :rows="3"
            :maxlength="100"
          />
        </bk-form-item>
      </bk-form>
      <template #footer>
        <bk-button
          :loading="isFetchLoading"
          class="mr5"
          theme="primary"
          :disabled="batchApprovalData.handoverAction === 'REJECT' && !batchApprovalData.remark"
          v-bk-tooltips="{
            content: t('拒绝时，审批意见必填'),
            disabled: batchApprovalData.handoverAction === 'REJECT' && !!batchApprovalData.remark
          }"
          @click="handleConfirmBatch"
        >
          {{ t('确定') }}
        </bk-button>
        <bk-button
          :loading="isFetchLoading"
          @click="handleCancelBatch"
        >
          {{ t('取消') }}
        </bk-button>
      </template>
    </bk-dialog>
    <bk-loading class="handover-table" :loading="isLoading">
      <bk-table
        ref="refTable"
        :data="handoverList"
        :columns="columns"
        height="100%"
        max-height="100%"
        border="outer"
        show-overflow-tooltip
        :pagination="pagination"
        remote-pagination
        :key="isGiven"
        :is-row-select-enable="disabledRowSelect"
        @select-all="handleSelectAll"
        @selection-change="handleSelectionChange"
        @page-value-change="handlePageChange"
        @page-limit-change="handlePageLimitChange"
      >
        <template #empty>
          <bk-exception
            class="exception-part"
            :description="t('没有数据')"
            scene="part"
            :type="!isEmpty ? 'search-empty' : 'empty'"
          >
            <i18n-t
              v-if="!isEmpty"
              tag="div"
              keypath="可以尝试 调整关键词 或 清空筛选条件"
            >
              <button class="text-blue" @click='clearSearchValue'>{{t('清空筛选条件')}}</button>
            </i18n-t>
          </bk-exception>
        </template>
        <template #prepend>
          <div v-if="isSelectAll" class="prepend">
            {{ t('已选择全量数据') }}
            <span @click="handleClear">{{ t('清除选择') }}</span>
          </div>
          <div v-else-if="selectList.length" class="prepend">
            {{ t('已选择X条数据，', [selectList.length]) }}
            <span @click="handleSelectAllData"> {{ t('选择全量数据X条', [pagination.count]) }}</span> 
            <span class="prepend-line">|</span>
            <span @click="handleClear">{{ t('清除选择') }}</span> 
          </div>
        </template>
      </bk-table>
    </bk-loading> 
    <bk-sideslider
      v-model:isShow="showHandoverDetail"
      ext-cls="handover-sideslider"
      width="960"
    >
      <template #header>
          {{ curHandoverInfo?.flowNo }}
          <Copy
            class="copy-icon"
            @click="handleCopyFlowNo"
          />
      </template>
      <template #default>
        <handover-detail
          v-if="showHandoverDetail"
          :is-given="isGiven"
          :is-show="showHandoverDetail"
          :data="curHandoverInfo"
          @success="handleApprovalSuccess"
        />
      </template>
    </bk-sideslider>
  </section>
</template>
  

<script setup>
  import http from '@/http/api';
  import { h, ref, computed, watch, onMounted, resolveDirective, withDirectives } from 'vue';
  import { useI18n } from 'vue-i18n';
  import { Message, InfoBox } from 'bkui-vue'
  import { Spinner, Copy  } from 'bkui-vue/lib/icon';
  import { useRoute, useRouter } from 'vue-router';
  import abnormalIcon from '@/css/svg/abnormal.svg'
  import unknownIcon from '@/css/svg/unknown.svg'
  import normalIcon from '@/css/svg/normal.svg'
  import warningIcon from '@/css/svg/warning.svg'
  import HandoverDetail from './handover-detail.vue'
  const bkTooltips = resolveDirective('bk-tooltips');
  const { t } = useI18n();
  const route = useRoute();
  const router = useRouter();
  const refTable = ref(null);
  const isLoading = ref(false);
  const isFetchLoading = ref(false);
  const handoverList = ref([]);
  const pagination = ref({
    count: 0,
    limit: 20,
    current: 1,
  });
  const isGiven = ref(true); // true: 我移交的  false: 移交给我的
  const isInitializing = ref(true);
  const searchValue = ref([]);
  const selectList = ref([]);
  const isSelectAll = ref(false);  // 选择全量数据
  const curHandoverInfo = ref({});
  const showHandoverDetail = ref(false);
  const showBatchApproval = ref(false);
  const batchApprovalData = ref({
    remark: '',
    handoverAction: 'AGREE'
  })
  const queryFlowNo = ref ('');
  const userId = computed(() => window.top.userInfo.username);
  const columns = computed(() => {
    return [
      ...(
        !isGiven.value ? [
          {
            type: "selection",
            maxWidth: 60,
            minWidth: 60,
            align: 'center'
          }
        ] : []
      ),
      {
        label: t('单号'),
        field: "flowNo",
        showOverflowTooltip: true,
        render ({ cell, row }) {
          return h(
            'span',
            {
              style: {
                cursor: 'pointer',
                color: '#3a84ff',
              },
              onClick () {
                curHandoverInfo.value = row
                showHandoverDetail.value = true;
              }
            },
            [
              cell
            ]
          )
        },
      },
      {
        label: t('项目名称'),
        field: 'projectName',
        showOverflowTooltip: true,
      },
      {
        label: t('移交详情'),
        field: 'title',
        showOverflowTooltip: true,
        render ({ cell, row }) {
          // 管理员申请单：与单头同一句（无句号），确认人视角显示「你」
          if (row.applicationType === 'MANAGER_APPLY') {
            return h('span', t('项目管理员X申请将授权人改为X共X项', [row.applicant, getGranteeText(row), row.authorizationCount]));
          }
          return h('span', cell)
        }
      },
      ...(
        !isGiven.value ? [
          {
            label: t('提单人'),
            field: 'applicant',
            showOverflowTooltip: true,
          },
        ] : []
      ),
      {
        label: t('提单时间'),
        field: 'createTime',
        showOverflowTooltip: true,
      },
      ...(
        isGiven.value ? [
          {
            label: t('当前处理人'),
            field: 'approver',
            showOverflowTooltip: true,
          },
        ] : []
      ),
      {
        label: t('复制审批链接'),
        field: 'approvalUrl',
        showOverflowTooltip: true,
        render ({ cell }) {
          if (!cell) return h('span', '--')
          return h('div', {
            style: { 'display': 'flex', 'align-items': 'center' }
          }, [
            withDirectives(h('span', {
              style: {
                'overflow': 'hidden',
                'text-overflow': 'ellipsis',
                'white-space': 'nowrap'
              }
            }, cell), [[bkTooltips, { content: cell, disabled: false }]]),
            h(Copy, {
              style: {
                'margin-left': '5px',
                'flex': '0 0 auto',
                'cursor': 'pointer'
              },
              onClick () {
                copyText(cell)
              }
            })
          ])
        }
      },
      {
        label: t('状态'),
        field: 'handoverStatus',
        showOverflowTooltip: true,
        render ({ cell, row}) {
          return h('div', { style: { 'display': 'flex', 'align-items': 'center' } },
            cell === 'PENDING'
            ? [
              h(Spinner, { style: { 'color': '#3A84FF', 'margin-right': '5px'} }),
              h('span', t('待处理')),
            ]
            : [
              h('img', { src: getStatusMap(cell)?.icon, style: { 'width': '14px', 'margin-right': '3px' } }),
              h('span', getStatusMap(cell)?.text),
              ...(
                row.remark ? [withDirectives(h('p', {
                  class: 'permission-icon permission-icon-info',
                  style: { 'margin-left': '5px' }
                }), [[bkTooltips, row.remark]])] : []
              )
            ]
          )
        }
      },
      
      {
        label: t('操作'),
        field: 'operation',
        showOverflowTooltip: true,
        render ({ cell, row }) {
          // 移交给我的：去处理；我移交的：撤回（仅待处理状态显示）
          if (!isGiven.value) {
            return h('div', {
              style: {
                'color': row.handoverStatus !== 'PENDING' ? '#C4C6CC' : '#3A84FF',
                'cursor': row.handoverStatus !== 'PENDING' ? 'not-allowed' : 'pointer'
              },
              onClick () {
                if (row.handoverStatus !== 'PENDING') return
                curHandoverInfo.value = row
                showHandoverDetail.value = true;
              }
            }, t('去处理'))
          }
          if (row.handoverStatus !== 'PENDING') return h('div', '')
          return h('div', {
            style: {
              'color': '#3A84FF',
              'cursor': 'pointer'
            },
            onClick () {
              handleRevoke(row)
            }
          }, t('撤回'))
        }
      }
    ]
  })
  const isEmpty = computed(() => !searchValue.value.length);
  const handoverTypeMap = computed(() => {
    return [
      {
        label: t('我移交的'),
        value: true
      },
      {
        label: t('移交给我的'),
        value: false
      }
    ]
  })
  const typeMapping = {
    handoverFromMe: true,
    handoverToMe: false
  }
  const searchData = computed(() => {
    const data = [
      {
        name: t('单号'),
        id: 'flowNo',
        default: true,
      },
      {
        name: t('项目名称'),
        id: 'projectName',
        default: true,
      },
      {
        name: isGiven.value ? t('审批人') : t('提单人'),
        id: isGiven.value ? 'approver' : 'applicant',
      },
      {
        name: t('状态'),
        id: 'handoverStatus',
        children: [
          { name: t('已通过'), id: 'SUCCEED' },
          { name: t('已拒绝'), id: 'REJECT' },
          { name: t('部分通过'), id: 'PARTIAL_SUCCEED' },
          { name: t('未通过'), id: 'FAILED' },
          { name: t('待处理'), id: 'PENDING' },
          { name: t('已撤销'), id: 'REVOKE' },
        ]
      }
    ]
    return data.filter(data => {
      return !searchValue.value.find(val => val.id === data.id)
    })
  });
  const filterTips = computed(() => {
    return searchData.value.map(item => item.name).join(' / ');
  })
  const filterQuery = computed(() => {
    return searchValue.value.reduce((query, item) => {
        query[item.id] = item.values?.map(value => value.id).join(',');
        return query;
    }, {})
  });

  watch(() => isGiven.value, () => {
    if (isInitializing.value) return;
    if (searchValue.value.length) {
      searchValue.value = []
    } else {
      init()
    }
  })
  watch(() => searchValue.value, (val) => {
    init()
  })
  const disabledRowSelect = ({ row, index, isCheckAll }) => {
    return row.handoverStatus === 'PENDING'
  }
  /**
   * 单头受让人文案：确认人视角显示「你」，申请人视角显示目标用户姓名；英文名前后留空格
   */
  const getGranteeText = (row) => {
    const name = isGiven.value ? row.approver : t('你');
    return /^[a-zA-Z0-9]/.test(name || '') ? ` ${name} ` : name;
  }
  const getStatusMap = (status) => {
    const statusMap = {
      'REJECT': {
        icon: abnormalIcon,
        text: t('已拒绝')
      },
      'SUCCEED': {
        icon: normalIcon,
        text: t('已通过')
      },
      'REVOKE': {
        icon: unknownIcon,
        text: t('已撤销')
      },
      'PARTIAL_SUCCEED': {
        icon: warningIcon,
        text: t('部分通过')
      },
      'FAILED': {
        icon: abnormalIcon,
        text: t('未通过')
      }
    }
    return statusMap[status]
  }
  const fetchHandoverList = async () => {
    try {
      isLoading.value = true
      const param = {
        memberId: userId.value,
        page: pagination.value.current,
        pageSize: pagination.value.limit,
        ...filterQuery.value
      }
      if (isGiven.value) {
        param['applicant'] = userId.value
      } else {
        param['approver'] = userId.value
      }
      const res = await http.fetchHandoverOverviewList(param)
      handoverList.value = res.records
      pagination.value.count = res.count
    } catch (e) {
      console.error(e)
    } finally {
      isLoading.value = false
    }
  }
  const handleChangeHandoverType = (value) => {
    isGiven.value = value;
    if (route.query.type || route.query.flowNo) {
      const { type, flowNo, ...restQuery } = route.query;
      router.replace({ query: restQuery });
    }
  }
  const handleBatchProcess = () => {
    if (!selectList.value.length) {
      Message({
        theme: 'error',
        message: t('请先选择交接单')
      })
      return
    }
    showBatchApproval.value = true;
  }
  const handleConfirmBatch = async () => {
    const params = {
      allSelection: isSelectAll.value,
      flowNos: isSelectAll.value ? [] : selectList.value.map(i => i.flowNo),
      operator: userId.value,
      handoverAction: batchApprovalData.value.handoverAction,
      remark: batchApprovalData.value.remark,
    }
    try {
      isFetchLoading.value = true;
      const res = await http.handleBatchHandovers(params);
      if (res) {
        Message({
          theme: 'success',
          message: batchApprovalData.value.handoverAction === 'AGREE' ? t('移交权限已通过') : t('移交权限已拒绝')
        });
        fetchHandoverList();
        refTable.value?.clearSelection();
        selectList.value = [];
        isSelectAll.value = false;
      }
    } catch (e) {
      Message({
        theme: 'error',
        message: e.message || e
      })
    } finally {
      isFetchLoading.value = false
      handleCancelBatch()
    }
  }

  const handleCancelBatch = () => {
    showBatchApproval.value = false;
    batchApprovalData.value.remark = '';
    batchApprovalData.value.handoverAction = 'AGREE';
  }
  /**
   * 撤回我移交的申请（仅待处理状态）
   */
  const handleRevoke = (row) => {
    InfoBox({
      type: 'warning',
      title: t('确定撤回此申请吗？'),
      content: t('撤回后授权人不变，对方无需再处理。'),
      confirmText: t('撤回'),
      cancelText: t('取消'),
      onConfirm: async () => {
        try {
          await http.handleHanoverApplication({
            projectCode: row.projectCode,
            flowNo: row.flowNo,
            operator: userId.value,
            handoverAction: 'REVOKE',
          })
          Message({
            theme: 'success',
            message: t('已撤回申请')
          })
          fetchHandoverList();
        } catch (e) {
          // 单据已被处理/已结束/已被撤回等竞态场景，静默刷新展示最新状态
          if ([2121101, 2121102, 2121092].includes(e?.code)) {
            fetchHandoverList();
          } else {
            Message({
              theme: 'error',
              message: e.message || e
            })
          }
        }
      },
    })
  }
  const handleSelectAll = () => {
    // 点击表头全选框，退出全量选择模式
    isSelectAll.value = false;
    selectList.value = refTable.value.getSelection();
  }
  const handleSelectAllData = () => {
    // 显式传 true 强制全选，避免无参 toggle 依赖 isCheckedAll（禁选行会被视为已勾选）导致反向清空
    refTable.value.toggleAllSelection(true);
    isSelectAll.value = true;
  }
  const handleClear = () => {
    refTable.value?.clearSelection();
    isSelectAll.value = false;
    selectList.value = [];
  }
  const handleSelectionChange = () => {
    isSelectAll.value = false;
    selectList.value = refTable.value.getSelection();
  }
  const handlePageChange = (page) => {
    refTable.value?.clearSelection();
    isSelectAll.value = false;
    selectList.value = [];
    pagination.value.current = page;
    fetchHandoverList();
  }

  const handlePageLimitChange = (limit) => {
    refTable.value?.clearSelection();
    isSelectAll.value = false;
    selectList.value = [];
    pagination.value.current = 1;
    pagination.value.limit = limit;
    fetchHandoverList();
  }
  const clearSearchValue = () => {
    searchValue.value = [];
  }
  const copyText = (value) => {
    const textarea = document.createElement('textarea')
    document.body.appendChild(textarea)
    textarea.value = value
    textarea.select()
    if (document.execCommand('copy')) {
      document.execCommand('copy')
      Message({
        theme: 'success',
        message: t('复制成功')
      })
    }
    document.body.removeChild(textarea)
  }
  const handleCopyFlowNo = () => {
    copyText(curHandoverInfo.value.flowNo)
  }
  const handleApprovalSuccess = async (keepOpen = false) => {
    if (!keepOpen) showHandoverDetail.value = false
    await fetchHandoverList();
    // 按条提交后单据保持打开，用最新行数据替换当前单据
    if (keepOpen && curHandoverInfo.value?.flowNo) {
      curHandoverInfo.value = handoverList.value.find(i => i.flowNo === curHandoverInfo.value.flowNo) || curHandoverInfo.value;
    }
  }
  const init = () => {
    pagination.value.current = 1;
    handoverList.value = [];
    selectList.value = [];
    isSelectAll.value = false;
    fetchHandoverList();
  }
  /**
   * 判断当前用户在该交接单中的真实身份。
   */
  const resolveHandoverIdentity = async (flowNo) => {
    // 接口失败重试一次
    for (let attempt = 0; attempt < 2; attempt++) {
      try {
        const res = await http.fetchHandoverOverviewList({
          memberId: userId.value,
          flowNo,
          page: 1,
          pageSize: 1
        });
        const record = (res.records || []).find(i => i.flowNo === flowNo);
        // 查不到：当前用户不是该单据的申请人或确认人（或单据不存在），无需重试
        if (!record) return { notFound: true };
        // applicant 与 approver 相同（本人交接）时两个页签等价，按「我移交的」处理
        return { record, isApplicant: record.applicant === userId.value };
      } catch (e) {
        console.error(e);
      }
    }
    // 查询失败：无法判断身份，走 type 兜底
    return null;
  }
  onMounted(async () => {
    const { type, flowNo } = route.query;

    // 1. type 只作为兜底默认值，不据此决定页签
    if (type) {
      isGiven.value = typeMapping[type] ?? isGiven.value;
    }
    // 2. 带单号时，以当前用户在该单据中的真实身份覆盖，兼容已发出去的旧链接
    let linkRecord = null;
    let notFound = false;
    if (flowNo) {
      const identity = await resolveHandoverIdentity(flowNo);
      if (identity?.record) {
        isGiven.value = identity.isApplicant;
        linkRecord = identity.record;
      } else if (identity?.notFound) {
        // 当前用户不是该单据的申请人或确认人，提示后停在默认页签
        notFound = true;
        Message({
          theme: 'warning',
          message: t('无权查看该交接单或单据不存在')
        });
      }
    }
    // 3. 身份确定后再拉列表（fetchHandoverList 按页签拼 applicant/approver 过滤条件）
    await fetchHandoverList();

    // 4. 定位到该单据并展开详情（不要求 query 带 type；无权或查不到则不展开）
    if (flowNo && !notFound) {
      const record = handoverList.value.find(i => i.flowNo === flowNo) || linkRecord;
      if (record) {
        searchValue.value = [
          {
            name: t('单号'),
            id: 'flowNo',
            values: [{ id: flowNo, name: flowNo }]
          }
        ];
        queryFlowNo.value = flowNo;
        curHandoverInfo.value = record;
        showHandoverDetail.value = true;
      }
    }
    isInitializing.value = false;
  })
</script>

<style lang="scss" scoped>
  .handover-wrapper {
    background: #F4F5F9;
    padding: 20px;
    .handover-main-header {
      display: flex;
      justify-content: space-between;
      margin-bottom: 20px;
      .left {
        display: flex;
      }
    }
    .handover-type-btn {
      display: flex;
      align-items: center;
      height: 32px;
      background: #EAEBF0;
      border-radius: 4px; 
      padding: 0 4px;
      font-size: 12px;
      margin-right: 16px;
      .item {
        height: 24px;   
        line-height: 24px;
        border-radius: 4px;
        padding: 0 8px;
        cursor: pointer;
        &:nth-child(1) {
          margin-right: 4px;
        }
        &.active {
          background: #fff;     
        }
      }
    }
    .search-select {
      width: 520px;
      background-color: #fff;
    }
    .handover-table {
      height: calc(100% - 52px);
      .exception-part{
        .text-blue{
          color: #699DF4;
        }
      }
      .prepend{
        width: 100%;
        height: 32px;
        line-height: 32px;
        background: #F0F1F5;
        text-align: center;
        box-shadow: 0 -1px 0 0 #DCDEE5;

        .prepend-line {
          padding: 0 4px;
        }
        
        span{
          font-size: 12px;
          color: #3A84FF;
          letter-spacing: 0;
          line-height: 20px;
          cursor: pointer;
        }
      }
    }
  }
  .handover-sideslider {
    .copy-icon {
      margin-left: 10px;
      cursor: pointer;
    }
    ::v-deep .bk-modal-body {
      background-color: #F0F1F5;
    }
  }
  .batch-approval-dialog {
    .mr5 {
      margin-right: 5px;
    }
  }
</style>
