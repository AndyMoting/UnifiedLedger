# 规格归档索引

`docs/specs/` 下的 100 份设计规格已全部移入 [`archive/`](archive/)。本索引按阶段分组，便于查阅历史设计；当前有效的产品规则、决定与状态以正式文档为准。状态标记只在原规格或正式文档明确写出时保留。

## 文档体系与 RG

- [2026-07-14-project-documentation-system-design.md](archive/2026-07-14-project-documentation-system-design.md) — 文档体系设计（approved）
- [2026-07-14-rg-01-normal-expense-design.md](archive/2026-07-14-rg-01-normal-expense-design.md)
- [2026-07-14-rg-02-normal-income-design.md](archive/2026-07-14-rg-02-normal-income-design.md)
- [2026-07-15-rg-03-account-transfer-fee-design.md](archive/2026-07-15-rg-03-account-transfer-fee-design.md)
- [2026-07-15-rg-04-mixed-payment-design.md](archive/2026-07-15-rg-04-mixed-payment-design.md)
- [2026-07-15-rg-05-merged-payment-design.md](archive/2026-07-15-rg-05-merged-payment-design.md)
- [2026-07-15-rg-06-staged-payment-design.md](archive/2026-07-15-rg-06-staged-payment-design.md)
- [2026-07-16-rg-07-refund-design.md](archive/2026-07-16-rg-07-refund-design.md)
- [2026-07-16-rg-08-lending-settlement-design.md](archive/2026-07-16-rg-08-lending-settlement-design.md)
- [2026-07-16-rg-09-balance-adjustment-design.md](archive/2026-07-16-rg-09-balance-adjustment-design.md)
- [2026-07-16-rg-10-stored-value-design.md](archive/2026-07-16-rg-10-stored-value-design.md)
- [2026-07-18-rg-11-periodic-allocation-design.md](archive/2026-07-18-rg-11-periodic-allocation-design.md)
- [2026-07-18-rg-12-reconciliation-correction-design.md](archive/2026-07-18-rg-12-reconciliation-correction-design.md)
- [2026-07-25-rg-05-contract-closure-proposal.md](archive/2026-07-25-rg-05-contract-closure-proposal.md) — proposal（未批准，不约束实现）

## P4 导入与对账

- [2026-08-13-p4-02-shared-import-spine-design.md](archive/2026-08-13-p4-02-shared-import-spine-design.md) — approved
- [2026-08-14-p4-03-wechat-ordinary-flows-design.md](archive/2026-08-14-p4-03-wechat-ordinary-flows-design.md) — approved
- [2026-08-14-p4-04-transfer-formalization-slice-design.md](archive/2026-08-14-p4-04-transfer-formalization-slice-design.md) — approved
- [2026-08-17-p4-05-alipay-ordinary-flows-design.md](archive/2026-08-17-p4-05-alipay-ordinary-flows-design.md) — approved
- [2026-08-18-p4-05b-rl04-yuebao-transfer-routing-design.md](archive/2026-08-18-p4-05b-rl04-yuebao-transfer-routing-design.md) — approved
- [2026-08-19-p4-07-duplicate-closed-records-design.md](archive/2026-08-19-p4-07-duplicate-closed-records-design.md) — approved
- [2026-08-19-p4-07-duplicate-closed-records-implementation-design.md](archive/2026-08-19-p4-07-duplicate-closed-records-implementation-design.md) — approved
- [2026-08-19-p4-08-matcher-contract-design.md](archive/2026-08-19-p4-08-matcher-contract-design.md) — approved
- [2026-08-19-p4-08-matcher-implementation-design.md](archive/2026-08-19-p4-08-matcher-implementation-design.md)
- [2026-08-19-p4-08-persistence-implementation-design.md](archive/2026-08-19-p4-08-persistence-implementation-design.md)
- [2026-08-22-p4-06-credit-mixed-payment-contract-design.md](archive/2026-08-22-p4-06-credit-mixed-payment-contract-design.md) — approved
- [2026-08-22-p4-06-slice1-credit-implementation-design.md](archive/2026-08-22-p4-06-slice1-credit-implementation-design.md) — approved
- [2026-08-22-p4-06-slice2-mixed-activation-design.md](archive/2026-08-22-p4-06-slice2-mixed-activation-design.md) — approved
- [2026-08-22-p409-phase-closure-contract-design.md](archive/2026-08-22-p409-phase-closure-contract-design.md) — approved
- [2026-08-22-p409-phase-closure-implementation-design.md](archive/2026-08-22-p409-phase-closure-implementation-design.md) — approved
- [2026-08-23-o-2-precision-rescale-design.md](archive/2026-08-23-o-2-precision-rescale-design.md)
- [2026-08-26-p408-evidence-projection-implementation-design.md](archive/2026-08-26-p408-evidence-projection-implementation-design.md) — approved
- [2026-08-27-p408-correction-successor-invalidation-design.md](archive/2026-08-27-p408-correction-successor-invalidation-design.md) — approved
- [2026-08-28-bank-import-cmb-ccb-design.md](archive/2026-08-28-bank-import-cmb-ccb-design.md) — approved

