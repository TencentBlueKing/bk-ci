---
version: alpha
name: BK-CI Frontend
description: 蓝鲸持续集成平台前端视觉规范，信息密集的精密工程控制台，以蓝鲸组件库为基础。
omitted:
  - section: motion
    reason: "动效与交互状态（悬停、按下、过渡）交由 bk-magic-vue / bkui-vue 组件库处理，不另定义"
colors:
  primary: "#3a84ff"
  success: "#2dcb56"
  warning: "#ff9c01"
  error: "#ea3636"
  text:
    title: "#313238"
    body: "#63656e"
    secondary: "#979ba5"
    disabled: "#c4c6cc"
  border: "#dcdee5"
  surface: "#ffffff"
  background: "#f5f7fa"
  header: "#191929"
typography:
  headline-md:
    fontFamily: Helvetica Neue, Arial, PingFang SC, Hiragino Sans GB, Microsoft Yahei, WenQuanYi Micro Hei, sans-serif
    fontSize: 20px
    fontWeight: 700
    lineHeight: 28px
  title-md:
    fontFamily: Helvetica Neue, Arial, PingFang SC, Hiragino Sans GB, Microsoft Yahei, WenQuanYi Micro Hei, sans-serif
    fontSize: 16px
    fontWeight: 700
    lineHeight: 24px
  body-md:
    fontFamily: Helvetica Neue, Arial, PingFang SC, Hiragino Sans GB, Microsoft Yahei, WenQuanYi Micro Hei, sans-serif
    fontSize: 14px
    fontWeight: 400
    lineHeight: 22px
  body-sm:
    fontFamily: Helvetica Neue, Arial, PingFang SC, Hiragino Sans GB, Microsoft Yahei, WenQuanYi Micro Hei, sans-serif
    fontSize: 12px
    fontWeight: 400
    lineHeight: 20px
  code:
    fontFamily: Consolas, Monaco, monospace
    fontSize: 12px
    fontWeight: 400
    lineHeight: 20px
rounded:
  sm: 2px
  md: 4px
  full: 9999px
spacing:
  xs: 4px
  sm: 8px
  md: 12px
  lg: 16px
  xl: 20px
  xxl: 24px
  header-height: 50px
  page-min-width: 1280px
components:
  button-primary:
    backgroundColor: "{colors.primary}"
    textColor: "{colors.surface}"
    rounded: "{rounded.sm}"
    height: 32px
  button-small:
    rounded: "{rounded.sm}"
    height: 26px
  input-default:
    backgroundColor: "{colors.surface}"
    textColor: "{colors.text.body}"
    height: 32px
  dialog:
    backgroundColor: "{colors.surface}"
    rounded: "{rounded.sm}"
  nav-header:
    backgroundColor: "{colors.header}"
    height: "{spacing.header-height}"
---

# BK-CI 前端设计规范

