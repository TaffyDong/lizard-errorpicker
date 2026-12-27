package com.lizard.errorpicker.data.backup

import android.content.Context
import android.net.Uri
import android.util.Log
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * 本地 zip 备份 / 导入恢复：
 *  - 打包数据库文件 + 私有目录图片（数据库只存路径）+ 红圈校准数据（calibration/ 段）
 *  - manifest.txt 记录版本
 *  - 导入前会自动关闭数据库连接，替换后重建，避免脏读
 *  - 校准数据：旧备份（无 calibration/ 段）保持现有校准不变；替换失败回滚保留旧数据
 */
class BackupManager(private val context: Context, private val resetDb: () -> Unit, private val dbFile: () -> File) {

    fun exportTo(uri: Uri): Result<String> = runCatching {
        val cacheDir = File(context.cacheDir, "backup").apply { mkdirs() }
        val zipFile = File(cacheDir, "lizard_backup_${System.currentTimeMillis()}.zip")
        ZipOutputStream(zipFile.outputStream().buffered()).use { zos ->
            zos.putNextEntry(ZipEntry("manifest.txt"))
            zos.write("lizard-errorpicker-backup-v1\n".toByteArray())
            zos.closeEntry()
            val db = dbFile()
            if (db.exists()) {
                putFile(zos, db, "database/${db.name}")
                val wal = File(db.parentFile, "${db.name}-wal")
                if (wal.exists()) putFile(zos, wal, "database/${wal.name}")
                val shm = File(db.parentFile, "${db.name}-shm")
                if (shm.exists()) putFile(zos, shm, "database/${shm.name}")
            }
            val images = File(context.filesDir, "images")
            if (images.exists()) {
                images.walkTopDown().filter { it.isFile }.forEach { f ->
                    putFile(zos, f, "images/" + f.relativeTo(images).path)
                }
            }
            val calib = File(context.filesDir, "redcircle_calib")
            if (calib.exists()) BackupZip.writeCalibration(zos, calib)
        }
        context.contentResolver.openOutputStream(uri)?.use { out ->
            zipFile.inputStream().use { it.copyTo(out) }
        } ?: error("无法写入导出文件")
        zipFile.delete()
        "备份已导出"
    }

    fun importFrom(uri: Uri): Result<String> = runCatching {
        val tmp = File(context.cacheDir, "restore_${System.currentTimeMillis()}").apply { mkdirs() }
        context.contentResolver.openInputStream(uri)?.use { input ->
            ZipInputStream(input.buffered()).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    val target = File(tmp, entry.name)
                    if (!target.canonicalPath.startsWith(tmp.canonicalPath)) {
                        error("非法压缩包路径：${entry.name}")
                    }
                    if (entry.isDirectory) {
                        target.mkdirs()
                    } else {
                        target.parentFile?.mkdirs()
                        target.outputStream().use { out -> zis.copyTo(out) }
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }
        } ?: error("无法读取导入文件")

        val restoredDb = File(tmp, "database/${dbFile().name}")
        resetDb()
        if (restoredDb.exists()) {
            dbFile().parentFile?.mkdirs()
            restoredDb.copyTo(dbFile(), overwrite = true)
            val wal = File(restoredDb.parentFile, "${restoredDb.name}-wal")
            if (wal.exists()) wal.copyTo(File(dbFile().parentFile, "${dbFile().name}-wal"), overwrite = true)
        }
        val restoredImages = File(tmp, "images")
        if (restoredImages.exists()) {
            val dest = File(context.filesDir, "images")
            dest.deleteRecursively()
            dest.mkdirs()
            restoredImages.copyRecursively(dest, overwrite = true)
        }
        // 校准目录：旧备份（无 calibration/ 段）保持现有校准不变；替换失败回滚并保留旧数据
        val restoredCalib = File(tmp, "calibration")
        if (restoredCalib.exists() &&
            !BackupZip.restoreCalibration(restoredCalib, File(context.filesDir, "redcircle_calib"))
        ) {
            error("校准数据替换失败，已保留旧数据")
        }
        tmp.deleteRecursively()
        Log.i("BackupManager", "restore done")
        "导入成功，请返回首页查看数据"
    }

    private fun putFile(zos: ZipOutputStream, file: File, entryName: String) {
        zos.putNextEntry(ZipEntry(entryName))
        file.inputStream().use { it.copyTo(zos) }
        zos.closeEntry()
    }
}
