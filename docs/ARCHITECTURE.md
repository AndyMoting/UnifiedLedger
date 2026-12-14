# 系统架构

## 当前状态

仓库包含四个可构建的 Kotlin Multiplatform 共享库模块：`ledger-domain`、`ledger-application`、`ledger-data` 和 `app-ui`。另有 `android-app` 与 `desktop-app` 两个只做平台装配的组合根。12 个 RG 场景的领域、应用和持久化运行时均已进入共享库，`golden/rules-v2/` 已发布全部 12 个 case。

`ledger-data` 使用 SQLDelight `2.3.2`，当前 schema 为 `v43`，迁移文件 `1.sqm`～`42.sqm`（`v1 -> v43`）。`42.sqm` 是 `D-376` 的加性边：为 `import_source_record` 增加可空展示列 `counterparty_text`、`item_text`、`payment_method_text`、`remark_text`、`account_link_key`，并新建 `import_payment_account_mapping` 与 `import_merchant_category_memory`。迁移链包含 `ALTER TABLE DROP COLUMN`（SQLite ≥ 3.35.0），Android system SQLite 自 API 34（Android 14）满足；`ledger-data` 声明 minSdk 34。

技术基线：Kotlin Multiplatform `2.4.20`、Gradle Wrapper `9.5.0`、JDK 21、Compose Multiplatform `1.12.0`、Material3 `1.9.0`、Android Gradle Plugin `9.3.1`、min/compile/target SDK `34/37/37`。Android 只使用 system SQLite driver；Desktop 使用 `app.cash.sqldelight:sqlite-driver:2.3.2`（JDBC，传递 xerial `sqlite-jdbc` 3.51.3.0）。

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
| `app-ui` | 共享界面、纯 UI 状态机、无障碍呈现、导入三步流程和 HIG/P8 呈现适配 | 数据库、SQLDelight、driver、平台窗口/Activity API、账务规则 |
| `android-app` | Android 组合根、HIG 呈现和平台依赖装配 | 复制共享核心逻辑 |
| `desktop-app` | Desktop 组合根、P8 呈现和平台依赖装配 | 复制共享核心逻辑 |
| `import-core`（目标） | `SourceRecord` 标准化、解析、来源哈希、去重和导入候选 | 自动确认正式交易 |
| `reconcile-core`（目标） | 分录匹配、证据引用、差异和对账候选 | 修改余额或伪造补平交易 |
| `reporting-core`（目标） | 有效分录重放、余额、收支和其他确定性报表 | 保存独立于正式账本的报表事实 |
| `platform-android` / `platform-desktop`（目标） | 权限、采集、通知、文件、拖放和系统入口 | 账务规则与正式数据写入策略 |

`import-core`、`reconcile-core`、`reporting-core`、`platform-android` 和 `platform-desktop` 仍是目标逻辑职责，不是当前可构建模块。不存在的模块不得被文档或代码当作已实现。

## 依赖方向

```text
android-app  -> platform-android  --+
                                     |
desktop-app  -> platform-desktop  --+--> app-ui --> ledger-application --> ledger-domain
                                     |                    ^                 ^
                                     +--------------------|-----------------+
                                                          |
ledger-data -----+----------------------------------------+
import-core -----+
reconcile-core --+
reporting-core --+
```

- `ledger-domain` 位于最内层，不依赖其他目标模块。
- `ledger-application` 依赖领域类型，并定义外部能力端口。
- 数据、导入、对账和报表模块依赖领域或应用契约，不能反向成为核心依赖。
- `app-ui` 只消费 application 层类型（facade、use case、read projection），不依赖 `ledger-data`、SQLDelight 或 database handle；两端组合根把装配好的 `P503LedgerFacade` 交给它。
- 平台模块实现系统能力端口，应用组合根负责装配。
- ID、时钟等运行时能力由应用用例通过端口消费；持久化适配器不拥有生成策略。
- 客户端 UI 只能调用应用用例，不直接写数据库或构造绕过不变量的正式分录。
- 模块之间交换稳定 ID、精确金额和带时区的时间，不通过显示名称或备注建立业务关系。

