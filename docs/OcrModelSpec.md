# OcrModelSpec — 本地 ONNX OCR 模型与接口规格（Indra OCR v1.2.0）

> 本文档在改代码前产出，记录 `OcrEngine` 精确契约、调用方、Gradle 现状，以及所接入模型的张量规格与预处理/后处理方式。所有张量规格由 **onnxruntime 1.32（宿主机）实际加载模型读取 `InferenceSession.get_inputs()/get_outputs()` 得到**，非猜测。

## 1. OcrEngine 对外契约（不得破坏）

`app/src/main/java/com/lizard/errorpicker/domain/ocr/OcrEngine.kt`：

```kotlin
interface OcrEngine {
    suspend fun recognize(bitmap: Bitmap): LayoutResult   // 入参：Android Bitmap；返回：版面结果
    fun name(): String
    fun isAvailable(): Boolean
}
```

返回结构（`data/model/Models.kt`）：

```kotlin
data class OcrTextLine(
    val text: String,
    val left: Float, val top: Float, val right: Float, val bottom: Float, // 归一化 0—1
    val confidence: Float = 1f,
) { val centerY: Float; val centerX: Float }

data class LayoutResult(
    val lines: List<OcrTextLine>,
    val columnCount: Int = 1,
    val columnBoundaries: List<Float> = emptyList(),
)
```

- **坐标约定**：`OcrTextLine` 的左/上/右/下均为**归一化比例 0—1**（`LayoutAnalyzer`/`QuestionCropper` 均按此使用）。因此像素坐标须除以页面宽/高后再填入。
- **契约扩展（允许）**：仅新增带默认值字段，不破坏调用方。本任务为 `OcrTextLine` 追加：
  - `val latex: String? = null`（公式块输出的 LaTeX；文本块为 null）
  - `val isFormula: Boolean = false`（该行是否为公式区域）
  `LayoutResult` 结构不变。

## 2. LocalOcrEngine 现状与调用方

- 现状（`OcrEngine.kt`）：`isAvailable()` 仅检测 `assets/ocr_models/` 是否存在 `.onnx/.tflite`；`recognize()` 返回空 `LayoutResult`（诚实降级）。`CloudOcrEngine` 停用。
- 调用方（唯一主链路）：
  - `domain/pipeline/RecognitionPipeline.kt:44-45`：`val ocr = OcrEngineFactory.local(context); val layout = LayoutAnalyzer.buildLayout(ocr.recognize(bitmap).lines)`；当 `layout.lines.isEmpty()` 时走“未能识别题目文字 → 重试/套索/手动录入”。
  - `work/RecognitionWorker.kt` 通过 `RecognitionPipeline` 间接调用。
  - `OcrEngineFactory.local(context)` 为唯一构造入口。
- 改造策略：新增 `OnnxOcrEngine`（真实推理）由 `LocalOcrEngine` 懒加载持有；**模型缺失/损坏/SHA 校验失败/初始化异常 → 捕获并返回空 LayoutResult**，保持诚实降级；提供开关 `OCR_ENABLED`（常量/构造参数）可切回空实现。

## 3. Gradle / ABI / 依赖现状

- `minSdk = 24`，`compileSdk = 34`，`targetSdk = 34`，包名 `com.lizard.errorpicker`。
- 现有 `androidResources { noCompress += "tflite"; noCompress += "onnx" }`（.onnx 已不压缩）。
- 现有依赖：Compose/Room/WorkManager/OpenCV(`org.opencv:opencv:4.10.0`)/Coil。**当前无 ONNX Runtime / TFLite 依赖**。
- 本任务新增：`com.microsoft.onnxruntime:onnxruntime-android:1.18.0`（锁定稳定版，非动态）；`defaultConfig.ndk.abiFilters += "arm64-v8a"`（仅保留 arm64，控制 APK 体积，记录增量）。

## 4. 模型选型与来源

- **模型族**：Datalab / radianceskills **Indra OCR v1.2.0**（`https://github.com/radianceskills-dev/ocr`）。
- **代码许可**：仓库 Apache-2.0（引擎代码可复用，保留 NOTICE/署名）。
- **权重许可**：**AI PUBS OPEN RAIL-M（Modified）** —— 允许再分发但附条件（附带许可证、NOTICE、署名、使用限制、Share-Alike 及商业营收限制）。详见 `MODEL_LICENSES.md`；未满足条件不得再分发。
- 全部权重已内置于 `app/src/main/assets/ocr_models/`，**运行期不联网下载**。

