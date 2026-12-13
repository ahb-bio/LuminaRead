package br.com.luminaread.di

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.work.*
import br.com.luminaread.data.*
import br.com.luminaread.BuildConfig
import java.util.concurrent.TimeUnit

class Lumina:Application() {
    val dao by lazy { Room.databaseBuilder(this,Local::class.java,"lumina.db").addMigrations(migrateHistory).build().library() }
    val api by lazy { Google(this) }
    val drive by lazy { Drive(this,api,dao) }
    val accounts by lazy { Accounts(this,dao) }
    val covers by lazy { Covers(this,api,drive) }
    override fun onCreate() {
        super.onCreate()
        restoreCloud(this)
        val task=PeriodicWorkRequestBuilder<Sync>(12,TimeUnit.HOURS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build()
        WorkManager.getInstance(this).enqueueUniquePeriodicWork("catalog",ExistingPeriodicWorkPolicy.KEEP,task)
    }
}
class Sync(context:Context, params:WorkerParameters):CoroutineWorker(context,params) {
    override suspend fun doWork():Result {
        val app=applicationContext as Lumina
        val cloud=runCatching { app.accounts.sync() }
        val catalog=runCatching { app.drive.refresh() }
        return if((cloud.isFailure || catalog.isFailure) && runAttemptCount<3) Result.retry()
            else Result.success()
    }
}



