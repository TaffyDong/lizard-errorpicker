# 红圈/红叉识别升级与个人本地校准

## 1. 检测链路
`内置 ONNX YOLO（主） → 个人本地校准（可选叠加） → OpenCV/Kotlin 回退 → 云端增强（可选，默认关）`

- 主检测：`domain/redcircle/RedCircleOnnxDetector.kt`，从 `assets/models/redcircle_det.onnx` 加载，预处理 RGB + letterbox 640 + `/255` + NCHW；后处理兼容 `[1,4+nc,N]`/`[1,N,4+nc]`，按需 sigmoid、置信度阈值、仅保留圈/叉类别、NMS、letterbox 反算。
- 回退：模型缺失 / SHA256 不匹配 / 初始化或推理异常 → 静默回退 `OpenCvRedCircleDetector`；OpenCV 不可用再回退 `PixelRedCircleDetector`（`FallbackChainRedCircleDetector`），不崩溃。
- **内置模型**：`app/src/main/assets/models/redcircle_det.onnx`（YOLO11x 自训练权重，ONNX int8 量化，55 MB / 57,509,868 字节；元数据 `names = {0:cuo, 1:xie, 2:bandui, 3:wenhao, 4:yuanquan}`，业务仅保留圈/叉两类）。
- **完整性校验**：`app/src/main/assets/models/redcircle_det.onnx.sha256`（`dafd046e963423305f6ac6c3715c6cbae6bceb24f19ecae7314cb5d60d2effd2`），运行时会把 asset 读入后比对 SHA256，不符即回退 OpenCV 并记日志。
- **导出方式**：`YOLO("best.pt").export(format="onnx", imgsz=640)` → onnxruntime 动态量化（int8）；无 metadata `names` 时使用显式配置 `{0:circle,1:cross}` 并记日志。
- **许可**：模型元数据声明 **AGPL-3.0**（Ultralytics YOLO11x）；分发前须评估 AGPL-3.0 义务，或替换为可自由分发模型（见 `MODEL_LICENSES.md`）。
- **模型大小与设备成本**：内置 int8 约 55 MB，APK 相应增大约 55 MB；int8 与 fp32 全精度输出实测相关系数 0.988、阈值以上锚点数一致，因此暂不提供 fp32 插件包。

## 2. 个人本地校准
定位：个人本机轻量候选精判，**不是**重训 YOLO。未达阈值/未启用/模型损坏 → 100% 回退主检测，行为不变。

### 2.1 数据目录
```text
filesDir/redcircle_calib/
├── samples/index.jsonl       # 每行 {id,label,cropPath,createdAt}
├── samples/crops/<id>.png
├── model.json                # MLP 权重 + 标准化参数
└── meta.json
```
`model.json` 含 `featureVersion(=1)`、`inputDim`、`hiddenDim`、`labels`、`mean`、`std`、各层权重/偏置、样本统计、更新时间。写入用临时文件 + rename 原子替换，损坏保留旧模型。

### 2.2 特征（featureVersion=1）
16×16 红色掩码(256) + 红色占比 + 圆度 + 实心度 + 长宽比 + 连通域数 + 面积占比 + 中心交叉强度 + 7 个 Hu 矩，共 `FEATURE_DIM` 维，归一化。

### 2.3 模型与训练
`inputDim → 16(ReLU) → 3(softmax)`，类别 `0=negative,1=circle,2=cross`。全量重训、类别加权、L2、固定随机种子；后台线程秒级完成（`RedCircleCalibrationTrainer`）。

### 2.4 启用门槛与融合
- 门槛：红圈 ≥5、红叉 ≥5、负样本 ≥10（`CalibrationSampleCounts.ENABLE_*`）。
- 融合（`RedCircleCalibrationPolicy.fuse`）：负类概率高且本地分低 → 过滤；灰区不硬判，交套索/手动；保留候选上限，防性能退化；异常回退主检测。

### 2.5 自动负样本
用户框选为正样本；主检测候选与用户框 IoU≤阈值（默认 0.3）视为困难负样本；框选区域无候选时直接用用户 crop 作正样本纠正漏检；IoU 去重避免重复。

### 2.6 导出/导入 `redcircle_calib_v1.zip`
```text
manifest.json  # schemaVersion=1, appVersion, createdAt, featureVersion, sampleCounts, modelSha256, samplesSha256
model.json
samples/index.jsonl
samples/crops/<id>.png
```
导入：临时目录解压 → 校验结构/schema/featureVersion/SHA/标签合法 → 备份旧目录→原子替换→删除备份；失败回滚保留旧数据。**重置**删除 `filesDir/redcircle_calib/` 恢复默认。

普通备份（我的 → 导出备份 zip）也包含 `calibration/` 段：导出写入 `calibration/**`；导入时与独立校准包同样走临时目录 → 校验 → 原子替换，替换失败回滚保留旧数据；旧版备份（无 `calibration/` 段）不触碰现有校准数据。

UI：设置页「红圈/红叉个人校准」→ 校准页（状态计数、选择图片、导出/导入/重置/重训、样本缩略图列表）→ 标注页（框选、标红圈/红叉、撤销、保存并训练）。
