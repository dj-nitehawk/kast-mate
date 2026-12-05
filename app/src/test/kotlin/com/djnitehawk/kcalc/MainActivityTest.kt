package com.djnitehawk.kcalc

import android.content.Intent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ActivityScenario
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.robolectric.Robolectric
import org.robolectric.annotation.Config

class MainActivityTest : AppTest() {
    @get:Rule
    val compose = createEmptyComposeRule()

    /** A fresh cached rate, so the activity's real Visa fetcher never runs. */
    @Before
    fun cacheRate() {
        testCalcWithRate(300.0)
    }

    private fun tab(label: String) = compose.onNode(hasText(label) and hasClickAction())

    private fun title(text: String) = compose.onNode(hasText(text) and !hasClickAction())

    /** A KAST prompt's Add, as [KastListener] builds it, with its prompt still pending. */
    private fun addIntent(): Intent {
        prefs("kast_prompts").edit().putBoolean("7", true).commit()
        return Intent(app, MainActivity::class.java)
            .setAction("com.djnitehawk.kcalc.ADD_EXPENSE")
            .putExtra("id", 7)
            .putExtra("cents", 812L)
            .putExtra("description", "UBER EATS")
            .putExtra("time", System.currentTimeMillis())
    }

    @Test
    fun tabsSwitchScreensAndOnlyBudgetHasTheAddButton() {
        ActivityScenario.launch(MainActivity::class.java).use {
            title("Budget").assertIsDisplayed()
            tab("Budget").assertIsSelected()
            compose.onNodeWithContentDescription("Add expense").assertIsDisplayed()

            tab("Card").performClick().assertIsSelected()
            title("Card Purchase Fees").assertIsDisplayed()
            compose.onNodeWithContentDescription("Add expense").assertDoesNotExist()

            tab("ATM").performClick()
            title("ATM Withdrawal").assertIsDisplayed()

            tab("Budget").performClick()
            compose.onNodeWithContentDescription("Add expense").assertIsDisplayed()
        }
    }

    @Test
    fun addButtonRecordsTheCalculatorRate() {
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.onNodeWithContentDescription("Add expense").performClick()
            compose.onNodeWithText("Amount").performTextReplacement("5")
            compose.onNodeWithText("Add").performClick()
        }
        val expense = BudgetStore.get(app).expenses.single()
        assertEquals(500, expense.cents)
        assertEquals(ExpenseRate("LKR", 300.0), expense.rate)
    }

    @Test
    fun kastAddOpensTheAppAndRecordsTheExpense() {
        ActivityScenario.launch<MainActivity>(addIntent()).use {
            compose.onNodeWithText("Uber Eats").assertIsDisplayed()
        }
        val expense = BudgetStore.get(app).expenses.single()
        assertEquals(Expense(expense.id, 812, "UBER EATS", expense.time, ExpenseRate("LKR", 300.0)), expense)
    }

    @Test
    fun kastAddWhileOpenSwitchesToBudgetAndAddsOnce() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        tab("Card").performClick()
        title("Card Purchase Fees").assertIsDisplayed()

        val intent = addIntent()
        controller.newIntent(intent)
        compose.onNodeWithText("Uber Eats").assertIsDisplayed()
        tab("Budget").assertIsSelected()

        controller.newIntent(intent) // redelivered
        compose.waitForIdle()
        assertEquals(1, BudgetStore.get(app).expenses.size)
        controller.pause().stop().destroy()
    }

    @Test
    fun recreatingAfterAKastAddLeavesARepostedPromptAlone() {
        ActivityScenario.launch<MainActivity>(addIntent()).use { scenario ->
            compose.onNodeWithText("Uber Eats").assertIsDisplayed()
            prefs("kast_prompts").edit().putBoolean("7", true).commit() // KAST reposted the same notification
            scenario.recreate()
            compose.waitForIdle()
        }
        assertEquals(1, BudgetStore.get(app).expenses.size)
        assertTrue(prefs("kast_prompts").contains("7"))
    }

    @Test
    fun relaunchFromRecentsDoesNotReplayAKastAdd() {
        val relaunch = addIntent().addFlags(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY)
        ActivityScenario.launch<MainActivity>(relaunch).use {
            compose.onNodeWithText("No expenses yet").assertIsDisplayed()
        }
        assertTrue(BudgetStore.get(app).expenses.isEmpty())
        assertTrue(prefs("kast_prompts").contains("7"))
    }

    @Test
    @Config(qualifiers = "+night")
    fun launchesInDarkMode() {
        ActivityScenario.launch(MainActivity::class.java).use {
            title("Budget").assertIsDisplayed()
        }
    }
}
