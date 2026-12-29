package com.example.domain.calculator

import com.example.data.model.MarginMarkupState
import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.round

object MarginMarkupSolver {

    private fun r2(value: Double): Double = round(value * 100.0) / 100.0

    /**
     * Compute from Cost and Selling Price
     */
    fun fromCostAndPrice(cost: Double, price: Double): MarginMarkupState {
        val profit = price - cost
        val marginPct = if (price > 0.0) (profit / price) * 100.0 else 0.0
        val markupPct = if (cost > 0.0) (profit / cost) * 100.0 else 0.0

        return MarginMarkupState(
            cost = r2(cost),
            sellingPrice = r2(price),
            grossProfit = r2(profit),
            marginPct = r2(marginPct),
            markupPct = r2(markupPct)
        )
    }

    private val hundred = BigDecimal(100)

    private fun BigDecimal.rounded(divisor: BigDecimal = BigDecimal.ONE): Double {
        val result = divide(divisor, 2, RoundingMode.HALF_EVEN).toDouble()
        require(result.isFinite()) { "Result outside numeric range" }
        return result
    }

    /** Selling price = 100 × cost / (100 − margin). Never round the target first. */
    fun fromCostAndMargin(cost: Double, marginPct: Double): MarginMarkupState {
        val markup = marginToMarkup(marginPct)
        val amount = cost.toBigDecimal()
        val margin = marginPct.toBigDecimal()
        val divisor = hundred - margin
        return MarginMarkupState(
            cost = amount.rounded(),
            sellingPrice = amount.movePointRight(2).rounded(divisor),
            grossProfit = (amount * margin).rounded(divisor),
            marginPct = marginPct,
            markupPct = markup
        )
    }

    fun fromCostAndMarkup(cost: Double, markupPct: Double): MarginMarkupState {
        val margin = markupToMargin(markupPct)
        val amount = cost.toBigDecimal()
        val profit = (amount * markupPct.toBigDecimal()).movePointLeft(2)
        return MarginMarkupState(
            cost = amount.rounded(),
            sellingPrice = (amount + profit).rounded(),
            grossProfit = profit.rounded(),
            marginPct = margin,
            markupPct = markupPct
        )
    }

    /**
     * Compute from Selling Price and Margin %
     */
    fun fromPriceAndMargin(price: Double, marginPct: Double): MarginMarkupState {
        val profit = price * (marginPct / 100.0)
        val cost = price - profit
        val markupPct = if (cost > 0.0) (profit / cost) * 100.0 else 0.0

        return MarginMarkupState(
            cost = r2(cost),
            sellingPrice = r2(price),
            grossProfit = r2(profit),
            marginPct = r2(marginPct),
            markupPct = r2(markupPct)
        )
    }

    fun marginToMarkup(marginPct: Double): Double {
        require(marginPct.isFinite() && marginPct < 100.0) { "Margin must be below 100%" }
        val margin = marginPct.toBigDecimal()
        return margin.movePointRight(2).rounded(hundred - margin)
    }

    fun markupToMargin(markupPct: Double): Double {
        require(markupPct.isFinite() && markupPct > -100.0) { "Markup must exceed -100%" }
        val markup = markupPct.toBigDecimal()
        val result = markup.movePointRight(2).rounded(hundred + markup)
        if (result < 100.0) return result
        // Do not display a valid large markup as an impossible target of 100%.
        val exact = markup.movePointRight(2).divide(hundred + markup, java.math.MathContext.DECIMAL128).toDouble()
        require(exact < 100.0) { "Markup outside numeric range" }
        return exact
    }
}
