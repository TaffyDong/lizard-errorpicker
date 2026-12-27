package com.lizard.errorpicker.data.backup

import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * 普通备份 zip 里的校准目录段（纯 JVM，可单测）：
 *  - 导出：filesDir/redcircle_calib 下的文件 → zip 条目 calibration/ 前缀
 *  - 导入：解压暂存目录 stagedDir 原子替换目标目录；失败回滚保留旧数据
 *  - 旧版备份（无 calibration/ 段）不触碰现有校准数据
 */
object BackupZip {

    const val CALIBRATION_PREFIX = "calibration/"

    fun writeCalibration(zos: ZipOutputStream, calibDir: File) {
        if (!calibDir.isDirectory) return
        calibDir.walkTopDown().filter { it.isFile }.forEach { f ->
            val rel = f.relativeTo(calibDir).path.replace(File.separatorChar, '/')
            zos.putNextEntry(ZipEntry(CALIBRATION_PREFIX + rel))
            f.inputStream().use { it.copyTo(zos) }
            zos.closeEntry()
        }
    }

    /**
     * 把暂存目录中的校准数据替换到 destDir。
     * stagedDir 不存在（旧备份无校准段）→ 返回 true 且不动现有数据。
     * 替换失败 → 回滚旧目录并返回 false。
     */
    fun restoreCalibration(stagedDir: File, destDir: File): Boolean {
        if (!stagedDir.isDirectory) return true
        val parent = destDir.parentFile ?: return false
        parent.mkdirs()
        val stamp = System.currentTimeMillis()
        val incoming = File(parent, "${destDir.name}.incoming_$stamp")
        val backup = File(parent, "${destDir.name}.bak_$stamp")
        incoming.deleteRecursively()
        backup.deleteRecursively()
        try {
            if (!stagedDir.copyRecursively(incoming, overwrite = true)) {
                incoming.deleteRecursively()
                return false
            }
            if (destDir.exists() && !destDir.renameTo(backup)) {
                incoming.deleteRecursively()
                return false
            }
            if (!incoming.renameTo(destDir)) {
                if (backup.exists()) backup.renameTo(destDir)
                incoming.deleteRecursively()
                return false
            }
            backup.deleteRecursively()
            return true
        } catch (t: Throwable) {
            if (!destDir.exists() && backup.exists()) backup.renameTo(destDir)
            incoming.deleteRecursively()
            return false
        }
    }
}
