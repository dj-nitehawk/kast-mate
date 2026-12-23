package com.djnitehawk.kcalc

import android.content.Context
import androidx.annotation.VisibleForTesting
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.referentialEqualityPolicy
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.net.URLEncoder
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToLong

/** Visa rates older than this are fetched again automatically. Manual rates are replaced at any time. */
const val RATE_MAX_AGE_MS = 4 * 3600 * 1000L

/** After a failed fetch, automatic fetches for that currency wait this long. */
private const val FAILED_RETRY_MS = 60 * 1000L
private const val TIMEOUT_MS = 8000
private const val MAX_WITHDRAWALS = 20
private const val SMALL_PURCHASE_USD = 25.0
private val visaDate = DateTimeFormatter.ofPattern("MM/dd/yyyy", Locale.US)

/**
 * Spending currency. [min]..[max] is the plausible range of units per US dollar, used to sanity-check rates.
 * [chips] are quick-pick amounts.
 */
enum class Currency(
    val title: String,
    val decimals: Int,
    val effectiveRateDecimals: Int,
    val min: Double,
    val max: Double,
    val example: String,
    val defaultAmount: Long,
    val chips: List<Long>,
) {
    AED("United Arab Emirates dirham", 2, 4, 2.0, 6.0, "3.67", 1_000, listOf(100, 200, 500, 1_000, 2_000)),
    ARS(
        "Argentine peso", 2, 0, 500.0, 20_000.0, "1620", 500_000,
        listOf(50_000, 100_000, 200_000, 500_000, 1_000_000),
    ),
    AUD("Australian dollar", 2, 4, 1.0, 3.0, "1.51", 200, listOf(20, 50, 100, 200, 500)),
    BDT("Bangladeshi taka", 2, 2, 60.0, 400.0, "125", 20_000, listOf(2_000, 5_000, 10_000, 20_000, 50_000)),
    BRL("Brazilian real", 2, 4, 2.5, 12.0, "5.61", 1_000, listOf(100, 200, 500, 1_000, 2_000)),
    CAD("Canadian dollar", 2, 4, 1.0, 2.5, "1.43", 200, listOf(20, 50, 100, 200, 500)),
    CHF("Swiss franc", 2, 4, 0.5, 2.0, "0.85", 200, listOf(20, 50, 100, 200, 500)),
    CLP("Chilean peso", 0, 0, 500.0, 2_500.0, "1020", 200_000, listOf(20_000, 50_000, 100_000, 200_000, 500_000)),
    CNY("Chinese yuan", 2, 4, 4.0, 12.0, "6.66", 1_000, listOf(100, 200, 500, 1_000, 2_000)),
    COP(
        "Colombian peso", 0, 0, 2_000.0, 8_000.0, "3490", 500_000,
        listOf(50_000, 100_000, 200_000, 500_000, 1_000_000),
    ),
    CZK("Czech koruna", 2, 2, 10.0, 50.0, "22.5", 5_000, listOf(500, 1_000, 2_000, 5_000, 10_000)),
    DKK("Danish krone", 2, 4, 3.0, 15.0, "6.9", 1_000, listOf(100, 200, 500, 1_000, 2_000)),
    EGP("Egyptian pound", 2, 2, 20.0, 300.0, "54", 10_000, listOf(1_000, 2_000, 5_000, 10_000, 20_000)),
    EUR("Euro", 2, 4, 0.5, 2.0, "0.92", 200, listOf(20, 50, 100, 200, 500)),
    GBP("British pound", 2, 4, 0.4, 2.0, "0.77", 200, listOf(20, 50, 100, 200, 500)),
    HKD("Hong Kong dollar", 2, 4, 5.0, 12.0, "7.84", 2_000, listOf(200, 500, 1_000, 2_000, 5_000)),
    HUF("Hungarian forint", 0, 2, 150.0, 800.0, "341", 50_000, listOf(5_000, 10_000, 20_000, 50_000, 100_000)),
    IDR(
        "Indonesian rupiah", 0, 0, 8_000.0, 40_000.0, "18400", 5_000_000,
        listOf(500_000, 1_000_000, 2_000_000, 5_000_000, 10_000_000),
    ),
    ILS("Israeli new shekel", 2, 4, 2.0, 8.0, "3.29", 500, listOf(50, 100, 200, 500, 1_000)),
    INR("Indian rupee", 2, 2, 50.0, 150.0, "93", 10_000, listOf(1_000, 2_000, 5_000, 10_000, 20_000)),
    ISK("Icelandic króna", 0, 2, 60.0, 300.0, "126", 20_000, listOf(2_000, 5_000, 10_000, 20_000, 50_000)),
    JPY("Japanese yen", 0, 2, 80.0, 400.0, "162", 20_000, listOf(2_000, 5_000, 10_000, 20_000, 50_000)),
    KRW(
        "South Korean won", 0, 0, 800.0, 3_000.0, "1320", 200_000,
        listOf(20_000, 50_000, 100_000, 200_000, 500_000),
    ),
    LKR("Sri Lankan rupee", 2, 2, 100.0, 3000.0, "335", 100_000, listOf(10_000, 25_000, 50_000, 100_000, 150_000)),
    MXN("Mexican peso", 2, 2, 10.0, 40.0, "19.6", 5_000, listOf(500, 1_000, 2_000, 5_000, 10_000)),
    MYR("Malaysian ringgit", 2, 4, 2.0, 8.0, "4.13", 500, listOf(50, 100, 200, 500, 1_000)),
    NOK("Norwegian krone", 2, 4, 5.0, 20.0, "9.88", 2_000, listOf(200, 500, 1_000, 2_000, 5_000)),
    NZD("New Zealand dollar", 2, 4, 1.0, 3.5, "1.85", 500, listOf(50, 100, 200, 500, 1_000)),
    PHP("Philippine peso", 2, 2, 30.0, 130.0, "64", 10_000, listOf(1_000, 2_000, 5_000, 10_000, 20_000)),
    PKR("Pakistani rupee", 2, 2, 150.0, 1_000.0, "276", 50_000, listOf(5_000, 10_000, 20_000, 50_000, 100_000)),
    PLN("Polish złoty", 2, 4, 2.0, 8.0, "4.1", 1_000, listOf(100, 200, 500, 1_000, 2_000)),
    RON("Romanian leu", 2, 4, 2.5, 10.0, "4.93", 1_000, listOf(100, 200, 500, 1_000, 2_000)),
    RUB("Russian ruble", 2, 2, 40.0, 300.0, "83", 20_000, listOf(2_000, 5_000, 10_000, 20_000, 50_000)),
    SAR("Saudi riyal", 2, 4, 2.0, 6.0, "3.75", 1_000, listOf(100, 200, 500, 1_000, 2_000)),
    SEK("Swedish krona", 2, 2, 5.0, 20.0, "10.3", 2_000, listOf(200, 500, 1_000, 2_000, 5_000)),
    SGD("Singapore dollar", 2, 4, 0.8, 2.5, "1.3", 200, listOf(20, 50, 100, 200, 500)),
    THB("Thai baht", 2, 2, 20.0, 60.0, "34", 10_000, listOf(1_000, 2_000, 5_000, 10_000, 20_000)),
    TRY("Turkish lira", 2, 2, 20.0, 300.0, "50.9", 10_000, listOf(1_000, 2_000, 5_000, 10_000, 20_000)),
    TWD("New Taiwan dollar", 2, 2, 15.0, 60.0, "33", 5_000, listOf(500, 1_000, 2_000, 5_000, 10_000)),
    UAH("Ukrainian hryvnia", 2, 2, 20.0, 150.0, "45", 10_000, listOf(1_000, 2_000, 5_000, 10_000, 20_000)),
    VND(
        "Vietnamese dong", 0, 0, 15_000.0, 40_000.0, "25900", 2_000_000,
        listOf(500_000, 1_000_000, 2_000_000, 5_000_000, 10_000_000),
    ),
    ZAR("South African rand", 2, 2, 8.0, 40.0, "17.5", 5_000, listOf(500, 1_000, 2_000, 5_000, 10_000));

    /** Formats a local amount, e.g. "LKR 100,000.00", or "−LKR 500.00" when negative (as [formatMoney] does). */
    fun format(amount: Double) = (if (amount < 0) "\u2212" else "") + "$name " + decimalFormat(decimals, decimals).format(abs(amount))

    /** Formats a rate with the precision Visa returned (up to 6 decimals). */
    fun formatRate(rate: Double) = decimalFormat(decimals, 6).format(rate)

    /** Formats an amount for an input field: grouped, without trailing zeros. */
    fun formatInput(amount: Double) = decimalFormat(0, decimals).format(amount)

    companion object {
        /** The currency saved as [name], or null if it's unknown (renamed or removed), where `valueOf` would throw. */
        fun named(name: String?): Currency? = entries.find { it.name == name }
    }
}

