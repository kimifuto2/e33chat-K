# E33Chat × Material Design 3 重构方案

> 范围：`main`（Minecraft 1.21.11 Fabric），并预留 `mc26.2` / `mc26.3` 的同步路径  
> 状态：**方案与预览稿，尚未改动游戏代码**  
> 预览：`docs/md3/*.png`（静态设计稿，非实机截图）
>
> **重要修订（用户反馈，优先级最高）**：保持 E33Chat 原有布局、组件位置与信息结构不变，只把视觉语言替换为 MD3。预览 `02-chat-dark.png` 与新增的 `06`–`09` 均按此重绘（原 90px 侧栏 / 24px 标题栏 / 26px 底栏 / 170×132 表情面板等，按 2× 绘制）。`01 / 03 / 04 / 05` 是上一版“布局重组”探索稿，其中 Navigation Drawer / Rail / Bottom Sheet / 重排 Composer 等结构性建议已作废；后续按“原布局 + MD3 视觉层”执行并重绘其余预览。

## 预览图索引

| 预览 | 说明 |
|---|---|
| [01-chat-light.png](01-chat-light.png) | 主界面 · 浅色 · 扩展窗口：持久导航抽屉、消息气泡、引用、图片消息、输入区 |
| [02-chat-dark.png](02-chat-dark.png) | **原布局 · 深色 · 群聊 + 表情面板（MD3 视觉稿，2× 绘制）**：左侧 90px 侧栏、居中标题+时间、右对齐自己气泡、底部 26px 工具栏、170×132 表情弹层 |
| [03-settings-light.png](03-settings-light.png) | 设置页 · 浅色：动态配色、开关、滑块、实时预览、保存栏 |
| [04-system.png](04-system.png) | 设计系统板：色彩角色、形状、字阶、控件、对话框、横幅与列表状态 |
| [05-adaptive.png](05-adaptive.png) | （上一版布局探索稿，仅作视觉参考）Expanded / Compact / Spatial 三档与令牌 |
| [06-chat-light-original.png](06-chat-light-original.png) | **原布局 · 浅色 · 私聊 + 图片消息**（2×）：选中 Alex，引用、图片+说明、系统动作行、原底栏 |
| [07-settings-original.png](07-settings-original.png) | **原布局 · 设置页**（浅色，2×）：原分类树 + 右侧选项行 + 气泡预览 + 底部“完成”按钮的 MD3 化 |
| [08-group-dialog-original.png](08-group-dialog-original.png) | **原布局 · 新建群聊模态**（深色，2×）：面板内 scrim + 250×276 卡片（群名、搜索玩家、勾选列表、取消/完成） |
| [09-hud-original.png](09-hud-original.png) | **原布局 HUD**：左下聊天图标 + `[T]` + 公屏小窗（每行气泡）+ 顶部提及/音乐横幅，MD3 视觉 |

---

## 0. 结论摘要

1. **这不是“把配色换成 MD3 色值”的换肤**。当前 UI 的视觉由 42 个颜色字段、两套烘焙 PNG、若干段代码皮肤、以及散落在 20 多个类里的约 360 处直接绘制调用共同决定；要得到真正的 MD3，需要新增一层 **设计令牌 + 统一绘制层 + 组件层**，再把各屏的绘制收口过去。
2. **不动业务与交互逻辑**。协议、服务端、OpenGL 管线、文本选择、输入框焦点、Spatial GUI 3D 挂载、通知横幅的 HUD/Screen 分层、配置保存逻辑全部保持现状；重构只替换“长什么样”和“布局常量”。
3. **默认采用 Material 3 Baseline 动态配色**（种子色 `#6750A4`），提供浅色 / 深色与海蓝、森林绿两套种子色；颜色用**语义角色**（`primary`、`surfaceContainerHigh`、`onSurfaceVariant` …）而不是“42 个具体色值”。
4. **原布局不动，只换视觉**：标题栏、侧栏、消息区、底栏、弹层的尺寸、位置、顺序、信息结构全部沿用现有代码；MD3 只替换色彩角色、圆角/容器、字色、状态层、阴影与字体层级。不再改侧栏为 Drawer/Rail，不再把表情面板改成 Bottom Sheet。
5. **骨架先行**：先把材质、圆角、字阶、状态层、阴影、组件规范落成代码，再迁移主聊天屏，随后是弹层 / HUD / 设置 / 二级界面；每阶段都给可回退的 jar 和实机对照图，不一次性推倒 6,948 行的 `ChatBubbleScreen`。

估算：全量完成约 **8–10 个工作轮**（每轮 = 一次可构建、可实机对照的交付；不含用户测试等待）。其中第 1–2 轮完成后就能看到主界面成品的实机效果。

### 0.1 原布局约束（最新口径）

**几何与信息结构保持原样**（实现时全部保留现有常量与命中矩形，只改绘制样式）：

- 主面板：默认物理宽 `panelWidth=1000`（按 GUI 缩放换算逻辑宽），可配置；非 Spatial 时贴左 `x=0`（侧栏展开时 `panelX=90`），高度铺满；无外层大圆角卡片，不改居中浮窗。
- 标题栏 24 逻辑 px：左菜单 + 免打扰，中间**居中标题 + 下方小号时间**，右侧群设置（仅群聊）+ 关闭；不作左对齐 Top App Bar。
- 侧栏 90 逻辑 px：顶部搜索框（64×15）+ “+”按钮（16×16）；下方**世界频道一行**，随后玩家/私聊/群聊混排列表（不新增“频道/私聊/群聊”分组标题、不改时间列，不换头像列宽）；底部在线状态行；不改成 Drawer/Rail。
- 消息区：他人头像在左、气泡在右；自己头像在最右、气泡在其左；发送者名称位于气泡上方；无每条消息的独立时间；图片/表情仍为无气泡方向对齐；日期/时间分隔仍居中；仅替换气泡底色、圆角、引用卡、名称/正文颜色。
- 底栏 26 逻辑 px：**左侧齿轮**；中间输入框（14 逻辑高，外扩 2）；右侧依次图片、表情、发送；顺序、位置、输入框拉伸手感不变，不做“胶囊 + 独立发送 FAB 重排”。
- 表情面板：**170×132 逻辑 px 的锚定弹层**（贴底栏上方 4px，靠右夹取），顶部 3 等分 Tab（😊 Emoji / ✧ 颜文字 / 表情包），内容为“常用”及分类标题 + 9 列 18px 格子；不改 Bottom Sheet，不加拖动手柄/标题栏/分类 Chips。
- 快捷语、搜索、设置菜单、回复条、输入编辑浮层、图片合成器、群聊模态、图片查看器、配置屏的**位置与结构**全部保持现状；只换底色/圆角/字色/状态层，并把原版控件的像素外观替换为 MD3 外观。

---

## 1. 先理解代码：现状审计

### 1.1 界面入口与体量

| 区域 | 文件 | 行数 | 绘制/结构特点 |
|---|---|---:|---|
| 主聊天屏 | `ChatBubbleScreen.java` | 6,948 | 标题栏、侧边栏、消息、输入栏、菜单、弹层、图片查看器、群聊模态全部在一个类里；布局、绘制、命中共用常量/`bubbleRects` 等回填 |
| 客户端设置 | `config/ChatBubbleConfigScreen.java` | 1,288 | 左侧分类树 + 右侧选项行；`OptionDef/Ref` 注册表统一驱动构建、变更跟踪、回滚；控件用原版 `ButtonWidget`/`SliderWidget`/`TextFieldWidget` |
| 服务端设置 / 通道节食 | `config/ServerConfigScreen.java` / `ChannelDietScreen.java` | 734 / 461 | 与客户端设置同构的标签 + 选项行；通道节食有自绘开关与行 |
| 群聊模态 | `chat/group/GroupModal.java`、`GroupCreateScreen.java`、`GroupSettingsScreen.java`、`GroupUi.java` | 192 + 478 + 723 + 辅助 | **不是独立 Screen**，而是画在聊天面板矩形内的模态卡片；输入事件由 `ChatBubbleScreen` 优先分发给 `activeGroupModal` |
| 聊天内弹层 | `ui/ChatEmojiPanel.java`、`ChatQuickChatPanel.java`、`ChatSearchPanel.java`、`ChatSettingsMenu.java`、`ImageMessageComposer.java`、`PlayerActionMenu.java`、`PlayerActionCustomPopup.java`、`ImageViewerOverlay.java` | 955 / 193 / 99 / 93 / 336 / 118 / 193 / 337 | 各自持有固定宽高与点击命中；部分依赖原版 `TextFieldWidget`（搜索、快捷语）并手动补焦点/拖拽记账 |
| 独立屏 | `ui/ImageViewerScreen.java`、`ui/BedScreen.java` | 93 / 70 | 图片查看器、睡觉时聊天图标/提示 |
| HUD 与横幅 | `render/ChatBubbleHudOverlay.java`、`PublicChatOverlay.java`、`chat/notification/MentionNotificationBanner.java`、`MusicIslandBanner.java` | 195 / 770 / 596 / 368 | HUD 层与 Screen 层有严格的显示顺序约定；横幅要避让 Jade / Boss 血条，并在 Spatial 下留在 2D 顶层 |

