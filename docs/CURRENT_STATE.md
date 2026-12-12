# 当前状态

## 现在

- 阶段 8（Android 功能与界面深化）已按 `D-367`（2026-11-26）收口；规划顺序为 P8-00～P8-07（D-300）。
- 未编号专项「Android 呈现专项」已按 `D-373`（2026-12-08，用户裁决）收口：E 以「未发现产品缺陷 + 云端窗口失败明确吸收」结项，33 屏缺证登记为 `E-RES-01`、不记 PASS。A–D 已按 `D-369` 交付——A 呈现基座（#451，squash `d6d63b84`）、B 主 Tab（#454，`51821c05`）、C 二级页面（#453，`51db1c12`）、D widget/图标（#452，`a2d076e3`）；E1 取证 rig（#455，`ad6531a5`）与 E2 屏幕覆盖（#457，`88f4958b`）已落地，当前 18 屏。E 的收口口径见 `D-373`，读数与残余见 `D-370`。
- 呈现专项最近一次四组合 sweep 为 `ed8be2bf` 上的 run `46216790677`：四组均跑完，`sweep.json` failures 0、总耗时 4535.967 s；四组均未生成 `system-anr.txt`（无清除或重发记录），`gate` 仅 1/4 通过（只有 `dark-1.3`）。其余三组共 33 屏未取得（`light-1.0` 18、`light-1.3` 7、`dark-1.0` 8；`dark-1.0` 的 `presentation-asset` 通过），逐屏窗口签名与计数见 `D-370`；rig 的已登记未修限制也见 `D-370`。云端证据仍是唯一验收通道；本地 `local-diagnostic` 运行只作补充诊断，不是验收证据。
- P8-00 视觉与导航基线的规格已按 D-301 批准，D-305 以验收向量 8/8 收口；仅余 TalkBack 仅取语义树一项。该规格的 §2/§3（暗色六屏与暗色 token）在 Android 端已由 `D-374` 取代，桌面与 `LEGACY` 呈现继续沿用。
- Android 界面修订（2026-12-11 用户裁决，`D-375`）已交付批 1、批 2 与批 3 的页面迁移：外壳换成无顶栏 + 悬浮玻璃 dock + 悬浮圆钮 + 240dp 抽屉（打开时底层压暗）；记一笔改成底部 Sheet 并带未保存确认；搜索、标签/商家浏览、收支日历、预算配置改成底部 Sheet，其余二级页从右侧推入且返回跟手；管理页、设置页、关于页、交易详情、对账、导入四页、备份/导出/恢复/回收站六页、账户流水/借贷头寸/商家累计/报表钻取/注释编辑六页都已换成新族外观；加载与失败文案只陈述状态。规格 = [Android 界面修订：组件库风格外壳与导航](specs/2026-12-11-android-visual-shell-revision-design.md)（approved，`D-375`）。该规格取代 `D-374` 的顶栏、Tab 栏形态与最小化、抽屉宽度与后缀、材质构成与挂载点、HIG 族取值与图标集，以及决定 11 的玻璃档位一项；`D-374` 的账务呈现、金额掩码与其后各条的显示契约继续生效。
- 未编号专项「Android 按 iOS-HIG 设计系统重做」已实施到 S4 完成：设计规格按 `D-374`（2026-12-09，用户「开批 S0」）批准，规格 = [Android HIG 视觉与交互系统设计](specs/2026-12-09-android-hig-visual-system-design.md)。已交付 12 个实现 PR，每片一个 PR、四项必过 + `Android instrumented tests` 两分片 + 合并树守卫零动作：S1 设计基座 #486（`6e7f2fa4`）、S2 外壳/设置/材质 #487（`5d640cf4`）、S3-1 记账 Sheet #488（`5904574a`）、S3-2 首页与交易详情 #489（`ba11b34d`）、S3-3 账户/分析/核对 #490（`91e6cd58`）、S4-1 结果页两键与核心组件 #491（`ad1d6b21`）、S4-2 七小屏 #492（`b76df057`）、S4-3 六流程屏 #493（`c302fb43`）、S4-5a 借贷头寸 #494（`f92f6e52`）、S4-5b 商家累计 #495（`a388fe8e`）、S4-5c 标签/商家浏览 #496（`317fd951`）、S4-4 导入审核五面 #497（`56810b98`）。S5 只做证据收尾与状态文档同步，零产品代码。该专项的规格状态已标 `superseded`；外壳、材质、图标与导航四部分由 `D-375` 取代，账务呈现与显示契约部分继续生效。
- HIG 重做的现实范围：六屏（首页、账户、交易详情、记一笔 Sheet、分析、核对）+ 其余流程屏（`ui/hig/screens` 27 个文件；另设置/关于两页、记账入口三文件）+ 三个新页（借贷头寸、商家累计、标签/商家浏览）+ 结果链（结果页「再记一笔」/「完成」两键与完成腿刷新；§9.7 的「新行高亮」与 §10.4 的「返回后汇总滚动到顶」未实现，登记在证据矩阵的未覆盖项）+ 外壳（工具栏折叠、Tab 三形态、FAB、底部 accessory、抽屉四组、`HigTransitionHost` 转场）+ 设置三项持久化与全局金额掩码 + 导入审核五面（入口、候选审核、批量确认、提交中、会话管理）。以上各面都消费 HIG token 与组件（`ui/components/hig` 34 个文件）；例外是推入宿主 `HigDetailPush.kt`，它不直读 token，只组合 `HigTransitionHost` 与重建出来的首页父视图（批 3 起不再挂玻璃采样层，父视图的语义清空保留）。玻璃四个挂载点（工具栏、Tab 栏、Sheet 顶栏、底部操作条）随 `D-375` 一起退役：新族改用组件库的模糊模块加自绘 1dp 边光，`HigGlass.kt` 的引擎本体已删除，只留 `HigGlassLevel` 枚举供 P8 token 使用。P8 分支逐字节保留、桌面默认 `P8` 不变、`D-369` 显示契约不动。
- 呈现回归口径：`*PresentationTest` 现为 28 个文件、2,181 次 `assert*` 调用（2026-12-11 在 `56810b98` 上实测：`git ls-tree -r --name-only 56810b98` 计文件、`git grep -o -E 'assert[A-Za-z]*\('` 计调用；口径为断言调用次数，不等于 `assertEquals` 行数）；S1–S4 各批对既有断言零改动，新增断言随各片新测试文件。Android instrumented 清单为 19 类、63 例，按两分片跑。
- P8-01a 的四个实施批已交付，V-10 由 CI 模拟器上的 instrumented 链路关账；P8-01b 已按 D-309 批准并交付（PR #305 squash = `254a21d7`）。
- P8-02 已按 D-311 收口：V-1…V-12 全 PASS 含披露。
- P8-03 已按 D-313 收口：V-1…V-19 全 PASS 含披露。
- P8-04 已交付（六批）；P8-05 已交付（设计门 D-331 + 三批）。
- P8-06 已按 `D-364` 收口：V-1…V-19 全 PASS（V-12 于 2026-11-24 由设备 run `45233075019` 取证）；批 1–6、报表/日历呈现、身份与余额修订均已落地，最后落地 `412c9dbc`。
- P8-07 已按 `D-367` 收口：三条跨切片流程、Q3 补证与 Q5 两组规模读数均已在固定候选上取得（固定候选身份、八组读数与残余见 `D-367`）；设计批准仍按 `D-363`，与阶段验收分列。
- schema 当前为 v42；v1→v42 共 41 个迁移文件（v39/v40/v41 为 D-372 的 incomplete 修复、决策草稿/显式选择、选择守卫 INSERT 三条边（39.sqm 为状态守卫 drop+重建，40/41 为加性））。
- golden v2 的 RG-01～RG-12 共 12 个 case 已全部发布（`golden/rules-v2/`）。
- 阶段 7 已于 2026-11-05 按 D-296 收口，验收向量账 59 / 62 ≈ 95.2%。

