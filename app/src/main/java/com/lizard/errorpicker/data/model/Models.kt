package com.lizard.errorpicker.data.model

/** 归一化坐标点，x/y 取值范围 0—1，兼容不同分辨率 */
data class NormPoint(val x: Float, val y: Float)

/** 归一化外接矩形，均为 0—1 比例 */
data class NormRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
) {
    val width: Float get() = (right - left).coerceAtLeast(0f)
    val height: Float get() = (bottom - top).coerceAtLeast(0f)
    val area: Float get() = width * height
}

/**
 * 套索多边形（对应 TASK.md 第 7 节 lassoPolygons 结构）。
 * id: uuid；type: freehand/rect/ellipse；points: 归一化顶点；bounds: 外接矩形；action: replace/add/split
 */
data class LassoPolygon(
    val id: String,
    val type: LassoType,
    val points: List<NormPoint>,
    val bounds: NormRect,
    val action: LassoAction
)

/** 红圈/红圈候选，坐标均为归一化比例。isCross=true 表示红叉（X）候选 */
data class RedCircleCandidate(
    val centerX: Float,
    val centerY: Float,
    val radiusX: Float,
    val radiusY: Float,
    val confidence: Float,
    val circularity: Float,
    val isCross: Boolean = false
)

/** 页面质量检测结果 */
data class QualityReport(
    val blurry: Boolean = false,
    val glare: Boolean = false,
    val tooDark: Boolean = false,
    val skewed: Boolean = false,
    val edgeMissing: Boolean = false,
    val skewDegrees: Float = 0f,
    val brightness: Float = 0f,
    val sharpness: Float = 0f
) {
    val hasProblem: Boolean
        get() = blurry || glare || tooDark || skewed || edgeMissing

    fun problems(): List<String> = buildList {
        if (blurry) add("照片有点糊，建议重拍")
        if (glare) add("有反光，换个角度")
        if (tooDark) add("光线太暗，请补光")
        if (skewed) add("画面倾斜，请摆正")
        if (edgeMissing) add("试卷边缘缺失，请拍全")
    }
}

/** OCR 文本行（版面分析基础单元），坐标归一化 */
data class OcrTextLine(
    val text: String,
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    val confidence: Float = 1f,
    val latex: String? = null,
    val isFormula: Boolean = false
) {
    val centerY: Float get() = (top + bottom) / 2f
    val centerX: Float get() = (left + right) / 2f
}

/** 版面分析结果 */
data class LayoutResult(
    val lines: List<OcrTextLine>,
    val columnCount: Int = 1,
    val columnBoundaries: List<Float> = emptyList()
)

/** 题号锚点 */
data class QuestionNumber(
    val raw: String,
    val number: String,
    val lineIndex: Int,
    val top: Float
)

/** 裁剪结果 */
data class CropResult(
    val numberText: String,
    val stem: String,
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    val confidence: Float,
    val ocrText: String
)
