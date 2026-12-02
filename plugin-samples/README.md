# 全量 .gyt 测试插件

这是一个**外部插件**，不参与宿主编译，也不作为 `debugImplementation` 进宿主；
只通过宿主的「我的 → 插件管理 → 添加插件」安装。

## 构建

在仓库根目录：

```bash
bash plugin-samples/build-full-test.sh
```

产物：

```
plugin-samples/dist/full-test.gyt
```

脚本流程：构建 `plugin-api.jar` → 独立 Gradle 工程编译插件 → d8 生成 `classes.dex`
→ Python 打包 `manifest.json + classes.dex + assets`，并写入 `sha256`。

## 覆盖能力

- 多个原生 Compose 页：`home` / `detail` / `account`
- WebView 页：`web`，`window.GuanLiTong` 的 `toast` / `openPage` / `close` /
  `storageGet` / `storagePut` / `version`，以及 `fetch('data.json')` 验证 CORS
- 多个功能入口：`fulltest.home` / `fulltest.web` / `fulltest.detail`
- 概览小组件：
  - `main`：`preferredSize=large`、`spanX=2`、`spanY=2`、`slot=0`，双列双行、靠前
  - `compact`：`preferredSize=small`、`spanX=1`、`spanY=1`，半宽单列
- 桌面小组件声明：`desktopTitle` / `desktopSubtitle` / `desktopText` / `desktopAccent`
- 插件账号页：`accounts` 里声明，出现在「我的 → 账号管理 → 插件账号」
- 版本约束：`hostVersion: ["1-2", "regex:^1\\.[0-9.]+$"]`
- `sha256`：打包脚本自动写入
- 页面仍是独立 Activity，系统返回逐栈退出；无 BackHandler、无页内栈

## 停用/启用演示

安装后在插件管理页：

1. 关闭「全量测试插件」右侧开关：
   - 功能页里的 `full-test` 分类和 3 个入口消失；
   - 概览里的两个插件卡片消失；
   - 账号管理里的“全量测试账号”消失；
   - 再点旧入口/正在打开的插件页会提示「插件已停用」。
2. 重新打开开关：
   - 入口、组件、账号页立即恢复，概览卡片按声明位置加回；
   - 用户之前拖动的位置保留；用户主动删除的组件不会自动加回。

开关按插件 id 持久化，新安装默认启用；卸载会清除开关状态。
