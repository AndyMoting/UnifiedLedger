# 项目地图

## 用途

本文件是 UnifiedLedger 的导航入口，说明模块、文档、机器工件和验证入口之间的关系，不重复业务规则。开始任务时先定位目标，再只读对应材料。

## 权威归属

- [产品需求](PRODUCT_REQUIREMENTS.md)、[账务规则](ACCOUNTING_RULES.md)和[决定](DECISIONS.md)拥有已批准的产品与账务行为。
- `D-300` 起的决定在[DECISIONS.md](DECISIONS.md)；`D-001`–`D-299` 的原文在[DECISIONS_ARCHIVE.md](DECISIONS_ARCHIVE.md)。
- Golden 文档、schema、已批准结果和语义测试拥有 Golden 契约。
- 已合入 `main` 的构建文件、模块实现、测试和迁移拥有当前工程现实。
- 设计材料只在状态明确、且结论已进入所属正式文档后约束实现；全部历史设计见[规格索引](specs/INDEX.md)，文件位于[归档目录](specs/archive/)。

材料互相矛盾时，暂停相关结论，回到对应 owner 和决定核验，并在同一工作项中修正文档、测试或实现。本地状态、临时计划和外部参考不构成产品规则。

## 当前模块

| 模块 | 职责 | 入口 | 验证 |
| --- | --- | --- | --- |
| `ledger-domain` | 精确金额、账户、交易、分录、版本和纯领域不变量 | [`src/commonMain`](../ledger-domain/src/commonMain) | [`src/commonTest`](../ledger-domain/src/commonTest) |
| `ledger-application` | 用例、确认、候选、幂等和外部能力端口 | [`src/commonMain`](../ledger-application/src/commonMain) | [`src/commonTest`](../ledger-application/src/commonTest)、[`src/jvmTest`](../ledger-application/src/jvmTest) |
| `ledger-data` | SQLDelight、原子存储、迁移、重读和数据库装配 | [`src/commonMain`](../ledger-data/src/commonMain) | [`src/jvmTest`](../ledger-data/src/jvmTest) |
| `app-ui` | 共享界面、纯 UI 状态机、无障碍呈现和导入三步流程 | [`src/commonMain`](../app-ui/src/commonMain) | [`src/commonTest`](../app-ui/src/commonTest) |
| `desktop-app` | Desktop 组合根、P8 呈现和数据库装配 | [`src/jvmMain`](../desktop-app/src/jvmMain) | `:desktop-app:build`、`:desktop-app:run` |
| `android-app` | Android 组合根、HIG 呈现和数据库装配 | [`src/main`](../android-app/src/main) | `:android-app:compileDebugKotlin`、`:android-app:assembleDebug` |

`import-core`、`reconcile-core`、`reporting-core`、`platform-android` 和 `platform-desktop` 仍是[系统架构](ARCHITECTURE.md)中的目标职责，不是当前可构建模块。不存在的模块不得被文档或代码当作已实现。

当前 SQLite schema 为 `v43`，迁移文件 `1.sqm`～`42.sqm`。Android 与 Desktop 共用 `app-ui`；Android 使用 HIG 设计族，Desktop 保持 P8 呈现（`D-375`）。详细边界见[系统架构](ARCHITECTURE.md)。

## 文档地图

| 主题 | 文档 | 机器工件与验证 |
| --- | --- | --- |
| 产品和账务行为 | [产品需求](PRODUCT_REQUIREMENTS.md)、[账务规则](ACCOUNTING_RULES.md)、[决定](DECISIONS.md) | 相关模块测试和 Golden 场景 |
| Golden v2 | [Golden Schema](GOLDEN_SCHEMA.md)、[Golden 测试](GOLDEN_TESTS.md)、[v2 清单](GOLDEN_V2_INVENTORY.md) | [`schemas/`](../schemas)、[`golden/`](../golden)、[`tests/python`](../tests/python) |
| v1 到 v2 迁移 | [`docs/migrations/golden-v2`](migrations/golden-v2) | mapping、path-map、expected draft |
| 共享导入骨架（P4-02） | [设计规格](specs/archive/2026-08-13-p4-02-shared-import-spine-design.md) | `import_*` 表族、migration verifier、`ImportSpine*` 测试 |
| 微信/支付宝/银行导入 | [微信](specs/archive/2026-08-14-p4-03-wechat-ordinary-flows-design.md)、[支付宝](specs/archive/2026-08-17-p4-05-alipay-ordinary-flows-design.md)、[银行](specs/archive/2026-08-28-bank-import-cmb-ccb-design.md) | 各平台解析器 JVM 测试、端到端导入测试 |
| 导入与草稿确认（P7-04） | [设计规格](specs/archive/2026-09-14-p7-04-import-draft-confirmation-design.md) | 导入会话、候选、批量确认与恢复测试 |
| 修错与回收站（P7-05） | [设计规格](specs/archive/2026-09-19-p7-05-correction-void-recycle-design.md) | 版本替代、逻辑作废、恢复与回收站测试 |
| 备份与恢复（P7-06） | [容器格式](specs/archive/2026-09-24-p7-06-backup-container-format-design.md) | 导出、预检、确认切换和跨端恢复测试 |
| 自填资料导入（P8-04） | [设计规格](specs/archive/2026-11-14-p8-04-self-entry-import-design.md) | 模板生成、解析矩阵和真库测试 |
| 报表与下钻（P8-06） | [设计规格](specs/archive/2026-11-16-p8-06-report-drilldown-design.md) | 复合读快照、报表语义与设备读数 |
| Android 外壳（D-375） | [设计规格](specs/archive/2026-12-11-android-visual-shell-revision-design.md) | `*PresentationTest`、设备走查 |
| 开发和发布验证 | [开发规范](CONTRIBUTING.md) | Gradle Wrapper、Python validator、CI |

