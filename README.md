# UnifiedLedger

UnifiedLedger 是一个本地优先、Android 优先的个人财务应用。手工记账、账单导入和对账审计共用同一份正式账本，不是三套互相矛盾的数据。

## 项目使命

建立可信、可解释、可重放的个人账务系统。用户能看清每一笔钱从哪里来、为什么记成这样、改动过什么；同样的数据在离线状态下可以重新算出同样的余额和报表。

- 手工记录、导入记录和核验结果最终服务于同一正式账本。
- 正式账本是余额、统计和报表的唯一事实来源。
- 来源记录保存外部证据，但不能冒充正式账目。
- 解析、规则和智能能力只能生成带依据的候选。
- 候选经过明确确认后才能创建或替换正式分录。
- 对账记录说明正式分录与证据的核验程度，不改变账面余额。

## 核心原则

- 正式账本采用 `Account -> Transaction -> Posting` 模型。
- 金额使用精确十进制或整数最小货币单位（`Long`），不使用二进制浮点。
- 来源事实、推断候选、用户确认和正式账目分层保存。
- 只有明确授权才能入账；导入按整批授权，逐项提交、可见部分成功。
- 本地账本是事实来源。网络、同步和 AI 默认关闭，不是核心流程的前置条件。
- 修正保留历史版本；退款、作废和真实冲回是新的经济事件。
- 来源记录 `import_source_record` 只追加；整批撤销用逻辑作废，不物理删除账目或来源。
- `.external/` 是只读外部参考，不是构建依赖，也不进入产品规则。

## 当前范围

- 支出、收入、转账和借贷的日常记录。
- 微信、支付宝、招商银行、建设银行和自填模板五类账单导入，以及标准化、去重提示和人工确认。
- 账户余额重放、差异发现、证据关联和对账审计。
- Android 日常客户端与 Desktop 批量工作台共享同一业务核心。
- 本地优先运行，为后续可选的同步和 AI 能力保留边界。

### 当前非目标

- Web、iOS 和其他扩展平台。
- 云同步服务和并发冲突协议。
- 具体 AI 服务接入。
- 会员、支付、广告、增长和遥测。
- 一次性迁移全部历史数据。

## 当前状态

阶段 8 已按 `D-367` 完成。Android 呈现专项按 `D-373` 结束，Android 按 iOS-HIG 重做已交付 S1–S4（外壳、材质、图标和导航随后由 `D-375` 取代）。账单导入三步流程的三批改动已合入 `main`（`eb905ae9`）：`#524` 数据库 `v43` 与可读展示字段、`#525` 批量绑定账户与兜底分类、`#526` 三步界面与空月提示（`D-376`）。当前进行 Batch 4 文档精简。

详细进度见[当前状态](docs/CURRENT_STATE.md)，阶段计划见[路线图](docs/ROADMAP.md)。

## 仓库结构

- `ledger-domain`：精确金额、账户、交易、分录、版本和纯领域规则。
- `ledger-application`：用例、确认、候选、幂等和外部能力端口。
- `ledger-data`：SQLDelight、原子存储、迁移、重读和数据库装配。
- `app-ui`：共享界面、纯 UI 状态机和无障碍呈现。
- `android-app`、`desktop-app`：只做平台装配的组合根。
- `tools/python`：迁移、规则验证和黄金结果基线，不是生产运行依赖。

SQLite schema 当前为 `v43`，迁移文件 `1.sqm`～`42.sqm`（`v1 -> v43`）。模块职责与依赖方向见[项目地图](docs/PROJECT_MAP.md)和[系统架构](docs/ARCHITECTURE.md)。

## 黄金契约

`golden/rules-v2/` 已发布 `RG-01`～`RG-12` 共 12 个 case。每个 case 有冻结的 expected 工件，并比较 operation outcome、完整 state、deltas 与 status changes。对象计数与覆盖见[黄金 v2 清单](docs/GOLDEN_V2_INVENTORY.md)，契约与通过标准见[黄金测试](docs/GOLDEN_TESTS.md)。

已发布 case 不等于所有场景或正式账务核心已完成；未完成的验收项保留在[当前状态](docs/CURRENT_STATE.md)。

## 验证与 CI

Kotlin 构建需要 JDK 21。默认流程是 PR 门禁：本机只做快速反馈，完整验证由 CI 承担。

### 本机快速反馈

正式文档校验必须 exit 0：

```powershell
$env:PYTHONPATH="tools\python"
python -m project_docs .
```

推送前可选预检：`bash tools/ci/trace-scan.sh`。Kotlin 测试、编译和迁移校验归 CI；需要本地复现时按[开发规范](docs/CONTRIBUTING.md)的单线程、1 GB heap 限制执行。

### CI 必过检查

`.github/workflows/ci.yml` 的四个 required checks：

- `Kotlin tests`
- `Android compile`
- `Python tests`
- `Trace scan`

完整 `check`、ktlint、Android/KMP 编译、Debug APK、完整 Python 测试、Desktop build、迁移校验和 Windows JVM 测试由 CI 承担。发布证据 = 该 PR 的四个必过检查 + 合并树与 PR tip 树相同；合并后不重跑，机制见[开发规范](docs/CONTRIBUTING.md)。

### 构建与运行（人工验收）

```powershell
.\gradlew.bat :desktop-app:run
.\gradlew.bat :android-app:assembleDebug --stacktrace --rerun-tasks --warning-mode all
```

Android 调试 APK 通过 CI artifact 获取。使用 adb 时，若本机同时运行 MuMu，必须用隔离端口 `5038`（`ANDROID_ADB_SERVER_PORT=5038`），只操作自己启动的模拟器，不对默认端口执行 `adb kill-server` / `start-server`。

## 隐私与本地约束

- 测试默认使用完全匿名的合成数据。
- 跟踪文件不得写入真实账单、账号、个人标识、本机绝对路径或外部参考实现。
- 日志、异常和测试失败输出不得包含完整账单行、文件路径或可识别交易。
- 本地参考材料、临时计划和私人配置不属于产品规则，也不能成为构建依赖。

## 正式文档

- [项目地图](docs/PROJECT_MAP.md)
- [产品需求](docs/PRODUCT_REQUIREMENTS.md)
- [账务规则](docs/ACCOUNTING_RULES.md)
- [系统架构](docs/ARCHITECTURE.md)
- [决定记录](docs/DECISIONS.md)（`D-300` 起）
- [历史决定](docs/DECISIONS_ARCHIVE.md)（`D-001`–`D-299`）
- [规格索引](docs/specs/INDEX.md)（设计已归档到 `docs/specs/archive/`）
- [路线图](docs/ROADMAP.md)
- [当前状态](docs/CURRENT_STATE.md)
- [黄金测试](docs/GOLDEN_TESTS.md)
- [开发规范](docs/CONTRIBUTING.md)
- [领域模块](docs/modules/ledger-domain.md)、[应用模块](docs/modules/ledger-application.md)、[数据模块](docs/modules/ledger-data.md)

## 成功标准

- 正式交易按币种形成平衡分录。
- 余额可以从有效分录确定性重放。
- 来源事实、推断、人工确认和正式账目能够区分。
- 内部转账不会被统计为真实收入或支出。
- 修改、退款、冲回和对账都保留可解释历史。
- 没有同步、AI 或外部参考时，核心仍可完成记账、导入、余额重放、报表和对账。
