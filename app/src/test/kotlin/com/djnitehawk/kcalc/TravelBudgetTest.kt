package com.djnitehawk.kcalc

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate

/** Travel mode: the trip card with its category breakdown, the Edit Budget dialog, and category picking. */
class TravelBudgetTest : ComposeTest() {
    private val budget get() = BudgetStore.get(app)
    private lateinit var host: BudgetHost

    private val food = Category("food", "Food", 10_000)
    private val taxi = Category("taxi", "Taxi", 0)

    @Before
    fun startTravelling() {
        budget.switchMode("LKR")
    }

    private fun show(calc: CalcStore = testCalc()) {
        host = BudgetHost(budget, calc)
        compose.setContent { host.Content() }
    }

    /** The Edit Budget dialog's text fields: the trip total, then the open category's name and allocation. */
    private fun field(index: Int) = compose.onAllNodes(hasSetTextAction())[index]

    /** Opens the category [name] for editing in the Edit Budget dialog. */
    private fun edit(name: String) = compose.onNodeWithText(name).performClick()

    private fun editBudget() {
        menu("Edit Budget")
        compose.onNodeWithText("Trip total").assertIsDisplayed()
    }

    @Test
    fun showsNoDateInTheTitleBar() {
        show()
        compose.onNodeWithText("Travel Budget").assertIsDisplayed()
        compose.onNodeWithText(dateLabel(LocalDate.now())).assertDoesNotExist()
    }

