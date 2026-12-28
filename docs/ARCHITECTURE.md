# 系统架构

## 当前状态

仓库包含四个可构建的 Kotlin Multiplatform 共享库模块：`ledger-domain`、`ledger-application`、`ledger-data` 和 `app-ui`。另有 `android-app` 与 `desktop-app` 两个只做平台装配的组合根。12 个 RG 场景的领域、应用和持久化运行时均已进入共享库，`golden/rules-v2/` 已发布全部 12 个 case。

`ledger-data` 使用 SQLDelight `2.3.2`，当前 schema 为 `v48`，迁移文件 `1.sqm`～`47.sqm`（`v1 -> v48`）。`47.sqm` 是 B14 的加性边（`v47 -> v48`）：新建 `recurring_bill_occurrence_supersession` 标记表（旧期次行不删除），并配合稳定的周期身份键（v2 键）支持改期去重与已处理期次保护；`46.sqm` 是 B16 的加性边（`v46 -> v47`）：新建账本作用域的 `suggestion_dismissal` 与 `suggestion_dedupe_state` 两张本地建议状态表，零回填；`45.sqm` 是 B14 的加性边（`v45 -> v46`）：新建周期账单计划、修订、期次、占用、候选、关联、提醒、草稿与自动入账尝试表及其索引；`44.sqm` 是 B13 的加性边（`v44 -> v45`）：新建原币信息注解表 `transaction_annotation_original_amount`（含不可变守卫触发器）与手工创建重放侧表 `manual_create_request_original_amount`；此前 `43.sqm` 是 B12 的加性边（`v43 -> v44`）：新建快捷记账模板表 `quick_entry_template` 与一键记账意图日志表 `quick_entry_one_tap_intent` 及其索引；`42.sqm` 是 `D-376` 的加性边：为 `import_source_record` 增加可空展示列，并新建 `import_payment_account_mapping` 与 `import_merchant_category_memory`。迁移链包含 `ALTER TABLE DROP COLUMN`（SQLite ≥ 3.35.0），Android system SQLite 自 API 34 满足；`ledger-data` 声明 minSdk 34。

技术基线：Kotlin Multiplatform `2.4.20`、Gradle Wrapper `9.5.0`、JDK 21、Compose Multiplatform `1.12.0`、`mochi-compose` `0.7.0`（`io.github.feice11:mochi-{compose,ios,nothing,icons}:0.7.0`）、Material3 `1.9.0`、Android Gradle Plugin `9.3.1`、min/compile/target SDK `34/37/37`。Android 只使用 system SQLite driver；Desktop 使用 `app.cash.sqldelight:sqlite-driver:2.3.2`（JDBC，传递 xerial `sqlite-jdbc` 3.51.3.0）。

## 架构原则

- 账务核心不依赖 Android、Desktop UI、网络、同步、AI 或本地外部参考树。
- Android 与 Desktop 共享完整业务核心，不各自实现账务规则。
- 业务规则通过端口访问持久化、文件和平台能力。
- 解析器、匹配器、约束求解器和未来智能能力只生成候选，不直接写入正式账本。
- 正式交易只能通过应用层的确认用例创建或替换。
- 平台模块负责权限和系统集成，界面层不能修补账务规则。
- 数据迁移和版本替换必须保留来源、审计历史及失败恢复能力。
- `.external/` 和本地参考目录保持只读，不是构建依赖。

## 模块边界

| 模块 | 职责 | 不负责 |
| --- | --- | --- |
| `ledger-domain` | 精确金额、账户、交易、分录、版本、证据值对象和纯业务不变量 | 持久化、平台 API、界面状态 |
| `ledger-application` | 用例、事务边界、确认流程、应用服务和端口 | 具体数据库、文件选择器、窗口或权限 |
| `ledger-data` | 共享持久化、查询、原子写入、schema 迁移和审计历史 | 决定账务规则或绕过应用用例 |
| `app-ui` | 共享界面、纯 UI 状态机、无障碍呈现、导入三步流程，以及 Quiet Ledger 2.0（`DarkLedgerShell` / `QuietLedgerTheme` / `DarkLedgerTheme` + `mochi-compose` 0.7.0） | 数据库、SQLDelight、driver、平台窗口/Activity API、账务规则 |
| `android-app` | Android 组合根、`DarkLedgerShell` 宿主装配、`SharedPreferences` 外观持久化与平台依赖适配 | 复制共享核心逻辑 |
| `desktop-app` | Desktop 组合根、`DarkLedgerShell` 宿主装配、`java.util.prefs.Preferences` 外观持久化与平台依赖装配 | 复制共享核心逻辑 |
| `import-core`（目标） | `SourceRecord` 标准化、解析、来源哈希、去重和导入候选 | 自动确认正式交易 |
| `reconcile-core`（目标） | 分录匹配、证据引用、差异和对账候选 | 修改余额或伪造补平交易 |
| `reporting-core`（目标） | 有效分录重放、余额、收支和其他确定性报表 | 保存独立于正式账本的报表事实 |
| `platform-android` / `platform-desktop`（目标） | 权限、采集、通知、文件、拖放和系统入口 | 账务规则与正式数据写入策略 |

