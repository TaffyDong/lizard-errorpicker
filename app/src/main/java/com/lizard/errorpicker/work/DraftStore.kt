package com.lizard.errorpicker.work

import android.content.Context
import com.lizard.errorpicker.data.model.NormRect
import com.lizard.errorpicker.data.model.RedCircleCandidate
import com.lizard.errorpicker.domain.pipeline.DraftQuestion
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** 识别草稿（可跨进程保留，用于失败保留 / 后台任务结果回传） */
data class DraftBundle(
    val draftId: String,
    val childId: String,
    val subject: String,
    val imagePath: String,
    val message: String,
    val qualityProblems: List<String>,
    val circleCount: Int,
    val drafts: List<DraftQuestion>
)

/** 基于文件的草稿存储：识别失败也保留原图与草稿，页面切换不丢失 */
object DraftStore {

    private fun dir(context: Context): File = File(context.filesDir, "drafts").apply { mkdirs() }

    fun save(context: Context, bundle: DraftBundle) {
        val o = JSONObject()
        o.put("draftId", bundle.draftId)
        o.put("childId", bundle.childId)
        o.put("subject", bundle.subject)
        o.put("imagePath", bundle.imagePath)
        o.put("message", bundle.message)
        o.put("circleCount", bundle.circleCount)
        o.put("qualityProblems", JSONArray(bundle.qualityProblems))
        val arr = JSONArray()
        bundle.drafts.forEach { d ->
            val jo = JSONObject()
            jo.put("numberText", d.numberText)
            jo.put("stem", d.stem)
            jo.put("confidence", d.confidence.toDouble())
            jo.put("lowConfidence", d.lowConfidence)
            jo.put(
                "crop",
                JSONObject()
                    .put("left", d.crop.left.toDouble()).put("top", d.crop.top.toDouble())
                    .put("right", d.crop.right.toDouble()).put("bottom", d.crop.bottom.toDouble())
            )
            val cs = JSONArray()
            d.redCircles.forEach { c ->
                cs.put(
                    JSONObject()
                        .put("cx", c.centerX.toDouble()).put("cy", c.centerY.toDouble())
                        .put("rx", c.radiusX.toDouble()).put("ry", c.radiusY.toDouble())
                        .put("conf", c.confidence.toDouble())
                        .put("cross", c.isCross)
                )
            }
            jo.put("circles", cs)
            arr.put(jo)
        }
        o.put("drafts", arr)
        File(dir(context), "${bundle.draftId}.json").writeText(o.toString())
    }

    fun load(context: Context, draftId: String): DraftBundle? = runCatching {
        val f = File(dir(context), "$draftId.json")
        if (!f.exists()) return null
        val o = JSONObject(f.readText())
        val arr = o.optJSONArray("drafts") ?: JSONArray()
        val drafts = (0 until arr.length()).map { i ->
            val jo = arr.getJSONObject(i)
            val crop = jo.getJSONObject("crop")
            val cs = jo.optJSONArray("circles") ?: JSONArray()
            val circles = (0 until cs.length()).map { k ->
                val c = cs.getJSONObject(k)
                RedCircleCandidate(
                    c.optDouble("cx", 0.0).toFloat(),
                    c.optDouble("cy", 0.0).toFloat(),
                    c.optDouble("rx", 0.0).toFloat(),
                    c.optDouble("ry", 0.0).toFloat(),
                    c.optDouble("conf", 0.5).toFloat(),
                    0f,
                    c.optBoolean("cross", false)
                )
            }
            DraftQuestion(
                numberText = jo.optString("numberText"),
                stem = jo.optString("stem"),
                crop = NormRect(
                    crop.optDouble("left", 0.0).toFloat(),
                    crop.optDouble("top", 0.0).toFloat(),
                    crop.optDouble("right", 1.0).toFloat(),
                    crop.optDouble("bottom", 1.0).toFloat()
                ),
                confidence = jo.optDouble("confidence", 0.5).toFloat(),
                lowConfidence = jo.optBoolean("lowConfidence", true),
                redCircles = circles
            )
        }
        val qp = o.optJSONArray("qualityProblems")?.let { a ->
            (0 until a.length()).map { a.optString(it) }
        } ?: emptyList()
        DraftBundle(
            draftId = o.optString("draftId"),
            childId = o.optString("childId"),
            subject = o.optString("subject"),
            imagePath = o.optString("imagePath"),
            message = o.optString("message"),
            qualityProblems = qp,
            circleCount = o.optInt("circleCount"),
            drafts = drafts
        )
    }.getOrNull()

    fun delete(context: Context, draftId: String) {
        File(dir(context), "$draftId.json").delete()
    }
}
