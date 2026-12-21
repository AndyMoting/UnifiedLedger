# Android HIG 视觉与交互系统设计（iOS 27 / Liquid Glass 范式 · Android 呈现层）

状态：superseded（2026-12-11）。外壳、材质、图标与取值部分由 `docs/specs/archive/2026-12-11-android-visual-shell-revision-design.md`（`D-375`）取代：顶栏、Tab 栏形态与最小化、抽屉宽度与后缀、§7 材质构成与挂载点、§4–§6 的 HIG 族取值、§9.20 图标集、决定 11 的玻璃档位一项。账务呈现、金额掩码、无障碍义务与其余屏版式继续有效。原批准记录见 `D-374`。

日期：2026-12-09
取值来源：`local/design/ios-hig-design-system.html`（下称 **H**，Git 忽略的本地预览）。本规格中的 `H:行号` 是溯源指针，不是实现期必读材料；实现了本文件的值即满足规格。H 不在仓库内，构建与测试不得依赖它。

读者：实施期的 writer、reviewer、verifier。取值只查本文件；本文件与 `D-374` 冲突时以决定为准，与 H 冲突时以本文件为准并在同批登记差异。

---

## 1. 范围与成功判据

把 Android 端的 Compose 呈现换成 H 的视觉与交互，以第 24 页「总页 · 可交互原型」为交互验收基线做 1:1 复刻；桌面端保持 P8 呈现，账务语义与显示契约零变化。

本规格约束：语义 token、字号/形状/动效、玻璃材质、组件库、Android 外壳与六屏版式、第 24 页 8 步流程与状态机、五项入口、设置与持久化、平台义务、验收判据。

本规格不约束：账务语义、写入路径、schema/迁移/DDL、查询投影的账务口径、桌面呈现、通知与桌面小组件、启动图标、RTL、多语言、云同步。

成功判据（逐条可检查，与 `D-374` 一致）：

1. 第 24 页 8 步流程在实机逐条可走（§11.1）。
2. 六屏（首页、账户、交易详情、记一笔 Sheet、分析、核对）在 1080×2400 上与 §10 的版式逐项对齐；差异写入证据文件的「已知差异」。
3. Android 组合根可达的每一屏只从 `LocalUiTokens` 取颜色/字号/形状，只从 HIG 组件库取形态；`MaterialTheme.typography.*` 的既有引用由 HIG 字号阶梯接管或改为显式角色。
4. 四处玻璃挂载点有真实玻璃（模糊 + 通透 + 折射 + 边光），五档透明度与实色回退可切；`D-307` 登记的「玻璃层含文本敌意样本、两档字号」用例复测通过。
5. 五项提案入口成为真入口（§12）。
6. `D-369` 显示契约字符串与格式不变，1,652 条呈现断言不改；零账务语义、零 schema/迁移/DDL、零写入路径、零新增第三方依赖。
7. 外观、金额掩码、玻璃档位在进程重启后保持；掩码只改显示。
8. 桌面构建通过，桌面组合根不传设计族，渲染仍是 P8。
9. 每个实施切片 PR 的 `Kotlin tests`、`Android compile`、`Python tests`、`Trace scan` 四项必过，squash 合并，合并树守卫零动作。

---

## 2. 取值来源与未核边界

| 取值域 | 来源 | 本规格位置 |
| --- | --- | --- |
| 系统色、语义色、8 槽分类色 | H:28-121（系统色 H:861-878、语义色 H:887-904、分类 H:910-921） | §4 |
| 字号阶梯 | H:59-69（表 H:944-959） | §5 |
| 间距、圆角、尺寸 | H:72-74、H:993-997 | §6 |
| 材质、五档透明度、实色回退 | H:43-53、H:108-123、H:1005-1054 | §7 |
| 动效曲线、时长、转场 | H:619-721、H:2296-2319 | §8 |
| 组件形态 | H:1059-1260、H:1684-1735（组件页）、H:263-560（样式源） | §9 |
| 六屏版式 | H:1293-1763 | §10 |
| 平台义务 | H:1631-1648 | §13 |
| 第 24 页流程与状态机 | H:1780-1888、H:2633-3030 | §11 |
| 许可边界 | H:1651-1681 | §2.1 |

**未核与不确定性（进入残余，不并入任何 PASS）：**

- 语义色与四级 fill 未在 2026 版 HIG 逐项复核；fill 四级沿用 UIKit 公开值。
- 间距与圆角中未标 measured 的项是惯例值；尺寸取第三方对 iOS 27 kit 27.0.2 的实测（导航 54、大标题工具栏 125、列表 52/68、Tab 54/62/95、按钮 50/34/28、菜单与 alert 34、Large Sheet 38、抓取条 58×4）。
- 玻璃的 CSS 模糊、折射、色散是 Web 近似，不是 Apple 运行时参数；Android 侧以 `backdrop 2.0.1` 的 `lens`/`blur`/`vibrancy` 参数表达（§7.3）。
- 深色下 ultra/clear 两档在 action menu 上有独立 tint 覆盖（H:114-115），本规格按 §7.2 的覆盖值实现；底部 accessory 不接玻璃，不适用该覆盖（§9.4）。

### 2.1 许可边界（硬约束）

- **SF Pro 不使用**：Apple 字体许可把使用范围限制在运行于 Apple 系统的界面 mock-up，并禁止用于非 Apple 系统（H:1673）。字体一律用系统字体（Android 取 Roboto / 系统中文字体）。
- **SF Symbols 不使用**：未取得许可原文，按与 SF Pro 相同的限制处理（H:1674）。图标自绘，形态见 §9.20。
- Inter（OFL 1.1）只出现在 H 的预览文件里；仓库实现不内嵌任何字体文件。
- 玻璃层次取向参考用户自存的 MIT Uiverse 收藏与 Lens（MIT）的三参数组织方式；只借结构与状态，不复制代码（H:1669-1671）。

---

## 3. 架构契约

### 3.1 语义 token 层（唯一读取点）

新增 `app-ui/src/commonMain/kotlin/com/unifiedledger/ui/theme/UiTokens.kt`：

- `UiTokens` 承载屏幕消费的语义角色：`bgPrimary / bgSecondary / bgTertiary / grouped / grouped2 / grouped3`、`label / label2 / label3 / label4`、`separator / separatorOpaque`、`fill1..fill4`、`tint / tintInk / tintFill / tintShadow`、`positive / positiveInk / negative / negativeInk / warningInk / badgeBg`、`categorySlots[8]`、圆角与间距与尺寸阶梯、玻璃档位、图表序列色。
- 两个适配器：`p8Tokens(palette)`（16 字段映射，4 色轮转补足 8 槽）与 `higTokens(dark, level)`（§4–§7 的值）。`LocalUiTokens` 是屏幕唯一读取点。
- 12 个 `LocalP8Palette` 消费文件逐个改读 `LocalUiTokens`：`P503App`、`P503TabShell`、`P503OverviewScreen`、`P8HomeFlow`、`P503AssetsScreen`、`P503LedgerView`、`P503ReconciliationScreen`、`P503AccountFlowScreen`、`P503CalendarScreen`、`P503CatalogManagementScreen`、`P503ReportDrilldownScreen`、`P503SearchScreen`（定义点 `theme/P8Tokens.kt:121` 保留）。完整性判据：除定义点外，sweep `LocalP8Palette` 的命中数为 0。
- `P8Tokens.kt` 保留为纯数据层（`p8Tokens` 的取值来源，桌面与 `LEGACY` 组合继续消费），`S5` 不删（终局见 `D-374` 与 `D-301` 的保留边界）。

### 3.2 设计族开关（Android 专用）

- 新增 `enum class UiDesignFamily { P8, HIG }` 与 `LocalUiDesignFamily`（默认 `P8`）；`P503App(uiDesignFamily: UiDesignFamily = P8, ...)`，Android 组合根传 `HIG`。
- 与 `D-369` 的 `UiPresentationProfile` 分工：profile 管显示契约（说什么：字符串、格式、角色取舍），设计族管视觉与组件形态（长什么样）。两者正交、互不推导；固定组合是 Android `(ANDROID, HIG)`、桌面 `(LEGACY, P8)`、其余测试默认 `(LEGACY, P8)`。屏幕只从 `LocalUiPresentationProfile` 取显示契约，只从 `LocalUiTokens` 取颜色/字号/形状；HIG 分支不改任何既有文案。
- `P503Theme(designFamily = P8, appearance = FollowSystem, content)`：HIG 分支提供 §4–§6 的色板/字号/形状；P8 分支与现行逐字节等价。
- 桌面 `desktop-app/src/jvmMain/kotlin/com/unifiedledger/desktop/Main.kt` 零改动；`Desktop app build` 兜底。