## 5. 逻辑文件名映射（禁止魔法文件名）

| 逻辑名 | 实际文件 | 角色 | 来源 |
|---|---|---|---|
| `det.onnx` | `det.onnx` | 文本/公式区域检测（DBNet 风格，输出 core/top/bottom 三通道） | Indra v1.2.0 |
| `rec_cjk.onnx` | `rec_cjk.onnx` | 中英文文本行识别（CTC） | Indra v1.2.0 |
| `keys.txt` | 由 `meta.json` 的 `vocab_cjk.chars`（11749）导出 | 文本识别字典（class i+1 → chars[i]） | 派生 |
| `math_enc.onnx` | `math_enc.onnx` | 公式编码器（→ memory/mask） | Indra v1.2.0 |
| `math_dec.onnx` | **实现为** `math_dec_init.onnx` + `math_dec_step.onnx` | 公式解码器（init 生成 cross-KV；step 自回归逐步解码，含 self/cross KV 缓存） | Indra v1.2.0 |
| `math_tokens.txt` | 由 `math_meta.json` 的 `tokens`（3815）导出 | 公式 tokenizer 词表（`itos = ["","","",""] + tokens`） | 派生 |
| （支撑）`meta.json` | `meta.json` | 检测/识别超参与 `vocab`/`vocab_cjk`/`script_groups` | Indra v1.2.0 |
| （支撑）`mathcls.onnx` | `mathcls.onnx` | 行级“是否公式”分类器（路由） | Indra v1.2.0 |
| （支撑）`math_meta.json` | `math_meta.json` | 公式模型 config + tokens | Indra v1.2.0 |
| （支撑）`math_accept.json / math_gate.json` | 同名 | 公式接受阈值/门限配置 | Indra v1.2.0 |

> `math_dec.onnx` 在 Indra 中被拆成 init+step 两个 ONNX；本文档显式记录该映射，代码中亦按此加载，不出现未记录文件名。

## 6. 模型张量规格（onnxruntime 实测）

### 6.1 det.onnx（检测）
```
IN  x   [1, 1, H, W]      float32      # H、W 运行期填充为 32 的倍数，单通道“墨迹图”
OUT out [1, 3, h, w]      float32      # h=H/2, w=W/2；通道 0=core logit, 1=top dist, 2=bottom dist
```
- 预处理：`ImageOps.bitmapToGray`（BT.601 灰度）→ `DetPost.pageToInput(gray, longSide)`：按 `det_long_side(=1024)` 等比缩放，填充到 32 倍数，`ink = 1 - gray/255`。
- 后处理：`DetPost.decode(core, top, bot, oh, ow, thresh=0.5)`：core 过 sigmoid→二值→4 连通域；用 top/bot 距离还原行高（每格 *2 输出步长）；`CORE_X_SHRINK=0.15` 横向微扩；返回 `DetBox(x0,y0,x1,y1,score)`。

### 6.2 rec_cjk.onnx（文本识别）
```
IN  x      [B, 1, 32, W]  float32
IN  widths [B]            int64        # 每条实际宽度（padding 前的有效宽度）
OUT ids     [B, T]        int64        # CTC 折叠后的 token 索引（0 = blank）
OUT lengths [B]           int64
OUT logits  [B, T, 11750] float32       # blank + 11749 字 = 11750 类，与 vocab_cjk 一致
```
- 预处理：`RecPreproc.cropLine(gray, box, height=32, window=1)`：按行高做 x/y padding（PAD_X=0.3, PAD_Y=0.2），缩放到高 32、宽按比例（8 的倍数）；深色行反相（`isDarkLine`）。`padBatch` 右补零并给出 `widths`。
- 后处理（CTC）：读 `ids`（已折叠）与 `lengths`；按 `Vocab.decode(ids)`（class i+1 → chars[i]）；逐 token 置信度来自 `logits` softmax 或 `conf` 输出（存在则用）后取平均。

### 6.3 mathcls.onnx（公式路由）
```
IN  x      [B, 1, 32, W]  float32
IN  widths [B]            int64
OUT p      [B]            float32       # 该行属于公式区域的概率
```
- 路由：`p > 0.5`（`MathReader.MATH_MIN`）判为公式行，交给数学管线；否则文本管线。

