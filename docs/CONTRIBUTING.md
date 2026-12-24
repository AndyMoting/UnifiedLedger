# 开发规范

## 当前环境

- Git
- Python 3.12
- PowerShell 7
- JDK 21
- Gradle Wrapper 9.5.0
- Kotlin Multiplatform 插件 2.4.20
- Compose Multiplatform 1.12.0
- Android Gradle Plugin 9.3.1

所有命令从仓库根目录使用 PowerShell 7 执行。Gradle 命令统一使用仓库内的 Wrapper；首次联网运行会下载固定版本的 Gradle 分发包和依赖，缓存完备时可以追加 `--offline`。

## PowerShell 执行规范

- **解释器**：PowerShell 命令用 `pwsh`（PowerShell 7），不用旧版 `powershell.exe`，也不用 `cmd.exe`。由脚本自身解释器决定的命令按其解释器原样调用——`bash tools/ci/trace-scan.sh` 以及 `bash` 围栏内的 `git`/`gh` 命令不受本条限制。
- **不混 shell 语法**：bash 与 PowerShell 的转义、引号、变量规则不同；跨平台脚本里按调用解释器一种语法写到底。
- **失败即停**：新建或修改的 `.ps1` 首部必须包含 `$ErrorActionPreference = 'Stop'`，让命令失败立即中断并报错。
- **编码**：脚本读写文本显式指定 `-Encoding UTF8`，防止中文与特殊符号乱码。
- **对象管道优先**：解析数据优先用 `Select-Object`/`Where-Object` 等对象管道，少用文本截取与字符串切分。

## 本机 Gradle 资源限制

当前 16 GB Windows 主机上的 Gradle/Kotlin 验证必须串行执行；不得并发运行 Gradle、Kotlin 编译或共享测试输出的任务。每次 Gradle 验证前后使用以下命令。该限制仅适用于本机资源控制，不改变 CI 验证语义。

```powershell
.\gradlew.bat --stop
$env:GRADLE_OPTS='-Xmx1024m'
.\gradlew.bat <task> --no-daemon --max-workers=1 '-Dkotlin.daemon.jvmargs=-Xmx1024m' --stacktrace --rerun-tasks --warning-mode all
.\gradlew.bat --stop
```

将 `<task>` 替换为单个 Gradle task；一次只运行一个命令。

## 本机与 CI 的验证分工

默认流程是 PR 门禁：在短期任务分支上开发，推送后创建 Pull Request，`.github/workflows/ci.yml` 的四个 required checks 全部通过后 squash merge。

四个 required checks：

- `Kotlin tests`
- `Android compile`
- `Python tests`
- `Trace scan`

`ci.yml` 只在 `pull_request` 上触发（另留 `workflow_dispatch` 供人工重跑）；合并推送 `main` 后由 `Merge tree guard` 兜底：merge commit 按第二父树比较，squash 提交按 squash 证据比较，证据完整即零动作（只扫描落地提交），无法判定或证据不全时触发一次全量 CI。

本机快速反馈可用 `fast_check`，无需启动 Gradle、模拟器或联网：

```powershell
$env:PYTHONPATH="tools\python"
python -m fast_check
```

默认依次运行 `source_rules`、`project_docs`、快速离线契约测试、trace scan 和独立 `ktlint` CLI。快速契约测试只覆盖 `CONTRACT_TEST_MODULES` 中列出的离线套件；`--full-tests` 再加入较慢的 `test_source_rules` 与 `test_trace_scan_scope` 回归套件。两者都只属于本地快速反馈，不等于 CI 的完整 Python 测试。

独立 `ktlint` CLI 仅处理本次变更的 `.kt`/`.kts` 文件。需要自动格式化时，在提交准备阶段使用 `python -m fast_check --format`；只读检查不加 `--format`。格式化会改写文件，之后必须重跑受影响检查并复核最终差异。存在 Kotlin 变更但 CLI 缺失时，该步骤默认记为 SKIP，`--require-ktlint` 可改为失败；没有 Kotlin 变更时，该步骤直接以 0 个文件通过，不依赖 CLI，也不算 SKIP。任何 SKIP 都不能当成该项通过：汇总会列出跳过数与原因，并在有跳过时不再报告全部通过。独立 CLI 不替代 CI 的 Gradle `ktlintCheck`。

