package com.lizard.errorpicker

import com.lizard.errorpicker.data.backup.BackupZip
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

class BackupZipTest {

    private fun tempDir(name: String): File =
        File(System.getProperty("java.io.tmpdir"), "bzip_${name}_${System.nanoTime()}").apply { mkdirs() }

    private fun zipEntries(zip: File): Map<String, ByteArray> {
        val out = LinkedHashMap<String, ByteArray>()
        ZipInputStream(zip.inputStream().buffered()).use { zis ->
            var e = zis.nextEntry
            while (e != null) {
                out[e.name] = zis.readBytes()
                zis.closeEntry()
                e = zis.nextEntry
            }
        }
        return out
    }

    @Test
    fun writeCalibration_entriesUnderPrefix() {
        val root = tempDir("write")
        val calib = File(root, "redcircle_calib").apply { mkdirs() }
        File(calib, "model.json").writeText("{\"featureVersion\":1}")
        File(calib, "samples/crops").mkdirs()
        File(calib, "samples/index.jsonl").writeText("{\"id\":\"a\",\"label\":1}\n")
        File(calib, "samples/crops/a.png").writeBytes(byteArrayOf(1, 2, 3))

        val zip = File(root, "backup.zip")
        ZipOutputStream(zip.outputStream().buffered()).use { BackupZip.writeCalibration(it, calib) }

        val entries = zipEntries(zip)
        assertEquals(
            setOf(
                "calibration/model.json",
                "calibration/samples/index.jsonl",
                "calibration/samples/crops/a.png"
            ),
            entries.keys
        )
        assertTrue(entries["calibration/samples/crops/a.png"]!!.contentEquals(byteArrayOf(1, 2, 3)))
        root.deleteRecursively()
    }

    @Test
    fun writeCalibration_missingDir_writesNothing() {
        val root = tempDir("nodir")
        val zip = File(root, "backup.zip")
        ZipOutputStream(zip.outputStream().buffered()).use {
            BackupZip.writeCalibration(it, File(root, "not_exist"))
        }
        assertTrue(zipEntries(zip).isEmpty())
        root.deleteRecursively()
    }

    @Test
    fun restoreCalibration_replacesExisting() {
        val root = tempDir("replace")
        val staged = File(root, "staged").apply { mkdirs() }
        File(staged, "samples/crops").mkdirs()
        File(staged, "model.json").writeText("new-model")
        File(staged, "samples/index.jsonl").writeText("new-index")
        File(staged, "samples/crops/n.png").writeBytes(byteArrayOf(9))

        val dest = File(root, "redcircle_calib").apply { mkdirs() }
        File(dest, "model.json").writeText("old-model")
        File(dest, "old_only.txt").writeText("old")

        assertTrue(BackupZip.restoreCalibration(staged, dest))
        assertEquals("new-model", File(dest, "model.json").readText())
        assertEquals("new-index", File(dest, "samples/index.jsonl").readText())
        assertTrue(File(dest, "samples/crops/n.png").exists())
        assertFalse(File(dest, "old_only.txt").exists())
        // 临时/备份目录已清理
        assertEquals(listOf("redcircle_calib", "staged"), root.list()!!.sorted())
        root.deleteRecursively()
    }

    @Test
    fun restoreCalibration_missingStaged_keepsExisting() {
        val root = tempDir("missing")
        val dest = File(root, "redcircle_calib").apply { mkdirs() }
        File(dest, "model.json").writeText("old-model")

        assertTrue(BackupZip.restoreCalibration(File(root, "no_staged"), dest))
        assertEquals("old-model", File(dest, "model.json").readText())
        assertTrue(dest.exists())
        root.deleteRecursively()
    }

    @Test
    fun restoreCalibration_destAbsent_createsIt() {
        val root = tempDir("create")
        val staged = File(root, "staged").apply { mkdirs() }
        File(staged, "model.json").writeText("m")
        val dest = File(root, "redcircle_calib")

        assertTrue(BackupZip.restoreCalibration(staged, dest))
        assertEquals("m", File(dest, "model.json").readText())
        root.deleteRecursively()
    }

    @Test
    fun restoreCalibration_stagedNotDir_keepsExisting() {
        val root = tempDir("rollback")
        val staged = File(root, "staged").apply { mkdirs() }
        File(staged, "model.json").writeText("new")
        val dest = File(root, "redcircle_calib").apply { mkdirs() }
        File(dest, "model.json").writeText("old")
        // staged 是普通文件（不是目录）时不触碰 dest
        val notDir = File(root, "not_dir").apply { writeText("x") }
        assertTrue(BackupZip.restoreCalibration(notDir, dest))
        assertEquals("old", File(dest, "model.json").readText())
        root.deleteRecursively()
    }
}
