package com.lizard.errorpicker.ui.calibration

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.ExifInterface
import android.provider.MediaStore
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import androidx.core.content.FileProvider
import com.lizard.errorpicker.data.model.NormRect
import com.lizard.errorpicker.domain.crop.BitmapCropper
import com.lizard.errorpicker.domain.crop.LassoProcessor
import com.lizard.errorpicker.domain.redcircle.RedCircleDetection
import com.lizard.errorpicker.domain.redcircle.calibration.CalibrationLabel
import com.lizard.errorpicker.domain.redcircle.calibration.RedCircleCalibrationArchive
import com.lizard.errorpicker.domain.redcircle.calibration.RedCircleCalibrationManager
import com.lizard.errorpicker.domain.redcircle.calibration.RedCircleCalibrationPolicy
import com.lizard.errorpicker.domain.redcircle.calibration.RedCircleCalibrationStore
import com.lizard.errorpicker.domain.redcircle.calibration.RedCircleFeatureExtractor
import com.lizard.errorpicker.ui.theme.GreenLight
import com.lizard.errorpicker.ui.theme.GreenPrimary
import com.lizard.errorpicker.ui.theme.SoftBg
import com.lizard.errorpicker.ui.theme.TextPrimary
import com.lizard.errorpicker.ui.theme.TextSecondary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private data class BoxItem(var rect: NormRect, var isCross: Boolean)

