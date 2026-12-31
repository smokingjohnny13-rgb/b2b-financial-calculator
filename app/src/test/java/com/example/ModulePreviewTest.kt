package com.example

import com.example.data.repository.*
import com.example.ui.screens.*
import com.example.ui.screens.AppModule.*
import com.example.ui.screens.Metric.*
import com.example.ui.viewmodel.*
import kotlinx.coroutines.*
import kotlinx.coroutines.test.*
import org.junit.*
import org.junit.Assert.*

@OptIn(ExperimentalCoroutinesApi::class)
class ModulePreviewTest {
    @Before fun init() = Dispatchers.setMain(UnconfinedTestDispatcher())
    @After fun finish() = Dispatchers.resetMain()
    private fun vm() = BigDealViewModel(DealRepository(),AuthRepository())
    private val source=mapOf(
        "land.fob" to "100","land.coeff" to "1.5","land.logPct" to "10","land.vatPct" to "20",
        "land.dutyPct" to "0","land.brokerPct" to "0","land.recoverablePct" to "0",
        "pnl.rev" to "1000","pnl.cogs" to "600","pnl.opex" to "100","pnl.inv" to "120",
        "pnl.dur" to "12","pnl.fixed" to "2500.1","pnl.unitPrice" to "50","pnl.unitCost" to "25",
        "promo.basePrice" to "100","promo.unitCost" to "60","promo.discPct" to "10",
        "promo.baseVol" to "100","promo.simLift" to "20",
        "ltv.arpu" to "100","ltv.gm" to "50","ltv.churn" to "5","ltv.cac" to "250",
        "fn.leads" to "100","fn.mqls" to "80","fn.sqls" to "60","fn.opps" to "40",
        "fn.won" to "20","fn.avgDeal" to "125"
    )
    private fun BigDealViewModel.initDeal() {
        dealTitle.value="Альфа"
        val bindings=moduleFields()
        source.forEach { (k,v)->bindings.getValue(k).value=v }
        recalculateAll()
        refreshForm()
    }
    private fun BigDealViewModel.edit(k:String,v:String):Figures {
        val base=form()
        val p=propose(base,k,v)
        assertNull(k,p.error)
        val group=k.substringBefore('.')
        val expected=p.fields.figures(group)
        assertEquals(base,form())
        assertTrue(k,applyProposal(base,p))
        assertEquals(k,expected,form().figures(group))
        return expected
    }

