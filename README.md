# 蜥蜴拾错 · Lizard ErrorPicker v1.3

本地优先的 Android 错题本：家长拍摄整张试卷，在错题题号前/题号上画红圈，App 以红圈为锚点定位题号、定位整题边界并裁剪整道错题；识别不准时可用**套索**手动圈选修正。四个板块：拍照识题 / 错题原题 / 举一反三练习 / 知识点讲解，核心流程完全离线可用。

> 产品需求与验收见 `docs/验收报告.md`。

> ⚠️ **重要（许可）**：内置 OCR 模型权重为 **OpenRAIL-M (Modified)** 许可，**对外发布 / 商用前须完成法务确认**（可再分发但附 Share-Alike、商业营收限制、须随附许可与 NOTICE），否则须替换为可完全自由再分发的模型。详见 **第 12 节「许可、来源与使用限制」**。

---

## 1. 技术栈（硬约束均已落地）

| 层 | 实现 |
|---|---|
| UI | Kotlin + Jetpack Compose + Material 3 + Navigation-Compose |
| 数据库 | Room / SQLite（11 张表，见 `data/model/Entities.kt`） |
| 图片 | App 私有目录 `filesDir/images/<childId>/<questionId>/`，DB 只存路径，导出打包 zip |
| 红圈检测 | OpenCV（`org.opencv:opencv:4.10.0`）：HSV 红色双段阈值 + 形态学开闭 + 轮廓圆度/面积/长宽比过滤红叉与批改线；native 不可用时自动回退纯 Kotlin 连通域实现 |
| OCR/版面 | 本地中文印刷体 OCR **可插拔接口**（`domain/ocr/OcrEngine.kt`），模型目录 `app/src/main/assets/ocr_models/`；未放模型时按低置信度降级 |
| 套索修正 | Compose Canvas 采集归一化多边形 → `domain/crop/LassoProcessor.kt` 几何处理 → `BitmapCropper` 掩膜/外接矩形裁剪 |
| 后台任务 | WorkManager `CoroutineWorker`，指数退避重试，失败保留草稿与原图 |
| 练习 | 本地题库匹配 3—5 题 + 手动/导入；不本地生成 |
| 讲解 | 预置/导入讲解卡；不本地生成 |
| 构建 | Gradle Wrapper（8.9）+ AGP 8.5.2 + Kotlin 2.0.21，`./gradlew assembleDebug` 产出 debug APK |
| 包名 | `com.lizard.errorpicker` |

---

## 2. 目录结构

```
lizard-errorpicker/
├── README.md  build.gradle.kts  settings.gradle.kts  gradle.properties  local.properties
├── gradlew  gradlew.bat  gradle/wrapper/…
├── app/
│   ├── build.gradle.kts  proguard-rules.pro
│   └── src/
│       ├── main/AndroidManifest.xml
│       ├── main/java/com/lizard/errorpicker/
│       │   ├── App.kt  MainActivity.kt
│       │   ├── data/
│       │   │   ├── model/{Enums,Models,Entities}.kt
│       │   │   ├── db/{Converters,Daos,AppDatabase}.kt
│       │   │   ├── repository/AppRepository.kt
│       │   │   ├── storage/ImageStorage.kt
│       │   │   ├── prefs/AppPrefs.kt
│       │   │   ├── backup/BackupManager.kt
│       │   │   └── seed/SeedData.kt
│       │   ├── domain/
│       │   │   ├── redcircle/RedCircleDetector.kt      # OpenCV + 纯 Kotlin 兜底
│       │   │   ├── ocr/OcrEngine.kt                    # 本地/云端可插拔
│       │   │   ├── quality/QualityChecker.kt
│       │   │   ├── layout/LayoutAnalyzer.kt            # 题号解析/分栏
│       │   │   ├── crop/LassoProcessor.kt              # 套索几何核心
│       │   │   ├── crop/BitmapCropper.kt
│       │   │   ├── crop/QuestionCropper.kt             # 边界定位 + 红圈合并
│       │   │   ├── pipeline/RecognitionPipeline.kt     # 识别流水线
│       │   │   ├── practice/PracticeMatcher.kt
│       │   │   └── explanation/ExplanationManager.kt
│       │   ├── work/{DraftStore,RecognitionWorker,WorkScheduler}.kt
│       │   └── ui/
│       │       ├── theme/  common/  nav/AppNav.kt  AppViewModel.kt
│       │       ├── home/HomeScreen.kt
│       │       ├── camera/{CameraScreen,CameraViewModel}.kt
│       │       ├── confirm/{ConfirmScreen,ConfirmViewModel,LassoCanvas,ConfirmToolbar}.kt
│       │       ├── questions/{QuestionsScreen,QuestionDetailScreen}.kt
│       │       ├── practice/{PracticeScreen,PracticeSessionScreen}.kt
│       │       ├── knowledge/{KnowledgeScreen,KnowledgeDetailScreen}.kt
│       │       ├── profile/ProfileScreen.kt
│       │       └── onboarding/OnboardingScreen.kt
│       ├── main/assets/
│       │   ├── ocr_models/README.txt
│       │   ├── knowledge_cards/knowledge_cards.json
│       │   ├── practice_bank/practice_bank.json
│       │   └── templates/*.json
│       └── test/java/com/lizard/errorpicker/*Test.kt   # 21 个单元测试
├── samples/           # 题库/讲解/模板/测试样本说明
├── docs/              # 验收报告、已知限制与后续迭代
└── dist/              # 构建产物 apk 拷贝
```