`main` 使用 1.21.11 的 `DrawContext`（`g.fill` / `g.drawText` / `g.drawTexture`）。`mc26.2` 与 `mc26.3` 的 `ChatBubbleScreen` 约 6,884 / 6,889 行，已用 `UiCanvas` 包住 `GuiGraphicsExtractor`（`extractRenderState`、`pose`、`text`、`blit`），输入层、`isPauseScreen`、鼠标键号等另有版本差异。**任何 UI 层改动都要三支一起编译，不能整文件互拷。**

### 1.2 现有的主题/绘制链路

```
ChatBubbleConfig (theme / themeAccent / themeCustom / ownBubbleColor / ...)
        │
        ▼
ChatBubbleTheme (7 套枚举 + Colors 42 字段 + 6 种 Accent + resolve/mix/overlay)
        │
        ├── Appearance.snapshot()  ← 无自定义覆盖时按 (theme, accent) 缓存
        │
        ├── DARK / BEIGE：走 assets/e33chat/textures/gui/{dark,light}/ 下各 40 个 PNG
        └── BLUE / GREEN / CYAN / PINK / ORANGE：UiTextureManager.rl() 返回 skin/<theme>/<el>，
                由 SkinRenderer 用 g.fill + 顶部高光/底部暗边画纯色皮肤
        │
        ▼
ColoredTextureRenderer / RoundRectRenderer / 直接 g.fill / g.drawText
```

关键事实：

- **`ChatBubbleTheme.Colors` 有 42 个字段**（面板、标题、底栏、侧栏、输入框、弹层、右键菜单、滚动条、横幅、配置屏、关闭按钮等各一组），`themeCustom` 可以逐字段 HEX 覆盖；默认强调色 `BLUE` 只在 `applyAccent == false` 时沿用主题自带色，自定义强调色会按比例混入若干字段。它适合“在现有皮肤上换色”，但**字段语义不是 MD3 角色**：例如 `sidebarItemSelected` 可能是近黑灰，`inputBg` 与 `surfaceContainerHighest` 不是一回事。
- **暗色 / 米色仍依赖烘焙纹理**；其余 5 套“代码皮肤”实际是 `SkinRenderer` 的纯色矩形 + 上下 1px 高光/暗边（`texture/SkinRenderer.java`）。也就是说：主界面的大面积面板、侧边栏、标题栏没有真正的圆角/色调分层，立体感主要由旧 PNG 和零散 `RoundRectRenderer` 提供。
- **气泡颜色是独立于主题的配置**：`ownBubbleColor`（默认空 = 主题强调色）、`otherBubbleColor`（默认 `#4A4A4A`）、`ownTextColor` / `otherTextColor`（默认白）。因此现在“主题”与“气泡”不是同一套角色体系，直接换 MD3 调色板会出现白字压浅紫等对比度问题。
- **`RoundRectRenderer` 的抗锯齿圆角做法**：按 `(w, h, radius)` 用 SDF 生成一张白色 alpha 蒙版 `NativeImage` 并注册为动态纹理，再用 `GUI_TEXTURED` 顶点色染色；缓存上限 **96**，满了就 **全量清空**。颜色/阴影/描边都靠“画两层圆角”模拟。MD3 要引入更多圆角、阴影、胶囊与状态层，这个缓存策略在滚动时会频繁失效。
- **图标**：暗/亮目录里各 40 个 PNG（22 个背景元素 + 图标剪影）。图标是白色/深色剪影，能用 tint 染色；新增的 Material 图标可继续用 16×16/2x 位图，不需要引入字体。
- **动效**：`Animation` 已有 progress/easeOutBack 等；`UiTokens` 只有两档圆角（8 / 16）、一组硬阴影（offset 2, alpha 0x30）、基础间距和 200/150ms 弹层时长。没有状态层（hover / pressed / focus）、字阶、密度或高度等级。
- **固定像素尺寸**：`TITLE_H=24`、`BAR_H=26`、`SIDEBAR_W=90`、`SIDEBAR_ITEM_H=22`、`ICON_S=14`、`INPUT_H=14`、`PAD=8`、`CTX_ITEM_H=18`；配置屏 `ROW_H=32`、`INPUT_W=90`。默认 `panelWidth=1000`、`bubbleCornerRadius=4`、`messageGap=6`、`avatarSize=20`、`panelOpacity=80`、`blurEnabled=true`、`bubbleSize=9`。
- **直接绘制分散**：源码静态计数约 360 处绘制调用（`RoundRectRenderer.fill/panel` 115、带纹理绘制 83、`g.fill` 51、`g.drawText` 114），跨 20 多个类；没有统一的组件边界或状态管理。
- **配置屏的原版控件**：`ButtonWidget`、`SliderWidget`、`TextFieldWidget` 提供焦点、键盘、拖拽行为，但外观由原版纹理决定，和自绘区域风格割裂。改变它们必须保留输入行为，尤其是 `TextFieldWidget` 的 `textX/textY`、`setX/setY` 与选区逻辑。

### 1.3 不能破坏的硬约束（重构红线）

1. **协议零改动**：`network/*`、`server/*`、Paper 插件、群聊 / 图片 / 玩家动作 / 配置同步 payload 全部不动。
2. **配置键向后兼容**：`ChatBubbleConfig` 是 80+ 字段的 record，新增字段必须可空并同步 `defaults()`、所有 `withXxx()`、`mergeWithDefaults`、配置屏 `saveAll()`；旧 JSON 读入不得丢设置。
3. **交互行为不变**：文本拖选 / Ctrl+C / Ctrl+A、输入框拖选、命令候选窗与用法提示、@ 补全、右键菜单、引用双击跳转、滚动条拖动、滚轮 1:1 跟手、群聊模态输入分发、`SpatialGuiCompat` 反射兼容。
4. **分层不变**：HUD 回调与 Screen 层的显示顺序、@ 横幅浮在聊天面板之上、音乐横幅被聊天面板遮住、Spatial 下横幅留在 2D HUD、图片查看器在 Spatial 下使用独立 Screen、Jade / Boss 血条避让、公屏小窗只在面板关闭时画。
5. **三端同步**：`main`（`DrawContext`、Yarn）、`mc26.2` / `mc26.3`（`UiCanvas` / `GuiGraphicsExtractor`、Mojang 名、输入差异）。UI 层必须在三端都能编译；不把 `ChatBubbleScreen` 当复制粘贴的单位。
6. **资源包与旧主题可回退**：旧 `dark` / `beige` 纹理路径与资源包覆盖能力在过渡期保留；MD3 模式下不读取烘焙背景 PNG。

### 1.4 为什么不能直接“套 MD3 色表”

- 42 个字段里没有 `primaryContainer` / `surfaceContainerHigh` / `outlineVariant` / `onSurfaceVariant` 这样的角色对应，硬映射会让旧主题的部分区域（标题栏、侧栏选中、输入框、菜单）失去层级。
- 旧气泡四色是用户直填 HEX，可任意破坏对比度；MD3 需要从角色自动派生 `on*` 色。
- 现有 5 套“代码皮肤”是直角色块，没有圆角/高度/状态层；MD3 的观感主要来自**色调表面 + 形状 + 字阶 + 状态层**，不是换几个色值。
- 旧 PNG 烘焙了描边与内阴影，无法通过 tint 或滤镜变成 MD3 的 tonal surface。

