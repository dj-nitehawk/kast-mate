package com.djnitehawk.kcalc

import android.Manifest
import android.content.ComponentName
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.compose.material3.Text
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.text.TextRange
import androidx.lifecycle.Lifecycle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.Shadows.shadowOf
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/** The home ledger: balance card, weekly breakdown, expense log and its dialogs. Travel is in [TravelBudgetTest]. */
class BudgetScreenTest : ComposeTest() {
    private val budget get() = BudgetStore.get(app)
    private lateinit var calc: CalcStore
    private lateinit var host: BudgetHost

    private fun show(calc: CalcStore = testCalc()) {
        this.calc = calc
        host = BudgetHost(budget, calc)
        compose.setContent { host.Content() }
    }

    @Test
    fun emptyLedger() {
        show()
        compose.onNodeWithText("Budget").assertIsDisplayed()
        compose.onNodeWithText(dateLabel(LocalDate.now())).assertIsDisplayed()
        compose.onNodeWithText("Remaining", substring = true).assertIsDisplayed()
        compose.onNodeWithText("$0.00", substring = true).assertIsDisplayed()
        compose.onNodeWithText("No expenses yet").assertIsDisplayed()
        compose.onNodeWithText("Tap + to add one", substring = true).assertIsDisplayed()
        compose.onNodeWithText("spent this month", substring = true).assertDoesNotExist()
    }

    @Test
    fun todayRefreshesOnReturnToForeground() {
        var date = LocalDate.of(2026, 12, 6)
        compose.setContent { Text(dateLabel(rememberToday { date })) }
        compose.onNodeWithText(dateLabel(date)).assertIsDisplayed()

        // Left open overnight: the date only changes while the app is in the background.
        compose.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        date = LocalDate.of(2026, 12, 7)
        compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        compose.onNodeWithText(dateLabel(date)).assertIsDisplayed()
    }

    @Test
    fun refreshesTheRateBehindTheLocalAmounts() {
        val fetched = mutableListOf<Currency>()
        show(testCalc { fetched += it; null })
        compose.waitForIdle()
        assertEquals(listOf(Currency.LKR), fetched)
    }

    @Test
    fun addExpenseRecordsTheCalculatorRate() {
        show(testCalcWithRate(300.0))
        compose.onNodeWithContentDescription("Add expense").performClick()
        compose.onNodeWithText("Add Expense").assertIsDisplayed()
        compose.onNodeWithText("Add").assertIsNotEnabled()

        compose.onNodeWithText("Amount").performTextReplacement("abc") // rejected
        compose.onNodeWithText("Add").assertIsNotEnabled()
        compose.onNodeWithText("Amount").performTextReplacement("0")
        compose.onNodeWithText("Add").assertIsNotEnabled()
        compose.onNodeWithText("Amount").performTextReplacement("12.5")
        compose.onNodeWithText("Description").performTextReplacement("  Lunch ")
        compose.onNodeWithText("Add").performClick()

        val expense = budget.expenses.single()
        assertEquals(1_250, expense.cents)
        assertEquals("Lunch", expense.description)
        assertEquals(ExpenseRate("LKR", 300.0), expense.rate)
        assertNull(expense.category)
        compose.onNodeWithText("Add Expense").assertDoesNotExist()
        compose.onNodeWithText("Lunch").assertIsDisplayed()
        compose.onNodeWithText("Today").assertIsDisplayed()
        compose.onAllNodesWithText("−$12.50", substring = true).assertCountEquals(2) // balance and row
        compose.onAllNodesWithText("−LKR 3,750.00", substring = true).assertCountEquals(2) // a deficit takes no fee off
    }

    @Test
    fun keyboardDoneAddsAndCancelDoesNot() {
        show()
        compose.onNodeWithContentDescription("Add expense").performClick()
        compose.onNodeWithText("Amount").performTextReplacement("5")
        compose.onNodeWithText("Amount").performImeAction()
        assertEquals(500, budget.expenses.single().cents)

        compose.onNodeWithContentDescription("Add expense").performClick()
        compose.onNodeWithText("Amount").performTextReplacement("7")
        compose.onNodeWithText("Cancel").performClick()
        assertEquals(1, budget.expenses.size)
        assertFalse(host.adding)
    }

    @Test
    fun editExpenseAdjustsTheBalance() {
        budget.updateBalance(10_000)
        budget.addExpense(1_250, "Lunch", null)
        show()

        compose.onNodeWithText("Lunch").performClick()
        compose.onNodeWithText("Edit Expense").assertIsDisplayed()
        compose.onNodeWithText("12.50").assertIsDisplayed()
        compose.onNodeWithText("Amount").performTextReplacement("20")
        compose.onNodeWithText("Description").performTextReplacement("Dinner")
        compose.onNodeWithText("Save").performClick()

        assertEquals(8_000, budget.balance)
        assertEquals("Dinner", budget.expenses.single().description)
        compose.onNodeWithText("Dinner").assertIsDisplayed()
        compose.onNodeWithText("$80.00", substring = true).assertIsDisplayed()
    }