### 3.3 玻璃引擎

新增 `app-ui/src/commonMain/kotlin/com/unifiedledger/ui/theme/glass/HigGlass.kt`（`Glass.kt` 保留到 `S5` 再删，避免中途桌面编译面变化）。组件与参数见 §7；库符号不泄出 `glass` 包。

### 3.4 动效与返回桥

- `HigMotion` 承载 §8 的曲线与时长常量。
- `commonMain` 侧新增平台中立的 `HigBackProgress`（`0f..1f` 进度 + 方向 + 取消）与 `P503App(higBackBridge: (@Composable (enabled: Boolean, onBack: () -> Unit, onProgress: (Float) -> Unit, onCancel: () -> Unit) -> Unit)? = null)`；改成上报形状是因为进度的产生点在 Android 侧的 `PredictiveBackHandler` 回调里，`commonMain` 的读取方无法反向拉取它。默认 `null` 时行为与现行 `backHandler` 一致，桌面根与既有测试不改。
- `android-app` 侧根用 `androidx.activity.compose.PredictiveBackHandler` 实现该桥（`activity-compose:1.13.0` 在类路径、`targetSdk=37` 默认启用预测返回回调），进度喂 `HigTransitionHost`，`onBack` 在手势完成时执行。
- 新增轻量 `HigTransitionHost`：状态切换时保留上一帧（≤520ms）用于父视图平移/压暗，状态本身不引入返回栈。

### 3.5 字体与图标

- 系统字体。`HigType` 11 个角色映射到 `MaterialTheme.typography` 槽位（值见 §5）；金额/数值角色加 `fontFeatureSettings = "tnum"`。
- 图标：H 的内联 sprite（24×24、stroke 1.8、round cap/join）转 Compose `ImageVector`，放 `ui/components/hig/icons/`；不引入图标库。图标清单见 §9.20。
- 金额单行：`maxLines = 1` + 步进缩放，最小 0.85× 也不截断币种代码。

### 3.6 设置与持久化

- `AppearancePreferences` 端口（读/写）：外观（`FollowSystem / Light / Dark`）、金额掩码（布尔）、玻璃档位（六档，含实色）。`android-app` 实现用独立 `SharedPreferences` 文件，启动时同步读一次；`desktop-app` 不接线，默认「跟随系统 / 不掩码 / 默认档」。
- 状态提升到 Android 根，经 `CompositionLocal` 供 `P503Theme`（含 Ready 前启动屏）与 `P503App` 共用，避免启动屏与主界面外观不一致。
- 新增事件与 reducer 分支：设置页打开/关闭、外观、掩码、玻璃档位；配纯 reducer 与呈现测试。设置页与关于页只在 `HIG` 设计族出现在抽屉。

---

## 4. 色彩 token

组件只引用语义层，不直接写色值。每格「浅 / 深」。

### 4.1 系统色（H:27-31、H:81-84）

| 名 | 浅 | 深 | | 名 | 浅 | 深 |
| --- | --- | --- | --- | --- | --- | --- |
| red | `#FF383C` | `#FF4245` | | indigo | `#6155F5` | `#6D7CFF` |
| orange | `#FF8D28` | `#FF9230` | | purple | `#CB30E0` | `#DB34F2` |
| yellow | `#FFCC00` | `#FFD600` | | pink | `#FF2D55` | `#FF375F` |
| green | `#34C759` | `#30D158` | | brown | `#AC7F5E` | `#B78A66` |
| mint | `#00C8B3` | `#00DAC3` | | gray | `#8E8E93` | `#8E8E93` |
| teal | `#00C3D0` | `#00D2E0` | | gray2 | `#AEAEB2` | `#636366` |
| cyan | `#00C0E8` | `#3CD3FE` | | gray3 | `#C7C7CC` | `#48484A` |
| blue | `#0088FF` | `#0091FF` | | gray4 | `#D1D1D6` | `#3A3A3C` |
| | | | | gray5 | `#E5E5EA` | `#2C2C2E` |
| | | | | gray6 | `#F2F2F7` | `#1C1C1E` |

### 4.2 语义色（H:33-40、H:86-92）

| 角色 | 浅 | 深 | 用途 |
| --- | --- | --- | --- |
| `label` | `#000000` | `#FFFFFF` | 主文字、金额中性色 |
| `label2` | `rgba(60,60,67,.78)` | `rgba(235,235,245,.78)` | 次级文字（加深值，见下） |
| `label3` | `rgba(60,60,67,.30)` | `rgba(235,235,245,.30)` | 三级文字、禁用 |
| `label4` | `rgba(60,60,67,.18)` | `rgba(235,235,245,.18)` | 分隔、极弱 |
| `bgPrimary` | `#FFFFFF` | `#000000` | 非分组页面 |
| `bgSecondary` | `#F2F2F7` | `#1C1C1E` | 次级底 |
| `bgTertiary` | `#FFFFFF` | `#2C2C2E` | 三级底 |
| `grouped` | `#F2F2F7` | `#000000` | 页面底（分组） |
| `grouped2` | `#FFFFFF` | `#1C1C1E` | 列表卡片、汇总卡片 |
| `grouped3` | `#F2F2F7` | `#2C2C2E` | 卡片内次级分组 |
| `separator` | `rgba(60,60,67,.29)` | `rgba(84,84,88,.65)` | 行间分隔 |
| `separatorOpaque` | `#C6C6C8` | `#38383A` | 玻璃描边（实色回退） |
| `fill1` | `rgba(120,120,128,.20)` | `rgba(120,120,128,.36)` | 图标底、选中胶囊 |
| `fill2` | `rgba(120,120,128,.16)` | `rgba(120,120,128,.32)` | 搜索框、灰色按钮 |
| `fill3` | `rgba(118,118,128,.12)` | `rgba(118,118,128,.24)` | 输入底、骨架 |
| `fill4` | `rgba(116,116,128,.08)` | `rgba(116,116,128,.18)` | 按压态 |
| `tint` | `#0088FF` | `#0091FF` | 主操作、选中、链接 |
| `tintInk` | `#0060C0` | `#4DA3FF` | 主色文字（可读性值） |
| `tintFill` | `#0070E0` | `#0A6BE0` | 填充按钮底 |
| `tintShadow` | `rgba(0,136,255,.35)` | `rgba(0,145,255,.40)` | FAB 投影 |
| `positive` | `#34C759` | `#30D158` | 收入图标与底 |
| `positiveInk` | `#2E7D32` | `#30D158` | 收入文字 |
| `negative` | `#FF383C` | `#FF4245` | 破坏性底 |
| `negativeInk` | `#B71C1C` | `#FF7A7D` | 破坏性文字 |
| `warningInk` | `#9A5B00` | `#FFCF99` | 警告文字 |
| `badgeBg` | `#B3261E` | `#D32F2F` | 角标底（白字 ≥4.5:1） |

`label2` 与三个 ink 是相对 Apple 的加深值：Apple 的 .60 次级文字与系统蓝/绿/红在浅色下不到 4.5:1（H:33）；这些是预览提案，不是 Apple 新数值。

**金额配色**：支出 `label`、收入 `positiveInk`、转账 `label2`。

### 4.3 分类色板（8 槽，H:55-56、H:94-106、H:910-921）

| 槽 | 名 | 浅 | 深 | 语义归属 |
| --- | --- | --- | --- | --- |
| 1 | Blue | `#0088FF` | `#0091FF` | 交通 / 出行 |
| 2 | Orange | `#FF8D28` | `#FF9230` | 餐饮 |
| 3 | Purple | `#CB30E0` | `#DB34F2` | 教育 / 娱乐 |
| 4 | Pink | `#FF2D55` | `#FF375F` | 购物 |
| 5 | Teal | `#00C3D0` | `#00D2E0` | 居住 / 通讯 |
| 6 | Indigo | `#6155F5` | `#6D7CFF` | 医疗 / 订阅 |
| 7 | Brown | `#AC7F5E` | `#B78A66` | 人情 / 宠物 |
| 8 | Gray | `#8E8E93` | `#8E8E93` | 兜底 |

规则：

- 槽位由稳定 `CategoryId` 确定性映射（内建分类按上表语义槽，用户分类按 `CategoryId` 哈希取槽）；纯函数、不持久化、同名同色跨屏一致。映射辅助函数只接收 `CategoryId` 文本，不读账务数据。
- 不用红、绿、黄：红绿与金额语义冲突，黄色作小字对比度不足。
- 角标文字一律 `label`；颜色只出现在底色（`tint 16%` 混合）与圆点上。
- 「未分类」是缺值状态，不占槽位。

