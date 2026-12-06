package com.djnitehawk.kcalc

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

class BudgetStoreTest : AppTest() {
    private val store get() = BudgetStore.get(app)

    /** The store as a fresh process would load it from prefs. */
    private fun reloaded(): BudgetStore {
        BudgetStore.reset()
        return BudgetStore.get(app)
    }

    @Test
    fun getReturnsTheSharedInstance() {
        assertSame(BudgetStore.get(app), BudgetStore.get(app.applicationContext))
    }

    @Test
    fun addExpenseDeductsKeepsNewestFirstAndPersists() {
        store.updateBalance(10_000)
        val rate = ExpenseRate("LKR", 300.0)
        val middle = store.addExpense(200, "Middle", rate, time = recent + 2_000)
        val newest = store.addExpense(300, "Newest", null, time = recent + 3_000, category = "c1")
        val oldest = store.addExpense(100, "Oldest", null, time = recent + 1_000)

        assertEquals(listOf(newest, middle, oldest), store.expenses)
        assertEquals(9_400, store.balance)
        assertEquals(Expense(middle.id, 200, "Middle", recent + 2_000, rate), middle)
        assertEquals("c1", newest.category)
        assertEquals(listOf(newest, middle, oldest), reloaded().expenses.toList())
        assertEquals(9_400, reloaded().balance)
    }

    @Test
    fun addExpenseDefaultsToNow() {
        val before = System.currentTimeMillis()
        val expense = store.addExpense(100, "", null)
        assertTrue(expense.time in before..System.currentTimeMillis())
    }

    @Test
    fun expensesWithTheSameTimeKeepTheirAddingOrder() {
        val first = store.addExpense(100, "First", null, time = 1_000)
        val second = store.addExpense(100, "Second", null, time = 1_000)
        assertEquals(listOf(first, second), store.expenses)
    }

    @Test
    fun deleteExpenseRefundsAndRestoreUndoesIt() {
        store.updateBalance(1_000)
        val a = store.addExpense(100, "A", null, time = recent + 1_000)
        val b = store.addExpense(200, "B", null, time = recent + 2_000)

        assertTrue(store.deleteExpense(a))
        assertEquals(listOf(b), store.expenses)
        assertEquals(800, store.balance)
        assertFalse(store.deleteExpense(a))
        assertEquals(800, store.balance)

        store.restoreExpense(a)
        assertEquals(listOf(b, a), store.expenses)
        assertEquals(700, store.balance)
        assertEquals(listOf(b, a), reloaded().expenses.toList())
    }

    @Test
    fun homeLoadKeepsOnlyThisMonthAndTheThreeBefore() {
        val cutoff = LocalDate.now().withDayOfMonth(1).minusMonths(3)
        val kept = store.addExpense(100, "Kept", null, time = millis(cutoff, LocalTime.MIN))
        store.addExpense(200, "Dropped", null, time = millis(cutoff.minusDays(1), LocalTime.MAX))

        assertEquals(listOf(kept), reloaded().expenses.toList())
        assertEquals(-300, store.balance) // already deducted, so dropping doesn't refund

        store.switchMode("LKR")
        val trip = store.addExpense(300, "Old trip", null, time = 1_000)
        assertEquals(listOf(trip), reloaded().expenses.toList()) // travel keeps the whole trip
    }

    @Test
    fun updateExpenseAdjustsTheBalanceByTheDifference() {
        store.updateBalance(1_000)
        val e = store.addExpense(300, "Lunch", null, time = 1_000, category = "c1")
        store.updateExpense(e, 500, "Dinner", null)

        assertEquals(listOf(e.copy(cents = 500, description = "Dinner", category = null)), store.expenses)
        assertEquals(500, store.balance)
        assertEquals(500, reloaded().balance)
    }

    @Test
    fun updateExpenseIgnoresUnknownEntries() {
        store.updateBalance(1_000)
        store.updateExpense(Expense("missing", 100, "", 0), 500, "x", null)
        assertEquals(1_000, store.balance)
        assertTrue(store.expenses.isEmpty())
    }

