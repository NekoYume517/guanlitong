#!/usr/bin/env bash
# 通过 adb 直接调试插件：安装 / 卸载 / 启停 / 枚举，无需在界面上手点。
#
# 依赖：adb 在 PATH（或设置 ANDROID_HOME/platform-tools），设备已连上且装的是 debug 包。
# 只在 debug 包可用；release 不含这个广播接收器。
#
# 用法：
#   scripts/adb-plugin.sh ping
#   scripts/adb-plugin.sh list
#   scripts/adb-plugin.sh install <本地.gyt>
#   scripts/adb-plugin.sh uninstall <pluginId>
#   scripts/adb-plugin.sh enable <pluginId>
#   scripts/adb-plugin.sh disable <pluginId>
#   scripts/adb-plugin.sh result            # 只读上一次结果
#
# 退出码：0 = 结果 JSON 里 ok:true；1 = 失败或未拿到结果。

set -euo pipefail

# Windows 的 Git Bash / MSYS 会把 /sdcard/... 这类参数当成本机路径自动改写，导致
# adb shell / am broadcast 收到的路径变成 C:/...；关掉这个转换。
export MSYS_NO_PATHCONV=1
export MSYS2_ARG_CONV_EXCL='*'

PKG="${ADB_PLUGIN_PKG:-com.sdmu.guanlitong}"
RECEIVER="$PKG/$PKG.debug.PluginAdbReceiver"
ACTION="$PKG.debug.PLUGIN"
DEVICE_DIR="/sdcard/Android/data/$PKG/files/adb"
TAG="PluginAdb"

ADB="${ADB:-adb}"
if ! command -v "$ADB" >/dev/null 2>&1; then
  if [ -n "${ANDROID_HOME:-}" ] && [ -x "$ANDROID_HOME/platform-tools/adb" ]; then
    ADB="$ANDROID_HOME/platform-tools/adb"
  else
    echo "找不到 adb，请把它加进 PATH 或设置 ANDROID_HOME" >&2
    exit 1
  fi
fi

if ! "$ADB" get-state >/dev/null 2>&1; then
  echo "没有连接的设备（adb devices 看看）" >&2
  exit 1
fi

broadcast() {
  "$ADB" shell am broadcast -n "$RECEIVER" -a "$ACTION" "$@" >/dev/null
}

dump_result() {
  "$ADB" logcat -d -s "$TAG:I" 2>/dev/null | sed -n 's/.*RESULT //p' | tail -n 1
}

wait_result() {
  local i line
  for i in $(seq 1 20); do
    line="$(dump_result || true)"
    if [ -n "$line" ]; then
      printf '%s\n' "$line"
      case "$line" in
        *'"ok":true'*) return 0 ;;
        *) return 1 ;;
      esac
    fi
    sleep 0.3
  done
  echo "等待插件调试结果超时" >&2
  return 1
}

cmd="${1:-}"
shift || true

case "$cmd" in
  ping|list)
    "$ADB" logcat -c >/dev/null 2>&1 || true
    broadcast --es op "$cmd"
    wait_result
    ;;
  install)
    src="${1:-}"
    [ -n "$src" ] || { echo "用法：$0 install <本地.gyt>" >&2; exit 1; }
    [ -f "$src" ] || { echo "文件不存在：$src" >&2; exit 1; }
    name="$(basename "$src")"
    "$ADB" shell mkdir -p "$DEVICE_DIR" >/dev/null
    "$ADB" push "$src" "$DEVICE_DIR/$name" >/dev/null
    "$ADB" logcat -c >/dev/null 2>&1 || true
    broadcast --es op install --es path "$DEVICE_DIR/$name"
    wait_result
    ;;
  uninstall|enable|disable)
    id="${1:-}"
    [ -n "$id" ] || { echo "用法：$0 $cmd <pluginId>" >&2; exit 1; }
    "$ADB" logcat -c >/dev/null 2>&1 || true
    broadcast --es op "$cmd" --es id "$id"
    wait_result
    ;;
  result)
    dump_result
    ;;
  *)
    sed -n '2,20p' "$0"
    exit 1
    ;;
esac
