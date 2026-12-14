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

所有命令从仓库根目录使用 PowerShell 7 执行。Gradle 命令统一使用仓库内的 Wrapper；首次联网运行会下载固定版本的 Gradle 分发包和依赖，缓存完备时可以追加 `--offline`。当前有 `ledger-domain`、`ledger-application`、`ledger-data` 与 `app-ui` 四个 library 模块，以及 `desktop-app` 与 `android-app` 两个组合根应用模块；`ledger-data` 与 `app-ui` 带 Android 编译目标。

## PowerShell 执行规范

编写或运行任何脚本、命令与幂等环境交互时遵守以下五条。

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

本机只保留快速反馈：`project_docs`，以及可选的 `bash tools/ci/trace-scan.sh` 本地预检；受影响模块的聚焦定向测试归 CI。完整 `check`、ktlint、Android/KMP 编译、Debug APK、完整 Python 测试、Desktop build、迁移校验与 Windows JVM 测试由 CI 执行。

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

## Windows JVM tests

`.github/workflows/windows.yml` 在 `windows-latest` 上运行全部 JVM 测试任务（`:ledger-data:jvmTest`、`:desktop-app:jvmTest`、`:app-ui:jvmTest`、`:ledger-application:jvmTest`、`:ledger-domain:jvmTest`、`:android-app:testDebugUnitTest`）。该 workflow 不进入 required checks，属于非阻塞平台信号；每日 UTC 18:00 对默认分支运行，也可手动触发，PR 不触发（`D-302`）。

## Android instrumented tests

`.github/workflows/android-instrumented.yml` 在 `ubuntu-latest` 上以硬件加速模拟器执行设备专属的普通 instrumented 回归：63 个用例、19 个测试类，由 `tools/ci/android-instrumented-inventory.txt` 显式列出。该 workflow 不进入 required checks，属于非阻塞设备信号（`D-197`）。

作业分两条路径，汇总 job 都叫 `Android instrumented tests`：

- 同仓 PR 与手动触发走可信路径：`Android instrumented APKs` 先用 `tools/ci/android-apks.py reuse` 查找并校验同树历史双 APK 工件，命中即复用、未命中才构建，然后打包本次 run 的工件；两个 `Android instrumented shard 1/2` 各自下载并用 `android-apks.py verify` 复核，各自启动 AVD，直接 `adb install` 两个 APK 后以 `am instrument -w -r -e class <class#method,...>` 执行分片清单；模拟器会话内不运行 Gradle。
- fork PR 走 `Android instrumented fork fallback`：在单个 runner 内自行构建两个 APK，并用同一 direct-instrumentation 驱动器在一个 AVD 上执行全部 63 例；它不共享可信工件。

模拟器配置：`profile pixel_6`（1080×2400 / density 420）、`api-level 36`、`target google_apis`、`arch x86_64`、`cores 2`、`ram-size 2048M`、`emulator-boot-timeout 300`。两个 APK 在模拟器会话之外构建。模拟器步骤失败自动重试一次，判定仍由独立校验器在 `always()` 下做。

触发路径覆盖 Android 相关模块、根 Gradle 构建/settings/properties、wrapper、`gradle/**`、两个 Android workflow、测试清单和分片清单；无关文档变动不启动设备。

### 清单与分片

`tools/ci/android-instrumented-inventory.txt` 是显式用例清单（当前 63 例 / 19 类），`tools/ci/android-instrumented-shards.txt` 是权威分片清单（每行 `shard<TAB>完整类名`；两片并集等于清单、互不重叠）。

