<template>
    <div
        :class="['sub-parameter', {
            'sub-parameter-condition': hasOperatorList
        }]"
    >
        <label class="bk-label">
            <span>{{ title }}{{ hasOperatorList ? '' : '：' }}</span>
            <i
                v-if="desc && hasOperatorList"
                class="bk-icon icon-info-circle sub-params-desc-icon"
                v-bk-tooltips.top="{ content: desc, allowHTML: false }"
            />
            <span
                v-if="!disabled && !hasOperatorList"
                class="add-params-btn"
                @click="addParam"
            >
                <i class="devops-icon icon-plus-circle"></i>
                {{ displayAddBtnText }}
            </span>
        </label>
        <div
            v-if="desc && !hasOperatorList"
            class="sub-params-desc"
        >
            {{ desc }}
        </div>
        <div
            class="bk-form-content"
            v-if="parameters.length || hasOperatorList"
        >
            <ul
                v-if="parameters.length"
                v-bkloading="{ isLoading }"
                v-bk-clickoutside="closeValueList"
            >
                <li
                    class="param-input"
                    v-for="(parameter, index) in parameters"
                    :key="parameter.id"
                    v-bk-tooltips="{
                        content: $t('notParamsTip'),
                        disabled: !parameter.disabled,
                        placements: ['left']
                    }"
                >
                    <template v-if="parameter.hasKey">
                        <bk-select
                            class="input-com"
                            :disabled="disabled"
                            :value="parameter.key"
                            searchable
                            :placeholder="keyPlaceholder"
                            @change="(val) => handleChangeKey(val, index)"
                        >
                            <bk-option
                                v-for="option in subParamsKeyList"
                                :key="option.key"
                                :id="option.key"
                                :name="option.key"
                                :disabled="parameters.find(i => i.key === option.key)"
                            />
                        </bk-select>
                    </template>
                    <template v-else>
                        <bk-input
                            v-model="parameter.key"
                            class="input-com param-not-key-input"
                            disabled
                            :title="parameter.key"
                        />
                    </template>
                    <bk-select
                        v-if="hasOperatorList"
                        class="input-operator"
                        :disabled="disabled || parameter.disabled"
                        :clearable="false"
                        :value="parameter.operator"
                        @change="(val) => handleChangeOperator(val, index)"
                    >
                        <bk-option
                            v-for="option in operatorList"
                            :key="option.id"
                            :id="option.id"
                            :name="option.name"
                            :disabled="option.id === inOperator && !supportInOperator(parameter)"
                        />
                    </bk-select>
                    <span
                        v-else
                        class="input-seg"
                    >
                        =
                    </span>
                    <bk-select
                        v-if="isInOperator(parameter)"
                        v-model="parameter.value"
                        class="input-com"
                        :disabled="disabled || parameter.disabled"
                        :multiple="true"
                        :placeholder="valueSelectPlaceholder"
                        @change="(val) => handleChangeValue(val, index)"
                    >
                        <bk-option
                            v-for="option in getValueOptions(parameter)"
                            :key="option.id"
                            :id="option.id"
                            :name="option.name"
                        />
                    </bk-select>
                    <section
                        v-else-if="isSelectValueParam(parameter)"
                        class="input-com parameter-select"
                    >
                        <bk-input
                            :value="formatSelectDisplay(parameter)"
                            :disabled="disabled || parameter.disabled"
                            :placeholder="valueSelectPlaceholder"
                            :title="formatSelectDisplay(parameter)"
                            @change="(val) => handleSelectInput(val, index)"
                            @focus="openValueList(index)"
                        />
                        <ul
                            v-if="openValueListIndex === index && getValueOptions(parameter).length"
                            class="parameter-list"
                        >
                            <li
                                v-for="option in getValueOptions(parameter)"
                                :key="option.id"
                                :class="{ 'is-active': isValueOptionActive(option.id, parameter) }"
                                @click="chooseValueOption(option, index)"
                            >
                                {{ option.name }}
                            </li>
                        </ul>
                    </section>
                    <bk-input
                        v-else
                        v-model="parameter.value"
                        :type="getInputType(parameter.type)"
                        :precision="0"
                        :class="['input-com', {
                            'param-not-key-input': parameter.disabled
                        }]"
                        :disabled="disabled || parameter.disabled"
                        :title="parameter.value"
                        :placeholder="valueInputPlaceholder"
                        @change="(val) => handleChangeValue(val, index)"
                    />
                    <i
                        v-if="!disabled"
                        class="bk-icon icon-minus-circle minus-btn"
                        @click="cutParam(index)"
                    />
                </li>
            </ul>
            <span
                v-if="!disabled && hasOperatorList"
                class="add-params-btn condition-add-btn"
                @click="addParam"
            >
                <i class="devops-icon icon-plus-circle"></i>
                {{ displayAddBtnText }}
            </span>
        </div>
    </div>
