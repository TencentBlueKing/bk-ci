# 脚本 setEnv 替换

## 这个能力解决什么

- 旧脚本实现会删掉引号、换行、`&` 等符号，存量流水线已经依赖这个结果
- 新实现按原样保留这些符号，并通过开关与旧实现并存
- 旧的 `ShellUtil`、`BatScriptUtil` 不改；开了开关才走 `EnvReplaceShellUtil`、`EnvReplaceBatScriptUtil`

## 开关怎么生效

- `BK_CI_ENV_REPL=true/false` 优先于项目设置，忽略大小写，其他值忽略
- 项目字段 `enableEnvReplace` 为空时跟随部署默认；只有 OP 能改，复制项目时不带走
- 部署默认 `pipeline.script.envReplaceDefaultEnabled` 在 Helm `values.yaml` 和代码里都是 `false`。存量部署保持 false，全新部署可改为 true
- 新建项目强制开启；存量项目不因为这次改动自动切换
- 合并后的值放进构建变量，Worker 启动时决定整次构建用哪套实现

## 脚本开始前的赋值边界

- 没有永远的安全。构建脚本由用户编写，脚本一开始，恶意代码就可以运行
- 平台要挡住的是脚本开始之前的赋值：这条赋值不能被 shell 解析成额外的命令或脚本
- 变量后来被程序按自己的含义使用，包括 `PATH` 被换成别的目录，不在这条边界里
- 脚本里的 `setEnv`，以及用户再用 `%变量%` 展开，都发生在脚本已经开始之后

## 启动脚本之前怎么注入

这里的变量是构建已经准备好的运行时变量，不是脚本里的 `setEnv`。公共变量会先并进来，名字过不了过滤的整条丢掉，值里的引号、换行和 `&` 保留。

- Linux 和 macOS 的普通运行时变量不写进包装脚本的 `export`，直接并进子 shell 进程环境。Bash 保留名（如 `RANDOM`）整条丢弃，不进进程环境，也不写 export
- 子进程环境按 exec 的总量上限装载：Linux 2MiB，macOS 1MiB。统计构建机原有环境、平台路径和业务变量的 UTF-8 字节，并留出 64KiB 给工具 `PATH` 和后续命令的参数。装不下时从最大的业务变量开始改写到值文件，目录由 `BK_CI_ENV_VALUE_DIR` 交给脚本，不自动 export。这些文件不写回当前 shell，否则下一条外部命令仍会因总量启动失败。发生改写时，构建日志用当前语言提示读取方式：`VALUE=$(cat "$BK_CI_ENV_VALUE_DIR/VALUE")`，并列出变量名。若其中有 `PATH`，进程里仍是构建机原来的 `PATH`
- 仍写在脚本里的只有构建机工具的 `export`（名字须合法且不在保留名列表），以及带单引号的 `PATH` 前缀
- Windows 不把这些变量写进 bat。过滤后的值并进 cmd 进程环境，进程一开始就已存在。bat 里的 `call :taskEnvSet` 是空调用，不再做赋值
- Windows 环境名不区分大小写。`System.getenv()` 复制成普通 Map 之后会区分大小写，合并时要把 `path`、`temp` 收到系统原来的 `Path`、`TEMP` 上，只留一条。名字用系统里先出现的，值用运行时变量的
- Windows 只丢掉空名字、带 `=`、带换行的名字，以及 `variables.`、`settings.`、`envs.`、`ci.`、`job.`、`jobs.`、`steps.`、`matrix.` 这些上下文键。值可以带换行和 `&`
- 工作区路径、脚本文件路径、Windows 的 flag 文件路径都在脚本开始前放进进程环境，不嵌进脚本文本
- 构建机工具的变量名必须是合法 shell 名字，值用单引号。工具目录拼进 `PATH` 时，新增目录用单引号包住，再接原来的 `PATH`

## 值怎么留给下一步

- 跨步骤不靠当前 shell 里的变量，靠结果文件
- Linux 和 macOS 的新结果行是 `KEY`、`=`、一个不可见标记，再加上编码后的值。只编码百分号、回车、换行
- Windows 的 setEnv 不调用 PowerShell。`cmd /u /c set 变量名` 把这个变量转储成 UTF-16 文件，结果文件只记一行 `#BKENV1 KEY 编号 env 结束标记`。转储目录在 `java.io.tmpdir` 下，目录名是 `bkenv-构建ID-taskId`。路径放在进程环境变量 `BK_CI_ENV_DUMP_DIR` 里，不写进脚本正文。同一次任务的结果文件和网关文件共用这个目录，任务开始和结束时删掉它。`set` 的排序里，`名字 + SOH` 可能出现在目标变量前面，读取时按目标变量自己的赋值取，不要求结束标记在后面。`set PATH` 不会把 `PATHEXT` 算进值里。空值在 cmd 里等于变量不存在，转储要写成 `名字=`，不能只留结束标记
- Windows 的命令行大小写不敏感：bat 里判断变量是否已存在要用 `findstr /i`（`set PATH` 转储出来是 `Path=`），读转储按变量名匹配赋值行时同样忽略大小写，避免 `@PATH` 查不到 `Path` 而静默跳过
- 从文件赋值时，结果行是 `#BKENV1 KEY 编号 file -`，旁边的文件是原文拷贝
- 没有这些新行的旧结果仍按原规则：有不可见标记就解码，没有就去掉首尾空白
- 放得进 exec 上限的运行时变量在进程环境里，不写进脚本正文。Linux 和 macOS 上装不下的在 `BK_CI_ENV_VALUE_DIR` 的同名文件里

