# ONNX Runtime 最小构建（验证码 OCR）

App 里的验证码识别需要 ONNX Runtime。官方 `onnxruntime-android` AAR 四个 ABI
加起来 20MB+，但 ddddocr 的 CRNN 模型只需要 18 个算子，而且发布包只带 arm64。
所以这里用本地自编译的最小构建：

- 只包含模型用到的算子（reduced ops build）
- 只支持 ORT 格式模型（`.ort`）
- 只编 arm64-v8a
- 产物 `app/libs/onnxruntime-android-minimal.aar`（约 1.3MB，主库 2.8MB 压缩后）

## 前置

- ONNX Runtime 源码 `v1.22.0`（与官方 Java API 版本一致）
- Android SDK：CMake 4.1.2（3.28+ 必需）、NDK r27c
- Visual Studio Build Tools 2022（`build.bat` 需要）
- Gradle 8.7 wrapper（ORT 的 Java 绑定用）

## 1. 生成算子配置

```powershell
python tools/python/create_reduced_build_config.py -f ONNX common_old.ort模型对应的onnx config.txt
```

**注意：必须用转换后的 ORT 模型生成算子配置，不能用源 ONNX 的配置。**
ORT 转换（Fixed 优化）会融合算子，例如本项目里 `MatMulInteger` 变成
`DynamicQuantizeMatMul`、`Sigmoid×Mul` 变成 `QuickGelu`。如果按 ONNX 的算子表
构建，运行时会因为缺这两个 kernel 而建 session 失败，表现为验证码识别静默返回空。

用 `convert_onnx_models_to_ort` 时它会同时产出 `*.required_operators.config`，
直接把它作为 `--include_ops_by_config` 的输入即可。本项目实际配置：

```
ai.onnx;1;Shape,Transpose
ai.onnx;5;Reshape
ai.onnx;6;Floor
ai.onnx;7;Add,Div,Mul
ai.onnx;9;Cast,ConstantOfShape
ai.onnx;10;ConvInteger
ai.onnx;11;Concat,DynamicQuantizeLinear,Gather,Unsqueeze
ai.onnx;12;ArgMax
com.microsoft;1;DynamicQuantizeLSTM,DynamicQuantizeMatMul,QuickGelu
```

## 2. 模型转换

```powershell
python -m onnxruntime.tools.convert_onnx_models_to_ort --optimization_style Fixed --target_platform arm common_old.onnx
```

产出 `common_old.ort` 和 `common_old.required_operators.config`：
前者放入 `app/src/main/assets/ddddocr/`，后者用于第 3 步构建。

## 3. 构建

ORT 的 CMake 依赖下载在 Windows 上走不了系统代理，先把 `cmake/deps.txt`
里的全部依赖下载到源码树的 `mirror/`（ORT 内置的离线镜像机制），然后：

```powershell
build.bat --android --android_abi arm64-v8a --android_api 26 ^
  --android_sdk_path <SDK> --android_ndk_path <NDK r27c> ^
  --cmake_path <SDK>/cmake/4.1.2/bin/cmake.exe --cmake_generator Ninja ^
  --build_shared_lib --build_java --minimal_build ^
  --include_ops_by_config config.txt --skip_tests --config Release --parallel 6
```

注意：

- 并行度不要太高（`-j32` 会让 clang 内存耗尽）
- Gradle 8.7 发行包需要预先放到 `~/.gradle/wrapper/dists/gradle-8.7-bin/` 下
- 最后打包 AAR 的 Android 工程可能因 AGP 版本不匹配失败，这不影响产物；
  直接用官方 AAR 的 `AndroidManifest.xml`/`classes.jar` 加构建出的两个
  `.so`（`libonnxruntime.so`、`libonnxruntime4j_jni.so`）重新压缩成 AAR 即可

产物位置：`build/Windows/Release/java/android/arm64-v8a/`。

## 4. 更新 App

- `app/libs/onnxruntime-android-minimal.aar` 替换
- `app/build.gradle.kts` 里用 `implementation(files("libs/onnxruntime-android-minimal.aar"))`
- 模型放 `assets/ddddocr/common_old.ort`，`CaptchaOcr.MODEL_ASSET` 同步

## 验证

- Python 侧：ORT 格式模型与原 ONNX 在 100 张合成验证码上输出一致
- App 侧：登录页验证码能识别出 6 位字母数字
