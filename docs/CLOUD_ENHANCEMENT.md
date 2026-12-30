# OpenAI 兼容云端增强（默认关闭）

## 1. 原则
- 默认关闭，**零网络请求**；核心红圈识别 / 基础 OCR / 个人校准始终 100% 离线可用。
- 开启后图片会上传至**用户自行配置的第三方服务**，设置页有明确隐私提示。
- 网络错误 / 超时 / 401 / 非 JSON / 不支持 `response_format` → 自动回退本地，不阻塞不崩溃。
- **日志绝不打印 API Key**；配置存 `EncryptedSharedPreferences`（不可用时降级普通存储并记日志）。

## 2. 配置项（`domain/cloud/CloudEnhancementConfig`）
`enabled(默认false)`、`baseUrl`、`apiKey`、`model`、`enhanceRedCircle(默认true)`、`enhanceOcr(默认true)`、`timeoutSec(默认25)`、`maxTokens(默认1024)`。

Endpoint 规范化 `resolveChatCompletionsUrl`：`.../v1` 或 `.../v1/` → 补 `/chat/completions`；已含 `/chat/completions` 直接去重使用。

模型列表 endpoint `resolveModelsUrl`：`.../v1` 或 `.../v1/` → 补 `/models`；已含 `/models` 直接去重使用；若误传完整 `/chat/completions` 路径会先剥离再拼 `/models`。

## 3. 客户端（`HttpOpenAiCompatibleClient`，HttpURLConnection，无 okhttp）
- 标准多模态请求体：`messages[0].content = [text, image_url(data:image/jpeg;base64,...)]`，`temperature=0`，`max_tokens`。
- `response_format={"type":"json_object"}`；服务返回 400 且与格式相关时，**去掉该字段重试一次**。
- 解析 `choices[0].message.content`，兼容 ```json 围栏提取纯 JSON。
- 图片压缩最长边 ~1280、JPEG 80% 再 base64，控制体积。
- **模型列表**：`listModels()` 使用 `GET {baseUrl}/models`（Bearer 鉴权），解析 `data[].id`（去重、去空、升序）；`CloudJsonUtil.parseModelIds` 负责解析，缺失 `data` 视为非法响应。

## 4. 增强与回退
- 红圈增强（`CloudEnhancementManager.enhanceRedCircles`）：发送压缩图，prompt 仅输出 `{"circles":[{"bbox":[x1,y1,x2,y2],"confidence":..}],"crosses":[...]}`（归一化 0~1）；`CloudRedCircleFusion.fuse` 与本地候选 IoU 融合：云端补漏检；冲突时本地高置信（≥0.85，视为 ONNX 高置信）优先，弱/灰区允许云端覆盖；输出复用 `RedCircleCandidate`。
- OCR 增强（`enhanceOcrText`）：裁剪题目区域，prompt 只输出中文/英文/数学公式（LaTeX），JSON `{"text":...}`；云端有效作为更高精度结果，保留本地回退。
- 任何失败/超时/空内容 → 保持本地结果。

## 5. 设置页 UI
「云端增强（默认关闭）」卡片 → 「配置云端增强…」弹窗：总开关、Base URL、API Key（密码掩码）、Model、红圈/OCR 子开关、超时、测试连接、清空配置、隐私提示。

## 6. 测试
`CloudEnhancementTest` 使用轻量 `ServerSocket` Mock Server 覆盖：正常响应、超时、401、非 JSON、`response_format` 400 重试、空内容回退；并覆盖 endpoint 规范化与红圈融合。
