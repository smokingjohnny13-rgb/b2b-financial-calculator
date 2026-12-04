package com.example.domain.calculator

import com.example.data.model.CurrencyRate
import kotlin.math.round

object CurrencyEngine {

    val DEFAULT_CURRENCIES = listOf(
        CurrencyRate("USD", "US Dollar", "$", 1.0),
        CurrencyRate("EUR", "Euro", "€", 0.92),
        CurrencyRate("RUB", "Russian Ruble", "₽", 92.50),
        CurrencyRate("BYN", "Belarusian Ruble", "Br", 3.25),
        CurrencyRate("KZT", "Kazakhstani Tenge", "₸", 492.0),
        CurrencyRate("CNY", "Chinese Yuan", "¥", 7.24),
        CurrencyRate("GBP", "British Pound", "£", 0.79),
        CurrencyRate("AED", "UAE Dirham", "AED", 3.67),
        CurrencyRate("TRY", "Turkish Lira", "₺", 34.20),
        CurrencyRate("PLN", "Polish Zloty", "zł", 4.02),
        CurrencyRate("CAD", "Canadian Dollar", "C$", 1.38),
        CurrencyRate("JPY", "Japanese Yen", "¥", 154.50),
        CurrencyRate("CHF", "Swiss Franc", "CHF", 0.89),
        CurrencyRate("INR", "Indian Rupee", "₹", 83.45)
    )

    fun getLocalizedCurrencyName(code: String, isRussian: Boolean): String {
        return when (code.uppercase()) {
            "USD" -> if (isRussian) "Доллар США" else "US Dollar"
            "EUR" -> if (isRussian) "Евро" else "Euro"
            "RUB" -> if (isRussian) "Российский рубль" else "Russian Ruble"
            "BYN" -> if (isRussian) "Белорусский рубль" else "Belarusian Ruble"
            "KZT" -> if (isRussian) "Казахстанский тенге" else "Kazakhstani Tenge"
            "CNY" -> if (isRussian) "Китайский юань" else "Chinese Yuan"
            "GBP" -> if (isRussian) "Британский фунт" else "British Pound"
            "AED" -> if (isRussian) "Дирхам ОАЭ" else "UAE Dirham"
            "TRY" -> if (isRussian) "Турецкая лира" else "Turkish Lira"
            "PLN" -> if (isRussian) "Польский злотый" else "Polish Zloty"
            "CAD" -> if (isRussian) "Канадский доллар" else "Canadian Dollar"
            "JPY" -> if (isRussian) "Японская иена" else "Japanese Yen"
            "CHF" -> if (isRussian) "Швейцарский франк" else "Swiss Franc"
            "INR" -> if (isRussian) "Индийская рупия" else "Indian Rupee"
            else -> code
        }
    }

    fun findKnownByCode(code: String, customList: List<CurrencyRate> = DEFAULT_CURRENCIES): CurrencyRate? {
        return customList.find { it.code.equals(code.trim(), ignoreCase = true) }
    }

    fun isKnownCurrency(code: String, customList: List<CurrencyRate> = DEFAULT_CURRENCIES): Boolean {
        val found = findKnownByCode(code, customList) ?: return false
        return found.rateToBaseUsd.isFinite() && found.rateToBaseUsd > 0.0
    }

    fun findByCode(code: String, customList: List<CurrencyRate> = DEFAULT_CURRENCIES): CurrencyRate {
        val trimmed = code.trim().uppercase()
        return findKnownByCode(trimmed, customList)
            ?: CurrencyRate(trimmed, trimmed, trimmed, 0.0)
    }

    fun convertOrNull(
        amount: Double,
        sourceCode: String,
        targetCode: String,
        rates: List<CurrencyRate> = DEFAULT_CURRENCIES
    ): Double? {
        if (!amount.isFinite()) return null
        if (sourceCode.trim().equals(targetCode.trim(), ignoreCase = true)) {
            return if (isKnownCurrency(sourceCode, rates)) amount else null
        }

        val source = findKnownByCode(sourceCode, rates) ?: return null
        val target = findKnownByCode(targetCode, rates) ?: return null
        if (source.rateToBaseUsd <= 0.0 || target.rateToBaseUsd <= 0.0) return null

        val amountInUsd = amount / source.rateToBaseUsd
        val converted = amountInUsd * target.rateToBaseUsd
        return round(converted * 100.0) / 100.0
    }

    fun getCrossRateOrNull(
        sourceCode: String,
        targetCode: String,
        rates: List<CurrencyRate> = DEFAULT_CURRENCIES
    ): Double? {
        if (sourceCode.trim().equals(targetCode.trim(), ignoreCase = true)) {
            return if (isKnownCurrency(sourceCode, rates)) 1.0 else null
        }

        val source = findKnownByCode(sourceCode, rates) ?: return null
        val target = findKnownByCode(targetCode, rates) ?: return null
        if (source.rateToBaseUsd <= 0.0 || target.rateToBaseUsd <= 0.0) return null

        val rate = target.rateToBaseUsd / source.rateToBaseUsd
        return round(rate * 10000.0) / 10000.0
    }

    /**
     * Converts an amount from source currency to target currency using base USD rates.
     * Returns 0.0 if either currency code is unknown or has a non-positive rate.
     */
    fun convert(
        amount: Double,
        sourceCode: String,
        targetCode: String,
        rates: List<CurrencyRate> = DEFAULT_CURRENCIES
    ): Double = convertOrNull(amount, sourceCode, targetCode, rates) ?: 0.0

    /**
     * Calculates the direct cross rate: 1 Source = X Target.
     * Returns 0.0 if either currency code is unknown or has a non-positive rate.
     */
    fun getCrossRate(
        sourceCode: String,
        targetCode: String,
        rates: List<CurrencyRate> = DEFAULT_CURRENCIES
    ): Double = getCrossRateOrNull(sourceCode, targetCode, rates) ?: 0.0
}