## 5. 字号阶梯

字号以 `sp` 表达并跟随系统 `fontScale`；行高随字号缩放。1.3× 下行高与触高不压缩，金额不截断。金额/数值角色一律等宽数字（`tnum`）。

| 角色 | 字号 / 行高 / 字重 | 用途 | Compose 槽位 |
| --- | --- | --- | --- |
| `largeTitle` | 34 / 41 / 700 | 页面大标题 | `displaySmall` |
| `title1` | 28 / 34 / 700 | 详情金额、金额框 | `headlineLarge` |
| `title2` | 22 / 28 / 700 | 卡片主数值（结余/净资产） | `headlineMedium` |
| `title3` | 20 / 25 / 600 | 卡片标题 | `headlineSmall` |
| `headline` | 17 / 22 / 600 | 按钮、强调、工具栏标题 | `titleLarge` |
| `body` | 17 / 22 / 400 | 列表主文案 | `bodyLarge` |
| `callout` | 16 / 21 / 400 | 搜索框、输入框 | `bodyMedium` |
| `subhead` | 15 / 20 / 400 | 次级说明、单选行 | `bodySmall` |
| `footnote` | 13 / 18 / 400 | 时间、辅助事实、横幅 | `labelLarge` |
| `caption1` | 12 / 16 / 400 | 分类角标、汇总小标 | `labelMedium` |
| `caption2` | 11 / 13 / 400 | Tab 标签 | `labelSmall` |

映射口径：HIG 分支下 `MaterialTheme.typography` 的 11 个槽位由 `HigType` 提供，屏幕代码继续用 `MaterialTheme.typography.*` 或显式角色；`P8` 分支保持既有 `Typography` 不动。既有 524 处字号引用由这两条路径之一接管，不新增字面量字号。

个别组件在表外加字号（原样保留）：灰色小按钮 13/16/400；中号按钮 15/20/400；汇总卡数值 15/20/600；占比百分比 15/20/600；Tab 标签 11/13/600；键盘键 20/600；角标数字 10.5/17/600；分类 chip 12/16/500。

---

## 6. 间距、圆角、尺寸

### 6.1 间距（8pt 栅格，H:72、H:970-978）

| 值 | 用途 |
| --- | --- |
| 4 | 图标与文字 |
| 8 | 组内 |
| 12 | 行内间距、控件间 |
| 16 | 页面边距、卡片内边距 |
| 20 | 分区间 |
| 24 | 大分组 |
| 32 | 页面级 |
| 40 | 空态 |
| 48 | Android 最小触高 |

### 6.2 圆角（连续曲率，同心，H:73、H:982-989）

| 值 | 用途 |
| --- | --- |
| 8 | 分段选中态 |
| 12 | 列表卡片、图标底、输入框、横幅、菜单项容器 |
| 16 | 汇总卡片、Sheet 卡片、大分组 |
| 34 | 菜单、alert/操作菜单、中号 Sheet |
| 38 | Sheet 顶、抽屉内角、模态父视图 |
| 31 / 27 / 25 / 24 / 22 / 18 / 17 / 14 / 10 / 7 / 4 / 2 | 逐控件胶囊与半圆（照组件表取） |
| 999 | 胶囊（按钮、Tab 栏、玻璃控件） |

同心原则：外圆角 = 内圆角 + 内边距。

### 6.3 尺寸（dp）

| 项 | 值 |
| --- | --- |
| 状态栏 | 54（示意；实现取系统 insets） |
| 导航栏 | 54 |
| 大标题工具栏总高 | 125（导航 54 + 大标题区） |
| Tab 栏 | 控件 54 / 玻璃总高 62 / 含安全区总高 95，距底 25；左右 16 |
| Tab 最小化 | 48×48 胶囊，圆角 24，距底 32 |
| 列表行 | 常规 52、高行 68；命中区 ≥44（Android 取 48） |
| 按钮 | 大 50 / 中 34 / 小 28；命中区补足到 44（小按钮外扩 8、中按钮外扩 5） |
| Sheet | Large 顶圆角 38，底 padding 44；Medium 圆角 34/34/58/58，四周内缩 6 |
| Sheet 抓取条 | 58×4，顶部间距 5，圆角 2，色 `fill1` |
| Sheet 顶栏 | 52，三列（左取消 / 中标题 / 右保存） |
| 抽屉 | 宽 326，右侧圆角 38，头部 padding 16/16/2 |
| FAB（记一笔） | 56×56，圆角 28，右 16、底 100，色 `tint`，投影 `tintShadow` |
| 底部 accessory | 高 44，圆角 22，左 16、右 88、底 101，padding 0/14 |
| 顶部图标按钮 | 44×44，圆角 22 |
| 周期切换行 | 高 44，左右缩进 8 |
| 卡片 | 外边距 `8 16 0`，内边距 16，圆角 16 |
| 搜索框 | 高 36，圆角 10，左右 16、上 12，内 padding 0/12 |
| 输入框 | 高 52（Sheet 内 48），圆角 12，border 1dp `separatorOpaque`，内 padding `19 12 6` |
| 单选行 | 最小高 44，圆角 12，padding `8 10`，行间 6 |
| 多选行 | 不在本设计内（§9.17）：核对域按单选、批量面属导入审核面 |
| 开关 | 51×31，圆角 16，滑块 27，左 2、选中位移 20 |
| 分段控件 | 外 padding 2、圆角 10、gap 2；项高 32、圆角 8 |
| 操作条 | padding `12 16 34`，按钮间距 10，上边 1dp `separator` |
| 汇总条 | 外边距 `14 16 0`，padding `11 14`，圆角 12 |
| 流水行 | padding `12 16`，图标 34×34 圆角 10，行间距分隔线左缩进 58 |
| 列表行图标底 | 30×30 圆角 9，分隔线左缩进 58 |
| 空态 | padding `36 24`，图标 56×56 圆角 28，标题与正文间距 4，按钮上 16 |
| 骨架行 | padding `13 16`，圆点 30×30 圆角 9，条高 12 圆角 6 |
| 横幅 | padding `12 14`，圆角 12，左侧 3dp 色条，图标 20 |
| 操作菜单 | 圆角 34，标题 padding `10 14 6`，项最小高 44、padding `10 14`，图标 18 |
| 复制按钮 | 最小高 44，padding `4 8`，圆角 8，图标 16 |
| 数字键盘 | 3 列，gap 8，padding `12 16 0`，键高 46，圆角 12 |
| 分类色片 | 高 36，圆角 18，padding `0 12`，点 8，gap 6/8 |
| toast | 圆角 22，padding `10 14`，最大宽 340，距顶 10 |
| 占比条 | 高 8 圆角 4；进度条高 4 圆角 2；趋势柱最大宽 28 圆角 6，容器高 136 |
| 折叠头 | 最小高 48，padding `0 16`；折叠体行最小高 36，padding `6 16` |
| 日历格 | 见 §9.22（H 无网格，按 HIG 与既有行为重排） |

内容区滚动到底部预留 120（Tab 栏与 FAB 的避让）。

---

## 7. 材质（Liquid Glass）

### 7.1 档位（H:108-113）

| 档 | `lgAlpha` | `blurScale` | 定位 |
| --- | --- | --- | --- |
| 超清 `ultra` | .42 | 1.3 | 个性化最通透 |
| 清透 `clear` | .55 | 1.15 | |
| 默认 `normal` | .70 | 1.0 | 出厂档 |
| 加深 `tinted` | .86 | .75 | |
| 全加深 `fully` | .96 | .5 | |
| 实色 `solid` | 1.0 | 无滤镜 | 无障碍回退，独立一项 |

五档是个性化；实色回退是无障碍，二者分开。`prefers-reduced-transparency` 等价于实色档。

### 7.2 玻璃的构成（H:43-53、H:231-245、H:94-104）

