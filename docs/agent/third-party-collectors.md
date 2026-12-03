# Agent 第三方采集器配置指南

## 工作方式

Agent 使用独立的 BK-CI Telegraf 子进程采集并直接上报，监控不在构建进程中执行。现有系统采集和 Windows LibreHardwareMonitor 温度采集默认由内置配置提供，无需在扩展配置中重写。

用户扩展使用 Telegraf TOML 配置和原生 `influx`、`json`、`prometheus` 数据解析器。统一入口是 `[[inputs.bkci_external]]`，每项选择一个 URL 或一个脚本命令。上报 measurement 固定为 `env`，不是用户输入的 measurement。字段名和标签由下面的映射规则决定。

此裁剪版本不支持任意上游插件，也不接受用户自定义 `outputs`、`processors` 或 `[agent]`。需要新增编译插件时，由管理员发布新版采集器。

## 开始使用

1. 确认管理员已配置可用的采集器升级清单，或已安装本地采集器。本地缺少采集器时，Agent 会在收到清单地址后自动补装。
2. 在 Agent 工作目录创建 UTF-8 编码的 `collector.conf`，复制下方所需示例。不要直接复制所有示例，否则会同时启用所有配置项。
3. 正常重启 Agent，使本地配置生效。采集器默认每分钟采样、每分钟刷出，首次数据可能需要一个刷出周期。
4. 查看 `logs/collector.log`，或在平台查询 `env` 下对应的自定义字段。

文件位置可在 `.agent.properties` 本地设置：

```properties
devops.agent.collectorOn=true
devops.agent.collector.config=collector.conf
```

相对路径以 Agent 工作目录为准；也支持绝对路径。默认 `collector.conf` 不存在代表没有第三方输入；显式指定的文件不存在或配置错误会使采集器启动失败。首次接入前建议使用后面的诊断命令检查。

后台只管理 `devops.agent.collector.manifest.url`，不会下发扩展文件内容、采样间隔、脚本命令、`collectorOn` 或 cgroup 路径。其他 Agent 原有心跳配置行为不变。已有采集器只在 Agent 启动时检查升级。心跳切换上报网关时，已安装采集器随即切换目的地址。

## Prometheus URL

例如已有 exporter 返回：

```text
# TYPE gpu_fan_rpm gauge
gpu_fan_rpm{device="gpu0"} 1200
# TYPE build_queue gauge
build_queue 4
```

配置：

```toml
[[inputs.bkci_external]]
  alias = "gpu-exporter"
  url = "http://127.0.0.1:9100/metrics"
  interval = "1m"
  timeout = "3s"
  data_format = "prometheus"
  prometheus_metric_version = 1
  mapping = "measurement_field"
  field_prefix = "custom_"
```

上报效果，以 Influx 文本示意，实际编码由项目的上报通道决定：

```text
env,device=gpu0 custom_gpu_fan_rpm=1200
env custom_build_queue=4
```

`mapping="measurement_field"` 先将原指标 measurement 转成字段名，再统一改为 `env`。不要只写 `name_override="env"` 来代替映射，否则可能丢失原始指标名。

建议先使用 Gauge/Counter 验证。Histogram/Summary 会由 Telegraf 原生解析器展开成多个字段或序列，不等同于原生 Prometheus 存储语义，接入前应通过诊断确认实际字段和标签。Counter 保留采集值，不自动求速率。

## JSON URL

HTTP 返回：

```json
{"device":"gpu0","fan_rpm":1200,"temperature_c":42.5}
```

配置：

```toml
[[inputs.bkci_external]]
  alias = "gpu-json"
  url = "http://127.0.0.1:8080/status"
  interval = "1m"
  timeout = "3s"
  data_format = "json"
  tag_keys = ["device"]
  mapping = "fields"
  field_prefix = "custom_"
```

最终字段为 `env.custom_fan_rpm`、`env.custom_temperature_c`，`device` 成为标签。原生 JSON 解析器默认主要提取数值；字符串标签应通过 `tag_keys` 指定，不要把整段 JSON 当作数值字段。

