package com.personal.erpcollector

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import org.json.JSONObject

class UploadWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : Worker(appContext, workerParams) {

    override fun doWork(): Result {
        val url = PrefsManager.getWebhookUrl(applicationContext)
        val secret = PrefsManager.getSecretKey(applicationContext)
        val queue = PrefsManager.getPendingQueue(applicationContext)

        if (queue.isEmpty()) return Result.success()

        if (secret.isBlank()) {
            PrefsManager.appendLog(applicationContext, "대기", "system", "보안키(SECRET_KEY) 미입력")
            return Result.success()
        }

        val remaining = mutableListOf<JSONObject>()
        var hasNetworkFailure = false

        for (item in queue) {
            if (hasNetworkFailure) {
                remaining.add(item)
                continue
            }

            // Always apply latest secret key so user fixing secret key drains old queued items too
            item.put("secret", secret)

            val pkg = item.optString("packageName", "unknown")
            val title = item.optString("title", "")
            val text = item.optString("text", "")
            val summary = (if (title.isNotBlank()) "$title - " else "") + text.replace("\n", " ").take(45)

            val res = WebhookSender.send(url, item)
            PrefsManager.appendLog(
                applicationContext,
                res.statusLabel,
                pkg,
                if (res.shouldRemoveFromQueue) summary else "${res.detail} ($summary)"
            )

            if (!res.shouldRemoveFromQueue) {
                remaining.add(item)
                hasNetworkFailure = true
            }
        }

        PrefsManager.replacePendingQueue(applicationContext, remaining)
        return if (hasNetworkFailure) Result.retry() else Result.success()
    }

    companion object {
        private const val UNIQUE_WORK_NAME = "erp_upload_queue_worker"

        fun schedule(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

            val req = OneTimeWorkRequestBuilder<UploadWorker>()
                .setConstraints(constraints)
                .build()

            WorkManager.getInstance(context.applicationContext)
                .enqueueUniqueWork(UNIQUE_WORK_NAME, ExistingWorkPolicy.APPEND_OR_REPLACE, req)
        }
    }
}
