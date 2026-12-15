package com.djnitehawk.kcalc

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

private const val WORK = "drive-backup"
private val backupLock = Mutex()

internal data class BackupStatus(
    val account: String?,
    val file: DriveFile?,
    val accepted: Boolean,
    val automatic: Boolean,
    val failed: Boolean,
)

internal class BackupChanged : Exception()

/** UI and worker share the lock. Capture and restore on Main, between complete ledger edits. */
internal class BackupStore(
    context: Context,
    private val drive: (String) -> DriveBackup = { authorizeDrive(context.applicationContext, it) },
) {
    private val app = context.applicationContext
    private val prefs = app.getSharedPreferences("backup", Context.MODE_PRIVATE)

    val status: BackupStatus
        get() = BackupStatus(
            prefs.getString("account", null),
            prefs.getString("id", null)?.let {
                DriveFile(it, prefs.getLong("modified", 0), prefs.getString("checksum", "")!!)
            },
            prefs.getBoolean("accepted", false),
            prefs.getBoolean("automatic", false),
            prefs.getBoolean("failed", false),
        )

    private fun rememberFile(account: String, file: DriveFile?, accepted: Boolean) {
        prefs.edit()
            .putString("account", account)
            .putString("id", file?.id)
            .putLong("modified", file?.modified ?: 0)
            .putString("checksum", file?.checksum)
            .putBoolean("accepted", accepted)
            .apply()
    }

    suspend fun connect(account: String) = backupLock.withLock {
        val file = withContext(Dispatchers.IO) {
            try {
                drive(account).find()
            } catch (_: DriveTokenRejected) {
                // Retry only this read, once, after the rejected token has been cleared.
                drive(account).find()
            }
        }
        val old = status
        val accepted = old.account == account && old.file == file && old.accepted
        if (!accepted && old.automatic) schedule(false)
        rememberFile(account, file, accepted)
    }

    suspend fun disconnect() = backupLock.withLock {
        if (status.automatic) schedule(false)
        prefs.edit().clear().apply()
    }

    suspend fun disable() = backupLock.withLock { schedule(false) }

    private fun schedule(enabled: Boolean) {
        val manager = WorkManager.getInstance(app)
        if (enabled) {
            val request = PeriodicWorkRequestBuilder<BackupWorker>(1, TimeUnit.DAYS)
                .setInitialDelay(1, TimeUnit.DAYS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            manager.enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.KEEP, request)
        } else {
            manager.cancelUniqueWork(WORK)
        }
        prefs.edit().putBoolean("automatic", enabled).putBoolean("failed", false).apply()
    }

    // Never silently overwrite a backup from another device or restore a different file than the one shown.
    private suspend fun checkedDrive(expected: BackupStatus): DriveBackup {
        val account = checkNotNull(expected.account)
        if (status != expected) throw BackupChanged()
        val (client, file) = withContext(Dispatchers.IO) {
            val client = drive(account)
            client to client.find()
        }
        if (file != expected.file) {
            rememberFile(account, file, accepted = false)
            if (expected.automatic) schedule(false)
            throw BackupChanged()
        }
        return client
    }

    suspend fun backUp(expected: BackupStatus, enable: Boolean) = backupLock.withLock {
        upload(expected)
        if (enable) schedule(true)
    }

    private suspend fun upload(expected: BackupStatus) {
        val client = checkedDrive(expected)
        val data = BackupData.capture(app)
        val file = withContext(Dispatchers.IO) { client.upload(expected.file, data) }
        rememberFile(checkNotNull(expected.account), file, accepted = true)
        prefs.edit().putBoolean("failed", false).apply()
    }

    suspend fun automaticBackup(): Boolean = backupLock.withLock {
        val current = status
        if (!current.automatic || !current.accepted || current.file == null) return true
        try {
            upload(current)
            true
        } catch (e: CancellationException) {
            throw e
        } catch (_: BackupChanged) {
            true // Already paused for review.
        } catch (_: Exception) {
            prefs.edit().putBoolean("failed", true).apply()
            false
        }
    }

    suspend fun restore(expected: BackupStatus, budget: BudgetStore, calc: CalcStore) = backupLock.withLock {
        val ledger = app.getSharedPreferences("budget", Context.MODE_PRIVATE)
        val before = ledger.all
        val client = checkedDrive(expected)
        val data = withContext(Dispatchers.IO) { client.download(checkNotNull(expected.file)) }
        // A KAST Add may have arrived during the download.
        if (before != ledger.all) throw BackupChanged()
        data.restore(app)
        budget.reload()
        calc.reload()
        rememberFile(checkNotNull(expected.account), expected.file, accepted = true)
        prefs.edit().putBoolean("failed", false).apply()
    }
}

class BackupWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.Main.immediate) {
        if (BackupStore(applicationContext).automaticBackup()) Result.success()
        else if (runAttemptCount < 3) Result.retry() else Result.failure()
    }
}
