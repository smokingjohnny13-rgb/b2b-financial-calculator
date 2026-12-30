package com.example.ui.viewmodel

import com.example.data.model.AmortizationScheme
import com.example.data.model.AmortizationSummary
import com.example.data.model.PaymentFrequency
import com.example.domain.calculator.AmortizationEngine
import com.example.domain.calculator.FinancialLimits
import com.example.domain.calculator.CurrencyCreditLegInput
import com.example.domain.calculator.MultiCurrencyCreditEngine
import com.example.domain.calculator.MultiCurrencyCreditResult
import com.example.util.toCleanDouble
import com.example.util.toCleanInt
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class LoanRateField { ANNUAL, GRACE, POST_GRACE }

/**
 * Controller for loan amortization schedules, grace periods, early prepayment,
 * and multi-currency credit basket hedging.
 */
class FinancingController(
    private val session: DealSessionState
) {
    val principalAmount = MutableStateFlow("")
    val downPayment = MutableStateFlow("")
    val annualInterestRate = MutableStateFlow("")
    val tenureMonths = MutableStateFlow("")
    val paymentFrequency = MutableStateFlow(PaymentFrequency.MONTHLY)

    val isGracePeriodEnabled = MutableStateFlow(false)
    val graceTenureMonths = MutableStateFlow("")
    val graceInterestRate = MutableStateFlow("")
    val postGraceInterestRate = MutableStateFlow("")
    val customMonthlyPayment = MutableStateFlow("")
    val customGraceMonthlyPayment = MutableStateFlow("")
    val amortizationScheme = MutableStateFlow(AmortizationScheme.ANNUITY)

    private val _amortization = MutableStateFlow(
        AmortizationEngine.calculate(
            principal = 0.0,
            annualInterestRatePct = 0.0,
            tenureMonths = 0,
            downPayment = 0.0,
            frequency = PaymentFrequency.MONTHLY
        )
    )
    val amortization: StateFlow<AmortizationSummary> = _amortization.asStateFlow()

    val creditPrincipal = MutableStateFlow("")
    val creditTenureMonths = MutableStateFlow("")
    val creditSelectedCurrencies = MutableStateFlow(listOf("USD", "EUR", "RUB", "CNY"))
    val creditHedgeEnabled = MutableStateFlow(true)
    val creditHedgeCostPct = MutableStateFlow("")
    val creditExpectedFxShiftPct = MutableStateFlow("")
    val creditCurrencyRates = MutableStateFlow<Map<String, Double>>(emptyMap())
    val creditAllocations = MutableStateFlow<Map<String, Double>>(emptyMap())

    private val _multiCreditResult = MutableStateFlow(
        MultiCurrencyCreditEngine.calculate(
            dealAmount = 0.0,
            baseCurrencyCode = session.activeCurrency.value.code,
            tenureMonths = 0,
            legsInput = listOf("USD", "EUR", "RUB", "CNY").map {
                CurrencyCreditLegInput(it, 0.0, 25.0, 0.0, 0.0, true)
            },
            rates = session.currencyRates.value
        )
    )
    val multiCreditResult: StateFlow<MultiCurrencyCreditResult> = _multiCreditResult.asStateFlow()

    fun updateFinancing() {
        val error = with(FinancialLimits) {
            when {
                listOf(principalAmount, downPayment, customMonthlyPayment, customGraceMonthlyPayment)
                    .any { !validNumber(it.value, MONEY) } -> "amount"
                listOf(annualInterestRate, graceInterestRate, postGraceInterestRate)
                    .any { !validNumber(it.value, RATE) } -> "rate"
                listOf(tenureMonths, graceTenureMonths).any {
                    !validNumber(it.value, MONTHS.toDouble(), true)
                } || (tenureMonths.value.isNotBlank() && tenureMonths.value.toCleanInt() == 0) -> "term"
                else -> null
            }
        }
        if (error != null) {
            _amortization.value = AmortizationSummary(0.0, 0.0, 0.0, emptyList(),
                paymentFrequency.value, inputError = error)
            return
        }
        val p = principalAmount.value.toCleanDouble() ?: 0.0
        val down = downPayment.value.toCleanDouble() ?: 0.0
        val r = annualInterestRate.value.toCleanDouble() ?: 0.0
        val tenure = tenureMonths.value.toCleanInt() ?: 0
        val hasGrace = isGracePeriodEnabled.value
        val graceTenure = graceTenureMonths.value.toCleanInt() ?: 0
        val graceRate = graceInterestRate.value.toCleanDouble() ?: 0.0
        val postGraceRate = postGraceInterestRate.value.toCleanDouble() ?: r
        val customPayment = customMonthlyPayment.value.toCleanDouble()

        _amortization.value = AmortizationEngine.calculate(
            principal = p,
            annualInterestRatePct = r,
            tenureMonths = tenure,
            downPayment = down,
            frequency = paymentFrequency.value,
            hasGracePeriod = hasGrace,
            graceTenureMonths = graceTenure,
            graceInterestRatePct = graceRate,
            postGraceInterestRatePct = postGraceRate,
            scheme = amortizationScheme.value,
            customPeriodicPayment = customPayment,
            customGracePeriodicPayment = customGraceMonthlyPayment.value.toCleanDouble()
        )
        session.updateCurrencyConversion(p)
    }

    fun applyPolicyRate(field: LoanRateField, rate: Double) {
        val input = when (field) {
            LoanRateField.ANNUAL -> annualInterestRate
            LoanRateField.GRACE -> graceInterestRate
            LoanRateField.POST_GRACE -> postGraceInterestRate
        }
        input.value = rate.toBigDecimal().stripTrailingZeros().toPlainString()
        updateFinancing()
    }

    fun setAmortizationScheme(scheme: AmortizationScheme) {
        amortizationScheme.value = scheme
        updateFinancing()
    }

    fun setCustomMonthlyPayment(value: String) {
        customMonthlyPayment.value = value
        updateFinancing()
    }

    fun clearCustomMonthlyPayment() {
        customMonthlyPayment.value = ""
        updateFinancing()
    }

    fun setCustomGraceMonthlyPayment(value: String) {
        customGraceMonthlyPayment.value = value
        updateFinancing()
    }

    fun toggleGracePeriod(enabled: Boolean) {
        isGracePeriodEnabled.value = enabled
        if (enabled && postGraceInterestRate.value.isBlank()) {
            postGraceInterestRate.value = annualInterestRate.value
        }
        updateFinancing()
    }

    fun setPaymentFrequency(freq: PaymentFrequency) {
        paymentFrequency.value = freq
        updateFinancing()
    }

    fun toggleCreditCurrency(code: String) {
        val current = creditSelectedCurrencies.value.toMutableList()
        if (current.contains(code)) {
            if (current.size > 1) {
                current.remove(code)
            }
        } else {
            if (current.size < 4) {
                current.add(code)
            }
        }
        creditSelectedCurrencies.value = current
        rebalanceCreditAllocations()
        updateMultiCreditCalculations()
    }

    fun setCreditCurrenciesCount(count: Int) {
        val allAvailable = listOf("USD", "EUR", "CNY", "RUB", "BYN", "KZT")
        creditSelectedCurrencies.value = allAvailable.take(count.coerceIn(1, 4))
        rebalanceCreditAllocations()
        updateMultiCreditCalculations()
    }

    private fun rebalanceCreditAllocations() {
        val currs = creditSelectedCurrencies.value
        val equalShare = 100.0 / currs.size
        val newAlloc = mutableMapOf<String, Double>()
        currs.forEach { c -> newAlloc[c] = equalShare }
        creditAllocations.value = newAlloc
    }

    fun updateCreditCurrencyRate(code: String, rate: Double) {
        val current = creditCurrencyRates.value.toMutableMap()
        current[code] = rate
        creditCurrencyRates.value = current
        updateMultiCreditCalculations()
    }

    fun updateCreditAllocation(code: String, alloc: Double) {
        val current = creditAllocations.value.toMutableMap()
        current[code] = alloc
        creditAllocations.value = current
        updateMultiCreditCalculations()
    }

    fun setCreditHedgeEnabled(enabled: Boolean) {
        creditHedgeEnabled.value = enabled
        updateMultiCreditCalculations()
    }

    fun updateMultiCreditCalculations() {
        val amt = creditPrincipal.value.toCleanDouble() ?: 0.0
        val tenure = creditTenureMonths.value.toCleanInt() ?: 0
        val hedgeRate = creditHedgeCostPct.value.toCleanDouble() ?: 0.0
        val fxShift = creditExpectedFxShiftPct.value.toCleanDouble() ?: 0.0
        val isHedged = creditHedgeEnabled.value
        val currs = creditSelectedCurrencies.value

        val legs = currs.map { c ->
            val rate = creditCurrencyRates.value[c] ?: 0.0
            val alloc = creditAllocations.value[c] ?: (if (currs.isNotEmpty()) 100.0 / currs.size else 0.0)
            CurrencyCreditLegInput(
                currencyCode = c,
                annualRatePct = rate,
                allocationPct = alloc,
                hedgeCostAnnualPct = hedgeRate,
                expectedFxShiftPct = fxShift,
                isHedged = isHedged
            )
        }

        // User-confirmed quotes belong to this basket and this base only.
        // The global conversion table and the annual borrowing rates stay intact.
        val market = session.currencyRates.value
        val base = session.activeCurrency.value.code
        val unit = market.firstOrNull { it.code == base }?.rateToBaseUsd
        val quotes = if (unit == null || unit <= 0.0) market else market.map { fx ->
            val spot = session.contextFields.value["basket.$base.${fx.code}"]?.toDoubleOrNull()
            if (fx.code == base || spot == null || !spot.isFinite() || spot <= 0.0 ||
                !(unit / spot).isFinite()) fx else fx.copy(rateToBaseUsd = unit / spot)
        }
        _multiCreditResult.value = MultiCurrencyCreditEngine.calculate(
            dealAmount = amt,
            baseCurrencyCode = session.activeCurrency.value.code,
            tenureMonths = tenure,
            legsInput = legs,
            rates = quotes
        )
    }
}
