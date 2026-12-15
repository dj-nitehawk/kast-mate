package com.djnitehawk.kcalc

import androidx.work.NetworkType
import androidx.work.WorkManager
import androidx.work.testing.WorkManagerTestInitHelper
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.security.MessageDigest

class BackupTest : AppTest() {
    private val server = MockWebServer()
    private val account = "person@example.com"
    private lateinit var backup: BackupStore

    @Before
    fun start() {
        WorkManagerTestInitHelper.initializeTestWorkManager(app)
        server.start()
        backup = BackupStore(app) {
            assertEquals(account, it)
            DriveBackup("fake-token", server.url("/").toString().trimEnd('/'))
        }
    }

    @After
    fun stop() = server.close()

    private fun respond(body: String, code: Int = 200) {
        server.enqueue(MockResponse.Builder().code(code).body(body).build())
    }

    private fun file(text: String): String {
        val hash = MessageDigest.getInstance("MD5").digest(text.toByteArray()).toHexString()
        return """{"id":"file1","modifiedTime":"2026-12-01T13:55:00.000Z","md5Checksum":"$hash"}"""
    }

    private fun listing(text: String? = null) = respond("""{"files":[${text?.let(::file).orEmpty()}]}""")

    @Test
    fun restoreBothLedgersAndCalculatorWithoutReplacingDeviceState() = runBlocking {
        val budget = BudgetStore.get(app)
        val pending = CompletableDeferred<Rate?>()
        val calc = testCalc { pending.await() }
        val food = Category("food", "Food", 4200, "Cafe")
        budget.updateCategories(listOf(food), 9000, payday = 17)
        val home = budget.addExpense(342, "Café ☕", ExpenseRate("LKR", 301.23), category = food.id)
        budget.switchMode("LKR")
        val hotel = Category("hotel", "Hotel", 5000)
        budget.updateCategories(listOf(hotel), 10000)
        val trip = budget.addExpense(2178, "Check-in", null, category = hotel.id)
        calc.selectCurrency(Currency.THB)
        calc.updateAmount("1234")
        calc.updateBankFee("20")
        calc.updateFees(Fees(atmFlat = 4.25))
        assertTrue(calc.useManualRate("34"))
        val original = BackupData.capture(app).encode()
        val ledger = prefs("budget").all
        val settings = prefs("calc").all

        listing(original)
        backup.connect(account)
        assertFalse(backup.status.accepted)
        assertFalse(backup.status.automatic)
        budget.clearAll()
        budget.switchMode("THB")
        budget.updatePayday(2)
        calc.selectCurrency(Currency.LKR)
        calc.refreshRate(force = true)
        prefs("kast_prompts").edit().putBoolean("pending", true).apply()
        prefs("kast_listener").edit().putLong("lastPostTime", 999).apply()

        listing(original)
        respond(original)
        backup.restore(backup.status, budget, calc)
        pending.complete(freshRate(302.0))
        assertEquals(ledger, prefs("budget").all)
        assertEquals(settings, prefs("calc").all)
        assertEquals(account, backup.status.account)
        assertTrue(backup.status.accepted)
        assertTrue(prefs("kast_prompts").getBoolean("pending", false))
        assertEquals(999L, prefs("kast_listener").getLong("lastPostTime", 0))
        assertEquals(Currency.THB, calc.currency)
        assertEquals(34.0, calc.rate!!.value, 0.0)
        assertEquals("1234", calc.amount)
        assertEquals("20", calc.bankFee)
        assertEquals(4.25, calc.fees.atmFlat, 0.0)
        assertTrue(budget.travel)
        assertEquals(listOf(trip), budget.expenses)
        assertEquals(listOf(hotel), budget.categories)
        assertEquals(7822L, budget.balance)
        assertEquals("LKR", budget.switchMode("THB"))
        assertEquals(17, budget.payday)
        assertEquals(listOf(home), budget.expenses)
        assertEquals(listOf(food), budget.categories)
        assertEquals(8658L, budget.balance)
    }

    @Test
    fun createOnceThenDailyUpdateReusesTheFileAndFailureKeepsLastSuccess() = runBlocking {
        listing()
        backup.connect(account)
        assertNull(backup.status.file)
        val budget = BudgetStore.get(app)
        budget.addExpense(342, "Coffee", null)
        val first = BackupData.capture(app).encode()
        listing()
        respond(file(first))
        backup.backUp(backup.status, enable = true)
        assertTrue(backup.status.automatic)
        val work = WorkManager.getInstance(app).getWorkInfosForUniqueWork("drive-backup").get().single()
        assertEquals(NetworkType.CONNECTED, work.constraints.requiredNetworkType)
        assertEquals(86_400_000L, work.periodicityInfo!!.repeatIntervalMillis)
        assertEquals(86_400_000L, work.initialDelayMillis)
        val lookup = server.takeRequest()
        assertEquals("appDataFolder", lookup.url.queryParameter("spaces"))
        assertEquals("Bearer fake-token", lookup.headers["Authorization"])
        server.takeRequest()
        val create = server.takeRequest()
        assertEquals("multipart", create.url.queryParameter("uploadType"))
        val body = create.body!!.utf8()
        assertTrue(body.contains("appDataFolder"))
        assertTrue(body.contains(first))

        budget.addExpense(154, "Bus", null)
        val second = BackupData.capture(app).encode()
        listing(first)
        respond(file(second))
        assertTrue(backup.automaticBackup())
        server.takeRequest()
        val update = server.takeRequest()
        assertEquals("/upload/drive/v3/files/file1", update.url.encodedPath)
        assertEquals("PATCH", update.headers["X-HTTP-Method-Override"])
        assertEquals(second, update.body!!.utf8())
        val saved = backup.status.file
        listing(second)
        respond("", 503)
        assertFalse(backup.automaticBackup())
        assertEquals(saved, backup.status.file)
        assertTrue(backup.status.failed)
        backup.disable()
        assertTrue(backup.automaticBackup())
        assertEquals(7, server.requestCount)
    }