## P5 双端外壳与共用核心

- [2026-08-29-p5-01-dual-platform-shell-contract-design.md](archive/2026-08-29-p5-01-dual-platform-shell-contract-design.md) — approved
- [2026-08-29-p5-02-dual-platform-skeleton-design.md](archive/2026-08-29-p5-02-dual-platform-skeleton-design.md) — approved
- [2026-08-30-p5-01-02-closure-supplement-design.md](archive/2026-08-30-p5-01-02-closure-supplement-design.md)
- [2026-08-30-p5-03-demo-surface-b-implementation-design.md](archive/2026-08-30-p5-03-demo-surface-b-implementation-design.md) — approved
- [2026-09-02-p5-04-1-three-tab-shell-implementation-design.md](archive/2026-09-02-p5-04-1-three-tab-shell-implementation-design.md)
- [2026-09-02-p5-04-1-bottom-bar-layout-delta.md](archive/2026-09-02-p5-04-1-bottom-bar-layout-delta.md)
- [2026-09-02-p5-04-1-floating-delta.md](archive/2026-09-02-p5-04-1-floating-delta.md)
- [2026-09-02-p5-04-2-editor-back-close-design.md](archive/2026-09-02-p5-04-2-editor-back-close-design.md) — approved
- [2026-09-02-p5-04-3-manual-expense-flow-completion-design.md](archive/2026-09-02-p5-04-3-manual-expense-flow-completion-design.md)
- [2026-09-03-p5-04-4-fail-closed-retry-design.md](archive/2026-09-03-p5-04-4-fail-closed-retry-design.md)

## P6 主题、组件与缺陷修复

- [2026-09-03-input-ux-amount-time-design.md](archive/2026-09-03-input-ux-amount-time-design.md)
- [2026-09-06-d2-theme-components-design.md](archive/2026-09-06-d2-theme-components-design.md)
- [2026-09-06-found001-corrupt-db-failclosed-design.md](archive/2026-09-06-found001-corrupt-db-failclosed-design.md)
- [2026-09-06-glass-enablement-design.md](archive/2026-09-06-glass-enablement-design.md)
- [2026-09-06-phase6-entry-sdk-visual-design.md](archive/2026-09-06-phase6-entry-sdk-visual-design.md)
- [2026-09-07-d131deskesc-001-dialog-escape-fix-design.md](archive/2026-09-07-d131deskesc-001-dialog-escape-fix-design.md)
- [2026-09-08-d138-occurred-at-lenient-manual-input-design.md](archive/2026-09-08-d138-occurred-at-lenient-manual-input-design.md)
- [2026-09-08-d139-occurred-at-typing-preserve-fix-design.md](archive/2026-09-08-d139-occurred-at-typing-preserve-fix-design.md)
- [2026-09-09-d140-conflict-typing-preserve-design.md](archive/2026-09-09-d140-conflict-typing-preserve-design.md)
- [2026-09-10-d141-stack-upgrade-design.md](archive/2026-09-10-d141-stack-upgrade-design.md)

## P7 日常闭环

