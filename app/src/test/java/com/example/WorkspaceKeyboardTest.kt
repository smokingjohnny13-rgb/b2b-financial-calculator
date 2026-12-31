package com.example

import android.graphics.Insets
import android.view.View
import android.view.WindowInsets
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.example.data.repository.AuthRepository
import com.example.data.repository.DealRepository
import com.example.ui.i18n.AppLanguage
import com.example.ui.screens.AppModule
import com.example.ui.viewmodel.BigDealViewModel
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Dispatch real window insets through the app root. A module-only test misses double padding. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h760dp-mdpi", instrumentedPackages = ["com.example.ui.screens"])
class WorkspaceKeyboardTest {
    @get:Rule val ui = createComposeRule()
    private lateinit var view: View
    private lateinit var vm: BigDealViewModel
    private val messages = mutableListOf<String>()

    private fun launch() {
        vm = BigDealViewModel(DealRepository(), AuthRepository())
        ui.runOnIdle { vm.setLanguage(AppLanguage.RU) }
        ui.setContent {
            view = LocalView.current
            LaunchedEffect(vm) { vm.userMessage.collect { messages.add(it) } }
            MaterialTheme { BigDealAppRoot(vm, remember { SnackbarHostState() }) }
        }
    }

    private fun keyboard(height: Int) {
        ui.runOnIdle {
            val type = WindowInsets.Type.ime()
            val insets = WindowInsets.Builder().setInsets(type, Insets.of(0, 0, 0, height))
                .setVisible(type, height > 0).build()
            view.rootView.dispatchApplyWindowInsets(insets)
        }
        ui.waitForIdle()
    }

    private fun marginEditor() {
        launch()
        ui.onNodeWithTag("workspace_tab_1").performClick()
        ui.onNodeWithText(AppModule.MARGIN_MARKUP.titleRu).performClick()
        ui.onNodeWithText("Изменить").performClick()
    }

    @Test fun previewKeepsInputAndButtonsAboveKeyboard() {
        launch()
        ui.runOnIdle {
            vm.dealTitle.value="Тест"
            vm.onMarginCostOrPriceChanged("100","150")
            vm.storeWorkspace()
            vm.newWorkspace()
        }
        ui.onNodeWithText("Тест").performClick()
        ui.onNodeWithTag("metric_margin.price",useUnmergedTree=true).performClick()
        val field=ui.onNodeWithTag("preview_input")
        val apply=ui.onNodeWithTag("preview_apply")
        val cancel=ui.onNodeWithTag("preview_cancel")
        val normalBottom=apply.fetchSemanticsNode().boundsInRoot.bottom
        keyboard(330)
        field.assertIsFocused().assertIsDisplayed().performTextReplacement("180")
        apply.assertIsDisplayed()
        cancel.assertIsDisplayed()
        val bounds=apply.fetchSemanticsNode().boundsInRoot
        assertTrue(bounds.bottom<=normalBottom-329f)
        assertTrue(field.fetchSemanticsNode().boundsInRoot.bottom<bounds.top)
        cancel.performClick()
        keyboard(0)
        ui.runOnIdle { assertEquals("150",vm.marginPriceInput.value) }
    }

    @Test fun allEditorsReserveOnlyOneKeyboardHeight() {
        launch()
        for (module in AppModule.entries) {
            ui.onNodeWithTag("workspace_tab_1").performClick()
            ui.onNode(hasSetTextAction()).performTextReplacement(module.titleRu)
            val row = hasText(module.titleRu) and hasClickAction() and !hasSetTextAction()
            ui.onNodeWithTag("workspace_catalog").performScrollToNode(row)
            ui.onNode(row).performClick()
            ui.onNodeWithText("Изменить").performClick()
            val button = ui.onNodeWithTag("workspace_action")
            val full = button.fetchSemanticsNode().boundsInRoot.top
            keyboard(330)
            assertEquals(module.name, full - 330f, button.fetchSemanticsNode().boundsInRoot.top, 1f)
            keyboard(0)
            assertEquals(module.name, full, button.fetchSemanticsNode().boundsInRoot.top, 1f)
            ui.onNodeWithText("Готово").performClick()
        }
    }

    @Test fun costStaysVisibleAndReturnsToItsOriginalPosition() {
        marginEditor()
        val field = ui.onNodeWithTag("input_margin_cost")
        field.performScrollTo().performClick()
        val initial = field.fetchSemanticsNode().boundsInRoot
        for (height in listOf(300, 330)) {
            keyboard(height)
            field.assertIsFocused().assertIsDisplayed()
            val bounds = field.fetchSemanticsNode().boundsInRoot
            assertTrue("Cost field clipped: $bounds", bounds.height >= initial.height - 1f)
            assertTrue(bounds.bottom <= ui.onNodeWithTag("workspace_action").fetchSemanticsNode().boundsInRoot.top)
        }
        field.performTextReplacement("20,4")
        keyboard(0)
        assertEquals(initial.top, field.fetchSemanticsNode().boundsInRoot.top, 1f)
        assertEquals("20.4", vm.marginCostInput.value)
    }

    @Test fun silentTargetsAndSharedRawCost() {
        marginEditor()
        val list = ui.onAllNodes(hasScrollToIndexAction())[0]
        fun enter(tag: String, text: String) {
            list.performScrollToNode(hasTestTag(tag))
            ui.onNodeWithTag(tag).performScrollTo().performTextReplacement(text)
            ui.waitForIdle()
        }
        val target = "input_desired_margin"
        val cost = "input_simulator_cost"
        enter(target, "2")
        enter(target, "20")
        assertTrue(vm.marginPriceInput.value.isBlank())
        enter(cost, "20,4567")
        assertEquals("20.4567", vm.marginCostInput.value)
        enter(cost, "")
        assertEquals("", vm.marginCostInput.value)
        enter(cost, "100")
        enter(target, "2")
        enter(target, "20")
        assertEquals("125", vm.marginPriceInput.value)
        assertTrue(messages.toString(), messages.isEmpty())
        ui.onNodeWithTag("btn_apply_pricing_strategy").performScrollTo().performClick()
        ui.waitForIdle()
        assertEquals(1, messages.size)
        assertTrue(messages.single().contains("20%"))
    }
}