本文件适用于 `src/frontend/**`，按 [Google DESIGN.md 格式](https://github.com/google-labs-code/design.md/blob/main/docs/spec.md) 编写：开头 YAML 是可直接取用的规范取值，正文说明用法。协作流程见 [`AGENTS.md`](./AGENTS.md)，代码写法见 [`STYLE_GUIDE.md`](./STYLE_GUIDE.md)。

## Overview

精密工程控制台。BK-CI 是信息密集的工程控制台：深色顶栏配浅色内容区，页面以表格、表单、日志和流水线编排为主，追求准确、克制、易扫读，而不是营销式的视觉表现。视觉基础是蓝鲸组件库（Vue 2 子工程用 `bk-magic-vue`，Vue 3 子工程用 `bkui-vue`），本文件没有覆盖的情况，以组件库默认样式为准。

## Colors

新代码统一使用 YAML 中的新色板，与 `bkui-vue` 的默认取值一致：

- **主色 `primary` (#3a84ff)**：主按钮、链接、选中态、运行中状态。
- **成功 `success` (#2dcb56)**、**警告 `warning` (#ff9c01)**、**危险 `error` (#ea3636)**：只用于表达状态和危险操作。
- **文字**：标题 #313238、正文 #63656e、辅助 #979ba5、禁用 #c4c6cc。
- **边框与背景**：边框 #dcdee5，内容卡片白色，页面底色 #f5f7fa，导航顶栏 #191929。

仓库里新旧两套色板并存，旧色板主要来自各子工程的 `conf.scss`（如 `devops-pipeline/src/scss/conf.scss`）：

| 用途 | 新色板（新代码） | 旧色板（存量） |
|---|---|---|
| 主色 | #3a84ff | #3c96ff（`$iconPrimaryColor`） |
| 成功 | #2dcb56 | #34d97b |
| 警告 | #ff9c01 | #ffb400、#ff9801 |
| 危险 | #ea3636 | #ff5656 |

流水线执行状态沿用语义色：运行中用主色，成功用 `success`，失败用 `error`，审核或暂停用 `warning`，取消、跳过、未执行用辅助文字色 #979ba5。改旧页面时继续用该页面已有的状态色变量，不在同一页面混用两套。

## Typography

正文字体栈沿用导航壳 `devops-nav/src/assets/scss/index.scss` 中的写法；日志、代码和 YAML 片段使用等宽字体栈 `Consolas, Monaco, monospace`。

字号只用四档：12px（表格辅助信息、标签、日志）、14px（正文、表单、表格，默认）、16px（区块标题、弹窗标题）、20px（页面标题）。标题用粗体，正文不用粗体强调整段内容。

## Layout

导航顶栏高 50px，页面最小宽度 1280px，内容区随视口铺满，不设最大宽度。

新代码的间距按 4/8/12/16/20/24px 取值（见 YAML `spacing`）。旧代码里常见的 5px、10px、15px 保持原样，不为对齐新取值而改动存量页面。

## Elevation & Depth

以边框和背景色分层为主：白色内容卡片放在 #f5f7fa 页面底色上，用 #dcdee5 边框分隔区块，尽量不靠阴影表达层次。浮层（下拉、弹窗、侧滑）的阴影使用组件库默认值。

仓库里没有统一的阴影取值。现状最常见的是 `0 2px 2px 0 rgba(0,0,0,.15)` 和 `0 2px 4px 0 #1919290d`，各占不到 7%，只作参考，不作为规范。

## Shapes

- 2px：按钮、输入框、弹窗等控件。
- 4px：大块容器、卡片。
- 圆形：状态点、头像。

`bkui-vue` 输入框的 3px 圆角沿用组件库默认值，不要覆盖。

## Voice & Content Strategy

界面文案统一走 `locale` 国际化，规则见 [`STYLE_GUIDE.md`](./STYLE_GUIDE.md)。语气简洁、客观；按钮用动词短语说明结果（如「保存」「执行」），错误提示说明失败原因和下一步操作。

## Components

只约定尺寸和颜色，悬停、按下、焦点等状态交给组件库处理。

- **按钮**：默认高 32px，小号 26px，圆角 2px；每个区域只放一个主按钮。
- **输入框、下拉选择**：高 32px，与按钮同高对齐。
- **标签**：用语义色的浅色背景加同色文字，字号 12px。
- **表格**：表头和行高使用组件库默认值，正文 12px 或 14px 与所在页面保持一致。
- **弹窗与侧滑**：标题 16px；表单类、详情类内容优先用侧滑，确认类操作用弹窗。
- **导航顶栏**：背景 #191929，高 50px，只由 `devops-nav` 提供，子应用不重复实现。
- **流水线状态**：状态点和状态文字使用 Colors 一节的执行状态色。

## Do's and Don'ts

- Do：新代码只使用本文件列出的色值、字号、圆角和间距。
- Do：修改旧文件时，继续使用该子工程 `conf.scss` 中已有的变量。
- Don't：不修改 `conf.scss` 等现有变量文件的取值，也不批量替换旧色值。
- Don't：不硬编码本文件以外的色值。
- Don't：不为了视觉统一引入新的组件库或样式依赖。
