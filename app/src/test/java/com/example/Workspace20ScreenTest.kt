package com.example

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.example.data.repository.*
import com.example.ui.viewmodel.BigDealViewModel
import com.example.ui.screens.*
import com.example.ui.i18n.*
import org.junit.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[36],instrumentedPackages=["com.example.ui.screens"])
class Workspace20ScreenTest {
    @get:Rule val ui=createComposeRule()
    @Test fun openByNameAndReturnToArchive(){
        val vm=BigDealViewModel(DealRepository(),AuthRepository())
        ui.runOnIdle {
            vm.setLanguage(AppLanguage.RU)
            vm.dealTitle.value="Альфа"
            vm.arpu.value="100"
            vm.grossMarginPct.value="50"
            vm.churnRatePct.value="5"
            vm.cac.value="100"
            vm.updateLtvCalculations()
            vm.storeWorkspace()
            vm.newWorkspace()
        }
        ui.setContent { CompositionLocalProvider(LocalAppLanguage provides AppLanguage.RU) { MaterialTheme { DealWorkspace(vm){} } } }
        ui.onNodeWithText("Альфа").performClick()
        ui.onNodeWithTag("workspace_overview").assertExists()
        ui.onNodeWithTag("workspace_overview").performScrollToNode(hasText("Отток за месяц, %"))
        ui.onNodeWithText("Отток за месяц, %").performScrollTo().performClick()
        ui.onNode(hasSetTextAction()).performTextReplacement("4")
        ui.onNodeWithText("Применить").performClick()
        ui.onNodeWithTag("workspace_action").performClick()
        ui.onNodeWithTag("confirm_save").performScrollTo().performClick()
        ui.runOnIdle { Assert.assertEquals(1250.0,vm.savedDeals.value.single().ltv,0.001) }
        ui.onNodeWithTag("workspace_tab_1").performClick()
        ui.onNodeWithTag("workspace_catalog").assertExists()
        ui.onNodeWithText("Аналитика").performClick()
        ui.onNodeWithTag("workspace_catalog").performScrollToNode(hasText("Себестоимость FOB"))
        ui.onNodeWithText("Себестоимость FOB").performScrollTo().performClick()
        ui.onNodeWithTag("workspace_LANDED_COST").assertExists()
    }
    @Test fun everySummaryRendersInBothLanguages(){
        val vm=BigDealViewModel(DealRepository(),AuthRepository())
        val pos=mutableIntStateOf(0)
        ui.setContent {
            val current=pos.intValue
            CompositionLocalProvider(LocalAppLanguage provides if(current%2==0) AppLanguage.RU else AppLanguage.EN) {
                MaterialTheme { Summary(vm,AppModule.entries[current/2],vm.form()) {} }
            }
        }
        for(k in 0 until AppModule.entries.size*2) {
            ui.runOnIdle{pos.intValue=k}
            ui.waitForIdle()
        }
    }
}
