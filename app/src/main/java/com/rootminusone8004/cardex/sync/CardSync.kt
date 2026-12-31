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

/**
 * Runs card sync for the app: connecting, pulling and pushing on request, and syncing in the
 * background. Background sync never pushes deletions made on this device: they need the user,
 * and the phone's screen lock, on a manual push.
 */
object CardSync {

    /** JGit needs Java APIs that arrived in Android 8.0. */
    val supported: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O

    const val WORK_AUTO = "cardex-sync-auto"
    private const val AUTO_DELAY_SECONDS = 15L

    private val mutex = Mutex()

    class Setup(
        val url: String,
        val branch: String,
        val username: String,
        val token: String,
        /** Null to keep the cards in the repository unencrypted. */
        val passphrase: CharArray?,
    )

    /**
     * First sync with a repository; remembers it (and the derived key, not the passphrase) if
     * it works. Without a passphrase the cards are kept unencrypted.
     */
    suspend fun connect(context: Context, setup: Setup): SyncOutcome {
        val source = setup.passphrase?.let { KeySource.Passphrase(it) } ?: KeySource.None
        val outcome = try {
            run(
                context, setup.url, setup.branch, setup.username, setup.token,
                source, SyncMode.BOTH_KEEP_DELETIONS,
            )
        } finally {
            setup.passphrase?.fill('\u0000')
        }
        val settings = SyncSettings(context)
        settings.connect(setup.url, setup.branch, setup.username, setup.token, outcome.key)
        settings.recordSuccess(System.currentTimeMillis(), outcome)
        return outcome
    }

    /** Brings the repository's cards to this device, restoring cards deleted here but not pushed. */
    suspend fun pull(context: Context): SyncOutcome = run(context, SyncMode.PULL)

    /**
     * Sends this device's changes to the repository. If cards deleted here would be deleted
     * there too, [confirmDeletions] is asked first with their names; no means nothing is sent.
     */
    suspend fun push(context: Context, confirmDeletions: suspend (List<String>) -> Boolean): SyncOutcome =
        run(context, SyncMode.push(confirmDeletions))

    /** Pulls, then pushes everything but deletions. */
    suspend fun syncKeepingDeletions(context: Context): SyncOutcome = run(context, SyncMode.BOTH_KEEP_DELETIONS)

    /** Runs [mode] against the connected repository, recording how it went. */
    private suspend fun run(context: Context, mode: SyncMode): SyncOutcome {
        val settings = SyncSettings(context)
        val token = settings.token
        val source = if (settings.encrypted) settings.key?.let { KeySource.Stored(it) } else KeySource.None
        if (!settings.connected || source == null || token == null) {
            throw SyncException(SyncException.Reason.PASSPHRASE_CHANGED, "Not connected")
        }
        try {
            val outcome = run(context, settings.url, settings.branch, settings.username, token, source, mode)
            settings.recordSuccess(System.currentTimeMillis(), outcome)
            return outcome
        } catch (e: SyncException) {
            if (e.reason != SyncException.Reason.CANCELLED) settings.recordFailure(e)
            throw e
        }
    }

    private suspend fun run(
        context: Context, url: String, branch: String, username: String, token: String,
        source: KeySource, mode: SyncMode,
    ): SyncOutcome = mutex.withLock {
        AndroidGit.init()
        val app = context.applicationContext as CardexApp
        val engine = GitSync(
            dir = repoDir(context),
            remote = SyncRemote(url, branch, UsernamePasswordCredentialsProvider(username, token)),
            store = RoomSyncStore(app.database.cardDao(), app.repository.imageDir),
        )
        engine.run(source, mode)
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

    /** Stops syncing and forgets the repository, token and key. Cards stay on the device. */
    fun disconnect(context: Context) {
        WorkManager.getInstance(context).apply {
            cancelUniqueWork(LEGACY_WORK_NOW)
            cancelUniqueWork(WORK_AUTO)
        }
        SyncSettings(context).clear()
        File(context.filesDir, "sync").deleteRecursively()
    }

    /** Manual sync ran as work before pull and push replaced it. */
    private const val LEGACY_WORK_NOW = "cardex-sync"

    private fun repoDir(context: Context) = File(context.filesDir, "sync/repo")

    private fun online() = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
}

class SyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        if (!CardSync.supported || !SyncSettings(applicationContext).connected) return Result.success()
        return try {
            CardSync.syncKeepingDeletions(applicationContext)
            Result.success()
        } catch (e: SyncException) {
            if (e.reason in RETRYABLE && runAttemptCount < 3) Result.retry() else Result.failure()
        }
    }

    private companion object {
        val RETRYABLE = setOf(SyncException.Reason.NETWORK, SyncException.Reason.BUSY)
    }
}
