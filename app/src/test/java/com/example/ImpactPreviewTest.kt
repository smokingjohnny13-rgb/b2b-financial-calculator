package com.example

import com.example.data.repository.*
import com.example.data.model.*
import com.example.ui.viewmodel.*
import com.example.ui.screens.*
import kotlinx.coroutines.*
import kotlinx.coroutines.test.*
import org.junit.*
import org.junit.Assert.*

@OptIn(ExperimentalCoroutinesApi::class)
class ImpactPreviewTest {
    @Before fun init() = Dispatchers.setMain(UnconfinedTestDispatcher())
    @After fun finish() = Dispatchers.resetMain()
    private fun vm() = BigDealViewModel(DealRepository(),AuthRepository())
    private val deal = mapOf("margin.cost" to "100","margin.price" to "150")
    private val loan = mapOf("fin.principal" to "1000","fin.tenure" to "6","fin.rate" to "24",
        "fin.graceEnabled" to "true","fin.graceTenure" to "2","fin.graceRate" to "12",
        "fin.postGraceRate" to "24","fin.customGraceMonthly" to "100","fin.customMonthly" to "300")
    @Test fun priceAndLoss() {
        val x=propose(deal,"margin.price","180,00").fields.priceFigures()
        assertEquals(44.44,x[Metric.MARGIN]!!,0.0)
        assertEquals(80.0,x[Metric.PROFIT]!!,0.0)
        assertEquals(-90.0,propose(deal,"margin.price","10").fields.priceFigures()[Metric.PROFIT]!!,0.0)
        assertEquals(50.0,deal.priceFigures()[Metric.PROFIT]!!,0.0)
        assertNull((deal-"margin.cost").priceFigures()[Metric.PROFIT])
    }
    @Test fun targetsAndInvalidInput() {
        for((m,p) in listOf("20" to "125","50" to "200","80" to "500","90" to "1000","99,99" to "1000000"))
            assertEquals(p,propose(deal,TARGET_MARGIN,m).fields["margin.price"])
        assertEquals("150",propose(deal,TARGET_MARKUP,"50").fields["margin.price"])
        for(raw in listOf("100","110","NaN","-1","1.2.3","1e30",""))assertNotNull(propose(deal,TARGET_MARGIN,raw).error)
        assertNotNull(propose(deal-"margin.cost",TARGET_MARKUP,"20").error)
    }
    @Test fun previewIsIsolatedAndCannotOverwriteNewerChanges()=with(vm()) {
        dealTitle.value="A"
        onMarginCostOrPriceChanged("100","150")
        storeWorkspace()
        val base=form()
        val x=propose(base,"margin.price","180")
        assertEquals(base,form())
        assertEquals(150.0,savedDeals.value.single().previewInputs().pricingResult()!!.sellingPrice,0.0)
        assertTrue(applyProposal(base,x))
        assertEquals(80.0,marginState.value.grossProfit,0.0)
        assertFalse(applyProposal(base,propose(base,"margin.cost","10")))
        assertEquals(150.0,savedDeals.value.single().previewInputs().pricingResult()!!.sellingPrice,0.0)
        dealTitle.value="B"
        storeWorkspace(copy=true)
        assertEquals(setOf(150.0,180.0),savedDeals.value.map { it.previewInputs().pricingResult()!!.sellingPrice }.toSet())
    }
    @Test fun twoPhasesPreserveIndependentPaymentsAndReload()=with(vm()) {
        dealTitle.value="Loan"
        financing.loanFields().forEach { (k,f)->f.value=loan[k].orEmpty() }
        isGracePeriodEnabled.value=true
        updateFinancing()
        storeWorkspace()
        val saved=savedDeals.value.single()
        assertEquals(amortization.value.schedule,loanSummary(saved.previewInputs()).schedule)
        val base=form()
        val change=propose(base,"fin.customMonthly","")
        assertEquals(215.12,change.loan!!.schedule[2].payment,0.0)
        assertEquals(1051.11,amortization.value.totalPayments,0.0)
        assertEquals(19.39,amortization.value.interestSaved,0.0)
        assertTrue(applyProposal(base,change))
        assertEquals(change.loan,amortization.value)
        assertEquals("100",customGraceMonthlyPayment.value)
        assertEquals("",customMonthlyPayment.value)
        loadDeal(saved)
        assertEquals(251.11,amortization.value.schedule.last().payment,0.0)
    }
    @Test fun loanLimits() {
        assertEquals(1,propose(loan,"fin.customGraceMonthly","2000").loan!!.schedule.size)
        assertEquals("term",propose(loan,"fin.tenure","601").error)
        assertEquals("term",propose(loan,"fin.graceTenure","7").error)
        assertEquals("down",propose(loan,"fin.downPayment","1000").error)
        assertEquals("rate",propose(loan,"fin.postGraceRate","1001").error)
        assertEquals("false",propose(loan,"fin.graceTenure","0").fields["fin.graceEnabled"])
        val noInterest=mapOf("fin.principal" to "999999999999","fin.rate" to "0")
        assertEquals(0.0,propose(noInterest,"fin.tenure","600").loan!!.totalInterest,0.0)
    }
}