    @Test
    fun switchModeSwapsLedgersAndRemembersEachModesCurrency() {
        store.updateBalance(5_000)
        val home = store.addExpense(100, "Home", null, time = recent)
        assertFalse(store.travel)

        assertNull(store.switchMode("LKR")) // travel has no currency yet
        assertTrue(store.travel)
        assertEquals(0, store.balance)
        assertTrue(store.expenses.isEmpty())
        store.updateBalance(20_000)
        val trip = store.addExpense(300, "Trip", null, time = 2_000)

        assertEquals("LKR", store.switchMode("THB"))
        assertFalse(store.travel)
        assertEquals(4_900, store.balance)
        assertEquals(listOf(home), store.expenses)

        assertEquals("THB", store.switchMode("LKR"))
        assertEquals(19_700, store.balance)
        assertEquals(listOf(trip), store.expenses)

        val again = reloaded()
        assertTrue(again.travel)
        assertEquals(listOf(trip), again.expenses.toList())
    }

    @Test
    fun updateCategoriesMovesTheTotalAndUncategorizesRemovedOnes() {
        store.switchMode("LKR")
        val food = Category("food", "Food", 10_000)
        val taxi = Category("taxi", "Taxi", 5_000, icon = "Car")
        store.updateCategories(listOf(food, taxi), totalChange = 20_000)
        val e1 = store.addExpense(100, "Lunch", null, time = 1_000, category = "food")
        val e2 = store.addExpense(200, "Ride", null, time = 2_000, category = "taxi")
        val e0 = store.addExpense(50, "Stamps", null, time = 500)

        store.updateCategories(listOf(food.copy(allocated = 12_000)), totalChange = -1_000)

        assertEquals(listOf(food.copy(allocated = 12_000)), store.categories)
        assertEquals(listOf(e2.copy(category = null), e1, e0), store.expenses)
        assertEquals(20_000 - 350 - 1_000L, store.balance)
        val again = reloaded()
        assertEquals(listOf(food.copy(allocated = 12_000)), again.categories.toList())
        assertEquals(listOf(e2.copy(category = null), e1, e0), again.expenses.toList())
    }

    @Test
    fun clearAllInHomeKeepsCategoriesWithTheirAllocations() {
        store.updateCategories(listOf(Category("food", "Food", 1_000)), 1_000)
        store.addExpense(100, "A", null, category = "food")

        store.clearAll()

        assertTrue(store.expenses.isEmpty())
        assertEquals(0, store.balance)
        assertEquals(listOf(Category("food", "Food", 1_000)), store.categories)
    }

    @Test
    fun clearAllInTravelZeroesAllocationsButKeepsCategories() {
        store.switchMode("LKR")
        store.updateCategories(listOf(Category("food", "Food", 1_000, "Pizza")), 5_000)
        store.addExpense(100, "A", null, category = "food")

        store.clearAll()

        assertTrue(store.expenses.isEmpty())
        assertEquals(0, store.balance)
        assertEquals(listOf(Category("food", "Food", 0, "Pizza")), store.categories)
        assertEquals(listOf(Category("food", "Food", 0, "Pizza")), reloaded().categories.toList())
    }

    @Test
    fun homeAndTravelKeepSeparateCategories() {
        val food = Category("food", "Food", 1_000)
        val taxi = Category("taxi", "Taxi", 2_000)
        store.updateCategories(listOf(food), 0)
        store.switchMode("LKR")
        assertTrue(store.categories.isEmpty())
        store.updateCategories(listOf(taxi), 0)

        store.switchMode("LKR")
        assertEquals(listOf(food), store.categories)
        assertEquals(listOf(food), reloaded().categories.toList())
        store.switchMode("LKR")
        assertEquals(listOf(taxi), store.categories)
    }

    @Test
    fun categoryBreakdownTakesOverspendingFromThePool() {
        store.switchMode("LKR")
        val food = Category("food", "Food", 10_000)
        val taxi = Category("taxi", "Taxi", 5_000)
        store.updateCategories(listOf(food, taxi), totalChange = 30_000)
        val lunch = store.addExpense(4_000, "Lunch", null, time = 1_000, category = "food")
        val ride = store.addExpense(7_000, "Ride", null, time = 2_000, category = "taxi")
        val misc = store.addExpense(500, "Misc", null, time = 3_000)
        val gone = store.addExpense(250, "Gone", null, time = 4_000, category = "deleted")

        val b = store.categoryBreakdown()

        assertEquals(listOf(CategorySpend(food, 4_000, listOf(lunch)), CategorySpend(taxi, 7_000, listOf(ride))), b.categories)
        assertEquals(6_000, b.categories[0].left)
        assertEquals(-2_000, b.categories[1].left)
        assertEquals(listOf(gone, misc), b.uncategorized)
        // Balance 30,000 - 11,750 spent; Food still claims 6,000, Taxi's overspending claims nothing more.
        assertEquals(18_250 - 6_000L, b.unallocated)
    }