</template>

<script>
    import { isObject } from '@/utils/util'
    import { mapState } from 'vuex'
    import mixins from '../mixins'

    const DEFAULT_OPERATOR = '=='
    const IN_OPERATOR = 'IN'

    export default {
        name: 'sub-parameter',
        mixins: [mixins],
        props: {
            title: String,
            desc: String,
            param: Object,
            addBtnText: String,
            operatorList: {
                type: Array,
                default: () => []
            }
        },
        data () {
            return {
                isLoading: false,
                parameters: [],
                subParamsKeyList: [],
                pipelineRequiredParams: {},
                paramIdCounter: 0,
                openValueListIndex: -1
            }
        },
        computed: {
            ...mapState('atom', [
                'pipelineInfo',
                'pipeline',
                'template'
            ]),
            paramValues () {
                const { atomValue = {}, $route: { params = {} } } = this
                const isTemplate = Object.prototype.hasOwnProperty.call(params, 'templateId')
                return {
                    bkPoolType: this?.container?.dispatchType?.buildType,
                    pipelineId: isTemplate ? params.templateId : '',
                    templateVersion: isTemplate ? this.template?.currentVersion?.version : '',
                    version: this.pipelineInfo?.version,
                    isTemplate,
                    ...params,
                    ...atomValue
                }
            },
            typeMap () {
                const map = new Map()
                this.subParamsKeyList.forEach(item => {
                    map.set(item.key, {
                        type: item.type,
                        valueType: item.valueType,
                        defaultValue: item.value,
                        options: item.options || item.list || item.valueList || [],
                        valueMultiple: item.valueMultiple || String(item.type || '').toUpperCase() === 'MULTIPLE'
                    })
                })
                return map
            },
            container () {
                return this.pipeline?.stages[0]?.containers[0] || {}
            },
            hasOperatorList () {
                return this.operatorList.length > 0
            },
            inOperator () {
                return IN_OPERATOR
            },
            displayAddBtnText () {
                return this.addBtnText || this.$t('addParam')
            },
            keyPlaceholder () {
                return this.hasOperatorList ? this.$t('editPage.selectParamTips') : ''
            },
            valueInputPlaceholder () {
                return this.hasOperatorList ? this.$t('editPage.paramValueTips') : ''
            },
            valueSelectPlaceholder () {
                return this.hasOperatorList ? this.$t('editPage.selectParamValueTips') : this.$t('selectTips')
            },
            requiredParams () {
                const requiredParamList = this.container?.params?.filter(item => !item.constant && item.required) || []
                return requiredParamList.reduce((acc, current) => {
                    acc[current.id] = isObject(current.defaultValue) ? '' : current.defaultValue
                    acc[`variables.${current.id}`] = isObject(current.defaultValue) ? '' : current.defaultValue
                    if (isObject(current.defaultValue)) {
                        Object.keys(current.defaultValue).forEach(key => {
                            acc[`${current.id}.${key}`] = current.defaultValue[key]
                            acc[`variables.${current.id}.${key}`] = current.defaultValue[key]
                        })
                    }
                    return acc
                }, {})
            }
        },

        watch: {
            value: {
                handler (newVal, oldVal) {
                    if (newVal !== oldVal) {
                        this.$nextTick(() => {
                            this.initData()
                        })
                    }
                },
                deep: true
            },
            paramValues: {
                handler (value, oldValue) {
                    this.pipelineRequiredParams.subBranch = typeof value.subBranch === 'string' && this.getValidaVar(value.subBranch)
                        ? this.requiredParams[value.subBranch.extractBkVar()]
                        : value.subBranch
                    if (oldValue !== undefined && ((value?.subPip !== oldValue?.subPip) || (value?.subBranch !== oldValue?.subBranch))) {
                        this.atomValue[this.name] = []
                        this.getParametersList()
                        this.initData()
                    }
                },
                deep: true,
                immediate: true
            },
            subParamsKeyList (newVal) {
                if (newVal) {
                    this.$nextTick(() => {
                        this.initData()
                    })
                }
            }
        },
        created () {
            this.getParametersList()
            this.initData()
        },
        methods: {
            initData () {
                let values = this.atomValue[this.name] || this.value || []
                if (!Array.isArray(values)) values = JSON.parse(values)

                this.parameters = values.map((i, index) => {
                    const type = this.typeMap.get(i.key)?.type
                    const condition = this.parseConditionValue(i.value, i.operator)
                    // 如果 key 为空，说明是新增的参数，hasKey 应该为 true（可选择状态）
                    // 如果 key 不为空但在 typeMap 中找不到，说明是无效的 key，hasKey 为 false（禁用状态）
                    const hasKey = !i.key || !!type
                    const id = i.id || `param_${i.key || 'empty'}_${index}`
                    return {
                        ...i,
                        id,
                        type: type || i.key || 'text',
                        operator: condition.operator,
                        value: this.normalizeValue(condition.value, {
                            operator: condition.operator,
                            key: i.key,
                            type
                        }),
                        hasKey,
                        disabled: !type && !!i.key
                    }
                })
                // 历史脏数据：MULTIPLE 以数组落在 store 时，打开即 join 写回，避免 UI/提交不一致
                // 等 typeMap 就绪后再同步，防止未识别 MULTIPLE 时截断数组丢值
                const needSync = !this.hasOperatorList
                    && this.subParamsKeyList.length > 0
                    && values.some(i => Array.isArray(i.value))
                if (needSync) {
                    this.$nextTick(() => {
                        this.updateParameters()
                    })
                }
            },
            addParam () {
                this.parameters.push({
                    id: `param_new_${this.paramIdCounter++}`,
                    key: '',
                    operator: DEFAULT_OPERATOR,
                    value: '',
                    hasKey: true
                })
            },
            cutParam (index) {
                this.parameters.splice(index, 1)
                this.closeValueList()
                this.updateParameters()
            },

            handleChangeKey (key, index) {
                this.parameters[index].key = isObject(key) ? JSON.stringify(key) : key
                const info = this.typeMap.get(key)
                const { type, defaultValue } = info || {}
                this.parameters[index].type = type || 'text'
                if (defaultValue !== undefined && defaultValue !== null && defaultValue !== '') {
                    this.parameters[index].value = this.normalizeValue(defaultValue, {
                        operator: this.parameters[index].operator,
                        key,
                        type
                    })
                } else {
                    this.parameters[index].value = this.isMultipleType(key, type) ? [] : ''
                }
                if (this.isInOperator(this.parameters[index]) && !this.supportInOperator(this.parameters[index])) {
                    this.parameters[index].operator = DEFAULT_OPERATOR
                }
                this.updateParameters()
            },

            handleChangeOperator (operator, index) {
                this.parameters[index].operator = operator || DEFAULT_OPERATOR
                this.parameters[index].value = this.normalizeValue(
                    this.parameters[index].value,
                    {
                        operator: this.parameters[index].operator,
                        key: this.parameters[index].key,
                        type: this.parameters[index].type
                    }
                )
                this.updateParameters()
            },

            handleChangeValue (val, index) {
                this.parameters[index].value = val
                this.updateParameters()
            },

            updateParameters () {
                const res = this.parameters.map((parameter) => {
                    const key = parameter.key
                    let value = parameter.value
                    // 定时启动参数 MULTIPLE：数组统一 join 为逗号串，保证 store / YAML / 提交一致
                    // condition 的 IN 运算符仍保留数组
                    if (Array.isArray(value)) {
                        value = (!this.hasOperatorList || this.isMultipleParam(parameter))
                            ? value.join(',')
                            : value
                    } else if (isObject(value)) {
                        value = JSON.stringify(value)
                    }
                    if (this.hasOperatorList) {
                        return {
                            key,
                            operator: parameter.operator || DEFAULT_OPERATOR,
                            value,
                            id: parameter.id
                        }
                    }
                    return { key, value, id: parameter.id }
                })
                this.handleChange(this.name, String(JSON.stringify(res)))
            },

            getParametersList () {
                if (this.param?.paramType === 'list' && Array.isArray(this.param.list)) {
                    this.subParamsKeyList = this.param.list
                    return
                }
                let [url] = this.generateReqUrl(this.param.url, this.paramValues)

                if (!url) return

                const urlQuery = this.param.urlQuery || {}
                Object.keys(urlQuery).forEach((key, index) => {
                    const value = typeof this.paramValues[key] === 'undefined'
                        ? urlQuery[key]
                        : this.pipelineRequiredParams[key] ?? this.paramValues[key]
                    url += `${index <= 0 ? '?' : '&'}${encodeURIComponent(key)}=${encodeURIComponent(value)}`
                })
                const pipelineInfoQuery = this.param.pipelineInfoQuery || {}
                this.pipelineInfo && Object.keys(pipelineInfoQuery).forEach(key => {
                    const value = typeof this.pipelineInfo[key] === 'undefined' ? pipelineInfoQuery[key] : this.pipelineInfo[key]
                    Object.keys(urlQuery).length ? url += `&${key}=${value}` : url += `?${key}=${value}`
                })
                this.isLoading = true
                this.$ajax.get(url).then((res) => {
                    this.subParamsKeyList = res.data?.properties || res.data || []
                }).catch(e => {
                    this.$bkMessage({
                        message: this.$createElement('li', {
                            class: 'sub-pipeline-check-error-list',
                            domProps: {
                                innerHTML: e.message
                            }
                        }),
                        theme: 'error',
                        ellipsisLine: 20
                    })
                }).finally(() => (this.isLoading = false))
            },
            getInputType (type) {
                const typeMap = {
                    textarea: 'textarea',
                    long: 'text',
                    input: 'text'
                }

                return typeMap[type] || 'text'
            },

            parseConditionValue (rawValue, operator) {
                if (!this.hasOperatorList) {
                    return {
                        operator: operator || DEFAULT_OPERATOR,
                        value: rawValue
                    }
                }

                try {
                    const condition = typeof rawValue === 'string' ? JSON.parse(rawValue) : rawValue
                    if (isObject(condition) && condition.operator) {
                        return {
                            operator: this.normalizeOperator(condition.operator),
                            value: condition.value ?? ''
                        }
                    }
                } catch (error) {
                    // 兼容旧版 displayCondition: { key: value }
                }

                return {
                    operator: this.normalizeOperator(operator),
                    value: rawValue
                }
            },

            normalizeOperator (operator) {
                const operatorMap = {
                    STARTWITH: 'STARTS_WITH',
                    ENDWITH: 'ENDS_WITH'
                }
                const value = String(operator || DEFAULT_OPERATOR).trim().toUpperCase()
                return operatorMap[value] || value
            },

            normalizeValue (value, { operator, key, type } = {}) {
                const isMultiSelect = operator === IN_OPERATOR || this.isMultipleType(key, type)
                if (isMultiSelect) {
                    if (Array.isArray(value)) {
                        return value
                    }
                    // 启动参数 MULTIPLE 的变量整串保留，避免 ${{ variables.xxx }} 被按逗号拆开
                    if (!this.hasOperatorList && typeof value === 'string' && this.isVariableValue(value)) {
                        return value
                    }
                    if (typeof value === 'string' && value) {
                        return value.split(',').filter(item => item !== '')
                    }
                    return value ? [value] : []
                }
                if (Array.isArray(value)) {
                    // typeMap 未就绪时保留数组，避免先截断再写回导致丢值
                    if (key && !this.typeMap.has(key)) {
                        return value
                    }
                    return value[0] || ''
                }
                return isObject(value) ? JSON.stringify(value) : value
            },

            isMultipleType (key, type) {
                const info = this.typeMap.get(key)
                const resolvedType = String(info?.type || type || '').toUpperCase()
                return !!(info?.valueMultiple || resolvedType === 'MULTIPLE')
            },

            isMultipleParam (parameter) {
                return !this.hasOperatorList && this.isMultipleType(parameter.key, parameter.type)
            },

            isEnumParam (parameter) {
                const info = this.typeMap.get(parameter.key)
                const type = String(info?.type || parameter.type || '').toUpperCase()
                return type === 'ENUM' || (info?.valueType === 'select' && !this.isMultipleType(parameter.key, parameter.type))
            },

            isSelectValueParam (parameter) {
                return !this.hasOperatorList
                    && this.getValueOptions(parameter).length > 0
                    && (this.isMultipleParam(parameter) || this.isEnumParam(parameter))
            },

            isVariableValue (value) {
                if (typeof value !== 'string' || !value) return false
                return value.includes('${')
            },

            formatSelectDisplay (parameter) {
                return Array.isArray(parameter.value) ? parameter.value.join(',') : (parameter.value || '')
            },

            openValueList (index) {
                if (this.disabled || this.parameters[index]?.disabled) return
                this.openValueListIndex = index
            },

            closeValueList () {
                this.openValueListIndex = -1
            },

            handleSelectInput (val, index) {
                const parameter = this.parameters[index]
                if (this.isMultipleParam(parameter)) {
                    if (!val) {
                        parameter.value = []
                    } else if (this.isVariableValue(val)) {
                        parameter.value = val
                    } else {
                        parameter.value = String(val).split(',').filter(item => item !== '')
                    }
                } else {
                    parameter.value = val
                }
                this.updateParameters()
            },

            chooseValueOption (option, index) {
                const parameter = this.parameters[index]
                if (this.isMultipleParam(parameter)) {
                    const current = Array.isArray(parameter.value) ? [...parameter.value] : []
                    const optionIndex = current.findIndex(item => item === option.id)
                    if (optionIndex > -1) current.splice(optionIndex, 1)
                    else current.push(option.id)
                    parameter.value = current
                } else {
                    parameter.value = option.id
                    this.closeValueList()
                }
                this.updateParameters()
            },

            isValueOptionActive (id, parameter) {
                if (Array.isArray(parameter.value)) {
                    return parameter.value.includes(id)
                }
                return parameter.value === id
            },

            isInOperator (parameter) {
                return this.hasOperatorList && parameter.operator === IN_OPERATOR
            },

            supportInOperator (parameter) {
                return this.getValueOptions(parameter).length > 0
            },

            getValueOptions (parameter) {
                const options = this.typeMap.get(parameter.key)?.options || []
                return options.map(option => ({
                    id: option.id || option.key || option.value,
                    name: option.name || option.value || option.key || option.id
                })).filter(option => option.id)
            }
        }
    }
