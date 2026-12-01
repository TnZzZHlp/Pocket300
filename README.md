# Pocket300

[![GitHub Release](https://img.shields.io/github/v/release/TnZzZHlp/Pocket300?include_prereleases)](https://github.com/TnZzZHlp/Pocket300/releases)

Pocket300 是一个面向[百合会（Yamibo）](https://bbs.yamibo.com/)的第三方 Android 客户端，使用 Kotlin 与 Jetpack Compose 构建，提供更适合移动端的论坛浏览和阅读体验。

> 本项目并非百合会官方应用。使用本应用访问论坛时，请遵守百合会的服务条款和社区规则。

## 应用预览

<table>
  <tr>
    <td align="center">
      <img src="imgs/Pocket_preview.png" alt="论坛概览（浅色与深色）" height="440"><br>
      <sub>论坛概览（浅色 / 深色）</sub>
    </td>
    <td align="center">
      <img src="imgs/preview_board.png" alt="板块主题列表" height="440"><br>
      <sub>板块主题列表</sub>
    </td>
    <td align="center">
      <img src="imgs/preview_thread.png" alt="主题详情与投票" height="440"><br>
      <sub>主题详情与投票</sub>
    </td>
  </tr>
  <tr>
    <td align="center">
      <img src="imgs/preview_reader.png" alt="文字阅读器" height="440"><br>
      <sub>文字阅读器</sub>
    </td>
    <td align="center">
      <img src="imgs/preview_reader_settings.png" alt="阅读设置面板" height="440"><br>
      <sub>阅读设置面板</sub>
    </td>
    <td align="center">
      <img src="imgs/preview_settings.png" alt="外观与阅读偏好" height="440"><br>
      <sub>外观与阅读偏好</sub>
    </td>
  </tr>
</table>

## 功能

- 浏览论坛概览、板块、子板块、置顶主题和主题详情
- 按全文、标题或用户 ID 搜索主题，并支持分页加载
- 书架功能（样式参照 Mihon）：支持按多组搜索条件聚合主题，支持绑定 Bangumi 条目拉取封面、简介、评分、标签与别名一键导入，提供紧凑网格/舒适网格/列表视图、未读与已下载角标、定时自动更新，并支持登录 Bangumi 同步收藏状态与阅读进度
- 使用百合会账号登录，支持每日签到、查看个人资料、收藏主题和评分详情
- 支持回复主题、发表楼层点评（底部弹窗编辑并保留草稿）以及参与主题投票
- 保留登录 Cookie，应用重启后无需重复登录
- 支持离线下载主题与图片、管理下载队列，以及自定义列表的批量与自动下载
- 自动记录阅读历史，并支持从上次阅读楼层继续
- 提供仅看楼主、文字阅读器和图片阅读器，支持下拉加载下一楼
- 丰富的阅读器自定义：调整字号、行距、段距、版面宽度、背景配色、点击翻页与屏幕常亮，支持按需下载阅读字体（霞鹜文楷、思源宋体、思源黑体）并调节字重
- 支持系统动态配色、暖纸白、紫罗兰、海洋蓝和青翠绿主题，以及浅色/深色模式
- 启动时自动检查 GitHub 最新正式版并提示更新

## 获取应用

- [正式版与预发布版](https://github.com/TnZzZHlp/Pocket300/releases)
- [开发版 CI 构建](https://github.com/TnZzZHlp/Pocket300/actions/workflows/ci.yml)：成功构建后的调试 APK 位于该次运行的 Artifacts 中，可能包含尚未充分验证的改动

下载开发版时，请登录 GitHub，在上述 CI 页面选择目标分支或提交对应的成功运行，在页面底部的 **Artifacts** 中直接下载并安装 `Pocket300-debug.apk`，无需解压。开发版使用独立包名后缀（`.debug`），可与正式版共存；本仓库 CI 构建的开发版使用固定签名，便于直接覆盖升级。APK artifact 保留 14 天，CI 不再上传或更新 `continuous` release。

拉取请求的构建对应其待合并代码；如需最新 `main` 的开发版，可在 CI 页面选择 **Run workflow**，将分支设为 `main` 后手动运行。纯文档改动跳过构建时不会生成 APK artifact。

Pocket300 支持 Android 8.0（API 26）及以上版本。安装从 GitHub 下载的 APK 时，系统可能要求允许浏览器或文件管理器安装未知来源应用。

## 开发环境

- JDK 17
- Android Studio 或 Android SDK 命令行工具
- Android SDK Platform 36.1
- Windows、macOS 或 Linux

克隆仓库后，在 Android Studio 中打开项目根目录。若 Android Studio 没有自动生成 `local.properties`，请在其中指定 SDK 路径：

```properties
sdk.dir=C\:\\Users\\your-name\\AppData\\Local\\Android\\Sdk
```

然后在 Windows PowerShell 中构建调试 APK：

```powershell
.\gradlew.bat assembleDebug
```

macOS 或 Linux 请使用：

```bash
./gradlew assembleDebug
```

构建产物位于 `app/build/outputs/apk/debug/app-debug.apk`。也可以连接设备或启动模拟器后运行：

```powershell
.\gradlew.bat installDebug
```

### 查看调试日志

可以直接在应用内进入 **我的 → 设置 → 日志** 查看运行日志。

如需通过 Logcat 查看，应用日志统一使用 `Pocket300` 标签。在 Android Studio Logcat 中可使用
`tag:Pocket300` 过滤；命令行可运行：

```powershell
adb logcat -s "Pocket300:*"
```

部分厂商系统会默认静默第三方应用日志，可先临时启用该标签并重新启动应用：

```powershell
adb shell setprop log.tag.Pocket300 V
```

此设置不会持久化，设备重启后需要重新执行。Debug 构建输出所有等级，Release
构建只输出 `INFO` 及以上等级。

## 测试与检查

提交代码前建议运行完整验证：

```powershell
.\gradlew.bat testDebugUnitTest lintDebug assembleDebug
```

常用的单项命令如下：

```powershell
.\gradlew.bat testDebugUnitTest  # 本地 JUnit 测试
.\gradlew.bat lintDebug          # Android Lint
.\gradlew.bat assembleDebug      # 调试构建
```

CI 会对涉及应用代码或构建配置的 `main` 分支拉取请求执行相同的测试、Lint 和构建任务；纯文档改动会跳过这些任务。手动触发 CI 时会执行完整验证。验证成功后，调试 APK 会以原始文件作为 `Pocket300-debug.apk` artifact 上传，测试与 Lint 报告作为 `ci-reports` artifact 上传（失败时也会尝试上传报告），两者均保留 14 天。

## 构建签名版

Windows 下可以使用仓库根目录的 `build-release.ps1` 构建并签名 APK。默认要求：

- 密钥库位于 `%USERPROFILE%\pocket300-release.jks`
- 密钥别名为 `pocket300`
- 已通过 `ANDROID_SDK_ROOT`、`ANDROID_HOME` 或 `local.properties` 配置 Android SDK

运行：

```powershell
.\build-release.ps1
```

如需指定版本号：

```powershell
.\build-release.ps1 -VersionName 1.3.1
```

构建会根据版本名称自动生成递增的 Android `versionCode`。版本名称支持正式版
（例如 `1.3.1`）以及 `alpha`、`beta`、`rc` 预发布版（例如
`1.3.1-beta.1`）。

脚本会提示输入密钥库与密钥密码（两者相同时可将密钥密码留空），并将签名后的 APK 输出到：

```text
app\build\outputs\apk\release\app-release.apk
```

如需使用其他密钥库或别名：

```powershell
.\build-release.ps1 -KeystorePath D:\keys\release.jks -KeyAlias my-alias
```

推送符合 `v*` 格式的标签（例如 `v1.2.3` 或 `v1.2.3-beta.1`）后，GitHub Actions 会构建签名 APK 并发布到 GitHub Releases。

## 项目结构

```text
app/src/main/java/com/yamibo/pocket300/
├── api/        # 百合会 API、网络传输、响应解析与更新检查
├── data/       # 阅读历史、自定义列表 SQLite 存储及 download/ 离线下载模块
├── logging/    # 应用日志系统与内存日志存储
├── ui/         # Compose 页面、组件、阅读器、主题与 ViewModel
├── MainActivity.kt
└── Pocket300Application.kt

app/src/test/        # 本地 JVM 测试
app/src/androidTest/ # 设备与模拟器测试
```

主要技术包括 Jetpack Compose、Material 3、Navigation Compose、Kotlin Coroutines、OkHttp、Coil 和 SQLite。依赖版本统一维护在 `gradle/libs.versions.toml`。

## 数据说明

应用会直接连接百合会服务器；使用书架绑定或同步进度时会连接 [Bangumi (bgm.tv)](https://bgm.tv/) 开放 API；启动时会请求 GitHub Releases API 检查版本更新，用户手动选择下载阅读字体时会从 jsDelivr 或 GitHub 下载字体文件。登录状态通过 Android 的持久化 Cookie 存储保存；阅读历史、书架与 Bangumi 绑定缓存、离线下载的主题与图片、缓存字体以及界面偏好均保存在设备本地。卸载应用或清除应用数据会删除这些本地数据。

## 致谢

- 感谢 [Bangumi 番组计划（bgm.tv）](https://bgm.tv/) 提供的开放 API 与作品/收藏数据平台支持。
- 感谢开源阅读器 [Mihon](https://mihon.app/) 为本项目书架封面网格、角标与作品详情页交互设计提供的灵感。

## 参与开发

请从最新的 `origin/main` 创建描述清晰的功能或修复分支，不要直接向 `main` 提交功能改动。提交信息使用带作用域的 Conventional Commits 格式，例如：

```text
feat(ui): add thread filter
fix(api): handle empty forum response
```

新功能和问题修复应包含针对性的回归测试。提交拉取请求前，请确保本地完整验证通过。

## 许可证

本项目采用 [MIT License](LICENSE) 开源。
