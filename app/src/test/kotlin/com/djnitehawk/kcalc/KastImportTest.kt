package com.djnitehawk.kcalc

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Intent
import android.os.Process
import android.service.notification.StatusBarNotification
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowNotificationListenerService

private const val KAST = "com.kastfinance.app"
private const val ACTION_ADD = "com.djnitehawk.kcalc.ADD_EXPENSE"
private const val ACTION_IGNORE = "com.djnitehawk.kcalc.IGNORE_EXPENSE"

class KastImportTest : AppTest() {
    private lateinit var listener: KastListener
    private val shadowListener get() = Shadow.extract<ShadowNotificationListenerService>(listener)
    private val manager get() = app.getSystemService(NotificationManager::class.java)
    private val posted get() = shadowOf(manager).allNotifications
    private var nextId = 1

    @Before
    fun createListener() {
        listener = Robolectric.setupService(KastListener::class.java)
    }

    @Suppress("DEPRECATION") // the only public constructor
    private fun sbn(
        text: String, postTime: Long = 1_000, pkg: String = KAST, id: Int = nextId++, bigText: String? = null, title: String? = null,
    ) =
        StatusBarNotification(
            pkg, pkg, id, null, 10_123, 0, 0,
            Notification.Builder(app, "kast").setContentText(text).setContentTitle(title)
                .apply { bigText?.let { setStyle(Notification.BigTextStyle().bigText(it)) } }
                .build(),
            Process.myUserHandle(), postTime,
        )

    private fun promptId(cents: Long, description: String, sbn: StatusBarNotification) = "$cents|$description|${sbn.key}".hashCode()

    private fun prompt(id: Int) = shadowOf(manager).getNotification(id)

    private fun action(prompt: Notification, title: String) = prompt.actions.first { it.title == title }.actionIntent

    private val lastPostTime get() = prefs("kast_listener").getLong("lastPostTime", 0)

    @Test
    fun promptsForAKastPurchase() {
        val sbn = sbn("$8.12 spent at UBER EATS", postTime = 5_000)
        listener.onNotificationPosted(sbn)

        val id = promptId(812, "UBER EATS", sbn)
        val prompt = prompt(id)
        assertEquals("Add $8.12 expense?", prompt.extras.getCharSequence(Notification.EXTRA_TITLE))
        assertEquals("UBER EATS", prompt.extras.getCharSequence(Notification.EXTRA_TEXT))
        assertEquals(5_000, prompt.`when`)
        assertEquals(listOf("Add", "Ignore"), prompt.actions.map { it.title })
        assertEquals("kast_transactions", prompt.channelId)
        assertEquals(NotificationManager.IMPORTANCE_HIGH, manager.getNotificationChannel("kast_transactions").importance)
        assertTrue(prefs("kast_prompts").getBoolean(id.toString(), false))
        assertEquals(5_000, lastPostTime)

        val add = shadowOf(action(prompt, "Add"))
        assertTrue(add.isActivity)
        assertTrue(add.flags and PendingIntent.FLAG_IMMUTABLE != 0)
        with(add.savedIntent) {
            assertEquals(ComponentName(app, MainActivity::class.java), component)
            assertEquals(ACTION_ADD, action)
            assertEquals(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP, flags)
            assertEquals(id, getIntExtra("id", 0))
            assertEquals(812, getLongExtra("cents", 0))
            assertEquals("UBER EATS", getStringExtra("description"))
            assertEquals(5_000, getLongExtra("time", 0))
            assertEquals(sbn.key, getStringExtra("key"))
        }
        val ignore = shadowOf(action(prompt, "Ignore"))
        assertTrue(ignore.isBroadcast)
        assertEquals(ComponentName(app, ExpensePromptReceiver::class.java), ignore.savedIntent.component)
        assertEquals(ACTION_IGNORE, ignore.savedIntent.action)
        // Swiping the prompt away counts as Ignore.
        assertEquals(action(prompt, "Ignore"), prompt.deleteIntent)
    }

    @Test
    fun promptsForAnAmountFollowedByUsd() {
        val text = "8.42 USD spent at Test Cafe"
        val sbn = sbn(text, bigText = text)
        listener.onNotificationPosted(sbn)

        assertEquals(1, posted.size)
        val prompt = prompt(promptId(842, "Test Cafe", sbn))
        assertEquals("Add $8.42 expense?", prompt.extras.getCharSequence(Notification.EXTRA_TITLE))
        assertEquals("Test Cafe", prompt.extras.getCharSequence(Notification.EXTRA_TEXT))
    }