## 运行时能力与时间

ID 与 Clock 都是应用能力。当前源码在持久化 `commitOnce` 的原子首请求 callback 内惰性物化 ID：适配器先 claim 请求并判断 replay/conflict，只有赢得首请求的路径调用应用提供的 factory；精确 replay、identity conflict 和并发失败方不消耗 ID。应用层已有产品 Clock 端口（`LedgerClock`），只供应处理、创建、确认和审计时间；具体用例的接入点由各用例签名决定。

数据适配器负责原子写入、请求幂等、冲突检测、唯一性和事务恢复；它不能选择生成策略、读取系统时间补写来源事实，也不能把 database handle 提升为应用组合根。Android 与 Desktop 的端口实现由两个组合根装配；组合根只经应用用例调用共享核心。

来源发生、支付、入账、起息和观察时间是不可变来源事实，用户确认的统计时间是独立业务值；运行时 Clock 只供应处理、创建、确认和审计事件自身的时间。任何 adapter、用例或 Store 都不得用当前时间覆盖缺失或已有的来源时间。

## 已实现的关键边界

### P5-03 双端演示面（`D-120`）

`ledger-application` 按 ledger 隔离并只投影当前交易版本：`ledger-data` adapter 只返回 ledger-signed current rows 与 request/snapshot/receipt 关系；application 以组合根注入的同一 `LedgerCatalog` snapshot 校验账户归属、kind 和币种，投影可用付款账户/叶子分类选项，并派生正常余额展示符号。UI 只调用 read/options/write 用例。精确金额由共享 application wrapper 复用 domain `parseExactDecimal`，两端不复制 parser；每个 draft/save intent 使用独立平台 UUIDv7 request ID。commit handoff 后的异常采用 snapshot-aware resolution：只有逐值匹配的 receipt 可恢复成功，snapshot conflict 映射稳定冲突，absent/unavailable 保持 unknown 且不得自动重试。装配失败时 fail-closed，只提供 Retry/Exit。契约见 `docs/specs/archive/2026-08-30-p5-03-demo-surface-b-implementation-design.md`。

### P7-01 目录管理（`D-143`）

产品账户/分类目录由 `ledger-data` 持久化（非 `rgXX_` 前缀的 `catalog_*` 表，加性迁移、纯建结构零回填，旧库由幂等 bootstrap 承接）。`ledger-application` 拥有管理用例、目录投影与每账本单调递增的目录版本（`expectedCatalogVersion` 乐观并发）。两端组合根装载同一权威目录，统一供应选项、写入、读取与汇总，管理成功后无需重启刷新。引用未知或已停用对象的提交在写入事务内校验并类型化拒绝。契约见 `docs/specs/archive/2026-09-11-p7-01-catalog-management-design.md`。

### P7-02 统一录入（`D-144`）

`app-ui` 的编辑流以类型化草稿（`EXPENSE/INCOME/TRANSFER/LEND/COLLECT`，默认 `EXPENSE`）承载类型判别，只消费 `ledger-application` 类型。数据流固定为「校验 → 明确确认快照 → 应用用例 → claim-first 原子提交 → 权威回读」；每个新意图分配新 requestId，等价 replay 幂等、同 id 不同内容冲突、Unknown 不自动重试。手工转账复用领域 `createOwnAssetAccountTransfer` / `createOwnAssetPrincipalTransfer`，手工借贷复用 `LendingPosition` / `LendingSettlement` 并增加产品侧往来对象目录、对象级本金查询和按对象时间单调校验；不复用 RG-08 回放来源编排，不生成银行证据。P7-01 的目录准入扩展到全部新类型，在写入事务内重校验。契约见 `docs/specs/archive/2026-09-12-p7-02-entry-foundation-design.md`。

### P7-03 看账（`D-145`）

