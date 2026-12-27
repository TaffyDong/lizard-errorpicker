package com.lizard.errorpicker

import com.lizard.errorpicker.data.model.NormRect
import com.lizard.errorpicker.data.model.RedCircleCandidate
import com.lizard.errorpicker.domain.redcircle.calibration.CalibrationSampleCounts
import com.lizard.errorpicker.domain.redcircle.calibration.RedCircleCalibrationArchive
import com.lizard.errorpicker.domain.redcircle.calibration.RedCircleCalibrationPolicy
import com.lizard.errorpicker.domain.redcircle.calibration.RedCircleLocalModel
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class RedCircleCalibrationFlowTest {

    private fun rect(l: Float, t: Float, r: Float, b: Float) = NormRect(l, t, r, b)

    @Test
    fun iou_and_negativeGeneration() {
        val userBox = rect(0.1f, 0.1f, 0.3f, 0.3f)
        val overlap = rect(0.12f, 0.12f, 0.3f, 0.3f)
        val disjoint = rect(0.6f, 0.6f, 0.8f, 0.8f)
        assertTrue(RedCircleCalibrationPolicy.iou(userBox, userBox) > 0.99f)
        val negIdx = RedCircleCalibrationPolicy.negativeCandidateIndices(
            candidates = listOf(overlap, disjoint), userBoxes = listOf(userBox), iouThreshold = 0.3f
        )
        assertEquals(listOf(1), negIdx) // overlap 与用户框同目标→排除，disjoint 为负样本
    }

    @Test
    fun dedupe_removesHighlyOverlapping() {
        val a = rect(0.1f, 0.1f, 0.3f, 0.3f)
        val b = rect(0.11f, 0.11f, 0.31f, 0.31f)
        val c = rect(0.6f, 0.6f, 0.8f, 0.8f)
        val kept = RedCircleCalibrationPolicy.dedupe(listOf(a, b, c), 0.4f)
        assertEquals(listOf(0, 2), kept)
    }

    @Test
    fun fuse_filtersNegativeKeepsStrongLocal() {
        val c1 = RedCircleCandidate(0.2f, 0.2f, 0.05f, 0.05f, 0.4f, 0f, false)
        val c2 = RedCircleCandidate(0.5f, 0.5f, 0.05f, 0.05f, 0.95f, 0f, false)
        val c3 = RedCircleCandidate(0.7f, 0.7f, 0.05f, 0.05f, 0.6f, 0f, false)
        val probs = listOf(
            floatArrayOf(0.9f, 0.05f, 0.05f), // negative → 过滤（本地低分）
            floatArrayOf(0.9f, 0.05f, 0.05f), // negative 但本地强 → 保留
            floatArrayOf(0.05f, 0.1f, 0.85f)  // cross → 保留并标 cross
        )
        val out = RedCircleCalibrationPolicy.fuse(listOf(c1, c2, c3), probs)
        assertEquals(2, out.size)
        assertTrue(out.any { it.confidence >= 0.95f })
        assertTrue(out.any { it.isCross })
    }

    @Test
    fun archive_exportImport_roundTrip() {
        val root = createTempDir("calib_root")
        val calib = File(root, "redcircle_calib").apply { mkdirs() }
        File(calib, "samples/crops").mkdirs()
        val model = File(calib, "model.json")
        model.writeText(modelJson())
        val index = File(calib, "samples/index.jsonl")
        index.writeText(JSONObject().put("id", "s1").put("label", 1).put("cropPath", "x").toString() + "\n")
        val zip = File(root, "out.zip")
        assertTrue(RedCircleCalibrationArchive.export(calib, zip))

        val dest = File(root, "restored").resolve("redcircle_calib")
        val res = RedCircleCalibrationArchive.import(zip, dest)
        assertTrue(res is RedCircleCalibrationArchive.ImportResult.Ok)
        assertTrue(File(dest, "model.json").exists())
        assertTrue(File(dest, "samples/index.jsonl").exists())
        root.deleteRecursively()
    }

    @Test
    fun archive_versionMismatch_preservesOldData() {
        val root = createTempDir("calib_root2")
        val calib = File(root, "redcircle_calib").apply { mkdirs() }
        File(calib, "samples/crops").mkdirs()
        File(calib, "model.json").writeText(modelJson())
        File(calib, "samples/index.jsonl").writeText(JSONObject().put("id", "old").put("label", 1).put("cropPath", "x").toString() + "\n")
        val zip = File(root, "out.zip")
        assertTrue(RedCircleCalibrationArchive.export(calib, zip))

        // 篡改 zip 中 manifest schemaVersion（重新打包一个坏包）
        val badDir = File(root, "bad").apply { mkdirs() }
        RedCircleCalibrationArchive.import(zip, badDir) // 便于读取内容
        // 直接构造坏包：解压 out.zip 改 manifest 重新压缩
        val badZip = File(root, "bad.zip")
        val tmp = File(root, "tmp").apply { mkdirs() }
        java.util.zip.ZipInputStream(zip.inputStream()).use { zis ->
            var e = zis.nextEntry
            while (e != null) {
                val f = File(tmp, e.name); f.parentFile?.mkdirs()
                if (!e.isDirectory) f.outputStream().use { zis.copyTo(it) }
                zis.closeEntry(); e = zis.nextEntry
            }
        }
        File(tmp, "manifest.json").writeText(JSONObject().put("schemaVersion", 999).put("featureVersion", 1).toString())
        java.util.zip.ZipOutputStream(badZip.outputStream()).use { zos ->
            tmp.walkTopDown().filter { it.isFile }.forEach { f ->
                zos.putNextEntry(java.util.zip.ZipEntry(f.relativeTo(tmp).path)); zos.write(f.readBytes()); zos.closeEntry()
            }
        }
        val oldIndexBefore = File(calib, "samples/index.jsonl").readText()
        val res = RedCircleCalibrationArchive.import(badZip, calib)
        assertTrue(res is RedCircleCalibrationArchive.ImportResult.Error)
        // 旧数据保留
        assertEquals(oldIndexBefore, File(calib, "samples/index.jsonl").readText())
        assertFalse(File(calib, "model.json").length() == 0L)
        root.deleteRecursively()
    }


    private fun newCalibDir(root: File): File {
        val calib = File(root, "redcircle_calib").apply { mkdirs() }
        File(calib, "samples/crops").mkdirs()
        File(calib, "model.json").writeText(modelJson())
        File(calib, "samples/index.jsonl").writeText(
            JSONObject().put("id", "s1").put("label", 1).put("cropPath", "x").toString() + "\n"
        )
        return calib
    }

    private fun repackZip(src: File, dst: File, editManifest: ((JSONObject) -> Unit)? = null) {
        val tmp = createTempDir("repack")
        java.util.zip.ZipInputStream(src.inputStream()).use { zis ->
            var e = zis.nextEntry
            while (e != null) {
                val f = File(tmp, e.name); f.parentFile?.mkdirs()
                if (!e.isDirectory) f.outputStream().use { zis.copyTo(it) }
                zis.closeEntry(); e = zis.nextEntry
            }
        }
        if (editManifest != null) {
            val mf = File(tmp, "manifest.json")
            val m = JSONObject(mf.readText()); editManifest(m); mf.writeText(m.toString())
        }
        java.util.zip.ZipOutputStream(dst.outputStream()).use { zos ->
            tmp.walkTopDown().filter { it.isFile }.forEach { f ->
                zos.putNextEntry(java.util.zip.ZipEntry(f.relativeTo(tmp).path))
                zos.write(f.readBytes()); zos.closeEntry()
            }
        }
        tmp.deleteRecursively()
    }

    @Test
    fun counts_thresholdsGateCalibration() {
        assertFalse(CalibrationSampleCounts(4, 5, 10).enabled)
        assertFalse(CalibrationSampleCounts(5, 4, 10).enabled)
        assertFalse(CalibrationSampleCounts(5, 5, 9).enabled)
        assertTrue(CalibrationSampleCounts(5, 5, 10).enabled)
    }

    @Test
    fun import_corruptZip_returnsError_preservesOldData() {
        val root = createTempDir("calib_corrupt")
        val old = newCalibDir(root)
        val before = File(old, "samples/index.jsonl").readText()
        val bad = File(root, "bad.zip").apply { writeText("not a zip") }
        val res = RedCircleCalibrationArchive.import(bad, old)
        assertTrue(res is RedCircleCalibrationArchive.ImportResult.Error)
        assertEquals(before, File(old, "samples/index.jsonl").readText())
        root.deleteRecursively()
    }

    @Test
    fun import_missingManifest_returnsError_preservesOldData() {
        val root = createTempDir("calib_nomani")
        val old = newCalibDir(root)
        val before = File(old, "samples/index.jsonl").readText()
        val zip = File(root, "nomani.zip")
        java.util.zip.ZipOutputStream(zip.outputStream()).use { zos ->
            zos.putNextEntry(java.util.zip.ZipEntry("foo.txt"))
            zos.write("x".toByteArray()); zos.closeEntry()
        }
        val res = RedCircleCalibrationArchive.import(zip, old)
        assertTrue(res is RedCircleCalibrationArchive.ImportResult.Error)
        assertEquals(before, File(old, "samples/index.jsonl").readText())
        root.deleteRecursively()
    }

    @Test
    fun import_modelShaMismatch_returnsError_preservesOldData() {
        val root = createTempDir("calib_sha")
        val src = newCalibDir(root)
        val zip = File(root, "good.zip")
        assertTrue(RedCircleCalibrationArchive.export(src, zip))
        val bad = File(root, "badsha.zip")
        repackZip(zip, bad) { it.put("modelSha256", "deadbeef") }
        val oldRoot = File(root, "old").apply { mkdirs() }
        val old = newCalibDir(oldRoot)
        val before = File(old, "samples/index.jsonl").readText()
        val res = RedCircleCalibrationArchive.import(bad, old)
        assertTrue(res is RedCircleCalibrationArchive.ImportResult.Error)
        assertEquals(before, File(old, "samples/index.jsonl").readText())
        root.deleteRecursively()
    }

    @Test
    fun import_illegalLabel_returnsError_preservesOldData() {
        val root = createTempDir("calib_label")
        val src = newCalibDir(root)
        File(src, "samples/index.jsonl").writeText(
            JSONObject().put("id", "bad").put("label", 7).put("cropPath", "x").toString() + "\n"
        )
        val zip = File(root, "label.zip")
        assertTrue(RedCircleCalibrationArchive.export(src, zip))
        val oldRoot = File(root, "old").apply { mkdirs() }
        val old = newCalibDir(oldRoot)
        val before = File(old, "samples/index.jsonl").readText()
        val res = RedCircleCalibrationArchive.import(zip, old)
        assertTrue(res is RedCircleCalibrationArchive.ImportResult.Error)
        assertEquals(before, File(old, "samples/index.jsonl").readText())
        root.deleteRecursively()
    }

    @Test
    fun localModel_invalidJson_returnsNull() {
        assertTrue(RedCircleLocalModel.fromJson("{not json") == null)
        assertTrue(RedCircleLocalModel.fromJson("") == null)
    }

    private fun modelJson(): String {
        val m = com.lizard.errorpicker.domain.redcircle.calibration.RedCircleLocalModel(
            inputDim = 4, hiddenDim = 3,
            mean = FloatArray(4), std = FloatArray(4) { 1f },
            w1 = FloatArray(12), b1 = FloatArray(3), w2 = FloatArray(9), b2 = FloatArray(3)
        )
        return m.toJson()
    }
}
