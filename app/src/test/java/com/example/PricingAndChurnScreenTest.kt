package com.example

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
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
        ui.onNodeWithText("Отток должен быть от 0 до 100%.").assertExists()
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
}
