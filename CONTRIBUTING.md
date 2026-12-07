# 参与开发

管院通是一个非官方的校园服务整合 App，与山东管理学院官方无关。欢迎提交问题与改进，但请先读完下面的约定。

## 开发环境

- JDK 17
- Android SDK：`compileSdk 37`、`targetSdk 36`、`minSdk 26`
- 使用仓库自带的 Gradle Wrapper，不要单独升级本机 Gradle

```bash
./gradlew assembleDebug        # 构建调试包
./gradlew test                 # 运行 JVM 单元测试
```

Windows 下把 `./gradlew` 换成 `gradlew.bat`。首次构建需要联网下载依赖；国内网络可以在 `gradle.properties` 里保留代理配置，不要注释掉代理行后提交。

发布签名使用 `keystore/` 与 `keystore.properties`，两者都在 `.gitignore` 里，没有时构建会退回调试签名。匿名评价服务的地址只从 `local.properties` 的 `rating.api.base` 读取，也不入库。

## 分支与提交

- 从最新的 `main` 切出功能分支，例如 `feat/xxx`、`fix/xxx`。
- 提交信息使用前缀加中文描述：`feat:`、`fix:`、`docs:`、`refactor:`、`chore:`。
- 提交前把分支 rebase 到最新 `main`，保持线性历史；不要在 `main` 上直接提交。
- 一个提交只做一件事，避免把无关的格式化或重命名混进功能改动。

## 代码约定

- UI 用 Jetpack Compose + Material 3 Expressive，页面放在 `app/src/main/java/com/sdmu/guanlitong/ui/`，数据访问放在 `data/`，通用组件放在 `ui/components/`。
- 新增校园服务时，先在 `data/ServiceCatalog.kt` 注册服务与功能入口，再把需要网络更新的缓存接入统一的缓存刷新服务：声明数据源、缓存身份、登录条件、读取、拉取和落盘，不要在页面或 Activity 里各自维护一份启动刷新逻辑。相关规则见 `AGENTS.md`。
- 需要登录的页面未登录时统一走 `LoginRequired`，不要单独摆一张错误提示。
- 网络请求默认使用 https；确需 http 的服务要在 `network_security_config` 中说明原因。
- 插件相关能力通过 `:plugin-api` 契约提供，宿主与插件共享的符号要在 `proguard-rules.pro` 里保持原名。
- 改动数据层时补 JVM 单元测试；改动 UI 时至少在模拟器或真机上完整走一遍相关流程。

## 隐私与安全

提交内容和测试数据中不得出现真实账号、密码、Cookie、token、真实学号或手机号。测试账号只在本机输入，不写进源码、测试、注释、日志或 fixtures。不要对学校服务器做压力测试或批量扫描，也不要提交绕过风控的自动化脚本。

发现安全问题请私下联系维护者，不要直接开公开 Issue 附上可利用细节。

## 仓库认知层（AOCI）

仓库里的 `aoci.txt`、`aoci.code.txt` 与 `.aoci/` 是维护者使用的仓库认知索引，由维护者在合并前后统一更新。普通贡献者不需要手动修改这些文件；如果你的改动涉及受管理文件，在 PR 里说明即可。

## 许可

向本仓库提交代码即表示你同意该贡献以 [Apache License 2.0](LICENSE) 授权。第三方组件与许可清单见 [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)。
