package com.lizard.errorpicker.ui.confirm

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.draw.clipToBounds
import com.lizard.errorpicker.data.model.LassoPolygon
import com.lizard.errorpicker.data.model.LassoType
import com.lizard.errorpicker.data.model.NormPoint
import com.lizard.errorpicker.data.model.NormRect
import com.lizard.errorpicker.domain.crop.LassoProcessor
import kotlin.math.max
import kotlin.math.min

/**
 * 套索画布：
 *  - 显示原图（ContentScale.Fit），叠加裁剪框、红圈、套索半透明选区与闭合边界
 *  - 套索模式：自由绘制拖动采点松手闭合；矩形/椭圆拖拽生成
 *  - 非套索模式：点击选择题目，拖拽移动裁剪框
 *  - 套索坐标全程以归一化比例（0—1）采集与存储
 *
 * 层级约定（关键）：图像 → 叠加绘制 Canvas（纯绘制、无 pointerInput）→ 手势 Box（透明、置顶）。
 * 手势层必须在最上层且是唯一处理触摸的节点，否则触摸会被上层绘制节点吞掉。
 */
@Composable
fun LassoCanvas(
    bitmap: Bitmap?,
    drafts: List<EditableDraft>,
    selectedId: String?,
    lassoMode: Boolean,
    lassoType: LassoType,
    currentPoints: List<NormPoint>,
    pendingPolygon: LassoPolygon?,
    onAddPoint: (NormPoint) -> Unit,
    onFinishFreehand: () -> Unit,
    onFinishShape: (NormPoint, NormPoint) -> Unit,
    onSelect: (String) -> Unit,
    onMoveCrop: (String, NormRect) -> Unit,
    currentPageId: String? = null,
    modifier: Modifier = Modifier
) {
    var size by remember { mutableStateOf(IntSize.Zero) }
    var dragStart by remember { mutableStateOf<NormPoint?>(null) }
    var dragEnd by remember { mutableStateOf<NormPoint?>(null) }

    // 缓存 ImageBitmap，避免每次重组新建（否则触发重新采样/模糊）
    val imageBitmap = remember(bitmap) { bitmap?.asImageBitmap() }

    val imageW = (bitmap?.width ?: 1000).toFloat()
    val imageH = (bitmap?.height ?: 1400).toFloat()
    val fit = LassoProcessor.computeFit(size.width.toFloat(), size.height.toFloat(), imageW, imageH)

    Box(
        modifier = modifier
            .clipToBounds()
            .onSizeChanged { size = it }
            .background(Color(0xFF20241F))
    ) {
        // 1) 图像（底层）
        if (imageBitmap != null) {
            Image(
                bitmap = imageBitmap,
                contentDescription = "试卷原图",
                contentScale = ContentScale.Fit,
                filterQuality = FilterQuality.High,
                modifier = Modifier.fillMaxSize()
            )
        }

        // 2) 叠加绘制层（纯绘制，绝不可带 pointerInput，否则会吞掉触摸）
        Canvas(Modifier.fillMaxSize()) {
            if (size.width == 0) return@Canvas
            val sw = 2.5f * density
            // 裁剪框（所有草稿）
            drafts.forEach { d ->
                val r = toRect(fit, d.crop)
                val selected = d.id == selectedId
                val color = if (d.lowConfidence) Color(0xFFFF9800) else if (selected) Color(0xFF43A047) else Color(0xAA43A047)
                drawRect(
                    color = color,
                    topLeft = Offset(r.left, r.top),
                    size = Size(r.width, r.height),
                    style = Stroke(width = if (selected) sw * 1.6f else sw)
                )
            }
            // 题干框选（蓝色描边）
            drafts.forEach { d ->
                d.stemSelections.forEach { s ->
                    if (currentPageId == null || s.pageId == currentPageId) {
                        val r = toRect(fit, s.bounds)
                        drawRect(
                            color = Color(0xFF1E88E5),
                            topLeft = Offset(r.left, r.top),
                            size = Size(r.width, r.height),
                            style = Stroke(width = sw)
                        )
                    }
                }
            }
            // 红圈 / 红叉
            drafts.forEach { d ->
                d.redCircles.forEach { c ->
                    val cx = fit.dx + c.centerX * imageW * fit.scale
                    val cy = fit.dy + c.centerY * imageH * fit.scale
                    val rx = c.radiusX * imageW * fit.scale
                    val ry = c.radiusY * imageH * fit.scale
                    if (c.isCross) {
                        drawLine(Color(0xFFE53935), Offset(cx - rx, cy - ry), Offset(cx + rx, cy + ry), strokeWidth = sw)
                        drawLine(Color(0xFFE53935), Offset(cx + rx, cy - ry), Offset(cx - rx, cy + ry), strokeWidth = sw)
                    } else {
                        drawOval(
                            color = Color(0xFFE53935),
                            topLeft = Offset(cx - rx, cy - ry),
                            size = Size(rx * 2, ry * 2),
                            style = Stroke(width = sw)
                        )
                    }
                }
            }
            // 正在进行的手绘套索
            if (lassoMode && currentPoints.size >= 1) {
                val path = Path()
                currentPoints.forEachIndexed { i, p ->
                    val (x, y) = fit.normToScreen(p)
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                drawPath(path, color = Color(0x8833B5E5), style = Stroke(width = sw))
                currentPoints.forEach { p ->
                    val (x, y) = fit.normToScreen(p)
                    drawCircle(Color(0xFF1565C0), radius = 3f * density, center = Offset(x, y))
                }
            }
            // 拖拽中的矩形/椭圆预览
            if (lassoMode && lassoType != LassoType.FREEHAND && dragStart != null && dragEnd != null) {
                val s = dragStart!!; val e = dragEnd!!
                val l = min(s.x, e.x); val r = max(s.x, e.x)
                val t = min(s.y, e.y); val b = max(s.y, e.y)
                if (lassoType == LassoType.RECT) {
                    val p1 = fit.normToScreen(NormPoint(l, t))
                    val p2 = fit.normToScreen(NormPoint(r, b))
                    drawRect(
                        color = Color(0x6633B5E5),
                        topLeft = Offset(p1.first, p1.second),
                        size = Size(p2.first - p1.first, p2.second - p1.second)
                    )
                } else {
                    val cx = (l + r) / 2f; val cy = (t + b) / 2f
                    val rx = (r - l) / 2f; val ry = (b - t) / 2f
                    val c = fit.normToScreen(NormPoint(cx, cy))
                    drawOval(
                        color = Color(0x6633B5E5),
                        topLeft = Offset(c.first - rx * imageW * fit.scale, c.second - ry * imageH * fit.scale),
                        size = Size(rx * 2 * imageW * fit.scale, ry * 2 * imageH * fit.scale)
                    )
                }
            }
            // 待确认多边形边界
            pendingPolygon?.let { poly ->
                val path = Path()
                poly.points.forEachIndexed { i, p ->
                    val (x, y) = fit.normToScreen(p)
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                drawPath(path, color = Color(0xFF7B1FA2), style = Stroke(width = sw * 1.4f))
            }
        }

        // 3) 手势层（透明、最上层，唯一处理触摸的节点）
        if (lassoMode) {
            Box(
                Modifier
                    .fillMaxSize()
                    .pointerInput(lassoType, size) {
                        detectDragGestures(
                            onDragStart = { offset ->
                                val p = fit.screenToNorm(offset.x, offset.y)
                                if (lassoType == LassoType.FREEHAND) {
                                    onAddPoint(p)
                                } else {
                                    dragStart = p; dragEnd = p
                                }
                            },
                            onDrag = { change, _ ->
                                val p = fit.screenToNorm(change.position.x, change.position.y)
                                if (lassoType == LassoType.FREEHAND) onAddPoint(p) else dragEnd = p
                            },
                            onDragEnd = {
                                if (lassoType == LassoType.FREEHAND) {
                                    onFinishFreehand()
                                } else {
                                    val s = dragStart; val e = dragEnd
                                    if (s != null && e != null) onFinishShape(s, e)
                                    dragStart = null; dragEnd = null
                                }
                            },
                            onDragCancel = { dragStart = null; dragEnd = null }
                        )
                    }
            )
        } else {
            // 点击选择 + 拖拽移动裁剪框
            Box(
                Modifier
                    .fillMaxSize()
                    .pointerInput(drafts, selectedId, size) {
                        detectTapGestures { offset ->
                            val p = fit.screenToNorm(offset.x, offset.y)
                            val hit = drafts.firstOrNull { d ->
                                LassoProcessor.pointInPolygon(
                                    p.x, p.y,
                                    listOf(
                                        NormPoint(d.crop.left, d.crop.top),
                                        NormPoint(d.crop.right, d.crop.top),
                                        NormPoint(d.crop.right, d.crop.bottom),
                                        NormPoint(d.crop.left, d.crop.bottom),
                                        NormPoint(d.crop.left, d.crop.top)
                                    )
                                )
                            }
                            if (hit != null) onSelect(hit.id)
                        }
                    }
                    .pointerInput(drafts, selectedId, size) {
                        detectDragGestures { change, drag ->
                            val sel = drafts.firstOrNull { it.id == selectedId } ?: return@detectDragGestures
                            val dxN = drag.x / (imageW * fit.scale)
                            val dyN = drag.y / (imageH * fit.scale)
                            val r = sel.crop
                            val w = r.width; val h = r.height
                            val nl = (r.left + dxN).coerceIn(0f, 1f - w)
                            val nt = (r.top + dyN).coerceIn(0f, 1f - h)
                            onMoveCrop(sel.id, NormRect(nl, nt, nl + w, nt + h))
                        }
                    }
            )
        }
    }
}

private fun toRect(fit: LassoProcessor.FitTransform, r: NormRect): Rect {
    val (l, t) = fit.normToScreen(NormPoint(r.left, r.top))
    val (rr, b) = fit.normToScreen(NormPoint(r.right, r.bottom))
    return Rect(l, t, rr, b)
}
