# 决定记录

## 编号规则

重要决定使用稳定的 `D-xxx` 编号。每项决定记录状态、结论、理由、影响和关联决定。决定被取代时保留原编号并指向新决定；详细产品行为和计算规则写入对应正式文档。

> `D-001`–`D-299` 的归档原文见 [DECISIONS_ARCHIVE.md](DECISIONS_ARCHIVE.md)。

## D-300 阶段 8 改为 Android 功能与界面深化，Desktop 工作台暂缓排期

**状态：** 已批准并登记（2026-11-06；用户明确要求先做 Android、暂缓 Desktop，并在分切片计划后更新路线图）。本条只批准阶段方向与规划顺序，不批准切片实施。

**背景：** 阶段 7 已按 D-296 收口。D-296 对旧阶段 8 Desktop 入口的核对是当时的历史事实；D-299 已撤销 D-297/D-298 的批量导入规格。Android 目前有日常闭环与基础主题，但对账操作、搜索、自填导入、用户可读导出和独立报表仍需逐项设计与验收。Desktop 的产品职责保留，工作台排期后置。

**决定：**

1. `docs/ROADMAP.md` 的阶段 8 改为“Android 功能与界面深化”。按功能交付对应 UI、失败与空态、无障碍和设备证据；不设独立的纯换肤完成门。
2. 阶段 8 采用 `P8-00` 范围与界面基线、`P8-01` 账户对账、`P8-02` 搜索与筛选、`P8-03` 复杂事项入口、`P8-04` 自填资料导入、`P8-05` 用户可读导出、`P8-06` 报表与下钻、`P8-07` 整体验收与收口的规划顺序。每片的产品选择、账务行为、数据格式、迁移、性能阈值与实施范围由该片设计门冻结；规划编号本身不是批准的规格。
3. Desktop 批量工作台进入待排期方向；现有共享核心和 Desktop 外壳的编译与回归义务继续适用。D-297/D-298 不恢复为实施依据。
4. 阶段 9 保持可选同步和 AI 方向；其进入条件改以阶段 8 Android 离线流程、数据导出、版本历史、隐私和失败恢复证据为准，仍须保持共享核心双端兼容。

**阶段边界：** P7 收口及其 59/62 向量账、`P706-A06` 真机例外、既有账务和导入契约均不改判。本条没有产品代码、schema、迁移、构建或设备操作；竞品静态逆向仅作行为比较，不能生成产品规则或复制实现。

**下一门：** 为 P8-00 冻结范围和界面基线，再为 P8-01 账户对账冻结可观察流程与验收向量。正式实现从对应规格获批后开始。

**关联决定：** D-296（P7 收口及旧 Desktop 入口历史）、D-299（旧 P8 规格撤销）、D-142（Android 视觉与平台基线）、`docs/PRODUCT_REQUIREMENTS.md`（客户端职责与对账）、`docs/ROADMAP.md` 阶段 8/9。

## D-301 P8-00 视觉与导航基线：三 Tab、导入入侧栏、净资产按币种分块

**状态：** 已批准并登记（2026-11-08；用户在 `local/p8-00-design/P8-00-视觉基线草案-v1.md` 三事项上裁决「All」，规格随本条登记；同日用户批准实施批开工，规格已转 approved，实施范围 = 外壳批：token + 三 Tab + 侧栏含导入入口 + 顶栏账本选择器骨架 + 现有屏换皮，零新读模型、零语义变化）。本条只冻结呈现层基线，不批准任何业务功能新行为。

**背景：** P8-00 要冻结 Android 信息架构与界面基线。设计阶段吸收了 KernelSU-Style-UI-Kit 的布局语法（仅风格与布局规则，其 GPL-3.0 代码零复制）与 iCost 1.1.0 实机行为证据（摘要卡三点滑动、双字体结构、分类彩色图标）；全部转化为中立布局与 token，不复制受限实现。P7-01 起账户管理页已显示每账户余额，「资产页显示余额」是既有事实的呈现，不是新功能。

**决定：**

1. **底栏三 Tab**：`P503Tab` 收敛为 HOME/ACCOUNTS/ANALYSIS；本条修订 D-122/D-146 冻结的四 Tab 契约（D-146「底部布局语义不变，仅增 Tab 项」条款就此取代）。`IMPORT` 退出底栏枚举，导入路由与候选/确认/重复面语义不变；`OpenImportTab` 等第 4 类中立请求与 IMPORT 事件族不删除，处置（可达或类型化拒绝，不静默吞）在实施批逐条登记。
2. **导入入口**：左上 ☰ 侧栏「数据」组第三项「导入账单」，与备份恢复、回收站并列；侧栏其余结构沿 P8-00 既有已裁形态。
3. **净资产按币种分块**：资产页净资产＝每币种内「资产−负债」精确加总（整数 minor units），跨币种不合并、不折算、不引入汇率；单币种库退化为单块。依据：折算引入汇率取值与舍入，与金额精确铁律冲突。按币种分组余额读模型若现行投影不足，落地批补只读投影（零 DDL 预期）。
4. **暗色六屏基线与 token**：首页/资产/分析/交易详情/侧栏/账户流水的布局与暗色 token 集按规格 §2–§3 冻结；记账加号与 dock 同色（覆盖设计阶段借用 iCost 的蓝色加号方案）；四态样本、浅色主题、字体放大与 TalkBack 样本归落地批（P8-00 出口条件）。
5. **分析页周期分段与日均支出为呈现占位**：其查询能力、口径与规模边界归 P8-06；交易详情不设编辑/作废/修正入口（归 P7-05 既有语义，入口形态另批）；转账双腿详情、记账键盘、语音快记、收支日历内页均不在本基线。

**阶段边界：** 零账务语义变化、零写入路径变化、零 schema 变更预期（读模型投影若不足在落地批内处理并登记）。Desktop 不逐屏验收，共享代码编译回归由 CI 保证。规格中 V-1…V-8 是本基线的验收向量；实施批走 writer→独立评审→distinct verifier→CI 路由。

**关联决定：** D-300（阶段 8 方向）、D-122/D-146（被本条修订的 Tab 契约）、D-117/D-134/D-136（主题与玻璃层，暗色 token 与 Material3 回退共存）、D-143（目录管理余额投影先例）。

## D-302 CI 验证调参：文档快路径、trace PR 范围、合并后去重、设备抖动外移

**状态：** 已批准并登记（2026-11-09；用户批准「CI 调参立项」计划，规格 `docs/specs/archive/2026-11-09-ci-verification-tuning-design.md` 随本条登记，状态 approved）。实施分批进行，每批一个 PR、可独立回退；本条不授权任何产品代码、账务语义、schema 或迁移改动。

**背景：** 近 300 次运行实测：CI 131 次（其中 54 次是合并后派发，占 41%）、scale preflight 22% 红且全为模拟器启动失败、Windows 82% 被取消且零真红、近 150 提交中 43% 只碰 `docs/**` 与根 `*.md`（600 提交窗口按同一口径 28.5%）却跑满同一组 job。骨架（PR 四项必过检查 + 长尾夜跑）正确，需要的是调参而非重设计。

**决定：**

1. **文档快路径**：只碰 `docs/**/*.md` 与仓库根 `*.md` 的 PR 判为 `docs`，跳过 Kotlin 验证与 Android 构建步骤；Python 两片与 `Trace scan` 照常执行。`docs/` 下的非 Markdown 文件（golden 夹具等测试输入）判 `code`。其余路径判为 `code`，执行全量。分类器在无法判定时默认 `code`。四个必过 context 名不变——重活 job 保留在场上或由 gate 放行，gate 独立重算分类，不一致即红。
2. **Trace scan 范围**：PR 侧 = 当前树全部 tracked 文件 + 本 PR 新增提交；`main` 侧保证每个落地提交都被扫描——守卫派发全量时覆盖全历史，零动作路径内由守卫扫描落地提交。`TRACE_PATTERN` 与 agent 路径正则保持与 harness 逐字一致。
3. **合并后去重**：合并树守卫增加零动作路径——`main` 新提交能唯一解析出 PR（标题末尾 `(#N)`，或 GitHub 的 commit→PR 关联恰好一个已合并 PR 且其 `merge_commit_sha` 等于该提交）、该 PR 的 `mergeCommit` 等于落地提交、`tree(PR head) == tree(落地提交)`、该 PR 的 required checks 全绿，四条齐备则不派发全量，并在同一 run 内扫描落地提交；任一环节不可读或不等即维持派发。
4. **scale preflight 设备半边**：不再由 PR 触发，改合并后 + 夜间 + 手动，并改写其 `apks` job 条件使新触发下仍产出或复用整树 APK bundle；本项取代 D-200 第 2 条的 PR 自动触发，并修订第 4 条——驱动、校验与 workflow 改动的覆盖内容保留、改在合并后运行，同条「不新增定时任务」的约束由本项解除。
5. **Windows JVM tests**：删除 `pull_request` 触发，保留夜间与手动。
6. **手工设备 rig**：B6 / ENOSPC / P706-A06 / maximum-scale long 四个手动 rig 与 evidence 绑定逻辑保留，仅标注为历史验收工具；删除需单独裁决。
7. **Merge queue**：只评估，不实施。

**修订（2026-11-09，实施批 PR 4）：** 第 3 条的 PR 解析由「标题含 PR 号」放宽为「标题末尾 `(#N)`，或 GitHub 的 commit→PR 关联恰好一个已合并 PR 且其 `merge_commit_sha` 等于该提交」。原因是本仓库合并使用 `gh pr merge --subject` 显式给出消息，GitHub 不追加编号（实测 `d417ab85`、`dfa2bb3d` 均无编号），标题解析在本仓库永不命中。该关联是 GitHub 按落地提交建立的服务端记录，不是 D-196 所拒绝的「外部提供的 PR head 树」——树比较仍只取落地提交与该 PR head 两个对象自身的 tree。

**边界：** 分支保护配置与四个 required context 名零改动；零产品代码、零账务语义、零 schema、零迁移；每项一个批次，revert 即回退。

**关联决定：** D-190（单遍 CI 与合并树守卫）、D-197（Android instrumented 设备信号）、D-200/D-201（scale preflight 与 APK 来源）、D-216（本地诊断通道）。

## D-303 CI 墙钟调优：五分片按实测耗时装箱、拆迁移大测试、Android 就地提速

**状态：** 已批准并登记（2026-11-09；用户批准「1+2+3」墙钟调优计划，规格 `docs/specs/archive/2026-11-09-ci-verification-tuning-design.md` §10 随本条登记，状态 approved）。分批实施，每批一个 PR、可独立回退。

**背景：** D-302 落地后的实测：代码 PR ≈9.0 min；最慢分片 8.4 min（p90 9.4），而分片墙钟与类秒和不相关（969 s→488 s，1037 s→409 s）——单个 `LedgerDatabaseMigrationTest` 占 251.5 s / 48 例，落到哪个分片就拖慢哪个。`Android compile` 6.4 min，四条 gradle 命令全是 `--max-workers=1` 且无 `--build-cache`；`Kotlin tests core` 5.9 min 中单条 `check` 占 5.8 min。

**决定：**

1. **分片 3 → 5，按实测类秒装箱**（贪心 LPT，`make-ledger-data-shards.py --shards 5`）；`test-timing-report.py` 增 `--tsv`，各分片与 `kotlin-core` 上传 `timing-*.tsv` 工件（7 天），重排不再依赖日志抓取。装箱输入是 run `42578589867` 的 `Test timing report` 类耗时；批 A 自身 run `42587329475` 的 `timing-shard-*` 工件复算为 631/568/681/505/575 类秒，墙钟 5m45/5m10/5m00/3m14/5m24（D-302 后最慢分片中位 8.4 min）。
2. **拆 `LedgerDatabaseMigrationTest`（48 例 / 251.5 s）为三个类**（V1–V11、V11–V19、V20–V36，落地类名 `LedgerMigrationV1ToV11Test`/`LedgerMigrationV11ToV19Test`/`LedgerMigrationV20ToV36Test`），共享助手移入 `MigrationTestSupport` 基类；断言与测试名逐字不动，测试集合不变，只是类边界改变。
3. **Android 就地提速，不拆 job**：`android` 的四条 gradle 命令加 `--build-cache`，`--max-workers` 1 → 4。拆成两个 job 会让两边各自 `compileAndroidMain`，实测估算只省 ≈0.8 min，故不做。
4. **`kotlin-core` 并行度**：上传 `--profile` 报告工件；若提升 <0.5 min，再用 profile 数据另批按子项目拆分 `check`。（**原定的 4 → 6 已撤回**：六 fork 在四 vCPU 上超订，首轮实测 7.3 min 对基线 5.9，见批 C 落地段。）

**判据（批 F 按 5 次采样修正）与批 A 实测：** 目标改为最慢分片 **p50 ≤6.0 / p90 ≤7.0**、`Android compile` p50 ≤5.0（达成）、代码 PR 墙钟 **p50 ≤6.5**。修正理由：整轮墙钟的理论下限 = 最慢分片 p50 5.7 + 队列 ≈0.3 + 收口 ≈0.1 ≈ 6.1 min，原定的「墙钟 ≤5.5」要求分片比自身实测更快，不成立；W-1 的 5.5 与实测 p50 5.7 只差 0.2 min，落在同名分片跨 run 4.2–8.2 min 的波动内。原目标保留在本段作历史对照。批 A 三次 run 的最慢分片为 5.75 / 6.60 / 6.27 min（p50 6.27，基线 8.77–9.07），**W-1 尚未达成**；剩迁移大测试（278.5 s 独占一个 fork）与 `Android compile`（5m04–6m59），分别归批 B、批 C。合并后取 5 个 PR 采样核对。

**批 B 落地（同日）：** 分片清单按 run `42592454869` 的 `timing-shard-*` 工件重新装箱（三个新类的实测类秒为 124.9 / 154.9 / 26.8，取代按三等分的估算）；`LedgerDatabaseMigrationTest` 的 48 个 `@Test` 拆成 `LedgerMigrationV1ToV11Test`（12）/`LedgerMigrationV11ToV19Test`（21）/`LedgerMigrationV20ToV36Test`（15），共享助手与原文件级工具移入 `MigrationTestSupport.kt`（基类 + 同包 `internal` 顶层函数）；断言与测试名逐字未动，已用脚本比对拆前拆后测试文本字节相等。新增 `tests/python/test_migration_split_inventory.py` 作为 D-195 残余条要求的**用例数守卫**：48 个测试名逐字各一次、三类份额 12/21/15、原类必须不存在、三个新类各在分片清单登记一次。

**批 C 落地（同日，含两处修正）：** `android` 的构建步骤改为 `--max-workers=4 --build-cache`（此前全为 `--max-workers=1`、无缓存），但**单元测试步骤显式不带 `--build-cache`**——评审指出缓存恢复可让 Test 任务 FROM-CACHE，使必过检查在测试未执行时变绿（D-192 先例），故只对编译/装配步骤启用缓存。`Kotlin tests core` 只加 `--profile` 并上传 `gradle-profile-core`；六 fork 试验因四 vCPU 超订、首轮实测 7.3 min（基线 5.9）而**撤回**，保留四 fork，由 profile 数据决定是否另批按子项目拆分。W-3/W-4 采样取每个 PR 的**首次推送（冷缓存）**，0.5 min 判据读自带 profile 的步骤。

**批 D 落地（同日）：** ① 分片清单按 run `42599161481` 的 timing 工件重排（118 类；最重五类 V20ToV36 182.3 / P705TransferCorrectionCommitPortTest 177.1 / SqlDelightRg06StoreTest 156.5 / V11ToV19 114.7 / P705VoidRestoreCommitPortTest 101.4 s，分别落 1–5 片）。按同一批数字，旧清单最重片预测 690.3 s，新清单 633.3 s。**试过 `--spread-heavy`（先把最慢 N 类各放一片再 LPT）但评审证明它是 no-op**——LPT 从空箱开始，本来就先给最慢 N 类各一个空片；该参数未保留，改由 `tests/python/test_shard_packing.py` 守住装箱不变量（每类恰好一次、id 连续、确定性、均衡度、最重类不共片、空输入报错）。② `android` 的两条装配命令合并为一条 gradle 调用（4 → 3 次调用，任务集与产出不变）。③ 实测：run `42603993644`（首版 head）Android 4m46s、core 5.7、分片 4.8–6.6、墙钟 7.0；落地 head `1454796a` 的 run `42605582452` 为 Android **3m54s**、分片 **3.8–5.5**（最慢 5.5，首次触线）、core **7.05**、墙钟 7.5——core 的抖动说明它已是新的关键路径。

**批 E 落地（同日）：** profile 显示 `:ledger-data:verifyCommonMainLedgerDatabaseMigration` 单任务 **3m27s**，是 core 最长项且与测试任务无关；将其拆为独立并行 job `Kotlin migration verify`（`--max-workers=4 --build-cache`，无 Test 任务），core 的聚合任务用 `-x` 排除它，并删除 core 里原有的同任务显式步骤（正是这一步的删除让「只执行一次」成立——评审在批 E 首版抓到两处重复执行）。profile 证据：`gradle-profile-core` 工件（run `42605582452`，`profile-2026-11-09-11-01-53.html`）的 Task Execution 表列出该任务 3m27s。收口 job `Kotlin tests` 的 `needs` 增加该 job：docs 路径要求它 skipped、代码路径要求 success，四个必过 context 名不变。基准任务集不变（该任务仍执行一次，只是并行）。

**批 F 采样与判据修正（同日）：** 取 D 批之后 5 个 run 的实测——W-1 最慢分片 6.6 / 5.5 / 6.4 / 5.7 / 5.5（p50 5.7、p90 6.6）；W-3 `Android compile` 4.8 / 3.9 / 4.1 / 4.8 / 6.1（p50 4.8，**达成**）；W-4 墙钟 7.4 / 7.0 / 7.8 / 6.7 / 6.3（p50 7.0）；core 5.7 / 7.0 / 7.4 / 5.8 / 2.3（方差最大）。据此把 W-1 放宽到 p50 ≤6.0 / p90 ≤7.0、W-4 放宽到 p50 ≤6.5；W-3 不动。这是**修改已批准判据**，用户明示授权（「两个都放宽」）。

**边界：** 四个必过 context 名与分支保护零改动；APK producer 契约（`PRODUCERS` 与 job 名 `Android compile`）不变；零产品代码、零账务语义、零 schema/迁移；每批独立可回退。

**关联决定：** D-302（上一轮 CI 验证调参）、D-190（单遍 CI 与合并树守卫）、D-200/D-201（APK 来源与预检）。

## D-304 模拟器失败重试一次，并把 Gradle 发行包下载做成可重试

**状态：** 已批准（2026-11-09，用户要求「给模拟器失败加一次自动重试和 pin/缓存 Gradle 发行包」）。

**背景（采样 2026-11-09）：** `Android instrumented tests` 最近 20 次为 **18 成功 + 2 取消 + 0 产品失败**，`APKs` 中位 4.4 min（3.0–4.8），两片 2.6 / 2.8 min。`Android scale preflight` 最近 10 次为 **5 红（50%）**，逐条分类：4 次环境（`42600390790` app 未报 Ready、`42575086196` Android 调试桥退出 1 导致 Ready 缺失、`42573737434` emulator 5554 端口 connection refused、`42571382696` gradle 发行包 HTTP 504）与 1 次真实编译失败（`42572411767` 的 `:ledger-domain:compileKotlinJvm`，被 preflight 的 APK job 抓到）。即**多数红是基础设施噪声**，重试一次即可吸收绝大多数环境性失败。

**决定：**

1. **模拟器步骤失败自动重试一次**：`android-preflight.yml` 的规模演练、`android-instrumented.yml` 的每个分片与 fork fallback，首尝试 `continue-on-error: true` 并带 `id`，第二次尝试 `if: steps.<名>-attempt-1.outcome == 'failure'`（`<名>` ∈ {`scale`, `shard`, `fork`}，attempt-1 的 id 本身就以 `-attempt-1` 结尾），同一 AVD 配置；两次尝试之间先 `rm -rf` 掉失败尝试的证据目录（驱动用 `mkdir(exist_ok=False)`，不清会直接 FileExistsError），再向 job summary 写一条说明，**不静默**。job 的 `timeout-minutes` 相应放大到「两次尝试 + 校验器」。
2. **判定标准不变**：独立的 `validate` / `validate-fork` / `android-scale-validate.py` 校验器仍在 `always()` 下运行，重试只改变「跑几次」，不改变「算什么通过」；真实失败重试后仍然红。
3. **preflight 每次尝试各自计时**：原来的截止时间由独立步骤算一次，重试会继承已耗尽的截止时间；改为在 `--outer-deadline-epoch` 参数里直接写 `"$(( $(date +%s) + 900 ))"`（不能写成 `VAR=… cmd "$VAR"`——POSIX 在套用前缀赋值之前就展开参数，会传空串）。
4. **Gradle 发行包可重试 + 缓存**：`gradle-wrapper.properties` 的 `retries` 0 → 3、`retryBackOffMs` 500 → 2000（`distributionSha256Sum` 已 pin，校验不放松）；`android-preflight.yml` 的 `apks` job 增加 Gradle 依赖缓存与 wrapper 缓存，与 instrumented 的 apks job 同口径。

**预期与边界：** 第 1、3 条只影响设备类 workflow；第 4 条的 wrapper 重试是**全局**的（`ci.yml`、`windows.yml` 与所有必过构建都走同一个 wrapper），但它只增加下载失败时的重试次数、不改变任何构建内容；`distributionSha256Sum` 保持 pin，校验强度不变。不新增或删除任何必过 context、不改用例清单与判定阈值、不把模拟器拉进 PR 必过。本条同时修订 D-200「设备 action 启动前记录绝对截止」的实现方式：截止时间改为每次尝试在参数里现算，语义不变。重试的代价是环境性失败多花一次模拟器启动（约 1 分钟），真实失败多花一次完整演练（≤15 min，且仍会红）。

**残余（登记）：** 重试会掩盖「偶发一次即过」的不稳定信号，因此 summary 必须留痕；若同一失败连续两次复现，仍然是红。真失败被重试后通过的情况，只能靠重试留痕与后续采样发现。

**关联决定：** D-303（CI 墙钟调优与模拟器层定位）、D-197（设备侧回归与预检拆分）、D-200/D-201（APK 来源与预检）。

## D-305 P8-00 V-8 判 PASS（含三项披露），P8-00 收口 8/8

**状态：** 已批准并登记（2026-11-10，用户指令「判 V-8和清横带」——判 PASS 与后续清横带并列为两条互不阻塞的路径；本条只登记判定）。

**判据来源：** `docs/specs/archive/2026-11-08-p8-00-visual-nav-baseline-design.md` §5 的 V-8——「首页/资产/分析各有空态样本；浅色主题与 1.3× 字号放大不溢出（P8-00 出口条件）」。

**证据：**

1. **空态样本（画布）**：首页 `01#E1s`／`01a#E1s`、资产 `02#E2s`／`02a#E2s`、分析 `03#E3s`／`03a#E3s`，三屏各暗/浅一对，登记于 `local/p8-00-design/_boards-index.txt` 与 `V8-samples.md`。
2. **1.3× 设备读数**：`Android font-scale sample` run `42796718536`（`main` = `4cb91192`，AVD `ul-fontscale` / pixel_6 / API 36，`system font_scale` 1.3）——三屏截图 `home.png`／`asset.png`／`analysis.png` + 三份无障碍树 + `host.json` 落 artifact `fontscale-sample-4cb91192…`，gate 原文 `gate: font-scale sample complete — three screens captured with their empty-state copy visible`。
3. **该读数先抓到并已修的真实缺陷**：1.3× 下底栏每个 Tab 的字形（首/账/析）被 M3 `NavigationBar` 的固定 80 dp 容器压到标签上；PR #291（`4cb91192`）把底栏改为最小高度自绘行（`heightIn(min = 64.dp)` / 项 `56.dp`，选中胶囊 40×28 只包字形），复验 run `42796718536` 成对裁切对比确认分离。

**披露（登记，不并入 PASS 的门槛，也不抹除）：**

- **(a) 标签行底下的浅色横带**：1.3× 与（待对照的）1.0× 均在，跨三个标签、宽于胶囊；非本向量所指的「放大溢出」，本判定不把它算作 V-8 失败，但列为独立观察项，由「清横带」路径单独处置。
- **(b) 首页空态文案不可达**：全新安装的空账本走「流水 · 共 0 笔 + `2026-11：该月无交易。`」，`P503OverviewScreen.kt:155` 的 `账本为空，还没有任何交易。` 在接线 flow 的配置下永不呈现；`01#E1s` / `01a#E1s` 画的是这条不可达文案。改文案、改分支或改画布属产品裁决，不在本条内。
- **(c) TalkBack 只取语义树**：本轮以无障碍树证明文本节点齐全，未做真实朗读巡检，沿 A-03 与 D-181 的披露口径登记。

**边界：** 本条只关闭 P8-00 的 V-8 与 P8-00 整体出口（8/8）；不表示 P8-01～P8-07 有任何进展、不批准任何切片的规格或实施，也不改写既有验收向量（阶段 7 的 59/62 与 `P706-A06` 例外保持不变）。设备读数取自单一镜像 profile（API 36 / pixel_6 / 1080×2400 / density 420），其他镜像未复验。

**关联决定：** D-301（P8-00 基线批准）、D-300（阶段 8 改向 Android）、D-281（云端 AVD 为设备测量唯一路径）、D-302（历史 rig 保留但非门禁）、D-181（TalkBack 披露口径）、D-296（阶段 7 收口）。

## D-306 dock 改画 token 填充：玻璃层自幽灵（OBS-P8-DOCK-GHOST-01）闭环

**状态：** 已批准并登记（2026-11-10，用户指令「判 V-8和清横带」中的清横带一条；判定见 D-305）。

**现象与定位：** 底栏标签行位置长期存在两条半透明浅色带（约 1 px + 约 35 px，自第一个 Tab 延伸到第三个 Tab）。像素扫描证明 dock 填充均匀（`(186,186,190)`），4× 放大后为柔和渐变鬼影、与标签行完全同位；1.0×（run `42798902158`）与 1.3×（run `42796718536`）同形，故**不是字号放大造成的溢出**。`GlassBackdropSource` 只包住页面内容，但 dock 的 `GlassSurface` 采样结果把**自身的标签行**复现为底图——即 backdrop 采样把该表面的子内容一并纳入。

**决定：** 底栏不再采样玻璃背景，改为直接绘制已冻结的 dock/stroke token（`Surface` + `color = palette.dock` + `BorderStroke(1.dp, palette.stroke)` + `shadowElevation = 6.dp` + `dockRadius`）。这正是 F-Q2 已存在的回退形态，填充、描边、阴影与玻璃路径逐值相同；dock 位于纯色页面区域之上，含混采样除鬼影外不贡献任何可见信息。

**复验：** 分支 `fix/p8-00-dock-ghost`（`872dc649`）直跑 rig run `42801132521`（1.3×，`gate: font-scale sample complete`），4× 放大裁切中标签行浅色带**消失**，胶囊、字形、标签与选中指示器均正常。

**边界与残余：**
- `GLASS_ENABLED`、`GlassSurface`、`GlassBackdropSource` 与 Material3 回退路径**结构不变**（D-136 的技术结构保留），只是当前没有消费者：`GlassSurface` 的唯一调用点原为底栏。将来有覆盖非纯色内容的表面需要玻璃时，先验证 backdrop 是否仍自采样，再接线。
- 本条只改底栏的绘制方式，不改布局、字号行为或导航语义（b4d 的最小高度行保持不变）。

**关联决定：** D-305（V-8 判定与本次披露）、D-136（玻璃启用批）、D-134（主题与组件批）、D-301（P8-00 基线）、D-136 的 F-Q2 修复轮（dock/stroke token 双路径同源）。

## D-307 首页空态文案可达化 + 玻璃层自采样风险登记

**状态：** 已批准并登记（2026-11-10，用户指令「文案，玻璃复核」；文案裁决与玻璃复核两件事同批）。

**一、文案裁决（首页空态）**

**问题：** `P503OverviewScreen` 的空态条件原为 `state.transactions.isEmpty() && flow == null`。接线了 flow 读端时 `flow` 永不为 null，因此 `账本为空，还没有任何交易。` 在**出厂配置下不可达**；全新账本呈现的是月卡 + `流水 · 共 0 笔` + `已到末页` + `账户余额`（run `42701070511` 的 dump 可证）。`D-305` 已把该不一致登记为披露 (b)，`01#E1s` / `01a#E1s` 画布画的是这条不可达文案。

**裁决：** 修分支，不改文案、不改画布——空态话术由**账本级**交易总数判定（新增纯函数 `p8ShowsEmptyLedger(transactionTotal)`，`<= 0` 即为空账本），并在空态下补一行 `点右下角 ＋ 记第一笔`（与 `D-301` 基线画布一致）。**空月份不属于空账本**：有交易但当月无流水时保留月份行与流水骨架，不冒充空账本（新增用例钉住该边界）。

**证据：** 新增 2 例纯决策测试（空账本 = true；`transactionTotal = 12` = false）；`Android font-scale sample` 的 home 标记同步由 `流水 · 共 0 笔` 改为 `账本为空`，合并后以同口径设备读数复验。

**二、玻璃复核（自采样风险）**

**复核结论：** `GlassSurface` 现**无消费者**（底栏已于 `D-306` 改画 token 填充），因此当前不存在活跃的自采样面。风险本身未消除：`backdrop` 来自 `GlassBackdropSource` 围绕页面内容注册的层，采样范围可以包含表面自身内容——底栏就是把自身标签行复现成底图的实例。

**处置：** 在 `GlassSurface` 的 KDoc 增补 `OBS-P8-DOCK-GHOST-01` 警示与再接线前置条件：新增玻璃面前，必须对「玻璃内含文本」的敌意样本在两个字号下各跑一次，确认背景不回显自身文字；覆盖纯色区域优先用 token 填充。`GLASS_ENABLED` 与两条路径结构不变（`D-136` 技术结构保留）。

**关联决定：** D-305（V-8 判定与披露）、D-306（底栏停用玻璃采样）、D-301（P8-00 基线画布）、D-136（玻璃启用批）、D-281（设备测量走云端 AVD）。
## D-308 P8-01 账户对账设计门（P8-01a 冻结，P8-01b 登记）

**状态：** 已批准并登记（2026-11-11，用户批准四项裁决与九条正文；第 9、10 条由同日追问分别批准）。

**背景：** P8-00 已按 `D-305` 收口（8/8，仅余 TalkBack 仅语义树一项披露），阶段 8 的 P8-01～P8-07 尚无获批规格。P8-01 的设计门先做只读取证，五条现状决定了规格形状：(1) 写路径完整性谓词只认 `ACCOUNT_TRANSFER`（`Ledger.sq:9027-9039`），其余类型返回 `P408_POSTING_NOT_ELIGIBLE`；(2) `P408Matcher` 完备但零生产消费者（`P408Matcher.kt:119-182`，调用点全在测试）；(3) 读面资格要求「rg03 标记或有证据链或有对账行」（`LedgerEntryReadModels.kt:102-107`），而 `posting_reconciliation` 的产品行只由 v23 迁移种子与确认/修正写入，播种只覆盖 v23 之前的存量转账腿（`Ledger.sq:9112`、`22.sqm:143-152`），v23 之后新建的腿没有行，`PENDING` 只在旧腿上可达；(4) 无账户范围读、无「为什么匹配」读模型（`P408Reconciliation.kt:160-162`）；(5) matcher 的身份字段全部来自 `READY` 投影（`P408Matcher.kt:33-43`，`D-112`），而 intake 只建证据行（`SqlDelightImportSpineStore.kt:211-217`），投影只在导入确认、确认链接与修正路径产生，`P408EvidenceProjectionPort.materialize` 无生产调用者——未确认的导入行因此无法进入匹配。

**裁决：**

1. **两片切法。** `P8-01a` = 账户×队列 + 证据投影绑定 + 转账腿确认 + 审计回看，零迁移、零 schema 变更（停留 v36）、零账务语义变更；`P8-01b` = 扩面到全部真实资产/负债分录（v36→v37 回填 + `selectP408PostingIntegrity` 放宽 + 证据职责裁定），另开一票，不得据 `P8-01a` 规格实施。
2. **入口两处，同一用例。** 账户流水屏「账户对账」（账户视角队列）与导入审核候选行「用于核对既有分录」（证据聚焦模式），共用同一确认用例与呈现组件。
3. **确认面仅转账腿。** 转账两腿都可确认，职责按方向唯一裁定（`out` = `REAL_ACCOUNT_POSTING`、`in` = `DESTINATION_ASSET_POSTING`，`SqlDelightP408ReconciliationStore.kt:170-183`）；非转账真实腿如实显示「暂不支持在应用内核对」；状态与动作分开呈现，不用灰按钮伪装可用，也不因不可确认就谎称没有对账状态。
4. **双记账防护用派生标志，不新增状态。** 竞品无可吸收实现（其去重是解析器布尔位 `isSamePay`、对账是 `refundAccountId ∈ {0,-100}` 布尔位，`mBalance` 初始化后全文无赋值，见 `UL_ABSORB_2026-11-03.md:106` E2）；UL 侧改为由 `evidence_link` 是否存在派生「已用于核对既有分录」，并在导入确认路径加前置守卫 `IMPORT_EVIDENCE_ALREADY_RECONCILED`（类型化拒绝、零正式写入、零候选状态变化）。
5. **「有差异/待补资料」首片不可写，只解释。** 今天只有修正路径能写这两个状态，`PARTIAL` 无任何写入者；首片原样转述 matcher 三种成因（无唯一候选、来源时间不可比、资金事实不可解析），不新增持久面。
6. **金额口径。** 只呈现按币种的「已核对合计 / 未核对合计 / 条数」；**禁止**呈现「账户余额 − 区间明细合计」的差额（该算法已被语料自我否定），余额与报表不得由对账反推。
7. **审计回看。** 已核对腿展示证据来源、证据职责、匹配依据五字段与自然日距离、人工决定时间与状态历史（`confirmed`/`posting_replaced`/`corrected`）；新增只读查询，无 DDL。
8. **时间范围。** 首片不做范围选择器；队列 = 该账户全部未核对分录、按 `occurred_at DESC, posting_id ASC` 键集分页（页 100），范围选择器登记为后续。
9. **读面资格派生（修订 `D-145` §3.2.1）。** 无 rg03 行时，满足复合标记（`owned_by_user = 1 AND real_account = 1 AND kind IN ('ASSET','LIABILITY')`）或既有条款（已有活动证据链接或已有对账行）即合格，**只增不减**；合格且没有对账行时读作 `PENDING`（待对账）。rg03 标记仍优先且 `false` 胜出（费用腿照旧排除）。储值资产腿按 `ACCOUNTING_RULES.md:188` 必须可对账，不采用 RG-07 黄金夹具的场景专属储值排除。只改呈现派生，不改写入。理由：严格按第 1 条，队列在真实数据上恒空，首片不可用；而 `ACCOUNTING_RULES.md:241` 明写「对账发生在真实资产或负债 Posting 级别」，`D-145` 的「证据链存在性」派生是当时无确认入口时的诚实占位，本片建立了入口，占位的前提消失。代价：详情屏部分真实腿从「无对账资格」变为「待对账」，属可观察行为变化，需登记并设备复验。
10. **投影绑定并入首片。** 未投影的导入证据在进入候选前，由用户明确「这行属于此账户」，应用层调用 `P408EvidenceProjectionPort.materialize` 物化 `READY` 投影。投影内容不可变、当前权威行只能由既有修正路径取代，应用内不提供改绑或解绑；界面必须在动作前写明不能在应用内改绑，浏览时不得静默物化。该步登记为派生写：只写 `evidence_projection`，零账务效果，同参数重放 `NoChange`。

**证据：** 规格 `docs/specs/archive/2026-11-11-p8-01-account-reconciliation-design.md`（流程、读写契约、V-1…V-11 验收向量、范围边界）。现状事实逐条见该规格 §1 与本节背景的 file:line。竞品侧两处：`BUSINESS_LOGIC.md:234`（`isSamePay` 布尔去重位）、`UL_ABSORB_2026-11-03.md:106`（E2：`mBalance` 恒 0，「差额即未记账」是产品意图而非实现）。

**边界：** 本条批准的是 P8-01a 的设计，不授权 P8-01b 的迁移、不改变任何既有账务语义、不动 `worktree` 之外的实现拓扑；实施仍需单一 writer、独立规格与质量评审、distinct verifier、主代理最终检查与完整受影响套件（`HIGH_RISK_OPERATIONS` 高风险拓扑）。P8-01 的其余切片、阶段 7 的 59/62 与 `P706-A06` 例外均不变。

**关联决定：** `D-103`（O-1…O-6 matcher 契约）、`D-045`/`D-015`/`D-048`（分录级对账、部分对账、修正后重匹配）、`D-145`（本条第 9 项修订其 §3.2.1 读面派生）、`D-156`（有效交易谓词唯一 SQL 定义点）、`D-089`（R-Q06-4 缺失载荷不得呈现为真零）、`D-301`（账户流水屏预留对账位）、`D-305`（P8-00 收口）。

## D-309 P8-01b 对账写面扩面：D-308 三处修订与 D1–D5 裁决

**状态：** 已批准并登记（2026-11-11，用户以「全选 A」批准 D1–D5 五项待决决定；据规格 `docs/specs/archive/2026-11-11-p8-01b-widened-reconciliation-design.md` 实施）。

**背景：** `D-308` 把 `P8-01b` 登记为「v36→v37 回填 + `selectP408PostingIntegrity` 放宽 + 证据职责裁定」，设计门取证后三项都不成立。回填不需要：读面无行即 `PENDING`（队列 `Ledger.sq:11673`、汇总 `:11810`、报告 `:9088`），详情有派生（`LedgerEntryReadModels.kt:133-138`），`confirmLink` 自建行并在 history 空时自补 `PENDING` seq1（`SqlDelightP408ReconciliationStore.kt:267-312`）；且它与金标契约相反——`GOLDEN_SCHEMA.md:466-468` 冻结「不合格腿没有对账记录，`not_applicable` 是派生显示值」，而 v23 种子已无账户过滤地为所有转账分录播种（`22.sqm:143-152`、`Ledger.sq:9125-9134`）。放宽共享查询会同时放宽修正面（kind）并收紧修正面（有效交易门，今天修正可作用于作废腿）。另有两个既有 P1 缺陷随本片修：带新 id 的请求永远确认不了已有行（`SqlDelightP408ReconciliationStore.kt:277-279`），写面谓词没有有效交易门（`Ledger.sq:9040-9052`）。

**裁决：**

1. **修订 `D-308`（一次修订请求，三项）。** ①取消 v36→v37 回填（规格 §1.5）；②把「放宽 `selectP408PostingIntegrity`」改为「新具名查询供对账写面 + 原查询冻结给修正面」（规格 §2.6；修正面消费者 `SqlDelightCorrectionStore.kt:135/178`）；③把「届时对读面的统一」收窄为「队列/汇总统一、报告登记 oracle-only」（规格 §2.8；`selectP408ReconciliationReport` 零生产消费者），并**反转 `D-308` 第 3 条的「确认面仅转账腿」**——写面腿集改为队列成员规则：当前版本 + `transaction_effective_state` + 复合标记 `owned_by_user = 1 AND real_account = 1 AND kind IN ('ASSET','LIABILITY')`（规格 §2.1/§2.3，`Ledger.sq:340-353`）。
2. **D1=A 职责呈现不变。** 两个持久 token 的释义：`real_account_posting` = 付款侧，`destination_asset_posting` = 到账侧；审计行仍原样印 storage token（`P503ReconciliationPresentation.kt:158`），零文案改动。**登记近似**：负债两向（信用消费是欠款增加而非付款、还款本金是欠款减少而非到账）与非资金流分录（期初、余额调整、储值预激活调整，`FormalLedger.kt:41-58`）的命名是近似；方向规则唯一实现仍是 `P408Reconciliation.kt:22-27`，两个 token 被三处 `CHECK` 锁死两值（`Ledger.sq:8409/8449/8568`）。
3. **D3=A 接受歧义增加（用户可见回退）。** 扩面后同账户同额同日的一条支出腿与一条转账腿互为候选，原本唯一命中的转账腿变为 `AMBIGUOUS`（今天 `SqlDelightP801ReconciliationCandidatesTest.kt:274-293` 钉的正是「只提议转账腿」）：从「自动唯一」变成「要求明确选择」，`AMBIGUOUS` 零写入。
4. **D4=A 证据分工。** 本片只给 JVM 证据（V-12…V-20），设备侧由 V-10 的 instrumented 链路承担（扩面后重跑同一用例），字号机静态屏与种子不动（`P801FontscaleSeedWriterTest.kt:183/202/227/243` 依赖「恰一笔转账、恰一条未核对腿」）。
5. **D5=A 退役枚举成员。** 删 `P801CandidateProposalFailure.LEG_NOT_TRANSFER_CONFIRMABLE` 与其测试期望；文案 `RECONCILIATION_NOT_CONFIRMABLE_TEXT`（`P503ReconciliationPresentation.kt:330`）保留，因为它同时是 `P408_POSTING_NOT_ELIGIBLE` 的标签，而该码在有效交易门下继续可达（规格 §2.5/V-14）。
6. **零 DDL、零迁移。** schema 停留 v36：无 `36.sqm`、无版本字面量变动、无索引、无 DB 级唯一约束；唯一写动作仍是既有 `materialize` 与 `confirmLink`；报告查询不重写，`P408Matcher` 与对账状态机不动。

**证据：** 规格 `docs/specs/archive/2026-11-11-p8-01b-widened-reconciliation-design.md`（§1 现状与两个 P1 缺陷、§2 冻结机制、§4 读写契约、§5 验收向量 V-12…V-20、§6 范围边界）。现状锚点：写面谓词 `Ledger.sq:9040-9052`（`ACCOUNT_TRANSFER` 在 `:9051`）、事实读只删 `:12020`、rg03 覆盖只进读面且落在 page CTE 内（§2.7）、报告 `:9086-9113` 继续只认转账。

**边界：** 本条批准的是 `P8-01b` 的机制与五项裁决，不改变任何既有账务语义、不改 UI 版式/文案、不动 `P8-01a` 已交付的读面契约（除第 1 项③的登记收窄）。**实施仍走高风险管理拓扑**：单一 writer、独立规格与质量评审、distinct verifier、主代理最终检查与完整受影响套件；不据本条直接改 `main`。登记残余见规格 §7（负债与非资金流职责命名近似、报告 oracle-only、`posting(ledger_id, account_id)` 无索引、v23 种子为不合格腿写入对账事实的既有偏差、写面可确认 `rg03=false` 而读面不可见）。

**关联决定：** `D-308`（本条第 1 项修订其第 1、3 条并取消回填）、`D-145`（读面派生，已由 `D-308` 第 9 项修订）、`D-103`（matcher 五字段契约）、`D-112`/`D-113`（投影与投影权威）、`D-156`（有效交易谓词唯一 SQL 定义点）、`D-089`（缺失载荷不得呈现为真零）、`D-301`（账户流水屏预留对账位）。

## D-310 P8-02 搜索与筛选设计门批准

**状态：** 已批准并登记（2026-11-11，用户逐条批准 D1–D5 与「分类臂」；据规格 `docs/specs/archive/2026-11-11-p8-02-search-filter-design.md` 实施）。

**背景：** `P8-00` 冻结了首页搜索胶囊的形态并把搜索行为移出；开工前搜索面**零实现**（无屏、无 state、无 event、无端口），生产 schema 亦**零文本检索**（唯一 `LIKE` 是 rg03 排序技巧 `Ledger.sq:2691`，FTS/虚拟表全仓 0 命中）；全部既有性能地板都在**搜索条件之外**（`D-294` 0.6 s 的口径是**导入审核候选**列表的键集分页首屏（页 50 **候选**、无搜索条件，且该夹具只有 2 笔交易）、`D-278` 2.61 s 登记不可比、50k 整表冷读 31.6 s 原始登记在 `D-148` 而 `D-159` 记录未复现），「带条件查询 + ≥50k + 设备计时」这一格为空（`D-289` 残余①）。

**裁决：**

1. **D1=B 关键词三臂。** 关键词 = 备注子串 OR 商家名 OR 分类名。名称解析分两张表：分类名在 `catalog_name_history`（`Ledger.sq:370`，`owner_kind IN ('account','category')`），商家名在 `catalog_item_name_history`（`Ledger.sq:590`，`owner_kind IN ('tag','merchant')`），各得一 id 集。命中落行：备注读 `transaction_version.note`（`Ledger.sq:24`，可空）；商家臂走 `transaction_annotation_current`（`:687`）→ `transaction_annotation_revision.merchant_id`（`:645`，索引 `:656`）；分类臂走 7 张 `rg*_posting_semantic` 的 UNION（先例 `Ledger.sq:10328-10335`）。金额不进关键词；**金额维度不在本片**。
2. **D2=A 性能首次标定。** 固定夹具 = **61k 交易**的可检索账本（备注/商家/分类三臂各有确定性覆盖）+ 默认窗 90 天 + 固定条件组；终点记两个数（端口返回首屏页 / 首屏渲染完成）；门槛由首轮读数登记为基线、不预设数字；设备走 instrumented 端口计时（补 `D-289` 残余①），JVM 同夹具对照。**不沿用** `D-294` 的 0.6 s 地板（其口径是导入审核候选分页首屏、页 50 候选且无搜索条件）。
3. **D3=A 独立结果面。** 全账本作用域；首页胶囊接线；标签/商家筛选从分析页顶部搬入结果面并退役原入口，收口 `P8-00-功能屏幕状态全景清单.md:99` 的归置问题。
4. **D4=A 日历归 `P8-06`。** 本片不建日历读模型、不画月历；月份行的「收支日历」胶囊保持未接线。
5. **D5=A 零迁移。** schema 停 v36；首片条件 = 关键词 + 时间窗 + 标签 + 商家；账户/金额区间维度缺席，画布对应 chip 保持未启用且不静默隐藏。
6. **分类臂=A。** 接受 7 表 OR 逐行判定，靠强制时间窗兜底，登记为残余。

**不变量：** 只读面；账务行、余额、报表、版本、对账、作废恢复零变化；零 DDL、零迁移、零触发器、零 FTS。

**边界：** 本条只批准 `P8-02` 的设计与实施范围，不批准 `P8-03`～`P8-07`；实施仍走高风险管理拓扑（单一 writer、独立规格与质量评审、distinct verifier、主代理检查与完整受影响套件），不据本条直接改 `main`。

**证据：** 规格 `docs/specs/archive/2026-11-11-p8-02-search-filter-design.md`（§1 现状逐条 file:line、§2 机制、§4 读写契约、§5 V-1…V-12、§6 范围边界）。本地设计门草案与两路只读勘察归档在 `local/p8-02-design/`。

**关联决定：** `D-300`（阶段 8 方向）、`D-301`（P8-00 视觉基线）、`D-293`/`D-294`（分页读与性能口径）、`D-289`（条件查询设备腿与残余①）、`D-278`/`D-159`（本条背景引用的两条读数及其不可比/未复现登记）、`D-223`（标签/商家筛选形状）、`D-268`（首页分页与页键）、`D-148`（读治理、单连接 ANR 根因与 50k 冷读原始登记）、`D-089`（失败不得呈现为零）。

## D-311 P8-02 搜索与筛选交付与验收判定（V-1…V-12 全 PASS 含披露）

**状态：** 已批准并交付（2026-11-12）。`P8-02` 设计门由 **D-310** 批准（规格 `docs/specs/archive/2026-11-11-p8-02-search-filter-design.md`，approved v1），其实施批次全部合入 `main`：i1 读面 PR #308 squash `fa4e3262`、i2a 结果面 PR #310 `79c6ee1c`、i2b-1 字号机与种子时效 PR #312 `610099d9`、i2b-2 设备夹具与按需计时 PR #313 `015be2a1`，另有三次纯文档同步（#307 `4ce211e0` 设计门、#309 `b28f7709`、#311 `3d392715`、#314 `e8087255`）。四批实施均四门全绿、合并树守卫 zero-action 树相等；**零迁移、零 DDL**，schema 停 v36；`ledger-data` / `ledger-application` 的读面新增在 i1 内一次完成，i2a 之后**零数据层改动**。

1. **V-1…V-12 全部 PASS，每一条都写明证据类型**：V-2…V-7 由 `ledger-data` 的 JVM 真库测试（`P802SearchReadVectorsTest`）承载；V-1/V-10/V-11/V-12 由 `app-ui` 纯 reducer·呈现测试 + 全仓 grep 承载；V-8 由 JVM 与设备各一组读数承载；V-9 由设备四屏 marker + 人工读图承载。判定表在规格 §10。
2. **V-8 首轮基线（不预设门槛）**：JVM `232.1 ms`（`4d011372`，规格 §8）+ 设备 **`448.2 ms`**（run `43075174195`：61k 交易、默认 90 天窗、固定四项条件组、首屏 50 行、`totalCount` 436、schema 36，`ul-instrumented-2` / API 36 / shard 2 PASS 21/21）。两个数**不可相减**——设备夹具与 JVM 夹具的四条样本差异（腿类型、统计瞬时、分类臂来源、时钟与连接）已登记在规格 §9。**第二终点「首屏渲染完成」在本 rig 上未取得**：`uiautomator dump` 只返回可见节点（约 2.29 s 地板）、`gfxinfo framestats` 在 `swiftshader_indirect` 上不可换算（`D-166` 系列已登记的口径问题，见 `DECISIONS.md` 相关条目）、且本仓不引入 Compose UI 测试框架；未来路径是既有 `tools/python/android_scale` 的 B2 framestats。**该缺口不记 PASS、登记为残余**。
3. **V-9 的 1.3× 证据**：字号机 run `43060066555`（`profile=seeded`、`font_scale=1.3`）四屏齐全（`search-guide` / `search-results` / `detail` / `reconciliation`），gate 原文「markers visible and no previous-screen string left」；**人工读图**确认条件区十一项与结果行在 1.3× 下无截断、无重叠。机械 gate 只证明 marker 存活，裁切/重叠的结论来自人读图，此边界写进规格 §10。两处可读性瑕疵（「全部标签（与）」折行；结果行的裸 UTC 时间戳把备注挤到下一行并在词中断开，且日组与行内时区口径不同）**源自既有流水行格式**，登记不修。**朗读巡检未做**（沿 `A-03`/`D-181` 需真机）。
4. **V-10 与新行为**：分析页顶部「标签与商家筛选」入口退役（全仓 0 命中），筛选语义迁入结果面；「结果一致」按**谓词等价**成立（读层 V-5 对照 `tagMerchantFilterRows`，跑在全账本窗）。**强制近 90 天窗使行集与退役面的「全部交易」不同**，已登记（规格 §7）。商家月度累积块按 D7-3 随入口退役，不重建。
5. **实施期裁决（D7-1…D7-13）**：结果行不带标注徽章（守零 `.sq` 变更）/ 计数每页重算 / 累积块不重建 / 胶囊门控且读失败面不接线 / 结果面用 LazyColumn / 允许无条件提交 / 端口走 lease-scope var；i2b 三条再加：设备夹具用测试内分块多行写入、计时用例默认跳过只在派发带 `ul.p802.timing=1` 时执行、设备读数走 `workflow_dispatch` 的一条 extra-arg 通道。全部记在 `local/artifacts/p8-02-i2/rulings.md`。

**不变量：** 只读面；账务行、余额、报表、版本、对账、作废恢复零变化；零 DDL、零迁移、零触发器、零 FTS；搜索与筛选的任何失败都以类型化失败呈现，绝不渲染成「没有找到」。

**边界：** 本条只判定 `P8-02`，不判定 `P8-03`～`P8-07`；不覆盖 V-8 的第二终点、V-9 的朗读巡检、结果行开详情、商家月度累积块（四条均已登记为残余）。

**证据：** 规格 §8（i1 实施登记）、§9（i2b 设备腿与首轮基线）、§10（V-1…V-12 判定）；四批的评审与 verifier 记录见 `docs/PROGRESS_LOG.local.md` 2026-11-11/12 各条目；设备工件在 `local/artifacts/p8-02-i2b1-device/` 与 `local/artifacts/p8-02-i2b2-device/`（不入库）。

**关联决定：** `D-310`（本片设计门批准）、`D-300`（阶段 8 方向）、`D-301`（P8-00 视觉基线）、`D-289`（条件查询设备腿与残余①，本片的 instrumented 端口计时即其承接）、`D-294`（分页读口径，本片明确不沿用其 0.6 s）、`D-166` 系列（framestats 口径限制，第二终点缺口的依据）。

## D-312 P8-03 设计门批准（复杂事项入口首门＝退款到账；D-A…D-I；一次加性迁移）

**状态：** 已批准（2026-11-12）。批准对象 = 新规格 `docs/specs/archive/2026-11-12-p8-03-refund-entry-design.md`（**approved v1**）。本条只批准**设计门**与首门范围，**不实施**；实施、独立评审、distinct verifier 与设备腿属后续批。依据：`docs/PHASE8_ANDROID_PLAN.local.md:45`（P8-03 分成独立小设计门、每门先核实运行时与产品规则、RG 核心存在不等于可接 UI、未开门类型保持未交付）与 `:58`；`docs/ACCOUNTING_RULES.md:140-158`。

1. **D-A = A2（用例片）**：六类复杂事项全部有领域/持久化管线，但**产品组合根不实例化任何 `Rg*` store**（三处零命中）；唯一先例是 P7-02.C 的「产品自有表 + 独立用例」。故本片按「新应用用例 + 入口面」设计，不是纯 UI 片。
2. **D-B = 首门开退款**：理由不是「数据已在库里」，而是规则边界最窄（同币种 CNY、单分类原支出、自有真实资产到账），且**今天不存在任何 ASSET 到账退款的产品路径**（导入只产负债到账的 `createCreditRefundReceipt`）。
3. **D-C = 允许一次加性迁移，本门使用**：schema v36 → **v37**（`36.sqm`）：新增 `manual_refund_receipt`（稳定 `relationship_id`、`request_id` 幂等键、`request_fingerprint`、复合外键、`confirmation_marker` CHECK、不可变触发器）+ 一个 `(ledger_id, original_transaction_id)` 索引。**复合外键方向必须是 `(transaction_id, ledger_id)`**（`ledger_transaction` 的唯一键是 `UNIQUE (transaction_id, ledger_id)`；全仓 119 个复合外键同向）。
4. **D-D = D1（扩 `EntryType`）**：`EntryType` 增 `REFUND_RECEIPT`，只增不改既有五类；但**必须同时修七处穷尽性/误显示**（`switchType`、`validateEntryTypeSupported`（今天零生产调用者）、确认页标题、`P503Reducer` 初始草稿与「再记一笔」、`P503EditScreen` 两处 `else -> 支出`、`ExternalNavigation` 保持只路由收支）。「再记一笔」的冻结：退款保存后产出**空支出草稿**（无继承分类/原主账户/到账账户）。
5. **D-E = 排除图片凭证**（清单行 10 已入 C 类远期池）；**D-F = 验收向量以 `:45` 的五项出口为骨架，每条注明证据类型**（JVM 真库 / 纯 reducer·呈现 / grep / 设备工件 / 人读图），沿 P8-02 收口做法。
6. **D-G = 不写 `rg07_*`，关系由产品自有表承载**。v1 曾设想复用 `Rg07Operations.ManualReceipt`，被两路独立评审判**不可执行**并逐条复核：①它在 `refundRelationId == null` 时直接 `REFUND_RELATION_NOT_FOUND`，建不了第一条关系；②`isCompleteAcceptedInput()` 要求 3 个来源时间与 2 个固定 mode 字符串，产品不采集这些；③`selectRg07OriginalExpense` 内连 `rg07_posting_semantic`，**产品交易根本不在候选里**；④`DECISIONS.md:1335`「共享链只被产品路径写；**竖井只被 jvmTest 写**」，竖井不是产品归宿。
7. **D-H = 两条规则读法（用户 2026-11-12 亲裁「两条都认」）**：①`ACCOUNTING_RULES.md:142` 的「按实际出现情况保存各事件时间 + 追加不可变历史」——手工到账流程只实际出现「到账」与「确认」，故**一行不可变 + 触发器即其完整历史**，不建状态机表；②`:154` 的「手工请求保持待确认并产生零效果」——v1 **不建请求对象**，未确认即零写入，语义成立；待确认请求对象留给接商户通知的片。
8. **D-I = 类型集扩写**：`entry-foundation` 冻结的是类型集，本条把它从五类扩到六类；`EntryDraft.kt:11-15` 的注释随实施批更新。

**首门的实现要点（规格 §2/§4 冻结）**：候选条件用 **`COALESCE(canonical_kind, kind)`**（`kind` 是五值 legacy CHECK，`REFUND_RECEIPT`/`LEND`/`COLLECT`/余额调整都以 `EXPENSE` 写入、真值在 `canonical_kind`）**且当前版本有恰好一个正额支出腿**；上限基数 = **支出腿金额**，求和必须 join `transaction_effective_state`（作废退款释放额度）；提交时在同一事务内重校验原交易有效性与上限；拒绝码为八条闭集（含结构性超限 vs 剩余不足的**可判定**区分）；`Unknown` 只覆盖「提交后读取失败」，重试必须复用同一 `request_id` 并比对指纹；新增表必须登记进分类引用探针、账户引用探针与**作废守卫**（DP-13 探针今天只读导入路径）。

**不变量：** 除一次加性迁移外不改 schema；不改共享正式链语义；不改 `rg07_*`；退款不得记入普通收入、不得回写原消费日期、不得改原交易的对账状态。

**边界：** 本条只批准 P8-03 的**首门**（退款到账），不批准其余五类（余额调整、混合支付、分期/预付、图片凭证、信用卡账单与分期管理费）；不批准任何实施。

**证据：** 规格（approved v1）§1 现状逐条 file:line、§2 冻结机制、§3 D-A…D-I、§5 V-1…V-19（每条标证据类型）、§7 残余；三轮独立评审与一轮窄口径闭合复核的 findings 已在规格内逐条处置（v1→v4）。

**关联决定：** `D-310`/`D-311`（P8-02 设计门与收口）、`D-300`（阶段 8 方向）、`D-092`（竖井定位：验证语料、逐个退役、只被 jvmTest 写）、`D-074`（RG-04 分摊口径先例）、`D-106`（多期未来扣款 future_rule）、`D-228`（P7-05 切片先例）、`entry-foundation` 规格（类型集与保留矩阵）。

## D-313 P8-03 退款到账手工入口收口（V-1…V-19 全 PASS 含披露）

**状态**：`P8-03` 首门（退款到账手工入口）按规格 `docs/specs/archive/2026-11-12-p8-03-refund-entry-design.md`（approved v1）收口；未开门的五类（余额调整、混合支付、分期、图片凭证、信用卡账单与分期管理费）保持未交付，且不出现在类型列表与验收矩阵中。`P8-04`～`P8-07` 不受影响。

**交付**：i1 `0f42086d`（数据/应用层 + 一次加性迁移 v36→v37）/ i2a `a176e717`（候选读面；V-15 基线 20k 首屏 160.84 ms、50k 330.73 ms）/ i2b `7d32bc27`（入口 UI、三个共享结果族 fold、两根本接线）/ i2c `5a67f9e6`（字号机 `profile=refund` 与 seed）/ i2d `2a65e879`（1.3× 类型行 `FlowRow`）/ A-DOC `b2ad5876`。每条均四项必过检查全绿 + 合并树守卫 zero-action 树相等；除 i1 的一次迁移外零 DDL。

**判定**：V-1…V-19 全 PASS，证据类型逐条见规格 §9。`V-14` 的披露是 TalkBack 朗读巡检未做（只取语义树，沿 A-03/D-181 的既有口径）。V-14 的事实链：i2c 首跑 run `43181730122` 的 gate 绿但人读发现入口屏六类型行在 1.3× 下挤压（「退款到账」竖排、radio 被右缘裁切）→ i2d 改用 `FlowRow`（每项保持自身尺寸，五类型档不动）→ 复跑 run `43191563808` 两屏 gate 绿且人读入口屏与确认页 PASS。

**残余**：规格 §8 的 i2a/i2b/i2c 残余全部保留；i1 的 store `Unavailable` 无法区分「无行」与「回读失败」登记为 i1 债务（当前映射 `UnknownCommit`，不重试写入）。

**关联决定**：`D-312`（本切片设计门）、`D-311`（P8-02 收口先例）、`D-300`（阶段 8 方向）。

## D-314 CI 分片重排与 RG06 测试拆分（实测类秒与逐例耗时驱动）

**状态：** 已批准并登记（2026-11-12；用户先批准「分片重排」计划，后按「看这 23 个用例各自的耗时，拆」改为逐例实测驱动）。一批 tracked 变更：`ledger-data` 测试类 1 → 4（一个抽象支撑基类 + 三个子类）、`tools/ci/ledger-data-shards.txt`、`.github/workflows/ci.yml` 两处（类数注释 + dispatch-only 的 `junit-shard-*` 工件上传）、本条与 `docs/CONTRIBUTING.md` 两处同步。

**背景（实测）：** 近 15 次 `ci.yml` run 中，最慢 job 为 `ledger-data shard 3` 共 6 次（7.12 / 8.35 / 8.35 / 8.50 / 7.90 / 8.80 min）。同轮内最慢片与最快片相差 59–233 s，但与**次慢片**只差 35–88 s——此前按跨 run 比较得出的「片 3 慢 3 分钟」是统计口径错误。分片墙钟 ≈ `启动开销 + max(Σ类秒/4, 最重的一类)`（每片 4 fork，`CI_TEST_MAX_PARALLEL_FORKS=4`）。

**纯搬箱被否（同一批实测）：** 用 3 个绿色 run 的 `timing-shard-*` 工件取逐类中位秒，五片 Σ 为 582 / 629 / 878 / 672 / 713 s。`SqlDelightRg06StoreTest` 单类 205 s 且整类落在一个 fork 上，把片 3 的尾项钉死在 204 s 以上；**搬走其他类最多只能省 15 s**，因此不做纯搬箱。

**逐例实测（run 43205153118 的 `junit-shard-3` 工件，该类合计 205.3 s）：** `storePortsAllThirtyFourGeneratedIdentityCollisionBranchesAtomically` 63.40 s、`finalReceiptRejectsCanonicalGraphMismatchForEveryAction` 61.36 s、`storePortsFrozenEighteenRejectionsWithZeroWriteAndIdentityReuse` 13.45 s，其余 20 例合计 67 s；**前两例占 61%**。

**决定：**

1. **按重腿拆分**：`Rg06StoreTestSupport`（抽象基类，15 个 helper 转 `protected`；快照数据类与 `CNY`/`USD` 转同包顶层 `internal`，沿用 `MigrationTestSupport.kt` 的既有形状）+ `SqlDelightRg06LifecycleSnapshotTest`（20 例）/ `SqlDelightRg06RejectionEnumerationTest`（2 例：`finalReceipt…`、`storePortsFrozenEighteen…`）/ `SqlDelightRg06StorePortFanOutTest`（1 例：`storePortsAllThirtyFour…`）。23 个用例名与断言逐字未动——逐例字节比对 0 差异，helper 体仅在 `private` → `protected` 上有别。
2. **登记面**：清单 129 → 131 行，三个新类入片 1 / 2 / 4；`ci.yml` 类数注释 129 → 131。
3. **逐例耗时的采集面**：`ci.yml` 增 dispatch-only 的 `junit-shard-*` 工件（JUnit XML，7 天）。类级 timing TSV 无法回答「重类内部哪一例该拆」，而 PR 轮不应为此增加工件，故只在手动派发时上传。
4. **落地后按 4 个 run 的逐类中位秒再排一次**（不跑生成器：本机零执行约束；`make-ledger-data-shards.py` 配方保持不变）：把扇出类（51.3 s）由片 4 移入片 1、`EnumerationPerfV29ToV30MigrationTest`（44.2 s）由片 5 移入片 1，五片 Σ 由 588 / 685 / 675 / 732 / 724 变为 683.5 / 685 / 675 / 680.7 / 679.8（落差 10 s）。

**读数（run 43208264994，改测试源码后的冷缓存首推）：** 片 3 由历史 351–528 s 降至 **319 s**，不再是最慢片；最慢片转为片 4 的 501 s（该片含新入片的 51.3 s 扇出类，且该轮全部测试类重编译）。冷缓存轮不可与热缓存轮直接比较，第 4 条的再排即为热轮读数的前置条件。

**边界：** 零产品代码、零 schema/迁移、零依赖、零账务语义；四个必过 context 名与分支保护零改动；每项独立可 revert。

**残余：** ①两条 60 s 腿若主要是固定夹具开销（每条用例自建库、自建 catalog），拆分只改归属不改总量，届时须改为夹具复用或共享建库；②分片判据仍按 Σ 类秒，未建模 4 fork 的装箱并行度；③`docs/CONTRIBUTING.md` 那句「以 `manual_expense_request` 与 `manual_income_request` 两表为例」的表格举例与所列两处 `confirmed_*_receipt` 位置式 INSERT 不同表，属既有措辞漂移，本批只修死链不改正举例。

**读数补充（2026-11-12，热缓存轮 run `43210719821`）：** 改测试源码后的第一个热缓存轮墙钟 **7.13 min**（`Android compile` 245 s、`Kotlin tests core` 245 s），五片 277 / 350 / 155 / 309 / 406 s——片 3 由历史 351–528 s 降到 **155 s**，而最慢片变成片 5 的 406 s。据此确认：Σ 类秒只解释分片的**排序方向**，不解释墙钟绝对值；IO 密集的 SQLite 用例在 4 fork 下实测并行度在 2.1–4.4× 之间浮动，单轮读数不足以评判重排优劣。分片级调优至此进入噪声区，后续二选一：让两条 60 s 扇出腿共享夹具（本条残余①），或动 `Android compile`（245–383 s）。

**否证（2026-11-12，PR #328 关闭后登记）：** D-314 残余①提出的「让两条 60 s 扇出腿共享夹具」已被实测否掉，不要再试。做法是把 8 个已准备状态各建一次于临时文件库、34 个用例各拿一份 `Files.copy` 副本（省掉 26 次内存建库与 22 次准备提交），结果 `SqlDelightRg06StorePortFanOutTest` 由 51.3 s（run `43208264994`）/ 63.4 s（run `43205153118`）**升到 104.4 s**（run `43224378580`；同轮参照类不慢：`P705TransferCorrectionCommitPortTest` 167.2 s 对中位 172.9 s、`LedgerMigrationV11ToV19Test` 128.4 s 对 120.5 s）。原因是每例 2–5 次提交从内存库变成文件库后带上 `journal_mode=delete` + `synchronous=FULL` 的 fsync，其代价反超省下的建库。**教训：为省测试时间把内存库换成文件库是负收益；该用例的 51 s 属 store 提交逻辑本身的开销，只能靠减少每例提交次数或提升 store 性能来降。**

**关联决定：** D-303（分片装箱、迁移大测试拆分与判据）、D-302（CI 验证调参）、D-240（测试登记面：清单 + ci.yml 类数）。

## D-315 `Android compile` 拆出单元测试腿（生产者名不动，覆盖走既有收口门）

**状态：** 已批准并登记（2026-11-12）。一批 tracked 变更：`.github/workflows/ci.yml`（拆 job + 收口门判定）、`tests/python/test_ci_change_classifier.py`（收口门 `needs` 断言 + 覆盖断言）、`docs/CONTRIBUTING.md` 同步（job 清单、超时清单、文档快路径跳过清单、单测步骤缓存说明、fork PR 段落）、本条。

**背景（实测，run `43190021002`）：** `Android compile` 6.65 min，内部为 `Compile Android` 2.38 min、`Android app unit tests` 1.35 min、`Android app test sources and debug APK` 2.42 min、上传 0.14 min，三条 gradle 调用在同 job 内串行；该 job 已是代码 PR 的关键路径（245–383 s）。D-303 曾以「拆两个 job 只省约 0.8 min」否掉，当时该 job 3.9 min；现为 6.65 min，估算改为约 −1.3 min。

**决定：**

1. **生产者名不动**：`Android compile` 继续承担编译、装配、打包与上传，因此 `tools/python/android_scale/apks.py` 的 `PRODUCERS`（按 workflow 路径映射到确切 job 名）与 `tests/python/test_android_ci_repair.py` 的生产者夹具零改动。
2. **单元测试腿独立并行**：新增 `android-unit-tests`（name `Android unit tests`），跑 `:ledger-data:compileAndroidMain` 与 `:android-app:testDebugUnitTest` / `:ledger-domain:testAndroidHostTest`。它插在 `android` 与 `python-shards` 之间，使 `test_android_ci_repair.py` 那道「四个步骤不得带 `if:`」的切片断言仍然覆盖到它。
3. **覆盖不新增必过 context**：`Kotlin tests` 收口门的 `needs` 与判定增加 `android-unit-tests`——docs 路径要求 `skipped`、代码路径要求 `success`。新建必过 context 需要改仓库设置；收口门本就是「依赖失败必须变成红色必过检查」的机制，故复用它。
4. **预期墙钟**：两腿并行后 `Android compile` 约 5.0 min、`Android unit tests` 约 3.8 min（跨 job 构建缓存命中时更低），关键路径由 6.65 min 降到约 5.0 min。

**边界：** 零产品代码、零 schema/迁移、零依赖；`Android compile` 名字、APK artifact 名与 `PRODUCERS` 契约不变；四个必过 context 名与分支保护零改动；单文件 revert 即回退。

**读数（2026-11-12，本批两个 run）：** 拆出后两条腿确实并行——run `43222630849`（本批自己的 PR，冷缓存）`Android compile` 351 s、`Android unit tests` 184 s，收口 `Kotlin tests` 7 s 通过；run `43224378580`（更新到最新 main 后）`Android compile` 331 s、`Android unit tests` 223 s。原 399 s 的关键 job 已不再包含那 1.35 min 的单测腿，但两个 run 的墙钟（9.65 / 8.9 min）都由 `ledger-data` 分片主导（shard 2 557 s、core 497 s；shard 2 478 s、shard 5 437 s），因此**本批的墙钟收益要等分片降下来才会显现**；在此之前不要把 9.65 min 归因于这次拆分。跨 job 构建缓存是否命中未测：两个 job 同时启动、互不等待，命不中时各自重编译 Android 主源码。

**关联决定：** D-303（本条推翻其第 3 条「不拆 job」，判据从 3.9 min 变为 6.65 min）、D-302（收口门与分类器）、D-314（把 `Android compile` 列为下一处待调优项）、D-192（必过检查不得从测试缓存命中）。

## D-316 `P705TransferCorrectionCommitPortTest` 按场景拆四类（字节等价，D-303 剧本复刻）

**状态：** 已批准并登记（2026-11-12）。一批 tracked 变更：`ledger-data` 测试类 1 → 5（一个 `internal` 抽象支撑基类 + 四个子类）、`tools/ci/ledger-data-shards.txt`（1 行换 4 行，131 → 134）、`.github/workflows/ci.yml` 类数注释、两处注释重指向、本条。

**背景（实测，dispatch run `43227903120` 的 `junit-shard-2` 工件）：** 该类 1840 行 / 24 例 / **164.2 s**，整类落在一个 fork 上；逐例分布平坦（12.07 s 封顶、尾部 5.18 s），没有可瞄准的重腿——所以按场景族切，不按重量切。

**决定：**

1. 拆为 `P705TransferCorrectionTestSupport`（`internal abstract`，21 个成员 `private` → `protected`，沿用既有 `P705Fixture`）+ 四个子类：Geometry（6 例，33.9 s）/ Note（4 例，29.3 s）/ CatalogRejection（6 例，43.7 s）/ Invalidation（8 例，57.4 s）。24 个用例名与正文逐字节未动（逐例比对 0 差异）；四行全部留在片 2——收益来自 4 fork 里看到四个小单元，不是跨片搬质量。
2. **可见性教训（首轮 CI 即红）**：`P705Database` 是 `internal`，基类里 10 个 `protected` 成员以它作参数触发 `EXPOSED_PARAMETER_TYPE`（在原巨类里这些成员是 `private`，故合法）。正确修法是**基类与四个子类全标 `internal`**；只把成员降 `internal` 会留下「public 子类继承 internal 基类」的 `EXPOSED_SUPER_CLASS`。四个 `internal` 测试类是仓库首次，JUnit 发现与 `--tests` 过滤不受影响（JVM 字节码仍是 public 类、测试方法不带 `internal` 修饰符），已由本轮 CI 实证。
3. **ktlint 教训**：类体第一行留空行会红 `standard:no-empty-first-line-in-class-body`；五个文件已修正。
4. **读数**：片 2 由 478 s（run `43224378580`）降到 **405 s**（run `43231900811`，墙钟 7.85 min）；四类实测 61.2 / 49.8 / 49.7 / 33.2 s，合计 193.9 s，比拆前的 164.2 s 高 18%，与「类被单独计时 + run 间波动」同量级。该轮是分支第二轮、**不是干净 A/B**；新上限转成片 5 的 444 s。

**登记迁移（供 T-01/T-06/T-11 的旧证据指针解析；历史条目不改）：** `destinationCreditCorrectionReshapesAllThreeLegs` → `P705TransferCorrectionGeometryTest`；`voidedTransferLeavesTheEffectiveSurfaceAndCannotBeCorrected`、`replayConflictsAndStaleCasBehaveLikeTheOrdinaryFamily` → `P705TransferCorrectionInvalidationTest`；两条 owner 向量 → `P705TransferCorrectionNoteTest`。

**边界：** 零产品代码、零 schema/迁移、零依赖、零账本语义；workflow 行为零改动（只改类数注释）；单项 revert 即回退。

**关联决定：** D-314（分片重排、Rg06 拆分与夹具复用否证，本条是其残余①的落实）、D-303（分片装箱与迁移大测试拆分剧本）、D-315（Android 单测腿拆分）。

## D-317 Android scale preflight 就绪标记改为集合，重试不再继承夹具目录

**状态：** 已批准并登记（2026-11-13）。一批 tracked 变更：`tools/python/android_scale/result.py`、`tools/python/android_scale/runner.py`、`.github/workflows/android-preflight.yml`、两个 Python 测试文件、`docs/CONTRIBUTING.md` 一处、本条。

**背景：** `Android scale preflight` 从 2026-11-10 02:53 起每次 `push:main` 与每夜都红。最后一个绿轮是 `f9a17b80`（11-09 16:31），首次红是 `cfb999f2`（P8-00 首页改版 #283）。两个独立原因：①首页改版删掉了 `账本：<ledgerId>` 那行，而就绪探测只认这个前缀，于是应用永远读成未就绪、`ready-ui.xml` 永不写出，验证器报 `app Ready proof is missing`；②D-304 的重试只清 `preflight-evidence`，而 `prepare_probe` 用 `mkdir(exist_ok=False)` 建 `preflight-fixture`，第二次尝试必然 `[Errno 17] File exists`，把真原因盖住。

**决定：**

1. 就绪标记改为集合 `("账本为空", "流水 · 共 ", "当前交易（最近 ")`，覆盖空账本、非空流水头与流水未加载三态；探测记录实际命中的那一个，验证器要求记录值与从 XML 重新推导的值一致，夹具里的 `账本：synthetic` 一并改为空账本文案。原 `账本：` 前缀退出集合：首页已不再渲染它，留在集合里只会让别的页面被误判成 Ready。
2. 重试清理同时删除 `preflight-fixture`，让重试真的重来。
3. 新增守卫测试：集合里每个标记必须逐字出现在 `P503OverviewScreen.kt` 的渲染代码里（注释行不计）；首页文案再改时 `Python tests` 先红，而不是设备探针静默失效三天。

**边界：** 零产品代码；探测语义（应用打开账本并渲染首页）不变，只是不再绑死一句话。零账务、schema、迁移、依赖改动。

**关联决定：** D-304（重试与预算）、D-305（V-8 判 PASS 时的设备链）、D-302（设备链从 PR 外移）。

## D-318 设备侧就绪判据跟上首页文案（D-317 的姊妹批）

**状态：** 已批准并登记（2026-11-13）。一批 tracked 变更：`android-app/src/androidTest/` 一个新文件与两处调用、`tests/python/test_android_scale_result.py` 一处守卫扩展、本条。

**背景：** D-317 修了 host 侧探针，但同一句 `账本：` 判据还留在设备侧：`AndroidScaleUi.kt:80/310` 的启动等待与就绪快照、`ImportScaleTraversalInstrumentedTest.kt:68` 的 `LEDGER_READY_PREFIX`。P8-00 #283 之后首页不再渲染那行，这些等待只会在 180 秒后超时；它们所属的类不在 PR 分片清单里，所以坏着也一直没人跑。

**决定：**

1. 设备侧新增 `LedgerReadyCopy`，三个前缀与 `result.py` 的 `READY_MARKERS` 逐字一致，`matches()` 供等待与断言共用。
2. `AndroidScaleUi` 的启动等待与就绪快照、`ImportScaleTraversalInstrumentedTest` 的起始屏健康断言改为引用该对象。
3. Python 守卫扩展为跨语言比对：从 `LedgerReadyCopy.kt` 解析三个字面量，要求与 `READY_MARKERS` 集合相等；首页文案再改时三处（UI 源、Python 探针、设备侧常量）同时被要求更新。

**边界：** 零产品代码、零 schema/迁移/依赖；判定语义不变（首页渲染即就绪），只是不再绑死一句已消失的文案。设备侧行为由 b6-card 手动 rig（`fixture_relations=3`、`rounds=1`）实证，因为这两个类不进 PR 分片。

**读数（2026-11-13，run `43266244292`，`fixture_relations=3`、`rounds=1`）：** seed 阶段**通过了本次改动的就绪门**——失败发生在它之后：`reachImportReview`（`ImportScaleTraversalInstrumentedTest.kt:4020`）报 `import screen present=false, tabResolved=false`。原因是 P8-00 把导入入口移进侧栏，而 b6 rig 仍按旧 tab 找入口。本批的就绪判据已实证通过；b6 rig 的导航修复属于另一批（第三个因 #283 失效、且自 11-04 起未再跑过的设备 rig）。

**关联决定：** D-317（host 侧同因修复与守卫）、D-304（设备 rig 重试）、D-302（设备链离开 PR）。

## D-319 P7-04 B1/B4 有界首窗设计门批准（组卡首窗即开 + 接治落地只读一页；判据靠实现对齐，不改口径）

**状态：** 已批准并登记（2026-11-13）。批准对象 = 新建规格 `docs/specs/archive/2026-11-13-p7-04-b1-b4-windowed-read-design.md`（`proposal` → **`approved v1`**，正文未改）。本门**零产品代码 / 零测试 / 零 schema / 零迁移 / 零依赖**；**不分配 schema 版本号**（维持 v37）。

**为什么现在开这个门：** 两条独立证据在同一周内落到同一类缺陷上。

1. **B6 门在 20k 上 FAIL**：run `43301412180`（`78163d67`）三轮 `click-to-card` = 3071 / 2883 / 2905 ms，worst 超 `P704GP-D-PERF-01` 的 3000 ms 界 71 ms；分段读数把成本定位死——`click-to-progress` 119 / 113 / 125 ms，`progress-to-card` 2952 / 2770 / 2780 ms。实现把 `StartImportDuplicateGroupDisposition` 推迟到**整轮 101 页 keyset 枚举跑完之后**才派发（`P503App.kt:2858-2904`，全仓唯一建卡点 `:2895`），而 approved 规格 §3.3（`2026-11-04-b6-group-card-paged-enumeration-design.md:98`）要求「首窗事件落盘后立即开卡」。⇒ 该读数是「全量装配口径」的量级，不是 D-280 §6 冻结的「用户可见组卡首响应」口径。
2. **同制环境对照**：把 D-282 判 PASS 的同一棵树 `4f04b60e` 用临时分支 `probe/b6-env-4f04b60e` 在今天的 runner 上重派（run `43374890643`，`android-b6-card.yml`，默认 20k / 3 轮 / 3000 ms），得 **2707 / 2685 / 2610 ms**（worst 2707；`progress-to-card` 2476 / 2458 / 2482），而同一棵树在 2026-11-04 读 1770 ms。⇒ 环境自身漂移 ≈ **+0.9 s**（同段 +55%），`78163d67` 相对对照的代码增量 ≈ **+0.5 s / +19%**。今日该界只剩 293 ms 余量，跨日读数不可比。对照分支用完即删。
3. **61k 接治落地挡住用户结果行**：maximum rig run `43322793290`（`d7cc7f6a`）`saf_import` stage 1800 s 耗尽（instrumentation 1829.8 s）。性质由本 run 两份工件定住：失败瞬间栈在 `SQLiteCursor.fillWindow` → `executeAsList` → `ImportReviewRowsForLedgerPageQuery.execute`（SQL 执行，不是 Kotlin 折叠）；`memory.txt` 的 chain 样本自 `elapsed≈5074 s` 起堆稳定在 ~50 MB、此后 1800 s 无增长；logcat GC 行全程稳态 ~38 行/分钟（无应用 GC 风暴）。该段来自 `runImportIntakePipeline` 的整表列表读（`P503App.kt:2402`），而分页读规格 `:49` 明文假设「UI 不再调用 `Rows(rows)`」——UI 还有六处调用。

**决定（九条，正文见规格 §3）：**

1. **D-1 首窗即派发**：首页 `Ready` 到手即经主线程 hop 派发 `Start`；续页逐页 hop 派发 landing；`ImportGroupEnumerationCompleted` 仍在末页之后（进度行翻转时机不变）。**R2-5 由「末跳倾倒」收紧为「一切归约必经主线程 hop」**，hop 之间的 FIFO 提供顺序保证；原意（不得从 worker 直接归约）逐字保留。
2. **D-2 中途关闭**：`Start` 之前与每次 landing 之前各判一次 `cardStillOpen()`，不新增状态位。
3. **D-3 失败恒为整轮作废**：任何一页失败 ⇒ 关卡拉 + 类型化横幅；首窗已开卡之后才失败同样必须收起卡片。
4. **D-4 接治落地读有界**：`runImportIntakePipeline` 的列表读改 `queryPage(IMPORT_REVIEW_PAGE_SIZE, null)`；`ImportFileIntakeResult` 增 `nextAfterCandidateId`（与 `ImportReviewResult` 同形），`Unavailable` 保留旧行与旧游标。
5. **D-5 组成员集与列表状态解耦**：组卡枚举的成员集改由**会话范围**的候选分页读取得（新增只读命名查询 + 端口 + 用例），`enumerateImportDuplicateGroupItems` 的 `rows` 参数改为页加载回调——否则 D-4 会静默缩小组成员集，触碰 `ACC-COUNT-01` 与 D-243 第 3 条红线。
6. **D-6 组页大小独立**：组成员页大小由实现常量与端口暴露，与 review 列表的 50 独立。
7. **D-7 逐行成本先测量后裁决**：给两条候选行查询各加 `EXPLAIN QUERY PLAN` 钉点（真实语句，非手抄），并在 61k 夹具上登记页查询耗时与输出行数；若按 `source_id` 的探针为 `SCAN`，**另立 v37→v38 加性索引迁移批**；**本门零 DDL**。
8. **D-8 其余五处 UI 整表读本批不改**（`:2652` 重复审核提交后刷新、`:3022` 整组处置落地、`:3048` `requestImportReviewRowsRead()` 及其四条调用路径、`:3098` 批量确认前相、`:3265` Unknown 核对前相），登记为第二片，逐条写明可能确需全量的理由与闭合条件。
9. **D-9 口径归属**：B1 用 D-280 §6 冻结的「用户可见组卡首响应」口径，本门**不改口径**、只是让实现第一次兑现它；B4 不新设门槛，验收 = maximum rig `saf_import` 在既有 1800 s 内 PASS 并登记接治摘要行耗时。**不改 ≤3 s、不改 max-of-3、不改 marker、不改 stage 预算。**

**事实澄清（两处，本门顺带定口径）：**

1. 「20k PERF 变体从未在云端绿过」只在「自 #217 参数化之后」的读法下成立：唯一一次 20k 绿是 run `41768710390`（`4f04b60e`，硬编码 20k，参数化之前），**D-282 的 PASS 依此成立、不撤销**；`19e9c1df` 的两次绿（`41811285083` / `41813084464`）都是 `fixture_relations=3` 的 SCALE-01 读数。
2. D-278 第 4 条把测量括号量化成「≤500 ms」已过时：当前 staging 轮询是 `STAGE_POLL_MILLIS = 50`（`ImportScaleTraversalInstrumentedTest.kt:165`），引用时按「≤50 ms + 单次读树 4–5 ms」表述；该条裁决本身不改。

**残余与承接（不得静默过期）：** ① `import_evidence` 索引/重写的裁决依 D-7；② 其余五处整表读依 D-8；③ `ANALYZE;` 在 356 MB 库上的耗时仍无读数；④ runner 镜像与系统镜像 revision 未固定，跨日读数不可比（D-283 残余⑤原样）；⑤ b6 与 maximum 两 rig 仍未进 PR 分片，设备证据靠手动 `workflow_dispatch`。

**边界：** 入：规格本体 + 本条 + 运行时留下的对照读数登记。出：不改任何 thresholds / 统计量 / marker / stage 预算；不改 D-230/D-243/D-278–D-284/D-293/D-294/D-308 的裁决文本与开放状态；不把任何验收向量并入 PASS；不改 `.external/`。

**关联决定：** D-278/D-279/D-280（B6 口径与分段读数）、D-281/D-282/D-283/D-284（云端 A/B 与判据覆盖）、D-230/D-243（61k 与「不得靠改完整列表语义提速」红线）、D-293/D-294（分页读与 61k 首屏 MET）、D-308（P8-01a 给候选行加的两个逐行派生列）、D-311（`ACC-D-PERF-01` 当前 MET 命题只覆盖首屏）。

## D-320 maximum rig 的 `detail_decision` 改判首页目标（不再深行跳转）

**状态：** 已批准并登记（2026-11-13）。批准对象 = 新建规格 `docs/specs/archive/2026-11-13-maxrig-firstpage-target-design.md`（`approved v1`，正文未改）。**设计门 + test-only 实施**：只动 `android-app/src/androidTest/**` 的两个文件；零产品代码、零 schema、零迁移、零依赖；不分配 schema 版本号（维持 v37）。

**背景：** run `43386393213`（`fa2ce94f`，61k 候选 / 150,000 重复关系，mode=maximum）host `status=ERROR`、`phases=["prepare"]`、`elapsed=5548 s`；失败 = `unique candidate not reached (amount=2071.99 CNY sawTargetRow=false clickAttempts=0 scans=65)`，栈在 `AndroidScaleUi.openCandidateByAmount` ← `AndroidScaleLongInstrumentedTest.chain`，即 `detail_decision`。该目标当时是 unique-rows 会话的 ordinal-0（`seed + 1 + rowsPerSession` = 207,199 minor），其候选序实为 **50,000**（五个共享会话各 10,000 行先导入），而机制只做「跳 `rowsPerSession + 12` = 10,012 → 160 步前向扫描」；D-319 §13 的「第 10,012 位」是跳转目的地，不是目标位次。首屏自 D-293 起只读 50 行（`P503App.kt:816`，页大小 `:5653`），深行不可达。

**事实更正（本门顺带定口径）：** 复核行的重复状态只折「主体」方向的关系（`Ledger.sq:9575-9577` 的 `subject_source_id = candidate.source_id`），而关系写入时主体是后导入记录（`SqlDelightImportSpineStore.kt:273-285`）。因此：① `session-01`（最先导入）零主体关系 ⇒ 折叠状态为空 ⇒ `PENDING_USER_DECISION`，**可直接确认且在首页**，并非「疑似重复」；② 主 SAF 会话（`session-06`）折 5 条 `DEFERRED` ⇒ `SUSPECTED_DUPLICATE_PENDING_REVIEW`，无勾选框、无决策表单，`detail_decision` 内不可确认；③ unique-rows 会话可确认但不在首页（候选序 ≥ 50,000）。「首页必然包含某个固定 ordinal」也不是结构性保证：列表按 `candidate_id`（UUIDv7）排序，同毫秒内位次由随机位决定。

**决定（五条）：**

1. **R1 首页目标**：`detail_decision` 的目标改为复核列表第一页里**第一个可确认的候选行**（渲染序），以「元信息行以 `重复 无` 结尾」判定为 `PENDING_USER_DECISION`；金额由渲染行读出并校验落在规格区间 `[seed + 1 + sessionAmountOffset(0), seed + 1 + sessionAmountOffset(0) + rowsPerSession)`，不写死 ordinal 与金额。`jumpIndex` 由 `spec.rowsPerSession` 改为有界常量 `FIRST_PAGE_JUMP_INDEX = 0`（候选在第一页内的索引；真正决定不越界的是 `jumpIndex + 12` 相对前导渲染项数）。**评审 B1 的收紧**：共享会话的 `sessionAmountOffset(i)` 全为 0，金额单独不再构成身份（更小的诊断 profile 首页会混入后续会话的同金额 `DEFERRED` 行），故 `openCandidateByAmount` 的匹配条件改为「金额相等**且**不折叠重复状态（`重复 无`）」，与首页选择器共用同一判别器；「可见行多于一个匹配即异常」判据原样保留。
2. **R2 簿记点逐条点名**：目标选择（`AndroidScaleLongInstrumentedTest.kt:433` → `:464`）、`selectedAmount` 来源（`:434` → `:465`）、删除首次打开后的二次打开（原 `:441`）、两处重开索引（原 `:484`/`:508` → `:513`/`:537`）、`reopen()` 决策事实（原 `:719` 的 `uniqueSessionInputRef()` + `ordinal == 0` → `:751` 的 `firstPageSessionInputRef()`，金额断言 `:752` 保留）、`uniqueSessionFirstAmount()` 降为 traversal anchor（`:392-401`，调用点 `:833` 不变）、批量摘要「已入账 0 项 / 跳过 1 项」文本不变并点名跳过码 `IMPORT_BATCH_DECISION_INCOMPLETE`、`openCandidateByAmount` 的文档与实现拆成三个函数（160 步、2 attempt、8 次 stationary、0.12 步长原样）、新增区间与类标记两条硬断言。清单以规格 §3 R2 为准。
3. **R3 语义不变**：仍是「打开详情 → 载入分类与账户 → 批量确认路径 → 决策补全后重开核对『决策已补全。』→ 回列表」；只换目标，不换验收内容。
4. **R4 禁止的救法**：不调大 `stage("detail_decision", …)` 预算（`result.py:265-270` 的 180 s 上限不动）、不跳 stage、不放宽 `openCandidateByAmount` 的 160 步上界、不以「找不到就成功」收场；目标不可达仍硬失败。
5. **R5 产品级承接**：61k 下深行候选不可达（首屏 50 行、候选序 50,000 需约 200 次「加载更多」）登记为新的产品级开放问题，本批不修。闭合条件 = 给导入复核列表一条**有界深行入口**，或裁决该可达性不在本期范围。

**残余与承接（不得静默过期）：** ① 寻址修好后 `detail_decision` 的第二半仍会撞上批量确认的整表读（派发前相 `P503App.kt:3203`、批后刷新 `:3265` → `:3153`；与 D-319 §1.2 的 25 分钟读同形，`import_evidence` 索引按 D-7 待裁决），本批不修，设备链仍可能在该 stage 超 180 s；② 半可见首行的坐标兜底点击是既有残余，靠 2 次 attempt 兜住；③ maximum 与 B6 两 rig 仍未进 PR 分片，设备证据靠手动 dispatch。

**边界：** 入 = 本文、新规格、`android-app/src/androidTest/**` 两个 test-only 文件的变更。出 = 产品代码（`app-ui/**`、`ledger-*/**`、`android-app/src/main/**`）、`android-app/src/scaleTest/**`、夹具生成器、schema/迁移、CI 配置、`.external/`、任何 stage 预算/统计量/marker 改动、`P704GP-ACC-ORDER-01`（页序 == 全量序，一字不动）、`docs/PROJECT_STATE.local.md` 与 `docs/PROGRESS_LOG.local.md`。

**验收（本批实际执行）：** `git diff --check` 干净；`PYTHONPATH=tools/python python -m project_docs .` exit 0；设备证据按规格 §5 的 V-1..V-4，需手动 dispatch `android-scale.yml`（mode=maximum）。

**关联决定：** D-319（§13 的 maximum rig 读数与「禁止调大预算/跳 stage」）、D-293/D-294（分页读与 61k 首屏 MET）、D-308（候选行两个逐行派生列，是残余① 的读成本来源）、D-230/D-243（不得靠改完整列表语义提速）、`P704GP-ACC-ORDER-01`（本批不改产品页序）。

## D-321 D-8 第二片：批量确认与批后刷新整表读有界化（D-7 索引裁决关闭，零 DDL）

**状态：** 已交付并登记（2026-11-14）。实施 = 规格 `docs/specs/archive/2026-11-13-p7-04-b1-b4-windowed-read-design.md` §14（D-8 第二片实施登记）。**零 DDL、零迁移、零依赖**；不分配 schema 版本号（维持 v37）。

**背景：** D-319 D-8 把六处 UI 整表读中的五处（`:2402` 接治落地已由 D-4 改为分页）登记为第二片；D-320 残余① 把其中三处点名为 maximum rig `detail_decision` 阶段的下一个读成本来源——批量确认派发前相 `P503App.kt:3203`、Unknown 核对前相 `:3370`、批后刷新 `:3153`（`requestImportReviewRowsRead()`）。D-7 的索引裁决已由云端证据关闭（见下），使本片可以在零 DDL 下安全地把这三处整表读换成按候选 id 的有界读。

**决定（范围与机制）：**

1. **scope = 三个站点**：①`runImportBatchDispatch` 的批量派发前相——`undispatched` 主线程捕获处派生 `undispatchedCandidateIds`（同一快照、同一时刻、单一真相源），前相 `loadRows` 改 `queryRowsForCandidates(ledgerId, undispatchedCandidateIds)`；②`checkImportUnknownItem` 的核对前相——id 集为单个 `item.candidateId`，同法；③`requestImportReviewRowsRead()` 的批后刷新——主线程先捕获装载窗口的候选 id 集与 `nextAfterCandidateId`，按该 id 集在租约下读，`Rows` 以捕获游标经既有 `ImportReviewResult` 落地，`Unavailable` 照旧（reducer 保留旧行与旧游标）。三处的代际门、单飞槽、`finally` 结构一律未动，只改读调用与其注释。
2. **机制**：新增命名查询 `importReviewRowsForCandidates`（投影/JOIN/相关子查询/ORDER BY 与 `importReviewRowsForLedgerPage` 字节一致，WHERE = `candidate.ledger_id = :ledger_id AND candidate.candidate_id IN :candidate_ids`）→ 适配器 `loadImportReviewRowsForCandidateIds`（**空集卫式返回空列表、不执行 SQL**——SQLDelight 的 `IN` 展开不得以空集触达 SQLite；同一 `foldCandidateRuns`）→ 端口 `loadImportReviewRowsForCandidateIds`（fail-loud 默认，G6）→ `QueryImportReviewRows.queryRowsForCandidates`（异常映射 `Unavailable`，F1）。
3. **语义等价基础**：前相消费者只按候选 id 找行（`admitImportBatchItem` `P503ImportBatchPresentation.kt:344`、`importUnknownCheckContext` `:410`，均 `rows.rows.firstOrNull { it.candidateId == item.candidateId }`），按未派发项 id 的有界读恰好返回这些查找能消费的行；两条查询均无状态谓词、无会话谓词 ⇒ **行在场 ⟺ 候选存在**，整表读对这组 id 的相关内容全部保留。复核列表是 candidate_id 有序窗口（首页 `P503App.kt:816`、加载更多 `:2579`）：重读同一 id 集 + 捕获游标经 `reduceImportReviewResult`（`P503Reducer.kt:2204-2218`：`Rows` 落 `:2213`、`Unavailable` 保留旧行旧游标 `:2215-2217`）= 同序窗口替换，**零 reducer 改动**。
4. **D-7 索引裁决关闭**：云端 CI run `43407734033`（job `ledger-data shard 1`，2026-11-13）的 `EXPLAIN QUERY PLAN` 显示两条候选行查询每条访问路径均为 `SEARCH … USING INDEX …`、无 `SCAN`，`import_evidence` 探针走 `sqlite_autoindex_import_evidence_1 (ledger_id=?)` 自动索引。按 D-7 本文（「若显示已走自动索引，则本项关闭并只保留读数」），**索引项关闭、零 DDL**；61k 页耗时读数维持 registered-open（需 CI 不提供的夹具环境），无裁决等待它们。新增查询沿用同一批已关闭的自动索引探针。
5. **V-9 扩展**：`P704B4SessionPagePlanTest` 增 `P704B4-PLAN ` 钉点两条——`importReviewRowsForCandidates`（`IN` 集合参数展开字面量元组 `('p704-b4-plan-1','p704-b4-plan-2')`）与 `importDuplicateReviewsForSessionMemberPage`（`Ledger.sq:11831`，§11 第 3/4 条的成员复核读测量腿）；既有 session-vs-ledger 文本等价测试与既有钉点未动；`DEFAULT_PREFIXES` 已含该前缀，脚本未改。`ImportReviewPagedReadEquivalenceTest` 增 D-8-2ND-T-1..6 等价族：单 id / 多 id 乱序 / 带重复折叠 / 空集卫式（驱动已关闭库上执行必抛的结构证明）/ 跨会话 id 必返回（账本域读无会话谓词）/ 未知 id 不产行 + 用例 `Unavailable` 映射。
6. **边界外站点（各得一条 D-8 闭合登记，本批不改）**：`:2659`（重复审核提交后刷新：详情/复核/重复集三载荷同租约联合刷新，事件契约是整表语义覆盖，闭合条件 = 详情路径有界化片一并裁决）；`:3127`（整组处置落地重读：行载荷直接进组卡行序的整组语义，闭合条件 = 先裁决窗口外行的呈现语义）。实施后全仓 grep 确认 `P503App.kt` 的 UI 路径整表 `query(` 调用点 = 2 处（`:2659`/`:3127`），与登记一一对应。
7. **刷新竞态的可见瞬态（登记，非静默）**：`加载更多` 追加页落地（`reduceAppendImportReviewPage`，`P503Reducer.kt:2225-2243`，rows+cursor 写 `:2235-2237`）或接治落地与在飞的有界刷新交错时，刷新的 `Rows` 把窗口替换回**捕获时刻的 id 集**、游标恢复为**捕获时刻**（追加前）的值——屏上瞬态回退到追加前形态。**自愈性**：游标被保留，下一次「加载更多」按捕获游标重新取页，无持久丢失（不触碰 `ACC-COUNT-01` 的静默丢弃禁令——行只是暂时不在屏上，读路径无损失）。**对照旧实现同形竞态更差**：整表读落地把游标重置为 `ImportReviewResult.nextAfterCandidateId` 的默认 `null`（`P503UiEvent.kt:745`），追加页被复制重读；新实现以捕获游标收窄该竞态的自愈面，不新增机制。
8. **实施期登记**：①装载窗口为空时 `requestImportReviewRowsRead` 直接返回不派发（旧行为对该形态派发一次对空视图无可见效果的读；登记为实现注册）；②测试 fake 最小覆盖 = `P706RealJobLeaseConcurrencyTest.FixedImportReviewReadPort` 增 `loadImportReviewRowsForCandidateIds` 并把其 `runImportDispatch` 复刻改为 `queryRowsForCandidates`（该测试复刻生产前相形状）；全仓 fake 扫描命令 `git grep -n "ImportReviewReadPort"` 分类后仅此一处驱动改动站点，`MemberPageReadPort`（`P503ImportGroupMemberWindowHostTest`）等其余 fake 不经三个改动站点、未动；③`BINDS` 参数表五 → 六（`candidate_ids`）。

**边界：** 入 = `Ledger.sq`（`importReviewRowsForCandidates`，零 DDL/零迁移）、`SqlDelightImportReviewReadAdapter.kt`、`ImportReviewReadPort.kt`、`app-ui/.../P503App.kt` 三站点、`P704B4SessionPagePlanTest.kt`、`ImportReviewPagedReadEquivalenceTest.kt`、`P706RealJobLeaseConcurrencyTest.kt`（fake 覆盖）、规格 §14、本条。出 = thresholds / 统计量 / marker / stage 预算；`D-230`/`D-243` 裁决文本与开放状态；`:2659`/`:3127`（按上文登记）；`.external/`；CI 配置。

**验收（本批实际执行）：** 结构性证明（无本地测试/构建）：`git grep -n "queryImportReviewRows?*\.query("` 于 `P503App.kt` 恰余 `:2659`/`:3127` 两处；fake 扫描与逐站点等价论证见规格 §14；全部测试/编译门由 CI 承担。

**关联决定：** D-319（D-8 第二片登记与 D-7 先测量后裁决）、D-320（残余① 点名三站点）、D-293/D-294（分页读与复核列表窗口）、D-308（候选行两个逐行派生列，等价投影的内容）、D-243（不得靠改完整列表语义提速——本片以等价替换而非截断兑现）。

## D-322 count 驱动组入口：当前 pick 会话的「整组标记为重复」O(1) 可达

**状态：** 已交付并登记（2026-11-14）。实施 = 规格 `docs/specs/archive/2026-11-14-d322-count-driven-group-entry-design.md` §3 D-1..D-5 / §4 S1..S3（approved v1，随批登记）。**零 DDL、零迁移、零依赖**；count 查询/端口/facade 接线全部复用 D-5/D-6 已存在面（`CountImportDuplicateCandidatesForSession`、`importDuplicateCandidateCountForSession`、`P503LedgerFacade.countImportDuplicateCandidatesForSession`），本批不新增任何 SQL。

**背景：** maximum rig run `43474772788`（SHA `2f0e0048`）`group_disposition` stage 首个 `ui.seek("整组标记为重复")` 抛 `UI target not reached`（证据包 `local/artifacts/d322-design-pack/EVIDENCE-PACK.md`）。根因是组入口的存在条件绑在装载状态上：`GroupDispositionButton` 渲染门 `importDuplicateGroupRows(view.rows, sessionInputRef).isNotEmpty()`（`P503ImportReviewPresentation.kt`，实施前 `:1115`）只看已装载行，而列表自 D-293 起按页装载（每页 50 行）——主会话行深 ~50,000 位时按钮根本不在 render 树里，80 次滚动不可能 reach。**入口可达性不应依赖「行已装载多少页」**，这正是缺陷类。修这半边不需要读任何行：会话级 count 查询已接线（组卡回合内同查先例 `P503App.kt:2834`）。

**决定（范围与机制）：**

1. **scope = 六个产品文件**：①`ImportReviewView` 增 `currentSessionDuplicateGroupCount: Long? = null`（紧挨 `lastIntakeSession`）；②`ImportFileIntakeResult` 事件增同名字段（默认 null 保全部既有构造点编译，沿 `nextAfterCandidateId` 同形先例）；③`importIntakeLandingEvent` 增第三参 `count: Long? = null`，**两分支都携带调用方读到的值**——count 与页分支解耦，`Unavailable` 分支照传（页面分支只治理 rows/游标的 F1 保留）；④`runImportIntakePipeline` 既有租约块内、D-4 一页读旁加 `facade.countImportDuplicateCandidatesForSession?.query(ledger.ledgerId, session.inputRef)`，随落地元组返回，两处 landing 派发都传（租约失败路径传 null）；⑤`reduceImportFileIntakeResult` 落值**无条件**——事件总描述最新会话（count 在接治提交后的同一租约读取，描述新会话的已提交状态），页 `Unavailable` 只治理 rows/游标保留，绝不让旧会话的 stale count 冒充新会话；append/refresh 经既有 `view.copy` 天然保留，零改动；⑥渲染门改**双臂 `when`**（实施期修正：elvis 比较形式在 `Long?`/`Int` 公共超型上撞 star projection，CI run `43509944792` `MEMBER_PROJECTED_OUT`——语义不变）：`when (val count = view.currentSessionDuplicateGroupCount) { null -> sessionInputRef != null && importDuplicateGroupRows(view.rows, sessionInputRef).isNotEmpty(); else -> count > 0L }`，外层 `sessionInputRef != null &&` 照旧。
2. **语义基础（null ≠ 0）**：count 读成功 ⇒ 落真值，`0` 是 SQL `COUNT(*)` 对无组会话的真零（用例仅把异常映射为 null）⇒ 门照常隐藏；count 读失败（或租约失败、或 pre-D-322 构造点）⇒ null = 「无读数」⇒ 回退既有行枚举 = legacy 形态不变，绝不冒充零。
3. **陈旧会话残余（D-5）**：count 是落地时点快照，与渲染层 Kotlin 折叠过滤在**重审过的陈旧会话**上可分歧（行折叠按 blocking-first 把已处置重复折成 `CONFIRMED_DUPLICATE`，count 是快照）；当前 pick 会话的重复全 `DEFERRED` ⇒ count>0 ⟺ 组非空。卡片自身的 D-5 路径在租约内重算权威成员集（`P503App.kt:2834` 同查先例），stale count 至多导致一次误点回合，该回合以「count 为 0 不开卡」的既有类型化行为收场（`P503App.kt:2766-2768` / `P503HostCoordinator.kt:843-854`）——无账务效应。分歧形态按规格 §6① 登记，不做消除机制。
4. **边界内外**：入 = 上述六文件 + 三个测试文件（渲染门 count>0 零装载行渲染 / 真零隐藏 / null 回退等价 + 共渲染意图对；reducer 两分支落值、null≠0、append/refresh 保留；seam 两分支携带 count 与默认 null）+ 本条；出 = stage 预算/marker/统计量，列表语义/顺序（`ACC-COUNT-01`/`ACC-SEL-01`/`ACC-SORT-01`/`P704GP-ACC-ORDER-01` 一字不动），`Ledger.sq` 与读端口，`.external/`，P8-04 线文件面。D-4 空态共渲染：`NoCandidatesEmptyState`（装载窗口无行）与按钮（会话组存在）是独立意图对，可同屏——按钮位次在候选行之前不变。

**验收（本批实际执行）：** 结构性证明（无本地测试/构建）：`ImportFileIntakeResult(` 全仓恰为声明 + seam 两分支 + 测试；`ImportReviewView(` 39 处构造点全部具名参数、默认 null 不静默复位新字段；既有门测试（`P503ImportReviewRenderItemsTest.kt:304-326` 原样）与 seam V-6a/b/c 用例原样通过。全部测试/编译/ktlint 门由 CI 承担；V-6（rig `group_disposition` PASS）由 lead 合并后复跑判。

**关联决定：** D-320 R5（组入口半边由此闭合；深行候选可达性另一半仍按 R5 开放，引用而不宣称闭合全部）、D-321（同租约多读与 `view.copy` 字段保留先例）、D-319 D-4/D-5/D-9（接治落地一页读、组成员集与列表状态解耦、不新设口径）、D-5/D-6（复用其 count 查询与 MemberPages 路径）、D-293（keyset 分页读冻结列表合同）。


## D-330 组确认卡呈现形态：有界成员行 + 展开入口（maximum rig 卡片头不可达第三形态）+ D-7 收口分批

**状态：** 已裁决待实施（2026-11-15）。规格 `docs/specs/archive/2026-11-15-d330-group-card-presentation-d7-closeout-design.md`（approved v2，含用户裁决记录与 explore 爆炸半径校正）。**零 DDL、零迁移、零依赖**。

**背景：** maximum rig run `43621770763`（attempt 3，D-329 trace 树）判读：枚举轮 190.8s 完全健康（首窗开卡成功、498 窗 × 200 行全落 reducer、0 dropped/0 stale/无饥饿），但 render 层把卡片头 + 99,600 成员行 + footer 扁平铺进 LazyColumn（`P503ImportReviewPresentation.kt:1317-1326`）⇒ 卡片头被自己的成员体推到视口外 ⇒ `ui.has`（isVisibleToUser）永 false ⇒ await 900s 超时；用户滚回 ~2,500 屏同样不可用。D-327（按钮位次）同族第三形态：扁平 LazyColumn 装超大集合时任何「面板头」都被面板体推出可达视口。

**决定（用户裁决 2026-11-15，五问全按推荐项）：**

1. **Q1 = 案 C（有界成员行 + 「查看全部 N 条」入口）**：items 装配 `page.items.forEach`（`:1324`）改前缀有界（渲染前 K 行成员，K 与 `IMPORT_REVIEW_GROUP_WINDOW_ITEMS` 的关系随实施批定），其余以「查看全部」入口承载；铺开后形态与现状等价。**reducer/事件/host 零改动**（卡片展开度走 presentation 本地态，先例 `comparisonExpansion` `P503ImportReview.kt:445-476`）。弃案 A（需重裁 `PRODUCT_REQUIREMENTS.md:79` tracked 权威并推翻 `PresentationTest.kt:447`，冻结面触碰最大）与案 B 单案（stickyHeader 只在视口越过 header section 后钉住，D-329 现场「视口停在按钮区」形态不覆盖）。
2. **Q2 = 恒默认有界、不记忆**：与 D-322 count 门「按当前读数定形态」同纪律，不引入跨轮次陈旧态；卡片重开时默认态复位。
3. **Q3 = A-VIS frozen duty 重新锚定**：「执行前逐条列出」的实质 = payload 全文可达、绝不截断；系统默认有界但用户一次动作即逐条列出全部，系统永不静默丢弃 payload。`P503ImportReview.kt:648-651` 注释按此改写；`PRODUCT_REQUIREMENTS.md:79` 措辞同步随实施批。
4. **Q4 = 进度行维持原位**：`正在整理重复组……`（会话级枚举未完）与卡片头（卡已开）两个意图同屏不同位，D-280 §3.3 语义原样。
5. **Q5 = 分三批**：①呈现形态批（本条主对象，`P503ImportReview*.kt`）；②健壮性批（count 查询有界化前置测量 + 租约块 `catch Exception`→Throwable 分流一处，其余 15 处登记承接）；③GC 风暴归因测量腿（独立，先测量后裁决，可能零产品代码）。
6. **b6 相容**：三案判读均不动 V-11 判读量（卡可见 marker 与 totalCount 口径不碰）；实施后 b6 当日同制复跑再续用基线（规格 §6⑥）。

**边界：** 入 = 规格 approved v2、呈现批 tracked 变更（`P503ImportReview.kt`/`P503ImportReviewPresentation.kt` + 测试）、本条。出 = 枚举轮读链（B1/B4 §11 不变式）、count 门（D-322 双臂 when）、await 谓词文本、stage 预算/marker/统计量、`P704GP-ACC-ORDER-01` 页序、列表语义顺序四账户、竞品语料只读边界、CI 配置。

**关联决定：** D-327（同族第二形态位次修复）、D-322（count 门与「按当前读数定形态」纪律）、D-280（首窗即开卡与确认恒全组授权原样）、D-293（keyset 前缀序不重排）、D-319 D-9（不新设口径）；A-VIS（J1/R1）语义按 Q3 重新锚定。
## D-331 P8-05 用户可读导出（READABLE_EXPORT_XLSX）设计门批准

**状态：** 已批准待实施（2026-11-15）。规格 docs/specs/archive/2026-11-15-p8-05-readable-export-design.md（revision 2，approved：用户裁决 + 两遍独立评审闭合）。**零 DDL（一条 SELECT-only 加性命名查询）、零迁移、零依赖**。

**背景：** P8-05（计划 :47 R8-05 出向半）：从 Android/桌面导出可检查的账目文件，与加密备份（整库快照，D-177/D-285）用途分工——导出文件只承诺可读可对账，不承诺回灌；备份容器承担恢复。前置事实地图（ul-explore）+ 设计草案（两遍独立评审闭合）+ 用户裁决产出本规格。

**用户裁决（2026-11-15，全部按推荐项）：** U1 导出范围 = 全部有效交易（current-version 且非 voided，零筛选）；U2 不含作废行；U3 双时间两列（凭证时间 + 统计时间，上海墙钟文本，D-043/D-271）；U4 不承诺回灌、用途差异入口文案（既有竞品双轨文案先例）；U5 入口 = 侧栏数据组与「导出备份」并列；U6 首版 XLSX 流式、列集不带内部 ID/URI、CSV 另批；U7 kind 中文拟名表十个（期初余额/信用还款/余额调整/余额调整冲正/储值充值/储值消费/储值过期损失/激活前余额调整/预付购买/预付确认，有先例六值照抄）；U8 行文案「导出账目」；U9 金额数值单元格（打开端 Excel 语义接管登记）；U10 页级一致（并发修改含 statistics_at 修正可致已读行重复/未读行缺席；VACUUM INTO 快照路线关门）。

**机制裁决（D-E1~D-E12，规格 §3.3）：** 行序 = 页键序直写（D-E1）；行粒度 = 交易（D-E2）；流式 inlineStr 写出器（D-E3，弃 sharedStrings 池，50k 行压缩后 ~2-4 MB）；kind → 中文映射冻结表（D-E4）；**逐 kind 符号/账户呈现表**（D-E5，全 16 kind 按 golden 契约逐组钉死：费用腿正/收入腿负原符号；③④按账户 kind 锚非权益腿；赠送腿充值/多账户期初 → PRESENTATION_UNRESOLVED 兜底）；来源列 = CreationEntry 三值 + ledger-data 一条加性 UNION ALL 命名查询（D-E6）；D-097 超范围标识十项自查（D-E7，零 docProps、无名占位、无 ledger id）；入口探针 LedgerSurfaces.readableExport（D-E8）；计数式进度按页刷新（D-E9）；失败类型化族含 NOTE_TOO_LONG/PRESENTATION_UNRESOLVED、空账本 = 合法空文件（D-E10）；一致性 = 操作租约 + 页级一致声明、无快照（D-E11）；ledger-application 自有 ReadableExportSink/ReadableExportCancellation 契约、批 b 适配器桥接（适配器 commit 折叠 lushAndSync）（D-E12）。

**实施切片：** 批 a（ledger-application 写出器 + 列契约 + 自有契约 + jvmTest 真库对账/有界性）→ 批 b（app-ui/android/desktop 入口接线 + 适配器桥 + 呈现）→ 批 c（设备 SAF 全链 + TalkBack + 2k/50k 读数 + Excel/WPS 兼容腿）。验收向量 V-1~V-9 对应计划出口五条（:47）。

**边界：** 入 = 规格 revision 2、三批 tracked 变更、本条。出 = 不承诺回灌、无筛选、不含作废行、不做 CSV、不碰备份容器冻结面与 06.B/06.C/06.D、不动桌面报表与 P8-06、kind 映射不回写详情页、不改 D-267 全账读纪律调用方、竞品语料只读边界。

**关联决定：** D-177/D-285/D-288（备份导出契约与证据基建复用）、D-267/D-268（有界读纪律，DEF-A 面禁入）、D-097/D-138/D-271（隐私/时间语义）、D-043（双时间）、R8-05（出向半裁决点闭合）。

## D-332 确认 × 轮次语义：③+① 组合（footer 禁用化 + contentDescription 提示 + rig 等轮末重 click）

**状态：** approved v3 已落地（2026-11-15）。规格 docs/specs/archive/2026-11-15-d332-confirm-vs-round-semantics-design.md（approved v3，含 §2.3a 实施批修订记录）。

**背景：** rig run `43663940414`（maximum，树 `551521f9`）拒收时间线：rig click「确认整组标记」时枚举轮仅至 ~2%，拒收门（D-280 §3.4 单飞语义）静默 return；轮次 11:22:18 `Completed` 落在 await 600s 窗内，此后近 4 分钟 outcome 仍未出现——缺的不是时间，是「轮末后的第二次点击」，被拒 tap 永不重发。50k 档轮次 ~6 分钟，期间 footer 仍可点、点了无效果无提示 = 设计留白。

**裁决（用户，2026-11-15）：** Q1 = **③+① 组合**（案③ in-flight footer 禁用化 + contentDescription 提示「轮次整理中，完成后可确认」，可见文本不变；案① rig 等轮末重 click）；Q3 = 提示走 contentDescription；Q2 不触发（案②确认排队未选）；Q4 = await 轮末 → 重 click → 原 outcome await。

**落地形制：** footer disabled 态以 contentDescription 携带轮末标记（enabled 态无描述，a11y 面回 pre-D-332 形）；拒收门本体一字不动。rig 侧 Q4 谓词换形为 footer in-flight contentDescription 的消失（`ui.await(900_000) { !ui.has("轮次整理中，完成后可确认") }`）——「进度行消失」首谓词在 rig 调用点为空真（视口停在卡 footer，进度行不在 a11y 树内，D-330 v4 同机理）；重 click 由 disposition 单飞门 + 重跑幂等双保护。实施期发现：参数链零改动（渲染项自带字段随项传递）。

**实证（rig 第六跑 max `43707047398`，树 `5c1ade4a`）：** 轮末 await 通过（~369s = 50k 轮实际时长，谓词非空真）→ 重 click 44 天来第一次被产品接受 → 处置循环 ~81s 完成 50k 项落库——D-332 链全程走通，V-2 全通路径前三段实证成立。

**边界：** 入 = 规格 approved v3、app-ui footer 态 + 文案纯函数 + rig Q4 形制、本条。出 = 不改拒收门与两道单飞门、不改 await 谓词文本、不引入部分组确认（D-280 §3.4 原样）。

**关联决定：** D-280（§3.4 确认语义与 §3.3.1 可见部分成功出处）、D-330/D-331（收起态呈现形制——rig 谓词可达性同源）、D-329（轮次时长读数）。

## D-333 着陆解耦：组处置结果两派发形制（outcomes 先落，行重读后置异步）

**状态：** approved v1 已落地（2026-11-15；用户批准「1, 2」推进后由 rig 第六跑判读直接落地）。规格 docs/specs/archive/2026-11-15-d333-landing-decouple-design.md。

**背景：** rig run `43707047398` 着陆段 600s outcome 超时（60 样本全 `none`、`firstHitMs=-1`）；stage-forensics 线程栈钉死 worker-2 卡在 confirm finally 的全量行重读（`queryImportReviewRows` 于 422MB 库，>520s 未完成）——outcomes 与 rows 捆绑在同一 `ImportDuplicateGroupDispositionResult` dispatch，重读不完成 UI 什么都看不到。outcomes 已算完却不显示 = 对 D-280 §3.3.1「可见部分成功」的实现偏离。

**裁决：** 拆两次 dispatch。第一 hop（主 dispatcher）：slot 释放 + 守卫 + `dispatch(Result(outcomes, null))`——rows=null = 「本次事件不带行」，reducer 保留旧行且不设通知（与 `Unavailable` = 读失败要通知区分）；第二 hop（异步 failure-safe）：行重读原样搬进第一 hop 之后（仍 `Dispatchers.Default`，runCatching 形制不变），完成后二次 `dispatch(Result(emptyList(), rows))`——empty outcomes = landing-only，现有 firstOrNull 合并天然零覆写。两 hop 各带 stale-generation 守卫（payload 整体丢弃，与原单派发语义一致）；slot 释放保持在第一 hop（慢读不得占住单飞 slot）。事件 rows 字段变可空为机械前提。

**顺载：** 枚举 catch 分流（`catch Throwable` + CancellationException rethrow，D-330 健壮性批已批项）；rig 腿 = 重 click 后经 D-330 view-all 入口行展开成员行再进原探针/await（首样本预期 待处置>0；谓词一字不动）。

**验证面：** reducer 三用例钉 null-rows 保留旧行不通知 / empty-outcomes 幂等 / Unavailable 通知原样；rig 改动 CI 裁决。

**关联决定：** D-280（§3.3.1 可见部分成功 + §3.4）、D-332（前置批，重 click 接受后的着陆段）、D-331/D-330（收起态与展开入口——rig 腿形制）、P7-04 读治理批（A-PERF 离线程纪律出处）。

## D-334 折叠收尾腿：group_disposition 段末恢复卡收起态（batch 段底边 walk 回 scrollToPosition 快路）

**状态：** approved 已落地（2026-11-16；rig 第七跑 frontier 修复，PR #376，main squash `5ab22900`）。

**背景：** rig 第七跑（run `43727676294`，树 = D-333 落地 `622d44ff`）判定 D-333 生效（group_disposition 首次 PASS，outcome-hit @202.8s，探针实测 待处置→已标记：CONFIRMED_DUPLICATE 演进），主链首次走到 batch_confirmation——该段 180s 相位预算耗尽于 `edge(last = true)` 的降级步行（异常栈 tick 检查 ← `AndroidScaleUi.scroll` → `settle`），归因 = D-333 展开腿把 50k 成员行铺开后段未收尾，底边 walk 在展开成员行上逐屏降级。

**裁决（写手改判，登记备查）：** 折叠 affordance 选用卡块领位的「收起成员行」行（`groupCardCollapseRowsText`，`查看全部` entry 行的精确逆操作），而非 header 的「收起全部比较信息」toggle——后者只折叠行内比较文本，不折叠成员行区，不能把卡恢复到 D-331 的零成员行形态。派发简报最初把两 affordance 混同，实施读证后改判并在 D-333 spec §5 登记修订。

**落地形制：** group_disposition stage 结束前守卫式收尾腿：`if (ui.has("收起成员行", prefix = true)) ui.click("收起成员行", prefix = true)`——该行只在成员行展开时组合，presence 探针同时就是已收起跳过臂；miss 不抛（断言在下游 batch 段的 edge walk）。收起态即 D-331 零成员行形态，batch 段底边 walk 回 `scrollToPosition` 快路。

**实证（rig 第八跑 max `43741730054` a2）：** 失败截图显示卡收起态（查看全部 50000 条在）；batch_confirmation 开局 `edge(last=true)` ~6s 走 scrollToPosition 快路完成（第七跑同段 180s 耗尽）——第七跑 frontier 修复证实；第九跑探针读数再次实证（查看全部在 = 收起态）。

**边界：** 入 = rig 收尾腿 + D-333 spec §5 修订登记。出 = 不改展开腿与 outcome await 谓词、不碰产品折叠/展开语义、header toggle 不入守卫。

**关联决定：** D-331（收起态零成员行呈现形态——收尾腿的目标形态）、D-333（展开腿出处，收尾为其逆操作）、D-330（有界成员行 + 展开入口）、D-335（停位探针以收起态全形为读数前提）。

## D-335 停位点探针：batch 段 edge 停位视口 dump 进 evidence（一次读数分辨 seek 未命中三臂）

**状态：** approved 已落地（2026-11-16；PR #377，main squash `3a28cbea`；读数已分辨三臂并升级为 D-336 设计门）。

**背景：** rig 第八跑（max `43741730054`）新前沿 = batch 段 `ui.seek("进入批量确认", forward=false)` 80 步反向 111s 全程未命中（`seek exhausted` → `UI target not reached`，116.9s 段预算 FAIL）。batch 段 44 天来从未 PASS，本次是其 rig 预期（edge 停底后 entry 应首询即中）在 50k 规模的首次受检。两候选成因现有证据不可分辨：①`BatchConfirmButton` 未渲染（entry 组装门 = `selectedCandidateIds.isNotEmpty()`，Presentation `:1488`）；②edge 的 `scrollToPosition(rowCount-1)` 停位点失真（a11y rowCount 口径 vs 真实内容）。

**裁决：** 停位点探针——batch 段 edge 后 seek 前 dump 视口可见文本进 evidence（键 `parkTexts` 截 2000 字符 / `parkHasEntry` = 任一文本以「进入批量确认」开头），零行为改动（探针后 rig 原样 seek）。判读臂：entry 在 = seek 自身漏检嫌疑；有行无 entry = 停位失真；列表尾无行无 entry = entry 未渲染。

**落地形制：** `AndroidScaleLongInstrumentedTest.kt` batch 段 edge 后视口 dump + 两 evidence 键；D-336 起该探针兼作守卫谓词（同文本一字不差复用），D-337 起回到纯取证（守卫已撤销，腿序前移到组腿之前）。

**实证（rig 第九跑 max `43755840299` a2）：** `parkHasEntry=false`；停位视口 = 导入根块 + 最近导入块 + 卡收起态全形（header / 收起全部比较信息（共 50000 条）/ 查看全部组成员行 / 查看全部 50000 条 / footer 确认整组标记+关闭）+ 底部导航。臂②停位失真与臂三 seek 漏检均排除——视口在真实列表底而 entry 不存在 = 臂① BatchConfirmButton 未渲染；D-334 折叠腿再次实证生效（查看全部在 = 收起态；卡 footer 之后直接是列表末尾）。

**边界：** 入 = 探针块 + D-333 spec §6 evidence 形制登记。出 = 零行为改动、不在 seek 前二次 probe、不烧探针跑（armchair 推演止于设计门）。

**关联决定：** D-334（收起态读数前提）、D-332/D-333（架空 batch 腿前提的语义出处）、D-336（探针升级为守卫谓词 + 设计门落地）。

## D-336 双用户裁决落地：batch 段守卫跳过（裁决 b）+ b6 gate 中位数形制（裁决 a）

**状态：** approved 已落地（2026-11-16 设计门，用户双问同轮批准「b 守卫跳过」+「a 多轮统计形制」；本批）。

**背景：** ①rig 第九跑探针（D-335）钉死臂①：50k 全组确认后 `进入批量确认` entry 不渲染（`parkHasEntry=false`，停位视口 = 真实列表底）——batch_confirmation 腿的设计前提（组确认后列表底部有 entry 可点）被 D-332/D-333 语义架空：整组确认 leg 本身就是 50k 全量提交，批腿是其之后的第二次逐项提交路径，selection 已随全组提交清空。②b6 `P704GP-D-PERF-01` worst-of-3 形制在 runner 噪声带下不可裁决：本日读数 2854→5423 ms 漂移（晨带 2854/2855/3024，午后带 4.8–5.4s 高位），门余量 ~150 ms（D-331 后基线 ~2.85s vs 界 3s）< 噪声 ±1.2s——worst-of-3 下同一树可 PASS 可 FAIL，flaky 纪律挂起。

**裁决（用户，2026-11-16）：** batch 段 = **b 守卫跳过**（entry 缺席记录 evidence 跳段，链继续走 reopen/replay/final-reopen；batch 提交路径规模化验证归 P7-04 既有 reducer/host 测试面；否决 a 重排与 c 产品语义改动）。b6 gate = **a 多轮统计形制**，取「中位数 + 显式容差」复合形制——主判据 median-of-3 ≤ limit，worst 记录保留（`max_click_to_card_ms` 字段名不动 = 兼容既有 evidence 消费方，新增 `median_click_to_card_ms`），FAIL 文案带双读数；否决纯 worst 兜底（噪声带未吸收）。

**落地形制：** ①rig batch 段 seek/click/check/授权/await 全部包进 `parkHasEntry` 守卫（D-335 探针谓词与 seek 目标同文本一字不差复用，不二次 probe）；缺席臂 `evidence.put("batchConfirmationSkipped", true)`，stage() 的 PASS 判定 = action 正常返回（不要求段内断言成功），守卫跳过臂无异常自然收口 PASS，reopen() 的 batch_confirmation PASS 前置不受影响。②`tools/python/android_b6_card.py` judge()：`statistics.median(values)` 为主判据（`median > limit_ms` → FAIL），FAIL reason = `the median round is {median} ms, above the {limit_ms} ms bound (worst {worst} ms)`；gate 命令输出加 median 行；模块 docstring 的 max-of-3 表述同步改写。③测试面改判据不删用例：原 worst 判据用例反转/重述为中位语义（见实证节清单）。

**实证：** 本日 b6 噪声带 9 读数（2854/4991/2855/4121/3024/4105/5423/4986/5080 ms）在中位形制下裁决 = FAIL（午后带中位在 3000 界之上，真实高位不被掩盖），晨带（2854/2855/3024 区间）才可 PASS——形制吸收噪声带而不洗白真退化。rig 守卫跳过臂 CI 裁决（零本机执行纪律）。测试面改动清单：反转 `test_the_statistic_is_the_worst_round_not_the_median` → `test_the_statistic_is_the_median_round_not_the_worst`；前提被推翻的 `test_a_single_slow_round_fails_the_gate` → `test_a_single_slow_round_is_noise_the_median_absorbs`；新增 `test_a_noisy_slow_round_passes_on_the_median_and_the_worst_stays_recorded` 与 `test_a_median_above_the_bound_fails_and_names_both_values`；`test_a_lying_host_json_cannot_make_the_gate_green` 的 round 集改为中位超界组（原 9000 孤儿轮在 median 语义下会翻绿）；值集全在界内的用例（inclusive / gate-recomputes / pre-parameter / archived-shape）原样保留。

**边界：** 入 = rig 守卫块 + b6 judge/输出/docstring + 配套 verdict 用例 + 本条（含 D-334/D-335 补登记）。出 = 不动 stage() helper 与 reopen() 前置、不动 D-335 探针块、不改 limit_ms/轮数/scale 参数面、不改 reducer/host 测试面（batch 路径验证归 P7-04 既有面）、`worst is None → FAIL` 兜底与 `median is None` 防御原样、PASS 判定其余 reasons 语义不变。

**关联决定：** D-335（探针出处；D-336 起兼作守卫谓词，D-337 撤回）、D-332/D-333（架空 batch 腿前提的语义）、D-331（b6 基线 ~2.85s 与门余量出处）、D-281/D-282（P704GP-D-PERF-01 判决与 worst-of-3 原形制沿用链）、D-217（rig 链结构与 stage 断言纪律）、P7-04（batch 提交路径规模化验证的既有测试面）。

**D-337 修正（同日，独立条目见下）：** D-336 的守卫跳过被 rig 第十跑证伪，本条的守卫形制已撤回——见 `## D-337`。

## D-337 rig 腿序修正：batch_confirmation 前移到 group_disposition 之前（撤销 D-336 的守卫跳过）

**状态：** 已批准（2026-11-16；rig 第十跑实证强制的纠正，用户设计门选项 a 的形态）

**背景：** rig 第十跑（max `43783363684`，证据 `local/artifacts/maxrig-43783363684/`）按 D-336 的守卫跳过跑完 `batch_confirmation`（PASS 1095ms，`batchConfirmationSkipped=true`），主链 44 天来首次越过该段——随即 `detail_monthly_refresh` 在 `:1162`（`ui.await { has("月份：") }`）耗尽 180s 段预算，失败视口 = `2026-11 | 账本为空，还没有任何交易。`（`stage-forensics.json`）。归因：batch 腿的「授权逐项入账」是**全链唯一创建交易**的动作（`AuthorizeImportBatch` → `import_confirmation` + `ledger_transaction` + 2 `posting`），跳过后账本真空，空态页连月选择器都不渲染；下游 `reopen` 的 `ledger_transaction==1`/`transaction_version==1`/`posting==2`/`import_confirmation==1`/`import_candidate_decision_snapshot==1` 与 `replay` 的 `assertEconomics` 全依赖这笔交易。D-336 把它描述为「退化二次提交」是判断错误。

**裁决：** batch 腿是**落账负载腿**，不是可跳过的可选腿——①撤销守卫跳过，entry 缺席必须响亮失败；②腿序前移到 `group_disposition` 之前（`detail_decision` → `batch_confirmation` → `group_disposition`），因为组腿把整组标为重复后 `进入批量确认` 的 selection 前提不再成立。

**落地形制：** `AndroidScaleLongInstrumentedTest.kt` 批腿整块前移（`:926`，组腿 `:972`）；守卫与 `batchConfirmationSkipped` 写入点删除，seek/click/授权/await 恢复直线；批腿尾部补 `ui.edge(last = true)`（`最近批量结果` 段渲染在候选行与批入口之后，不在初始视口）与 `ui.edge(last = false)`（把视口交回列表顶给下一段）；`确认入账（1 项）` 的硬 `has()` 改 `await`（新组合页需要正常等待窗）；D-335 探针两键保留为纯取证。`tools/python/android_scale/result.py` 的 `STAGES` 元组同步交换两项（`:271` 的 `startedMs >= previous_end` 读声明顺序），`tests/python/test_android_scale_result.py` 的合法时间线 fixture 同序。

**实证：** 候选族互斥已由四条独立证据确认（批腿 selection 属 session-01 行；组腿对象由 `lastIntakeSession` 与计数门槛决定；`relationIds` 受 `subject rank > counterpart rank` 约束，session-01 恒为 rank 0 不能当 subject；组处置核心只校验 subject 侧）。故前移不改 `mainGroupRelations=50000`/`groupDispositions=50000` 与 reopen 不变量。前移前该腿从未在 max 规模执行过（11 个 `maxrig-*` 无一直线臂 PASS）。

**边界：** 入 = rig 批腿/组腿段与注释 + `result.py` STAGES 与注释 + 时间线 fixture + D-333 spec §7 + 本条。出 = 不动 `stage()` helper、不动 reopen 前置的 `batch_confirmation == "PASS"`、不改段预算与 limit、不改 D-334 折叠腿行为、不动 D-335 探针两键语义。

**关联决定：** D-336（被本条撤销的守卫跳过）、D-335（探针出处，本条起回到纯取证）、D-332/D-333（架空批腿前提的组语义）、D-217（批腿原始设计出处）、D-334（折叠收尾腿，原动机被本条架空但行为保留）。

## D-338 第二次批提交回到详情页内驱动，batch_confirmation 段改为效果见证

**状态：** 已批准（2026-11-16；rig 第十一跑实证强制的纠偏，承接 D-337 的腿序）

**背景：** rig 第十一跑（max `43801673636`，证据 `local/artifacts/maxrig-43801673636/`）在 `batch_confirmation` 段 `ui.seek("进入批量确认", forward = false)` 上耗尽段预算（`stage-forensics.json`：`IllegalStateException: UI target not reached`，`AndroidScaleUi.seek:496`，调用点 `chain$lambda$3(:940)` 经 `stage(:195)`，段入口 `chain(:926)`；`device.json` 记 `elapsedMs=162112`、`errorType=IllegalStateException`）。停位探针读数三条：①**停位正确**——`parkTexts`（43 项）同窗含页尾（`加载更多导入候选` / `加载更多`）、底部导航（`首页`/`账户`/`分析`）与渲染顺序上位于候选行与批入口之后的摘要块，停位点即真实列表底，停位失真臂排除；②**入口不在渲染树**——`parkHasEntry=false`，列表侧入口的渲染门 = `selectedCandidateIds.isNotEmpty()`（`P503ImportReviewPresentation.kt:1488-1490`），空选集即门不开，不是 seek 漏检；③**第一次提交本就从详情页点出**——`detail_decision` 的 `clickUntil(勾选候选 → 进入批量确认)` → `click(进入批量确认)` → `授权逐项入账`（`:763-766`）已把第一次批次提交跑到落地，落 `已入账 0 项 / 跳过 1 项`（决策未补全 → 类型化跳过，D-320 设计意图），而入口在详情页由产品承载（`P503ImportReview.kt:1035-1047`；DECISIONS :6657 早已登记该事实）。结论：列表底找入口在本链不可靠——勾选后的 `isChecked==true` 是已知的 stale-tree 假阳性路径（rig `:874-879` 自记 round 19），而 selection 的写点就在详情页。

**裁决：** 第二次（决策已补全、应真实落账的）批提交改在**详情页内**驱动，入口不再从列表底 seek；提交的验收改由**它自己的摘要**见证，`batch_confirmation` 段退化为该见证的断言点。批腿仍是落账负载腿（D-337 的裁决不撤销），只是驱动面搬家。

**落地形制：** ①`AndroidScaleLongInstrumentedTest.kt` `detail_decision`：勾选循环的后置条件从 `isChecked==true` 改为效果级 `ui.has("进入批量确认")`（详情页入口只在选集非空时渲染，同一事实的效果级读法，两次尝试/fresh 节点/tick 感知 catch 原样）；其后 `click(进入批量确认)` → `await(确认入账（1 项）)` → `click(授权逐项入账)` → `await(导入 前缀)` → 落地闸 `await(刷新清单)`（`导入` + `刷新清单` 是导入面标题栏的两个文本，`P503ImportReview.kt:544-548`）→ `edge(last = true)` → 等摘要**内容**翻转为 `已入账 1 项`（保留结果先是首轮的 `已入账 0 项 / 跳过 1 项`，只等段头会读旧行）→ `evidence.batchBookedSeen` + 硬 `check` → `edge(last = false)` 交回列表顶。②`batch_confirmation` 段：`edge(last=true)`、D-335 探针、`seek`、click/授权/列表侧摘要读整块删除，只剩 `check(evidence.getBoolean("batchBookedSeen"))` **加一次真实树读** `check(ui.has("导入", prefix = true))`（`result.py` 的 `0 < elapsedMs` 判据所需的结构性下限，兼证授权已落回导入面）；段名与 `result.py` 的 `STAGES` 顺序不动。③D-335 探针两键（`parkHasEntry`/`parkTexts`）删除。④`docs/specs/archive/2026-11-15-d333-landing-decouple-design.md` §8 登记判读、修法、三条实施偏差与下一跑判读清单。

**实证：** 第十一跑 `stage-forensics.json` 的失败栈 + `device.json` 的 `parkHasEntry=false` / `parkTexts` 43 项全文 / `batchSkipSummarySeen=false` / `detail_decision` 150965ms；`batchSkipSummarySeen=false` 与 D-337 对「摘要块不在初始视口」的判定互证，故本批的效果见证改为先走到底部。本批零执行（CI 裁决），判据是下一跑三项读数：`batchBookedSeen=true`、`batch_confirmation` 段毫秒级、`detail_monthly_refresh` 首次真正开始跑（第十跑是跑起来但账本真空，第十一跑根本没轮到它）。

**边界：** 入 = rig 的 `detail_decision` 尾段与 `batch_confirmation` 段、组腿起点注释与 `reopen()` 门槛注释、`tools/python/android_scale/result.py` 的 `limits` 一条（`detail_decision`）、D-333 spec §8、本条。出 = 不动 `stage()` helper、不动 `STAGES`、不动 reopen 前置的 `batch_confirmation == "PASS"`、不动组腿行为与 `reopen`/`replay` 断言、不动 `detail_monthly_refresh`。**段预算（已落地，`ff07ea64` 前为评审前状态）**：`detail_decision` 的 maximum 档由 180000ms 上调到 **420000ms**——第十一跑用 150965ms/180000ms（余 29035ms），本批新增一次完整批提交（D-164 实测单笔授权到权威计数增长 39,426 ms）+ 底部走位（~6s）+ 摘要读。两处**同时**改并已一致：rig `stage("detail_decision", …)` 的 `420000L` 与 `tools/python/android_scale/result.py` `limits` 的 `"detail_decision": 420000`。副作用登记：该段挂死由 180s 变 420s 才被阶段门捕获（host 阶段预算 18000s 不变）。**第三份口径未改**：`docs/specs/archive/2026-11-13-maxrig-firstpage-target-design.md:122` 的 V-2 判据仍写 `elapsedMs ≤ 180000`，按旧规格冻结不改，本条即其 supersede 记录。

**关联决定：** D-337（腿序与「批腿是落账负载腿」的裁决，本条承接其形制）、D-335（停位探针，本条删除其两键）、D-320（第一次提交的跳过语义：决策未补全即类型化跳过，零账务效果）、D-217（批腿原始设计与 rig 链结构，本条的勾选循环与 walk helper 均出自该线）。
**评审修复轮（`9e6e1354`，P0 裁决登记）：** ①**勾选不再无条件 toggle**——第一次提交已把候选写入选集且批次完成不清 selection（`P503Reducer.kt:3111`；产品测试 `P503ImportReviewReducerTest.kt:1131-1145` 钉住该不变量），故入口在抵达详情页时**可能已存在**，无条件 toggle 会取消选集、再被陈旧树读成「还在」。形制改为「入口已在即取现有效果，仅 miss 才进两次尝试的点击循环」，并把该前提记成 evidence 键 `detailSelectionTakenAsIs`（下一跑可复核 P0 前提是否成立）。②`booked` 读的 catch 收窄为只吞 `UI condition deadline exceeded`，`scale deadline exceeded` 上抛——避免把相位越界（ERROR）误记成「批未落账」（FAIL）。③`batch_confirmation` 段补一次真实树读，给 `0 < elapsedMs` 一个结构性下限。④段预算记录改为落地事实（rig `:756` 与 `result.py` `limits` 两处 420000，`ff07ea64`）。

## D-339 月度经济学腿按当前 UI 重写（`checkEconomicUi` 从旧主页文案迁到 P8 概览屏）

**状态：** 已批准（2026-11-16；rig 第十二跑实证强制的纠偏，承接 D-338 的账本闭合）

**背景：** rig 第十二跑（max `43818172737`，证据 `local/artifacts/maxrig-43818172737/`，被测 SHA `d0454405`）首次把链推进到 `detail_monthly_refresh`：前五段全 PASS（`preparation` 2994778ms、`coldstart` 22779ms、`saf_import` 192892ms、`detail_decision` 276381ms、`batch_confirmation` 45ms、`group_disposition` 383825ms），本段 ERROR 180200ms 于旧腿的第一个 await（`ui.await { ui.has("月份：", prefix = true) }`，重写前 `:1228`；`stage-forensics.json` 的 `message=scale deadline exceeded`），失败视口 = `打开菜单 | 新增支出 | 2026-11 | 流水 · 共 1 笔 | 已到末页`。该视口自带 `流水 · 共 1 笔`，而它的 `total` 是账本全量生效交易数（`QueryLedgerFlowPage.kt:49-55`）——账本确有且仅有 1 笔，故失败**不是**账本真空，而是期望文案出身已退役的旧主页（`P503LedgerView` 家族），HOME 面自 P8-00 起渲染 `P503OverviewScreen`（`P503App.kt:5048-5086`）。

**裁决：** 该腿按**当前**主页重写，四句旧文案（`月份：` / `上一月` / `{month} · 交易 N 笔` / `CNY：普通收入 …，净支出 …，结余 …`）删除——它们仍由分析页的 `P503MonthCard`/`P503MonthSelector` 渲染（`P503TabShell.kt:531/:542`），退役的只是主页对它们的渲染。月份定位改为一次 `‹` 并设 60s 有界观测：`‹` 的落点是**域内最早月**而非退一月（`monthStepEdges.previous = selectableMonths.firstOrNull { it < current }`，`P503LedgerViewPresentation.kt:204-214`；域 = 连续区间 `[首笔统计月, 本月]`），不可达时降级记 `monthlyLegScope=current-month` 继续——流水列表是账本全量、无月过滤（`SqlDelightLedgerCurrentStateReadAdapter.kt:132-184`），笔数/日组/详情三腿与选中月无关。

**落地形制：** `checkEconomicUi`（`:1227-1292`）①`click(首页)` → `await(流水 · 共 1 笔)`；②`await` 日组头含 `2026-01-15 · 1 笔`；③`has(2026-01)` 未成立则 `click(‹)` + 60s 有界 await，写 `monthlyLegScope`；④两个取证键（不承重）`homeFlowLabels`（进入主页的可见文本 2000 字符，沿用 `groupEntryTopWindowLabels` 形制）与 `monthExpensePageSeen`（`支出：CNY {selectedAmount}`，旧 CNY 句的继任面）；⑤按 `onClickLabel=查看交易详情`（`P503OverviewScreen.kt:291`）定位行并打开详情；⑥`await(交易详情)` → `await(发生时间：2026-01-15T 前缀)` + 记 `detailOccurredLine` 全文 → `seek(创建入口：导入创建)` + `check` → `click(返回)`。旧 `repeat(120)` 月步进删除（`return@repeat` 只是继续下一轮，本身也不会提前退出）。**段预算未改，两处一致**：rig 走 `stage()` 默认 180000ms（无第二参），`result.py` 的 `limits` 无该段条目 → 默认 180000ms（`:282`）。

**实证：** 第十二跑 `device.json` 的阶段表与四项读数（`batchBookedSeen=true`、`detailSelectionTakenAsIs=true`、`detailSelectionEstablished=true`、`batchSkipSummarySeen=false`、`groupMarkOutcomeSeen=true`）；计数 `preparedCandidates=51000`、`preparedRelations=100000`、`preparedDispositions=100`、`mainGroupRelations=50000`、`groupDispositions=50000`；`stage-forensics.json` 的视口五项，并记其 `textsTruncated=true`——`AndroidScaleObserverDiag.MAX_TEXT_SAMPLES=5` 的 BFS 采样，5 项是前五项而非全部，不能据它断言摘要卡/日组行未渲染。本批零执行（CI 裁决），判据是下一跑六项读数：段 PASS 与 `elapsedMs`、`monthlyLegScope=transaction-month`、`monthExpensePageSeen=true`、`detailOccurredLine` 的形态、`创建入口：导入创建` 命中、其后四段首次开跑。

**边界：** 入 = rig 的 `checkEconomicUi` 与其上游注释一行、D-333 spec §9、本条。出 = 不动 `stage()` helper、不动 `STAGES`、不动任何段预算与 `result.py`（含 `limits`）、不动 `reopen`/`replay`/`final_reopen` 断言、不动其他 rig 腿、不动产品源码（主页形制是既有事实，本批只让 rig 读懂它）。**写手实施偏差登记**：①任务书预设「往回 10 个月」，查证后一次 `‹` 即到域内最早月，循环整段删除；②任务书要求核对 `OverviewBalances` 的 CNY 句——该句不在余额区（余额区只有 `账户余额` + 每账户 `{名}（CNY）：{金额}`，`P503OverviewScreen.kt:231-243`），旧句出身 `monthCardCurrencyLineText`，按「已不存在 → 删除」处理；③任务书要求把详情 `发生时间` 钉成精确文本——其 UTC 形态在本机不可执行验证（零执行），故按前缀断言 + 记全文入 `detailOccurredLine`，下一跑按读数钉死，不为一处投影形态花掉一跑。

**关联决定：** D-338（账本闭合前置：批腿落账，本腿才有 1 笔可读）、D-337（腿序与本腿的执行位点）、D-217（该腿原始设计，以及「路线 B：链内只做 UI 观察」的出处）、D-268（首页分页与页键：`流水 · 共 N 笔` 的 total 来源）、D-301（P8-00 主页基线：`P503OverviewScreen`/`P8HomeFlow` 的出处）、D-307（首页空态口径——本跑失败与之无关的对照）、D-320（`detail_decision` 的首页目标，本腿上游）。
**覆盖登记（评审 P2-③，如实披露）：** 旧 CNY 句核的是「普通收入 0.00 / 净支出 X / 结余 -X」这一组**月度聚合**读数；该句在主页随 P503LedgerView 退役后，本链**设备侧**对月度聚合的观察归零——`reopen()` 的 counts + 分录逐行 + 零和 + `assertFixture(final)` 与 `replay()` 的 `assertEconomics()` 覆盖的是记账事实与试算，`AndroidScaleOracle` 内没有任何 `netExpense`/`balanceMinorUnits` 类断言。该聚合仍由呈现层单测（`P503LedgerViewPresentationTest` 的 `monthCardCurrencyLineText` 系列）与 `MonthlyBuckets` 账期分桶单测承担；若要恢复设备侧观察，最小路径是月步进后切一次「分析」页断言 CNY 句再切回「首页」（该系统在分析页仍渲染，`P503TabShell.kt:531`）。本批选择登记而非补腿，理由是：该项不是本链的验收判据（Route B），且每条新增导航都是一次新的失效面。
## D-340 月度腿删除月份步进：无月过滤的读数不再用月导航去证明

**状态：** 已批准（2026-11-16；rig 第十三跑实证）

**背景：** rig 第十三跑（max `43832221341`，证据 `local/artifacts/maxrig-43832221341/`）前六段全 PASS（`batch_confirmation` 59ms、`group_disposition` 576429ms，链已带 1 笔已落账交易），`detail_monthly_refresh` 73.5s FAIL 于 `ui.click("‹")`——`AndroidScaleUi.clickNode` 的语义点击被 7 跳祖先全部拒绝后走坐标注入回退，注入被拒（`coordinate tap injection refused`）。该被拒的具体成因不可证（logcat 中唯一注入失败在 prepare 期，时间不吻合）。

**裁决：** 不再追这条注入 mystery，**删除月份步进**。理由是该步进已没有验收内容：①流水页计数是账本全量生效交易数（`QueryLedgerFlowPage.kt:49-55`），与选中月无关；②月度聚合文案随 `P503LedgerView` 退役（D-339 登记），设备侧已无可观测面；③步进之后唯一剩下的对象是月份标签本身。交易发生日仍由日组头 `2026-01-15 · 1 笔` 钉住，信息不丢。

**落地形制：** `checkEconomicUi` 删除月份导航块与依赖它的 `monthExpensePageSeen` 读取（`AndroidScaleLongInstrumentedTest.kt:1246-1258` 区域），`monthlyLegScope` 固定记 `flow-only`；保留 `流水 · 共 1 笔`、日组头、交易行定位（含 D-339 评审的内容级 fallback）、`创建入口：导入创建`、`发生时间：2026-01-15T…`、`返回` 回走。段预算不变（仍走 180s 默认，两处一致）。

**实证：** 第十二跑该段 180200ms 死于退役文案（`月份：`）；第十三跑 73544ms 死于 `‹` 的坐标注入回退——两次 frontier 都不含产品语义，属验证工具自身的历史包袱。

**边界：** 入 = `checkEconomicUi` 的月份导航块与其证据键、D-333 spec §10、本条。出 = 不动其它腿、不动 `reopen`/`replay` 断言、不动段预算与 `result.py`、不修 `clickNode` 的坐标回退（那是通用原语，统一处置需独立决定）。

**关联决定：** D-339（月度腿按当前 UI 重写；本条删除其月份步进并承接聚合覆盖归零的登记）、D-338（账本闭合，本段得以真正执行的前置）、D-217（该腿原始设计）。
## D-341 交易行改用行根定位，坐标注入回退降级为取证

**状态：** 已批准（2026-11-16；rig 第十四跑实证）

**背景：** rig 第十三跑（`43832221341`）与第十四跑（`43850577023`）连续两次 FAIL 于同一坏点——`AndroidScaleUi.clickNode:342` 的「`coordinate tap injection refused`」：语义 ACTION_CLICK 路径失败后走坐标注入回退，而该回退在本环境被系统拒绝（第 13 跑是月份步进的 `‹`，第 14 跑是流水交易行）。第 14 跑的 `homeFlowLabels` 取证显示行本身在树上且 contentDescription 完整（`EXPENSE，统计时间 2026-01-15T00:00:00Z，…`），此前的「从内层文本上溯 4 跳」定位落到祖先链外的可点节点才触发回退。

**裁决：** ①定位改用**行根**（按行的 contentDescription 前缀直接命中自节点），走产品的可点行而不是猜祖先；②详情子腿改为**有界 best-effort + 取证**（`transactionDetailOpened`）——坐标注入被拒是 harness 能力问题，不是产品缺陷，不应判红整条链；行存在性已由流水头与日组头钉住；③不修 `clickNode` 的坐标回退（通用原语，需独立决定与真机证据）。

**落地形制：** `checkEconomicUi` 的交易行打开改 `ui.click("EXPENSE，统计时间 2026-01-15T", prefix = true)` + 60s 有界 `await(交易详情)`；`if (transactionDetailOpened)` 内才核 `发生时间：2026-01-15T…`、`detailOccurredLine`、`创建入口：导入创建` 与 `返回` 回走。异常分类沿用「只吞 await 自身超时」。

**实证：** 两跑 trace 栈均在 `clickNode:342`；`homeFlowLabels`（第十四跑）为行内容与余额行的直接证据；第十四跑前六段全 PASS（`batch_confirmation` 82ms / `group_disposition` 689705ms）。

**边界：** 入 = `checkEconomicUi` 的行定位与详情子腿、D-333 spec §11、本条。出 = 不动 `clickNode`/`AndroidScaleUi` 原语、不动其它腿、不动段预算与 `result.py`、不动 `reopen`/`replay` 断言。

**遗留（待补批）：** `创建入口：导入创建` 与 `发生时间` 的呈现此前只由本链覆盖；详情未打开时该覆盖为零，需一条**小规模**交易详情 UI 测试承接（不依赖 61k 链、不依赖坐标注入）。

**关联决定：** D-340（同一坐标注入回退导致月份步进被删；本条的降级形制与之同源）、D-339（月度腿按当前 UI 重写）、D-338（账本闭合使该腿得以执行）、D-216（带 label 的点击动作可能不浮现的既有先例）。
## D-342 预算包络：reopen 段 30→90 分钟，外层 4h→5.5h，验证器上限同步

**状态：** 已批准（2026-11-17；rig 第十五跑实证强制的放行条件）

**背景：** rig 第十五跑（max `43891956497`，证据 `local/artifacts/maxrig-43891956497/`）达成两件从未有过的事：**`chain` 阶段首次全过**（`instrumentation-chain.txt` 尾部 `OK (1 test)`，975.9s，七段含 `detail_monthly_refresh` 60829ms PASS），以及**主链首次进入 `reopen`**。随后 `reopen` 运行 **1801.9s** 被切断，与该段 `1800000ms` 预算逐毫秒吻合（`device.json` 的 `reopen: {status: NOT_RUN, startedMs: 4014035}`；`host.json` `timed_out=true`）。该段的真实成本此前从未被观测过——链从来没有走到它。

**裁决：** 撑开预算包络，让一个完整通过**在物理上成为可能**：①`reopen` 段 1800000→**5400000ms**（90 分钟；rig 字面量与 `result.py` 的 `limits` 两处同改）；②workflow 外层 `ANDROID_CI_OUTER_DEADLINE_EPOCH` 14400→**19800s**（5.5h）、运行步 `timeout-minutes` 240→**330**、job 300→**350**（GitHub 托管 runner 上限 6h，留余量）；③`result.py` 的两处 14400s 硬上限（per-phase JUnit 计时 `:313`、driver `elapsed_seconds` `:319`）同步抬到 **21600s**——否则一个合法的长 reopen 会在事后被判成「证据畸形」。`PHASE_BUDGETS["reopen"]=18000` 与新外层一致，不构成约束。

**实证：** 第十五跑的时间账（`junit.xml`）：`prepare` 2933.3s、`chain` 975.9s、`reopen` 1801.9s（被切）。旧包络下 prepare+chain 已用 3909s，reopen 只剩 1800s 就被段预算切断；新包络下 prepare+chain+reopen(上限) = 9309s，仍在 19800s 内。

**边界：** 入 = rig `stage("reopen", …)` 字面量、`result.py` 的 `limits`/两处 14400 上限、workflow 三处时限、`test_android_scale_result.py` 的 reopen 越界用例（1800001→5400001）、D-333 spec §12、本条。出 = 不动 `traversal` 的 14400000ms 字面量、不动 `tick()`/`stage()` 语义、不动任何产品代码与断言、不缩小任何 oracle 读取。

**遗留与下一前沿：** `traversal` 段仍是 14400000ms 字面量、受外层 19800s 约束；若下一跑 reopen 通过而 traversal 撞外层，则 traversal 的成本本身成为新前沿（可能需要有界遍历或抽样设计）。评审建议同步登记第三份口径：`docs/specs/archive/2026-11-13-maxrig-firstpage-target-design.md` 的验收判据若有段预算数字，按冻结不改、由本条 supersede。

**关联决定：** D-341（该段之前最后一个 frontier 的修复）、D-339/D-340（月度腿收敛到 PASS 使链首次全过）、D-217（reopen/traversal 分工与 `PHASE_BUDGETS` 出处）、D-337/D-338（批次两段与账本闭合）。

## D-343 P8-06 报表与下钻设计批准（含账户资金视图局部例外）

**状态：** 设计已批准、**已实现并按 `D-364` 收口**（2026-11-17 批准，2026-11-24 收口；V-1…V-19 全 PASS）。**纯文档批**：零产品代码 / 零测试 / 零 schema / 零迁移 / 零依赖。规格 `docs/specs/archive/2026-11-16-p8-06-report-drilldown-design.md`（approved v1）。

**背景：** P8-06 是阶段 8 的「报表与下钻」切片。产品合同已按主题逐项批准（见规格 §1）；设计门据此冻结读面与呈现；对「平时界面只显示账目时间」的规则，用户 2026-11-17 明确选择批准一处**局部显示例外**（账户资金流水主行）。本条登记设计批准的范围、该例外与残余，不构成实现或发布授权。

**裁决：**

1. **产品范围（已批准合同冻结）**：周期五档（周一起周/月/年/全部/自定义，默认本月）；区间一律换算 `Asia/Shanghai` 当地半开窗口，自定义起止日均含；「全部」取最早至最晚有效统计日期（首尾含，未来统计日期纳入并显式标注）；日均 = 普通净支出 ÷ 区间完整自然日数（进行中不缩短分母，空跨度不适用）；全部金额逐币种分列、不折算不合并；分类保留一级展开二级，一级另有「全部明细」入口；自然月提供逐日普通收支日历并可打开当日明细；账户维度提供有界分录明细与下钻，当前余额沿用资产页口径、不推期末余额或利润曲线；详情回程覆盖搜索行与账户行；只读返回保留条件与滚动，本应用内确定写入后保留条件、失效旧深页、权威刷新到首屏并提示，不自动检测外部变更。
2. **读面设计**：普通收支贡献集合 = 有效 kind ∈ 冻结集合 **且** 存在一条权威 `EXPENSE`/`INCOME` 非零分录（仅 kind 门控不构成集合，纯本金转账/借贷本金被排除）；四个读面（报表/日历/明细/账户）各一个**复合 typed 快照**，加在既有 `LedgerCurrentStateReadPort` 上、默认实现抛 `UnsupportedOperationException`、带 `expectedCatalogVersion`、每请求一次读事务，不新建公开 port、不把账户读挂到对账 port；三类前置校验（账本级缺投影 fail-loud、目录引用三条件计数、`occurred_at` 解析有效性）都在贡献/分类过滤之前；轴一致性抽为共享纯函数供月读与新报表/日历同源；失败族含 `Unavailable`/`CatalogVersionMismatch`/目录引用/轴/解析/溢出/`MissingProjection`/`InvalidWindow`/`NotApplicable`；载荷显式六态，不用可空值兼表未加载与失败。
3. **账户资金视图局部显示例外（用户明确批准）**：**只在账户资金流水主行**显示并标明「资金发生日期」（正式账目的 `occurred_at`，上海当地日），与该面的筛选、排序同轴；首页、搜索、普通报表、日历仍显示账目统计时间；原始凭证支付时间仍只在证据详情按需显示。该例外是对外部决定日志 `D-043`「平时界面只显示账目时间」的**局部例外**，`D-043` 其余部分继续有效；不改任何日期、金额、来源事实、对账结果或账务效果。`.external` 保持只读，不改历史输入。
4. **业务化文案**：账户条数在界面上用「N 条账户变动/记录」表述；技术口径仍是该账户当前有效 posting 条数（posting 粒度），不做交易去重、合并或新增会计效果。
5. **不随本条批准的东西**：日历视觉形制（网格密度、色阶、图形化占比）、性能硬阈值、索引/迁移（含 `posting(ledger_id, account_id)` 与 `occurred_at` 索引）、跨币种折算、预算/提醒日历、导出、跨账本报表、并行 rig 的任何改动。任何一项都要另开决定。
6. **零变更边界**：schema 停留 v37、零迁移、零依赖、零账务写入；`rgXX_` 竖井与 golden 零改动。

**证据：** 规格 §1（已批准合同）、§2（现状事实与 file:line）、§3（冻结机制）、§4（V-1…V-19 验收向量）、§5（CI 与设备证据归属）、§6（四项尚未选定的实现细节——日均展示样式、索引迁移、性能门、日历视觉形制；其余机制已按 §3 与本条冻结）。规格经独立审查；本决定不声称任何运行时、CI 或设备通过。

**验证义务：** 实现批全部验证归云端 CI 的四个必过检查（`Kotlin tests`/`Android compile`/`Python tests`/`Trace scan`）；设备读数经 instrumented 与 font-scale 链路取得，**只登记基线、不预设门槛**；性能与规模只以读数登记，不以参数界代替性能证明。本机不作验收，不跑测试/编译/ktlint/文档校验/trace 预检。

**边界：** 入 = 本条、规格文件、`docs/PRODUCT_REQUIREMENTS.md` 的 P8-06 产品条款、`docs/CURRENT_STATE.md`/`docs/ROADMAP.md` 的状态同步、`docs/ARCHITECTURE.md` 的设计指针、P7-03 规格 R-3 的风险事实更正。出 = 产品代码/测试/schema/迁移/CI 配置/设备脚本/其他跟踪文档；不改 `.external`。

**残余（登记，不并入任何 PASS）：** ①账户、分类、日历日桶与目录一致性探针的扫描代价不随窗口收敛（`posting(account_id)` 与 `occurred_at` 无索引），索引属独立迁移门；②明细页与计数是同一次请求的短快照，翻页之间允许新提交进入，跨页不承诺同一快照；③报表期间游标与月卡 `SelectMonth` 游标并存，用户可能对两个期间控件产生歧义，需呈现批给可读样本；④日历整请求语句数为 `C0 + 2D`（`2D ≤ 62` 只描述逐日子查询），单连接下会推迟其他读；⑤设备侧月聚合观察面只剩分析页（`D-339`/`D-340`），报表证据须新打一面；⑥日历视觉形制与性能阈值未批准；⑦P7-03 的 R-3 旧注释「Asia/Shanghai 无 DST」不影响当代行为，历史 1986–1991 由中国时区规则按当地零点处理（见 P7-03 规格 R-3 的更正）。

**关联决定：** `D-043`（本条第 3 项局部例外的对象，外部决定日志只读）、`D-120`/`D-122`（共享 `app-ui`、分析面消费派生汇总）、`D-145`（P7-03 读模型与冻结口径）、`D-184`（数值时间投影与缺投影 fail-loud）、`D-266`/`D-267`/`D-268`（有界月读、币种轴、键集分页与 SQL 聚合）、`D-301`（P8-00 视觉与导航基线：分析面信息组织与分类入口语义）、`D-308`（账户范围键集页的 `occurred_at` 先例）、`D-339`/`D-340`（设备侧月聚合观察面与分析页呈现）。
## D-344 scroll() 的注入被拒回退：改用可滚动节点的无障碍滚动动作

**状态：** 已批准（2026-11-17；rig 第十六跑实证）

**背景：** rig 第十六跑（max `43925110453`，证据 `local/artifacts/maxrig-43925110453/`）达成两项：**`reopen` 首次 PASS（5057145ms ≈ 84.3 分钟）**——验收级 oracle 断言第一次真正执行并通过（`finalCandidates=61000` / `finalRelations=150000` 与 `EXPECTED` 一致，`assertFixture(final)`、counts、组关系等值全部成立）；随后 **`traversal` 在 10.3 秒失败**，错误 `gesture injection refused`（`AndroidScaleUi.scroll` 的 `injectInputEvent` 检查）。

**归因（同一根因的第三次显形）：** `reopen()` 会 force-stop 应用再重启，之后 `UiAutomation.injectInputEvent` 一律被系统拒绝，而语义动作（`performAction`）仍然有效——这解释了为什么 chain 全过（其中的点击走语义路径、滚动发生在重启之前），而重启后的 traversal 一滚动就死。同族的拒绝此前已两次割掉 frontier：`‹` 月份步进（D-340 删除该步进）、流水行的坐标注入回退（D-341 改行根定位 + 降级取证）。

**裁决：** 修在**共享原语**上而不是逐处绕开——`scroll()` 先试手势，注入被拒则改用可滚动节点自身的 `ACTION_SCROLL_FORWARD/BACKWARD`（无需注入）；半途被拒的手势一律释放 UP，避免留下按下的指针；新增 `scrollActionFallbacks` 计数并作为 evidence（`traversalScrollFallbacks`）落盘，使「靠注入真滚」与「靠动作回退」在证据上可分辨。

**落地形制：** `AndroidScaleUi.scroll` 重构为「手势 + 回退 + 释放」三段，`scrollActionFallbacks` 为只读计数器；`AndroidScaleLongInstrumentedTest` 的 traversal 段写该计数进 evidence。两处都不改断言语义与段预算。

**实证：** 第十六跑 `junit.xml`：`prepare` 3096.9s、`chain` 969.1s、`reopen` 5070.9s（PASS）、`traversal` FAIL；`device.json` 的 `reopen` 为 `PASS/5057145ms`，`traversal` 为 `FAIL/10348ms`；`stage-forensics.json` 的 `message=gesture injection refused`、视口为导入面（重启后停在首页）。

**边界：** 入 = `AndroidScaleUi.scroll` 与计数器、traversal 段的 evidence 键、D-333 spec §13、本条。出 = 不改 `clickNode` 的坐标回退（D-341 已将其降级为取证）、不改 seek/edge 的判定、不动段预算与 `result.py`、不动任何产品代码。

**遗留：** `same_request_replay` 与 `final_reopen` 仍未执行过（第十六跑 `traversal` 红后 NOT_RUN）；traversal 若靠回退通过，`traversalScrollFallbacks` 会如实给出读数，届时再裁决该读数在验收上的权重。

**关联决定：** D-342（预算包络使 reopen 首次跑完）、D-341/D-340（同族注入拒绝的两次处置）、D-217（reopen/traversal 分工与 force-stop 语义）、D-338/D-339（链前段的最终收敛）。

## D-345 reopen 段预算 90→150 分钟：5400s 是边缘不是上限

**状态：** 已批准（2026-11-17；rig 第十七跑实证）

**背景：** rig 第十七跑（max `43955867697`，证据 `local/artifacts/maxrig-43955867697/`）在 `reopen` 上跑满 **5404s** 被 D-342 设的 5400s 上限切断（`junit.xml` reopen time=5404.07；`host.json` `ScaleDeadlineError: instrumentation operation deadline exceeded`）。而第十六跑同一段以 **5057s 通过**。差别来自整机变慢：`prepare` 3097→3994s（+29%）、`chain` 969→1175s（+21%），按同比例外推 reopen 需求 ≈6300s > 5400s。两次跑的前七段全 PASS 一致，说明不是产品面变化。

**裁决：** 段预算按**方差**而非最佳观测设定——`reopen` 5400000→**9000000ms**（2.5h，约为最快观测的 1.5 倍）；外层 `ANDROID_CI_OUTER_DEADLINE_EPOCH` 19800→**20400s**、job `timeout-minutes` 350→**360**（托管 runner 上限 6h）。三处同改：rig 字面量、`result.py` 的 `limits`、`test_android_scale_result.py` 的越界探针（5400001→9000001）。最坏账：prepare ≤4000 + chain ≤1200 + reopen 9000 + traversal/replay/final-reopen 余量 ≈ 20400s 内。

**实证：** 第十六跑 `reopen` PASS 5057145ms；第十七跑 reopen 5404s 被切；两跑 `prepare`/`chain` 的差值证明这是 runner 速度方差，不是 reopen 自身行为变化（两次的前七段全 PASS）。

**边界：** 入 = rig `stage("reopen", …)`、`result.py` `limits`、workflow 两处时限、越界探针、D-333 spec §14、本条。出 = 不动 `traversal` 的 4h 字面量、不缩 `oracle.snapshot(compareReadPath=true)` 的任何读取、不动产品代码与断言。

**遗留：** `same_request_replay` 与 `final_reopen` 仍未执行过；若下一跑 reopen 通过而 traversal 撞外层，则 traversal 的成本本身仍是新前沿（该段 4h 字面量受 20400s 外层约束）。

**关联决定：** D-342（首次把 reopen 从 1800s 抬到 5400s 的依据与本次同一机制）、D-344（第十七跑 traversal 的修复，尚未被验证）、D-217（reopen/traversal 分工与 force-stop 语义）。
## D-346 driver 自身的 execution budget 13800s 才是真正的封顶

**状态：** 已批准（2026-11-17；rig 第十八跑实证）

**背景：** rig 第十八跑（max `43986332756`，证据 `local/artifacts/maxrig-43986332756/`）在 `reopen` 阶段以 `ScaleDeadlineError: global deadline exceeded` 结束，`host.json` 的 `elapsed_seconds=13806`、`execution_budget_seconds=13800`。前七段全 PASS（`prepare` 5051708ms、`chain` 1290.9s、`reopen` 跑到 7386.4s 被切）。根因：`tools/python/android_scale/runner.py` 的 `mode_limit = 600 if preflight else 13800` —— 这是 driver 自己的执行预算，`min(mode_limit, outer - 150)` 取小者，因此 D-342/D-345 两次抬高外层（19800/20400s）与段预算（reopen 9000s）都被它压住；`host.json` 的 `execution_budget_seconds: 13800` 就是它的直接读数。

**裁决：** maximum 档的 `mode_limit` 13800→**19800s**，让 `min()` 真正由 workflow 授予的外层包络来约束；`device_deadline` 计算里的 `remaining_seconds(..., 14400)` 同步抬到 **19800**（同一族硬编码，否则设备侧截止仍按 4 小时封顶）。`test_android_ci_repair.py` 的预算表随之更新：`("maximum", 15400, 1300, 13800)` → **13950**（此行从此由外层而非模式上限约束），新增 `("maximum", 40000, 1300, 19800)` 钉住新上限本身。

**实证：** 第十八跑 `junit.xml`：`prepare` 5059.2s、`chain` 1290.9s、`reopen` 7386.4s、`replay`/`final-reopen` skipped；`host.json` `errorType=ScaleDeadlineError`、`message=global deadline exceeded`、`execution_budget_seconds=13800`、`elapsed_seconds=13806`（13800 + 收尾开销，逐秒吻合）。

**边界：** 入 = `runner.py` 的 `mode_limit` 与 `device_deadline` 的 14400、`test_android_ci_repair.py` 的预算表、D-333 spec §15、本条。出 = 不动 workflow 时限（已 20400s/360min）、不动段预算、不动 `PHASE_BUDGETS`、不动产品代码与断言。

**遗留：** 第十八跑 `prepare` 已涨到 5059s（84 分钟，四次跑的趋势 2930→3097→3994→5051）——**若继续上涨，prepare 本身会成为下一个封顶项**（外层 20400s 里它已占 25%）。届时该考虑的不是再加预算，而是 prepare 的产物复用（用户已裁决延后，见 PROGRESS_LOG 2026-11-17 凌晨条）。

**关联决定：** D-345/D-342（两次抬高段预算与外层，均被本条所述封顶压制）、D-344（traversal 注入回退，仍未获验证）、D-217（`PHASE_BUDGETS` 与 driver 预算的出处）。
## D-347 oracle 的生产读路比对改为确定性采样 + 自身成本可测

**状态：** 已批准（2026-11-17；rig 第十九跑实证；**接受强度变更已登记**）

**背景：** rig 第十九跑（max `44017288613`，证据 `local/artifacts/maxrig-44017288613/`）的 driver 预算已按 D-346 生效（`execution_budget_seconds=19800`），但 `reopen` 仍跑满 **9003.5s** 撞上自己的 9000s 段预算。logcat 证据：reopen 阶段只有进入时一条 `14:18:51 oracle.journalMode=delete`，此后 2.5 小时零标记直到被切——**全部时间在 oracle 读取内**。`prepare` 同样 5082.7s。四跑趋势（reopen 5057→5404→7386→>9003s、prepare 2930→3097→3994→5051→5082s）说明这是规模成本，不是抖动。

**归因（代码层钉死）：** `AndroidScaleOracle.snapshot(compareReadPath = true)` 除了自己那条 raw 查询，还把**生产查询** `QueryImportReviewRows` 在同一 61k 行上整表重跑并**逐行 7 组字段比对**；该查询每行带相关 EXISTS 子查询，在模拟器磁盘上极慢。`prepare`（`:598`）与 `reopen`（`:1322`）各付一次，构成两段的主体成本。

**裁决：** 不再抬预算（D-345 定的规则：>8000s 即转设计层）。改为**确定性采样比对**：`compareSampleIndices(size, edge=200, stride=500)` —— 首尾各 200 行 + 每 500 行取一行，61k 规模约 520 行；小于 400 行时退化为全量（小夹具仍穷尽）。同时给该比对加**自身成本 trace**（`ULStartup` 标签的 `oracle.readPath begin/queried/end compared=N`），使下一次跑的 logcat 能直接读出「生产查询本身」与「字段比对」各占多少。

**接受强度变更（显式登记）：** 「生产读路与 raw 真值逐行一致」这一不变量从此**在整表规模上只覆盖确定性样本**，不再覆盖每一行。仍然穷尽的部分：`counts`（`import_candidate`/`import_source_record`/`import_duplicate_candidate` 与行数/关系数相等）、`actual.rows.size == rows.size`（行数相等必查）、`persisted` 的**逐表 digest**（全表内容哈希，任何一行变化都会改变它）。因此「生产读路返回错行」在采样外的概率存在，但「行数错/整表内容错」仍必被抓。若后续需要恢复逐行穷尽，正确做法是把该比对搬到 host 侧（把 DB 文件取出、用同一 SQL 在 Python 里比），而不是再拉长段预算。

**实证：** 第十九跑 `junit.xml`：`prepare` 5092.0s、`chain` 1385.5s、`reopen` 9003.5s（被切）、`replay`/`final-reopen` skipped；`host.json` `execution_budget_seconds=19800`（D-346 生效）、`errorType=ScaleDeadlineError`。logcat 的 reopen 窗口内无任何阶段内标记（仅进入时一条 oracle 连接日志）。

**边界：** 入 = `AndroidScaleOracle.snapshot` 的比对段与新增 `compareSampleIndices`/`ORACLE_TRACE_TAG`、D-333 spec §16、本条。出 = 不动 raw 查询、不动 `counts`/`digestQueries`（穷尽面保持）、不动段预算与 `result.py`、不动 `prepare`/`preflight` 的调用点（它们同样受益于采样，语义未变）。

**关联决定：** D-346/D-345/D-342（三次预算调整，本条是「停止加数字」的转向）、D-217（reopen/traversal 分工与「重 SQL 在 app-stopped 相位」的原始设计）、D-333（产物落账与着陆解耦，链前段收敛的前提）。

## D-348 import_evidence 加 (ledger_id, source_id) 索引：灭掉 review 读路的二次方扫描

**状态：** 已批准（2026-11-17；run `44053908544` 实测读数；**取代 D-347 的采样强度变更**）

**背景：** D-347 给 oracle 的生产读路比对加的三条自身成本 trace 在 run `44053908544` 上把成本本身读了出来：`prepare` 的 `oracle.readPath begin rows=51000` 在 17:33:42，`queried` 在 18:46:27 —— **4365s / 51000 行 = 85.6 ms/行**；`reopen` 的 `begin rows=61000` 在 19:12:17 之后 2.5 小时没有 `queried`，被 reopen 段自身的 9000s 上界砍断。两段死在同一条生产查询上：不是采样不够，也不是段预算不够。

**归因（代码层钉死）：** 生产读路是 `QueryImportReviewRows` → `ImportReviewReadPort.loadImportReviewRows`（适配器 `SqlDelightImportReviewReadAdapter.kt:86`）→ keyset 分页查询 `importReviewRowsForLedgerPage`（`Ledger.sq:9626`）。该 SELECT 的列表里**每个输出行**两次按 `(ledger_id, source_id)` 探 `import_evidence`：`min(evidence.evidence_id)` 标量子查询（`:9655`）与 `used_for_reconciliation` 的 active-link EXISTS（`:9661`）；同形状另四处（`:9580`/`:9586`、`:9749`/`:9755`、`:9830`/`:9836`、`:9912`/`:9918`），其中第一处属未分页的 `importReviewRowsForLedger`（`:9546`）。`import_evidence` 的 DDL（`:8082`）只有 `PRIMARY KEY (ledger_id, evidence_id)`，没有 `(ledger_id, source_id)` 索引 ⇒ 每个输出行对该表全表扫描，整条读路 O(candidates × evidence rows)。D-321 第 4 条的「索引裁决关闭」依据的是当时候选行查询的 `EXPLAIN` 读数（`importReviewRowsForLedger` 与 `importReviewRowsForCandidates` 两条都在其范围内）：那时每条访问路径都是 `SEARCH`，但走的是 `sqlite_autoindex_import_evidence_1` 的 `ledger_id` 前缀，代价仍随该账本的 evidence 行数线性放大；整表页读把这个乘数放大成实测的 85.6 ms/行。

**裁决：** 给 `import_evidence` 加索引 `import_evidence_by_source(ledger_id, source_id)`，五处探针一次治疗，schema 随之 v37 → v38。`import_evidence` 是普通 rowid 表，索引项为 `(ledger_id, source_id, rowid)`：active-link EXISTS 由索引本身答复，`min(evidence_id)` 标量则变成一次索引 seek 加一次行取回，而 intake 每来源恰写一行 evidence，所以那次取回就是一行。改动清单：
1. `Ledger.sq`：`import_evidence` DDL 之后加 `CREATE INDEX import_evidence_by_source ON import_evidence(ledger_id, source_id);`（带 D-348 注释）；
2. 新建 `37.sqm`：内容即同一条 `CREATE INDEX`（纯增量、无重建、无回填、不动任何既有对象），并改写 `importReviewRowsForCandidates` 上方那段「零 DDL、schema 停在 v37、索引另开迁移批」的注释——只改注释，查询文本一字未动；
3. 新增 jvmTest 守卫 `ImportEvidenceProbeIndexTest`：fresh schema 与 v37 → v38 迁移边两侧都断言 `import_evidence` 上存在前两列恰为 `ledger_id, source_id` 的索引；断言 schema 形状，不写计时断言（CI 上会抖）；
4. 回退 D-347 的采样：删 `compareSampleIndices` 与采样调用，`AndroidScaleOracle.snapshot` 恢复对全部 `rows` 的逐行字段比对；`oracle.readPath begin/queried/end compared=N` 三条 trace 保留为常驻自证读数；
5. 版本字面量批次同步：44 处 `assertEquals(37…)` 与 11 处指向当前版本的 `migrate(…, 37)` 升 38（`36→37` 历史边保留），两处 `RESTORE_SUPPORTED_SOURCE_VERSIONS`（`App.kt`/`Main.kt`）及其精确集合断言加入 `37L`；`tools/ci/ledger-data-shards.txt` 从 138 类升到 139 类（+1，新增的 jvmTest 类），`ci.yml` 的注释从 137 升到 139（+2：父提交的注释本就比它自己的 manifest 少一个类），该注释无守卫读取、属人工维护；正式文档的 v37/v38 表述登记为本批外的 A-DOC 同步残余。

D-347 曾把「把比对搬到 host 侧」列为恢复逐行穷尽的正确做法；本条不走那条路：那 4365s 是一个可修的缺陷，不是 oracle 的固有成本，留在设备上比对才能让生产读路本体持续受测，而不是用 host 侧的再实现在测试里替换它。

**边界（穷尽面恢复）：** D-347 把「生产读路与 raw 真值逐行一致」降为确定性样本；本条把它恢复为全量逐行：`counts`、`actual.rows.size == rows.size`、`persisted` 的逐表 digest 与逐行 7 组字段比对覆盖每一行。入 = 索引/`37.sqm`/jvmTest 守卫/oracle 回退/版本字面量与两处白名单/两处反向降级夹具（`P708RestoreRoundtripEquivalenceTest` 的三条 strict 腿与 `DesktopCatalogMigrationTest` 的两个 look-alike 世界各补一条 `DROP INDEX`，否则迁移边撞上已存在的索引）/manifest 与 `ci.yml` 类数/本条。出 = 不改任何查询文本、不改段预算与 `result.py`/`runner.py`/workflow（只动 `ci.yml` 的类数注释，不动任何 timeout / 预算 / 阶段字面量）、不回改 D-347 的历史记录。

**残留风险：** 下一次 rig 跑是唯一确认：若 `begin → queried` 的间隔没有显著下降，说明还有第二个未覆盖的成本项，而不是本条失效。已核对的残留共三项：① `min(evidence_id)` 探针在索引 seek 之后仍要取回一行——受每来源 evidence 行数约束，且没有 schema 约束强制「每来源一行」（intake 当前如此，表不保证）；② 每页的 `ORDER BY candidate.candidate_id, duplicate.candidate_id` 仍要一次排序（页内候选数有界，但不是零成本）；③ **未验证**：计划器是否真的选 `import_evidence_by_source` 而不是 `sqlite_autoindex_import_evidence_1` 的 `ledger_id` 前缀，要等设备跑的 plan 读数才算证实。五条查询里其余逐行探针都有索引支撑（`evidence_link` 的 `evidence_link_by_evidence`、`evidence_link_history` 的 PK `(ledger_id, link_id, sequence)`、`import_candidate_status_history` 的 PK `(ledger_id, candidate_id, sequence)`）。写入侧代价是每次 intake 一条 B-tree 插入，相对 61k 行读路可忽略。

**关联决定：** D-347（本条取代其采样强度变更）、D-346/D-345（两次预算调整；本条落实第二次「转设计层」）、D-321 第 4 条（索引裁决的关闭读数；本条按整表页读重新打开并关闭）、D-169（61k 读路归因）、D-308/D-312（五处探针所在查询与 v37 边的既有裁决）。

## D-349 max-scale traversal 改为有界连续前缀：补「加载更多」的点击与逐页前缀等式

**状态：** 已批准（2026-11-18；rig 第二十一跑 `44111466778` 实测 + 用户裁决）

**背景：** rig 第二十一跑（max `44111466778` @ `5f4e212a`，D-348 落地后首跑）把重相位证明为便宜：`prepare` 699.3s、`chain` 809.5s、**`reopen` 通过**（生产读路 61,000 行在 11.8s 内完成，逐行穷尽比对已恢复），唯一红点是 `traversal`：`collectTraversal` 收满 **50** 行后视口停住，`check(sawAnchor)` 抛 `traversal never reached the unique-session first row`。

**归因（实测，非推断）：** 复核列表的页大小是 `IMPORT_REVIEW_PAGE_SIZE = 50L`（`P503App.kt:5966`），下一页必须**点击**「加载更多导入候选」（`P503ImportReview.kt:645`，`onLoadMore = ::requestMoreImportReview`，`P503App.kt:2646`），而 `collectTraversal` 只滚不点。实测每扫 **1.01s**、每扫 **0.78 行** ⇒ 穷尽 61,000 行约需 **21.9 小时**，且要翻 **1,220 页**（`ceil(61,000 / 50)`，每页一次点击）。核心验收计划（`CORE_ACCEPTANCE_PLAN.md` 的 RL-01..06）不含规模 UI 遍历——这条穷尽多重集等式是 harness 自加的要求（D-217 谱系），因此可由本仓裁决收窄。

**裁决：**
1. **保留**打穿无障碍树滞后的全部既有机制，原样不动：0.12 滚动步长、唯一连续重叠合并（`matches.size != 1` 的退避与共享重试预算）、5 遍无增长的停住判定、`targetRows*4 + 200` 安全上限。它们由实验调定，不因本条「优化」。
2. **补上缺失能力**：视口停住且 `collected.size` 未达目标时，**点击**「加载更多导入候选」并**有界等待**列表增长后再继续。点击只是读触发：它经产品自身路径下发一次 keyset 分页读（`requestMoreImportReview` → `queryPage(cursor)` → `AppendImportReviewPage`，行追加到已装载行之后），不写库，因此 traversal 段的「状态沉默」不变量仍成立；证明它的是既有的 `reopenTail`——走查后重读 oracle 并断言与快照相等。
3. **目标 = 12 页 = 600 行（11 次点击）**。每页走完后断言一次**前缀多重集等式**：`collected.sorted()` 等于 `snapshot.displayRows.take(50 * 页数)` 的签名排序。它在每道页缝上证明「已覆盖区间内每个预期行恰好出现一次、没有多余行」，比只说「无重复」强，也是前缀口径可接受的理由——丢行或重复会在发生它的那一页就红。
4. **本路径去掉 `sawAnchor`**：唯一会话首行位于 61,000 行的尾部，前缀到不了它。改为落证据：`traversalPages`、`traversalRowsCollected`、`traversalPageClicks`、`traversalDeepRowPages = ceil(finalCandidates / 50)`（= **1,220**，即未覆盖的深行页数）。
5. `traversalScrollFallbacks`（D-344）保留在证据里；`uiIdentityScope` 原值不变。
6. **穷尽整表等式不动**，只留在负担得起的场合：preflight 与 b6 规模。只有 max-scale 路径改变。

**落地形制：**
- `AndroidScaleUi.collectTraversal(targetRows, expectedPrefix)`：签名由 `(anchorAmount, expectedRows)` 改为 `(targetRows, expectedPrefix)`（该函数只有一个调用者，签名可自由改）。页缝在循环顶部判定（`collected.size == pageRows`），末页页缝在循环出口补判；`expectedRows` 的旧整表检查换成 `targetRows` 的整页检查。新增 `verifyTraversalPrefix`、`loadNextPage`、`revealLoadMoreAffordance`、`renderedItemCount`、`awaitPageGrowth`，以及 `traversalPages`/`traversalPageClicks` 两个只读计数；`IMPORT_REVIEW_PAGE_ROWS = 50` 为文件级常量，出处注释指向 `IMPORT_REVIEW_PAGE_SIZE`。
- `AndroidScaleLongInstrumentedTest`：`TRAVERSAL_PREFIX_PAGES = 12`；`traversalWalk` 把快照的 `displayRows` 取一次（该属性每次访问都重排），再传 `expectedPrefix = { rows -> expectedRows.take(rows).map { it.signature } }`（只在页缝处派生所需签名，不物化 61,000 行签名表）；删掉阶段尾的整表 `check`，改落上述四个证据键与 `traversalScope = "bounded-contiguous-prefix"`；`firstLastObserved` 不再写；`uniqueSessionFirstAmount()` 随锚点一起删除。
- `result.py`：`EXPECTED` 去掉 `observedCandidates`、`MANIFEST_COUNTERS` 去掉 `("observedCandidates", "final_candidates")`（前缀是 harness 的选择，不是 manifest 计数）；新增 `TRAVERSAL_PREFIX_PAGES`/`TRAVERSAL_PAGE_ROWS`，并把原 `firstLastObserved` 门槛换成 `traversalScope` + 页数/行数/点击数等式 + `traversalDeepRowPages` 与已校验 `finalCandidates` 的算术绑定。
- `tests/python/test_android_scale_result.py`：`COUNTERS` 与 device 夹具改用 `TRAVERSAL_EVIDENCE`；`firstLastObserved` 探针换成四条前缀探针（口径值、行数、点击数、深行页数），并证明旧口径值不再被接受。

**判据强度（明写）：** 本口径证明的是**600 行连续前缀**的完整性与无重复；它**不**证明 61,000 行全表。未覆盖面如实落成 `traversalDeepRowPages = 1220`，与已登记的「61k 深行候选可达性」产品开放项（原记约 200 次点击，实测 1,220 次）对齐。前缀等式成立依赖两条**已读代码但未在真机测量**的前提：①产品按 `IMPORT_CANDIDATE_CLASS_DISPLAY_ORDER` 分类分组渲染、组内保持查询序（`importCandidateClassGroups` 对 `view.rows` 过滤，查询 `ORDER BY candidate_id`），而 `ScaleRow.group` 与该顺序一一对应（0/1/2/3/4/5 对应 待确认缺用户决策/疑似重复待审核/可保留相似/重复已确认阻断/来源事实不完整/已确认已拒绝）；②前 600 行全部落在同一个会话（`session-01`，10,000 行）内、因而同属一个分类组，追加页落在组尾即列表尾部。任一前提不成立，页缝断言会在机上直接红，而不是静默放过——这就是把等式放在页缝处的目的。

**边界：** 入 = `AndroidScaleUi` 的 `collectTraversal` 与其新增私有助手/计数器/常量、`AndroidScaleLongInstrumentedTest` 的 `TRAVERSAL_PREFIX_PAGES`/`traversalWalk`/删除 `uniqueSessionFirstAmount`、`result.py` 的前缀校验与两处常量、`tests/python/test_android_scale_result.py` 的前缀夹具与探针、本条。出 = 不改产品代码（`P503App`/`P503ImportReview`/`P503Reducer` 零改动）、不改 0.12/重叠合并/停住判定/安全上限的参数与语义、不改 `scroll`/`clickNode`/`seek`/`edge`、不改 preflight 与 b6 的穷尽口径、不动段预算（预算见 D-350）。

**关联决定：** D-217（走查的原始设计与 reopen/traversal 分工）、D-344（`scroll` 回退与 `traversalScrollFallbacks`，本路径保留）、D-348（本条前一次归因，使 reopen/traversal 的成本可读）、D-350（与本条同批的段预算收紧）、D-169（61k 规模夹具）。

## D-350 收紧被坏读路抬高的两个段预算：reopen 9000→1800s、traversal 14400→2400s

**状态：** 已批准（2026-11-18；run `44111466778` 实测 + 用户裁决）

**背景：** `reopen` 的段预算被 D-342（1800→5400s）与 D-345（5400→9000s）两次抬高，`traversal` 一直挂着 14400000ms（4 小时）字面量。两次抬高买的时间是给 D-347 归因出的二次方读路；那条读路由 D-348 的一条索引治掉——同一条 reopen 在第二十一跑只需 **166s**，走查则按 D-349 改成有界前缀（约 14 分钟）。数字继续挂着，只会让「跑满预算被切」重新成为误判的默认解释。

**裁决：** `stage("reopen", 9000000)` → **1800000**（实测 166s，约 11 倍余量）；`stage("traversal", 14400000)` → **2400000**（前缀走查约 14 分钟，约 2.8 倍余量）。按本仓规则逐层同步，缺一层即不一致：
1. rig 字面量：`AndroidScaleLongInstrumentedTest.reopenPhase` 的两处 `stage(...)`（**活代码**）；
2. `result.py` 的 `limits` 映射两处，`reopen` 与 `traversal`（**活代码**，校验器）；
3. `tests/python/test_android_scale_result.py` 的越界探针（**探针**）：`reopen` 9000001 → **1800001**；新增 `traversal` **2400001** 探针；round-21 合法时间线用例按新上限重排（`reopen` 166000ms、`traversal` 840000ms）。顺带把「越界即拒」收紧为「由该段自己的上限拒」：探针先把其后各段的 `startedMs` 推到该段结束之后，再断言报错文本点名该段，避免被次序规则顶替。

**不动（上界，不是本条对象）：** workflow 外层 deadline 与 step/job 超时、driver 的 `mode_limit`、`result.py` 的两处 21600s 证据上限、`runner.py` 的 `PHASE_BUDGETS["reopen"] = 18000`——它是包住两段的**相**上界（1800 + 2400 远在其下），本条只改其注释里「multi-hour walk」的旧描述，值不动。

**实证：** 第二十一跑 `prepare` 699.3s、`chain` 809.5s、`reopen` 166s（PASS），三段的实测值都远低于当时的字面量；`reopen` 的成本塌缩与 D-348 的索引同批出现（同跑 logcat 的 `begin rows=61000 → queried` 只用 11.8s）。

**边界：** 入 = rig 两处 `stage` 字面量、`result.py` 的 `limits` 两处、`runner.py` 的一行注释、`test_android_scale_result.py` 的越界探针与时间线用例、本条。出 = 不动 workflow 时限与 job/step 超时、不动 `mode_limit`、不动 `PHASE_BUDGETS` 的值、不动任何产品代码与断言、不回改 D-342/D-345 的历史记录。`docs/specs/archive/2026-11-15-d333-landing-decouple-design.md` 里 D-342/D-345/D-346 的预算表述由本条与 D-349 supersede，该 spec 本身不回改（与 D-348 同处置）。

**关联决定：** D-342/D-345（本条回退的两次抬高）、D-346（driver 自身预算，仍为上界）、D-348（读路修复，使回退成立）、D-349（同批的遍历口径变更，也是 traversal 新上限的依据）。

## D-351 traversal 页缝的期望改为候选 id 前缀：分类秩等价，但整表类序不是分页窗口

**状态：** 已批准（2026-11-18；rig 第二十三跑 `44127054663` 实测；**取代 D-349 裁决第 3 条的期望对象，其余机制全部保留**）

**背景：** 第二十三跑（max `44127054663` @ `e8adb9f2`）首次执行 D-349 的前缀走查。走查本身正确：`prepare` 841.3s、`chain` 836.9s、`reopen` 84.1s（相 157.4s）全 PASS，`traversal` 收满 **50** 行（正好一页）、到达首道页缝，随后 `verifyTraversalPrefix` 抛 `traversal prefix mismatch at 50 rows (collected=50)`，段耗时 69.3s。尺寸对、内容不对 —— 期望或比对对象错了。

**现场（读自该跑产物）：** `stage-forensics.png` 的失败视口自下而上是 `1972.44 / 1972.45 / 1972.46 / 1972.47 / 1972.48 CNY`（均 `重复 无`）→ 组标题 `已确认 / 已拒绝（1）` → `1971.99 CNY`（`重复 无`）→ `加载更多`。即首屏 50 行按**分类组**渲染：待确认组 49 行 + 已确认组 1 行；被确认的那一行是会话一的 ordinal-0（金额 1971.99 = `seed + 1`，`sessionAmountOffset(0) = 0`），正是 chain 的 detail/batch 目标（D-320 的「首页首个可确认行」）。logcat 最后一次扫描为 `first=1972.44 … last=1971.99`、`collected=50`、`growth=1` —— 走查收的正是这 50 行，无丢行、无重复。

**归因（代码层）：**
1. 分页读：`importReviewRowsForLedgerPage` 的候选子查询是 `candidate_id > :after ORDER BY candidate_id LIMIT :page_size`，适配器把首页游标绑成 `""`（`SqlDelightImportReviewReadAdapter` 的 ACC-T-EMPTYID-01 契约），reducer 的 `AppendImportReviewPage` 把新页追加在已装载行之后 ⇒ 装 k 页后已装载的候选 = 按 `candidate_id` 升序的前 50k 个。
2. oracle：`AndroidScaleOracle` 的候选读是同一张表同一列 `ORDER BY c.candidate_id`，`rows` 本身就是该序列；`ScaleRow.id` = `candidate_id`（UUIDv7，36 字符 ASCII）。
3. 产品渲染：`importCandidateClassGroups` 对 `view.rows` 按 `IMPORT_CANDIDATE_CLASS_DISPLAY_ORDER` 过滤后渲染 ⇒ 已装载切片内是**分类组主序**，组内保持装载序。
4. `ScaleRow.group` 与产品分类秩**等价**（逐支证明：两侧都先判 `incomplete`；`confirmed`/`rejected`→末秩；重复状态 `CONFIRMED_DUPLICATE`→3、`DEFERRED`→1、`CONFIRMED_DISTINCT`/`DISMISSED_LOOKALIKE`→2、无/`REJECTED`→0 一一对应），但这条等价不能把 `displayRows.take(50k)` 变成窗口：`displayRows` 是**全量 61,000 行**的类主序，被确认的那一行已从组 0 移到组 5，于是 `displayRows.take(50)` = 50 个待确认行（把尚未装载的 ordinal-50 拉进来、把已确认的 ordinal-0 推出去），与「已装载的 50 个候选」两个方向各差一行。**结论：分页窗口 ≠ 整表类序前缀；分类秩映射没错，期望对象错了。**

**裁决：**
1. 页缝期望改为**已装载窗口**：`snapshot.rows.take(n)` 的签名多重集（n = 50 × 页数）。`rows` 已是 oracle 的 `ORDER BY c.candidate_id` 序列、与分页读同序，故不重排序、不重实现类序；`traversalWalk` 加一条尺寸守卫（`rows.size == finalCandidates`），避免部分快照悄悄缩短每个页缝的期望。
2. 比对仍按**多重集**（切片内渲染序是类主序，装载序不是），因此等式不依赖渲染序；证据新增 `traversalWindowOrder = "candidate-id-prefix"`，`result.py` 的 traversal 证据块把它与 `traversalScope`、`uiIdentityScope` 一起校验。
3. **失败可自证**：`verifyTraversalWindow` 在抛出前把四类检查分开报告（count / missing / unexpected；「收集到的行都在窗口内」由 unexpected 为空表达），并把载荷交给调用方写进 evidence 的 `traversalSeamMismatch`（与 `stage-forensics` 同通道；`stage()` 的 finally 保存 evidence，所以载荷随失败落盘）。载荷内容：两份排序后的完整列表、两个方向的多重集差（每方向最多 60 条，每条带该签名在自己列表中的下标、在对方列表中的下标（-1 表示不存在）、在对方列表中的插入点）、以及按**走查顺序**的完整收集列表（类主序只能从这里看出来）。同一信息压缩成一行 `ULScaleWalk` 日志与抛出消息。
4. **不回退强度**：等式仍是精确多重集等式（两个方向都查），只把对象从「整表类序前缀」换成「已装载窗口」；四个子检查逐条报告，任一失败都能从消息直接读出是哪一类。
5. 机制与几何不动：0.12 步长、唯一连续重叠合并、停住判定、安全上限、点击与有界等待、段预算（D-350）全部原样。

**为什么不退到更弱的口径：** 窗口本身是**可证**的（分页键 + 追加 + oracle 同序三条都在代码里），所以「覆盖窗口内每行恰好一次」可以按精确形式断言；只有窗口不可证时才应退回「只查数量与包含」。保留精确形式并留证，是为了下一跑若再红能直接读出是走查丢行/重复，还是期望又错。

**边界：** 入 = `AndroidScaleUi.collectTraversal`/`verifyTraversalWindow`/`multisetDifference`/`seamEntry` 与其常量、`AndroidScaleLongInstrumentedTest.traversalWalk` 的期望与证据键、`AndroidScaleOracle` 两处 KDoc（`group` 的等价性证明与 `displayRows` 的「不是窗口」说明，零行为改动）、`result.py` 的 `traversalWindowOrder` 校验、`tests/python/test_android_scale_result.py` 的夹具与口径探针、本条。出 = 不改产品代码、不改走查几何/步长/重叠合并/停住判定/安全上限、不改点击与等待的有界参数、不动任何段预算或 workflow、不回改 D-349 的历史记录。

**残留风险：** ①窗口依赖「覆盖范围内每个候选恰好渲染一行」——会话一的候选没有 subject 侧重复关系（重复对以较晚的一份为 subject），故前 12 页成立；若目标跨进会话二之后（每候选 1 + 伙伴数行），`50 × 页数` 的页缝模型会提前触发并以「prefix incomplete」响亮失败，而不是静默通过。②两份完整列表在 600 行时约百 KB 量级，只出现在失败轮。③`traversalSeamMismatch` 不参与通过判定（失败轮的 stage 本身已红），未加 reducer 校验。

**关联决定：** D-349（本条取代其页缝期望对象，其余机制保留）、D-217（重叠合并与停住判定的来源）、D-320（被确认行是首页首个可确认行，正是本条反例的来源）、D-350（段预算，本条不动）。

## D-352 traversal 改为 load-then-walk：分类组重排让「页缝之间的走查」结构性不成立

**状态：** 已批准（2026-11-18；rig 第二十四跑 `44144034199` 实测 + 用户裁决；**取代 D-351 的逐页缝机制，D-351 的窗口口径与精确多重集等式保留**）

**背景：** 第二十四跑（max `44144034199` @ `be83c03e0e881e6d4302afcee736e41252be7427`）：`prepare` 851.9s PASS、`chain` 869.5s PASS、`reopen` 相位 FAILED（instrumentation `Time: 193.627`，junit 记 `195.818`），`replay` / `final-reopen` 记 `NOT_RUN after earlier failure` —— 这两个相位连续第三跑零执行。失败点 = `java.lang.IllegalStateException: traversal window did not overlap`，抛在 `AndroidScaleUi.kt:1292`（D-217 滚动重叠纪律里的 `check(++retries <= 4)`），栈为 `collectTraversal` ← `traversalWalk`（`AndroidScaleLongInstrumentedTest.kt:1465`）← `reopenPhase`（`:1401`）← `maximumScalePhase`（`:151`）。

**D-351 的页缝本身通过了（实测）：** `logcat.txt` 里 `collect seam` 的匹配数为 **0**（无 `collect seam mismatch` 行）；最后一次收集扫描是 `collect scan scans=64 rows=6 collected=50 growth=1 stationaryCount=1 first=1972.44 CNY|类型 ordinary_ last=1971.99 CNY|类型 ordinary_` —— 首页 50 行整页覆盖，尾部正是 chain 确认的 ordinal-0 行。此后循环执行 `loadNextPage()`，`collect scan` 行再没有出现过。

**归因（代码层 + 现场）：** 装载新页会让**整个已装载切片**重排。`reduceAppendImportReviewPage` 把新页追加在已装载行之后（`P503Reducer.kt:2348` 的 `rows = view.rows + result.rows`）；`importCandidateClassGroups` 按 `IMPORT_CANDIDATE_CLASS_DISPLAY_ORDER`（`P503ImportReviewPresentation.kt:100-121`，`RESOLVED` 在末秩）过滤重排。于是首页渲染 = 49 行待确认 + 1 行 `已确认`（index 49）；装载第二页后 = 99 行待确认 + 同一行 `已确认`（index 99），而视口保持像素偏移 ⇒ 视口不再是 `collected` 尾部 `[…, 1972.48, 1971.99]` 的相邻窗口，任何 k 都不满足 `collected.tail(k) == window.head(k)`，四次后退重试全部落空。该机制在 11 道页边界上**同形复发**，所以重试预算或滚动比例的任何调整都治不了它——它不是参数问题。

**裁决（D-352）：** 把 `collectTraversal` 改成 **load-then-walk**：
1. **先装完、再走**：按 `targetRows / IMPORT_REVIEW_PAGE_ROWS - 1` 次 `loadNextPage()`（点「加载更多导入候选」+ 有界增长等待）一次装完 12 页，装载之间不读任何一行。`traversalPages`（= 12）与 `traversalPageClicks`（= 11）**不改名、不改值**，语义变为「装载的页数 / 装载发出的点击数」，`result.py` 的两条等式原样成立。
2. `seekBackToTop()` 回到顶部**一次**（装载把视口留在 600 行底部，故该调用带一个与前缀行数相称的步数上界；helper 的默认 40 步形状不变），随后在**静态列表**上用既有几何走一遍，收集 `targetRows` 行。
3. 走满后 `verifyTraversalWindow(collected, expectedWindow, targetRows, onSeamMismatch)` **无条件执行一次**。旧的后循环页缝条件（`collected.size == targetRows && traversalPages * IMPORT_REVIEW_PAGE_ROWS < targetRows`）在新形态下**恒假**（页已装完，`traversalPages` 已等于 `targetRows / 50`），该分支显式删除，代码注释写明它为什么是死分支而不是留着。
4. 删除循环顶部的页边界分支与递增的 `pageRows`；目标从第一步起就是 `targetRows`。
5. **每次装载打一行 logcat**：`collect page load pages=… click=… attempt=… revealSteps=… itemCount=before..after grew=… waitedMs=…`，把露出尝试次数与增长等待写成证据，让卡住的 affordance 从 logcat 就能判读，而不必再花一跑。
6. **不动**：0.12 走查步长、唯一连续重叠合并、停住判定、安全上限 `targetRows*4 + 200`、点击与等待的有界纪律、四类分开报告的失败、`traversalSeamMismatch` 载荷形状（两份完整列表 + 两个方向的多重集差 + 走查顺序列表）、`traversalWindowOrder = "candidate-id-prefix"`、`stage("traversal", 2400000)` 与 `result.py` 的 `limits["traversal"]`。

**写手实施偏差登记（两处，均为几何所迫，已写进常量注释）：** ①`PAGE_REVEAL_SCROLLS` 8 → **24**，露出步长 0.12 → **0.6**：D-349 的露出是「走查停在页底、affordance 就在下一行」，8 步足够；load-then-walk 的露出从切片顶部做起，要跨最多一整页（约 35-50 步 × 0.12），8 步必然失败。露出不读任何行，0.6 安全的理由**不是**「affordance 在末项」——它不在：`P503ImportReviewPresentation.kt:1484-1506` 在 `LoadMore` 之后还渲染 `BatchConfirmButton`、批量结果块与 unknown 核对项，且走查时评审视图带 `batchResult`——而是「每步之前都重查 `has(LOAD_MORE_AFFORDANCE)`，且单步 ~7 行小于 ~12 行视口」，任何一步都不可能把 affordance 整段带过视口而不被某次检查看到；真错过了也是 `check` 处带步数**响亮**失败，不静默。24 步 × 约 7 行 ≈ 3.5 页。②`seekBackToTop` 增一个可选 `maxSteps`（默认 40 不变），`collectTraversal` 的回顶调用按 `targetRows / 3 * 2` 给上界（0.25 手势 ≈ 3 行是既有读数），并在回顶之后**断言「刷新清单」可见**，让「回不到顶部」在当场以正确的成因失败。两处都只改「走到已知目标的有界预算」，不碰走查本身的任何几何。

**判据强度不变（明写）：** 仍是同一个 600 行窗口、仍是**精确多重集等式**（两个方向都查），只是从「12 道页缝各查一次」变成「末尾查一次」；载荷仍带两份完整列表与走查顺序列表，定位仍能从产物恢复。D-352 不改 D-351 的窗口对象（候选 id 前缀），也不改 D-349 的前缀口径。

**相位内代价（算术推算，非实测）：** 走查本体约 13 min（第二十四跑 50 行 / 64 扫、每扫 ~1.0s）；11 次露出按 0.6 步长约 7 步/页、每步 ~1.5s ⇒ 约 2 min；回顶 600 行按 0.25 手势约 200 步 ⇒ 约 4-5 min；相位内还含一次静止 oracle 读（D-350 实测 166s）。合计约 21-23 min，仍在 `stage("traversal", 2400000)` 的 40 min 内（约 1.7-1.9 倍余量）。

**实证边界：** 机制结论由第二十四跑产物（`logcat.txt` 的 seam 计数 0、最后一条 `collect scan`、`instrumentation-reopen.txt` 的栈帧）与产品代码直接读出；**新形态一次都没在真机跑过**，上面的时间账是算出来的。

**边界：** 入 = `AndroidScaleUi.collectTraversal`/`verifyTraversalWindow`/`loadNextPage`/`revealLoadMoreAffordance`/`seekBackToTop` 与其常量、`AndroidScaleLongInstrumentedTest.traversalWalk` 的注释与证据键说明、`ImportReviewPagingInstrumentedTest` 的两处注释（断言一字不动）、`result.py` 的 traversal 注释块、本条。出 = 不改产品代码（分类组重排是产品现行行为，本条只适配它）、不改 0.12 走查步长/重叠合并/停住判定/安全上限、不改 `traversalPages`/`traversalPageClicks` 的名字与取值、不改任何段预算或 workflow、不改 `traversalWindowOrder`、不回改 D-349/D-351 的历史记录。

**残留风险：** ①露出改 0.6 步长是**判断**：它依赖「每步重查 + 单步跨度小于容器高度」这条几何关系（已写进 `PAGE_REVEAL_SCROLLS` 的常量注释），不依赖 affordance 的列表位置——它并不在末项（`P503ImportReviewPresentation.kt:1484-1506`：`LoadMore` 之后还有 `BatchConfirmButton` 与批量结果块）。容器若变矮、或换成行更高的窄视口，单步可能跨过 affordance 的整段可见区，届时露出会在 `check` 处带步数**响亮**失败（不静默），再按实测读数重定步长。②`traversalPageClicks` 仍被 reducer 钉成恰好 11：一次 `PAGE_LOAD_ATTEMPTS` 重试就会把它变成 12 而整轮证据被拒——这是 D-349 既有行为，本条未改也未掩盖。③回顶 600 行是按「0.25 手势 ≈ 3 行」**推算**的：若实测每手势只走 1 行，400 步的回顶上界覆盖不了 600 行。该失配现在以**回顶断言**（回顶调用之后断言「刷新清单」可见）在当地响亮失败，报的是「回不到顶部」，而不是 20 分钟后以「traversal prefix incomplete」或多项集不等误报；慢回顶同时也会吃掉段预算，但先到的是这条断言。届时按实测行/手势数补上界，而不是先抬段预算。④（本批已修正，不再是残余）原先登记过 `ImportReviewPagingFixtureSupport.kt` 的 KDoc 仍写「在每个页边界点击下一页」；随后一轮把该文件并入可写清单，KDoc 已改为「先按整页装完、再走一遍」，整页大小的 harness 要求与理由保持不变。

**关联决定：** D-349（前缀口径与「加载更多」点击，本条沿用）、D-350（段预算，本条不动）、D-351（本条取代其逐页缝机制；窗口口径与精确多重集等式保留）、D-217（重叠合并与停住判定）、D-353（同批：把走查移出 reopen 相位）。

## D-353 traversal 拆成独立末相位：UI 走查失败不得再让两个写路径相位不可执行

**状态：** 已批准（2026-11-18；runs `44111466778` / `44127054663` / `44144034199` 三连跑实测 + 用户裁决）

**背景：** 五个相位长期是 `prepare, chain, reopen, replay, final-reopen`（`tools/python/android_scale/result.py:11` 的 `PHASES`；`tools/python/android_scale/runner.py` 的 `PHASE_BUDGETS`），而走查阶段跑在 `reopen` 相位**内部**（`AndroidScaleLongInstrumentedTest.reopenPhase` 的 `stage("traversal", 2400000)`）。它夹在 `reopen` 与 `replay` 之间，于是任何走查失败都让 `same_request_replay` 与 `final_reopen` 不可执行：第二十一跑（`44111466778`）、第二十三跑（`44127054663`）、第二十四跑（`44144034199`）三连跑里，这两个相位一次都没执行过（`junit.xml` 记 `NOT_RUN after earlier failure`）。

**裁决：**
1. 相位表改为 `prepare, chain, reopen, replay, final-reopen, traversal`：`PHASES` 增加 `"traversal"` 并置于末位；`PHASE_BUDGETS` 增加 `"traversal": 3000`。3000s 的依据是它必须**大于**测试侧 `stage("traversal", 2400000)` 的上界，多出的 600s 覆盖 instrumentation 启动与相位自身的证据落盘——与既有「相上界 > 段上界」的形状一致；它不是第二个走查预算，也不改任何段字面量。
2. 测试侧 `when (phase)` 加 `"traversal" -> traversalPhase()`；`reopenPhase` 只留 `stage("reopen", 1800000) { reopen() }`。
3. `traversalPhase()` 自己取一次静止点：宿主在本相位前已 force-stop，故直接**复用** `reopen()`（不复制它的断言）读快照并 `ui.launch()`，随后 `traversalWalk(snapshot)`，再跑既有的 `reopenTail(snapshot)` 做状态沉默复验。`reopen()` 是普通函数、不注册 stage，本相位只注册 `"traversal"`，因此「stage must not be retried」守卫仍不会触发。
4. `STAGES` 顺序随之改为 `…, reopen, same_request_replay, final_reopen, traversal`：校验器按声明序检查 `startedMs` 单调，顺序不改则每条诚实时间线都会被拒。
5. **手写死字面量一并归零**：`result.py` 的 junit 聚合断言由 `"5"` 改为按 `str(len(PHASES))` 派生（driver 每相位写一条用例，聚合数本应派生）；`tests/python/test_android_scale_result.py` 的 `tests="5"`、`"6"`、`"4"` 同样改为按 `PHASES` 派生；`test_prepare_chain_share_global_budget_and_short_phases_have_caps` 的 `PHASES[3:]` 改为显式相位名并新增 `traversal == 3000 > 2400` 的绑定断言；`test_traversal_is_a_sibling_stage_immediately_after_reopen` 改为 `test_traversal_is_the_last_stage_after_final_reopen`（含 `PHASES` 与 `STAGES` 结构断言），round-21 时间线用例改为「写路径两相位在前、走查在末」。
6. **顺序理由**：走查是六个相位里**最不承重**的一个——核心验收计划 RL-01..06 本就不含规模 UI 遍历（D-349 已登记），且它**不写状态**（`reopenTail` 的 `reopened == snapshot` 断言证明）；而 `same_request_replay`（幂等 replay，写路径验收）与 `final_reopen`（在全新快照上重跑全套账务断言）属写路径，不能成为 UI 走查的人质。「长期挂着不收口」的直接修补。

**已知代价（判读）：** 各相位上界之和（reopen 18000 + replay 480 + final-reopen 480 + traversal 3000）大于 driver 自身的 19800s 全局预算，因此靠后的相位仍可能被全局截止时间切掉；`reopen` 的 18000s 封套在本条之后只包住它自己一个 1800s 段，本条按「不抬不砍既有上界」保持原值——若下一跑出现 reopen 吃掉全局预算把后续相位饿死，那是下一次收紧的对象。

**边界：** 入 = `result.py` 的 `PHASES`/`STAGES`/`limits` 注释/junit 聚合断言、`runner.py` 的 `PHASE_BUDGETS` 与注释、`tests/python/test_android_scale_result.py` 的相位夹具/结构断言/预算断言/junit 派生断言、`AndroidScaleLongInstrumentedTest` 的 `when` 分派/`reopenPhase`/新增 `traversalPhase`/相关 KDoc、本条。出 = 不改任何段字面量（reopen 1800000、traversal 2400000 原值）、不改 `mode_limit`/外层 deadline/step 与 job 超时、不改 workflow（`android-scale.yml` 只调 driver 入口，不枚举相位）、不改产品代码、不改 `tools/ci/android-scale-run.py` 与 `tools/ci/android-scale-validate.py`（两者不含相位字面量，已核）。

**残留风险：** ①`docs/specs/archive/2026-11-13-maxrig-firstpage-target-design.md:123` 的 V-3 判据仍冻结五相位 `phases` 与 `STAGES` 集合——这是**有意保留**（历史设计快照，按 D-348/D-350 同处置、不回改），不是本批残余。`docs/CONTRIBUTING.md` 的相位与预算表述在本批已全部改为当前值（`:184` 段落按六相位与真实数字重写，`:178` 六相位、`:186` 19,800 秒、`:163` 六相位机器），该文件不再有登记在案的陈旧相位数或预算数。②（**独立评审发现**；**本批造成的收窄**，不是既有漏洞）旧形态里 reopen 阶段的静止快照由 traversal stage 的 `reopenTail` 复读印证——`reopened == snapshot` 当时就住在该 stage 内（D-217 round 21 的记录，见 `DECISIONS.md:4456`）。D-353 让 `traversalPhase` 在自身相位内取快照，于是 `reopenTail` 证明的是**本相位自己的重启 + 走查**；reopen 相位的 `ui.launch()` 不再有任何复读替它担保沉默。仍然成立、且是承重部分的是**走查**的沉默证明（含 11 次「加载更多」点击）：该快照先于本相位的走查，尾部复读在其后。暴露面很窄——一次性的启动期非数据写入；任何账本内容写入都会在下一相位的 fixture/计数断言里失败。收口条件二选一：在 `reopenPhase` 末尾补一次 snapshot-only 复读，或明文裁决「下一相位的断言已足够」。③新形态首次执行：`traversal` 相位是否在 3000s 内完成、`same_request_replay`/`final_reopen` 是否首次 PASS，都要等 run 25 的读数。

**关联决定：** D-349（走查是 harness 自加要求，故可退到末位）、D-350（段预算，本条不抬不砍）、D-351（页缝窗口口径）、D-352（同批：load-then-walk，本条的相位内代价按它的新形状算）、D-217（round 21 曾把走查做成 reopen 相内的兄弟 stage，本条再向前一步把它移出该相）。

## D-354 回顶手势在评审列表上未经证明：给 seekBackToTop 加 stride 参数与语义回退

**状态：** 已批准（2026-11-18；PR #399 的 `Android instrumented shard 2` 设备门禁两次失败 + 用户裁决）

**背景：** PR #399 的设备门禁在 150 行 / 3 页的分页用例上失败，且**失败两次**（job 自身的 retry），因此是确定性的：`java.lang.IllegalStateException: traversal top return failed: 「刷新清单」 not visible after the return-trip seek (pages=3 maxSteps=100)`，抛在 `AndroidScaleUi.kt:1285`，调用点 `ImportReviewPagingInstrumentedTest.kt:126`。该跑 `ULScaleWalk` 的全文只有五行：

1. `seekReturn marker=true steps=1 stationary=false`（首次回顶，本来就在顶部）
2. `collect seekDone markerVisible=true pendingVisible=true rows=2`
3. `collect page load pages=2 click=1 attempt=1 revealSteps=12 itemCount=63..113 grew=true waitedMs=30052`
4. `collect page load pages=3 click=2 attempt=1 revealSteps=17 itemCount=113..163 grew=true waitedMs=30278`
5. `seekReturn marker=false steps=8 stationary=true`（回顶那一段）

**这条失败证明的是 D-352 那条回顶断言的用处**（D-353 同批的 Fix 2）：没有它，同样的短回顶会在 20 分钟后以「traversal prefix incomplete」或多项集不等报错，把「回不到顶部」误报成「走查丢行」。

**归因（实测与判断分开）：**
- **实测（读自该跑 logcat 摘录）**：**向前**的 0.6 手势在这个列表上确实移动内容——露出把整整一页跨过去只用了 12 与 17 步，两次装载都 `grew=true`（`itemCount` 63→113→163，增长等待各约 30 s），所以点击路径与「0.6 步长在这个列表上有效」都被证明。**向后**的 0.25 手势连续 8 个样本可见文本一字未变，循环在 8 停住而不是 100（`maxSteps` 从来不是约束）。
- **排除**：陈旧无障碍缓存。停住分支每样本都 `resetAutomationCache()` 并做三次带间隔的 `has(marker)` 探测，而 `has()` 在 miss 时会走一次绕过缓存的 root 重读；这套机制在 D-204/D-208 里就是为陈旧树准备的，8 次都不动说明视口真的没离开底部。
- **判断（未证明）**：**向下拖拽在这个列表上无效**，成因归到平台/Compose 对该内容的处理，本条**不做**进一步归因。可确定的是：0.25 这个向后步长**从未被证明过**——它历史上的调用点只有「本来就在顶部、第 1 步就返回」的路径与链中的详情屏。

**裁决（三处，全在 `seekBackToTop` 与它唯一的回顶调用）：**
1. **步长参数化**：`seekBackToTop(marker, maxSteps, stride)`，`stride` 默认 `0.25f`（其余调用点一字不改），`collectTraversal` 的回顶调用传 `0.6f`——即露出在同一屏幕同一列表上已经证明的那个步长。
2. **语义回退**：循环里若一次向后手势之后可见文本没有任何变化，就先对滚动容器下一次 `ACTION_SCROLL_BACKWARD`（D-344 在 force-stop 重启后证明可用、`scroll()` 在注入被拒时也在用的同一通道），计入 `scrollActionFallbacks`，**然后**才判定该样本是否为「停住」。这样无效手势降级为**一页大小**的语义步，而不是假的停住判决。
3. **回顶逐样本日志**：每步一行，带 `step=`、`moved=`（本次样本是否变化）、`semantic=`（是否用了语义动作）、`stride=`，以及截断到 `SEEK_TRACE_CHARS` 的前后文本头部；末次失败只有 8 行且一行都无法判读，不许再出现。

**为什么这个修法对两种读法都成立：** 若机制是「手势无效」，语义动作绕过手势、直接让容器自己滚动；若机制是「手势有效但变化检测看不到」（本条已用缓存重置与 root 重读排除，但不是逻辑上不可能），语义动作同样推进整整一页，回顶仍会终止。两种读法下修法都不依赖成因判断，只依赖「容器自己的动作通道可用」——这条已有 D-344 的前向实证。

**步数上界的算术（重推，不是继承）：** 该列表唯一测得的 0.6 步长速率就在露出的 12 与 17 步里——跨 50 行一页 ⇒ 约 4.2 与约 3 行/手势（多出来的步数是客户端树 ~5 样本滞后在循环内被付掉），取较小者 **3 行/手势** 作下限；回顶同样吃这份滞后，故上界 = 2 ×（`targetRows` / 3）：600 行 → **400 步**，分页用例 150 行 → **100 步**（与失败那跑的取值相同，但依据从「0.25 手势 ≈ 3 行」改为本条实测）。语义回退不会更慢：一次 `ACTION_SCROLL_BACKWARD` 覆盖约一个视口（≈12 行）≥ 3 行，因此不可能需要更多步。

**不动：** 8 样本停住判决、走查本身的几何（0.12 步长、唯一连续重叠合并、安全上限）、回顶之后的那条断言、reducer 的校验、任何段预算、任何测试断言。

**判据强度不变：** 回顶仍以「端到端可见 `刷新清单`」判定成功，失败仍在该处响亮报出；本条只换步长、加一条失效通道与逐样本证据，不放松任何判据。

**实证边界：** 「回顶失败」与「向前 0.6 有效」是实测（设备门禁日志）；「手持无效而非检测失明」是**判断**；`ACTION_SCROLL_BACKWARD` 在**向后**方向属同一平台动作、**未在该列表上实测**——下一次分页用例（或 run 25 的走查相位）会在逐样本日志里直接给出 `semantic=`/`moved=` 的读数。**这条缺陷由分页用例在任何 rig 跑之前抓到**，没有浪费一跑 maximum。

**边界：** 入 = `AndroidScaleUi.seekBackToTop`（新 `stride` 参数、语义回退、逐样本日志）、新增私有 `scrollByAccessibilityAction`/`visibleTextFingerprint`、`SEEK_TOP_ROWS_PER_SCROLL` 与新增 `SEEK_TRACE_CHARS` 的注释、`scrollActionFallbacks` 的 KDoc、`collectTraversal` 回顶调用处、本条。出 = 不改走查几何与任何常量的取值（`SEEK_TOP_ROWS_PER_SCROLL` 仍是 3，改写的是依据）、不改 8 样本停住判决、不改回顶断言、不改分页用例的任何断言与代码、不改 reducer/段预算/workflow、不回改 D-217/D-344/D-352 的历史记录。

**残留风险：** ①向后的语义动作仍未在设备上实测：若它也无效，回顶会在 8 个 `semantic=true moved=false` 样本后由断言响亮失败，日志足以直接判读，不需要再猜。②rig 侧 `traversalScrollFallbacks` 的注释（`AndroidScaleLongInstrumentedTest.kt` 内）仍只写「注入被拒」，而该计数现在也含回顶的无效手势回退；本轮文件边界只到 `AndroidScaleUi.kt`，该注释留给下一轮一并改。③回顶在「手势永久无效」时每步要付一次手势 + 一次动作 + 两次树读，600 行约 50 个语义步（≈3-4 min），仍在 2400 s 段预算内。

**关联决定：** D-344（无障碍滚动动作通道，本条复用其前向实证）、D-352（回顶与那条断言，本条修的就是它）、D-353（走查独立成末相位，本条不动）、D-217（8 样本停住判决与树滞后）、D-204/D-208（陈旧缓存重置，本条据此排除缓存读法）。

## D-355 回顶的「停住」判决一直是陈旧帧读出来的：改为有界轮询取样本

**状态：** 已批准（2026-11-18；PR #399 的 `Android instrumented shard 2` 在 `bdecbdd4` 上再次失败，八行逐样本日志直接给出机制 + 用户裁决；**取代 D-354「向后手势无效」的归因，D-354 的三处修法与判据全部保留**）

**背景：** `bdecbdd4` 上同一分页用例（150 行 / 3 页）第二次失败：`traversal top return failed: 「刷新清单」 not visible after the return-trip seek (pages=3 maxSteps=100)`。八行逐样本日志全文如下（`before=` 已截断）：

```
step=1 moved=false semantic=true stride=0.6 before=…100.94 CNY… after=…100.94 CNY…
step=2 moved=false semantic=true stride=0.6 before=…100.83 CNY… after=…100.83 CNY…
step=3 moved=false semantic=true stride=0.6 before=…(mid-row)…   after=…(same)…
step=4 moved=false semantic=true stride=0.6 before=…100.62 CNY… after=…100.62 CNY…
step=5 moved=false semantic=true stride=0.6 before=…100.51 CNY… after=…100.51 CNY…
step=6 moved=false semantic=true stride=0.6 before=…100.40 CNY… after=…100.40 CNY…
step=7 moved=false semantic=true stride=0.6 before=…(mid-row)…   after=…(same)…
step=8 moved=false semantic=true stride=0.6 before=…100.19 CNY… after=…100.19 CNY…
seekReturn marker=false steps=8 stationary=true
```

**读数（实测，逐行可核）：** 分页夹具相邻行金额相差 0.01 CNY，`before=` 列沿步下降 100.94 → 100.83 → 100.62 → 100.51 → 100.40 → 100.19，即**每步约 11 行**；八步共约 88 行，而这次回顶需要约 100 行 —— 循环宣布「停住」时离标题栏还差 **约 12 行**。所以 `moved=false` 是**读数假象**，不是静止证据。

**机制（两处，均已定因）：**
1. **跨帧陈旧**：`scroll()` 以 `settle()` 收尾，而 `settle()` 的稳定判据是「连续两次 text+bounds 完全相同」——两次**同样陈旧**的读就能满足它。于是 `before == after` 在每一步都成立，尽管视口真的在动。这正是 D-217 round 15 记录的客户端树滞后，只是那次把它当成「停住」而非「读早了」。
2. **停住计数无运动门槛**：`stationaryCount` 因此每步自增，第 8 步无条件退出——与视口是否移动无关。这**是 D-217 遗留的潜在缺陷，不是 D-354 引入的**：该循环一直拿 `current` 与紧随其后重读的 `after` 比，而 D-354 删掉的 `previous` 变量正是早期跨步比较设计的遗留（赋值后从未被读，属死存储）。详情屏上标记通常在 8 步之前就出现，所以这个缺陷从未显形。

**这条也把判据本身的口径钉住了：** 8 样本停住判决**从来不是运动证明**，只是「两条通道两次都没动」的测试；而 100 行的回顶配 100 步的上界本身就贴边。**真正的修法是取样，不是加大上界**——`maxSteps` 在两次失败里都没有成为约束（都在第 8 步退出）。

**裁决：**
1. **有界轮询取样本**：新增 `awaitFingerprintChange(before)` —— 在 `SEEK_MOVE_TIMEOUT_MS`（1500 ms，≈ D-217 记录的 ~5 个滞后样本 × `SEEK_MOVE_POLL_MS` 200 ms）内反复「重置客户端缓存 → 睡一 poll → 重读指纹」，一旦与 `before` 不同即返回 true。重置正是失败跑里"下一步的样本是新鲜的"的原因（停住分支每步都做同一件事）。
2. **循环形状**：`scroll(0.6)` → `gestureMoved = awaitFingerprintChange(current)` → 若未动则一次语义动作 → `semanticMoved = awaitFingerprintChange(current)` → `moved = 两者之一` → 只有**两条通道都没动**才 `stationaryCount++`。
3. **日志**：每步一行，`moved=`、`afterGesture=`、`semantic=`、`stride=`、`before=`/`after=`（截断），让下一跑直接量出两条通道各自的贡献，而不是再猜。
4. **不动**：8 样本判决、回顶之后的那条断言、0.6 步长、400/100 上界、走查几何、reducer 校验、任何测试断言。语义动作保留——一行代价，覆盖「轮询也抓不到变化」的那一支。
5. **`previous` 不重建（明写）**：D-354 删它是因死存储；本条也不需要它，因为轮询的 `before` 就是上一轮落定后的**新鲜**跨步样本。把变量加回来会引入第三个运动判据，并与陈旧比较的老陷阱重合。

**推断（标明为推断）：** 每步约 11 行 ≈ 一次 0.6 手势对着约 18 行的视口，而不是一次视口大小的语义步（≈18 行），所以动作来自**手势**、语义动作为零贡献——D-354「向后手势无效」的归因据此被取代。**向后的语义动作是否真的会滚动仍未证明**（它可能返回 true 而什么都没做）；下一次分页用例的 `afterGesture=`/`semantic=` 两列会分别给出读数。

**判据强度不变：** 回顶仍以「端到端可见 `刷新清单`」判定成功，失败仍在该处响亮报出；本条只把「动没动」的取样做对，不放松任何判据。

**实证边界：** 八行日志与 `before=` 列的递减是设备门禁的实测摘录（PR #399 shard 2；本机未留存该 run 工件，未做二次核读）；「陈旧帧导致 `moved=false`」由 `settle()` 的判据与死变量 `previous` 两条代码事实支持，属**定因**；1500 ms 预算由 5 个滞后样本 × 200 ms 推出，**未在该循环上实测**。

**边界：** 入 = `AndroidScaleUi.seekBackToTop` 的取样与计数分支、新增私有 `awaitFingerprintChange`、新增 `SEEK_MOVE_TIMEOUT_MS`/`SEEK_MOVE_POLL_MS`、`visibleTextFingerprint` 的单行表达式体（ktlint `First line of body expression fits on same line as function signature`，该文件 `max_line_length=off` 且既有表达式体都是单行）、相关 KDoc、本条。出 = 不改 8 样本判决/回顶断言/步长/上界取值、不改走查几何、不改 reducer、段预算与 workflow、不改任何测试、不回改 D-217/D-344/D-352/D-354 的历史记录（D-354 的归因由本条的状态行取代，机制与判据保留）。

**残留风险：** ①向后语义动作仍是未测通道（可能纯属负担）；按裁决保留，因为它只在轮询也抓不到变化时才跑，且只花一行。②真静止时的代价：8 个样本 × 每个通道 1.5 s 轮询 ≈ 12 s 才下停住判决——相对 2400 s 段预算可忽略。③D-354 残留 ②（rig 侧 `traversalScrollFallbacks` 注释仍只写「注入被拒」）仍未处理，留给下一轮。

**关联决定：** D-354（本条取代其归因，三处修法与判据保留）、D-217（8 样本判决与客户端树滞后；本条指出该判决从来不是运动证明）、D-344（无障碍动作通道）、D-352（回顶与那条断言）、D-353（走查独立成末相位）、D-204/D-208（缓存重置机制，本条把它用作取样手段）。

## D-356 rig 首次全链通过：六相位一次跑通，D-352/D-354/D-355 的留白由实测收口

**状态：** 已批准（2026-11-18；run `44166358259` @ `76862d1b` 实测；**纯记录条目，不改任何代码、测试或预算**）

**实证（run `44166358259` @ `76862d1b`；该树与本分支末梢 `c8af957f` 在 `android-app/src/androidTest`、`tools/python`、`tools/ci`、`tests/python` 上 `git diff --stat` 为空，即跑的就是 #399 落地树）：**
- `host.json`：`status: PASS`、`mode: maximum`、`timed_out: false`、`crash_detected: false`、`elapsed_seconds: 4049.785577946`、`execution_budget_seconds: 19800.0`、`outer_remaining_seconds_at_start: 20301.1967`、`logcat_gaps: []`，`phases` = `prepare, chain, reopen, replay, final-reopen, traversal`（D-353 的顺序）。
- `junit.xml`：`tests="6" failures="0" errors="0" skipped="0"`；`prepare` 855.702 s、`chain` 987.469 s、`reopen` 108.710 s、`replay` 182.848 s、`final-reopen` 172.633 s、`traversal` 1654.353 s。**`same_request_replay` 与 `final_reopen` 首次执行并 PASS**（D-353 的全部目的）。
- `device.json` 的 traversal 块：`observedCandidates=600`、`traversalRowsCollected=600`、`traversalPages=12`、`traversalPageClicks=11`、`traversalDeepRowPages=1220`、`traversalScope=bounded-contiguous-prefix`、`traversalWindowOrder=candidate-id-prefix`、`uiIdentityScope=projected-class-groups-query-order`、**`traversalScrollFallbacks=0`**；`finalCandidates=61000`、`formalTransactions=1`、`balancedPostings=2`。
- 11 条 `collect page load`：每条 `attempt=1 revealSteps=14`、`itemCount` 逐次 +50（`64..114` … `564..614`）、`grew=true`、`waitedMs` 30,146–30,295。
- 回顶：**135 步，逐条 `moved=true afterGesture=true semantic=false stride=0.6`**，`semantic=true` 计数 **0**；以 `seekReturn marker=true steps=136` 结束（命中标记，而非停住退出）。
- 走查：**788 次扫描**取满 600 行；最后一条 `collect scan scans=788 rows=6 collected=600 growth=1 stationaryCount=0 first=1977.94 CNY|类型 ordinary_ last=1971.99 CNY|类型 ordinary_`（尾部正是 chain 确认的 ordinal-0 行，与分类组主序一致）。`collect seam` 计数 0。

**本条收口的四项（逐条对着旧条目）：**
1. **D-352「相位内代价（算术推算，非实测）」**：该条估「合计约 21-23 min」，实测 traversal **stage 1652.0 s = 27.5 min**（junit 相位 1654.353 s = 27.6 min）。差值可逐项对上：走查估 13 min → 实测 786.5 s（13.1 min，准）；露出估 ~2 min → 实测 ≈175.7 s（2.9 min）；回顶估 ~4-5 min → 实测 176.1 s（2.9 min，估高）；静止 oracle 读估 166 s → 与本相其余 181.6 s 同量级。**唯一漏项是每次装载的 ~30 s 增长等待**：11 × 30.2 s = 332.1 s = 5.5 min；把它补进去 22.3 + 5.5 ≈ 27.8 min，与实测 27.6 min 吻合。所以那次估算的偏差是**可归因的遗漏**，不是无源误差。
2. **D-352 残留 ③（400 步回顶上界）**：实测用 **135 步**，余量 400/135 = **2.96×**，上界保持不动。
3. **D-354「向后语义动作未测、向后手势无效」**：135 步全部由**手势**移动（`afterGesture=true`）、语义回退 **0 次**触发 ⇒ 语义通道从未被用到；而「向后手势无效」的归因被实测**推翻**——真正的成因是 D-355 修掉的陈旧帧比较。D-354 正文不回改，本条以状态行取代其归因（与 D-355 的处置一致）。
4. **D-355 的 1500 ms 轮询预算**：135 步全部在预算内检出变化。每步总耗时 176.1/135 = **1.30 s**（含手势 + `settle` + 轮询）；若轮询吃满 1.5 s 预算，单步就不可能只有 1.30 s，故每次都在预算内提前返回，预算足够。

**新的成本画像（可复用部分，全部为本机对 `logcat.txt` 时间戳的实测切分；traversal stage = 1652.0 s）：**
- **11 次装载 = 507.8 s**（04:53:59.7 seekDone → 05:02:27.5 最后一条 load 行）。其中增长等待 332.1 s（**20.1%**），露出 154 步 ≈ 175.7 s（≈1.14 s/步，14 步/页）。**装载是走查之外最大的单项成本。**
- **回顶 = 176.1 s**（05:02:28.7 → 05:05:24.9，135 步 ≈ 1.30 s/步 = **10.7%**）。
- **走查 = 786.5 s**（05:05:25.8 → 05:18:32.3，788 扫 ≈ 1.00 s/扫，600/788 = **0.76 行/扫**；占 **47.6%**）。
- **其余 181.6 s**：静止 oracle 读 + 重启 + 抽屉导航 + 顶部 seek + 尾部 `reopenTail`（11.0%）。四项相加 = 1652.0 s，与 stage 自报值一致。
- **余量**：段上界 2400 s / 1652.0 s = **1.45×**；driver 全局 19800 s / 4049.786 s = **4.89×**。

**同时读到的判据侧事实：** `collect loaded markerVisible=true pages=12 rows=600 clicks=11`（D-352 的回顶断言在真列表上通过）；`traversalScrollFallbacks=0`（全程没有任何滚动由无障碍动作代劳）；`traversalPages=12`/`traversalPageClicks=11` 两个 D-349 校验值首次在通过轮上给出；全程唯一一次 `stationary=true` 出口属于导入流程里一次默认步长（0.25）的调用（04:34:34–04:34:59，SAF 选择器界面，该调用点自己的 D-217 注释已写明它是 `no-op-at-top`），**回顶从未误判停住**。

**实测 vs 判读：** 以上数字逐条读自 `host.json`/`junit.xml`/`device.json`/`logcat.txt`（49 MB 全量，`Select-String` 计数去重：`collect page load` 11 条唯一、`seekReturn step=` 143 条唯一含 135 条 0.6 步长、`collect scan` 788 条唯一）。「D-354 的归因被推翻」是实测的直接结论（135/135 由手势移动、语义回退 0 次），不是推断；「装载增长等待是最大非走查成本」是实测占比；「1500 ms 预算足够」由单步总耗时 1.30 s 反推，属**判读**（每步没有单独打印轮询耗时）。

**新增残余（本轮首次可见，均不由本批引入）：**
1. **`same_request_replay` 实测 179,995 ms，卡在 reducer 对未列名阶段的 180,000 ms 默认上界之内——余量 5 ms**。下一跑即使代码不变也可能在这里变红；建议另立决定给 `replay`/`final_reopen` 显式段上界（本轮只记录，**不改预算**）。
2. `final_reopen` 实测 168.9 s 对同一 180 s 默认 ⇒ 余量 11.1 s（1.07×），与第 1 条同源，应同批处理。
3. 11 次装载的 ≈30 s 增长等待 = 332.1 s（相位的 20.1%）；若前缀将来扩大，这是首先该动的成本项——**现在不动**，它已通过。
4. `traversalDeepRowPages=1220` 仍是「61k 深行候选可达性」这条产品开放项下面的记录值；「有界前缀要不要变成整表走查」仍停在 D-349 的裁决处（核心验收计划仍不含规模 UI 遍历）。

**边界：** 入 = 本条。出 = 不改任何代码/测试/段预算/workflow；不回改 D-352/D-354/D-355 的正文（归因由本条状态行取代）。

**关联决定：** D-349（有界前缀口径与 12 页/11 次点击的取值）、D-350（段预算 1800/2400 s，本条给出实测余量）、D-351（候选 id 前缀窗口，本轮单一末端等式通过）、D-352（load-then-walk 与回顶断言，本条收口其代价估算与上界余量）、D-353（走查独立成末相位，本轮 replay/final-reopen 首次执行即其目的）、D-354（stride 与语义回退，本条取代其归因）、D-355（有界轮询，本条确认其预算足够）、D-348（索引使 reopen 降到 104.5 s）、D-217（走查几何与树滞后，本轮 788 扫/0.76 行/扫的基线）。

## D-357 两条写路径段拿到了显式上界，并给它们的耗时做分段归因

**状态：** 已批准（2026-11-18；run `44166358259` 的段表实测 + 用户裁决；与 D-350 同类、低一层的「从未被执行过的上界」）

**背景：** D-356 记录的段表里，两条写路径段首次执行，读数分别是 `same_request_replay` **179,995 ms**、`final_reopen` **168,925 ms**。两者都没有在 `result.py` 的 `limits` 里列名，因此走的是该字典给所有未列名阶段的默认值 `limits.get(stage, 180000)` —— 余量 **5 ms** 与 **11,075 ms**；测试侧同一把刀的另一面是 `stage(name, limitMs = 180000, action)` 的默认值（`AndroidScaleLongInstrumentedTest.kt:181`），即两条段在设备侧的 `tick()` 上界也是 180,000 ms。两条段在此之前的执行次数是 **0**（D-353 就是为了让它们能被执行），所以这个数字从来不是一条决定，而是 D-217 时代「所有段共用一个默认」的遗留：**与 D-350 同类的缺陷，只是低一层** —— 那条修的是被坏读路抬高的显式字面量，这条修的是从未被检验过的默认值。5 ms 的余量不是预算，是抛硬币抛赢了。

**裁决：**
1. **两侧同数：360,000 ms**。`result.py` 的 `limits` 增加 `"same_request_replay": 360000, "final_reopen": 360000`；测试侧改为 `stage("same_request_replay", 360000)`、`stage("final_reopen", 360000)`。依据：2× 实测最坏（179,995 / 168,925），与 D-349 的 2.8× 同一量级、远低于 D-350 的 11× —— 真回归仍然会在这里红，只是晚 180 s 红，而不是靠运气绿。
2. **超界探针**：`tests/python/test_android_scale_result.py` 的越界循环增加 `("same_request_replay", 360000)` 与 `("final_reopen", 360000)`，各以 360,001 ms 断言被该段自己的上限拒绝（探针先把其后各段 `startedMs` 推到该段结束之后，仍是「由该段自己的上限拒」）。
3. **分段归因（不改行为、不改断言）**：`replay` 段新增**七**个 `segment(...)` 计时（`replay.snapshotBefore`、`replay.savedQuery`、`replay.openGraph`、`replay.execute`、`replay.closeGraph`、`replay.snapshotAfter`、`replay.assertEconomics`），`final_reopen` 段两段（`final_reopen.snapshot`、`final_reopen.tail`）。每段一行 `Log.i`，走既有的 `ULStartup` 标签（D-328 的探针先例：失败轮的既有 grep 直接覆盖），形如 `scale.segment name=replay.snapshotBefore ms=…`，在 `finally` 里落盘，失败段也有读数。`stage()` 的 `elapsedMs` 只有一个数，无法区分「180 s 的活」与「180 s 的等待」—— 这正是本条要补的那一层。

**归因（现状，实测 + 判断分开写）：**
- **实测（本轮 `oracle.readPath` 轨迹）**：61k 行全量快照的查询段 **13.7–15.2 s**（`begin`→`queried`：04:44:55→04:45:11、04:49:41→04:49:55、04:52:38→04:52:52），比对段 0.4 s；51k 那一轮是 8.3 s。这是 D-348 的索引之后的价格，不是慢路径。
- **判断（结构）**：`replay()` 自己就要 **三次**全量快照（`before`、回读、`assertEconomics` 内部再一次）＋一次回执查询＋`openGraph` ＋用例 `execute` ＋`assertFixture`（它对 150k 关系另有一次读事务）＋两份 61k 列表的逐行相等比较。按每次 ~14 s 计，仅快照约 45 s；剩下约一半耗时**当前无法归因**，正是分段日志要回答的问题。
- **领先嫌疑（点名，不下结论）**：`AndroidScaleOracleRetry` 的重试栈——`LOCK_RETRY_MAX_ATTEMPTS = 12`、每次尝试 `PRAGMA busy_timeout=60000`（D-212）、退避 `min(1000<<(n-1), 5000)`（12 次合计约 52 s），以及 D-211 的日志静默门（`JOURNAL_WAIT_BUDGET_MS = 300000`、`JOURNAL_WAIT_POLL_MS = 1000`，连续 2 次空才放行）。**两次 60 s 的忙等 + 退避 + 一次 ~2 s 的门 ≈ 125 s**，落在观测区间内且不会失败——所以「179,995 ms 里有一部分是锁等待」在算术上完全可能。反过来也有一条**反对**它的证据：两条段在宿主 force-stop 之后执行，应用没有活写者，争用本应为零。
- **同时点出一个不自洽**：日志门预算 300 s **大于**该段此前的 180 s 上界。若门真的跑满，段会以「scale deadline exceeded」这条**deadline 超时**死掉，而不是报锁——诊断会被错误标注。本条的 360 s 顺带让 300 s 的门第一次装得进它所在的段（300 < 360）；但若分段日志证实确实发生了重试，正确的后续是**用段的剩余预算去夹门**（或让 oracle 把重试尝试写进日志），而不是继续抬段上界。

**为什么是 2× 而不是「再加一大截」：** 这条缺陷的本质是「上界从未经过决定」，不是「上界太小」。2× 保留「真回归会红」的判别力；把它抬到 D-350 那种 11× 会把一次真实的耗时回归吸收成绿灯。若分段日志显示耗时集中在一个非重试的固定段上，那时应修那个段而不是再抬上界。

**相位与段的层次（改后仍自洽，已核）：** `PHASE_BUDGETS` 的 `replay` / `final-reopen` 各 **480 s**，新段上界 **360 s** ⇒ 480 > 360 仍成立，且 480 − 360 = 120 s 留给 instrumentation 启动与相位收尾；driver 的相位截止仍是外层硬界，`result.py` 的 21,600 s 证据上限、`mode_limit` 19,800 s 与 workflow 外层 20,400 s 全不动。`stage()` 的 `phaseDeadline = min(全局截止, started + 360000)` 与 reducer 的 `elapsedMs <= 360000` 现在同数，两侧不会再出现「设备侧还允许、证据侧已拒绝」的错位。

**实测 vs 判读：** 两个段值、两条默认值、2× 比例、`readPath` 的 13.7–15.2 s、重试常量与 300 s 门预算都是**读出来的**（`device.json`、`result.py`、`AndroidScaleLongInstrumentedTest.kt:181`、`AndroidScaleOracleRetry.kt:35/42/62/69/85`）；「180 s 里有锁等待」是**算术上可能、尚未证明**；「剩下的约一半耗时在哪」**未知**，由下一跑的分段日志回答。

**边界：** 入 = `result.py` 的 `limits` 两条目与注释、`AndroidScaleLongInstrumentedTest` 的两处 `stage(...)` 字面量、新增私有 `segment` 助手与 `replay`/`finalReopen` 的分段计时、`tests/python/test_android_scale_result.py` 的两条越界探针、本条。出 = 不改任何其他段字面量、不改 `PHASE_BUDGETS`、不改走查/相位顺序/reducer 其他判据、不改 `AndroidScaleOracleRetry` 的任何预算（300 s 门只记录不自改）、不改产品代码、不回改 D-217/D-344/D-348/D-350/D-353/D-356 的历史记录。

**残留风险：** ①`179,995 ms` 的成因仍未定：下一跑 `scale.segment` 的九行（replay 七 + final_reopen 两）会把它切开，若某一段独占大头，则那条段就是下一次决定的对象。②若证明是重试栈，则日志门的 300 s 预算必须按段预算夹紧——它是唯一一个「预算大于所属段上界」的等待。③360 s 只是把抛硬币变成有余量的判断，不解释耗时本身；两条段仍会随时长波动，下一跑若超过 360 s 会以该段自己的上限响亮失败（并带分段日志）。④`final_reopen` 的 168,925 ms 里有 `reopenTail` 的经济 UI 段与一次全量快照，分段日志这次会第一次给出它的拆解。

**关联决定：** D-350（同类的显式上界修复，本条处理的是「默认值」而非「被抬高的字面量」）、D-356（本条的证据来源：段表与 5 ms 余量）、D-353（使这两个段第一次被执行）、D-217 round 21（`stage()` 的 180,000 ms 默认与其后的 reopen 显式上界）、D-212（每次尝试 60 s 的 busy_timeout）、D-211（日志静默门与它的 300 s 预算）、D-209（12 次重试与退避）、D-348（使一次 61k 快照降到 ~14 s，本条据此估出快照地板价）。

## D-358 第二跑通与分段归因收口：180 s 是整表快照不是锁，30 s 装载等待是缓存刷新节拍

**状态：** 已批准（2026-11-18；run `44211522310` @ `0bb51017` 实测；**纯记录条目，不改任何代码、测试或预算**）

**实证（run `44211522310` @ `0bb51017d10fbc21e4d89b1fddc0c0db84334bc6`）：**
- `host.json`：`status: PASS`、`mode: maximum`、`timed_out: false`、`crash_detected: false`、`logcat_gaps: []`、`elapsed_seconds: 3639.117110882`、`execution_budget_seconds: 19800`、`outer_remaining_seconds_at_start: 20280.48`。
- `junit.xml`：`tests="6" failures="0" errors="0" skipped="0"`；`prepare` 729.004 s、`chain` 871.649 s、`reopen` 86.026 s、`replay` 146.177 s、`final-reopen` 147.742 s、`traversal` 1582.421 s。段表（`device.json`）：`preparation` 722.4、`coldstart` 27.7、`saf_import` 259.3、`detail_decision` 303.0、`batch_confirmation` 0.062、`group_disposition` 272.2、`detail_monthly_refresh` 5.6、`reopen` 81.6、`same_request_replay` 144.142、`final_reopen` 142.589、`traversal` 1577.343 s。
- traversal 证据与 run 25 完全相同：`observedCandidates=600`、`traversalRowsCollected=600`、`traversalPages=12`、`traversalPageClicks=11`、`traversalDeepRowPages=1220`、`traversalScope=bounded-contiguous-prefix`、`traversalWindowOrder=candidate-id-prefix`、`traversalScrollFallbacks=0`。

**一、第二跑与「今天的 main」：** 六相位一次全 PASS，这是该线历史上第二次连续全链通过。run 的 SHA `0bb51017` 是当前 main `f736dcb9` 的**祖先**；两者差异 10 个文件（P8-06 的 `P503LedgerFacade`/`P806LedgerReads`/`CatalogConsumerSession`、两份 commonTest/commonMain 测试、`docs/ARCHITECTURE|CURRENT_STATE|ROADMAP` 与一份 spec），**不触碰任何 scale 路径**（`git diff --name-only 0bb51017 origin/main -- android-app/src/androidTest tools/python tests/python tools/ci .github/workflows` 为空）。据此把「证据不覆盖今天 main」这一项**按 scale 路径关闭**，并写明判据是上面这条路径比对，不是整树相等。

**二、走查的可复现性（本条最强的一条）：** 两次跑、不同 runner、相隔一天，三个数完全一致——**788 次扫描**取满 600 行、**135 步**回顶（全部 `moved=true`、`semantic=true` 计数 0、由 `seekReturn marker=true steps=136` 结束）、终止签名 **1971.99 CNY**（末次扫描 `collected=600 … last=1971.99`，`collect seam` 计数 0）。`revealSteps` 本轮为 **14–15**（run 25 全 14），末次扫描的 `stationaryCount` 由 0 变 1，窗口端点 `first=1977.94` / `last=1971.99` 一模一样。装载行两跑各 11 条，`waitedMs` 全部落在 **30,140–30,297 ms**。这不是「运气好地通过」，而是同一状态下的**确定性走查**，也是这条线目前最强的可复现性证据。

**三、180 s 的归因（实测，取代 D-357 的怀疑）：** 分段插桩首次执行，九行读数：
- `replay.snapshotBefore` **40,797**、`replay.savedQuery` **23**、`replay.openGraph` **104**、`replay.execute` **10**、`replay.closeGraph` **6**、`replay.snapshotAfter` **41,603**、`replay.assertEconomics` **61,534**；合计 **144,077** 对段 **144,142**（段框之外的 65 ms）。
- `final_reopen.snapshot` **81,467**、`final_reopen.tail` **61,056**；合计 **142,523** 对段 **142,589**（66 ms）。
⇒ D-357 点名的「`AndroidScaleOracleRetry` 锁等待」被**证伪**：事务执行 10 ms、回执查询 23 ms、建图 104 ms、关图 6 ms，四者合计 143 ms；任何一次 60 s 忙等都会把它们之一顶到秒级。真正构成这两个段的是**整表读**：`replay` = 两次全量快照（40.8 + 41.6 s）＋经济断言块（61.5 s，内含第三次快照与 `assertFixture` 对 150k 关系的读事务）；`final_reopen` = 一次快照（81.5 s）＋经济 UI 与复读尾部（61.1 s）。本轮 `oracle.readPath` 轨迹给出其中**生产读路那一腿**只要 **11.0–11.9 s**（61k 行，三次），所以 ~41 s 的快照主要花在快照自身的其余部分——61k 候选列表与 150k 关系的物化、两份 digest、逐表计数——**既不是 SQL 读路，也不是锁**。
**D-357 的 360 s 上界仍被证明是对的：** 仅跨跑方差 `replay` 就有 **36.7 s**（182.848 → 146.177），run 25 那台机器上稍慢一天就会撞上旧的 180 s；360 s 现在给的是 2.46×，而不是抛硬币抛赢。

**四、30 s 装载等待：已归因。** 两跑 22 条装载行，**每一条** `waitedMs` 都在 30,140–30,297 ms 且 `grew=true`，分布宽度仅 **157 ms**。机制（领先解释，证据如下）：`awaitPageGrowth` 的判据读 `renderedItemCount()` = `scrollable().collectionInfo?.rowCount`，而 `scrollable()` 只在**找不到**可见滚动容器时才重置缓存，因此这个计数是**缓存值**；能刷新它的唯一周期是 `await` 里的 `scaleCacheResetDue`——`AndroidScaleObserverDiag.CACHE_RESET_INTERVAL_MS = 30000`（miss 路径的 5,000 ms 要走到「找不到容器」才触发，这里不会）。于是计数每个 30 s 刷新点才更新一次，等待就变成固定「等一个节拍」；**分布之窄（157 ms）正是定时器而不是读取时延的签名**——若 30 s 是页面真正落地所需，它不可能在 22 个样本里几乎不动。
**若修**：在 `awaitPageGrowth` 的判据里做一次强制刷新（限速的 `resetAutomationCache()`，或 `root()` 的绕过缓存重读），一行量级；上限节省 11 × ~30 s = **332.8 s**（本跑 stage 的 21.1%、≈5.5 min），实际节省取决于页面真正落地时延（**未测**）。**现在不做**：该段以 1.52× 余量通过，通过的段不是花掉一次改动的地方；只有当前缀扩大或预算收紧时，它才成为下一个成本目标。

**五、预算读数（事后）：** `replay` 146.177 / 360 = **2.46×**；`final-reopen` 147.742 / 360 = **2.44×**；`traversal` 1582.421 / 2400 = **1.52×**；整轮 3639.117 / 19800 = **5.44×**。run 26 全面快于 run 25（traversal 1654.353→1582.421、prepare 855.702→729.004、chain 987.469→871.649、reopen 108.710→86.026、replay 182.848→146.177、final-reopen 172.633→147.742；整轮 4049.786→3639.117），而两次跑的 scale 路径逐字节相同（D-356 已证 `76862d1b` 的树与 #399 末梢一致，本轮又证 `0bb51017`→`f736dcb9` 不触碰这些路径）⇒ 这是 **runner 方差，不是代码变化**。

**实测 vs 判读：** 段值、junit、host、traversal 证据、788/135/1971.99、22 条装载行的 `waitedMs`、9 条 `scale.segment`、`readPath` 的 11.0–11.9 s、`CACHE_RESET_INTERVAL_MS = 30000` 与 `MISS_RESET_INTERVAL_MS = 5000` 全部**读自工件或代码**；「30 s 是缓存节拍而非落地时延」是**判断**（依据：分布宽度 157 ms、判据读缓存值、该路径上唯一的 30 s 定时器），修法与节省是**推算**；「run 25 那台机器稍慢一天就会撞 180 s」是**外推**，不是观测。

**边界：** 入 = 本条。出 = 不改任何代码/测试/段预算/workflow；不回改 D-356/D-357 的正文（D-357 的怀疑由本条取代，其 360 s 上界与分段插桩保留）。

**残留风险：** ①D-211 的日志静默门预算 **300 s** 仍然大于「一个被正确上界的段」应允许的等待上限；本轮既未触发也未证伪它（`execute`/`openGraph` 都是毫秒级），收口条件同 D-357：**用段的剩余预算夹门**，而不是继续抬段。②30 s 装载等待按第四节记录：修法一行、上限节省 5.5 min、**现在不做**。③`traversalDeepRowPages=1220` 与 600 行有界前缀口径不变；「有界前缀要不要变成整表走查」仍停在 D-349 的裁决处。

**关联决定：** D-348（索引使 61k 快照的生产读路降到 ~12 s，本条据此把「整表物化与 digest」与「SQL 读路」分开）、D-349（有界前缀与 600 行口径）、D-350（段预算的两侧同步）、D-351（候选 id 前缀窗口，连续两轮同一签名）、D-352（load-then-walk 与回顶断言）、D-353（六相位、走查独立成末相位）、D-354（stride 与语义回退）、D-355（有界轮询，135 步全部一次检出）、D-356（第一跑与成本画像，本条是它的对照跑）、D-357（360 s 上界与分段插桩；本条取代其锁等待怀疑）、D-217（走查几何、树滞后与 30 s 缓存刷新节拍）。

## D-359 P8-06 类型化回程停批升级为设计门：十二轮零代码说明批次边界错了

**背景：** 承接 `D-343` §3.7.3 冻结的「详情回程扩为类型化返回目标」。该机制自 #409 落地后一直列为未交付。本会话从 `main=750ee83e` 起以 autopilot 派发同一个实现批，连续十二轮全部止于任务书评审、零产品代码、零 PR、零分支、零 worktree。

**结论：** 停止在单批内继续修订任务书，把 typed `returnTo` 升级为独立设计门。批次不产出实现。

**依据（十二轮冷审零误报，每一条均经主会话亲核）：** 冷审在十二轮里抓出的缺陷全部成立，其中四条是主会话自己写下的条款被后续核实推翻：

1. 可达性判断错：曾断言详情态月读「潜伏不可达」，实测 `requestMonthlyNow`（`P503HostCoordinator.kt:379-385`）无 early return，三处 `pendingMonthlyReRequestAfterRefresh = true`（`:315`/`:444`/`:471`）都会在确定写入后触发，`consumeMonthlyReRequestAfterRefresh`（`:398-402`）把任意落地状态原样传入。
2. worktree 坐标判错：曾定为仓库内 `.agents/worktrees/`，实际引擎硬校验 `^UL-[A-Za-z0-9-]+$` 并建在仓库同级目录；该错误让一整轮在脚本校验处失败。
3. 关闭目标判错：曾写「`CloseTransactionDetail`/`Back` 继续无条件返回 `state.overview`」，但 `TransactionDetail.overview` 的静态类型是 `OverviewEmpty`，账户面回程因此永远回不到 `AccountFlow`。
4. 改动范围判错：曾写「只改 2 处 landing」，但 `reportRegionLanding`（`P503Reducer.kt:104`）先于状态派发并提前返回，报表落地走 carrier 表，两处 carrier 分支不同步双写则 §4 断言必红。

第十一轮另暴露四条**任何条款都修不了**的边界问题：

- `SelectTransaction`（`P503UiEvent.kt:405-409`）没有可承载滚动位的字段，账户面滚动位归属未设计。
- `MonthlyActivityResult` 失败分支把整个状态换成 `InfrastructureFailure(READ, monthlyOverview = state.overview)`（`P503Reducer.kt:1949-1951`），销毁 AccountFlow 实例；而 `isBackEnabled` 对 READ 上下文返回 `false`（`P503App.kt:6234-6235`），用户落在没有返回键的页面，已加载页/计数/滚动位全丢。
- 任务书要求 tracked 源注释引用 Git 忽略文件的章节号，违反 tracked 文件只载公共事实的边界。
- 要求 `assertSame` 比较 landing 前后的 `returnTo` 实例，而每次 landing 都用 `copy(overview = …)` 重建，实例必然不同。

**判断：** 这不是执行精度问题。该批同时承担四类变更——状态形状（新增返回目标）、导航（第二条详情入口）、语义（三条 carried-overview 陈旧槽）、交互（子面可达性）。单件实施各有清晰边界，四件叠加后任意两件的交互都产生新约束，而新约束之间又互相排斥。十二轮是这种组合爆炸的直接表现。

**设计门必须回答的六个问题：**

1. 滚动位归属：`SelectTransaction` 新增滚动字段，还是只由 `returnTo` 携带的完整状态实例承载？
2. 失败态回程：详情态读到 `InfrastructureFailure` 时返回目标如何保留；READ 上下文是否应给返回键？
3. 实例同一性判据：哪些断言用 `assertSame`（overview），哪些用值相等（flow）？
4. carried-overview 写回的单一权威：继续用一条不变量，还是显式逐链条款？（本批试过不变量，但其第二句本身写错了。）
5. 子面可达性：账户面进入的详情是否开放 edit/void/annotation edit？
6. 五面取值域的交付顺序：首页、账户面未完成；搜索面**状态已存在**（`P503AppState.Search`）只缺入口，报表分类下钻与日历某日尚无状态。（更正：原文称搜索面亦「尚无状态」，该半句错误，由 `D-360` 第 6 项更正。）

**保留资产：** `local/artifacts/p806-typed-returnTo/batch-contract.local.md`（351 行，§1–§8）记录了十二轮的实测基线数字、三链陈旧槽的确切位置、四处会变假的 KDoc 清单、收窄方案与非交付清单；§9 是本条的技术副本。设计门应以此为基础。

**边界：** 入 = 本条。出 = 不改任何产品代码、测试、schema 或迁移；不改 `D-343` 的已批准机制；不回改此前各条的正文。批次零改动，`main` 保持 `750ee83e`。

**残留风险：** ①typed `returnTo` 仍完全未交付，P8-06 的五面取值域只经本批论证过两面（且未实施）。②第十二条发现的 `InfrastructureFailure` READ 无返回键问题**是既存的**，不经详情入口也可经首页入口触发（首页入口的关闭虽然可用，但失败态本身仍无背退），本条不修复它，只登记。③「十二轮零代码」本身就是流程成本证据：若后续设计门仍以单批实施，应先冻结设计再分批，而不是边实施边发现约束。

**关联决定：** `D-343`（P8-06 设计批准；§3.7.3 类型化返回目标、§3.7.2 事件扩展、§8 批 b 拆分）、`D-348`（schema v38 基线）、`D-301`（V-5 返回保滚动位）、`D-308`（对账队列的类型化 `returnTo` 先例）。

## D-360 typed `returnTo` 设计门决议：六项设计冻结与五批实施拆分

**背景：** `D-359` 把 typed `returnTo` 从实施批升级为设计门，并在其第 6 项提出六个待答问题。本记录给出六项决议、修订后的批次拆分，以及一条**明确决定不修**的用户可见损失。

**六项决议（源码依据见各条）：**

1. **滚动位归属**：不新增滚动字段。`returnTo` 的账户面变体持有点击时的完整 `AccountFlow` 实例（已含 `listScroll`），滚动位由实例承载而非事件字段。依据：`AccountFlow.listScroll` 是该面自己的恢复槽（其 KDoc 明写由 `SelectReconciliationQueue` 转移写入，而非 `overview.originListScroll`），且 `ReconciliationBackTarget` 先例同样持有完整状态实例（`P503AppState.kt:1110-1125`）。「首页」只有一种编码：`null`，在解析函数里回落 `detail.overview`。
2. **失败态回程**：**不改** `MonthlyActivityResult` 的失败分支。它把详情态整页换成 `InfrastructureFailure(READ, monthlyOverview = state.overview)`（`P503Reducer.kt:1949-1951`），销毁账户流水面实例；但该行为受既有 oracle `monthlyActivityFailureInsideTheDetailPreservesTheStoredOverview`（`P503LedgerViewReducerTest.kt:514-524` 的 `assertIs<InfrastructureFailure>` + `assertSame(source, failed.monthlyOverview)`）保护，且经首页入口**今天就可达**（`requestMonthlyNow` 无 early return，三处确定写入均会置标志），不是第二条入口新引入的。
3. **实例同一性判据**：`assertSame` 只用于 overview 引用；`AccountFlow` 实例用值相等。理由限定为「真正变换 overview 的 landing」——`withCarriedReportOverview` 对恒等变换会短路返回同一 state（`P503Reducer.kt:612-618`），所以「流实例必然不同」不能当普遍事实。
4. **写回权威**：一条不变量 + 一处解析函数（`resolve(returnTo, detail)`：`null` → `detail.overview`；`AccountsFlow(carriedFlow)` → `carriedFlow.overview`；**不存在 `Overview(...)` 变体**）+ 四处写回点（`P503Reducer.kt` 的 `BudgetMonthLanded` 与 `MonthlyActivityResult` 成功分支、`carriedReportCarrier` 与 `carriedBudgetMonthOverview` 的 `TransactionDetail` 分支）。其余七处 `BudgetMonthLanded`（`:1145/:1823/:2218/:3904/:3947/:3999/:4038`）与三处 `MonthlyActivityResult`（`:1152/:1585/:2201`）不动。关闭改为按解析函数（先例：`P503Reducer.kt:2327` 的 `returnTo.surface()`）。
5. **子面可达性**：从账户流水面进入的详情不开放 edit / void / annotation edit 三个子面；首页入口不变。实现只在 `P503App.kt` 的详情渲染调用点按谓词传值或 `null`，`P503LedgerView.kt` 不改。谓词落在 `P503CorrectionPresentation.kt`（与 `detailCorrectionAffordancesVisible` 同处）。
6. **五面交付顺序**：按「返回目标是否已有可携带状态实例」排序——首页（已有）→ 账户流水面（已有，含 `listScroll` 槽）→ 搜索面（**状态已存在**，`P503AppState.Search`，缺入口）→ 报表分类下钻（无状态）→ 日历某日（无状态）。

**更正 `D-359` 第 6 项的一半：** `D-359` 称「搜索面…尚无状态」，**错误**。`P503AppState.Search` 存在且完备，缺的只是详情入口（`P503SearchScreen.kt` 的行回调传空且不可点）。同一条错误也出现在本任务的本地产物 `batch-contract.local.md` §9.4，一并更正。只有报表分类下钻与日历两面需要先建状态。

**《已知而不修》的用户可见损失（本条为正式登记）：**

从账户流水面进入交易详情后，若用户在该详情页完成一次确定写入（更正 / 作废 / 标注提交），宿主的确定写入链会触发一次月读（`requestMonthlyNow` 无 early return）；该月读若以 `InvalidState`/`Unavailable` 失败，详情态被整页替换为 `InfrastructureFailure(READ)`，账户流水面的已加载分录、计数与滚动位全部丢失，且 `isBackEnabled` 对 READ 上下文返回 `false`（`P503App.kt:6234-6235`），用户没有返回通道。

本设计门决定**不修**它，代价是：第二条入口上线后，这条路径仍会让用户丢页，与首页入口今日的行为一致，而非新造行为。消除它需要「READ 失败页的返回目标」独立设计（返回首页？返回失败前状态？只给重试？），那会改变既有月卡失败页的用户路径。**该残留必须在批 2 的验收记录中逐字重申，不得以「四门绿」替代。**

**批次拆分（每批只承担无法再拆的类别，并逐类写明理由）：**

| 批 | 类别 | 关键路径 | 出口 |
| --- | --- | --- | --- |
| 1 | 状态形状 + 语义 + 交互谓词（三类不可拆，见下） | `P503AppState.kt`（类型、解析函数、两处载体分支）、`P503UiEvent.kt`（尾部字段）、`P503Reducer.kt`（关闭按解析；两处写回点成对双写）、`P503CorrectionPresentation.kt`（谓词） | 首页行为零变；四处写回点在账户面路径下不丢载荷（合成状态测试）；谓词在 `returnTo == null` 时行为不变 |
| 2 | 导航 | `P503App.kt`、`P503AccountFlowScreen.kt`、`P503Reducer.kt`（`reduceAccountFlow` 新增 `SelectTransaction` 转移，含清 `rowsLoading` 与落 `listScroll`） | 账户行可开详情（不落 `else -> unhandled` 的 ISE）；回程保留页/计数/滚动位；三子面不可点 |
| 3 | 导航 + 状态形状（新增 `returnTo` 的 `Search` 变体） | `P503AppState.kt`（`Search` 变体与解析分支）、`P503SearchScreen.kt`、`P503App.kt`、`P503Reducer.kt`（进入时清 `pageLoading` 并落 `listScroll`） | 搜索行可开详情并原路返回；`pageLoading` 不再永久卡死 |
| 4–5 | 新建状态 + 导航 | 报表分类下钻、日历某日 | 未开始；需各自设计门 |

批 1 的三类不可拆：解析函数先于所有消费者；写回点必须与类型同批（否则中间批会让首页路径丢载荷）；子面谓词是 `returnTo` 的纯函数，只能在类型之后写、却必须在入口开启之前就位。

**批 2 的必知实现事实：** `SelectTransaction` 今日不在 `reduceAccountFlow` 的 when 内（该区间匹配数为 0），落在 `P503Reducer.kt:2230` 的 `else -> unhandled`——在 `AccountFlow` 态派发它会抛 ISE。只接 UI 不接 reducer 会在第一次点行时崩溃。

**边界：** 入 = 本条。出 = 不改任何产品代码、测试、schema 或迁移；不改 `D-343` 的已批准机制。**`D-359` 第 6 项的搜索面半句已就地更正**（原文保留引述 + 行内注明由本条更正），因此「不回改 D-359 正文」不成立于该一句——本条的更正是该句的唯一权威，其余 `D-359` 正文未动。

**残留风险：** ①typed `returnTo` 仍完全未交付。②上文登记的 READ 失败丢页损失在本条明确不修。③批 1 的「首页零变」覆盖状态须写准：`BudgetMonthLanded` 已有 oracle（`P503BudgetReducerTest.kt:235-241` 在 `TransactionDetail` 上归约），`MonthlyActivityResult` 成功分支已有 oracle（`P503LedgerViewReducerTest.kt:500-511`），**只有 `carriedReportCarrier` 的 `TransactionDetail` 分支没有任何既有测试**（`P806ReportReducerTest.kt` 无该态用例）；`carriedBudgetMonthOverview` 有存在性覆盖但无成对写回断言。缺失部分由批 1 新增合成状态测试承担。

**关联决定：** `D-359`（停批并升级为本设计门，其第 6 项由本条更正）、`D-343`（P8-06 设计批准；§3.7.3 类型化返回目标）、`D-301`（V-5 返回保滚动位）、`D-308`（对账队列类型化 `returnTo` 先例）。

## D-361 `D-360` 的三处更正：写回名册、批次重划与谓词签名

**背景：** `D-360` 合并（`3c0b866e`）后，对该设计记录做收口复核，发现三处需要更正：一处**把只读访问器误列为写回点**，一处**批次划分把交付物拆到不可验收**，一处**谓词签名未冻结**。本条是这三处的唯一权威，`D-360` 正文不回改。

### 一、写回名册：三处写回 + 一处载体读，不是四处写回

`D-360` 第 4 项把 `carriedBudgetMonthOverview` 的 `TransactionDetail` 分支（`P503AppState.kt:1260`）列为「四处写回点」之一并要求「改为成对双写」。**这一条错误。**

该函数是纯访问器：`internal fun P503AppState.carriedBudgetMonthOverview(): P503AppState.OverviewEmpty?`（`P503AppState.kt:1256-1270`），`TransactionDetail -> overview`，**没有 rebuild 闭包**，结构上无法双写。它唯一的消费者是 `carriesBudgetMonthSurface`（`P503Reducer.kt:258-259`）的中央守卫判定。改成成对写回需要给它加 rebuild 参数，签名会波及 `P503App.kt:1124` 与 `P503Reducer.kt:259`；而 `:1956` 成对双写后它读到的 `state.overview` 已是新值，**双写本身是 no-op**，加参数只有波及面无收益。

**更正后的名册（三处写回 + 一处载体读）：**

| 项 | 位置 | 性质 | 处理 |
| --- | --- | --- | --- |
| `BudgetMonthLanded`（详情态） | `P503Reducer.kt:1956` | 写 | 成对双写 |
| `MonthlyActivityResult` Success（详情态） | `:1940-1948` | 写 | 成对双写 |
| `MonthlyActivityResult` 失败（详情态） | `:1949-1951` | 写 | **不改**（`D-360` 第 2 项：受既有 oracle 保护） |
| `carriedReportCarrier` 的 `TransactionDetail` 分支 | `P503AppState.kt:1295-1298` | 写（rebuild 闭包） | 成对双写 |
| `carriedBudgetMonthOverview` 的 `TransactionDetail` 分支 | `:1260` | **只读** | **不动** |

### 二、批次重划：`D-360` 的批 1 不可验收，与批 2 合并

`D-360` 把实施拆成「批 1 = 骨架 + 写回收敛 + 谓词，出口：首页行为零变」与「批 2 = 账户面入口」。**这个切法是错的，理由不是粒度，是交付物不可见。**

批 1 的出口全部是「什么都没变」：首页 `assertSame` 仍绿、谓词在 `null` 时返回可见、写回在首页路径下是 no-op。**负面断言在没有任何东西会改变时报绿是无信息的**，所以该批唯一能发现缺陷的通道是任务书评审——而那正是 `D-359` 记录的十二轮零代码的形状：一个不可见交付物的批次，每条未冻结的条款只能在评审里被发现，不能在测试里被证伪。它还把入口与它唯一的前置拆开，使前置失去可验收性。

**更正后的拆分：两批，每批都有用户可见交付物。**

| 批 | 承担 | 关键路径 | 出口（用户可见） |
| --- | --- | --- | --- |
| 1 | 骨架 + 写回收敛 + 谓词 + 账户面往返（四类） | `P503AppState.kt`（`TransactionDetailReturnTo` 类型、唯一解析函数、`TransactionDetail` 尾部 `returnTo: TransactionDetailReturnTo? = null`、`carriedReportCarrier` 的 `TransactionDetail` 分支）、`P503UiEvent.kt`（`SelectTransaction` 尾部 `returnTo`）、`P503Reducer.kt`（关闭按解析；`:1956` 与 `:1940-1948` 成对双写；`reduceAccountFlow` 新增 `SelectTransaction` 转移）、`P503CorrectionPresentation.kt`（谓词）、`P503App.kt`（接线、采样器、详情渲染按谓词传值）、`P503AccountFlowScreen.kt`（行入口） | 账户流水行可开详情并原路返回，页/计数/滚动位保留；账户面进入的三子面不可点；首页入口行为零变；不落 `else -> unhandled` 的 ISE |
| 2 | 搜索面往返 | `P503AppState.kt`（`Search` 变体与解析分支）、`P503SearchScreen.kt`、`P503App.kt`、`P503Reducer.kt`（进入时先算 `carried` 清 `pageLoading` 再落 `listScroll`） | 搜索行可开详情并原路返回；`pageLoading` 不再在返回后永久卡死 |

**四类为什么能在同一批内共存**：不是容忍组合爆炸，而是这四类的约束已被 `D-360` 的 Q1–Q5 逐条冻结（滚动位归属、失败态回程、同一性判据、写回权威、子面可达性）。十二轮的失败原因不是类别多，而是类别多**且**约束未冻结。

**报表分类下钻与日历某日不再是 typed `returnTo` 的批 4/5。** 它们是 P8-06 的独立项，各自需要先建二级面状态并另开设计门。把它们排成后续批次，会把两批的交付说成五批，并让尚不存在的状态看起来像已排期工作。typed `returnTo` 的交付物是**两个已有详情入口**。

### 三、谓词签名冻结

`D-360` 第 5 项说谓词落在 `P503CorrectionPresentation.kt` 但未给签名。`DetailCorrectionAffordances`（`P503CorrectionPresentation.kt:78-83`）只有 `edit`/`void` 两个字段，**annotation edit 骑不上去**，因此两种形状的爆炸半径不同。冻结为：

```kotlin
internal data class DetailSubSurfaceEntries(val edit: Boolean, val void: Boolean, val annotationEdit: Boolean)
internal fun detailSubSurfaceEntriesVisible(returnTo: TransactionDetailReturnTo?): DetailSubSurfaceEntries
```

这个形状不改 `detailCorrectionAffordancesVisible` 的签名，`P503CorrectionPresentationTest.kt:60` 的既有断言不受影响。

### 四、一处开放决策的就地裁定

`carriedBudgetMonthOverview` **不纳入 `Search`**。该访问器 KDoc 明确把 `Search` 列入「landing 被 ABSORBED」的八个面（`P503AppState.kt:1244-1255`），理由是预算区域从不在搜索面渲染，吸收是已登记行为而非缺陷；加入 `Search` 分支会让一个不渲染的区域开始收敛，是无收益的行为变更。**但解析函数必须有 `Search` 分支**——报表载体已含 `Search`（`P503AppState.kt:1368-1371`），成对双写需要它。

**边界：** 入 = 本条。出 = 不改任何产品代码、测试、schema 或迁移；不改 `D-360` 已冻结的 Q1–Q5 决议（仅更正上文三处），不回改 `D-343`。`D-360` 第 4 项的「四处写回点」与批次表由本条更正，因此该两处的事实以本条为准。

**残留风险：** ①typed `returnTo` 仍完全未交付。②`D-360` 登记的 READ 失败丢页损失仍明确不修，且**必须在批 1 的验收记录中逐字重申**，不得以「四门绿」替代。③`carriedReportCarrier` 的 `TransactionDetail` 分支仍无既有测试，须由批 1 新增合成状态测试承担。

**关联决定：** `D-360`（本条更正其写回名册、批次表与谓词签名）、`D-359`（停批升级为设计门）、`D-343`（P8-06 设计批准）、`D-301`（V-5 返回保滚动位）、`D-308`（类型化 `returnTo` 先例）。

## D-362 P8-06 后续设计门：明细二级面、日历视觉与报表请求身份

**状态：** 已批准（2026-11-21 用户裁定）；设计决议，不构成实现授权。

**背景：** `D-343` 冻结 P8-06 产品合同与读面；`D-361` 把 typed `returnTo` 收为两批，并明确报表分类下钻与日历某日需先建二级面状态、另开设计门。批 1（#413）已落地账户面往返；批 2（搜索面往返）已派发。本条登记下一设计门的四项决议，供批 3/4/5 的任务书使用。

**裁决：**

1. 明细二级面 = 一个 `ReportDrilldown` 全屏状态 + 类型化目标。目标三值：期间（报表期间窗口）、分类（任一分类节点/子树：一级「全部明细」或二级自身明细）、某日（日历日桶窗口）。三条入口共用同一页与同一条 `p806DrilldownTransactionsPage`（分类为可选附加谓词，窗口不同；spec §3.9、§3.10.4）。返回目标类型化，沿用 `TransactionDetailReturnTo` 先例；打开/关闭为 `OpenReportDrilldown(target)` / `CloseReportDrilldown`，关闭不补读（§3.7.6）。明细页作为详情返回目标时，`TransactionDetailReturnTo` 增 `ReportDrilldown(carriedDrilldown: P503AppState.ReportDrilldown)` 变体；明细页自身的返回目标由 `ReportDrilldown` 状态的类型化 target 承载（期间/分类→报表区，某日→日历）。
2. 批次顺序：明细面先，日历后。批 3 建 `ReportDrilldown` 与报表期间/分类入口；批 4 建日历面，日点击复用批 3 的明细页。
3. 日历视觉形制（T9）采用「网格 + 强度色阶」；日号、带符号金额与笔数的文本仍是唯一信息载体，色阶只作辅助；无障碍朗读与 1.3× 字号下的对比度、不重叠必须在 font-scale 与设备样本中取证。样本与证据归设备证据批；若证据不达标，回退纯文本网格并登记。本条即 `D-343` 第 5 项所指的「另开决定」；spec §3.10.5 与 §6-T9 的「未批准」文本随收口批同步为按本条执行。
4. 报表请求身份按 spec §3.7.5 补齐：`P806ReportRequestIdentity` 增加币种轴与逐币种载荷标识，落地守卫逐项比对；补「轴变化 / 逐币种载荷变化丢弃晚到载荷」的负例测试。此项为批 5。

**批次表：**

| 批 | 承担 |
| --- | --- |
| 3 | 明细面（`D-362` 第 1/2 条） |
| 4 | 日历面（复用批 3 明细页） |
| 5 | 报表身份补币种轴（第 4 条） |
| 6 | 设备证据（V-12/V-14） |
| 7 | 收口决定与 spec/`D-343` 状态同步 |

批 3–7 是 P8-06 后续批次；typed `returnTo` 仍为 `D-361` 的两批，不改变其划分。

**边界：** 入 = 本条。出 = 不改 `D-343` 已批准机制与规格 §4 向量；不授权实现；零产品代码、零 schema、零迁移。

**残留风险：** ①日历色阶的具体色值与层级仍需样本证据；②`ReportDrilldown` 的落地守卫字段集在批 3 任务书中冻结；返回目标变体不在此列，已由裁决第 1 条冻结；③spec 头与 `D-343` 的「尚未实现」同步留到收口批。

**关联决定：** `D-343`（P8-06 设计批准）、`D-359`（停批升级为设计门）、`D-360`/`D-361`（typed `returnTo` 冻结与两批划分）、规格 §3.7/§3.9/§3.10。

## D-363 P8-07 阶段验收设计批准（固定候选、三条跨切片流程与补证例外）

**状态：** 已批准并登记（2026-11-22）。设计批准，不构成实施或阶段验收授权；本批零产品代码／测试／schema／迁移／设备执行。规格 `docs/specs/archive/2026-11-22-p8-07-stage-acceptance-design.md`（approved）。

**范围：** 阶段 8 的收口证据规则按规格执行。三条跨切片流程（导入 → 搜索 → 导出；导入证据 → 对账 → 审计回看；手工退款 → 跨月报表 → 日明细）使用同一固定 Android 候选与同一小型匿名初态夹具；每条从可重放的独立初态开始。历史单切片证据按 Q1 复用：来源可追溯且候选差异不影响原断言时保留，否则补受影响项。Q3 的云端真实 TalkBack、Q5 的 61k 渲染终点与 10,000／10,001 行边界读数是本计划的强制证据，使用各自点名的夹具或载荷，不用历史读数替代；其载荷不与三条流程的小型夹具混同。`P8-06` V-12 与批 7 收口决定保持暂停，须另行明确恢复并按原条件先行闭合；本决定不恢复 `P8-06`。`P8-04` V-6 确认腿按第一条流程逐项核对，模板写出失败仍独立取证；`P8-01a` V-10 与历史阶段 7 例外保持原口径。收口清单、证据账与证据类型区分见规格 §1、§2、§6。

**Q4 真机例外：** 只有 `P8-05` R1、R2 两项为真机例外。在所需真机证据取得前记缺证、不记 PASS；取得合格真机证据后按原向量闭合。内容解析、语义树和模拟器不替代真机，真机操作另需授权。两项仅在 `D-363` 与 `docs/ROADMAP.md` 同批落地、且其余收口证据满足后，才作为不阻断阶段收口的例外；缺证仍登记。

**边界：** 入 = 本条、规格文件、`docs/ROADMAP.md` 的 P8-07 指针与收口例外条款。出 = 产品代码／测试／schema／迁移／CI 配置／设备执行／`P8-06` 恢复／真机操作／Git 操作；不改 `.external`。

**关联决定：** `D-300`、`D-296`、`D-292`、`D-305`、`D-311`、`D-313`、`D-331`、`D-343`。

## D-364 P8-06 收口：V-1…V-19 全 PASS 与交付边界

**状态：** 已登记（2026-11-24）。纯文档批：零产品代码／测试／schema／迁移／设备执行／CI 配置。本条登记 P8-06 的逐向量判定与交付边界，不构成发布或阶段验收授权。

**背景：** P8-06 的产品合同与读面按 `D-343`（2026-11-17）批准，后续设计门按 `D-362` 拆为批 3–7。批 1（typed `returnTo` 账户流水详情往返）、批 2（搜索面往返）、批 3（明细二级面）、批 4（日历二级面）、批 5（报表身份补币种轴）、批 6（设备证据）连同报表区呈现、身份与余额修订、V-12 取证链均已落地。V-12 的四轮设备失败全部归因到采样器而非产品，修复依次在 `#429`、`#432`、`#433`、`#434` 落地。本条即 `D-362` 批次表的第 7 批。

**范围：** 判定只以规格 §4 的验收向量与本地验收向量账（`docs/P806_GOAL.local.md` 的「验收向量账」）为据。每条向量给一条最具体的证据：实际执行的测试类与读数、设备 run id，或落地 PR/SHA；本表不引入账外读数，未取得的读数不补成 PASS。P8-06 落地链按 `--first-parent` 合并序（只列本片落地，故跳过 #427/#428）：#413 `021682a6` → #415 `3b65c900` → #417 `c6e4b690` → #418 `808a1349` → #419 `fcab9518` → #420 `3c7882c1` → #421 `36ec7ce4` → #424 `a3adfd14` → #422 `082b7b49` → #423 `7accf08a` → #426 `c2779fbd` → #425 `f4306957` → #429 `0549dc6c` → #432 `cf67835e` → #433 `ac294f17` → #434 `412c9dbc`（V-12 取证收于此）。

| 向量 | 判定 | 最具体证据 |
| --- | --- | --- |
| V-1 | PASS | `P806ReportReadTest` 16 项与 `P806ReportRegionTest` 22 项在 CI `44991256261` 核心 job 实跑（落地 `7accf08a`，#423）：五种上海半开窗、闰日/月末/跨年、UTC 设备默认时区与上海月年切换、含未来日期的 ALL、空账本与非法窗口，以及空期间与 `NotApplicable` 呈现 |
| V-2 | PASS | `P806SnapshotReadTest` 14 项在 CI `44993726710` 分片 2 实跑（落地 `f4306957`，#425）：独立分类器算出 67 个贡献 ID，50+17 遍历至空游标无重无漏，CNY/USD 月卡逐项等值、跨月退款只计到账月 |
| V-3 | PASS | `P806ReportSemanticsTest` 17 项在 CI `44991256261` 分片 2 实跑（同数见 `44993726710`）：自定义部分月与上海周半开窗各用独立预期，周夹具净支出 2700、收入 5000、结余 2300、日均 386、4 笔 |
| V-4 | PASS | `P806SnapshotReadTest` 14 项在 CI `44993726710` 分片 2 对同一 50k 夹具实测：期间 12 条语句、下钻 5 条（含 1 条 `COUNT(DISTINCT)`）、日历 `4+2×30` 条；游标最多返回 102 行，逐日桶语句最多 1 行 |
| V-5 | PASS | `P806CoverageTest` 11 项在 CI `44993726710` 分片 2、`P806FoldsTest` 11 项在同 run 核心实跑：一笔多分录、各分类 distinct、逐币种与全局计数、负净支出与日均；真库分类与无分类合计同月卡、币种分列 |
| V-6 | PASS | `P806ReportReducerTest` 31 项在 CI `44990072901` 核心实跑（落地 `082b7b49`，#422）：重建首页的保留期间首读与提示、匹配失败与普通读对照；`P503Reducer` 重建时清空旧明细状态，页落地仅接受活跃下钻及匹配请求 |
| V-7 | PASS | `P806CalendarReadTest` 11 与 `P806DrilldownReadTest` 12 项（CI `44993726710` 核心）、`P806AccountFlowReadTest` 13 项（CI `44992300140`）三组顺序测试证同 token 不同条件与仅 token 过旧两路；币种轴身份落地 `fcab9518`（#419，CI `44966366371` 四门全绿） |
| V-8 | PASS | `P806AccountFlowReadTest` 13 项在 CI `44992300140` 实跑（落地 `c2779fbd`，#426），覆盖流水金额与账户流水标题、资产页账户行两处余额；账户成员反例（只限自有真实资产/负债、不受 rg03 与对账影响）在 #425 `f4306957` |
| V-9 | PASS | `P806ReportSemanticsTest` 17 项（CI `44991256261` 分片 2）覆盖普通贡献与本金/特殊类型对照、月报与下钻贡献集合、跨币种全局日计数、零日与未来日格与明细同值；`P806CalendarPresentationTest` 13 项（#421 `36ec7ce4`）保留零日，`P806CalendarReducerTest` 14 项把日格原窗口传给下钻 |
| V-10 | PASS | `P806CoverageTest` 11 项（CI `44993726710` 分片 2）证父子范围、停用历史的当前名称与金额、贡献谓词及去重；`P806FoldsTest` 11 与 `P806DrilldownReadTest` 12 项（同 run 核心）核对分类折叠、一级入口、分类 ID 与原窗接线 |
| V-11 | PASS | `P806SnapshotReadTest` 14 项（CI `44993726710` 分片 2）证干净与空窗探针三列为零、四类坏例各有/无有效贡献两路计数、跨账本纳入未解析、旧版本排除；目录与时刻解析分别用 `CatalogReference`、`OccurredAtUnparseable` |
| V-12 | PASS | 采样 run `45233075019` @ 落地 `412c9dbc`（#434，守卫 `45233039159` 报 `zero action`）：1.3× API 36 三屏 TalkBack 逐目标朗读被捕获——报表得 `结余 -17.34 CNY`、日历得 `2026-11-24，CNY 支出 17.34、收入 0.00；共 2 笔`、日明细得两个带符号金额；`permission-dialog-gesture.txt` 记 `attempt=1 gesture=double closed=true` |
| V-13 | PASS | `P806SnapshotReadTest` 14 项（CI `44993726710` 分片 2）证同请求的计数与首屏取同一贡献集合，以及真库先装目录权威、再写持久化目录版本后旧版本请求返回 `CatalogVersionMismatch`、当前版本出数 |
| V-14 | PASS | 设备 run `44984517247` @ `8241f642`（落地 `3c7882c1`，#420）：两分片 manifest 绑定同一 SHA 与 app/test APK 哈希，JUnit 32/32 与 27/27；`P806-V14DEV` 四项读数期间金额 `443.142 ms / 1` 条 SQL、日历桶 `1659.019 ms / 64`、首屏 `2.815 ms / 1`、计数 `398.254 ms / 1`，摘要 `fixture=50000 month=2026-11 pageRows=50 days=30 schema=38` |
| V-15 | PASS | `P806ReportSemanticsTest` 17 项（CI `44991256261` 分片 2）证两个当地 00:30 两侧时刻均落入上海 5 月 5 日（固定 `+08:00` 为 5 月 4 日），日格与下钻同为 2 笔、333 最小单位，31 桶由 32 个相邻边界生成 |
| V-16 | PASS | `P806ReportSemanticsTest` 17 项（CI `44991256261` 分片 2）用同额 3100 断言 30/31 天日均为 103/100 并排除已过天数作分母；`P806ReportRegionTest` 22 项（同 run 核心）断言自然日说明 |
| V-17 | PASS | `P806PeriodsTest` 12 项（CI `44991256261` 核心）覆盖规格 9 个有符号舍入例与 `Long.MIN_VALUE / 1`；`P806ReportRegionTest` 22 项断言零、负净支出与极值文字 |
| V-18 | PASS | `P806ReportSemanticsTest` 17 项（CI `44991256261` 分片 2）证混合普通/特殊计 1、今日较晚不计、仅特殊或本金计 0、未来普通交易归所属月并扩展 ALL；`P806ReportRegionTest` 22 项验证零时无标注与正数量文案 |
| V-19 | PASS | `P806ReportSemanticsTest` 17 项（CI `44993726710` 分片 2）断言双币种零日与真库三面同源，`P806CoverageTest` 11 项断言下一请求轴增长，`P806CalendarPresentationTest` 13 项断言双币种零金额与 `0 笔`；`SqlDelightP806SnapshotReader.calendar` 在同一事务内查活动币种轴 |

**交付边界：**

已交付：19/19 PASS，无登记豁免。报表区、明细二级面、日历二级面、报表请求身份（含币种轴与逐币种载荷标识）、`typed returnTo` 回程与设备证据（`ul-fontscale` 1.3× API 36 三屏、instrumented 计时通道与 50k 夹具读数）全部落地。本片零 DDL（schema 停 v38）、零迁移、零账务写入。

未交付（不属本片，各有归属）：①`P8-05` R1（真机 Excel/WPS 打开）与 R2（TalkBack 语音宣告）两项真机例外按 `D-363` 归阶段收口，本片不代其闭环；②Q5 的 61k 首屏终点、10,000／10,001 行边界读数与阶段收口清单按 `D-363` 归 `P8-07`；③索引迁移与性能硬阈值仍属独立决定（见残余）。

**残余（登记，不并入任何 PASS）：** ①`posting(account_id)` 与 `occurred_at` 无索引，账户、分类、日历日桶与目录探针的扫描代价不随窗口收敛，索引属独立迁移门（`D-343` 残余①）；②明细页与计数是同一次请求的短快照，翻页之间允许新提交进入，跨页不承诺同一快照（`D-343` 残余②）；③报表期间游标与月卡 `SelectMonth` 并存，用户仍可能对两个期间控件产生歧义，可读样本待呈现侧补（`D-343` 残余③）；④日历整请求语句数为 `C0 + 2D`，单连接下会推迟其他读（`D-343` 残余④）；⑤日历色阶的具体色值与性能阈值未批准，`D-362` 第 3 条只冻结形制。

**边界：** 入 = 本条、规格头状态句、`D-343` 状态行、`docs/CURRENT_STATE.md` 与 `docs/ROADMAP.md` 的 P8-06 状态同步。出 = 产品代码／测试／schema／迁移／workflow／设备执行／`docs/*.local.md`；不改 `.external`。

**关联决定：** `D-300`、`D-343`、`D-359`、`D-360`、`D-361`、`D-362`、`D-363`。

## D-365 P8-07 批 B 取证拓扑（Q1–Q5 裁决）

**状态：** 已登记（2026-11-25）。本批为取证批：新增一个设备用例（阶段验收流程二「导入证据 → 对账 → 审计回看」）、一个专用 rig 与相应登记／文档，零产品代码、零 schema、零迁移、零 DDL。本条登记批 B 的取证拓扑与不覆盖项，不构成阶段验收授权。

**范围：** 流程判据沿用 P8-01a 规格 §2.2–2.7 与 §4 的 V-8 / V-10 / V-11，以及 `docs/P807_DESIGN_GATE.local.md`「已批准的跨切片流程」第二行；使用同一固定 Android 候选与同一小型匿名初态夹具（设备侧种子与流程一共用 `P807Q2Flow1Seed`），从可重放的独立初态开始。**Q1 拓扑**：选专用 rig `.github/workflows/android-p807-q2.yml`（dispatch-only、`expected_sha` 必须等于所选 ref 的头、自有 AVD `ul-p807-q2`、只跑本流程一条用例）。被否两条：①普通清单扩到 3–4 分片——关键约束是「种子守卫要求进程内首条」，加片只挪动了位置竞争而没有消除它，并且会改动普通清单与分片、牵连非阻塞设备信号及 61 例 / 17 类计数；②把共享驱动器改成「每个 seed-first 用例一次独立 `am instrument`」——那会改变所有既有用例的执行形状，回归面远超本批。专用 rig 是 b6／scale／fontscale 的既有惯例，不进 required checks。**Q2**：fork fallback 的潜在红（同一进程先跑播种用例、再跑要求应用未启动的用例）登记为独立缺陷批，本批不碰；本批新类不在普通清单内，现有 fallback 行为不变。**Q3**：两入口同用例——入口 A（账户流水 → 账户对账队列）与入口 B（候选 → 用于核对既有分录）在同一 `@Test` 内都走，共用同一绑定、确认与审计用例（规格 §2.2），V-10 的「全部可达」由同一次运行覆盖。**Q4**：「重进审计」取页面级重进（离开审计面再进入），不做 force-stop：判据只要求重进后仍能定位原证据，force-stop 会连运行态一并销毁，代价不换判据。**Q5**：界面不可观测项明写不覆盖并引用服务层设备证据——`import_candidate_status_history` 行数零增（读面只有计数、无行列表）、V-11 同参重放 `NoChange`（本流程只绑定一次，界面无可达的第二次同参绑定）、规格 §2.5「结果未知」分支（UI-only 驱动器无法中断在途调用）；三项既有设备证据在 `P801AccountReconciliationChainInstrumentedTest`（#430／`2fb90f16` 链）。V-10 的「返回保留滚动位」在单条队列上无可观测滚动（该账户只有一条待对账腿），登记为不可观测并引该链 `theScrollSlotsRoundTripThroughTheReducer` 的读面证据。本批不加产品读端口：加读端口属产品改动，另批。

**边界：** 入 = 本条、新增的 `P807Q2Flow2ReconciliationInstrumentedTest.kt` 与 `P807Q2Flow2DeviceSupport.kt`、`tools/python/android_p807_q2.py` 与 `tools/ci/android-p807-q2.py`、`tests/python/test_android_p807_q2.py`、`.github/workflows/android-p807-q2.yml`、`tools/ci/python-shards.txt` 的一行、`android_scale/inventory.py` 的 `EXCLUDED` 一项、`docs/CONTRIBUTING.md` 的 rig 小节。出 = 产品代码／schema／迁移／DDL／既有测试期望／普通设备清单与分片／冻结的 `P807Q2Flow1*` 文件／`docs/PROJECT_STATE.local.md`、`docs/PROGRESS_LOG.local.md`／`.external`。本批新类不进普通清单，故 `61 例 / 17 类` 与两片划分不变。

**关联决定：** `D-300`、`D-303`、`D-308`、`D-363`。

## D-366 P8-07 Q5 规模证据的测量终点与固定候选（V-8 渲染终点专用 rig、V-7 复取）

**状态：** 已登记（2026-11-26）。本批为零产品代码的取证基础设施批：新增一条专用设备用例（61k 交易首屏「渲染完成」的进程内像素终点）、该用例的 rig 与校验门、一条 dispatch-only workflow、`EXCLUDED` 一项、`docs/CONTRIBUTING.md` 一节与本条。零产品代码、零 schema、零迁移、零 DDL，既有测试期望不变。本条只登记测量口径与边界，不构成阶段验收授权，也不记录任何设备读数。

**E1 固定候选。** 全部 P8 实施批（批 C、批 D、本批 E）落地后的 `main` 提交即**固定候选**；其身份至少记录提交 `sha`、两个 APK 的 `sha256` 与 AVD／API／分辨率／密度／字号。三条跨切片流程、Q3 的朗读补证、P8-04 V-7 与本条 V-8 的强制证据全部在该 SHA 上取得，历史读数不替代（`D-363` 与阶段验收设计 §1.1／§1.4／§6）。

**E2 V-8 终点。** 「首屏渲染完成」= 提交动作之后，在**进程内**以固定间隔（`SAMPLE_INTERVAL_MILLIS`，本批取 50）对结果面采样 `UiAutomation.takeScreenshot()`，每次只保留结果列表区域的裁剪并缩放成比较网格，稳定态取连续 `SETTLE_SAMPLES`（本批取 3）次互相相等的采样，完成时刻取**首次与最终稳定态逐像素相等**的那一采样减提交动作时刻；**该读数的分辨率 = 采样间隔 + 提交派发到首采样的固定开销**，后者由读数行 `firstSampleAfterSubmitMs` 记录，读数按**上界**表述。稳定态还必须与提交前的帧不同，否则「条件区没变」不会被读成「已渲染」；候选段还必须是**以最新采样结尾**的那一段，否则被接受的会是换脸前的旧平台期，读数塌向首采样时刻而像素判据仍然成立。稳定态被**接受**还要求同一时刻的语义树满足：结果头 `搜索结果 · 共 N 笔` 已渲染且 N 等于夹具构造清单、列表面自带的静态 `正在搜索…` 不在屏上、结果头之下至少有一个**带分录金额标记（管理币种代码）**的节点的 bounds 与裁剪带相交、且应用窗口 bounds 与提交前相等；结果头未渲染、计数读不出或 `正在搜索…` 仍在屏上时继续采样，窗口 bounds 变了或裁剪带内没有任何带该标记的节点时判红（后者是「被测区域内没有可判定的内容」的 fail-closed 守卫，不是不变量）。不设耗时阈值（阶段验收设计 §3.3「沿用原判据，不新增耗时阈值」）。

**E3 V-8 载体。** 该终点由新建专用 rig 承载：自有 workflow、自有 AVD、一次 `am instrument` 只跑一条用例；用例类不进普通清单（登记在 `android_scale/inventory.py` 的 `EXCLUDED`），`61 例 / 17 类` 与两片划分不变。理由是样本只在「本进程首条用例」的前提下可写：用例必须先把 61,000 笔播种进应用自有稳定存储（重定向 context 的既有夹具对产品图不可见，普通 shard 的同进程前序用例又会拉起产品运行态），因此它需要独立进程与自己的一次派发。

**E4 V-7 复取。** P8-04 V-7 复用已落地的按需读数通道（`tools/python/android_scale/instrumented.py` 的 `ON_DEMAND_HOSTS`／`P804_EXPECTED_READINGS`），在固定候选上以既有 workflow 的 `instrumentation_extra_args` 重跑一次；该通道不新增键，历史设备读数不替代本轮复取。

**E5 不新增阈值。** 两组读数只登记数值、夹具、环境与终点，不判快慢、不设通过门槛；任一读数缺失即该组证据不成立。

**E6 无假绿。** 读数行缺失、重复、字段不全、区间不可判、采样为空或稳定态未达成，一律让 rig 的 gate 判红。gate 只从磁盘重算：转录（唯一一条用例、`OK (1 test)`、完成码 `-1`、退出码 0、无失败标记）、logcat 的**唯一**读数行（`fixture=61000`、`condition=fixed-note+tag+merchant0`、`renderFirstPageMs` 为有限正数、`firstSampleAfterSubmitMs` 为有限非负数、`samples >= settleSamples` 且 `settleSamples == 3`、`pageRows == 50`、`totalCount == 436`）、读数行的 `apk=` 与从磁盘重算的 app APK `sha256`、设备记录的 API 与 AVD 名。「未取到」不得当成通过。会话还要求证据目录在开始时不含上一次会话的工件（唯一放行 workflow 预写的 `host-apks.txt`，gate 不读它），残留的旧三件套不会被读成本次读数。

**证据模型。** 该终点是「像素相等 + 采样间隔上界」，与其他三类读数不可互换：搜索**端口的返回时间**是另一个终点（`D-311` 第 2 条把它登记为首轮唯一取得的读数），无障碍**语义树**只证明可达、并在本批里只用来确认被测区域确实是结果列表且渲染计数等于夹具构造清单，`gfxinfo`／framestats 在本仓的软件渲染器上返回不可换算值（`D-166` 系列）。本批的「确实」是断言而非措辞：语义树只在接受稳定态的那一刻读一次，要求结果头已渲染且计数等于清单、静态 `正在搜索…` 不在屏上、结果头之下至少有一个**带分录金额标记**的节点的 bounds 与裁剪带相交、窗口 bounds 与提交前相等（E2）。读数的时间分辨率同理按「采样间隔 + 提交派发到首采样的固定开销」表述，不把间隔单独当分辨率。因此 V-8 的两个终点各自登记，且不得相减或互相替代（阶段验收设计 §1.4）。

**边界。** 入 = 本条、新增的 `P802V8RenderInstrumentedTest.kt` 与 `P802V8RenderDeviceSupport.kt`、`tools/python/android_p802_v8.py` 与 `tools/ci/android-p802-v8.py`、`tests/python/test_android_p802_v8.py`、`.github/workflows/android-p802-v8.yml`、`tools/ci/python-shards.txt` 的一行、`android_scale/inventory.py` 的 `EXCLUDED` 一项、`docs/CONTRIBUTING.md` 的 rig 小节。出 = 产品代码／schema／迁移／DDL／既有测试期望／普通设备清单与分片／`docs/specs/archive/**`、`docs/ROADMAP.md`／阶段验收结论／`tools/python/android_scale/instrumented.py` 的既有键／`.external`。本批新类不进普通清单，故既有用例与两片划分不变。

**关联决定：** `D-363`、`D-365`、`D-311`、`D-166`、`D-304`（CI 预算与模拟器重试）。

## D-367 P8-07 阶段验收（P8 收口）

**状态：** 已登记（2026-11-26）。纯文档批：零产品代码／测试／schema／迁移／CI 配置／设备执行。本条记录阶段验收（阶段 8 收口），不改写任何切片判据，也不解散 `D-363` 的设计批准或宣布任何规格获批；设计批准、规格获批与阶段验收分列（`docs/specs/archive/2026-11-22-p8-07-stage-acceptance-design.md` §1.4、§6 第 8 条）。

**固定候选。** 固定候选 = `dfe98e2bf03aa1971da89e30e5f18834629ac086`（`main`，`#449` 的 squash 落地）。树 `c7bd0a11870b10beb16acd77522f91ae6b9a0f10`；`#449` head `b42536d9` 的树相同；「落地树 == PR 树」守卫 run `45815874792` success。`#449` 的 20 项检查为 19 `SUCCESS` + 1 `SKIPPED`（`Android instrumented fork fallback`，本条按此更正早前「20 项绿」的说法，VR10），四项必过 `Kotlin tests`／`Android compile`／`Python tests`／`Trace scan` 均 `SUCCESS`。八组强制证据全部在该 SHA 上取得，历史读数不替代。构建产物身份与设备面逐组登记于下段（`D-366` E1）。

**构建产物身份与设备面。** 八组的 app APK 与 test APK `sha256` 逐组登记：除 flow 1 与 V-7 共用同一份复用 APK 外，各组哈希互异——同一提交的多次构建并不逐字节可复现，因此身份按组记，绑定口径见本段末三条。

| 组 | run id | app APK sha256 | test APK sha256 | 设备面 |
| --- | --- | --- | --- | --- |
| flow 1 | `45815933353` | `c5820f514d698b3a55734e3d1bbc2b9b33b97de501c53ba3c4d0585de4790aab` | `a755e02b5f7ffb0bd710b579d2770a1f3f50c22f732b01d8f62a72a512080cc2` | AVD 名取工件 `shard.json.avd`（shard-1 `ul-instrumented-1`、shard-2 `ul-instrumented-2`）；API 36 / `1080x2400` / density 420 / x86_64 / font_scale：该 workflow 与工件均未登记，本记录不推断 |
| flow 2 | `45815940009` | `87cfcb45069c595870f8e5a4bb4c8eea8644de60a5081a6e10bbd05982d0ef27` | `3568654d8bd49acdecb870ee1b8baecbace51171f25f51fee3848db6a086ee63` | `ul-p807-q2` / API 36 / `1080x2400` / density 420 / font_scale 1.0 |
| flow 3 | `45815945534` | `e531e8f5b417e4e661dc61c858002fb57dee44e60d36894ba4101d8dea90202f` | `a6ae816cdfea9ae1cf360860bec2a1e0e888b203e32a5a3445513af94e3cd3f6` | `ul-p807-q2` / API 36 / `1080x2400` / density 420 / font_scale 1.0 |
| empty | `45816214260` | `b5301e39e75cce4996ae7d17290734f1aa53db4ef7d8dee36ee30faa9f3d0047` | `21800252a7c3f46fbaff4c86e99491278c3b5fb487eaff34c9cd77163a25b185` | `ul-fontscale` / API 36 / font_scale 1.3 |
| seeded | `45831309476` | `cf5bbc592f7e830fd4f8b445712fdc2695754257c597c7dc49291fd58b94c99a` | `8a79c9706d3d71ef715ea72b39706d34a31151bbc84125f8af2766573a2419b2` | `ul-fontscale` / API 36 / font_scale 1.3 |
| refund | `45819455920` | `aebaadf2d21d27e53cb46536381a65ddc45ec9bdf0e17cfcb6bdf9bc8054fd1f` | `33ed53255f7140c79a449d5df8410a31c8bcf7ff4305e0a721f24459d2976fea` | `ul-fontscale` / API 36 / font_scale 1.3 |
| V-7 | `45815969237` | `c5820f514d698b3a55734e3d1bbc2b9b33b97de501c53ba3c4d0585de4790aab` | `a755e02b5f7ffb0bd710b579d2770a1f3f50c22f732b01d8f62a72a512080cc2` | 同 flow 1（同一份复用 APK）；AVD 名取工件 `shard.json.avd`（shard-1 `ul-instrumented-1`、shard-2 `ul-instrumented-2`）；font_scale 同 flow 1：该 workflow 与工件均未登记，本记录不推断 |
| V-8 | `45815977376` | `8f3753637f9fec23570535d7f5477f66ae05443258c3cc4924f8357c8857fd41` | `a2851648d923ed4fc51883e50d80b7b65755f6baaf8e330cd0eef99d903cfeab` | `ul-p802-v8` / API 36 / `1080x2400` / density 420 / font_scale 1.0 |

①`flow 1` 与 `V-7` 的 APK 来自 `ci.yml` run `45813731846`（`source_sha=17700da7d46167073a7ef0656ac7c6541828c11c`，完整受控文件树相同），`provenance.json` 记录了 `build_origin` 与 `reused_from`。②三档 fontscale 各自的 app APK 哈希互异，其余各组亦互异，说明构建不是逐字节可复现，所以证据绑定看的是完整受控文件树相同，而不是 APK 哈希相同。③接受口径：以「完整受控文件树相同」为绑定口径接受这些 APK（与合并树守卫同一标准）。字号方面另记：`flow 1` 与 `V-7` 的字号无可追溯登记，故不作取值断言；其余六组的字号取自 `gate.json.configuration`／`host.json`。

**八组强制证据。** run id 与决定性读数逐字登记，不合并、不四舍五入。

| # | 证据 | run id | 决定性读数／结论 |
| --- | --- | --- | --- |
| 1 | Q2 流程一（导入 → 搜索 → 导出） | `45815933353` | shard 1 logcat：`P807-Q2FLOW1 PASS transactions=3 postings=6 exportAmounts=[-12.34,21.00,7.77] imported=01a217c0-81a4-7c3a-a3d3-f20ca9429327 amount=7.77 CNY`；两分片 34/34、27/27；`detail checkbox attempt=0/1/2` 重试留痕 |
| 2 | Q2 流程二（导入证据 → 对账 → 审计回看） | `45815940009` | `gate.json` `verdict=PASS`、`reasons=[]`、`flow=2`、`sha=dfe98e2b…`；case `P807Q2Flow2ReconciliationInstrumentedTest#theImportedEvidenceBindsToTheExistingPostingAndSurvivesAuditReentry`；`OK (1 test)` |
| 3 | Q2 流程三（手工退款 → 跨月报表 → 日明细） | `45815945534` | `gate.json` `verdict=PASS`、`flow=3`、`sha=dfe98e2b…`；case `P807Q2Flow3RefundReportInstrumentedTest#theManualRefundLandsInItsArrivalMonthAndReadsBackThroughTheDayDetail` |
| 4 | Q3 `empty` 档 | `45816214260` | 三屏 `status=success`／`accepted=true`；analysis：`focus-before id=3 found=true` → `focus-clear id=3 answered=false` → `focus-result id=3 accepted=true source=action`；`# service-info: … eventTypes=0x8820`；窗口内含 `Speaking fragment text="账本为空，还没有任何交易。"`；`home` 屏弹窗 `clears=2`／`quiet_after_round=4` |
| 5 | Q3 `seeded` 档 | `45831309476` | 两目标 `success`／`accepted=true`；`search-guide` required `输入条件后开始搜索`；`search-results` 的三项 required 是三个独立串：`对账样本转账`、`-12.34 CNY`、`对账样本账户 12.34 CNY`（只念一腿同样红）；片段逐字含 `；默认支付账户 -12.34 CNY；对账样本账户 12.34 CNY`；4 屏 |
| 6 | Q3 `refund` 档 | `45819455920` | `refund-entry` cmd 1 `支出腿金额 12.34`、`refund-confirmation` cmd 2 `继承分类：早餐`，两目标 `success`／`accepted=true` |
| 7 | Q5 / V-7 | `45815969237` | `rows=10000 … outcome=Accepted candidates=10000 sources=10000 evidence=10000 pageSize=10 formalLedgerRows=0`；`rows=10001 … outcome=BatchExceedsLimit actualAcceptedRecords=10001 persistedRows=0 formalLedgerRows=0`；基线 `rows=1000` |
| 8 | Q5 / V-8 | `45815977376` | `verdict=PASS reasons=[]`；`P802-V8R fixture=61000 … samples=6 firstSampleAfterSubmitMs=298.2 settleSamples=3 renderFirstPageMs=624.8 … pageRows=50 totalCount=436 schema=38`（字段顺序照读数行；`renderFirstPageMs` 为上界，见下「V-8 的上界」段） |

Q3 三档的候选身份：每档 `host.json` 的 `talkback.version=16.0.0.738667889`、`log_level=VERBOSE`、探针 `com.unifiedledger.android.test/…A11yFocusProbeService`。

**§6 八条收口清单逐条成立。**

1. **固定候选上的三条跨切片流程全部通过——成立。** 流程一 run `45815933353`（两分片自判 PASS；34/34、27/27、`failed=0`）、流程二 run `45815940009`、流程三 run `45815945534`（各 `verdict=PASS`、`reasons=[]`、`OK (1 test)`）。三条流程各从夹具的独立初态开始，拓扑见 `D-365`。
2. **六类强制证据满足、无未登记缺证（除第 6 条登记的两项例外）——成立。** 离线功能与失败恢复由三条流程承载；正式账本效果取每条流程的前后读回与八组表第 1 行的精确值（V-7 的 `formalLedgerRows=0` 归两组规模读数，不在此重复计入）；长账本可操作性（两组规模读数）取 `45815969237`（V-7）与 `45815977376`（V-8）；关键页面视觉与无障碍取 Q3 三档与各切片既有登记（按规格 §1.2 复用，`D-311`／`D-313`／`D-331`／`D-364`）。`P8-04` V-6 的确认腿由流程一逐项核对；模板写出失败的 CreateDocument 失败类型化仍以 `P8-05` 批 c 设备链（`12635a6f`，SAF 取消与中途写出失败）为原向量证据，不由流程一替代。
3. **§3.1 的云端真实 TalkBack 补证完成、旧披露保留——成立。** Q3 三档在 1.3× 下逐目标取得真实朗读（八组表第 4–6 行与候选身份行）；三档各带自己的环境块（见「六条披露」②）。`P8-00`／`P8-02`／`P8-03` 的旧结论与披露不因本轮补证改写。
4. **两组规模读数已记录且未引入新阈值——成立。** V-7 与 V-8 各在固定候选上取得一次（八组表第 7–8 行）；终点与采样口径沿用 `D-366` E2／E4，`D-366` E5 的不设门槛不变；V-8 只按上界登记（见下段）。
5. **`P8-06` 的先行条件——成立。** `P8-06` 已按 `D-364`（2026-11-24）收口：V-1…V-19 全 PASS，V-12 由设备 run `45233075019` 于落地 `412c9dbc` 取证。本条按 `D-364` 原文引用，不重述为新判据。
6. **R1/R2 记缺证、不记 PASS——成立（例外）。** 两项内容、不阻断的理由与闭合条件见下段；`D-363` 与本条、`docs/ROADMAP.md` 的收口与例外段同批落地，其余七条成立，故两项作为不阻断阶段收口的例外。
7. **tracked 交付的落地证据——成立。** `#449` head `b42536d9` 的四项必过均 `SUCCESS`，落地 `dfe98e2b` 的树 `c7bd0a11` 与 PR 树相同，守卫 run `45815874792` success；本条所在批的落地证据另以该批 PR 的四门与守卫为准。
8. **阶段验收以独立决定记录——成立。** 本条即该独立记录；`D-363`（2026-11-22）只记设计批准，规格获批按其自身状态句记录，三者不合并为同一结论（设计 §6 第 8 条）。

**`P8-05` R1/R2 例外登记（缺证，永不记 PASS）。** R1 = V-9 的真机 Excel／WPS 打开导出文件；R2 = V-8 的 TalkBack 对结果横幅与写出进度的语音宣告。两项保留设备证据登记（`docs/specs/archive/2026-11-15-p8-05-readable-export-device-evidence-registry.md`）的真机要求；本轮未取得合格真机证据，故记缺证、不记 PASS，也不以内容解析、语义树或模拟器替代真机（`D-363` Q4、规格 §3.2）。不阻断的理由：其余七条收口证据成立，且两项在设计与路线图同批落地后即为登记例外。闭合条件：取得合格真机证据后按原向量闭合；真机操作另需授权。

**被丢弃的七次红：归因与处置（VR1、VR2、VR3）。** 本条残余编号 `VR1`–`VR14` 取自独立核验报告的十四项，与 `P8-05` 的 `R1`／`R2` 无关（后两者是本条登记的 `P8-05` 真机例外）。七次红全部落在设施或设备面：无 `gate.reasons` 指向产品行为、无断言失败、无金额或账务读数异常；工件成立（gate 从磁盘重算）。逐条按 run 给红因，取代早前「三类设施红、`empty` 与 `refund` 各只出现一次」的说法——`empty` 的唯一红是构建侧插件解析、`refund` 的唯一红是通知弹窗，二者都不属于那三类。

| run | 档 | 决定性失败行（逐字片段） | 归因 | 处置 |
| --- | --- | --- | --- | --- |
| `45815952084` | empty | `- Plugin Repositories (could not resolve plugin artifact 'app.cash.sqldelight:app.cash.sqldelight.gradle.plugin:2.3.2')`＋`BUILD FAILED in 23s` | 构建基础设施（依赖解析瞬态） | 重跑成立 |
| `45815958051` | seeded 1 | `run: screen 'detail' step 1 (tap containing '对账样本转账') while navigating to marker '备注：对账样本转账': tap target '对账样本转账' (containing) is not in the accessibility tree`（同 job 三步构建均 `BUILD SUCCESSFUL`，无插件解析行） | rig tap-target 竞态第 1 次 | 重跑（**归因更正**：早前把它记成插件解析红，是事实错误） |
| `45815963658` | refund 1 | `refund-entry: TalkBack was not enabled for the speech pass: 'the Accessibility Suite notification prompt was still present after 4 rounds (waits 2 s, 4 s, 6 s, 2 consecutive quiet reads required)…'`＋`target '支出腿金额 12.34' records command id None` | 设备弹窗吞掉命令 | 重跑后绿（`45819455920`） |
| `45819448391` | seeded 2 | `search-guide: TalkBack was not enabled for the speech pass: '… notification prompt was still present after 4 rounds …'`＋`target '输入条件后开始搜索' records command id None` | 设备弹窗 | 重跑 |
| `45821926489` | seeded 3 | `run: screen 'search-results' step 0 (tap '提交搜索') while navigating to marker '搜索结果 ·': tap target '提交搜索' (equal to) is not in the accessibility tree` | rig 竞态第 2 次 | 重跑 |
| `45825033996` | seeded 4 | `run: screen 'detail' step 1 (tap containing '对账样本转账') …: tap target '对账样本转账' (containing) is not in the accessibility tree` | rig 竞态第 3 次 | 重跑（按本波自设的升级规则此时应改判 rig 缺陷、修 rig 后整波重取，实际继续重派） |
| `45828163106` | seeded 5 | `TalkBack's VERBOSE log-level route did not succeed: '… after 3 attempts (attempt 1=list-not-opened; attempt 2=list-not-opened; attempt 3=list-not-opened)…'`＋两屏 `TalkBack logged no utterance within 90.6 s / 90.1 s of being enabled (88 logcat reads)` | 设备面（TalkBack 控制路径，fail-closed） | 重跑后绿（`45831309476`） |

**噪声排除（VR2）。** `Emulator boot timeout: 300` 与 `ERROR | bad color buffer handle` 在**通过**的作业里同样出现（第五波 seeded `45799748714`、第六波 refund `45819455920` 与 empty `45816214260` 均可复现其存在），故不构成红因；本记录不登记其次数。它们既不列入失败归因，也不作设施红；真正的红只有上表七条。

**未硬化的 rig 竞态（VR4）。** `tap target … is not in the accessibility tree` 在同一候选上出现 3 次（两次在 `detail`、一次在 `search-results`），第 6 次（`45831309476`）才转绿。绿成立（工件支持：gate 从磁盘重算、两目标 success、两腿金额都在），但**不是干净通过**：点击目标前「重读至有界次数再点」的硬化未做，同形竞态仍是未修的 rig 缺口，本波自设的升级规则也没有按自己的条件执行。登记口径写死为：这是已知 rig 健壮性缺口下的第 6 次通过。

**V-8 的上界、四次同口径读数与分辨率（VR7、VR8）。** `renderFirstPageMs` 只按**上界**登记：分辨率 = 采样间隔 + 提交派发到首采样的固定开销。第六波实测步长 `≈108.9 ms`（`(624.8 − 298.2) / 3`），分辨率因此 `≈407 ms`（`108.9 + 298.2`），比标称 `sampleIntervalMs=50` 宽一倍以上；`sampleIntervalMs=50` 是请求间隔，不是实测步长。同一 rig、同一 61000 夹具、同一条件组与同一终点的四次读数：`279.6`（`45760232136`，`samples=3`、`completedIndex=0`）、`590.1`（`45769371092`）、`646.8`（`45799769031`，`samples=48`）、`624.8`（`45815977376`，`samples=6`）。`624.8` 不是最大值，登记未做挑选；两次运行的采样数（6 与 48）不合并成一个数。该读数**永不与端口基线 448.2 ms 相减**。

**Q3 的设备抖动、已加固项与残余（VR12）。** `empty` 档首屏受系统无障碍授权弹窗影响，settle 用满 4 轮上限、零余量（见「六条披露」①）。已加固三项：弹窗 settle 每屏最多 4 轮、间隔 2/4/6 s，需连续 2 次读不到该提示才放行；TalkBack 的 `VERBOSE` 日志级别路由最多 3 次，每次强制重读树并逐结局留档；命令级只对两类瞬态（弹窗刚被清、TalkBack 本屏刚就绪）以**新命令 ID** 完整重试一次，并在产物里记 `retry=1`。另记：`empty` 分析屏仍出现 `focus-target id=3 target=none reason=no-focusable-ancestor`（第五波的产品红签名之一），本轮转绿来自探针协议（`D-368`）与随后的朗读，不来自产品改动——本条不声称产品侧有改动。第五波台账里「已聚焦 ⇒ `ACTION_ACCESSIBILITY_FOCUS` 必返 false」曾被写成机制事实，本轮已证伪并作废（VR9，措辞按 `D-368`）。

**另需带进本条的六条披露（VR5、VR6、VR12、VR14）。** ①`empty` 的 `home` 屏动态弹窗在 rounds 1–2 读到 `prompt=true`、3–4 `false`，恰好用满 4 轮 settle 上限（读数见八组表第 4 行），零余量：下一次同类抖动即转红。②`seeded` 与 `refund` 的 `host.json` 环境块与 `empty` 同形：`sha=dfe98e2b…`、`font_scale="1.3"`、`api_level=36`、AVD `ul-fontscale`、TalkBack `16.0.0.738667889`，三档无空值。③被丢弃的第 3 次红（`45821926489`）的残缺工件目录只有一屏与三个 `host-*.txt`、**不含 `host.json`**，不得当作 seeded 组的证据目录。④flow 1 与 V-7 的 APK 复用 `ci.yml` run `45813731846`（`source_sha=17700da7`，树同为 `c7bd0a11`），`provenance.json` 保留 `build_origin` 与 `reused_from`；严格说 APK 字节不是由本候选构建，复用成立在「完整受控文件树相同」这一条件上。⑤就绪窗口内出现过 `TalkBack off` 片段（seeded 4 段、refund 3 段），就绪门判据只要求「TalkBack 已开口」，故仍绿；它属设备侧服务抖动，并解释同波 90 s 超时红为何出现又消失。⑥flow 1 的 `detail checkbox attempt=0/1/2` 到 `attempt=2` 才 `selection established`，是 rig 重试而非失败（八组表第 1 行已留痕）。

**读数登记的措辞更正（VR11、VR13）。** ①逐字引文：seeded `search-results` 的片段是 `… 备注 对账样本转账；默认支付账户 -12.34 CNY；对账样本账户 12.34 CNY`，只写两腿金额会漏掉「默认支付账户」一段。②指向：seeded 的五次红按 run 编号逐条列于上表，不再指向不存在的小节。本批不写 `local/` 台账；上述更正以本条为准，台账侧同步不属本批写面。

**rig 层与批 C 的残余（登记，不并入任何 PASS）。** `QI-1`／`QI-2`／`REV-c-21`／`QJ-2`／`REV-c-29` 均记缺证：其内容在 tracked 记录中无可追溯条目，本条不作内容断言。以上均不在本批补做。

**边界：** 入 = 本条、`docs/ROADMAP.md` 阶段 8 的收口与例外段、`docs/CURRENT_STATE.md` 的状态段、`docs/CONTRIBUTING.md` 的朗读通路措辞与 `D-368`。出 = 产品代码／测试／schema／迁移／CI 配置／设备执行／`local/` 台账／`docs/specs/archive/**`／`.external`；不改任何切片的产品行为、验收向量与已登记残余。

**关联决定：** `D-363`、`D-365`、`D-366`、`D-311`、`D-364`、`D-331`、`D-296`、`D-368`。

## D-368 朗读焦点接受证据的三条路径

**状态：** 已登记（2026-11-26）。纯文档批：不改探针、不改 `gate`、不改任何判据。本条登记「接受焦点结果」的可取证形态与请求协议，`docs/CONTRIBUTING.md` 的朗读通路一节按此措辞；`D-367` 的 Q3 证据按本条读取。

**判据（未改）：** 每个朗读目标须在唯一命令 ID 下得到一条**接受**的焦点结果，且 `speech-window-begin` 与 `speech-window-end` 之间存在属于本命令目标的要求片段；未取得、证据不属于本目标、片段缺失或金额错误均判红（`D-311` V-9、`D-313` V-14、`D-364` V-12 同一口径）。三条路径改变的是**证据形态**，不是判据。

**三条证据路径（读数行的 `source=`）：**

1. `source=action`：`ACTION_ACCESSIBILITY_FOCUS` 返回 true。
2. `source=accessibility-event`：动作返回 false 时，仍须在**动作之后**、上限 2.5 s、每 100 ms 轮询的有界窗口内等到属于本命令目标、且序号晚于动作前读数的 `TYPE_VIEW_ACCESSIBILITY_FOCUSED`；归属按文本或 bounds 证明，bounds 比的是**动作实际发出的那个节点**的 rect，不是屏表里的目标节点。
3. `source=focus-read`：窗口内没有事件时读平台当前 a11y 焦点，确为本命令目标**且本次命令确实移动了焦点**（`moved=true`）才接受；动作前平台已停在该目标、且清焦点也没把它拿走的读回只是同一焦点的再读，不构成移动证据。

**「动作返回 false ≠ 拒绝」的依据。** AndroidX 的实现里有一条「节点已持焦点时跳过事件并返回 false」的分支（探针注释记录了该出处），所以 false 本身不判红，裁判权落在路径 2 的窗口归属与路径 3 的移动证明上。但本条**不**把这条分支当成定律：第六波 `focus-clear answered=false`（焦点没被清走）而请求以 `source=action` 接受，说明 false 的成因不止这一支，「已聚焦 ⇒ `ACTION_ACCESSIBILITY_FOCUS` 必返 false」不作确定性事实（`D-367` 残余 VR9）。

**请求协议：先读、必要时清、再请求。** 先读动作前的平台焦点（`focus-before`）；仅当该焦点已是本命令目标时才清（`focus-clear`），清的回答不作判据；随后发出请求。清的作用是把动作后的读回变成「本次移动」的记录，而不是制造片段——片段仍须严格落在本命令的 `speech-window-begin` 与 `speech-window-end` 之间。三条路径都取不到证据时按 `source=none` 落「未取得」。

**未放宽的拒绝面。** ①三条路径都无证据 → 未取得、判红。②取得的事件或读回不属于本命令目标（文本不符且 bounds 不落在动作实际发出的那个节点）→ 判红，不降级为间接证据。③取得接受结果但要求片段缺席 → 判红。④片段出现但不在本命令窗口内（命令前已开始的朗读被记在 `begin` 之后）→ 判红。既有三类失败判据、`gate` 条目与 p806 档口径均不因本条放宽。

**与 `D-363`／`D-366` 的关系。** `D-363` 只要求 Q3 补证在固定候选上取得真实朗读，本条把「接受焦点结果」写成可复核的三种形态，不扩大其范围；`D-366` 的 V-8 终点与语义树接受条件属另一类证据，与本条三条路径互不替代（规格 §1.4）。

**边界：** 入 = 本条、`docs/CONTRIBUTING.md` 的朗读通路措辞、`D-367` 的 Q3 读数引用。出 = 探针实现／`gate` 判据／验收向量／阈值／`docs/specs/archive/**`／`local/` 台账／`.external`；不改任何代码或测试。

**关联决定：** `D-292`、`D-305`、`D-311`、`D-313`、`D-363`、`D-364`、`D-366`、`D-367`。

## D-369 Android 呈现专项：A「契约与呈现基座」批准

**状态：** 已批准（2026-11-27）。批准对象 = 新规格 `docs/specs/archive/2026-11-27-android-presentation-cleanup-design.md`（**approved**）。本批只做 A（契约与呈现基座），B 主 Tab、C 二级页面、D widget/图标仅作为后续批次契约写入规格，不是实施授权。A 的验证义务归 PR 的四项必过检查；本条不声称任何界面、PNG、语义树或 TalkBack 结果通过。

**决定：**

1. **专项范围 A–E 分列。** A = 纯显示投影、两 profile 选择点与设备取证配置；B = 主 Tab 呈现；C = 二级页面；D = widget 与图标；E = 固定候选上的设备验收与收口。E 另开决定收口，A 不代判。
2. **显示契约单一来源。** `ledger-application` 新增纯显示投影：`TransactionKind` 穷尽中文业务名；业务 `Instant` 统一转 `Asia/Shanghai`，发生时间与统计时间带角色、不互换；金额固定为「带符号金额 + 空格 + 币种代码」，精确 minor units，precision 0..18，`Long.MIN_VALUE` 从其十进制文本渲染，不转浮点；汇总标签统一 `净支出（含退款）`／`普通收入`／`结余`；空值区分未加载、失败、无记录、未分类、无对账资格与真实零。
3. **分类只按目录关联。** 用 `catalog_category.posting_account_id` 关联 `LedgerEntryRow.postings.accountId`，候选按稳定 `CategoryId` 文本升序、显式 first-wins；`QueryTransactionDetail`、`MonthlyBuckets`、`P806Folds`、`QueryRecycleBin` 四处对重复 `posting_account_id` 仍是 last-wins，差异登记为 C 批残余，本批不改这四处生产文件。输出保持 posting 原顺序，带稳定 ID、当前名与层级路径，同名二级带一级路径，未分类不猜。`LedgerEntryRow` 不加字段，不改 SQL/driver/schema/迁移。后续 tint 只按稳定 `CategoryId` 确定性映射，A 只给纯 helper/契约。
4. **首页后续契约冻结。** 主标题 = 非空备注 → 单分类显示名 → 中文业务类型；`#分类` 角标按 posting 原顺序最多三枚，更多显示其余数量；任何类型的真实 `ASSET`/`LIABILITY` 腿都按 posting 原顺序逐腿显示精确金额——转账、混合支付与普通支出都不把多腿相加成伪净额，单真实腿仍是一行——且这些腿与 `EQUITY` 腿不承担分类义务、不因没有 `posting_account_id` 被记成未分类；未分类只判 `EXPENSE`/`INCOME` 腿，目录缺失或账户未知 fail-closed；未实现占位保持禁用或静态说明；技术 ID、请求码与日志以后进入可展开技术信息区，事实与日志不删。
5. **横向占比为有理数。** 一位小数固定 half-up，不先转 `Double`；单分类恰为 `100.0%`；分母异常或溢出返回明确无图结果，并保留精确表。
6. **profile 选择点。** `P503App` 新增默认 `UiPresentationProfile = LEGACY` 参数并沿用 CompositionLocal；Android 组合根显式传 `ANDROID`，Desktop 组合根不传。纯函数默认旧输出，测试覆盖两 profile，不复制整套 UI。
7. **设备取证配置。** 字号机新增独立 `profile=presentation`（复用共享 P8-01 种子）与 `ui_mode=light|dark`（默认 light，驱动与 `gate` 都记录/比对）；已有 profile 的屏幕集合与既有屏幕/朗读判据不变，新增的 `ui_mode` 记录只比对配置、默认 light 不改变托管 AVD 的启动画面。八场景（普通支出、多分类、转账、多币种、空日、单分类排行、跨日界对账、技术折叠）以 `PRESENTATION_EVIDENCE_PLAN` 固定为未来配置；A 不声称 `profile=presentation` 的帧是验收结果。
8. **对 `D-301` 与 `D-311` 的修订口径。** `D-301` 所登记的 P8-00 规格 §2 六屏基线中尚未落地的显示差距（模板化类型、无币种金额、分类同名、空值混用）由本专项承接，不重开 `D-301` 的已交付结论；`D-311` 第 3 条登记为「源自既有流水行格式、不修」的裸 UTC 时间戳与日组/行内时区口径，纳入本专项的显示契约范围。两项都只约束后续呈现批，不追溯改写已完成批次的证据，也不把旧披露改成 PASS。

**不变量：** 零账务语义变化、零写入路径变化、零 schema/迁移/DDL、零新依赖；`.external` 保持只读；tracked 文件不写个人数据、绝对本机路径或代理痕迹；金额禁浮点。

**边界：** 入 = 本条、规格、`docs/PRODUCT_REQUIREMENTS.md` 的呈现条款、`docs/ARCHITECTURE.md` 的呈现指针、`docs/ROADMAP.md`/`docs/CURRENT_STATE.md` 的进行中登记、`docs/CONTRIBUTING.md` 的字号机调用措辞，以及 A 列出的实现与测试文件。出 = B/C/D 的任何界面、widget/图标、SQL/driver/schema/迁移、`.external`、既有测试期望与其他跟踪文档。

**残余（登记，不并入任何 PASS）：** ①`profile=presentation` 的八场景屏幕尚未齐全，当前只覆盖既有面，且新导航与 marker 未在设备上实跑；②分类色板色值未批准；③技术信息折叠控件未实现；④占比舍入后各行之和可能不等于 `100.0%`；⑤多币种占比只按单一币种分母，跨币种排序/合并不在范围内；⑥`QueryTransactionDetail`、`MonthlyBuckets`、`P806Folds`、`QueryRecycleBin` 四处的重复 `posting_account_id` last-wins 与本批 first-wins 的差异留 C 批统一，A 不改这四处生产文件。

**关联决定：** `D-301`（P8-00 呈现基线，本条承接未落地显示差距）、`D-311`（P8-02 收口，本条纳入其裸 UTC 披露范围）、`D-343`（报表与下钻设计，时间/期间口径）、`D-367`（阶段 8 收口）、`D-300`（阶段 8 改向 Android）、`D-305`（P8-00 验收先例）。

## D-370 Android 呈现专项：A–D 交付、E 未接受

**状态：** 已登记（2026-11-29）。纯文档批：不改产品代码、测试、工作流行为、`gate` 判据或任何验收结论；不把设备侧窗口失败记成产品缺陷，也不把本地诊断记成验收证据。

**背景：** `D-369` 的 A–D 四批已交付：A 呈现基座（#451，squash `d6d63b84`）、B 主 Tab（#454，`51821c05`）、C 二级页面（#453，`51db1c12`）、D widget 与 launcher（#452，`a2d076e3`）；E1 设备取证 rig（#455，`ad6531a5`）与 E2 屏幕覆盖（#457，`88f4958b`）亦已落地。当前取景集合 18 屏；八场景经 `PRESENTATION_SCENARIO_STEMS` 映射到 10 个 stem（技术折叠占收起与展开两帧），管理路线的 4 个屏另由 `PRESENTATION_MANAGEMENT_STEMS` 校验。两者是 E 的取证能力与屏幕覆盖，不是 E 的验收通过。E 的验收与收口按 `D-369` 第 1 条另开决定，本条不代判。

**对 `D-369` 第 7 条的取代。** `D-369` 第 7 条在 A 批时计划 `profile=presentation` 复用共享 P8-01 种子；自 `#455`（E1，squash `ad6531a5`）起，实现改为由专用 `P369PresentationSeedWriterTest` 写出独立的 P369 种子。`D-369` 保持原文作为当时的历史记录，不回改。

首轮设备轮次之后又有三项 rig 修复落地：

1. `#464`（squash `8633113d`）：展开的技术正文在两个 1.3 组合里都被拍成 9 px 的窄条。取景现在先以有界滚动到内容末端，再要求正文是展开开关行的直系下一个兄弟节点、且其真实矩形底边严格高于 ScrollView 视口边缘；被裁成 9 px 或贴边即判红。
2. `#465`（squash `28e27a27`）：系统「应用无响应」框此前没有守卫，它盖住应用（`light-1.0`）并在 `light-1.3` 被读成 TalkBack 开发者偏好页，该轮 `light-1.3` 的日志级别路由为 `not-obtained`（开发者偏好页没有暴露 `Log output level` 摘要），16 屏没有语音。rig 现在按结构识别该框，只按 Wait，回读确认后把每次清除记进 `system-anr.txt`，标题点名本产品时 fail-closed。
3. `#466`（squash `ed8be2bf`）：清框耗时不再吃掉一次 wait 自己的截止时间（每次 wait 按清框耗时回补、有界，上限 60 秒）；被清框吞掉输入的步骤重发一次，输入文本与 IME 收起从不重发；由清框造成的正文末尾超时不再读成原生滚动到底。

**最近一次 sweep。** `ed8be2bf` 上的四组合 sweep `46216790677` 四组均跑到完成：`sweep.json` failures 0，总耗时 4535.967 s。四组均未生成 `system-anr.txt`（该文件只在清除系统框或重发步骤时打开），即没有清除或重发记录；四组只有 `system-anr.xml`。`gate` 仍只有 1/4 通过，仅 `dark-1.3` 通过；本条不把该比例读成接近通过。

**剩余失败（按窗口签名逐屏记，不合并为「两类」）。** 四个组合的取景集合都是 18 屏；`dark-1.3` 零失败，其余三组共 33 屏未取得。窗口签名有四种，另有一条片段缺失：

| 组合 | `began more than one window` | `carries no begin stage` | `has no accepted focus result` | `never began a speech window` | `fragments-missing` | 合计 |
| --- | --- | --- | --- | --- | --- | --- |
| `light-1.0` | 14 | 2 | 1 | 1 | 0 | 18 |
| `light-1.3` | 0 | 5 | 1 | 0 | 1 | 7 |
| `dark-1.0` | 4 | 3 | 1 | 0 | 0 | 8 |
| `dark-1.3` | 0 | 0 | 0 | 0 | 0 | 0 |

逐屏归属：

- `light-1.0`（18 屏全部未取得）：`began more than one window`（14）= `presentation-detail`、`presentation-technical-collapsed`、`presentation-technical-expanded`、`presentation-multiple-categories`、`presentation-multi-currency`、`presentation-asset`、`presentation-account-flow`、`presentation-reconciliation`、`presentation-reconciliation-cross-day`、`presentation-catalog-management`、`presentation-catalog-categories-upper`、`presentation-catalog-categories-middle`、`presentation-analysis`、`presentation-calendar-empty`；`carries no begin stage`（2）= `presentation-ordinary-expense`、`presentation-catalog-categories-lower`；`has no accepted focus result`（1）= `presentation-search-results`；`never began a speech window`（1）= `presentation-home`，且只有 `presentation-home` 的重试行写 `the command never reached the probe`。
- `light-1.3`（7 屏）：`fragments-missing`（1）= `presentation-asset`（窗口已接受但 `the accepted window produced no TalkBack fragment`）；`has no accepted focus result`（1）= `presentation-catalog-management`；`carries no begin stage`（5）= `presentation-catalog-categories-upper`、`presentation-catalog-categories-middle`、`presentation-catalog-categories-lower`、`presentation-analysis`、`presentation-calendar-empty`。
- `dark-1.0`（8 屏）：`has no accepted focus result`（1）= `presentation-reconciliation`；`carries no begin stage`（3）= `presentation-reconciliation-cross-day`、`presentation-catalog-management`、`presentation-catalog-categories-middle`；`began more than one window`（4）= `presentation-catalog-categories-upper`、`presentation-catalog-categories-lower`、`presentation-analysis`、`presentation-calendar-empty`；`presentation-asset` 在该组通过。
- `dark-1.3`：18 屏全部成功，零失败。

**主导签名。** `light-1.0` 以 mid-window rebind（`began more than one window`）为主（14/18）；`light-1.3` 以 `carries no begin stage` 为主（5/7）；`light-1.3` 与 `dark-1.0` 合计也以 `carries no begin stage` 为主（8 屏，其余为 4 屏 rebind、2 屏无被接受焦点结果、1 屏片段缺失）。`light-1.0` 不是「整组命令通道丢失」：18 屏都是未取得，`the command never reached the probe` 只出现在 `presentation-home` 的重试行。

上述失败均未在本地 AVD 复现。该 AVD 经用户授权仅用于诊断，运行 provenance 为 `local-diagnostic`，`gate` 按其设计拒绝该 provenance。

**已登记、未修的 rig 限制：**

- `dump()` 的远端文件探针在 dump 失败时可能返回上一帧。
- `system-anr.xml` 会被后续帧覆盖；`system-anr.txt` 是唯一权威的清除记录，且 `gate` 从不读它。
- 抛异常的 settle 轮不写 settle 工件。
- 轮询级 ANR 上下文是一个常量字符串。
- `scroll_to_body_end` 仍无法区分长时间渲染停顿与原生滚动到底。

**决定：**

1. **E 未接受。** 本条不声称任何组合、屏幕或场景通过呈现验收；`gate` 1/4 是当前读数，不是结论。
2. **云端证据是唯一验收通道。** 本地 `local-diagnostic` 运行只作补充诊断，不是验收证据；本地未复现不能反证云端失败不存在。
3. **剩余工作是工作项，不是带日期的承诺：** 在设备侧定位并修复或明确吸收这些窗口失败；在固定候选上用云端四组合 sweep 取得四组 `gate` 全部通过；再按 `D-369` 第 1 条与规格 §7.4 另开收口决定。
4. **A–D 的交付结论不变。** 本条不改写 `D-369` 的批次批准、既有设备证据或任何已登记披露。

**影响：** `docs/CURRENT_STATE.md`、`docs/ROADMAP.md`、`docs/CONTRIBUTING.md`、`docs/PRODUCT_REQUIREMENTS.md` 与规格 §3.2／§7.4／§8 按本条同步状态；`D-369` 的正文与 A–D 的交付记录不回改；工作流文件只改注释与输入的人类可读描述，不改任何命令或输入定义。

**边界：** 入 = 本条、`docs/CURRENT_STATE.md` 的专项状态段、`docs/ROADMAP.md` 的专项阶段行、`docs/CONTRIBUTING.md` 的呈现证据已知限制段、`docs/PRODUCT_REQUIREMENTS.md` 的专项状态句、规格 §3.2／§7.4／§8、`.github/workflows/android-fontscale-sample.yml` 的注释与 `profile` 输入描述。出 = 产品代码／测试／工作流行为／`gate` 判据与 verdict／`.external`；不改任何既有验收结论。

**关联决定：** `D-369`（专项批准与 A–D 交付）、`D-368`（朗读焦点接受证据的三条路径）、`D-292`（焦点探针）、`D-363`／`D-367`（验收与收口先例）、`D-301`／`D-311`（专项承接的显示差距）。

## D-372 导入方向修订：默认宽松入账、整批授权、导入后可修复与整批撤销

**状态：** 已批准（2026-11-30 用户批准重新计划）。本条同时登记方向与已交付的持久化基底；后续实施批各自另登记交付事实。

**授权依据：** 用户在 2026-11-30 明确批准「微信/支付宝宽松导入与可修复闭环计划」，七项裁决逐条记录于下。计划正文（路由表、批序、验收公式）随该批准生效，但它是本条的实施分解，不是第二套权威：冲突时以本条与 `PRODUCT_REQUIREMENTS`／`ACCOUNTING_RULES` 的正式表述为准。

**决定（七项已裁决方向）：**

1. **范围**：先做微信、支付宝及其共用导入能力；招行、建行保持现有 parser 与准入行为。PDF、数字人民币、购物订单、AI/网络分类、后台监听导入、亲友代付财务关系、借贷自动识别、多币种换汇不在本方向内。
2. **默认宽松入账**：只要有可靠金额、时间与资金方向就形成可确认草稿；缺语义不再永久阻塞。缺腿转账与未识别的已结算类型默认按实际方向记普通收入/支出并带复核标记，事后可改路由。零金额、关闭且无资金变化、明确未发生的记录显示「无需入账/跳过」并计数。结构、金额、时间或矛盾事实错误仍硬拒绝。
3. **退款**：仅在提供者关系证据确定唯一原支出时形成 `REFUND_RECEIPT` 并继承原支出分类；否则经预览明示后形成普通收入「退款返款」并标记未关联原支出。金额或时间相似不构成证明；绝不静默修改原交易。
4. **批量授权**：所有正式入账仍须用户对当前路由快照的一次明确批量授权，逐项原子提交、可见部分成功、Unknown 暂停核对；没有静默自动入账。疑似重复默认不勾选，其余已解决路由记录默认全选，用户可整组改为仍然导入。
5. **旧记录可修复**：既有微信/支付宝 `incomplete` 候选可经追加路由决定入账；不删除旧候选、不改写来源事实、不把状态历史改回 `pending_confirmation`。
6. **整批撤销**：从会话进入「删除本次导入」，按批次整批执行。先用整批依赖预检（当前版本、批内依赖、批外修改/退款关联/对账依赖），任一阻塞即全批零写入并列出全部原因；通过后用既有 void 事实追加逻辑作废，零物理删除，候选保持 `confirmed`。依据[钱迹导入管理](https://docs.qianjiapp.com/other/import_guide2.html)：用户期待「删除该次导入的所有账单」而非半批；UL 以审计式作废与依赖预检实现同一意图，不复制其物理删除与余额另行覆盖。
7. **硬约束不变**：金额精确、真实账户、平衡分录、来源不可变、确认幂等、版本与审计历史。

**替代关系（明确取代，不静默改写）：**

- `PRODUCT_REQUIREMENTS` 原「来源事实不完整的草稿不可确认」「有疑似重复的草稿必须先完成人工处置后才可勾选」「系统绝不自动去重，也绝不自动入账」「批量确认 … 不承诺整批同时成功」四类表述中，与上述 2/3/4 冲突的部分由本条取代；「不自动入账」「逐项原子、可见部分成功」「重开恢复」仍保留。
- `D-146` 的 `R-Q10-3`（来源事实不完整一律不可确认、UI 不得编辑来源事实）与 `R-Q10-1`（疑似重复先审后勾，无默认排除）由本条修订：来源事实仍不可编辑，但缺语义行改由**追加路由决定**（新的 append-only 表，不改写 source）入账；疑似重复改为默认排除并允许整组明确导入。
- `ACCOUNTING_RULES`「导入的退款即使金额、账户和时间完整也默认保持 `pending_confirmation`」保持不变（仍需授权）；「超出或未能分配 … 不得静默变成普通收入」由本条限定：改为普通收入必须经预览明示与批量授权，不构成静默降级。
- `D-098` 的 raw identity、内容哈希只作诊断、claim-first 原子确认不变；`D-104`/`D-105` 的 `CONFIRMED_DUPLICATE` 阻断不变。

**本批交付（持久化基底，v38→v39，`38.sqm`）：**

加性新增九张非 `rgXX_` 产品表与 2 个索引、3 个 append-only 守卫触发器：`import_session`（`(ledger_id,input_ref)` 为会话身份，`live_intake` 必须有预期行数，`legacy_reconstructed` 不得声称未存储的历史）、`import_session_item`（会话内每一物理行的处置与勾选，含 parser 拒绝与未接治行）、`import_candidate_route_revision`（追加式路由决定，五种 `route_kind` 各对应一种决策形状，`previous_sequence` 链式且唯一 request）、`import_source_business_reference`（订单/转账关系只以加盐摘要保存，不存原始单号、商户或个人标识，不构成第二身份）、`import_mapping`（按提供者中立的语义族复用账户/分类选择）、`import_command_request`/`import_command_item`/`import_command_receipt`/`import_command_item_result`（一次授权一个命令、逐项冻结快照与逐项结果）。唯一改动的既有对象为 `import_candidate_decision_snapshot`：以 `ALTER TABLE … ADD COLUMN`（`31.sqm` 先例）追加尾列 `route_sequence INTEGER NOT NULL DEFAULT 0`，旧行读默认 0（= 旧单路由），表的两条 append-only 守卫触发器与外键原样保留，零重建、零回填。该列不加列级 CHECK——SQLDelight 的 `ALTER` 解析不认引用新列的 `CHECK`；非负由写入端口保证（`sequence >= 1` 的链式校验与唯一 request 约束仍在 `import_candidate_route_revision` 上）。

**边界：** 本批零产品代码、零 UI、零 parser 改动；不新增 `record_kind`／`candidate_kind` 值（未识别记录与通用资产退款的枚举扩展随使用它们的批落地，届时须重建受 CHECK 约束的表并保留全部后代）；不做 `incomplete → pending_confirmation` 迁移，不动既有行、既有 replay 与既有状态语义。备份恢复准入白名单随之加入 v38，双端各一处。

**验证路由：** 迁移边由 `D372ImportSessionMigrationV38ToV39Test`（fresh 版本、v38 数据保全与 `route_sequence=0`、fresh=migrated 全链、append-only 与形状 CHECK）与 CI 的 `verifyCommonMainLedgerDatabaseMigration` 覆盖；四个 required checks 与合并守卫照常。本机不重跑整套 Gradle。

**批 2a 修复边（v39→v40，`39.sqm`）：** 旧版 `incomplete` 修复此前无法落地——确认门已允许带路由的 `incomplete`，但 `import_status_history_transition_guard` 仍把 `incomplete` 视为终态，追加 `confirmed` 会撞原始 ABORT（不经 typed rollback）。本边按 `16.sqm` 先例 DROP 后重建该触发器：`incomplete` 仅在新状态为 `confirmed` 且同 `(ledger_id, candidate_id)` 存在 `import_candidate_route_revision` 行时放行；`incomplete` 转其他状态仍拒，`confirmed`/`rejected` 仍为终态，无路由的 `incomplete` 仍拒。除该触发器外零 DDL、零回填，fresh `Ledger.sq` 终态定义与本边逐字节一致。证据为 `D372RouteRepairMigrationV39ToV40Test`（fresh 版本 40、v39 有路由修复可追加、无路由仍拒、终态不变）与 CI 的 `verifyCommonMainLedgerDatabaseMigration`。当前版本字面量随之升到 40（含三处设备侧字面量与两份 font-scale seed 注释中的版本措辞），备份恢复准入白名单双端各补 `39L`——上一批（v39）漏补自身版本，v39 备份此前会被类型化拒收。正式状态文档（`docs/CURRENT_STATE.md` 与 `docs/ARCHITECTURE.md` 仍写 v39／38 个迁移文件；`README.md` 与 `docs/PROJECT_MAP.md` 同样仍写 v39／38 个迁移边）按 D-160 先例归独立 A-DOC 同步批，本批不改、在此登记为残余。

**批 2a 残余（UI 切片，不在本后端修复批内改；分批表里的「批 2b」是另一件事，勿混用）：** 确认路径的 ID 来源与形状判定仍不同源——`SqlDelightImportSpineStore` 以决策形状（`mixedFields != null`）决定期望过账数，而 `P503ImportBatchPresentation.importConfirmUseCaseFor` 按候选 kind 选用例（`mixed_payment → mixedPayment`），两个组合根都为其注入 3 个过账 ID。于是 `mixed_payment` 候选上的普通路由确认带来 3 个 ID、门要求 2 个；本批只把该情形的诊断从 `SPINE_REFERENCE_INTEGRITY_VIOLATION` 改为 `SPINE_DECISION_KIND_MISMATCH`（fail-closed 零正式效果），并按决策形状与 ID 来源同源整治留待 UI 切片。同批须让 `importConfirmUseCaseFor` 对 `transfer_flow_missing_leg` 返回用例：该 kind 正是修复路径服务的候选，当前返回 `null` 使其无法从 UI 确认。`SqlDelightImportRouteStore` 与 `ReplaceImportCandidateRoute` 目前未接入任何组合根（`android-app/src/main`、`desktop-app/src/jvmMain`、`app-ui/src/commonMain` 均无引用），因此「无 kind 门的路由」在产品里还不可达；UI 切片须先定候选 kind 与路由形状的判定归属，再接入该 store。该缺口不止是 ID 数量：有路由时 `credit_expense` 与 `mixed_payment` 的支付方式/混合腿门被整体绕过，路由到 `ordinary_expense` 会记成普通资产支出而信用腿静默缺失；本批新增的方向门只拒反向 kind（出账行上的收入路由），对这些出账行上的信用/混合候选不做拦截。

**实施登记（批 2 后端切片）：** 已合并为 `de957f38`（#471，落地树 == PR 树，`Merge tree guard` zero action）：`ImportRouteRevision.kt` 冻结 `ImportRouteKind`（`ordinary_expense`/`ordinary_income`/`account_transfer`/`refund_fallback_income`）、形状谓词、`ReplaceImportCandidateRoute` 与 `ImportRouteRevisionCommitPort`；`SqlDelightImportRouteStore` 以 claim-first 追加修订、事务内解析下一个 `sequence`、等价重放按**整条形状**（candidate、kind、category、funding account、from/to、review flags）比对后返回原序号，同 id 任一项不等按 `SPINE_REQUEST_IDENTITY_CONFLICT` 拒绝；`SqlDelightImportSpineStore` 的确认门改为「有路由即按路由形状判定，无路由保持原冻结门」——`incomplete` 仅在存在路由时可确认，`transfer_flow_missing_leg` 因此可由路由正式化为普通支出，新增 `SPINE_ROUTE_SHAPE_INVALID`/`SPINE_ROUTE_NOT_AUTHORIZED`/`SPINE_ROUTE_SEQUENCE_STALE`/`SPINE_ROUTE_DIRECTION_MISMATCH` 四码（第四码在路由追加与确认两处强制「账务效果随行实际方向」：`ordinary_expense` 仅接受 `out`，`ordinary_income` 与 `refund_fallback_income` 仅接受 `in`，空 token 一律关闭失败，`account_transfer` 两侧同源不持方向主张）；有路由而调用方未点名序号按 `SPINE_ROUTE_SEQUENCE_STALE` 关闭失败，确认快照的 `route_sequence` 写入授权修订序号（无路由写 0）并纳入同请求重放的等价比较。`refund_receipt` 路由与通用资产退款确认形状仍不在本切片；`import_request.operation` 未扩枚举，路由请求沿用 `confirm_candidate` 操作类（重放以路由表自身 request id 判别），扩枚举须重建含多个子表的 `import_request`，延后到同时触碰那些子表的批。

**实施登记（批 2c 代码切片）：** 本切片把既有候选修复的读面、授权快照与两道资金形状门接上，零 DDL（schema 仍 v40）。`ImportReviewRow` 增加 latest route 投影（`sequence`、kind、分类、资金账户、两腿、review flags）与会话行事实（`session_default_selected`、仅在 `review:` 前缀时暴露的 `session_review_marker`、`session_format_id`）；`Ledger.sq` 的 whole、ledger page、session page、detail、targeted IDs 五条读按同一投影列取数——route 用 `(ledger, candidate, max(sequence))` 主键等值 LEFT JOIN 保证一行基数，会话行按主键 `(ledger_id, input_ref, record_ordinal)` 等值 JOIN，并以 `source_id` 作为额外谓词确认归属，取 `selected`/`diagnostic_code` 并由同一会话取 `format_id`；`SqlDelightImportReviewReadAdapter` 的五个 mapping 同步。路由追加门与路由确认门都拒绝 `credit_expense`、`credit_repayment`、`mixed_payment` 与 `NO_FUNDS`（`SPINE_ROUTE_NOT_AUTHORIZED`，零写入、零正式 ID，seed 直接写入同样被确认门拒绝）；追加门另要求金额为正、币种过 `CurrencyUnit` 规则、时间可 `Instant.parse`、方向为实际 `in/out`，且只有正向状态 token（`settled`、`对方已退还`、`已全额退款`、`已退款`）证明结算——`funding_state=SETTLED` 本身不构成证据；确认门对既有缺事实行维持 `SPINE_CANDIDATE_INCOMPLETE` 的优先诊断，再对无结算证据的路由拒绝。app-ui 的 `ImportBatchItem` 在授权冻结 route（含 `sequence`）或无路由 draft 与不可变 hash，派发与 Unknown 重放共用该快照，新的路由／改后的草稿不再参与授权推导；默认勾选按会话行 `selected` 与权威 duplicate 状态逐页播种（`DEFERRED`／`CONFIRMED_DUPLICATE` 默认不选，已解析路由此前视为待决定，用户显式选择/取消优先）。

**批 2c 详情节与双端接线：** 候选详情在既有表单链路内新增显式的「保存修正路线」动作（复用同一批真实资产账户与按方向匹配的分类选择器），写入一次追加路由，使用独立于重复审核的专用单飞门，并在请求中携带调用方观察到的 latest sequence（无路由为 0）由 store 在 claim 事务内原子比对（Long 域，不窄化），过期意图按 `SPINE_ROUTE_SEQUENCE_STALE` 零写入拒绝；该期望纳入同 request 重放的等价形状（须等于存储的 `previous_sequence ?: 0`），未携带期望的旧调用保持兼容；host 在同一 lease 内写后只回读该候选的详情与重复比较、把新行合并回当前列表（不重读整个账本，保持游标与选择范围），晚到的结果按候选 id 只落到同候选详情或列表。Android 与 Desktop 两个组合根都装配 `SqlDelightImportRouteStore`／`ReplaceImportCandidateRoute` 与独立 request id 源；`DesktopImportBatchConfirmationCompositionRootTest` 新增缺腿→追加路由→真实 use case 正式入账的真图向量。旧版（2b 前）微信候选保存的 11 个已批准正向状态 raw token 纳入结算证据白名单，仍不允许仅凭通用 `settled` 认定银行外来源；已确认重复、已用于对账与 NO_FUNDS 不提供修复入口。

**批 2c 重启残余（交接批 5）：**重开恢复归批 5，口径已收敛：保存勾选、映射与待提交决定；重开时从逐项 receipt 与候选状态恢复已落结果，剩余项须用户显式重新授权（D-146 Q09.3/Q10.2）——不承诺跨进程继续原授权。进程内 Unknown 仍按本切片的原请求与冻结快照重放。

**实施登记（批 3，schema v40 不变）：** 支付宝日常分类开放为普通收支，已结算但未识别的类型显示复核标记；支付方式未知本身不拒行，信用、混合与未证实的资金腿继续走各自的门。缺少可靠方向的账户存取与未证明本人承担的亲友代付继续待复核。微信零金额和明确关闭且无支付方式的合格行记为无需入账；已结算的缺腿转账保留原来源类型以匹配既有重复记录，候选按已知方向提供普通收支草稿并提示复核。红包收支仍保留本轮不支持的边界，已核实的原支出和退款到账形状按各自口径处理。

**批 3 退款：** 微信以入向、`-退款` 和明确成功状态（含受限的部分退款金额形态）证明到账；支付宝资产退款使用已确认的到账形状，信用退款仍走专用路径。退款来源保持 `incomplete`，参加精确重复匹配但必须另存明确路线再批量授权。详情和追加/确认共用原支出派生：唯一可信且有效的单分类原支出可关联，未唯一关联时明确提示按普通收入「退款返款」，币种、精度或容量不成立则待复核。授权后证据变化，拒绝该项并允许重新复核，不替用户切换路线。两端用相同的关联退款工厂；进程内 Unknown 仍重放原授权。路由修订存原交易，确认快照以 `route_sequence` 指向该修订，保留继承分类和到账账户。容量与作废依赖统一读取当前有效的手工、信用及关联导入退款，按确认使用的修订序号识别导入关系。

**批 3 证据边界：** 关系匹配只读同提供者格式和同一账本内已存的可信摘要；尚未证明个人导出的账户范围与原交易引用契约，因此本批不从原始单号猜测关系，也不承诺真实账单的自动关联率。合成关系、额度、拒绝零写入和等价重放由真库向量覆盖，真实分布归批 5 验收。

**关联决定：** `D-043`、`D-098`、`D-099`、`D-100`、`D-104`、`D-105`、`D-107`、`D-108`、`D-112`、`D-113`、`D-143`、`D-146`、`D-148`、`D-312`、`D-348`。

**后续登记（2026-12-07，D-372 批 9 / PR #482）：** v41 恢复准入的 A04 往返等价腿已取得 jvm 严格迁移层证据——`P708RestoreRoundtripEquivalenceTest.aV41LibraryMigratesStrictlyAndKeepsEveryOwnerRow` 以真 v41 库（user_version 41、guard 2/0）种入 19 张 owner 表后经 `migrateIsolatedSnapshotStrictlyOn(41→42)` 严格迁移，断言 `Migrated(41,42)`、FK/integrity/domain 与逐表行数/全列值不变；`RESTORE_SUPPORTED_SOURCE_VERSIONS` 中 41 的往返等价条件据此收口（设备层恢复路径沿用 P706 既有设备 run）。本条不改写任何历史正文。

## D-373 Android 呈现专项：E 按用户裁决收口（未发现产品缺陷，云端窗口失败明确吸收）

**状态：** 已批准（2026-12-08，用户裁决）。纯文档批：不改产品代码、测试、工作流行为、`gate` 判据、取证 rig 与 `.external`；不改写 `D-369`／`D-370` 正文；不把任何未取得的屏记成通过，也不产生新的设备 PASS。

**授权依据：** 用户在 2026-12-08 明确裁决 E 收口，并以其对当前事实的判定「软件没有 E 要验收的缺陷」作为前提之一。

**对 `D-370` 第 1 条与第 3 条的取代。** 本条在**本专项内**取代 `D-370` 第 1 条（E 未接受）与第 3 条（在设备侧定位并修复或明确吸收、再重跑云端四组合 sweep、四组 `gate` 全部通过后另开收口决定），改以「已登记缺证与明确吸收」收口。第 3 条末句所指的「另开收口决定」即本条，授权来自 `D-369` 第 1 条。`D-370` 第 2 条（云端证据是唯一验收通道）与第 4 条（A–D 交付结论不变）保持有效：本条不把 `local-diagnostic` 升为验收证据，不改变任何 `gate` 判据，也不改写 A–D 的交付结论。

**事实基础（读数原样取自 `D-370` 与本地进度记录，本条不复写逐屏清单）：**

1. **33 屏的失败签名全部落在语音取证链。** 四组合 sweep `46216790677` 有 33 屏未取得（18+7+8），其窗口签名是四种加一条片段缺失：窗口重绑、无 begin 段、无被接受的焦点结果、从未开始朗读窗口，另有 `fragments-missing`；33 屏的终态全部是这些语音签名，`D-370` 未记录任何屏在金额、必需文案或标记（`marker`）判据上失败。
2. **更早一轮的机械全绿被逐图复核判定为取证缺口。** sweep `46165535777`（`#463` squash `5c551539`）四组机械 gate 全过，但逐图复核发现两个 1.3 组合的技术信息展开帧都只有标题、没有那 8 条可见事实行（`PRESENTATION_TECHNICAL_ROW_COUNT = 8`，`D-370` 记这两个 1.3 组合里的展开正文都被拍成 9 px 的窄条）；修法是先真实点击、再有界滚动、后取景，对准 rig 而非产品 UI，该修法是 `#464`。
3. **其间两轮已由原始件归因。** sweep `46182410748`（`8633113d`）里，`light-1.0` 的等待帧与 `light-1.3` 的偏好页帧是系统「应用无响应」框，`dark-1.0` 的失败帧是滑动前的分类管理帧，`dark-1.3` 是 7 条窗口级失败；当时的判定是四项均非产品 UI 缺陷，随后由 `#465`／`#466` 在 rig 侧加固。中间一轮 `46202357780`（`28e27a27`）的 `dark-1.0` 整组 gate 通过，`light-1.0` 在 BACK 步骤清 9 次弹窗后中止、两个 1.3 组合各有 1–2 条 `fragments-missing`。
4. **本机同 APK 的观察支持这个判定。** 本机 6 次跑中 5 次达到 18/18（另 1 次 18 屏但 14/18 窗口，同 SHA 复跑即 18/18）；该数只存在于 ignored 本地记录，provenance 是 `local-diagnostic`，按设计不作验收证据，只作诊断观察。`D-370` 第 2 条仍有效：本地未复现不能反证云端失败不存在；该观察只支持「非稳定复现」这一读法，签名归因本身来自 `D-370` 的逐屏表。
5. **口径。** 上述支持「未发现产品缺陷」，不构成「已证明不存在产品缺陷」。

**决定：**

1. **E 收口。** 本专项按用户裁决收口；收口不再以「四组合 `gate` 全绿」为前提。
2. **33 屏按明确吸收登记为残余 `E-RES-01`。** 逐屏窗口签名与计数仍以 `D-370` 为准；不记 PASS、不并入任何通过结论。
3. **已登记读数与残余不改写。** `gate` 1/4（仅 `dark-1.3`）、四组均跑完且 `sweep.json` failures 0、总耗时 4535.967 s，以及 `D-370` 列出的五条已登记未修 rig 限制，全部原样保留。
4. **A–D 交付结论不变。** `#451`／`#454`／`#453`／`#452` 的交付与 `D-369` 的批次批准不变。组级 `gate` 只到 `dark-1.3`；逐屏层面未列入失败清单的屏数（清单补集，不构成逐屏通过）为 `dark-1.3` 18、`light-1.3` 11、`dark-1.0` 10（`presentation-asset` 在该组通过）、`light-1.0` 0。`ed8be2bf` 的逐图视觉复核未进行，随 `E-RES-01` 一并闭合。
5. **闭合路径。** `E-RES-01` 在固定候选上取得云端四组合 `gate` 全绿并完成逐图复核后按原判据闭合，不改写本条。
6. **验收权威不变。** 云端仍是唯一验收通道；本地诊断通道的双因素开关、`provenance` 写入与 `gate` 早退分支保持原样。

**不变量：** 零产品代码、零测试、零 schema／迁移／DDL、零工作流与 rig 行为变更、零新依赖；`.external` 只读；tracked 文件不写个人数据、本机绝对路径或代理痕迹。

**边界：** 入 = 本条、`docs/CURRENT_STATE.md` 的专项状态段、「未完成门槛」与「唯一下一步」、`docs/ROADMAP.md` 的专项段、`docs/PRODUCT_REQUIREMENTS.md` 的专项标题与状态句、`docs/CONTRIBUTING.md` 的已知失败段、规格 `docs/specs/archive/2026-11-27-android-presentation-cleanup-design.md` §7.4 的执行状态与 §8 第 1/3/5 条的指针。出 = 产品代码、测试、`gate` 判据与 rig、工作流行为、`.external`、`D-369`／`D-370` 正文与任何既有验收结论。

**残余：** `E-RES-01`（33 屏：`light-1.0` 18、`light-1.3` 7、`dark-1.0` 8；签名分布见 `D-370` 表；`ed8be2bf` 的逐图视觉复核同归此项）；`D-370` 的五条已登记未修 rig 限制原样保留；`D-369` 残余 ① 的屏幕覆盖已成立（八场景映射到 10 个 stem、18 屏，marker 已在 `46216790677` 实跑）、缺的只是设备证据，归 `E-RES-01`；②④⑤（分类色板色值、占比舍入、多币种占比分母）仍按原登记；③（技术信息折叠控件）已由 C 批交付、⑥（四处 last-wins）已由 C 批统一消除且无遗留条目；③ 剩余的真实 TalkBack 逐目标证据归 `E-RES-01`。

**关联决定：** `D-369`（专项批准与 A–D 交付）、`D-370`（A–D 交付、E 未接受；本条取代其第 1 条与第 3 条的本专项适用）、`D-368`（焦点接受三条路径）、`D-216`（本地诊断通道口径）、`D-301`／`D-311`（专项承接的显示差距）、`D-367`（阶段 8 收口）。

## D-374 Android 按 iOS-HIG 设计系统重做：视觉与交互规格批准（S0）

**状态：** 已批准（2026-12-09；用户「开批 S0」）。批准对象 = 新规格 `docs/specs/archive/2026-12-09-android-hig-visual-system-design.md`（**approved**）。本条只批准取值与形态契约；S0 本身只交付文档，不授权任何实现批次的合并，S1–S5 按本条 §决定 9 的工程门逐个交付。

**背景：** 2026-12-08 起 Android 端先做设计系统（token + 组件层），本地预览 `local/design/ios-hig-design-system.html`（Git 忽略，24 页）由用户逐轮裁决成形；2026-12-09 用户批准把它转成实施任务书，并在「开批 S0」时批准把任务书转成 tracked 规格。预览的视觉取向 = Apple iOS 27 / Liquid Glass，保留 Android 平台义务；显示口径沿用 `D-369` 不动。

**决定：**

1. **规格是实施期唯一取值来源。** `docs/specs/archive/2026-12-09-android-hig-visual-system-design.md` 逐表转写预览的色板、字号、间距、圆角、尺寸、材质档位与滤镜、动效、组件、六屏版式、第 24 页 8 步与状态机、平台义务。预览文件不进仓库，实现与测试不得依赖它。
2. **范围 = 一次做完全部页面。** 外壳 + 六屏 + 全部流程页 + 设置/关于；Android 单独一层，桌面保持 P8 呈现、不逐屏验收（共享代码编译由 CI 保证）。
3. **第 24 页 1:1 复刻。** 原型能点的入口与流程在实机可走；状态模型为 3 根屏 + 13 推入屏 + 1 模态屏，返回顺序「抽屉 → 第二层 Sheet → Sheet → 弹出页面」。自动演示与「重置数据」只进 debug 构建、不写演示数据。
4. **记账入口 = Sheet + 数字键盘。** 六类全部进 Sheet，金额按整数分累计，保留类型化确认页；其余交互（脏关闭、叠层账户选择、结果页「再记一笔」）按规格 §9.14–§9.15、§10.4、§12.1。
5. **玻璃完整还原。** 四挂载点（工具栏、Tab 栏、Sheet 顶栏/抓取条、底部操作条）、五档透明度 + 实色回退、`backdrop 2.0.1` 的 `lens`/`blur`/`vibrancy`；不嵌套玻璃，页面内容不进采样源。
6. **字体与图标无授权风险。** 只用系统字体；不使用 SF Pro / SF Symbols；图标自绘 35 枚 `ImageVector`。
7. **颜色取舍随本条批准。** 8 槽分类色板（按稳定 `CategoryId` 确定性映射，纯函数不持久化）与金额配色（支出 `label`、收入 `positiveInk`、转账 `label2`）由本条批准，据此解除 `D-369` 残余 ② 的色值待批状态（`D-373` 正文不改，其残余表述保持原样）；首 Tab 文案保持「首页」，「账目」只是预览文案。
8. **返回 = 系统预测返回。** 不自建左缘手势；`commonMain` 只提供 `HigBackProgress` 与 `P503App(higBackBridge = …)` 参数，Android 根用 `PredictiveBackHandler` 接线，桌面根不传、行为不变。
9. **交付与门禁。** 六项交付：S0 文档批 + 五个实现切片（S1 设计基座、S2 外壳/设置/材质、S3 六屏与记账 Sheet、S4 其余流程页、S5 证据收尾）。每切片一个 writer 工作树 → 独立 reviewer → distinct verifier → 主代理核对 → PR → 四项必过（`Kotlin tests`、`Android compile`、`Python tests`、`Trace scan`）→ squash 合并 → 合并树守卫零动作；切片之间不设用户裁决门，只设工程门（计划书 §12）。
10. **五项入口落地取代 2026-12-08 的预览专用裁决。** 再记一笔、借贷头寸、商家累计、按标签/商家浏览、首页每日合计进 `app-ui`；有既有投影则接线，缺则补只读投影，零 DDL、读失败 fail-closed。
11. **设置三项为真功能。** 外观（跟随系统/浅/深）、金额掩码、玻璃档位经 `AppearancePreferences` 持久化；掩码只改显示，不进数据、导出、日志、语义树。

**取代与保留：** 取代 `docs/specs/archive/2026-11-08-p8-00-visual-nav-baseline-design.md` 的 §2/§3（Android 端的暗色六屏与暗色 token）、`D-301` 第 4 条在 Android `HIG` 设计族内的适用、`D-136` 第 2 条的玻璃参数与「挂点唯一」、2026-12-08 的五项入口预览专用裁决。保留：`D-134` 的两件式封装结构与库符号不外泄、`D-306` 的自采样改实色面结论、`D-369` 全部显示契约及其余残余、`D-301` 的三 Tab / 导入入侧栏 / 净资产按币种分块、`D-373` 的 `E-RES-01`。`P8Tokens.kt` 保留为纯数据层（`p8Tokens` 的取值来源，桌面与 `LEGACY` 组合继续消费），`theme/glass/Glass.kt` 到 S5 由 `HigGlass.kt` 接管后删除。

**不变量：** 零账务语义、零写入路径、零 schema/迁移/DDL、零新增第三方依赖；`D-369` 的字符串与格式不变，1,652 条呈现断言不改；金额端到端整数分；`.external/` 只读；tracked 文件不写个人数据或本机路径；生产构建无演示开关。回退 = Android 组合根一行改回 `P8`。

**边界：** 入 = 本条、新规格、`docs/specs/archive/2026-11-08-p8-00-visual-nav-baseline-design.md` 的状态标记、`docs/CURRENT_STATE.md`／`docs/ROADMAP.md`／`docs/PROJECT_MAP.md` 的登记，以及 S1–S5 各自获批的写入范围。出 = 账务与查询语义、schema/迁移、`.external`、`D-369` 正文、`D-373` 的验收结论、桌面组合根与桌面呈现。

**残余：** 预览的未核项随规格 §2 与 §17 登记（语义色与四级 fill 未在 2026 版 HIG 逐项复核、未标 measured 的间距圆角为惯例值、玻璃滤镜为参数近似）；日历格在预览中无网格样例，按 HIG 与既有行为重排；「借贷账户」仍是禁用占位；多账本、同步、自动锁定仍只是静态说明；`E-RES-01` 原样保留。以上均不并入任何 PASS。

**关联决定：** `D-369`（显示契约与承接关系）、`D-301`（P8-00 基线，本条取代其第 4 条的 Android 适用）、`D-136`／`D-134`／`D-306`／`D-307`（玻璃参数、封装结构、自采样结论与敌意样本义务）、`D-373`（呈现专项收口与 `E-RES-01`）、`D-302`（CI 四项门禁与文档快路径）。

---

## D-375 Android 界面修订：组件库风格外壳与导航（取代 D-374 的外壳、材质、图标与取值部分）

**状态：** 已批准（2026-12-11；用户逐条确认 17 项决定后开工）。批准对象 = 新规格 `docs/specs/archive/2026-12-11-android-visual-shell-revision-design.md`（**approved**）与活动计划 `docs/ANDROID_UI_REVISION_PLAN.local.md`。

**背景：** 用户看 `D-374` 交付的实机截图后提出九处不满：顶栏与底栏发白的光带、顶栏过高且大标题落在栏外、胶囊 dock 悬浮形态与选中蓝斑、滚动时 dock 收成菱形按钮、账户页组头与卡片相挤、月份行不居中、抽屉过宽且底层不压暗、说明性后缀与占位入口。逐条问清后定下 17 项决定。

**决定：**

1. **许可不变。** 参考项目 `chenaizhang/KernelSU-Style-UI-Kit`（GPL-3.0）只作观感参照，代码零复制；本批不新增 GPL 代码、不新增 `LICENSE`。玻璃 dock 从组件库仓库示例（Apache-2.0，上游 `Kyant0/AndroidLiquidGlass`）改写，保留版权头与 SPDX 行。
2. **组件与主题用第三方 Compose 组件库 0.9.4**（Apache-2.0）：组件库的 ui、blur、icons 三个模块。卡片、行、开关、弹层、主题色、字号、图标都由它提供。这是本专项第一个新增第三方依赖，登记在此。
3. **不要顶栏。** 汉堡与账户页「＋」是悬浮玻璃圆钮，页面大标题留在内容里。
4. **dock 悬浮、常驻展开**，滚动时不收起；最小化形态与菱形按钮删除。
5. **抽屉宽 240dp**，打开时底层压暗 50%。
6. **账户页组头在卡片外上方**，小字灰色，与卡片间距 8–12dp。
7. **「刷新目录」移到「账户与分类管理」页。**
8. **月份行统一**：与卡片对齐、月份居中、箭头加大加亮；日历图标只在首页。
9. **二级页形态**：搜索、标签/商家浏览、收支日历、预算配置用 Sheet；商家累计、本期全部明细、借贷头寸、账户流水、回收站、备份与恢复、导出账目、导入账单用推入；抽屉「账户与分类管理」关抽屉后直接推入；推入页隐藏 dock。
10. **转场、点击反馈、返回以参考项目与组件库的做法为准。**
11. **记一笔未保存时，返回或取消先确认。**
12. **走法**：先做外壳三件，每轮给模拟器截图，用户说对了再铺页面。
13. **说明性词语不进应用。** 抽屉后缀（「专项另行设计」「导出 · 恢复备份」「暂未开放」）删除；未接线的功能入口整行不显示；加载与失败文案只陈述状态，不写操作说明。本条修订 `D-374` 交付的抽屉投影与其断言。
14. **玻璃档位六档选择删除**（`D-374` 决定 11 的第三项作废）。玻璃效果固定，设备不支持时自动退回实色。`AppearancePreferences` 的 `glassLevel` 一并删除。
15. **图标换成组件库图标**；组件库没有的按同样线宽补画。
16. **执行方式**：外观改动由主代理写完自查，不派独立评审与验证；账务、数据结构、导航状态的改动仍派独立评审与验证；CI 门禁保留。批 1 验收后，后续批次连续做完。
17. **范围**：批 1 同时改三个主页面；五个批次合并为三个；桌面端与 P8 族不动。

**取代与保留：** 取代 `D-374` 的 §9.1 顶栏、§9.2 Tab 栏形态与最小化、§9.5 抽屉宽度与后缀、§7 材质构成与挂载点、§4–§6 的 HIG 族取值、§9.20 图标集，以及决定 11 的玻璃档位一项。保留：`D-374` 的账务呈现与金额掩码、`D-369` 全部显示契约、`D-306` 的自采样结论、`D-134` 的封装结构、`D-301` 的三 Tab、`D-373` 的 `E-RES-01`。

**不变量：** 零账务语义、零写入路径、零 schema/迁移/DDL；`D-369` 的字符串与格式不变；金额端到端整数分；`.external/` 只读；tracked 文件不写个人数据或本机路径。回退 = Android 组合根一行改回 `P8`。

**边界：** 入 = 本条、新规格、旧规格 `2026-12-09-android-hig-visual-system-design.md` 的状态标记、`CURRENT_STATE`／`ROADMAP`／`PROJECT_MAP` 的登记、以及三个批次各自的写入范围。出 = 账务与查询语义、schema/迁移、`.external`、`D-369` 正文、桌面组合根与桌面呈现。

**交付记录（2026-12-12）：** 批 1 `#500`（`a7b3caa`）与抽屉手势修复 `#501`（`e5c49a1`）；批 2 十一个 PR：`#502` `5c11ada8`（推入滑入与返回跟手）、`#503` `c29dc773`（未保存确认与文案）、`#504` `efa1f54e`（设置与关于）、`#505` `46259386`（管理页与抽屉直达）、`#506` `e7e67469`（四个轻面改底部 Sheet）、`#508` `fba7c627`（详情与对账）、`#509` `c482c2fd`（导入四页）、`#507` `0291abbc`（Sheet 内容）、`#510` `a69655c4`（记一笔 Sheet 容器与确认页底栏）、`#512` `1812df0f`（备份/导出/恢复/回收站六页）、`#513` `e8eeb972`（账户流水/借贷头寸/商家累计/报表钻取/注释编辑六页）；批 3 起步 `#514` `1752a024`（Sheet 底色与两处占位入口）、`#515` `680d95e6`（时长与曲线收口）、`#517` `acfde232`（新族页面残留旧件清零）。每一条都是四项必过、squash 合并、合并树 == PR 树。

**修订的既有契约：** 第 13 条使 `D-369` 的两处呈现约定失效——搜索页的「账户 / 金额区间」永久禁用占位 chip、账户页借贷组的「借贷账户 / 暂未开放」占位行整块去掉；两处断言随本批改写并在注释里注明理由。

**残余：** 底部 Sheet 的父视图统一用首页投影（从分析页打开预算配置时垫在下面的是首页，批 3 收尾时按来源页渲染）；返回关闭 Sheet 时没有退场动画；抽屉曲线由 M3 组件托管；悬浮 dock 的点按与指示器滑动只在模拟器上人工走查，未写自动化断言；旧玻璃引擎（`HigGlass.kt` 的 provider/layer/surface 与 `HigTopBar.kt` 的顶栏本体）已在批 3 退役，`HigTopBar.kt` 只剩一处文案函数（`higTopBarBackText`）仍被目录管理页与壳呈现测试使用，`HigGlassLevel` 枚举留给 P8 token。

**关联决定：** `D-374`（被取代范围见上）、`D-369`（显示契约）、`D-301`（三 Tab 基线）、`D-134`／`D-306`（玻璃封装与自采样）、`D-302`（CI 四项门禁）。

## D-376 全渠道账单导入重做（三步流程、可读展示字段与兜底分类）

**状态：** 已实施（PR #524 / #525 / #526，SQLite v43；2026-12-14）。

**背景：** 旧导入流程把解析、账户绑定和确认混在一起，展示字段缺失，分类与支付账户常需手工补全，微信红包与银行已结算退款被硬拒。本条目记录已落地的三批重做及其取代范围。

**批 1（`#524`，`90041716`，schema v43）：** `42.sqm`（`v42 -> v43`）只新增可空、仅用于展示的列：`import_source_record` 上的 `counterparty_text`、`item_text`、`payment_method_text`、`remark_text`、`account_link_key`，以及 `import_payment_account_mapping` 与 `import_merchant_category_memory` 两张表。五个解析器提取展示字段；微信红包（`red-packet`）与招行/建行已结算退款（`refund-marker`）获准入。上述字段严格排除在 `ImportSourceFacts`、`ImportContentFingerprint`、去重与日志之外。

**批 2（`#525`，`367a71c8`）：** 新增 `ImportPreviewPorts`、`EnsureImportFallbackCategory`（「其他支出」「其他收入」「微信红包」）与 `SqlDelightImportPreviewStore`；纯函数 `ImportPreviewPrefill` 的优先级为：用户编辑 > 已保存路线/草稿 > 商家记忆 > 旧 `import_mapping` > 兜底分类。路线改为「先追加、确认后批量派发」两步。

**批 3（`#526`，`eb905ae9`）：** 新增 `latestImportStatistics` 查询（v43，不再提升 DDL）与按 `500` 条分片的 `candidateIds` 读取；`onlyExpenseAndIncome` 过滤下沉到 SQL 并在 `LIMIT` 之前执行。Android 在 `OverviewEmpty` 内实现组件库风格三步流程：入口 → 账户绑定（页内 `CatalogDialogHost` 可新建账户并自动绑定）→ 预览（行内改分类、商家记忆、红包/退款徽标、含拒绝与冲突计数的如实完成对话框、只统计已确认项的 `importedMonth`）。空月份首页提示「最近导入在 YYYY-MM」；面向用户的术语改为浅白中文。桌面 `P8` 继续使用既有流程。

**取代：** 旧 `D-099`、`D-100`、`D-372` 中禁止保存本地可读元数据、硬拒微信红包与银行已结算退款的约束由本条取代。其余不变量不变：金额端到端使用精确十进制 / `Long` 最小单位；`import_source_record` 只追加；真实账户；分录平衡；批次授权；整批撤销不物理删除。

**关联决定：** `D-099`／`D-100`／`D-372`（被取代的约束）、`D-301`（三 Tab 与导入入口）、`D-375`（Android 外壳）。

## D-377 Android 入口切换至 `DarkLedgerShell` 与分阶段能力收口

**状态：** 进行中（已合入 `#536`–`#544`，最新 `5f742b6f`；2026-12-24）。

**背景：** `D-375` 交付的 HIG 视觉外壳与侧边抽屉在日常记账、查账与账单导入中层级偏散。为降低高频操作摩擦并先把已具备后端能力的功能稳定暴露给用户，Android 组合根切换至更紧凑的暗色底部三 Tab 外壳，并采取先能力收口、后视觉换肤的分阶段路线。

**决定：**

1. **入口与外壳切换：** `android-app` 的 `MainActivity` 从 `D-375` HIG 外壳切换为 `app-ui` 内的 `DarkLedgerShell`（`DarkLedgerTheme`），采用底部三 Tab（账本 / 资产 / 洞察）、取消侧边抽屉，个人与数据管理入口统一经由头像进入「我的」。`MainActivity` 通过 `LedgerLeaseScope` 与 `Dark*Gateway` 适配器包装 `P503LedgerFacade`，保持与 `ledger-data` / SQLDelight 的原有隔离边界。
2. **已合入交付（`#536`–`#544`）：** `#536`（`06de0431`）切换暗色三 Tab 外壳并接入账本明细、资产、我的、快速记账、搜索、可读导出与三步导入；`#538`–`#539`（`18e52446`、`8edc01a4`）补齐启动门、返回导航、作废与导入状态守卫；`#540`（`f22019cd`）接入洞察页（`DarkInsightsTabScreen`）、加密备份与恢复、分类管理与账户流水；`#541`–`#543`（`83d431a3`、`6622f5d9`、`783f9951`）修复导入反馈、待确认分页与转移预填等真实账单体验；`#544`（`5f742b6f`）接入交易编辑、版本历史与追加式回收站。
3. **分阶段收口策略：** 暂停视觉换肤，先将其余后端已就绪的能力全部接入合理的信息架构入口（含深/浅色主题齐平），并完成真机端到端验证；全部功能入口齐备后再独立推进视觉换肤。

**取代与保留：** 取代 `D-375` 作为 `MainActivity` 的当前活跃外壳（`D-375` 规格保留归档）。不变量不变：零账务语义与写入路径改动、零 schema/迁移改动（维持 `v43`）、保留 `D-369` 账务呈现契约、金额端到端精确十进制 / 整数分、Desktop 继续使用 `P8`。

**关联决定：** `D-375`（被取代的活跃外壳）、`D-376`（全渠道三步导入）、`D-369`（账务呈现契约）、`D-301`（三 Tab 基线）。

## D-378 Quiet Ledger 2.0 界面统一至 `mochi-compose` 0.7.0 并清退旧界面层

**状态：** 已实施（分支 `feat/quiet-ledger-2-mochi`；2026-12-25）。

**背景：** `DarkLedgerShell` 完成高频能力收口后，仓库仍并存 `D-375` 旧第三方 Compose 组件库、`io.github.kyant0:backdrop`、`hig/*` 与 `P503App` 历史外壳，导致依赖冗余、维护双轨且风格无法跨端统一。

**决定：**

1. **统一组件库与风格预设：** `app-ui` 引入 Maven Central 制品 `io.github.feice11:mochi-{compose,ios,nothing,icons}:0.7.0`，通过 `QuietLedgerTheme` 与 `DarkLedgerTheme` 桥接组件主题与色彩 token；新增 `UiStylePreset`（`IOS` 默认/失败关闭、`DEFAULT`、`NOTHING`），与深色/浅色/跟随系统三档外观正交组合并由 `AppearancePreferences` 持久化。
2. **清退旧界面层与旧依赖：** 移除 `D-375` 引入的旧第三方 Compose 组件库、`io.github.kyant0:backdrop`、`hig/*` 目录及 `P503App` 旧外壳；`DarkLedgerShell` 成为唯一活跃界面外壳。
3. **账本列表与月份选择器整理：** 账本首页月份选择器移除字面量 `▾` 字符、改用矢量下拉箭头图标；账本行副标题移除尾部「统计 ...」冗余后缀，保留分类与账户信息。

**取代与保留：** 取代 `D-375` 第 2 条的组件库依赖与 `D-377` 中暂缓视觉换肤的阶段性安排；保留 `D-369` 账务呈现契约、精确整数分金额与 `v43` schema（零 DDL、零账务语义改动）。

**关联决定：** `D-377`（`DarkLedgerShell` 外壳）、`D-375`（被清退的旧组件库与外壳）、`D-379`（Desktop 同壳统一）、`D-369`（账务呈现契约）。

## D-379 Desktop 端统一至 `DarkLedgerShell` 与 `java.util.prefs.Preferences` 外观持久化

**状态：** 已实施（分支 `feat/quiet-ledger-2-mochi`；2026-12-25）。

**背景：** `desktop-app` 此前仍沿用独立旧桌面外壳，与 Android 的 `DarkLedgerShell` 分叉，且缺少与 Android 对齐的外观模式、金额掩码与界面风格持久化。

**决定：**

1. **双端外壳统一：** 退役独立旧桌面外壳，`desktop-app` 经 `DesktopDarkShell` 统一接入 `app-ui` 的 `DarkLedgerShell` 与 `QuietLedgerTheme`，与 Android 共享同一套页面状态机和三 Tab 信息架构。
2. **外观持久化：** `desktop-app` 新增 `DesktopAppearancePreferences`，使用标准库 `java.util.prefs.Preferences` 持久化外观模式、金额掩码与 `UiStylePreset`；读取异常或未知值时按失败关闭策略回退至 `UiStylePreset.IOS` 与默认安全值。

**取代与保留：** 取代 `D-377` 中「Desktop 继续使用 P8」的临时边界；双端继续严格遵守 `app-ui` 不依赖 `ledger-data` / SQLDelight 的模块隔离边界，零 schema 改动。

**关联决定：** `D-378`（Quiet Ledger 2.0 统一）、`D-377`（`DarkLedgerShell` 外壳）、`D-300`（双端共享核心）。

## D-380 可读导出与备份导出成功提示语澄清

**状态：** 已实施（分支 `feat/quiet-ledger-2-mochi`；2026-12-25）。

**背景：** 真机验收发现，可读导出与备份导出在正常完成且清理无异常时，提示文案不应混入失败或取消路径专用的临时文件残留警告，以免误导用户怀疑导出文件损坏。

**决定：**

1. **成功态直述结果：** 可读导出成功时直接展示结果文案（如「已导出 N 笔。」），备份导出正常完成时直接展示成功提示，不附带残留文件警告。
2. **失败/取消态保留残留边界：** 「可能留有不完整的文件，请删除」等残留提示严格限定在取消或写入失败等可能产生半成品文件的分支中呈现。

**关联决定：** `D-331`（P8-05 用户可读导出设计门）、`D-177`（P7-06 加密备份导出）。

## D-381 `TransferFlowFormalFactory.dynamic(catalog)` 失败关闭式动态解析转账观测账户

**状态：** 已实施（分支 `feat/quiet-ledger-2-mochi`；2026-12-25）。

**背景：** 转账导入确认路径此前在生产接线中绑定固定默认支付账户作为 `observedAccountId`，在多真实账户场景下会导致合法转账被误判或错绑，且不符合真实账户显式确认原则。

**决定：**

1. **按方向动态解析：** 生产组合根改为使用 `TransferFlowFormalFactory.dynamic(catalog)`，通过 `resolveObservedTransferAccountId(input, catalog)` 按来源方向（`out` 取 `fromAccountId`，`in` 取 `toAccountId`）逐条解析观测账户。
2. **严格失败关闭：** 仅当解析出的账户在当前目录中唯一匹配且为自有真实 `ASSET` 账户，且转出与转入账户不同时放行；方向未知、两腿相同、账户缺失、重复或不合格时一律返回 `null` 并类型化拒绝（零写入），绝不静默猜测或回退默认账户。

**关联决定：** `D-100`（P4-04 转账正式化语义）、`D-376`（全渠道账单导入重做）。

## D-382 Midnight Glass 单一统一主题、Option C 调色板与外观设置简化

**状态：** 调色板与主题命名已由 D-384 取代（单主题、外观简化与不变量保留；2026-12-26 登记）。

**背景：** `D-378` 引入的 `iOS`／`DEFAULT`／`NOTHING` 三套风格预设与设置页的三段风格选择器增加了维护与视觉分叉成本；旧暗色调色板偏橄榄绿，浅色与深色语义色在玻璃控件上对比度不一致，且浅色玻璃主按钮的固定白色图标在浅色玻璃上可读性不足。

**决定：**

1. **单一统一主题：** 全端统一为 Midnight Glass 主题，外观仅保留「跟随系统／浅色／深色」三档。`UiStylePreset` 枚举成员为兼容现有平台接线而保留，但 `parseUiStylePreset`／`fromStored`／`resolveUnifiedTheme` 与偏好解析均将 `DEFAULT`、`NOTHING`、`IOS` 及未知或空值安全归一化为 `IOS`；`QuietLedgerTheme` 始终渲染 `MochiIosTheme(isDark, pureBlackDark = false, glass = true, blur = true)`，并向 `LocalUiStylePreset` 固定提供 `IOS`。
2. **Option C 调色板：** 浅色采用暖雪花石膏底、石板墨色与深靛蓝强调色；深色采用午夜藏青底、月光墨色与长春花靛蓝强调色。同一组 Option C token 同时桥接至 `DarkLedgerColors` 与 `MochiTheme` 颜色方案，确保所有语义角色在 `bg`／`surface`／`surface2`／`surface3` 上满足 WCAG AA（≥ 4.5:1）。
3. **对比度与界面收敛：** 玻璃表面基准色更新为 `#191E2E`（深色）／`#F8F8F6`（浅色），主玻璃按钮图标改为按亮度自适应的可读墨色（浅色玻璃不再硬编码白色）；设置页移除三段「风格」选择器，仅保留聚焦的「外观」选择器与金额隐私遮罩；导入预览普通支出金额改用克制墨色，收入保留绿色、警告与错误保留琥珀／危险红，正负号始终显式保留。

**取代与保留：** 取代 `D-378` 第 1 条的三套风格预设选择与旧 `iOS`／`DEFAULT`／`NOTHING` 独立调色板安排；保留 `D-378` 以 `mochi-compose` 0.7.0 为唯一组件库、清退旧界面层与零账务语义／零 schema 改动等不变量。

**关联决定：** `D-378`（被取代的风格预设安排）、`D-379`（Desktop 同壳统一）、`D-369`（账务呈现契约）。

## D-383 DarkLedgerShell 四栏外壳与收支日历接入

**状态：** 进行中（分支 `feat/b03-calendar-four-tabs`；2026-12-27）。

**背景：** 账本明细、资产与洞察已由 `DarkLedgerShell` 的底部三 Tab 承载（`D-377`、`D-379`），但 P8-06 的日历读能力没有独立入口；把日历挂在报告区会让自然月查看、日明细分页与币种切换受报表筛选限制。

**决定：**

1. **四 Tab 顺序与单一入口表：** `DarkShellTab` 按 `LEDGER`（账本）、`CALENDAR`（日历）、`INSIGHTS`（洞察）、`ASSETS`（资产）排序；底部 dock 的标签、顺序、图标与点击映射都由该枚举派生。搜索圆钮保持独立 trailing action，「我的」头像仍覆盖各主 Tab，不新增日历右上角入口按钮。
2. **Tab 选择以稳定名称恢复：** `DarkLedgerShell` 只持久化 `DarkShellTab.name`，未知或旧值回退到 `LEDGER`，不按枚举 ordinal 恢复，避免历史三 Tab 保存状态错位。
3. **只读日历网关：** 新增 `CalendarReadGateway` 与 `LedgerLeaseCalendarGateway`；月份与日明细都通过 `LedgerLeaseScope.leasedReportRead` 在租约内读取，读取后复检 catalog version 与 generation，校验账本、月份、币种轴、日数/日期与精确日窗口，并使用 `P806CalendarQuery` 与 `P806DrilldownQuery`。读失败、目录更新、generation 变化与无效 payload 均为类型化失败；空日与读失败分离。
4. **日历控制器与页面：** `CalendarController` 保留月份、选中日、展示模式与所选币种；日期读取必须使用 `P806CalendarDayView.window` 原文并传递游标；翻页失败保留已加载页并重试当前游标；金额改动后保留条件、失效旧深页并从第一页与首屏重读；币种与模式切换不重新读取网关。`CalendarTabScreen` 呈现月历（周一开头，支持 4/5/6 周日历）、月汇总同币种净支出/普通收入、日汇总、日明细行、空日入口与显式重试；日明细每行标注币种，月历与汇总按所选币种展示且不折算，币种切换说明文案固定展示。
5. **隐私与无障碍：** 掩码开启时，月历格、汇总与日明细金额均使用既有掩码文字，隐藏收入标记与金额红绿颜色；日明细无障碍描述不包含金额、币种或收入状态，日期与「已隐藏」状态仍可读。
6. **双端接线：** Android 与 Desktop 的组合根构建并注入同一个 `LedgerLeaseCalendarGateway` 契约；双端统一外壳继续共享账务与显示契约，零 schema、零账务语义改动。

**取代与保留：** 取代 `D-377` 与 `D-379` 中按底部三 Tab（账本 / 资产 / 洞察）排列的当前外壳安排，以及 `D-377` 中「底部三 Tab」的现行描述；保留它们的历史交付记录、头像进入「我的」、搜索圆钮、无侧边抽屉与同一账务/显示契约。`D-301` 的导入侧栏等历史安排继续按原文记录。

**关联决定：** `D-377`、`D-379`、`D-301`、`D-343`、`D-362`（日历与日明细读契约）、`D-369`（显示与隐私契约）。

## D-384 Warm Paper & Terracotta 统一主题（取代 D-382 的 Midnight Glass / Option C 调色板）

**状态：** 已登记（2026-12-28；当前分支按已交付界面回写）。

**背景：** `D-382` 记录的 Midnight Glass 主题与 Option C 调色板（午夜藏青底、长春花靛蓝强调）未成为最终交付配色。当前 `DarkLedgerTheme` 与 `QuietLedgerTheme` 实际交付为暖纸／陶土（Warm Paper & Terracotta）单一主题，需要将决定记录与当前状态文档同步到真实配色。

**决定：**

1. **单一统一主题：** 保持 `D-382` 的单主题与外观简化结论：所有 `UiStylePreset` 取值（`IOS`、`DEFAULT`、`NOTHING` 及未知／空值）均归一化为同一个统一主题并渲染 `MochiIosTheme`，界面统一采用 iOS／Mochi 样式；设置页只保留「跟随系统／浅色／深色」外观选择，不提供风格切换。
2. **Warm Paper & Terracotta 调色板：** 浅色采用暖纸底 `#FAF9F5`、espresso 正文墨色 `#2A2520`、陶土主强调 `#A24A2B`；深色采用暖炭底 `#1C1C1A`、奶油正文墨色 `#F4EFE6`、浅陶土主强调 `#E5926F`。同一组 token 同时桥接 `DarkLedgerColors` 与 `MochiTheme`，并维持 WCAG AA 对比度。
3. **金额语义色：** 收入使用 sage 绿（浅 `#4F6B4A`／深 `#9DB88F`），普通支出使用正文墨色而非红色，转账使用 muted slate（浅 `#58636F`／深 `#9CA8B8`）；危险红（浅 `#B4233C`／深 `#FF8A78`）与警告琥珀（浅 `#855000`／深 `#E0B36A`）只保留给危险操作、校验错误与警告状态。
4. **隐私与动态反馈：** 保留金额隐私遮罩与减弱动态、触觉、声音反馈开关；声音反馈仅在平台确实提供播放能力时可启用，缺少播放实现的平台显示不可用说明并禁用开关，不将已持久化偏好改写为新的默认值。
5. **文档同步：** `docs/CURRENT_STATE.md` 中 Quiet Ledger 2.0 的风格说明改为统一 Warm Paper & Terracotta 主题；本条只回写已交付事实，不引入新功能或 schema 变更。

**取代与保留：** 取代 `D-382` 第 2 条的 Option C／Midnight Glass 调色板以及第 1、3 条中与午夜藏青、长春花靛蓝或玻璃基准色相关的具体取值；保留 `D-382` 的单一统一主题、三档外观、移除风格选择器、`UiStylePreset` 归一化、`D-378` 的 `mochi-compose` 0.7.0 组件库与零账务语义／零 schema 改动等不变量。

**关联决定：** `D-378`（组件库与界面统一）、`D-379`（Desktop 同壳）、`D-382`（被取代的 Midnight Glass／Option C 调色板）、`D-369`（显示与隐私契约）。
