# 管院通架构

山东管理学院非官方 Android 校园服务整合工具。Jetpack Compose + Material 3 Expressive，Kotlin，单 `:app` 模块加两个插件模块。

## 模块

| 模块 | 作用 |
| --- | --- |
| `:app` | 全部业务、UI、数据层与前台服务 |
| `:plugin-api` | 插件契约（`PluginApi.kt`，`PLUGIN_API_VERSION = 1`），宿主与插件共享，Compose 运行时 `compileOnly` |
| `:example-plugin` | 编译期示例插件，仅 Debug 参与 |

`settings.gradle.kts` 只 include 这三个模块，仓库禁止在模块内声明仓库（`FAIL_ON_PROJECT_REPOS`）。

## 构建与验证

- `compileSdk 37`（minor 1）、`minSdk 26`、`targetSdk 36`
- 版本号只在 `app/build.gradle.kts` 的 `defaultConfig` 里改；发版 = 改 `versionCode`/`versionName` → `assembleRelease` → 打 tag → GitHub Release 附 `app-release.apk`
- 验收命令：`./gradlew.bat assembleDebug` 与 `./gradlew.bat testDebugUnitTest`（约 1574 项 JVM 单测，`app/src/test` 下 202 个文件）
- 无本地 keystore 时回退调试签名；debug 与 release 共用证书，保证应用内更新可覆盖安装

## 分层

```
MainActivity ──► AppRoot（三根 Tab：概览 / 功能 / 我的）
                    │
                    ├─► ui/page/PageActivity（全屏页容器，每个功能一个栈实例）
                    │        └─► PageScreens（路由分发）─► PageContents（页面组合）
                    │
                    └─► ui/navigation/NavRoutes（唯一路由表）

data/ ── 各服务数据层：jwxt（教务）、cx（学习通）、zhs（知到）、pu（第二课堂）、
         sdgy（山管）、sportsyun（体测）、srun（校园网）、rating（评价）、
         llm（大模型）、express（快递助手）、plugin（插件市场）、refresh（缓存刷新）

service/ ── 前台服务与保活：学习通刷课/签到、知到刷课/刷分/见面课、悬浮窗、闹钟兜底

widget/ ── Glance 桌面小组件；plugin/ ── 插件装载、校验、注册、页面宿主
```

## 关键约定

1. **服务与功能入口统一注册**：`data/registry/BuiltinEntries.kt` 声明初始数据，页面只经 `EntryRegistry` / `WidgetCatalog` 读取；插件通过 `registerService` / `registerFeature` 动态追加。
2. **缓存刷新唯一注册表**：`data/refresh/CacheRefreshService.kt` + `RefreshCoordinator`。新缓存页必须在此注册数据源、缓存身份、登录条件、读取、拉取、落盘；30 分钟 TTL、single-flight、失败保留旧缓存。签到、刷课、报名等外部写操作不进入启动刷新。
3. **账号与登录**：`AccountStore` 按 serviceId 保存账号，密码经 Android Keystore 加密；`AutoLogin` 是所有静默重登的唯一入口，失败绝不清账号或密码。
4. **登录门**：需要登录的页面未登录时一律走 `ui/components/LoginRequired.kt`，不自行摆错误卡。
5. **路由**：`NavRoutes.kt` 的 `Routes` 是唯一路由表，路径只放稳定 ID、受控枚举与一次性内存句柄；会话 URL、Token、密码不进路由。
6. **外部跳转**：`FeatureAction` 是受控动作枚举，`Express` 这类外部跳转只接受数据表里的受控 id，不进路由表。
7. **AOCI**：`aoci.txt` / `aoci.code.txt` / `.aoci/` 由 AOCI 流程维护，受管理文件变更后在稳定状态调用 `aoci_maintain`。
8. **敏感信息**：真实账号、密码、Cookie、Token、学号不得出现在源码、测试、注释、日志、提交里。

## 测试

JVM 单测为主，覆盖纯逻辑：筛选、解析、编解码、状态机、路由、表单字段。涉及 Android API 的类在单测里靠 `unitTests.isReturnDefaultValues = true`。真机验收用 MuMu 模拟器（`adb`），插件相关可用 `scripts/adb-plugin.sh`（仅 debug 包）。
