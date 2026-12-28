# 当前状态

## 现在

- 阶段 8「Android 功能与界面深化」已按 `D-367` 完成，固定候选 `dfe98e2bf03aa1971da89e30e5f18834629ac086`；P8-00～P8-07 均有交付和证据。P8-05 的 R1（真机 Excel/WPS 打开）与 R2（TalkBack 语音宣告）仍是已登记的真机例外，不记 PASS。
- Android 呈现专项已按 `D-373` 结束：A–D 已交付，E 的 33 屏云端缺证登记为 `E-RES-01`，不记 PASS。
- Android 按 iOS-HIG 重做已交付 S1–S4（#486–#497，最后落地 `56810b98`），规格见 [Android HIG 视觉与交互系统设计](specs/archive/2026-12-09-android-hig-visual-system-design.md)（`D-374`）。
- Android 界面修订（`D-375`）已完成批 1–3：外壳改为无顶栏、悬浮 dock、悬浮圆钮和 240dp 抽屉；记一笔、搜索、标签、商家浏览、收支日历和预算配置改为底部 Sheet；其余二级页从右侧推入。规格见 [界面修订](specs/archive/2026-12-11-android-visual-shell-revision-design.md)。
- 账单导入重做已合入 `main`（`D-376`）：`#524`（`90041716`）SQLite 第 43 版与可读展示字段；`#525`（`367a71c8`）批量绑定账户、兜底分类、预填优先级，路由改为先追加、确认后批量提交；`#526`（`eb905ae9`）Android 三步导入界面、只看支出/收入筛选、500 条候选分片读和空月首页提示。
- Batch 4 文档精简已合入 `main`：`#527`（`425f3700`）记录 `D-376`、归档决定与规格并精简正式文档；`#528`（`984c9607`）修复创建账户兜底、顶部安全区和目录弹窗。
- 后续交付已合入 `main`：`#529`、`#533`、`#534` 修复目录加载、导入与首页/分析问题；`#535` 完成 21 项 UI/UX 审计修复；`#530`–`#532` 更新源码检查、快速检查、调试预览和开发 APK 流程。
- 当前 Android 入口已由 `#536`（`06de0431`）起经 `#538`–`#544`（`5f742b6f`，`D-377`）切换并推进至 `DarkLedgerShell`；在分支 `feat/quiet-ledger-2-mochi` 上进一步完成 Quiet Ledger 2.0 统一（Wave 1–2）：
  - 界面层统一至 Maven Central `io.github.feice11:mochi-{compose,ios,nothing,icons}:0.7.0`；所有 `UiStylePreset` 取值（`IOS`、`DEFAULT`、`NOTHING`）归一化为同一个 iOS／Mochi 样式与 Warm Paper & Terracotta 统一主题，外观仅保留跟随系统／浅色／深色，并清退旧第三方 Compose 组件库、`io.github.kyant0:backdrop`、`hig/*` 与 `P503App`（`D-378`、`D-384` 取代 `D-382` 的 Midnight Glass／Option C 调色板）。
  - Desktop 端退役独立旧外壳，统一接入 `DarkLedgerShell` 与 `java.util.prefs.Preferences` 外观持久化（`D-379`）。
  - 修复 4 项真机问题：可读/备份导出成功提示语不再混入残留警告（`D-380`）、账本月份选择器移除 `▾` 字符改用矢量箭头图标、账本行副标题移除尾部「统计 ...」噪声、转账导入确认改用 `TransferFlowFormalFactory.dynamic(catalog)` 失败关闭式解析观测账户（`D-381`）。
  - Wave 3 正在推进：本分支新增收支日历与四 Tab 外壳（账本 / 日历 / 洞察 / 资产，`D-383`），接入只读日历网关、控制器、页面与双端组合根；Wallet 叠层卡包、全链路隐私金额掩码、分阶段导入预览进度与官方文档/测试同步继续推进中。
- schema 当前为 `v48`，迁移文件 `1.sqm`～`47.sqm`（`v1 -> v48`）。`47.sqm` 新增 B14 周期账单取代标记表 `recurring_bill_occurrence_supersession` 并配合稳定周期身份键支持改期去重（`v47 -> v48`）；`46.sqm` 新增 B16 本地建议状态表 `suggestion_dismissal` 与 `suggestion_dedupe_state`（`v46 -> v47`）；`45.sqm` 新增 B14 周期账单各表与其索引（`v45 -> v46`）；此前 `44.sqm` 新增 B13 原币信息注解与其手工创建重放侧表（`v44 -> v45`），`43.sqm` 新增 B12 快捷记账模板与一键记账意图日志表（`v43 -> v44`）。全部 12 个 RG case 已在 `golden/rules-v2/` 发布。

## 验证证据

- `.github/workflows/ci.yml` 的四个 required checks：`Kotlin tests`、`Android compile`、`Python tests`、`Trace scan`。
- 本机快速门：设置 `PYTHONPATH=tools/python` 后运行 `python -m fast_check`（依次执行 `source_rules`、`project_docs`、离线契约测试、`trace-scan` 与变更 Kotlin 文件的独立 `ktlint` 检查；提交前可加 `--format` 自动格式化），其中 `project_docs` 与 `source_rules` 均必须 exit 0；推送前也可单独运行 `bash tools/ci/trace-scan.sh`。
- 普通 Android instrumented 回归按 `tools/ci/android-instrumented-inventory.txt` 与分片清单执行。

## 未完成门槛

- `P706-A06` 真实掉电：需要真机，保持 BLOCKED/SIMULATED，不转 PASS。
- Android 呈现专项 E：33 屏云端缺证（`E-RES-01`），在固定候选取得四组合 `gate` 全绿并完成逐图复核后按原判据闭合。
- HIG 重做的设备视觉证据尚未取得：对比度（各档 × 浅深）、`dumpsys gfxinfo` 帧时间、TalkBack 六屏走查、8 步走查截图和真机玻璃观感均无读数，不记视觉 PASS。
- `P8-05` R1/R2、`P8-04` V-6（确认部分与写出失败类型化）和 V-7（maximum 档设备读数）仍是已登记设备例外。
- A03-8b（会话内瞬态读失败后重试）为终态缺证：不记 PASS、分母保留、不排期。
- A-PERF 遗留观察：`OBS-APERF-INPUT-FREEZE` 与 50k 冷读 31.62 s 尚无闭合记录。

## 当前环境

- 16 GB Windows 主机上的 Gradle/Kotlin 验证必须串行，使用单 worker 和 1 GB heap，每次运行后停止 Gradle daemon；命令见[开发规范](CONTRIBUTING.md)。
- Python 核心测试、`project_docs` 和 `source_rules` 可在 Windows 上运行。
- 使用 adb 时，若本机同时运行 MuMu，必须用隔离端口 `5038`（`ANDROID_ADB_SERVER_PORT=5038`），只操作本会话自己启动的模拟器。

## 唯一下一步

在 Quiet Ledger 2.0（`DarkLedgerShell` + `mochi-compose` 0.7.0，`D-378`–`D-383`）基线上完成 Wave 3 各项交付（Wallet 叠层卡包、全链路隐私金额掩码、分阶段导入预览进度、四 Tab 外壳与收支日历的端到端验证），并开展真机端到端验证。设备视觉证据未取得前仍不记视觉 PASS。

## 历史

逐阶段历史见[状态历史归档](ARCHIVE_STATUS_HISTORY.md)，决定见[决定记录](DECISIONS.md)和[历史决定](DECISIONS_ARCHIVE.md)，全部设计见[规格索引](specs/INDEX.md)。