受影响模块的聚焦定向测试归 CI。完整 `check`、Gradle `ktlintCheck`、Android/KMP 编译、Debug APK、完整 Python 测试、Desktop build、迁移校验与 Windows JVM 测试由 CI 执行。

PR run 检出并验证的是该 PR 的预览合并树（`Merge <head> into <base>`），因此发布证据是「合并树与该 PR tip 树逐字节相同」：

```bash
git rev-parse "<merge-sha>^{tree}" "<pr-tip-sha>^{tree}"
```

两个哈希相同即为等价证据；不同（例如冲突解决或基点过期）必须重跑全量：

```bash
gh workflow run ci.yml --ref main
```

该核对由 `Merge tree guard` 自动执行：树不等、线性提交或无法判定时，再核对 squash 证据；证据不全才自动重跑全量。零动作路径仍扫描落地提交。

修复轮纪律：每轮修改完成后一次性提交并推送。PR 的 concurrency 会在新一轮推送时取消旧 run，只有末次推送的 run 会跑完并产出完整结果；不要在旧 run 上等待结论。

## Trace scan

`tools/ci/trace-scan.sh` 是 harness `verify-project.ps1` trace scope 在产品仓内的 CI 等价实现。它依次扫描：当前 tracked 文件内容、全部历史提交消息、全部历史路径、全部分批历史树内容（每批 200 commit，规避 Windows 32K argv 长度限制）。

```bash
bash tools/ci/trace-scan.sh
```

同步义务：脚本内的 `TRACE_PATTERN` 与 agent 路径正则必须与 harness 技能的 `verify-project.ps1` trace scope 逐字一致；任一侧修改必须在同一变更中同步另一侧。豁免路径通过 `ALLOWED_TRACE_PATH` 环境变量注入，CI 默认为空；脚本自动豁免自身路径。已合入保护分支、无法重写历史的提交消息可登记在 `tools/ci/trace-exempt-commits.txt`；豁免只作用于历史消息扫描，不是对未来提交的预批准。

PR 范围（`D-302`，T2）：PR 上设置 `TRACE_BASE_SHA`，三类历史扫描收窄到 `<base>..HEAD`，tracked 文件内容扫描仍覆盖全树；`main` 侧与手动 dispatch 未设置该变量时保持全历史四类扫描。base 无法解析时脚本以退出码 2 失败，隐私门只允许红，不允许自行改变覆盖面。

## 静态源规则检查

```powershell
$env:PYTHONPATH="tools\python"
python -m source_rules .
```

该命令是 `Python tests` 必需检查的一部分，必须 exit 0。它自动检查：

- `commonMain`/`commonTest` 不得使用 JVM 专属 API；
- `Ledger.sq`/`*.sqm` 的 `CREATE TABLE (...)` 括号内不得写 SQL 注释；
- SQLDelight 迁移链连续（`1.sqm`～当前版本）、android-app 与 desktop-app 两处 `RESTORE_SUPPORTED_SOURCE_VERSIONS` 同步，以及正式文档（`docs/ARCHITECTURE.md`、`docs/CURRENT_STATE.md`、`docs/ROADMAP.md`）中的 schema 版本声明一致；
- 账务核心 `commonMain` 不得使用 `Double`/`Float`，包括 `DoubleArray`/`FloatArray`、`doubleArrayOf`/`floatArrayOf`、`toDouble`/`toFloat` 及其 `OrNull` 变体；
- Gradle 模块依赖方向与生产源码 import 边界；
- tracked 代码、构建和脚本不得出现 `.external/` 与本机绝对路径；
- `ledger-data-shards.txt` 与 `python-shards.txt` 的静态覆盖一致；
- 全仓测试类顶层类名唯一；
- 生产源码块函数行数预算（`function-size-budget`，默认上限 500 行，历史超限函数按显式上限冻结、不得继续膨胀）。