`import-core`、`reconcile-core`、`reporting-core`、`platform-android` 和 `platform-desktop` 仍是目标逻辑职责，不是当前可构建模块。不存在的模块不得被文档或代码当作已实现。

## 依赖方向

以下依赖方向和源码 import 边界由 `PYTHONPATH=tools/python python -m source_rules .` 自动检查。

图例：`[实际]` 是 `settings.gradle.kts` 中六个可构建模块；目标逻辑职责不是 Gradle 模块，图下另列，不表示现有依赖或许可新增依赖。

```text
[实际] android-app / desktop-app ──> [实际] app-ui ──> [实际] ledger-application ──> [实际] ledger-domain
          │                                  └──────────────────> [实际] ledger-domain
          ├──> [实际] ledger-application / ledger-domain
          └──> [实际] ledger-data ──> [实际] ledger-application / ledger-domain
```

目标逻辑职责：`import-core`、`reconcile-core`、`reporting-core` 只依赖领域或应用契约；`platform-android`、`platform-desktop` 的平台能力目标由对应的实际组合根承担。它们都不是可构建模块，图中不为目标职责绘制实际依赖箭头。

- `ledger-domain` 位于最内层，不依赖其他目标模块。
- `ledger-application` 依赖领域类型，并定义外部能力端口。
- `ledger-data`、导入、对账和报表模块依赖领域或应用契约，不反向成为核心依赖。
- `app-ui` 只消费 application 层类型（facade、use case、read projection），不依赖 `ledger-data`、SQLDelight 或 database handle；Android 与 Desktop 组合根统一通过 `LedgerLeaseScope` 与 `Dark*Gateway` 适配器包装 `P503LedgerFacade` 供给 `DarkLedgerShell`，保持同样的持久化隔离边界。
- 平台模块实现系统能力端口，应用组合根负责装配。
- ID、时钟等运行时能力由应用用例通过端口消费；持久化适配器不拥有生成策略。
- 客户端 UI 只能调用应用用例，不直接写数据库或构造绕过不变量的正式分录。
- 模块之间交换稳定 ID、精确金额和带时区的时间，不通过显示名称或备注建立业务关系。

## 运行时能力与时间

ID 与 Clock 都是应用能力。当前源码在持久化 `commitOnce` 的原子首请求 callback 内惰性物化 ID：适配器先 claim 请求并判断 replay/conflict，只有赢得首请求的路径调用应用提供的 factory；精确 replay、identity conflict 和并发失败方不消耗 ID。应用层已有产品 Clock 端口（`LedgerClock`），只供应处理、创建、确认和审计时间。

数据适配器负责原子写入、请求幂等、冲突检测、唯一性和事务恢复；它不能选择生成策略、读取系统时间补写来源事实，也不能把 database handle 提升为应用组合根。Android 与 Desktop 的端口实现由两个组合根装配；组合根只经应用用例调用共享核心。

来源发生、支付、入账、起息和观察时间是不可变来源事实，用户确认的统计时间是独立业务值；运行时 Clock 只供应处理、创建、确认和审计事件自身的时间。任何 adapter、用例或 Store 都不得用当前时间覆盖缺失或已有的来源时间。

## 已实现的关键边界

每项只保留结论和契约链接，实现细节以归档规格和源码为准。

