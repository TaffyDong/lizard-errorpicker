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
    val message: String? = null
)

class CameraViewModel(app: Application) : AndroidViewModel(app) {

    private val repository = (app as App).repository
    private val pipeline = RecognitionPipeline(app)

    var state by mutableStateOf(CameraUiState())

    /** 相册 / 批量导入 Uri -> 复制到 App 私有目录 */
    fun onUriPicked(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            val dir = File(getApplication<Application>().filesDir, "captures").apply { mkdirs() }
            val target = File(dir, "capture_${System.currentTimeMillis()}.jpg")
            runCatching {
                getApplication<Application>().contentResolver.openInputStream(uri)?.use { input ->
                    target.outputStream().use { out -> input.copyTo(out) }
                }
            }
            state = state.copy(imagePath = target.absolutePath, doneDraftId = null, message = null)
        }
    }

    /** 拍照返回的位图 */
    fun onBitmap(bitmap: Bitmap) {
        val dir = File(getApplication<Application>().filesDir, "captures").apply { mkdirs() }
        val target = File(dir, "capture_${System.currentTimeMillis()}.jpg")
        target.outputStream().use { out -> bitmap.compress(Bitmap.CompressFormat.JPEG, 92, out) }
        state = state.copy(imagePath = target.absolutePath, doneDraftId = null, message = null)
    }

    fun reset() {
        state = CameraUiState()
    }

    /** 识别：检测红圈 -> 识别题号 -> 裁剪题目，保存草稿后回调 draftId */
    fun recognize(childId: String, subject: String, onDone: (String?) -> Unit) {
        val path = state.imagePath ?: run { onDone(null); return }
        viewModelScope.launch {
            state = state.copy(running = true, step = 0, statusText = "检测红圈…", message = null)
            delay(250)
            state = state.copy(step = 1, statusText = "识别题号…")
            val bitmap = withContext(Dispatchers.IO) { BitmapFactory.decodeFile(path) }
            val result = if (bitmap != null) withContext(Dispatchers.Default) { pipeline.process(bitmap) }
            else null
            state = state.copy(step = 2, statusText = "裁剪题目…")
            delay(200)
            if (result == null) {
                state = state.copy(running = false, message = "无法读取照片，请重试或手动录入")
                onDone(null)
                return@launch
            }
            val draftId = UUID.randomUUID().toString()
            DraftStore.save(
                getApplication(),
                DraftBundle(
                    draftId = draftId,
                    childId = childId,
                    subject = subject,
                    imagePath = path,
                    message = result.message,
                    qualityProblems = result.quality.problems(),
                    circleCount = result.circleCount,
                    drafts = result.drafts
                )
            )
            state = state.copy(running = false, doneDraftId = draftId, message = result.message)
            onDone(draftId)
        }
    }
}
