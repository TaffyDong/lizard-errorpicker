本地 OCR 模型放置说明
========================

本 App 的本地中文印刷体 OCR 采用可插拔接口（domain/ocr/OcrEngine.kt 的 LocalOcrEngine）。
默认不带模型：未放置模型时 recognize() 返回空版面，App 会提示“未能识别题目文字”，
并提供「重试 / 套索圈选 / 手动录入」三个出口 —— 这是刻意的诚实降级，绝不臆造识别能力。

如需启用本地 OCR，请把模型放到本目录（app/src/main/assets/ocr_models/），例如：
  - ocr_det.tflite      文本检测模型
  - ocr_rec.tflite      文本识别模型
  - ocr_keys.txt        字典
然后在 LocalOcrEngine 中接入对应推理实现（PaddleOCR-Mobile / Tesseract / ONNX Runtime 等）。

说明：
  - 模型体积较大时建议改为运行时从私有目录加载，避免打入 APK 体积过大；
  - 云端 OCR/LLM 仅预留接口（CloudOcrEngine），默认关闭，不纳入离线 MVP。

红圈检测不依赖 OCR：由 OpenCV（HSV 红色阈值 + 形态学 + 轮廓圆度）完成，
OpenCV native 不可用时自动回退纯 Kotlin 连通域检测。
