#!/usr/bin/env bash
# 构建全量 .gyt 测试插件：plugin-samples/dist/full-test.gyt
#
# 不参与宿主编译：先构建 plugin-api.jar 供插件 compileOnly 使用，
# 再用独立 Gradle 工程编译插件，d8 生成 classes.dex，最后用 Python 打 zip。
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
SAMPLE="$ROOT/plugin-samples/full-test"

echo "[1/4] 构建 plugin-api.jar"
"$ROOT/gradlew" -p "$ROOT" :plugin-api:assembleRelease --offline -q
API_JAR="$(find "$ROOT/plugin-api/build/intermediates" -name classes.jar -path '*release*' | head -1)"
if [ -z "$API_JAR" ]; then
  API_JAR="$(find "$ROOT/plugin-api/build/intermediates" -name classes.jar | head -1)"
fi
[ -n "$API_JAR" ] || { echo "找不到 plugin-api classes.jar"; exit 1; }
mkdir -p "$ROOT/plugin-samples/libs"
cp "$API_JAR" "$ROOT/plugin-samples/libs/plugin-api.jar"

echo "[2/4] 构建测试插件 classes.jar"
"$ROOT/gradlew" -p "$SAMPLE" assembleRelease --offline -q
PLUGIN_JAR="$(find "$SAMPLE/build/intermediates" -name classes.jar -path '*release*' | head -1)"
if [ -z "$PLUGIN_JAR" ]; then
  PLUGIN_JAR="$(find "$SAMPLE/build/intermediates" -name classes.jar | head -1)"
fi
[ -n "$PLUGIN_JAR" ] || { echo "找不到插件 classes.jar"; exit 1; }

echo "[3/4] d8 生成 classes.dex"
SDK_RAW="$(sed -n 's/^sdk\.dir=//p' "$ROOT/local.properties" | head -1)"
SDK="$(cygpath -u "$SDK_RAW" 2>/dev/null || echo "$SDK_RAW")"
D8="$(ls "$SDK"/build-tools/*/d8.bat 2>/dev/null | sort -V | tail -1)"
[ -n "$D8" ] || D8="$(ls "$SDK"/build-tools/*/d8 2>/dev/null | sort -V | tail -1)"
ANDROID_JAR="$(ls "$SDK"/platforms/android-37*/android.jar 2>/dev/null | sort -V | tail -1)"
[ -n "$ANDROID_JAR" ] || ANDROID_JAR="$(ls "$SDK"/platforms/android-36*/android.jar 2>/dev/null | sort -V | tail -1)"
[ -n "$D8" ] && [ -n "$ANDROID_JAR" ] || { echo "找不到 d8 或 android.jar"; exit 1; }

OUT="$ROOT/plugin-samples/build/full-test-dex"
rm -rf "$OUT"
mkdir -p "$OUT"
if ! "$D8" --release --min-api 26 --lib "$ANDROID_JAR" --output "$OUT" "$PLUGIN_JAR" > "$OUT/d8.log" 2>&1; then
  cat "$OUT/d8.log"
  exit 1
fi
grep -iv "warning" "$OUT/d8.log" | head -5 || true

echo "[4/4] 打包 .gyt"
python "$ROOT/plugin-samples/pack_gyt.py" \
  --dex "$OUT/classes.dex" \
  --manifest "$SAMPLE/gyt-manifest.json" \
  --assets "$SAMPLE/src/main/assets" \
  --out "$ROOT/plugin-samples/dist/full-test.gyt"

echo "完成：plugin-samples/dist/full-test.gyt"
