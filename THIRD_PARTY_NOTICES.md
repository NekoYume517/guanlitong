# 第三方组件与许可

管院通本身以 [Apache License 2.0](LICENSE) 发布。以下为项目使用的第三方组件、随 APK 分发的第三方资源及其许可。所有 Gradle 依赖均以二进制形式引入，仓库中不包含其源码，也未做修改。

## 直接依赖

| 组件 | 版本 | 许可 | 用途 |
|---|---|---|---|
| AndroidX Core KTX | 1.19.0 | Apache-2.0 | 基础 API |
| AndroidX Activity Compose | 1.12.3 | Apache-2.0 | Compose 宿主 Activity |
| AndroidX WorkManager | 2.12.0 | Apache-2.0 | 收件箱与提醒的后台任务 |
| AndroidX Navigation Compose | 2.10.2 | Apache-2.0 | 页面路由与返回栈 |
| Jetpack Compose（BOM） | 2026.11.01 | Apache-2.0 | UI 框架 |
| Compose Material 3 | 随 BOM | Apache-2.0 | Material 3 Expressive 组件 |
| Material Icons Extended | 1.7.8 | Apache-2.0 | 功能与插件图标 |
| Reorderable | 3.1.0 | Apache-2.0 | 快捷功能与课表拖动排序 |
| jsoup | 1.18.3 | MIT | 学习通作业页 HTML 解析 |
| Coil | 2.7.0 | Apache-2.0 | 图片加载 |
| AndroidSVG | 1.4 | Apache-2.0 | 插件 .svg 图标渲染 |
| AndroidX Glance | 1.2.0 | Apache-2.0 | 桌面小组件 |
| ZXing Core | 3.5.3 | Apache-2.0 | 付款码等二维码生成 |
| ZXing Android Embedded | 4.3.0 | Apache-2.0 | 扫一扫取景器 |
| ONNX Runtime Android | 1.22.0 | MIT | 验证码识别模型推理 |
| OkHttp | 4.12.0 | Apache-2.0 | 快递助手各平台协议客户端 |
| kotlinx.serialization JSON | 1.8.1 | Apache-2.0 | 快递平台接口响应解析 |
| AndroidX WebKit | 1.12.1 | Apache-2.0 | 顺丰极验本地资产页与请求代理 |
| Kotlin / kotlinx.coroutines | 2.2.10 | Apache-2.0 | 语言与协程运行时 |

## 随 APK 分发的资源

| 资源 | 许可 | 说明 |
|---|---|---|
| ddddocr 模型 `common_old.onnx`、`charset.json` | MIT | 来自 [sml2h3/ddddocr](https://github.com/sml2h3/ddddocr)，用于离线验证码识别；版权与来源见 `app/src/main/assets/ddddocr/NOTICE.txt` |
| html2canvas 1.4.1 | MIT | 内嵌在 `app/src/main/assets/editor.html`，用于请销假离线编辑器的导出 |
| 拼多多 anti-content JS 模块与顺丰极验页 | MIT | `app/src/main/assets/pdd/module_*.js`、`app/src/main/assets/sf_geetest.html`，改写自 [zzhouse666/nigong-HAUTers](https://github.com/zzhouse666/nigong-HAUTers)；五平台快递协议适配器（`data/express/pickup`）同样参考该项目并改写为管院通的存储与界面，原项目版权归 Youwu contributors 所有 |

## 仅用于测试

| 组件 | 版本 | 许可 |
|---|---|---|
| JUnit | 4.13.2 | Eclipse Public License 1.0 |
| org.json | 20240303 | Public Domain（JSON.org） |

以上测试依赖不会进入发行版 APK。

## 运行时加载的外部资源

知到（智慧树）验证码页面会从易盾（网易）的 `cstaticdun.126.net` 动态加载官方验证脚本。该脚本由第三方服务器提供，不随本仓库或 APK 分发，仅在该验证码页面内运行。使用相关功能时请在浏览器或系统中遵守易盾的服务条款。

## MIT License 全文

以下 MIT 许可适用于上表中标注为 MIT 的组件，各组件版权归其原作者所有：

- jsoup — Copyright (c) 2009-2025 Jonathan Hedley
- ONNX Runtime — Copyright (c) Microsoft Corporation
- ddddocr — Copyright (c) 2021 sml2h3
- html2canvas — Copyright (c) 2012 Niklas von Hertzen
- nigong-HAUTers 快递协议适配与资源 — Copyright (c) 2026 Youwu contributors；多平台取件码与身份码思路参考 njpemo/MaShangQu-APP

```
Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.
```

## Apache License 2.0

Apache-2.0 组件的许可全文见仓库根目录的 [LICENSE](LICENSE)。
