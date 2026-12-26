package com.example.domain.calculator

import com.example.data.model.ClientNegotiationProfile
import com.example.data.model.SavedDeal
import java.math.BigDecimal
import java.math.MathContext

/** Volumes are required. No payment observation is inferred from a missing field. */
data class ExecutionRecord(
    val title: String, val planned: Int, val actual: Int,
    val plannedDays: Int?, val actualDays: Int?
) {
    init {
        require(planned > 0 && actual >= 0)
        require((plannedDays ?: 0) >= 0 && (actualDays ?: 0) >= 0)
    }

    val lateDays: Int? get() = if (plannedDays != null && actualDays != null)
        (actualDays - plannedDays).coerceAtLeast(0) else null

    companion object {
        fun fromDraft(title: String, plan: String, actual: String, days: String, paid: String): ExecutionRecord? {
            fun number(s: String) = s.trim().toIntOrNull()?.takeIf { it >= 0 }
            return ExecutionRecord(title, number(plan)?.takeIf { it > 0 } ?: return null,
                number(actual) ?: return null, number(days), number(paid))
        }

        // Match the explicit-zero bits and the pre-mask fallback in restorePlanFactActuals.
        private fun fromDeal(d: SavedDeal): ExecutionRecord? {
            if (!d.hasPlanFactData || d.planFactPlanVolume <= 0 || d.planFactActualVolume < 0) return null
            if (d.planFactActualVolume == 0 && (d.planFactActualFields and 2) == 0) return null
            return ExecutionRecord(d.title, d.planFactPlanVolume, d.planFactActualVolume,
                // Old snapshots cannot distinguish an empty planned term from day zero.
                d.planFactPlanDays.takeIf { it > 0 },
                d.planFactActualDays.takeIf { it > 0 || (it == 0 && (d.planFactActualFields and 8) != 0) })
        }

        fun forClient(
            clientName: String, currency: String, profiles: List<ClientNegotiationProfile>,
            saved: List<SavedDeal>
        ): List<ExecutionRecord> {
            val name = clientName.trim()
            if (name.isBlank() || name.equals("Client", true) || name.equals("Клиент", true)) return emptyList()
            val matches = profiles.filter { it.name.trim().equals(name, true) }
            if (matches.size > 1) return emptyList()
            return (saved + matches.singleOrNull()?.pastDeals.orEmpty())
                .filter { it.clientName.trim().equals(name, true) && it.currencyCode == currency }
                .distinctBy { it.id }
                .mapNotNull(::fromDeal)
        }
    }
}

data class ReplayResult(
    val gross: BigDecimal,
    val delayCost: BigDecimal?,
    val daysCount: Int,
    val meanLateDays: BigDecimal?
)

/**
 * Equal-weight replay, not an estimated likelihood. Apply each actual/planned
 * ratio to today's promise. Preserve under-delivery, zero sales and over-delivery.
 * Extra financing covers only days beyond the contractual date.
 */
fun VolumeOffer.replay(records: List<ExecutionRecord>, ratePct: BigDecimal?): ReplayResult? {
    if (records.isEmpty()) return null
    require(ratePct == null || ratePct.signum() >= 0)
    val context = MathContext.DECIMAL128
    var gross = BigDecimal.ZERO
    var exposure = BigDecimal.ZERO
    var totalLate = BigDecimal.ZERO
    var observed = 0
    for (record in records) {
        val quantity = (promisedUnits.toBigDecimal() * record.actual.toBigDecimal())
            .divide(record.planned.toBigDecimal(), context)
        gross += quantity * (discountedPrice - cost)
        record.lateDays?.let {
            exposure += quantity * discountedPrice * it.toBigDecimal()
            totalLate += it.toBigDecimal()
            observed++
        }
    }
    val count = records.size.toBigDecimal()
    return ReplayResult(
        gross.divide(count, context),
        if (ratePct != null && observed == records.size)
            (exposure * ratePct.movePointLeft(2)).divide(count * 365.toBigDecimal(), context)
        else null,
        observed,
        if (observed > 0) totalLate.divide(observed.toBigDecimal(), context) else null
    )
}