---

## 2. 目标与设计原则

**一句话目标**：把 E33Chat 从“Minecraft 聊天增强面板”升级成一套**材质化、自适应、可主题化的聊天工作台**；看起来像 Google 的 Material 3，用起来仍是原来的 E33Chat。

设计原则：

1. **色调表面优先，描边最后**：用 `surface` → `surfaceContainerLow` → `surfaceContainer` → `surfaceContainerHigh` → `surfaceContainerHighest` 区分层级；只有输入框聚焦、分割线、描边按钮才用 `outlineVariant` / `outline`。
2. **主色只给真正重要的东西**：主操作（发送、保存）、当前选中项、未读强调、链接/可交互文本。大面积背景永远不用主色。
3. **形状是语法**：胶囊 = 可点击主操作/筛选标签；16–20px 圆角 = 卡片/浮层；不对称圆角 = 对话气泡；全圆 = 头像/圆形按钮。所有值来自形状阶梯，不散落魔法数字。
4. **层级靠明度跃迁，不靠纯黑阴影**：M3 的 dark 主题用 `surfaceContainer*` 的明度递进；阴影只作辅助，且控制在 2 层内。
5. **状态可见、但不刺眼**：hover 用 `onSurface` 8% 覆盖，pressed 12%，focus 10%；选中项用 `secondaryContainer` 整行着色（旧界面已有此经验：只换文字色不够明显）。禁用态用 38% / 12% 标准不透明度，不另造灰色。
6. **原布局下的视觉收敛**：保持原窗口/面板的尺寸与裁剪逻辑（`panelWidth` 配置、侧栏 90、Spatial 固定尺寸），不让 MD3 改变结构；在紧凑逻辑像素下自动选用更小的圆角/间距/图标视觉尺寸，不把大屏预览当固定尺寸。
7. **游戏优先的克制**：不使用大面积玻璃模糊叠加、不引入持续每帧重算的 shader；动效只用在开合、切换、浮层进入退出，滚动/拖拽保持直接响应。
8. **预览稿与实机解耦**：预览图用系统无衬线字体说明比例与层级；实机默认继续使用 Minecraft 位图字体，通过字号、颜色、字距、留白表达字阶。是否打包字体是单独决策（见 §10）。

---

## 3. 设计令牌（Design Tokens）

### 3.1 色彩角色

不复用旧的 42 字段 `Colors` 作为设计源，新增一套 **Md3ColorScheme**（约 30 个角色）：

| 组 | 角色 |
|---|---|
| Primary | `primary`, `onPrimary`, `primaryContainer`, `onPrimaryContainer` |
| Secondary | `secondary`, `onSecondary`, `secondaryContainer`, `onSecondaryContainer` |
| Tertiary | `tertiary`, `onTertiary`, `tertiaryContainer`, `onTertiaryContainer` |
| Error / 扩展语义 | `error`, `onError`, `errorContainer`, `onErrorContainer`；扩展 `success`, `onSuccess`, `successContainer`；扩展 `dnd`, `onDnd`, `dndContainer` |
| Surface | `surface`, `onSurface`, `surfaceVariant`, `onSurfaceVariant`, `surfaceDim`, `surfaceBright`, `surfaceContainerLowest/Low/默认/High/Highest` |
| Outline / 其他 | `outline`, `outlineVariant`, `inverseSurface`, `inverseOnSurface`, `inversePrimary`, `scrim` |

默认 Baseline 调色板（浅色 / 深色）：

| 角色 | Light | Dark |
|---|---|---|
| primary / onPrimary | `#6750A4` / `#FFFFFF` | `#D0BCFF` / `#381E72` |
| primaryContainer / on | `#EADDFF` / `#21005D` | `#4F378B` / `#EADDFF` |
| secondaryContainer / on | `#E8DEF8` / `#1D192B` | `#4A4458` / `#E8DEF8` |
| tertiaryContainer / on | `#FFD8E4` / `#31111D` | `#633B48` / `#FFD8E4` |
| surface / onSurface | `#FEF7FF` / `#1D1B20` | `#141218` / `#E6E0E9` |
| surfaceContainerLow / High / Highest | `#F7F2FA` / `#ECE6F0` / `#E6E0E9` | `#1D1B20` / `#2B2930` / `#36343B` |
| outline / outlineVariant | `#79747E` / `#CAC4D0` | `#938F99` / `#49454F` |
| error | `#B3261E` | `#F2B8B5` |

**语义扩展**（M3 允许自定义角色）：

- `dnd` 族 = 免打扰紫（隔离于 primary 与 error，继续保留“紫色月亮 = 免打扰”的识别习惯）；dark 下用较亮的 `dnd` 文字配 `dndContainer` 底。
- `success` 族 = 在线 / 连接成功（替代现在的 `0xFF55FF55` 和 `0xFF386A20` 散写）。

**颜色来源**：用 Material Color Utilities 的 HCT 方案在**构建前**生成调色板表（Node 脚本），产出静态 Java 表，不在客户端运行时计算。首批三套种子：

- `baseline` · 紫罗兰 `#6750A4`（默认，预览图使用）
- `ocean` · 海蓝 `#00639B`
- `forest` · 森林绿 `#2E6B4F`

每套含 light / dark 两组；后续如需任意 HEX 种子，再把 HCT 算法以精简 Java 实现或“最近预设 + 主色覆写”的方式放进高级设置。

### 3.2 旧配色 → 新角色的适配与迁移

过渡期保留 `ChatBubbleTheme` / `Appearance.snapshot()`，新增适配器 `Md3ThemeAdapter`：

- `DARK` → MD3 dark baseline；`BEIGE` → MD3 light baseline；`BLUE / GREEN / CYAN / PINK / ORANGE` → 按最接近的预设种子 + 明暗映射（精确表在阶段 1 固化）。
- `themeAccent` 仅用于选择种子；`themeCustom` 在 MD3 模式默认不逐字段生效（它是旧字段语义，会破坏角色关系），可在高级里保留一个 **“主色覆盖（primary）”** 输入，由系统自动推导 `onPrimary` 并检查对比度；经典模式仍完整支持 42 项覆盖。
- 旧气泡色四字段：MD3 模式下**不直接使用**；`ownBubble = primary`、`onOwnBubble = onPrimary`、`otherBubble = surfaceContainerHigh`、`onOtherBubble = onSurface`。如果用户显式打开“自定义气泡颜色”，继续尊重并按对比度自动选黑/白文字（沿用现有 `ownBubbleFg` 思路，但实现移到 Md3 角色层）。
- 新配置键（均为可空、缺省回退，不动旧键）：
  - `ui_style`: `"md3"` / `"classic"`
  - `md3_palette`: `"baseline"` / `"ocean"` / `"forest"`
  - `md3_mode`: `"light"` / `"dark"`
  - **建议默认**：新安装 `ui_style="md3"`；老配置升级后首次也默认 `md3`，设置页保留“经典外观”开关可随时切回（用户确认后执行）。

### 3.3 形状（Shape Scale）

| Token | 圆角 | 用途 |
|---|---:|---|
| `shapeExtraSmall` | 4px | 气泡的小角落（tail/side 不对称角） |
| `shapeSmall` | 8px | 日期标签、分段按钮内块、小输入框 |
| `shapeMedium` | 12px | 菜单、下拉、紧凑输入框、小卡片 |
| `shapeLarge` | 16px | 卡片、对话气泡、紧凑 FAB |
| `shapeExtraLarge` | 20–24px | 面板内模态、对话框、弹出面板的圆角 |
| `shapeFull` | `h/2` | 按钮、搜索栏、Chip、头像、Icon Button |
| 对话框 | 24–28px | 居中对话框（MD3 28 在上限，紧凑模式取 24） |

预览中的不对称气泡：他人消息 `4 / 16 / 16 / 16`，自己消息 `16 / 16 / 4 / 16`。原 `bubbleCornerRadius` 的“0 = 直角”自定义在经典模式保留；MD3 模式下它映射为 `shapeLarge` 的 8–20 范围，默认 14–16。

### 3.4 字阶与字体