- **底色 tint**：`rgba(rgb, α)`。浅色 `rgb = 255,255,255`；深色 `rgb = 26,26,26`。深色 `ultra` 档在操作菜单上覆盖为 `rgba(26,26,26,.62)`，`clear` 档覆盖为 `.60`。
- **描边 ring**：`#DBDBDB`（浅）/ `#A6A6A6`（深），以 0.5dp 线宽、60%（深 48%）不透明度混入边框。
- **边光 rim 三段**：浅 `rgba(255,255,255,.72 / .36 / .12)`；深 `rgba(255,255,255,.36 / .18 / .07)`。边框用 135° 线性渐变，止点按表面取：常规玻璃与工具栏 `rim1 → rim3(30%) → rim3(64%) → rim2`，操作菜单 `rim3(42%)`，Sheet `rim3(45%)`；内顶高光 `inset 0 1px 0 rim1`。
- **gloss**：浅 `rgba(255,255,255,.12)`，深 `rgba(255,255,255,.06)`，自上而下 `gloss → transparent 38% → transparent 72% → rim2 45%`。
- **投影**：普通玻璃 `0 8px 15px rgba(0,0,0,.06)`（深 `.08`）；浮层 `0 8px 48px rgba(0,0,0,.25)`（深 `.45`）。
- **实色回退**：底色 = `#FFFFFF`（深 `#1C1C1E`），rim1/2/3 = `separatorOpaque`，gloss 透明，无滤镜，投影收缩为 `0 1px 0 separator`。
- **工具栏统一底**：`rgba(255,255,255,.85)`（深 `rgba(0,0,0,.55)`）+ `blur(6px) saturate(160%)` + 底边 1dp `separator`（滚动转内联时用，见 §9.1）。
- **Sheet 底**：`rgba(255,255,255,.82)`（深 `rgba(26,26,26,.80)`）；主 Sheet 取实色 90% 混合、第二层 Sheet 取 94%；模糊 `12px × blurScale` + `saturate(180%)`。

### 7.3 滤镜与折射参数（H:46-49、H:223-238、H:1025-1041）

| 档位（材质预设） | 归一化 折射/雾化/色散 | Web 近似 | Android 表达 |
| --- | --- | --- | --- |
| 通透 Clear | .65 / .12 / .35 | `blur(1.6px×scale) saturate(160%) brightness(1.02/1.04)` | `blur(1.6dp×scale)` + `lens(refractionHeight = min(6dp, minCornerRadius), refractionAmount = .65, chromaticAberration = .35)` |
| 柔和 Soft | .38 / .64 / .12 | `blur(12px×scale) saturate(185%) brightness(1.03/1.07)` | `blur(12dp×scale)` + `lens(h = min(8dp, minCornerRadius), amount = .38, chromatic = .12)` |
| 厚润 Thick（=Regular） | .90 / .24 / .65 | `blur(6px×scale) saturate(180%) brightness(1.04/1.08)` | `blur(6dp×scale)` + `lens(h = min(16dp, minCornerRadius), amount = .90, chromatic = .65)`，`depthEffect = true` |

- `vibrancy()` 与 `colorControls` 承载 `saturate`/`brightness` 两个近似；`chromaticAberration` 在实色档关闭。
- 位移强度沿用 H 的挂载点参数 `bezel/disp`（折射高度/位移强度，单位 dp）：工具栏 12/9、Tab 栏 16/14、主 Sheet 16/10（柔和）、第二层 Sheet 14/8（柔和）、悬浮操作菜单 14/8。底部 accessory 不在这份参数表内：它是平铺实色面、不接玻璃（§9.4），§7.4 的四处挂载点也不含它。
- 页面内容永不进入玻璃采样源；同屏不叠玻璃。

### 7.4 挂载点与降级

四处挂载点，除此之外不得新增：

1. 大标题工具栏（§9.1）。
2. Tab 栏（§9.2）。
3. Sheet 顶栏与抓取条（§9.14）。
4. 底部操作条（§9.13）。

降级顺序：

- `isRuntimeShaderSupported()` 为假 → 只保留模糊，无折射/色散。
- `GLASS_ENABLED = false` 或实色档 → 平铺 token 面（与 §7.2 实色回退逐值相同）。
- 滚动后工具栏转内联时改用统一工具栏底（§7.2），不叠第二层玻璃（D-306 结论保留：自采样表面改实色面）。

---

## 8. 动效与返回

### 8.1 曲线与时长（H:619-721、H:2296-2319）

- 统一曲线 `CubicBezierEasing(0.32f, 0.72f, 0f, 1f)`；透明度过渡用线性。
- 推入：460ms；被压住的父视图 `translateX(-28%)` + 压暗 `.12`；推入页自带左投影 `-14 0 34 rgba(0,0,0,.16)`。
- 模态（Sheet 全屏态）：上滑 460–500ms，`translateY(100%) → 0`，圆角 38，投影 `0 -14 40 rgba(0,0,0,.2)`；父视图 `scale(.93) translateY(8dp)`、圆角 38、压暗 `.2`。
- 抽屉：460ms，`translateX(-106%) → 0`；父视图 `scale(.93) translateX(12dp)`、圆角 38。
- Tab 切换：淡入 240ms（离开的页 200ms 后隐藏）。
- 折叠：320ms（`grid-template-rows 0fr → 1fr`）；折叠头箭头旋转 280ms。
- 周期切换：320ms，`±18dp` 位移 + 淡入。
- 金额滚动：560ms，`1-(1-p)^3`，整数分；终值先落位（rAF 暂停时不停在旧值）。
- 占比条生长：800ms，每项延迟 70ms；趋势柱生长：800ms；进度条：900ms。
- 新行高亮：900ms（底色 `tint 22%` 起，`translateY(-10dp)`；透明度 0 → 1 并保持 1，只淡出底色）。
- toast：位移 500ms + 透明度 250ms。
- 按压反馈：FAB `.92`；键盘键 `.96`；分类色片 `.96`；菜单项 `.99`；勾选框 `.92`。
- `ValueAnimator.areAnimatorsEnabled()` 为假 → 全部动效即时完成，返回进度不驱动位移。

### 8.2 预测返回

- 用系统预测返回的进度驱动父视图后退/压暗（即 H 的左缘右滑行为），不自建左缘手势检测。
- 映射：设手势进度 `p`（`0..1`，由 `dx / 屏宽` 归一化），推入页 `translateX(p × 100%)`，被压住的父视图 `translateX(-28% × (1-p))`、压暗 `.12 × (1-p)`；中途取消回原位并恢复压暗。
- 消费顺序（H:2948-2954）：抽屉 → 第二层 Sheet → Sheet → 弹出页面。Sheet 有未保存内容时先弹中号 Sheet 确认（§9.15）。
- 桌面根与 `LEGACY` 呈现不变：`higBackBridge = null` 时行为与现行 `backHandler` 一致。

## 9. 组件库

新建 `app-ui/src/commonMain/kotlin/com/unifiedledger/ui/components/hig/`，全部按 token 实现、带语义（可见文本与 `contentDescription` 同源）。下面每个组件给形态、尺寸、状态与视觉反馈；未列的可调项保持默认。

### 9.1 工具栏（`HigTopBar`）

- 高 54，左右 padding 16，左中右三段：左图标按钮（☰ 或返回）、中标题、右图标按钮（···）。玻璃挂载点之一。
- 顶部形态（大标题在下方时）：两个 44×44 玻璃圆钮 + 居中标题（`headline`，滚动前 `opacity 0`）。
- 滚动 ≥36dp：标题淡入，整条转为统一工具栏底（§7.2）+ 底边 1dp `separator`；左钮由 ☰ 换成返回（`chevron-left` + 上一级文案），用于二级页。
- 返回态（内联标题）：左为 `‹ 首页` 文本按钮（`tintInk`、`body`），中是页面标题（如「详情」），右为 ···。
- 玻璃圆钮：44×44，浅色用 `rgba(116,116,128, α×.12)`、深色 `rgba(153,153,153, α×.24)` 的小玻璃 tint；实色档退为 `fill3` 底 + `separatorOpaque` 边。

### 9.2 Tab 栏（`HigTabBar`）

- 默认：左右 16、距底 25、高 62、圆角 31、padding 4、三列等分；玻璃挂载点之一（厚润）。
- 项：54 高、圆角 27、图标 24 + 标签 `11/13/600`；未选中 `label2`；选中 `tintInk` + `tint 12%` 底 + `0 1px 3px rgba(0,0,0,.12)`。
- 最小化（内容滚动 >120dp）：48×48 胶囊、圆角 24、距底 32、只留当前项（图标 20，无文字，图标换成菱形 `diamond`）；回到顶部恢复整条。
- 三个 Tab 的文案沿用既有字符串（首页 / 账户 / 分析）；`D-369` 冻结的断言不改。
- 非首页 Tab 隐藏 FAB 与底部 accessory（淡出 + `scale(.8)`，不可点）。

### 9.3 FAB（`HigComposeFab`）

56×56、圆角 28、`tint` 底 + 白图标（stroke 2.4）、投影 `0 10px 24px tintShadow`，右 16、底 100。按压 `scale(.92)`。仅首页 Tab 出现。

### 9.4 底部 accessory（`HigPendingAccessory`）