    @Test
    fun swipeDeletesAndUndoRestores() {
        budget.updateBalance(10_000)
        val lunch = budget.addExpense(1_250, "Lunch", null)
        show()
        compose.mainClock.autoAdvance = false // the Undo snackbar would otherwise time out while the test waits

        compose.onNodeWithText("Lunch").performTouchInput { swipeLeft() }
        compose.mainClock.advanceTimeBy(2_000)
        assertTrue(budget.expenses.isEmpty())
        assertEquals(10_000, budget.balance)
        compose.onNodeWithText("Deleted $12.50 expense").assertIsDisplayed()

        compose.onNodeWithText("Undo").performClick()
        compose.mainClock.advanceTimeBy(2_000)
        assertEquals(listOf(lunch), budget.expenses.toList())
        assertEquals(8_750, budget.balance)
    }

    @Test
    fun undoExpiresWithTheSnackbar() {
        budget.addExpense(1_250, "Lunch", null)
        show()
        compose.mainClock.autoAdvance = false
        compose.onNodeWithText("Lunch").performTouchInput { swipeLeft() }
        compose.mainClock.advanceTimeBy(12_000)
        compose.onNodeWithText("Undo").assertDoesNotExist()
        assertTrue(budget.expenses.isEmpty())
    }

    @Test
    fun descriptionsDisplayReadably() {
        budget.addExpense(100, "UBER EATS", null, time = 3)
        budget.addExpense(100, "", null, time = 2)
        budget.addExpense(100, "iPhone case", null, time = 1)
        show()
        compose.onNodeWithText("Uber Eats").assertIsDisplayed()
        compose.onNodeWithText("Expense").assertIsDisplayed()
        compose.onNodeWithText("iPhone case").assertIsDisplayed()
    }

    @Test
    fun expensesAreGroupedByDay() {
        val today = LocalDate.now()
        val older = today.minusDays(3)
        val lastYear = today.minusYears(1)
        budget.addExpense(100, "Now", null, time = millis(today, LocalTime.of(0, 1)))
        budget.addExpense(100, "Yesterday's", null, time = millis(today.minusDays(1)))
        budget.addExpense(100, "Older", null, time = millis(older))
        budget.addExpense(100, "Last year", null, time = millis(lastYear))
        show()

        compose.onNodeWithText("Today").assertIsDisplayed()
        compose.onNodeWithText("Yesterday").assertIsDisplayed()
        val olderFormat = if (older.year == today.year) "EEE, MMM d" else "EEE, MMM d, yyyy"
        compose.onNodeWithText(DateTimeFormatter.ofPattern(olderFormat).format(older)).assertIsDisplayed()
        compose.onNodeWithText(DateTimeFormatter.ofPattern("EEE, MMM d, yyyy").format(lastYear)).assertIsDisplayed()
    }

    @Test
    fun dayHeadersShowTheDaysTotal() {
        val today = LocalDate.now()
        budget.addExpense(100, "Coffee", null, time = millis(today, LocalTime.of(0, 1)))
        budget.addExpense(250, "Lunch", null, time = millis(today, LocalTime.of(0, 2)))
        budget.addExpense(400, "Dinner", null, time = millis(today.minusDays(1)))
        show()

        // Exact matches, so the rows' "−$..." amounts don't count.
        compose.onNodeWithText("$3.50").assertIsDisplayed()
        compose.onNodeWithText("$4.00").assertIsDisplayed()
    }

    @Test
    fun editBalanceFromTheMenuOrALongPress() {
        show()
        menu("Edit Budget")
        compose.onNodeWithText("Remaining balance").assertIsDisplayed()
        compose.onNodeWithText("0.00").assertIsFocused()
        compose.onNodeWithText("0.00").performTextReplacement("1x") // rejected
        compose.onNodeWithText("0.00").performTextReplacement("500")
        compose.onNodeWithText("Save").performClick()
        assertEquals(50_000, budget.balance)
        compose.onNodeWithText("$500.00", substring = true).assertIsDisplayed()

        compose.onNodeWithText("Remaining", substring = true).performTouchInput { longClick() }
        compose.onNodeWithText("500.00").performTextReplacement("250.5")
        compose.onNodeWithText("500.00").assertDoesNotExist()
        compose.onNodeWithText("Save").performClick()
        assertEquals(25_050, budget.balance)

        compose.onNodeWithText("Remaining", substring = true).performTouchInput { longClick() }
        compose.onNodeWithText("Cancel").performClick()
        compose.onNodeWithText("Remaining balance").assertDoesNotExist()
        assertEquals(25_050, budget.balance)
    }