| Token | 建议逻辑字号（Expanded / Compact） | 用途 |
|---|---|---|
| `titleLarge` | 18–20 / 13–14 | 会话标题、设置页主标题 |
| `titleMedium` | 14–16 / 11.5–13 | 设置分组、卡片标题、弹层标题 |
| `bodyMedium` | 13–15 / 9–10.5 | 消息正文、设置说明、输入文字 |
| `labelLarge` | 11–12.5 / 9–10.5 | 按钮、标签、发送者名、徽标 |
| `labelSmall` | 9.5–11 / 8–9.5 | 时间、状态行、拖动手柄说明 |

实机说明（必须明确）：

- Minecraft 默认位图字体字高约 9px，没有真正的字重轴；实机里的“标题更重”首先靠**字号 + 主色/onSurface + 留白**表达，必要时只在标题处用 0.5–1px 偏移的“伪粗”或启用资源包字体。
- **默认不打包 CJK 字体**（思源黑体/Noto Sans SC 子集体积与许可成本高）；预览图为了展示 MD3 版式用了系统无衬线字体，两者不等价。若希望实机也接近预览，需要单独立项做一个只含 UI 字符的位图字体子集，或提供资源包字体钩子。这是 §10 的一个拍板项。
- 自定义 `bubbleSize` 继续保留为缩放系数（把正文按比例放大/缩小），但 MD3 默认以密度档给出的 `bodyMedium` 为准。

### 3.5 间距、密度与尺寸

4px 基础栅格：`2 / 4 / 8 / 12 / 16 / 20 / 24 / 32`。**不再按 MD3 窗口尺寸类别重排布局**；原有几何常量全部保留：

| 元素 | 保留的逻辑尺寸 | MD3 只改的视觉属性 |
|---|---|---|
| 主面板 | `panelWidth` 配置宽（默认物理 1000，按 GUI 缩放换算；侧栏展开时 `panelX=90`） | 背景 = 半透明 `surface` + 原模糊逻辑；去掉烘焙纹理描边/内阴影 |
| 标题栏 | `TITLE_H=24`，居中标题 + 下方小时间；左菜单/DND、右群设置/关闭 | 底色 `surfaceContainer` 或叠在 `surface` 上，图标颜色/圆角按钮底，标题 `title` 色、时间 `onSurfaceVariant` |
| 侧栏 | `SIDEBAR_W=90`，搜索框 64×15、`+` 16×16；玩家行 22、群行 28 | 背景 `surfaceContainerLow`，公共行/行底色，选中行 `secondaryContainer` + 3px 指示条，在线点 `success`，未读 `error` 胶囊 |
| 消息 | `PAD=8`、`BUBBLE_PAD_X=6`、`BUBBLE_PAD_Y=4`、`avatarSize` 默认 20、`NAME_H=10`、`messageGap` 默认 6 | 气泡/引用角色色、14px 级圆角（小角 4）、名称 `primary`、正文 `onSurface`/`onPrimary` |
| 底栏 | `BAR_H=26`、`ICON_S=14`、输入框 14 高外扩 2；齿轮在左，图片/表情/发送在右 | 底栏 `surfaceContainer`，圆角图标按钮底，输入框 `surfaceContainerHighest` 胶囊描边，激活态 `secondaryContainer`，发送 `primary` |
| 表情面板 | 170×132，贴底栏上方 4，靠右夹取；3 等分 Tab 18 高；9 列 18px 格子 | 面板 `surfaceContainerHigh`/圆角 18、选中 Tab `secondaryContainer` 药丸、标题线 `outlineVariant`、emoji 悬停状态层 |
| 菜单 / 弹层 | 保持各自现有尺寸与锚点（右键菜单 80×18/行、设置菜单 100×18/行、群聊卡片 `preferredWidth/Height` 等） | 12–20px 圆角、`surfaceContainerHigh`、状态层、2 层软阴影、Text/Filled 按钮外观 |
| 设置屏 | 保留 `CAT_X=24 / CAT_W=96 / ROW_H=32 / 输入宽 90` 的现有几何 | 只换卡片、开关、滑块、输入框、按钮的绘制外观与角色色 |

Spatial 3D 仍由 `SpatialPanelConfig`（默认 400×438，最小 280×240）约束；**Spatial 内的一切排布保持现状**（首次展开侧栏、居中面板、横幅在 2D 顶层）。

视觉密度随逻辑像素缩放自动收敛：实际 GUI 中字体只有 9px 左右时，MD3 形状/间距取紧凑档（圆角 10–14、按钮视觉 26–32、4–8px 内距）；上表与预览里的“2×”只是为了让原尺寸在展示图中可读，**不是建议在游戏里放大所有控件**。

### 3.6 高度、状态层、动效

| 层级 | 表面角色 | 用途 |
|---|---|---|
| 0 | `surface` | 主聊天区、设置主区 |
| 1 | `surfaceContainerLow` | 侧栏、设置分类栏、卡片、输入区底 |
| 2 | `surfaceContainerLow/High` | 卡片、菜单、下拉、Chip 未选中底 |
| 3 | `surfaceContainerHigh/Highest` | 表情/快捷语/搜索等锚定弹层、弹出的编辑浮层、对话框内容 |
| 4 | `inverseSurface` | 提及横幅、Snackbar、Toast（最高优先级瞬时信息） |

阴影最多两层（近层 1–2px、远层 6–12px，alpha ≤ 0.28），只给真正悬浮的层；面板/卡片在深色下靠 `surfaceContainer*` 的明度差，而不是重阴影。

状态层（overlay 在容器色上，不改变容器角色）：

- hover 8% / focus 10% / pressed 12% / dragged 16%（颜色取 `onSurface` 或当前 on 容器色）。
- disabled：内容 38% / 容器 12%。
- 选中：`secondaryContainer` 整行或整块，不只改文字色；同时保留 3px 指示条（列表/树）或勾选图标（chip/segmented）。
- 滚动条：轨道透明或 `outlineVariant` 25%，滑块 `outline`/`outlineVariant`，hover 变 `onSurfaceVariant`；不采用主色大块。

动效（只做进入/退出/切换）：

- 打开 200ms `emphasizedDecelerate`（`cubic-bezier(0.05, 0.7, 0.1, 1)`），关闭 150ms `emphasizedAccelerate`（`cubic-bezier(0.3, 0, 0.8, 0.15)`）。
- 面板开合/切换 250ms `emphasized`；弹层从原锚点淡入/上滑 200ms；菜单从锚点缩放/淡入 150–200ms。
- 滚动、拖拽滚动条、拖选文本**不加补间**；沿用现有 `Animation` 时钟 `Util.getMeasuringTimeMs()`，不另起时钟源。

---

## 4. 组件映射（现有元素 → MD3 组件）

> 按最新约束：**只取右列的视觉属性**（角色色、圆角、字色、状态层、阴影），所有组件的位置、尺寸、顺序、交互边界沿用现有实现；“如何排布”以 §0.1 为准。

