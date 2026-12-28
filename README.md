# ArcBBM

> **ArcBBM** 是 [AktuelleKamera/BiliClassic](https://github.com/AktuelleKamera/BiliClassic)（哔哩经典）的分支，由 `Ymomoark` 本仓库维护（fork 于 2026-12-26）。
> 上游作者们为这个项目的诞生和旧设备适配倾注了大量心血；ArcBBM 在其开源（GPLv3）基础上维护添加修改。

面向自有设备的第三方哔哩客户端项目，仅安卓分支。尽量继承上游的极佳兼容。    
自有设备：手中的高安卓版本手机、安卓4.4.3的kindlefire、也许还有老安卓电视。    
维护大概不积极，纯自用来的。

## ArcBBM 快速说明

- **应用名称**：ArcBBM； 可与上游哔哩经典共存。
- **版本关系**：开发时261226基于上游 `0.5.3` 开发中源码及问题修复，使用独立版本号。
- **下载**：[Releases 下载](https://github.com/Ymomoark/ArcBBM/releases)
- **反馈 ArcBBM 问题**：[Issues](https://github.com/Ymomoark/ArcBBM/issues)（ArcBBM 的问题请不要跑去上游反馈群或上游 Issues 找原作者麻烦哦）。
- **本仓库分支**：只维护 `android` 主分支（上游支持更多旧平台）。
> ⚠️ **AI Warning**
> - 本项目包含大量由 AI 辅助编写、修改与审查的代码，虽经编译校验与人工核对，仍可能存在未知缺陷，介意者请勿参考与使用。

## 免责声明

本应用为第三方开源项目，与哔哩哔哩（上海宽娱数码科技有限公司）无关。

- 本应用仅用于学习和研究目的，所有视频内容版权归上海宽娱数码科技有限公司及其权利人所有
- 本应用仅提供视频播放功能，所有视频内容来自bilibili.com公开接口
- 用户应遵守bilibili.com的服务条款，合理使用本应用
- 开发者不对因使用本应用而产生的任何问题承担法律责任
- 本应用仅供个人学习交流使用，请勿用于商业用途
- 本项目包含AI生成代码，如介意建议请勿参考与使用

使用本应用即表示您已阅读并同意本免责声明。

## 当前版本

### ArcBBM 0.5.4

第一版正式维护版：    
修好横竖屏闪烁和短信登录、理顺弹幕与面板、加上视频 CDN 节点选择、把更新检查切到 ArcBBM 自己的渠道，并停止自动打扰上游公告与上报设备统计。    
完整更新说明见 [docs/RELEASE_NOTES.md](docs/RELEASE_NOTES.md)。

### 分支点
上游基线：BiliClassic 0.5.3 开发树（`35d4b73` fork 起点）。


## 基于上游原版添加与修改

- 重构短信登录接口画像与风控保护
- 检查更新-本仓库
- 视频 CDN 节点选择
- 弹幕开关持久化、视频评论区左/右滑出方向可选、侧边面板避让

## 上游服务说明
ArcBBM 对指向 `biliclassic.cn` 等上游服务器的接口做了区分处理：

| 接口 / 功能 | 处理方式 | 原因 |
|------|------|------|
| 检查更新 / 自动更新 | ArcBBM GitHub Release | 分支 |
| 作者公告弹窗 | **关闭自动拉取与弹出** | 上游公告面向上游，避免把上游发布/维护通知弹给 ArcBBM 用户；代码保留 |
| 设备统计自动上报 | **默认关闭** | 不再定时向上游服务器上传安装 UUID 与机型统计，减少统计噪声 |
| 回声洞（查看 / 投稿） | **保留** | 按需触发、有 1 天缓存与多镜像回退，属于原版彩蛋/社区小功能 |
| 帮助中心（使用教程列表与文章） | **保留** | 内容来自上游维护的帮助文档 |
| 番剧时间表 / 新番专题（`schedule*.json` / `newanim*.json`） | **保留** | 番剧相关页面实际数据接口，B 站原接口变动时由上游适配维护 |
| 老格式转码服务（主转换节点、`convert.biliclassic.cn` 等） | **保留** | “清朝格式转码”核心能力依赖上游转换服务，老设备看新视频离不开 |
| 协议文本（`agreement.json`）、首页轮播图 | **保留** | 初次设置协议说明与首页轮播展示，失败均有原有容错 |

感谢上游作者。若未来上游停止其中某项服务，将做对应修改与去除。

## 怎么做的？

以下为上游技术栈说明（ArcBBM 完全沿用同一构建方式）：

- 目前使用Android Studio 2.3.2，其实只是用顺手了（笑）
- Gradle版本在0.5.3之前为3.3，目前使用的是Gradle 4.6
- Java层代码使用Java 7实现，编译原生代码是用的NDK r30配合NDK r10e头文件的混合工具链
- 最低支持API 1 (Android 1.0)，目标API为29
- 二维码生成过去使用的是魔改的SwetakeQRCode，现在采用ZXing 3.3.3
- 参考bilibili-api-collect和PiliPlus实现数据获取
- 使用经深度魔改的IJKPlayer，支持DASH与安卓1.0
- 经过修改的DanmakuFlameMaster库
- 独家魔改support-v4库，支持安卓1.0

### 自行编译说明（ArcBBM）
- 源码层为 Java 7（请勿改用 Java 8+ 语法），`compileSdk 29` / `buildToolsVersion 25.0.0`。
- 本地命令行构建需要 **JDK 8**（AGP 2.3.2 / Gradle 4.6 无法在 JDK 17 上运行 Gradle；但下载/执行新版 `sdkmanager` 装 SDK 包时用 JDK 17 更方便，CI 就是这么干的）：
  ```bash
  JAVA_HOME=/path/to/jdk8 ANDROID_HOME=/path/to/sdk bash ./gradlew --no-daemon :app:assembleDebug
  ```
- 仓库内置固定 debug 签名（`app/debug.keystore.b64`），因此本地编译和 CI 产出的 debug APK 签名一致，可直接覆盖安装。


## 兼容性说明

> ArcBBM 仓库只包含 Android 客户端代码。

#### 兼容性同原版


## 分支说明

### 本仓库（ArcBBM）分支

| 分支 | 说明 |
|------|------|
| `android` | ArcBBM 维护主线（当前唯一分支，所有发版与 CI 均基于此分支） |

### 上游 BiliClassic 仓库的分支（不在本仓库内）

上游项目还包含其他旧版本与跨平台分支，请到上游仓库查看：<https://github.com/AktuelleKamera/BiliClassic/branches>

## 关于向上游回流代码

ArcBBM 是独立维护的 fork。若上游允许，通用性修复可以回馈给上游。

## 致谢

**首先感谢上游原作者们 [BiliClassic](https://github.com/AktuelleKamera/BiliClassic)（哔哩经典 BiliClassic）**，以及在应用内 STAFF 名单中列出的原作者团队、协力者与赞助者——没有上游魔改移植和持续维护，就没有 ArcBBM 能站的地方。

上游 README 原致谢名单（在此一并感谢）：

- 哔哩终端 (BiliClient)
- WearBili
- PiliPlus
- WristBili
- AndResGuard
- DanmakuFlameMaster
- IJKPlayer
- NicoLegacy
- WolfSSL
- ZXing

本项目额外感谢
- [BBSpace](https://github.com/naaammme/bbspace)



## 许可证

本项目使用GPLv3许可证开源。

GPLv3保证您有以下自由：
- 自由使用：您可以自由地运行本软件，用于任何目的
- 自由修改：您可以修改源代码，以适应您的需求
- 自由分发：您可以复制、分发本软件
- 自由改进：您可以将改进后的代码贡献回社区

详细的许可证文本请参阅项目根目录下的LICENSE文件。

## 下载与反馈

**ArcBBM（本仓库）**：
- GitHub: <https://github.com/Ymomoark/ArcBBM>
- Releases 下载: <https://github.com/Ymomoark/ArcBBM/releases>
- 反馈 ArcBBM Issue: <https://github.com/Ymomoark/ArcBBM/issues>

**上游 BiliClassic（原作）**：
- 上游官网: <http://www.biliclassic.cn>
- 上游 GitHub: <https://github.com/AktuelleKamera/BiliClassic>
- 上游反馈 Issue: <https://github.com/AktuelleKamera/BiliClassic/issues>
