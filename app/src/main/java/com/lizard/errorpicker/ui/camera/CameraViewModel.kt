package com.lizard.errorpicker.ui.camera

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.lizard.errorpicker.App
import com.lizard.errorpicker.data.model.NormRect
import com.lizard.errorpicker.domain.crop.BitmapCropper
import com.lizard.errorpicker.domain.imaging.ImageOrientation
import com.lizard.errorpicker.domain.pipeline.RecognitionPipeline
import com.lizard.errorpicker.work.DraftBundle
import com.lizard.errorpicker.work.DraftStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

data class CameraUiState(
    val imagePath: String? = null,
    val running: Boolean = false,
    val step: Int = 0,
    val statusText: String = "",
    val doneDraftId: String? = null,
    val message: String? = null,
    /** 本次识别的范围（整图归一化 0..1）；null 表示整张图 */
    val recognitionRange: NormRect? = null
)

class CameraViewModel(app: Application) : AndroidViewModel(app) {

    private val repository = (app as App).repository
    private val pipeline = RecognitionPipeline(app)

    var state by mutableStateOf(CameraUiState())

    /** 相册 / 批量导入 Uri -> 复制到 App 私有目录（全分辨率拷贝） */
    fun onUriPicked(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            val dir = File(getApplication<Application>().filesDir, "captures").apply { mkdirs() }
            val target = File(dir, "capture_${System.currentTimeMillis()}.jpg")
            runCatching {
                getApplication<Application>().contentResolver.openInputStream(uri)?.use { input ->
                    target.outputStream().use { out -> input.copyTo(out) }
                }
            }
            state = state.copy(imagePath = target.absolutePath, doneDraftId = null, message = null, recognitionRange = null)
        }
    }

    /** 系统相机（TakePicture）全分辨率拍照 */
    fun onCapturedImage(file: File) {
        state = state.copy(imagePath = file.absolutePath, doneDraftId = null, message = null, recognitionRange = null)
    }

    fun reset() {
        state = CameraUiState()
    }

    /** 设置本次识别范围（不改原图） */
    fun setRecognitionRange(range: NormRect?) {
        state = state.copy(recognitionRange = range, message = if (range != null) "已框选识别范围（仅本次识别）" else null)
    }

    fun clearRecognitionRange() {
        state = state.copy(recognitionRange = null)
    }

    /** 把照片实际裁剪为选区（裁剪后照片成为新的识别/确认源） */
    fun cropPhoto(range: NormRect) {
        val path = state.imagePath ?: return
        viewModelScope.launch {
            val bmp = withContext(Dispatchers.IO) { decodeSampled(path, maxSide = 3000) }
            if (bmp == null) { state = state.copy(message = "无法读取照片"); return@launch }
            val cropped = runCatching { BitmapCropper.cropRect(bmp, range) }.getOrNull()
            if (cropped == null) { state = state.copy(message = "裁剪失败，请重试"); return@launch }
            val dir = File(getApplication<Application>().filesDir, "captures").apply { mkdirs() }
            val target = File(dir, "crop_${System.currentTimeMillis()}.jpg")
            withContext(Dispatchers.IO) {
                target.outputStream().use { cropped.compress(Bitmap.CompressFormat.JPEG, 92, it) }
            }
            val old = File(path)
            state = state.copy(imagePath = target.absolutePath, doneDraftId = null, message = "已裁剪照片", recognitionRange = null)
            if (old.exists() && old.absolutePath != target.absolutePath) old.delete()
        }
    }

    /** 识别：检测红圈 -> 识别题号 -> 裁剪题目，保存草稿后回调 draftId */
    fun recognize(childId: String, subject: String, onDone: (String?) -> Unit) {
        val path = state.imagePath ?: run { onDone(null); return }
        val range = state.recognitionRange
        viewModelScope.launch {
            state = state.copy(running = true, step = 0, statusText = "检测红圈…", message = null)
            delay(250)
            state = state.copy(step = 1, statusText = "识别题号…")
            // 有框选范围时用更高分辨率解码，保证裁剪出的确认图清晰
            val decodeMax = if (range != null) 2000 else 1600
            val bitmap = withContext(Dispatchers.IO) { decodeSampled(path, decodeMax) }
            var sourcePath = path
            var processBitmap: Bitmap? = bitmap
            if (bitmap != null && range != null) {
                val cropped = runCatching { BitmapCropper.cropRect(bitmap, range) }.getOrNull()
                if (cropped != null) {
                    // 以“框选出的子图”作为本次识别与确认的源：确认页只显示框选区域，
                    // 且不改动/不删除原图文件（原图 path 不变，仅本次使用子图）。
                    val dir = File(getApplication<Application>().filesDir, "captures").apply { mkdirs() }
                    val target = File(dir, "range_${System.currentTimeMillis()}.jpg")
                    withContext(Dispatchers.IO) {
                        target.outputStream().use { cropped.compress(Bitmap.CompressFormat.JPEG, 92, it) }
                    }
                    sourcePath = target.absolutePath
                    processBitmap = cropped
                }
            }
            val result = if (processBitmap != null) withContext(Dispatchers.Default) { pipeline.process(processBitmap) } else null
            state = state.copy(step = 2, statusText = "裁剪题目…")
            delay(200)
            if (result == null) {
                state = state.copy(running = false, message = "无法读取照片，请重试或手动录入")
                onDone(null)
                return@launch
            }
            val msg = if (sourcePath != path) "已按框选范围识别：" + result.message else result.message
            val draftId = UUID.randomUUID().toString()
            DraftStore.save(
                getApplication(),
                DraftBundle(
                    draftId = draftId,
                    childId = childId,
                    subject = subject,
                    imagePath = sourcePath,
                    message = msg,
                    qualityProblems = result.quality.problems(),
                    circleCount = result.circleCount,
                    drafts = result.drafts
                )
            )
            state = state.copy(running = false, doneDraftId = draftId, message = msg)
            onDone(draftId)
        }
    }

    /** 采样解码（仅用于识别/裁剪，避免超大照片 OOM）；应用 EXIF 方向。 */
    private fun decodeSampled(path: String, maxSide: Int = 1600) = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > maxSide) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        val bmp = BitmapFactory.decodeFile(path, opts) ?: return@runCatching null
        ImageOrientation.applyExifOrientation(bmp, path)
    }.getOrNull()
}
