# 高精度 OCR 插件（.locrp）说明

可选的 **PaddleOCR-VL-1.6** 高精度识别插件。安装并启用后，App 在基础本地 OCR 之上叠加高精度文本识别；**不安装/不启用时行为与纯基础版完全一致**，基础识别始终离线可用。

## 1. 兼容关系
- 要求 App：**versionCode ≥ 12 / versionName ≥ 1.4.4**
- 运行时：**LiteRT-LM `0.16.1`**（`com.google.ai.edge.litertlm:litertlm-android:0.16.1`，CPU 后端）
- 模型：**PaddleOCR-VL-1.6 decoder int8**（`PaddleOCR-VL-1.6_decoder_int8.litertlm`）
- 平台：Android arm64-v8a（与本 App ABI 一致）

## 2. 模型来源 / 版本 / 校验
- 来源（镜像下载）：`https://hf-mirror.com/litert-community/PaddleOCR-VL-1.6/resolve/main/PaddleOCR-VL-1.6_decoder_int8.litertlm`
- 原始 Hugging Face：`https://huggingface.co/litert-community/PaddleOCR-VL-1.6`
- 实际大小：**1,040,351,232 字节**
- 实际 SHA-256：`5d415de3dea5aba24609702418031b5d3c69a4768f830dd5d2dd407f91a77657`
- 许可证：**Apache-2.0**（见 `docs/PaddleOCR-VL-1.6-LICENSE`）

> 风险提示：官方 README 说明 int8 变体「未在 LiteRT-LM 0.19.0 之前的运行时上测试过」。本插件按约定使用 0.16.1 运行时；若真机加载失败，可将运行时升级到 0.19.0+（并相应升级 Kotlin）作为后续可解项。

## 3. 容器格式（.locrp）
单文件 ZIP，扩展名 `.locrp`，**所有条目 STORED（不压缩）**，避免对 ~1GB 模型重复压缩：
```
manifest.json                  # UTF-8 JSON（见下）
PaddleOCR-VL-1.6_decoder_int8.litertlm
LICENSE                        # Apache-2.0（可选但建议）
```
ZIP 内 `manifest.json` 放在**首个条目**，App 可从 SAF 输入流流式只读该条目（无需整包拷贝）先做确认。

### manifest.json 字段与本次实际值
| 字段 | 值 |
|---|---|
| schemaVersion | 1 |
| pluginId | lizard-ocr-paddleocr-vl-1.6 |
| pluginName | PaddleOCR-VL-1.6 高精度识别插件 |
| pluginVersion | 1.0.0 |
| minAppVersionCode | 12 |
| minAppVersionName | 1.4.4 |
| runtime | litertlm |
| runtimeVersion | 0.16.1 |
| modelFile | PaddleOCR-VL-1.6_decoder_int8.litertlm |
| modelSize | 1040351232 |
| modelSha256 | 5d415de3dea5aba24609702418031b5d3c69a4768f830dd5d2dd407f91a77657 |
| license | Apache-2.0 |
| sourceUrl | https://huggingface.co/litert-community/PaddleOCR-VL-1.6 |
| buildCommit | 5678ad8 |

## 4. 校验规则（App 导入时）
1. ZIP 内存在 `manifest.json` 且可解析；
2. `schemaVersion == 1`；
3. 必需字段非空；
4. `modelFile` 为安全文件名（不含 `/`、`..`）；
5. 包内存在该模型条目；
6. 条目大小 == `modelSize`；
7. 流式 SHA-256 == `modelSha256`；
8. `minAppVersionCode <= 当前 versionCode`；
9. 通过后从 zip 提取模型到 `filesDir/ocr_plugin/model.litertlm`（先 `.part` 再 rename）。

任一失败 → 人话提示（“这个插件文件已损坏或不完整…”、“需要更新版本的 App…”、“可用空间不足…”、“这个文件不是高精度识别插件。”），不产生残留。

## 5. 打包命令（可复现）
```bash
cd /workspace/lizard-errorpicker

# 1) 下载模型（约 1.04GB，hf-mirror）
mkdir -p /workspace/ocr-plugin-build
curl -L --retry 3 -o /workspace/ocr-plugin-build/PaddleOCR-VL-1.6_decoder_int8.litertlm \
  https://hf-mirror.com/litert-community/PaddleOCR-VL-1.6/resolve/main/PaddleOCR-VL-1.6_decoder_int8.litertlm
ls -l /workspace/ocr-plugin-build/PaddleOCR-VL-1.6_decoder_int8.litertlm
sha256sum /workspace/ocr-plugin-build/PaddleOCR-VL-1.6_decoder_int8.litertlm

# 2) 打包为 .locrp（STORED）
python3 tools/ocr_plugin_pack.py \
  --model /workspace/ocr-plugin-build/PaddleOCR-VL-1.6_decoder_int8.litertlm \
  --version 1.0.0 \
  --min-app-version-code 12 --min-app-version-name 1.4.4 \
  --commit 5678ad8 \
  --license-file docs/PaddleOCR-VL-1.6-LICENSE \
  --out /workspace/out/lizard-ocr-paddleocr-vl-1.6-1.0.0.locrp

# 3) 校验
python3 tools/ocr_plugin_verify.py /workspace/out/lizard-ocr-paddleocr-vl-1.6-1.0.0.locrp
```

## 6. App 内导入（3 步，面向小白）
1. 把 `.locrp` 文件下载到手机；
2. 打开 App →「我的 / 设置」→「高精度 OCR 插件（可选）」→ 点「导入插件」，选择该文件；
3. 确认名称/版本/大小/许可后点「确认导入」，等待进度完成即可（默认自动启用）。

## 7. 启用 / 停用 / 删除 / 回退
- **停用**：设置页开关关闭 → 立即释放高精度引擎，回退基础识别；
- **删除**：设置页「删除」→ 删除 `filesDir/ocr_plugin/` 与状态，回到「未安装」；
- **回退**：禁用/删除后，识别自动使用内置轻量 OCR，行为与未安装插件一致；引擎初始化失败 / 推理异常 / 超时（90s）/ 空结果 → 自动回退基础识别并记录日志 `HighPrecisionOcr`。
- 组合式对齐：高精度文本按行切分，若行数 == 基础 OCR 行数则逐行替换文本（保留 bbox，confidence=0.95），否则整体回退基础结果。

## 8. 隐私与权限
- 全程**离线**，不发网络请求；不申请存储权限，使用 SAF `OpenDocument` 选择文件。
- 模型二进制**不进 git 仓库**，仅作为 Release 附件分发。
