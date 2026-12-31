package com.example.ui.components

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalDensity
import kotlinx.coroutines.flow.collectLatest
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.ui.i18n.tr
import com.example.ui.theme.ExecutiveBorder
import com.example.ui.theme.ExecutiveSurfaceVariant

internal fun invalidShare(value: String): Boolean = value.isNotBlank() &&
    value.replace(',', '.').toDoubleOrNull()?.let { it in 0.0..100.0 } != true

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun FinancialInputField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    prefix: String? = null,
    suffix: String? = null,
    testTag: String = "financial_input",
    formulaId: String? = null,
    boundedPercent: Boolean = false,
    errorMessage: String? = null,
    onInfoClick: (() -> Unit)? = null
) {
    val requester = remember { BringIntoViewRequester() }
    var focused by remember { mutableStateOf(false) }
    if (focused) {
        val ime = WindowInsets.ime
        val density = LocalDensity.current
        LaunchedEffect(requester, ime, density) {
            snapshotFlow { ime.getBottom(density) }.collectLatest { bottom ->
                if (bottom > 0) {
                    withFrameNanos { }
                    requester.bringIntoView()
                }
            }
        }
    }
    var showFormulaDialog by remember { mutableStateOf(false) }

    if (showFormulaDialog && formulaId != null) {
        FinancialFormulaDialog(
            initialFormulaId = formulaId,
            onDismissRequest = { showFormulaDialog = false }
        )
    }

    val warning = errorMessage ?: if (boundedPercent && invalidShare(value))
        tr("Enter 0–100%.", "Введите от 0 до 100%.") else null
    OutlinedTextField(
        isError = warning != null,
        supportingText = warning?.let { message -> { Text(message, modifier = Modifier.testTag("${testTag}_error")) } },
        value = value,
        onValueChange = { input ->
            // Allow numbers and decimal points; automatically normalize comma to dot for RU locale keyboards
            val normalized = input.replace(',', '.')
            if (normalized.isEmpty() || normalized.matches("^\\d*\\.?\\d*$".toRegex())) {
                onValueChange(normalized)
            }
        },
        label = { Text(label, style = MaterialTheme.typography.bodySmall) },
        prefix = prefix?.let {
            {
                Text(
                    text = it,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold
                )
            }
        },
        suffix = suffix?.let {
            {
                Text(
                    text = it,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        trailingIcon = if (formulaId != null || onInfoClick != null) {
            {
                IconButton(
                    onClick = {
                        if (onInfoClick != null) {
                            onInfoClick()
                        } else if (formulaId != null) {
                            showFormulaDialog = true
                        }
                    },
                    modifier = Modifier
                        .size(36.dp)
                        .testTag("${testTag}_info_btn")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Info,
                        contentDescription = "Formula & Negotiation Tip",
                        tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.85f),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        } else null,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        singleLine = true,
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = MaterialTheme.colorScheme.primary,
            unfocusedBorderColor = ExecutiveBorder,
            focusedContainerColor = ExecutiveSurfaceVariant,
            unfocusedContainerColor = ExecutiveSurfaceVariant
        ),
        modifier = modifier
            .fillMaxWidth()
            .bringIntoViewRequester(requester)
            .onFocusChanged { focused = it.isFocused }
            .testTag(testTag)
    )
}
