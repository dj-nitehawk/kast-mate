package com.djnitehawk.kcalc

import android.accounts.AccountManager
import android.app.Activity
import android.content.ActivityNotFoundException
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

private enum class BackupAction { Restore, Upload, Enable }

@Composable
internal fun BackupDialog(
    backup: BackupStore,
    budget: BudgetStore,
    calc: CalcStore,
    onRestored: () -> Unit,
    onDismiss: () -> Unit,
) {
    var status by remember { mutableStateOf(backup.status) }
    var confirming by remember { mutableStateOf<BackupAction?>(null) }
    var busy by remember { mutableStateOf(false) }
    var reconnect by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var pendingAccount by rememberSaveable { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    fun runAction(action: suspend () -> Unit) {
        if (busy) return
        busy = true
        reconnect = false
        message = null
        scope.launch {
            try {
                action()
            } catch (e: CancellationException) {
                throw e
            } catch (_: BackupChanged) {
                message = "Your data changed. Review the latest backup before trying again."
            } catch (_: InvalidBackup) {
                message = "This backup is damaged or requires a different app version. Your data hasn’t changed."
            } catch (_: DriveApiDisabled) {
                message = "Enable the Google Drive API in this app’s Google Cloud project, then try again."
            } catch (_: DriveTokenRejected) {
                reconnect = true
                message = "Google Drive rejected this app’s authorization. Check the Android OAuth client and reconnect."
            } catch (_: DriveConsent) {
                reconnect = true
                message = "Reconnect to Google Drive to continue."
            } catch (_: Exception) {
                reconnect = true
                message = "Couldn’t complete the operation. Check your connection and Google Drive access."
            } finally {
                status = backup.status
                busy = false
            }
        }
    }

    val consent = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        val account = pendingAccount
        pendingAccount = null
        if (result.resultCode == Activity.RESULT_OK && account != null) {
            runAction { backup.connect(account) }
        }
    }

    fun connect(account: String) = runAction {
        try {
            backup.connect(account)
        } catch (e: DriveConsent) {
            pendingAccount = account
            consent.launch(IntentSenderRequest.Builder(e.prompt).build())
        }
    }

    val chooser = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            result.data?.getStringExtra(AccountManager.KEY_ACCOUNT_NAME)?.let { connect(it) }
        }
    }

    LaunchedEffect(backup) {
        if (pendingAccount == null) status.account?.let { runAction { backup.connect(it) } }
    }

    fun perform(action: BackupAction) {
        confirming = null
        runAction {
            if (action == BackupAction.Restore) {
                backup.restore(status, budget, calc)
                onRestored()
                message = "Backup restored."
            } else {
                backup.backUp(status, enable = action == BackupAction.Enable)
                message = "Backup saved."
            }
        }
    }

    val account = status.account
    val date = status.file?.let { DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(it.modified)) }
    val confirm = confirming
    if (confirm != null) {
        val restore = confirm == BackupAction.Restore
        CompactAlertDialog(
            onDismissRequest = { confirming = null },
            title = if (restore) "Restore Backup?" else "Replace Backup?",
            confirmButton = {
                TextButton(onClick = { perform(confirm) }) {
                    Text(if (restore) "Restore" else "Replace", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { confirming = null }) { Text("Cancel") } },
        ) {
            Text(
                if (restore) "The backup from $date will replace both budgets, expenses, categories and calculator settings on this phone."
                else "This phone’s data will replace the only backup in $account from $date.",
            )
        }
        return
    }

    CompactAlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = "Backup & Restore",
        confirmButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text("Close") } },
        dismissButton = {
            if (account != null) {
                TextButton(onClick = { runAction { backup.disconnect() } }, enabled = !busy) { Text("Disconnect") }
            }
        },
    ) {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (account == null) {
                Text("Save both budgets, expenses, categories and calculator settings to Google Drive. Each backup replaces the previous one.")
                Button(
                    onClick = {
                        val intent = AccountManager.newChooseAccountIntent(null, null, arrayOf("com.google"), null, null, null, null)
                        try {
                            chooser.launch(intent)
                        } catch (_: ActivityNotFoundException) {
                            message = "Google account selection is unavailable on this device."
                        }
                    },
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Connect Google Drive") }
            } else {
                Text(account, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                Text(if (date == null) "No backup found" else "Last backup · $date")
                if (date != null && !status.accepted) {
                    Text("A backup was found. Restore it or confirm replacement before daily backups can start.")
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Automatic Backup", Modifier.weight(1f))
                    Switch(
                        checked = status.automatic,
                        onCheckedChange = { enabled ->
                            if (!enabled) runAction { backup.disable() }
                            else if (date != null && !status.accepted) confirming = BackupAction.Enable
                            else perform(BackupAction.Enable)
                        },
                        enabled = !busy,
                        modifier = Modifier.semantics { contentDescription = "Automatic Backup" },
                    )
                }
                Text("Back up now and then once a day when online. Only the latest copy is available.")
                Button(
                    onClick = {
                        if (date != null && !status.accepted) confirming = BackupAction.Upload
                        else perform(BackupAction.Upload)
                    },
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Back Up Now") }
                OutlinedButton(
                    onClick = { confirming = BackupAction.Restore },
                    enabled = date != null && !busy,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Restore Backup") }
            }
            if (busy) {
                Text("Connecting to Google Drive…")
            } else {
                message?.let { Text(it) }
                if (status.failed) Text("The last automatic backup failed.", color = MaterialTheme.colorScheme.error)
                if (account != null && (status.failed || reconnect)) {
                    TextButton(onClick = { connect(account) }) { Text("Reconnect") }
                }
            }
        }
    }
}
