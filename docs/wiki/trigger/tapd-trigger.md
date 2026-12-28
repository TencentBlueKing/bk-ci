# TAPD 事件触发

当 TAPD 项目中的**需求（Story）或缺陷（Bug）**被创建、更新、流转状态、关联或评论时，自动启动流水线。

- 入口：**流水线编辑 → 触发器 → 新增「TAPD 事件触发」**
- 可视化配置与 PAC YAML `on`（`type: tapd`）双向同步
- **使用前需先安装 TAPD 应用**（触发器配置面板顶部有安装链接），否则 TAPD 事件不会推送到蓝盾
- TAPD 触发不依赖代码库，按 **TAPD 项目 ID（workspace ID）** 关联；项目 ID 通过下拉选择，选项为当前用户参与且应用已授权或已安装的 TAPD 项目

## 能力概览

一个触发器只监听**一个 TAPD 项目的一种工单类型**。

| 事件类型 | PAC 关键字 | 典型场景 |
|----------|-----------|----------|
| 需求（Story） | `story` | 需求流转到「待测试」时自动部署测试环境 |
| 缺陷（Bug） | `bug` | 新建缺陷时自动拉取日志、通知负责人 |

---

## 配置触发器

### 字段说明

| 字段 | 说明 | 示例 |
|------|------|------|
| TAPD 项目 ID | **必填**。下拉选择当前用户可见且应用已授权/已安装的 TAPD 项目；显示项目名，保存 workspace ID | `20001234` |
| 事件类型 | 需求（STORY）/ 缺陷（BUG） | — |
| 监听的事件来源 | `api` / `web` / `auto_task`（自动化任务）。默认全选；**PAC 不支持此项，等价于不限制** | — |
| 监听的动作 | 见下方 [动作取值](#动作取值)。默认 `create,update,delete` | — |
| 监听以下优先级 | 多个用英文逗号分隔，按工单优先级**精确匹配**。留空 = 不限制 | `High,Urgent` |
| 包含 / 排除以下操作人 | 按触发本次事件的 TAPD 用户过滤 | — |
| 包含 / 排除以下标签 | 多个用英文逗号分隔，按完整标签名精确匹配，不支持通配符 | `前端,release-1.0` |
| 包含 / 排除以下处理人 | 按工单的全部当前处理人匹配，可配置多个账号 | `alice,bob` |
| 监听的状态 | 输入框，多个中文状态名用英文逗号分隔，按工单当前状态**精确匹配**。留空 = 监听所有状态 | `实现中,已实现` |
| 排除的状态 | 输入框，多个中文状态名用英文逗号分隔，命中时**不触发**流水线。留空 = 不限制 | `已拒绝` |

- 包含 / 排除类规则留空 = 不限制，**排除优先于包含**。
- 标签和处理人均区分大小写，排除优先。任一值命中排除条件就不触发；配置了包含条件时，至少要命中其中一项。
- 人员、标签、优先级都支持 `${{ variables.xxx }}` 引用流水线变量；需要监听公共账号时，可把账号定义成流水线变量再引用。状态值同样支持变量引用。
- 状态值由用户手动填写**中文状态名**，多个用英文逗号分隔（如 `实现中,已实现`），与 TAPD 项目工作流里的中文状态名精确匹配；界面不再提供状态下拉，也不依赖 TAPD 状态列表接口。
- 界面、模型、HTTP 事件订阅与 PAC YAML 统一使用**中文状态名**。TAPD WebHook 推送的是英文状态 key，后台在事件入口按「项目 + 事件类型」读取本地缓存的状态映射，完成一一映射后再匹配；事件携带缓存中没有的状态 key 时（如工作流新增状态）会自动绕过缓存重新拉取并覆盖。若映射不到中文名或 TAPD 接口不可用，会记录「TAPD状态映射失败」并判定**不触发**。
- 状态条件对**所有 TAPD 事件**生效，不限于 `status_change` 动作。

### 动作取值

| 动作 | 值 | 需求 | 缺陷 |
|------|----|:----:|:----:|
| 创建 | `create` | ✅ | ✅ |
| 更新 | `update` | ✅ | ✅ |
| 删除 | `delete` | ✅ | ✅ |
| 状态变更 | `status_change` | ✅ | ✅ |
| 添加评论 | `add_comment` | ✅ | ✅ |
| 更新评论 | `update_comment` | ✅ | ✅ |
| 删除评论 | `delete_comment` | ✅ | ✅ |
| 关联缺陷 / 取消关联缺陷 | `bug_link` / `bug_unlink` | ✅ | — |
| 关联需求 / 取消关联需求 | `story_link` / `story_unlink` | ✅ | — |

---

## 输出变量

触发成功后，可在流水线中通过 `${{ ci.* }}` 引用本次事件信息。

| 变量 | 说明 |
|------|------|
| `${{ ci.event }}` | 工单类型：`story` / `bug` |
| `${{ ci.action }}` | 动作，取值见 [动作取值](#动作取值) |
| `${{ ci.actor }}` | 触发人 |
| `${{ ci.event_from }}` | 事件来源：`api` / `web` / `auto_task` |
| `${{ ci.event_id }}` | TAPD 事件 ID |
| `${{ ci.event_url }}` | 工单详情页地址 |
| `${{ ci.tapd_workspace_id }}` | TAPD 项目 ID |
| `${{ ci.tapd_id }}` | 工单 ID |
| `${{ ci.tapd_title }}` | 工单标题 |
| `${{ ci.tapd_parent_id }}` | 父需求 ID |
| `${{ ci.tapd_priority }}` | 优先级 |
| `${{ ci.tapd_owner }}` | 工单处理人，多个处理人以分号分隔，如 `alice;bob`。触发操作人请用 `ci.actor` |
| `${{ ci.tapd_status }}` | 当前中文状态名，如 `实现中` |
| `${{ ci.tapd_status_id }}` | TAPD 原始状态 ID，如 `developing` 或 `status_1` |
| `${{ ci.tapd_workitem_type_id }}` | 需求类别 ID，如 `123456`。缺陷事件中为空 |
| `${{ ci.tapd_link_type }}` | 关联对象类型：`story` / `bug`，仅关联 / 取消关联动作有值 |
| `${{ ci.tapd_link_id }}` | 关联对象 ID，仅关联 / 取消关联动作有值 |
| `${{ ci.repo_alias_name }}` | TAPD 项目名称 |
| `${{ ci.build_msg }}` | 构建信息，格式为 `[动作 工单类型] 标题`，如 `[create story] 登录页改版` |

例如，工单处理人为 `alice;bob`，包含条件只配置了 `bob` 时，处理人过滤通过，`ci.tapd_owner` 仍返回 `alice;bob`。
状态变更时，两个状态变量都取变更后的值。事件未携带状态时，两个状态变量均为空字符串。

变量取值不改变触发条件：`states` 和 `states-ignore` 仍填写中文状态名。事件携带的状态编码映射失败时，流水线仍不会触发。

---

## PAC YAML 配置

PAC v3.0 中，每个 TAPD 项目对应 `on` 列表里的一项，用 `type: tapd` 标识，`workspace-id` 填 TAPD 项目 ID，`story`、`bug` 与 `workspace-id` 平级。

> **`type: tapd` 必须写**。省略 `type` 时一律按 `git` 解析，`story`、`bug` 会被忽略。

| 字段 | 对应可视化字段 |
|------|----------------|
| `action` | 监听的动作 |
| `users` / `users-ignore` | 包含 / 排除以下操作人 |
| `owners` / `owners-ignore` | 包含 / 排除以下处理人 |
| `labels` / `labels-ignore` | 包含 / 排除以下标签 |
| `states` / `states-ignore` | 监听的状态 / 排除的状态（**中文状态名**） |
| `priorities` | 监听以下优先级 |

> - **省略 `action` = 监听全部动作**，与可视化新建时的默认值（`create,update,delete`）不同，建议显式写出。
> - `states` / `states-ignore` 的值为中文状态名，与界面输入框填写的值一致（界面用英文逗号分隔，YAML 用数组）；省略 = 不限制，两者同时配置时 `states-ignore` 优先。
> - PAC 不支持「监听的事件来源」，所有来源的事件都会参与匹配。
> - 同一个 `workspace-id` 下 `story`、`bug` **各只能配置一个**。可视化里同一项目配了多个需求触发器时，转成 YAML 只会保留最后一个。

### 需求和缺陷

```yaml
on:
  - type: tapd
    workspace-id: "20001234"
    story:
      action:
        - create
        - status_change
      owners:
        - zhangsan
      labels:
        - 前端
      states:
        - 实现中
        - 已实现
      states-ignore:
        - 已拒绝
      priorities:
        - High
    bug:
      action:
        - create
      states:
        - 新
      states-ignore:
        - 已关闭
      users-ignore:
        - robot
```

### 多个 TAPD 项目

```yaml
on:
  - type: tapd
    workspace-id: "20001234"
    story:
      action:
        - create
  - type: tapd
    workspace-id: "20005678"
    bug:
      action:
        - create
        - update
```

### 与其他触发并列

```yaml
on:
  - manual: enabled
  - type: git
    repo-name: group/repo
    push:
      branches:
        - master
  - type: tapd
    workspace-id: "20001234"
    story:
      action:
        - status_change
      states:
        - 已实现
```

---

## 插件表单国际化

插件表单 `T_ATOM.PROPS` 中的描述文案以**中文**为默认值；`zh_CN`、`en_US`、`ja_JP` 三语翻译由初始化 SQL
`support-files/sql/5001_init_dml/5001_ci_project-init_dml_mysql.sql` 中的 `T_I18N_MESSAGE`
（`MODULE_CODE = 'STORE'`）提供，键形如 `ATOM.codeTapdWebHookTrigger.1.0.0.input.<字段>.<属性>`。

新增或调整表单字段时需同步维护两处：① `T_ATOM.PROPS` 的中文默认文案；② 三语 `T_I18N_MESSAGE` 行。
部署到已有环境后需刷新插件表单缓存（`AtomPropsCacheManager` / `STORE_ATOM_TASK_JSON_KEY`），否则页面仍显示旧文案。

---

## 常见问题

**Q：配了触发器却没有启动？**
进入**流水线详情 → 触发事件**标签页，查看对应事件的未匹配原因。常见原因：没有安装 TAPD 应用；TAPD 项目 ID 填错；动作、事件来源、优先级、标签、处理人或状态没有命中；操作人、处理人或状态被排除；TAPD 状态中英文映射失败；流水线被锁定。

**Q：修改了需求状态，为什么 `update` 没触发？**
状态流转在 TAPD 中是独立的 `status_change` 动作，需要监听状态变更时请勾选「状态变更」。

**Q：状态应该填英文还是中文？**
一律填**中文状态名**（与界面输入框、Code 方式 YAML 展示的值一致）。TAPD WebHook 的英文状态 key 由后台通过本地缓存的状态映射转换为中文后再与配置比较，无需在配置里写英文。

**Q：状态怎么填多个？填了却不匹配？**
在输入框里用英文逗号分隔多个中文状态名（如 `实现中,已实现`），逗号前后的空格会被自动忽略。请确认项目已安装/授权 TAPD 应用、事件类型选择正确，且填写的状态名与 TAPD 项目工作流中的中文状态名完全一致；状态值支持 `${{ variables.xxx }}` 引用流水线变量。

**Q：刚在 TAPD 调整了工作流状态，多久生效？**
状态映射有两级本地缓存：Webhook 侧缓存 10 分钟，repository 服务侧缓存 1 小时；授权校验仍每次实时执行。工作流**新增**状态的状态 key 在事件到达时会自动强制刷新缓存，可立即生效；仅改名或删除状态时最多需等待两级缓存过期。查询失败或空结果不会写入缓存，TAPD 恢复后下一次请求即可拿到正确映射。

**Q：优先级填了「高」却匹配不上？**
优先级按 TAPD 推送的优先级取值精确匹配，请以 TAPD 项目中配置的优先级名称为准（区分大小写和中英文）。

**Q：通过 OpenAPI 或自动化任务改的工单能触发吗？**
可以。可视化中「监听的事件来源」默认包含 `api`、`web`、`auto_task`；只想响应页面操作时只勾选 `web`。PAC 不支持该项，所有来源都会触发。
