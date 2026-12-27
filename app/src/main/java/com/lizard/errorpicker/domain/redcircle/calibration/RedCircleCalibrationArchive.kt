package com.lizard.errorpicker.domain.redcircle.calibration

import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * 校准包 redcircle_calib_v1.zip 导出/导入（纯 JVM，可测）：
 *  - manifest.json(schemaVersion/appVersion/createdAt/featureVersion/sampleCounts/modelSha256/samplesSha256)
 *  - model.json、samples/index.jsonl、samples/crops/<id>.png
 *  - 导入：临时目录解压 → 校验结构/schema/featureVersion/SHA → 原子替换；失败保留旧数据。
 */
object RedCircleCalibrationArchive {

    const val SCHEMA_VERSION = 1

    sealed class ImportResult {
        object Ok : ImportResult()
        data class Error(val reason: String) : ImportResult()
    }

    fun sha256(file: File): String {
        if (!file.exists()) return ""
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { ins ->
            val buf = ByteArray(1 shl 16)
            while (true) { val n = ins.read(buf); if (n < 0) break; md.update(buf, 0, n) }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    fun export(calibDir: File, outZip: File, appVersion: String = "", now: Long = System.currentTimeMillis()): Boolean {
        if (!calibDir.isDirectory) return false
        val model = File(calibDir, "model.json")
        val index = File(calibDir, "samples/index.jsonl")
        val cropsDir = File(calibDir, "samples/crops")
        val samples = runCatching {
            if (!index.exists()) emptyList() else index.readLines().mapNotNull { l ->
                if (l.isBlank()) null else runCatching {
                    val o = JSONObject(l); o.getInt("label")
                }.getOrNull()
            }
        }.getOrDefault(emptyList())
        val counts = JSONObject()
            .put("circle", samples.count { it == CalibrationLabel.CIRCLE })
            .put("cross", samples.count { it == CalibrationLabel.CROSS })
            .put("negative", samples.count { it == CalibrationLabel.NEGATIVE })
        val manifest = JSONObject()
            .put("schemaVersion", SCHEMA_VERSION)
            .put("appVersion", appVersion)
            .put("createdAt", now)
            .put("featureVersion", RedCircleFeatureExtractor.FEATURE_VERSION)
            .put("sampleCounts", counts)
            .put("modelSha256", sha256(model))
            .put("samplesSha256", sha256(index))

        outZip.parentFile?.mkdirs()
        return runCatching {
            ZipOutputStream(outZip.outputStream().buffered()).use { zos ->
                zos.putNextEntry(ZipEntry("manifest.json")); zos.write(manifest.toString().toByteArray(Charsets.UTF_8)); zos.closeEntry()
                if (model.exists()) { zos.putNextEntry(ZipEntry("model.json")); zos.write(model.readBytes()); zos.closeEntry() }
                if (index.exists()) { zos.putNextEntry(ZipEntry("samples/index.jsonl")); zos.write(index.readBytes()); zos.closeEntry() }
                if (cropsDir.isDirectory) cropsDir.listFiles()?.forEach { f ->
                    if (f.isFile) { zos.putNextEntry(ZipEntry("samples/crops/${f.name}")); zos.write(f.readBytes()); zos.closeEntry() }
                }
            }
            true
        }.getOrDefault(false)
    }

    fun import(zip: File, calibDir: File): ImportResult {
        if (!zip.exists()) return ImportResult.Error("校准包不存在")
        val parent = calibDir.parentFile ?: return ImportResult.Error("目录非法")
        val temp = File(parent, "${calibDir.name}.tmp_${System.currentTimeMillis()}")
        return try {
            temp.mkdirs()
            unzip(zip, temp) ?: return ImportResult.Error("压缩包损坏")
            val manifestFile = File(temp, "manifest.json")
            if (!manifestFile.exists()) return ImportResult.Error("缺少 manifest.json")
            val manifest = runCatching { JSONObject(manifestFile.readText()) }.getOrNull()
                ?: return ImportResult.Error("manifest 非法")
            if (manifest.optInt("schemaVersion", -1) != SCHEMA_VERSION) return ImportResult.Error("schemaVersion 不匹配")
            if (manifest.optInt("featureVersion", -1) != RedCircleFeatureExtractor.FEATURE_VERSION) return ImportResult.Error("featureVersion 不匹配")
            val model = File(temp, "model.json")
            if (!model.exists()) return ImportResult.Error("缺少 model.json")
            if (!RedCircleLocalModel.fromJson(model.readText()).let { it != null && it.featureVersion == RedCircleFeatureExtractor.FEATURE_VERSION })
                return ImportResult.Error("模型文件非法")
            val expModelSha = manifest.optString("modelSha256", "")
            if (expModelSha.isNotBlank() && !sha256(model).equals(expModelSha, true)) return ImportResult.Error("模型 SHA256 不匹配")
            val index = File(temp, "samples/index.jsonl")
            if (!index.exists()) return ImportResult.Error("缺少样本索引")
            val expSampleSha = manifest.optString("samplesSha256", "")
            if (expSampleSha.isNotBlank() && !sha256(index).equals(expSampleSha, true)) return ImportResult.Error("样本 SHA256 不匹配")
            // 标签合法性
            for (line in index.readLines()) {
                if (line.isBlank()) continue
                val o = runCatching { JSONObject(line) }.getOrNull() ?: return ImportResult.Error("样本索引非法")
                if (o.optInt("label", -1) !in 0..2) return ImportResult.Error("样本标签非法")
            }
            // 原子替换：备份旧目录 → 替换 → 删除备份
            val backup = File(parent, "${calibDir.name}.bak_${System.currentTimeMillis()}")
            if (calibDir.exists()) {
                if (!calibDir.renameTo(backup)) return ImportResult.Error("无法备份旧数据")
            }
            if (!temp.renameTo(calibDir)) {
                // 回滚
                if (backup.exists()) backup.renameTo(calibDir)
                return ImportResult.Error("替换失败，已保留旧数据")
            }
            backup.deleteRecursively()
            ImportResult.Ok
        } catch (t: Throwable) {
            ImportResult.Error("导入失败：${t.message}")
        } finally {
            if (temp.exists()) temp.deleteRecursively()
        }
    }

    private fun unzip(zip: File, dest: File): Unit? = runCatching {
        ZipInputStream(zip.inputStream().buffered()).use { zis ->
            var e = zis.nextEntry
            while (e != null) {
                val target = File(dest, e.name)
                if (!target.canonicalPath.startsWith(dest.canonicalPath)) error("非法路径")
                if (e.isDirectory) target.mkdirs()
                else { target.parentFile?.mkdirs(); target.outputStream().use { zis.copyTo(it) } }
                zis.closeEntry(); e = zis.nextEntry
            }
        }
    }.getOrNull()
}