    @Test
    fun acceptsCurrencyAndWordingVariations() {
        val purchases = listOf(
            sbn("  usd\u00a01,234.56   SPENT at Test Cafe  "),
            sbn("You spent US$1,234.56 at Test Cafe"),
            sbn("Card purchase", title = "Spent 1,234.56 USD at Test Cafe"),
            sbn("Card purchase", bigText = "Details\n1,234.56 $ spent at Test Cafe"),
        )
        for (purchase in purchases) {
            listener.onNotificationPosted(purchase)
            assertNotNull(prompt(promptId(123_456, "Test Cafe", purchase)))
        }
    }

    @Test
    fun preservesSpacesInsideTheMerchantName() {
        val merchant = "Refund\u00a0Cafe"
        val purchase = sbn("8.42\u202fUSD spent at $merchant")
        listener.onNotificationPosted(purchase)

        assertNotNull(prompt(promptId(842, merchant, purchase)))
    }

    @Test
    fun ignoresRefundsAndDeclinesAcrossNotificationFields() {
        listener.onNotificationPosted(sbn("8.42 USD spent at Store", title = "Purchase declined"))
        listener.onNotificationPosted(sbn("Card update", bigText = "Refund for\n$8.42 spent at Store"))
        listener.onNotificationPosted(sbn("Transaction reversed", title = "You spent $8.42 at Store"))
        assertTrue(posted.isEmpty())
    }

    @Test
    fun ignoresUnrelatedOrAmbiguousPurchases() {
        listOf(
            "8.42 EUR spent at Store",
            "8.42 spent at Store",
            "Refund for $8.42 spent at Store",
            "You spent CAD 8.42 at Store",
            "1,23 USD spent at Store",
            "8.421 USD spent at Store",
            "8.42 USD spent at  ",
        ).forEach { listener.onNotificationPosted(sbn(it)) }
        listener.onNotificationPosted(sbn("8.42 USD", bigText = "spent at Store"))
        assertTrue(posted.isEmpty())
    }

    @Test
    fun parsesThousandsWholeDollarsAndPadding() {
        val big = sbn("$1,234.56 spent at Store")
        val whole = sbn("$8 spent at  Cafe  ")
        listener.onNotificationPosted(big)
        listener.onNotificationPosted(whole)
        assertNotNull(prompt(promptId(123_456, "Store", big)))
        assertNotNull(prompt(promptId(800, "Cafe", whole)))
    }

    @Test
    fun readsTheExpandedText() {
        val sbn = sbn("You made a purchase", bigText = "$5.50 spent at Market")
        listener.onNotificationPosted(sbn)
        assertNotNull(prompt(promptId(550, "Market", sbn)))
    }

    @Test
    fun ignoresZeroAndOutOfRangeAmounts() {
        listener.onNotificationPosted(sbn("$0.00 spent at Card check"))
        listener.onNotificationPosted(sbn("$92,233,720,368,547,758.08 spent at Glitch"))
        assertTrue(posted.isEmpty())
        assertTrue(prefs("kast_prompts").all.isEmpty())
    }

    @Test
    fun ignoresOtherApps() {
        listener.onNotificationPosted(sbn("$8.12 spent at UBER EATS", pkg = "com.example.other"))
        assertTrue(posted.isEmpty())
        assertEquals(0, lastPostTime)
    }

    @Test
    fun acceptsAdbTestNotificationsTitledKast() {
        listener.onNotificationPosted(sbn("$8.12 spent at Test Cafe", pkg = "com.android.shell", title = "Other"))
        assertTrue(posted.isEmpty())

        val sbn = sbn("$8.12 spent at Test Cafe", pkg = "com.android.shell", title = "KAST")
        listener.onNotificationPosted(sbn)
        assertEquals("Test Cafe", prompt(promptId(812, "Test Cafe", sbn)).extras.getCharSequence(Notification.EXTRA_TEXT))

        // Caught up on when the listener connects, like KAST's own.
        val missed = sbn("$3.00 spent at Test Shop", postTime = 2_000, pkg = "com.android.shell", title = "KAST")
        shadowListener.addActiveNotification(missed)
        listener.onListenerConnected()
        assertNotNull(prompt(promptId(300, "Test Shop", missed)))
    }

    @Test
    fun otherKastNotificationsAreSeenButNotPrompted() {
        listener.onNotificationPosted(sbn("Your card was frozen", postTime = 7_000))
        assertTrue(posted.isEmpty())
        assertEquals(7_000, lastPostTime)
    }

    @Test
    fun lastPostTimeOnlyMovesForward() {
        listener.onNotificationPosted(sbn("Hello", postTime = 9_000))
        listener.onNotificationPosted(sbn("Hello", postTime = 4_000))
        assertEquals(9_000, lastPostTime)
    }

    @Test
    fun aRepostReusesItsPrompt() {
        listener.onNotificationPosted(sbn("$3 spent at Shop", postTime = 1_000, id = 42))
        listener.onNotificationPosted(sbn("$3 spent at Shop", postTime = 2_000, id = 42))
        assertEquals(1, posted.size)
        assertEquals(1, prefs("kast_prompts").all.size)
    }