- producer 在构建前核对源码中的类/方法集合与清单一致，并静态证明分片划分。
- 每片跑完后 `tools/ci/android-instrumented-cloud.py validate` 重新解析原始转录、JUnit XML、设备配置和 logcat，要求实际执行的 `class#method` 集合精确等于该片清单子集，且无 failure/error/skip/缺失。
- 缺报告、零执行、重复、遗漏、多余用例、失败或跳过均失败。
- 新增、删除或改名用例必须同步清单与分片文件。
- 普通回归排除 `ImportScaleTraversalInstrumentedTest`、`AndroidScaleLongInstrumentedTest`、专用 `AndroidScalePreflightInstrumentedTest` 和 `P807Q2Flow2ReconciliationInstrumentedTest`；后者走专用 Q2 rig。
- 手动运行的 `instrumentation_extra_args` 是按需读数通道：只有已登记宿主类所在分片把参数作为单个 `-e KEY VALUE` 传给 `am instrument`。已登记项包括 `ul.p802.timing=1`、`ul.p804.v7=1`、`ul.p806.timing=1`。`android-instrumented-cloud.py validate` 是唯一按需证据门，要求宿主分片的每条预期读数恰好出现一次。

### 专用 rig

- `android-scale.yml`：手动、非阻塞的最大规模长测。必填 `expected_sha`；云端生成 61,000 候选 / 150,000 重复关系夹具，按 `prepare → chain → reopen → replay → final-reopen → traversal` 六相执行。判据由 `tools/python/android_scale/result.py` 唯一实现，运行后另有独立校验步骤。该链仍是规模验收的唯一权威。
- `android-b6-card.yml`：手动、非阻塞的 B6 组卡开卡门。必填 `expected_sha`，可选 `rounds`（默认 3）与 `limit_ms`（默认 3000）；按 N 轮最差一轮判定。产品 APK 与测试 APK 在模拟器会话之外构建。
- `android-p807-q2.yml`：手动、非阻塞的 P8-07 Q2 单流程 rig。必填 `expected_sha` 和可选 `flow`（默认 2，支持 2/3）；独占 AVD `ul-p807-q2`，只跑一条用例。
- `android-p802-v8.yml`：手动、非阻塞的 P8-02 V-8 首屏渲染终点读数。独占 AVD `ul-p802-v8`，按像素稳定态计时，结果按上界表述。
- `android-fontscale-sample.yml`：手动、非阻塞的字号机截图与 TalkBack 读数入口。必填 `expected_sha`，可选 `profile`（`empty`/`seeded`/`refund`/`p806`/`presentation`）、`font_scale`（默认 1.3）和 `ui_mode`（`light`/`dark`）。`android-presentation-evidence.yml` 是同一 rig 的四组合 sweep，产物按 `light/dark × 1.0/1.3` 分目录。设备结论只认云端四组合在固定 SHA 上产出的原始工件与逐图复核；本地 `local-diagnostic` 永远不是验收证据。
- `android-preflight.yml`：合并后、每夜与手动 dispatch 的非阻塞设施预检；复用长测驱动器的设备配置和安装/启动路径，只执行匿名小探针。

本地诊断通道（`D-216`）必须显式 opt-in，且不放宽设备所有权检查：仍要求恰好一个 `emulator-` 行且 `state=device`，并核实 AVD 名。使用隔离端口 `5038` 的 adb，绝不对默认端口执行 `adb kill-server` / `start-server`；只操作本会话自己启动的模拟器，绝不操作用户 MuMu 的设备。

系统「应用无响应」框（D-369，run 46182410748 的 light-1.0 `wait.xml`、`scroll-probe.xml` 与 light-1.3 `talkback-prefs-before.xml` 就是它）的清除位置是启动帧、每步、每屏标记与每次滑动前，加上 `wait_for`/`wait_for_change` 的轮询帧、TalkBack 偏好页的每次读取与就绪门之后那个 settle 的每轮读面板之前（启用绑定期那一次不在其列：它只清通知弹窗，只尽力而为）：只认包 `android` 与 `android:id/aerr_close`、`android:id/aerr_wait`、`android:id/alertTitle` 三者同时具备的那棵树，只点 Wait（绝不点 Close app），回读证明已关闭才继续，每次按下连同结果记一行到 `system-anr.txt`（`gate` 不读该文件）；标题点名本应用时判红，不当作瞬态；该守卫没有档位开关（`notification_dialog_guard` 只属于通知弹窗守卫），`run()` 的同一套调用也服务 `empty`/`seeded`/`refund`/`p806` 四档。wait 的预算不含清框本身花掉的时间（每次 wait 按清框耗时回补、上限 60 秒，即 `SYSTEM_ANR_WAIT_EXTENSION_S`），累计超过上限即判红并写明这次 wait 清了几次；一步自己的 wait 至少清掉一个系统框而画面始终未变时，该步整步重发一次（`SYSTEM_STEP_REISSUE_BUDGET`，`system-anr.txt` 记一行 `# reissue=…`），再吞即判红，但输入文本与收键盘两步（`InputTextStep`/`DismissImeStep`）从不重发——重发 `input text` 会重复输入，它们第一次被吞即判红。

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

