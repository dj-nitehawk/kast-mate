package com.djnitehawk.kcalc

import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CalcStoreTest : AppTest() {
    private val fetched = mutableListOf<Currency>()
    private var nextRate: Rate? = null

    /** A store whose Visa fetches return [nextRate] at once (coroutines run unconfined, so synchronously). */
    private fun store() = testCalc {
        fetched += it
        nextRate
    }

    /** A store with [rate] already cached for LKR. */
    private fun storeWithRate(rate: Rate = freshRate(300.0)): CalcStore {
        val s = store()
        nextRate = rate
        s.refreshRate(force = true)
        fetched.clear()
        return s
    }

    @Test
    fun freshInstallDefaults() {
        val s = store()
        assertEquals(Currency.LKR, s.currency)
        assertEquals("100,000", s.amount)
        assertEquals("0", s.bankFee)
        assertEquals(Fees(), s.fees)
        assertNull(s.rate)
        assertNull(s.expenseRate)
        assertFalse(s.fetchFailed)
        assertFalse(s.isFetching)
    }

    @Test
    fun selectCurrencyResetsInputsAndLoadsThatCurrencysRate() {
        val s = storeWithRate()
        s.updateAmount("5")
        s.updateBankFee("10")
        s.selectCurrency(Currency.THB)

        assertEquals(Currency.THB, s.currency)
        assertEquals("10,000", s.amount)
        assertEquals("0", s.bankFee)
        assertNull(s.rate)

        s.selectCurrency(Currency.LKR)
        assertEquals(300.0, s.rate!!.value, 0.0)
    }


    @Test
    fun reselectingTheCurrentCurrencyKeepsTheInputs() {
        val s = storeWithRate()
        s.updateAmount("5")
        s.updateBankFee("10")
        s.selectCurrency(s.currency)

        assertEquals("5", s.amount)
        assertEquals("10", s.bankFee)
    }

    @Test
    fun inputsPersistAcrossInstances() {
        val s = store()
        s.updateAmount("1,234")
        s.updateBankFee("50")
        s.updateFees(Fees(currencyPct = 1.0))
        val again = store()
        assertEquals("1,234", again.amount)
        assertEquals("50", again.bankFee)
        assertEquals(Fees(currencyPct = 1.0), again.fees)
    }

    @Test
    fun manualRateMustBePlausible() {
        val s = store()
        assertFalse(s.useManualRate("5"))
        assertFalse(s.useManualRate(""))
        assertFalse(s.useManualRate("5,000")) // above LKR's plausible range
        assertNull(s.rate)

        assertTrue(s.useManualRate("1,320.5"))
        assertEquals(1_320.5, s.rate!!.value, 0.0)
        assertNull(s.rate!!.visaDay)
        assertTrue(s.rate!!.isFresh)
        assertEquals(ExpenseRate("LKR", 1_320.5), s.expenseRate)
    }

    @Test
    fun manualRateClearsAFailedFetch() {
        val s = store()
        s.refreshRate(force = true)
        assertTrue(s.fetchFailed)
        s.useManualRate("300")
        assertFalse(s.fetchFailed)
    }

    @Test
    fun rateIsFreshForFourHours() {
        val fourHours = 4 * 3600 * 1000L
        val now = System.currentTimeMillis()
        assertTrue(Rate(1.0, null, now - fourHours + 60_000).isFresh)
        assertFalse(Rate(1.0, null, now - fourHours - 1).isFresh)
    }

    @Test
    fun refreshSkipsAFreshRateUnlessForced() {
        val s = storeWithRate()
        s.refreshRate(force = false)
        assertEquals(emptyList<Currency>(), fetched)

        nextRate = freshRate(310.0)
        s.refreshRate(force = true)
        assertEquals(listOf(Currency.LKR), fetched)
        assertEquals(310.0, s.rate!!.value, 0.0)
    }

    @Test
    fun refreshFetchesAStaleRateAndSavesIt() {
        val s = storeWithRate(Rate(300.0, "11/01/2026", System.currentTimeMillis() - RATE_MAX_AGE_MS - 1))
        nextRate = freshRate(305.0)
        s.refreshRate(force = false)

        assertEquals(listOf(Currency.LKR), fetched)
        assertEquals(305.0, s.rate!!.value, 0.0)
        assertFalse(s.fetchFailed)
        assertEquals(305.0, store().rate!!.value, 0.0)
    }

    @Test
    fun automaticRefreshReplacesAManualRate() {
        val s = store()
        assertTrue(s.useManualRate("300"))
        nextRate = freshRate(310.0)
        s.refreshRate(force = false)
        assertEquals(listOf(Currency.LKR), fetched)
        assertEquals(310.0, s.rate!!.value, 0.0)
    }

    @Test
    fun failedFetchHoldsOffAutomaticRetriesForAMinute() {
        val s = store()
        s.refreshRate(force = false)
        assertTrue(s.fetchFailed)
        assertEquals(1, fetched.size)

        // Automatic refreshes (every screen appearance) skip, even from a new instance (a recreated activity).
        s.refreshRate(force = false)
        val again = store()
        again.refreshRate(force = false)
        assertEquals(1, fetched.size)
        assertTrue(again.fetchFailed)

        // Other currencies and forced refreshes still fetch.
        s.selectCurrency(Currency.THB)
        s.refreshRate(force = false)
        nextRate = freshRate(300.0)
        s.selectCurrency(Currency.LKR)
        s.refreshRate(force = true)
        assertEquals(listOf(Currency.LKR, Currency.THB, Currency.LKR), fetched)
        assertFalse(s.fetchFailed)
    }

    @Test
    fun automaticFetchesRetryAMinuteAfterAFailure() {
        val s = store()
        CalcStore.failedAt[Currency.LKR] = System.currentTimeMillis() - 61_000
        s.refreshRate(force = false)
        assertEquals(listOf(Currency.LKR), fetched)
    }

    @Test
    fun fetchInProgressIsShownAndNotRepeated() {
        val pending = CompletableDeferred<Rate?>()
        var calls = 0
        val s = testCalc {
            calls++
            pending.await()
        }
        s.refreshRate(force = true)
        assertTrue(s.isFetching)
        s.refreshRate(force = true)
        assertEquals(1, calls)

        pending.complete(freshRate(300.0))
        assertFalse(s.isFetching)
        assertEquals(300.0, s.rate!!.value, 0.0)
    }

    @Test
    fun resultForACurrencyLeftWhileFetchingIsSavedButNotShown() {
        val pending = CompletableDeferred<Rate?>()
        val s = testCalc { pending.await() }
        s.refreshRate(force = true)
        s.selectCurrency(Currency.THB)
        assertFalse(s.isFetching)

        pending.complete(freshRate(300.0))
        assertNull(s.rate)
        assertFalse(s.fetchFailed)
        s.selectCurrency(Currency.LKR)
        assertEquals(300.0, s.rate!!.value, 0.0)
    }

    @Test
    fun failureForACurrencyLeftWhileFetchingIsNotShown() {
        val pending = CompletableDeferred<Rate?>()
        val s = testCalc { pending.await() }
        s.refreshRate(force = true)
        s.selectCurrency(Currency.THB)
        pending.complete(null)
        assertFalse(s.fetchFailed)
    }

    @Test
    fun costWaitsForARateAndAnAmount() {
        val s = store()
        assertEquals(Cost(null, "Waiting for an exchange rate."), s.cost(CalcMode.Atm))
        s.useManualRate("300")
        s.updateAmount("")
        assertEquals(Cost(0.0, "Enter an amount in LKR."), s.cost(CalcMode.Purchase))
        s.updateAmount("0")
        assertEquals(Cost(0.0, "Enter an amount in LKR."), s.cost(CalcMode.Atm))
    }

    private fun assertRows(expected: List<Pair<String, Double>>, cost: Cost) {
        assertEquals(expected.map { it.first }, cost.rows.map { it.first })
        expected.zip(cost.rows).forEach { (e, a) -> assertEquals(e.first, e.second, a.second, 1e-9) }
    }

    @Test
    fun purchaseAddsTheCurrencyFee() {
        val s = storeWithRate()
        s.updateAmount("30,000")
        val cost = s.cost(CalcMode.Purchase)

        assertEquals(102.0, cost.total!!, 1e-9)
        assertEquals("Effective rate: 294.12 LKR per $1 after fees.", cost.note)
        assertFalse(cost.warn)
        assertRows(listOf("LKR 30,000.00 at 300.00" to 100.0, "Currency fee 2%" to 2.0), cost)
    }

    @Test
    fun smallPurchasesPayTheSmallPurchaseFee() {
        val s = storeWithRate()
        s.updateAmount("3000")
        val cost = s.cost(CalcMode.Purchase)
        assertEquals(10.3, cost.total!!, 1e-9)
        assertRows(
            listOf("LKR 3,000.00 at 300.00" to 10.0, "Currency fee 2%" to 0.2, "Purchase under $25 fee" to 0.1),
            cost,
        )

        s.updateAmount("7500") // exactly $25
        assertEquals(25.5, s.cost(CalcMode.Purchase).total!!, 1e-9)
    }

    @Test
    fun purchaseAmountReversesFeesAndPrefersTheLargerPurchaseAtTheCutoff() {
        val s = storeWithRate()
        assertEquals("29,411.76", s.purchaseAmount(10_000))
        assertEquals("3,000", s.purchaseAmount(1_030))
        assertEquals("7,467.65", s.purchaseAmount(2_549))
        assertEquals("7,500", s.purchaseAmount(2_550))
        assertEquals("7,514.71", s.purchaseAmount(2_555))

        s.updateFees(Fees(currencyPct = 4.0, smallPurchase = 0.25))
        assertEquals("3,000", s.purchaseAmount(1_065))
        assertEquals("7,500", s.purchaseAmount(2_600))
        assertNull(s.purchaseAmount(25))
        assertNull(s.purchaseAmount(0))
    }

    @Test
    fun roundingAtTheCutoffDoesNotTriggerTheSmallPurchaseFee() {
        val s = storeWithRate(freshRate(300.0001))
        val amount = s.purchaseAmount(2_550)!!
        assertEquals("7,500.01", amount)
        s.updateAmount(amount)
        assertEquals("$25.50", usd(s.cost(CalcMode.Purchase).total!!))
    }

    @Test
    fun onlyTheSmallerPurchaseMayReproduceTheEnteredTotal() {
        val s = store()
        s.selectCurrency(Currency.GBP)
        assertTrue(s.useManualRate("0.77"))
        val amount = s.purchaseAmount(2_552)!!
        assertEquals("19.19", amount)
        s.updateAmount(amount)
        assertEquals("$25.52", usd(s.cost(CalcMode.Purchase).total!!))
    }

    @Test
    fun purchaseAmountUsesTheSelectedCurrencyAndItsPrecision() {
        val s = store()
        assertNull(s.purchaseAmount(10_000))
        s.selectCurrency(Currency.JPY)
        assertTrue(s.useManualRate("162"))
        assertEquals("15,882", s.purchaseAmount(10_000))
    }

    @Test
    fun purchaseEffectiveRateUsesTheCurrencysPrecision() {
        val s = storeWithRate()
        s.selectCurrency(Currency.EUR)
        s.useManualRate("0.9")
        s.updateAmount("90")
        assertEquals("Effective rate: 0.8824 EUR per $1 after fees.", s.cost(CalcMode.Purchase).note)
    }

    @Test
    fun singleAtmWithdrawal() {
        val s = storeWithRate()
        s.updateAmount("30,000")
        val cost = s.cost(CalcMode.Atm)

        assertEquals(107.0, cost.total!!, 1e-9)
        assertEquals("One withdrawal, under the $500.00 limit.", cost.note)
        assertFalse(cost.warn)
        assertRows(
            listOf(
                "LKR 30,000.00 at 300.00" to 100.0,
                "Currency fee 2%" to 2.0,
                "ATM fee 2%" to 2.0,
                "ATM flat fee $3.00 × 1" to 3.0,
            ),
            cost,
        )
    }

    @Test
    fun atmBankFeeIsConvertedAndCharged() {
        val s = storeWithRate()
        s.updateAmount("30,000")
        s.updateBankFee("600")
        val cost = s.cost(CalcMode.Atm)

        assertEquals(109.08, cost.total!!, 1e-9)
        assertRows(
            listOf(
                "LKR 30,000.00 at 300.00" to 100.0,
                "ATM bank fee LKR 600.00 × 1" to 2.0,
                "Currency fee 2%" to 2.04,
                "ATM fee 2%" to 2.04,
                "ATM flat fee $3.00 × 1" to 3.0,
            ),
            cost,
        )
    }

    @Test
    fun largeWithdrawalsSplitUnderTheLimit() {
        val s = storeWithRate()
        s.updateAmount("300,000")
        val cost = s.cost(CalcMode.Atm)

        assertEquals(1_049.0, cost.total!!, 1e-9)
        assertEquals(
            "Split into 3 withdrawals of about LKR 100,000.00 each (≈ $349.67 each), because one would exceed the $500.00 limit.",
            cost.note,
        )
        assertFalse(cost.warn)
        assertEquals("ATM flat fee $3.00 × 3" to 9.0, cost.rows.last())
    }

    @Test
    fun bankFeeCountsTowardTheLimitWhenSplitting() {
        val s = storeWithRate()
        s.updateAmount("280,000") // 2 withdrawals without the fee, but the fee pushes each over the limit
        s.updateBankFee("5,000")
        val cost = s.cost(CalcMode.Atm)
        assertTrue(cost.note, cost.note.startsWith("Split into 3 withdrawals"))
        assertEquals("ATM bank fee LKR 5,000.00 × 3" to 50.0, cost.rows[1])
    }

    @Test
    fun moreWithdrawalsThanADayAllowsWarns() {
        val s = storeWithRate()
        s.updateAmount("600,000")
        val cost = s.cost(CalcMode.Atm)
        assertTrue(cost.note, cost.note.startsWith("Split into 5 withdrawals"))
        assertTrue(cost.note.endsWith(" That's more than 3 withdrawals, so it needs more than one day."))
        assertTrue(cost.warn)
    }

    @Test
    fun amountsNoWithdrawalCountCanCoverWarn() {
        val s = storeWithRate()
        s.updateFees(Fees(limit = 5.0))
        s.updateAmount("300,000")
        val cost = s.cost(CalcMode.Atm)
        assertEquals("Amount too large for the per-withdrawal limit.", cost.note)
        assertTrue(cost.warn)
        assertEquals("ATM flat fee $3.00 × 20" to 60.0, cost.rows.last())
    }

    @Test
    fun zeroLimitMeansNoLimit() {
        val s = storeWithRate()
        s.updateFees(Fees(limit = 0.0, currencyPct = 1.75))
        s.updateAmount("3,000,000")
        val cost = s.cost(CalcMode.Atm)
        assertEquals("One withdrawal.", cost.note)
        assertEquals("Currency fee 1.75%", cost.rows[1].first)
    }

    @Test
    fun localAmountTakesTheCurrencyFeeOffSpendableMoney() {
        val s = store()
        assertNull(s.localAmount(10_000, spendable = true))
        s.useManualRate("300")
        assertEquals("LKR 30,000.00", s.localAmount(10_200, spendable = true))
        assertEquals("LKR 30,000.00", s.localAmount(10_000, spendable = false))
        assertEquals("−LKR 30,000.00", s.localAmount(-10_000, spendable = true))
        assertEquals("LKR 30,000.00", s.localAmount(-10_000, spendable = true, unsigned = true))
        assertEquals("LKR 30,000.00", s.localAmount(10_200, spendable = true, unsigned = true))
    }

    @Test
    fun expenseLocalAmountPrefersTheRateRecordedForThisCurrency() {
        val s = store()
        val recorded = Expense("a", 1_000, "", 0, ExpenseRate("LKR", 250.0))
        val other = Expense("b", 1_000, "", 0, ExpenseRate("THB", 34.0))
        val unrated = Expense("c", 1_000, "", 0)

        assertEquals("LKR 2,500.00", s.localAmount(recorded))
        assertNull(s.localAmount(other))
        assertNull(s.localAmount(listOf(recorded, unrated)))

        s.useManualRate("300")
        assertEquals("LKR 3,000.00", s.localAmount(other))
        assertEquals("LKR 3,000.00", s.localAmount(unrated))
        assertEquals("LKR 8,500.00", s.localAmount(listOf(recorded, other, unrated)))
        assertEquals("LKR 0.00", s.localAmount(emptyList()))
    }
}
