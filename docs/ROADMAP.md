# 路线图

## 阶段 1：正式文档与规则迁移

建立权威文档，迁移已确认决定与通用账务规则，并完成结构和隐私检查。

- 进入条件：项目目标、迁移边界和隐私要求已经确认。
- 完成条件：九份正式文档职责明确，决定编号可追溯，文档检查通过，当前状态具有唯一下一步。

## 阶段 2：黄金测试冻结

为匿名规则场景和本地真实来源场景写出完整预期交易、分录、余额、统计与对账结果。

- 进入条件：账务规则和决定已完成首次迁移，场景范围及隐私边界明确。
- 完成条件：核心场景具有冻结版本，能够逐交易、逐分录和逐证据比较，不只比较最终总额。

## 阶段 3：共享核心验证

使用纯 Kotlin/Kotlin Multiplatform 实现已冻结的领域模型和用例，并与 Python 基线比较。

- 进入条件：首批黄金场景的输入和完整预期已经冻结。
- 完成条件：黄金场景全部通过，核心不依赖客户端平台、网络、同步或 AI，并能确定性重放余额。
- `RG-01`：create、retry、distinct、7 个拒绝和 `note_update` runtime 已完成；完整 state/report/reconciliation/delta 比较已实现（`Rg01FullStateOracleTest`，8 roots/11 ops/19 states，D-087）；v2 已按 `D-089` A 批发布（`golden/rules-v2/rg-01.json`，8 roots/11 ops/19 states）。
- `RG-02`：`D-071` 批准的 `manual_income` 最小 slice 已完成，包括主创建、重试、2 个变体和 8 个拒绝。`category_rename` 已按 `D-087` 实现最小闭环（append-only name history，schema v18 的 17.sqm）；完整 state runtime 比较已实现（`Rg02FullStateOracleTest`，11 roots/13 ops/24 states）；v2 已按 `D-089` A 批发布（`golden/rules-v2/rg-02.json`，11 roots/13 ops/24 states），transaction correction/CAS 仍待完成。
- `RG-03`：当前冻结范围的 13 roots、20 operations 已完成 outcome、returned IDs、完整 state、deltas 和 status changes 比较，mapping gate 已 approved；v2 工件已发布（`golden/rules-v2/rg-03.json`，`dec854e`，D-086；13 roots/20 ops/33 states）。
- `RG-04`：raw v1 的 26 operations 均有 runtime；全 26 项完整 state/report/reconciliation/delta 比较已合入（`Rg04FullStateOracleTest`，`88c9bfa`，17 roots/26 ops/43 states）；import lifecycle、ownership 和 reconciliation 已实现，v2 已发布。manifest discovery 已登记为 26-operation full comparison。
- `RG-05`：领域、应用与持久化 runtime 及 schema v8 已进入共享库。`D-075` 已批准 17 roots、25 operations、42 complete states 的 expected；共享 `GoldenV2Oracle` 与 `Rg05FullStateOracleTest` 对全部 25 operations 比较完整 state、deltas 和 status changes。这不关闭其他黄金场景或完整产品闸门；`D-075` 也不授权 adapter 实现或 fixture 迁移。v2 工件已按 `D-086` 发布（`golden/rules-v2/rg-05.json`，`dec854e`；17 roots/25 ops/42 states）。
- `RG-06`：Golden Schema v2 契约与语义校验、领域 aggregate、catalog-free validated snapshot rehydration、八 action 应用契约、schema v9/SQLDelight persistence adapter、41-operation full-state replay、fixture rewrite 与 publication 已完成；v2 工件为 `golden/rules-v2/rg-06.json`。
- `RG-07`：contract、expected、adapter、fixture replay、schema v10 migration 与 Kotlin runtime 已完成，49 个 operation 比较完整 state、deltas、status changes；v2 已发布（`golden/rules-v2/rg-07.json`）。
- `RG-08`：冻结 v1、Python 测试与 mapping 之上，`D-084` 已关闭 4 个 mapping gap（`RG08-GAP-01..04`）并完成完整 lending runtime、44-op oracle 与 schema v15 持久化，mapping gate 已 approved；v2 expected 与工件已按 `D-089` B 批发布（`golden/rules-v2/rg-08.json`，44 ops，accepted 6/no_change 13/rejected 25，18 roots/62 states）。
- `RG-09`：runtime/persistence、50-operation v1 比较、严格 9-root/50-operation/59-state v2 oracle、D-065 proof、schema v14 派生 adjustment projection migration 与 closure overlay 已完成，历史 gaps 已 closed，mapping gate 已 approved；v2 已发布（`golden/rules-v2/rg-09.json`）。
- `RG-10`：13 actions runtime、44-op 完整 oracle（accepted 12/no_change 10/rejected 22，14 roots/58 states）与 schema v13 persistence 已完成，mapping gate 已 approved，closure proposal 已登记；v2 已发布（`golden/rules-v2/rg-10.json`，`7cf419a`）。
- `RG-11`、`RG-12`：direct-v2 场景（无 mapping/adapter，expected=冻结契约字节副本）；`D-085` 已实现完整 Kotlin runtime、22-op/12-op oracle 与 schema v16/v17 持久化，closure gate 已 approved（`rg-11-closure-proposal.md` 与 `rg-12-closure-proposal.md`）；v2 工件已发布（`golden/rules-v2/rg-11.json`、`golden/rules-v2/rg-12.json`，`dec854e`，D-086）。
- 跨场景可复用范围限于严格解析、明确确认、request snapshot 与正式账务链；不得提前泛化专项 DTO、表或业务 owner。

