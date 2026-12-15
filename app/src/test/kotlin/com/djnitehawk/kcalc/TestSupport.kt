package com.djnitehawk.kcalc

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Before
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/** Runs on Robolectric with the app's process-wide state reset, so each test starts like a fresh install. */
@RunWith(RobolectricTestRunner::class)
abstract class AppTest {
    val app: Application get() = ApplicationProvider.getApplicationContext()

    @Before
    fun resetAppState() {
        listOf("budget", "calc", "backup", "kast_prompts", "kast_listener").forEach { prefs(it).edit().clear().commit() }
        BudgetStore.reset()
        CalcStore.failedAt.clear()
        KastListener.connected = null
    }

    fun prefs(name: String): SharedPreferences = app.getSharedPreferences(name, Context.MODE_PRIVATE)
}

/** Epoch millis of [time] on [date] in the device time zone, which is what the app groups expenses by. */
fun millis(date: LocalDate, time: LocalTime = LocalTime.NOON): Long =
    date.atTime(time).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

/** A time from this run, so home expenses at [recent] + n ms survive reloads, which drop those before the last few months. */
val recent = System.currentTimeMillis()

/** A Visa rate fetched just now, so the stores won't try to fetch again. */
fun freshRate(value: Double) = Rate(value, "12/01/2026", System.currentTimeMillis())

/** A calculator store whose Visa fetches go to [fetch] instead, so tests never reach the network. */
fun AppTest.testCalc(fetch: suspend (Currency) -> Rate? = { null }) =
    CalcStore(app, CoroutineScope(Dispatchers.Unconfined), fetch)

/** A store with a fresh [value] rate for its currency, also saved to prefs. */
fun AppTest.testCalcWithRate(value: Double): CalcStore = testCalc { freshRate(value) }.also { it.refreshRate(force = true) }