    @Test
    fun withCategoriesEditBudgetOpensWithoutFocusingTheBalance() {
        budget.updateCategories(listOf(Category("food", "Food", 5_000)), 10_000)
        show()
        menu("Edit Budget")
        compose.onNodeWithText("100.00").assertIsNotFocused()
            // Not selected either, so a tap into it puts the cursor at the end.
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.TextSelectionRange, TextRange(6)))
    }

    @Test
    fun editBudgetPicksThePayday() {
        show()
        menu("Edit Budget")
        compose.onNodeWithText("1st").performClick()
        compose.onNodeWithText("5").performClick()
        compose.onNodeWithText("Cancel").performClick()
        assertEquals(1, budget.payday)

        menu("Edit Budget")
        compose.onNodeWithText("1st").performClick()
        compose.onNodeWithText("5").performClick()
        compose.onNodeWithText("5th").assertIsDisplayed()
        val month = budget.budgetMonth(payday = 5)
        compose.onNodeWithText(dayRange(month.start, month.endInclusive)).assertIsDisplayed()
        compose.onNodeWithText("Save").performClick()
        assertEquals(5, budget.payday)
    }

    @Test
    fun aPaydayChangeAloneDoesNotBlockSave() {
        // The saved payday's month holds Food's spending; the picked one starts today and leaves it out, so Food's
        // unspent allocation claims more than the balance. Like a new month starting, that's not an allocation edit.
        val today = LocalDate.now()
        val saved = if (today.dayOfMonth == 1) 2 else 1
        budget.updatePayday(saved)
        budget.updateCategories(listOf(Category("food", "Food", 50_000)), 60_000)
        budget.addExpense(30_000, "Groceries", null, time = millis(budget.budgetMonth(today).start), category = "food")
        show()
        menu("Edit Budget")
        compose.onNodeWithText(ordinal(saved)).performClick()
        compose.onNodeWithText("${today.dayOfMonth}").performClick()
        compose.onNodeWithText("−$200.00 unallocated").assertExists()
        compose.onNodeWithText("Lower a category", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Save").assertIsEnabled().performClick()
        assertEquals(today.dayOfMonth, budget.payday)
    }

    @Test
    fun travelHasNoPayday() {
        budget.switchMode("LKR")
        show()
        menu("Edit Budget")
        compose.onNodeWithText("Trip total").assertIsDisplayed()
        compose.onNodeWithText("Payday").assertDoesNotExist()
    }

    @Test
    fun negativeBalanceStartsTheEditEmpty() {
        budget.updateBalance(-100)
        show()
        menu("Edit Budget")
        compose.onNodeWithText("Save").assertIsNotEnabled()
        compose.onNodeWithText("$").performTextReplacement("1")
        compose.onNodeWithText("Save").assertIsEnabled()
    }

    @Test
    fun editBudgetSavesHomeCategoriesAndTheBalance() {
        budget.updateBalance(10_000)
        budget.addExpense(2_000, "Lunch", null)
        show()
        menu("Edit Budget")
        compose.onAllNodes(hasSetTextAction())[0].assertTextContains("80.00") // the balance, not the month's budget
        compose.onNodeWithText("Add Category").performClick()
        compose.onAllNodes(hasSetTextAction())[1].performTextReplacement("Food")
        compose.onAllNodes(hasSetTextAction())[2].performTextReplacement("100")
        compose.onNodeWithText("−$20.00 unallocated").assertExists()
        compose.onNodeWithText("Lower a category or raise the balance").assertExists()
        compose.onNodeWithText("Save").assertIsNotEnabled()

        compose.onAllNodes(hasSetTextAction())[0].performTextReplacement("500")
        compose.onNodeWithText("$400.00 unallocated").assertExists()
        compose.onNodeWithText("Save").performClick()

        assertEquals(listOf("Food" to 10_000L), budget.categories.map { it.name to it.allocated })
        assertEquals(50_000, budget.balance)
    }

    @Test
    fun homeCardSwipesBetweenWeeksAndThisMonthsCategories() {
        val today = LocalDate.now()
        budget.updateBalance(50_000)
        budget.updateCategories(listOf(Category("food", "Food", 10_000)), 0)
        budget.addExpense(4_000, "Lunch", null, time = millis(today), category = "food")
        budget.addExpense(3_000, "Old lunch", null, time = millis(today.minusMonths(1)), category = "food")
        show()

        compose.onNodeWithContentDescription("Show breakdown").performClick()
        compose.onNodeWithContentDescription("Page 1 of 2").assertExists()
        compose.onNodeWithText("This week", substring = true).assertExists()

        compose.onNodeWithText("Week 1", substring = true).performTouchInput { swipeLeft() }
        compose.onNodeWithContentDescription("Page 2 of 2").assertExists()
        compose.onNodeWithText("$40.00 of\u00A0$100.00", substring = true).assertExists() // last month's lunch not counted
        compose.onNodeWithText("$60.00 left", substring = true).assertExists()
        compose.onNodeWithText("$370.00", substring = true).assertExists() // unallocated: 430 left, Food claims 60

        compose.onNodeWithContentDescription("Hide breakdown", useUnmergedTree = true).performClick()
        compose.onNodeWithContentDescription("Show breakdown").performClick()
        compose.onNodeWithContentDescription("Page 2 of 2").assertExists()
    }

    @Test
    fun pickedWeekShowsOnlyThatWeeksCategorySpending() {
        val today = LocalDate.now()
        budget.updateBalance(50_000)
        budget.updateCategories(listOf(Category("food", "Food", 10_000), Category("fun", "Fun", 0)), 0)
        // Put week 2 entirely in the past, with expenses on both edges and just outside them.
        budget.updatePayday(today.minusDays(16).dayOfMonth)
        val week = budget.weeklyBreakdown(today)[1]
        budget.addExpense(4_000, "Dinner", null, time = millis(week.start.minusDays(1)), category = "food")
        budget.addExpense(200, "Coffee", ExpenseRate("LKR", 250.0), time = millis(week.start), category = "food")
        budget.addExpense(300, "Lunch", null, time = millis(week.end), category = "food")
        budget.addExpense(700, "Movie", null, time = millis(week.end), category = "fun")
        budget.addExpense(300, "Bus", null, time = millis(week.start))
        budget.addExpense(800, "Taxi", null, time = millis(week.end.plusDays(1)))
        show(testCalcWithRate(300.0))

        compose.onNodeWithContentDescription("Show breakdown").performClick()
        compose.onNodeWithText("Week 2 · ", substring = true).performClick()
        compose.onNodeWithText("Week 2 · ", substring = true).performTouchInput { swipeLeft() }
        compose.onNodeWithText("Week 2 · Category Spending").assertExists()
        val funTile = compose.onNodeWithText("Fun").assertTextContains("$7.00 spent")
        val foodTile = compose.onNodeWithText("Food").assertTextContains("$5.00 spent")
        foodTile.assertTextContains("LKR 1,400.00") // Coffee at its recorded rate, Lunch at the current rate
        assertTrue(funTile.getUnclippedBoundsInRoot().top < foodTile.getUnclippedBoundsInRoot().top)
        compose.onNodeWithText("$3.00 spent").assertExists()
        compose.onNodeWithText("Unallocated").assertDoesNotExist()
        // Only the overall balance bar remains above the pager.
        compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo)).assertCountEquals(1)
        compose.onNodeWithText(" left", substring = true).assertDoesNotExist()

        foodTile.performClick()
        compose.onNodeWithText("Food expenses in week 2").assertExists()
        foodTile.assertTextContains("$5.00 spent")
        compose.onNodeWithText("Fun").assertDoesNotExist()
        foodTile.performClick()

        compose.onNodeWithText("Food").performTouchInput { swipeRight() }
        compose.onNodeWithText("Week 2 · ", substring = true).performClick()
        compose.onNodeWithText("Week 2 · ", substring = true).performTouchInput { swipeLeft() }
        compose.onNodeWithText("Category Spending", substring = true).assertDoesNotExist()
        compose.onNodeWithText("$45.00 of\u00A0$100.00").assertExists()
        compose.onNodeWithText("$55.00 left").assertExists()
        compose.onNodeWithText("$11.00 spent").assertExists()
        compose.onNodeWithText("Unallocated").assertExists()
    }

    @Test
    fun tappingAWeekOrCategoryFiltersTheLog() {
        val today = LocalDate.now()
        budget.updateBalance(50_000)
        budget.updateCategories(listOf(Category("food", "Food", 10_000)), 0)
        budget.addExpense(4_000, "Lunch", null, time = millis(today), category = "food")
        budget.addExpense(1_000, "Coffee", null, time = millis(today))
        budget.addExpense(3_000, "Old lunch", null, time = millis(today.minusMonths(1)), category = "food")
        show()
        val weeks = budget.weeklyBreakdown(today)
        val current = weeks.indexOfFirst { today <= it.end }
        // The expanded card can push rows off screen, out of composition, so this scrolls the log to look, then back.
        val log = compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange))
        fun logShows(text: String) = runCatching { log.performScrollToNode(hasText(text)) }.isSuccess
            .also { log.performScrollToIndex(0) }

        compose.onNodeWithContentDescription("Show breakdown").performClick()
        // Only a started week with spending can be picked; here that's this week.
        val pickable = SemanticsMatcher("pickable") { it.config.getOrNull(SemanticsActions.OnClick)?.label == "Show only these expenses" }
        compose.onAllNodes(pickable).assertCountEquals(1)
        compose.onNodeWithText("This week", substring = true).performClick()
        compose.onNodeWithText("Week ${current + 1} expenses").assertExists()
        weeks.indices.filter { it != current }.forEach {
            compose.onNodeWithText("Week ${it + 1} · ", substring = true).assertDoesNotExist()
        }
        assertTrue(logShows("Coffee"))
        assertFalse(logShows("Old lunch"))
        compose.onNodeWithText("This week", substring = true).performClick()
        compose.onNodeWithText("Recent expenses").assertExists()
        assertTrue(logShows("Old lunch"))

        compose.onNodeWithText("This week", substring = true).performTouchInput { swipeLeft() }
        compose.onNodeWithText("Food").performClick()
        compose.onNodeWithText("Food expenses this month").assertExists()
        compose.onNodeWithText("Unallocated").assertDoesNotExist()
        assertTrue(logShows("Lunch"))
        assertFalse(logShows("Coffee"))
        assertFalse(logShows("Old lunch")) // not counted in this month's Food

        // Swiping back keeps the category, and a week narrows it further.
        compose.onNodeWithText("Food").performTouchInput { swipeRight() }
        compose.onNodeWithText("Food expenses this month").assertExists()
        compose.onNodeWithText("This week", substring = true).performClick()
        compose.onNodeWithText("Food expenses in week ${current + 1}").assertExists()
        assertTrue(logShows("Lunch"))
        assertFalse(logShows("Coffee"))

        // Collapsing the card keeps both picks.
        compose.onNodeWithContentDescription("Hide breakdown", useUnmergedTree = true).performClick()
        compose.onNodeWithText("Food expenses in week ${current + 1}").assertExists()
        assertFalse(logShows("Coffee"))

        compose.onNodeWithContentDescription("Show breakdown").performClick()
        compose.onNodeWithText("This week", substring = true).performClick()
        compose.onNodeWithText("Food expenses this month").assertExists()
    }

    @Test
    fun tilesWithNothingToShowShakeAndKeepTheCardOpen() {
        val today = LocalDate.now()
        budget.updateCategories(listOf(Category("food", "Food", 10_000), Category("fun", "Fun", 0)), 0)
        budget.addExpense(4_000, "Lunch", null, time = millis(today), category = "food")
        val current = budget.weeklyBreakdown(today).indexOfFirst { today <= it.end }
        // Fun's only spending is this month, but not this week.
        val other = budget.weeklyBreakdown(today)[if (current > 0) current - 1 else current + 1]
        budget.addExpense(500, "Bowling", null, time = millis(other.start), category = "fun")
        show()
        val empty = SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "No expenses to show")
        val pickable = SemanticsMatcher("pickable") { it.config.getOrNull(SemanticsActions.OnClick)?.label == "Show only these expenses" }

        // Upcoming weeks and started ones without spending, whose long press still edits the budget.
        compose.onNodeWithContentDescription("Show breakdown").performClick()
        compose.onAllNodes(empty).assertCountEquals(budget.weeklyBreakdown(today).count { it.start > today || it.expenses.isEmpty() })
        compose.onAllNodes(empty).onFirst().performClick()
        compose.onNodeWithContentDescription("Hide breakdown", useUnmergedTree = true).assertExists()
        compose.onNodeWithText("Recent expenses").assertExists()
        compose.onAllNodes(empty).onFirst().performTouchInput { longClick() }
        compose.onNodeWithText("Remaining balance").assertExists()
        compose.onNodeWithText("Cancel").performClick()

        // With Fun picked, this week (only Food's lunch) has nothing to show.
        compose.onNodeWithText("This week", substring = true).performTouchInput { swipeLeft() }
        compose.onNodeWithText("Fun").assert(pickable).performClick()
        compose.onNodeWithText("Fun").performTouchInput { swipeRight() }
        compose.onNodeWithText("This week", substring = true).assert(empty).performClick()
        compose.onNodeWithContentDescription("Hide breakdown", useUnmergedTree = true).assertExists()
        compose.onNodeWithText("Fun expenses this month").assertExists()

        // With this week picked instead, Fun has nothing left to show.
        compose.onNodeWithText("This week", substring = true).performTouchInput { swipeLeft() }
        compose.onNodeWithText("Fun").performClick()
        compose.onNodeWithText("Food").performTouchInput { swipeRight() }
        compose.onNodeWithText("This week", substring = true).performClick()
        compose.onNodeWithText("This week", substring = true).performTouchInput { swipeLeft() }
        compose.onNodeWithText("Fun").assert(empty).assertTextContains("$0.00 spent").performClick()
        compose.onNodeWithContentDescription("Hide breakdown", useUnmergedTree = true).assertExists()
        compose.onNodeWithText("Week ${current + 1} expenses").assertExists()
        compose.onNodeWithText("Food").performClick()
        compose.onNodeWithText("Food expenses in week ${current + 1}").assertExists()
    }

    @Test
    fun longPressOnAPickableTileStillEditsTheBudget() {
        budget.addExpense(1_000, "Coffee", null, time = millis(LocalDate.now()))
        show()
        compose.onNodeWithContentDescription("Show weekly breakdown").performClick()
        compose.onNodeWithText("This week", substring = true).performTouchInput { longClick() }
        compose.onNodeWithText("Remaining balance").assertExists()
        compose.onNodeWithText("Cancel").performClick()
        compose.onNodeWithText("Recent expenses").assertExists() // not picked
    }

    @Test
    fun switchingModesClearsTheFilter() {
        budget.updateCategories(listOf(Category("food", "Food", 10_000)), 0)
        budget.addExpense(4_000, "Lunch", null, time = millis(LocalDate.now()), category = "food")
        show()
        compose.onNodeWithContentDescription("Show breakdown").performClick()
        compose.onNodeWithText("Week 1", substring = true).performTouchInput { swipeLeft() }
        compose.onNodeWithText("Food").performClick()
        compose.onNodeWithText("Food expenses this month").assertExists()

        menu("Switch to Travel")
        menu("Switch to Home")
        compose.onNodeWithText("Recent expenses").assertExists()
    }

    @Test
    fun kastImportWhileFilteredScrollsToTheExpense() {
        repeat(30) { budget.addExpense(100, "Old $it", null, time = millis(LocalDate.now().minusDays(it + 1L))) }
        val added = budget.addExpense(100, "Oldest", null, time = millis(LocalDate.now().minusDays(60)))
        budget.addExpense(100, "Coffee", null, time = millis(LocalDate.now()))
        show()
        compose.onNodeWithContentDescription("Show weekly breakdown").performClick()
        compose.onNodeWithText("This week", substring = true).performClick()

        compose.runOnIdle { host.scrollToId = added.id }
        compose.waitForIdle()
        compose.onNodeWithText("Recent expenses").assertDoesNotExist() // scrolled past the header
        compose.onNodeWithText("Oldest").assertIsDisplayed()
    }

    @Test
    fun pullingTheLogDownExpandsTheCard() {
        budget.addExpense(1_000, "Coffee", null, time = millis(LocalDate.now()))
        show()
        compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)).performTouchInput { swipeDown() }
        compose.onNodeWithContentDescription("Hide weekly breakdown", useUnmergedTree = true).assertExists()
    }

    @Test
    fun clearAllDropsThePicks() {
        budget.addExpense(1_000, "Coffee", null, time = millis(LocalDate.now()))
        show()
        compose.onNodeWithContentDescription("Show weekly breakdown").performClick()
        compose.onNodeWithText("This week", substring = true).performClick()
        menu("Clear All")
        compose.onNodeWithText("Clear").performClick()
        compose.onNodeWithText("Recent expenses").assertExists()
    }

    @Test
    fun noHomeCategoriesMeansNoPages() {
        show()
        compose.onNodeWithContentDescription("Show weekly breakdown").performClick()
        compose.onNodeWithText("Week 1", substring = true).assertExists()
        compose.onAllNodes(hasContentDescription("Page ", substring = true)).assertCountEquals(0)
        compose.onNodeWithContentDescription("Hide weekly breakdown").assertExists()
    }

    @Test
    fun addExpensePicksAHomeCategory() {
        budget.updateCategories(listOf(Category("food", "Food", 10_000), Category("fun", "Fun", 0)), 0)
        show()
        compose.onNodeWithContentDescription("Add expense").performClick()
        compose.onNode(hasText("Fun") and !hasSetTextAction()).performClick().assertIsSelected()
        compose.onNodeWithText("Amount").performTextReplacement("12")
        compose.onNodeWithText("Add").performClick()

        assertEquals("fun", budget.expenses.single().category)
    }

    @Test
    fun weeklyBreakdownShowsEachWeek() {
        val today = LocalDate.now()
        budget.updateBalance(40_000)
        budget.addExpense(1_000, "Coffee", null, time = millis(today))
        if (today.dayOfMonth > 8) budget.addExpense(50_000, "Early", null, time = millis(today.withDayOfMonth(1)))
        show(testCalcWithRate(300.0))
        val weeks = budget.weeklyBreakdown(today)
        val spent = weeks.sumOf { it.spent }

        compose.onNodeWithText("${formatMoney(spent)} of ${formatMoney(budget.balance + spent)} spent this month", substring = true)
            .assertIsDisplayed()
        compose.onNodeWithText("Week 1", substring = true).assertDoesNotExist()

        compose.onNodeWithContentDescription("Show weekly breakdown").performClick()
        compose.onNodeWithContentDescription("Hide weekly breakdown").assertExists()
        compose.onNodeWithText("This week", substring = true).assertExists()
        val dayFormat = DateTimeFormatter.ofPattern("MMM d")
        weeks.forEachIndexed { i, week ->
            val label = "Week ${i + 1} · ${dayFormat.format(week.start)}-${week.end.dayOfMonth}"
            compose.onNodeWithText(label, substring = true).assertExists()
            val left = week.allotment - week.spent
            val expected = when {
                week.start > today -> formatMoney(week.allotment)
                left < 0 -> "Over by ${formatMoney(-left)}"
                today <= week.end -> "${formatMoney(left)} left"
                else -> "Saved ${formatMoney(left)}"
            }
            compose.onAllNodesWithText(expected, substring = true).onFirst().assertExists()
        }

        compose.onNodeWithContentDescription("Hide weekly breakdown", useUnmergedTree = true)
            .performScrollTo()
            .performClick()
        compose.onNodeWithContentDescription("Show weekly breakdown").assertExists()
    }

    @Test
    fun lastMonthsSpendingStaysInTheLogButNotInThisMonthsTotal() {
        val today = LocalDate.now()
        budget.updateBalance(40_000)
        budget.addExpense(1_000, "Coffee", null, time = millis(today))
        budget.addExpense(5_000, "Last month", null, time = millis(budget.budgetMonth(today).start.minusDays(1)))
        show()

        compose.onNodeWithText("$10.00 of ${formatMoney(budget.balance + 1_000)} spent this month", substring = true)
            .assertIsDisplayed()
        compose.onNodeWithText("Last month").assertExists()
    }

    @Test
    fun balanceShowsWhatItBuysLocally() {
        budget.updateBalance(10_200)
        show(testCalcWithRate(300.0))
        compose.onNodeWithText("LKR 30,000.00", substring = true).assertIsDisplayed()
    }

    @Test
    fun clearAllAsksFirst() {
        budget.updateBalance(5_000)
        budget.addExpense(100, "Lunch", null)
        show()

        menu("Clear All")
        compose.onNodeWithText("This deletes every expense and resets the balance to $0.00.").assertIsDisplayed()
        compose.onNodeWithText("Cancel").performClick()
        assertEquals(1, budget.expenses.size)

        menu("Clear All")
        compose.onNodeWithText("Clear").performClick()
        assertTrue(budget.expenses.isEmpty())
        assertEquals(0, budget.balance)
        compose.onNodeWithText("No expenses yet").assertIsDisplayed()
    }

    @Test
    fun clearAllAtHomeKeepsCategoriesWithoutSayingSo() {
        val food = Category("food", "Food", 10_000)
        budget.updateCategories(listOf(food), 0)
        budget.addExpense(100, "Lunch", null, category = "food")
        show()

        menu("Clear All")
        compose.onNodeWithText("This deletes every expense and resets the balance to $0.00.").assertIsDisplayed()
        compose.onNodeWithText("Clear").performClick()
        assertEquals(listOf(food), budget.categories.toList())
    }

    @Test
    fun switchingModesRestoresEachModesCurrency() {
        show()
        menu("Switch to Travel")
        compose.onNodeWithText("Travel Budget").assertIsDisplayed()
        assertTrue(budget.travel)
        assertEquals(Currency.LKR, calc.currency) // travel had none yet

        compose.runOnIdle { calc.selectCurrency(Currency.THB) }
        menu("Switch to Home")
        compose.onNodeWithText("Budget").assertIsDisplayed()
        assertEquals(Currency.LKR, calc.currency)

        menu("Switch to Travel")
        assertEquals(Currency.THB, calc.currency)
    }

    @Test
    fun clearAllDropsAPendingUndo() {
        budget.addExpense(100, "Lunch", null)
        show()
        compose.mainClock.autoAdvance = false
        compose.onNodeWithText("Lunch").performTouchInput { swipeLeft() }
        compose.mainClock.advanceTimeBy(2_000)
        compose.onNodeWithText("Undo").assertExists()
        compose.mainClock.autoAdvance = true

        menu("Clear All")
        compose.onNodeWithText("Clear").performClick()
        compose.onNodeWithText("Undo").assertDoesNotExist()
        assertTrue(budget.expenses.isEmpty())
        assertEquals(0, budget.balance)
    }

    @Test
    fun onlyTheLatestDeletionCanBeUndone() {
        val lunch = budget.addExpense(100, "Lunch", null)
        val taxi = budget.addExpense(200, "Taxi", null)
        show()
        compose.mainClock.autoAdvance = false
        compose.onNodeWithText("Lunch").performTouchInput { swipeLeft() }
        compose.mainClock.advanceTimeBy(2_000)
        compose.onNodeWithText("Taxi").performTouchInput { swipeLeft() }
        compose.mainClock.advanceTimeBy(2_000)
        compose.onNodeWithText("Undo").performClick()
        compose.mainClock.advanceTimeBy(2_000)
        assertEquals(listOf(taxi), budget.expenses.toList())
        assertEquals(-200, budget.balance)
        assertFalse(lunch in budget.expenses)
    }

    @Test
    fun kastAddWhileEditBudgetIsOpenStaysDeducted() {
        budget.updateBalance(100_000)
        show()
        menu("Edit Budget")
        compose.onNodeWithText("Remaining balance").assertIsDisplayed()
        compose.runOnIdle { budget.addExpense(5_000, "UBER EATS", null) } // a KAST Add arriving via onNewIntent
        compose.onNodeWithText("Save").performClick()
        assertEquals(95_000, budget.balance)
    }

    @Test
    fun switchingModesDropsAPendingUndo() {
        budget.addExpense(100, "Lunch", null)
        show()
        compose.mainClock.autoAdvance = false
        compose.onNodeWithText("Lunch").performTouchInput { swipeLeft() }
        compose.mainClock.advanceTimeBy(2_000)
        compose.onNodeWithText("Undo").assertExists()
        compose.mainClock.autoAdvance = true

        menu("Switch to Travel")
        compose.onNodeWithText("Undo").assertDoesNotExist()
    }

    @Test
    fun kastNotificationsOpensListenerSettingsOncePromptsAreAllowed() {
        shadowOf(compose.activity.application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        show()
        menu("KAST Notifications")
        compose.waitForIdle()

        val started = shadowOf(compose.activity).nextStartedActivity
        assertEquals(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS, started.action)
        assertEquals(
            ComponentName(app, KastListener::class.java).flattenToString(),
            started.getStringExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME),
        )
    }

    @Test
    fun kastNotificationsOpensAppSettingsWhenPromptsAreDenied() {
        show()
        menu("KAST Notifications")
        compose.waitForIdle()

        val request = shadowOf(compose.activity).lastRequestedPermission
        assertEquals(listOf(Manifest.permission.POST_NOTIFICATIONS), request.requestedPermissions.toList())
        @Suppress("DEPRECATION")
        compose.activity.onRequestPermissionsResult(request.requestCode, request.requestedPermissions, intArrayOf(PackageManager.PERMISSION_DENIED))
        compose.waitForIdle()

        val started = shadowOf(compose.activity).nextStartedActivity
        assertEquals(Settings.ACTION_APP_NOTIFICATION_SETTINGS, started.action)
        assertEquals(app.packageName, started.getStringExtra(Settings.EXTRA_APP_PACKAGE))
    }

    @Test
    fun kastImportOfAnExpenseNoLongerLoggedIsIgnored() {
        budget.addExpense(100, "Lunch", null)
        show()
        compose.runOnIdle { host.scrollToId = "deleted" }
        compose.waitForIdle()
        assertNull(host.scrollToId)
        compose.onNodeWithText("Lunch").assertIsDisplayed()
    }

    @Test
    fun kastImportScrollsToTheNewExpense() {
        repeat(30) { budget.addExpense(100, "Old $it", null, time = millis(LocalDate.now().minusDays(it + 1L))) }
        val added = budget.addExpense(100, "Oldest", null, time = millis(LocalDate.now().minusDays(60)))
        show()
        compose.onNodeWithText("Oldest").assertDoesNotExist()

        compose.runOnIdle { host.scrollToId = added.id }
        compose.waitForIdle()
        compose.onNodeWithText("Oldest").assertIsDisplayed()
        assertNull(host.scrollToId)
        compose.onNodeWithText("Select Category").assertDoesNotExist() // home has no categories
    }


    @Test
    fun kastImportScrollsTheExpenseJustBelowItsDayHeader() {
        val ids = List(30) { budget.addExpense(100, "Old $it", null, time = millis(LocalDate.now().minusDays(it + 1L))).id }
        show()

        compose.runOnIdle { host.scrollToId = ids[15] }
        compose.waitForIdle()
        val day = LocalDate.now().minusDays(16)
        val dayFormat = if (day.year == LocalDate.now().year) "EEE, MMM d" else "EEE, MMM d, yyyy"
        val header = compose.onNodeWithText(DateTimeFormatter.ofPattern(dayFormat).format(day)).getUnclippedBoundsInRoot()
        val row = compose.onNodeWithText("Old 15").getUnclippedBoundsInRoot()
        assertTrue(row.top >= header.bottom) // not under its sticky day header
        compose.onNodeWithText("Old 14").assertDoesNotExist() // the day before it is scrolled past
    }

    @Test
    fun kastImportAsksForAHomeCategory() {
        budget.updateCategories(listOf(Category("food", "Food", 10_000)), 0)
        val imported = budget.addExpense(812, "UBER EATS", null)
        show()

        compose.runOnIdle { host.scrollToId = imported.id }
        compose.onNodeWithText("Select Category").assertIsDisplayed()
        compose.onNode(hasText("Food") and !hasSetTextAction()).performClick()
        compose.mainClock.advanceTimeBy(PICK_PAUSE)

        assertEquals("food", budget.expenses.single().category)
        compose.onNodeWithText(" · Food", substring = true).assertIsDisplayed()
    }
}
