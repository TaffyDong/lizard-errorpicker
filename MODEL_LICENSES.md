# MODEL LICENSES — 内置 OCR 模型许可与来源

本文件记录随 APK 内置的本地 OCR 模型的**来源、版本、SHA256、许可证与再分发条件**，并说明本项目的合规措施与限制。

## 1. 模型族与来源

| 项 | 内容 |
|---|---|
| 模型族 | Datalab / radianceskills **Indra OCR v1.2.0** |
| 代码仓库 | https://github.com/radianceskills-dev/ocr （分支 `main`，v1.2.0） |
| 权重目录 | `app/src/main/assets/models/indra/`（上游）；本项目复制到 `app/src/main/assets/ocr_models/` |
| 引擎代码许可 | **Apache License 2.0**（仓库根 `LICENSE`）——引擎代码可复用，需保留版权/NOTICE/署名 |
| 权重许可 | **AI PUBS OPEN RAIL-M LICENSE (MODIFIED)**（仓库根 `MODEL-LICENSE`，许可方 Datalab / datalab.to） |
| 版权/署名 | 模型版权归其提供方（Datalab / radianceskills）所有；本项目不主张模型版权 |

## 2. 权重许可证要点（AI PUBS OPEN RAIL-M, Modified）

> 原文见仓库 `MODEL-LICENSE`，本项目随包内置副本 `app/src/main/assets/ocr_models/MODEL-LICENSE.txt`。

- **允许再分发**：Section III（Distribution and Redistribution）明确允许在**满足条件**下复制/分发模型（含嵌入 App）。
- **再分发条件**：
  1. 必须把许可证 `MODEL-LICENSE` 副本一并提供给后续用户（本项目已内置该副本）；
  2. 必须保留版权/专利/商标/署名通知；
  3. 必须向后续用户告知模型受“使用限制（Attachment A）”约束；
  4. **Share-Alike**：对模型的修改/衍生及“Output”需沿用同一许可；
  5. **署名**：对外说明中给出许可方署名与原始模型链接，注明是否修改。
- **使用限制（Attachment A）**：不得违法/侵权使用；对**年营收或融资 > 500 万美元**的实体、或**与许可方产品构成竞争**的用途有限制（个人/研究用途除外）。商业与更广用途需向 datalab.to 另行获取许可。
- **无担保**：模型按“AS IS”提供。

### 2.1 本项目合规措施
- 随 APK 内置 `MODEL-LICENSE.txt` 全文 + 本 `MODEL_LICENSES.md`；在 README/应用“关于”中注明模型来源与许可。
- 不修改模型权重（原样打包，SHA256 可校验）；仅在应用内调用推理。
- 保留引擎代码 Apache-2.0 的版权与 NOTICE 署名（见 `app/src/main/assets/ocr_models/NOTICE.txt` 与源码中的移植说明）。

### 2.2 重要限制（务必知悉）
- 该许可**不是** OSI 认可的自由许可，含 **Share-Alike + 商业营收限制**。**在对外发布/商业化前必须由法务确认合规**；若不接受这些条件，则**不得再分发含这些权重的 APK**，应替换为可完全再分发的模型（例如 PaddleOCR 系列 Apache-2.0 导出 ONNX）。
- 本仓库当前为**本地测试/研究用途**打包，符合“个人/研究用途”豁免的常见理解，但这不构成法律意见。

## 3. 随包模型清单（版本 / 大小 / SHA256 / 许可）

以下 SHA256 由本地实际文件计算（`sha256sum`），并写入 `app/src/main/assets/ocr_models/models.sha256`。

