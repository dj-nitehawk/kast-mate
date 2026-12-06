package com.djnitehawk.kcalc

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Locks the on-phone data format. These prefs hold the user's real data and there is no migration layer, so a failure
 * here means existing installs would lose or misread data. Change these tests only together with a migration.
 */
class PersistenceTest : AppTest() {
    private fun JSONObject.keySet() = keys().asSequence().toSet()

    @Test
    fun loadsBudgetSavedByEarlierVersions() {
        prefs("budget").edit()
            .putLong("balance", 12_345)
            .putString(
                "expenses",
                """[{"id":"b","cents":250,"description":"With rate","time":${recent + 2_000},"currency":"LKR","rate":301.5},""" +
                    """{"id":"a","cents":100,"description":"Old entry","time":${recent + 1_000}}]""",
            )
            .putLong("travelBalance", 50_000)
            .putString("travelExpenses", """[{"id":"t","cents":700,"description":"Taxi","time":3000,"category":"c1"}]""")
            .putString("travelCategories", """[{"id":"c1","name":"Transport","allocated":10000,"icon":"Taxi"},{"id":"c2","name":"Food","allocated":0}]""")
            .commit()

        val store = BudgetStore.get(app)
        assertFalse(store.travel)
        assertEquals(12_345, store.balance)
        assertEquals(
            listOf(Expense("b", 250, "With rate", recent + 2_000, ExpenseRate("LKR", 301.5)), Expense("a", 100, "Old entry", recent + 1_000)),
            store.expenses.toList(),
        )
        assertTrue(store.categories.isEmpty()) // travel's stay travel's

        store.switchMode("LKR")
        assertEquals(50_000, store.balance)
        assertEquals(listOf(Expense("t", 700, "Taxi", 3_000, category = "c1")), store.expenses.toList())
        assertEquals(listOf(Category("c1", "Transport", 10_000, "Taxi"), Category("c2", "Food", 0)), store.categories.toList())
    }

    @Test
    fun loadsHomeCategories() {
        prefs("budget").edit()
            .putString("expenses", """[{"id":"a","cents":100,"description":"Lunch","time":$recent,"category":"c1"}]""")
            .putString("homeCategories", """[{"id":"c1","name":"Food","allocated":20000,"icon":"Pizza"},{"id":"c2","name":"Fun","allocated":0}]""")
            .putString("travelCategories", """[{"id":"t1","name":"Taxi","allocated":500}]""")
            .commit()

        val store = BudgetStore.get(app)
        assertEquals(listOf(Expense("a", 100, "Lunch", recent, category = "c1")), store.expenses.toList())
        assertEquals(listOf(Category("c1", "Food", 20_000, "Pizza"), Category("c2", "Fun", 0)), store.categories.toList())

        store.switchMode("LKR")
        assertEquals(listOf(Category("t1", "Taxi", 500)), store.categories.toList())
    }

    @Test
    fun restoresTheActiveModeAndEachModesCurrency() {
        prefs("budget").edit().putBoolean("travel", true).putLong("travelBalance", 99).putString("homeCurrency", "THB").commit()
        val store = BudgetStore.get(app)
        assertTrue(store.travel)
        assertEquals(99, store.balance)
        assertEquals("THB", store.switchMode("JPY"))
        assertEquals("JPY", prefs("budget").getString("travelCurrency", null))
        assertFalse(prefs("budget").getBoolean("travel", true))
    }

    @Test
    fun paydayIsSavedUnderHomePayday() {
        prefs("budget").edit().putInt("homePayday", 25).commit()
        val store = BudgetStore.get(app)
        assertEquals(25, store.payday)
        store.updatePayday(31)
        assertEquals(31, prefs("budget").getInt("homePayday", 0))
    }

    @Test
    fun savesHomeExpensesUnderTheOriginalKeys() {
        val store = BudgetStore.get(app)
        store.updateBalance(1_000)
        store.addExpense(100, "Plain", null, time = 1_000)
        store.addExpense(200, "Rated", ExpenseRate("THB", 34.5), time = 2_000)

        val p = prefs("budget")
        assertEquals(700, p.getLong("balance", 0))
        val json = JSONArray(p.getString("expenses", null)!!)
        val rated = json.getJSONObject(0)
        assertEquals(setOf("id", "cents", "description", "time", "currency", "rate"), rated.keySet())
        assertEquals(200, rated.getLong("cents"))
        assertEquals("Rated", rated.getString("description"))
        assertEquals(2_000, rated.getLong("time"))
        assertEquals("THB", rated.getString("currency"))
        assertEquals(34.5, rated.getDouble("rate"), 0.0)
        assertEquals(setOf("id", "cents", "description", "time"), json.getJSONObject(1).keySet())
        assertFalse(p.contains("travelBalance"))
        assertFalse(p.contains("travelExpenses"))
    }