## 验证证据

四个 Kotlin 模块的 JVM 测试与 Python 套件在最近一次完整验证中全部通过，零 failure、零 error。逐模块计数随测试增删而变，不在此复制；验证命令见 [README](../README.md)，实际结果以 `build/test-results` 下的报告为准。

- `RG-01`/`RG-02` 完整比较 oracle 验证证据（R3 登记，D-088）：`Rg01FullStateOracleTest`（8 roots / 11 ops / 19 states）与 `Rg02FullStateOracleTest`（11 roots / 13 ops / 24 states）经独立 spec/quality review 双 PASS，distinct verifier 11/11 PASS（D-087，merge `f9da4b6`，2026-08-10 验证记录）；数字以测试文件头注释与 D-087 登记为准。验证记录见 `docs/PROJECT_STATE.local.md`（2026-08-10）。

## 当前环境

- Kotlin Multiplatform 插件版本为 `2.4.20`、Gradle Wrapper 版本为 `9.5.0`、JVM 工具链为 JDK 21；Compose Multiplatform `1.12.0`、Android Gradle Plugin `9.3.1`（D-141 技术栈升级批）。
- 四个 KMP library 的聚焦 JVM 测试可在 Windows 本机运行；聚合 `check`、ktlint、migration verifier 与 Android/KMP 编译归 CI（验证分工见 `docs/CONTRIBUTING.md`「本机与 CI 的验证分工」）。
- 当前 16 GB Windows 主机上 Gradle/Kotlin 验证必须串行，使用单 worker 和 1 GB heap，并在每次运行后停止 Gradle daemon；具体命令见 `docs/CONTRIBUTING.md`。
- Python 核心测试和文档验证可在 Windows 上运行。
- `ledger-data` 已有 Android 编译目标；共享模块现含新增 `app-ui`（P5-03，androidTarget + jvm，compose）；`desktop-app` 与 `android-app` 两个组合根模块按 P5-02 建立、按 P5-03 只保留平台入口与组合根装配（共享 UI 由 `app-ui` 承载）。桌面应用经 `.\gradlew.bat :desktop-app:run` 启动；Android 调试 APK 经 `.\gradlew.bat :android-app:assembleDebug` 构建（本机 R-9 OOM 时经 CI artifact 获取）；模拟器安装/启动人工门已于 2026-08-30 关闭。
- SQLDelight `2.3.2` 与 Android system SQLite 已确定用于当前正式持久化边界；当前 schema 为 v42。CMP 栈与桌面驱动已确定（D-117），导航、依赖注入、同步与更广泛查询方案仍未选择。

