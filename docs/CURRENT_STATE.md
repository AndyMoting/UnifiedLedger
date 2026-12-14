# 当前状态

## 现在

- 阶段 8「Android 功能与界面深化」已按 `D-367` 完成，固定候选 `dfe98e2bf03aa1971da89e30e5f18834629ac086`；P8-00～P8-07 均有交付和证据。P8-05 的 R1（真机 Excel/WPS 打开）与 R2（TalkBack 语音宣告）仍是已登记的真机例外，不记 PASS。
- 未编号专项「Android 呈现专项」已按 `D-373` 结束：A–D 已交付，E 的 33 屏云端缺证登记为 `E-RES-01`，不记 PASS。A–D 的落地为 #451 `d6d63b84`、#454 `51821c05`、#453 `51db1c12`、#452 `a2d076e3`；E1 取证 rig #455 `ad6531a5`、E2 屏幕覆盖 #457 `88f4958b`。四组合 sweep `46216790677` 只有 `dark-1.3` 过 `gate`。
- 未编号专项「Android 按 iOS-HIG 设计系统重做」已交付 S1–S4：12 个实现 PR（#486–#497，最后落地 `56810b98`），覆盖六屏、其余流程页、三个新页、结果链、外壳、设置、关于和导入审核五面。规格见 [Android HIG 视觉与交互系统设计](specs/archive/2026-12-09-android-hig-visual-system-design.md)（`D-374`；外壳、材质、图标和导航部分已由 `D-375` 取代）。
- Android 界面修订（`D-375`）已完成批 1–3：外壳改为无顶栏 + 悬浮 dock + 悬浮圆钮 + 240dp 抽屉，记一笔改为底部 Sheet，搜索/标签/商家浏览/收支日历/预算配置改为底部 Sheet，其余二级页从右侧推入；管理、设置、关于、交易详情、对账、导入四页、备份/导出/恢复/回收站六页、账户流水/借贷头寸/商家累计/报表钻取/注释编辑六页均已换新。规格见 [Android 界面修订：组件库风格外壳与导航](specs/archive/2026-12-11-android-visual-shell-revision-design.md)。
- 账单导入重做的三批改动已合入 `main`（`eb905ae9`，`D-376`）：
  - `#524`（`90041716`）：SQLite `v43`，新增可读展示字段、`import_payment_account_mapping`、`import_merchant_category_memory`，微信红包与招行/建行已结算退款准入。
  - `#525`（`367a71c8`）：批量绑定账户、兜底分类、预填优先级，路由改为先追加、确认后批量提交。
  - `#526`（`eb905ae9`）：Android 三步导入界面、只看支出/收入筛选、500 条候选分片读、空月首页提示。
- Batch 4 文档精简正在进行：重写正式文档、把项目章程内容合并到 README 和产品需求，并把全部设计规格链接指向 `docs/specs/archive/`。
- schema 当前为 `v43`，迁移文件 `1.sqm`～`42.sqm`（`v1 -> v43`）。全部 12 个 RG case 已在 `golden/rules-v2/` 发布。

## 验证证据

- `.github/workflows/ci.yml` 的四个 required checks：`Kotlin tests`、`Android compile`、`Python tests`、`Trace scan`。
- 本机快速门：设置 `PYTHONPATH=tools/python` 后运行 `python -m project_docs .`，必须 exit 0；可用 `bash tools/ci/trace-scan.sh` 做推送前预检。
- 普通 Android instrumented 回归：63 个用例、19 个测试类，按两片执行；清单与分片见 `tools/ci/android-instrumented-inventory.txt` 和 `tools/ci/android-instrumented-shards.txt`。
- 技术基线：Kotlin `2.4.20`、Gradle Wrapper `9.5.0`、JDK 21、Compose Multiplatform `1.12.0`、AGP `9.3.1`、min/compile/target SDK `34/37/37`。

## 未完成门槛

- `P706-A06` 真实掉电：需要真机，保持 BLOCKED/SIMULATED，不转 PASS。
- Android 呈现专项 E：33 屏云端缺证（`E-RES-01`），在固定候选取得四组合 `gate` 全绿并完成逐图复核后按原判据闭合。
- HIG 重做的设备视觉证据尚未取得：对比度（各档 × 浅深）、`dumpsys gfxinfo` 帧时间、TalkBack 六屏走查、8 步走查截图和真机玻璃观感均无读数，不记视觉 PASS。
- `P8-05` R1/R2、`P8-04` V-6（确认部分与写出失败类型化）和 V-7（maximum 档设备读数）仍是已登记设备例外。
- A03-8b（会话内瞬态读失败后重试）为终态缺证：不记 PASS、分母保留、不排期。
- A-PERF 遗留观察：`OBS-APERF-INPUT-FREEZE` 与 50k 冷读 31.62 s 尚无闭合记录。

## 当前环境

- 16 GB Windows 主机上的 Gradle/Kotlin 验证必须串行，使用单 worker 和 1 GB heap，每次运行后停止 Gradle daemon；命令见[开发规范](CONTRIBUTING.md)。
- Python 核心测试和 `project_docs` 可在 Windows 上运行。
- 使用 adb 时，若本机同时运行 MuMu，必须用隔离端口 `5038`（`ANDROID_ADB_SERVER_PORT=5038`），只操作本会话自己启动的模拟器。

## 唯一下一步

完成 Batch 4 文档精简的复核：确认所有正式文档链接有效、原项目章程已合并删除、`project_docs` 与 Python `unittest` 通过，然后由用户复核并合并。其后按 HIG 规格 §14.3 在真机上补对比度、`gfxinfo` 帧时间、TalkBack 与 8 步走查证据，再由用户实机目检作最终视觉裁决；未取得前不记视觉 PASS。

## 历史

逐阶段历史见[状态历史归档](ARCHIVE_STATUS_HISTORY.md)，决定见[决定记录](DECISIONS.md)和[历史决定](DECISIONS_ARCHIVE.md)，全部设计见[规格索引](specs/INDEX.md)。