    @Test
    fun tripCardBreaksSpendingDownByCategory() {
        budget.updateCategories(listOf(food, taxi), 30_000)
        budget.addExpense(4_000, "Lunch", null, time = 3, category = "food")
        budget.addExpense(1_500, "Ride", null, time = 2, category = "taxi")
        budget.addExpense(500, "Stamps", null, time = 1)
        show()

        compose.onNodeWithText("Travel Budget").assertIsDisplayed()
        compose.onNodeWithText("$60.00 of $300.00 spent this trip", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Ride").assertIsDisplayed()
        compose.onNodeWithText(" · Taxi", substring = true).assertIsDisplayed()

        compose.onNodeWithContentDescription("Show categories").performClick()
        compose.onNodeWithText("$40.00 of\u00A0$100.00", substring = true).assertExists()
        compose.onNodeWithText("$60.00 left", substring = true).assertExists()
        compose.onNodeWithText("$15.00 spent", substring = true).assertExists() // Taxi only tracks spending
        compose.onNodeWithText("Uncategorized", substring = true).assertExists()
        compose.onNodeWithText("$5.00 spent", substring = true).assertExists()
        compose.onNodeWithText("Unallocated", substring = true).assertExists()
        compose.onNodeWithText("$180.00", substring = true).assertExists()
        compose.onNodeWithContentDescription("Hide categories", useUnmergedTree = true).performClick()
        compose.onNodeWithContentDescription("Show categories").assertExists()
    }

    @Test
    fun breakdownListsTheMostSpentCategoryFirst() {
        budget.updateCategories(listOf(food, taxi), 30_000)
        budget.addExpense(1_000, "Lunch", null, time = 2, category = "food")
        budget.addExpense(1_500, "Ride", null, time = 1, category = "taxi")
        show()

        compose.onNodeWithContentDescription("Show categories").performClick()
        fun top(text: String) = compose.onNodeWithText(text, useUnmergedTree = true).fetchSemanticsNode().positionInRoot.y
        assertTrue(top("$15.00 spent") < top("$10.00 of\u00A0$100.00")) // Taxi above Food, against saved order
    }

    @Test
    fun tappingACategoryShowsOnlyItsExpenses() {
        budget.updateCategories(listOf(food, taxi), 30_000)
        budget.addExpense(4_000, "Lunch", null, time = 2, category = "food")
        budget.addExpense(1_500, "Ride", null, time = 1, category = "taxi")
        show()

        compose.onNodeWithContentDescription("Show categories").performClick()
        compose.onNodeWithText("Taxi").performClick()
        compose.onNodeWithText("Taxi").assertIsSelected()
        compose.onNodeWithText("Taxi expenses").assertExists()
        compose.onNodeWithText("Ride").assertExists()
        compose.onNodeWithText("Lunch").assertDoesNotExist()
        compose.onNodeWithText("$40.00 of\u00A0$100.00", substring = true).assertDoesNotExist() // Food is hidden

        compose.onNodeWithText("Taxi").performClick()
        compose.onNodeWithText("Recent expenses").assertExists()
        compose.onNodeWithText("Lunch").assertExists()
    }

    @Test
    fun addingAnExpenseKeepsTheFilterOnlyIfItFits() {
        budget.updateCategories(listOf(food, taxi), 30_000)
        budget.addExpense(1_500, "Ride", null, time = 1, category = "taxi")
        show()
        compose.onNodeWithContentDescription("Show categories").performClick()
        compose.onNodeWithText("Taxi").performClick()

        fun add(amount: String, category: String) {
            compose.onNodeWithContentDescription("Add expense").performClick()
            compose.onNode(hasText(category) and hasAnyAncestor(isDialog())).performClick()
            compose.onNodeWithText("Amount").performTextReplacement(amount)
            compose.onNodeWithText("Add").performClick()
        }
        add("7", "Taxi")
        compose.onNodeWithText("Taxi expenses").assertExists()
        add("12", "Food")
        compose.onNodeWithText("Recent expenses").assertExists()
    }

    @Test
    fun overspentCategoryShowsHowFarOver() {
        budget.updateCategories(listOf(food), 10_000)
        budget.addExpense(15_000, "Feast", null, category = "food")
        show(testCalcWithRate(300.0))
        compose.onNodeWithContentDescription("Show categories").performClick()
        compose.onNodeWithText("Over by $50.00", substring = true).assertExists()
        compose.onNodeWithText("−$50.00", substring = true).assertExists()
        // Unsigned under "Over by", and no fee comes off money already charged.
        compose.onNodeWithText("LKR 15,000.00").assertExists()
    }

    @Test
    fun noCategoriesMeansNoBreakdown() {
        budget.updateBalance(5_000)
        show()
        compose.onNodeWithText("$0.00 of $50.00 spent this trip", substring = true).assertIsDisplayed()
        compose.onNodeWithContentDescription("Show categories").assertDoesNotExist()
    }

    @Test
    fun editBudgetSavesCategoriesAndTheTripTotal() {
        show()
        editBudget()
        field(0).assertTextContains("0.00")
        compose.onNodeWithText("Add Category").performClick()
        field(1).performTextReplacement("Food")
        field(2).performTextReplacement("100")
        compose.onNodeWithText("−$100.00 unallocated").assertExists()
        compose.onNodeWithText("Lower a category or raise the total").assertExists()
        compose.onNodeWithText("Save").assertIsNotEnabled()

        field(0).performTextReplacement("50x") // rejected
        field(0).performTextReplacement("500")
        compose.onNodeWithText("$400.00 unallocated", substring = true).assertExists()
        compose.onNodeWithText("Save").performClick()

        assertEquals(1, budget.categories.size)
        assertEquals("Food", budget.categories[0].name)
        assertEquals(10_000, budget.categories[0].allocated)
        assertEquals(50_000, budget.balance)
        compose.onNodeWithText("Trip total").assertDoesNotExist()
    }

    @Test
    fun longPressOnTheCardOpensEditBudget() {
        show()
        compose.onNodeWithText("Remaining", substring = true).performTouchInput { longClick() }
        compose.onNodeWithText("Trip total").assertIsDisplayed()
        compose.onNodeWithText("Cancel").performClick()
        compose.onNodeWithText("Trip total").assertDoesNotExist()
    }

    @Test
    fun namesMustBePresentAndUnique() {
        show()
        editBudget()
        field(0).performTextReplacement("500")
        compose.onNodeWithText("Add Category").performClick()
        field(1).performTextReplacement("Food")
        compose.onNodeWithText("Add Category").performClick() // opens the new one, closing Food
        field(1).performTextReplacement(" food ")
        compose.onNodeWithText("Name already used", substring = true).assertExists()
        compose.onNodeWithText("Save").assertIsNotEnabled()

        field(1).performTextReplacement("")
        field(2).performTextReplacement("5")
        compose.onNodeWithText("Name needed", substring = true).assertExists()
        compose.onNodeWithText("Save").assertIsNotEnabled()

        compose.onNodeWithText("Add Category").performClick() // left empty, so dropped on save
        compose.onNodeWithText("Name needed").assertExists() // still shown once closed
        compose.onNodeWithText("Save").assertIsNotEnabled()
        edit("Name needed")
        field(1).performTextReplacement("Taxi")
        compose.onNodeWithText("Save").assertIsEnabled().performClick()
        assertEquals(listOf("Food" to 0L, "Taxi" to 500L), budget.categories.map { it.name to it.allocated })
    }

    @Test
    fun deletingACategoryUncategorizesItsExpenses() {
        budget.updateCategories(listOf(food, taxi), 20_000)
        budget.addExpense(1_000, "Lunch", null, category = "food")
        show()
        editBudget()
        edit("Food")
        compose.onNodeWithContentDescription("Delete category").performClick()
        compose.onNodeWithText("Save").performClick()

        assertEquals(listOf(taxi), budget.categories.toList())
        assertNull(budget.expenses.single().category)
    }

    @Test
    fun dialogShowsEachCategorysSpending() {
        val hotel = Category("hotel", "Hotel", 20_000)
        budget.updateCategories(listOf(food, taxi, hotel), 50_000)
        budget.addExpense(15_000, "Feast", null, category = "food")
        budget.addExpense(1_000, "Ride", null, category = "taxi")
        budget.addExpense(5_000, "Night", null, category = "hotel")
        show()
        editBudget()
        compose.onNodeWithText("$150.00 spent, over by $50.00").assertExists()
        compose.onNodeWithText("$10.00 spent").assertExists()
        compose.onNodeWithText("$50.00 spent, $150.00 left").assertExists()
        compose.onAllNodes(hasSetTextAction()).assertCountEquals(1) // just the trip total: categories start closed

        // One open at a time, with its amount ready to retype.
        edit("Taxi")
        compose.onNode(hasSetTextAction() and hasText("Taxi")).assertExists()
        edit("Hotel")
        compose.onNode(hasSetTextAction() and hasText("Taxi")).assertDoesNotExist()
        compose.onAllNodes(hasSetTextAction()).assertCountEquals(3)
        compose.onAllNodesWithContentDescription("Drag to reorder").assertCountEquals(2) // only closed rows move
        compose.onNodeWithText("$50.00 spent, $150.00 left").assertExists() // the open one's note stays
        compose.onNode(hasSetTextAction() and hasText("200.00")).assertIsFocused().performTextInput("90")
        compose.onNode(hasSetTextAction() and hasText("90")).assertExists() // typing replaced the selected amount
    }

    @Test
    fun overspendingAloneStaysSavableButDeepeningItIsNot() {
        budget.updateCategories(listOf(food), 10_000)
        budget.addExpense(15_000, "Feast", null, category = "food")
        show()
        editBudget()
        compose.onNodeWithText("−$50.00 unallocated", substring = true).assertExists()
        compose.onNodeWithText("Save").assertIsEnabled()

        edit("Food")
        field(2).performTextReplacement("200")
        compose.onNodeWithText("−$100.00 unallocated").assertExists()
        compose.onNodeWithText("Lower a category or raise the total").assertExists()
        compose.onNodeWithText("Save").assertIsNotEnabled()
    }

    @Test
    fun tripTotalCanDropBelowWhatsSpentWhenNoAllocationClaimsAnything() {
        budget.updateBalance(100_000)
        budget.addExpense(50_000, "Hotel", null)
        show()
        editBudget()
        field(0).performTextReplacement("400")
        compose.onNodeWithText("−$100.00 unallocated").assertExists()
        compose.onNodeWithText("Save").assertIsEnabled().performClick()
        assertEquals(-10_000, budget.balance)
    }

    @Test
    fun iconPickerOverridesAndRestoresTheDetectedIcon() {
        budget.updateCategories(listOf(food), 10_000)
        show()
        editBudget()
        compose.onNode(hasClickLabel("Change icon")).performClick()
        compose.onNodeWithText("Category Icon").assertIsDisplayed()
        compose.onNode(hasText("Cancel") and hasAnyAncestor(hasAnyDescendant(hasText("Category Icon")))).performClick()
        compose.onNodeWithText("Category Icon").assertDoesNotExist()

        compose.onNode(hasClickLabel("Change icon")).performClick()
        compose.onNodeWithContentDescription("Pizza").performClick()
        compose.onNodeWithText("Category Icon").assertDoesNotExist()
        compose.onNodeWithText("Save").performClick()
        assertEquals("Pizza", budget.categories.single().icon)

        editBudget()
        compose.onNode(hasClickLabel("Change icon")).performClick()
        compose.onNodeWithText("Automatic").performClick()
        compose.onNodeWithText("Save").performClick()
        assertNull(budget.categories.single().icon)
    }

    @Test
    fun dragHandleReordersCategories() {
        budget.updateCategories(listOf(food, taxi), 10_000)
        show()
        editBudget()
        compose.onAllNodesWithContentDescription("Drag to reorder")[0].performTouchInput {
            down(center)
            repeat(20) { moveBy(Offset(0f, 15f)) }
            up()
        }
        compose.onNodeWithText("Save").performClick()
        assertEquals(listOf("taxi", "food"), budget.categories.map { it.id })

        editBudget()
        compose.onAllNodesWithContentDescription("Drag to reorder")[1].performTouchInput {
            down(center)
            repeat(20) { moveBy(Offset(0f, -15f)) }
            up()
        }
        compose.onNodeWithText("Save").performClick()
        assertEquals(listOf("food", "taxi"), budget.categories.map { it.id })
    }

    @Test
    fun draggingPastTheListEdgeScrollsIt() {
        val many = List(24) { Category("c$it", "Place $it", 0) }
        budget.updateCategories(many, 10_000)
        show()
        editBudget()
        fun row(name: String) = compose.onNodeWithText(name)
        row("Place 1").assertIsDisplayed()
        row("Place 12").assertIsNotDisplayed()
        // The auto-scroll loop runs every frame while a row is held, so step frames by hand until it is let go.
        compose.mainClock.autoAdvance = false

        // Holding the first row past the bottom edge scrolls the list down under it.
        hold(compose.onAllNodesWithContentDescription("Drag to reorder")[0], dy = 40f)
        row("Place 12").assertIsDisplayed()
        row("Place 1").assertIsNotDisplayed()

        // Holding a row past the top edge scrolls back up.
        hold(compose.onAllNodesWithContentDescription("Drag to reorder")[12], dy = -40f)
        row("Place 1").assertIsDisplayed()
        compose.mainClock.autoAdvance = true

        compose.onNodeWithText("Save").performClick()
        assertEquals(many.map { it.id }.toSet(), budget.categories.map { it.id }.toSet())
        assertTrue(budget.categories.indexOfFirst { it.id == "c0" } > 8) // dragged further than the first screen
    }

    /** Drags [handle] [dy] px per frame for 20 frames, holds it there for 2 s, then lets go. */
    private fun hold(handle: SemanticsNodeInteraction, dy: Float) {
        handle.performTouchInput { down(center) }
        repeat(20) {
            compose.mainClock.advanceTimeByFrame()
            handle.performTouchInput { moveBy(Offset(0f, dy)) }
        }
        compose.mainClock.advanceTimeBy(2_000)
        handle.performTouchInput { up() }
        compose.mainClock.advanceTimeBy(500)
    }

    @Test
    fun cancelledDragLeavesTheDialogUsable() {
        budget.updateCategories(listOf(food, taxi), 10_000)
        show()
        editBudget()
        compose.onAllNodesWithContentDescription("Drag to reorder")[0].performTouchInput {
            down(center)
            repeat(5) { moveBy(Offset(0f, 10f)) }
            cancel()
        }
        compose.onNodeWithText("Save").assertIsEnabled().performClick()
        assertEquals(setOf("food", "taxi"), budget.categories.map { it.id }.toSet())
    }

    @Test
    fun editsSurviveActivityRecreation() {
        budget.updateCategories(listOf(food), 10_000)
        host = BudgetHost(budget, testCalc())
        val restoration = StateRestorationTester(compose)
        restoration.setContent { host.Content() }
        editBudget()
        edit("Food")
        field(1).performTextReplacement("Dining")
        field(2).performTextReplacement("150")

        restoration.emulateSavedInstanceStateRestore()

        compose.onNode(hasSetTextAction() and hasText("Dining")).assertIsDisplayed()
        compose.onNode(hasSetTextAction() and hasText("150")).assertIsDisplayed()
    }

    @Test
    fun cancelDiscardsEdits() {
        budget.updateCategories(listOf(food), 10_000)
        show()
        editBudget()
        edit("Food")
        field(1).performTextReplacement("Dining")
        compose.onNodeWithText("Cancel").performClick()
        assertEquals(listOf(food), budget.categories.toList())
    }


    @Test
    fun anOpenCategoryClosesWhenFocusMovesOn() {
        budget.updateCategories(listOf(food, taxi), 50_000)
        show()
        editBudget()
        fun fields() = compose.onAllNodes(hasSetTextAction())

        edit("Food")
        field(2).performTextReplacement("150")
        field(2).performImeAction() // Done
        fields().assertCountEquals(1)
        compose.onNodeWithText("$150.00").assertExists() // the edit stays

        edit("Food")
        field(0).performClick() // the trip total
        fields().assertCountEquals(1)

        edit("Food")
        compose.onNodeWithText("unallocated", substring = true).performClick() // empty space
        fields().assertCountEquals(1)

        compose.onNodeWithText("Save").performClick()
        assertEquals(15_000, budget.categories.first { it.id == "food" }.allocated)
    }

    @Test
    fun addExpensePicksACategory() {
        budget.updateCategories(listOf(food, taxi), 10_000)
        show()
        compose.onNodeWithContentDescription("Add expense").performClick()
        compose.onNode(hasText("Taxi") and !hasSetTextAction()).performClick().assertIsSelected()
        compose.onNode(hasText("Taxi") and !hasSetTextAction()).performClick().assertIsNotSelected()
        compose.onNode(hasText("Food") and !hasSetTextAction()).performClick()
        compose.onNodeWithText("Amount").performTextReplacement("12")
        compose.onNodeWithText("Add").performClick()

        assertEquals("food", budget.expenses.single().category)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE) // real text widths; legacy graphics makes every name fit
    fun categoryGridWrapsWhatDoesNotFitAndSpansEachRow() {
        val gifts = Category("gifts", "Souvenirs and gifts for everyone back at home", 0)
        budget.updateCategories(listOf(food, taxi, gifts), 10_000)
        show()
        compose.onNodeWithContentDescription("Add expense").performClick()
        fun cell(name: String) = compose.onNode(hasText(name) and !hasSetTextAction()).getUnclippedBoundsInRoot()
        val (f, t, g) = listOf(cell("Food"), cell("Taxi"), cell(gifts.name))

        assertEquals(f.top, t.top) // short ones share a row
        assertEquals(f.right, t.left)
        assertEquals(f.bottom, g.top) // one too long for what's left wraps
        assertEquals(f.left, g.left) // and every row spans the box, a name too long for it included
        assertEquals(t.right, g.right)
    }

    @Test
    fun expenseDialogScrollsToCategoriesThatDoNotFit() {
        budget.updateCategories((1..60).map { Category("c$it", "Category $it", 0) }, 10_000)
        show()
        compose.onNodeWithContentDescription("Add expense").performClick()
        compose.onNode(hasText("Category 60") and !hasSetTextAction()).performScrollTo().performClick().assertIsSelected()
        compose.onNodeWithText("Amount").performScrollTo().performTextReplacement("12")
        compose.onNodeWithText("Add").performClick()

        assertEquals("c60", budget.expenses.single().category)
    }

    @Test
    fun savingAnExpenseWhoseCategoryIsGoneUncategorizesIt() {
        budget.updateCategories(listOf(food), 10_000)
        budget.addExpense(500, "Lunch", null, category = "deleted")
        show()
        compose.onNodeWithText("Lunch").performClick()
        compose.onNodeWithText("Edit Expense").assertIsDisplayed()
        compose.onNodeWithText("Save").performClick()
        assertNull(budget.expenses.single().category)
    }

    @Test
    fun kastImportAsksForACategory() {
        budget.updateCategories(listOf(food), 10_000)
        val imported = budget.addExpense(812, "UBER EATS", null)
        show()

        compose.runOnIdle { host.scrollToId = imported.id }
        compose.onNodeWithText("Select Category").assertIsDisplayed()
        compose.onNodeWithText("Dismiss").assertIsDisplayed()
        compose.onNodeWithText("Save").assertDoesNotExist() // nothing to save until the text is edited
        compose.onNode(hasText("Food") and !hasSetTextAction()).performClick().assertIsSelected()

        // The pick alone saves, after a pause that shows it selected. Taps meanwhile can't undo it.
        assertNull(budget.expenses.single().category)
        compose.onNode(hasText("Food") and !hasSetTextAction()).performClick().assertIsSelected()
        compose.onNodeWithText("Save").assertDoesNotExist()
        compose.mainClock.advanceTimeBy(PICK_PAUSE)
        compose.onNodeWithText("Select Category").assertDoesNotExist()
        assertEquals("food", budget.expenses.single().category)
        assertNull(host.scrollToId)
    }

    @Test
    fun kastCategoryPickSavesTheEdits() {
        budget.updateCategories(listOf(food), 10_000)
        val imported = budget.addExpense(812, "UBER EATS", null)
        show()

        compose.runOnIdle { host.scrollToId = imported.id }
        compose.onNodeWithText("Description").performTextReplacement("Dinner")
        compose.onNodeWithText("Save").assertIsDisplayed()
        compose.onNode(hasText("Food") and !hasSetTextAction()).performClick()
        compose.mainClock.advanceTimeBy(PICK_PAUSE)

        compose.onNodeWithText("Select Category").assertDoesNotExist()
        assertEquals("food", budget.expenses.single().category)
        assertEquals("Dinner", budget.expenses.single().description)
    }

    @Test
    fun kastEditsSaveWithoutACategory() {
        budget.updateCategories(listOf(food), 10_000)
        val imported = budget.addExpense(812, "UBER EATS", null)
        show()

        compose.runOnIdle { host.scrollToId = imported.id }
        compose.onNodeWithText("Amount").performTextReplacement("9")
        compose.onNodeWithText("Save").performClick()

        compose.onNodeWithText("Select Category").assertDoesNotExist()
        assertEquals(900, budget.expenses.single().cents)
        assertNull(budget.expenses.single().category)
    }

    @Test
    fun kastCategoryPickWaitsForAValidAmount() {
        budget.updateCategories(listOf(food), 10_000)
        val imported = budget.addExpense(812, "UBER EATS", null)
        show()

        compose.runOnIdle { host.scrollToId = imported.id }
        compose.onNodeWithText("Amount").performTextReplacement("")
        compose.onNode(hasText("Food") and !hasSetTextAction()).performClick().assertIsSelected()
        compose.onNodeWithText("Save").assertIsNotEnabled()
        assertNull(budget.expenses.single().category)

        compose.onNodeWithText("Amount").performTextReplacement("9")
        compose.onNodeWithText("Save").performClick()
        assertEquals("food", budget.expenses.single().category)
        assertEquals(900, budget.expenses.single().cents)
    }

    @Test
    fun kastPickMadeWithAnInvalidAmountKeepsSave() {
        budget.updateCategories(listOf(food), 10_000)
        val imported = budget.addExpense(812, "UBER EATS", null)
        show()

        compose.runOnIdle { host.scrollToId = imported.id }
        compose.onNodeWithText("Amount").performTextReplacement("")
        compose.onNode(hasText("Food") and !hasSetTextAction()).performClick()
        // Back to the imported amount: the text matches the import, but the pick is still unsaved.
        compose.onNodeWithText("Amount").performTextReplacement("8.12")
        compose.mainClock.advanceTimeBy(PICK_PAUSE)
        compose.onNodeWithText("Save").performClick()

        assertEquals("food", budget.expenses.single().category)
        assertEquals(812, budget.expenses.single().cents)
    }

    @Test
    fun kastSaveHidesWhenTheEditIsUndone() {
        budget.updateCategories(listOf(food), 10_000)
        val imported = budget.addExpense(812, "UBER EATS", null)
        show()

        compose.runOnIdle { host.scrollToId = imported.id }
        compose.onNodeWithText("Description").performTextReplacement("Dinner")
        compose.onNodeWithText("Save").assertIsDisplayed()
        compose.onNodeWithText("Description").performTextReplacement("UBER EATS")
        compose.onNodeWithText("Save").assertDoesNotExist()
    }

    @Test
    fun kastDismissDropsTheEdits() {
        budget.updateCategories(listOf(food), 10_000)
        val imported = budget.addExpense(812, "UBER EATS", null)
        show()

        compose.runOnIdle { host.scrollToId = imported.id }
        compose.onNodeWithText("Description").performTextReplacement("Dinner")
        compose.onNodeWithText("Dismiss").performClick()

        compose.onNodeWithText("Select Category").assertDoesNotExist()
        assertEquals(imported, budget.expenses.single())
    }

    @Test
    fun kastCategoryPickWaitsForAnOpenDialog() {
        budget.updateCategories(listOf(food), 10_000)
        val imported = budget.addExpense(812, "UBER EATS", null)
        show()

        compose.runOnIdle {
            host.adding = true
            host.scrollToId = imported.id
        }
        compose.onNodeWithText("Add Expense").assertIsDisplayed()
        compose.onNodeWithText("Select Category").assertDoesNotExist()

        compose.onNodeWithText("Cancel").performClick()
        compose.onNodeWithText("Select Category").assertIsDisplayed()
        compose.onNodeWithText("Dismiss").performClick()
        assertNull(budget.expenses.single().category)
    }

    @Test
    fun twoKastImportsWhileADialogIsOpenBothAskForACategory() {
        budget.updateCategories(listOf(food), 10_000)
        val first = budget.addExpense(812, "UBER EATS", null)
        show()
        compose.runOnIdle {
            host.adding = true
            host.scrollToId = first.id
        }
        compose.waitForIdle()
        compose.runOnIdle { host.scrollToId = budget.addExpense(500, "GRAB", null).id }
        compose.waitForIdle()

        compose.onNodeWithText("Cancel").performClick()
        compose.onNodeWithText("Select Category").assertIsDisplayed()
        compose.onNode(hasText("Food") and !hasSetTextAction()).performClick()
        compose.mainClock.advanceTimeBy(PICK_PAUSE)
        compose.onNodeWithText("Select Category").assertIsDisplayed()
        compose.onNode(hasText("Food") and !hasSetTextAction()).performClick()
        compose.mainClock.advanceTimeBy(PICK_PAUSE)
        compose.onNodeWithText("Select Category").assertDoesNotExist()
        assertEquals(listOf("food", "food"), budget.expenses.map { it.category })
    }

    @Test
    fun clearAllKeepsCategoriesWithNothingAllocated() {
        budget.updateCategories(listOf(food), 10_000)
        show()
        menu("Clear All")
        compose.onNodeWithText(
            "This deletes every travel expense and resets the balance to $0.00. Categories stay, with nothing allocated.",
        ).assertIsDisplayed()
        compose.onNodeWithText("Clear").performClick()
        assertEquals(listOf(food.copy(allocated = 0)), budget.categories.toList())
        assertTrue(budget.expenses.isEmpty())
    }
}
