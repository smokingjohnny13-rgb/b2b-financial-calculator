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
                nbp, 3.75, 3.75, "2026-03-05"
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

    private val nbp = "\uFEFF" + """
        <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
        <stopy_procentowe data_publikacji="2026-03-05"><tabela id="stoproc">
          <pozycja id="lom" oprocentowanie="4,25" obowiazuje_od="2026-03-05" />
          <pozycja
              id="ref" nazwa="Stopa referencyjna"
              oprocentowanie="3,75"
              obowiazuje_od="2026-03-05" />
        </tabela></stopy_procentowe>
    """.trimIndent()

    @Test
    fun rejectsMissingDuplicateInvalidAndFutureReferenceRates() {
        for (invalid in listOf(
            nbp.replace("ref\"", "other\""), nbp.replace("lom", "ref"),
            nbp.replace("3,75", "NaN"), nbp.replace("3,75", "4.5e1"),
            nbp.replace("2026-03-05", "2026-02-29"), nbp.replace("2026-03-05", "2026-12-09"),
            nbp.replace("<stopy_procentowe ", "<!DOCTYPE stopy_procentowe><stopy_procentowe "),
            "<html>Unavailable</html>"
        )) assertNull(PolicyRateParser.parse(PolicyRateSeries.PLN, invalid, today))
    }

    @Test
    fun nbpReplacesDailyBisButNotAnEarlierNbpDecision() = runTest {
        val series = PolicyRateSeries.PLN
        val cache = MemoryRateCache()
        val legacy = PolicyRateSnapshot(PolicyRateObservation(4.0, 4.0, today), checkedAt, legacyBis = true)
        cache.write(series, legacy)
        var xml: String? = null
        val repository = PolicyRatesRepository(cache, { address, _ ->
            assertEquals("https://static.nbp.pl/dane/stopy/stopy_procentowe.xml", address)
            xml
        }, Clock.fixed(checkedAt, ZoneOffset.UTC))
        assertNull(repository.refresh(series))
        assertEquals(legacy, repository.cached(series))
        xml = nbp
        val current = PolicyRateSnapshot(PolicyRateObservation(3.75, 3.75, LocalDate.parse("2026-03-05")), checkedAt)
        assertEquals(current, repository.refresh(series))
        xml = nbp.replace("2026-03-05", "2026-03-04")
        assertNull(repository.refresh(series))
        assertEquals(current, repository.cached(series))
    }

    private val kz = PolicyRateSeries.KZT
    private val index = kz.requestUrl
    private val kzHeader = header("Дата установления базовой ставки", "Размер<br>базовой ставки, %", "Коридор")
    private val kzTabs = """
        <a class="tab-nav__link is-active" href="${index.removePrefix("https://nationalbank.kz")}/rubrics/2683">2027</a>
        <a class="tab-nav__link"
          href="${index.removePrefix("https://nationalbank.kz")}/rubrics/2365">2026</a>
    """
    private val upcoming = kzTabs + table(kzHeader, row("22.01.2027*", "", ""), row("12.03.2027*", "", ""))
    private val published = table(kzHeader, row("07.12.2026", "15,75", "14,75-16,75"))

    @Test
    fun nbkFollowsCorrectYearInDecemberAndBeforeFirstJanuaryDecision() = runTest {
        for (time in listOf("2026-12-08T12:00:00Z", "2026-12-31T21:00:00Z", "2027-01-21T10:00:00Z")) {
            val requests = mutableListOf<String>()
            val repo = PolicyRatesRepository(MemoryRateCache(), { url, _ ->
                requests.add(url)
                if (url == index) upcoming else published
            }, Clock.fixed(Instant.parse(time), ZoneOffset.UTC))
            val rate = repo.refresh(kz)
            assertEquals(listOf(index, "$index/rubrics/2365"), requests)
            assertEquals(PolicyRateObservation(15.75, 15.75, LocalDate.parse("2026-12-07")), rate?.observation)
            assertEquals("2365", rate?.nbkRubric)
        }
    }

    @Test
    fun nbkStopsAtUnconfirmedDecisionAndUsesNewRateWhenItTakesEffect() = runTest {
        var page = upcoming
        val repo = PolicyRatesRepository(MemoryRateCache(), { url, _ ->
            assertEquals(index, url)
            page
        }, Clock.fixed(Instant.parse("2027-01-25T10:00:00Z"), ZoneOffset.UTC))
        assertNull(repo.refresh(kz))
        page = kzTabs + table(kzHeader, row("25.01.2027", "14,25", "13,25-15,25"))
        assertEquals(14.25, repo.refresh(kz)?.observation?.lowerPct)
    }

    @Test
    fun nbkRejectsForeignLinksStaleRecordsAndBrokenPages() = runTest {
        for (content in listOf(upcoming.replace("href=\"/", "href=\"https://example.org/"),
            published.replace("07.12.2026", "08.06.2026"), "<html>Unavailable</html>")) {
            val repo = PolicyRatesRepository(MemoryRateCache(), { url, _ ->
                assertEquals(index, url)
                content
            }, Clock.fixed(checkedAt, ZoneOffset.UTC))
            assertNull(repo.refresh(kz))
        }
    }

    @Test
    fun reportsLiveSourceAvailabilityInCi() {
        assumeTrue(System.getenv("CHECK_POLICY_RATE_SOURCES") == "1")
        runBlocking {
            PolicyRateSeries.entries.map { series ->
                async {
                    val repo = PolicyRatesRepository(MemoryRateCache(), ::getPolicyRatePage)
                    val rate = repo.refresh(series)?.observation
                    val status = rate?.let { "verified ${it.sourceDate} ${it.lowerPct}..${it.upperPct}" }
                        ?: "no usable current observation"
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