/** KAST card fees. Percentages are in percent, amounts in USD. A [limit] of 0 means no per-withdrawal limit. */
data class Fees(
    val currencyPct: Double = 2.0,
    val atmPct: Double = 2.0,
    val atmFlat: Double = 3.0,
    val limit: Double = 500.0,
    val perDay: Int = 3,
    val smallPurchase: Double = 0.10,
)

/** Units of the spending currency per US dollar. [visaDay] is Visa's rate date (MM/dd/yyyy), or null if entered by hand. */
data class Rate(val value: Double, val visaDay: String?, val time: Long) {
    val isFresh get() = System.currentTimeMillis() - time < RATE_MAX_AGE_MS

    /** A fresh Visa rate needs no refresh, automatic or manual. */
    val isFreshVisa get() = visaDay != null && isFresh
}

enum class CalcMode { Atm, Purchase }

/** USD [total] (null without a rate), an explanatory [note], and the breakdown [rows] in USD. */
data class Cost(
    val total: Double?,
    val note: String,
    val warn: Boolean = false,
    val rows: List<Pair<String, Double>> = emptyList(),
)

/**
 * Shared state of the ATM and card purchase calculators, persisted in SharedPreferences. [fetchRate] gets Visa's rate
 * for a currency, or null on failure.
 */