| 现有元素 | MD3 对应 | 关键变化 |
|---|---|---|
| 顶栏 `renderTitleBar`（24px，居中标题） | **Center-aligned Top App Bar 的视觉** | 仍 24px 高、居中标题+下方时间；左菜单/免打扰、右群设置/关闭原位；只换图标按钮底/图标色、标题与时间字色，不加搜索按钮、不改左对齐 |
| 侧栏 `renderSidebar`（90px 折叠条） | **Navigation Drawer 的色调表面（仅视觉）** | 保留 90px 宽、搜索(64×15)+16×16「+」、世界频道行、玩家/群混排列表、底部状态行；选中行整行 `secondaryContainer` + 3px 指示条；不改宽/不删列表/不分组 |
| 顶栏菜单按钮、底栏齿轮、关闭、月亮等 | **Icon Button（standard / filled / tonal / outlined）** | 统一命中 32–40 视觉 18–22；DND 激活 = `tertiaryContainer` 药丸图标按钮 + 月亮填充；不再各自画 1px 描边双层 |
| 自绘 `RoundRectRenderer` 小按钮 | **Filled / Tonal / Outlined / Text Button** | 高 36–40，圆角全圆；主操作实心 `primary`，次操作 `secondaryContainer`，破坏性操作用 `error` 文字/容器 |
| 底栏 `renderBottomBar` | **紧凑 Composer 的视觉** | 保留 26px 高、左齿轮、输入框 14 高外扩 2、右侧图片/表情/发送的原顺序与位置；只换底栏底色、圆角按钮底、输入框底色/描边、激活态与发送键主色 |
| 文字气泡 | **Message Bubble 容器** | 他人：`surfaceContainerHigh` + `onSurface`，不对称圆角；自己：`primary` + `onPrimary`，不对称圆角；气泡正文 `bodyMedium`；名称与时间在气泡外 `labelSmall`（名称 `primary`，时间 `onSurfaceVariant`） |
| 引用块 | **Quote Reply 卡片** | `surfaceContainerHighest` 底、左侧 3px `primary` 条、12px 圆角；引用条路径/双击跳转/同步不变 |
| 系统消息 / 动作行 | **无容器居中标签 / Assist Chip** | `labelSmall` `onSurfaceVariant`，小型动作行用 `surfaceContainerHigh` 胶囊包住图标；不再画半透明底块 |
| 图片附件 / 表情消息 | **Attachment Card** | 圆角 16 的媒体卡片，保持原有无气泡、按方向对齐、最大 160 逻辑 px/320 物理 px；选中/右键/预览/多图堆叠、间距动画不变 |
| 时间分隔 | **Assist/Date 标签** | 小号 `surfaceContainerHigh` 胶囊或只留文字 + 细线；居中 |
| 消息上的 `×N` 重复标记 | **Badge（tonal）** | `secondaryContainer` 或 `tertiaryContainer` 小徽标，不抢正文主色 |
| 未读红点 / 未读数 | **Badge / Small Badge** | 有数字用 `error` 容器（高 18 胶囊）；无数字用 8px 圆点 + 2px surface 描边；去掉旧版 3px 跳动（或仅在 HUD 保留极轻的呼吸） |
| 在线状态点 / 在线人数 | **Status Dot + Label** | `success` 小圆点（8px）+ `labelSmall`；离线用 `outline`；不再写死 `0xFF55FF55` |
| 标题栏设置菜单 `ChatSettingsMenu` | **Menu（Dropdown）** | `surfaceContainerHigh`、12px 圆角、行高 28–32、hover 用 8% 状态层、图标用 `onSurfaceVariant` |
| 消息右键菜单 / 二级菜单 / 玩家动作菜单 | **Menu / Context Menu** | 同样圆角 12，`surfaceContainerHigh` 或 `highest`；破坏性操作（屏蔽/踢出）用 `error` 文字；锚点定位逻辑不变 |
| 表情面板 `ChatEmojiPanel` | **锚定 Popup 面板（保持原 170×132）** | 保留 3 等分 Tab（😊 Emoji / ✧ 颜文字 / 表情包）、18 高 Tab 条、分类标题+分隔线、9 列 18px 格子、滚动条与悬停；只换面板底/圆角、激活 Tab `secondaryContainer` 药丸、标题/线/emoji 悬停状态层 |
| 快捷语 `ChatQuickChatPanel` | **锚定 List Popup（保持原位置/高度）** | 保留行高 14 逻辑、最多 8 行、尾部删除、内嵌过滤框；只换表面角色、圆角、悬停状态层与按钮底 |
| 搜索条 `ChatSearchPanel` | **悬浮 Search Popup（保持原位置）** | 保留贴输入框上方 4px、宽 180 夹取、内嵌原输入框；只换胶囊表面 `surfaceContainerHigh`、前置搜索图标色、计数与占位颜色 |
| 回复条 `renderReplyBar` | **Input Chip / Reply Preview** | 12px 圆角 `surfaceContainerHigh` + 主色竖条 + 关闭 icon button |
| 输入编辑浮层 `drawInputEditor` | **Expanded Text Field Overlay** | 表面同输入区但 elevation+1，圆角 16，保留全部光标/选区/滚动逻辑 |
| 图片合成器 `ImageMessageComposer` | **附件预览弹层（保持原结构）** | 保留原有高度、位置、缩略图排列与添加入口；只换表面色、缩略图圆角、删除角标与上传状态提示的视觉 |
| 群聊新建 / 邀请 / 设置（`GroupModal` 及两个子类） | **Basic Dialog / Full-screen Dialog on Scrim** | 卡片 24–28px 圆角、`surfaceContainerHigh`、标题 `titleLarge`、输入框 `surfaceContainerLowest/Highest`、次按钮 Text、主按钮 Filled；破坏性“解散/退出”用 `error` 按钮；仍只覆盖聊天面板矩形并吞掉输入 |
| 配置屏 / 服务端配置 / 通道节食 | **Settings 的视觉（保持现结构）** | 保留现有左侧分类树 + 右侧选项行几何与 `OptionDef` 注册表；只换背景/分组标题/选中行、开关/滑块/按钮/输入框的 MD3 外观与角色色 |
| 图片查看器（Overlay / Screen） | **Full-screen Dialog / Extended FAB controls** | 圆角 20 的浮动工具条、圆形 icon button、底部保存/打开为 Tonal/Filled 按钮；缩放/拖动/2048 缓存逻辑不变 |
| 公屏小窗 `PublicChatOverlay` | **Compact Message Stack** | 四种既有样式（纯文字 / 面板 / 每行气泡 / 单行跑马灯）保留，分别映射到 MD3 标签、`surfaceContainer` 卡片、气泡、inverseSurface 胶囊 |
| 提及 / 系统邀请横幅 `MentionNotificationBanner` | **Large Action Chip / Banner** | `inverseSurface` 胶囊 + 头像 + 标题/摘要 + Filled/Tonal “查看/接受/拒绝”；保留堆叠、避让 Jade/Boss、Spatial 2D 顶层 |
| 音乐横幅 `MusicIslandBanner` | **Media Pill** | `surfaceContainerHigh` 胶囊 + 40px 圆角封面 + 曲名/艺术家 + 时间 + 暂停/播放 icon button；折叠成小白条的逻辑不变，只是颜色角色化 |
| Toast / 保存提示 | **Snackbar** | `inverseSurface` 圆角 12 + 可选 action（打开文件夹/撤销）；HUD 左下角聊天图标可改为 tonal 圆角方块，保留原位置与 `[T]` 提示 |
| 睡觉时 “起床” 按钮 | **Filled Tonal Button** | 保持原 `ButtonWidget` 逻辑与 HUD 层位置，只在 MD3 模式下换外观/尺寸 token |

**保留的 E33Chat 识别点**（避免变成通用聊天软件）：

- 像素玩家头像 / 群聊九宫格或四宫格头像放在 MD3 圆角方形底上（“MC 内容 × MD3 容器”）。
- 免打扰紫月亮、在线绿点、未读徽标、在线人数状态行。
- 图片直接嵌在消息流里（MD3 卡片容器）、表情直接插入输入框的交互。
- 引用跳转、@ 同步、动作行、音乐联动、Spatial 3D 模式。

---

## 5. 屏幕级方案

### 5.1 主聊天屏（`ChatBubbleScreen`）

**结构完全保持现状**（见 §0.1 与预览 `02-chat-dark.png`）：左侧 90 逻辑 px 侧栏（可开合）+ 配置宽度的主面板；主面板内 `24px 标题栏（居中标题 + 时间）` → 消息区 → `26px 底栏（左齿轮 + 输入框 + 图片/表情/发送）`；表情/快捷语/搜索仍以锚定弹层出现在底栏上方；群聊模态仍盖在聊天面板矩形内。

