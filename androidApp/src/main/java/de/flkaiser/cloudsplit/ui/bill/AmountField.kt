package de.flkaiser.cloudsplit.ui.bill

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import de.flkaiser.cloudsplit.R
import de.flkaiser.cloudsplit.domain.Currency
import java.text.NumberFormat

/**
 * A text field for an amount that also takes simple math ("12,50+8"). While it has focus, a row of
 * buttons below it types the operators most number keyboards lack; "=" or the keyboard's Done key
 * replaces the calculation with its result.
 */
@Composable
fun AmountField(
    value: String,
    onValueChange: (String) -> Unit,
    label: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    trailingIcon: @Composable (() -> Unit)? = null,
    placeholder: @Composable (() -> Unit)? = null,
    suffix: @Composable (() -> Unit)? = null,
    supportingText: @Composable (() -> Unit)? = null,
    isError: Boolean = false,
    textStyle: TextStyle = MaterialTheme.typography.bodyLarge,
    imeAction: ImeAction = ImeAction.Done,
) {
    // Kept here for the cursor position, so operators go where the cursor is.
    var field by remember { mutableStateOf(TextFieldValue(value, TextRange(value.length))) }
    val current = if (field.text == value) field else TextFieldValue(value, TextRange(value.length))
    var focused by remember { mutableStateOf(false) }

    fun set(new: TextFieldValue) {
        field = new
        if (new.text != value) onValueChange(new.text)
    }

    fun insert(operator: String) {
        val selection = current.selection
        val text = current.text.replaceRange(selection.min, selection.max, operator)
        set(TextFieldValue(text, TextRange(selection.min + operator.length)))
    }

    fun calculate() {
        val result = calculatedAmount(current.text)
        if (result != current.text) set(TextFieldValue(result, TextRange(result.length)))
    }

    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        OutlinedTextField(
            value = current,
            onValueChange = ::set,
            modifier = Modifier.fillMaxWidth().onFocusChanged { focused = it.isFocused },
            label = label,
            trailingIcon = trailingIcon,
            placeholder = placeholder,
            suffix = suffix,
            supportingText = supportingText,
            isError = isError,
            singleLine = true,
            textStyle = textStyle,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = imeAction),
            keyboardActions = KeyboardActions(onAny = { calculate(); defaultKeyboardAction(imeAction) }),
        )
        if (focused) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    "+" to R.string.calc_plus,
                    "−" to R.string.calc_minus,
                    "×" to R.string.calc_times,
                    "÷" to R.string.calc_divide,
                ).forEach { (operator, description) ->
                    val spoken = stringResource(description)
                    OperatorButton(operator, Modifier.weight(1f).semantics { contentDescription = spoken }) { insert(operator) }
                }
                val spoken = stringResource(R.string.calc_equals)
                OperatorButton("=", Modifier.weight(1f).semantics { contentDescription = spoken }, ::calculate)
            }
        }
    }
}

@Composable
private fun OperatorButton(text: String, modifier: Modifier, onClick: () -> Unit) {
    FilledTonalButton(onClick = onClick, modifier = modifier.height(40.dp), contentPadding = PaddingValues(0.dp)) {
        Text(text, style = MaterialTheme.typography.titleMedium)
    }
}

/** Picks the currency an amount is typed in: the project's main one (null) or one of [currencies]. */
@Composable
fun CurrencyPicker(
    mainCurrency: String,
    currencies: List<Currency>,
    selected: Currency?,
    onSelect: (Currency?) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val label = stringResource(R.string.bill_currency_label)
    Box {
        TextButton(
            onClick = { expanded = true },
            modifier = Modifier.semantics { contentDescription = "$label: ${selected?.name ?: mainCurrency}" },
        ) {
            Text(selected?.name ?: mainCurrency, style = MaterialTheme.typography.titleMedium)
            Icon(Icons.Filled.ArrowDropDown, contentDescription = null)
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(
                text = { Text(mainCurrency) },
                onClick = { onSelect(null); expanded = false },
                trailingIcon = if (selected == null) { { Icon(Icons.Filled.Check, contentDescription = null) } } else null,
            )
            currencies.forEach { currency ->
                DropdownMenuItem(
                    text = {
                        Column {
                            Text(currency.name)
                            Text(
                                exchangeRateText(currency, mainCurrency),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    },
                    onClick = { onSelect(currency); expanded = false },
                    trailingIcon = if (currency == selected) { { Icon(Icons.Filled.Check, contentDescription = null) } } else null,
                )
            }
        }
    }
}

/** "1 USD = 0,92 €", with as many decimals as the rate has (up to 6). */
@Composable
fun exchangeRateText(currency: Currency, mainCurrency: String): String {
    val rate = NumberFormat.getNumberInstance().apply { maximumFractionDigits = 6 }.format(currency.exchangeRate)
    return stringResource(R.string.bill_currency_rate, currency.name, "$rate $mainCurrency")
}
