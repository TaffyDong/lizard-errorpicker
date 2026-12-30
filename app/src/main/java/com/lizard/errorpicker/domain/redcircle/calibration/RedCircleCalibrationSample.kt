package com.lizard.errorpicker.domain.redcircle.calibration

/** 校准样本标签：0=negative, 1=circle, 2=cross */
object CalibrationLabel {
    const val NEGATIVE = 0
    const val CIRCLE = 1
    const val CROSS = 2
    val LABELS = listOf("negative", "circle", "cross")
}

/** 一条个人校准样本（crop 图存本地，index 里只记路径与标签） */
data class RedCircleCalibrationSample(
    val id: String,
    val label: Int,
    val cropPath: String,
    val createdAt: Long = System.currentTimeMillis()
)

data class CalibrationSampleCounts(val circle: Int, val cross: Int, val negative: Int) {
    val enabled: Boolean get() = circle >= ENABLE_CIRCLE && cross >= ENABLE_CROSS && negative >= ENABLE_NEGATIVE
    companion object {
        const val ENABLE_CIRCLE = 5
        const val ENABLE_CROSS = 5
        const val ENABLE_NEGATIVE = 10
    }
}
