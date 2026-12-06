# 管院通插件生态（.gyt）

> 当前契约：`PLUGIN_API_VERSION = 1`。未发布前不要升级 `plugin-api` 版本，示例插件 `version` 保持 `1`。

## 1. 插件包格式

`.gyt` 本质是 zip：

```
manifest.json     # 必需
classes.dex       # 原生插件必需；纯网页插件可只放 assets
assets/...        # 网页页、图片、字体等
```

宿主安装后解压到 `filesDir/plugins/{id}/`，入口注册不加载 dex；页面/小组件真正展示时才懒加载。

## 2. manifest 示例

```json
{
  "id": "example-plugin",
  "name": "示例插件",
  "version": 1,
  "apiVersion": 1,
  "composeVersion": "2026.11.01",
  "entryClass": "com.sdmu.example.ExamplePluginModule",
  "sha256": "<classes.dex 的 SHA-256>",
  "signature": "<可选，Base64>",
  "hostVersion": ["1-2", "regex:^1\\.[0-9.]+$"],
  "pages": [
    { "id": "main", "title": "示例插件", "type": "native" },
    { "id": "detail", "title": "详情", "type": "native" },
    { "id": "account", "title": "示例账号", "type": "native" },
    { "id": "web", "title": "网页示例", "type": "web", "webEntry": "index.html" }
  ],
  "entries": [
    { "id": "example.main", "page": "main", "title": "示例插件", "service": "example-plugin", "icon": "extension" },
    { "id": "example.web", "page": "web", "title": "网页示例", "service": "example-plugin", "icon": "web" }
  ],
  "widgets": [
    {
      "key": "status",
      "title": "示例小组件",
      "subtitle": "插件提供的概览卡片",
      "desktopEnabled": true,
      "preferredSize": "large",
      "defaultSize": "large",
      "spanX": 2,
      "spanY": 2,
      "slot": 0,
      "order": 0,
      "autoAdd": true,
      "pageId": "main",
      "desktopTitle": "示例小组件",
      "desktopSubtitle": "桌面副标题",
      "desktopText": "插件提供的桌面文案",
      "desktopAccent": "#2CB5A0"
    }
  ],
  "accounts": [
    { "id": "example.account", "title": "示例账号", "subtitle": "插件账号页", "service": "example-plugin", "page": "account" }
  ]
}
```

### 2.1 图标

`icon` 可写在 manifest 顶层、`entries[]`、`widgets[]` 上；入口/小组件自身优先，其次顶层，都没有时用默认的 `extension`。

| 写法 | 说明 |
|---|---|
| Material 图标名 | 默认 Outlined；`home_work`、`home-work`、`HomeWork` 等价；`filled/home_work`、`rounded:settings` 可切风格（`outlined` / `filled` / `rounded` / `sharp` / `twotone`） |
| 包内图片 | `.png` / `.ico` / `.svg`，相对插件根目录，如 `assets/logo.svg`；不允许 `..` 与绝对路径 |
| 其他 | 回退默认的 `extension` |

旧短键 `water` / `web` / `book` / `settings` 继续可用。数字开头的图标名按 Compose 类名映射，例如 `3d_rotation`、`360`、`6_ft_apart`。

## 3. 版本匹配

有两套独立版本：

| 字段 | 含义 | 匹配对象 |
|---|---|---|
| `apiVersion` | plugin-api 二进制契约 | 宿主 `PLUGIN_API_VERSION`，必须 ≤ 宿主 |
| `hostVersion` / `hostVersionConstraints` | 宿主 App 版本约束 | `BuildConfig.VERSION_NAME`（如 `1.6.1`） |

`hostVersion` 可以写字符串或数组，数组内多个条件 **OR**。`hostVersionConstraints` / `hostVersions` 是等价别名。

支持的条件：