class CalcStore(
    context: Context,
    private val scope: CoroutineScope,
    private val fetchRate: suspend (Currency) -> Rate? = { fetchVisaRate(it) },
) {
    private val prefs = context.getSharedPreferences("calc", Context.MODE_PRIVATE)

    var currency by mutableStateOf(Currency.named(prefs.getString(KEY_CURRENCY, null)) ?: Currency.LKR)
        private set

    /** Amount to spend in [currency], as typed. */
    var amount by mutableStateOf(prefs.getString(KEY_AMOUNT, null) ?: currency.formatInput(currency.defaultAmount.toDouble()))
        private set

    /** The local ATM bank's own fee per withdrawal in [currency], as typed. */
    var bankFee by mutableStateOf(prefs.getString(KEY_BANK_FEE, null) ?: "0")
        private set

    var fees by mutableStateOf(loadFees())
        private set

    /** Exchange rate for [currency], or null if there is none yet. */
    var rate by mutableStateOf(loadRate(currency))
        private set

    /** True if the last Visa fetch for [currency] failed. */
    var fetchFailed by mutableStateOf(false)
        private set

    private var fetching by mutableStateOf(mutableStateListOf<Currency>(), referentialEqualityPolicy())

    /** True while a Visa fetch for [currency] is running. */
    val isFetching get() = currency in fetching

    /**
     * Switches currency and resets the amount and ATM bank fee to that currency's defaults.
     * Re-selecting the current currency is a no-op, so it keeps what the user typed.
     */
    fun selectCurrency(c: Currency) {
        if (c == currency) return
        currency = c
        amount = c.formatInput(c.defaultAmount.toDouble())
        bankFee = "0"
        rate = loadRate(c)
        fetchFailed = false
        prefs.edit().putString(KEY_CURRENCY, c.name).putString(KEY_AMOUNT, amount).putString(KEY_BANK_FEE, bankFee).apply()
    }

    internal fun reload() {
        fetching = mutableStateListOf()
        failedAt.clear()
        fetchFailed = false
        currency = Currency.named(prefs.getString(KEY_CURRENCY, null)) ?: Currency.LKR
        amount = prefs.getString(KEY_AMOUNT, null) ?: currency.formatInput(currency.defaultAmount.toDouble())
        bankFee = prefs.getString(KEY_BANK_FEE, null) ?: "0"
        fees = loadFees()
        rate = loadRate(currency)
    }

    fun updateAmount(text: String) {
        amount = text
        prefs.edit().putString(KEY_AMOUNT, text).apply()
    }

    fun updateBankFee(text: String) {
        bankFee = text
        prefs.edit().putString(KEY_BANK_FEE, text).apply()
    }

    fun updateFees(value: Fees) {
        fees = value
        val json = JSONObject()
            .put("currencyPct", value.currencyPct)
            .put("atmPct", value.atmPct)
            .put("atmFlat", value.atmFlat)
            .put("limit", value.limit)
            .put("perDay", value.perDay)
            .put("smallPurchase", value.smallPurchase)
        prefs.edit().putString(KEY_FEES, json.toString()).apply()
    }

    /**
     * Fetches the Visa rate for [currency] unless the current rate is a Visa rate under 4 hours old or a fetch for it
     * failed under a minute ago. [force] skips both checks, but not a fetch already running.
     */
    fun refreshRate(force: Boolean) {
        val c = currency
        if (c in fetching || (!force && rate?.isFreshVisa == true)) return
        // Screens refresh on every appearance, so without this a failing Visa endpoint is retried on each tab switch.
        if (!force && System.currentTimeMillis() - (failedAt[c] ?: 0) < FAILED_RETRY_MS) {
            fetchFailed = true
            return
        }
        val requests = fetching
        requests += c
        scope.launch {
            val fetched = try {
                fetchRate(c)
            } finally {
                requests -= c
            }
            if (requests !== fetching) return@launch // A restore superseded this request.
            if (fetched != null) saveRate(c, fetched) else failedAt[c] = System.currentTimeMillis()
            if (c == currency) { // the user may have switched currency while fetching
                if (fetched != null) rate = fetched
                fetchFailed = fetched == null
            }
        }
    }

    /** Uses a rate typed by the user. Returns false if it is outside the plausible range for [currency]. */
    fun useManualRate(text: String): Boolean {
        val value = parseNumber(text)
        if (value !in currency.min..currency.max) return false
        val manual = Rate(value, null, System.currentTimeMillis())
        rate = manual
        fetchFailed = false
        saveRate(currency, manual)
        return true
    }

    fun cost(mode: CalcMode): Cost {
        val r = rate?.value ?: return Cost(null, "Waiting for an exchange rate.")
        val local = parseNumber(amount)
        if (local <= 0) return Cost(0.0, "Enter an amount in ${currency.name}.")
        return when (mode) {
            CalcMode.Atm -> atmCost(local, parseNumber(bankFee), r, fees, currency)
            CalcMode.Purchase -> purchaseCost(local, r, fees, currency)
        }
    }

    /** Local purchase amount for a USD total including fees, or null if it buys nothing. */
    fun purchaseAmount(cents: Long): String? {
        val r = rate?.value ?: return null
        val total = cents / 100.0
        val multiplier = 1 + fees.currencyPct / 100
        fun local(usd: Double) = currency.formatInput(usd / multiplier * r)
        fun matches(amount: Double) = (purchaseCost(amount, r, fees, currency).total!! * 100).roundToLong() == cents

        val regular = local(total)
        val amount = parseNumber(regular)
        val small = if (total > fees.smallPurchase) local(total - fees.smallPurchase) else null
        val smallAmount = small?.let(::parseNumber) ?: 0.0
        if (amount / r >= SMALL_PURCHASE_USD) {
            // Both purchases can fit near $25. Prefer the larger unless only the smaller matches to the cent.
            if (smallAmount > 0 && smallAmount / r < SMALL_PURCHASE_USD && !matches(amount) && matches(smallAmount)) {
                return small
            }
            return regular
        }

        // Rounding down can put a $25 purchase just below the cutoff. Try one local unit higher.
        val next = amount + 10.0.pow(-currency.decimals)
        if (next / r >= SMALL_PURCHASE_USD && matches(next)) return currency.formatInput(next)
        return small.takeIf { smallAmount > 0 }
    }

    /**
     * [cents] (USD) in [currency], or null without a rate. Spent amounts convert as is, since the card charge already
     * includes fees. [spendable] marks money not yet spent: the card's currency fee is taken off, so the result is what
     * it can buy locally. [unsigned] drops the sign, for amounts labeled as a deficit ("Over by").
     */
    fun localAmount(cents: Long, spendable: Boolean, unsigned: Boolean = false): String? {
        val r = rate?.value ?: return null
        val usd = cents / 100.0
        // A deficit is money already spent, so no fee comes off it.
        val local = if (spendable && cents > 0) usd / (1 + fees.currencyPct / 100) * r else usd * r
        return currency.format(if (unsigned) abs(local) else local)
    }

    /**
     * [expense]'s charge in [currency], at the rate recorded with it if that was for [currency], else the current one.
     * [negate] shows it as money going out.
     */
    fun localAmount(expense: Expense, negate: Boolean = false): String? =
        localValue(expense)?.let { currency.format(if (negate) -it else it) }

    /** Total charge of [expenses] in [currency], each at its own rate as in [localAmount]. */
    fun localAmount(expenses: List<Expense>): String? {
        var total = 0.0
        for (e in expenses) total += localValue(e) ?: return null
        return currency.format(total)
    }

    private fun localValue(expense: Expense): Double? {
        val r = expense.rate?.takeIf { it.currency == currency.name }?.value ?: rate?.value ?: return null
        return expense.cents / 100.0 * r
    }

    /** [currency]'s current rate, to record with a new expense. */
    val expenseRate get() = rate?.let { ExpenseRate(currency.name, it.value) }

    private fun loadFees(): Fees {
        val o = JSONObject(prefs.getString(KEY_FEES, null) ?: return Fees())
        val d = Fees()
        return Fees(
            o.optDouble("currencyPct", d.currencyPct),
            o.optDouble("atmPct", d.atmPct),
            o.optDouble("atmFlat", d.atmFlat),
            o.optDouble("limit", d.limit),
            o.optInt("perDay", d.perDay),
            o.optDouble("smallPurchase", d.smallPurchase),
        )
    }

    private fun loadRate(c: Currency): Rate? {
        val o = JSONObject(prefs.getString(KEY_RATE + c.name, null) ?: return null)
        return Rate(o.getDouble("value"), o.optString("visaDay").ifEmpty { null }, o.getLong("time"))
    }

    private fun saveRate(c: Currency, rate: Rate) {
        val o = JSONObject().put("value", rate.value).put("time", rate.time)
        rate.visaDay?.let { o.put("visaDay", it) }
        prefs.edit().putString(KEY_RATE + c.name, o.toString()).apply()
    }

    companion object {
        private const val KEY_CURRENCY = "currency"
        private const val KEY_AMOUNT = "amount"
        private const val KEY_BANK_FEE = "bankFee"
        private const val KEY_FEES = "fees"
        private const val KEY_RATE = "rate."

        /** Last failed fetch per currency, process-wide so a recreated activity doesn't retry early. */
        @VisibleForTesting
        internal val failedAt = mutableMapOf<Currency, Long>()
    }
}