---

## 3. 环境与编译

### 3.1 环境要求
- JDK 17+（本沙箱：JDK 21，`/usr/local/java`）
- Android SDK：Platform 34 + Build-Tools 34.0.0；Platform-Tools
- Gradle Wrapper 8.9（首次自动下载）

### 3.2 本沙箱（aarch64 / openEuler）构建说明
Google 官方 `build-tools`/`aapt2` 仅提供 x86_64 版，而本机为 aarch64，直接构建会报 `aapt2: cannot execute binary file`。仓库已做如下适配（换到标准 x86_64 开发机时删除即可）：
- `gradle.properties`：`android.aapt2FromMavenOverride=/workspace/.gradle-dist/sdk-tools-aarch64/build-tools/aapt2`（aarch64 静态 aapt2）
- `local.properties`：`sdk.dir=/workspace/.android-sdk`
- 已用 aarch64 版 `aapt2/zipalign/aapt/aidl` 覆盖 `$ANDROID_HOME/build-tools/34.0.0/` 下同名 x86_64 二进制

工具链缓存均放在工程外，避免污染工程目录：`/workspace/.android-sdk`、`/workspace/.gradle-home`、`/workspace/.gradle-dist`。

### 3.3 编译命令
```bash
export JAVA_HOME=/usr/local/java
export ANDROID_HOME=/workspace/.android-sdk
export ANDROID_SDK_ROOT=/workspace/.android-sdk
export GRADLE_USER_HOME=/workspace/.gradle-home
./gradlew assembleDebug
```
产物：
- `app/build/outputs/apk/debug/app-debug.apk`
- 另拷贝一份到 `dist/app-debug.apk`

单元测试：
```bash
./gradlew testDebugUnitTest   # 21 个用例（套索几何/题号解析/边界裁剪/练习匹配）
```

---

## 4. 本地 OCR 模型（ONNX，随 APK 内置）

已接入 **Indra OCR v1.2.0**（Datalab / radianceskills）ONNX 管线，随 APK 内置、100% 离线，运行期不联网：
- 检测 `det.onnx` → 区域裁剪 → 路由 `mathcls.onnx` → 文本 `rec_cjk.onnx`(+`keys.txt`) / 公式 `math_enc.onnx` + `math_dec_init/step.onnx`(→LaTeX) → 排序拼接。
- 模型目录 `app/src/main/assets/ocr_models/`，校验清单 `models.sha256`（加载时校验 SHA256）。
- 张量规格与文件名映射见 `docs/OcrModelSpec.md`；许可与来源见 `MODEL_LICENSES.md`（权重为 AI PUBS **OpenRAIL-M (Modified)**，对外发布/商用前须法务确认，详见第 12 节）。
- 运行时 `com.microsoft.onnxruntime:onnxruntime-android:1.18.0`，`.onnx` 不压缩；默认仅保留 `arm64-v8a`。

