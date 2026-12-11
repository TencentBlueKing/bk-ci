# 独立采集器发布与运维

## 构建与上传

打包流水线单独检出 [BK-CI 定制版 Telegraf](https://github.com/bkdevops-projects/telegraf)，在流水线或采集器仓库维护源码提交和发布版本。迁移现有发布配置时，`1.40.3-bkci.3` 对应提交 `aa986f8cf3fac3cb9958c813b29b15a24f01963d`。

在采集器仓库中测试并编译。例如在 Linux amd64 构建机上构建内部版：

```sh
go test -short -tags=inner,bkci_lite ./internal/bkci/... ./cmd/bk-ci-collector
CGO_ENABLED=0 GOOS=linux GOARCH=amd64 go build -trimpath -tags=inner,bkci_lite \
  -ldflags="-s -w -X main.version=1.40.3-bkci.3" -o devopsCollector_linux ./cmd/bk-ci-collector
```

开源版使用 `out,bkci_lite` 标签。macOS 正式采集器在 macOS 构建机上启用 CGO，以支持磁盘容量、CPU 与磁盘 I/O 采集。loong64 当前没有默认系统指标。

| 清单平台键 | 采集器文件 |
| --- | --- |
| `windows/amd64` | `devopsCollector.exe` |
| `windows/386` | `devopsCollector_386.exe` |
| `linux/amd64` | `devopsCollector_linux` |
| `linux/arm64` | `devopsCollector_linux_arm64` |
| `linux/mips64` | `devopsCollector_linux_mips64` |
| `linux/loong64` | `devopsCollector_linux_loong64` |
| `darwin/amd64` | `devopsCollector_macos` |
| `darwin/arm64` | `devopsCollector_macos_arm64` |

1. 按发布流程签名 Windows 和 macOS 采集器。在与目标平台匹配的 runner 上，把 `BKCI_TEST_COLLECTOR` 设为采集器的绝对路径，在 BK-CI 的 `src/agent/agent` 下执行 `go test -tags out -count=1 -run '^TestRealCollectorDirectHTTP$' ./src/pkg/component/` 验证开源版上报；内部版使用 `-tags inner` 并核对对应的上报行为。
2. 等 Agent 各平台构建及清理步骤全部结束后，将对应采集器复制到 `src/agent/agent/bin/`，再运行 `scripts/packager-ci.sh`。该脚本会将二进制一起复制到 `agent-package/upgrade/`。随包交付采集器的流水线应核对目标文件已进入出包目录。
3. 需要向存量 Agent 分发时，先上传最终二进制，确认可下载，再发布对应版本的升级清单。

## 升级清单

仓库示例：[collector-manifest.example.json](collector-manifest.example.json)。只需填写版本和当前发布平台的下载地址：

```json
{
  "version": "1.40.3-bkci.3",
  "artifacts": {
    "windows/amd64": {
      "url": "https://YOUR-INTERNAL-REPOSITORY/collector/inner/1.40.3-bkci.3/devopsCollector.exe"
    }
  }
}
```

`url` 直接指向二进制，可以是完整地址，也可以是相对于清单的路径。`sha256`、`size` 可不填；填写时 Agent 会顺带核对，不填就不核对。

## Agent 上的升级与替换

与 devopsAgent、worker 的升级方式一致：

```text
<安装目录>/
  devopsAgent(.exe)
  devopsCollector(.exe)                 # 正在使用的采集器
  tmp/devopsCollector(.exe)             # 最近一次下载的版本
  tmp/devopsCollector(.exe).version     # 该下载对应的清单 version
```

Agent 每次正常启动、启动采集器之前执行一次：

1. 读取清单。`version` 和 `tmp/` 里记录的不同，就下载到 `tmp/devopsCollector`；相同则不重复下载。
2. 比较 `tmp/devopsCollector` 与安装目录根下 `devopsCollector` 的 md5，不同就替换。
3. 替换前先杀掉正在运行该文件的进程（按可执行文件完整路径匹配，只会杀本安装目录下的采集器），然后替换，失败会重试。Windows 上如果文件仍被占用，就先把旧文件改名为 `devopsCollector.exe.old` 再放入新文件，`.old` 在下次启动时删除。
4. 从安装目录根下启动采集器。

清单和制品下载沿用 Agent 的 HTTP_PROXY、HTTPS_PROXY 和 NO_PROXY。下载失败时继续使用已安装版本；已配置发布者信任锚的 Windows 和 macOS Agent 在替换前、每次启动（含诊断）前均校验签名。缺少本地采集器时，Agent 等待心跳下发清单地址；首次安装失败、地址仍有效时，每分钟重试，构建可以正常进行。

本地下载缓存按 `version` 匹配。切换清单地址或发行版时，制品内容有变化就必须发布新的版本号。`inner` 与 `out` 使用不同的清单地址，不要混用。

## Agent 安装包

后台生成 Agent 安装包时，如果 agent-package 的 `upgrade/` 目录里有对应平台的采集器，会把它放到压缩包根目录，与 `devopsAgent` 同级，文件名统一为 `devopsCollector(.exe)`；没有就跳过，不影响出包，Agent 启动后再按清单下载。

agent-package 中的命名规则与 devopsAgent 相同：Windows 为 `upgrade/devopsCollector.exe`，Linux 为 `upgrade/devopsCollector_linux[_<arch>]`，macOS 为 `upgrade/devopsCollector_macos[_<arch>]`。把构建出的 `devopsCollector_xxx` 和 `devopsAgent_xxx` 一起放进去即可。

## 网关配置清单地址

清单地址保存在网关表 `T_ENVIRONMENT_SLAVE_GATEWAY` 的新字段 `COLLECTOR_MANIFEST_URL`，每个网关单独配置，不读服务配置，也不读 Redis。新装库由 DDL 创建该列，存量库执行 `2026_ci_environment-update_v4.3_mysql.sql` 补列。

可直接更新数据库：

```sql
UPDATE T_ENVIRONMENT_SLAVE_GATEWAY
SET COLLECTOR_MANIFEST_URL = 'https://YOUR-INTERNAL-REPOSITORY/collector/inner/manifest.json'
WHERE NAME = '<网关名称>';
```

也可通过已有 OP 网关接口新增或修改网关，请求体新增可选字段 `collectorManifestUrl`。注意 OP 修改接口会整行更新，未传该字段会写为空。

后台按 Agent 记录的网关匹配网关行，读取该字段后原样下发，不做格式校验：

- 生成 Agent 安装包和批量安装包时，写入 `.agent.properties` 的 `devops.agent.collector.manifest.url`。
- 心跳响应通过 `collectorManifestUrl` 字段下发，Agent 有变化就保存。

网关行没有配置该字段时下发 null，Agent 保留本地已有地址。清单地址随网关缓存刷新后通过心跳下发。

已有采集器只在 Agent 启动时检查更新。心跳保存的新清单地址供下次启动使用；首次补装是例外。心跳切换上报网关时，Agent 会用新网关重新启动已安装采集器。属性文件写入失败时，下次心跳会再次尝试保存。

`devops.agent.collectorOn`、`collector.config`、`collector.cgroup.parent`、输入配置和脚本仍由用户本地管理，后台不下发。安装模板中的 `collectorOn` 保持原有默认值。

## 进程管理库的选择

Agent 已引入 `github.com/thejerf/suture/v4 v4.0.6`，接管监督服务的启动、异常返回后的重新调度、退避节流、context 停止与监督事件。每次失败进入约 2 秒的退避并带库的抖动；组件总失败预算仍是五次，耗尽仅停用可选采集器。

Suture 的停止超时仅表示超时，不保证进程树已退出。因此组件适配器在 `Serve` 返回前完成 `Stop/Wait`，外层仍等待清理完成再释放单实例锁。启动前下载与替换一次的策略属于 BK-CI 业务规则，留在薄适配层。

| 组件 | 能复用的部分 | 不能替代的部分 |
| --- | --- | --- |
| Suture | Go 服务监督、重启节流、取消和监督事件；本次已接入 | EXE 下载、就绪协议、Job/cgroup 硬限额和后代清理 |
| Go `os/exec` + `x/sys/windows` | 进程启动/等待、原生 Job Object API；当前使用 | 版本策略与跨平台统一资源策略 |
| containerd/cgroups v3 | 成熟的 Linux cgroup 管理封装，可作为后续替换方向 | Windows/macOS、stdin 协议、下载替换；仍需处理原子入组和部署授权 |
| HashiCorp go-plugin | 成熟的 RPC 插件子进程协议 | 此方案无需 RPC，不能因此省掉进程树资源容器 |
| Microsoft hcsshim | Windows 容器相关进程和资源管理 | 所查看的 Job 封装位于 `internal/jobobject`，不能作为外部 Go 模块直接导入 |

当前没有为换库而重写已验证的 Job/cgroup 适配，也没有引入额外 supervisor 可执行进程。Suture 不是硬资源隔离，不能用它取代 OS 约束。相关官方资料：

- [Suture](https://github.com/thejerf/suture)
- [containerd cgroups](https://github.com/containerd/cgroups)
- [HashiCorp go-plugin](https://github.com/hashicorp/go-plugin)
- [hcsshim Job Object 实现](https://github.com/microsoft/hcsshim/tree/main/internal/jobobject)

## 发布验收

先执行数据库升级并部署后台，再在网关表填写清单地址；旧后台不返回该字段时，Agent 保留本地地址。

正式推广前仍应验证真实签名、内部下载地址、后端指标兼容、Windows Agent 自升级、停止与卸载、Linux cgroup 实机授权、macOS 原生 CGO，以及构建负载下 CPU/RSS。单元测试与交叉编译不能代替这些平台验收。

用户配置见 [第三方采集器配置指南](third-party-collectors.md)。