- [2026-09-11-p7-01-catalog-management-design.md](archive/2026-09-11-p7-01-catalog-management-design.md)
- [2026-09-12-p7-02-entry-foundation-design.md](archive/2026-09-12-p7-02-entry-foundation-design.md)
- [2026-09-13-p7-03-ledger-view-design.md](archive/2026-09-13-p7-03-ledger-view-design.md)
- [2026-09-14-p7-04-import-draft-confirmation-design.md](archive/2026-09-14-p7-04-import-draft-confirmation-design.md)
- [2026-09-17-p7-04-a-perf-import-read-governance-design.md](archive/2026-09-17-p7-04-a-perf-import-read-governance-design.md)
- [2026-09-17-p7-04-ccb-android-parser-verification-design.md](archive/2026-09-17-p7-04-ccb-android-parser-verification-design.md)
- [2026-09-18-p7-02-a02-defect-fix-design.md](archive/2026-09-18-p7-02-a02-defect-fix-design.md)
- [2026-09-18-p7-04-ccb-xls-android-capability-flip-design.md](archive/2026-09-18-p7-04-ccb-xls-android-capability-flip-design.md)
- [2026-09-19-p7-02-refresh-chain-defect-fix-design.md](archive/2026-09-19-p7-02-refresh-chain-defect-fix-design.md)
- [2026-09-19-p7-03-import-refresh-trigger-design.md](archive/2026-09-19-p7-03-import-refresh-trigger-design.md)
- [2026-09-19-p7-04-import-income-face-design.md](archive/2026-09-19-p7-04-import-income-face-design.md)
- [2026-09-19-p7-05-correction-void-recycle-design.md](archive/2026-09-19-p7-05-correction-void-recycle-design.md)
- [2026-09-21-p7-04-import-review-list-oom-fix-design.md](archive/2026-09-21-p7-04-import-review-list-oom-fix-design.md)
- [2026-09-24-p7-06-backup-container-format-design.md](archive/2026-09-24-p7-06-backup-container-format-design.md)
- [2026-09-24-p7-06-backup-export-design.md](archive/2026-09-24-p7-06-backup-export-design.md)
- [2026-09-24-p7-06-stable-storage-runtime-owner-design.md](archive/2026-09-24-p7-06-stable-storage-runtime-owner-design.md)
- [2026-09-25-p7-06-restore-preflight-design.md](archive/2026-09-25-p7-06-restore-preflight-design.md)
- [2026-09-26-p7-06-restore-confirm-switch-design.md](archive/2026-09-26-p7-06-restore-confirm-switch-design.md)
- [2026-09-28-p7-07-budget-design.md](archive/2026-09-28-p7-07-budget-design.md)
- [2026-09-30-p7-08-tag-merchant-design.md](archive/2026-09-30-p7-08-tag-merchant-design.md)
- [2026-10-12-p7-09-system-entry-design.md](archive/2026-10-12-p7-09-system-entry-design.md)
- [2026-10-16-p7-05-transfer-correction-slice-design.md](archive/2026-10-16-p7-05-transfer-correction-slice-design.md)
- [2026-10-18-p7-04-import-review-61k-operability-design.md](archive/2026-10-18-p7-04-import-review-61k-operability-design.md)
- [2026-10-24-p706-a02-a06-acceptance-design.md](archive/2026-10-24-p706-a02-a06-acceptance-design.md)
- [2026-10-30-p709-defb-home-flow-paging-design.md](archive/2026-10-30-p709-defb-home-flow-paging-design.md)
- [2026-11-04-b6-group-card-paged-enumeration-design.md](archive/2026-11-04-b6-group-card-paged-enumeration-design.md)
- [2026-11-05-p7-04-import-review-paged-read-design.md](archive/2026-11-05-p7-04-import-review-paged-read-design.md)
- [2026-11-13-p7-04-b1-b4-windowed-read-design.md](archive/2026-11-13-p7-04-b1-b4-windowed-read-design.md)
- [2026-11-13-maxrig-firstpage-target-design.md](archive/2026-11-13-maxrig-firstpage-target-design.md)

## P8 Android 功能与界面深化

- [2026-11-08-p8-00-visual-nav-baseline-design.md](archive/2026-11-08-p8-00-visual-nav-baseline-design.md) — approved（§2/§3 的 Android 部分已由 `D-374` 取代）
- [2026-11-11-p8-01-account-reconciliation-design.md](archive/2026-11-11-p8-01-account-reconciliation-design.md) — approved
- [2026-11-11-p8-01b-widened-reconciliation-design.md](archive/2026-11-11-p8-01b-widened-reconciliation-design.md) — approved
- [2026-11-11-p8-02-search-filter-design.md](archive/2026-11-11-p8-02-search-filter-design.md) — approved
- [2026-11-12-p8-03-refund-entry-design.md](archive/2026-11-12-p8-03-refund-entry-design.md) — approved
- [2026-11-14-p8-04-self-entry-import-design.md](archive/2026-11-14-p8-04-self-entry-import-design.md) — approved
- [2026-11-15-p8-05-readable-export-design.md](archive/2026-11-15-p8-05-readable-export-design.md) — approved
- [2026-11-15-p8-05-readable-export-device-evidence-registry.md](archive/2026-11-15-p8-05-readable-export-device-evidence-registry.md)
- [2026-11-16-p8-06-report-drilldown-design.md](archive/2026-11-16-p8-06-report-drilldown-design.md) — approved
- [2026-11-22-p8-07-stage-acceptance-design.md](archive/2026-11-22-p8-07-stage-acceptance-design.md) — approved
- [2026-11-27-android-presentation-cleanup-design.md](archive/2026-11-27-android-presentation-cleanup-design.md)

## D 编号专项

- [2026-11-14-d322-count-driven-group-entry-design.md](archive/2026-11-14-d322-count-driven-group-entry-design.md)
- [2026-11-15-d330-group-card-presentation-d7-closeout-design.md](archive/2026-11-15-d330-group-card-presentation-d7-closeout-design.md)
- [2026-11-15-d332-confirm-vs-round-semantics-design.md](archive/2026-11-15-d332-confirm-vs-round-semantics-design.md)
- [2026-11-15-d333-landing-decouple-design.md](archive/2026-11-15-d333-landing-decouple-design.md)

## 平台、CI 与视觉专项

- [2026-11-09-ci-verification-tuning-design.md](archive/2026-11-09-ci-verification-tuning-design.md)
- [2026-12-09-android-hig-visual-system-design.md](archive/2026-12-09-android-hig-visual-system-design.md) — superseded（外壳、材质、图标与导航由 `D-375` 取代；账务呈现与显示契约继续生效）
- [2026-12-11-android-visual-shell-revision-design.md](archive/2026-12-11-android-visual-shell-revision-design.md) — approved
