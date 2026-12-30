package com.example

import com.example.data.repository.*
import com.example.service.*
import com.example.ui.viewmodel.*
import com.example.ui.screens.*
import com.example.ui.screens.AppModule.*
import kotlinx.coroutines.*
import kotlinx.coroutines.test.*
import org.junit.*
import org.junit.Assert.*

@OptIn(ExperimentalCoroutinesApi::class)
class Workspace20Test {
    @Before fun init() = Dispatchers.setMain(UnconfinedTestDispatcher())
    @After fun finish() = Dispatchers.resetMain()
    private val repo = DealRepository()
    private val storage = WorkspaceDraftStorage()
    private fun vm() = BigDealViewModel(repo, AuthRepository(),draftStorage=storage)
    private fun BigDealViewModel.alpha(){
        dealTitle.value="Альфа"
        arpu.value="100"
        grossMarginPct.value="50"
        churnRatePct.value="5"
        cac.value="100"
        updateLtvCalculations()
    }

    @Test fun updateCopyAndReturn(){
        val v=vm()
        with(v){
            alpha()
            storeWorkspace()
            val id=savedDeals.value.single().id
            assertEquals(id,session.openId.value)
            churnRatePct.value="4"
            updateLtvCalculations()
            storeWorkspace()
            assertEquals(1250.0,savedDeals.value.single().ltv,0.001)
            assertEquals(id,savedDeals.value.single().id)
            dealTitle.value="Бета"
            arpu.value="777"
            grossMarginPct.value="80"
            churnRatePct.value="8"
            cac.value="333"
            updateLtvCalculations()
            storeWorkspace(copy=true)
            assertEquals(2,savedDeals.value.size)
            assertNotEquals(id,session.openId.value)
            assertEquals(7770.0,savedDeals.value.single {it.title=="Бета"}.ltv,0.001)
            val fresh=vm()
            assertEquals(session.openId.value,fresh.session.openId.value)
            fresh.loadDeal(savedDeals.value.single{it.id==id})
            assertEquals("4",fresh.churnRatePct.value)
            assertEquals(1250.0,fresh.captureReport().account!!.ltv!!,0.001)
            fresh.newWorkspace()
            assertNull(fresh.session.openId.value)
            assertEquals("",fresh.cac.value)
        }
    }

    @Test fun loanTwoPhasesAndLastPayment() = with(vm()){
        dealTitle.value="Маяк"
        principalAmount.value="1000"
        tenureMonths.value="6"
        annualInterestRate.value="24"
        isGracePeriodEnabled.value=true
        graceInterestRate.value="12"
        postGraceInterestRate.value="24"
        graceTenureMonths.value="2"
        customGraceMonthlyPayment.value="100"
        customMonthlyPayment.value="300"
        updateFinancing()
        storeWorkspace()
        val d=savedDeals.value.single()
        newWorkspace()
        loadDeal(d)
        val rows=amortization.value.schedule
        assertEquals(listOf(100.0,100.0,300.0,300.0,251.11),rows.map{it.payment})
        assertEquals(listOf(12.0,12.0,24.0,24.0,24.0),rows.map{it.rateAppliedPct})
        assertEquals(200.0,rows.filter{it.isGracePeriod}.sumOf{it.payment},0.001)
        assertEquals(851.11,rows.filterNot{it.isGracePeriod}.sumOf{it.payment},0.001)
        assertEquals(1051.11,amortization.value.totalPayments,0.001)
        assertEquals(51.11,amortization.value.totalInterest,0.001)
        assertEquals(rows,captureReport().amortization)
    }

    @Test fun cohortApprovalIsExplicitAndSurvivesReopen() = with(vm()){
        alpha()
        val transfer=moves(SAAS_LTV_FUNNEL).single()
        assertTrue(transfer.enabled)
        assertTrue(session.contextFields.value.isEmpty())
        transfer.apply()
        session.tag("cohort.cohort","100")
        session.tag("cohort.opex","500")
        storeWorkspace()
        val saved=savedDeals.value.single()
        newWorkspace()
        loadDeal(saved)
        val move=moves(COHORT_ROI).single()
        assertTrue(move.enabled)
        assertEquals(5,move.lines.size)
        assertTrue(pnlRevenue.value.isBlank())
        move.apply()
        assertEquals(91927.98,pnlRevenue.value.toDouble(),0.01)
        assertEquals("12",pnlDurationMonths.value)
        assertEquals(10000.0,pnlInvestment.value.toDouble(),0.001)
        session.tag("cohort.churn","110")
        assertTrue(moves(COHORT_ROI).isEmpty())
    }

    @Test fun invalidPercentageCannotOverwrite() = with(vm()){
        alpha()
        storeWorkspace()
        val saved=savedDeals.value.single()
        churnRatePct.value="110"
        updateLtvCalculations()
        assertFalse(moves(SAAS_LTV_FUNNEL).single().enabled)
        storeWorkspace()
        assertEquals(saved,savedDeals.value.single())
    }

    @Test fun inventoryAndMarginRemainSeparateUntilConfirmed()=with(vm()){
        onMarginCostOrPriceChanged("100","150")
        fobPriceInput.value="80"
        updateLandedCostCalculations()
        val x=landedCostResult.value.inventoryCost
        val op=moves(LANDED_COST).first()
        assertTrue(op.enabled)
        assertEquals("100",marginCostInput.value)
        op.apply()
        assertEquals(x,marginState.value.cost,0.01)
        assertEquals(150.0,marginState.value.sellingPrice,0.001)
    }

    @Test fun basketQuoteIsLocalAndReciprocal()=with(vm()){
        dealTitle.value="Валюты"
        creditPrincipal.value="10000"
        creditTenureMonths.value="12"
        val market=currencyRates.value
        val annual=creditCurrencyRates.value
        fxForeignCurrency.value="EUR"
        fxSpotRate.value="1.25"
        val proposal=moves(FX_STRESS_ROIC).single()
        assertTrue(proposal.enabled)
        assertFalse(session.contextFields.value.containsKey("basket.USD.EUR"))
        proposal.apply()
        assertEquals(0.8,multiCreditResult.value.legs.first{it.currencyCode=="EUR"}.spotCrossRate,0.00001)
        assertEquals(annual,creditCurrencyRates.value)
        assertEquals(market,currencyRates.value)
        fxSpotRate.value="2"
        moves(MULTI_CCY_BASKET).single{it.to==FX_STRESS_ROIC}.apply()
        assertEquals("1.25",fxSpotRate.value)
        storeWorkspace()
        val saved=savedDeals.value.single()
        newWorkspace()
        assertFalse(session.contextFields.value.containsKey("basket.USD.EUR"))
        loadDeal(saved)
        assertEquals(0.8,multiCreditResult.value.legs.first{it.currencyCode=="EUR"}.spotCrossRate,0.00001)
    }

    @Test fun paymentDaysAcrossLeapDay()=with(vm()){
        session.negotiation.put(ScenarioField.AS_OF to "2028-02-28")
        termsDealAmount.value="750"
        termsDays.value="2"
        termsCashDiscount.value="3"
        termsAnnualRate.value="12"
        val next=moves(PAYMENT_TERMS).single{it.to==REBATE_TIMING}
        assertTrue(next.enabled)
        next.apply()
        assertEquals("2028-03-01",session.negotiation.values.value[ScenarioField.PAYOUT])
        termsDays.value="365"
        moves(REBATE_TIMING).single().apply()
        assertEquals("2",termsDays.value)
    }
}
