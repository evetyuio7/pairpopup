package dev.luma.router

import android.app.Application
import androidx.work.*
import dev.luma.router.data.Repository
import java.util.concurrent.TimeUnit

class Luma:Application() {
    // One graph per process. Explicit construction keeps the router and summaries free
    // of Android lifecycle objects and lets workers share the same send mutex as the UI.
    lateinit var repo:Repository
        private set
    override fun onCreate() {
        super.onCreate()
        repo=Repository(this)
        repo.start()
        WorkManager.getInstance(this).enqueueUniquePeriodicWork("budget-check",ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<ResetWorker>(15,TimeUnit.MINUTES).build())
    }
}
class ResetWorker(ctx:android.content.Context,params:WorkerParameters):CoroutineWorker(ctx,params) {
    override suspend fun doWork():Result {
        val r=(applicationContext as Luma).repo
        r.dispatcher.drain()
        return Result.success()
    }
}
