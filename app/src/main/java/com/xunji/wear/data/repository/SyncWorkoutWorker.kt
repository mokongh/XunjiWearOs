package com.xunji.wear.data.repository

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.xunji.wear.XunjiWearApp

class SyncWorkoutWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val sessionId = inputData.getString(KEY_SESSION_ID) ?: return Result.failure()
        val app = applicationContext as XunjiWearApp
        val done = app.container.repository.syncSessionToRemote(sessionId)
        return if (done) Result.success() else Result.retry()
    }

    companion object {
        const val KEY_SESSION_ID = "session_id"
    }
}