看账只读边界以新增命名查询和端口方法扩展：有效 kind 读 `COALESCE(canonical_kind, kind)`，双时间与当前版本备注进入投影；月度桶、普通收支分类和对账资格投影是 application 纯函数与只读查询，零 DDL、零账务写入路径改动。有效统计时间取当前版本 `transaction_version.statistics_at`，不读 `formal_transaction_metadata`。月度投影逐币种携带普通收入、净支出和结余；流水按统计时间倒序稳定排序。契约见 `docs/specs/archive/2026-09-13-p7-03-ledger-view-design.md`。

### P7-04 导入与草稿确认（`D-146`、`D-376`）

导入的文件访问、解析和确认分离。`app-ui` 定义文件选择与有界读取端口；平台组合根实现系统文件选择（Android SAF、Desktop 文件对话框），不保存文件副本，也不长期保留系统引用。文件身份是每次选择生成的不透明随机句柄；文件名只作当次显示，不进入身份、持久化或去重。内容诊断哈希只作交叉校验，不构成身份。单文件最多接收 10,000 条候选，超限类型化失败并给出实际数，绝不静默截断。

`ledger-application` 持有格式能力矩阵和解析器：微信 XLSX、支付宝 CSV、招商银行 CSV、建设银行 XLS、自填资料模板 XLSX。微信生产读取使用 jvmMain 的有界最小 XLSX 读取器（`java.util.zip` + `javax.xml.parsers`）；Apache POI XSSF 只保留 jvmTest 造数；`poi` HSSF 留给建行 XLS。支付宝与招行使用自研 CSV 解析器。

`D-376` 增加导入预览的应用端口：`ImportPreviewPorts`、`ImportAccountLinkReadPort` / `WritePort`、`ImportMerchantMemoryPort`、`ImportSessionPrefillReadPort`、`ImportLatestMonthReadPort` 和 `ImportFallbackCategoryPort`。展示字段只用于阅读和预填，不进入 `ImportSourceFacts`、`ImportContentFingerprint`、去重或日志。`import_payment_account_mapping` 保存格式级账户绑定，`import_merchant_category_memory` 保存格式级商家/分类记忆。`EnsureImportFallbackCategory` 按当前目录规则惰性创建「其他支出」「其他收入」「微信红包」，已有可用分类时零写入复用。

预览分页读使用候选连续段单遍折叠。候选 id 集合按 `500` 条分片读取，因为 SQLite 的绑定参数上限随平台/构建而异（最旧支持构建 `999`，较新构建 `32,766`）；`500` 让 10,000 条候选保持 20 条查询，且整次遍历在同一个读事务内。`onlyExpenseAndIncome` 过滤下沉到候选边界子查询并在 `LIMIT` 之前执行，页面不会因排除项与包含项交错而变短。完成对话框的「已导入月份」由 `latestImportStatistics` 查询只取当前有效、由导入创建的最新交易统计月；无导入返回 `null`。

路线修订采用「先追加、确认后批量提交」两步：路由决定先追加保存，只有用户确认后才按路线批量创建正式账目。Android 使用三步 HIG 流程（入口 → 账户绑定 → 预览）；Desktop 的 `P8` 继续使用既有导入流程。契约见 `docs/specs/archive/2026-09-14-p7-04-import-draft-confirmation-design.md`。

### P7-06 稳定存储、备份与恢复（`D-176`、`D-177`、`D-179`、`D-183`）

组合根不直接持有裸 facade，而是经 `LedgerRuntimeOwner`（`app-ui` commonMain）取得活动账本图。owner 以单活动图、generation 和 operation lease 承载 `quiesce()` / `closeActiveGraph()` / `reopen()`；全部业务工作必须在 lease 内执行，落地点按 generation 丢弃陈旧结果；`LedgerLeaseScope` 使裸 facade 在结构上不可达。存储侧由两端组合根提供稳定存储：Android 使用应用私有代际目录，Desktop 运行期解析用户数据目录；旧路径以「复制 → fsync → 打开读回 → 发布原子指针 → 后删旧」非破坏式升级，并禁止静默空库。

