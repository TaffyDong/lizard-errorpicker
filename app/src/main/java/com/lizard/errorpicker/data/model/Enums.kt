package com.lizard.errorpicker.data.model

/** 掌握状态：待复习 / 需强化 / 已掌握 */
enum class MasteryStatus {
    PENDING_REVIEW, NEED_STRENGTHEN, MASTERED;

    fun label(): String = when (this) {
        PENDING_REVIEW -> "待复习"
        NEED_STRENGTHEN -> "需强化"
        MASTERED -> "已掌握"
    }
}

/** 练习难度：基础 / 巩固 / 提升 */
enum class Difficulty {
    BASIC, CONSOLIDATE, IMPROVE;

    fun label(): String = when (this) {
        BASIC -> "基础"
        CONSOLIDATE -> "巩固"
        IMPROVE -> "提升"
    }
}

/** 题型 */
enum class QuestionType {
    CHOICE, FILL_BLANK, CALCULATION, SUBJECTIVE, OTHER;

    fun label(): String = when (this) {
        CHOICE -> "选择题"
        FILL_BLANK -> "填空题"
        CALCULATION -> "计算题"
        SUBJECTIVE -> "主观题"
        OTHER -> "其他"
    }

    /** 客观题可自动批改 */
    fun isObjective(): Boolean = this == CHOICE || this == FILL_BLANK || this == CALCULATION
}

/** 套索类型：自由曲线 / 矩形 / 椭圆 */
enum class LassoType { FREEHAND, RECT, ELLIPSE }

/** 套索结果动作：替换当前裁剪 / 补充为新错题 / 拆分 */
enum class LassoAction { REPLACE, ADD, SPLIT }
