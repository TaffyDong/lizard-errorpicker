package com.lizard.errorpicker.domain.redcircle.calibration

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import org.json.JSONObject
import java.io.File
import java.util.UUID

/**
 * 校准数据本地存储：
 * filesDir/redcircle_calib/{samples/{index.jsonl,crops/<id>.png}, model.json, meta.json}
 * 写入临时文件 + rename 原子替换，损坏安全。
 */
class RedCircleCalibrationStore(private val context: Context) {

    fun dir(): File = File(context.filesDir, "redcircle_calib").apply { mkdirs() }
    fun samplesDir(): File = File(dir(), "samples").apply { mkdirs() }
    fun cropsDir(): File = File(samplesDir(), "crops").apply { mkdirs() }
    fun indexFile(): File = File(samplesDir(), "index.jsonl")
    fun modelFile(): File = File(dir(), "model.json")
    fun metaFile(): File = File(dir(), "meta.json")

    fun loadSamples(): List<RedCircleCalibrationSample> {
        val f = indexFile()
        if (!f.exists()) return emptyList()
        return runCatching {
            f.readLines().mapNotNull { line ->
                if (line.isBlank()) null else runCatching {
                    val o = JSONObject(line)
                    RedCircleCalibrationSample(
                        id = o.getString("id"),
                        label = o.getInt("label"),
                        cropPath = o.getString("cropPath"),
                        createdAt = o.optLong("createdAt")
                    )
                }.getOrNull()
            }
        }.getOrDefault(emptyList())
    }

    fun counts(): CalibrationSampleCounts {
        val s = loadSamples()
        return CalibrationSampleCounts(
            circle = s.count { it.label == CalibrationLabel.CIRCLE },
            cross = s.count { it.label == CalibrationLabel.CROSS },
            negative = s.count { it.label == CalibrationLabel.NEGATIVE }
        )
    }

    /** 保存一个 crop 样本（PNG）。 */
    fun addCropSample(bitmap: Bitmap, label: Int): RedCircleCalibrationSample? {
        val id = UUID.randomUUID().toString()
        val file = File(cropsDir(), "$id.png")
        return runCatching {
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            val sample = RedCircleCalibrationSample(id, label, file.absolutePath)
            indexFile().appendText(JSONObject().apply {
                put("id", sample.id); put("label", sample.label)
                put("cropPath", sample.cropPath); put("createdAt", sample.createdAt)
            }.toString() + "\n")
            sample
        }.getOrNull()
    }

    fun loadCrop(sample: RedCircleCalibrationSample): Bitmap? =
        runCatching { BitmapFactory.decodeFile(sample.cropPath) }.getOrNull()

    fun deleteSample(id: String) {
        val samples = loadSamples()
        val target = samples.firstOrNull { it.id == id }
        runCatching { target?.let { File(it.cropPath).delete() } }
        writeIndex(samples.filterNot { it.id == id })
    }

    private fun writeIndex(samples: List<RedCircleCalibrationSample>) {
        val tmp = File(samplesDir(), "index.jsonl.tmp")
        tmp.writeText(samples.joinToString("") { s ->
            JSONObject().apply {
                put("id", s.id); put("label", s.label); put("cropPath", s.cropPath); put("createdAt", s.createdAt)
            }.toString() + "\n"
        })
        val dst = indexFile()
        if (dst.exists()) dst.delete()
        if (!tmp.renameTo(dst)) { tmp.copyTo(dst, overwrite = true); tmp.delete() }
    }

    fun saveModel(model: RedCircleLocalModel) {
        val tmp = File(dir(), "model.json.tmp")
        tmp.writeText(model.toJson())
        val dst = modelFile()
        if (dst.exists()) dst.delete()
        if (!tmp.renameTo(dst)) { tmp.copyTo(dst, overwrite = true); tmp.delete() }
    }

    /** 记录最后训练时间（meta.json 原子写，失败不影响训练结果） */
    fun saveLastTrainAt(ts: Long) {
        runCatching {
            val tmp = File(dir(), "meta.json.tmp")
            tmp.writeText(JSONObject().put("lastTrainAt", ts).toString())
            val dst = metaFile()
            if (dst.exists()) dst.delete()
            if (!tmp.renameTo(dst)) { tmp.copyTo(dst, overwrite = true); tmp.delete() }
        }
    }

    fun lastTrainAt(): Long = runCatching {
        val f = metaFile()
        if (!f.exists()) 0L else JSONObject(f.readText()).optLong("lastTrainAt", 0L)
    }.getOrDefault(0L)

    fun loadModel(): RedCircleLocalModel? {
        val m = RedCircleLocalModel.fromJson(runCatching { modelFile().readText() }.getOrNull())
        return if (m != null && m.featureVersion == RedCircleFeatureExtractor.FEATURE_VERSION) m else null
    }

    fun reset() { dir().deleteRecursively() }
}
