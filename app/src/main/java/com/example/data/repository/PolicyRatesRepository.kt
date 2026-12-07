package com.example.data.repository

import android.content.Context
import java.net.URL
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.TimeUnit
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

enum class PolicyRateSeries(
    val currency: String,
    val nameEn: String,
    val nameRu: String,
    val sourceName: String,
    val sourceUrl: String,
    val hasEffectiveDate: Boolean = false,
    internal val requestUrl: String = sourceUrl,
    internal val accept: String = "text/html"
) {
    BYN("BYN", "NBRB refinancing rate", "Ставка рефинансирования НБРБ", "nalog.gov.by",
        "https://nalog.gov.by/reference/penalty_rate/"),
    RUB("RUB", "Bank of Russia key rate", "Ключевая ставка Банка России", "cbr.ru",
        "https://www.cbr.ru/hd_base/KeyRate/"),
    KZT("KZT", "National Bank of Kazakhstan base rate", "Базовая ставка Нацбанка Казахстана", "nationalbank.kz",
        "https://nationalbank.kz/ru/news/grafik-prinyatiya-resheniy-po-bazovoy-stavke", hasEffectiveDate = true),
    EUR("EUR", "ECB main refinancing rate", "Ставка основных операций рефинансирования ЕЦБ", "ecb.europa.eu",
        "https://www.ecb.europa.eu/stats/policy_and_exchange_rates/key_ecb_interest_rates/html/index.en.html",
        hasEffectiveDate = true),
    PLN("PLN", "NBP reference rate", "Референсная ставка НБП", "data.bis.org · NBP",
        "https://data.bis.org/topics/CBPOL/BIS%2CWS_CBPOL%2C1.0/D.PL",
        requestUrl = "https://stats.bis.org/api/v1/data/BIS,WS_CBPOL,1.0/D.PL?lastNObservations=14",
        accept = "application/vnd.sdmx.data+csv;version=1.0.0"),
    USD("USD", "Fed funds target range", "Целевой диапазон ставки ФРС", "fred.stlouisfed.org",
        "https://www.federalreserve.gov/monetarypolicy/openmarket.htm",
        requestUrl = "https://fred.stlouisfed.org/graph/fredgraph.csv?id=DFEDTARL,DFEDTARU", accept = "text/csv"),
    AED("AED", "CBUAE overnight deposit base rate", "Базовая ставка ЦБ ОАЭ (ODF)", "centralbank.ae",
        "https://centralbank.ae/umbraco/surface/interestrate/GetKeyInterestRate"),
    TRY("TRY", "CBRT one-week repo rate", "Ставка недельного репо ЦБ Турции", "tcmb.gov.tr",
        "https://www.tcmb.gov.tr/wps/wcm/connect/en/tcmb%2Ben/main%2Bmenu/core%2Bfunctions/monetary%2Bpolicy/central%2Bbank%2Binterest%2Brates/1%2Bweek%2Brepo",
        hasEffectiveDate = true);

    companion object {
        fun forCurrency(code: String): PolicyRateSeries? = entries.firstOrNull { it.currency == code }
    }
}

data class PolicyRateObservation(
    val lowerPct: Double,
    val upperPct: Double,
    val sourceDate: LocalDate
) {
    init {
        require(lowerPct in -10.0..1000.0 && upperPct in lowerPct..1000.0)
    }
}

data class PolicyRateSnapshot(val observation: PolicyRateObservation, val checkedAt: Instant)

internal interface PolicyRateCache {
    fun read(series: PolicyRateSeries): PolicyRateSnapshot?
    fun write(series: PolicyRateSeries, snapshot: PolicyRateSnapshot)
}

class PolicyRatesRepository internal constructor(
    private val cache: PolicyRateCache,
    private val fetch: suspend (String, String) -> String?,
    private val clock: Clock = Clock.systemUTC()
) {
    constructor(context: Context) : this(PreferencesPolicyRateCache(context), ::getPolicyRatePage)

    fun cached(series: PolicyRateSeries): PolicyRateSnapshot? = cache.read(series)

    suspend fun refresh(series: PolicyRateSeries): PolicyRateSnapshot? {
        val today = LocalDate.now(clock.withZone(ZoneId.of("UTC")))
        val payload = fetch(series.requestUrl, series.accept) ?: return null
        val observation = PolicyRateParser.parse(series, payload, today) ?: return null
        val cachedDate = cached(series)?.observation?.sourceDate
        if (cachedDate != null && observation.sourceDate < cachedDate) return null
        val snapshot = PolicyRateSnapshot(observation, clock.instant())
        cache.write(series, snapshot)
        return snapshot
    }
}

