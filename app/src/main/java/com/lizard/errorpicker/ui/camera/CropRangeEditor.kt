package com.lizard.errorpicker.ui.camera

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.lizard.errorpicker.data.model.NormPoint
import com.lizard.errorpicker.data.model.NormRect
import com.lizard.errorpicker.domain.crop.LassoProcessor
import com.lizard.errorpicker.ui.theme.AmberWarn
import com.lizard.errorpicker.ui.theme.GreenPrimary
import kotlin.math.max
import kotlin.math.min

/**
 * 识别前的裁剪 / 框选范围编辑器：
 *  - 按 ContentScale.Fit 显示图片，拖动画矩形选区（归一化 0..1，可反复重画）
 *  - 选区外半透明遮罩 + 绿色边框
 *  - 分层：图像 → 纯绘制 Canvas → 手势层（最上层）
 */
@Composable
fun CropRangeEditor(
    bitmap: Bitmap,
    initialRange: NormRect = NormRect(0f, 0f, 1f, 1f),
    onCancel: () -> Unit,
    onConfirmRange: (NormRect) -> Unit,
    onConfirmCrop: (NormRect) -> Unit
) {
    var range by remember { mutableStateOf(initialRange) }
    val imageBitmap = remember(bitmap) { bitmap.asImageBitmap() }
    var size by remember { mutableStateOf(IntSize.Zero) }
    // 手势在 pointerInput(bitmap) 中运行期间，通过 latestSize 读取最新画布尺寸，避免 size 变化重启/取消手势
    val latestSize = rememberUpdatedState(size)
    var dragStart by remember { mutableStateOf<NormPoint?>(null) }
    val imageW = bitmap.width.toFloat()
    val imageH = bitmap.height.toFloat()
    val fit = LassoProcessor.computeFit(size.width.toFloat(), size.height.toFloat(), imageW, imageH)

    Dialog(onDismissRequest = onCancel, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.fillMaxSize().background(Color(0xFF161A16)).padding(12.dp)) {
            Text("裁剪 / 框选识别范围", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            Text("在图片上拖动框选区域；可“裁剪照片”或仅“框选为识别范围”", color = Color(0xFFB0B8AF), fontSize = 12.sp)

            Box(Modifier.weight(1f).fillMaxWidth().padding(vertical = 8.dp)) {
                Image(
                    bitmap = imageBitmap,
                    contentDescription = "待裁剪/框选照片",
                    contentScale = ContentScale.Fit,
                    filterQuality = FilterQuality.High,
                    modifier = Modifier.fillMaxSize()
                )
                Canvas(Modifier.fillMaxSize().onSizeChanged { size = it }) {
                    if (size.width == 0 || size.height == 0) return@Canvas
                    val tl = fit.normToScreen(NormPoint(range.left, range.top))
                    val br = fit.normToScreen(NormPoint(range.right, range.bottom))
                    val l = tl.first; val t = tl.second; val r = br.first; val b = br.second
                    val dark = Color(0x99000000)
                    val w = size.width.toFloat(); val h = size.height.toFloat()
                    drawRect(dark, Offset(0f, 0f), Size(w, t.coerceIn(0f, h)))
                    drawRect(dark, Offset(0f, b), Size(w, (h - b).coerceAtLeast(0f)))
                    drawRect(dark, Offset(0f, t), Size(l.coerceIn(0f, w), (b - t).coerceAtLeast(0f)))
                    drawRect(dark, Offset(r, t), Size((w - r).coerceAtLeast(0f), (b - t).coerceAtLeast(0f)))
                    drawRect(
                        Color(0xFF43A047), Offset(l, t),
                        Size((r - l).coerceAtLeast(0f), (b - t).coerceAtLeast(0f)),
                        style = Stroke(width = 3f * density)
                    )
                }
                // 手势层（最上层，唯一处理触摸；pointerInput key 不含 size，避免拖动中被取消）
                Box(
                    Modifier
                        .fillMaxSize()
                        .clipToBounds()
                        .pointerInput(bitmap) {
                            detectDragGestures(
                                onDragStart = { off ->
                                    val s = latestSize.value
                                    val f = LassoProcessor.computeFit(s.width.toFloat(), s.height.toFloat(), imageW, imageH)
                                    dragStart = f.screenToNorm(off.x, off.y)
                                },
                                onDrag = { ch, _ ->
                                    val start = dragStart ?: return@detectDragGestures
                                    val s = latestSize.value
                                    val f = LassoProcessor.computeFit(s.width.toFloat(), s.height.toFloat(), imageW, imageH)
                                    val e = f.screenToNorm(ch.position.x, ch.position.y)
                                    range = rectOf(start, e)
                                },
                                onDragEnd = { dragStart = null },
                                onDragCancel = { dragStart = null }
                            )
                        }
                )
            }

            val area = range.width * range.height
            val ok = area >= 0.02f
            // 固定高度信息区：无论 ok 如何切换都不改变布局高度，避免拖动中图片区 relayout 导致手势取消
            Column(Modifier.fillMaxWidth().height(40.dp)) {
                Text(
                    "选区：宽 ${(range.width * 100).toInt()}% × 高 ${(range.height * 100).toInt()}%（面积 ${(area * 100).toInt()}%）",
                    color = Color.White, fontSize = 12.sp
                )
                Text(
                    if (!ok) "选区太小（<2%），请重新框选" else " ",
                    color = if (!ok) AmberWarn else Color.Transparent, fontSize = 12.sp
                )
            }

            Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { range = NormRect(0f, 0f, 1f, 1f) }, modifier = Modifier.weight(1f)) { Text("全选") }
                OutlinedButton(onClick = onCancel, modifier = Modifier.weight(1f)) { Text("取消") }
            }
            Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { onConfirmCrop(range) }, enabled = ok, modifier = Modifier.weight(1f)) { Text("裁剪照片") }
                Button(
                    onClick = { onConfirmRange(range) }, enabled = ok, modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = GreenPrimary)
                ) { Text("框选为识别范围") }
            }
        }
    }
}

private fun rectOf(a: NormPoint, b: NormPoint): NormRect =
    NormRect(min(a.x, b.x), min(a.y, b.y), max(a.x, b.x), max(a.y, b.y))
