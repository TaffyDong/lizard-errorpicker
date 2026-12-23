package com.lizard.errorpicker.work

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import java.util.UUID
import java.util.concurrent.TimeUnit

/** 识别任务调度器：唯一任务名 + 指数退避重试 */
object WorkScheduler {

    fun enqueueRecognition(
        context: Context,
        imagePath: String,
        childId: String,
        subject: String,
        draftId: String = UUID.randomUUID().toString()
    ): String {
        val request = OneTimeWorkRequestBuilder<RecognitionWorker>()
            .setInputData(
                workDataOf(
                    RecognitionWorker.KEY_IMAGE to imagePath,
                    RecognitionWorker.KEY_CHILD to childId,
                    RecognitionWorker.KEY_SUBJECT to subject,
                    RecognitionWorker.KEY_DRAFT to draftId
                )
            )
            .setConstraints(Constraints.Builder().build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.SECONDS)
            .addTag("recognition")
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(
            "recognition_$draftId",
            ExistingWorkPolicy.REPLACE,
            request
        )
        return draftId
    }
}