## 阶段 4：导入与对账闭环

建立来源适配、标准化、去重、候选确认、证据匹配和差异处理。

- 进入条件：共享核心模型稳定，来源记录、候选、正式账目和对账记录的边界已经由测试证明。
- 完成条件：支持的标准来源能够从导入走到正式账目与可解释对账状态，重复导入不产生重复账目。

## 阶段 5：双端最小外壳与稳定 Android MVP

建立 Android 与 Desktop 可运行外壳，持续编译并调用同一业务核心；在现有稳定技术基线上完成 Android 基础交互。P5-01 至 P5-04.5 已全部交付，阶段 5 收口完成（`D-130`）。阶段 5 收口时基线为 Kotlin 2.4.10、Compose Multiplatform 1.11.1、Material3 1.9.0、min/compile/target SDK 34/36/36。

- `P5-01`：双平台最小外壳契约已批准（`D-117`，contract-only，零实现/零 schema/零生产行为变化）。
- `P5-02`：双平台骨架实施批已交付（`D-118`，`desktop-app`/`android-app` 两组合根、Clock 端口与 UUIDv7 产品 ID；零 schema/迁移变更）。
- `P5-03`：演示面 B 实施批已交付（`D-120`，共享 `app-ui` KMP UI 模块 + 手工支出写路径；实施 `8a0a079`/merge `85a4138`，2026-08-30 推送 `origin/main`；门期间三个缺陷修复提交 `4ee52fa`/`2cde3a7`/`d616d2e` 推送并经 CI 验证；零 schema/迁移变更，schema 维持 v27；Android emulator、Desktop 键盘/焦点和 Android TalkBack 人工门均已通过）。
- `P5-04.1`：三 Tab 基础交互（首页、账户、分析）与新增入口。（已交付，`D-122`，实施 `ce8e517`/merge `d1bc8f3`；零 schema/迁移变更，schema 维持 v27；布局经 `D-123` 调整为 Tab 左组 + 底右圆形新增按钮（`1e7955e`/`ee3f4fd`），并经 `D-124` 悬浮胶囊样式与水平对齐（`f496ea3`/`1a7b4c5`））
- `P5-04.2`：共享状态控制的新增记账全屏编辑页（不引入导航库）；系统返回关闭编辑页，确认/取消行为固定。（已交付，`D-125`，实施 `03c1604`/merge `bc75274`；编辑流状态机 overview/originTab 穿线 + Back 事件 + app-ui backHandler 平台钩子 + Android 稳定 BackHandler；零 DDL/零新依赖）
- `P5-04.3`：完善既有手工支出流程；不新增收入、转账或借贷正式类型。（已交付，`D-126`，实施 `35ae40e`/merge `f5ea663`；编辑页可见关闭入口 + 桌面 Esc 退出对等 + 确认页显示名快照 + UnknownCommit 核对闭环；零 DDL/零新依赖/零新正式交易类型）
- `P5-04.4`：启动、加载、提交和失败状态保持 fail-closed；仅 startup error 或 handoff 前可证明 `commitOnce` 零调用的 `InfrastructureFailure` 可恢复重试，`UnknownCommit`、冲突和领域拒绝禁止自动重试。（已交付，`D-129`，实施 `208e3cf`；启动/加载/提交失败 fail-closed 与恢复重试单一来源；CI 新增 `:android-app:testDebugUnitTest` 步骤）
- `P5-04.5`：Android 与现有 Desktop 回归验证，完成阶段 5 收口。（已收口，`D-130`，Android API 36 模拟器与 Desktop 回归门全过；阶段 5 完成）