备份导出在 operation lease 内执行：受控连接上 `VACUUM INTO` 取一致快照，第二次只读打开对快照文件执行 `PRAGMA integrity_check`，再以两遍有界（64 KiB）hash-then-encrypt 写认证加密容器，并流式投递到用户所选目标。快照、KDF、加解密和投递全部在 UI 线程外执行。Android 侧按绝对路径只读打开快照，不经 helper/schema/version 逻辑；损坏快照以类型化 fail-closed 浮出且文件原样未动。

恢复预检在 `ledger-application` 做认证前容器解析与流式认证解密，在 `ledger-data` 做隔离严格迁移，在共享 `app-ui` 做有界来源、格式/大小检查、磁盘前置检查、私有暂存、认证后摘要、`user_version` 和多 owner 身份清扫。恢复确认按冻结顺序执行：四项重校验任一失败即拒绝零切换，`quiesce`/`close` 被阻即推迟拒绝零切换，指针发布前失败则指针字节不变，发布后失败按持久 switch journal 回滚，回滚也失败报 `RecoveryRequired` 且不循环初始化。原子活动指针切换经 `LedgerRuntimeOwner` 的 `GenerationSelection.Explicit` 与 `openGenerationForSelection` 分派；`POINTER_MISSING` 恢复由 `PointerMissingRecoveryUseCase` 承载。契约见 `docs/specs/archive/2026-09-24-p7-06-stable-storage-runtime-owner-design.md`、`docs/specs/archive/2026-09-24-p7-06-backup-export-design.md`、`docs/specs/archive/2026-09-25-p7-06-restore-preflight-design.md` 和 `docs/specs/archive/2026-09-26-p7-06-restore-confirm-switch-design.md`。

### P8-06 报表与下钻（`D-343`）

读取经既有 `LedgerCurrentStateReadPort` 上的复合 typed 快照方法（默认 fail-loud、每请求一次读事务、带 `expectedCatalogVersion`），不新增公开端口，也不把账户读挂到对账端口。普通收支判定、日均和当地时间日桶换算留在 `ledger-application`（唯一判定点 + 纯函数）；`ledger-data` 只新增 SELECT-only 命名查询，不承载 kind 白名单或符号折叠。`app-ui` 只消费 application 层类型与只读载荷状态（显式六态，缺载荷不渲染成零）。账户资金流水主行按批准的局部显示例外显示「资金发生日期」，其他面仍显示账目统计时间。契约见 `docs/specs/archive/2026-11-16-p8-06-report-drilldown-design.md`。

### 呈现：Desktop P8 与 Android HIG（`D-369`、`D-374`、`D-375`）

`ledger-application` 的纯显示投影输出中文业务类型、`Asia/Shanghai` 业务时间、精确金额与币种代码、分类稳定 ID/当前名/层级路径、首页标题与角标决策、真实分录汇总和有理数占比；投影不读 SQL、不写账本、不改 schema。`app-ui` 以 `LocalUiPresentationProfile` 下传呈现 profile，`P503App` 默认 `LEGACY`，Android 组合根显式传 `ANDROID`，桌面组合根不传。

Android 的视觉外壳使用 HIG 设计族：无顶栏、悬浮 dock、悬浮圆钮、抽屉、底部 Sheet、推入宿主和结果页；Desktop 保持 P8 呈现。两端共享屏幕内容与状态机，只切换纯显示决策。`D-375` 取代了早先 HIG 规格中外壳、材质、图标和导航的部分；账务呈现与显示契约继续生效。契约见 `docs/specs/archive/2026-11-27-android-presentation-cleanup-design.md` 和 `docs/specs/archive/2026-12-11-android-visual-shell-revision-design.md`。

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

