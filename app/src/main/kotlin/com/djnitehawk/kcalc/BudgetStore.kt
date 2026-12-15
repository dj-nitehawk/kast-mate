package com.djnitehawk.kcalc

import android.content.Context
import androidx.annotation.VisibleForTesting
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.math.BigDecimal
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.Locale
import java.util.UUID
import kotlin.math.abs

/** Units of [currency] (a [Currency] name) per USD, recorded when an expense is added. */
data class ExpenseRate(val currency: String, val value: Double)

/**
 * [rate] is null on entries added before rates were recorded, or when no rate was cached. [category] is a [Category]
 * id of the same ledger, null when uncategorized.
 */
data class Expense(
    val id: String,
    val cents: Long,
    val description: String,
    val time: Long,
    val rate: ExpenseRate? = null,
    val category: String? = null,
)

/** The expense's date in the device time zone, which is how the log and the breakdowns group it. */
fun Expense.day(): LocalDate = Instant.ofEpochMilli(time).atZone(ZoneId.systemDefault()).toLocalDate()

/** [payday] in [month], moved to the month's last day when the month is shorter. */
private fun paydayIn(month: YearMonth, payday: Int): LocalDate = month.atDay(minOf(payday, month.lengthOfMonth()))

/**
 * A spending category; [allocated] is its share of the trip total in travel, or of each month's budget at home. [icon] is a [CategoryIcon] name picked by
 * the user, overriding the one detected from [name].
 */
data class Category(val id: String, val name: String, val allocated: Long, val icon: String? = null)

/**
 * A [Category]'s [expenses] and their total; [left] goes negative once it's overspent. With nothing allocated it's only
 * [tracked], so it's never [over].
 */
data class CategorySpend(val category: Category, val spent: Long, val expenses: List<Expense>) {
    constructor(category: Category, expenses: List<Expense>) : this(category, expenses.sumOf { it.cents }, expenses)

    val left get() = category.allocated - spent
    val tracked get() = category.allocated == 0L
    val over get() = !tracked && left < 0
}

/**
 * [BudgetStore.categoryBreakdown]: each category's spending, expenses in no category, and the [unallocated] pool
 * (negative when categories claim more than is left).
 */
data class CategoryBreakdown(val categories: List<CategorySpend>, val uncategorized: List<Expense>, val unallocated: Long)

/** One quarter of home's [BudgetStore.budgetMonth] in [BudgetStore.weeklyBreakdown]. [end] is inclusive; [spent] totals [expenses]. */
data class BudgetWeek(val start: LocalDate, val end: LocalDate, val allotment: Long, val spent: Long, val expenses: List<Expense>)

/**
 * Budget balance and expense log, persisted in SharedPreferences. Amounts are in cents. Home and travel mode each have
 * their own balance and log; [balance] and [expenses] hold the active one.
 */
class BudgetStore private constructor(context: Context) {
    private val prefs = context.getSharedPreferences("budget", Context.MODE_PRIVATE)

    var travel by mutableStateOf(prefs.getBoolean(KEY_TRAVEL, false))
        private set

    /** Home's budget month starts on this day of the month (1 to 31); see [budgetMonth]. Above [expenses]: [load] uses it. */
    var payday by mutableIntStateOf(prefs.getInt(KEY_HOME_PAYDAY, 1))
        private set

    // Home uses the original keys, so data saved before travel mode existed stays home's.
    private val balanceKey get() = if (travel) KEY_TRAVEL_BALANCE else KEY_BALANCE
    private val expensesKey get() = if (travel) KEY_TRAVEL_EXPENSES else KEY_EXPENSES
    private val categoriesKey get() = if (travel) KEY_TRAVEL_CATEGORIES else KEY_HOME_CATEGORIES
    private val currencyKey get() = if (travel) KEY_TRAVEL_CURRENCY else KEY_HOME_CURRENCY

    var balance by mutableLongStateOf(prefs.getLong(balanceKey, 0))
        private set

    /** Newest first. */
    val expenses = mutableStateListOf<Expense>().apply { addAll(load()) }