private class PreferencesPolicyRateCache(context: Context) : PolicyRateCache {
    private val preferences = context.applicationContext.getSharedPreferences("policy_rates", Context.MODE_PRIVATE)

    override fun read(series: PolicyRateSeries): PolicyRateSnapshot? = runCatching {
        val fields = preferences.getString(series.currency, null)?.split('|') ?: return null
        val (lower, upper, sourceDate, checkedAt) = fields
        PolicyRateSnapshot(
            PolicyRateObservation(lower.toDouble(), upper.toDouble(), LocalDate.parse(sourceDate)),
            Instant.ofEpochMilli(checkedAt.toLong())
        )
    }.getOrNull()

    override fun write(series: PolicyRateSeries, snapshot: PolicyRateSnapshot) {
        val rate = snapshot.observation
        val value = listOf(rate.lowerPct, rate.upperPct, rate.sourceDate, snapshot.checkedAt.toEpochMilli())
        preferences.edit().putString(series.currency, value.joinToString("|")).apply()
    }
}

internal object PolicyRateParser {
    private val htmlOptions = setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    private val tablePattern = Regex("<table\\b[^>]*>.*?</table\\s*>", htmlOptions)
    private val rowPattern = Regex("<tr\\b[^>]*>(.*?)</tr\\s*>", htmlOptions)
    private val cellPattern = Regex("<t[dh]\\b[^>]*>(.*?)</t[dh]\\s*>", htmlOptions)
    private val markupPattern = Regex("<[^>]+>")
    private val footnotePattern = Regex("<sup\\b[^>]*>.*?</sup\\s*>", htmlOptions)
    private val whitespace = Regex("\\s+")
    private val dottedDate = DateTimeFormatter.ofPattern("dd.MM.uuuu").withResolverStyle(java.time.format.ResolverStyle.STRICT)
    private val englishDate = DateTimeFormatter.ofPattern("d MMM uuuu", Locale.US)
    private val ecbDay = Regex("(\\d{1,2})\\s+([A-Za-z]{3})[A-Za-z]*\\.?")
    private val uaeDate = Regex("(\\d{1,2}\\s+[\\p{L}]+\\s+\\d{4})")
    private val uaeRate = Regex("""\bBase Rate\s*(?:\(\s*%\s*\))?\s*[:–-]?\s*([0-9]+(?:[.,][0-9]+)?)\s*%""", RegexOption.IGNORE_CASE)

    private val uaeNamedValue = Regex(
        """["']?baseRate["']?\s*:\s*["']?([0-9]+(?:[.,][0-9]+)?)(?=\s|["'},;]|$)""",
        RegexOption.IGNORE_CASE
    )

    fun parse(series: PolicyRateSeries, body: String, today: LocalDate): PolicyRateObservation? {
        val candidates = when (series) {
            PolicyRateSeries.BYN -> localTable(body, "размер ставки рефинансирования", dateColumn = 0, rateColumn = 1)
            PolicyRateSeries.RUB -> localTable(body, "ставка", dateColumn = 0, rateColumn = 1, columnCount = 2)
            PolicyRateSeries.KZT -> localTable(body, "размер ставки", dateColumn = 0, rateColumn = 1)
            PolicyRateSeries.EUR -> ecbTable(body)
            PolicyRateSeries.PLN -> csv(body, "TIME_PERIOD", "OBS_VALUE")
            PolicyRateSeries.USD -> csv(body, "observation_date", "DFEDTARL", "DFEDTARU")
            PolicyRateSeries.AED -> uaeWidget(body)
            PolicyRateSeries.TRY -> localTable(body, "interest rate", dateColumn = 0, rateColumn = 2)
        }
        // Daily series may skip weekends and holidays. Reject long gaps as well as future observations.
        val cutoff = if (series in dailySeries) today.minusDays(14) else null
        return candidates.filter { it.sourceDate <= today && (cutoff == null || it.sourceDate >= cutoff) }
            .maxByOrNull { it.sourceDate }
    }

    private fun localTable(
        body: String, heading: String, dateColumn: Int, rateColumn: Int, columnCount: Int? = null
    ) = tables(body, heading).mapNotNull { row ->
        if (columnCount != null && row.size != columnCount) return@mapNotNull null
        observation(parseDate(row.getOrNull(dateColumn), dottedDate), row.getOrNull(rateColumn))
    }

    private fun ecbTable(body: String): Sequence<PolicyRateObservation> = sequence {
        var year: Int? = null
        for (row in tables(body, "main refinancing operations")) {
            year = row.getOrNull(0)?.toIntOrNull() ?: year
            val day = ecbDay.matchEntire(row.getOrNull(1).orEmpty()) ?: continue
            val date = parseDate("${day.groupValues[1]} ${day.groupValues[2]} $year", englishDate)
            observation(date, row.getOrNull(3))?.let { yield(it) }
        }
    }