需要请求头时，在同一输入项下添加：

```toml
  [inputs.bkci_external.headers]
    X-Collector-Source = "local-exporter"
```

HTTP 输入执行 GET，要求响应状态为 200。不需要为采集 URL 配置 Agent 的上报鉴权，Agent 身份由采集器启动参数管理。输入 URL 的鉴权如有需要，由用户配置该来源自己的请求头。

## 脚本采集

脚本只向 stdout 输出约定格式的指标，诊断日志写 stderr。必须在超时内退出，返回非零退出码会使本轮采集失败。命令是 argv 数组，不是 shell 字符串；管道、重定向和环境变量展开都不会自动执行。

### Windows PowerShell

在 `D:/agent/scripts/metrics.ps1` 保存：

```powershell
$ErrorActionPreference = 'Stop'
[Console]::OutputEncoding = [System.Text.UTF8Encoding]::new($false)
Write-Output 'custom,device=gpu0 fan_rpm=1200i,temperature_c=42.5'
```

配置：

```toml
[[inputs.bkci_external]]
  alias = "gpu-script"
  command = ["powershell.exe", "-NoProfile", "-NonInteractive", "-File", "D:/agent/scripts/metrics.ps1"]
  interval = "1m"
  timeout = "5s"
  data_format = "influx"
  mapping = "fields"
  field_prefix = "custom_"
```

最终上报 `env`，字段为 `custom_fan_rpm`、`custom_temperature_c`，标签包含 `device=gpu0`。原输出 measurement `custom` 不会成为上报 measurement。整数按 Influx 规范加 `i` 后缀，浮点数不加。

### Linux Shell

保存脚本 `/opt/agent/scripts/metrics.sh`：

```sh
#!/bin/sh
printf '%s\n' 'custom build_queue=4i,cache_hit_ratio=0.95'
```

配置：

```toml
[[inputs.bkci_external]]
  alias = "build-status"
  command = ["/bin/sh", "/opt/agent/scripts/metrics.sh"]
  environment = ["LC_ALL=C"]
  interval = "1m"
  timeout = "3s"
  data_format = "influx"
  mapping = "fields"
  field_prefix = "custom_"
```

Linux 上只有显式配置了受委派的 cgroup v2 目录（需支持 `cgroup.kill`）时，采集器和脚本才会放进独立 cgroup 并限额：内存 256MiB、禁用 swap、CPU 为单核的 10%（`cpu.max` 10000/100000）、任务数（线程）上限 128。未配置时不会在 `/sys/fs/cgroup` 根下自行创建目录。systemd 部署时推荐在 Agent 服务单元中设置 `Delegate=yes`，并把参数指向该服务自己的 cgroup 子目录：

```properties
devops.agent.collector.cgroup.parent=/sys/fs/cgroup/your-delegated-parent
```

没有可用 cgroup 时不会停用采集器，而是降级为按进程组管理：采集器以低优先级运行，Agent 退出时会收到信号，结束和超时时整组杀掉，包括脚本的子进程。此时没有 CPU、内存和进程数的硬上限，Agent 日志会打印一次降级原因。不会自动改动系统 cgroup 配置。

macOS 首版支持系统采集与 URL 输入，不开放脚本输入。脚本运行身份是采集器/Agent 服务用户，可能与交互式终端用户不同；请使用绝对路径，不依赖终端会话的 PATH、盘符映射或工作目录。

## 字段映射与命名

| 配置 | 行为 |
| --- | --- |
| `mapping="fields"` 或不填 | 保留原字段名，适合 JSON / Influx |
| `mapping="measurement_field"` | 以原 measurement 命名字段；`gauge/counter/value/untyped` 不附加后缀，其他字段附加 `_原字段名` |
| `field_prefix="custom_"` | 为每个字段加前缀，建议启用以避开现有系统和温度字段 |
| `alias` | 用于区分配置和日志，不等同于最终字段名或自动标签 |