- **侧栏**：不改成 Drawer/Rail、不加分组标题；保留搜索框 64×15 + `+` 16×16、世界频道行、玩家/私聊/群聊混排行、底部在线状态行。MD3 改造只在原位置上换 `surfaceContainerLow` 底、`secondaryContainer` 选中行、头像圆角方形、绿色在线点、`error` 未读胶囊与 `primaryContainer` 的“+”按钮。
- **标题栏**：保持 24px 高度与居中标题/时间；左菜单 + 免打扰、右群设置/关闭；图标从“1px 描边小方块”换成圆形 tonal icon button（仍落在原 15×15 逻辑命中框附近），底色换 `surfaceContainer` 系。
- **消息流**：保持头像/气泡方向、发送者名称位置、日期分隔居中、`hideRepeatedAvatars`、`messageGap`、`avatarSize`、`bubbleSize` 与进入动画；只把气泡/引用换成 MD3 角色色与不对称圆角，名称用 `primary`，时间分隔用 `surfaceContainerHigh` 胶囊。
- **图片/表情消息**：保持无气泡、按方向对齐、160/320 尺寸限制、悬停删除、多图间距、淡入淡出与双击预览；只换缩略图圆角与容器色。
- **底栏与输入区**：保持左齿轮、中间输入框、右侧图片/表情/发送的顺序与 26px 高度；输入框仍外扩 2、无内嵌前导图标、无独立 Composer 重排；回复条、展开编辑浮层、命令候选窗、@ 补全的位置与几何均沿用现有 `syncSuggestionGeometry`、`inputBarY` 等实现。MD3 只换底栏底色、按钮底、输入框胶囊描边、激活态 `secondaryContainer` 与发送按钮 `primary`。
- **滚动条**：保留原位置、宽度（6 逻辑）与拖动/点击行为；只把颜色换成 `outlineVariant` 轨道 + `outline`/`onSurfaceVariant` 滑块，并保持悬停变亮。
- **视觉签名**：不再使用 `panel_bg.png` 的描边/内阴影；主面板背景改为半透明 `surface`（沿用原 `panelOpacity` 与 `BlurRenderer` 逻辑），侧栏 `surfaceContainerLow`，用色差而不是硬分割线分区。

### 5.2 设置 / 服务端配置 / 通道节食

- 保留 `OptionDef / Ref / Tracked` 与 `snapshot / revertAll / saveAll` 不变，仅替换视图层。
- 布局保持现状：左侧分类树（`CAT_X=24 / CAT_W=96 / CAT_ROW_H=22`）+ 右侧选项行与原有预览区（仅气泡/字体小节）+ 底部按钮；**不新增**右侧常驻预览栏或额外 Chips 行。MD3 只把左侧底色换 `surfaceContainerLow`、选中行 `secondaryContainer`，右侧选项行加淡卡片底，视觉上更像设置面板。
- 控件：
  - 布尔：`Md3Switch`（46×26，开 = `primary` 轨道 + `onPrimary` 滑块内勾）。
  - 数值/滑块：`Md3Slider`（4px 轨道、16px 滑块、值标签在右；可直接拖动，行为仍写回原 `IntSlider` 的 setter）。
  - 枚举：`Md3Segmented`（2–4 项）或 `Md3Select` 胶囊下拉；选项多时保留循环按钮但加宽/加图标。
  - HEX / 文本：保留 `TextFieldWidget`，`setDrawsBackground(false)`、`setTextShadow(false)`，由绘制层在下面画 48px 高的 MD3 容器（filled：`surfaceContainerHighest` 底 + 2px 下边框，focus 用 `primary`）；`mkHexBox` 的校验逻辑不变。
- 主题：仍使用现有 `THEME_CYCLE` / `ACCENT_CYCLE` 的选项行位置，只把循环按钮做成 MD3 下拉样式并补充一组小幅色卡预览；若后续决定加种子选择，也沿用原 `OptionDef` 注册表追加行，不改左侧树结构。
- 实时预览：沿用现有 `drawBubblePreview` 的位置与高度，只把预览气泡/分隔线换成 MD3 角色色；不新增右侧预览栏。
- `ServerConfigScreen` 复用相同组件（输入框 170px 宽、模板行预览/错误文本用 `error`/`onSurfaceVariant`）；`ChannelDietScreen` 的自绘开关换成 `Md3Switch`，行/说明/保存逻辑不动。

### 5.3 弹层族群

- 统一使用 `Md3Popup` / `Md3Menu` / `Md3Dialog` 的**视觉壳**（不是新布局）：圆角、底色、状态层、进出场动效、命中区保持原实现，只换绘制。
- **表情 / 快捷语 / 附件合成器**：保留原锚定尺寸、位置、内部网格/行高与滚动；表情面板仍为 170×132 + 3 等分 Tab + 分类标题；快捷语仍为行高 14、最多 8 行；搜索/快捷语的原版输入框继续作为唯一编辑源，只把背景/光标/占位色接入 MD3 角色。
- **搜索条**：保持贴输入框上方 4px 的原位置与原输入控件，只换胶囊底、图标/计数/占位颜色。
- **菜单**（顶栏设置菜单、消息右键、玩家动作）：保持原尺寸（右键菜单宽 80 逻辑、行高 18、设置菜单宽 100、行高 18 等）与锚点翻转逻辑，只换 12px 圆角、`surfaceContainerHigh` 底、状态层与图标色。
- **输入编辑浮层 / 回复条 / @ 补全**：保留原位置、尺寸与交互；@ 补全列表的背景色通过现有 `SuggestionWindowColorMixin` 调整为新角色（MD3 模式），不回退原版像素风。

### 5.4 群聊与图片查看器

- **GroupModal 系列**：改为 MD3 Dialog：`surfaceContainerHigh` 卡片（24–28 圆角、最多 2 层软阴影）、`titleLarge`、`titleMedium` + 输入字段、成员行（头像 + 名称 + 右侧 MD3 复选/移除 icon button，允许破坏性文字 `error`）、底部右对齐 Text/Filled 按钮。仍画在聊天面板矩形内，保留 `ensureLayout()` 和输入事件优先分发。
- **ImageViewerOverlay / ImageViewerScreen**：全屏遮罩 `scrim` 60–70% + 顶部浮动工具条（返回、文件名、缩放比例、保存/打开）与底部/右下操作按钮全部换成 MD3 药丸/圆形 icon button；图片容器圆角 16；保留滚轮锚点缩放、拖动、2048 缓存、保存/打开文件夹逻辑。

### 5.5 HUD、横幅与公屏小窗

- 提及 / 邀请横幅：`inverseSurface` 胶囊（48px 高）+ 28px 头像 + 标题/摘要 + Filled/Tonal 动作；堆叠间距 6–8，最大条数沿用；Jade/Boss 避让、Spatial 2D 层不变。
- 音乐横幅：`surfaceContainerHigh` 媒体胶囊（56px 高），封面 40 圆角 12，标题/艺术家两行，时间胶囊/播放暂停；折叠白条保留（改为 `inverseSurface`/`outlineVariant` 的 2px 指示条，位置不变）。
- 公屏小窗四样式保留：A 纯文字（白字 + 墨色描边/阴影 → 实机可读性优先、保持原样力），B 半透明面板（`surfaceContainer` 半透明 + 12 圆角），C 每行气泡（MD3 小气泡，16–18 高，尾角 4），D 跑马灯（`inverseSurface` 胶囊）。`PublicOverlayStyle` 与静默淡出逻辑不动。
- HUD 左下角聊天图标：仍 16px 位置与 `[T]` 提示，MD3 模式下改为 `primaryContainer` 圆角方块/圆形底 + 主色图标更醒目；红点用 error 徽标并保留原显隐规则。
- 睡觉时“起床”按钮：保留 HUD 层与点击逻辑，用 Filled Tonal Button 样式与紧凑尺寸。

---

## 6. 技术架构与改动清单

### 6.1 新增模块（三端共享设计，绘制适配分端）

```
com.niuqu.chatbubble.render.md3
  Md3Tokens         栅格、密度档、圆角、尺寸、动效时长
  Md3ColorScheme    颜色角色 record（约 30 个 ARGB 字段）
  Md3Palettes       生成的 baseline/ocean/forest × light/dark 静态表
  Md3SchemeResolver 根据配置/种子/明暗输出 Md3ColorScheme
  Md3ThemeAdapter   旧 Colors → Md3ColorScheme（仅过渡/嵌入旧调用点用）
  Md3Canvas         跨版本绘制接口：fillRound / strokeRound / surface / shadow / text / icon / scissor
  Md3Draw           9-slice 圆角/阴影/状态层缓存与降级（仅依赖 Md3Canvas）
  Md3Layout         原布局常量与绘制边界辅助（标题栏/侧栏/消息/底栏/弹层），不做结构性重排
  Md3Widgets        按钮、IconButton、Chip、Switch、Slider、Segmented、Card、ListRow、EmptyState
  Md3Overlays       菜单、Sheet、Dialog、Snackbar/Banner 的壳与状态层
```