/** 红圈/红叉个人校准页（列表 + 标注两态）。训练逻辑在 Manager，不在 ViewModel。 */
@Composable
fun CalibrationScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val store = remember { RedCircleCalibrationStore(context) }
    val manager = remember { RedCircleCalibrationManager(context) }
    val scope = rememberCoroutineScope()

    var annotating by remember { mutableStateOf(false) }
    var annotateBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var counts by remember { mutableStateOf(store.counts()) }
    var modelEnabled by remember { mutableStateOf(store.loadModel() != null) }
    var msg by remember { mutableStateOf<String?>(null) }
    var samples by remember { mutableStateOf(store.loadSamples()) }
    var exporting by remember { mutableStateOf(false) }
    var lastTrainAt by remember { mutableStateOf(store.lastTrainAt()) }
    val pendingCapture = remember { mutableStateOf<File?>(null) }

    fun refresh() {
        counts = store.counts(); samples = store.loadSamples(); modelEnabled = store.loadModel() != null
        lastTrainAt = store.lastTrainAt()
    }

    val takePicture = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { success ->
        val f = pendingCapture.value; pendingCapture.value = null
        if (success && f != null && f.exists() && f.length() > 0L) {
            scope.launch {
                val bmp = withContext(Dispatchers.IO) { decodeUri(context, Uri.fromFile(f)) }
                annotateBitmap = bmp
                if (bmp != null) annotating = true else msg = "图片解码失败"
            }
        } else { f?.delete() }
    }

    val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            scope.launch {
                val bmp = withContext(Dispatchers.IO) { decodeUri(context, uri) }
                annotateBitmap = bmp
                if (bmp != null) annotating = true else msg = "图片解码失败"
            }
        }
    }
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) {
            scope.launch {
                val ok = withContext(Dispatchers.IO) {
                    val tmp = File(context.cacheDir, "calib_export.zip")
                    val r = RedCircleCalibrationArchive.export(store.dir(), tmp)
                    if (r) context.contentResolver.openOutputStream(uri)?.use { out -> tmp.inputStream().use { it.copyTo(out) } } != null else false
                }
                msg = if (ok) "已导出校准包" else "导出失败"
            }
        }
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val res = withContext(Dispatchers.IO) {
                    val tmp = File(context.cacheDir, "calib_import.zip")
                    context.contentResolver.openInputStream(uri)?.use { ins -> tmp.outputStream().use { ins.copyTo(it) } }
                    RedCircleCalibrationArchive.import(tmp, store.dir())
                }
                msg = if (res is RedCircleCalibrationArchive.ImportResult.Ok) "已导入校准包" else "导入失败：" + ((res as? RedCircleCalibrationArchive.ImportResult.Error)?.reason ?: "")
                refresh()
            }
        }
    }

    if (annotating && annotateBitmap != null) {
        AnnotateView(
            bitmap = annotateBitmap!!,
            onCancel = { annotating = false; annotateBitmap = null },
            onSave = { boxes, allLabeled ->
                scope.launch {
                    msg = "正在保存样本并训练…"
                    val saved = withContext(Dispatchers.IO) {
                        val bmp = annotateBitmap!!
                        var added = 0
                        val userRects = boxes.map { it.rect }
                        for (b in boxes) {
                            val crop = runCatching { BitmapCropper.cropRect(bmp, b.rect) }.getOrNull() ?: continue
                            if (crop.width >= 8 && crop.height >= 8) { store.addCropSample(crop, if (b.isCross) CalibrationLabel.CROSS else CalibrationLabel.CIRCLE); added++ }
                        }
                        // 自动负样本：主检测候选与用户框不重叠者。
                        // 勾选“已全部框完”时全部作为负样本；未勾选时只自动收高置信误检（>=0.85），
                        // 避免用户没标全时把真实红圈误当负样本。
                        runCatching {
                            val cands = RedCircleDetection.get(context).detect(bmp)
                            cands.forEach { c ->
                                val r = RedCircleCalibrationPolicy.rectOf(c)
                                val isFalsePositive = c.confidence >= 0.85f
                                if (!RedCircleCalibrationPolicy.isSameTarget(r, userRects) && (allLabeled || isFalsePositive)) {
                                    val crop = runCatching { BitmapCropper.cropRect(bmp, r) }.getOrNull()
                                    if (crop != null && crop.width >= 8 && crop.height >= 8) { store.addCropSample(crop, CalibrationLabel.NEGATIVE); added++ }
                                }
                            }
                        }
                        added
                    }
                    annotating = false; annotateBitmap = null; refresh()
                    msg = "已保存 $saved 个样本，开始训练…"
                    val model = manager.retrain()
                    refresh()
                    msg = if (model != null) "重训完成：红圈${counts.circle}/叉${counts.cross}/负${counts.negative}" else "样本已保存（未达训练/训练失败），校准未启用"
                }
            }
        )
        return
    }

    Column(Modifier.fillMaxSize().background(SoftBg)) {
        Row(Modifier.fillMaxWidth().background(GreenPrimary).padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack) { Text("返回", color = Color.White) }
            Text("红圈/红叉个人校准", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
        }
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("状态：红圈 ${counts.circle} / 红叉 ${counts.cross} / 负样本 ${counts.negative}", fontSize = 14.sp, color = TextPrimary)
            Text(
                if (counts.enabled && modelEnabled) "校准模型：已启用" else "校准模型：未启用（需 红圈≥5、叉≥5、负≥10）",
                fontSize = 13.sp, color = if (counts.enabled && modelEnabled) GreenPrimary else TextSecondary
            )
            Text(
                if (lastTrainAt > 0L) "最后训练：" + java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.getDefault()).format(java.util.Date(lastTrainAt)) else "最后训练：尚未训练",
                fontSize = 12.sp, color = TextSecondary
            )
            Text("提示：为获得最佳负样本效果，请尽量把本图中所有红圈和红叉都框出来；其余候选会被作为负样本。", fontSize = 12.sp, color = TextSecondary)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onClick = {
                    val dir = File(context.filesDir, "captures").apply { mkdirs() }
                    val file = File(dir, "calib_${System.currentTimeMillis()}.jpg")
                    pendingCapture.value = file
                    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                    val probe = Intent(MediaStore.ACTION_IMAGE_CAPTURE)
                    context.packageManager.resolveActivity(probe, 0)?.activityInfo?.packageName?.let { camPkg ->
                        context.grantUriPermission(camPkg, uri, Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    takePicture.launch(uri)
                }, colors = ButtonDefaults.buttonColors(containerColor = GreenPrimary)) { Text("拍照") }
                OutlinedButton(onClick = { pickImage.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) { Text("选择图片") }
                OutlinedButton(onClick = { exportLauncher.launch("redcircle_calib_v1.zip") }) { Text("导出校准包") }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(onClick = { importLauncher.launch(arrayOf("*/*")) }) { Text("导入校准包") }
                OutlinedButton(onClick = {
                    scope.launch {
                        withContext(Dispatchers.IO) { manager.reset() }
                        refresh(); msg = "已重置校准"
                    }
                }) { Text("重置校准") }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(onClick = {
                    scope.launch {
                        msg = "重新训练中…"; val m = withContext(Dispatchers.IO) { manager.retrain() }; refresh()
                        msg = if (m != null) "重训完成" else "训练失败或样本不足"
                    }
                }) { Text("重新训练") }
            }
            msg?.let { Text(it, fontSize = 12.sp, color = TextSecondary) }

            Text("样本列表（${samples.size}）", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(samples, key = { it.id }) { s ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        AsyncImage(
                            model = File(s.cropPath), contentDescription = null,
                            modifier = Modifier.size(64.dp).background(GreenLight, RoundedCornerShape(8.dp))
                        )
                        Text(
                            when (s.label) { CalibrationLabel.CIRCLE -> "红圈"; CalibrationLabel.CROSS -> "红叉"; else -> "负" },
                            fontSize = 11.sp, color = TextSecondary
                        )
                        TextButton(onClick = { store.deleteSample(s.id); refresh() }) { Text("删除", fontSize = 11.sp) }
                    }
                }
            }
        }
    }
}