    /** The active ledger's. Clear All keeps them; travel also zeroes their allocations, as a new trip starts. */
    val categories = mutableStateListOf<Category>().apply { addAll(loadCategories()) }

    fun updateBalance(cents: Long) {
        balance = cents
        save()
    }

    fun updatePayday(day: Int) {
        payday = day
        prefs.edit().putInt(KEY_HOME_PAYDAY, day).apply()
    }

    /** Adds an entry in date order, deducts its amount and returns it. [time] defaults to now. */
    fun addExpense(
        cents: Long,
        description: String,
        rate: ExpenseRate?,
        time: Long = System.currentTimeMillis(),
        category: String? = null,
    ): Expense = Expense(UUID.randomUUID().toString(), cents, description, time, rate, category).also(::insert)

    /** Removes the entry and refunds its amount to the balance. Returns false if it was not in the log. */
    fun deleteExpense(expense: Expense): Boolean {
        if (!expenses.remove(expense)) return false
        balance += expense.cents
        save()
        return true
    }

    /** Changes an entry's amount, description and category, adjusting the balance by the difference. */
    fun updateExpense(expense: Expense, cents: Long, description: String, category: String?) {
        val index = expenses.indexOf(expense)
        if (index < 0) return
        expenses[index] = expense.copy(cents = cents, description = description, category = category)
        balance += expense.cents - cents
        save()
    }

    /** Undoes [deleteExpense]: puts the entry back in date order and deducts its amount again. */
    fun restoreExpense(expense: Expense) = insert(expense)

    private fun insert(expense: Expense) {
        val index = expenses.indexOfFirst { it.time < expense.time }
        expenses.add(if (index < 0) expenses.size else index, expense)
        balance -= expense.cents
        save()
    }

    /**
     * Switches between the home and travel ledgers. Remembers [currency] for the mode being left and returns the one
     * last used in the new mode, or null if there is none yet.
     */
    fun switchMode(currency: String): String? {
        val leaving = currencyKey
        travel = !travel
        loadLedger()
        prefs.edit().putBoolean(KEY_TRAVEL, travel).putString(leaving, currency).apply()
        return prefs.getString(currencyKey, null)
    }

    internal fun reload() {
        travel = prefs.getBoolean(KEY_TRAVEL, false)
        payday = prefs.getInt(KEY_HOME_PAYDAY, 1)
        loadLedger()
    }

    private fun loadLedger() {
        balance = prefs.getLong(balanceKey, 0)
        expenses.clear()
        expenses.addAll(load())
        categories.clear()
        categories.addAll(loadCategories())
    }

    /**
     * Replaces the active ledger's categories and moves the balance by [totalChange]. Expenses in removed categories
     * become uncategorized. [payday] applies only at home; travel has no payday.
     */
    fun updateCategories(categories: List<Category>, totalChange: Long, payday: Int = this.payday) {
        this.categories.clear()
        this.categories.addAll(categories)
        val ids = categories.mapTo(HashSet()) { it.id }
        expenses.forEachIndexed { i, e -> if (e.category != null && e.category !in ids) expenses[i] = e.copy(category = null) }
        balance += totalChange
        save()
        saveCategories()
        if (!travel && payday != this.payday) updatePayday(payday)
    }

    /** Removes all entries of the active ledger and resets its balance to zero. */
    fun clearAll() {
        expenses.clear()
        balance = 0
        save()
        if (travel) {
            categories.replaceAll { it.copy(allocated = 0) }
            saveCategories()
        }
    }

    /**
     * Each category's spending and the unallocated pool, for [categories] and [balance] (the saved ones by default,
     * or a draft being edited). Spending beyond a category's allocation comes out of the pool, so the pool is what's
     * left that no category still has a claim to. Expenses whose category is gone count as uncategorized. Travel counts
     * the whole trip; home counts only [today]'s [budgetMonth] for [payday], so its allocations start over each month.
     */
    fun categoryBreakdown(
        categories: List<Category> = this.categories,
        balance: Long = this.balance,
        today: LocalDate = LocalDate.now(),
        payday: Int = this.payday,
    ): CategoryBreakdown {
        val counted = periodExpenses(today, payday)
        val byCategory = counted.groupBy { it.category }
        val spends = categories.map { CategorySpend(it, byCategory[it.id].orEmpty()) }
        val ids = categories.mapTo(HashSet()) { it.id }
        val uncategorized = counted.filter { it.category !in ids }
        return CategoryBreakdown(spends, uncategorized, balance - spends.sumOf { maxOf(0, it.left) })
    }