`D-119` 已批准 P5-01/P5-02 到 P5-03 的闭环补充契约，D-118 保持已交付；P5-03 演示面 B 已按 approved 规格交付（见上，`D-120`）。P5-04 仅扩展 Android 基础交互，不新增正式交易类型或改变 P5-03 的账务与状态边界。

- 进入条件：共享核心具备稳定调用边界，导入与对账最小闭环通过验收。
- 完成条件：两端可以打开本地测试账本、调用共享用例；Android 基础 Tab、入口、返回、手工支出和失败状态流程通过回归验证。
- 收口声明：阶段 5 已于 2026-09-03 按 `D-130` 完成收口——Android（API 36 模拟器）与 Desktop 回归门全部通过，完成条件逐项满足；下一阶段 P6 待用户门禁（进入条件见阶段 6）。

## 阶段 6：Android 视觉与平台适配

在阶段 5 稳定基线上完成 Android 视觉和平台适配。包括 SDK/工具链证据门、以 `compileSdk 37` 为目标（minSdk 34 保持）；`targetSdk 37` 只有在官方兼容性证据、行为审计和 Android 14-17 回归全部通过后才升级，未通过则保持 targetSdk 36。阶段 6 再验证稳定主皮库双主题、AndroidLiquidGlass/Backdrop、Material3 回退路径，以及 Android 14-17 的设备、性能和人工验收；阶段 5 不提前修改这些依赖。阶段 6 进入条件已满足（D-133）；D1 工具链批完成（compileSdk 37，targetSdk 36 保持）；D2 主题与组件批完成（D-134）；D3 平台回归批完成 Android 14/15/16 模拟器证据与 targetSdk 37 行为审计（D-135），API 37 模拟器回归环境阻塞登记；阶段 6 收口声明：已于 2026-09-11 按 `D-142` 完成收口——Android 14/15/16/17 回归、视觉（Material3 稳定基线 + 玻璃独立回退层）、平台与性能证据、targetSdk 37 升级与真机确认全部通过，完成条件逐项满足；下一阶段 P7（Android 日常工作流）待用户门禁。

- 进入条件：阶段 5 完成，SDK/工具链与目标依赖的官方证据门通过，且有可重复的 Android 基线验收。
- 完成条件：Android 14-17 设备上的视觉功能或稳定 Material3 回退路径、平台证据和性能证据通过验收；玻璃效果失败但回退路径稳定时允许阶段 6 收口，且不阻塞核心账务流程。

## 阶段 7：Android 日常工作流

实现移动端的日常记录、查询、草稿确认和必要的系统入口。

第一组 P7-01（账户与分类目录管理）、P7-02（录入基础）、P7-03（看账）与 P7-04（导入与草稿确认）已按 D-143/D-144/D-145/D-146 交付；P7-05（修错与回收站，D-156）片 1a 基底层已按 D-158 交付至 schema v31，片 1b 产品接线已全量交付并合入 `main`（Piece 1–6，`6f74ee4`/`02af67a`/`cfe0722`/`f814f7a`/`b4d6200`/`5ea7f67`），V-17 Android 人工验收已执行并按 D-181 收口（四项用户可观察期望与 V-16 设备部分 PASS；TalkBack 朗读巡检与再核对入口设备观察两项缺证经用户 2026-09-26 裁决接受延期/替代证据，V-17 判 PASS 含披露；V-19 以会话内人工再核对为满足口径判 PASS，片 1b 验收就此收口）；**P7-05 转账第二切片设计门已按 D-228 批准**（规格 `docs/specs/2026-10-16-p7-05-transfer-correction-slice-design.md`，零 schema；实施已于 2026-10-28 交付：PR #162/#163/#164，见 D-257）；P7-06（整体备份与恢复）五个设计门已批准——06.0/06.A 备份容器格式（D-174）、06.1 稳定存储与 runtime owner（D-176）、06.2/06.B 备份导出（D-177）、06.3/06.C 恢复预检（D-179）、06.4/06.D 恢复确认与切换（D-182 设计门，规格 `docs/specs/2026-09-26-p7-06-restore-confirm-switch-design.md`），其中 06.1 已实施并合入 `main`（`d6cffb6`），但其 Android 启动路径经设备实证存在两项 P0 缺陷（相对库名含路径分隔符致 `StartupError`；主线程阻塞打开致 ANR 并留下 `POINTER_MISSING` 无指针代际）并已修复合入（`0c0b319`，登记 D-178；残余的崩溃窗口归 06.D，06.1 仍非完整 P706-A06 通过）；06.B（备份导出）已实施并合入 `main`（`6c3c415`，跟进修复合并 `a18738f`/`aed0920`；