    @Test
    fun newOrChangedRemoteBackupNeverGetsOverwrittenSilently() = runBlocking {
        listing()
        backup.connect(account)
        val original = BackupData.capture(app).encode()
        listing(original)
        val failure = runCatching { backup.backUp(backup.status, enable = true) }.exceptionOrNull()
        assertTrue(failure is BackupChanged)
        assertFalse(backup.status.accepted)
        assertFalse(backup.status.automatic)
        assertEquals(2, server.requestCount)

        listing(original)
        respond(file(original))
        backup.backUp(backup.status, enable = true)
        listing("another device")
        assertTrue(backup.automaticBackup())
        assertFalse(backup.status.automatic)
        assertFalse(backup.status.accepted)
        assertEquals(5, server.requestCount)
    }

    @Test
    fun anExpenseAddedDuringRestoreIsNeverLost() = runBlocking {
        val budget = BudgetStore.get(app)
        val calc = testCalc()
        val original = BackupData.capture(app).encode()
        listing(original)
        backup.connect(account)
        listing(original)
        respond(original)
        // Start on Main until restore suspends to reach Drive.
        val restore = async(start = CoroutineStart.UNDISPATCHED) {
            runCatching { backup.restore(backup.status, budget, calc) }.exceptionOrNull()
        }
        val added = budget.addExpense(450, "KAST transaction", null)
        assertTrue(restore.await() is BackupChanged)
        assertEquals(listOf(added), budget.expenses)
        assertEquals(-450L, prefs("budget").getLong("balance", 0))
    }

    @Test
    fun incompleteSearchAndExpiredAuthorizationDoNotCreateFiles() = runBlocking {
        var cleared = false
        val store = BackupStore(app) {
            DriveBackup("stale", server.url("/").toString().trimEnd('/')) { cleared = true }
        }
        respond("""{"files":[],"nextPageToken":"more"}""")
        assertTrue(runCatching { store.connect(account) }.isFailure)
        repeat(2) { respond("", 401) }
        assertTrue(runCatching { store.connect(account) }.exceptionOrNull() is DriveTokenRejected)
        assertTrue(cleared)
        assertNull(store.status.account)
        assertEquals(3, server.requestCount)
    }

    @Test
    fun reconnectAfterCloudProjectChangeUsesFreshAuthorization() = runBlocking {
        var token = "old"
        val store = BackupStore(app) {
            DriveBackup(token, server.url("/").toString().trimEnd('/')) { token = "new" }
        }
        respond("""{"error":{"code":403,"details":[{"reason":"CONSUMER_INVALID","domain":"googleapis.com"}]}}""", 403)
        listing()
        store.connect(account)
        assertEquals("Bearer old", server.takeRequest().headers["Authorization"])
        assertEquals("Bearer new", server.takeRequest().headers["Authorization"])
        assertEquals(account, store.status.account)
        assertFalse(store.status.automatic)
    }

    @Test
    fun disabledDriveApiDoesNotClearAuthorizationOrRetry() = runBlocking {
        var cleared = false
        val store = BackupStore(app) {
            DriveBackup("valid", server.url("/").toString().trimEnd('/')) { cleared = true }
        }
        respond("""{"error":{"details":[{"reason":"SERVICE_DISABLED"}]}}""", 403)
        assertTrue(runCatching { store.connect(account) }.exceptionOrNull() is DriveApiDisabled)
        assertFalse(cleared)
        assertEquals(1, server.requestCount)
    }

    @Test
    fun corruptInactiveLedgerUnknownFormatAndChangedDownloadLeaveLocalDataIntact() = runBlocking {
        val budget = BudgetStore.get(app)
        val calc = testCalcWithRate(300.0)
        val expense = budget.addExpense(123, "Local", null)
        val before = BackupData.capture(app).encode()
        val invalid = JSONObject(before)
        invalid.getJSONObject("budget").put("travelExpenses", """[{"id":"broken"}]""")
        val future = JSONObject(before).put("version", 2)
        for (text in listOf(invalid.toString(), future.toString(), before)) {
            listing(text)
            backup.connect(account)
            listing(text)
            respond(if (text == before) "{}" else text)
            val error = runCatching { backup.restore(backup.status, budget, calc) }.exceptionOrNull()
            assertTrue(if (text == before) error is BackupChanged else error is InvalidBackup)
            assertEquals(before, BackupData.capture(app).encode())
            assertEquals(listOf(expense), budget.expenses)
        }
    }
}
