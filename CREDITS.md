# CREDITS / 来源与致谢

本文件记录 Fta（`mariusarva/Fta`，CNB 镜像 `fta-fork/Fta`）的修改声明、上游项目、并入的功能来源与第三方致谢。
本仓库是 [Mangi-11/Eta](https://github.com/Mangi-11/Eta) 的**修改版（fork）**，自 2026-12 起由 `mariusarva` 维护并修改源码。
修改记录见 [docs/CHANGELOG-FORK.md](docs/CHANGELOG-FORK.md) 与 Git 历史；原项目版权归原作者所有。

## 1. 上游基础项目
- **[Mangi-11/Eta](https://github.com/Mangi-11/Eta)** — 本仓库的上游。
  - 许可证：GPL-3.0（见仓库根目录 [LICENSE](LICENSE)）。
  - 版权：Copyright © 2026 蛮吉 (Mangi-11)。
  - 本 fork 保留上游 `LICENSE` 全文，所有修改与新增同样按 GPL-3.0 发布，不附加额外限制。
  - 主线同步记录见 [docs/CHANGELOG-FORK.md](docs/CHANGELOG-FORK.md)。

## 2. 并入功能与移植来源
以下项目为 GPL-3.0 兼容的开源来源；移植或参考的改动在提交信息、发布说明与 `docs/CHANGELOG-FORK.md` 中有对应记录。

### ZhengNan-dev/eta-flat
- 仓库：<https://github.com/ZhengNan-dev/eta-flat>
- 参考基线：v4.5.0，提交 `6c572bd8df7e`（分支 `feat/chat-flat-rich-ui`）
- 许可证：GPL-3.0
- Fta 中的移植/适配内容：
  - 上下文压缩摘要面板：`ui/components/ContextCompactionSheet.kt`（1.3.44 移植）。
  - 聊天自定义背景：`ui/components/chat/shell/ChatBackgroundLayer.kt`、`ChatBackgroundPresets.kt`、`ChatBackgroundStorage.kt`、`ui/screens/settings/ChatBackgroundSettingsSection.kt` 与相关外观设置字段（1.3.44 移植并修复顶栏/底栏玻璃采样）。
  - Photo Picker 降级：`ui/components/PhotoPickerFallback.kt` 及选图/读图失败降级流程（1.3.44 移植）。
  - 崩溃浮窗与崩溃报告补项、内置 `fta-doctor` 技能（1.3.19 移植/改写自 eta-flat `eta-flat-doctor`）。
  - 连接器中心思路与模板结构：`agent/connector/BuiltinConnectors.kt`、`CustomWebConnectorGenerator.kt` 参考 eta-flat `agent/plugin/connector/BuiltinConnectors.kt`、`CustomWebConnectorGenerator.kt` 用原生 Kotlin 重写（不包含其 QuickJS 插件运行时）。

## 3. 第三方库与参考项目
详见 README「参考与致谢」章节；主要包括但不限于：
- [Pi Coding Agent](https://github.com/earendil-works/pi) — Agent Runtime 设计参考。
- [OmniBot](https://github.com/omnimind-ai/OmniBot) — Android AI Agent 参考项目。
- [libxposed API](https://github.com/libxposed/api) — 现代 Xposed API。
- [Miuix](https://github.com/compose-miuix-ui/miuix) 与 [COUI](https://github.com/suqi8/coui) — UI 组件库。
- 其他 Gradle 依赖的许可证与版权声明由各依赖自带的 metadata / pom / LICENSE 文件保持；本仓库未移除或替换这些声明。

## 4. 分发与源码获取
- 源码（GitHub）：<https://github.com/mariusarva/Fta>（分支 `rebase`）
- 源码（CNB）：<https://cnb.cool/fta-fork/Fta>（分支 `rebase`）
- 每个 Release 的 APK 与对应源码提交通过 `versionName` 的 `+<commit>` 后缀对应；对应 tag 指向同一提交。
- 若发现署名遗漏或需要更正，请通过仓库 Issue 指出，我们会补录。

## 5. 声明
- `Eta`、`Mangi-11` 等名称仅用于说明来源，不代表上游作者对本 fork 的认可或背书。
- 本文件用于记录来源与致谢，不修改也不替代 [LICENSE](LICENSE)（GPL-3.0）的条款。