面向用户的取消控件延期，规格 §9 开放项与未并入 PASS 的验收向量见 `ARCHIVE_STATUS_HISTORY.md`）；**06.C（预检）已按 D-179 规格实施并合入 `main`（merge `3d99b48`，登记 D-180）**；**06.4/06.D（恢复确认与切换）已按 D-182 规格实施、评审、验证并合入 `main`（merge `b9249ad`，登记 D-183；规格 §3 步骤 8 的 reopen 路由经 D-183 最小修订）**——06.C 登记归 06.D 的组合根接线已由 06.D 交付；P7-07 07.T 时间投影技术门已按 D-184 实施并合入 `main`（`4b889a0`，schema v31→v32），P7-07 07.B 预算配置持久化已实施、双独立评审、distinct verifier、受影响全套 + 迁移校验全绿并合入 `main`（merge `e45e2f7`/`bf38b5e`，schema v32→v33，登记 D-185）；07.D 已按 **D-186** 实施、评审、验证并合入 `main`（merge `8f76b2a`，同提交 CI run `36607124109` success；零 schema 变更），**P7-07 由此全部收口**；**P7-08 设计门已批准（D-187**，规格 `docs/specs/2026-09-30-p7-08-tag-merchant-design.md`，merge `3a70e88`），08.A 已按 D-218 实施并合入 `main`（PR #72，merge `8b7c6ae`，schema v33→v34），08.B-1（手工新建原子贯通）已按 D-221 实施、评审、验证并合入 `main`（PR #76，merge `71a4c1b`，schema v34→v35）、08.B-2 已按 D-222 实施、评审、验证并合入 `main`（PR #78，merge `f32bf41`，零 schema 变更）；08.C（多标签筛选、商家月累计与目录管理 UI）已按 D-223 实施、评审、验证并合入 `main`（PR #81，merge `fd165aa401eadccca596cf34f4355f1d11de9601`，零 schema 变更），08.D（联动与恢复）已按 D-224 实施、评审、验证并合入 `main`（PR #83，merge `6ef0d6c476f2faf0efd8f664d9fd7df9f440f594`，零 schema 变更）；

**P7-09 系统入口已交付**：设计门批准（**D-225**，规格 `docs/specs/2026-10-12-p7-09-system-entry-design.md`，零 schema 变更）；四个实施切片全部合入 `main`——`09.0` 导航门 + `09.A` 单文件分享导入（PR #87，merge `da0929e`）、`09.C` 月度小组件（PR #88，merge `f24d136`）、`09.B` 图标快捷方式（PR #89，merge `9a0dfe2`，登记 **D-226**：新增第 4 类中立请求 `OpenImportTab`），`09.D` 平台回归设备取证已完成（41/41 仪器化、冷/热启动目标一致、`exported=false` 可接收系统 `APPWIDGET_UPDATE`、桌面回归；证据 `local/artifacts/p7-09d/`）；**P709-A01..A09 仅 A09 记 PASS（JVM 维度）、A02 部分证据、其余七项无证据**（设备/平台腿完整本尚缺，见残余）。

其后 **P7-04 导入审核 61k 可操作性缺陷 `ACC-D-PERF-01`** 的设计门已按 **D-230** 批准（规格 `docs/specs/2026-10-18-p7-04-import-review-61k-operability-design.md`，J1–J9 裁决，零 schema 变更），当前基线的**设备重测与仪器化归因**已按 **D-231** 登记（61,000 候选库上点导入 Tab 或刷新清单→列表内容可见约 **27–30 s**，劣于 D-169 登记的约 11 s；28 s 窗口内 `Dispatchers.Default` 24.38 s on-CPU、GC 2.13 s、主线程 1.69 s，主线程不是瓶颈；内存仍达标、零 OOM/FATAL/ANR），D-230 J1 机制 (b) 的**实施**已按 **D-232** 交付并合入 `main`（PR #97 `14088ed`：逐批折叠改为按候选连续段单遍折叠，消除整批列投影列表 + `groupBy` map 与累积结果的瞬时共存，3 文件 +288/−7，零 schema 变更，输出逐字节等价；批大小保持 10,000 故 J7/J8 未触发、顺延设备证据批；**该批不声称速度改善**）；**其机制 (b) 后的设备复测已按 **D-234** 登记**——同一 61k 库、`c6526ad` 树 APK（sha256 `3f2bd16b…`）、AVD `ul_p7_d01`/API 36：列表内容可见 **Tab 入口 9 轮中位 23.71 s、刷新入口 6 轮中位 21.22 s**（较 D-231 的 27–30 s 改善约 20%，距 ≤3 s 仍差 ≈7.9×）；**冻结 B2 首帧 0.039–0.059 s 再次被证为骨架帧**（截图实证 12 s 仍「清单尚未加载」、22.6 s 才出现候选行）；**J7 连接持有窗口首个仪器化读数约 40 s**（列表可见后仍继续约 14 s）；`DefaultDispatch` 仍约 26 s CPU、主线程约 1.5 s；内存 ≈137 MB 达标、零 OOM/FATAL/ANR；批大小未调故 J8 未触发；**`ACC-D-PERF-01` 在 61k 仍为 NOT MET**；