能用静态规则表达的检查不再写入手工清单；新增此类约束时先加规则再改文档。

## Windows JVM tests

`.github/workflows/windows.yml` 在 `windows-latest` 上运行全部 JVM 测试任务。该 workflow 不进入 required checks，属于非阻塞平台信号；每日 UTC 18:00 对默认分支运行，也可手动触发，PR 不触发（`D-302`）。

## Android instrumented tests

`.github/workflows/android-instrumented.yml` 在 `ubuntu-latest` 上以硬件加速模拟器执行设备专属的普通 instrumented 回归。用例清单与分片分别以 `tools/ci/android-instrumented-inventory.txt` 和 `tools/ci/android-instrumented-shards.txt` 为准；两片并集等于清单、互不重叠，执行结果由 `tools/ci/android-instrumented-cloud.py validate` 按实际 `class#method` 集合核对。该 workflow 不进入 required checks，属于非阻塞设备信号（`D-197`）。

同仓 PR 与手动触发复用同树历史双 APK 工件；fork PR 在单个 runner 内自行构建。模拟器配置、APK 构建位置、重试和分片细节以 workflow 与 `tools/ci/` 脚本为准。

本地诊断通道（`D-216`）必须显式 opt-in，且不放宽设备所有权检查：仍要求恰好一个 `emulator-` 行且 `state=device`，并核实 AVD 名。使用隔离端口 `5038` 的 adb（`ANDROID_ADB_SERVER_PORT=5038`），绝不对默认端口执行 `adb kill-server` / `start-server`；只操作本会话自己启动的模拟器，绝不操作用户 MuMu 的设备。

系统「应用无响应」框（`android:id/aerr_wait`）的清除覆盖启动帧、每步、每屏标记、每次滑动前、`wait_for`/`wait_for_change` 轮询帧、TalkBack 偏好页的每次读取与 settle 的每轮读面板之前（启用绑定期那一次不在其列：它只清通知弹窗）；该守卫没有档位开关，同一套 `run()` 调用服务 `empty`/`seeded`/`refund`/`p806` 四档，其余重试预算与按需读数细节以 workflow 与 `tools/ci/` 脚本为准。验收结论只认云端在固定 SHA 上产出的原始工件与逐图复核，本地诊断不是验收证据。

## Kotlin 验证

确认 Gradle 使用 JDK 21：

```powershell
.\gradlew.bat --version
```

聚焦 JVM 测试：

```powershell
.\gradlew.bat :ledger-domain:jvmTest --stacktrace --rerun-tasks --warning-mode all
.\gradlew.bat :ledger-application:jvmTest --stacktrace --rerun-tasks --warning-mode all
.\gradlew.bat :app-ui:jvmTest --stacktrace --rerun-tasks --warning-mode all
.\gradlew.bat :ledger-data:jvmTest --stacktrace --rerun-tasks --warning-mode all
.\gradlew.bat :desktop-app:jvmTest --stacktrace --rerun-tasks --warning-mode all
.\gradlew.bat :android-app:testDebugUnitTest --stacktrace --rerun-tasks --warning-mode all
```

Android host 单元测试与 androidTest 源编译：

```powershell
.\gradlew.bat :ledger-domain:testAndroidHostTest --stacktrace --rerun-tasks --warning-mode all
.\gradlew.bat :android-app:assembleDebugAndroidTest --stacktrace --rerun-tasks --warning-mode all
```

构建与运行：

```powershell
.\gradlew.bat :desktop-app:run
.\gradlew.bat :desktop-app:build --stacktrace --rerun-tasks --warning-mode all
.\gradlew.bat :android-app:assembleDebug --stacktrace --rerun-tasks --warning-mode all
```

迁移校验、Android driver 编译、ktlint 与全量检查：

