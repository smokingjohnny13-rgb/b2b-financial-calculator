import com.example.domain.calculator.*
import com.example.data.model.*

/** Run against the debug app's classes.jar, pipe stdout to verify.py. */
fun main() {
    fun emit(vararg fields: Any) = println(fields.joinToString("\t"))
    for (i in 1..365) {
        val deferral = GiveGetEngine.calculate(100.0, 70.0, 1000, waccRatePct = 36.5,
            concessionValue = i.toDouble())
        val score = DealScoringEngine.calculate(100.0, 70.0, 1000, paymentTermsDays = i,
            financingAnnualRatePct = 36.5, isPriceAlreadyNpvAdjusted = true, nominalPriceForNpv = 100.0)
        emit("days", i, deferral.volumeFeasible, deferral.newTargetVolumeUnits, score.profitAfterCostOfCapital)
    }
    for (i in 1..1000) {
        val discount = i / 100.0
        val offer = GiveGetEngine.calculate(100.0, 89.99, 3000000,
            concessionType = GiveConcessionType.PRICE_DISCOUNT, concessionValue = discount)
        val promo = PromoBreakEvenEngine.calculate(100.0, 89.99, discount, 3000000)
        emit("discount", discount, offer.minimumListPrice!!, offer.newTargetVolumeUnits, promo.breakEvenRequiredUnits)
    }
    for (frequency in PaymentFrequency.values()) for (months in 1..15) for (grace in 0..months) {
        val loan = AmortizationEngine.calculate(12345.67, 12.0, months, frequency = frequency,
            hasGracePeriod = grace > 0, graceTenureMonths = grace, graceInterestRatePct = 3.0)
        emit("loan", frequency.periodsPerYear, months, grace, loan.schedule.joinToString(";") {
            "${it.payment},${it.principal},${it.interest},${it.remainingBalance}"
        })
    }
    for (c in LandedCostCalculator.COUNTRY_PROFILES.filter { it.code in setOf("DE", "PL", "US") }) {
        for (share in 0..100) {
            val k = LandedCostCalculator.buildCoefficientFromComponents(c.defaultLogisticsPct,
                c.defaultDutyPct, c.defaultVatPct, c.defaultBrokerFeesPct)
            val a = LandedCostCalculator.calculateDirect(100000.0, k, c.defaultLogisticsPct,
                c.defaultDutyPct, c.defaultVatPct, c.defaultBrokerFeesPct, share.toDouble())
            emit("vat", c.code, share, a.importVatAmount, a.landedCost, a.inventoryCost)
        }
    }
}