`import-core` 当前是目标逻辑职责，不是已存在的构建模块。该职责拥有产品定义的 normalized source contract、可移植格式解析、raw/source facts 与派生字段分层、类型化解析诊断、来源身份、重复候选和导入候选生成；应用层拥有批次/命令幂等、确认用例和外部能力端口；`ledger-data` 只实现这些端口的原子持久化、唯一性、查询和审计历史。平台模块负责文件访问、权限和系统集成；平台路径或文件 API 不泄漏为产品 schema。

格式解析与平台文件访问分离。input/container fatal failure fail-closed；record 级错误隔离，可靠记录保留，混合批次显式 partial；无效行只产生脱敏 typed diagnostic，不生成 normalized record；只有可靠来源事实已经形成但后续必要事实不足时才是 `valid_incomplete`。

normalized source 中 source facts 与 derived facts 分层。机械可复核 decode 可以是 source fact；方向推断、默认币种、符号翻转、账户映射、分类、交易类型、duplicate 和 mirror 判断均属于 derived 或后续职责。unknown direction/status token 保留 raw/source token，normalized 语义 unresolved。金额保持 exact decimal 与 source scale，禁止 binary float；来源时间保留 temporal kind、components 与 offset presence，缺 offset 不得由 Clock 补写。

source location 只用于 diagnostic/provenance，不是 identity，只能由有界 opaque synthetic input ref、record ordinal 与 field role 组成；绝对路径、原文件名、worksheet 名、原始 header、raw value、整行、个人标识和底层库 exception 不得进入 diagnostic、日志、异常或测试失败。semantic records 按 multiset 比较并保留 multiplicity。

批次 `request_id`、raw source record identity、duplicate candidate detection 和 mirror/evidence matching 是四个独立关注点。分类、账户映射、用户配置映射、对方归一化等可变结果不能决定权威 raw identity。业务指纹只提供重复候选信号，不能静默删除来源或直接复用正式交易。

`reconcile-core` 的状态变化必须先解析到精确且具备资格的真实账户 posting，并通过应用确认/对账用例遵守证据职责和场景契约。精确请求 replay 不追加新状态；同一经济事件的后到补充证据只追加已批准的 lineage，不创建第二笔正式交易或重复既有 link/reconciliation effect；排他性冲突类型化拒绝且零写入。通道级总额比较只生成诊断差额，不能链接证据、改变对账、抑制交易或代替逐 posting 验收。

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
| 数据库与迁移 | 已确定 | SQLDelight `2.3.2`；Android 只用 system SQLite；Desktop 用 `sqlite-driver:2.3.2`（JDBC，xerial `sqlite-jdbc` 3.51.3.0）；当前 schema `v43`，`1.sqm`～`42.sqm` |
| UI 与导航库 | 部分已确定 | Compose Multiplatform `1.12.0`；Android 使用 HIG 设计族，Desktop 使用 P8；导航库仍暂缓 |
| 依赖注入方案 | 暂缓决定 | 模块构造关系和测试替身需求稳定后选择 |
| RG-01 Golden JSON decoding | 已确定 | `ledger-application` commonMain 使用 `kotlinx-serialization-json 1.11.0` runtime-only；不启用 compiler plugin，不引入 Ktor |
| 产品运行时 ID | 已确定 | UUIDv7（RFC 9562），在持久化首请求 callback 内惰性物化；Golden 命名空间不是产品默认 |
| CSV/XLSX 解析 | 五来源已定案 | 微信 XLSX（有界最小读取器）、支付宝 CSV（自研）、招行 CSV（自研）、建行 XLS（POI HSSF）、自填模板 XLSX；银行 PDF 待决 |
| 网络库 | 暂缓决定 | 第一个可选网络边界及其安全、离线和替换要求确认后选择 |
| 同步实现 | 暂缓决定 | 本地闭环、版本语义、冲突策略、加密和恢复要求通过验收后选择 |

暂缓决定不列未经比较的候选清单。每项选择必须说明适用模块、许可证、升级与替换成本，并用最小验证证明满足对应门槛后，才能改为「已确定」。