    @Test
    fun categorySpendIsOnlyTrackedWithNothingAllocatedAndOverPastItsAllocation() {
        fun spend(allocated: Long, spent: Long) = CategorySpend(Category("c", "Food", allocated), spent, emptyList())

        val tracked = spend(0, 1_500)
        assertTrue(tracked.tracked)
        assertFalse(tracked.over)
        assertFalse(spend(1_000, 1_001).tracked)
        assertTrue(spend(1_000, 1_001).over)
        assertFalse(spend(1_000, 1_000).over)
    }

    @Test
    fun categoryBreakdownAcceptsADraft() {
        store.switchMode("LKR")
        store.addExpense(1_000, "Lunch", null, category = "food")
        val draft = listOf(Category("food", "Food", 3_000), Category("new", "New", 2_000))

        val b = store.categoryBreakdown(draft, balance = 10_000)

        assertEquals(listOf(1_000L, 0L), b.categories.map { it.spent })
        assertEquals(10_000 - 2_000 - 2_000L, b.unallocated)
        assertTrue(b.uncategorized.isEmpty())
    }

    @Test
    fun overspendingAloneDoesNotBlockSavingButDeepeningItDoes() {
        store.switchMode("LKR")
        val food = Category("food", "Food", 10_000)
        store.updateCategories(listOf(food), 10_000)
        store.addExpense(15_000, "Feast", null, category = "food")
        val balance = store.balance

        assertEquals(-5_000, store.categoryBreakdown().unallocated)
        assertFalse(store.overallocated(store.categoryBreakdown(), balance))
        val raised = store.categoryBreakdown(listOf(food.copy(allocated = 20_000)), balance)
        assertTrue(store.overallocated(raised, balance))
    }

    @Test
    fun tripTotalBelowWhatsSpentBlocksSavingOnlyOnceAnAllocationClaimsSome() {
        store.switchMode("LKR")
        store.updateBalance(100_000)
        store.addExpense(50_000, "Hotel", null)
        // The trip total lowered from 1,000 to 400.
        val balance = store.balance - 60_000

        assertFalse(store.overallocated(store.categoryBreakdown(balance = balance), balance))
        val claimed = store.categoryBreakdown(listOf(Category("food", "Food", 5_000)), balance)
        assertTrue(store.overallocated(claimed, balance))
    }

    @Test
    fun aPaydayChangeAloneDoesNotBlockSaving() {
        // Payday 1 counts the groceries in June; payday 10 starts the month today and leaves them out, so Food's
        // unspent allocation claims more than the balance. Like a new month starting, that's not an allocation edit.
        val today = LocalDate.of(2026, 6, 10)
        val food = Category("food", "Food", 50_000)
        store.updateCategories(listOf(food), 60_000)
        store.addExpense(30_000, "Groceries", null, time = millis(LocalDate.of(2026, 6, 2)), category = "food")
        val balance = store.balance

        val moved = store.categoryBreakdown(today = today, payday = 10)
        assertEquals(-20_000, moved.unallocated)
        assertFalse(store.overallocated(moved, balance, payday = 10, today = today))
        val raised = store.categoryBreakdown(listOf(food.copy(allocated = 60_000)), balance, today, payday = 10)
        assertTrue(store.overallocated(raised, balance, payday = 10, today = today))
    }