- 演示面（P5-03，`D-120`）：两端只调用应用层读、选项和写用例；精确金额解析在共享应用层复用；commit 后只有逐值匹配的 receipt 可恢复成功，装配失败 fail-closed。契约见[设计](specs/archive/2026-08-30-p5-03-demo-surface-b-implementation-design.md)。
- 目录管理（P7-01，`D-143`）：`catalog_*` 表加性迁移、零回填；应用层持有管理用例、目录投影和每账本单调递增的目录版本；未知或停用引用在写入事务内拒绝。契约见[设计](specs/archive/2026-09-11-p7-01-catalog-management-design.md)。
- 统一录入（P7-02，`D-144`）：类型化草稿经「校验 → 确认快照 → 应用用例 → claim-first 原子提交 → 权威回读」；新意图新 requestId，等价 replay 幂等、同 id 不同内容冲突、Unknown 不自动重试。契约见[设计](specs/archive/2026-09-12-p7-02-entry-foundation-design.md)。
- 看账（P7-03，`D-145`）：有效 kind 读 `COALESCE(canonical_kind, kind)`，统计时间取当前版本 `transaction_version.statistics_at`；月度桶和收支投影是应用层纯函数与只读查询，零 DDL、零写入路径改动。契约见[设计](specs/archive/2026-09-13-p7-03-ledger-view-design.md)。
- 导入与草稿确认（P7-04，`D-146`、`D-376`、`D-381`）：文件访问、解析和确认分离；单文件最多 10,000 条候选，超限类型化失败；展示字段只用于阅读和预填；Android 与 Desktop 均在 `DarkLedgerShell` 中使用三步导入流程，转账确认经 `TransferFlowFormalFactory.dynamic(catalog)` 失败关闭式解析观测账户。契约见[设计](specs/archive/2026-09-14-p7-04-import-draft-confirmation-design.md)。
- 稳定存储、备份与恢复（P7-06，`D-176`、`D-177`、`D-179`、`D-183`、`D-380`）：组合根经 `LedgerRuntimeOwner` 取得活动账本图，全部业务工作在 lease 内执行；备份在 lease 内取一致快照并认证加密；恢复按冻结顺序预检和切换，任一失败零切换；正常导出完成直接展示成功提示，残留警告仅限失败/取消分支。契约见[运行时归属](specs/archive/2026-09-24-p7-06-stable-storage-runtime-owner-design.md)、[备份导出](specs/archive/2026-09-24-p7-06-backup-export-design.md)、[恢复预检](specs/archive/2026-09-25-p7-06-restore-preflight-design.md)、[恢复切换](specs/archive/2026-09-26-p7-06-restore-confirm-switch-design.md)。
- 报表与下钻（P8-06，`D-343`）：复用 `LedgerCurrentStateReadPort` 上的复合 typed 快照；收支判定、日均和日桶换算留在应用层，数据层只加 SELECT-only 命名查询。契约见[设计](specs/archive/2026-11-16-p8-06-report-drilldown-design.md)。
- 呈现（`D-369`、`D-377`、`D-378`、`D-379`）：应用层输出纯显示投影；Android 与 Desktop 统一使用 `DarkLedgerShell` 与 `QuietLedgerTheme`（`mochi-compose` 0.7.0，`UiStylePreset`：`IOS` 默认/失败关闭、`DEFAULT`、`NOTHING` × 浅/深/跟随系统）；旧 `P503App`、`hig/*` 与 `io.github.kyant0:backdrop` 已清退。历史契约见[呈现清理](specs/archive/2026-11-27-android-presentation-cleanup-design.md)、[界面修订](specs/archive/2026-12-11-android-visual-shell-revision-design.md)。
- 本地建议（B16，`T18`）：`46.sqm` 新增账本作用域的 `suggestion_dismissal` 与 `suggestion_dedupe_state` 两张本地状态表并零回填；洞察主题仅通过一张默认折叠的建议卡展示离线规则、依据与只读预填入口，预填只在用户显式确认快速记账后写入；可选智能增强默认关闭且零实时网络。

## 正式数据流

### 手工入口

```text
手工输入 -> 录入候选 -> 用户确认 -> Transaction / Posting
                                      |-> 余额与报表
                                      +-> 对账记录
```

手工输入没有外部来源文件时仍可形成用户确认事实，并保留创建与后续修正历史。

### 导入与自动入口

```text
来源文件或采集事实
  -> SourceRecord
  -> 标准化与去重候选
  -> 解析、匹配或约束候选
  -> 用户确认
  -> Transaction / Posting
       |-> 余额与报表
       +-> 独立对账记录 <-> 外部证据
```

每一层保留前一层引用。候选必须带来源、规则、置信度和待确认字段；重复来源可以补充证据，但不能再次影响余额。

余额与报表从有效分录确定性计算。对账独立关联真实账户分录与证据，只描述核验状态，不回写金额或余额。

### 导入逻辑职责

`import-core` 是目标逻辑职责，不是已存在的构建模块。该职责拥有 normalized source contract、可移植格式解析、source/derived facts 分层、类型化诊断、来源身份和导入候选；应用层拥有批次幂等、确认用例和外部能力端口；`ledger-data` 只实现这些端口的原子持久化、唯一性、查询和审计历史。平台模块负责文件访问、权限和系统集成；平台路径或文件 API 不泄漏为产品 schema。

