package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.repository.*
import com.example.domain.calculator.*
import com.example.util.OfflineMode
import com.google.firebase.FirebaseApp
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class OfflineSessionTest {
    @Test fun strictStartupSkipsFirebaseAndOnlineRates() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertTrue(OfflineMode.nextLaunch(context, true, "one"))
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        try {
            assertTrue(OfflineMode.strict)
            assertEquals("one", OfflineMode.offlineOwner)
            assertTrue(FirebaseApp.getApps(context).isEmpty())
            var calls = 0
            runBlocking {
                val result = LiveFxRatesService { calls++; null }.fetchRatesForCountry(FxCountryRegion.BY)
                assertTrue(result.points.isEmpty())
                assertNull(PolicyRatesRepository(context).refresh(PolicyRateSeries.entries.first()))
            }
            assertEquals(0, calls)
        } finally {
            controller.pause().stop().destroy()
            OfflineMode.nextLaunch(context, false, "")
            OfflineMode.load(context)
        }
    }

    @Test fun localBooksSurviveReopenAndAreIsolatedByOwner() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val quote = Quote.parse(listOf("100","70","1000","0","0","0","0","0"), false)!!
        val b = NegotiationBook("A", "B", "BYN", 20.toBigDecimal(),
            listOf(NegotiationRound(quote, RoundState.OPENING, "", "")))
        assertTrue(BookStore(context, "one").save(b))
        assertEquals(b, BookStore(context, "one").books().single())
        assertTrue(BookStore(context, "two").books().isEmpty())
        assertTrue(BookStore(context, "one").delete(b))
        assertTrue(BookStore(context, "one").books().isEmpty())
    }
}