高 44、圆角 22、左 16、右 88、底 101、padding 0/14。材质为平铺实色面：`grouped2` 底 + 1dp `separatorOpaque` 发丝边，不接玻璃（§7.4 的四处挂载点不含它）。内容：`i-info` 17 + 文案「N 笔待核对」+ 右侧「查看」（`tintInk` 600）。N=0 时 `opacity 0` 且不可点；Tab 最小化时同步淡出。

### 9.5 抽屉（`HigDrawer`）

宽 326、右侧圆角 38、`grouped` 底、投影 `14 0 40 rgba(0,0,0,.22)`；头部 padding `16 16 2`（大标题「账本与数据」+ 副标题「当前账本 · 我的账本」）；四组（账本 / 数据 / 设置 / 关于）+ 关闭菜单行。条目为图标行（图标 30×30 圆角 9、`fill3` 底）。

- 账本组：账户与分类管理（→ 管理页）；下方静态说明「多账本未启用：新建、切换与账本名旁的 ⌄ 都不做成入口」。
- 数据组：备份与恢复（右侧 `footnote` 说明「导出 · 恢复备份」）、导出账目、回收站、导入账单。
- 设置组：外观与显示（仅 HIG 设计族出现）。
- 关于组：版本与许可（仅 HIG 设计族出现）。
- 关闭菜单行：`i-x` + 「关闭菜单」。

### 9.6 分组列表与行（`HigGroupedList` / `HigRow`）

- 列表容器：外边距左右 16、`grouped2` 底、圆角 12；`flush` 变体无边距。
- 行：最小高 52、padding `11 16`；行间分隔线 1dp `separator`，左缩进 16（带图标 58）。
- 结构：可选 30×30 图标底（`fill3`、`label2` 图标 18）→ 主区（标题 `body` + 副标题 `footnote label2`）→ 右侧值（`body`，等宽数字）→ 可选右箭头（`label3`）。
- 禁用行：标题/副标题/值全为 `label2`，值为 `footnote`，不可点（「未实现占位」的既有行为）。

### 9.7 流水行（`HigEntryRow`，4 变体）

- 容器：padding `12 16`，行间分隔线左缩进 58；图标 34×34 圆角 10，底色 `slot 16%`、图标色 `slot`（20dp 图标）。
- 主区：标题 `body`（`label`）+ 两行时间（发生时间、统计时间，各 `footnote label2`）+ chip 行（最多三枚 + 其余数量）。
- 金额列：右对齐、`body`、等宽数字；多腿逐腿各占一行，行间 2dp。
- 变体：**支出**（`label`）；**收入**（`positiveInk`）；**转账**（`label2`，无 chip、图标底用 `fill3`/`label2`、图标 `transfer`）；**退款到账**（`positiveInk`，图标 `receipt`）。
- 新行：套用 §8.1 的新行高亮。

### 9.8 chip（`HigCategoryChip`）

高 20、圆角 10、padding `0 8`、点 6、gap 5、字号 `12/16/500`、文字 `label`、底 `slot 16%`。溢出枚数用 `chip--more`：`label2` 文字 + `fill3` 底、无点。行内 gap 6，上间距 6。纯展示，不带交互；点击进分类下钻的既有行为保留在行上。

### 9.9 汇总卡（`HigSummaryCard`）

外边距 `8 16 0`、padding 16、圆角 16、`grouped2` 底。

- hero：标签 `caption1 label2` + 主值 `title2` 等宽数字；下方 12dp 间距、1dp `separator` 分隔。
- 双列：两列等分，gap 12；每列标签 `caption1 label2` + 值 `15/20/600` 等宽数字。
- 三处用法：首页「结余 / 净支出（含退款）/ 普通收入」；账户「净资产 / 资产 / 负债」；分析同首页。

### 9.10 周期切换（`HigPeriodSwitch`）

高 44、左右缩进 8；左/右 44×44 圆钮（`chevron-left/right`、`tintInk`）+ 中标签 `headline`。切换走 §8.1 的 320ms 位移；到头禁用时 `opacity .3`。

### 9.11 搜索框（`HigSearchField`）

高 36、圆角 10、`fill3` 底、padding `0 12`、gap 8；左 `search` 18、占位 `callout label2`；输入 `callout label`、无边框无背景；右侧清空按钮 `footnote tintInk`（有输入时出现）。实时过滤（输入即生效，无防抖下限）。

### 9.12 浮动标签输入框（`HigFloatingField`）

高 52（Sheet 内 48）、圆角 12、`grouped2` 底、1dp `separatorOpaque` 边、内 padding `19 12 6`，文字 `callout`。标签浮动：空且未聚焦时 `top 16 / callout / label2`；聚焦或有值时 `top 5 / 11sp / tintInk`，过渡 160ms。聚焦时边框 `tintInk` + 外发光 `0 0 0 3px tint 16%`。

### 9.13 按钮（`HigButton`，5 变体 × 3 尺寸）

| 变体 | 底 | 文字 |
| --- | --- | --- |
| filled | `tintFill` | 白 |
| tinted | `tint 15%` | `tintInk` |
| gray | `fill2` | `label` |
| plain | 无底 | `tintInk` |
| destructive | `negative 15%` | `negativeInk` |

尺寸：大 50 高 / 圆角 25 / padding `0 20` / `headline`；中 34 / 17 / `0 14` / `15-20/400`；小 28 / 14 / `0 10` / `13-16/400`。中号外扩 5dp、小号外扩 8dp 补足命中区。禁用 `opacity .4`。规则：每屏最多 1–2 个主色按钮；破坏性操作用 destructive，不用主色。

### 9.14 Sheet 容器（`HigSheet`）

- 宽全屏、贴底、圆角 38 顶、底色 §7.2 的 Sheet 底、模糊 `12dp×scale`、底 padding 44；玻璃挂载点之一（柔和）。
- 抓取条 58×4、圆角 2、`fill1`、顶部间距 5。
- 顶栏 52、三列：左「取消」（plain 中号）、中标题（`headline`）、右主按钮（filled 小号；金额为 0 或未选分类时禁用）。
- 半模态 Medium 变体：四周内缩 6、圆角 `34 34 58 58`，用账户选择与脏关闭确认。
- scrim `rgba(0,0,0,.42)`；父视图 `scale(.93) translateY(8dp)`。
- 下拉关闭：`dy > 110dp` 或速度 `> 0.6 px/ms` 触发关闭；`dy > 4` 才算拖动。
- 内容可滚、底栏固定。

### 9.15 账户叠层选择器（`HigAccountPicker`）

在 Sheet 之上再叠一层 Medium Sheet（scrim 第二层），居中标题「选择账户」，每行最小 44 可点，选中行 `check`。选择即回填并关闭该层。

脏关闭确认复用同一 Medium 容器：标题「放弃这笔记录？」/「放弃这次修正？」，两键（plain 取消 / destructive 放弃）。

### 9.16 分段控件（`HigSegmented`）

外 padding 2、圆角 10、`fill3` 底、gap 2；项高 32、圆角 8、`subhead`；选中项 `grouped2` 底 + `0 1px 3px rgba(0,0,0,.14)` + 600 字重；禁用项 `label2`、不可点。记账类型用它做六类切换（支出 / 收入 / 转账 / 退款到账 / 信用还款 / 借出·收回）。

### 9.17 选择行（`HigCheckRow`）

- 单选行（现存的唯一形态，仓库无独立 `HigChoiceRow`）：最小高 44、圆角 12、padding `8 10`、gap 9，1dp `separator` 边；选中底 `tint 12%`、边 `tint 45%` 混、文字 `tintInk`；右侧原生 radio 18×18（`accentColor = tintInk`），左侧可选 18dp 图标。整行是一个 `selectable` 节点（`Role.RadioButton`），`contentDescription` 与本行文案同源。
- 多选形态（勾选框 + 已选计数 + 全选）不在本设计内：核对域每条证据链接独立输入（`docs/ACCOUNTING_RULES.md:233`），批量确认属导入审核面，那边的行是 §9.6 的实色分组行而不是多选行。

### 9.18 开关（`HigSwitch`）

51×31、轨道圆角 16、`fill2` 底 + 内 1dp `separator`；滑块 27、白、`0 2px 5px rgba(0,0,0,.24)`；选中轨道 `tint`、滑块位移 20，过渡 220ms。开关行最小高 52，整行可点，副标题 `footnote label2`。

### 9.19 加载三态（`HigLoading`）

