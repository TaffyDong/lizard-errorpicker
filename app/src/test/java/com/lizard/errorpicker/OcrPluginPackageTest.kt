package com.lizard.errorpicker

import com.lizard.errorpicker.domain.ocr.plugin.OcrPluginPackage
import com.lizard.errorpicker.domain.ocr.plugin.PluginError
import com.lizard.errorpicker.domain.ocr.plugin.PluginReadResult
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class OcrPluginPackageTest {

    private fun sha(b: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }

    private fun manifestJson(
        modelFile: String,
        modelSize: Long,
        modelSha: String,
        schema: Int = 1,
        minAppCode: Int = 1
    ): String {
        val o = JSONObject()
        o.put("schemaVersion", schema)
        o.put("pluginId", "lizard-ocr-paddleocr-vl-1.6")
        o.put("pluginName", "PaddleOCR-VL-1.6 高精度识别插件")
        o.put("pluginVersion", "1.0.0")
        o.put("minAppVersionCode", minAppCode)
        o.put("minAppVersionName", "1.0.0")
        o.put("runtime", "litertlm")
        o.put("runtimeVersion", "0.16.1")
        o.put("modelFile", modelFile)
        o.put("modelSize", modelSize)
        o.put("modelSha256", modelSha)
        o.put("license", "Apache-2.0")
        o.put("sourceUrl", "https://huggingface.co/litert-community/PaddleOCR-VL-1.6")
        o.put("buildCommit", "test")
        return o.toString()
    }

    private fun writeZip(file: File, manifest: String, entryName: String, bytes: ByteArray) {
        ZipOutputStream(file.outputStream()).use { zos ->
            zos.putNextEntry(ZipEntry("manifest.json")); zos.write(manifest.toByteArray(Charsets.UTF_8)); zos.closeEntry()
            zos.putNextEntry(ZipEntry(entryName)); zos.write(bytes); zos.closeEntry()
        }
    }

    private fun tmpZip(): File = File.createTempFile("plugin", ".locrp").apply { deleteOnExit() }

    @Test
    fun validPlugin_ok() {
        val model = ByteArray(512) { (it % 256).toByte() }
        val f = tmpZip()
        writeZip(f, manifestJson("m.bin", model.size.toLong(), sha(model)), "m.bin", model)
        val r = OcrPluginPackage.validate(f, appVersionCode = 999)
        assertTrue(r is PluginReadResult.Ok)
        assertEquals("m.bin", (r as PluginReadResult.Ok).manifest.modelFile)
    }

    @Test
    fun fixtureFromPackagingTool_isValid() {
        val res = javaClass.getResourceAsStream("/fixtures/sample.locrp")
            ?: error("缺少 fixture /fixtures/sample.locrp")
        val f = tmpZip()
        res.use { input -> f.outputStream().use { input.copyTo(it) } }
        val r = OcrPluginPackage.validate(f, appVersionCode = 999)
        assertTrue("打包工具与读取端格式应一致：$r", r is PluginReadResult.Ok)
        assertEquals("fake_model.bin", (r as PluginReadResult.Ok).manifest.modelFile)
    }

    @Test
    fun badSchema_fails() {
        val model = ByteArray(64)
        val f = tmpZip()
        writeZip(f, manifestJson("m.bin", model.size.toLong(), sha(model), schema = 2), "m.bin", model)
        assertEquals(PluginError.BAD_SCHEMA, (OcrPluginPackage.validate(f, 999) as PluginReadResult.Error).reason)
    }

    @Test
    fun missingField_fails() {
        val model = ByteArray(64)
        val f = tmpZip()
        writeZip(f, manifestJson("m.bin", model.size.toLong(), ""), "m.bin", model) // sha 空 -> MISSING_FIELD
        assertEquals(PluginError.MISSING_FIELD, (OcrPluginPackage.validate(f, 999) as PluginReadResult.Error).reason)
    }

    @Test
    fun unsafeModelName_fails() {
        val model = ByteArray(64)
        val f = tmpZip()
        writeZip(f, manifestJson("../evil.bin", model.size.toLong(), sha(model)), "m.bin", model)
        assertEquals(PluginError.UNSAFE_MODEL_NAME, (OcrPluginPackage.validate(f, 999) as PluginReadResult.Error).reason)
    }

    @Test
    fun versionTooLow_fails() {
        val model = ByteArray(64)
        val f = tmpZip()
        writeZip(f, manifestJson("m.bin", model.size.toLong(), sha(model), minAppCode = 9999), "m.bin", model)
        assertEquals(PluginError.VERSION_TOO_LOW, (OcrPluginPackage.validate(f, appVersionCode = 12) as PluginReadResult.Error).reason)
    }

    @Test
    fun hashMismatch_fails() {
        val model = ByteArray(64) { 7 }
        val f = tmpZip()
        writeZip(f, manifestJson("m.bin", model.size.toLong(), "deadbeef"), "m.bin", model)
        assertEquals(PluginError.HASH_MISMATCH, (OcrPluginPackage.validate(f, 999) as PluginReadResult.Error).reason)
    }

    @Test
    fun sizeMismatch_fails() {
        val model = ByteArray(64) { 3 }
        val f = tmpZip()
        writeZip(f, manifestJson("m.bin", model.size.toLong() + 1, sha(model)), "m.bin", model)
        assertEquals(PluginError.SIZE_MISMATCH, (OcrPluginPackage.validate(f, 999) as PluginReadResult.Error).reason)
    }

    @Test
    fun notAZip_fails() {
        val f = tmpZip()
        f.writeBytes(ByteArray(100) { 0x41 })
        val r = OcrPluginPackage.validate(f, 999)
        assertTrue(r is PluginReadResult.Error)
    }

    @Test
    fun readManifestOnly_works() {
        val model = ByteArray(32)
        val f = tmpZip()
        writeZip(f, manifestJson("m.bin", model.size.toLong(), sha(model)), "m.bin", model)
        val m = OcrPluginPackage.readManifestOnly(f)
        assertEquals("lizard-ocr-paddleocr-vl-1.6", m?.pluginId)
        assertEquals(1, m?.schemaVersion)
    }
}
