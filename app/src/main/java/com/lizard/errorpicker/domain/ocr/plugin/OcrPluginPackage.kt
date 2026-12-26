package com.lizard.errorpicker.domain.ocr.plugin

import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipFile

/** 插件 manifest（字段与打包工具/文档保持一致） */
data class OcrPluginManifest(
    val schemaVersion: Int,
    val pluginId: String,
    val pluginName: String,
    val pluginVersion: String,
    val minAppVersionCode: Int,
    val minAppVersionName: String,
    val runtime: String,
    val runtimeVersion: String,
    val modelFile: String,
    val modelSize: Long,
    val modelSha256: String,
    val license: String,
    val sourceUrl: String,
    val buildCommit: String
)

enum class PluginError {
    NOT_A_PLUGIN, BAD_SCHEMA, MISSING_FIELD, UNSAFE_MODEL_NAME,
    MODEL_ENTRY_MISSING, SIZE_MISMATCH, HASH_MISMATCH, VERSION_TOO_LOW, IO_ERROR
}

sealed class PluginReadResult {
    data class Ok(val manifest: OcrPluginManifest) : PluginReadResult()
    data class Error(val reason: PluginError, val detail: String = "") : PluginReadResult()
}

/**
 * `.locrp`（ZIP/STORED）插件包读取与校验（纯 JVM，可单测，不会把 1GB 全读进内存）。
 * 校验：schemaVersion==1；必需字段非空；modelFile 安全（无 '/'/'..'）；条目存在；条目大小==modelSize；
 * 流式 sha256==modelSha256；minAppVersionCode<=当前 versionCode。
 */
object OcrPluginPackage {

    const val MANIFEST_ENTRY = "manifest.json"

    fun parseManifest(json: String): OcrPluginManifest? = runCatching {
        val o = JSONObject(json)
        OcrPluginManifest(
            schemaVersion = o.optInt("schemaVersion", -1),
            pluginId = o.optString("pluginId", ""),
            pluginName = o.optString("pluginName", ""),
            pluginVersion = o.optString("pluginVersion", ""),
            minAppVersionCode = o.optInt("minAppVersionCode", -1),
            minAppVersionName = o.optString("minAppVersionName", ""),
            runtime = o.optString("runtime", ""),
            runtimeVersion = o.optString("runtimeVersion", ""),
            modelFile = o.optString("modelFile", ""),
            modelSize = o.optLong("modelSize", -1L),
            modelSha256 = o.optString("modelSha256", ""),
            license = o.optString("license", ""),
            sourceUrl = o.optString("sourceUrl", ""),
            buildCommit = o.optString("buildCommit", "")
        )
    }.getOrNull()

    /** 仅读取 manifest（不触碰模型条目），失败返回 null */
    fun readManifestOnly(file: File): OcrPluginManifest? = runCatching {
        ZipFile(file).use { zip ->
            val entry = zip.getEntry(MANIFEST_ENTRY) ?: return@use null
            val text = zip.getInputStream(entry).use { it.readBytes().toString(Charsets.UTF_8) }
            parseManifest(text)
        }
    }.getOrNull()

    /** 从输入流（SAF）流式只读 manifest.json 条目（打包工具把 manifest 放在首个条目，读到即停）。 */
    fun readManifestOnly(input: java.io.InputStream): OcrPluginManifest? = runCatching {
        java.util.zip.ZipInputStream(input.buffered()).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                if (entry.name == MANIFEST_ENTRY) {
                    return@use parseManifest(zis.readBytes().toString(Charsets.UTF_8))
                }
                entry = zis.nextEntry
            }
            null
        }
    }.getOrNull()

    private fun isRequiredMissing(m: OcrPluginManifest): Boolean =
        m.pluginId.isBlank() || m.pluginName.isBlank() || m.pluginVersion.isBlank() ||
            m.runtime.isBlank() || m.runtimeVersion.isBlank() || m.modelFile.isBlank() ||
            m.modelSize <= 0L || m.modelSha256.isBlank() || m.minAppVersionName.isBlank()

    private fun isUnsafeModelName(name: String): Boolean =
        name.isBlank() || name.contains('/') || name.contains('\\') || name.contains("..")

    fun validate(file: File, appVersionCode: Int): PluginReadResult {
        if (!file.exists() || !file.isFile) return PluginReadResult.Error(PluginError.NOT_A_PLUGIN, "file missing")
        return runCatching {
            ZipFile(file).use { zip ->
                val manifestEntry = zip.getEntry(MANIFEST_ENTRY)
                    ?: return PluginReadResult.Error(PluginError.NOT_A_PLUGIN, "no manifest")
                val manifest = parseManifest(zip.getInputStream(manifestEntry).use { it.readBytes().toString(Charsets.UTF_8) })
                    ?: return PluginReadResult.Error(PluginError.NOT_A_PLUGIN, "bad manifest json")
                if (manifest.schemaVersion != 1) return PluginReadResult.Error(PluginError.BAD_SCHEMA)
                if (isRequiredMissing(manifest)) return PluginReadResult.Error(PluginError.MISSING_FIELD)
                if (isUnsafeModelName(manifest.modelFile)) return PluginReadResult.Error(PluginError.UNSAFE_MODEL_NAME)
                val modelEntry = zip.getEntry(manifest.modelFile)
                    ?: return PluginReadResult.Error(PluginError.MODEL_ENTRY_MISSING)
                if (modelEntry.size != manifest.modelSize) return PluginReadResult.Error(PluginError.SIZE_MISMATCH)
                val digest = sha256OfStream(zip.getInputStream(modelEntry))
                if (!digest.equals(manifest.modelSha256, ignoreCase = true)) return PluginReadResult.Error(PluginError.HASH_MISMATCH)
                if (manifest.minAppVersionCode > appVersionCode) return PluginReadResult.Error(PluginError.VERSION_TOO_LOW)
                PluginReadResult.Ok(manifest)
            }
        }.getOrElse { PluginReadResult.Error(PluginError.IO_ERROR, it.message ?: "") }
    }

    fun sha256OfStream(input: java.io.InputStream): String {
        val md = MessageDigest.getInstance("SHA-256")
        val buf = ByteArray(1 shl 20)
        input.use { ins ->
            while (true) {
                val n = ins.read(buf)
                if (n < 0) break
                md.update(buf, 0, n)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }
}