- 条：三根 3×12 竖条，gap 3，颜色 `label3`，`scaleY .55 ↔ 1`、周期 1s、逐条延迟 160ms；用在列表底部。
- 圈：18×18、2dp 环、顶部色 `currentColor`、`spin .8s linear`；用在按钮里（按钮内 15×15）。
- 骨架：条高 12 圆角 6、`fill3 → fill2` 扫光 1.4s；行版 13/16 padding + 30×30 圆点；用在首屏。

### 9.20 图标、图标按钮与角标

- 图标：24×24 viewBox、`stroke 1.8`、`round` cap/join、`fill none`；小号 18（`chev`、行内）、强调 2.4（＋、返回）。全部转 `ImageVector`，命名 `HigIcons.*`。
- 清单（35 枚，H 的 sprite 原名）：`list, card, chart, more, menu, plus, search, chevL, chevR, chevD, transfer, food, cart, car, home, tag, receipt, clock, calendar, doc, trash, pencil, info, warn, copy, diamond, check, bank, wallet, target, sliders, share, x, bell, inbox`。
- 图标按钮：44×44、圆角 22、1dp `separator` 边、`grouped2` 底；角标 17 高、圆角 9、`badgeBg` 底、白 `10.5/17/600`、右上偏移 3、外圈 2dp `grouped` 描边。

### 9.21 横幅、提示、toast、复制按钮、操作菜单与折叠

- 横幅：`padding 12 14`、圆角 12、左侧 3dp 色条（success `positiveInk` / info `tintInk` / warn `warningInk` / error `negativeInk`）、底色 9% 混 `grouped2`、文字 `footnote label`（加粗前缀 600）、图标 20。四种各带 `role=alert|status`。
- 提示（气泡）：触发点 20×20 圆角 10、`fill3` 底；气泡宽 196、padding `9 11`、圆角 12、`label` 底 `bgPrimary` 文字、`caption1`、下箭头 9×9 旋转 45°；长按或聚焦出现，不抢焦点。
- toast：圆角 22、`label` 底 + `bgPrimary` 文字、`footnote`、距顶 10、最大宽 340；出现 `translate(-50%, 0)`、消失回 `-150%`。
- 复制按钮：最小高 44、padding `4 8`、圆角 8、`tintInk` 文字 `12/16/500` + 16dp 图标；复制成功变 `positiveInk` 且文案改「已复制」，不做打字动画。
- 操作菜单：圆角 34、`grouped2` 底 + 1dp `separator`；标题 `caption1 label2`；项最小高 44、gap 10、图标 18 `label2`；分隔线左右缩进 14；危险项 `negativeInk`；取消项 `tintInk` 600。浮层版用柔和玻璃 + 面板投影。
- 折叠（技术信息）：头最小高 48、文字 `body`、箭头 `label3` 旋转 180°/280ms；体用 `grid-template-rows 0fr → 1fr` 320ms；展开后每行最小高 36、`kv--mono` 值用等宽 13/18。

### 9.22 图表、空态、键盘、分类色片与日历格

- 占比行：名称 `subhead` + 8dp 圆点，右侧百分比 `15/20/600` 等宽；副行金额 `footnote label2`；条高 8、圆角 4、`fill3` 底、`slot` 填充，生长 800ms、逐项延迟 70ms。
- 趋势柱：容器高 136、gap 12、柱最大宽 28、圆角 6、`fill1`（当前月 `tint`）、标签 `caption1 label2`；生长 800ms（自底 `scaleY`）。
- 进度条：高 4、圆角 2、`fill3` 底、`tint` 填充，生长 900ms。
- 空态：padding `36 24`、图标 56 圆角 28 `fill3` 底 `label2` 图标、标题 `headline`、正文 `subhead label2`、按钮上 16（tinted 中号为主，读取失败用 gray）。
- 数字键盘：3 列、gap 8、键高 46、圆角 12、`fill3` 底、数字 `20/600`；退格用 22dp 图标；按压 `fill2` + `scale(.96)`。
- 分类色片：高 36、圆角 18、1dp `separator` 边、`grouped2` 底、`subhead`；8dp 圆点；选中底 `slot 16%`、边 `slot`、600 字重；横向可滚，padding `12 16 0`。
- 日历格：H 无网格。按 HIG 与既有行为重排：7 列、格高 ≥44、日期 `footnote`/`caption1`、当日 `tint` 圆点、非当月 `label3`、有账目日显示金额分级色阶（沿用既有实现的分级，不新增语义）。无网格样例可比，验收按「与既有日历页的数据与文案不变、命中区 ≥44、1.3× 不压缩」检查。

---

## 10. 屏幕版式

六屏按下列顺序排布；屏幕数据与文案完全沿用既有投影，本规格只改结构与外观。所有屏幕的页面底为 `grouped`。

**文案口径**：H 的预览把首 Tab 写作「账目」；实机文案取既有「首页」（`D-374` 决定 7）。本节涉及首 Tab 的标题与返回按钮示例一律写「首页」，其余文案照既有投影。

### 10.1 首页

1. 工具栏（☰ / 标题「首页」/ ···）。
2. 大标题「首页」+ 副标题「{账本名} · {期间}」。
3. 周期切换（‹ 月份 ›；宿主接通日历读时同一行右侧另有 44×44 日历钮，未接通则不画——日历页在分析页另有入口，见 §10.5 item 8）。
4. 汇总卡（结余 / 净支出（含退款）/ 普通收入）。
5. 搜索框。
6. 「标签」「商家」两个小灰按钮（浏览入口，§12.4）。
7. 日组头：左「{M月D日} {周X}」，右当日净支出（含退款；转账与外币不并入）。
8. 流水行列表（§9.7）。
9. FAB、底部 accessory（待核对）、Tab 栏。

### 10.2 账户

1. 工具栏（左占位 / 标题「账户」/ ＋）。
2. 大标题「账户」+ 副标题「{账本名}」。
3. 汇总卡（净资产 / 资产 / 负债；负债负数显示）。
4. 日组头「资产」+ 合计 → 资产行列表。
5. 日组头「负债」+ 合计 → 负债行列表。
6. 日组头「借贷」（无合计）→ 借贷头寸行（副标题「借出 {金额} · 借入 —」）+ 借贷账户禁用占位行。
7. 日组头「管理」→ 账户与分类管理行。
8. Tab 栏；无 FAB、无 accessory。

### 10.3 交易详情（推入页）

1. 内联工具栏（‹ 首页 / 标题「详情」/ ···）。
2. hero：标题（备注或行标题）、金额 `title1` 等宽、副行「{类型中文名} · {状态}」。
3. 日组头「账务事实」→ 键值列表：类型、发生时间、统计时间、分类（chip 右对齐）、逐腿的账户与金额（真实资产/负债腿逐腿，不合并不净额）。
4. 日组头「来源与审计」→ 来源、版本、创建、最近修订。
5. 12dp 间隔。
6. 「技术信息」折叠（默认收起；内容 = 账本 ID、交易 ID、当前版本 ID 与逐腿分录 ID，行数随腿数变化；`复制交易 ID` 未实现——`commonMain` 没有剪贴板 seam，登记为待办，不画复制钮）。
7. 动作列：修正（tinted 大号）、作废（destructive 大号），垂直排列、gap 10、外边距 16。
8. 无 Tab 栏（详情页隐藏，§12.5）。

### 10.4 记一笔（Sheet）

1. 父视图保留可见上下文（首页内容 + Tab 栏），`scale(.93)` 与 scrim `.42`。
2. Sheet：抓取条 → 顶栏（取消 / 记一笔 / 保存）→ 类型分段（六类）→ 金额框（标签 `caption1`、值 `title1` 等宽 + 小号币种）→ 分类色片横排 → 键值区（账户可点、发生时间、统计时间）→ 备注浮动输入 → 数字键盘。
3. 保存后进入结果页（推入），主按钮「再记一笔」，次按钮「完成」；返回后新行高亮、汇总滚动到顶。

### 10.5 分析

1. 工具栏（左占位 / 标题「分析」/ 右占位，无日历钮）。
2. 大标题「分析」+ 副标题（账本 · 期间）。
3. 周期切换。
4. 汇总卡（同首页）。
5. 卡片「分类占比 · 支出」：占比行（half-up 一位小数、单类别恰 `100.0%`、各行之和不强制配平）。
6. 卡片「月度净支出」：12 个月趋势柱，当前月 `tint`（月数由既有投影决定；H 的演示数据只画 6 列，列数不是规格值）。
7. 卡片：预算行（「预算 · {期间}」+「已用 / 总额」）→ 进度条 → 已用百分比。
8. 日组头「更多分析」→ 行：商家、报表下钻、日历、预算配置。
9. Tab 栏。

### 10.6 核对

