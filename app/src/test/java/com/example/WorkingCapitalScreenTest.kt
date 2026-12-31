package com.example

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.example.data.repository.AuthRepository
import com.example.data.repository.DealRepository
import com.example.domain.calculator.TornadoSensitivityEngine
import com.example.ui.components.CashGapTimelineCard
import com.example.ui.components.TornadoSensitivityCard
import com.example.ui.i18n.AppLanguage
import com.example.ui.i18n.LocalAppLanguage
import com.example.ui.viewmodel.BigDealViewModel
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class WorkingCapitalScreenTest {
    init {
        // A previous Robolectric activity can leave writes pending before the rule starts.
        Snapshot.sendApplyNotifications()
    }

    @get:Rule val ui = createComposeRule()

    @Test fun lossAndFactoringQuoteAreVisibleInRussian() {
        val vm = BigDealViewModel(DealRepository(), AuthRepository())
        vm.cashGapRevenue.value = "1000"
        vm.cashGapCogs.value = "600"
        vm.cashGapPrepaidPct.value = "0"
        vm.cashGapSupplierDays.value = "90"
        vm.cashGapCustomerDays.value = "10"
        vm.cashGapInventoryDays.value = "5"
        vm.cashGapFactoringAdvancePct.value = "80"
        vm.cashGapFactoringFeePct.value = "5"
        vm.cashGapFactoringRatePct.value = "0"
        vm.updateCashGapCalculations()
        val sensitivity = TornadoSensitivityEngine.calculate(1000.0, 1200.0, 100.0, 10.0)
        ui.setContent {
            CompositionLocalProvider(LocalAppLanguage provides AppLanguage.RU) {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    TornadoSensitivityCard(sensitivity, "$", {})
                    CashGapTimelineCard(vm)
                }
            }
        }
        fun checkText(part: String) {
            ui.onNodeWithText(part, substring = true).performScrollTo().assertIsDisplayed()
        }
        checkText("Объём +10% → EBITDA -$320")
        ui.onNodeWithTag("tab_factoring_arbitrage").performScrollTo().performClick()
        checkText("NWC: ${vm.formatCurrency(-112.33)}")
        checkText("+5.27%")
        checkText("1052.64")
        ui.runOnIdle {
            vm.cashGapFactoringFeePct.value = "100"
            vm.updateCashGapCalculations()
        }
        checkText("Недостижима")
        ui.onNodeWithText("1052.64", substring = true).assertDoesNotExist()
    }
}
