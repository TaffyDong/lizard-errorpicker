package com.lizard.errorpicker.work

import android.content.Context
import android.graphics.BitmapFactory
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.lizard.errorpicker.domain.imaging.ImageOrientation
import com.lizard.errorpicker.domain.pipeline.RecognitionPipeline

/**
 * 后台识别任务（WorkManager）：
 *  - 输入：原图路径、childId、subject、draftId
 *  - 流程：解码 -> 识别流水线 -> 保存草稿（失败也保留草稿与原图）
 *  - 失败返回 Result.retry()，由 WorkScheduler 配置退避重试
 */
class RecognitionWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val imagePath = inputData.getString(KEY_IMAGE) ?: return Result.failure()
        val childId = inputData.getString(KEY_CHILD) ?: ""
        val subject = inputData.getString(KEY_SUBJECT) ?: "数学"
        val draftId = inputData.getString(KEY_DRAFT) ?: "draft_${System.currentTimeMillis()}"

        return try {
            val bitmap = BitmapFactory.decodeFile(imagePath)
                ?.let { ImageOrientation.applyExifOrientation(it, imagePath) }
                ?: return Result.failure(workDataOf(KEY_ERROR to "无法读取图片"))
            val result = RecognitionPipeline(applicationContext).process(bitmap)
            DraftStore.save(
                applicationContext,
                DraftBundle(
                    draftId = draftId,
                    childId = childId,
                    subject = subject,
                    imagePath = imagePath,
                    message = result.message,
                    qualityProblems = result.quality.problems(),
                    circleCount = result.circleCount,
                    drafts = result.drafts
                )
            )
            bitmap.recycle()
            Result.success(workDataOf(KEY_DRAFT to draftId, KEY_COUNT to result.drafts.size))
        } catch (e: Throwable) {
            Log.e("RecognitionWorker", "识别失败，保留草稿", e)
            // 失败保留草稿：写入一个空草稿记录，保留原图路径
            DraftStore.save(
                applicationContext,
                DraftBundle(
                    draftId = draftId,
                    childId = childId,
                    subject = subject,
                    imagePath = imagePath,
                    message = "识别失败：${e.message ?: "未知错误"}，可重试或手动圈选",
                    qualityProblems = emptyList(),
                    circleCount = 0,
                    drafts = emptyList()
                )
            )
            if (runAttemptCount < 2) Result.retry() else Result.failure(workDataOf(KEY_ERROR to (e.message ?: "")))
        }
    }

    companion object {
        const val KEY_IMAGE = "image_path"
        const val KEY_CHILD = "childId"
        const val KEY_SUBJECT = "subject"
        const val KEY_DRAFT = "draftId"
        const val KEY_COUNT = "count"
        const val KEY_ERROR = "error"
    }
}