```powershell
.\gradlew.bat :ledger-data:verifyCommonMainLedgerDatabaseMigration --stacktrace --rerun-tasks --warning-mode all
.\gradlew.bat :ledger-data:compileAndroidMain --stacktrace --rerun-tasks --warning-mode all
.\gradlew.bat ktlintCheck --stacktrace --rerun-tasks --warning-mode all
.\gradlew.bat check --rerun-tasks --warning-mode all
```

### Android APK 下载与人工安装

CI 在 `:android-app:assembleDebug` 后上传调试 APK 工件，名称为 `android-debug-apk-<sha>`（保留 7 天）。人工验收必须使用固定 SHA 对应的工件；CI 成功不构成 emulator 人工证据已完成。

```powershell
gh run download --repo <owner>/UnifiedLedger --name "android-debug-apk-<sha>" --dir apk-download
$env:ANDROID_ADB_SERVER_PORT = "5038"   # 隔离 adb：MuMu 占用 5554/5555，本会话只操作自己启动的设备
adb install -r apk-download\android-app-debug.apk
adb shell am start -n com.unifiedledger.android/.MainActivity
```

推送到 `main` 且改动涉及 Android 或共享模块（或手动触发 `workflow_dispatch`）时，`.github/workflows/android-dev-release.yml` 会使用仓库签名密钥构建开发预发布包，在 GitHub Releases 发布 `Dev 0.1.<run>-<sha>`（附带已签名 APK 与 `.sha256` 校验文件），并自动保留最近 5 个预发布版本；未配置签名密钥时，`push` 触发会跳过发布，手动触发则失败提示。

## Schema 迁移语义

升版本号（N→N+1）或扩展被广泛引用的表/类型时，以下语义无法完全静态化，必须在同一实施批内逐项处理：

- fresh 与迁移结果必须比较到当前版本全链；只迁移到中间版本再与 fresh（当前版本）比较必然不一致。迁移目标用 `LedgerDatabase.Schema.version` 派生，不硬编码当前版本号。
- 加列批次按 `columnInfo` 契约验证（列名、类型、非空、主键，按声明行序；新列位于表尾）。不要要求 `sqlite_master` 文本逐字节相等。
- 同步改写受影响表的位置式 INSERT；加列后 `INSERT INTO <table> VALUES (…)` 会因列数不匹配失败。
- 给被广泛构造的类型加必填字段会打断所有构造点：新字段一律带 Kotlin 默认值，或把全部构造点纳入写范围。
- append-only 表和冻结的来源事实不得靠整表重建或回填改写；新语义用加性迁移和后续经济事件表达。
- 新增或重建 DDL 对象时，扫「先 create 当前版再反向降级」的夹具；降级块必须一并撤掉新对象。若降级表的探针查询会被产品代码读取，降级只能发生在快照副本上。
- 备份与恢复路径必须在同一批次内验证：旧版本容器可恢复，新版本进入 `RESTORE_SUPPORTED_SOURCE_VERSIONS`，并有跨端往返测试。
- 新增或改名测试类后重新生成 `tools/ci/ledger-data-shards.txt`；清单覆盖一致由 `source_rules` 检查。
- `docs/CURRENT_STATE.md`、`docs/ARCHITECTURE.md` 和 `docs/ROADMAP.md` 中的 schema 版本与迁移文件数必须同步登记。

迁移链连续性、两处 `RESTORE_SUPPORTED_SOURCE_VERSIONS` 同步、正式文档中的 schema 版本声明、`CREATE TABLE` 注释、分片清单静态覆盖和测试类重名由 `source_rules` 自动检查。迁移批次仍须人工核对 `LedgerDatabase.Schema.version`、`Schema.migrate`、`queryUserVersion` 等测试中的字面量断言。

## 完整 Python 测试

```powershell
$env:PYTHONPATH="tools\python"
python -m unittest discover -s tests -t . -v
```

## 文档验证

```powershell
$env:PYTHONPATH="tools\python"
python -m project_docs .
```

## CI 配置

