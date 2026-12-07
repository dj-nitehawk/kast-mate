package com.djnitehawk.kcalc

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.annotation.VisibleForTesting

private const val KAST_PACKAGE = "com.kastfinance.app"
private const val CHANNEL_ID = "kast_transactions"
private const val ACTION_ADD = "com.djnitehawk.kcalc.ADD_EXPENSE"
private const val ACTION_IGNORE = "com.djnitehawk.kcalc.IGNORE_EXPENSE"
private const val EXTRA_ID = "id"
private const val EXTRA_CENTS = "cents"
private const val EXTRA_DESCRIPTION = "description"
private const val EXTRA_TIME = "time"
private const val EXTRA_KEY = "key"
private const val LAST_POST_TIME = "lastPostTime"

/** Matches e.g. "$8.12 spent at UBER EATS" in a KAST transaction notification. */
private val spentPattern = Regex("""\$([\d,]+(?:\.\d{1,2})?) spent at (.+)""")

/**
 * A KAST notification, or a test one posted over adb with
 * `adb shell "cmd notification post -t KAST <tag> '\$8.12 spent at Test Cafe'"`.
 * Only adb can post as the shell, so this lets any build be tested without a real purchase.
 */
private fun isKast(sbn: StatusBarNotification) = sbn.packageName == KAST_PACKAGE ||
    sbn.packageName == "com.android.shell" && sbn.notification.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString() == "KAST"

/** Watches KAST notifications and asks whether each purchase should be added to the budget. */
class KastListener : NotificationListenerService() {
    companion object {
        /** Only a connected listener may cancel another app's notifications. */
        @VisibleForTesting
        internal var connected: KastListener? = null

        /** Dismisses KAST's notification [key] when the listener is connected; best effort otherwise. */
        fun cancelKast(key: String) {
            connected?.cancelNotification(key)
        }
    }

    override fun onListenerDisconnected() {
        connected = null
    }

    // Notifications posted while kCalc's process was dead (e.g. killed by the OEM's clear-all) never reach
    // onNotificationPosted, so catch up on KAST ones newer than the last one seen.
    override fun onListenerConnected() {
        connected = this
        val lastSeen = listenerState(this).getLong(LAST_POST_TIME, 0)
        activeNotifications.orEmpty()
            .filter { isKast(it) && it.postTime > lastSeen }
            .sortedBy { it.postTime }
            .forEach(::onNotificationPosted)
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (!isKast(sbn)) return
        val state = listenerState(this)
        if (sbn.postTime > state.getLong(LAST_POST_TIME, 0)) {
            state.edit().putLong(LAST_POST_TIME, sbn.postTime).apply()
        }
        val extras = sbn.notification.extras
        val text = listOf(Notification.EXTRA_TEXT, Notification.EXTRA_BIG_TEXT)
            .joinToString("\n") { extras.getCharSequence(it)?.toString().orEmpty() }
        val match = spentPattern.find(text) ?: return
        // Past isMoneyInput's cap the cents would overflow, and $0 has nothing to add.
        val cents = match.groupValues[1].replace(",", "").takeIf(::isMoneyInput)?.let(::parseMoney)?.takeIf { it > 0 } ?: return
        promptExpense(cents, match.groupValues[2].trim(), sbn.postTime, sbn.key)
    }

    private fun promptExpense(cents: Long, description: String, time: Long, key: String) {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "KAST transactions", NotificationManager.IMPORTANCE_HIGH)
        )
        // An update or repost of KAST's notification keeps its key but not its postTime, so it reuses the prompt.
        val id = "$cents|$description|$key".hashCode()
        prompts(this).edit().putBoolean(id.toString(), true).apply()

        fun pendingIntent(action: String): PendingIntent {
            val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            // Add opens kCalc, which adds the expense. Ignore just dismisses the prompt in the background.
            val target = if (action == ACTION_ADD) MainActivity::class.java else ExpensePromptReceiver::class.java
            val intent = Intent(this, target)
                .setAction(action)
                .putExtra(EXTRA_ID, id)
                .putExtra(EXTRA_CENTS, cents)
                .putExtra(EXTRA_DESCRIPTION, description)
                .putExtra(EXTRA_TIME, time)
                .putExtra(EXTRA_KEY, key)
            return if (action == ACTION_ADD) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                PendingIntent.getActivity(this, id, intent, flags)
            } else {
                PendingIntent.getBroadcast(this, id, intent, flags)
            }
        }

        val ignore = pendingIntent(ACTION_IGNORE)

        val notification = Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_wallet)
            .setContentTitle("Add ${formatMoney(cents)} expense?")
            .setContentText(description)
            .setWhen(time)
            .setShowWhen(true)
            .addAction(Notification.Action.Builder(null, "Add", pendingIntent(ACTION_ADD)).build())
            .addAction(Notification.Action.Builder(null, "Ignore", ignore).build())
            .setDeleteIntent(ignore) // swiping the prompt away counts as Ignore
            .build()
        manager.notify(id, notification)
    }
}

/** Handles Ignore (button or swipe) on the prompt posted by [KastListener]. */
class ExpensePromptReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        handleExpensePrompt(context, intent, rate = null) // Ignore never adds an expense
    }
}

/** Prompts still waiting for Add / Ignore, keyed by prompt id. */
private fun prompts(context: Context) = context.getSharedPreferences("kast_prompts", Context.MODE_PRIVATE)

/** [KastListener] bookkeeping: [LAST_POST_TIME] of the newest KAST notification seen. */
private fun listenerState(context: Context) = context.getSharedPreferences("kast_listener", Context.MODE_PRIVATE)

/**
 * Applies an Add / Ignore on a [KastListener] prompt: Add records the expense, both dismiss the prompt and
 * KAST's notification.
 * Each prompt is answered once, because Android can redeliver an old Add intent (e.g. when relaunching
 * kCalc's task), sometimes without its extras. Returns the expense if one was added, recorded with [rate].
 */
fun handleExpensePrompt(context: Context, intent: Intent, rate: ExpenseRate?): Expense? {
    if (intent.action != ACTION_ADD && intent.action != ACTION_IGNORE) return null
    val id = intent.getIntExtra(EXTRA_ID, 0)
    context.getSystemService(NotificationManager::class.java).cancel(id)
    val prompts = prompts(context)
    if (!prompts.contains(id.toString())) return null
    prompts.edit().remove(id.toString()).apply()
    intent.getStringExtra(EXTRA_KEY)?.let(KastListener::cancelKast)
    if (intent.action != ACTION_ADD) return null
    return BudgetStore.get(context).addExpense(
        intent.getLongExtra(EXTRA_CENTS, 0),
        intent.getStringExtra(EXTRA_DESCRIPTION).orEmpty(),
        rate,
        intent.getLongExtra(EXTRA_TIME, System.currentTimeMillis()),
    )
}
