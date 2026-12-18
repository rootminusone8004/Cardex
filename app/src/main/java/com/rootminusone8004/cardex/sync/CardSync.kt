package com.rootminusone8004.cardex.sync

import android.content.Context
import android.os.Build
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.rootminusone8004.cardex.CardexApp
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.eclipse.jgit.transport.UsernamePasswordCredentialsProvider
import java.io.File
import java.util.concurrent.TimeUnit

/** Runs card sync for the app: connecting, syncing on request, and in the background. */
object CardSync {

    /** JGit needs Java APIs that arrived in Android 8.0. */
    val supported: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O

    const val WORK_NOW = "cardex-sync"
    private const val WORK_AUTO = "cardex-sync-auto"
    private const val AUTO_DELAY_SECONDS = 15L

    private val mutex = Mutex()

    class Setup(
        val url: String,
        val branch: String,
        val username: String,
        val token: String,
        val passphrase: CharArray,
    )

    /** First sync with a repository; remembers it (and the derived key, not the passphrase) if it works. */
    suspend fun connect(context: Context, setup: Setup): SyncOutcome {
        val outcome = try {
            run(context, setup.url, setup.branch, setup.username, setup.token, KeySource.Passphrase(setup.passphrase))
        } finally {
            setup.passphrase.fill('\u0000')
        }
        val settings = SyncSettings(context)
        settings.connect(setup.url, setup.branch, setup.username, setup.token, outcome.key)
        settings.recordSuccess(System.currentTimeMillis(), outcome)
        return outcome
    }

    /** Syncs with the connected repository, recording how it went. */
    suspend fun sync(context: Context): SyncOutcome {
        val settings = SyncSettings(context)
        val key = settings.key
        val token = settings.token
        if (!settings.connected || key == null || token == null) {
            throw SyncException(SyncException.Reason.PASSPHRASE_CHANGED, "Not connected")
        }
        try {
            val outcome = run(context, settings.url, settings.branch, settings.username, token, KeySource.Stored(key))
            settings.recordSuccess(System.currentTimeMillis(), outcome)
            return outcome
        } catch (e: SyncException) {
            settings.recordFailure(e)
            throw e
        }
    }

    private suspend fun run(
        context: Context, url: String, branch: String, username: String, token: String, source: KeySource,
    ): SyncOutcome = mutex.withLock {
        AndroidGit.init()
        val app = context.applicationContext as CardexApp
        val engine = GitSync(
            dir = repoDir(context),
            remote = SyncRemote(url, branch, UsernamePasswordCredentialsProvider(username, token)),
            store = RoomSyncStore(app.database.cardDao(), app.repository.imageDir),
        )
        engine.sync(source)
    }

    /** Syncs soon, in the background, if automatic sync is on; repeated calls are merged. */
    fun scheduleAuto(context: Context) {
        if (!supported) return
        val settings = SyncSettings(context)
        if (!settings.connected || !settings.autoSync) return
        val request = OneTimeWorkRequestBuilder<SyncWorker>()
            .setConstraints(online())
            .setInitialDelay(AUTO_DELAY_SECONDS, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(WORK_AUTO, ExistingWorkPolicy.REPLACE, request)
    }

    /** Syncs as soon as there is a connection. */
    fun syncNow(context: Context) {
        if (!supported || !SyncSettings(context).connected) return
        val request = OneTimeWorkRequestBuilder<SyncWorker>().setConstraints(online()).build()
        WorkManager.getInstance(context).enqueueUniqueWork(WORK_NOW, ExistingWorkPolicy.KEEP, request)
    }

    /** Stops syncing and forgets the repository, token and key. Cards stay on the device. */
    fun disconnect(context: Context) {
        WorkManager.getInstance(context).apply {
            cancelUniqueWork(WORK_NOW)
            cancelUniqueWork(WORK_AUTO)
        }
        SyncSettings(context).clear()
        File(context.filesDir, "sync").deleteRecursively()
    }

    private fun repoDir(context: Context) = File(context.filesDir, "sync/repo")

    private fun online() = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
}

class SyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        if (!CardSync.supported || !SyncSettings(applicationContext).connected) return Result.success()
        return try {
            CardSync.sync(applicationContext)
            Result.success()
        } catch (e: SyncException) {
            if (e.reason in RETRYABLE && runAttemptCount < 3) Result.retry() else Result.failure()
        }
    }

    private companion object {
        val RETRYABLE = setOf(SyncException.Reason.NETWORK, SyncException.Reason.BUSY)
    }
}