    @Test
    fun catchesUpOnPurchasesPostedWhileDisconnected() {
        prefs("kast_listener").edit().putLong("lastPostTime", 2_000).commit()
        val seen = sbn("$1 spent at Seen", postTime = 1_000)
        val missedA = sbn("$2 spent at A", postTime = 3_000)
        val missedB = sbn("$3 spent at B", postTime = 4_000)
        val other = sbn("$4 spent at Other", postTime = 5_000, pkg = "com.example.other")
        listOf(missedB, seen, other, missedA).forEach { shadowListener.addActiveNotification(it) }

        listener.onListenerConnected()

        assertEquals(2, posted.size)
        assertNotNull(prompt(promptId(200, "A", missedA)))
        assertNotNull(prompt(promptId(300, "B", missedB)))
        assertEquals(4_000, lastPostTime)
    }

    /** Posts a KAST purchase while the listener is connected; returns it and the prompt's Add and Ignore intents. */
    private fun postPurchase(): Triple<StatusBarNotification, Intent, Intent> {
        val sbn = sbn("$8.12 spent at UBER EATS", postTime = 5_000)
        shadowListener.addActiveNotification(sbn)
        listener.onListenerConnected() // also prompts for the active purchase
        val prompt = prompt(promptId(812, "UBER EATS", sbn))
        return Triple(sbn, shadowOf(action(prompt, "Add")).savedIntent, shadowOf(action(prompt, "Ignore")).savedIntent)
    }

    private fun kastActive(sbn: StatusBarNotification) = listener.activeNotifications.any { it.key == sbn.key }

    @Test
    fun addRecordsTheExpenseOnceAndDismissesBothNotifications() {
        val (sbn, add, _) = postPurchase()
        val rate = ExpenseRate("LKR", 300.0)

        val expense = handleExpensePrompt(app, add, rate)!!

        assertEquals(Expense(expense.id, 812, "UBER EATS", 5_000, rate), expense)
        assertEquals(listOf(expense), BudgetStore.get(app).expenses.toList())
        assertEquals(-812, BudgetStore.get(app).balance)
        assertTrue(posted.isEmpty())
        assertTrue(prefs("kast_prompts").all.isEmpty())
        assertFalse(kastActive(sbn))

        // Android can redeliver the same Add (e.g. on task relaunch); it must not add again.
        assertNull(handleExpensePrompt(app, add, rate))
        assertEquals(1, BudgetStore.get(app).expenses.size)
    }

    @Test
    fun ignoreDismissesWithoutAdding() {
        val (sbn, _, ignore) = postPurchase()

        ExpensePromptReceiver().onReceive(app, ignore)

        assertTrue(BudgetStore.get(app).expenses.isEmpty())
        assertTrue(posted.isEmpty())
        assertTrue(prefs("kast_prompts").all.isEmpty())
        assertFalse(kastActive(sbn))
    }

    @Test
    fun aRepostAfterAnAnswerPromptsAgain() {
        val (sbn, _, ignore) = postPurchase()
        ExpensePromptReceiver().onReceive(app, ignore)

        listener.onNotificationPosted(sbn)

        assertEquals(1, posted.size)
        assertTrue(prefs("kast_prompts").contains(promptId(812, "UBER EATS", sbn).toString()))
    }

    @Test
    fun addAfterIgnoreDoesNothing() {
        val (_, add, ignore) = postPurchase()
        ExpensePromptReceiver().onReceive(app, ignore)
        assertNull(handleExpensePrompt(app, add, null))
        assertTrue(BudgetStore.get(app).expenses.isEmpty())
    }

    @Test
    fun intentsWithoutAPendingPromptAreIgnored() {
        postPurchase()
        assertNull(handleExpensePrompt(app, Intent(ACTION_ADD), null)) // redelivered without extras
        assertNull(handleExpensePrompt(app, Intent(Intent.ACTION_MAIN), null))
        assertNull(handleExpensePrompt(app, Intent(), null))
        assertTrue(BudgetStore.get(app).expenses.isEmpty())
        assertEquals(1, posted.size)
    }

    @Test
    fun addWithoutATimeOrDescriptionIsDatedNowAndBlank() {
        prefs("kast_prompts").edit().putBoolean("7", true).commit()
        val before = System.currentTimeMillis()
        val intent = Intent(ACTION_ADD).putExtra("id", 7).putExtra("cents", 500L)

        val expense = handleExpensePrompt(app, intent, null)!!

        assertTrue(expense.time >= before)
        assertEquals(500, expense.cents)
        assertEquals("", expense.description)
    }

    @Test
    fun kastNotificationStaysWhileTheListenerIsDisconnected() {
        val (sbn, add, _) = postPurchase()
        listener.onListenerDisconnected()
        assertNotNull(handleExpensePrompt(app, add, null))
        assertTrue(kastActive(sbn))
    }
}
