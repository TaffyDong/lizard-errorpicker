package com.lizard.errorpicker.domain.imaging

import android.graphics.Bitmap
import android.graphics.Matrix
import android.media.ExifInterface
import android.util.Log

/**
 * EXIF 方向处理：系统相机写出的 JPEG 通常带 Orientation=6/8，
 * 若直接 BitmapFactory.decodeFile 会得到横倒/倒置的 Bitmap（UI 用 Coil 会应用 EXIF 看似正常，但识别会失败）。
 * 这里统一在解码后应用 EXIF 旋转，保证 UI 显示、识别、裁剪框全部基于同一「正立」位图。
 */
object ImageOrientation {

    private const val TAG = "ImageOrientation"

    /**
     * 纯函数：EXIF Orientation 常量 → 需顺时针旋转角度（0/90/180/270）。
     * 常量值取自 android.media.ExifInterface：NORMAL=1, ROTATE_180=3, ROTATE_90=6, ROTATE_270=8；
     * flip/transpose 类（2/4/5/7）与未知值归一为 0（不旋转，不崩溃）。
     */
    fun exifOrientationToRotation(orientation: Int): Int = when (orientation) {
        1, 0 -> 0      // ORIENTATION_NORMAL / ORIENTATION_UNDEFINED
        3 -> 180       // ORIENTATION_ROTATE_180
        6 -> 90        // ORIENTATION_ROTATE_90
        8 -> 270       // ORIENTATION_ROTATE_270
        else -> 0      // ORIENTATION_FLIP_HORIZONTAL/FLIP_VERTICAL/TRANSPOSE/TRANSVERSE 等
    }

    fun readExifRotation(path: String): Int {
        if (path.isBlank()) return 0
        return runCatching {
            val exif = ExifInterface(path)
            val o = exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
            exifOrientationToRotation(o)
        }.getOrDefault(0)
    }

    /** 应用 EXIF 方向；rotation=0 原样返回。发生旋转时不 recycle 入参（交给 GC）。 */
    fun applyExifOrientation(bitmap: Bitmap, path: String): Bitmap {
        val rotation = readExifRotation(path)
        if (rotation == 0) return bitmap
        return runCatching {
            val m = Matrix().apply { postRotate(rotation.toFloat()) }
            Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, m, true)
        }.getOrElse {
            Log.w(TAG, "applyExifOrientation failed: ${it.message}")
            bitmap
        }
    }
}