**依然诚实降级**：模型缺失/损坏/SHA256 不符/推理异常时，`LocalOcrEngine.isAvailable()` 返回 false，`recognize()` 返回空版面，App 提示“未能识别题目文字”，提供「重试 / 套索圈选 / 手动录入」——不崩溃、不伪造结果。红圈检测不依赖 OCR（OpenCV 独立完成）。可用 `LocalOcrEngine(context, enableOnnx = false)` 关闭 OCR 回滚为空实现。

云端 OCR/LLM 仍仅 `CloudOcrEngine` 预留接口，默认关闭，不纳入离线 MVP。

---

## 5. 导入格式

### 5.1 练习题库（JSON 数组）
字段：`itemId, subject, knowledgePoint, grade, type(CHOICE/FILL_BLANK/CALCULATION/SUBJECTIVE/OTHER), difficulty(BASIC/CONSOLIDATE/IMPROVE), stem, options[], answer, explanation`
- 示例与模板：`samples/practice_bank.json`、`assets/templates/practice_bank_template.json`
- 匹配规则：按错题知识点（+学科）匹配，取 3—5 题，覆盖基础/巩固/提升；无匹配提示“暂无匹配题目，可手动添加或导入”。

### 5.2 讲解卡（JSON 数组）
字段：`cardId, subject, knowledgePoint, title, concept, steps, tips, pitfalls, examples, grade`
- 示例与模板：`samples/knowledge_cards.json`、`assets/templates/knowledge_cards_template.json`

两个 JSON 也可直接替换 `assets/knowledge_cards/`、`assets/practice_bank/` 下同名文件，首次启动自动入库（`SeedData`）。

### 5.3 备份/恢复
“我的 → 导出备份(zip)”打包数据库文件 + 私有目录图片 + 红圈校准数据（`calibration/` 段）；“导入恢复”解压覆盖（会关闭并重建数据库连接；旧备份无校准段时保留现有校准不变）。

---

## 6. 数据模型

`ParentProfile`、`ChildProfile`、`Question`、`QuestionImage`(含 `lassoPolygons: List<LassoPolygon>`)、`KnowledgePoint`、`KnowledgeCard`、`PracticeBankItem`、`PracticeSet`/`PracticeItem`/`Attempt`、`ExplanationFavorite`。

`lassoPolygons` 以 JSON 持久化（`Converters.kt`），结构见下方定义：
```json
{"id":"uuid","type":"freehand|rect|ellipse","points":[[0.12,0.34],...],"bounds":{"left":0.12,"top":0.30,"right":0.90,"bottom":0.55},"action":"replace|add|split"}
```
坐标统一为归一化比例（0—1），兼容不同分辨率。

---

## 7. 核心业务流程

整页照片 → 质量检测（模糊/反光/过暗/倾斜/边缘缺失）→ 整页 OCR/版面分析（文本行/题号/选项/分栏）→ 红圈检测（排除红叉/批改线）→ 红圈—题号关联（支持 `1.`/`1、`/`(1)`/`（1）`/`一、`）→ 题目边界定位（起始=题号行；结束=下一题号/页底/分栏边界取最早）→ 整题裁剪（含题号、题干、选项、公式、图形、上下文）→ 多题按阅读顺序排序、重叠红圈合并去重 → 人工确认（低置信度橙色“请确认”）→ 保存。全链路**不静默入库**。

代码入口：`domain/pipeline/RecognitionPipeline.kt` + `domain/crop/QuestionCropper.kt`。

---

## 8. 套索手动修正（v1.2 验收重点）

- 入口：确认页工具栏「套索」；首次进入显示轻量提示“识别不准？用「套索」自己圈”。
- 模式：**自由曲线**（手指拖动采点、松手自动闭合）/ **矩形** / **椭圆**。套索模式下隐藏其他工具，顶部切换模式，底部“撤销/重做/清除/完成”。
- 绘制时实时半透明高亮，闭合后显示边界（紫线）。
- 完成后弹窗：**裁剪为错题 / 替换当前裁剪 / 补充为新错题 / 取消**。
- 支持撤销、重做、清除、编辑顶点（`LassoProcessor.moveVertex/nearestVertex`）。
- 套索结果可与现有裁剪框叠加，“替换/新增”由用户选择；坐标归一化存储。
- 套索是手动兜底，不替代红圈识别，两者可并存；圈选后仍进入人工确认再保存。
- 错题详情页「套索重新裁剪」可对既有错题再次套索重裁（更新原题，不新增）。

