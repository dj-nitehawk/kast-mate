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
}