以上验证命令与 `.github/workflows/ci.yml` 的 CI 步骤保持一致。修改本地验证步骤时需同步更新 CI 配置；修改 CI 步骤时需同步更新本文档。各 job 的 `timeout-minutes`、分片和缓存策略以 `.github/workflows/ci.yml` 与 `tools/ci/` 为准。

**文档快路径（`D-302`）**：PR 的改动全部落在 `docs/**/*.md` 与仓库根 `*.md` 时，`changes` job 判为 `docs`，Kotlin 与 Android 编译类 job 不执行（job 级跳过在 GitHub 记为 success，四个必过检查名因此仍被满足）；Python 两片、`Trace scan` 与两个汇总 gate 照常执行。分类器是 `tools/ci/classify-changes.py`，无法判定一律判 `code`。汇总 job **`Kotlin tests` 会用同一提交独立重算分类**，与 `changes` 声明不一致即红。

CI 专属并行与分片：`ci.yml` 把 Kotlin 验证拆成多个 job，`ledger-data` 测试按 `tools/ci/ledger-data-shards.txt` 分片执行；汇总 job **`Kotlin tests`** 等全部 Kotlin 与 Android 单元测试 job 结束后按结果放行。分支保护要求 `Kotlin tests` 这个名字，因此该汇总 job 不得改名、不得被跳过。重新生成分片名单的命令见 `tools/ci/make-ledger-data-shards.py` 文件头。

**Python 分片**：`python-shards` 矩阵按 `tools/ci/python-shards.txt` 各自运行一组测试模块，`Project docs` 固定由 shard 1 承担；汇总 job **`Python tests`** 等两片全部结束后按结果放行。测试模块增删或改名必须用 `python tools/ci/make-python-shards.py` 重新生成。

**缓存纪律**：`Test` 任务显式排除在构建缓存之外（`outputs.cacheIf { false }`）；缓存只允许服务编译与分析任务，必过检查必须意味着「测试本次真的执行并通过」。

## 文档规则

- 正式文档以中文为主，代码类型、文件名、命令和 API 名称保留英文。
- `PROJECT_MAP.md` 只维护模块、文档、机器工件和验证入口之间的导航关系，不复制业务规则。
- `docs/modules/` 是 `ARCHITECTURE.md` 和当前源码/测试的导航投影，不独立拥有模块边界或业务规则；源码路径只作导航，不把易变类名和函数名写成长期契约。
- `docs/specs/` 下的设计已归档到 `docs/specs/archive/`；新建或实质修改的设计在人工审查时必须标记为 `approved`、`proposal`、`superseded` 或 `historical`。
- 确认后的产品行为、账务规则和架构变化必须同步更新对应文档。
- `CURRENT_STATE.md` 只保留当前检查点、阻塞和唯一下一步。
- `docs/ARCHIVE_*.md` 保存历史摘要，不参与正式文档检查；当前事实只写正式文档。
- 文档不得包含本机绝对路径、个人账务数据或临时讨论记录。
- 需求、账务规则、架构、决定、黄金测试和当前状态各自只维护所属职责，避免复制整段内容。

### 语言

本仓文档用清楚中文说明行动和结果：

1. 先写事实、结果和可核对的证据，再写理由；数字、run id 和路径按原文记录。
2. 使用日常词；必要的术语和 API 名保留英文。拆开堆叠的名词，一段围绕一个结论。
3. 括号用于定位证据，不写自我辩解或软化措辞。

进度日志只追加新条目，不回改旧条目；新条目写清做了什么、结果、未完成项和下一步，证据须可核对。

## 分支

- `main` 始终保持测试通过。
- 新功能、底层模型、解析器、数据迁移、对账逻辑和跨文件迁移使用短期任务分支。
- 一个分支只对应一个明确目标，完成后删除本地和远端任务分支。
- 禁止强制推送或删除 `main`。

## 提交