    /**
     * Whether a draft edit ([draft], the [categoryBreakdown] of its categories and [balance]) is blocked from saving.
     * Only allocations can block a save. Overspending, a new budget month, or a trip total set below what's spent can
     * push the pool negative on its own; that stays savable as long as allocations don't claim any of it or deepen the
     * shortfall. The saved state is measured in the draft [payday]'s month, since moving the payday is like a new month.
     */
    fun overallocated(
        draft: CategoryBreakdown,
        balance: Long,
        payday: Int = this.payday,
        today: LocalDate = LocalDate.now(),
    ): Boolean {
        val pool = draft.unallocated
        return pool < 0 && pool < balance && pool < categoryBreakdown(today = today, payday = payday).unallocated
    }

    /**
     * Splits the [budgetMonth]'s budget (remaining balance plus its expenses) into 4 whole-day weeks, leftover days
     * going to the earliest weeks. Each week gets what was left at its start divided by the weeks remaining, so over-
     * or underspending is spread equally over the later weeks.
     */
    fun weeklyBreakdown(today: LocalDate = LocalDate.now()): List<BudgetWeek> {
        val month = budgetMonth(today)
        val days = ChronoUnit.DAYS.between(month.start, month.endInclusive).toInt() + 1
        val starts = List(WEEKS) { month.start.plusDays((it * (days / WEEKS) + minOf(it, days % WEEKS)).toLong()) }
        val weekExpenses = List(WEEKS) { mutableListOf<Expense>() }
        periodExpenses(today).forEach {
            val date = it.day()
            weekExpenses[starts.indexOfLast { start -> start <= date }] += it
        }
        val spent = weekExpenses.map { week -> week.sumOf { it.cents } }
        var left = balance + spent.sum()
        return List(WEEKS) { week ->
            val end = starts.getOrNull(week + 1)?.minusDays(1) ?: month.endInclusive
            val allotment = left / (WEEKS - week)
            // Past weeks are settled at what they spent. The current and upcoming weeks keep their allotment,
            // and only spending beyond it comes out of the later weeks.
            left -= if (end < today) spent[week] else allotment + maxOf(0, spent[week] - maxOf(allotment, 0))
            BudgetWeek(starts[week], end, allotment, spent[week], weekExpenses[week])
        }
    }

    /** The expenses counting toward the current period's budget: travel's whole trip, or home's [budgetMonth] for [today]. */
    fun periodExpenses(today: LocalDate = LocalDate.now(), payday: Int = this.payday): List<Expense> =
        if (travel) expenses else budgetMonth(today, payday).let { month -> expenses.filter { it.day() in month } }

    /** Total of [periodExpenses]. */
    fun periodSpent(today: LocalDate = LocalDate.now()): Long = periodExpenses(today).sumOf { it.cents }

    /** The current period's budget: what's left ([balance]) plus what the period has spent ([periodSpent]). */
    fun periodBudget(today: LocalDate = LocalDate.now()): Long = balance + periodSpent(today)

    /**
     * Home's budget month holding [today]: from the last [payday] on or before it to the day before the next one.
     */
    fun budgetMonth(today: LocalDate = LocalDate.now(), payday: Int = this.payday): ClosedRange<LocalDate> {
        var month = YearMonth.from(today)
        if (paydayIn(month, payday) > today) month = month.minusMonths(1)
        return paydayIn(month, payday)..paydayIn(month.plusMonths(1), payday).minusDays(1)
    }

