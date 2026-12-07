package com.example

import com.example.data.repository.PolicyRateCache
import com.example.data.repository.PolicyRateObservation
import com.example.data.repository.PolicyRateParser
import com.example.data.repository.PolicyRateSeries
import com.example.data.repository.PolicyRateSnapshot
import com.example.data.repository.PolicyRatesRepository
import com.example.data.repository.getPolicyRatePage
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assume.assumeTrue
import org.junit.Test

class PolicyRatesRepositoryTest {
    private val today = LocalDate.of(2026, 12, 8)
    private val checkedAt = Instant.parse("2026-12-08T15:00:00Z")

    @Test
    fun readsTheNamedRateFromEverySupportedSeries() {
        val fixtures = mapOf(
            PolicyRateSeries.BYN to Fixture(
                table(
                    header("Дата начала действия ставки пеней", "Размер ставки рефинансирования", "Ставка пеней"),
                    row("01.06.2026", "9,25", "0,0257")
                ), 9.25, 9.25, "2026-06-01"
            ),
            PolicyRateSeries.RUB to Fixture(
                table(header("Дата", "Ставка"), row("07.12.2026", "14,00"), row("04.12.2026", "14,50")),
                14.0, 14.0, "2026-12-07"
            ),
            PolicyRateSeries.KZT to Fixture(
                table(
                    header("Дата установления базовой ставки", "<b>Размер<br>базовой ставки, %</b>", "Коридор базовой ставки, %"),
                    row("27.10.2026", "15,75", "14,75-16,75"),
                    row("07.12.2026", "<strong>15,25</strong>", "14,25-16,25"),
                    row("27.01.2027", "15,00", "14,00-16,00")
                ), 15.25, 15.25, "2026-12-07"
            ),
            PolicyRateSeries.EUR to Fixture(
                table(
                    header("Date (with effect from)", "Deposit facility", "Main refinancing operations"),
                    row("2026", "16 Sep.<sup>5</sup>", "2.50", "2.65", "-", "2.90")
                ), 2.65, 2.65, "2026-09-16"
            ),
            PolicyRateSeries.PLN to Fixture(
                "DATAFLOW,REF_AREA,TIME_PERIOD,OBS_VALUE\n\"BIS,WS_CBPOL,1.0\",PL,2026-12-07,3.75",
                3.75, 3.75, "2026-12-07"
            ),
            PolicyRateSeries.USD to Fixture(
                fedTable("December 7", "3.50-3.75") + fedTable("December 8", "-3.75"),
                3.50, 3.75, "2026-12-07"
            ),
            PolicyRateSeries.AED to Fixture(
                "<p>Last updated: &#x627;&#x644;&#x627;&#x62B;&#x646;&#x64A;&#x646; 07 &#x62F;&#x64A;&#x633;&#x645;&#x628;&#x631; 2026</p>" +
                    "<p>Base Rate <span>3.900</span></p><p>DONIA <span>3.775</span></p>",
                3.90, 3.90, "2026-12-07"
            ),
            PolicyRateSeries.TRY to Fixture(
                table(header("DATE", "Borrowing", "Lending"), row("23.10.2026", "-", "36.00")),
                36.0, 36.0, "2026-10-23"
            )
        )
        assertEquals(PolicyRateSeries.entries.toSet(), fixtures.keys)
        fixtures.forEach { (series, fixture) ->
            assertEquals(
                series.currency,
                PolicyRateObservation(fixture.lower, fixture.upper, LocalDate.parse(fixture.date)),
                PolicyRateParser.parse(series, fixture.body, today)
            )
        }
    }

    @Test
    fun rejectsMissingRangeBoundsReversedRangesStaleDailyDataAndFutureDates() {
        listOf(
            fedTable("December 7", "3.75-"),
            fedTable("December 7", "4.00-3.75"),
            fedTable("December 9", "3.75-4.00"),
            fedTable("December 7", "NaN-4.00")
        ).forEach { record ->
            assertNull(record, PolicyRateParser.parse(PolicyRateSeries.USD, record, today))
        }
        assertNull(PolicyRateParser.parse(PolicyRateSeries.PLN,
            "TIME_PERIOD,OBS_VALUE\n2026-10-25,3.75", today))
        assertNull(PolicyRateParser.parse(PolicyRateSeries.AED,
            "<p>Last updated: 07 December 2026</p><div>Base Rate</div><div>DONIA 3.4%</div>", today))
    }

    @Test
    fun failedChecksKeepTheLastSnapshotAndItsOriginalCheckTime() = runTest {
        val cache = MemoryRateCache()
        var response: String? = fedTable("December 7", "3.50-3.75")
        val repository = PolicyRatesRepository(cache, { _, _ -> response }, Clock.fixed(checkedAt, ZoneOffset.UTC))
        val expected = PolicyRateSnapshot(PolicyRateObservation(3.50, 3.75, today.minusDays(1)), checkedAt)

        assertEquals(expected, repository.refresh(PolicyRateSeries.USD))
        response = fedTable("December 6", "3.50-3.75")
        assertNull(repository.refresh(PolicyRateSeries.USD))
        response = null
        assertNull(repository.refresh(PolicyRateSeries.USD))
        assertEquals(expected, repository.cached(PolicyRateSeries.USD))
        assertNull(repository.cached(PolicyRateSeries.RUB))
    }

    @Test
    fun reportsLiveSourceAvailabilityInCi() {
        assumeTrue(System.getenv("CHECK_POLICY_RATE_SOURCES") == "1")
        runBlocking {
            PolicyRateSeries.entries.map { series ->
                async {
                    val response = getPolicyRatePage(series.requestUrl, series.accept)
                    val rate = response?.let { PolicyRateParser.parse(series, it, LocalDate.now(Clock.systemUTC())) }
                    val status = when {
                        response == null -> "unreachable"
                        rate == null -> "no usable current observation"
                        else -> "verified"
                    }
                    println("Policy source ${series.currency}: $status")
                }
            }.awaitAll()
        }
    }

    private data class Fixture(val body: String, val lower: Double, val upper: Double, val date: String)

    private class MemoryRateCache : PolicyRateCache {
        private val snapshots = mutableMapOf<PolicyRateSeries, PolicyRateSnapshot>()
        override fun read(series: PolicyRateSeries): PolicyRateSnapshot? = snapshots[series]
        override fun write(series: PolicyRateSeries, snapshot: PolicyRateSnapshot) {
            snapshots[series] = snapshot
        }
    }

    private fun fedTable(date: String, rate: String): String =
        "<h4>2026</h4>" + table(header("Date", "Increase", "Decrease", "Level (%)"), row(date, "0", "0", rate))

    private fun header(vararg cells: String): String = htmlRow("th", cells)
    private fun row(vararg cells: String): String = htmlRow("td", cells)
    private fun htmlRow(tag: String, cells: Array<out String>): String =
        cells.joinToString("", prefix = "<tr>", postfix = "</tr>") { "<$tag>$it</$tag>" }
    private fun table(vararg rows: String): String = rows.joinToString("\n", prefix = "<table>", postfix = "</table>")
}