迁移校验、Android driver 编译与全量检查：

```powershell
.\gradlew.bat :ledger-data:verifyCommonMainLedgerDatabaseMigration --stacktrace --rerun-tasks --warning-mode all
.\gradlew.bat :ledger-data:compileAndroidMain --stacktrace --rerun-tasks --warning-mode all
.\gradlew.bat check --rerun-tasks --warning-mode all
```

ktlint 对全部模块的跟踪 Kotlin 源（`.kt`）与模块构建脚本检查：

```powershell
.\gradlew.bat ktlintCheck --stacktrace --rerun-tasks --warning-mode all
```

### Android APK 下载与人工安装

CI 在 `:android-app:assembleDebug` 后上传调试 APK 工件，名称为 `android-debug-apk-<sha>`（保留 7 天）。人工验收必须使用固定 SHA 对应的工件；CI 成功不构成 emulator 人工证据已完成。

```powershell
gh run download --repo <owner>/UnifiedLedger --name "android-debug-apk-<sha>" --dir apk-download
$env:ANDROID_ADB_SERVER_PORT = "5038"   # 隔离 adb：MuMu 占用 5554/5555，本会话只操作自己启动的设备
adb install -r apk-download\android-app-debug.apk
adb shell am start -n com.unifiedledger.android/.MainActivity
```

## Schema 迁移批次清单

升版本号（N→N+1）或扩展被广泛引用的表/类型时，实施批必须穷尽下列落点，并把每个落点纳入写范围。

1. **穷尽枚举三族版本字面量**，逐处标注语义：是「当前版本 → 升」还是「历史边 → 保持」。
   - `assertEquals(N, LedgerDatabase.Schema.version)` 族；
   - `Schema.migrate(driver, …, N)` / `migrate(driver, oldVersion = …, newVersion = N)` 族；
   - `assertEquals(NL, <派生表达式>)` 族，例如 `verification.schemaVersion`、`queryUserVersion(url)`、`currentSupportedSchemaVersion()`。这一族最易漏：命名式 grep 捕不到它，自证时用可执行的宽 grep（`grep -rniE 'user_?version|schema_?version' --include='*.kt' .`，并另搜当前版本字面量）。
2. **fresh-vs-migrated 比较必须比到当前版本的全链**：只迁到某个中间版本再与 fresh（当前版本）比较 schema 文本，升版本后必然不一致；迁移目标用 `LedgerDatabase.Schema.version` 派生，不要硬编码当前版本号。
3. **加列批次沿 `columnInfo` 契约验证**：`ALTER TABLE ADD COLUMN` 无法与 fresh 一行一列 DDL 逐字节相等；仓库冻结的契约是比较 `columnInfo`（列名/类型/非空/主键：`name|type|notnull|pk`，按声明行序；新列位于表尾），禁止要求 `sqlite_master` 文本逐字节一致。
4. **同步改写位置式 INSERT**：`INSERT INTO <table> VALUES (…)` 不给列名时，加列后 SQLite 报 `has N columns but M values were supplied`；加列批必须以受影响表为范围重新 grep 盘点位置式 INSERT 落点，不得复用旧清单的数字。
5. **给被广泛构造的类型加必填字段会打断所有构造点**：新字段一律带 Kotlin 默认值，或把全部构造点纳入写范围（生产代码与测试都要数）。
6. **同步恢复白名单与组合根**：`RESTORE_SUPPORTED_SOURCE_VERSIONS` 在 `android-app/src/main/kotlin/com/unifiedledger/android/App.kt` 与 `desktop-app/src/jvmMain/kotlin/com/unifiedledger/desktop/Main.kt` 两处必须同步扩展；新版本沿 `D-185` 先例为有条件准入。
7. **重生成 ledger-data 分片名单**：新增/重命名 ledger-data 测试类必须重生成 `tools/ci/ledger-data-shards.txt`（覆盖校验逐类比对，漏登会让测试永不执行），并同步 `.github/workflows/ci.yml` 头注释的类数。
8. **登记正式状态文档变化**：`docs/CURRENT_STATE.md`、`docs/ARCHITECTURE.md`、`README.md`、`docs/ROADMAP.md` 中的 schema 版本与迁移文件数属独立文档同步批，不在实施批内改，但必须登记。
9. **新增或重建 DDL 对象时，扫「先 create 当前版再反向降级」的夹具**：这类夹具用 `LedgerDatabase.Schema.create`（当前版本）建库，再逐段反向撤掉新对象来伪造历史版本；新增迁移对象后，它们必须在降级块里把它一并撤掉，否则新增边会在新库上 `CREATE` 撞已存在的对象、整链失败。**该表的探针查询若被产品代码读取，降级只能发生在快照副本上**。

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

