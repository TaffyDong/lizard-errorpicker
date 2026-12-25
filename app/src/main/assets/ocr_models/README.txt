本地 OCR 模型（Indra OCR v1.2.0，随 APK 内置，运行期不联网）
=========================================================
文件名映射：
  det.onnx           文本/公式区域检测
  rec_cjk.onnx       中英文文本识别（CTC，vocab_cjk 11749 字）
  keys.txt           文本字典（派生自 meta.json vocab_cjk）
  math_enc.onnx      公式编码器
  math_dec_init.onnx 公式解码器-初始化（math_dec.onnx 的实现之一）
  math_dec_step.onnx 公式解码器-逐步（math_dec.onnx 的实现之一）
  math_tokens.txt    公式词表（派生自 math_meta.json tokens）
  mathcls.onnx       公式路由分类器
  meta.json / math_meta.json / math_accept.json / math_gate.json  元数据
  models.sha256      以上文件的 SHA256 清单（运行期校验）
许可：
  引擎代码 Apache-2.0；模型权重 AI PUBS OPEN RAIL-M(Modified)。
  详见仓库根 MODEL_LICENSES.md 与本目录 MODEL-LICENSE.txt / NOTICE.txt。
降级：
  任一文件缺失/损坏/SHA256 不符 -> LocalOcrEngine 返回空版面，走“重试/套索/手动录入”。
接口与张量规格：docs/OcrModelSpec.md。
