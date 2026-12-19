# E33Chat GUI 改版规划（1.21.11）

日期：2026-12-07  
范围：`main` 分支，Minecraft 1.21.11 Fabric 客户端

## 现状检查

当前 GUI 已经具备完整功能，但视觉入口分散：

- 主聊天屏集中在 `ChatBubbleScreen`，绘制调用很多，消息、输入框、侧栏、标题栏、滚动条和弹层交织在同一类中。
- 配置屏 `ChatBubbleConfigScreen` 已有分类树、右侧滚动面板、主题实时预览和可编辑颜色，但常用项与高级项混在较长的设置树里。
- `ChatEmojiPanel`、`ChatQuickChatPanel`、`ChatSearchPanel`、图片合成器、图片查看器、玩家动作菜单和群聊界面各自拥有局部布局。
- `ChatBubbleTheme` 已定义 42 个颜色字段、7 套预设、强调色和 `themeCustom` 覆盖；`Appearance.snapshot()` 是合适的统一取色入口。
- 深色/浅色资源各有一套 PNG，背景元素仍通过 `UiTextureManager` 和 `ColoredTextureRenderer` 分散绘制。直接给纹理叠滤镜或运行时重着色会损失描边、阴影和高光。

## 改版目标

把界面收敛成一套“聊天工作台”结构：左侧会话导航，中间消息流，底部输入工具栏，右侧只在需要时显示搜索/成员/预览抽屉。保留现有聊天、图片、表情、引用、群聊、DND 和 Spatial GUI 能力。

视觉方向采用深色中性底、蓝紫强调色、细描边、轻微层次和统一 10 px 圆角。主题预设继续复用，颜色仍从 `Appearance.snapshot()` 读取。

## 新界面结构

1. **标题栏**：当前会话名称、在线状态、搜索、群设置、关闭。
2. **会话侧栏**：搜索框、公开频道、私聊、群聊、未读红点；选中项使用强调色竖条和低对比填充。
3. **消息区**：按日期分隔；气泡、引用条、图片附件和系统行统一垂直节奏；底部保留安全边距。
4. **输入工具栏**：表情、图片、快捷语、输入框、发送按钮；附件预览条固定在输入框上方。
5. **抽屉/弹层**：搜索结果、成员列表、右键菜单、玩家动作菜单和图片预览使用同一 `SurfaceStyle`。
6. **配置屏**：左侧改为“基础 / 聊天 / 通知 / 外观 / 媒体 / 高级”六类，右侧每个选项采用卡片式行布局；顶部固定主题预览和保存状态。

## 推荐技术拆分

### 第一阶段：视觉基础（低风险）

- 新增 `UiSurfaceStyle`：统一面板、卡片、描边、悬停、选中、分隔线和圆角参数。
- 新增 `UiLayout`：集中保存侧栏宽度、标题栏高度、输入栏高度、消息间距、抽屉宽度等命名常量。
- 新增 `UiRenderer`：包装 `RoundRectRenderer`、`DrawContext.fill`、文字和纹理绘制。
- 让 `ChatBubbleScreen`、配置屏和弹层优先调用这三个入口；不改变协议和配置键。

### 第二阶段：主聊天屏重排

- 将 `ChatBubbleScreen` 内部按 `drawHeader / drawSidebar / drawMessages / drawComposer / drawOverlays` 分区。
- 把侧栏会话行、顶部操作按钮、输入工具按钮改为统一组件几何。
- 保留现有消息布局和点击命中逻辑，先替换绘制入口，再调整尺寸，避免交互回归。
- 将背景类纹理调用收口到一个 `drawSurface(element, bounds, state)` 方法；暗/浅主题先继续走原纹理，新主题走代码皮肤。

### 第三阶段：配置屏和弹层统一

- 配置屏沿用现有 `loadFromConfig/saveAll/revertAll`，只替换导航和行布局。
- 主题选择器显示 7 个色卡、当前强调色、对比度提示和实时缩略预览。
- `ChatEmojiPanel`、`ChatQuickChatPanel`、`ChatSearchPanel`、`PlayerActionMenu`、`ImageViewerOverlay` 共用相同的弹层底、标题、滚动条和关闭按钮。

### 第四阶段：验收与回归

- 暗色、米色、蓝色各截取主屏、配置屏、右键菜单、图片查看器四组基线。
- 检查窗口缩放、长中文、长玩家名、超长消息、无服务器、群聊和 Spatial GUI。
- 构建命令：`gradlew.bat build -x test`；完全退出游戏后替换 jar，再实机验证。

## 建议的文件改动顺序

1. 新增 `render/UiLayout.java`、`render/UiSurfaceStyle.java`、`render/UiRenderer.java`。
2. 修改 `ChatBubbleScreen.java`，只做绘制分区和背景入口收口。
3. 修改 `ChatBubbleConfigScreen.java`，保留全部配置字段和保存逻辑。
4. 修改 `ui/ChatEmojiPanel.java`、`ChatQuickChatPanel.java`、`ChatSearchPanel.java`、`PlayerActionMenu.java`、`ImageViewerOverlay.java`。
5. 最后再调整 PNG 或新增代码皮肤；不先批量改资源，以免无法判断问题来自布局还是素材。

## 验收标准

- 所有现有按钮、文本选择、滚动、拖拽、右键菜单、图片保存和键盘快捷键继续工作。
- 主聊天屏的主要背景、标题栏、输入栏、弹层和配置屏不再各自使用不同的圆角和间距。
- 主题切换后，正文与背景保持可读；暗/浅原有观感不被破坏。
- 代码皮肤只新增一个绘制入口，不为每套主题复制 39 张 PNG。
- 1.21.11 构建成功，jar 更新时间与实机加载的实例一致。

## 预览稿说明

同目录的 `gui-preview.svg` 是布局预览，不是最终资源图。它展示目标信息架构、尺寸关系和视觉层级；实现时应以游戏字体、实际消息组件和 `Appearance.snapshot()` 的颜色替换示意色。
