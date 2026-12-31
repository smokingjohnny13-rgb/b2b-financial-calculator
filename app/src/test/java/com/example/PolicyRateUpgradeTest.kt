package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.repository.PolicyRateSeries
import com.example.data.repository.PolicyRatesRepository
import com.example.data.repository.PreferencesPolicyRateCache
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PolicyRateUpgradeTest {
    @Test
    fun previouslyCachedBisObservationSurvivesOfflineThenBecomesAnNbpDecision() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val preferences = context.getSharedPreferences("policy_rates", Context.MODE_PRIVATE)
        val old = "3.75|3.75|2026-12-07|1796688000000"
        preferences.edit().putString("PLN", old).commit()
        val series = PolicyRateSeries.PLN
        val cache = PreferencesPolicyRateCache(context)
        assertTrue(cache.read(series)!!.legacyBis)
        val clock = Clock.fixed(Instant.parse("2026-12-08T10:00:00Z"), ZoneOffset.UTC)
        val repo = PolicyRatesRepository(cache, { _, _ ->
            """<stopy_procentowe><tabela><pozycja id="ref" oprocentowanie="3,75"
                obowiazuje_od="2026-03-05"/></tabela></stopy_procentowe>"""
        }, clock)
        val updated = repo.refresh(series)
        assertNotNull(updated)
        assertEquals(false, updated?.legacyBis)
        assertEquals("2026-03-05", updated?.observation?.sourceDate.toString())
        assertEquals(updated, PolicyRatesRepository(context).cached(series))
    }
}