## 未完成门槛

- `P706-A06` 真实掉电腿：需真机的验收例外，保持 BLOCKED/SIMULATED，不转 PASS。
- A03-8b 会话内瞬态读失败→重试缺证（D-275 第 2 条：终态，不记 PASS、分母保留、不排期）。
- P8-01a：V-10 证明端口链路与账务不变量，不证明屏渲染与导航。
- P8-04：V-6 设备链缺确认腿与写出失败类型化；V-7 只取得 1,000 行设备读数，maximum 档未取得。
- P8-05：已交付但未无条件收口——V-8 TalkBack 语音腿（registry R2）与 V-9 真机 Excel/WPS 打开腿（registry R1）各缺一项设备证据。
- P8-06：无阻断门槛（19/19 按 `D-364` 收口）；残余（索引、快照边界、期间控件歧义、单连接语句数、日历色阶与性能阈值）见 `D-364` 残余段，均不并入 PASS。
- P8-07：无阻断缺证；`P8-05` R1/R2 为已登记例外（缺证、不记 PASS；取得合格真机证据后按原向量闭合，见 `D-367`）。
- A-PERF 遗留观察：`OBS-APERF-INPUT-FREEZE` 与 50k 冷读 31.62 s 无闭合记录（见归档「未完成门槛」旧条目）。
- Android 呈现专项 E：33 屏云端缺证登记为 `E-RES-01`（不记 PASS；在固定候选取得云端四组合 `gate` 全绿并完成逐图复核后按原判据闭合，见 `D-373`／`D-370`）。
- HIG 重做的设备侧视觉证据尚未取得：规格 §14.3 的对比度（各档 × 浅深）、`dumpsys gfxinfo` 帧时间、TalkBack 六屏走查、8 步走查截图与真机玻璃观感均无读数，按「未覆盖、承接 S5 之后的人工走查」登记，不记 PASS；逐项清单见 `local/artifacts/hig-restyle-2026-12-11/evidence.md`。

## 唯一下一步

Android 呈现专项已按 `D-373` 收口（A–D 交付、E 明确吸收 33 屏为 `E-RES-01`），该残余在固定候选取得云端四组合 `gate` 全绿并完成逐图复核后按原判据闭合。Android HIG 重做已交付 S1–S4（12 个 PR，最后落地 `56810b98`），S5 为证据收尾批（状态文档同步 + 规格文字修订 + 证据矩阵，零产品代码）；其后的唯一下一步 = 在真机上按规格 §14.3 完成对比度、`gfxinfo` 帧时间、TalkBack 与 8 步走查取证，并由用户实机目检作最终视觉裁决（未取得前不记视觉 PASS）。

## 历史

历史记录见 [状态历史归档](ARCHIVE_STATUS_HISTORY.md)。
