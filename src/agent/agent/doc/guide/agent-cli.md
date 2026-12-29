# BK-CI Agent CLI 使用指南

Agent 二进制（`devopsAgent`）内置了完整的服务管理 CLI，替代之前分散的安装脚本。

## 命令总览

```
devopsAgent <command> [options]

服务管理:
  install [<MODE>]          安装并启动 daemon (各平台支持不同模式，见下方说明；省略时使用平台默认)
  uninstall                 停止并卸载 daemon 服务
  start                     启动 daemon (根据安装模式自动选择启动方式)
  stop                      停止 daemon (根据安装模式自动选择停止方式)

维护:
  repair                    停止 → 重新解压 JDK/依赖 → 重启
  reinstall [-y]            完全重装: 保留身份, 从服务端重新下载
  status                    运行状态 + 健康检查 (网络/磁盘，末尾附汇总)

其他:
  version [-f]              打印版本号 (-f 显示完整信息)
  -h, --help                显示帮助
  (无参数)                   直接运行 agent
```

---

## install

注册 daemon 并启动。自动处理 JDK 解压和目录创建。

### 安装模式

所有平台在 `install` 后可选写模式名（子命令式）选择安装模式。省略时使用平台默认模式。

| 平台 | 可选模式 | 默认 | 说明 |
|------|---------|------|------|
| **Linux** | `service` / `user` / `direct` | root: `service`; 非 root: `direct` | `service` = 系统级 systemd; `user` = 用户级 systemd; `direct` = 直接启动 |
| **macOS** | `login` / `background` | `login` | `login` = 直接启动, 需登录桌面; `background` = launchd 无头模式 |
| **Windows** | `service` / `task` / `session` | `service` | `service` 为 Windows 服务，`task` 为当前用户的登录计划任务，`session` 兼容已有桌面会话服务 |

### 重复执行与模式切换

