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
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[36],instrumentedPackages=["com.example.ui.screens"])
class ImpactScreenTest {
    @get:Rule val ui=createComposeRule()
    private fun start():BigDealViewModel {
        val vm=BigDealViewModel(DealRepository(),AuthRepository())
        ui.runOnIdle {
            vm.setLanguage(AppLanguage.RU)
            vm.dealTitle.value="Альфа"
            vm.onMarginCostOrPriceChanged("100","150")
            vm.storeWorkspace()
            vm.newWorkspace()
        }
        ui.setContent { CompositionLocalProvider(LocalAppLanguage provides AppLanguage.RU) {
            MaterialTheme { DealWorkspace(vm){} }
        } }
        ui.onNodeWithText("Альфа").performClick()
        return vm
    }
    private fun enter(tag:String,value:String) {
        ui.onNodeWithTag("metric_$tag",useUnmergedTree=true).performScrollTo().assertIsDisplayed().performClick()
        ui.onNodeWithTag("preview_input").performTextReplacement(value)
    }
    private fun awaitChange() {
        ui.waitUntil(8000){ ui.onAllNodes(hasTestTag("preview_apply") and isEnabled()).fetchSemanticsNodes().isNotEmpty() }
    }
    @Test fun cancelApplyReviewAndPersist(){
        val vm=start()
        enter("margin.price","180")
        awaitChange()
        ui.onNodeWithText("44,44 %").assertExists()
        ui.onNodeWithTag("preview_cancel").performClick()
        ui.runOnIdle { Assert.assertEquals("150",vm.marginPriceInput.value) }
        enter("margin.price","180")
        awaitChange()
        ui.onNodeWithTag("preview_apply").performClick()
        ui.runOnIdle {
            Assert.assertEquals("180",vm.marginPriceInput.value)
            Assert.assertEquals("150",vm.savedDeals.value.single().previewInputs()["margin.price"])
        }
        ui.onNodeWithTag("workspace_action").performClick()
        ui.waitUntil(8000){ ui.onAllNodesWithTag("impact_table").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("confirm_save").performScrollTo().performClick()
        ui.runOnIdle { Assert.assertEquals("180",vm.savedDeals.value.single().previewInputs()["margin.price"]) }
    }
    @Test fun invalidTargetIsBlocked(){
        val vm=start()
        enter(TARGET_MARGIN,"100")
        ui.waitUntil(8000){ ui.onAllNodesWithText("Маржа должна быть меньше 100 %.").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("preview_apply").assertIsNotEnabled()
        ui.onNodeWithTag("preview_cancel").performClick()
        ui.runOnIdle { Assert.assertEquals("150",vm.marginPriceInput.value) }
    }
    @Test fun creditPreviewAndComparison() {
        val vm=BigDealViewModel(DealRepository(),AuthRepository())
        ui.runOnIdle {
            vm.setLanguage(AppLanguage.RU)
            vm.dealTitle.value="Маяк"
            vm.principalAmount.value="1000"
            vm.tenureMonths.value="6"
            vm.isGracePeriodEnabled.value=true
            vm.graceTenureMonths.value="2"
            vm.graceInterestRate.value="12"
            vm.postGraceInterestRate.value="24"
            vm.customGraceMonthlyPayment.value="100"
            vm.customMonthlyPayment.value="300"
            vm.updateFinancing()
            vm.storeWorkspace()
            vm.newWorkspace()
            vm.dealTitle.value="Другой"
            vm.onMarginCostOrPriceChanged("100","200")
            vm.storeWorkspace()
            vm.newWorkspace()
        }
        ui.setContent { CompositionLocalProvider(LocalAppLanguage provides AppLanguage.RU) {
            MaterialTheme { DealWorkspace(vm){} }
        } }
        ui.onAllNodesWithText("Сравнить")[0].performClick()
        ui.waitUntil(8000){ ui.onAllNodesWithTag("impact_table").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("1 051,11").assertExists()
        ui.onNodeWithText("Отмена").performClick()
        ui.onNodeWithTag("workspace_deals").performScrollToNode(hasText("Маяк"))
        ui.onNodeWithText("Маяк").performClick()
        ui.onNodeWithTag("workspace_overview").performScrollToNode(hasText("Подробности и связи"))
        ui.onNodeWithText("Подробности и связи").performClick()
        ui.onNodeWithTag("workspace_LOAN_AMORT").performScrollToNode(hasTestTag("quick_fin.customMonthly"))
        ui.onNodeWithTag("quick_fin.customMonthly").performScrollTo().performClick()
        ui.onNodeWithText("Вернуть платёж по графику").performClick()
        awaitChange()
        ui.onNodeWithText("215,12").assertExists()
        ui.onNodeWithTag("preview_apply").performClick()
        ui.runOnIdle {
            Assert.assertEquals(215.12,vm.amortization.value.schedule[2].payment,0.0)
            Assert.assertEquals("100",vm.customGraceMonthlyPayment.value)
        }
    }
}