此后 **P7-07 验收向量裁决批已按 D-237 登记**：JVM 取证 3 类 43 tests / 0 failures，**P707-A01/A02/A03/A05 判 PASS（JVM 维度）**；A06/A09 部分证据、A04/A07/A08 缺证；**P7-07 整体不判通过**（历史「已收口」仅指实施交付）；此后 **P7-09 验收取证批已按 D-236 登记**：**`P709-A09` 判 PASS**（桌面组合根 JVM 回归 9 类 32 tests / 0 failures，证明 Android 新接口未破坏 common/desktop 装配）；**`P709-A02` 部分证据**（`file://`、无 stream、`SEND_MULTIPLE` 三向量设备侧零写入）；**分享接受路径受 `am` 工具链限制**（系统在 WM lock 下判 permission denied，`adb root` 不改变），A01/A03 需真实分享方 App 才能观测，**不据此判产品缺陷、不记 PASS**；P709 九向量中**仅 A09 记 PASS**；此后 **A-VIS 重复比较快照窄屏可读性批已按 D-235 交付**（PR #101 `82c6886`，3 文件 +419/−8，零 schema/零依赖）：整组确认页**默认全展开**（`PRODUCT_REQUIREMENTS.md:79`/`spec:181`/D-146 义务① 的「执行前逐条列出」义务），卡片级开关初始为「收起全部比较信息」；候选详情页**默认折叠**（无逐条枚举义务），309dp 下比较信息由 ≈14 行降为 **2 行**；展开态逐字原样、折叠态披露精确隐藏长度；两类控件均有 `contentDescription`；三值按钮 `Row`→`FlowRow` 窄屏换行而非竖排；此后 **P7-08 验收向量裁决批已按 D-238 登记**：证据取 CI run `39304086444`（该提交树与 `main` 逐字节相同，merge tree guard zero-action），**P708-A01/A03/A04/A05/A06/A08 判 PASS（JVM 维度）**；A02 部分证据（缺作废交易引用向量与增补平面码点边界）、A07 部分证据（缺目录改名→筛选重请求 seam）、A09 部分证据（缺 50k 与 §10.3 量测）；**P7-08 整体不判通过**（历史「已收口」仅指实施交付）；此后 **P7-06 验收向量裁决批已按 D-239 登记**：**P706-A03/A05 判 PASS**；A01/A04/A06/A07/A10/A11 部分证据（缺来源/候选/对账/置顶/作废面往返、真实掉电、真实 ENOSPC、预算表往返）；A02/A08/A09/A12 缺证（无 WAL 并发快照、无恢复后重放、无跨端传递、无备份规模量测）；**P7-06 整体不判通过**（历史「五切片已收口」仅指实施交付）；**P7-07 补测批已按 D-240 登记**：**P707-A04/A06/A07/A09 判 PASS（JVM 维度）**（修正/作废/恢复/分类修正 × 预算读交叉、Unknown 后真实重开重放、上海月界亚秒/闰年/时区/新旧投影一致、重开与 CATEGORY-scope 备份恢复往返），并修复文件库预算 authority 读取缺陷 `ACC-D-BUDGET-01`（桌面已配置预算月视图曾显示不可用）；**P707-A08（20k/50k 规模量测）仍缺证，P7-07 整体仍不判通过**（PR #110 merge `5b93e1c`，CI run `39762818759`）。当前 `origin/main` 以 `git rev-parse origin/main` 为准（最近登记为 `33a80c3`，2026-10-28）（PR 门禁流：四个 required checks `Kotlin tests`/`Android compile`/`Python tests`/`Trace scan`）。

- 进入条件：阶段 5 完成，且阶段 6 已通过视觉功能或稳定回退路径与平台证据；最小外壳可稳定调用共享核心，关键日常流程已有验收场景。视觉实现失败但回退路径和平台证据通过时，不阻止阶段 7 开始。
- 完成条件：用户可在离线状态完成支出、收入、转账、借贷、草稿确认和账目查询的日常闭环。
- 收口声明：阶段 7 已于 2026-11-05 按 `D-296` 完成收口——完成条件五个要素（支出、收入、转账、借贷、草稿确认、账目查询）各有 PASS 向量与设备读数，向量账 59/62（余 3 = 修订范围完成 2 + `P706-A06` 真实掉电腿，后者为需真机的验收例外，保持 BLOCKED 不转 PASS）。下一阶段入口见阶段 8。