切换模式前请先结束构建，无需手动 `uninstall`。Windows 切换到 `task` 时会先检查并注册新任务，详见 [Windows 平台指南](platform-windows.md#task-模式)。

```bash
# 首次安装（root 默认 service 模式）
sudo ./devopsAgent install

# 重复执行：自动卸载旧安装 → 重新安装
sudo ./devopsAgent install

# 切换模式：自动卸载旧模式 → 安装新模式
./devopsAgent install user
```

### Linux 示例

```bash
# root 用户 — 默认安装为系统级 systemd 服务
sudo ./devopsAgent install

# 非 root 用户 — 默认直接启动
./devopsAgent install
./devopsAgent install direct   # 同上

# 非 root 用户 — 用户级 systemd (注销后仍运行)
./devopsAgent install user
# 自动尝试 loginctl enable-linger，失败会打印手动命令
```

### macOS 示例

```bash
# 默认 login 模式（需用户登录桌面；login 为 macOS 默认，等价于仅执行 install）
./devopsAgent install

# 无头模式（SSH/无桌面环境可用）
./devopsAgent install background
```

### Windows 示例

```powershell
# 默认服务模式
.\devopsAgent.exe install

# 桌面构建，在目标用户下注册登录计划任务
.\devopsAgent.exe install task

# 兼容已有 Session 服务
.\devopsAgent.exe install session
.\devopsAgent.exe install session --auto-logon builduser P@ssw0rd
```

---

## uninstall

停止服务、移除服务注册、清理残留进程和 `.install_type` 标记。

```bash
./devopsAgent uninstall            # Linux/macOS
.\devopsAgent.exe uninstall        # Windows (管理员)
```

---

## start / stop

根据 `.install_type` 标记自动选择对应的启停方式。

```bash
./devopsAgent start
./devopsAgent stop
```

各平台行为：

| 安装模式 | start | stop |
|---------|-------|------|
| Linux `SERVICE` | `systemctl start` | `systemctl stop` |
| Linux `USER` | `systemctl --user start` | `systemctl --user stop` |
| Linux `DIRECT` | 直接启动 daemon | 通过 PID 文件杀进程 |
| macOS `LOGIN` | 直接启动 daemon | 通过 PID 文件杀进程 |
| macOS `BACKGROUND` | `launchctl bootstrap` + `kickstart` | `launchctl bootout` |
| Windows `SERVICE` / `SESSION` | `sc.exe start` | `sc.exe stop` |
| Windows `TASK` | `schtasks /run` | `schtasks /end` |

---

## Session 模式 (Windows)

当 daemon 以 Windows 服务运行时，默认在 Session 0（无桌面访问）。Session 模式让 agent 及其构建进程能访问用户桌面。

通过 `install session` 配置：

```powershell
# 基本模式：依赖当前已登录用户的 Session
.\devopsAgent.exe install session

# 带自动登录：注销/重启后自动恢复用户会话
.\devopsAgent.exe install session --auto-logon builduser P@ssw0rd
```

| 参数 | 说明 |
|------|------|
| `--auto-logon USER PASSWORD` | 配置 Windows 自动登录，注销/重启后自动恢复用户会话。用户名支持 `DOMAIN\user` 或 `user@domain`，安装前会验证凭据 |

### 行为对比

| 场景 | 无 `--auto-logon` | 有 `--auto-logon` |
|------|-------------------|-------------------|
| 当前有用户登录 | daemon 通过 WTS API 在用户 Session 中启动 agent | 同左 |
| 用户注销 | Agent 被终止，daemon 等待用户重新登录后恢复 | Windows 自动登录 → Agent 自动恢复 |
| 系统重启 | 需等待用户手动登录 | Windows 自动登录 → Agent 自动恢复 |
| 锁屏 (Win+L) | 不受影响 | 不受影响 |

> **注意**：无用户登录时 daemon **不会**回退到 SYSTEM 身份启动 Agent，而是等待用户登录后在用户会话中恢复，避免 SYSTEM 下构建的权限/环境问题。

### 密码变更

如果 Windows 账号密码变更，需要用新密码重新运行 install（会自动 uninstall 旧配置再安装）：

```powershell
.\devopsAgent.exe install session --auto-logon builduser NewP@ssw0rd
```

### 自动登录安全

- 自动登录密码通过 **LSA Secret** (Local Security Authority) 加密存储
- 不在任何配置文件中以明文出现
- `uninstall` 会清理自动登录配置

---

## Linux 用户级 systemd 模式

`user` 模式将 agent 安装为用户级 systemd 服务，适合非 root 用户且希望注销后服务继续运行的场景。

```bash
./devopsAgent install user
```

- systemd unit 文件位于 `~/.config/systemd/user/`
- 使用 `systemctl --user` 管理
- 需要 `loginctl enable-linger` 才能在注销后保持运行
- install 时会自动尝试启用 linger，失败则打印手动命令

`status` 命令会显示 linger 状态：

```
  Install mode:            USER
  Run mode:                user systemd (survives logout with linger)
  Service state:           active
  Auto start:              enabled
  Linger:                  enabled (survives logout) ✓
```

---

## 各平台服务注册方式

| 平台 | 条件 | 注册方式 | 服务名 |
|------|------|---------|--------|
| Linux | root + systemd (`service`，默认) | `/etc/systemd/system/devops_agent_{id}.service` | `devops_agent_{id}` |
| Linux | 非 root + systemd (`user`) | `~/.config/systemd/user/devops_agent_{id}.service` | `devops_agent_{id}` |
| Linux | `direct` 或无 systemd | 直接后台启动 daemon | 无 |
| macOS | `login`（默认） | 直接后台启动 daemon | 无 |
| macOS | `background` | `~/Library/LaunchAgents/devops_agent_{id}.plist` | `devops_agent_{id}` |
| Windows | `service`（默认） | Windows 服务 (`sc.exe create`) | `devops_agent_{id}` |
| Windows | `task` | 当前用户登录计划任务 | `devops_agent_{id}` |
| Windows | `session` | Windows 服务 + 桌面会话（可选 auto-logon） | `devops_agent_{id}` |

---

## 旧脚本兼容性

Agent 支持自动升级：agent 二进制更新为新版本，但用户机器上可能仍保留旧版安装脚本。

### 旧脚本操作新 Agent

旧版 Unix 脚本可继续使用原有服务管理器。旧 Windows 目录中的 `install_schtasks_for_ui.bat` 可能仍调用 `install session`。要手动切换到计划任务，请直接执行 `devopsAgent.exe install task`。

### 新旧 systemd unit 格式差异

旧脚本创建的 systemd unit 使用 `Type=forking` + `ExecStart=start.sh`，
新 CLI 创建的使用 `Type=simple` + `ExecStart=devopsDaemon`。
两种格式都能正常工作。用户后续运行 `devopsAgent install` 时会自动替换为新格式。