| 写法 | 含义 |
|---|---|
| `1.6.1` | 精确相等 |
| `1-2` | 主版本 1~2（`1.6.1`、`2.0.1` 都匹配） |
| `1.5-1.7` | 前两段在 1.5~1.7 |
| `>=1.5` / `<=2` / `>1` / `<2` / `==1.6.1` | 比较 |
| `regex:^1\\.[0-9.]+$` | 正则 |
| `^1\\.` / `...$` | 以 `^` 开头或 `$` 结尾时按正则 |

- 空数组视为兼容；`minHostVersion` 作为旧字段回退为 `>=x`。
- 不匹配时安装/加载会返回明确原因（如“宿主版本 1.6.1 不满足插件要求：1-2”）。
- 例：`"hostVersion": ["1-2", "regex:^1\\.[0-9.]+$"]`。

## 4. 安装与卸载

- 入口：`我的 → 插件管理`，或宿主路由 `plugin_manager`（内部页，不进深链白名单）。
- 添加：系统文件选择器选 `.gyt`（MIME 兼容 `application/zip` / `application/octet-stream`），
  宿主复制到临时目录 → 解析 manifest → 校验 id/版本/宿主版本/sha256/签名 → 安全解压
  → 替换 `filesDir/plugins/{id}` → 注册入口。
- 同 id：新版本 ≥ 旧版本可覆盖；更低版本拒绝。
- 更新后旧 dex 类不能卸载，提示重启应用生效；新安装可直接在功能页/概览出现。
- 卸载：删除插件目录并反注册入口；已打开的插件页重新进入会提示插件不存在。

## 5. 页面

- 每个插件页都是独立 Activity：
  - 原生：`PluginPageActivity`，插件实现 `PluginModule.pages()`，返回 `PluginPage.content`。
  - 网页：`PluginWebActivity`，加载 `https://appassets.androidplatform.net/plugin/{id}/...`。
- 系统返回直接 finish 当前 Activity；没有页内栈、没有 `BackHandler`。
- 路由 `plugin/{pluginId}/{pageId}` 只放稳定 id；参数走 Intent extras / 内存句柄，不放 Token/Cookie/密码。
- 入口注册到 `EntryRegistry`，使用 `FeatureAction.Route("plugin/...")`，不需要改宿主 `when`。

## 6. WebView 与 JS Bridge

- 选择 **https 虚拟源 + 本地资源拦截 + 显式 CORS 头**，不用 `file://`。
- 本地资源响应带 `Access-Control-Allow-Origin: *` 等头，`fetch/XHR` 可用；`OPTIONS` 返回 204。
- 只允许插件自身 origin；外链交系统浏览器。
- `window.GuanLiTong` 白名单方法：
  - `version()` / `args()`
  - `toast(msg)`
  - `close()` / `finishPage(resultJson)`
  - `openPage(pageId, argsJson)`
  - `storageGet(key)` / `storagePut(key, value)`
- 不暴露 Cookie、Token、密码或宿主内部对象；参数有长度限制与 `runCatching`。

## 7. 小组件

### 7.1 概览小组件：位置与渲染

插件在 `manifest.widgets` 里声明，并在 `PluginModule.widgets()` 返回 `PluginWidget.content`（Compose）。

| 字段 | 含义 |
|---|---|
| `preferredSize` | 首选尺寸；优先于 `defaultSize` |
| `defaultSize` | `small`（半宽）/ `medium` / `large` |
| `spanX` | 列跨度：1=半宽，2=整行；为空按尺寸推导 |
| `spanY` | 行跨度：最小高度倍数（1~4），内容可继续变高 |
| `slot` | 首次自动放置的首选绝对槽位（0 起）；为空按 `order` |
| `order` | 插件组件之间的排序权重，越小越靠前 |
| `autoAdd` | 安装后是否自动加入概览；用户删除后不会自动加回 |
| `pageId` | 点击宿主卡片容器时打开的插件页；为空时用第一个页面 |

渲染尺寸模型：概览是两列流式布局，`spanX=1` 半宽、`spanX=2` 整行；`spanY` 只设最小高度，
宿主不限制内容继续变高。宿主不预设卡片内部布局。