    @Test
    fun homeCategoryBreakdownCountsOnlyThisMonth() {
        val food = Category("food", "Food", 10_000)
        store.updateBalance(50_000)
        store.updateCategories(listOf(food), 0)
        val june = store.addExpense(4_000, "June", null, time = millis(LocalDate.of(2026, 6, 3)), category = "food")
        val misc = store.addExpense(500, "Misc", null, time = millis(LocalDate.of(2026, 6, 2)))
        store.addExpense(3_000, "May", null, time = millis(LocalDate.of(2026, 5, 31)), category = "food")
        store.addExpense(200, "May misc", null, time = millis(LocalDate.of(2026, 5, 30)))

        val b = store.categoryBreakdown(today = LocalDate.of(2026, 6, 10))

        assertEquals(listOf(CategorySpend(food, 4_000, listOf(june))), b.categories)
        assertEquals(listOf(misc), b.uncategorized)
        // Balance 50,000 - 7,700 spent; Food still claims 6,000 of June's allocation.
        assertEquals(42_300 - 6_000L, b.unallocated)
    }

    @Test
    fun weeksSplitTheMonthGivingLeftoverDaysToTheEarliest() {
        fun bounds(today: LocalDate) = store.weeklyBreakdown(today).map { it.start.dayOfMonth to it.end.dayOfMonth }
        assertEquals(listOf(1 to 7, 8 to 14, 15 to 21, 22 to 28), bounds(LocalDate.of(2026, 2, 10)))
        assertEquals(listOf(1 to 8, 9 to 16, 17 to 23, 24 to 30), bounds(LocalDate.of(2026, 6, 10)))
        assertEquals(listOf(1 to 8, 9 to 16, 17 to 24, 25 to 31), bounds(LocalDate.of(2026, 1, 10)))
        assertEquals(listOf(1 to 8, 9 to 15, 16 to 22, 23 to 29), bounds(LocalDate.of(2028, 2, 10)))
    }

    @Test
    fun weeksShareAnUntouchedBudgetEqually() {
        store.updateBalance(40_000)
        val weeks = store.weeklyBreakdown(LocalDate.of(2026, 6, 1))
        assertEquals(listOf(10_000L, 10_000L, 10_000L, 10_000L), weeks.map { it.allotment })
        assertEquals(listOf(0L, 0L, 0L, 0L), weeks.map { it.spent })
    }

    @Test
    fun pastWeeksSettleAtWhatTheySpent() {
        val june = { day: Int -> millis(LocalDate.of(2026, 6, day)) }
        val w1 = store.addExpense(4_000, "w1", null, time = june(3))
        val w2 = store.addExpense(12_000, "w2", null, time = june(16))
        store.addExpense(9_999, "May", null, time = millis(LocalDate.of(2026, 5, 31)))
        store.updateBalance(24_000) // June's budget: 24,000 left + 16,000 spent

        val weeks = store.weeklyBreakdown(LocalDate.of(2026, 6, 20))

        assertEquals(listOf(10_000L, 12_000L, 12_000L, 12_000L), weeks.map { it.allotment })
        assertEquals(listOf(4_000L, 12_000L, 0L, 0L), weeks.map { it.spent })
        assertEquals(listOf(listOf(w1), listOf(w2), emptyList(), emptyList()), weeks.map { it.expenses })
    }

    @Test
    fun currentWeekKeepsItsAllotmentUnlessOverspent() {
        val june = { day: Int -> millis(LocalDate.of(2026, 6, day)) }
        store.addExpense(3_000, "w1", null, time = june(2))
        val current = store.addExpense(12_000, "w2", null, time = june(10))
        store.updateBalance(25_000)
        val today = LocalDate.of(2026, 6, 10)

        assertEquals(listOf(10_000L, 12_333L, 12_333L, 12_334L), store.weeklyBreakdown(today).map { it.allotment })

        store.updateExpense(current, 15_000, "w2", null) // now over its 12,333 allotment
        assertEquals(listOf(10_000L, 12_333L, 11_000L, 11_000L), store.weeklyBreakdown(today).map { it.allotment })
    }

    @Test
    fun weeksSplitADeficitToo() {
        store.updateBalance(-4_000)
        assertEquals(listOf(-1_000L, -1_000L, -1_000L, -1_000L), store.weeklyBreakdown(LocalDate.of(2026, 6, 1)).map { it.allotment })
    }

    @Test
    fun weeklyBreakdownDefaultsToToday() {
        val weeks = store.weeklyBreakdown()
        val today = LocalDate.now()
        assertEquals(today.withDayOfMonth(1), weeks.first().start)
        assertEquals(today.withDayOfMonth(today.lengthOfMonth()), weeks.last().end)
    }

