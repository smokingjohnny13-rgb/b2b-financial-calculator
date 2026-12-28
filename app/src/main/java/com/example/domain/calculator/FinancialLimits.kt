package com.example.domain.calculator

import java.math.BigDecimal
import java.math.RoundingMode

/** Limits shared by the calculator, form validation and persisted deal snapshot. */
object FinancialLimits {
    const val MONEY = 1_000_000_000_000.0
    const val RATE = 1000.0
    const val MONTHS = 600
    const val DAYS = 3650

    fun amount(value: Double) = value in 0.0..MONEY
    fun rate(value: Double) = value in 0.0..RATE
    fun validNumber(text: String, max: Double, integer: Boolean = false): Boolean {
        if (text.isBlank()) return true
        val n = text.trim().replace(',', '.').toBigDecimalOrNull() ?: return false
        return n.signum() >= 0 && n <= BigDecimal.valueOf(max) &&
            (!integer || n.stripTrailingZeros().scale() <= 0)
    }
}

internal fun Double.decimalRound(scale: Int = 2): Double =
    BigDecimal.valueOf(this).setScale(scale, RoundingMode.HALF_UP).toDouble()
