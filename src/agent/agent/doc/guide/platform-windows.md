# Windows 平台指南

本文档介绍 BK-CI Agent 在 Windows 平台上的安装模式、特殊行为和注意事项。

## 安装模式

Windows 支持三种安装模式：

| 模式 | 命令 | 适用场景 |
|------|------|---------|
| `service` | `devopsAgent.exe install` | 默认模式，后台服务运行，适合大多数场景 |
| `task` | `devopsAgent.exe install task` | 当前用户登录后在桌面运行，适合 UI 测试 |
| `session` | `devopsAgent.exe install session` | 兼容已有的桌面会话服务 |

### Service 模式（默认）

默认安装命令使用 LocalSystem 注册 Windows 服务。

```powershell
.\devopsAgent.exe install
```

特点：
- 服务名：`devops_agent_{id}`
- 开机自动启动（`start= auto`）
- 运行在 Session 0，**无法访问桌面**
- 使用 `sc.exe start/stop` 管理

#### 指定服务登录账号

选择 SERVICE 并填写账号和密码后，下载脚本会直接以指定账号注册、启动服务，并等待服务进入运行状态。只填一项会报错。安装类型仍为 `SERVICE`，无需用户登录桌面，也不会配置 Windows 自动登录。域账号使用延迟自动启动，降低开机时域控制器尚不可用的风险。

- 用管理员身份执行安装。支持本机账号 `user`、`.\user` 和域账号 `DOMAIN\user`、`user@domain`。确保该账号能读取程序并写入安装目录、日志和工作区。
- 安装器在缺少“作为服务登录”权限时尝试为该账号添加本机 `SeServiceLogonRight`。不会解除“拒绝作为服务登录”策略。域策略可能覆盖本机设置，请在管理该主机的策略中核对。该权限可由多个服务共享，卸载时不会撤销。
- 下载脚本包含凭据，请妥善保管并在安装后清理。脚本通过标准输入向 Agent 传递凭据。`reinstall` 会复用本目录已有的指定账号服务。需要更新密码时，在 Windows 服务管理器的“登录”页更新并重启服务。
- 启动失败时查看事件查看器中“Windows 日志 → 系统”的 Service Control Manager 事件。7041 优先检查登录权限和拒绝策略，7038 按具体错误检查账号密码、首次登录必须修改密码或域控制器可用性。若服务已运行但 Agent 离线，查看 `logs/devopsDaemon.log` 和 `logs/devopsAgent.log`。

### Session 模式