    private fun csv(
        body: String, dateHeader: String, lowerHeader: String, upperHeader: String = lowerHeader
    ): Sequence<PolicyRateObservation> {
        val lines = body.lineSequence().filter { it.isNotBlank() }.iterator()
        if (!lines.hasNext()) return emptySequence()
        val headers = csvCells(lines.next()).map { it.substringBefore(':').trim() }
        val dateIndex = headers.indexOf(dateHeader)
        val lowerIndex = headers.indexOf(lowerHeader)
        val upperIndex = headers.indexOf(upperHeader)
        if (minOf(dateIndex, lowerIndex, upperIndex) < 0) return emptySequence()
        return lines.asSequence().mapNotNull { line ->
            val cells = csvCells(line)
            observation(
                parseDate(cells.getOrNull(dateIndex), DateTimeFormatter.ISO_LOCAL_DATE),
                cells.getOrNull(lowerIndex),
                cells.getOrNull(upperIndex)
            )
        }
    }

    private fun uaeWidget(body: String): Sequence<PolicyRateObservation> {
        val info = plainText(body)
        val dateText = uaeDate.find(info)?.value
        val date = parseDate(dateText, DateTimeFormatter.ofPattern("d MMMM uuuu", Locale.ENGLISH))
            ?: parseDate(dateText, DateTimeFormatter.ofPattern("d MMMM uuuu", Locale.forLanguageTag("ar-AE")))
        val value = uaeRate.find(info)?.groupValues?.get(1) ?: uaeNamedValue.find(body)?.groupValues?.get(1)
        return listOfNotNull(observation(date, value)).asSequence()
    }

    private fun tables(body: String, heading: String): Sequence<List<String>> =
        tablePattern.findAll(body).filter { plainText(it.value).contains(heading, ignoreCase = true) }
            .flatMap { table -> rowPattern.findAll(table.value) }
            .map { row -> cellPattern.findAll(row.groupValues[1]).map { plainText(it.groupValues[1]) }.toList() }

    // SDMX and FRED use quoted fields. Repeated quotes escape a literal quote.
    private val csvSeparator = Regex(""",(?=(?:[^"]*"[^"]*")*[^"]*$)""")

    private fun csvCells(line: String): List<String> =
        line.split(csvSeparator).map { it.trim().trimStart('\uFEFF').removeSurrounding("\"").replace("\"\"", "\"") }

    private fun plainText(text: String): String = text.replace(footnotePattern, "")
        .replace(markupPattern, " ").replace("&nbsp;", " ").replace("&#160;", " ")
        .replace('\u00A0', ' ').replace(whitespace, " ").trim()

    private fun parseDate(value: String?, format: DateTimeFormatter): LocalDate? =
        value?.let { runCatching { LocalDate.parse(it.trim(), format) }.getOrNull() }

    private fun observation(date: LocalDate?, lower: String?, upper: String? = lower): PolicyRateObservation? {
        val low = percent(lower) ?: return null
        val high = percent(upper) ?: return null
        if (date == null || high < low) return null
        return PolicyRateObservation(low, high, date)
    }

    private fun percent(text: String?): Double? = text?.removeSuffix("%")?.trim()
        ?.replace('−', '-')?.replace(',', '.')?.toDoubleOrNull()?.takeIf { it in -10.0..1000.0 }

    private val dailySeries = setOf(PolicyRateSeries.RUB, PolicyRateSeries.PLN, PolicyRateSeries.USD, PolicyRateSeries.AED)
}

internal suspend fun getPolicyRatePage(address: String, accept: String): String? = withContext(Dispatchers.IO) {
    var connection: HttpsURLConnection? = null
    try {
        connection = (URL(address).openConnection() as HttpsURLConnection).apply {
            connectTimeout = TimeUnit.SECONDS.toMillis(7).toInt()
            readTimeout = TimeUnit.SECONDS.toMillis(7).toInt()
            useCaches = false
            setRequestProperty("Accept", accept)
            setRequestProperty("User-Agent", "NotaBigDeal Policy Rates (Android)")
        }
        if (connection.responseCode !in 200..299) return@withContext null
        connection.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
            val buffer = CharArray(8192)
            val output = StringBuilder()
            while (true) {
                val count = reader.read(buffer)
                if (count < 0) break
                if (output.length + count > 2_000_000) return@withContext null
                output.append(buffer, 0, count)
            }
            output.toString()
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: java.io.IOException) {
        null
    } finally {
        connection?.disconnect()
    }
}