核心类：`domain/crop/LassoProcessor.kt`、`ui/confirm/LassoCanvas.kt`、`ui/confirm/ConfirmToolbar.kt`。

---

## 9. 前端易用性
- 底部四入口：拍照 / 错题 / 练习 / 讲解；首页顶部孩子切换器（头像/姓名/年级），1 次点击切换、数据隔离、记住上次选择。
- 主按钮 ≥48dp、唯一醒目；拍照→确认→保存 ≤3 步。
- 识别中显示“检测红圈 → 识别题号 → 裁剪题目”进度；低置信度橙色“请确认”。
- 空态均带下一步按钮（去拍照/手动添加/导入题库）；识别失败三出口（重试/套索/手动录入）。
- 删除二次确认；首次启动 3 步引导；支持无网络离线使用。

---

## 10. 测试与自测
- 单元测试 28 个（含 OCR `OcrOnnxTest` 7）：`LassoProcessorTest`(11)、`LayoutAnalyzerTest`(4)、`QuestionCropperTest`(4)、`PracticeMatcherTest`(2)，全部通过。
- 构建：`./gradlew assembleDebug` → BUILD SUCCESSFUL。
- 套索自测结论见 `docs/验收报告.md`。

---

## 11. 约束与边界（诚实声明）
- 本地**不自动生成**高质量练习/讲解；练习来自本地题库匹配与手动/导入，讲解来自预置/导入讲解卡。
- 未放置本地 OCR 模型时不提供文字识别，按要求降级为人工确认/套索/手动录入。
- 云端能力仅预留接口，默认关闭，不纳入 MVP 验收。

详见 `docs/已知限制与后续迭代.md`。

---

## 12. 许可、来源与使用限制（重要）

本项目**自身源码**可正常使用；但**内置 OCR 权重模型**有独立的来源与许可约束，直接决定能否对外发布/商用，务必知悉：

- **模型来源**：Indra OCR v1.2.0（Datalab / radianceskills），权重来自 AI PUBS。
- **模型许可**：**OpenRAIL-M (Modified)** —— *允许再分发，但附强制条件*：
  1. **Share-Alike（相同方式共享）**：再分发及其衍生作品须沿用同等许可；
  2. **商业营收限制**：对商业用途与营收存在使用限制（详见 `MODEL_LICENSES.md` 与随包 `assets/ocr_models/MODEL-LICENSE.txt`）；
  3. **署名与随附**：分发时必须随附完整许可证、`NOTICE.txt` 及相应署名。
- **发布前必读**：**对外公开发布 / 商业使用前，必须先完成法务确认**；若无法接受上述条件，**必须替换为可完全自由再分发的模型**，否则不得打包分发。OCR、存储、可选云端接口均可替换。
- **随包许可文件**：`assets/ocr_models/MODEL-LICENSE.txt`（OpenRAIL-M 全文）、`assets/ocr_models/NOTICE.txt`（引擎 Apache-2.0 署名 + 权重来源/许可）；汇总见根目录 `MODEL_LICENSES.md`。
- **红圈/红叉检测模型（新增）**：`assets/models/redcircle_det.onnx`（Ultralytics YOLO11x 自训练权重，ONNX int8 量化，55 MB，SHA256 `dafd046e…effd2`），模型元数据声明 **AGPL-3.0** 许可；对外分发前同样须评估 AGPL-3.0 的开源义务，或替换为可自由分发模型。详见 `MODEL_LICENSES.md` 第 6 节。
- **运行时依赖**：`com.microsoft.onnxruntime:onnxruntime-android:1.18.0`（Apache-2.0）。