## Linux 和 Windows 差在哪

- Linux 和 macOS 会把放得进 exec 上限的换行留在当前 shell 变量里，也会写入结果文件。装不下的留在值文件里
- Windows 只有单行、且值里没有百分号和引号时，才回写当前 cmd。回写用引号包住的 `set`，`&` 不会被拆成另一条命令。带换行、百分号、引号，或者单行超过命令行能安全放下的长度，只进结果文件
- Windows 同一条脚本里，成功回写的单行值可以用 `%KEY%` 看到；只进了结果文件的值要等下一步
- `cmd /u` 按文本方式写转储，单独的换行符可能被写成回车加换行
- Windows 不在整段脚本上打开延迟扩展

## 脚本里怎么调用

- Linux、macOS 和其它 Unix：`setEnv KEY "$VALUE"`。包装脚本复制用户脚本第一行 shebang；没有 shebang 时由 `/bin/sh` 执行。`/bin/sh` 可能是 dash、bash 或 ksh。`setEnv` 和 `setGateValue` 只用 POSIX 写法，不用 `local`，百分号、回车、换行仍编码成 `%25`、`%0D`、`%0A`。`setEnv` 和 `setGateValue` 在写入或导出失败时返回非零。`format_multiple_lines` 在子 shell 内复用 POSIX 编码器，不启动外部 Bash，因此不依赖 `PATH` 里的 `bash`，也不为编码再次受 `exec` 环境大小限制
- Windows 普通单行：`call :setEnv KEY "值"`。必须带 `call` 和冒号。写成 Linux 的 `setEnv KEY "%值%"` 时，cmd 会报无法识别，而且默认继续往下执行
- Windows 值来自已有变量，或值里有引号：`call :setEnv KEY @变量名`。引用不存在的变量或漏传值参数（如 `call :setEnv KEY`、`call :setEnv KEY %NOT_EXIST%`）时返回非零，不修改目标或写跨步骤结果；`call :setEnv KEY ""` 则显式清空目标并记录空值。`setGateValue` 同样区分这两种情况
- Windows 大段或多行：`call :setEnvFromFile KEY 文件路径`

## 已知限制

- Windows：如果转储的结束标记先于目标变量，而目标值的续行形如 `变量名_后缀=内容`，读取器可能误把续行当作下一条变量而截断。需要完整保留多行值时，用 `setEnvFromFile`。
- Unix：`setEnv` 和 `setGateValue` 使用 `bk_ci_setenv_*`、`bk_ci_enc_*` 和 `bk_ci_env_encoded` 作为临时变量，请避免用这些名字保存用户变量；同名变量可能被覆盖或清除。

## 常见坑

- 到 bat 的 `taskEnvSet` 里找启动前注入的变量；Windows 上它们在进程环境里，不在脚本正文
- 把工作区或脚本路径拼进未加引号的 `set`；路径里的 `&` 会在脚本开始前被 cmd 当成命令
- 构建机工具变量名不校验就写进 `export`；名字里的分号会在脚本开始前变成另一条命令
- 把 `@变量名` 写成对参数直接取子串；函数参数不支持这种写法，必须先放进环境变量
- 用 PowerShell 写 setEnv。执行策略、AppLocker、Constrained Language 或机器上没有 powershell 时，这条赋值会失败。setEnv 只走 cmd，命令行只出现变量名，值留在进程环境或文件里
- 把 `format_multiple_lines` 当成 setEnv。多行输出那条路径仍调用 PowerShell
- 在包装脚本里给 `setEnv` 写 bash 的 `[[`、`${变量//}` 或 `local`。没有 shebang、shebang 是 sh，或 `/bin/sh` 实际是 ksh 时，这些写法会失败。zsh 直接跑 bash 的 `${变量//}` 还可能把多行输出编码写错
- 给 shell 任务写 `#!/bin/csh`、`#!/bin/tcsh` 或 Python 这类 shebang。包装脚本本身是 POSIX shell，这类解释器跑不了里面的 `setEnv`
- 用 `call :setEnv KEY __file__ 路径` 读文件；读文件只有 `setEnvFromFile`
- 看到 `%KEY%` 把 `&` 执行掉，就认为回写那一行有注入；那是 cmd 展开变量时的规则
- 为了同脚本看到多行，再把换行写回当前 cmd
- 用保留名黑名单拦住 `PATH`；改 `PATH` 是合法用法，旧实现也允许
- 把 Linux 或 macOS 的运行时变量、Bash 保留名写进 `export`。普通变量走进程环境，装不下的留在值文件里；保留名整条丢弃。写进 shell 躲不开 exec 总量，下一条外部命令仍会启动失败
- 在 Windows 上把 `path`、`temp` 和系统的 `Path`、`TEMP` 当作两条变量一起放进环境块；进程会丢掉其中一条，`PATH` 可能指向错误目录
- Windows setEnv 转储放进工作区或固定目录名。目录要落在 `java.io.tmpdir`，并用构建 ID 加 taskId 区分，结束时只删这一份
- 把 Windows flag 路径字面嵌进 bat 的 `set`；应只通过 `BK_CI_FLAG_FILE` 进程变量引用
- 在平台 `ciTaskSetFlag` 里不设局部 `DisableDelayedExpansion`；延迟展开开启时路径里的 `!变量!` 可能污染下一条平台命令
- 把 Linux 的工具路径不加引号写进 `export`