    /**
     * Home keeps only this [budgetMonth] and the [HOME_LOG_MONTHS] before it; older entries are dropped on the next save.
     * Their amounts were already taken from the balance, and the budget only uses this month. Travel keeps the whole trip,
     * since its total includes every expense.
     */
    private fun load(): List<Expense> {
        val json = JSONArray(prefs.getString(expensesKey, null) ?: return emptyList())
        val all = List(json.length()) {
            val o = json.getJSONObject(it)
            val rate = if (o.has("rate")) ExpenseRate(o.getString("currency"), o.getDouble("rate")) else null
            val category = if (o.has("category")) o.getString("category") else null
            Expense(o.getString("id"), o.getLong("cents"), o.getString("description"), o.getLong("time"), rate, category)
        }
        if (travel) return all
        val cutoff = paydayIn(YearMonth.from(budgetMonth().start).minusMonths(HOME_LOG_MONTHS), payday)
        return all.filter { it.day() >= cutoff }
    }

    private fun loadCategories(): List<Category> {
        val json = JSONArray(prefs.getString(categoriesKey, null) ?: return emptyList())
        return List(json.length()) {
            val o = json.getJSONObject(it)
            Category(o.getString("id"), o.getString("name"), o.getLong("allocated"), if (o.has("icon")) o.getString("icon") else null)
        }
    }

    private fun saveCategories() {
        val json = JSONArray()
        categories.forEach {
            val o = JSONObject().put("id", it.id).put("name", it.name).put("allocated", it.allocated)
            it.icon?.let { icon -> o.put("icon", icon) }
            json.put(o)
        }
        prefs.edit().putString(categoriesKey, json.toString()).apply()
    }

    private fun save() {
        val json = JSONArray()
        expenses.forEach {
            val o = JSONObject()
                .put("id", it.id)
                .put("cents", it.cents)
                .put("description", it.description)
                .put("time", it.time)
            it.rate?.let { r -> o.put("currency", r.currency).put("rate", r.value) }
            it.category?.let { c -> o.put("category", c) }
            json.put(o)
        }
        prefs.edit().putLong(balanceKey, balance).putString(expensesKey, json.toString()).apply()
    }

    companion object {
        private const val KEY_BALANCE = "balance"
        private const val KEY_EXPENSES = "expenses"
        private const val KEY_TRAVEL = "travel"
        private const val KEY_TRAVEL_BALANCE = "travelBalance"
        private const val KEY_TRAVEL_EXPENSES = "travelExpenses"
        private const val KEY_TRAVEL_CATEGORIES = "travelCategories"
        private const val KEY_HOME_CATEGORIES = "homeCategories"
        private const val KEY_HOME_CURRENCY = "homeCurrency"
        private const val KEY_TRAVEL_CURRENCY = "travelCurrency"
        private const val KEY_HOME_PAYDAY = "homePayday"
        private const val WEEKS = 4
        private const val HOME_LOG_MONTHS = 3L
        private var instance: BudgetStore? = null

        /** Shared instance, so expenses added from notification actions show up in the open UI. */
        fun get(context: Context) = instance ?: BudgetStore(context.applicationContext).also { instance = it }

        /** Drops the shared instance, so the next [get] loads from prefs again. */
        @VisibleForTesting
        internal fun reset() {
            instance = null
        }
    }
}

private val moneyFormat = DecimalFormat("#,##0.00", DecimalFormatSymbols(Locale.US))
// Capped well below Long cents, which would otherwise wrap silently.
private val moneyInput = Regex("""\d{0,9}(\.\d{0,2})?""")

/** Formats [cents] as "$1,234.50"; negatives get a true minus sign (U+2212), which lines up with tabular digits. */
fun formatMoney(cents: Long): String =
    (if (cents < 0) "\u2212$" else "$") + moneyFormat.format(BigDecimal.valueOf(abs(cents), 2))

/** True if [text] is a valid partial amount entry (up to 9 whole digits, optional dot, up to 2 decimals). */
fun isMoneyInput(text: String) = moneyInput.matches(text)

/** Parses text accepted by [isMoneyInput] into cents, or null if it has no digits. */
fun parseMoney(text: String): Long? = text.toBigDecimalOrNull()?.movePointRight(2)?.toLong()

/** [cents] as text for a money field: accepted by [isMoneyInput], parsed back by [parseMoney]. */
fun moneyInputText(cents: Long): String = BigDecimal.valueOf(cents, 2).toPlainString()
