package com.example

import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import com.example.data.repository.AuthRepository
import com.example.data.repository.DealRepository
import com.example.di.AppContainer
import com.example.domain.calculator.RoiForecastEngine
import com.example.ui.i18n.AppLanguage
import com.example.ui.i18n.LocalAppLanguage
import com.example.ui.screens.AnalyticsPnlScreen
import com.example.ui.viewmodel.BigDealViewModel
import com.example.util.OfflineMode
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], instrumentedPackages = ["com.example.ui.screens"])
class VaultOfflineScreenTest {
    @get:Rule val ui = createComposeRule()

    @Test fun noInvestmentOnBothPnlCardsInBothLanguages() {
        val vm = BigDealViewModel(DealRepository(), AuthRepository())
        vm.applyRoiPnlForecast(RoiForecastEngine.calculate12MonthForecast(10, 0.0, 1000.0, 10.0, 50.0, 0.0))
        val lang = mutableStateOf(AppLanguage.RU)
        ui.setContent {
            CompositionLocalProvider(LocalAppLanguage provides lang.value) {
                AnalyticsPnlScreen(viewModel = vm, singleModuleOnly = true)
            }
        }
        for (language in listOf(AppLanguage.RU, AppLanguage.EN)) {
            ui.runOnIdle { lang.value = language }
            val texts = ui.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text), true)
                .fetchSemanticsNodes().flatMap { node -> node.config[SemanticsProperties.Text].map { it.text } }
            val label = if (language == AppLanguage.RU) "Нет вложений" else "No investment"
            assertEquals(2, texts.count { it == label })
            assertFalse(texts.any { it == "0.0%" || it == "0.0 мес" || it == "0.0 mo" })
        }
    }

    private fun awaitWrite(condition: () -> Boolean) {
        ui.waitUntil(10_000) {
            // Resume the view model after its disk write on Dispatchers.IO.
            ShadowLooper.idleMainLooper()
            condition()
        }
    }

    @Test fun archiveAndDraftSurviveRecreationAndRespectOwner() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val prior = OfflineMode.strict
        val owner = OfflineMode.offlineOwner
        try {
            OfflineMode.nextLaunch(ctx, true, "demo")
            OfflineMode.load(ctx)
            val vm = AppContainer(ctx).createBigDealViewModel()
            for ((name, revenue) in listOf("First" to "200", "Second" to "400")) {
                vm.dealTitle.value = name
                vm.pnlRevenue.value = revenue
                vm.pnlCogs.value = "100"
                vm.pnlDurationMonths.value = "12"
                vm.updatePnlCalculations()
                vm.cashGapRevenue.value = revenue
                vm.updateCashGapCalculations()
                vm.saveCurrentDeal()
                awaitWrite { vm.savedDeals.value.any { it.title == name } }
            }
            vm.saveDraftNow()
            val restored = AppContainer(ctx).createBigDealViewModel()
            assertEquals(setOf("Second", "First"), restored.savedDeals.value.map { it.title }.toSet())
            assertEquals("Second", restored.dealTitle.value)
            assertEquals("400", restored.pnlRevenue.value)
            val first = restored.savedDeals.value.first { it.title == "First" }
            restored.loadDeal(first)
            assertEquals("200", restored.pnlRevenue.value)
            assertEquals("200", restored.cashGapRevenue.value)
            restored.deleteDeal(first.id)
            awaitWrite { restored.savedDeals.value.size == 1 }
            assertEquals("Second", AppContainer(ctx).dealRepository.deals.value.single().title)

            OfflineMode.nextLaunch(ctx, true, "separate")
            OfflineMode.load(ctx)
            val other = AppContainer(ctx).createBigDealViewModel()
            assertTrue(other.savedDeals.value.isEmpty())
            assertTrue(other.pnlRevenue.value.isEmpty())
            assertTrue(other.cashGapRevenue.value.isEmpty())
        } finally {
            OfflineMode.nextLaunch(ctx, prior, owner)
            OfflineMode.load(ctx)
        }
    }
}
