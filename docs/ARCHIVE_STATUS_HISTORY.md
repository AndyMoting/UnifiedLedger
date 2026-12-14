# 状态历史归档

本文件是 `CURRENT_STATE.md` 的历史摘要，不是权威来源；当前事实以[当前状态](CURRENT_STATE.md)和[决定记录](DECISIONS.md)为准。

| 时间 | 阶段或专项 | 结果 |
| --- | --- | --- |
| 2026-07 | 阶段 1 文档与规则 | 建立正式文档体系、决定编号和文档检查；[文档体系设计](specs/archive/2026-07-14-project-documentation-system-design.md)。 |
| 2026-07～08 | 阶段 2–3 黄金测试与共享核心 | `RG-01`～`RG-12` 的预期结果冻结，领域、应用和持久化运行时进入 Kotlin 共享库；`golden/rules-v2/` 最终发布 12 个 case。 |
| 2026-08 | 阶段 4 导入与对账 | P4-01～P4-09 全部交付：共享导入骨架、微信/支付宝/银行导入、转账、信用/混合支付、重复候选、matcher 与对账持久化；[共享导入骨架](specs/archive/2026-08-13-p4-02-shared-import-spine-design.md)、[银行导入](specs/archive/2026-08-28-bank-import-cmb-ccb-design.md)。 |
| 2026-08～09 | 阶段 5 双端外壳 | `desktop-app`、`android-app`、共享 `app-ui` 和手工支出写路径接通；2026-09-03 按 `D-130` 完成。 |
| 2026-09 | 阶段 6 视觉与平台 | Material3 稳定基线、玻璃回退层、Android 14–17 回归和 SDK/工具链升级完成；2026-09-11 按 `D-142` 完成。 |
| 2026-09 | P7-01～P7-04 第一组 | 账户/分类目录、录入基础、看账、导入与草稿确认交付；[目录管理](specs/archive/2026-09-11-p7-01-catalog-management-design.md)、[导入确认](specs/archive/2026-09-14-p7-04-import-draft-confirmation-design.md)。 |
| 2026-09～10 | P7-05 修错与回收站 | 版本替代、逻辑作废、回收站、恢复和转账修正交付；[设计规格](specs/archive/2026-09-19-p7-05-correction-void-recycle-design.md)。 |
| 2026-09～10 | P7-06 备份与恢复 | 稳定存储、runtime owner、备份导出、恢复预检和原子切换全部交付；[容器格式](specs/archive/2026-09-24-p7-06-backup-container-format-design.md)。`P706-A06` 真实掉电仍需真机，保持例外。 |
| 2026-10 | P7-07 预算 | 时间投影、预算配置和读面交付；实施完成，验收向量后续并入阶段 7 记录。 |
| 2026-10 | P7-08 标签/商家 | 目录、注释、筛选、商家月累计和恢复交付。 |
| 2026-10 | P7-09 系统入口 | 分享导入、月度小组件、图标快捷方式和平台回归交付；各验收向量逐步取得证据，最终并入阶段 7 的 59/62 记录。 |
| 2026-11-05 | 阶段 7 完成 | 按 `D-296` 完成；验收向量 59/62（约 95.2%），其余为 2 项修订范围完成和 `P706-A06` 真机例外。 |
| 2026-11 | P8-00～P8-07 | Android 功能与界面深化依次交付：视觉基线、账户对账、搜索筛选、复杂事项、自填导入、可读导出、报表下钻和阶段验收；[P8-00](specs/archive/2026-11-08-p8-00-visual-nav-baseline-design.md)、[P8-04](specs/archive/2026-11-14-p8-04-self-entry-import-design.md)、[P8-05](specs/archive/2026-11-15-p8-05-readable-export-design.md)、[P8-06](specs/archive/2026-11-16-p8-06-report-drilldown-design.md)、[P8-07](specs/archive/2026-11-22-p8-07-stage-acceptance-design.md)。 |
| 2026-11-26 | 阶段 8 完成 | 按 `D-367` 在固定候选 `dfe98e2b…` 上完成；八组证据和例外见 `D-367`。 |
| 2026-12 | Android 呈现专项 | A–D 交付，E 的 33 屏云端缺证登记为 `E-RES-01`；按 `D-373` 结束，不记 PASS。 |
| 2026-12 | Android HIG 重做 | S1–S4 共 12 个 PR 交付；规格见 [Android HIG 视觉与交互系统设计](specs/archive/2026-12-09-android-hig-visual-system-design.md)。外壳、材质、图标和导航部分随后由 `D-375` 取代。 |
| 2026-12 | Android 界面修订 | `D-375` 批 1–3 共 16 个 PR 合并；新外壳、底部 Sheet、右侧推入页和导入四页换新；[设计规格](specs/archive/2026-12-11-android-visual-shell-revision-design.md)。 |
| 2026-12-14 | 账单导入重做 | Batch 1 `#524`、Batch 2 `#525`、Batch 3 `#526` 合入 `main`（`eb905ae9`），SQLite `v43`；三步流程、可读字段、批量账户绑定、兜底分类和空月提示落地（`D-376`）。Batch 4 文档精简进行中。 |

## 当前未完成项

未完成门槛、缺证和下一步只维护在[当前状态](CURRENT_STATE.md)。本文件不再复制逐条读数。