    @Test
    fun savesTravelLedgerAndCategoriesUnderTravelKeys() {
        val store = BudgetStore.get(app)
        store.switchMode("LKR")
        store.updateCategories(listOf(Category("c1", "Food", 5_000, "Pizza"), Category("c2", "Taxi", 0)), 10_000)
        store.addExpense(300, "Lunch", null, time = 1_000, category = "c1")

        val p = prefs("budget")
        assertTrue(p.getBoolean("travel", false))
        assertEquals("LKR", p.getString("homeCurrency", null))
        assertEquals(9_700, p.getLong("travelBalance", 0))
        val expense = JSONArray(p.getString("travelExpenses", null)!!).getJSONObject(0)
        assertEquals(setOf("id", "cents", "description", "time", "category"), expense.keySet())
        assertEquals("c1", expense.getString("category"))
        val categories = JSONArray(p.getString("travelCategories", null)!!)
        assertEquals(setOf("id", "name", "allocated", "icon"), categories.getJSONObject(0).keySet())
        assertEquals("Pizza", categories.getJSONObject(0).getString("icon"))
        assertEquals(5_000, categories.getJSONObject(0).getLong("allocated"))
        assertEquals(setOf("id", "name", "allocated"), categories.getJSONObject(1).keySet())
        assertFalse(p.contains("balance"))
        assertFalse(p.contains("expenses"))
    }

    @Test
    fun savesHomeCategoriesUnderTheirOwnKey() {
        val store = BudgetStore.get(app)
        store.updateCategories(listOf(Category("c1", "Food", 5_000, "Pizza")), 0)
        store.addExpense(300, "Lunch", null, time = 1_000, category = "c1")

        val p = prefs("budget")
        val expense = JSONArray(p.getString("expenses", null)!!).getJSONObject(0)
        assertEquals(setOf("id", "cents", "description", "time", "category"), expense.keySet())
        assertEquals("c1", expense.getString("category"))
        val categories = JSONArray(p.getString("homeCategories", null)!!)
        assertEquals(setOf("id", "name", "allocated", "icon"), categories.getJSONObject(0).keySet())
        assertEquals(5_000, categories.getJSONObject(0).getLong("allocated"))
        assertFalse(p.contains("travelCategories"))
    }

    @Test
    fun loadsCalculatorStateSavedByEarlierVersions() {
        val time = System.currentTimeMillis()
        prefs("calc").edit()
            .putString("currency", "THB")
            .putString("amount", "1,500")
            .putString("bankFee", "220")
            .putString("fees", """{"currencyPct":1.5,"atmPct":2.5,"atmFlat":4,"limit":0,"perDay":5,"smallPurchase":0.2}""")
            .putString("rate.THB", """{"value":34.25,"visaDay":"11/30/2026","time":$time}""")
            .commit()

        val calc = testCalc()
        assertEquals(Currency.THB, calc.currency)
        assertEquals("1,500", calc.amount)
        assertEquals("220", calc.bankFee)
        assertEquals(Fees(1.5, 2.5, 4.0, 0.0, 5, 0.2), calc.fees)
        assertEquals(Rate(34.25, "11/30/2026", time), calc.rate)
    }

    @Test
    fun missingFeeFieldsFallBackToDefaults() {
        prefs("calc").edit().putString("fees", """{"currencyPct":1}""").commit()
        assertEquals(Fees(currencyPct = 1.0), testCalc().fees)
    }

    @Test
    fun manualRatesLoadWithoutAVisaDay() {
        prefs("calc").edit().putString("currency", "LKR").putString("rate.LKR", """{"value":300,"time":5}""").commit()
        assertEquals(Rate(300.0, null, 5), testCalc().rate)
    }

    @Test
    fun savesCalculatorStateInTheSameShape() {
        val calc = testCalc()
        calc.selectCurrency(Currency.JPY)
        calc.updateAmount("20,000")
        calc.updateBankFee("220")
        calc.updateFees(Fees(1.0, 2.0, 3.0, 400.0, 2, 0.15))
        assertTrue(calc.useManualRate("150"))

        val p = prefs("calc")
        assertEquals("JPY", p.getString("currency", null))
        assertEquals("20,000", p.getString("amount", null))
        assertEquals("220", p.getString("bankFee", null))
        val fees = JSONObject(p.getString("fees", null)!!)
        assertEquals(setOf("currencyPct", "atmPct", "atmFlat", "limit", "perDay", "smallPurchase"), fees.keySet())
        assertEquals(2, fees.getInt("perDay"))
        assertEquals(400.0, fees.getDouble("limit"), 0.0)
        val manual = JSONObject(p.getString("rate.JPY", null)!!)
        assertEquals(setOf("value", "time"), manual.keySet())
        assertEquals(150.0, manual.getDouble("value"), 0.0)
    }

    @Test
    fun savesFetchedRatesWithTheirVisaDay() {
        val rate = Rate(34.5, "12/01/2026", 1L)
        val calc = testCalc { rate }
        calc.selectCurrency(Currency.THB)
        calc.refreshRate(force = true)

        val saved = JSONObject(prefs("calc").getString("rate.THB", null)!!)
        assertEquals(setOf("value", "visaDay", "time"), saved.keySet())
        assertEquals("12/01/2026", saved.getString("visaDay"))
        assertEquals(1L, saved.getLong("time"))
    }

    @Test
    fun unknownSavedCurrencyFallsBackToLkr() {
        prefs("calc").edit().putString("currency", "XYZ").commit()
        val calc = testCalc()
        assertEquals(Currency.LKR, calc.currency)
        assertEquals("100,000", calc.amount)
        assertEquals("0", calc.bankFee)
        assertNull(calc.rate)
    }
}