推荐 `[a-z0-9_]` 风格字段名，单位体现在名称里，例如 `_bytes`、`_seconds`、`_celsius`。不要使用 `temperature`、`uptime` 等现有字段承载不同含义，不要自行设置 `agentId`、`projectId`、`hostIp` 等身份标签。标签使用稳定的设备名或类别，避免时间戳、请求 ID 等无限增长的值。

原始数据携带的 labels/tags 会保留。全局身份标签由采集器注入。扩展输入不经过旧系统采集器的字段反向改名。

## LHM 温度

Windows 上 LHM 适配默认开启，无需新增第三方配置。仍需用户运行 LibreHardwareMonitor，优先读取本机 8085 端口的 HTTP JSON，失败回退 WMI。采集器不会下载或启动 LHM 本体，也不随包分发它的驱动。

现有温度仍是 `env.temperature`，维度为 `sensor`、`sensor_name`、`hardware`、`hardware_type`。磁盘温度是 `hardware_type=Storage`。阈值温度过滤、有限探测与数值处理保持原逻辑。诊断时若 LHM 不可用，不代表其他输入不可用。

## 限额与故障

| 项目 | 当前限额 |
| --- | --- |
| 扩展配置文件 | 1 MiB |
| 第三方输入项 | 最多 16 项 |
| 第三方同时采集 | 最多 4 项；满时跳过本轮，不无限排队 |
| 采样间隔 | 默认 1 分钟，不能低于 10 秒 |
| 单项超时 | 默认 3 秒，最大 30 秒 |
| HTTP body / 脚本 stdout / stderr | 各最多 1 MiB |
| 单次指标数 | 最多 1024 |
| 单条字段 / 标签数 | 最多 64 / 32 |
| 字段名 | 最多 256 字节 |
| 标签名 / 标签值 | 最多 256 / 1024 字节 |
| 字符串字段值 | 最多 4096 字节 |

同一输入尚未采完时不重入。上报失败使用有界缓冲与重试，持续失败时可能丢弃旧指标，不无限占用磁盘。异常采集进程有总失败预算，达到预算后本次 Agent 生命周期内不再启动。配置错误也可能导致整个采集器启动失败，应先诊断再启用。

Windows 使用 Job Object 约束采集器及脚本后代（内存 256MiB、最多 16 个进程、CPU 硬上限折算为单核的 10%，与 Linux 一致；进程以挂起状态创建，进入 Job 后才恢复运行）；Linux 有 cgroup 时用独立 cgroup 限额，没有时降级为进程组（只保证整组清理，不限额）；macOS 仅有低优先级和软内存保护。这些措施降低影响，不代表采集对构建完全零开销。

## 验证与排障

在 Agent 工作目录执行：

```powershell
.\devopsAgent.exe monitor -d 1s
```

Linux/macOS：

```sh
./devopsAgent monitor -d 1s
```

诊断使用已安装采集器，不触发下载、不发送指标，最长运行受外层期限约束。当前诊断默认读取工作目录的 `collector.conf`；若常驻使用自定义路径，可将同样内容复制到诊断目录的 `collector.conf` 再验证。诊断会启动一个临时采集器，不建议同时运行多份诊断。

- `logs/collector.log`：常驻初始化、来源超时和上报错误。
- `logs/collector-diagnostic.log`：诊断会话日志。
- Agent 日志：下载或替换失败、监督重启、资源隔离降级。
- 工作目录存在 `.debug` 时，`logs/monitor_metrics.log` 记录调试指标，排查结束后删除 `.debug`。

遇到没有自定义字段，先检查 URL/脚本在服务用户下能否成功，再检查解析格式、超时、字段映射和日志。后台查不到时要区分“未采到”“被限额跳过”“未成功上报”，不要只依据进程存在判断链路正常。

管理员出包和网关清单地址配置见 [采集器发布与运维](collector-release.md)。