格式解析与平台文件访问分离。容器致命失败 fail-closed；记录级错误隔离，可靠记录保留，混合批次显式 partial；无效行只产生脱敏类型化诊断，不生成 normalized record。source facts 与 derived facts 分层：方向推断、默认币种、符号翻转、账户映射、分类、交易类型和去重判断属于 derived；金额保持精确十进制和 source scale，来源时间不得由 Clock 补齐。source location 只用于诊断和溯源，不是身份，且不得包含绝对路径、原文件名、原始行、个人标识或底层库异常。

批次 `request_id`、raw source record identity、重复候选和镜像匹配是四个独立关注点。业务指纹只提供重复候选信号，不能静默删除来源或直接复用正式交易。

`reconcile-core` 的状态变化必须先解析到精确且具备资格的真实账户 posting，并通过应用确认/对账用例遵守证据职责。精确 replay 不追加新状态；后到补充证据只追加已批准的 lineage；排他性冲突类型化拒绝且零写入。通道总额比较只生成诊断差额，不能链接证据或代替逐 posting 验收。

## 候选与确认边界

解析器、去重器、匹配器、约束求解器和未来 AI 均属于候选生成能力。它们可以：

- 提取来源字段；
- 识别重复或镜像记录；
- 建议账户、分类和交易关系；
- 给出差异原因和处理候选。

它们不能直接：

- 创建、修改或删除正式交易；
- 无依据补平余额或对账差异；
- 将推断写成来源事实；
- 覆盖用户已经确认的版本历史。

确定性规则只有在用户对该来源或规则明确开启自动确认后，才能通过与人工确认相同的应用用例形成正式账目。

## Python 的位置

Python 只用于旧账迁移、规则原型、来源解析实验和黄金结果基线。个人配置与真实来源场景保持在本地；生产客户端不能调用个人脚本或依赖本地参考目录。Python 中确认过的通用行为通过匿名黄金测试逐项迁移到 `ledger-domain`，不是整套脚本直接嵌入客户端。

## 技术选择状态

| 事项 | 状态 | 当前结论或门槛 |
| --- | --- | --- |
| 共享核心语言与平台 | 已确定 | Kotlin Multiplatform 共享 Android 与 Desktop 的完整业务核心 |
| 客户端策略 | 已确定 | Android 与 Desktop 保持最小可运行、可持续构建的外壳 |
| 平台边界 | 已确定 | 业务核心共享，系统能力和 UI 平台独立 |
| Python | 已确定 | 仅用于迁移、规则原型和黄金结果基线 |
| 运行方式 | 已确定 | 本地优先；同步与 AI 默认关闭且不影响核心验收 |
| 数据库与迁移 | 已确定 | SQLDelight `2.3.2`；Android 只用 system SQLite；Desktop 用 `sqlite-driver:2.3.2`（JDBC，xerial `sqlite-jdbc` 3.51.3.0）；当前 schema `v48`，`1.sqm`～`47.sqm` |
| UI 与导航库 | 部分已确定 | Compose Multiplatform `1.12.0` + `mochi-compose` `0.7.0`（`io.github.feice11:mochi-{compose,ios,nothing,icons}:0.7.0`）；Android 与 Desktop 统一使用 `DarkLedgerShell` / `QuietLedgerTheme`（`IOS` / `DEFAULT` / `NOTHING`）；导航库仍暂缓 |
| 依赖注入方案 | 暂缓决定 | 模块构造关系和测试替身需求稳定后选择 |
| RG-01 Golden JSON decoding | 已确定 | `ledger-application` commonMain 使用 `kotlinx-serialization-json 1.11.0` runtime-only；不启用 compiler plugin，不引入 Ktor |
| 产品运行时 ID | 已确定 | UUIDv7（RFC 9562），在持久化首请求 callback 内惰性物化；Golden 命名空间不是产品默认 |
| CSV/XLSX 解析 | 五来源已定案 | 微信 XLSX（有界最小读取器）、支付宝 CSV（自研）、招行 CSV（自研）、建行 XLS（POI HSSF）、自填模板 XLSX；银行 PDF 待决 |
| 网络库 | 暂缓决定 | 第一个可选网络边界及其安全、离线和替换要求确认后选择 |
| 同步实现 | 暂缓决定 | 本地闭环、版本语义、冲突策略、加密和恢复要求通过验收后选择 |

暂缓决定不列未经比较的候选清单。每项选择必须说明适用模块、许可证、升级与替换成本，并用最小验证证明满足对应门槛后，才能改为「已确定」。