以上验证命令与 `.github/workflows/ci.yml` 的 CI 步骤保持一致。修改本地验证步骤时需同步更新 CI 配置；修改 CI 步骤时需同步更新本文档。

每个 job 落一条 `timeout-minutes`：`ledger-data` 分片 60、Python 分片 30、`kotlin-core` 45、`kotlin-migration-verify` 30、`android` 30、`android-unit-tests` 20、`trace` 20、`changes` 5、两个汇总 gate 5。设备侧 workflow 各有自己的预算：preflight 的 apks 30 与 preflight 45，instrumented 的 apks 30 与 shard/fork 60。失控的运行在 5 到 60 分钟内被截断。

**文档快路径（`D-302`）**：PR 的改动全部落在 `docs/**/*.md` 与仓库根 `*.md` 时，`changes` job 判为 `docs`，`Kotlin tests core`、`Kotlin migration verify`、`ledger-data shard N`、`Android compile`、`Android unit tests` 五个 job 不执行（job 级跳过在 GitHub 记为 success，四个必过检查名因此仍被满足）；Python 两片、`Trace scan` 与两个汇总 gate 照常执行。`docs/` 下的非 Markdown 文件（golden 夹具等测试输入）判 `code`。分类器是 `tools/ci/classify-changes.py`，无法判定一律判 `code`。汇总 job **`Kotlin tests` 会用同一提交独立重算分类**，与 `changes` 声明不一致即红。

CI 专属并行与分片：`ci.yml` 把 Kotlin 验证拆成九个 job——`Kotlin tests core` 承担除 `:ledger-data:jvmTest` 与迁移校验之外的全部检查，`Kotlin migration verify` 单独跑迁移校验，`ledger-data shard 1/2/3/4/5` 各承担五分之一，`Android compile` 承担 Android 编译与 APK 生产，`Android unit tests` 并行承担 Android 主机单元测试任务，汇总 job **`Kotlin tests`** 等上述 Kotlin job 与 `Android unit tests` 全部结束（`if: always()`）后按结果放行。分支保护要求 `Kotlin tests` 这个名字，因此**汇总 job 不得改名、不得被跳过**。分片名单见 `tools/ci/ledger-data-shards.txt`；重新生成有两种输入：

- 本机：`python tools/ci/make-ledger-data-shards.py --results ledger-data/build/test-results/jvmTest --out tools/ci/ledger-data-shards.txt --shards 5`；
- 托管 runner 实测：下载该次 run 的 `timing-shard-1`…`timing-shard-5` 工件，拼成 TSV，再 `python tools/ci/make-ledger-data-shards.py --times <tsv> --out tools/ci/ledger-data-shards.txt --shards 5`。

两种输入都按 5 片装箱；测试类增删或改名必须重新生成。两道覆盖校验保证名单不脱节：主 job 以 `--classes` 核对「编译出的测试类 == 名单」，每个分片以 `--shard/--results` 核对「实际执行出结果的类 == 该片名单」（`tools/ci/verify-shard-coverage.py`，任一不符即失败）。

