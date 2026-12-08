# 插件 adb 调试

给插件安装加一条**只存在于 debug 包**的 adb 通道，让 AI 或自动化脚本在不碰界面的情况下直接安装、卸载、启用停用、枚举插件，用命令做动态测试。

release 包不包含这个接收器（它只在 `app/src/debug` 源集里），正式版没有任何对外暴露的调试入口。

## 组成

| 文件 | 作用 |
|---|---|
| `app/src/debug/java/com/sdmu/guanlitong/debug/PluginAdbReceiver.kt` | 广播接收器，执行插件操作并输出 JSON 结果 |
| `app/src/debug/AndroidManifest.xml` | 只在 debug 合并的清单里注册上面这个 receiver |
| `scripts/adb-plugin.sh` | 封装 push + 广播 + 抓结果，日常直接用这个 |

## 先决条件

- 设备连上 `adb devices` 能看到；
- 装的是 **debug** 包（`./gradlew installDebug` 或 `assembleDebug` 后手动装）；
- `adb` 在 PATH，或设置 `ANDROID_HOME`。

## 用法

```bash
# 自检：返回包名、版本、是否 debug
scripts/adb-plugin.sh ping

# 列出所有插件（id / 名称 / 版本 / 是否启用 / 是否有效 / 来源）
scripts/adb-plugin.sh list

# 安装本地 .gyt（脚本会 push 到设备的私有 files/adb 目录再触发安装）
scripts/adb-plugin.sh install plugin-samples/dist/full-test.gyt

# 卸载 / 启用 / 停用
scripts/adb-plugin.sh uninstall local.full.test
scripts/adb-plugin.sh disable local.full.test
scripts/adb-plugin.sh enable local.full.test

# 只想看上一次的结果
scripts/adb-plugin.sh result
```

脚本退出码：`0` 表示结果 JSON 里 `ok:true`，`1` 表示失败或超时，可直接在 CI / AI 测试流程里判断。

## 直接发广播（不经脚本）

```bash
adb push full-test.gyt /sdcard/Android/data/com.sdmu.guanlitong/files/adb/full-test.gyt
adb shell am broadcast \
  -n com.sdmu.guanlitong/com.sdmu.guanlitong.debug.PluginAdbReceiver \
  -a com.sdmu.guanlitong.debug.PLUGIN \
  --es op install \
  --es path /sdcard/Android/data/com.sdmu.guanlitong/files/adb/full-test.gyt
adb logcat -d -s PluginAdb:I    # 找 RESULT 开头的行
```

## 结果格式

一行 JSON，写在 logcat（tag `PluginAdb`，前缀 `RESULT `），同时落到 `filesDir/adb/last_result.json`（可 `adb pull` 出来）。

```json
{"ok":true,"op":"install","message":"已安装 local.full.test 1.0.0","restartRequired":true}
{"ok":true,"op":"list","count":1,"plugins":[{"id":"local.full.test","name":"Full Test","version":1,"enabled":true,"valid":true,"sizeBytes":17889,"source":"LOCAL"}]}
{"ok":false,"op":"install","message":"文件不存在：/sdcard/Android/data/com.sdmu.guanlitong/files/adb/x.gyt"}
```

## 安全边界

- 接收器只在 debug 源集，release 不编译这段清单，正式包没有它；
- 安装只接受 `files/adb`、外部私有目录、cache、files 与 `/data/local/tmp` 下的文件，避免被广播利用读任意路径；
- 只做插件安装/卸载/启停，不暴露账号、Cookie、Token，也不涉及任何教务/学习通写操作。

## 注意

- 插件升级后旧 dex 类无法卸载，需要**重启应用**才真正生效；安装结果里的 `restartRequired` 会告诉你是否要重开。
- 用 debug 包测试插件时，别把 debug 包和用户的正式数据混用；测试账号只在设备上输入，不写进脚本或提交。
