package com.lizard.errorpicker.data.storage

import android.content.Context
import android.graphics.Bitmap
import java.io.File
import java.io.FileOutputStream

/**
 * 图片存储：存 App 私有目录，按 childId/questionId 分目录。
 * 数据库只存路径，导出时打包 zip。
 */
class ImageStorage(private val context: Context) {

    fun imagesRoot(): File = File(context.filesDir, "images").apply { mkdirs() }

    fun childDir(childId: String): File = File(imagesRoot(), childId).apply { mkdirs() }

    fun questionDir(childId: String, questionId: String): File =
        File(childDir(childId), questionId).apply { mkdirs() }

    fun saveBitmap(target: File, bitmap: Bitmap, quality: Int = 90): String {
        target.parentFile?.mkdirs()
        FileOutputStream(target).use { out ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
        }
        return target.absolutePath
    }

    fun saveOriginal(childId: String, questionId: String, bitmap: Bitmap): String =
        saveBitmap(File(questionDir(childId, questionId), "original.jpg"), bitmap, 92)

    fun saveCropped(childId: String, questionId: String, bitmap: Bitmap): String =
        saveBitmap(File(questionDir(childId, questionId), "cropped.jpg"), bitmap, 92)

    fun saveLassoMask(childId: String, questionId: String, bitmap: Bitmap): String =
        saveBitmap(File(questionDir(childId, questionId), "lasso_${System.currentTimeMillis()}.jpg"), bitmap, 92)

    /** 保存“框选题干”图片：stem_<index>.jpg */
    fun saveStemImage(childId: String, questionId: String, index: Int, bitmap: Bitmap): String =
        saveBitmap(File(questionDir(childId, questionId), "stem_$index.jpg"), bitmap, 92)

    fun deleteQuestionDir(childId: String, questionId: String) {
        questionDir(childId, questionId).deleteRecursively()
    }

    /** 把某题的图片目录从旧孩子迁移到新孩子，返回新目录（源不存在返回 null）。 */
    fun moveQuestionDir(oldChildId: String, newChildId: String, questionId: String): File? {
        val src = File(childDir(oldChildId), questionId)
        if (!src.exists()) return null
        val dest = File(childDir(newChildId), questionId)
        dest.deleteRecursively()
        src.copyRecursively(dest, overwrite = true)
        src.deleteRecursively()
        return dest
    }

    fun deleteChildDir(childId: String) {
        childDir(childId).deleteRecursively()
    }

    fun relativePath(file: File): String {
        val root = imagesRoot().absolutePath
        return file.absolutePath.removePrefix(root).removePrefix("/")
    }
}