## 阶段 8：Android 功能与界面深化

在阶段 7 的离线日常闭环上，按功能切片完善 Android 的对账、查账、复杂事项、导入导出和报表；每片同时交付可用界面、失败与空态、无障碍呈现和设备验收。阶段方向按 `D-300` 调整，具体产品行为和实施范围由各切片的设计门决定。Desktop 批量工作台保留为待排期方向，现有双端共享核心与 Desktop 可构建外壳继续回归。

- 进入条件：阶段 7 已按 `D-296` 收口；P8 各切片的实现另以获批规格和适用证据门为前提。
- 规划切片：`P8-00` 范围与界面基线 → `P8-01` 账户对账 → `P8-02` 搜索与筛选 → `P8-03` 复杂事项入口 → `P8-04` 自填资料导入 → `P8-05` 用户可读导出 → `P8-06` 报表与下钻 → `P8-07` 整体验收与收口。编号表示规划顺序，不自动批准每片的字段、账务语义、文件格式、迁移或实现。
- 当前进度：`P8-00` 已按 **`D-305`**（2026-11-10）收口——基线规格 `D-301`（2026-11-08）批准，外壳批 `879ba76d`、b2 `1a098b2a`、b3 `8fbc85fb`、b4 三片（`f9a17b80`／`cfb999f2`／`4cb91192`）均已合入 `main`，验收向量 8/8；V-8 判 PASS 含三项披露（见 `D-305`），其中横带一项已由 `D-306` 闭环、首页空态文案一项已由 `D-307` 修复，仅余 TalkBack 仅取语义树一项。`P8-01` 设计门已按 **`D-308`**（2026-11-11）批准 `P8-01a` 规格（账户对账队列 + 证据投影绑定 + 转账腿确认 + 审计回看，零迁移、零 schema 变更；读面资格派生同步改为「真实资产/负债分录无对账行即待对账」），其四个实施批已全部合入 `main`（i1 读面 `51c3c432`、i2 绑定/候选/确认 `f08ed5aa`、i3a 界面与两个读模型 `f830e08c`、i3b 字号机扩屏 `aea9de00`），V-10 由 CI 模拟器上的 instrumented 链路证明关账（`2fce1d5b`）；`P8-01b`（扩面到全部真实资产/负债分录）已按 **`D-309`**（2026-11-11）批准并交付（PR #305 squash = `254a21d7`），**零迁移**（v36→v37 回填取消）、报告读面 oracle-only；其验收向量 V-12…V-19 由 JVM 真库测试承载，V-15/V-20 由既有测试面承载，设备侧由扩面后重跑的 Android instrumented 链路证明。

  `P8-02`（搜索与筛选）设计门已按 **`D-310`**（2026-11-11）批准，规格 `docs/specs/2026-11-11-p8-02-search-filter-design.md`：零迁移（schema 停 v36）、独立结果面、关键词三臂（备注/商家名/分类名）、性能首次标定、日历归 `P8-06`；**i1 读面**（PR #308 `fa4e3262`）与 **i2a 结果面**（PR #310 `79c6ee1c`，含分析页筛选入口退役）均已交付，零迁移；**i2b 设备腿亦已交付**（#312 `610099d9` 字号机四面屏与种子时钟相对、#313 `015be2a1` 设备侧 61k 夹具与按需计时通道），V-8 首轮设备基线 **448.2 ms**（run `43075174195`）与 V-9 的 1.3× 读数（run `43060066555`）均已登记，V-8 的「首屏渲染完成」终点本 rig 未取得（已登记）。**`P8-02` 已按 `D-311` 收口：V-1…V-12 全 PASS 含披露**，实施五批（#308/#310/#312/#313 + 三次状态同步）均四门全绿、零迁移。`P8-03` 设计门已按 **`D-312`**（2026-11-12）批准（首门 = 退款到账手工入口），其 i1（数据层 + 应用层 + 一次加性迁移 **v36→v37**）已合并（PR #317 squash = `0f42086d`），数据与应用侧验收由 JVM 真库向量、fresh-vs-migrated 元数据全等与 migration verifier 承载，UI 入口与共享结果族（PR #320 squash = `7d32bc27`）、字号机 V-14 设备腿（PR #321 squash = `5a67f9e6`）与 1.3× 类型行修复（PR #323 squash = `2a65e879`）亦已交付；V-15 基线 20k 首屏 160.8 ms / 50k 330.7 ms 已登记。**`P8-03` 已按 `D-313` 收口：V-1…V-19 全 PASS 含披露**（V-14 的 TalkBack 巡检未做）。

  **`P8-04` 已交付（2026-11-15）**：规格 `docs/specs/2026-11-14-p8-04-self-entry-import-design.md`（approved v1，Revision v2），六批 i1 `75eb8ef8`（#350）／i2 `b705ddc5`（#353）／i3a `b212be7c`（#356）／i3b `edb74925`（#359）／i4a `a31d6057`（#360）／i4b `8d4fe5c8`（#363）已合入 `main`；向量依据分布见 `ARCHIVE_STATUS_HISTORY.md`「已完成」条（V-6 设备链未含确认腿与失败类型化、V-7 的 maximum 档设备读数未取得）。**`P8-05` 设计门已按 `D-331`（2026-11-15）批准**（规格 `docs/specs/2026-11-15-p8-05-readable-export-design.md`，**revision 2**，批 a 期间更正为 revision 3），三批已全部合入 `main`：批 a 列契约与流式写出器 `0b85f269`（#370，逐类型呈现表 D-E4/D-E5、inlineStr 直写、加性命名查询、真库核对）、批 b 双端接线与平台桥 `c9cdaaba`（#375，抽屉入口三态探针、独立 SAF/桌面保存端口、类型化横幅与 liveRegion、D-E12 flush 折叠）、批 c 设备链 `12635a6f`（#378，SAF 全链成功/取消/中途写出失败、2k/50k 读数、TalkBack 结构腿、双清单 57 case/14 类）；V-1…V-7 由 JVM 与 app-ui commonTest 承载并落证（V-3/V-4 另有批 c 设备腿），**V-9（真机 Excel/WPS 编辑器）→ registry R1、V-8（TalkBack 语音宣告）→ registry R2** 各登记一项设备后续腿（`docs/specs/2026-11-15-p8-05-readable-export-device-evidence-registry.md`），故 `P8-05` 记为**已交付（含两项已登记设备后续腿）**、不记无条件收口；另登记一处规格/实现差异——XLSX 包实为五 part（四静态 part + `sheet1.xml`，`D-E3` 弃 sharedStrings 池所致），规格 §5 V-5「六 part」与 jvmTest 方法名沿用的六数待恢复时裁决。

  `P8-06` 报表与下钻的设计已按 **`D-343`**（2026-11-17）批准（规格 `docs/specs/2026-11-16-p8-06-report-drilldown-design.md`，approved v1；**批 a 读面已实现（PR #400 squash = `d029a30e`，四门与合并树守卫全绿，零新增 DDL）；查询版本自证与 facade 只读访问器基础批已落地（PR #404 squash = `0facb7f`，四门与合并树守卫零动作，零 schema/DDL）；账户流水换读源批已落地（PR #407 squash = `577fd39a`，四门与合并树守卫零动作，零 schema/DDL，`app-ui` 账户面已改读账户分录分页）**；批 1–6、报表/日历呈现、typed `returnTo` 批 2（搜索面往返）、身份与余额修订与设备证据已全部落地（按 PR 号，非合并序：#413 `021682a6`／#415 `3b65c900`／#417 `c6e4b690`／#418 `808a1349`／#419 `fcab9518`／#420 `3c7882c1`／#421 `36ec7ce4`／#422 `082b7b49`／#423 `7accf08a`／#424 `a3adfd14`／#425 `f4306957`／#426 `c2779fbd`，最后落地 `412c9dbc`），`P8-06` 已按 `D-364`（2026-11-24）收口：V-1…V-19 全 PASS（V-12 由设备 run `45233075019` 取证）。**P8 线已于 2026-11-16 恢复**（用户指令）；`P8-05` 的最后落地为 `12635a6f`。

  **`P8-07` 验收设计已按 `D-363`（2026-11-22）批准**（[规格](specs/2026-11-22-p8-07-stage-acceptance-design.md)，approved，仅设计批准）；实施与阶段验收已按 `D-367`（2026-11-26）在固定候选 `dfe98e2bf03aa1971da89e30e5f18834629ac086` 上收口，八组证据与例外见 `D-367`，此处不复述读数。

