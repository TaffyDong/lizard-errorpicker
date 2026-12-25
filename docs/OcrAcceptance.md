# 本地 OCR 接入 · 验收与测试报告（Indra v1.2.0 / ONNX Runtime）

## 1. 范围
把 Indra v1.2.0（Datalab/radianceskills）本地 ONNX OCR 打包进 APK：文本检测 + 中英文识别 + 数学公式 LaTeX，完全离线；模型缺失/损坏时保持诚实降级。**不改动**红圈检测、套索、手动录入主流程；**不改变** `OcrEngine` 对外契约（仅给 `OcrTextLine` 追加带默认值的 `latex`/`isFormula`）。

## 2. 环境与验证方式（重要）
- 构建环境：aarch64 / openEuler 沙箱，JDK21、Gradle 8.9、Android SDK 34，aapt2 走 aarch64 静态覆盖。
- **本沙箱无 Android 真机/模拟器**，因此无法在设备上实测推理耗时、真实中文/公式图片截图。
- 采用**宿主机 onnxruntime（Python 1.32.0，aarch64）**对**同一批 ONNX 权重**做模型级真实验证：会话创建（算子兼容）、张量规格、以及 rec/det 端到端冒烟。这证明模型可用、非占位、非伪造。

## 3. 模型验证（实测）
| 项 | 结果 |
|---|---|
| det.onnx 会话创建 + 推理 | ✅ 输出 [1,3,176,512]，检出文本行（mask 3395px，bbox 回映原图覆盖两行文字） |
| rec_cjk.onnx 会话创建 + 推理 | ✅ 输入 [1,1,32,W]+widths，输出 ids/lengths/logits |
| rec_cjk 真实识别（渲染英文行） | ✅ `Hello 123 -> "Hello 123"`；`Find the value of x -> "Find tthe value of x"`；`Math 2024 -> "Math 2024"`（识别真实生效，个别重复字符为模型/预处理差异） |
| mathcls / math_enc / math_dec_init / math_dec_step | ✅ 会话创建成功（算子兼容）；math_dec_step dummy 推理输出 logits[1,652] 等 |
| 张量规格 | 见 `docs/OcrModelSpec.md`（onnxruntime 实读） |

> 说明：上述为**宿主机**同权重验证；Android 端使用同一批权重 + onnxruntime-android 1.18.0，`./gradlew assembleDebug` 已把模型与 native 打入 APK。设备端最终精度/耗时需在真机回归（见 §7）。

## 4. 构建与单元测试
- `./gradlew assembleDebug` → **BUILD SUCCESSFUL**，APK 可安装。
- `./gradlew testDebugUnitTest` → **BUILD SUCCESSFUL**，共 **28** 个用例 0 失败：
  - LassoProcessorTest 11、LayoutAnalyzerTest 4、QuestionCropperTest 4、PracticeMatcherTest 2（既有，未破坏）
  - OcrOnnxTest 7（新增：Vocab 解码、DetPost.decode 框、连通域、RecPreproc 分批/补齐、MathReader.detokenize、GrayImage 校验）

## 5. APK 与体积增量
- 产物：`app/build/outputs/apk/debug/app-debug.apk`
- 大小：**88,411,400 字节（约 85 MiB / 84.3 MB）**
- ABI：**仅 arm64-v8a**（`abiFilters += "arm64-v8a"`）
- 内置模型：`assets/ocr_models/` 下 det/rec_cjk/math 全部 onnx **合计 30,430,996 字节 ≈ 29.0 MiB**（noCompress，直接存储）
- ONNX Runtime native：`lib/arm64-v8a/libonnxruntime.so` + `libonnxruntime4j_jni.so` **合计 17,045,808 字节 ≈ 16.3 MiB**
- **OCR 增量（可测量）≈ 29.0 + 16.3 = 45.3 MiB，加 onnxruntime Java(dex) 少量，约 47–49 MB**
- 参考：改动前全 ABI 的 debug APK 约 147 MiB；本次同时收敛为 arm64-only，故整体 85 MiB（体积主要被 OpenCV/模型/ORT 占据）。

## 6. 降级与失败案例（代码路径）
- `LocalOcrEngine.isAvailable()`：模型缺失/损坏/SHA 校验失败/会话创建异常 → 返回 false（`OnnxOcrEngine.ensureInit` 捕获并置 state=failed）。
- `recognize()`：`isReady()` 为负或 `recognize` 抛异常 → 返回空 `LayoutResult`；`RecognitionPipeline` 见空版面 → 提示“未能识别题目文字”，提供「重试 / 套索圈选 / 手动录入」。日志 TAG=`LocalOcrEngine`。
- 数学模块失败 → 保留文本识别结果，不整体失败。

## 7. 已知限制
1. **无设备实测**：推理耗时（目标 ≤8s/1080p）、真实中文/公式图片准确率未在真机回归；本次仅有宿主机同权重冒烟。需在目标 arm64 真机补测并记录耗时/截图。
2. **公式词表不一致（上游）**：`math_dec_step.onnx` 输出 652 类，而 `math_meta.json` tokens=3815；按参考语义仅前 652 类可用，复杂公式 LaTeX 可能不完整。已如实记录，不篡改模型。
3. **许可**：权重为 AI PUBS OpenRAIL-M(Modified)，可再分发但附条件（含 Share-Alike、商业营收限制、需附许可证/NOTICE/署名）。**对外发布/商用前须法务确认**；不接受则须替换为可完全再分发模型（见 `MODEL_LICENSES.md`）。
4. 仅 arm64-v8a；x86_64 模拟器需另加 productFlavor。
5. OCR 结果仅作候选，仍走既有“低置信度人工确认”，不静默入库。

## 8. 回滚方式
- 代码开关：`LocalOcrEngine(context, enableOnnx = false)` 关闭 OCR，回退空实现（保持降级行为）。
- 或移除依赖 `com.microsoft.onnxruntime:onnxruntime-android` 与 `assets/ocr_models/*.onnx` 并恢复 `LocalOcrEngine` 空实现。
- 全部分支改动在 `feature/local-ocr-onnx`，可整体回退。

## 9. 许可合规声明
- 随包内置 `assets/ocr_models/MODEL-LICENSE.txt`（OpenRAIL-M 全文）与 `NOTICE.txt`（引擎 Apache-2.0 署名 + 权重来源/许可）。详见 `MODEL_LICENSES.md`。