核对域按既有单选语义换皮：每条证据链接独立输入、一次一条，没有批量确认。多选、全选、「已选 N 笔」汇总、相近记录横幅与底部「确认入账 N 笔」描述的是导入批量面，不在核对域（依据：`docs/ACCOUNTING_RULES.md:233` 要求每条链接使用独立输入，核对域无批量用例）。

1. 队列工具栏：左「‹ 取消」、中「待核对 N 笔」、右侧无控件（没有可全选的对象）。
2. 副标题：既有账户行；逐币种合计沿用既有投影。
3. 未核对行列表 + 「已核对」折叠分区；点行进入详情，队列本身零写入。
4. 详情：只读审计回读 → 绑定步骤（目标账户 + 证据）→ 候选行为 §9.17 单选行（既有 `selectedCandidate`）→ 四要素选中摘要。
5. 底部操作条替掉 Tab 栏：左「稍后」（plain，即既有关闭）、右「确认核对」（filled，沿用既有启用条件与「正在确认…」态）。

### 10.7 设置、关于与其余屏

- 设置（`外观与显示`）：分段（跟随系统 / 浅 / 深）、开关「金额掩码」、六档玻璃选择（超清 / 清透 / 默认 / 加深 / 全加深 / 实色），说明文字与桌面/无障碍口径同源。
- 关于（`版本与许可`）：版本号与许可清单（静态文本：Inter OFL 未使用声明、Uiverse/Lens MIT 参考说明、SF Pro/SF Symbols 不使用声明）。这是新增页面，没有既有隐私或关于入口可沿用；隐私说明不在本规格范围（需要时另开设计门）。
- 其余屏（账户流水、分类下钻、搜索、收支日历、账户与分类管理、标签与商家标注、预算配置、修正、作废、回收站与恢复确认、备份导出、导出账目、恢复备份、导入入口/候选审核/批量确认/会话管理、路由替换、启动屏、结果屏、提交中/未知提交、抽屉）统一按 §9 的组件替换容器与行样式；行为、字符串与分组语义不动。导入审核各面（入口、候选审核、批量确认、提交中、会话管理）的栏位与行一律实色面 + 分隔线，不接玻璃（§7.4 的四处挂载点不含它们）。

---

## 11. 第 24 页交互基线（1:1 复刻）

### 11.1 八步流程

| 步 | 原型动作 | 实机映射（既有能力） |
| --- | --- | --- |
| 1 | 账目 · 月份与搜索：月份滑入、实时搜索、标签筛选 | 首页周期切换（320ms 位移）、搜索实时过滤、标签/商家浏览与筛选（`QuerySearchPage`、`QueryTagMerchantFilterPage`） |
| 2 | 交易详情 · 推入返回：后退压暗、边缘返回 | 详情推入 460ms + 预测返回视差（§8.2）；返回保留原 Tab 与滚动位置 |
| 3 | 记一笔 · Sheet：父视图缩小、按分累计 | 六类 Sheet + 数字键盘 + 分类色片 + 叠层账户；父视图 `.93` |
| 4 | 保存 · 插入与汇总：结果页、再记一笔、汇总滚动 | 结果页主按钮「再记一笔」替换当前页而非叠栈；返回后新行高亮；汇总滚到顶 |
| 5 | 待核对 · 多选确认：逐笔入账、未勾选保留 | 多选行 + 已选汇总 + 确认入账；未勾选保留批次；混合支付按既有分组 |
| 6 | 账户 · 余额联动：资产 / 负债 / 借贷头寸 | 账户页四组与余额联动；借贷头寸卡进往来对象与历史（§12.2） |
| 7 | 分析 · 占比与预算：half-up 重算、商家累计 | 分类占比 half-up、预算进度、商家月度累计（§12.3） |
| 8 | 侧栏 · 账本与数据：左侧滑入、数据页与设置 | 抽屉四组；四个数据页与设置/关于可进入（§9.5、§10.7） |

### 11.2 状态模型

- 三层模型：`{tab | push | modal}` 栈 + 3 个根屏（`ledger`、`accounts`、`analysis`）+ 13 个推入屏（`detail`、`result`、`manage`、`lending`、`lendingDetail`、`merchants`、`browse`、`settings`、`about`、`import`、`backup`、`export`、`bin`）+ 1 个模态屏（`review`）。
- 推入：当前页加 `is-under`（父视图 `-28%` + 压暗 `.12`），新页自带左投影；模态：父视图 `scale(.93) translateY(8dp)` + 压暗 `.2`，模态页顶圆角 38。
- 层级：`zIndex = 30 + stack.length`；Tab 根屏 `zIndex = 1`。
- 弹出：当前页退场，父页移除 `is-under` 并重渲染（保留滚动位置）；被压住的屏不记金额滚动终值，返回时再滚一次。

### 11.3 返回与关闭顺序（H:2948-2954）

抽屉 → 第二层 Sheet（账户选择 / 脏关闭确认）→ 主 Sheet（有脏内容先确认）→ 弹出页面。系统返回键、预测返回手势与抽屉 Esc 等价。

### 11.4 记一笔的输入与校验规则

- 金额为**整数分**累计：键盘逐位追加，小数点后最多两位（第三位被忽略），**总位数上限 9 位数字（不含小数点，如 `1234567.89` 或 `12345678.9` 封顶）**；退格删末位；显示 `0.00` 占位。保存禁用条件：金额 ≤ 0 或未选分类。
- 金额仍是文本经既有 `ParseManualExpenseAmount` 校验后才进草稿；键盘只向同一金额字段写整数分。
- 备注唤系统键盘（浮动标签），限长 24（原型值；实现按既有字段约束，不新增截断语义）。
- 发生时间与统计时间是两个字段，不合并。
- 保存成功 → 结果页；top toast 反馈（§9.21）。
- 脏关闭：金额 > 0 或已选分类或备注非空，视为脏。

### 11.5 debug-only 边界

自动演示与「重置数据」只进 debug 构建，生产不可见，且不写演示数据；生产一律真实数据。原型自注的「数据只写内存」不复刻；行序按现有账务口径（发生时间倒序）。

---

## 12. 五项入口

每项先核既有投影：有则接线，缺则补只读投影，零 DDL，读失败 fail-closed。新入口只写新文案，不改既有文案与断言。

### 12.1 再记一笔

结果页主按钮「再记一笔」= 用同一类型与账户开新草稿并替换当前结果页（不叠栈）；次按钮「完成」回首页并高亮新行。复用既有 `onSaveAndRecordAgain` 回调。

### 12.2 借贷头寸

账户 Tab「借贷」组 → 借贷头寸页：总借出（合计）、总借入（保持 `—`）、往来对象行（余额）；点对象进历史（追加式，每条带累计余额）。只读投影；只演示借出与收回，不做新写路径。

### 12.3 商家累计

分析 Tab「更多分析」→ 商家页：按月列出各商家净支出，跟随期间切换；数据来自 `QueryMerchantMonthlyAccumulation`。

### 12.4 按标签 / 商家浏览

首页搜索框下「标签」「商家」按钮 → 浏览页：顶部条目列表（标签集或商家集），点一项回首页并筛选；分页用 `QueryTagMerchantFilterPage`。

### 12.5 首页每日合计

日组右侧显示当日净支出（含退款），已有口径；本次只确认显示位置与格式（`{金额} {币种}`，支出为负）。

---

## 13. Android 平台义务（H:1631-1648）

| 事项 | 义务 | 本设计的处理 |
| --- | --- | --- |
| 返回 | 系统返回键与预测返回手势 | 二级页与 Sheet 全部接入 `BackHandler` / `PredictiveBackHandler`；先关路由再回来源 Tab；进度驱动父视图（§8.2） |
| 安全区 | 状态栏、导航栏、手势条 insets | 边到边 + `WindowInsets`；玻璃栏不画进系统栏下方；底部手势条留白 |
| 字号缩放 | 系统 `fontScale` | 字号用 `sp`；1.3× 下行高与触高不压缩，金额不截断 |
| 朗读 | TalkBack | 可见文案与 `contentDescription` 同源；chip、折叠、图表、Sheet 焦点捕获与朗读公告 |
| 触达 | 48×48 dp | 最小触高 48dp，44 为下限 |
| 材质 | 模糊与折射有性能成本 | 五档跟个性化；实色回退独立；不嵌套玻璃；四挂载点 |
| 无障碍设置 | 减少透明度、提高对比度 | 玻璃换不透明底（实色档），在设置页「外观与显示」切换 |
| 选择与分享 | 系统文本选择、分享 Intent | 不拦截；金额与技术信息可选中复制 |

## 14. 测试与验收