- 完成条件：用户能在 Android 离线查找账目、按合格真实账户分录核对证据、完成本阶段获批的复杂事项、导入自填资料、取得用户可读导出，并从权威账本查看可下钻报表；这些流程的正式效果、失败恢复、长账本可操作性与关键页面的视觉和无障碍表现均有可重复证据。若设计门裁剪范围，先同步修订本完成条件，再判阶段收口。
- 收口与例外：阶段 8 已按 `D-367`（2026-11-26）在固定候选 `dfe98e2bf03aa1971da89e30e5f18834629ac086` 上收口；八组强制证据、残余与例外登记见 `D-367`，本路线图不复述读数。`P8-06` V-12 与批 7 已按 `D-364`（2026-11-24）收口（V-1…V-19 全 PASS，V-12 由设备 run `45233075019` 取证，最后落地 `412c9dbc`）；仅 `P8-05` R1/R2 为真机例外，仍记缺证、不记 PASS，取得合格真机证据后按原向量闭合。

### 未编号专项：Android 呈现专项（已按 D-373 收口）

阶段 8 收口后新增的未编号专项，承接 `D-301` 未落地的显示差距与 `D-311` 登记的裸 UTC 时间戳口径（`D-369`）。分批为 A 契约与呈现基座、B 主 Tab、C 二级页面、D widget/图标、E 设备证据与收口。截至 2026-11-29 的读数：A–D 已交付（#451／#454／#453／#452），E1 取证 rig（#455）与 E2 屏幕覆盖（#457）已落地（18 屏）；`ed8be2bf` 的四组合 sweep `46216790677` 仅 1/4 组合过 `gate`（只有 `dark-1.3`），逐屏窗口失败与 rig 残余见 `D-370`。**本专项已按 `D-373`（2026-12-08，用户裁决）收口**：E 以「未发现产品缺陷 + 云端窗口失败明确吸收」结项，33 屏缺证登记为 `E-RES-01`、不记 PASS；该残余在固定候选取得云端四组合 `gate` 全绿并完成逐图复核后按原判据闭合。