/**
 * Cost of withdrawing [amount] (local currency) at ATMs whose bank charges [bankFee] (local) per withdrawal.
 * Amounts over the per-withdrawal limit are split into the fewest withdrawals that each stay under it.
 */
private fun atmCost(amount: Double, bankFee: Double, rate: Double, fees: Fees, c: Currency): Cost {
    val fx = fees.currencyPct / 100
    val atm = fees.atmPct / 100
    val limit = if (fees.limit > 0) fees.limit else Double.POSITIVE_INFINITY
    fun perWithdrawal(n: Int) = (amount / n + bankFee) / rate * (1 + fx + atm) + fees.atmFlat

    var n = 1
    while (perWithdrawal(n) > limit && n < MAX_WITHDRAWALS) n++
    val per = perWithdrawal(n)

    val base = amount / rate
    val bankFeeUsd = n * bankFee / rate
    val fxUsd = (base + bankFeeUsd) * fx
    val atmUsd = (base + bankFeeUsd) * atm
    val flatUsd = n * fees.atmFlat

    var warn = false
    val note = when {
        per > limit -> "Amount too large for the per-withdrawal limit.".also { warn = true }
        n == 1 && limit.isInfinite() -> "One withdrawal."
        n == 1 -> "One withdrawal, under the ${usd(limit)} limit."
        else -> buildString {
            append("Split into $n withdrawals of about ${c.format(amount / n)} each (≈ ${usd(per)} each), ")
            append("because one would exceed the ${usd(limit)} limit.")
            if (n > fees.perDay) {
                append(" That's more than ${fees.perDay} withdrawals, so it needs more than one day.")
                warn = true
            }
        }
    }
    val rows = buildList {
        add(conversionRow(c, amount, rate, base))
        if (bankFee > 0) add("ATM bank fee ${c.format(bankFee)} × $n" to bankFeeUsd)
        add(currencyFeeRow(fx, fxUsd))
        add("ATM fee ${percent(atm)}" to atmUsd)
        add("ATM flat fee ${usd(fees.atmFlat)} × $n" to flatUsd)
    }
    return Cost(base + bankFeeUsd + fxUsd + atmUsd + flatUsd, note, warn, rows)
}

