package com.example

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.example.data.repository.*
import com.example.ui.viewmodel.*
import com.example.ui.screens.*
import com.example.ui.i18n.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[36],qualifiers="w360dp-h760dp-mdpi",instrumentedPackages=["com.example.ui.screens"])
class ModuleImpactScreenTest {
    @get:Rule val ui=createComposeRule()
    private fun incomeVm():BigDealViewModel {
        val vm=BigDealViewModel(DealRepository(),AuthRepository())
        ui.runOnIdle {
            vm.setLanguage(AppLanguage.RU)
            vm.dealTitle.value="Модель"
            val fields=vm.moduleFields()
            mapOf("pnl.rev" to "1000","pnl.cogs" to "600","pnl.opex" to "100",
                "promo.basePrice" to "100","promo.unitCost" to "60","promo.baseVol" to "100","promo.discPct" to "10",
                "land.fob" to "100","land.coeff" to "1.5","ltv.arpu" to "100","ltv.gm" to "50",
                "ltv.cac" to "250","ltv.churn" to "5").forEach { (k,v)->fields.getValue(k).value=v }
            vm.recalculateAll()
            vm.storeWorkspace()
            vm.newWorkspace()
        }
        ui.setContent { CompositionLocalProvider(LocalAppLanguage provides AppLanguage.RU) {
            MaterialTheme { DealWorkspace(vm){} }
        } }
        ui.onNodeWithText("Модель").performClick()
        return vm
    }
    private fun shown(text:String) {
        ui.waitUntil(8000){ ui.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
    }
    private fun fill(value:String) { ui.onNodeWithTag("preview_input").performTextReplacement(value) }
    private fun clickField(key:String) {
        val tag="metric_$key"
        ui.onNodeWithTag("workspace_overview",useUnmergedTree=true).performScrollToNode(hasTestTag(tag))
        ui.onNodeWithTag(tag,useUnmergedTree=true).performScrollTo().assertIsDisplayed().performClick()
    }
    @Test fun cancelImportAndPnlThenApprovePromo() {
        val vm=incomeVm()
        val base=vm.form()
        clickField("land.fob")
        fill("120")
        shown("180,00")
        ui.onNodeWithTag("preview_cancel").performClick()
        assertEquals(base,vm.form())
        clickField("pnl.rev")
        fill("500")
        shown("-200,00")
        ui.onNodeWithTag("preview_cancel").performClick()
        assertEquals(base,vm.form())
        clickField("promo.discPct")
        fill("40")
        shown("Рост объёма не позволит сохранить базовую прибыль.")
        ui.onNodeWithTag("preview_apply").performClick()
        ui.runOnIdle {
            assertEquals("40",vm.promoDiscountPct.value)
            assertEquals("10",vm.savedDeals.value.single().previewInputs()["promo.discPct"])
        }
    }
    @Test fun churnErrorClearsAndZeroRemainsUndefined() {
        val vm=incomeVm()
        val name="Отток за месяц, %"
        ui.onNodeWithTag("workspace_overview").performScrollToNode(hasText(name))
        ui.onNodeWithText(name).performScrollTo().performClick()
        fill("110")
        shown("Введите значение от 0 до 100 %.")
        ui.onNodeWithTag("preview_apply").assertIsNotEnabled()
        fill("0")
        shown("При нулевом оттоке конечная оценка LTV недоступна.")
        ui.onNodeWithTag("preview_apply").assertIsEnabled()
        fill("4")
        shown("1 250,00")
        ui.onNodeWithTag("preview_apply").performClick()
        ui.runOnIdle { assertEquals(1250.0,vm.ltvMetrics.value.ltv!!,0.0) }
    }
    @Test fun englishPreviewIncludesRussianHelp() {
        val vm=BigDealViewModel(DealRepository(),AuthRepository())
        ui.setContent { CompositionLocalProvider(LocalAppLanguage provides AppLanguage.EN) {
            MaterialTheme { PreviewField(vm,"ltv.churn"){} }
        } }
        ui.onNodeWithText("Help / RU").performClick()
        ui.onNodeWithText("LTV рассчитывается",substring=true).assertExists()
        ui.onNodeWithText("LTV uses monthly",substring=true).assertExists()
        fill("110")
        shown("Enter 0–100%.")
        ui.onNodeWithTag("preview_apply").assertIsNotEnabled()
    }
}
