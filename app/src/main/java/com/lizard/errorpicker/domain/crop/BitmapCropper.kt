package com.lizard.errorpicker.domain.crop

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import com.lizard.errorpicker.data.model.NormPoint
import com.lizard.errorpicker.data.model.NormRect

/** 位图裁剪：支持外接矩形裁剪与多边形（套索）掩膜裁剪 */
object BitmapCropper {

    fun cropRect(src: Bitmap, rect: NormRect): Bitmap {
        val l = (rect.left * src.width).toInt().coerceIn(0, src.width - 1)
        val t = (rect.top * src.height).toInt().coerceIn(0, src.height - 1)
        val r = (rect.right * src.width).toInt().coerceIn(l + 1, src.width)
        val b = (rect.bottom * src.height).toInt().coerceIn(t + 1, src.height)
        val w = (r - l).coerceAtLeast(1)
        val h = (b - t).coerceAtLeast(1)
        return Bitmap.createBitmap(src, l, t, w, h)
    }

    /**
     * 套索掩膜裁剪：多边形内部保留，外部透明；再按外接矩形裁掉空白。
     * 坐标归一化（0—1）。
     */
    fun cropPolygon(src: Bitmap, points: List<NormPoint>, bounds: NormRect): Bitmap {
        val w = src.width
        val h = src.height
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val path = Path()
        if (points.isNotEmpty()) {
            val first = points.first()
            path.moveTo(first.x * w, first.y * h)
            for (i in 1 until points.size) path.lineTo(points[i].x * w, points[i].y * h)
            path.close()
        }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.isFilterBitmap = true
        canvas.clipPath(path)
        canvas.drawBitmap(src, 0f, 0f, paint)
        return cropRect(out, bounds)
    }

    /** 由外接矩形生成矩形位图（用于预览占位） */
    fun rectF(rect: NormRect, w: Int, h: Int): RectF =
        RectF(rect.left * w, rect.top * h, rect.right * w, rect.bottom * h)
}
