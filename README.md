# UnifiedLedger

本地优先、Android 优先的个人财务应用。手工记账、账单导入和对账审计共用同一份正式账本。

## 项目使命

建立可信、可解释、可重放的个人账务系统：用户能看清每一笔钱从哪里来、为什么记成这样、改动过什么；同样的数据离线时能重新算出同样的余额和报表。

正式账本是余额、统计和报表的唯一事实来源。来源记录保存外部证据，但不能冒充正式账目。解析、规则和智能能力只生成带依据的候选，候选经用户明确确认后才能创建或替换正式分录。

## 核心原则

- 账本采用 `Account -> Transaction -> Posting` 模型，金额使用精确十进制或整数最小货币单位，不使用二进制浮点。
- 来源事实、推断候选、用户确认和正式账目分层保存；修正保留历史，退款、作废和真实冲回是新的经济事件。
- `.external/` 和本地参考目录只读，不是构建依赖，也不进入产品规则。
- 本地账本是事实来源；网络、同步和 AI 默认关闭，不是核心流程的前置条件。

## 验证

Kotlin 构建需要 JDK 21。默认流程是 PR 门禁：本机推荐使用 `PYTHONPATH=tools/python python -m fast_check`（提交前可加 `--format` 自动格式化变更的 Kotlin 文件）获取快速反馈，完整验证由 CI 承担。

```powershell
$env:PYTHONPATH="tools\python"
python -m fast_check
python -m fast_check --format
```

- `fast_check`：依次运行 `source_rules`、`project_docs`、离线契约测试、`trace-scan` 与变更 Kotlin 文件的独立 `ktlint` 检查；也可按需单独运行 `python -m project_docs .`、`python -m source_rules .` 或 `bash tools/ci/trace-scan.sh`。
- `project_docs`：正式文档卫生与相对链接检查，必须 exit 0。
- `source_rules`：静态源规则检查，覆盖模块依赖方向、`commonMain` 禁用 JVM API 与浮点、SQL 注释与 schema 版本一致、本机路径、分片清单、测试类重名及生产函数行数预算（`function-size-budget`），必须 exit 0。

CI 的四个必需检查：`Kotlin tests`、`Android compile`、`Python tests`、`Trace scan`。发布证据 = 四个检查全部通过 + 合并树与 PR tip 树相同；细节见[开发规范](docs/CONTRIBUTING.md)。

## 隐私底线

- 测试默认使用完全匿名的合成数据。
- 跟踪文件不得写入真实账单、账号、个人标识、本机绝对路径或外部参考实现。
- 日志、异常和测试失败输出不得包含完整账单行、文件路径或可识别交易。

## 正式文档

| 主题 | 文档 |
| --- | --- |
| 产品与账务行为 | [产品需求](docs/PRODUCT_REQUIREMENTS.md)、[账务规则](docs/ACCOUNTING_RULES.md) |
| 导航与进度 | [项目地图](docs/PROJECT_MAP.md)、[当前状态](docs/CURRENT_STATE.md)、[路线图](docs/ROADMAP.md) |
| 架构与模块 | [系统架构](docs/ARCHITECTURE.md)、[领域模块](docs/modules/ledger-domain.md)、[应用模块](docs/modules/ledger-application.md)、[数据模块](docs/modules/ledger-data.md) |
| 决定 | [决定记录](docs/DECISIONS.md)（`D-300` 起）、[历史决定](docs/DECISIONS_ARCHIVE.md)（`D-001`–`D-299`） |
| 黄金测试 | [黄金测试](docs/GOLDEN_TESTS.md)、[Golden Schema](docs/GOLDEN_SCHEMA.md)、[v2 清单](docs/GOLDEN_V2_INVENTORY.md)、[规格索引](docs/specs/INDEX.md) |
| 开发与验证 | [开发规范](docs/CONTRIBUTING.md) |