    @Test fun eachQuickFieldMatchesTheAppliedController()=with(vm()) {
        initDeal()
        val keys=moduleFields().keys
        assertEquals(source.keys+"land.target",keys)
        for(key in keys) {
            if(key.startsWith("land.")) pricing.setLandedReverseMode(key=="land.target")
            val base=form()
            val value=when(key) {
                "land.coeff" -> "1,364"
                "land.target" -> "250"
                "pnl.dur" -> "16"
                in countFields -> "17"
                else -> "17,25"
            }
            val change=propose(base,key,value)
            assertNull(key,change.error)
            assertEquals(key,base,form())
            assertTrue(key,applyProposal(base,change))
            assertEquals(key,change.fields[key],form()[key])
            when(key.substringBefore('.')) {
                "land" -> assertEquals(key,change.fields.landedPreview(),landedCostResult.value)
                "pnl" -> assertEquals(key,change.fields.pnlPreview(),pnlModel.value)
                "promo" -> assertEquals(key,change.fields.promoPreview(),promoResult.value)
                "ltv" -> assertEquals(key,change.fields.ltvPreview(),ltvMetrics.value)
                "fn" -> {
                    // Stage IDs are generated afresh for each run. Compare all financial fields.
                    val expected=change.fields.funnelPreview()
                    val actual=workingCapital.funnelSummary.value
                    assertEquals(key,expected.copy(stages=expected.stages.map { it.copy(id="") }),
                        actual.copy(stages=actual.stages.map { it.copy(id="") }))
                }
            }
        }
    }
    @Test fun importKeepsCashAndCostSeparate()=with(vm()) {
        initDeal()
        val a=edit("land.recoverablePct","50")
        assertEquals(150.0,a[LANDED]!!,0.0)
        assertEquals(11.0,a[DEDUCTION]!!,0.0)
        assertEquals(139.0,a[INVENTORY]!!,0.0)
        assertEquals(a[INVENTORY],landedCostResult.value.inventoryCost)
        assertEquals("",marginCostInput.value)
        val b=edit("land.logPct","25")
        assertEquals(b[INVENTORY],landedCostResult.value.inventoryCost)
        assertEquals(1.5,b[COEFFICIENT]!!,0.0)
        val c=edit("land.dutyPct","10")
        assertEquals(1.65,c[COEFFICIENT]!!,0.0)
        assertEquals(landedCostResult.value.landedCost,c[LANDED]!!,0.0)
    }
    @Test fun reverseUsesTheCorrectInput()=with(vm()) {
        initDeal()
        pricing.setLandedReverseMode(true)
        assertEquals("source",propose(form(),"land.fob","1").error)
        val x=edit("land.target","151")
        assertEquals(100.66,x[FOB]!!,0.0)
        assertEquals(landedCostResult.value.fobPrice,x[FOB]!!,0.0)
        assertEquals("151",pricing.targetLandedCostInput.value)
    }
    @Test fun pnlNegativeAndBreakEven()=with(vm()) {
        initDeal()
        val base=form().figures("pnl")
        assertEquals(240.0,base[NET]!!,0.0)
        assertEquals(6.0,base[PAYBACK]!!,0.0)
        assertEquals(101.0,base[BE_UNITS]!!,0.0)
        val x=edit("pnl.opex","550,25")
        assertEquals(-150.25,x[NET]!!,0.0)
        assertEquals(x[NET],pnlModel.value.netProfit)
        assertNull(x[PAYBACK])
        assertNull(edit("pnl.unitPrice","25")[BE_UNITS])
        assertEquals(-1170.25,edit("pnl.rev","-20")[NET]!!,0.0)
    }
    @Test fun promoImpossibleIsNotAReportedPercentage()=with(vm()) {
        initDeal()
        val base=form().figures("promo")
        assertEquals(134.0,base[REQUIRED]!!,0.0)
        assertEquals(-400.0,base[PROMO_DELTA]!!,0.0)
        val x=edit("promo.discPct","40")
        assertNull(x[LIFT])
        assertNull(x[REQUIRED])
        val y=edit("promo.discPct","50")
        assertEquals(-1200.0,y[PROMO_PROFIT]!!,0.0)
        assertEquals(y[PROMO_PROFIT],promoResult.value.simulatedProfit)
        assertEquals(-500.0,edit("promo.simLift","-50")[PROMO_PROFIT]!!,0.0)
    }
    @Test fun saasAndFunnel()=with(vm()) {
        initDeal()
        val x=edit("ltv.churn","4")
        assertEquals(1250.0,x[LTV]!!,0.0)
        assertEquals(5.0,x[RATIO]!!,0.0)
        assertEquals(x[LTV],ltvMetrics.value.ltv)
        assertNull(edit("ltv.cac","0")[RATIO])
        assertNull(edit("ltv.churn","0")[LTV])
        assertNull(edit("ltv.churn","")[LIFETIME])
        val y=edit("fn.won","25")
        assertEquals(25.0,y[CONVERSION]!!,0.0)
        assertEquals(3125.0,y[PIPELINE]!!,0.0)
        assertEquals(62.5,y[WON]!!,0.0)
        assertEquals(y[PIPELINE],workingCapital.funnelSummary.value.totalPipelineValue)
    }
    @Test fun badFieldsCannotAlterTheDraft()=with(vm()) {
        initDeal()
        val base=form()
        for((k,v) in listOf("ltv.gm" to "100.01","ltv.churn" to "110","land.recoverablePct" to "101",
            "promo.discPct" to "110","promo.baseVol" to "0","promo.simLift" to "-101","pnl.dur" to "601",
            "land.coeff" to "0.5","fn.leads" to "4.3","fn.won" to "2147483648","pnl.inv" to "-1","pnl.rev" to "NaN")){
            val proposal=propose(base,k,v)
            assertNotNull(k,proposal.error)
            assertFalse(applyProposal(base,proposal))
            assertEquals(base,form())
        }
    }
    @Test fun snapshotsAndCrossModuleTransfers()=with(vm()) {
        initDeal()
        storeWorkspace()
        val saved=savedDeals.value.single()
        for(g in extraGroups)assertEquals(g,form().figures(g),saved.previewInputs().figures(g))
        onMarginCostOrPriceChanged("80","125")
        val transfer=moves(MARGIN_MARKUP).single { it.to==PROMO_BREAKEVEN }
        val before=form()
        val expected=(before+transfer.proposed).figures("promo")
        assertEquals("100",promoBasePrice.value)
        transfer.apply()
        assertEquals("125",promoBasePrice.value)
        assertEquals(expected,form().figures("promo"))
        edit("ltv.churn","4")
        edit("pnl.opex","130")
        assertEquals(1000.0,savedDeals.value.single().previewInputs().figures("ltv")[LTV]!!,0.0)
        loadDeal(saved)
        assertEquals(1000.0,ltvMetrics.value.ltv!!,0.0)
        assertEquals(240.0,pnlModel.value.netProfit,0.0)
    }
}