</script>

<style lang="scss" scoped>
    .sub-parameter {
        display: grid;
    }
    .sub-params-desc {
        display: inline-flex;
        color: #979BA5;
    }
    .sub-params-desc-icon {
        margin-left: 6px;
        color: #979BA5;
        font-size: 16px;
        cursor: pointer;
    }
    .add-params-btn {
        color: #3A84FF;
        cursor: pointer;
        display: inline-flex;
        align-items: center;

        .devops-icon {
            margin-right: 6px;
            font-size: 16px;
        }
    }
    .param-input {
        margin-bottom: 10px;
        display: flex;
        align-items: center;
      
        .input-com {
            flex: 1;
        }
        .input-seg {
            flex-basis: 20px;
            text-align: center;
        }
        .input-operator {
            flex-basis: 96px;
            margin: 0 6px;
        }
        .minus-btn {
            font-size: 14px;
            margin-left: 5px;
            cursor: pointer;
        }
        .parameter-select {
            position: relative;
            .parameter-list {
                position: absolute;
                top: 32px;
                left: 0;
                right: 0;
                padding: 6px 0;
                list-style: none;
                border: 1px solid #dcdee5;
                border-radius: 2px;
                line-height: 32px;
                background: #fff;
                color: #63656e;
                overflow: auto;
                max-height: 216px;
                z-index: 10;
                li {
                    padding: 0 16px;
                    position: relative;
                    cursor: pointer;
                    &:hover {
                        color: #3a84ff;
                        background-color: #eaf3ff;
                    }
                }
                .is-active {
                    color: #3a84ff;
                    background-color: #f4f6fa;
                    &:after {
                        content: '';
                        position: absolute;
                        right: 16px;
                        top: 11px;
                        height: 7px;
                        width: 3px;
                        transform: rotate(45deg);
                        border-bottom: 1px solid #3a84ff;
                        border-right: 1px solid #3a84ff;
                    }
                }
            }
        }
    }
    .sub-parameter-condition {
        .bk-label {
            display: inline-flex;
            align-items: center;
            margin-bottom: 8px;
            line-height: 20px;
        }

        .bk-form-content {
            padding: 12px 16px;
            background: #F5F7FA;
        }

        ul {
            padding: 0;
            margin: 0;
        }

        .param-input {
            margin-bottom: 12px;
            gap: 0;

            &:last-child {
                margin-bottom: 0;
            }

            .input-com {
                flex: 1 1 0;
                min-width: 0;
            }

            .input-operator {
                flex: 0 0 88px;
                margin: 0;
            }

            .minus-btn {
                margin-left: 8px;
            }
        }

        .condition-add-btn {
            display: flex;
            width: fit-content;
            margin-top: 8px;
        }
    }
</style>

<style lang="scss">
    @import '@/scss/conf';
    .param-not-key-input {
        .bk-form-input {
            text-decoration: line-through !important;
        }
    }
    .sub-pipeline-check-error-list {
        a {
            color: $primaryColor;
            text-align: right;
        }
    }
</style>