**Python 分片**：`python-shards` 矩阵 1/2 按 `tools/ci/python-shards.txt` 各自运行一组测试模块，`Project docs` 固定由 shard 1 承担；汇总 job **`Python tests`** 等两片全部结束（`if: always()`）后按结果放行。测试模块增删或改名必须用 `python tools/ci/make-python-shards.py` 重新生成，静态校验断言 `tests/python/test_*.py` 的模块集合等于名单且无重复。

**缓存纪律**：`Test` 任务显式排除在构建缓存之外（`outputs.cacheIf { false }`）；缓存只允许服务编译与分析任务，必过检查必须意味着「测试本次真的执行并通过」。

## 文档规则

- 正式文档以中文为主，代码类型、文件名、命令和 API 名称保留英文。
- `PROJECT_MAP.md` 只维护模块、文档、机器工件和验证入口之间的导航关系，不复制业务规则。
- `docs/modules/` 是 `ARCHITECTURE.md` 和当前源码/测试的导航投影，不独立拥有模块边界或业务规则；源码路径只作导航，不把易变类名和函数名写成长期契约。
- `docs/specs/` 下的设计已归档到 `docs/specs/archive/`；新建或实质修改的设计在人工审查时必须标记为 `approved`、`proposal`、`superseded` 或 `historical`。尚未标记的既有设计保留其已在正式文档、决定或 Golden 登记中确认的 authority，并在下次实质修改时分类。
- 确认后的产品行为、账务规则和架构变化必须同步更新对应文档。
- `CURRENT_STATE.md` 只保留当前检查点、阻塞和唯一下一步。
- `docs/ARCHIVE_*.md` 保存历史摘要，不参与正式文档检查；当前事实只写正式文档。
- 文档不得包含本机绝对路径、个人账务数据或临时讨论记录。
- 需求、账务规则、架构、决定、黄金测试和当前状态各自只维护所属职责，避免复制整段内容。

### 语言

本仓的文档写给要据此行动的人。五条：

1. **先事实，后理由。** 一行一件事：谁做了什么、结果是什么；数字、run id、路径照抄。理由跟一句，且是能被检验的那句。
2. **用日常词。** 直接写「做完了」「还没做」「没验证的部分」「用户同意开始」，不用行话。真正的术语保留：`shard`、`golden`、`probe`、`run id`。
3. **名词不叠三层。** 一个短语最多两层修饰；三个以上名词连排就拆成句子。
4. **括号只放证据。** 行号、run id、数字、文件名进括号；自我辩解、免责声明、软化语气不进。
5. **一段一结论。** 结论放第一句；理由留读得懂的那半。

进度日志的新条目按四段写：**做了什么 / 结果数字 / 还没做的 / 下一件**。旧条目按 append-only 不回改。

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

1. 本机不跑测试：受影响模块的聚焦测试、聚合检查、ktlint、迁移校验与 Windows JVM 测试全部由 CI 承担。
2. 运行正式文档验证。
3. 使用 `git diff --check` 检查空白错误，并复核暂存 diff 和工作树状态。
4. 复核提交信息和跟踪文件没有个人数据、本机信息、外部实现、临时计划、会话内容或开发过程署名；可用 `bash tools/ci/trace-scan.sh` 做本地预检。
5. 静态读先行——不启动 JVM、不启动 Gradle，零内存：新增或改名的测试类先扫全包重名，同一包内的私有顶层 `class`/`object` 与公开类一样算重名；ktlint 报错按原文逐条对照实际形态，不凭判断。
6. 推送任务分支并创建 Pull Request；修复轮在每轮修改完成后一次推送，以末次推送的 run 作为 required checks 证据。

## 隐私与测试数据

- 测试默认使用完全匿名的合成数据。
- 本地真实来源、私人配置、来源哈希、账户映射和余额锚点不得进入 Git。
- 外部行为证据只能改写为中立规格和测试，不能复制受限实现。
- 正式代码不得依赖本机绝对路径、本地参考目录或私人配置。
- 日志、异常和测试失败输出不得泄露完整账单、账号、密钥或可识别交易。