已有的 Session 服务继续通过 WTS 在用户会话中启动 Agent。新装桌面节点推荐选择[计划任务](#task-模式)。

```powershell
# 基本 Session 模式（依赖当前已登录用户）
.\devopsAgent.exe install session

# 带自动登录（重启/注销后自动恢复用户会话）
.\devopsAgent.exe install session --auto-logon builduser P@ssw0rd
```

#### Session 参数

| 参数 | 说明 |
|------|------|
| `--auto-logon USER PASSWORD` | 配置 Windows 自动登录，注销/重启后自动恢复用户会话。用户名支持 `DOMAIN\user` 或 `user@domain` 格式，安装前会通过 LogonUser API 验证凭据 |

#### 行为对比

| 场景 | 无 `--auto-logon` | 有 `--auto-logon` |
|------|-------------------|-------------------|
| 当前有用户登录 | Daemon 通过 WTS API 在用户 Session 中启动 Agent | 同左 |
| 用户注销 | Agent 被终止，Daemon 等待用户重新登录后自动恢复 | Windows 自动登录 → 新用户会话 → Agent 自动恢复 |
| 系统重启 | 需等待用户手动登录 | Windows 自动登录 → Agent 自动恢复 |
| 锁屏 (Win+L) | Agent 不受影响，继续运行 | 同左 |

> **注意**：未配置 `--auto-logon` 时，注销后 Daemon 不会回退到 SYSTEM 身份启动 Agent，而是每 30 秒检测一次，等待用户登录后在用户会话中恢复。这避免了 SYSTEM 身份下执行构建可能带来的权限和环境问题。

#### 自动登录安全

- 自动登录密码通过 **LSA Secret**（Local Security Authority）加密存储
- 与 Sysinternals Autologon 使用相同的安全机制
- 不在任何配置文件中以明文出现
- `uninstall` 会自动清理自动登录配置

#### 密码变更

密码变更后需要重新安装（会自动先卸载旧配置）：

```powershell
.\devopsAgent.exe install session --auto-logon builduser NewP@ssw0rd
```

> **⚠ 注意事项（自动登录生效的前提条件）：**
>
> 1. **必须关闭 Windows Hello PIN 登录**：如果启用了 PIN，Windows 会优先使用 PIN 登录而忽略自动登录配置。
>    - 关闭方式：设置 > 账户 > 登录选项 > 删除 PIN
> 2. **必须使用密码登录**：自动登录仅支持传统密码方式，不支持 PIN、指纹、面部识别等 Windows Hello 方式。
> 3. **检查组策略**：确保没有组策略禁用自动登录（如"交互式登录: 不需要按 CTRL+ALT+DEL"等策略）。
>    - 运行 `gpedit.msc` > 计算机配置 > Windows 设置 > 安全设置 > 本地策略 > 安全选项
> 4. **关闭唤醒锁屏**：如果设置了电源管理唤醒密码，需关闭唤醒时的锁屏，否则唤醒后可能停留在锁屏界面。
> 5. **密码变更后需重新配置**：如果用户密码发生变更，需使用新密码重新执行 `install session --auto-logon` 命令。


### Task 模式

在页面上选择“计划任务”后，下载脚本会执行 `devopsAgent.exe install task`。任务绑定执行安装命令的账号，直接启动同目录的 `devopsDaemon.exe`，不依赖 VBS。注册后会尝试立即启动。重启机器后需要该用户登录，注销会结束桌面进程。

如需从已有服务手动切换，先结束运行中的构建，以目标桌面账号在安装目录运行以下命令。该账号需要有权停启和删除原服务。

```powershell
.\devopsAgent.exe install task
.\devopsAgent.exe status
```

切换时先核对原服务路径和同名任务的归属，确认新任务注册成功后再移除旧服务。切换不会修改 Windows 自动登录设置。注册成功后仍需通过 `status` 确认 Daemon 和 Agent 已启动。

升级保留原启动模式。仅当原计划任务属于当前账号和目录、通过 `devopsctl.vbs` 或 `devopsctl-task.vbs` 启动，且已换用无控制台版 Daemon 时，升级器才将任务改为直启 Daemon，并保留原运行权限。已直启的任务、普通服务、Session 服务和手动启动均不会自动切换。只升级 Worker 或插件不触发任务更新。

## 环境变量自动刷新

Windows 上，Agent 每 **3 秒** 自动轮询系统注册表，获取最新的环境变量：

- **用户级**：`HKEY_CURRENT_USER\Environment`
- **系统级**：`HKEY_LOCAL_MACHINE\SYSTEM\CurrentControlSet\Control\Session Manager\Environment`

合并规则遵循 Windows 标准（`PATH` 拼接，其他键用户级覆盖系统级）。

这意味着：
- 安装新软件后不需要重启 Agent，等待 3 秒即可在构建中使用新的环境变量
- 环境变量的变更会记录在 Agent 日志中（`add`/`update`/`delete`）
- Linux/macOS 使用不同的机制：通过 `.env`/`.path` 文件在 `install`/`start` 时快照环境变量，详见[配置参考](configuration.md)中的环境变量章节

### 不同模式的用户和环境差异

| 安装模式 | 登录用户 | Agent获取的环境变量 |
|------|-------------------|-------------------|
| service模式（devopsAgent.exe install）（默认安装模式） | SYSTEM | 系统环境变量 |
| service模式-用户登录（devopsAgent.exe install + 服务页面登录） | 服务登录的用户 | 服务登录的用户环境变量+系统环境变量 |
| session模式（devopsAgent.exe install session） | 当前登录的用户 | 当前登录的用户+系统环境变量 |
| task模式（devopsAgent.exe install task） | 执行安装命令时登录的用户 | 执行安装命令时登录的用户+系统环境变量 |

## 进程管理

### 句柄继承

Windows 上构建进程默认设置 `NoInheritHandles`，防止 Agent/Daemon 的管道句柄泄漏到构建进程，避免构建结束后进程无法退出的问题。

### 新控制台

设置 `DEVOPS_AGENT_ENABLE_NEW_CONSOLE=true` 可以让每个构建进程在新的控制台窗口中运行，便于调试。

## 注意事项

### 文件锁

Windows 不允许删除/覆盖正在运行的可执行文件：
- `reinstall` 命令会自动将运行中的 `devopsAgent.exe` 重命名为 `.bak` 后再解压新文件
- 如果手动操作遇到"拒绝访问"错误，先停止 Agent 再操作

### 防火墙

Agent 作为客户端主动连接服务端，不需要监听入站端口。确保出站连接到 BK-CI 网关畅通即可。

### 权限

- `service` 和 `session` 模式需要管理员权限安装
- Agent 服务默认以 `LocalSystem` 账户运行
- Session 模式可以指定运行用户

## status 命令示例

```powershell
PS> .\devopsAgent.exe status
[BK-CI] ============================================
[BK-CI] BK-CI Agent 状态
[BK-CI] ============================================
  平台:                    Windows
  工作目录:                 D:\bkci-agent
  服务名:                  devops_agent_abc123
  当前用户:                 SYSTEM
  安装模式:                 SESSION
  运行模式:                 Windows 服务 + 桌面 Session
  服务状态:                 RUNNING
  自动登录:                 已启用 (DefaultUserName=builduser)
  Daemon PID:             1234 (运行中)
  Agent PID:              5678 (运行中)
  JDK 17:                 正常 ✓
  JDK 8:                  正常 ✓
  worker-agent.jar:       正常 ✓ (45.2 MB)

  健康检查
  --------------------------------------------
  磁盘可用:                15.3 GB ✓
  磁盘可写:                正常 ✓

  网关 (devops.example.com):
    DNS resolve:          10.0.0.1 (2ms) ✓
    TCP connect:          10.0.0.1:443 (5ms) ✓
    TLS handshake:        TLS 1.3 (12ms) ✓
    HTTP GET:             200 OK (50ms) ✓
    Proxy:                直连 (无代理)
```