- **`Md3Canvas` 适配**：`main` 用 `DrawContext` 实现；`mc26.2/mc26.3` 委托已有 `UiCanvas`（内部 `GuiGraphicsExtractor`）。MD3 绘制逻辑只写一份，三端只维护薄适配器。1.21.11 目前没有 `UiCanvas`，这一步相当于把 26.x 已有的做法补全到三端。
- **`Md3Draw` 渲染**：把“按 (w,h,r) 生成整张蒙版”的 `RoundRectRenderer` 替换为**九宫格圆角蒙版**（按半径档缓存 2r×2r 蒙版，四角固定、四边与中心拉伸；填充/描边/阴影复用）或至少按 `(radius, shadow)` 的 LRU 缓存；解决 96 张全清导致的滚动抖动。阴影 = 2 层 alpha 圆角叠层，无高斯模糊。若 1.21.11 API 对 9 宫格 `drawTexture` 子区域有约束，则用 3×3 九次绘制封装；任一路径失败回退 `g.fill`，不崩溃。
- **状态层**：`Md3Draw.stateLayer(bounds, shape, state)` 统一叠色（hover 8% / pressed 12% / focus 10% / disabled 38%），由组件在同一帧绘制，不在业务类各写一套。
- **组件边界**：`Md3Bounds`（x,y,w,h）同时供绘制与命中使用；ChatBubbleScreen 里现有的 `bubbleRects`、`clickableSpans`、`quoteRects`、`inviteButtons` 等回填机制保留，只是坐标由布局函数产出。
- **控件**：`Md3Button` / `Md3Switch` / `Md3Slider` 继承 `ClickableWidget` 或 `SliderWidget` 的既有语义（Tab 焦点、空格/回车触发、拖动），绘制覆盖为 MD3；**文本输入不重造**，继续用 `TextFieldWidget`（26.x 为 `EditBox`），MD3 只画容器并设置文字色/无阴影/无背景。注意 `TextFieldWidget` 用 `setX/setY/setWidth/setHeight`，不要直接改字段；输入编辑浮层仍用原 `chatField` 作为唯一编辑源。

### 6.2 现有文件改动面（按阶段）

| 文件/区域 | 改动 |
|---|---|
| `render/Appearance.java` | 新增 `md3()` / `md3OrNull()` 快照缓存；保留 `snapshot()` 给经典模式与未迁移调用 |
| `render/ChatBubbleTheme.java` / `ThemePreset.java` | 经典模式原样保留；MD3 模式由 `Md3SchemeResolver` 提供角色，不再读 42 字段 |
| `ChatBubbleScreen.java` | 仅拆/改绘制方法：`renderSidebar`、`renderTitleBar`、`renderBottomBar`、`renderMessages`、`renderBubble`、`renderTimeSeparator`、`renderScrollbar`、各 popup 调用点、`renderTree` 等；交互函数与逻辑尽量不动；常量逐步迁到 `Md3Layout` |
| `texture/ColoredTextureRenderer.java`、`SkinRenderer.java`、`RoundRectRenderer.java` | MD3 模式下不再走烘焙 PNG/旧圆角；新增 `Md3Draw` 路径；经典模式兼容保留 |
| `config/ChatBubbleConfig.java`、`ConfigManager.java`、`ChatBubbleConfigScreen.java` | 增 3 个可空键并同步所有构造/复制/合并点；设置页接入 MD3 控件与主题卡；保留 OptionDef 注册表与保存逻辑 |
| `config/ServerConfigScreen.java`、`ChannelDietScreen.java` | 复用 Md3 卡片/控件/页头页脚；不改保存/校验/发送 |
| `ui/ChatEmojiPanel.java`、`ChatQuickChatPanel.java`、`ChatSearchPanel.java`、`ChatSettingsMenu.java`、`ImageMessageComposer.java`、`PlayerActionMenu.java`、`PlayerActionCustomPopup.java`、`ImageViewerOverlay.java` | 在原有尺寸/位置内替换底、圆角、状态层、字色；复用通用 Popup/Menu 的视觉壳；输入与命中逻辑保留 |
| `chat/group/GroupModal.java`、`GroupCreateScreen.java`、`GroupSettingsScreen.java`、`GroupUi.java` | `GroupUi` 工具改为 Md3 角色与组件；保留 `ensureLayout`、遮罩、事件分发 |
| `render/PublicChatOverlay.java`、`ChatBubbleHudOverlay.java`、`chat/notification/*Banner.java`、`ui/BedScreen.java`、`ui/ImageViewerScreen.java` | 样式 token 化；显示层与避让逻辑不动 |
| `mixin/SuggestionWindowColorMixin.java`、`TextFieldWidgetSelectionMixin.java` | 候选框/选区颜色接入 MD3 角色；仅当需要时增加新注入，并做三端产物校验 |
| 不改 | `network/*`、`server/*`、`store/*`、`image/*` 逻辑、`paper-plugin/*`、协议/序列化 |

### 6.3 性能预算

- 圆角/阴影/状态层缓存必须有界；禁止按 `(w,h,r)` 为每个消息气泡生成新纹理（滚动时尺寸连续变化会瞬间打满缓存）。使用九宫格或按半径档缓存。
- 每帧新增分配尽量为 0：颜色快照/角色表缓存；布局结果复用；不在渲染循环 new `ArrayList`；文本测量沿用现有缓存策略。
- 阴影只用 2 层 alpha 圆角，不做实时高斯模糊；`BlurRenderer` 只在 `panelOpacity < 1` 时按原逻辑触发，次数不增加。
- 验收对比：同一场景（200 条消息滚动 + 打开表情面板）改造前后的 UI 帧耗时；目标新增开销在测量噪声内（例如 < 0.3 ms/帧），且无 GC 峰值；若超标先优化缓存/合并 draw call，不砍视觉效果。

---

## 7. 分阶段实施计划

| 阶段 | 内容 | 交付物 | 验收 | 估算 |
|---|---|---|---|---:|
| **P0 基线** | 三支构建确认；在测试实例截取浅/深/紧凑/Spatial 基线；确定配置迁移规则与默认方案 | 基线截图目录 + 本方案定稿 | 截图可重复；旧 jar 可回退 | 0.5 轮 |
| **P1 地基** | `Md3Tokens / Colors / Palettes / Canvas / Draw / ThemeAdapter`；`Md3Switch / Md3Button` 两个样例控件；MD3 开关（可隐藏）+ 颜色快照；`Appearance.md3()` | 可编译三支的骨架；默认 `classic` 下零视觉变化 | `classic` 截图与基线一致；MD3 样例页可显示全部角色与九宫格圆角 | 1.5 轮 |
| **P2 主聊天屏** | **保持原布局**：侧栏、居中标题栏、消息区（气泡/引用/系统行/时间/图片/滚动条）、底栏原顺序的 MD3 视觉化；`header / sidebar / messages / composer` 绘制分区重组（不改几何） | 原布局 MD3 主聊天屏（先浅色 + Baseline，深色同批，参照重绘后的预览 02） | 所有消息操作、文本选择、滚动、输入、@、引用、图片预览通过；原尺寸与多 GUI 缩放截图对照 | 2–2.5 轮 |
| **P3 弹层 / HUD** | 锚定弹层视觉化：表情 170×132、快捷语、附件合成器、Search、Menus、PlayerAction、InputEditor、图片查看器；提及/音乐横幅、Snackbar、公屏小窗四样式、HUD 图标 | 全部浮层 MD3 化（位置/结构不变） | 弹层开合/焦点/命令候选、快捷语增删、表情分类滚动、长文本折行、Spatial 2D 横幅与避让回归 | 1.5–2 轮 |
| **P4 设置与二级界面** | `Md3Switch / Slider / Segmented / Select / TextField 容器`；`ChatBubbleConfigScreen`、`ServerConfigScreen`、`ChannelDietScreen`；`GroupModal` 系列（新建/邀请/设置） | 设置与群聊全套 MD3 | 配置项逐项可编辑/保存/回退；`changeCount` 与旧键往返；群聊全流程、踢人/解散二次确认可用 | 1.5–2 轮 |
| **P5 收尾 / 兼容** | 原布局下多 GUI 缩放与长文本自查、Spatial 3D 280×240 最小尺寸、DND/未读/在线/选中状态统一；运动曲线、性能优化；md3 成为默认，classic 保留一个版本；文档/迁移说明；按原布局重绘其余预览 | 三端 jar + 最终对照截图；决策项确认后定默认 | 见 §8 全部通过；用户实机验收 | 1–1.5 轮 |