### 12.1 其它已知限制
- OCR 仅提供 `arm64-v8a`；x86_64 模拟器需另加 productFlavor。
- **未在真机回归**推理耗时（目标 ≤8s/1080p）与真实中文/公式精度，仅有宿主机同权重冒烟验证；设备端精度/耗时需目标 arm64 真机补测。
- 公式模块存在**上游词表不一致**（`math_dec_step` 652 类 vs `math_meta.tokens` 3815），复杂公式 LaTeX 可能不完整（已如实记录，未篡改模型）。
- OCR 结果仅为候选，仍走既有**低置信度人工确认**，不静默入库；模型缺失/损坏/SHA256 不符时诚实降级为「重试 / 套索 / 手动录入」。
- 本地不自动生成高质量练习/讲解；云端能力仅预留接口、默认关闭。

详见 `MODEL_LICENSES.md`、`docs/OcrAcceptance.md`、`docs/已知限制与后续迭代.md`。


## 高精度 OCR 插件（可选）

可选安装 **PaddleOCR-VL-1.6** 高精度识别插件（`.locrp`，LiteRT-LM 运行时）以提升文字/公式识别精度；**不安装时与基础版完全一致，基础识别始终离线可用**。

- 下载（Release v1.5.2）：
  - APK（GitCode）：`https://gitcode.com/TaffyDong/lizard-errorpicker/releases/download/v1.5.2/app-release.apk`（约 163 MB，sha256 `6c6b1157afcad49ad092f7950940260d17f834f8dbc09eb89db3d7d8ad8a3a5a`）
  - APK（GitHub 镜像）：`https://github.com/TaffyDong/lizard-errorpicker/releases/download/v1.5.2/app-release.apk`
  - 插件包：`https://gitcode.com/TaffyDong/lizard-errorpicker/releases/download/v1.4.4/lizard-ocr-paddleocr-vl-1.6-1.0.0.locrp`（约 1.04 GB，sha256 `7c8a4c6d6d6b81eeade5f51b8cfd289dbd2fc93fcfe439d6c4f1a300e019a5d8`；插件包自 v1.4.4 起未变更，v1.5.2 可直接导入使用）
- 导入 3 步：下载 `.locrp` → App「我的/设置」→「高精度 OCR 插件」→「导入插件」→ 确认导入。
- 许可：模型为 **Apache-2.0**；格式与打包说明见 `docs/OCR_PLUGIN.md`。

> **导入提示**
> - **导入完成后源文件可以删除**：导入时 App 会把模型解包到自身私有目录 `filesDir/ocr_plugin/model.litertlm`，之后不再读取你下载的那份 `.locrp`；界面提示「已导入并启用」后即可删除下载目录里的源包。**导入进行中不要删**（进度条期间仍在读源文件）。
> - 删掉源包后，如需重装或更新插件需重新下载（约 1.04 GB）；App 内「高精度 OCR 插件 → 删除」删的是 App 私有副本。
> - **磁盘空间**：导入瞬间临时文件与解包模型同时存在，峰值约需 3 GB 可用空间（App 内空间校验为 `modelSize × 1.2 ≈ 1.25 GB`，偏乐观），建议剩 3 GB 以上再导入。

## v1.5 新能力（本轮，离线核心不回归）

- **内置 ONNX 红圈/红叉主检测**：`assets/models/redcircle_det.onnx`（YOLO11x int8 量化，55 MB，随包内置；运行时校验 SHA256，缺失/不匹配自动回退 OpenCV；详见 `docs/REDCIRCLE_CALIBRATION.md`）。
- **个人本地校准（可选）**：设置页「红圈/红叉个人校准」，本机样本训练轻量 MLP（未达阈值不影响主检测），支持导出/导入 `redcircle_calib_v1.zip` 与重置。
- **OCR 数学公式显示**：`$...$` / `$$...$$` 用 Markwon + JLaTeXMath **离线**渲染，详情页题干已接入，失败回退原文。
- **OCR 字符白名单**：输出仅保留中英文/数字/数学符号/希腊字母/LaTeX 命令字符，过滤假名/谚文/西里尔；不改变存储与备份结构。
- **OpenAI 兼容云端增强（默认关闭）**：设置页可配置 Base URL / API Key，**模型从服务端 `GET /models` 自动拉取后下拉选择**（无需手填模型名）；红圈与 OCR 可选增强，超时/401/非 JSON/`response_format` 400 均回退本地，API Key 不明文打印。详见 `docs/CLOUD_ENHANCEMENT.md`。
