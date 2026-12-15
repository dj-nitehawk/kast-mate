package com.djnitehawk.kcalc

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

/** The two user-data files only. Prompt IDs, listener state and Drive settings belong to this phone. */
internal class BackupData private constructor(
    private val budget: Map<String, *>,
    private val calc: Map<String, *>,
) {
    fun encode(): String = JSONObject()
        .put("format", "KASTmate")
        .put("version", 1)
        .put("budget", JSONObject(budget))
        .put("calc", JSONObject(calc))
        .toString()

    fun restore(context: Context) {
        context.getSharedPreferences("budget", Context.MODE_PRIVATE).replace(budget)
        context.getSharedPreferences("calc", Context.MODE_PRIVATE).replace(calc)
    }

    private fun SharedPreferences.replace(values: Map<String, *>) {
        val editor = edit().clear()
        for ((key, value) in values) {
            when (value) {
                is String -> editor.putString(key, value)
                is Long -> editor.putLong(key, value)
                is Int -> editor.putInt(key, value)
                is Boolean -> editor.putBoolean(key, value)
            }
        }
        editor.apply()
    }

    companion object {
        fun capture(context: Context) = BackupData(
            context.getSharedPreferences("budget", Context.MODE_PRIVATE).all,
            context.getSharedPreferences("calc", Context.MODE_PRIVATE).all,
        )

        // Check both ledgers, including the inactive one, before touching either preferences file.
        fun decode(text: String): BackupData {
            val root = JSONObject(text)
            require(root.get("format") == "KASTmate" && root.get("version") == 1)
            val budget = root.getJSONObject("budget")
            val calc = root.getJSONObject("calc")
            val ledger = budget.keys().asSequence().associateWith { key ->
                when (key) {
                    "balance", "travelBalance" -> budget.integer(key)
                    "homePayday" -> budget.integer(key).also { require(it in 1..31) }.toInt()
                    "travel" -> budget.get(key) as Boolean
                    "homeCurrency", "travelCurrency" -> budget.get(key) as String
                    "expenses", "travelExpenses" -> validateRows(budget.get(key) as String, expenses = true)
                    "homeCategories", "travelCategories" -> validateRows(budget.get(key) as String, expenses = false)
                    else -> error("Unknown budget key")
                }
            }
            val calculator = calc.keys().asSequence().associateWith { key ->
                val value = calc.get(key) as String
                when {
                    key == "fees" -> {
                        val fees = JSONObject(value)
                        for (field in fees.keys()) require(fees.get(field) is Number)
                    }
                    key.startsWith("rate.") -> {
                        val rate = JSONObject(value)
                        rate.integer("time")
                        rate.checkRate("value")
                        if (rate.has("visaDay")) require(rate.get("visaDay") is String)
                    }
                    else -> require(key in listOf("currency", "amount", "bankFee"))
                }
                value
            }
            return BackupData(ledger, calculator)
        }

        private fun JSONObject.integer(key: String): Long {
            val value = get(key)
            require(value is Int || value is Long)
            return (value as Number).toLong()
        }

        private fun JSONObject.checkRate(key: String) {
            val rate = (get(key) as Number).toDouble()
            require(rate.isFinite() && rate > 0)
        }

        private fun validateRows(text: String, expenses: Boolean): String {
            val rows = JSONArray(text)
            val ids = mutableSetOf<String>()
            for (index in 0 until rows.length()) {
                val row = rows.getJSONObject(index)
                require(ids.add(row.get("id") as String))
                if (expenses) {
                    row.integer("cents")
                    row.integer("time")
                    require(row.get("description") is String)
                    if (row.has("category")) require(row.get("category") is String)
                    if (row.has("rate")) {
                        require(row.get("currency") is String)
                        row.checkRate("rate")
                    }
                } else {
                    row.integer("allocated")
                    require(row.get("name") is String)
                    if (row.has("icon")) require(row.get("icon") is String)
                }
            }
            return text
        }
    }
}
