# 样本与测试说明

本目录提供可直接导入的题库/讲解卡样本、导入模板，以及测试建议。

## 文件
- `knowledge_cards.json`：讲解卡样本（数学/语文/英语共 6 张）。
- `practice_bank.json`：题库样本（覆盖上述知识点，含选择/填空/计算/主观题、三档难度）。
- `practice_bank_template.json` / `knowledge_cards_template.json`：导入模板（含字段注释）。
- `ocr_layout_sample.json`：版面/题号锚点样例（用于理解识别流水线期望的 OCR 行结构，非模型）。

## 导入方式
- 直接把 `practice_bank.json` 覆盖到 `app/src/main/assets/practice_bank/practice_bank.json`；
  把 `knowledge_cards.json` 覆盖到 `app/src/main/assets/knowledge_cards/knowledge_cards.json`；
  首次启动会由 `SeedData` 自动入库。
- 字段含义见模板与 README「导入格式」。

## 建议的测试样本集（真机/模拟器）
请准备覆盖以下情形的整页试卷照片，用于标定红圈召回/误检与整题裁剪完整率：
1. 单栏 vs 双栏版面；
2. 题号样式 `1.` `1、` `(1)` `（1）` `一、`；
3. 题号前画红圈 / 题号上画圈 / 一题多圈 / 相邻题圈重叠；
4. 存在红叉、红笔批改线、红色印刷字等干扰；
5. 含公式、图形、表格的题目；
6. 模糊、反光、过暗、倾斜、边缘缺失等质量异常；
7. 跨栏题目、页底最后一题。

## 代码内已覆盖的自动化用例（`./gradlew testDebugUnitTest`）
- 套索几何：外接矩形/面积/点内判定/矩形椭圆生成/归一化往返/顶点编辑/简化/缩放适配（11）。
- 题号解析与分栏：`1.` `1、` `(1)` `（1）` `一、` 解析、单双栏判定（4）。
- 题目边界与红圈合并：单圈关联整题、双圈阅读顺序、无题号返回空、重叠圈合并（4）。
- 练习匹配：空返回空、3—5 题且难度多样（2）。