合计约 **8–10 个工作轮**。P2 结束即可先给你主界面实机截图确认风格方向，再继续 P3–P5，避免全部做完才发现方向偏差。

---

## 8. 验证与验收口径

### 8.1 构建与静态校验

- `main` / `mc26.2` / `mc26.3` 三支均 `BUILD SUCCESSFUL`（按项目既有 `--offline` 方式；`build -x test` 视环境）。
- 新增/修改的类进入产物 jar（`jar tf` 核对）；若新增 Mixin 注入，按既有护栏校验 `@Mixin` 目标、`method=` 与 `@At target` 描述符（三支分别校验）。
- 配置往返：旧 JSON（无新键）→ 加载 → 保存 → 再加载，不丢 42 项自定义/其它键；未知/非法新值回退默认。

### 8.2 视觉矩阵（实机截图）

- 分辨率/缩放：GUI 缩放使逻辑窗口约为 **480×270、640×360、800×450、960×540、1280×720** 各一组；另测 1440×900 的大窗。
- 主题：浅色 + 深色 × Baseline（至少）；海蓝/森林绿各一张抽检。
- 画面：主界面（有/无抽屉、有/无侧栏）、表情 Sheet、搜索、右键菜单、玩家动作菜单、输入编辑浮层、图片查看器、群聊新建/设置、配置屏（外观/气泡预览）、服务端配置、通道节食、公屏小窗 4 样式、提及/音乐横幅、睡觉界面、Spatial 3D（400×438 与 280×240）。
- 文案：中/英；长中文、长英文、超长玩家名、9 图消息、纯表情、系统动作行。
- 对比度：脚本对实际角色配对计算 WCAG，正文 ≥ 4.5:1，大字/图标 ≥ 3:1；不靠颜色单独表达状态（选中/错误/禁用同时有形状或图标）。

### 8.3 交互回归清单（每次 P2 后必跑）

- [ ] 输入框：点击聚焦/失焦、拖选、Shift 选区、Ctrl+A/C/V/X、粘贴多行/表情/图片；光标位置与背景对齐（不出现文字画在旧位置）。
- [ ] 命令：`/` 候选窗位置、上下键选择、Tab/回车、用法/报错提示行、侧栏开合后候选位置跟随。
- [ ] 消息：滚轮/拖滚动条/点击轨道、新消息直达底部、滚到上方时的“新消息”提示、时间分隔、长消息折行、引用双击跳转/高亮、重复消息计数。
- [ ] 图片：点击/双击/右键、多图保存/复制/引用、悬停删除、图片合成器预览、Spatial 下独立查看器。
- [ ] 表情/快捷语：打开/关闭其它弹层互斥、分类/最近同步、快捷语增删改、焦点仍在原输入框。
- [ ] 群聊：新建、邀请、接受/拒绝、设置改名、添加/踢出、权限、解散/退出二次确认、模态遮罩/ESC/点外关闭。
- [ ] DND：公屏/私聊/群各自独立，月亮状态与列表标记、@ 仍提醒。
- [ ] 设置：保存/退出/还原、修改计数、预览实时刷新、滑块/开关/枚举/HEX 校验、服务端配置保存/取消、通道节食写盘。
- [ ] Spatial GUI：3D 面板居中、首次展开侧栏、2D 横幅在 HUD 顶层、3D 中不播放自身开合动画、图片查看器行为。
- [ ] 兼容：Jade 框避让、Boss 血条避让、玩家列表折叠、音乐横幅折叠、旧主题/资源包在 classic 模式下的表现。

### 8.4 性能

- 200 条消息滚动 + 表情面板打开 + 1 个聊天窗口：对比改造前后 UI 帧耗时；无持续分配尖峰；无圆角纹理缓存打满/清空抖动。
- 打开聊天面板的平均帧时间较基线增加 ≤ 0.3–0.5 ms（同机同场景同 GUI 缩放）；若超标，优先优化 `Md3Draw` 缓存与文字测量，不牺牲交互。

---

## 9. 风险与对策

| 风险 | 表现 | 对策 |
|---|---|---|
| 命中区与绘制漂移 | 按钮画在这里、点在那里 | 布局输出 `Md3Bounds` 同时供绘制/命中；气泡等仍回填旧命中结构；逐屏点击矩阵回归 |
| 文本输入回归 | 光标错位、输入不响应、选区不可见 | 不重造输入框；保留原 `TextFieldWidget` 作为唯一编辑源；用 `setX/setY`；MD3 仅画容器与配色 |
| 圆角缓存抖动 | 滚动/打开长列表掉帧 | 九宫格蒙版或半径档 LRU；禁止按每个气泡尺寸建纹理；有界缓存 + 软降级 |
| 三端漂移 | 只有 1.21.11 能构建 | 设计层共享；Canvas 适配分端；每阶段三支编译 + mixin 静态校验 |
| Spatial / 横幅层级回归 | 3D 面板遮挡横幅、动画错位 | 保留 HUD/Screen 分层与 2D 顶层绘制约定；不把横幅搬入 Screen；通过 `SpatialGuiCompat` 现有判定分支 |
| 旧主题与资源包冲突 | 用户自定义 PNG/颜色突然失效 | classic 模式完整保留；MD3 独立角色；旧键保留 + 迁移表 + 设置页可切回；文档说明 |
| 字体与预览不一致 | 实机与设计稿观感有差距 | 方案明确两套口径；先在实机用 MC 字体验收比例/对比，字体子集作为独立拍板项 |
| 自定义气泡色破坏 MD3 | 白字压浅底、看不清 | MD3 模式默认角色化；只允许显式高级覆盖并自动推导对比色/告警 |
| 范围过大 | 一次改 6,948 行，问题难定位 | 分 P0–P5；先地基/主界面再扩展；每轮交付可回退 jar + 对照截图 |

---

## 10. 需要你拍板的 4 件事（附建议）

1. **默认种子色**：建议默认 **Material Baseline 紫 `#6750A4`**（最像 Google 官方 MD3 示例），同时提供 **海蓝 `#00639B`** 与 **森林绿 `#2E6B4F`**。若你更想要“Google 蓝”为默认，可在 P1 前改，不影响结构。
2. **实机字体**：建议第一阶段**继续使用 Minecraft 默认位图字体**（零体积、零许可风险），只靠字号/颜色/留白做字阶，用实机截图验收；若你希望实机也接近预览的无衬线观感，另加一个“UI 字体子集”任务（只打包界面用到的字符，预计增加几百 KB，需确认字体许可）。
3. **旧主题去留**：建议 `ui_style="md3"` 成为新默认，保留 `classic` 开关 + 旧 7 套主题至少一个版本用于回退；确认稳定后再决定是否移除旧 PNG 皮肤代码。旧 `themeCustom` 在 MD3 下不逐字段生效（只保留主色覆盖），以免破坏角色对比度——是否接受？
4. **推进节奏**：建议按 **P1 地基 → P2 主聊天屏（先给实机截图）→ 你确认后继续 P3–P5** 的检查点推进；若希望一步到位，也可以连续做到 P4 再统一验收（但发现问题时改动面更大）。

---

## 附录：预览稿生成说明

- 预览源文件：`docs/md3/preview.css`、`docs/md3/build-previews.mjs`、`docs/md3/render-previews.mjs`、`docs/md3/*.html`。
- 重新生成：`node docs/md3/build-previews.mjs && node docs/md3/render-previews.mjs`（后者使用本机 Microsoft Edge 无头模式渲染 PNG，可用 `EDGE_PATH` 覆盖路径）。
- 预览中的头像、图片、表情、歌曲名与消息内容均为设计稿示例；表情在实机由模组内置的 Fluent Emoji 位图字体渲染，头像来自真实皮肤，字体默认用 Minecraft 位图字体。
- `02-chat-dark.png` 按原布局 1:1 几何、以 2× 像素绘制（逻辑画布 720×450：90px 侧栏 + 500px 主面板 + 130px 世界露边），便于看清原 9px 字体的真实比例；实机仍按原逻辑像素绘制，不放大 2×。`01 / 03 / 04 / 05` 是上一版布局探索稿，布局相关部分已作废，仅保留其视觉语言参考。
