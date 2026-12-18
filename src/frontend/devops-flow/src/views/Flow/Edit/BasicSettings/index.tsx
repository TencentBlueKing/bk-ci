import type { FlowSettings } from '@/api/flowModel'
import { useFlowModel } from '@/hooks/useFlowModel'
import { useFlowModelStore } from '@/stores/flowModel'
import { RunLockType } from '@/types/flow'
import { applyNativeInputValue } from '@/utils/nativeInputValue'
import { Checkbox, Form, Input, Loading, Radio } from 'bkui-vue'
import { storeToRefs } from 'pinia'
import { defineComponent, nextTick, onMounted, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { useRoute, useRouter } from 'vue-router'
import sharedStyles from '../shared.module.css'
import styles from './BasicSettings.module.css'

const { FormItem } = Form

export default defineComponent({
  name: 'EditBasicSettings',
  setup() {
    const { t } = useI18n()
    const route = useRoute()
    const router = useRouter()
    const { flowSetting, updateFlowSetting, loading } = useFlowModel()
    const nameInputRef = ref<any>(null)
    const store = useFlowModelStore()
    const { settingsErrorFields } = storeToRefs(store)

    const hasFieldError = (field: string) => settingsErrorFields.value.includes(field)

    // 表单数据
    const formData = ref<FlowSettings>({
      pipelineName: '',
      desc: '',
      runLockType: RunLockType.MULTIPLE,
      maxConRunningQueueSize: 40,
      waitQueueTimeMinute: 20,
      concurrencyGroup: '${{ci.flow_id}}',
      concurrencyCancelInProgress: false,
      failIfVariableInvalid: false,
      maxQueueSize: 10,
    })

    function initFormData(setting: FlowSettings) {
      formData.value.failIfVariableInvalid = setting?.failIfVariableInvalid ?? false
      formData.value.pipelineName = setting?.pipelineName || ''
      formData.value.desc = setting?.desc || ''
      formData.value.runLockType = setting?.runLockType || RunLockType.MULTIPLE
      formData.value.maxConRunningQueueSize = setting?.maxConRunningQueueSize || 40
      formData.value.waitQueueTimeMinute = setting?.waitQueueTimeMinute || 20
      formData.value.concurrencyGroup = setting?.concurrencyGroup
      formData.value.concurrencyCancelInProgress = setting?.concurrencyCancelInProgress || false
    }

    watch(
      flowSetting,
      (newVal) => {
        if (newVal) {
          initFormData(newVal)
        }
      },
      { immediate: true },
    )

    onMounted(() => {
      if (route.query.focusName) {
        nextTick(() => {
          nameInputRef.value?.focus?.()
        })
        router.replace({ ...route, query: { ...route.query, focusName: undefined } })
      }
    })

    function handleChange() {
      updateFlowSetting({
        ...flowSetting.value,
        ...formData.value,
      })
    }

    function commitTextField(
      field: 'pipelineName' | 'desc' | 'concurrencyGroup',
      e: Event,
    ) {
      applyNativeInputValue(formData.value, field, e)
      if (flowSetting.value?.[field] === formData.value[field]) return
      handleChange()
    }

    return () => (
      <Loading loading={loading.value} class={sharedStyles.tabContainer}>
        <div class={styles.basicSettings}>
          <Form formType="vertical" labelWidth={120} model={formData.value}>
            {/* 基础信息 */}
            <div class={styles.section}>
              <div class={styles.sectionTitle}>{t('flow.content.basicInfo')}</div>
              <FormItem
                label={t('flow.content.workflowName')}
                required
                class={hasFieldError('pipelineName') ? sharedStyles.fieldError : ''}
              >
                <Input
                  ref={nameInputRef}
                  v-model={formData.value.pipelineName}
                  placeholder={t('flow.content.workflowNamePlaceholder')}
                  maxlength={128}
                  onChange={handleChange}
                  onBlur={(e: FocusEvent) => commitTextField('pipelineName', e)}
                />
                {hasFieldError('pipelineName') && (
                  <p class={sharedStyles.fieldErrorMessage}>{t('flow.orchestration.fieldRequired')}</p>
                )}
              </FormItem>

              <FormItem label={t('flow.content.description')}>
                <Input
                  v-model={formData.value.desc}
                  type="textarea"
                  rows={3}
                  placeholder={t('flow.content.descriptionPlaceholder')}
                  maxlength={500}
                  onChange={handleChange}
                  onBlur={(e: FocusEvent) => commitTextField('desc', e)}
                />
              </FormItem>
            </div>

            {/* 执行设置 */}
            <div class={styles.section}>
              <div class={styles.sectionTitle}>{t('flow.content.executionSettings')}</div>
              <FormItem label={t('flow.variable.limitPolicy')}>
                <Radio.Group v-model={formData.value.failIfVariableInvalid} onChange={handleChange}>
                  <Radio label={false}>{t('flow.variable.discardOversized')}</Radio>
                  <Radio label={true}>{t('flow.variable.failOversized')}</Radio>
                </Radio.Group>
                <p>{t('flow.variable.limitPolicyTips')}</p>
              </FormItem>
              <FormItem>
                <div class={styles.concurrencySettings}>
                  <div class={styles.concurrencyHeader}>
                    <span class={styles.concurrencyTitle}>
                      {t('flow.content.concurrencySettings')}
                    </span>
                  </div>
                  <Radio.Group
                    v-model={formData.value.runLockType}
                    class={styles.radioGroup}
                    onChange={handleChange}
                  >
                    <Radio label={RunLockType.MULTIPLE} class={styles.radioItem}>
                      {t('flow.content.concurrentExecution')}
                    </Radio>
                    <Radio label={RunLockType.GROUP_LOCK} class={styles.radioItem}>
                      {t('flow.content.groupOnlyOneBuildTaskCanRunAtSameTime')}
                    </Radio>
                  </Radio.Group>
                  {formData.value.runLockType === RunLockType.MULTIPLE && (
                    <div class={styles.subForm}>
                      <FormItem
                        label={t('flow.content.maxConcurrentExecutions')}
                        required
                        class={styles.subFormItem}
                      >
                        <Input
                          v-model={formData.value.maxConRunningQueueSize}
                          type="number"
                          min={1}
                          max={200}
                          placeholder={t('flow.content.maxConcurrentExecutionsPlaceholder')}
                          onChange={handleChange}
                        />
                      </FormItem>
                      <FormItem
                        label={t('flow.content.queueTimeoutTime')}
                        required
                        class={styles.subFormItem}
                      >
                        <div class={styles.timeoutInputWrapper}>
                          <Input
                            v-model={formData.value.waitQueueTimeMinute}
                            type="number"
                            min={1}
                            max={1440}
                            placeholder={t('flow.content.queueTimeoutTimePlaceholder')}
                            onChange={handleChange}
                          />
                          <span class={styles.unit}>{t('flow.content.minutes')}</span>
                        </div>
                      </FormItem>
                    </div>
                  )}
                  {formData.value.runLockType === RunLockType.GROUP_LOCK && (
                    <div class={styles.subForm}>
                      <FormItem
                        label={t('flow.content.groupName')}
                        required
                        class={[styles.subFormItem, hasFieldError('concurrencyGroup') ? sharedStyles.fieldError : '']}
                      >
                        <Input
                          v-model={formData.value.concurrencyGroup}
                          placeholder={t('flow.content.groupNamePlaceholder')}
                          maxlength={128}
                          onChange={handleChange}
                          onBlur={(e: FocusEvent) => commitTextField('concurrencyGroup', e)}
                        />
                        {hasFieldError('concurrencyGroup') && (
                          <p class={sharedStyles.fieldErrorMessage}>{t('flow.orchestration.fieldRequired')}</p>
                        )}
                      </FormItem>
                      <FormItem class={styles.subFormItem}>
                        <Checkbox v-model={formData.value.concurrencyCancelInProgress}>
                          {t('flow.content.stopWhenNewCome')}
                        </Checkbox>
                      </FormItem>
                      {!formData.value.concurrencyCancelInProgress && (
                        <>
                          <FormItem
                            label={t('flow.content.maxQueueSize')}
                            class={styles.subFormItem}
                          >
                            <div class={styles.queueSizeInputWrapper}>
                              <Input
                                v-model={formData.value.maxQueueSize}
                                type="number"
                                min={0}
                                max={200}
                                placeholder={t('flow.content.maxQueueSizePlaceholder')}
                                onChange={handleChange}
                              />
                              <span class={styles.unit}>{t('flow.content.item')}</span>
                            </div>
                          </FormItem>
                          <FormItem
                            label={t('flow.content.maxQueueTime')}
                            class={styles.subFormItem}
                          >
                            <div class={styles.timeoutInputWrapper}>
                              <Input
                                v-model={formData.value.waitQueueTimeMinute}
                                type="number"
                                min={1}
                                max={1440}
                                placeholder={t('flow.content.queueTimeoutTimePlaceholder')}
                                onChange={handleChange}
                              />
                              <span class={styles.unit}>{t('flow.content.minutes')}</span>
                            </div>
                          </FormItem>
                        </>
                      )}
                    </div>
                  )}
                </div>
              </FormItem>
            </div>
          </Form>
        </div>
      </Loading>
    )
  },
})