放置规则：

- 宿主按 `order` 把插件组件插入概览；只与已有插件组件比较，**内置组件位置不变**。
- 用户拖动后的顺序写入 `DashboardStore` 并持久化，后续启动不会重排已有项。
- 用户删除后记录为 `auto_placed`，插件更新也不会自动加回；可在画廊手动重新添加。
- 卸载插件会移除对应概览卡片并清掉自动放置记录，重新安装可再次按声明放置。
- 未声明 `order/defaultSize` 时使用默认值（`0` / `medium`），追加在末尾，不影响现有布局。

渲染边界：

- 宿主只负责圆角、背景、尺寸和“点击进插件页”的容器；**不渲染标题、不规定内部布局**。
- 插件在 `PluginWidget.content` 里完全决定标题、内容、按钮位置和排列。
- 插件内容运行在宿主进程，受 Compose 版本/API 版本握手约束。

### 7.2 桌面小组件

`AppWidgetProvider` 必须由宿主 Manifest 预声明，插件只提供元数据；宿主用通用
Glance/RemoteViews 卡片渲染，不执行插件代码，也不允许插件动态注册 Provider。

可自定义：

- `desktopTitle`：卡片标题（为空回退 `title`）
- `desktopSubtitle` / `desktopText`：正文文案
- `desktopAccent`：`#RRGGBB` 强调色

受系统/RemoteViews 限制、不可自定义：

- 任意 View 层级、自定义布局、滚动列表、Canvas 绘制
- 自定义字体、任意 drawable/矢量图标（插件图标 `ImageVector` 不能直接进 RemoteViews）
- 新的 AppWidgetProvider、动态尺寸（宿主只有小/中/大三档预声明 Provider）
- 插件代码在桌面端执行（桌面只显示声明文案）

## 8. 账号页

`manifest.accounts` 声明账号管理页（`PluginAccountDecl`），
宿主在 `我的 → 账号管理 → 插件账号` 列出；点击进入独立插件 Activity。

## 9. 安全边界

- 插件不能运行时新增 Activity/Service/Receiver/Provider/权限/AppWidgetProvider。
- 宿主预声明：两个插件 Activity、权限、Service/Worker（如需）、Provider/Receiver、桌面 Widget Provider。
- 插件代码与宿主同进程、无沙箱；签名/哈希校验 + 只装可信来源是唯一有效边界。
- `.gyt` 安装校验：`apiVersion`、`hostVersion`、`composeVersion`、`classes.dex` SHA-256、
  可选 detached 签名；解压有路径越界、文件数、总大小限制。

## 10. 示例

仓库内 `:example-plugin`（仅 Debug）演示：
原生主页面/详情页、网页页、概览小组件、账号页；
`ExamplePluginModule` 与 [app/src/main/assets/plugin-demo/index.html](../app/src/main/assets/plugin-demo/index.html)。

外部安装示例：[plugin-samples/full-test](../plugin-samples/full-test)，
构建命令 `bash plugin-samples/build-full-test.sh`，产物 `plugin-samples/dist/full-test.gyt`。
它不参与宿主编译，覆盖多原生页、WebView + Bridge、多入口、两个不同位置/尺寸的概览组件、
桌面组件声明、插件账号页、hostVersionConstraints 与 sha256。

## 11. 插件启用/停用

- 插件管理页每个插件右侧有独立开关；状态按插件 id 存在 `plugin_state` SharedPreferences，默认启用。
- 停用：反注册该插件的功能入口、服务、概览/桌面组件与账号页；从概览摘掉组件；
  保留安装文件、安装记录和开关状态；再次进入其插件页会提示「插件已停用」。
- 启用：立即重新校验并注册，`PluginRegistry.revision` 更新，功能页/概览/账号管理即时刷新；
  停用前自动放置的组件会加回，用户主动删除过的组件不会自动加回。
- 卸载会删除开关状态；重新安装默认启用。首启/重启时按持久化状态决定是否激活。