| 文件 | 逻辑名 | 字节 | SHA256 | 许可 |
|---|---|---|---|---|
| `det.onnx` | 检测 | 389948 | `f2bd4cba23e9c328cf7ec824634e423e191a2c6aacbbf35c62bd79dd70f62f59` | Indra 权重 OpenRAIL-M |
| `rec_cjk.onnx` | 文本识别 | 10174686 | `e4703a817d413713089a078acbb2ba022dc20e6d688abfa1e2ff3a3bcb904f61` | Indra 权重 OpenRAIL-M |
| `mathcls.onnx` | 公式路由 | 191005 | `faddb072a2fab660f800cee954c05799090ab023f8b121e9fab354b0bfbf48d2` | Indra 权重 OpenRAIL-M |
| `math_enc.onnx` | 公式编码 | 9889575 | `579e79144546471c2a169a1578961c70800efd3716712fe7e79b3da67ca5a327` | Indra 权重 OpenRAIL-M |
| `math_dec_init.onnx` | 公式解码初始化 | 1356364 | `1d371ab2da0010fab9f5bd9d305f0320d71f0770e483bcbe7e71e00704da878d` | Indra 权重 OpenRAIL-M |
| `math_dec_step.onnx` | 公式解码逐步 | 8429418 | `5ff6e6cbaf0dea70314f66222a1469736a8c5e7994fab06a5b4e53c90469239f` | Indra 权重 OpenRAIL-M |
| `meta.json` | 元数据/词表 | 212035 | `8c28c6f0aeb81fa23b39ba4e5a89279a19755719fde5b948e0c8dacd71700115` | Indra 权重 OpenRAIL-M |
| `math_meta.json` | 公式配置/词表 | 29820 | `bd444fc8ca287d9f46209c8186618d63f03ebd11268dd867c6e2774511fe8d35` | Indra 权重 OpenRAIL-M |
| `math_accept.json` | 公式接受阈值 | 661 | `6674eb765cd5dc67a3db7f2b61b50647e972e69395057f45440f8b17a953c2fb` | Indra 权重 OpenRAIL-M |
| `math_gate.json` | 公式门限 | 332 | `6ba44123d58d444004ccacf07f38814feb9acecaffb24eb7c1098a5c29744b24` | Indra 权重 OpenRAIL-M |
| `keys.txt` | 文本字典（派生自 meta.vocab_cjk，11749 字） | 派生 | 随 `meta.json`（派生数据，同源许可） | Indra 权重 OpenRAIL-M |
| `math_tokens.txt` | 公式词表（派生自 math_meta.tokens，3815 项） | 派生 | 随 `math_meta.json`（派生数据，同源许可） | Indra 权重 OpenRAIL-M |

> 下载 URL 前缀：`https://raw.githubusercontent.com/radianceskills-dev/ocr/main/app/src/main/assets/models/indra/<文件名>`。

## 4. 与参考实现的关系

- 引擎移植基于 `radianceskills-dev/ocr`（Apache-2.0）的 `engine/` 包（`DetPost`/`RecPreproc`/`ImageOps`/`MathReader`/`Vocab`/`GrayImage` 等），已保留署名与 NOTICE。
- 权重未修改，SHA256 与上游一致（见上表），可据此复核。

## 5. 已知限制
- `math_dec_step.onnx` 输出词表 652 类，而 `math_meta.tokens` 有 3815 项（上游打包不一致），公式词表覆盖有限，复杂公式可能输出不完整；本任务如实记录，不伪造。
- 若需商用或严格开源合规，请替换为可完全再分发的模型并重新评估许可。

## 6. 红圈/红叉检测模型（v1.5 新增）

| 文件 | 位置 | 大小 | SHA256 | 许可 |
|---|---|---|---|---|
| `redcircle_det.onnx` | `app/src/main/assets/models/` | 55 MB（57,509,868 字节） | `dafd046e963423305f6ac6c3715c6cbae6bceb24f19ecae7314cb5d60d2effd2` | **AGPL-3.0**（Ultralytics YOLO11x 元数据声明） |

- 来源：本项目自训练的 Ultralytics YOLO11x 权重（5 类：错号/斜线/半对/问号/圆圈），经 onnxruntime 动态量化导出为 int8。
- 元数据 `license = AGPL-3.0 License (https://ultralytics.com/license)`。
- 对外发布 / 商用前须评估 AGPL-3.0 义务（尤其源码开放义务）或替换为可自由分发的模型。
