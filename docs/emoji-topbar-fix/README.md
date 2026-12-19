# 表情面板顶栏修正（原版 `main` 分支）

只修改了 `src/main/java/com/niuqu/chatbubble/ui/ChatEmojiPanel.java`。

- **选中块上下留白**：`TAB_PAD_Y = 2`；选中背景与标签可点区域统一落在 `[py + 2, py + TAB_H - 2)`，不再贴顶也不贴分隔线。
- **标签文字缩小**：`TAB_LABEL_SCALE = 0.75f`，三个标签统一按 0.75 倍绘制（原字号在 18px 顶栏 + 14px 选中块里偏大）。
- **彩色笑脸**：第 0 个标签不再画翻译里的无色 Unicode `😊`（U+1F60A）；改用模组自带 Fluent 彩色字形 `EMOTES[2]`（`emoji.png` 第 3 格，PUA 字形），单独用白色基色绘制以保留原彩色，文字部分只保留 “Emoji”。另两个标签仍用原翻译（`✧ 颜文字`、`表情包`）。
- **绘制与点击共用边界**：
  - `tabBounds(px, pw)` 用 `round(pw * i / 3)` 把顶栏分成首尾相接的三块（旧实现 `pw / 3` 截断，右侧余数既不属于任何标签也无法点击）；
  - 渲染、标签居中、`handleClick` 的标签切换都使用同一个 `tabBounds` / `tabTop` / `tabBottom` 与 `tabAt`；
  - 上下各 2px 留白与分隔线区域不触发标签切换，也不穿透到下方网格。

## 实机验证（`project/runClient`，原版分支，GUI scale 3）

- 截图：`after-full.png`（完整界面）、`after-topbar-zoom.png`（顶栏 2× 放大）。
- 实测点击 「表情包」可从 Emoji 切换到表情包网格（选中块与内容一致）；另一次点击后「颜文字」选中态与内容也正常渲染。
- 构建产物：`project/build/libs/e33chat-Fabric-1.21.11-3.2.3.jar`（1,560,610 B，SHA-256 `981FD7BE…C2F3F3`）。
- 已部署到 `C:\MC\Axolot\profiles\测试\mods\【聊天栏美化】e33chat-Fabric-1.21.11-3.2.3.jar`；上一份 MD3 + 无衬线字体 jar 备份为 `【聊天栏美化】e33chat-Fabric-1.21.11-3.2.3.jar.bak-20261219-md3-font`。

工作区另存一份：`JAR/1.21.11-original-emoji-topbar/e33chat-Fabric-1.21.11-3.2.3.jar`。
