package com.example

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.example.data.repository.AuthRepository
import com.example.data.repository.DealRepository
import com.example.ui.components.PaymentTermsCard
import com.example.ui.viewmodel.BigDealViewModel
import com.example.ui.components.MarginVsMarkupCalculator
import com.example.ui.components.RoiPnlModeler
import com.example.ui.i18n.AppLanguage
import com.example.ui.i18n.LocalAppLanguage
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], instrumentedPackages = ["com.example.ui.components"])
class PricingAndChurnScreenTest {
    @get:Rule val ui = createComposeRule()

    @Test fun invalidAndBlankChurnCannotApplyAStaleForecast() {
        var revenue: Double? = null
        ui.setContent {
            CompositionLocalProvider(LocalAppLanguage provides AppLanguage.RU) {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    RoiPnlModeler(initialCac = 100.0, initialCohortSize = 10, initialGrossMarginPct = 50.0,
                        initialLtv = 1000.0, onApplyForecastToPnl = { revenue = it.total12MonthRevenue })
                }
            }
        }
        val apply = ui.onNodeWithTag("btn_apply_forecast_to_pnl")
        val churn = ui.onNodeWithTag("input_modeler_churn")
        apply.assertDoesNotExist()
        churn.performTextReplacement("5")
        apply.assertExists()
        churn.performTextReplacement("110")
        apply.assertDoesNotExist()
        ui.onNodeWithTag("input_modeler_churn_error", useUnmergedTree = true)
            .performScrollTo().assertIsDisplayed().assertTextContains("Отток должен быть от 0 до 100%.")
        churn.performTextReplacement("100")
        ui.onNodeWithTag("input_modeler_churn_error", useUnmergedTree = true).assertDoesNotExist()
        apply.assertExists()
        val margin = ui.onNodeWithTag("input_modeler_margin")
        margin.performTextReplacement("101")
        ui.onNodeWithTag("input_modeler_margin_error", useUnmergedTree = true).assertExists()
        apply.assertDoesNotExist()
        margin.performTextReplacement("50")
        churn.performTextReplacement("0")
        apply.assertDoesNotExist()
        ui.onNodeWithTag("input_modeler_arpu").performTextReplacement("100")
        apply.performScrollTo().performClick()
        ui.runOnIdle { assertEquals(12000.0, revenue) }
        churn.performTextClearance()
        apply.assertDoesNotExist()
    }

    @Test fun manualMarginIsAppliedWithoutSliderLimits() {
        var selected: Double? = null
        ui.setContent {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                MarginVsMarkupCalculator(initialMarginPct = 35.0, sampleBaseCost = 100.0,
                    onStrategySelected = { value, _ -> selected = value })
            }
        }
        val margin = ui.onNodeWithTag("input_desired_margin")
        margin.performTextReplacement("99,99")
        ui.onNodeWithText("1,000,000.00", substring = true).assertExists()
        ui.runOnIdle { assertEquals(99.99, selected) }
        margin.performTextReplacement("100")
        ui.onNodeWithTag("pricing_target_error").assertExists()
        ui.onNodeWithTag("btn_apply_pricing_strategy").assertDoesNotExist()
        ui.runOnIdle { assertEquals(99.99, selected) }
    }

    @Test fun discountTipIsReachableAndSwitchesLanguagesInPlace() {
        val language = mutableStateOf(AppLanguage.RU)
        ui.setContent {
            CompositionLocalProvider(LocalAppLanguage provides language.value) {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    MarginVsMarkupCalculator(initialMarginPct = 30.0, sampleBaseCost = 70.0)
                }
            }
        }
        ui.onNodeWithTag("input_desired_margin_info_btn", useUnmergedTree = true)
            .performScrollTo().performClick()
        val tip = ui.onNodeWithTag("formula_tip_gross_margin")
        tip.performScrollTo().assertIsDisplayed()
            .assertTextContains("15 единиц вместо 10", substring = true)
            .assertTextContains("убыток составит 20", substring = true)
        ui.runOnIdle { language.value = AppLanguage.EN }
        tip.performScrollTo().assertIsDisplayed()
            .assertTextContains("15 units instead of 10", substring = true)
            .assertTextContains("each unit loses 20", substring = true)
        val toggle = ui.onNodeWithTag("toggle_tip_ru")
        toggle.performScrollTo().performClick()
        ui.onNodeWithTag("formula_tip_ru").performScrollTo().assertIsDisplayed()
            .assertTextContains("15 единиц вместо 10", substring = true)
        tip.assertTextContains("15 units instead of 10", substring = true)
        toggle.performScrollTo().performClick()
        ui.onNodeWithTag("formula_tip_ru").assertDoesNotExist()
        ui.onNodeWithTag("btn_close_formula_dialog").performClick()
        tip.assertDoesNotExist()
    }

    @Test fun noInvestmentIsNotPresentedAsAnUnrecoveredCohort() {
        val language = mutableStateOf(AppLanguage.RU)
        ui.setContent {
            CompositionLocalProvider(LocalAppLanguage provides language.value) {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    RoiPnlModeler(initialCohortSize = 10, initialChurn = "10",
                        initialLtv = 1000.0, initialGrossMarginPct = 50.0)
                }
            }
        }
        ui.onNodeWithTag("input_modeler_cac").performTextReplacement("0")
        ui.onNodeWithText("Нет вложений").performScrollTo().assertIsDisplayed()
        ui.onNodeWithText("> 12 мес").assertDoesNotExist()
        ui.runOnIdle { language.value = AppLanguage.EN }
        ui.onNodeWithText("No investment").assertExists()
        ui.onNodeWithText("> 12 mo").assertDoesNotExist()
    }

    @Test fun rateOverflowWarningClearsWhenDiscountIsCorrected() {
        val vm = BigDealViewModel(DealRepository(), AuthRepository())
        vm.termsDays.value = "1"
        vm.termsCashDiscount.value = "99"
        vm.termsDealAmount.value = "1000"
        vm.updatePaymentTermsCalculations()
        ui.setContent {
            CompositionLocalProvider(LocalAppLanguage provides AppLanguage.RU) {
                Column(Modifier.verticalScroll(rememberScrollState())) { PaymentTermsCard(vm) }
            }
        }
        val warning = ui.onNodeWithTag("trade_credit_rate_warning")
        warning.performScrollTo().assertIsDisplayed()
            .assertTextContains("превышает диапазон", substring = true)
            .assertTextContains("3613500", substring = true)
        ui.onNodeWithTag("input_terms_cash_discount").performTextReplacement("2")
        warning.assertDoesNotExist()
    }
}
