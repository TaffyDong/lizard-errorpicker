package com.lizard.errorpicker.data.db

import androidx.room.TypeConverter
import com.lizard.errorpicker.data.model.Difficulty
import com.lizard.errorpicker.data.model.LassoAction
import com.lizard.errorpicker.data.model.LassoPolygon
import com.lizard.errorpicker.data.model.LassoType
import com.lizard.errorpicker.data.model.MasteryStatus
import com.lizard.errorpicker.data.model.NormPoint
import com.lizard.errorpicker.data.model.NormRect
import com.lizard.errorpicker.data.model.QuestionType
import org.json.JSONArray
import org.json.JSONObject

/** Room 类型转换器：枚举存字符串，套索多边形存 JSON（对应 TASK.md 第 7 节结构） */
class Converters {

    @TypeConverter fun masteryToString(v: MasteryStatus?): String? = v?.name
    @TypeConverter fun stringToMastery(v: String?): MasteryStatus? =
        v?.let { runCatching { MasteryStatus.valueOf(it) }.getOrDefault(MasteryStatus.PENDING_REVIEW) }

    @TypeConverter fun difficultyToString(v: Difficulty?): String? = v?.name
    @TypeConverter fun stringToDifficulty(v: String?): Difficulty? =
        v?.let { runCatching { Difficulty.valueOf(it) }.getOrDefault(Difficulty.BASIC) }

    @TypeConverter fun questionTypeToString(v: QuestionType?): String? = v?.name
    @TypeConverter fun stringToQuestionType(v: String?): QuestionType? =
        v?.let { runCatching { QuestionType.valueOf(it) }.getOrDefault(QuestionType.OTHER) }

    @TypeConverter fun lassoTypeToString(v: LassoType?): String? = v?.name
    @TypeConverter fun stringToLassoType(v: String?): LassoType? =
        v?.let { runCatching { LassoType.valueOf(it) }.getOrDefault(LassoType.FREEHAND) }

    @TypeConverter fun lassoActionToString(v: LassoAction?): String? = v?.name
    @TypeConverter fun stringToLassoAction(v: String?): LassoAction? =
        v?.let { runCatching { LassoAction.valueOf(it) }.getOrDefault(LassoAction.REPLACE) }

    @TypeConverter
    fun lassoListToJson(list: List<LassoPolygon>?): String {
        if (list.isNullOrEmpty()) return "[]"
        val arr = JSONArray()
        list.forEach { p ->
            val o = JSONObject()
            o.put("id", p.id)
            o.put("type", p.type.name.lowercase())
            val pts = JSONArray()
            p.points.forEach { pt ->
                pts.put(JSONArray().put(pt.x.toDouble()).put(pt.y.toDouble()))
            }
            o.put("points", pts)
            o.put(
                "bounds",
                JSONObject()
                    .put("left", p.bounds.left.toDouble())
                    .put("top", p.bounds.top.toDouble())
                    .put("right", p.bounds.right.toDouble())
                    .put("bottom", p.bounds.bottom.toDouble())
            )
            o.put("action", p.action.name.lowercase())
            arr.put(o)
        }
        return arr.toString()
    }

    @TypeConverter
    fun jsonToLassoList(json: String?): List<LassoPolygon> {
        if (json.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(json)
            val result = mutableListOf<LassoPolygon>()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val type = runCatching {
                    LassoType.valueOf(o.optString("type", "freehand").uppercase())
                }.getOrDefault(LassoType.FREEHAND)
                val action = runCatching {
                    LassoAction.valueOf(o.optString("action", "replace").uppercase())
                }.getOrDefault(LassoAction.REPLACE)
                val ptsArr = o.optJSONArray("points") ?: JSONArray()
                val pts = mutableListOf<NormPoint>()
                for (j in 0 until ptsArr.length()) {
                    val pair = ptsArr.getJSONArray(j)
                    pts.add(NormPoint(pair.getDouble(0).toFloat(), pair.getDouble(1).toFloat()))
                }
                val b = o.optJSONObject("bounds")
                val bounds = if (b != null) NormRect(
                    b.optDouble("left", 0.0).toFloat(),
                    b.optDouble("top", 0.0).toFloat(),
                    b.optDouble("right", 1.0).toFloat(),
                    b.optDouble("bottom", 1.0).toFloat()
                ) else boundsOf(pts)
                result.add(LassoPolygon(o.optString("id"), type, pts, bounds, action))
            }
            result
        }.getOrDefault(emptyList())
    }

    private fun boundsOf(pts: List<NormPoint>): NormRect {
        if (pts.isEmpty()) return NormRect(0f, 0f, 1f, 1f)
        return NormRect(
            pts.minOf { it.x }, pts.minOf { it.y },
            pts.maxOf { it.x }, pts.maxOf { it.y }
        )
    }
}
