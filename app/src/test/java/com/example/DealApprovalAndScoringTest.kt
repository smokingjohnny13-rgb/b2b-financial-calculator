package com.example

import com.example.data.model.DealApprovalStatus
import com.example.data.model.DealScoringLevel
import com.example.data.model.NegotiationTouchpoint
import com.example.data.repository.ClientNegotiationRepository
import com.example.domain.calculator.DealScoringEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DealApprovalAndScoringTest {

    @Test
    fun `test profitable deal scoring green corridor`() {
        // Healthy enterprise deal: List $100, Unit Cost $50, Volume 1000, 5% on-inv discount, 6% off-inv bonus, 30 days deferral at 18% annual rate
        val result = DealScoringEngine.calculate(
            sellingPrice = 100.0,
            costPrice = 50.0,
            volumeUnits = 1000,
            onInvoiceDiscountPct = 5.0,
            offInvoiceBonusPct = 6.0,
            paymentTermsDays = 30,
            financingAnnualRatePct = 18.0,
            languageRu = true
        )

        // 1. Net-Net: 100 * 0.95 = 95; 95 * 0.94 = 89.30
        assertEquals(89.30, result.netNetPrice, 0.05)

        // 2. Margins: Gross margin = 50%, Net-Net margin = (89.30 - 50) / 89.30 * 100 ~= 44.0%
        assertEquals(50.0, result.grossMarginPct, 0.05)
        assertTrue(result.netNetMarginPct > 40.0)

        // 3. Cost of deferral: Revenue = $89,300 * 18% * 30 / 365 ~= $1,321.15
        assertTrue(result.costOfDeferralAmount > 1200.0 && result.costOfDeferralAmount < 1400.0)
        assertTrue(result.costOfDeferralPct > 1.4 && result.costOfDeferralPct < 1.6)

        // 4. Scoring & Risk: 🟢 Profitable Deal
        assertEquals(DealScoringLevel.PROFITABLE, result.scoringLevel)
        assertTrue(result.riskScore >= 80)
        assertTrue(result.canAutoApprove)
        assertTrue(result.trafficLightSummary.contains("🟢"))
    }

    @Test
    fun `test deal scoring english localization`() {
        val result = DealScoringEngine.calculate(
            sellingPrice = 100.0,
            costPrice = 50.0,
            volumeUnits = 1000,
            onInvoiceDiscountPct = 5.0,
            offInvoiceBonusPct = 6.0,
            paymentTermsDays = 30,
            financingAnnualRatePct = 18.0,
            languageRu = false
        )

        assertTrue(result.trafficLightSummaryEn.contains("Profitable Deal"))
        assertTrue(result.trafficLightSummaryRu.contains("Прибыльная сделка"))
        assertTrue(result.actionableGuidanceEn.contains("Green corridor"))
        assertTrue(result.actionableGuidanceRu.contains("Зеленый коридор"))
        assertTrue(result.trafficLightSummary.contains("Profitable Deal"))
        assertTrue(result.riskVerdict.contains("LOW RISK"))
    }

    @Test
    fun `test borderline deal scoring yellow corridor`() {
        // Borderline deal: List $100, Cost $68, 10% discount, 8% bonus, 60 days deferral
        val result = DealScoringEngine.calculate(
            sellingPrice = 100.0,
            costPrice = 68.0,
            volumeUnits = 1000,
            onInvoiceDiscountPct = 10.0,
            offInvoiceBonusPct = 8.0,
            paymentTermsDays = 60,
            financingAnnualRatePct = 18.0,
            languageRu = true
        )

        // Net-Net: 100 * 0.9 = 90; 90 * 0.92 = 82.80
        assertEquals(82.80, result.netNetPrice, 0.05)

        // Net-Net margin = (82.80 - 75) / 82.80 * 100 ~= 9.4% or borderline
        assertEquals(DealScoringLevel.BORDERLINE, result.scoringLevel)
        assertFalse(result.canAutoApprove)
        assertTrue(result.trafficLightSummary.contains("🟡"))
    }

    @Test
    fun `test margin destroyer deal scoring red corridor`() {
        // Toxic deal: List $100, Cost $85, 12% discount, 14% bonus, 90 days deferral
        // Net-Net: 100 * 0.88 * 0.86 = 75.68 (BELOW cost $85 -> negative margin!)
        val result = DealScoringEngine.calculate(
            sellingPrice = 100.0,
            costPrice = 85.0,
            volumeUnits = 1000,
            onInvoiceDiscountPct = 12.0,
            offInvoiceBonusPct = 14.0,
            paymentTermsDays = 90,
            financingAnnualRatePct = 20.0,
            languageRu = true
        )

        // Net-Net < cost
        assertTrue(result.netNetPrice < result.costPrice)
        assertEquals(DealScoringLevel.MARGIN_DESTROYER, result.scoringLevel)
        assertFalse(result.canAutoApprove)
        assertTrue(result.trafficLightSummary.contains("🔴"))
        assertTrue(result.riskScore < 50)
    }

    @Test
    fun `test client negotiation repository profile structure`() {
        val repo = ClientNegotiationRepository()
        assertTrue(repo.clients.value.isEmpty())

        val seeded = com.example.data.model.ClientNegotiationProfile(
            id = "client-omnitech-01",
            name = "OmniTech Solutions Inc.",
            industry = "Enterprise B2B",
            creditLimit = 500000.0,
            agreedPaymentTermsDays = 30,
            standardOnInvoiceDiscountPct = 5.0,
            maxAllowedDiscountPct = 10.0,
            standardOffInvoiceBonusPct = 6.0,
            annualVolumeRebatePct = 2.5,
            pastDeals = listOf(
                com.example.data.model.SavedDeal(id = "d1", title = "Q1", clientName = "OmniTech", dealValue = 100000.0, marginPct = 32.0),
                com.example.data.model.SavedDeal(id = "d2", title = "Q2", clientName = "OmniTech", dealValue = 120000.0, marginPct = 34.0)
            ),
            negotiationHistory = listOf(
                NegotiationTouchpoint(roundNumber = 1, discountDemandedPct = 5.0, bonusDemandedPct = 6.0, paymentTermsDemandedDays = 30, buyerDemands = "Base", kamCounterOffer = "Agreed", outcomeStatus = "TERMS_LOCKED"),
                NegotiationTouchpoint(roundNumber = 2, discountDemandedPct = 6.0, bonusDemandedPct = 6.0, paymentTermsDemandedDays = 30, buyerDemands = "Extra 1%", kamCounterOffer = "Volume commit", outcomeStatus = "COUNTER_OFFER_PENDING")
            )
        )
        repo.addClient(seeded)

        val omnitech = repo.clients.value.firstOrNull { it.id == "client-omnitech-01" }
        assertNotNull(omnitech)

        // 1. Условия (Terms)
        assertEquals(30, omnitech!!.agreedPaymentTermsDays)
        assertTrue(omnitech.creditLimit > 0.0)

        // 2. Бонусы (Rebates)
        assertEquals(6.0, omnitech.standardOffInvoiceBonusPct, 0.01)
        assertEquals(2.5, omnitech.annualVolumeRebatePct, 0.01)

        // 3. Скидки (Discounts)
        assertEquals(5.0, omnitech.standardOnInvoiceDiscountPct, 0.01)
        assertEquals(10.0, omnitech.maxAllowedDiscountPct, 0.01)

        // 4. Предыдущие сделки (Past deals)
        assertEquals(2, omnitech.pastDeals.size)
        assertEquals(2, omnitech.negotiationHistory.size)

        // Adding a new round
        val newRound = NegotiationTouchpoint(
            roundNumber = 3,
            discountDemandedPct = 7.0,
            bonusDemandedPct = 5.0,
            paymentTermsDemandedDays = 30,
            buyerDemands = "Запрос дополнительной скидки 2% на новинки",
            kamCounterOffer = "Согласовано при условии объема от 2000 шт",
            outcomeStatus = "TERMS_LOCKED"
        )
        repo.addNegotiationTouchpoint("client-omnitech-01", newRound)

        val updatedOmni = repo.clients.value.first { it.id == "client-omnitech-01" }
        assertEquals(3, updatedOmni.negotiationHistory.size)
        assertEquals(3, updatedOmni.negotiationHistory.first().roundNumber)
    }

    @Test
    fun `test client repository add edit delete operations`() {
        val repo = ClientNegotiationRepository()
        val initialCount = repo.clients.value.size

        // 1. Add new client
        val newProfile = com.example.data.model.ClientNegotiationProfile(
            name = "AeroTech Defense Logistics",
            industry = "Aerospace & Government Contracts",
            creditLimit = 1200000.0,
            agreedPaymentTermsDays = 45,
            standardOnInvoiceDiscountPct = 4.0,
            maxAllowedDiscountPct = 8.0,
            standardOffInvoiceBonusPct = 5.0,
            annualVolumeRebatePct = 2.0,
            notes = "Strict government SLA and annual audits"
        )
        repo.addClient(newProfile)
        assertEquals(initialCount + 1, repo.clients.value.size)
        assertEquals("AeroTech Defense Logistics", repo.clients.value.first().name)

        // 2. Update client
        val updated = newProfile.copy(
            agreedPaymentTermsDays = 30,
            creditLimit = 1500000.0,
            notes = "Terms reduced to 30 days"
        )
        repo.updateClient(updated)
        val fetched = repo.clients.value.first { it.id == newProfile.id }
        assertEquals(30, fetched.agreedPaymentTermsDays)
        assertEquals(1500000.0, fetched.creditLimit, 0.01)
        assertEquals("Terms reduced to 30 days", fetched.notes)

        // 3. Delete client
        repo.deleteClient(newProfile.id)
        assertEquals(initialCount, repo.clients.value.size)
        assertTrue(repo.clients.value.none { it.id == newProfile.id })
    }

    @Test
    fun `test scoring and price waterfall clamp out of range percentages`() {
        val scoring = DealScoringEngine.calculate(
            sellingPrice = 100.0,
            costPrice = 50.0,
            volumeUnits = 10,
            onInvoiceDiscountPct = 150.0,
            offInvoiceBonusPct = 120.0,
            paymentTermsDays = 0,
            financingAnnualRatePct = 0.0
        )
        assertEquals(100.0, scoring.onInvoiceDiscountPct, 0.01)
        assertEquals(100.0, scoring.offInvoiceBonusPct, 0.01)
        assertEquals(0.0, scoring.netNetPrice, 0.01)

        val waterfall = com.example.domain.calculator.PriceWaterfallEngine.calculate(
            shelfRspWithVat = 120.0,
            vatRatePct = 20.0,
            retailerMarginPct = 140.0,
            frontDiscountPct = 110.0,
            backBonusPct = 125.0,
            logisticsCostPerUnit = 0.0,
            supplierCogs = 10.0
        )
        assertEquals(100.0, waterfall.retailerMarginPct, 0.01)
        assertEquals(100.0, waterfall.frontDiscountPct, 0.01)
        assertEquals(100.0, waterfall.backBonusPct, 0.01)
        assertEquals(0.0, waterfall.netNetPrice, 0.01)
    }

    @Test
    fun `test client repository attach deal reset and offline cloud noop`() = kotlinx.coroutines.runBlocking {
        val repo = ClientNegotiationRepository()
        val profile = com.example.data.model.ClientNegotiationProfile(
            id = "client-omnitech-01",
            name = "OmniTech Solutions Inc.",
            industry = "Enterprise B2B"
        )
        repo.addClient(profile)

        val deal = com.example.data.model.SavedDeal(
            id = "deal-attach-test",
            title = "Q4 Expansion",
            clientName = "OmniTech Solutions Inc.",
            dealValue = 50000.0,
            marginPct = 35.0
        )
        val updated = repo.attachPastDealToClient("client-omnitech-01", deal)
        assertNotNull(updated)
        assertEquals("deal-attach-test", updated!!.pastDeals.first().id)

        // When firestore == null (JVM / offline), cloud calls succeed safely as no-op
        assertTrue(repo.saveClientToCloud(updated).isSuccess)
        assertTrue(repo.deleteClientFromCloud(updated.id).isSuccess)

        repo.resetToDefaults()
        assertTrue(repo.clients.value.isEmpty())
    }

    @Test
    fun `test modular session financing and pricing controllers`() {
        val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Unconfined)
        val session = com.example.ui.viewmodel.DealSessionState(scope)
        val financing = com.example.ui.viewmodel.FinancingController(session)
        val pricing = com.example.ui.viewmodel.PricingMarginController(session)

        assertEquals("", session.dealTitle.value)
        assertEquals("", financing.principalAmount.value)
        assertEquals(0.0, financing.amortization.value.periodicPayment, 0.001)

        financing.principalAmount.value = "200000"
        financing.tenureMonths.value = "12"
        financing.updateFinancing()
        assertTrue(financing.amortization.value.periodicPayment > 0.0)
        assertTrue(session.convertedDealValue.value > 0.0)

        pricing.fobPriceInput.value = "20000"
        pricing.updateLandedCostCalculations()
        pricing.transferLandedCostToMarginSolver()
        assertTrue(pricing.marginState.value.cost >= 20000.0)
        assertEquals("12.50", session.formatCleanNum(12.5))
    }
}
