# ArcBBM - 安卓1也要看B站！

> **ArcBBM** 是 [AktuelleKamera/BiliClassic](https://github.com/AktuelleKamera/BiliClassic)（哔哩经典）的分支，由 `Ymomoark` 维护（fork 于 2026-12-26）。
> 上游作者 **AktuelleKamera** 为这个项目的诞生和 Android 1.0+ 适配倾注了大量心血；ArcBBM 在其开源（GPLv3）基础上继续修 bug、打磨界面和适配细节。下方保留了上游 README 中详细、俏皮的原文说明，并在对应位置补充了 ArcBBM 的改动与说明。

<img width="1366" height="768" alt="Android 1" src="https://github.com/user-attachments/assets/0dc69bce-f9e5-4bb6-8d15-d66c3044d342" />

一个面向各种旧设备的第三方哔哩哔哩客户端项目，支持Android 1.0+、Windows Mobile 5.0+、Windows Phone 7.0+、Mymobile 0.9.3+和webOS 3.0+。致力于还原2013年前后的经典界面与交互体验，让那些过去的经典设备也能重新看上B站的说~

## ArcBBM 快速说明

- **应用名称**：ArcBBM；**包名**：`io.github.ymomoark.arcbbm`，可与上游哔哩经典官方包**并排安装、互不覆盖**。
- **版本关系**：上游正式版目前仍为 **0.5.2**，上游代码树已推进到 **0.5.3** 开发阶段，作者表示计划年内发布 0.5.3。ArcBBM 首个独立维护版定为 **0.5.4**（`versionCode 5301`），基线基于上游 `0.5.3` 开发树并叠加下方修复，用独立版本号避免与上游 `0.5.3` 混淆，同时高于内测包的 `5300` 以便自动升级。
- **下载**：<https://github.com/Ymomoark/ArcBBM/releases>（首个版本提供通用五 ABI 包 `ArcBBM-0.5.4.apk`，沿用固定签名，内测包可直接覆盖升级，也可在应用内直接检查更新安装）。
- **反馈 ArcBBM 问题**：<https://github.com/Ymomoark/ArcBBM/issues>（ArcBBM 的 bug 请不要跑去上游反馈群或上游 Issues 找原作者麻烦哦）。
- **本仓库分支**：只维护 `android` 主分支（与上游多平台分支表见文末说明）。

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

给老古董继续续命的第一版正式维护版：修好横竖屏闪烁和短信登录、理顺弹幕与面板、加上视频 CDN 节点选择、把更新检查切到 ArcBBM 自己的渠道，并停止自动打扰上游公告与上报设备统计。完整更新说明见 [docs/RELEASE_NOTES.md](docs/RELEASE_NOTES.md)。

### 上游基线参考

- 上游基线：BiliClassic 0.5.3 开发树（`35d4b73` fork 起点）；上游正式版当前为 `0.5.2`。
- 主要接口：动态、播放地址、评论、搜索、空间、字幕等统一走 Web Cookie + WBI 签名；登录接口单独走 App 鉴权参数。

## Android版已实现功能

以下为上游原版功能清单（ArcBBM 全部继承，括号内为 ArcBBM 补充改进）：

- 适配Android 1.0+的IJK V3播放器
- 扫码登录 / Cookie登录 / 网页登录 / 短信验证码登录（**ArcBBM 已重构短信登录接口画像与风控保护**）
- 视频搜索（支持AV/BV号快捷跳转）
- 播放历史记录
- 收藏夹管理
- 查看评论区
- 生放送！
- 动态功能
- 离线缓存
- 拉黑用户
- 关注用户
- 回复私信
- 稍后再看
- 分P下载
- 夜间模式支持
- 番剧播放
- NFC零距同步
- 迫真WebView
- 自选清朝格式转码播放
- Metro/Classic主题切换
- 更换你喜欢的不明背景图片
- 8K30/4K120 HDR DASH音视频播放
- 视频播放（内置播放器 / MX Player / VLC / MoboPlayer / QQ影音等）
- 弹幕引擎切换（完整版DanmakuFlameMaster / BT-5简易版）
- 弹幕渲染方式切换（View / SurfaceView / TextureView / OpenGL ES 2 / OpenGL ES 3）
- 发布评论和弹幕
- 内置解码方式选择（系统硬解 / IJK软解 / IJK硬解）
- 检查更新（多分支版本管理；**ArcBBM 走本仓库自有版本配置与 GitHub Release**）
- 设备信息检测（含各种老设备彩蛋）
- 崩溃日志收集
- 彩蛋！
- 视频 CDN 节点选择（**ArcBBM 新增**：自动 / 阿里 ali / 腾讯 cos / 华为 hw / 08c，切换 UPOS 镜像域名不动签名参数，自动避开 mCDN 特化路径）
- 弹幕开关持久化、评论左/右滑出方向可选、侧边面板避让虚拟导航键与分档滑杆（**ArcBBM 新增**）

## ArcBBM 已做修复与上游服务说明

### 主要修复与改动
1. **横竖屏旋转闪烁修复**：Android 会忽略 `activity-alias` 上的 `screenOrientation`，导致手机横屏进设置等页面先横后竖。ArcBBM 将 99 个方向别名改为真实子类 Activity，基础 Activity 默认竖屏，Fragment 启动的页面也经过方向包装；播放中旋转在窗口布局完成后再重排视频尺寸。
2. **弹幕与面板细节**：
   - 弹幕开关与简易引擎速度/透明度/同屏密度持久化，重启不重置；
   - 分档滑杆显示真实数值并支持遥控器/键盘方向键调节；
   - 简易引擎面板隐藏不适用的合并弹幕行；侧边面板按屏宽加宽并避让右侧虚拟导航键；
   - 评论面板可选择从左侧或右侧滑出（默认右侧）。
3. **短信登录重构**：
   - 上游短信登录代码源自哔哩终端/腕上哔哩魔改，带着平板 HD 画像与混杂请求头，易触发极验 `error_34` 与短信风控；
   - ArcBBM 对齐官方粉版手机客户端参数画像（参考 Bills / BBSpace 的做法），统一 `preCapture` / `sendSms` / `loginBySms` 的请求签名、设备型号、`login_session_id` 与请求头编码；
   - 修复极验四代 gt 传给三代渲染器导致的滑块报错、BACK 取消卡死、`1003` 已发码场景误清会话的问题；
   - 遇到 `86104` 短信通道风控时锁定重试（改手机号/区号解锁），不再反复弹滑块刷风控，提示改用扫码登录或等待冷却。
4. **更新与应用标识**：包名独立为 `io.github.ymomoark.arcbbm`；更新源指向本仓库 `docs/api/version.json`（jsDelivr / Statically / raw GitHub 三个源，不再查上游更新接口），并修复了首页启动自动更新弹窗读顶层字段导致永不弹窗的问题。应用名称改为 ArcBBM。

### 上游服务与接口去留
为了让分叉行为和上游作者各自清净，ArcBBM 对指向 `biliclassic.cn` 等上游服务器的接口做了区分处理：

| 接口 / 功能 | 处理方式 | 原因 |
|------|------|------|
| 检查更新 / 自动更新 | **只用 ArcBBM 自有源**（`Ymomoark/ArcBBM` 的 `version.json` 与 GitHub Release） | 分叉独立发版，不覆盖成上游包 |
| 作者公告弹窗（`announcement.json`） | **关闭自动拉取与弹出** | 上游公告面向上游包，避免把上游发布/维护通知弹给 ArcBBM 用户；代码保留备用 |
| 设备统计自动上报（`device_report.php`） | **默认关闭** | 不再定时向上游服务器上传安装 UUID 与机型统计，减少隐私外传与统计噪声 |
| 回声洞（查看 / 投稿） | **保留（仅用户主动点击时使用）** | 按需触发、有 1 天缓存与多镜像回退，属于原版彩蛋/社区小功能 |
| 帮助中心（使用教程列表与文章） | **保留（用户主动进入时使用）** | 内容来自上游维护的帮助文档，对老设备用户仍有参考价值 |
| 番剧时间表 / 新番专题（`schedule*.json` / `newanim*.json`） | **保留** | 番剧相关页面实际数据接口，B 站原接口变动时由上游适配维护 |
| 老格式转码服务（主转换节点、`convert.biliclassic.cn` 等） | **保留** | “清朝格式转码”核心能力依赖上游转换服务，老设备看新视频离不开 |
| 协议文本（`agreement.json`）、首页轮播图 | **保留** | 初次设置协议说明与首页轮播展示，失败均有原有容错 |

感谢上游作者继续维护上述公共接口。若未来上游停止其中某项服务，对应附加页面/转换能力会受影响，但视频搜索与播放主链路仍直连 B 站官方接口。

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
- 仓库内置固定 debug 签名（`app/debug.keystore.b64`），因此本地编译和 CI 产出的 APK 签名一致，可直接互相覆盖安装。
- 一键发版（ArcBBM 当前采用与 CI 相同的固定签名包，保证现有测试机无缝升级）：在 GitHub 创建并推送 `v*` 标签（例如 `v0.5.4`）即可自动触发 `release.yml` 构建、按 APK 内真实版本号重命名为 `ArcBBM-<版本>.apk` 并发布 GitHub Release；也可在 Actions 页面手动运行 `Release APK` 工作流并填入已有标签名。正式发布密钥与混淆 `release` 包留待后续单独规划。

## 弹幕引擎

本项目内置两套弹幕引擎，可在设置中自由切换：

| 特性 | 完整版 (DanmakuFlameMaster) | 简易版 (BitmapText-5) |
|------|---------------------------|------------|
| 渲染方式 | `View` / `SurfaceView` / `TextureView`（`Canvas.drawText` 实时绘制）；可选 `OpenGL ES 2` / `OpenGL ES 3` 批量提交文字缓存 | `View` / `SurfaceView`（`Canvas.drawBitmap` 预渲染）；可选 `OpenGL ES 2` / `OpenGL ES 3`，或在旧ARM软解下与视频后缓冲共享绘制 |
| GLES要求 | ES2需API 12+（TextureView宿主需API 14+且窗口硬件加速），ES3需API 18+ | ES2需API 8+（共享路径），ES3需API 18+ |
| 失败回退 | ES3 → ES2 → Canvas | ES3 → ES2 → Canvas；共享路径探测失败则退回独立叠加层 |
| 弹幕样式 | 描边 / 阴影 / 投影 | 纯色填充 |
| 碰撞检测 | 有（O(n²) 行布局） | 无（8行轮转） |
| 渲染帧率 | 25-60fps | 20fps（GLES下按视频时间戳提交，节拍不变） |
| GLES批处理 | 每批最多8张纹理/64个矩形，会上传DFM文字缓存，未命中时临时栅格化 | 每批最多8张纹理/64个矩形；共享路径每视频时间戳最多上传一张滚动贴图 |
| Bitmap缓存 | ~16MB LRU池 (ARGB_8888) | 2MB去重池 (ARGB_4444) |
| Native依赖 | 有（ndkbitmap.so） | 无 |
| 推荐设备 | armeabi-v7a及以上 | armeabi |

弹幕宿主与视频渲染方式绑定（选择对应的视频渲染方式后会自动跟随，否则容易迫真跨层组合黑屏）：

| 视频渲染方式 | 可选弹幕宿主（默认加粗） | 说明 |
|------|------|------|
| TextureView | **View** / TextureView / OpenGL ES（自动）/ 2 / 3 | Surface弹幕会把TextureView视频一起干死，故不提供 |
| SurfaceView | **SurfaceView** / View / OpenGL ES（自动）/ 2 / 3 | 硬件overlay，Android 2等清朝设备最推荐；Texture组合未测试，暂不提供 |

OpenGL ES选项在API 12+才会出现（简易版为API 8+），ES3需API 18+；EGL或驱动初始化失败时会自动回退到同级ES2，再到Canvas。

BT-5弹幕引擎为本项目原创，为armeabi设备设计。通过预渲染Bitmap、同文案去重、OpenGL ES渲染、低帧率轮询和后台线程等设计，尝试在软解下让弹幕渲染不会干爆armeabi的CPU。

然而如果不是armeabi设备软解的情况下，我还是推荐你用DanmakuFlameMaster，因为问题实在太多了，而且本来安卓1.0也是可以用这个爆改过的DFM呢~

### (BT-5-IS快速坦克)
<img width="847" height="514" alt="07n9mbv7f7541" src="https://github.com/user-attachments/assets/d820526d-bdb6-4a41-84b4-c5fe05e3b5c3" />

## 播放器

**Ostwind播放器**是本项目为其他平台的设备专门设计的在线播放器。过去曾有安卓端版本，基于系统MediaPlayer和MoboPlayer；也是支持清朝B站风味控制栏、手势控制、弹幕与播放历史上报等功能，是很全吧？但安卓版已经彻底失去意义，已在0.5.2及之后版本删除了呢~（其实基本上本项目使用系统接口的播放器都是这个名字，所以目前其他平台的内置播放器都是叫Ostwind）

**IJK V3播放器**基于ffmpeg/ffplay，支持软解与硬解切换，在Android设备上提供更完整的播放体验，包括手势缩放、清晰度切换、弹幕发送等完整控制器功能。但Android 1.0/1.1由于AudioTrack的缺失，本项目暂时无能为力修复这种情况下的音频软解，所以目前在API 3以下会使用MediaPlayer硬解音频。当然，本项目也对IJK播放器进行了魔改，否则是不会能在Android 1.0+运行的（

### (Ostwind 自行防空炮)
<img width="610" height="458" alt="xrpaiYN" src="https://github.com/user-attachments/assets/02f6c6f1-0919-46a5-a66e-948d2c397501" />

## 零距同步

零距同步用于两台NFC设备碰一碰同步本地哔哩经典的数据。在设置中可以找到，目前正在尝试强兼更多的客户端（）

### 同步内容

- 登录信息
- 本地收藏内容
- 本地历史记录
- 弹幕设置
- 视频画质
- 语言设置
- 弹窗样式
- 现代模式
- 图片加载线程

接收端会弹窗勾选要导入的项目的说~

### 传输方式

- **Android 14+**：强制ReaderMode，并隐藏NFC传输方式
- **Android 10+**：发送端使用HCE，接收端使用ReaderMode，NFC分块直传
- **Android 4.4–9**：默认使用Android Beam；可在NFC传输方式中切换ReaderMode
- **Android 4.0–4.3**：仅支持Android Beam；ReaderMode/HCE不可用
- **Android 2.3**：仅NDEF模式，兼容与其他版本设备互传

### 兼容性说明

- Android 10+发送到Android 4.4+时，接收端需要在NFC传输方式中选择ReaderMode！
- Android 2.3只能通过Beam/NDEF接收，不能使用ReaderMode/HCE哦。
- Android Beam与ReaderMode不能同时开启哦，同一台设备请按用途切换~
- WP8.1客户端仅支持Beam/NDEF的登录和部分设置同步；Android 10+暂时不能和WP客户端互传喵~
- ReaderMode发送零距同步入口仅在Android 10+显示的说~

## 兼容性说明

> ArcBBM 仓库只包含 Android 客户端代码；下面 webOS / WM / WP / Mymobile 部分保留自上游项目原文，供了解同一作者的跨平台生态参考。

本项目的目标设备是2011年前后的移动设备，包括但不限于：

### 配置要求

#### webOS 版推荐配置
- 系统: webOS 3.0 及以上
- 处理器: ARM-v7A
- 设备: HP TouchPad

#### Windows Mobile 版推荐配置
- 系统: Windows Mobile 6.1 及以上
- 处理器: ARM-v7A
- 物理内存: 256 MB

#### Windows Phone 版推荐配置
- 系统: Windows Phone 7.0 及以上
- 处理器: ARM-v7A
- 物理内存: 512 MB
（都用Windows Phone了，我想配置差不到哪去233）

#### Mymobile 版推荐配置
- 系统: Mymobile 0.9.3.7 及以上
- 处理器: ARM11 667MHz（三星S3C6410）
- 物理内存: 256 MB

（其实Mymobile好像也就魅族M8在用的说……）

#### Android 版最低配置
- 系统: Android 1.0 及以上
- 处理器: ARMv5TE
- 物理内存: 64 MB

以及其他搭载ARMv5TE / ARMv6 / ARMv7-A / ARMv8-A / x86 / x86_64 / MIPS / MIPS64 / RISCV64处理器、运行Android 1.0+系统的设备。

（注：RISCV64 / MIPS64 / x86_64暂不直接包含在通用包里，你可以自己编译本软件的这些架构版本，或者直接用通用包的32位库版本。至于RISCV64……你都玩RISCV64了还不会编译么233）

#### Android 版推荐配置
- 系统: Android 2.1 (Eclair) 及以上
- 处理器: ARMv7-A 及以上
- 物理内存: 512 MB

### 各平台最低推荐处理器 (主要建议ARMv7-A及以上)

手机平台
- 高通 MSM7227A — 1GHz Cortex-A5单核
- 高通骁龙 S1 (QSD8250/QSD8650) — 1GHz Scorpion单核
- 三星蜂鸟 (S5PC110) — 1GHz Cortex-A8单核
- 德州仪器 OMAP 3630 — 1GHz Cortex-A8单核
- 英伟达 Tegra 2 (T20/T25) — 1GHz Cortex-A9双核
- 联发科 MT6575 — 1GHz Cortex-A9单核
- 英特尔 Atom Z2460 — 1.6GHz Saltwell单核 (x86)
- 意法爱立信 U8500 — 1GHz Cortex-A9双核
- 海思 K3V2 — 1.2GHz Cortex-A9四核
- 展讯 SC6820 — 1GHz Cortex-A5单核

平板/盒子/其他平台
- 瑞芯微 RK2816 — 600Mhz ARM9单核
- 晶晨 AML8726-M — 800MHz Cortex-A9双核
- MIPS 1074Kc — 1GHz MIPS32 双核
- 飞思卡尔 i.MX51 — 800MHz Cortex-A8单核
- 全志 A10 — 1GHz Cortex-A8单核

（瑞芯微RK28系列较为特殊，是自带了解码单元的armeabi，比其他ARM9设备流畅）
只要你的设备不是古老的纯armeabi架构，我想……呃，大约都能跑的比较流畅吧hhh
如果你是自带硬解单元的ARM11甚至ARM9，那就真可能看了（

## 本项目是如何出现的？

> 以下为上游作者 **AktuelleKamera** 的原文自述，原文保留。ArcBBM 是在这份热爱之上继续折腾的 fork 分支。

开发者本人是个怀旧狂，非常喜欢大约2014年左右的B站旧界面，于是他在使用Android 2.3 / Android 4.0手机的时候，就真的很想让这些手机看上B站，然而当时能找到的最低适配的B站，也就是隔壁的哔哩终端（hhh）只能支持安卓4.0.4+。就这样，在等了许久后，连隔壁iOS 5都看上了（！），安卓2还是没有任何能在线看B站的方法，开发者就终于决定自己动手了！现在嘛，这个梦想终于大约已经实现了23333

## 分支说明

### 本仓库（ArcBBM）分支

| 分支 | 说明 |
|------|------|
| `android` | ArcBBM 维护主线（当前唯一分支，所有发版与 CI 均基于此分支） |

### 上游 BiliClassic 仓库的分支（不在本仓库内）

上游项目还包含其他旧版本与跨平台分支，请到上游仓库查看：<https://github.com/AktuelleKamera/BiliClassic/branches>

| 上游分支 | 说明（上游原文） |
|------|------|
| `android` | 0.5.x 开发主线（完整版） |
| `0.3.x` | 0.3.x 旧版分支（无播放器） |
| `0.4.x` | 0.4.x 旧版分支（无1.5以下支持） |
| `mymobile` | Mymobile 版本 |
| `webos` | webOS 3.0 版本 |
| `wm` | Windows Mobile 版本 |
| `wp` | Windows Phone 版本 |

上游原文备注：`0.3.x/0.4.x` 分支将仅进行维护性更新，未来的新功能都将在其他分支开发。

## 关于向上游回流代码

ArcBBM 是独立维护的 fork，与上游互为补充。通用性修复（例如横竖屏方向机制、通用崩溃/协议兼容修复等）适合在实机验证稳定、整理为干净的独立单点后回馈给上游；而包名/更新源/CI 签名等 fork 专属配置，以及仅属于本分支的内部改动，不适合向上游提交。上游正推进 0.5.3 发版，回流 PR 宜避开上游发版冲刺期、挑明确的通用问题单独提交。

## 致谢

**首先感谢上游原作者 [AktuelleKamera](https://github.com/AktuelleKamera/BiliClassic)（哔哩经典 BiliClassic）**，以及在应用内 STAFF 名单中列出的原作者团队、协力者与赞助者——没有上游对 Android 1.0 的魔改移植和持续维护，就没有 ArcBBM 能站的地方。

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

另外感谢 [Bills](https://github.com/dhs0319/Bills) 与 BBSpace 等项目在登录参数画像方面提供的开源参考。

感谢所有愿意在现在还在折腾老设备的各位们，你们的反馈让这个项目越来越好的说~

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
