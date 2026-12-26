package com.example.ui.viewmodel

import kotlinx.coroutines.flow.MutableStateFlow
import java.util.Properties

/** Local what-if inputs, separate from the signed-off terms and cloud records. */
enum class ScenarioField {
    PRICE, COST, DISCOUNT, BASE, PROMISE, FULL_CHANCE, PARTIAL, PARTIAL_UNITS, PARTIAL_CHANCE, LATE_RATE,
    AMOUNT, CASH_DISCOUNT, REBATE, CAPITAL_RATE, AS_OF, PAYOUT
}

class NegotiationInputs {
    val values = MutableStateFlow<Map<ScenarioField, String>>(emptyMap())

    fun put(vararg fields: Pair<ScenarioField, String>) {
        values.value = values.value + fields
    }

    fun clear() { values.value = emptyMap() }

    fun saveTo(properties: Properties) {
        values.value.forEach { (key, value) -> properties["whatIf." + key.name] = value }
    }

    fun restoreFrom(properties: Properties) {
        values.value = ScenarioField.entries.mapNotNull { key ->
            properties.getProperty("whatIf." + key.name)?.let { key to it }
        }.toMap()
    }
}
