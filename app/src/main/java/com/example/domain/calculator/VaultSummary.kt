package com.example.domain.calculator

import com.example.data.model.SavedDeal
import java.math.BigDecimal
import java.math.RoundingMode

internal data class VaultSummary(
    val currency: String,
    val total: BigDecimal,
    val averageMargin: BigDecimal,
    val weightedMargin: BigDecimal?
)

// Do not infer an exchange rate or use the currency of the currently open deal.
internal fun summarizeVault(deals: List<SavedDeal>): List<VaultSummary> =
    deals.groupBy { it.currencyCode.trim().uppercase() }.toSortedMap().map { (currency, rows) ->
        val total = rows.sumOf { it.dealValue.toBigDecimal() }
        val sum = rows.sumOf { it.marginPct.toBigDecimal() }
        val weighted = rows.sumOf { it.dealValue.toBigDecimal() * it.marginPct.toBigDecimal() }
        VaultSummary(
            currency, total, sum.divide(rows.size.toBigDecimal(), 1, RoundingMode.HALF_UP),
            if (total.signum() == 0) null else weighted.divide(total, 1, RoundingMode.HALF_UP)
        )
    }