### 6.4 math_enc.onnx（公式编码）
```
IN  x      [B, 1, 64, W]  float32       # 行高 64（math_meta.config.height=64）
IN  widths [B]            int64
OUT memory [B, T, 192]    float32       # 编码记忆，channels=192
OUT mask   [B, T]         float32
```

### 6.5 math_dec_init.onnx（公式解码-初始化）
```
IN  memory  [B, T, 192]        float32
OUT cross_k [3, B, 8, T, 24]   float32   # dec_layers=3, dec_heads=8, headDim=192/8=24
OUT cross_v [3, B, 8, T, 24]   float32
```

### 6.6 math_dec_step.onnx（公式解码-逐步）
```
IN  token    [B]              int64      # 上一步 token（BOS=1 起始）
IN  pos      []               int64      # 标量位置
IN  self_k   [3, B, 8, P, 24] float32    # 已生成序列的 self KV（P 逐步增长）
IN  self_v   [3, B, 8, P, 24] float32
IN  cross_k  [3, B, 8, T, 24] float32    # 来自 init
IN  cross_v  [3, B, 8, T, 24] float32
IN  mask     [B, T]           float32
OUT logits   [B, 652]         float32    # 每步在词表上的打分
OUT new_k    [3, B, 8, P1, 24] float32   # 追加 pos 后的 self_k
OUT new_v    [3, B, 8, P1, 24] float32
```
- 解码：贪心 argmax，`BOS=1`，`EOS=2`，最多 `math_meta.config.max_tokens(320)` 步；当平均置信度低于阈值 `MATH_MIN_CONF - EARLY_STOP_MARGIN` 提前停止；`itos = ["","","",""] + tokens`。
- 去 token 化：`detokenize()` 将成对 `$…$` 之间的 token 以空格连接（LaTeX 片段），其余直接拼接。
- ⚠️ **上游一致性提示**：`math_dec_step.onnx` 输出词表为 **652** 类，而 `math_meta.json` 的 `tokens` 为 **3815** 项（`config.n_tokens=3819`）。按参考实现 `itos.getOrElse` 语义，实际仅使用前 652 类（4 special + 648 token）。此为**上游 Indra 打包的不一致**：公式词表覆盖有限（ASCII/常见数学符号与部分 LaTeX 命令），可能导致复杂公式输出不完整。本任务如实记录，不篡改模型或伪造结果。

## 7. meta.json / math_meta.json 关键取值（实测）

`meta.json`：`det_long_side=1024`、`rec_height=32`、`rec_window=3`、`vocab_cjk`（blank=0, chars=11749）、`vocab`（chars=1697）、`script_groups` 等。
`math_meta.json`：`config={height:64, channels:192, dec_layers:3, dec_heads:8, max_tokens:320, n_tokens:3819,…}`，`tokens` 3815。

## 8. 识别管线（实现顺序）

`检测(det) → 区域裁剪 → 路由(mathcls) → 识别(rec_cjk / math_enc+dec) → 排序(y,x)→拼接`：
1. `det.onnx` 输出行/公式区域框（回映到原图：`box / scale`）。
2. 每框 `RecPreproc.cropLine` 裁剪预处理。
3. 路由：`mathcls` p>0.5 → 数学；否则文本。
4. 文本 → `rec_cjk` + `vocab_cjk`；公式 → `math_enc → math_dec_init → math_dec_step` 贪心解码 LaTeX。
5. 按 `top`（行）再 `left` 从左到右排序。
6. 组装 `OcrTextLine`（归一化坐标，`latex`/`isFormula` 字段），返回 `LayoutResult`。
7. 低置信度行保留其 `confidence`，由上层（RecognitionPipeline）按既有逻辑触发人工确认/降级，不伪造高置信度。

## 9. 降级与日志

- 任一模型缺失/大小为 0/SHA256 与 `models.sha256` 不符/会话创建失败 → `LocalOcrEngine.isAvailable()=false`，`recognize()` 返回空 `LayoutResult`，日志 TAG=`LocalOcrEngine`。
- 记录：模型版本（Indra v1.2.0）、加载耗时、推理耗时、各区域置信度。
- 开关 `LocalOcrEngine(enable = true/false)` 可切回空实现便于回滚。

## 10. 许可与再分发注意

权重为 OpenRAIL-M（Modified）。若最终产品不满足其“附带许可证/NOTICE/署名/使用限制/Share-Alike/商业营收限制”等条件，则**不得再分发含权重的 APK**，须改用可完全再分发替代模型。详见 `MODEL_LICENSES.md`。
