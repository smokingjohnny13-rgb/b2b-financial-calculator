package com.example.domain.calculator

import com.example.data.model.MarginMarkupState
import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode

object MarginMarkupSolver {

    /** Round once, from decimal inputs, using HALF_EVEN for both displayed percentages. */
    fun fromCostAndPrice(cost: Double, price: Double): MarginMarkupState {
        val amount = cost.toBigDecimal()
        val sale = price.toBigDecimal()
        val profit = sale - amount
        val numerator = profit.movePointRight(2)
        return MarginMarkupState(
            cost = amount.rounded(),
            sellingPrice = sale.rounded(),
            grossProfit = profit.rounded(),
            marginPct = if (price > 0) numerator.rounded(sale) else 0.0,
            markupPct = if (cost > 0) numerator.rounded(amount) else 0.0,
            calculationMarginPct = if (price > 0) numerator.divide(sale, MathContext.DECIMAL128).toDouble() else 0.0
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
            markupPct = markupPct,
            calculationMarginPct = markupPct.toBigDecimal().movePointRight(2)
                .divide(hundred + markupPct.toBigDecimal(), MathContext.DECIMAL128).toDouble()
        )
    }

    /**
     * Compute from Selling Price and Margin %
     */
    fun fromPriceAndMargin(price: Double, marginPct: Double): MarginMarkupState {
        val sale = price.toBigDecimal()
        val profit = (sale * marginPct.toBigDecimal()).movePointLeft(2)
        val amount = sale - profit
        return MarginMarkupState(
            cost = amount.rounded(),
            sellingPrice = sale.rounded(),
            grossProfit = profit.rounded(),
            marginPct = marginPct.toBigDecimal().rounded(),
            markupPct = if (amount.signum() > 0) profit.movePointRight(2).rounded(amount) else 0.0,
            calculationMarginPct = marginPct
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
        val exact = markup.movePointRight(2).divide(hundred + markup, MathContext.DECIMAL128).toDouble()
        require(exact < 100.0) { "Markup outside numeric range" }
        return exact
    }
}