- 一个提交只表达一个可独立理解的逻辑变化。
- 代码行为变化时，实现、测试和必要文档在同一工作项中更新。
- 在行为完整、适用测试通过且可以安全回退的稳定检查点提交；不按固定时间或文件数量机械提交。
- 提交信息采用 Conventional Commits 规范，标题与正文均使用英文。前缀为 `feat`、`fix`、`refactor`、`test`、`docs`、`chore`、`release`、`merge`、`ci`。标题简洁，关联决定编号时以括号附在末尾；例如 `fix: align RG-08 statistics fallback with RG-11/12 semantics (RG08-001, D-088)`。
- 不提交调试输出、半成品、真实账务数据或仅供本地工作的文件。

## 合并

- 所有 tracked 变更通过 Pull Request 合入 `main`：任务分支推送后创建 PR，说明包含目的、行为变化、验证结果和适用决定编号。
- 分支保护要求 required checks（`Kotlin tests`、`Android compile`、`Python tests`、`Trace scan`）全部通过且分支为最新（strict up-to-date）；`ci.yml` job name 改名时必须同步更新分支保护配置。
- 合并前同步最新 `main`，解决冲突；本机按「本机与 CI 的验证分工」执行快速反馈检查，聚合检查由 PR 的那一次 run 承担。
- 合并后由 `Merge tree guard` 自动执行「合并树 == PR tip 树」的核对。证据齐备时零动作，并在同一 run 内扫描落地提交；证据不完整、树不等或任何一项不可读时照旧触发全量 CI。
- 默认使用 squash merge，一个 PR 落成 `main` 上一个可独立理解的提交：`gh pr merge <n> --squash --subject "<conventional subject>" --body "<正文>"`。
- 消息必须显式给出：分支提交作者与合并者不同时，GitHub 会在自动生成的消息末尾追加一行协作者署名，而该行落在 `Trace scan` 的禁止串里；显式给出的 `--subject`/`--body` 原样落库。合并后用 `git log -1 --format=%B <merge-sha>` 复核：不含分隔线与协作者署名行。
- 分支上的提交使用与本仓库既有提交一致的身份（`AndyMoting <147218659+AndyMoting@users.noreply.github.com>`），不用工具或会话身份；用 `git log -1 --format='%an <%ae>'` 复核。
- 只有确需保留分支内多个可独立理解的提交时才使用 merge commit（`gh pr merge --merge`）；不使用 rebase merge 合入 `main`。
- 禁止强推或删除 `main`。

## 提交前检查

1. 本机可用 `python -m fast_check` 获取快速反馈，包括快速契约测试等离线检查，不能以此替代 CI 全套任务。完整 Gradle 测试、聚合检查、Gradle `ktlintCheck`、迁移校验与 Windows JVM 测试由 CI 承担。
2. `project_docs` 与 `source_rules` 都必须 exit 0；使用 `fast_check` 时已包含这两步，仍应核对汇总列出的 SKIP 数、原因和退出码。
3. 需要自动格式化变更的 Kotlin 文件时，在提交准备阶段使用 `python -m fast_check --format`；只读检查不加 `--format`。格式化后重跑受影响检查并复核最终差异；独立 ktlint CLI 不替代 CI 的 Gradle `ktlintCheck`。
4. 使用 `git diff --check` 检查空白错误，并复核暂存 diff 和工作树状态。
5. 复核提交信息和跟踪文件没有个人数据、本机信息、外部实现、临时计划、会话内容或开发过程署名；可用 `bash tools/ci/trace-scan.sh` 做本地预检。
6. 推送任务分支并创建 Pull Request；修复轮在每轮修改完成后一次推送，以末次推送的 run 作为 required checks 证据。

## 隐私与测试数据

- 测试默认使用完全匿名的合成数据。
- 本地真实来源、私人配置、来源哈希、账户映射和余额锚点不得进入 Git。
- 外部行为证据只能改写为中立规格和测试，不能复制受限实现。
- 正式代码不得依赖本机绝对路径、本地参考目录或私人配置。
- 日志、异常和测试失败输出不得泄露完整账单、账号、密钥或可识别交易。
