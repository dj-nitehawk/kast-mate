package com.djnitehawk.kcalc

import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.filterToOne
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

class CalcScreenTest : ComposeTest() {
    private lateinit var calc: CalcStore
    private val fetched = mutableListOf<Currency>()

    private fun show(mode: CalcMode = CalcMode.Purchase, rate: suspend () -> Rate? = { freshRate(300.0) }) {
        calc = testCalc {
            fetched += it
            rate()
        }
        compose.setContent { TestTheme { CalcScreen(calc, mode, if (mode == CalcMode.Atm) "ATM Withdrawal" else "Card Purchase Fees") } }
    }

    private fun clock(time: Long) =
        Instant.ofEpochMilli(time).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT))

    @Test
    fun fetchesTheVisaRateOnAppearing() {
        show()
        val rate = calc.rate!!
        assertEquals(listOf(Currency.LKR), fetched)
        compose.onNodeWithText("Card Purchase Fees").assertIsDisplayed()
        compose.onNodeWithText("300.00 LKR = $1").assertIsDisplayed()
        compose.onNodeWithText(
            "Visa rate for 12/01/2026, fetched ${clock(rate.time)}. Next automatic update after ${clock(rate.time + RATE_MAX_AGE_MS)}.",
        ).assertIsDisplayed()
        compose.onNodeWithContentDescription("Update rate").assertIsNotEnabled() // a fresh Visa rate
        compose.onNodeWithText("LKR per $1").assertDoesNotExist()
        compose.onNodeWithText("Look it up on", substring = true).assertDoesNotExist()
    }

    @Test
    fun currencySearchDoneWithoutTypingKeepsTheCurrency() {
        show()
        calc.updateAmount("123")
        compose.onNodeWithText("Spending in").performClick()
        compose.onNodeWithText("Spending in").performImeAction()
        assertEquals(Currency.LKR, calc.currency)
        assertEquals("123", calc.amount)
    }

    @Test
    fun showsProgressWhileFetching() {
        val pending = CompletableDeferred<Rate?>()
        show { pending.await() }

        compose.onNodeWithText("Fetching Visa rate…").assertIsDisplayed()
        compose.onNodeWithContentDescription("Update rate").assertDoesNotExist()
        compose.runOnIdle { pending.complete(freshRate(300.0)) }
        compose.onNodeWithText("300.00 LKR = $1").assertIsDisplayed()
    }

    @Test
    fun failedFetchOffersAManualRate() {
        show { null }
        compose.onNodeWithText("Couldn't reach Visa. Enter today's rate below.").assertIsDisplayed()
        compose.onAllNodesWithText("—").assertCountEquals(2) // the cost and the rate
        compose.onNodeWithText("Waiting for an exchange rate.").assertIsDisplayed()
        compose.onNodeWithText("Look it up on Visa's exchange rate calculator", substring = true).assertIsDisplayed()
        compose.onNodeWithText("For example 335").assertIsDisplayed()

        compose.onNodeWithText("LKR per $1").performTextReplacement("abc") // rejected
        compose.onNodeWithText("LKR per $1").performTextReplacement("5")
        compose.onNodeWithText("Use").performClick()
        compose.onNodeWithText("Enter LKR per $1, for example 335.").assertIsDisplayed()

        compose.onNodeWithText("LKR per $1").performTextReplacement("300")
        compose.onNodeWithText("For example 335").assertIsDisplayed() // typing clears the error
        compose.onNodeWithText("Use").performClick()
        compose.onNodeWithText("300.00 LKR = $1").assertIsDisplayed()
        compose.onNodeWithText("Entered by you at", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Next automatic update", substring = true).assertDoesNotExist() // Visa's replaces it anytime

        // A manual rate can be replaced by Visa's.
        compose.onNodeWithContentDescription("Update rate").assertIsEnabled().performClick()
        assertEquals(2, fetched.size)
    }

    @Test
    fun staleRateIsMarkedOlder() {
        val old = System.currentTimeMillis() - RATE_MAX_AGE_MS - 60_000
        testCalc { Rate(300.0, "11/01/2026", old) }.refreshRate(force = true)
        show { null }
        compose.onNodeWithText(
            "Visa rate for 11/01/2026, fetched ${clock(old)}. Older than 4 hours. Couldn't reach Visa. Enter today's rate below.",
        ).assertIsDisplayed()
    }

    @Test
    fun purchaseCostCard() {
        show()
        compose.onNodeWithText("Amount in LKR").performTextReplacement("30,000")
        compose.onNodeWithText("$102.00").assertIsDisplayed()
        compose.onNodeWithText("Effective rate: 294.12 LKR per $1 after fees.").assertIsDisplayed()
        compose.onNodeWithText("LKR 30,000.00 at 300.00").assertIsDisplayed()
        compose.onNodeWithText("Currency fee 2%").assertIsDisplayed()
        compose.onNodeWithText("ATM bank's own fee", substring = true).assertDoesNotExist()
    }

    @Test
    fun editCardTotalUpdatesTheLocalAmountOnlyOnSave() {
        show()
        val local = compose.onNodeWithText("Amount in LKR")
        local.performTextReplacement("30,000")
        compose.onNodeWithText("$102.00").performClick()
        val total = compose.onNodeWithText("USD including fees")
        total.assertTextContains("102.00").performTextReplacement("100")
        assertEquals("30,000", calc.amount)
        compose.onNodeWithText("Save").performClick()
        local.assertTextContains("29,411.76")
        compose.onNodeWithText("$100.00").assertIsDisplayed()

        compose.onNodeWithText("$100.00").performClick()
        total.performTextReplacement("10.30")
        compose.onNodeWithText("Cancel").performClick()
        local.assertTextContains("29,411.76")
    }

    @Test
    fun cardTotalRequiresEnoughForTheFeeAndAcceptsKeyboardDone() {
        show()
        val local = compose.onNodeWithText("Amount in LKR")
        local.performTextReplacement("")
        compose.onNodeWithText("$0.00").performClick()
        val total = compose.onNodeWithText("USD including fees")
        total.performTextReplacement("0.10")
        total.performImeAction()
        compose.onNodeWithText("Save").assertIsNotEnabled()
        total.performTextReplacement("10.30")
        total.performImeAction()
        local.assertTextContains("3,000")
        compose.onNodeWithText("$10.30").assertIsDisplayed()
    }

    @Test
    fun savingUnchangedCardTotalPreservesTheExactLocalAmount() {
        show()
        compose.onNodeWithText("Amount in LKR").performTextReplacement("30,000.01")
        compose.onNodeWithText("$102.00").performClick()
        compose.onNodeWithText("Save").performClick()
        assertEquals("30,000.01", calc.amount)
    }

    @Test
    fun unchangedTotalCanRoundToTheFeeAlone() {
        show()
        compose.onNodeWithText("Amount in LKR").performTextReplacement("1")
        compose.onNode(hasText("$0.10") and hasClickAction()).performClick()
        compose.onNodeWithText("Save").assertIsEnabled().performClick()
        assertEquals("1", calc.amount)
    }

    @Test
    fun rateChangeWhileEditingDoesNotTurnAnUnchangedTotalIntoAnEdit() {
        show()
        compose.onNodeWithText("Amount in LKR").performTextReplacement("30,000")
        compose.onNodeWithText("$102.00").performClick()
        compose.runOnIdle { calc.useManualRate("310") }
        compose.onNodeWithText("Save").performClick()
        assertEquals("30,000", calc.amount)
    }

    @Test
    fun atmCostCardWithBankFee() {
        show(CalcMode.Atm)
        compose.onNodeWithText("ATM Withdrawal").assertIsDisplayed()
        compose.onNodeWithText(usd(calc.cost(CalcMode.Atm).total!!)).assertHasNoClickAction()
        compose.onNodeWithText("Shown on screen before you confirm.").assertIsDisplayed()
        compose.onNodeWithText("Amount in LKR").performTextReplacement("300000")
        compose.onNodeWithText("ATM bank's own fee (LKR, per withdrawal)").performTextReplacement("600")
        assertEquals("600", calc.bankFee)
        compose.onNodeWithText("Split into 3 withdrawals", substring = true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("ATM bank fee LKR 600.00 × 3").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun amountChipsUseTheCurrencysSteps() {
        show()
        compose.onNodeWithText("50k").performClick()
        assertEquals("50,000", calc.amount)
        compose.onNodeWithText("Amount in LKR").assertTextContains("50,000")
    }

    @Test
    fun amountGetsSeparatorsWhenEditingEnds() {
        show()
        compose.onNodeWithText("Amount in LKR").performTextReplacement("2500")
        assertEquals("2500", calc.amount)
        compose.onNodeWithText("Amount in LKR").performImeAction()
        assertEquals("2,500", calc.amount)
    }

    @Test
    fun pickingACurrencyResetsTheAmountAndFetchesItsRate() {
        show()
        compose.onNodeWithText("Spending in").performClick()
        compose.onNodeWithText("VND (Vietnamese dong)").performScrollTo().performClick()

        assertEquals(Currency.VND, calc.currency)
        assertEquals("2,000,000", calc.amount)
        compose.waitForIdle() // the fetch runs from an effect after the next frame
        assertEquals(listOf(Currency.LKR, Currency.VND), fetched)
        listOf("500k", "1M", "2M", "5M", "10M").forEach { compose.onNode(hasText(it) and !hasSetTextAction()).assertIsDisplayed() }

        compose.onNodeWithText("Spending in").performClick()
        compose.onNodeWithText("AUD (Australian dollar)").performScrollTo().performClick()
        listOf("20", "50", "100", "200", "500").forEach { compose.onNode(hasText(it) and !hasSetTextAction()).assertIsDisplayed() }
    }

    @Test
    fun pickingTheSameCurrencyKeepsTheAmount() {
        show()
        calc.updateAmount("123")
        compose.onNodeWithText("Spending in").performClick()
        compose.onAllNodesWithText("LKR (Sri Lankan rupee)").filterToOne(!SemanticsMatcher.keyIsDefined(SemanticsProperties.EditableText))
            .performScrollTo().performClick()
        assertEquals("123", calc.amount)
    }

    @Test
    fun typingFiltersTheCurrenciesAndDonePicksTheFirst() {
        show()
        compose.onNodeWithText("Spending in").performClick()
        compose.onNodeWithText("Spending in").performTextReplacement("baht")
        compose.onNodeWithText("THB (Thai baht)").assertIsDisplayed()
        compose.onNodeWithText("VND (Vietnamese dong)").assertDoesNotExist()

        compose.onNodeWithText("Spending in").performImeAction()
        assertEquals(Currency.THB, calc.currency)
        compose.onNodeWithText("THB (Thai baht)").assertIsDisplayed()
    }

    @Test
    fun atmFeeSettings() {
        show(CalcMode.Atm)
        menu("Fee Settings")
        compose.onNodeWithText("Currency fee %").assertTextContains("2")
        compose.onNodeWithText("ATM fee %").assertTextContains("2")
        compose.onNodeWithText("ATM flat fee $").assertTextContains("3")
        compose.onNodeWithText("Max per withdrawal $").assertIsDisplayed()
        compose.onNodeWithText("0 means no limit").assertIsDisplayed()
        compose.onNodeWithText("Fee under $25 $").assertDoesNotExist()

        compose.onNodeWithText("Withdrawals per day").performTextReplacement("0")
        compose.onNodeWithText("Save").assertIsNotEnabled()
        compose.onNodeWithText("Withdrawals per day").performTextReplacement("4")
        compose.onNodeWithText("Currency fee %").performTextReplacement(".")
        compose.onNodeWithText("Save").assertIsNotEnabled()
        compose.onNodeWithText("Currency fee %").performTextReplacement("1.5")
        compose.onNodeWithText("Max per withdrawal $").performTextReplacement("1,000")
        compose.onNodeWithText("Save").performClick()

        assertEquals(Fees(currencyPct = 1.5, limit = 1_000.0, perDay = 4), calc.fees)
        compose.onNodeWithText("Fee Settings").assertDoesNotExist()
    }

    @Test
    fun purchaseFeeSettings() {
        show(CalcMode.Purchase)
        menu("Fee Settings")
        compose.onNodeWithText("ATM fee %").assertDoesNotExist()
        compose.onNodeWithText("Fee under $25 $").performTextReplacement("0.25")
        compose.onNodeWithText("Cancel").performClick()
        assertEquals(Fees(), calc.fees)

        menu("Fee Settings")
        compose.onNodeWithText("Fee under $25 $").performTextReplacement("0.25")
        compose.onNodeWithText("Save").performClick()
        assertEquals(Fees(smallPurchase = 0.25), calc.fees)
    }

    @Test
    fun feeSettingsRejectOverlongNumber() {
        show(CalcMode.Purchase)
        menu("Fee Settings")
        // Past Double range: saving Infinity would crash the fees JSON write.
        compose.onNodeWithText("Currency fee %").performTextReplacement("9".repeat(400))
        compose.onNodeWithText("Save").assertIsNotEnabled()
    }
}