### 未编号专项：Android 按 iOS-HIG 设计系统重做（`D-374` 批准；S1–S4 已交付，外壳/材质/导航由 `D-375` 取代）

> 2026-12-12：本专项的外壳、材质、图标与导航四部分已被 [Android 界面修订：组件库风格外壳与导航](specs/2026-12-11-android-visual-shell-revision-design.md)（`D-375`）取代，且该规格的批 1、批 2 与批 3 的页面迁移均已合并（16 个 PR：`#500`–`#517`）；本节的实现记录保留为历史依据，其账务呈现与显示契约部分继续生效。

用户 2026-12-09「开批 S0」后新增的未编号专项，承接 2026-12-08 起的设计系统先行裁决：把 Android 端整套 Compose 呈现换成 iOS 27 / Liquid Glass 范式的视觉与交互，桌面保持 P8 呈现。设计规格 = [Android HIG 视觉与交互系统设计](specs/2026-12-09-android-hig-visual-system-design.md)（approved，`D-374`）；S0 文档批已交付规格、决定与文档同步。实施分五个切片（S1 设计基座：语义 token、HIG 字号/形状、图标、设计族开关、玻璃引擎、动效 token、设置端口）→ S2 外壳、设置与材质 → S3 六屏与记账 Sheet → S4 其余流程页 → S5 八步走查证据、对比度/性能/无障碍收尾与状态文档。**S1–S4 已交付 12 个 PR**（#486–#497，最后落地 `56810b98`）：六屏、其余流程屏、三个新页（借贷头寸、商家累计、标签/商家浏览）、结果链、外壳/设置/关于与导入审核五面均已消费 HIG token 与组件，P8 分支与桌面呈现不变；**S5 只做证据收尾与状态文档同步，零产品代码**。切片之间不设用户裁决门，只设工程门：每切片一个 PR、四项必过、squash 合并、合并树守卫零动作。不变量 = `D-369` 显示契约与既有 `*PresentationTest` 断言（28 个文件 / 2,181 次 `assert*` 调用）不改、零账务语义、零 schema/迁移/DDL、零新增第三方依赖、生产无演示数据；回退 = Android 组合根改回 `P8`。

### 待排期：Desktop 批量工作台

Desktop 仍承担批量导入、密集审核、规则维护和差异处理的产品职责；其正式阶段、进入条件和完成条件在重启排期时另行裁决。`D-299` 撤销的旧 P8 批量导入规格不恢复为实施依据。

## 阶段 9：可选同步和 AI 扩展

在核心闭环稳定后评估并实现可关闭、可替换的同步与智能辅助能力。

- 进入条件：阶段 8 的 Android 离线流程稳定，数据导出、版本历史、隐私边界和失败恢复已经验证；可选扩展保持共享核心的双端兼容，不以待排期的 Desktop 工作台 UI 为前提。
- 完成条件：扩展能力默认关闭，关闭后核心验收不受影响；开启后不能绕过正式账本规则和用户确认边界。

## 阶段约束

阶段按顺序推进。每一阶段必须以可重复验证的结果满足完成条件，才能进入下一阶段；新想法不能跳过当前闸门，后续能力不得破坏更早阶段的不变量和离线可用性。