/** Cost of a card purchase of [amount] (local currency). Purchases under $25 pay a small extra fee. */
private fun purchaseCost(amount: Double, rate: Double, fees: Fees, c: Currency): Cost {
    val fx = fees.currencyPct / 100
    val base = amount / rate
    val fxUsd = base * fx
    val smallFee = if (base < SMALL_PURCHASE_USD) fees.smallPurchase else 0.0
    val total = base + fxUsd + smallFee
    val effective = decimalFormat(c.effectiveRateDecimals, c.effectiveRateDecimals).format(amount / total)
    val rows = buildList {
        add(conversionRow(c, amount, rate, base))
        add(currencyFeeRow(fx, fxUsd))
        if (smallFee > 0) add("Purchase under $25 fee" to smallFee)
    }
    return Cost(total, "Effective rate: $effective ${c.name} per $1 after fees.", rows = rows)
}

/**
 * Fetches today's Visa rate for [c] from [endpoint], falling back to the previous two days' rates.
 * Returns null if Visa can't be reached or has no usable rate.
 */
@VisibleForTesting
internal suspend fun fetchVisaRate(
    c: Currency,
    endpoint: String = "https://usa.visa.com/cmsapi/fx/rates",
): Rate? = withContext(Dispatchers.IO) {
    for (daysBack in 0L..2L) {
        val day = LocalDate.now().minusDays(daysBack).format(visaDate)
        val d = URLEncoder.encode(day, "UTF-8")
        val url = URI(
            "$endpoint?amount=1&fee=0&utcConvertedDate=$d&exchangedate=$d" +
                "&fromCurr=${c.name}&toCurr=USD"
        ).toURL()
        val connection = url.openConnection() as HttpURLConnection
        val body = try {
            connection.connectTimeout = TIMEOUT_MS
            connection.readTimeout = TIMEOUT_MS
            connection.setRequestProperty("Accept", "application/json")
            if (connection.responseCode == HttpURLConnection.HTTP_OK) {
                connection.inputStream.bufferedReader().use { it.readText() }
            } else {
                null
            }
        } catch (e: IOException) {
            return@withContext null // network failure; older dates won't help
        } finally {
            connection.disconnect()
        }
        val value = body?.let { runCatching { parseVisaRate(JSONObject(it), c) }.getOrNull() }
        if (value != null) return@withContext Rate(value, day, System.currentTimeMillis())
    }
    null
}

