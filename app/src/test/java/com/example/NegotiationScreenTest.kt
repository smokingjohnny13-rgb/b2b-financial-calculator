package com.example

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import com.example.data.repository.*
import com.example.ui.components.NegotiationMemoryCard
import com.example.ui.i18n.*
import com.example.ui.viewmodel.BigDealViewModel
import org.junit.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class NegotiationScreenTest {
    @get:Rule val ui = createComposeRule()

    @Test fun saveAcceptInspectSimulateAndReopen() {
        val vm = BigDealViewModel(DealRepository(), AuthRepository())
        vm.clientName.value = "North"
        vm.dealTitle.value = "Test"
        vm.dealApprovalSellingPrice.value = "100"
        vm.dealApprovalCostPrice.value = "70"
        vm.dealApprovalVolumeUnits.value = "1000"
        ui.setContent {
            CompositionLocalProvider(LocalAppLanguage provides AppLanguage.EN) {
                Column(Modifier.verticalScroll(rememberScrollState())) { NegotiationMemoryCard(vm) }
            }
        }
        fun tap(label: String) {
            ui.waitUntil(10000) { ui.onAllNodesWithText(label).fetchSemanticsNodes().isNotEmpty() }
            ui.onNodeWithText(label).performScrollTo().performClick()
        }
        tap("Start negotiation")
        tap("Copy approval terms")
        tap("Save opening")
        tap("New round")
        ui.onAllNodesWithTag("financial_input")[3].performScrollTo().performTextReplacement("5")
        tap("Round details →")
        ui.onNodeWithText("Unspecified  ▾").performClick()
        ui.onNodeWithText("Buyer requested").performClick()
        ui.onNodeWithText("Save round").performClick()
        tap("Accept")
        ui.onNodeWithText("Confirm").performClick()
        val store = BookStore(ApplicationProvider.getApplicationContext<Context>(), "")
        ui.waitUntil(10000) { store.books().singleOrNull()?.rounds?.size == 3 }
        Assert.assertEquals(-5000, store.books().single().change.intValueExact())
        tap("Mark negotiation complete")
        ui.waitUntil(10000) { store.books().single().closed }
        tap("← All negotiations")
        tap("Negotiation analytics")
        tap("Details")
        ui.onAllNodesWithText("Granted / decided · 1/1", substring = true).assertCountEquals(2)
        tap("By client")
        ui.onNodeWithText("North").assertExists()
        tap("What if")
        tap("Shorten added payment time  ▾")
        ui.onNodeWithText("Cap the total discount").performClick()
        ui.onNodeWithTag("strategy_input").performTextReplacement("3")
        ui.onNodeWithText("Changed deals · 1/1").assertExists()
        ui.onNodeWithText("North · Test ·", substring = true).performScrollTo().performClick()
        ui.onNodeWithText("Selected from analytics").assertExists()
        Assert.assertEquals(-5000, store.books().single().change.intValueExact())
    }
}