### 14.1 新增纯测试（commonTest，不依赖设备）

| 判据 | 覆盖 |
| --- | --- |
| token 双适配器 | `p8Tokens` 16 字段映射与 8 槽轮转；`higTokens` 五档 × 浅深取值；`LocalUiTokens` 是唯一读取点（无屏幕直读 `LocalP8Palette`） |
| 玻璃档位 → 参数 | 六档各自的 α、blurScale、bezel/disp、色散开关、实色回退 |
| 分类槽确定性 | 同一 `CategoryId` 恒同槽；内建分类落语义槽；未分类不占槽 |
| 金额掩码 | 掩码只改显示，投影原始字符串不变 |
| 设置 reducer/呈现 | 外观、掩码、玻璃档位的打开/选择/持久化默认值 |
| Sheet 呈现模型 | 六类切换、保存禁用条件、脏关闭判定 |
| 动效降级 | `areAnimatorsEnabled = false` 时进度不驱动位移 |
| 五项入口投影 | 借贷头寸、商家累计、浏览分页、再记一笔、日组合计的呈现字段 |
| 设计族组合 | 四种 `(profile, 设计族)` 组合的构造与渲染 |

既有 `*PresentationTest` 不改；现值与计数口径见 §15（本仓库实测 28 个文件 / 2,181 次 `assert*` 调用）。「20 个 / 9,475 行」与「1,652 条」是 2026-12-09 实施任务书与 S0 时登记的基线标签（口径 = 呈现断言条数，不等于单文件 `assertEquals` 计数），本规格不重新定义它们，改动与否以「新增或删除断言」为判据。

### 14.2 CI 门

每个实施切片 PR 的 `Kotlin tests`、`Android compile`、`Python tests`、`Trace scan` 四项必过 + 合并树守卫；本机只跑 `project_docs` 与可选 `bash tools/ci/trace-scan.sh` 预检，不跑 Gradle。

### 14.3 本地证据矩阵（`local-diagnostic`，不记云端 PASS）

- 设备：AVD `ul-presentation`（1080×2400 / 420dpi，端口 5580，`ANDROID_ADB_SERVER_PORT=5038`）。
- 矩阵：全部屏 × {浅, 深} × {1.0, 1.3 字号}；六屏 + 设置另加 6 档材质。证据与差异写 `local/artifacts/hig-restyle-<日期>/`。
- 8 步走查：按 §11.1 在真实数据上逐条走、逐条截图；debug 构建另跑一次自动演示作旁证。
- 专项：玻璃自采样恶性用例（每挂载点文本密集 + 两档字号）；五档 × 浅深文字对比度 ≥4.5:1（大字 ≥3:1）；`dumpsys gfxinfo framestats` 六屏 p90 ≤ 16.7ms 且掉帧 <2%（超标就把折射收缩到 dock 后复测）；TalkBack 六屏人工走查。

用户实机目检为最终视觉裁决；本地截图不是云端验收。

---

## 15. 不变量

- `D-369` 显示契约原样：金额「带符号金额 + 空格 + 币种」、`Asia/Shanghai` 双时间角色、三个汇总词、五类缺值、类型中文名、行标题优先级；既有呈现断言不改（本仓库实测口径：28 个 `*PresentationTest` 文件、2,181 次 `assert*` 调用，2026-12-11 在 S5 基地 `56810b98` 上以 `git ls-tree -r --name-only` 计文件、`git grep -o -E 'assert[A-Za-z]*\('` 计调用；口径是断言调用次数，不等于 `assertEquals` 行数）；既有文案（含首 Tab「首页」）不改，新增入口只写新文案。
- 账务语义、写入路径、schema/迁移/DDL 零变化；金额端到端整数分，禁浮点。
- `.external/` 只读；tracked 文件不写本机路径、个人数据、代理痕迹。
- 桌面走 P8；`UiDesignFamily` 默认值保证既有调用点输出不变。
- 无新增第三方依赖（`backdrop 2.0.1` 已足够）。
- 生产构建无演示数据、无演示开关。
- 回退：Android 根改回 `P8` 即恢复现状；材质可切实色；无 schema、无数据迁移，回退零成本。

---

## 16. 取代与保留

| 对象 | 处置 | 说明 |
| --- | --- | --- |
| `docs/specs/archive/2026-11-08-p8-00-visual-nav-baseline-design.md` §2（暗色六屏基线）、§3（暗色 token 集） | **由本规格取代**（Android 端） | 桌面与 `P8` 分支继续沿用其呈现；该规格文件标 superseded |
| `D-301` 决定第 4 条（暗色六屏与 token 冻结） | **收窄** | 只在 Android 的 `HIG` 设计族被本规格取代；三 Tab、导入入侧栏、净资产按币种分块三条继续有效 |
| `D-136` 第 2 条的玻璃参数（`vibrancy()` + `blur(2.dp)` + `lens(12.dp, 24.dp)`）与「挂点唯一（底部胶囊）」 | **由本规格取代** | 改为 §7.3 的参数与 §7.4 的四挂载点 |
| `D-136` 的两件式封装结构（采样源 + 玻璃面，`D-134` 的分层原则）与「库符号不外泄」 | **保留** | `HigGlass.kt` 沿用同一分层：`GlassBackdropSource` 与 `GlassSurface` 分离，`com.kyant.backdrop` 符号不出 `glass` 包 |
| `D-306` 的自采样结论与 `D-307` 的敌意样本义务 | **保留** | 自采样表面改实色面；滚动后工具栏转内联；玻璃含文本 + 两档字号的用例是 §14.3 的复测项 |
| `D-369` 显示契约（含残余 ①–⑥） | **保留** | 本规格零改动；分类色板与其残余 ② 由本规格 §4.3 关闭（用户已随计划批准） |
| `D-301` 三 Tab / 导入入侧栏 / 净资产按币种分块 | **保留** | 本规格不触碰 |
| `D-373` 的 `E-RES-01` | **保留** | 不因本规格变化，也不声称云端 PASS |
| 2026-12-08「五项入口只加进预览、不动 `app-ui`」的裁决 | **由本规格取代** | 五项入口进 `app-ui`（§12） |
| `P8Tokens.kt` | **保留为纯数据层** | `p8Tokens(palette)` 的取值来源，桌面与 `LEGACY` 组合继续消费；`S5` 不删 |
| `theme/glass/Glass.kt` | **S5 删除** | `HigGlass.kt` 接管后删除；删除前保持两文件并存以稳定桌面编译面 |

---

## 17. 残余（登记，不并入任何 PASS）

1. 语义色与四级 fill 未在 2026 版 HIG 逐项复核；间距与圆角中未标 measured 的项为惯例值。
2. 玻璃的模糊、折射、色散在 Android 上是 `backdrop` 参数的近似，不是 Apple 运行时数值；真机文字对比度与帧率以 §14.3 专项实测为准，未取得前不声称视觉 PASS。
3. 日历格在 H 中无网格样例：按 HIG 与既有行为重排，验收看数据与文案不变、命中区 ≥44、1.3× 不压缩。
4. 「借贷账户」在原型中是禁用占位（「暂未开放」）；本规格不实现它。
5. 抽屉里的「新建账本 / 多账本 / 同步 / 自动锁定」仍是静态说明，不落地。
6. `E-RES-01`（33 屏云端缺证）原样保留，`D-373` 口径不变。
7. 8 槽分类色与金额中性色如实机观感不佳，只改 `higTokens` 一处，不改屏幕。
8. 第 24 页原型自注的演示性决定（行序、多腿 hero 金额、分类色片、修正只演示单腿、作废未演示）按本规格 §11 与既有账务口径执行，不复刻演示数据。
9. 厚润预设的 lens 折射高度取挂载点 bezel 上限 16dp（H 的厚润位移读数是 8–14px），以真机观感与 §14.3 的性能实测校准；这是本规格的取值，不是 Apple 运行时参数。
10. H 是 Git 忽略的本地文件，可被单独改动；本规格已按 H 原文校对取值（含修复轮），此后以实现本文件值为准，`H:行号` 只作溯源。

---

## 18. 关联文档

- 决定：`D-374`（批准本规格并登记取代/保留范围）、`D-369`（显示契约）、`D-301`、`D-136`、`D-134`、`D-306`、`D-307`、`D-373`。
- 执行台账：`docs/ANDROID_HIG_IMPLEMENTATION_PLAN.local.md`（本地、Git 忽略；切片顺序与角色路由）。
- 状态：`docs/CURRENT_STATE.md`、`docs/ROADMAP.md`、`docs/PROJECT_MAP.md`、`docs/PROJECT_STATE.local.md`。