/** Finds the rate in Visa's response, accepting either direction as long as it is plausible for [c]. */
@VisibleForTesting
internal fun parseVisaRate(json: JSONObject, c: Currency): Double? {
    val o = json.optJSONObject("originalValues") ?: JSONObject()
    val candidates = listOf(
        o to "fxRateVisa", json to "fxRateVisa", o to "fxRateWithAdditionalFee", json to "conversionRate",
        json to "convertedAmount", o to "toAmountWithVisaRate", o to "fromAmountWithAdditionalFee",
        json to "conversionAmountValue", json to "reverseAmount",
    )
    for ((obj, key) in candidates) {
        val n = obj.optString(key).replace(Regex("""[^0-9.\-]"""), "").toDoubleOrNull()
        if (n == null || n == 0.0) continue
        for (r in listOf(n, 1 / n)) if (r in c.min..c.max) return r
    }
    return null
}

fun decimalFormat(minFraction: Int, maxFraction: Int) = DecimalFormat("#,##0", DecimalFormatSymbols(Locale.US)).apply {
    minimumFractionDigits = minFraction
    maximumFractionDigits = maxFraction
}

fun usd(amount: Double) = formatMoney((amount * 100).roundToLong())

private fun percent(fraction: Double) = decimalFormat(0, 2).format(fraction * 100) + "%"

/** A cost breakdown row: [amount] (local currency) converted at [rate] to [usd]. */
private fun conversionRow(c: Currency, amount: Double, rate: Double, usd: Double) =
    "${c.format(amount)} at ${c.formatRate(rate)}" to usd

/** A cost breakdown row: the currency fee [fx] (a fraction), costing [usd]. */
private fun currencyFeeRow(fx: Double, usd: Double) = "Currency fee ${percent(fx)}" to usd

private val numberInput = Regex("""[\d,]*\.?\d*""")

/** True if [text] is a valid partial number entry (digits, thousands separators, optional dot). */
fun isNumberInput(text: String) = numberInput.matches(text)

/** Parses text accepted by [isNumberInput], or null if it has no digits or is too long for a Double (pasted). */
fun parseNumberOrNull(text: String) = text.replace(",", "").toDoubleOrNull()?.takeIf { it.isFinite() }

/** [parseNumberOrNull], falling back to 0 for live calculation. */
fun parseNumber(text: String) = parseNumberOrNull(text) ?: 0.0