@Composable
private fun AnnotateView(bitmap: Bitmap, onCancel: () -> Unit, onSave: (List<BoxItem>, Boolean) -> Unit) {
    var boxes by remember { mutableStateOf<List<BoxItem>>(emptyList()) }
    var activeIsCross by remember { mutableStateOf(false) }
    var size by remember { mutableStateOf(IntSize.Zero) }
    var dragStart by remember { mutableStateOf<NormRect?>(null) }
    var current by remember { mutableStateOf<NormRect?>(null) }
    var allLabeled by remember { mutableStateOf(true) }
    val imageBitmap = remember(bitmap) { bitmap.asImageBitmap() }
    val fit = LassoProcessor.computeFit(size.width.toFloat(), size.height.toFloat(), bitmap.width.toFloat(), bitmap.height.toFloat())

    Dialog(onDismissRequest = onCancel, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.fillMaxSize().background(Color(0xFF161A16)).padding(12.dp)) {
            Text("框选红圈 / 红叉", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                FilterChip(selected = !activeIsCross, onClick = { activeIsCross = false }, label = { Text("红圈") }, colors = FilterChipDefaults.filterChipColors(selectedContainerColor = GreenLight))
                FilterChip(selected = activeIsCross, onClick = { activeIsCross = true }, label = { Text("红叉") }, colors = FilterChipDefaults.filterChipColors(selectedContainerColor = GreenLight))
                TextButton(onClick = { if (boxes.isNotEmpty()) boxes = boxes.dropLast(1) }) { Text("撤销", color = Color.White) }
                Text("已框 ${boxes.size}", color = Color.White, fontSize = 12.sp)
            }
            Box(Modifier.weight(1f).fillMaxWidth().padding(vertical = 6.dp)) {
                Image(imageBitmap, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
                Canvas(Modifier.fillMaxSize().onSizeChanged { size = it }) {
                    if (size.width == 0) return@Canvas
                    boxes.forEach { b ->
                        val p1 = fit.normToScreen(com.lizard.errorpicker.data.model.NormPoint(b.rect.left, b.rect.top))
                        val p2 = fit.normToScreen(com.lizard.errorpicker.data.model.NormPoint(b.rect.right, b.rect.bottom))
                        drawRect(if (b.isCross) Color(0xFFE53935) else Color(0xFF43A047), Offset(p1.first, p1.second), Size(p2.first - p1.first, p2.second - p1.second), style = Stroke(3f))
                    }
                    current?.let { r ->
                        val p1 = fit.normToScreen(com.lizard.errorpicker.data.model.NormPoint(r.left, r.top))
                        val p2 = fit.normToScreen(com.lizard.errorpicker.data.model.NormPoint(r.right, r.bottom))
                        drawRect(Color(0x8833B5E5), Offset(p1.first, p1.second), Size(p2.first - p1.first, p2.second - p1.second))
                    }
                }
                Box(Modifier.fillMaxSize().pointerInput(bitmap, size) {
                    detectDragGestures(
                        onDragStart = { off -> val p = fit.screenToNorm(off.x, off.y); dragStart = NormRect(p.x, p.y, p.x, p.y) },
                        onDrag = { ch, _ ->
                            val s = dragStart ?: return@detectDragGestures
                            val e = fit.screenToNorm(ch.position.x, ch.position.y)
                            current = NormRect(minOf(s.left, e.x), minOf(s.top, e.y), maxOf(s.left, e.x), maxOf(s.top, e.y))
                        },
                        onDragEnd = {
                            current?.let { r ->
                                if (r.width > 0.01f && r.height > 0.01f) boxes = boxes + BoxItem(r, activeIsCross)
                            }
                            current = null; dragStart = null
                        },
                        onDragCancel = { current = null; dragStart = null }
                    )
                })
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = allLabeled, onCheckedChange = { allLabeled = it })
                Text("本图红圈红叉已全部框完，其余候选自动作为负样本", color = Color.White, fontSize = 12.sp)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(onClick = onCancel, modifier = Modifier.weight(1f)) { Text("取消") }
                Button(onClick = { onSave(boxes, allLabeled) }, enabled = boxes.isNotEmpty(), modifier = Modifier.weight(1f), colors = ButtonDefaults.buttonColors(containerColor = GreenPrimary)) { Text("保存并训练") }
            }
        }
    }
}

private fun decodeUri(context: Context, uri: Uri): Bitmap? = runCatching {
    val cr = context.contentResolver
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    cr.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
    if (bounds.outWidth <= 0) return@runCatching null
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 2000) sample *= 2
    val bmp = cr.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) } ?: return@runCatching null
    val rot = runCatching {
        cr.openInputStream(uri)?.use { input ->
            com.lizard.errorpicker.domain.imaging.ImageOrientation.exifOrientationToRotation(
                ExifInterface(input).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
            )
        } ?: 0
    }.getOrDefault(0)
    if (rot == 0) bmp else Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, android.graphics.Matrix().apply { postRotate(rot.toFloat()) }, true)
}.getOrNull()
