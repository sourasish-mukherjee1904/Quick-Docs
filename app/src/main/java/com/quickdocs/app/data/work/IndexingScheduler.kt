package com.quickdocs.app.data.work

import android.content.Context
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

data class IndexingProgressState(
    val isRunning: Boolean = false,
    val statusText: String? = null,
    val processed: Int = 0,
    val total: Int = 0,
)

class IndexingScheduler(context: Context) {

    private val workManager = WorkManager.getInstance(context.applicationContext)

    fun enqueueIncrementalIndexing(replaceIfFinished: Boolean = false) {
        val request = OneTimeWorkRequestBuilder<DocumentIndexingWorker>().build()
        workManager.enqueueUniqueWork(
            DocumentIndexingWorker.UNIQUE_WORK_NAME,
            if (replaceIfFinished) ExistingWorkPolicy.APPEND_OR_REPLACE else ExistingWorkPolicy.KEEP,
            request,
        )
    }

    fun observeProgress(): Flow<IndexingProgressState> {
        return workManager.getWorkInfosForUniqueWorkFlow(DocumentIndexingWorker.UNIQUE_WORK_NAME)
            .map { infos ->
                val active = infos.firstOrNull {
                    it.state == WorkInfo.State.RUNNING || it.state == WorkInfo.State.ENQUEUED
                }
                if (active == null) {
                    IndexingProgressState(isRunning = false)
                } else {
                    val progress = active.progress
                    IndexingProgressState(
                        isRunning = true,
                        statusText = progress.getString(DocumentIndexingWorker.KEY_STATUS_TEXT)
                            ?: "Preparing background indexing...",
                        processed = progress.getInt(DocumentIndexingWorker.KEY_PROCESSED, 0),
                        total = progress.getInt(DocumentIndexingWorker.KEY_TOTAL, 0),
                    )
                }
            }
    }
}