    @Test
    fun budgetMonthRunsFromPaydayToTheDayBeforeTheNext() {
        fun d(year: Int, month: Int, day: Int) = LocalDate.of(year, month, day)
        assertEquals(d(2026, 6, 1)..d(2026, 6, 30), store.budgetMonth(d(2026, 6, 10)))
        assertEquals(d(2026, 5, 25)..d(2026, 6, 24), store.budgetMonth(d(2026, 6, 10), payday = 25))
        assertEquals(d(2026, 6, 25)..d(2026, 7, 24), store.budgetMonth(d(2026, 6, 25), payday = 25))
        assertEquals(d(2025, 12, 25)..d(2026, 1, 24), store.budgetMonth(d(2026, 1, 1), payday = 25))
        // A payday past the month's end falls on its last day.
        assertEquals(d(2026, 1, 31)..d(2026, 2, 27), store.budgetMonth(d(2026, 2, 10), payday = 31))
        assertEquals(d(2026, 2, 28)..d(2026, 3, 30), store.budgetMonth(d(2026, 2, 28), payday = 31))
        assertEquals(d(2026, 3, 30)..d(2026, 4, 29), store.budgetMonth(d(2026, 4, 1), payday = 30))
    }

    @Test
    fun weeksAndCategoriesFollowThePayday() {
        val food = Category("food", "Food", 10_000)
        store.updateCategories(listOf(food), 0)
        store.updatePayday(25)
        val dec = store.addExpense(1_000, "Dec", null, time = millis(LocalDate.of(2026, 12, 30)), category = "food")
        val nov = store.addExpense(2_000, "Nov", null, time = millis(LocalDate.of(2026, 11, 25)), category = "food")
        store.addExpense(4_000, "Before", null, time = millis(LocalDate.of(2026, 11, 24)), category = "food")
        val today = LocalDate.of(2026, 12, 6)

        val weeks = store.weeklyBreakdown(today)
        // Nov 25 to Dec 24 is 30 days, so the first two weeks get the leftover days.
        assertEquals(
            listOf(LocalDate.of(2026, 11, 25), LocalDate.of(2026, 12, 3), LocalDate.of(2026, 12, 11), LocalDate.of(2026, 12, 18)),
            weeks.map { it.start },
        )
        assertEquals(LocalDate.of(2026, 12, 24), weeks.last().end)
        assertEquals(listOf(listOf(nov), emptyList(), emptyList(), emptyList()), weeks.map { it.expenses })
        assertEquals(listOf(nov), store.categoryBreakdown(today = today).categories.single().expenses)
        assertEquals(listOf(dec), store.categoryBreakdown(today = LocalDate.of(2026, 12, 30)).categories.single().expenses)
        // A draft payday, as the Edit Budget dialog previews it.
        assertEquals(listOf(6_000L), store.categoryBreakdown(today = LocalDate.of(2026, 11, 24), payday = 1).categories.map { it.spent })
    }

    @Test
    fun paydayDefaultsToTheFirstAndIsSaved() {
        assertEquals(1, store.payday)
        store.updatePayday(15)
        assertEquals(15, reloaded().payday)
    }


    @Test
    fun updateCategoriesSetsThePaydayOnlyAtHome() {
        store.updateCategories(emptyList(), 0, payday = 15)
        assertEquals(15, store.payday)
        store.switchMode("LKR")
        store.updateCategories(emptyList(), 0, payday = 20)
        assertEquals(15, store.payday)
        assertEquals(15, reloaded().payday)
    }

    @Test
    fun homeLoadKeepsThreeBudgetMonthsBeforeThisOne() {
        store.updatePayday(31) // falls on the last day of shorter months, which the cutoff must follow too
        val cutoff = generateSequence(store.budgetMonth().start) { store.budgetMonth(it.minusDays(1)).start }.elementAt(3)
        val kept = store.addExpense(100, "Kept", null, time = millis(cutoff, LocalTime.MIN))
        store.addExpense(200, "Dropped", null, time = millis(cutoff.minusDays(1), LocalTime.MAX))

        assertEquals(listOf(kept), reloaded().expenses.toList())
    }
}
