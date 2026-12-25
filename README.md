# 管院通

> 山东管理学院校园服务的非官方 Android 客户端：把教务系统、山管 App、第二课堂、学习通、知到、体测与校园网认证收进一个 App，原生页面优先，网页兜底。

[![Release](https://img.shields.io/github/v/release/NekoYume517/guanlitong?label=release)](https://github.com/NekoYume517/guanlitong/releases/latest)
[![License](https://img.shields.io/badge/license-Apache--2.0-blue.svg)](LICENSE)
[![Platform](https://img.shields.io/badge/platform-Android%208%2B-3DDC84.svg)](#下载安装)
[![Kotlin](https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7F52FF.svg)](https://kotlinlang.org)

<p align="center">
  <img src="docs/screenshots/readme/01-overview.png" width="240" alt="概览">
  <img src="docs/screenshots/readme/02-features.png" width="240" alt="功能">
  <img src="docs/screenshots/readme/03-mine.png" width="240" alt="我的">
</p>

## 功能

- **官方教务系统**：原生登录（验证码离线识别）、课表、成绩、考试、选课、教务首页；Cookie 与 WebView 共用。
- **教务数据来源可切换**：默认直连官方教务，也可改用自建「教务助手」代查。
- **山管 App**：原生登录、课表、一卡通付款码、宿舍用电、请销假；官方应用总页由服务端驱动。
- **统一课表**：所有入口进同一张课表，教务优先，教务不可用时山管课表自动兜底。
- **第二课堂**：活动列表与详情、报名 / 签到签退、学时统计、好友、个人二维码、扫码。
- **学习通 / 知到**：课程、章节、作业与考试、收件箱、签到、刷课进度。
- **体测查询 / 校园网认证**：原生成绩与运动处方、深澜门户登录注销。
- **概览小组件**：三种尺寸自由组合、长按拖动排序、桌面小中大组件。
- **应用内更新**：从 GitHub Releases 检查、下载并调起系统安装器。

更多页面与细节见 [详细说明](docs/guide.md)、[架构说明](docs/arch.md)。

## 下载安装

- 前往 [Releases](https://github.com/NekoYume517/guanlitong/releases/latest) 下载最新的 `app-release.apk`。
- 要求 Android 8.0（API 26）及以上，安装包只包含 arm64-v8a。
- App 内「我的 → 检查更新」会自动检查并下载新版本，覆盖安装会保留账号与设置。

## 从源码构建

环境：JDK 17、Android SDK（`compileSdk 37.1`）、仓库自带 Gradle wrapper。

```powershell
<SDK 目录>\cmdline-tools\latest\bin\sdkmanager.bat "platforms;android-37.1"
.\gradlew.bat :app:assembleDebug
```

产物：`app/build/outputs/apk/debug/app-debug.apk`；发布包执行 `:app:assembleRelease`。发布包刻意沿用调试证书，方便应用内更新直接覆盖安装，签名配置见[详细说明](docs/guide.md#发布签名)。

## 技术栈

- Kotlin + Jetpack Compose（Material 3 Expressive）
- Coroutines / Flow、轻量手写依赖图
- OkHttp + 原生 `HttpURLConnection`、WebView（登录态注入）
- ONNX Runtime + ddddocr 模型，验证码离线识别
- GitHub Releases 分发与应用内更新

## 项目结构

```
app/                 Android 应用（Compose 页面 + 各服务数据层）
plugin-api/          插件契约
example-plugin/      示例插件
docs/                架构与详细说明
graph/               项目任务图
```

详细目录见 [详细说明](docs/guide.md#目录)。

## 隐私与安全

- 账号密码只在勾选「记住密码」时用 Android Keystore AES/GCM 加密保存在本机；网页会话存在 WebView Cookie 中。
- 验证码识别完全离线，图片不会上传到第三方。
- 仓库不包含任何学校账号、密码、Cookie 或 token。

## 贡献

见 [CONTRIBUTING.md](CONTRIBUTING.md)。提交前请确保不把真实账号、密码、Cookie、token 或学号带进代码、测试、日志和提交。

## 许可证

本项目以 [Apache License 2.0](LICENSE) 发布。第三方组件与许可见 [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)。

## 免责声明

本项目为非官方工具，与山东管理学院及各服务提供方无关。数据来自学校公开系统，使用产生的风险由使用者自行承担；请遵守学校相关管理规定，不要高频请求或用于商业用途。

## 致谢

感谢 [ddddocr](https://github.com/sml2h3/ddddocr)、[html2canvas](https://html2canvas.hertzen.com/) 等开源项目，以及所有提交反馈的同学。
