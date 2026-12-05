package com.djnitehawk.kcalc

import kotlinx.coroutines.runBlocking
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import mockwebserver3.SocketEffect
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.LocalDate
import java.time.format.DateTimeFormatter

class VisaRateTest : AppTest() {
    private val server = MockWebServer()
    private val endpoint get() = server.url("/cmsapi/fx/rates").toString()
    private val visaDate = DateTimeFormatter.ofPattern("MM/dd/yyyy")
    private fun day(daysBack: Long) = LocalDate.now().minusDays(daysBack).format(visaDate)

    @Before
    fun startServer() = server.start()

    @After
    fun stopServer() = server.close()

    /** Answers each date with the given status and body; other dates get 404. */
    private fun respond(vararg byDay: Pair<String, MockResponse>) {
        val responses = byDay.toMap()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest) =
                responses[request.url.queryParameter("exchangedate")] ?: MockResponse.Builder().code(404).build()
        }
    }

    private fun ok(body: String) = MockResponse.Builder().code(200).body(body).build()

    private fun parse(json: String, c: Currency) = parseVisaRate(JSONObject(json), c)

    @Test
    fun fetchesTodaysRateWithTheExpectedRequest() = runBlocking {
        respond(day(0) to ok("""{"originalValues":{"fxRateVisa":"0.003322"}}"""))
        val before = System.currentTimeMillis()

        val rate = fetchVisaRate(Currency.LKR, endpoint)!!

        assertEquals(1 / 0.003322, rate.value, 1e-9)
        assertEquals(day(0), rate.visaDay)
        assertTrue(rate.time >= before)
        val request = server.takeRequest()
        val url = request.url
        assertEquals("/cmsapi/fx/rates", url.encodedPath)
        assertEquals("1", url.queryParameter("amount"))
        assertEquals("0", url.queryParameter("fee"))
        assertEquals(day(0), url.queryParameter("utcConvertedDate"))
        assertEquals("LKR", url.queryParameter("fromCurr"))
        assertEquals("USD", url.queryParameter("toCurr"))
        assertEquals("application/json", request.headers["Accept"])
    }

    @Test
    fun fallsBackToThePreviousTwoDays() = runBlocking {
        respond(
            day(0) to MockResponse.Builder().code(500).build(),
            day(1) to ok("not json"),
            day(2) to ok("""{"originalValues":{"fxRateVisa":"34.5"}}"""),
        )
        val rate = fetchVisaRate(Currency.THB, endpoint)!!
        assertEquals(34.5, rate.value, 0.0)
        assertEquals(day(2), rate.visaDay)
        assertEquals(3, server.requestCount)
    }

    @Test
    fun givesUpAfterThreeDays() = runBlocking {
        respond(day(0) to ok("{}"))
        assertNull(fetchVisaRate(Currency.THB, endpoint))
        assertEquals(3, server.requestCount)
    }

    @Test
    fun networkFailureStopsWithoutTryingOlderDates() = runBlocking {
        val dropped = MockResponse.Builder().onResponseStart(SocketEffect.CloseSocket()).build()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest) = dropped
        }

        assertNull(fetchVisaRate(Currency.THB, endpoint))

        // The JDK may retry the same request once, but no older date is tried.
        val dates = List(server.requestCount) { server.takeRequest().url.queryParameter("exchangedate") }
        assertTrue(dates.toString(), dates.isNotEmpty() && dates.all { it == day(0) })
    }

    @Test
    fun parsePrefersVisasRateAndAcceptsEitherDirection() {
        assertEquals(300.5, parse("""{"originalValues":{"fxRateVisa":"300.5"},"conversionRate":"310"}""", Currency.LKR)!!, 0.0)
        assertEquals(1 / 0.0033, parse("""{"originalValues":{"fxRateVisa":"0.0033"}}""", Currency.LKR)!!, 1e-9)
        assertEquals(300.0, parse("""{"fxRateVisa":"LKR 300.00"}""", Currency.LKR)!!, 0.0)
    }

    @Test
    fun parseFallsBackThroughTheOtherFields() {
        listOf(
            """{"originalValues":{"fxRateWithAdditionalFee":"34"}}""",
            """{"conversionRate":34}""",
            """{"convertedAmount":"34"}""",
            """{"originalValues":{"toAmountWithVisaRate":"34"}}""",
            """{"originalValues":{"fromAmountWithAdditionalFee":"34"}}""",
            """{"conversionAmountValue":"34"}""",
            """{"reverseAmount":"34"}""",
        ).forEach { assertEquals(it, 34.0, parse(it, Currency.THB)!!, 0.0) }
    }

    @Test
    fun parseSkipsZeroJunkAndImplausibleValues() {
        assertEquals(34.0, parse("""{"originalValues":{"fxRateVisa":"0"},"conversionRate":"abc","convertedAmount":"34"}""", Currency.THB)!!, 0.0)
        assertNull(parse("""{"originalValues":{"fxRateVisa":"5000"}}""", Currency.THB))
        assertNull(parse("""{"originalValues":{"fxRateVisa":"-34"}}""", Currency.THB))
        assertNull(parse("{}", Currency.THB))
    }

    /** Documents the gotcha in .okf/gotchas.md: near 1, both directions are plausible, so an inverted rate is kept. */
    @Test
    fun parseCannotTellTheDirectionForCurrenciesNearOne() {
        assertEquals(1.087, parse("""{"originalValues":{"fxRateVisa":"1.087"}}""", Currency.EUR)!!, 0.0)
    }
}
