# TODOL

**一个全局悬浮窗记事 App。点一下就记，点一下就走。**

> A floating-window note app for Android. Tap to write, tap again to vanish — one motion, no app switching.

[Android 4.0.7 下载](https://github.com/XinMatrix/pub-todol/releases/tag/v4.0.7) · **[TODOL 回顾网页源码](tools/todol-memory/)** · [在线模拟演示](https://xinmatrix.github.io/pub-todol/demo/) · [演示页源码](docs/demo/index.html)

TODOL 是我（陈鑫 / XinMatrix）在大二（2023 年 5 月）用 Kotlin 手写的 Android 应用，从写下第一行代码起，我几乎每天用它记录待办与灵感，一直用到今天。它没赚过一分钱，但是我最成功的作品 —— 因为它解决的不是"记什么"，而是**记录的阻力**。

> **关于「手写」**：2023 年 5 月我开工时，ChatGPT 已发布半年、Copilot 已上线一年，我确实在用它们 —— 但只是卡壳时把报错贴进去问一句。那时候的 AI 读不了项目、出错率高，也没人习惯拿它写代码，认识它是个渐进的过程。所以这个 App 的绝大部分代码是我一个字母一个字母敲的；当年的开发笔记里那句「感谢ChatGPT」也原样留在仓库里（`app/src/main/Bug`），就是悬浮窗弹不出输入法那个卡点。

灵感来自福格行为模型（Fogg Behavior Model）：一个行为能否发生，不只取决于动机，还取决于阻力够不够小。所以 TODOL 把记录成本压到一个动作 —— 在任何界面（微信、相机、文章里）点一下悬浮球，输入框直接弹出、键盘唤起，写完再点一下，无感收起。

## 特性

- **全局悬浮窗**：不切 App、不打断手头的事，点一下唤起输入，再点一下收起
- **极速记录**：无标题、无目录、无分类，输入即保存。编辑时可从浮窗底栏复制整条待办或粘贴文字。
- **本地保存**。待办、已完成历史和收藏都保存在本机 SQLite，录入时可以离线使用。
- **列表位置**。在列表下方置顶、完成或恢复待办时，视口尽量保留原来的条目和位置。
- **备份和迁移**。支持完整数据库导出、合并导入和可选的 Gitee 备份。
- 保留长短笔记切换、子笔记、统计、搜索和收藏。4.0 移除了图片、音频、视频附件和闹钟入口。

## 界面主题

设置中的「界面主题」可以选择简洁或复古。两种主题都沿用 3.0 待办行结构和置顶反馈。复古采用暖色羊皮纸，采用手绘游戏风纸纹，边角有折痕，中央保留浅色阅读区域。[界面说明](docs/appearance.md)

## 备份与迁移

在主界面的设置抽屉里选择「备份完整数据库」或「导入完整数据库」。Android 10 及以上默认导出到「下载 / TODOL_SP_DATA」，Android 9 可以选择保存位置。文件命名为 TODOL_DATABASE_日期_时间.db。

导入时以待办标识去重并保留本机版本。新手机可以直接通过完整数据库恢复历史和收藏。旧版文本导出仍可导入，但其内容范围取决于当时的导出版本。旧版附件路径保留在数据库中，原附件在「下载 / TODOL_SP_DATA」的 image、audio、video 子目录中。

在「Gitee 备份设置」填入已有私有仓库地址和有写权限的访问令牌。验证仓库后可立即备份，保存仓库和令牌即会安排每天本地时间零点的自动备份，范围截至前一天。设置页显示上次成功时间、本机与仓库一致的条数和还有多少条待备份。离线时会在联网后补备最新可用的快照。已完成待办按完成日期写入 `finished/YYYY_MM_DD.txt`，同一天内按完成时间排序。未完成待办按快照日期写入 `now/YYYY_MM_DD.txt`。原先的分散文件在同一安装实例首次使用新格式后从仓库当前目录移走，可以通过 Git 历史查看。本机在零点将之前完成的待办移到对应日期的历史记录。完整恢复使用 SQLite 文件。

## 构建

```bash
# 环境使用 JDK 17 或 21，Gradle 8.7（AGP 8.5）
./gradlew assembleRelease
```

| 项 | 值 |
|---|---|
| 语言 | Kotlin |
| minSdk | 28（Android 9+） |
| compileSdk / targetSdk | 34 |
| 版本 | 4.0.7 |
| 主要依赖 | AndroidX、Material Components、PermissionX、JGit、Gson |

> Android 14（targetSdk 34）要求前台服务声明类型，本项目已适配 `FOREGROUND_SERVICE_TYPE_DATA_SYNC`。若你改动悬浮球服务，请不要删掉 `startForeground(...)` 里的类型参数，否则在 Android 14+ 会崩溃。

## TODOL 回顾

电脑上的独立网页可导入 TODOL 的 SQLite 备份，也可下载 Gitee 中按日期保存的笔记。中文检索和索引在本机完成。需要问答或整理时，可以使用已经登录的 Codex，也可以设置自己的 OpenAI 兼容 API。回答附原文出处，批量整理的标签和依据在「整理结果」中查看。

- [打开公开演示](https://xinmatrix.github.io/pub-todol/demo/)，使用模拟笔记体验。
- [运行本机版](tools/todol-memory/README.md)，在自己的电脑上导入资料并选择模型。

## 下载

[下载 4.0.7 原签名 APK](https://github.com/XinMatrix/pub-todol/releases/tag/v4.0.7)。Android 正式包使用原证书，可覆盖同签名版本。建议先使用应用内的完整数据库备份保存一份数据。

## 开源协议

[MIT](LICENSE)

---

作者：陈鑫 / XinMatrix · 官网 [xinmatrix.top](https://xinmatrix.top) · GitHub [@XinMatrix](https://github.com/XinMatrix)

这个项目是一个人从西安起步、用 AI 与手搓代码一点点试出来的真实记录的一部分。我的全部项目（含失败的）都公开在 [xinmatrix.top](https://xinmatrix.top)。

> `app/src/main/README.md` 保留了 2023 年参赛时的原始开发文档，`app/src/main/Bug` 是当时的开发笔记 —— 没有润色过，如果你想看一个 App 是怎么一点点长出来的，可以从那里读起。