`golden/rules/` 保存冻结输入或答案，`golden/rules-v2/` 只保存已进入正式 v2 发布边界的机器工件。`docs/migrations/golden-v2/` 保存迁移和审查材料；expected 只有在明确批准后才能成为发布工件。

## 依赖方向

```text
android-app ----+                 +--> ledger-application --> ledger-domain
desktop-app ----+--> app-ui -----+                 ^
ledger-data --------------------------------------+
```

- `ledger-domain` 不依赖平台、持久化、网络或外部参考树。
- `ledger-application` 依赖领域类型并定义端口，不拥有数据库 schema。
- `ledger-data` 实现应用端口并持久化领域状态，不重新定义账务规则。
- `app-ui` 只消费 application 层类型（facade、use case、read projection），永不依赖 `ledger-data`、SQLDelight 或 database handle。
- `android-app` / `desktop-app` 只做组合根，装配端口实现、持久化与应用用例后调用共享 `P503App`，不复制共享核心逻辑。
- Python 工具用于迁移、验证和 Golden 基线，不是生产运行依赖。

## 按任务加载

| 任务 | 最小读取集合 |
| --- | --- |
| 修改领域不变量 | 账务规则、相关决定、领域模块文档、相关领域测试 |
| 修改应用操作或确认 | 产品需求、相关决定、应用模块文档、相关 contract/operation tests |
| 修改数据库或迁移 | 系统架构、数据模块文档、目标 schema/migration、迁移测试 |
| 修改 Golden contract | Golden Schema、Golden 测试、目标 mapping/path-map、Python validator 和目标测试 |
| 修改导入或对账 | 产品需求、账务规则、相关决定、导入/对账测试 |
| 修改正式文档 | 本文件、目标 owner 文档、文档验证规则 |

不要因为文件存在就读取无关 RG、其他模块内部实现或本地参考资料。

## 本地与外部材料

本地材料被 Git 忽略，可能只存在于维护者环境，不属于正式产品规则，也不能成为构建依赖。它们通过根 `AGENTS.md` 和当前 checkpoint 按需路由：

| 本地入口 | 用途 | 加载规则 |
| --- | --- | --- |
| `docs/PROJECT_STATE.local.md` | 当前目标、Git 现实、停止位置和唯一下一步 | 存在时作为恢复 checkpoint 读取，并与仓库现实核对 |
| `docs/WORK_PLAN.local.md` | 历史执行计划 | 只有 checkpoint 明确点名时读取；存档计划不得执行 |
| `docs/SOURCE_REFERENCES.md` | 外部参考树的用途和只读边界 | 只有外部证据门禁触发时读取 |
| 其他 `docs/*.local.md` | 任务研究、历史基线或工具存档 | 只读取 checkpoint 点名的精确文件，不扫描后全部加载 |

每份由 checkpoint 路由的本地文档必须紧接标题后、且在文件级恰好一次声明 `状态：active` 或 `状态：archived`。只有 `active` 文档可在 checkpoint 点名后按其用途加载；`archived` 文档只作历史记录，不授权执行。状态标记缺失或与 checkpoint 冲突时，停止加载并先协调状态。

`.external/`、本地参考目录和私人配置保持只读；它们不是构建依赖，也不进入产品规则。`PROJECT_MAP.md` 只登记这些类别和加载边界，当前有哪些本地文件由 `PROJECT_STATE.local.md` 维护。

## 设计文档生命周期

`docs/specs/` 下的设计已全部归档到 `docs/specs/archive/`。新建或实质修改的设计在人工审查时必须在标题后标明一种状态：

- `approved`：已批准并可约束实现；
- `proposal`：等待决定，不授权实现；
- `superseded`：已被后续决定或契约取代；
- `historical`：只解释历史，不是当前规则。

设计状态不能代替决定、schema、Golden 批准或迁移门禁。尚未标记的既有设计保留其在正式文档、决定、冻结 fixture 或 Golden 登记中已有的 authority；下次实质修改时再分类。`project_docs` 只做正式文档卫生检查，不推断或强制迁移既有 spec 状态。状态变化时必须同步更新其指向的权威文档。
