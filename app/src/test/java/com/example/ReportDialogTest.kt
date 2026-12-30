package com.example

import android.content.Intent
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.example.data.repository.AuthRepository
import com.example.data.repository.DealRepository
import com.example.ui.components.ExportDialog
import com.example.ui.i18n.AppLanguage
import com.example.ui.i18n.LocalAppLanguage
import com.example.ui.screens.DealVaultScreen
import com.example.ui.viewmodel.BigDealViewModel
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], instrumentedPackages = ["com.example.ui.components", "com.example.ui.screens"])
class ReportDialogTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()

    @Test fun vaultShowsSavedMetricsAndOpensDocumentPickerForTheSelectedModel() {
        val vm = BigDealViewModel(DealRepository(), AuthRepository())
        vm.selectVaultSubTab(2)
        vm.dealTitle.value = "Бета"
        vm.arpu.value = "777"
        vm.grossMarginPct.value = "80"
        vm.churnRatePct.value = "8"
        vm.cac.value = "333"
        vm.updateLtvCalculations()
        vm.saveCurrentDeal()
        ui.setContent {
            CompositionLocalProvider(LocalAppLanguage provides AppLanguage.RU) {
                ExportDialog(vm)
                DealVaultScreen(vm)
            }
        }
        val screen = ui.onNodeWithTag("deal_vault_screen")
        screen.performScrollToNode(hasTestTag("deal_item_${vm.savedDeals.value.single().id}"))
        ui.onNodeWithTag("vault_account_metrics", useUnmergedTree = true)
            .assertTextContains("LTV 7770.00 USD", substring = true)
            .assertTextContains("CAC 333.00 USD", substring = true)
            .assertTextContains("23.33×", substring = true)
        for (button in listOf("btn_export_pdf", "btn_export_registry_csv", "btn_export_deal_csv")) {
            screen.performScrollToNode(hasTestTag(button))
            ui.onNodeWithTag(button).performScrollTo().performClick()
            ui.onNodeWithTag("report_share").assertIsDisplayed()
            ui.onNodeWithTag("report_save").assertIsDisplayed()
            if (button != "btn_export_deal_csv") ui.onNodeWithText("Отмена").performClick()
        }
        ui.onNodeWithTag("report_save").performClick()
        ui.waitForIdle()
        val intent = shadowOf(ui.activity).nextStartedActivityForResult.intent
        assertEquals(Intent.ACTION_CREATE_DOCUMENT, intent.action)
        assertEquals("text/csv", intent.type)
        assertTrue(intent.getStringExtra(Intent.EXTRA_TITLE)!!.contains("Бета"))
    }
}
