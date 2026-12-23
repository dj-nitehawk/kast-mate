package com.djnitehawk.kcalc

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlin.math.roundToLong

private const val VISA_CALCULATOR_URL =
    "https://www.visa.co.uk/support/consumer/travel-support/exchange-rate-calculator.html"
private val clockFormat = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)

/** KAST card cost calculator for ATM withdrawals or card purchases abroad. Both modes share [store]. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CalcScreen(store: CalcStore, mode: CalcMode, title: String, modifier: Modifier = Modifier) {
    var editingFees by rememberSaveable { mutableStateOf(false) }
    val currency = store.currency

    RefreshRateOnResume(store)

    Column(modifier) {
        TopAppBar(
            title = { Text(title) },
            actions = {
                OverflowMenu {
                    OverflowMenuItem("Fee Settings", R.drawable.ic_tune, onClick = { editingFees = true })
                }
            },
        )
        Column(
            Modifier
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            CurrencyPicker(currency, onSelect = store::selectCurrency)
            AmountField(store)
            if (mode == CalcMode.Atm) {
                NumberField(
                    store.bankFee,
                    store::updateBankFee,
                    label = "ATM bank's own fee (${currency.name}, per withdrawal)",
                    supportingText = "Shown on screen before you confirm.",
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            CostCard(store, mode)
            RateSection(store)
            Text(
                "Estimate only. KAST may change fees; the KAST app shows the final amount. " +
                    "At an ATM or till, always choose to be charged in ${currency.name}, not USD.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    if (editingFees) {
        FeeSettingsDialog(
            mode,
            store.fees,
            onDismiss = { editingFees = false },
            onSave = {
                store.updateFees(it)
                editingFees = false
            },
        )
    }
}

/** Refreshes [store]'s rate when the screen appears, whenever the app returns to the foreground, and on currency change. */
@Composable
internal fun RefreshRateOnResume(store: CalcStore) {
    LifecycleResumeEffect(store.currency) {
        store.refreshRate(force = false)
        onPauseOrDispose {}
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CurrencyPicker(currency: Currency, onSelect: (Currency) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    // Typed while the list is open, filtering it by code or name.
    var query by remember { mutableStateOf("") }
    val focusManager = LocalFocusManager.current
    val matches = query.trim().let { q -> Currency.entries.filter { it.name.contains(q, ignoreCase = true) || it.title.contains(q, ignoreCase = true) } }

    fun close(pick: Currency? = null) {
        expanded = false
        query = ""
        focusManager.clearFocus()
        if (pick != null) onSelect(pick)
    }

    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { if (it) expanded = true else close() }) {
        OutlinedTextField(
            value = if (expanded) query else "${currency.name} (${currency.title})",
            onValueChange = {
                query = it
                expanded = true
            },
            singleLine = true,
            label = { Text("Spending in") },
            placeholder = { Text("Search code or name") },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            // Done with nothing typed keeps the current currency rather than picking the list's first.
            keyboardActions = KeyboardActions(onDone = { close(if (query.isBlank()) null else matches.firstOrNull()) }),
            modifier = Modifier
                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryEditable)
                .fillMaxWidth(),
        )
        ExposedDropdownMenu(expanded = expanded && matches.isNotEmpty(), onDismissRequest = { close() }) {
            matches.forEach {
                DropdownMenuItem(
                    text = { Text("${it.name} (${it.title})") },
                    onClick = { close(it) },
                )
            }
        }
    }
}

@Composable
private fun AmountField(store: CalcStore) {
    val currency = store.currency
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        NumberField(
            store.amount,
            store::updateAmount,
            label = "Amount in ${currency.name}",
            selectAllOnFocus = true,
            modifier = Modifier
                .fillMaxWidth()
                .onFocusChanged {
                    // Add thousands separators once editing is done.
                    val value = parseNumber(store.amount)
                    if (!it.isFocused && value > 0) {
                        val formatted = currency.formatInput(value)
                        if (formatted != store.amount) store.updateAmount(formatted)
                    }
                },
        )
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            currency.chips.forEachIndexed { index, chip ->
                SegmentedButton(
                    selected = parseNumber(store.amount) == chip.toDouble(),
                    onClick = { store.updateAmount(currency.formatInput(chip.toDouble())) },
                    shape = SegmentedButtonDefaults.itemShape(index, currency.chips.size),
                    icon = {}, // the default check mark would squeeze the labels
                    label = { Text(chipLabel(chip), maxLines = 1) },
                )
            }
        }
    }
}

private fun chipLabel(amount: Long) = when {
    amount >= 1_000_000 -> "${amount / 1_000_000}M"
    amount >= 1_000 -> "${amount / 1_000}k"
    else -> "$amount"
}

@Composable
private fun CostCard(store: CalcStore, mode: CalcMode) {
    val cost = store.cost(mode)
    val total = cost.total
    var editingTotal by rememberSaveable { mutableStateOf(false) }
    val canEdit = mode == CalcMode.Purchase && total != null
    if (editingTotal && total != null) {
        PurchaseTotalDialog(store, total, onDismiss = { editingTotal = false })
    }

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Taken from your KAST account", style = MaterialTheme.typography.labelLarge)
            Text(
                total?.let(::usd) ?: "—",
                style = MaterialTheme.typography.displaySmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = if (canEdit) {
                    Modifier.clickable(onClickLabel = "Edit USD total", role = Role.Button) { editingTotal = true }
                } else Modifier,
            )
            Text(
                cost.note,
                style = MaterialTheme.typography.bodyMedium,
                color = if (cost.warn) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (cost.total != null && cost.rows.isNotEmpty()) {
                HorizontalDivider()
                cost.rows.forEach { (label, value) -> CostRow(label, usd(value)) }
            }
        }
    }
}

@Composable
private fun PurchaseTotalDialog(store: CalcStore, total: Double, onDismiss: () -> Unit) {
    val initialCents = rememberSaveable { (total * 100).roundToLong() }
    var amount by rememberSaveable(stateSaver = TextFieldValue.Saver) {
        mutableStateOf(openingValue(moneyInputText(initialCents)))
    }
    val focusRequester = remember { FocusRequester() }
    val cents = parseMoney(amount.text)
    // An unchanged total can lose local precision or pick up a rate refresh while the dialog is open.
    val changed = cents != initialCents
    val local = if (changed) cents?.let(store::purchaseAmount) else store.amount

    fun save() {
        if (local == null) return
        if (changed) store.updateAmount(local)
        onDismiss()
    }

    CompactAlertDialog(
        onDismissRequest = onDismiss,
        title = "Edit Card Total",
        confirmButton = { TextButton(onClick = ::save, enabled = local != null) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            MoneyField(
                amount,
                { amount = it },
                label = "USD including fees",
                isError = cents != null && local == null,
                imeAction = ImeAction.Done,
                keyboardActions = KeyboardActions(onDone = { save() }),
                modifier = Modifier.fillMaxWidth().focusRequester(focusRequester),
            )
            if (cents != null && local == null) {
                Text("Enter a higher total to cover fees.", color = MaterialTheme.colorScheme.error)
            }
        }
    }
    LaunchedEffect(Unit) { focusRequester.requestFocus() }
}

@Composable
private fun CostRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Text(value, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun RateSection(store: CalcStore) {
    val currency = store.currency
    val rate = store.rate
    var manual by rememberSaveable(currency) { mutableStateOf("") }
    var manualError by rememberSaveable(currency) { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Column(Modifier.weight(1f)) {
                Text("Exchange rate", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                Text(
                    rate?.let { "${currency.formatRate(it.value)} ${currency.name} = $1" } ?: "—",
                    style = MaterialTheme.typography.titleMedium,
                )
            }
            IconButton(onClick = { store.refreshRate(force = true) }, enabled = !store.isFetching && rate?.isFreshVisa != true) {
                if (store.isFetching) {
                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                } else {
                    Icon(painterResource(R.drawable.ic_refresh), contentDescription = "Update rate")
                }
            }
        }
        Text(rateStatus(store), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

        if (store.fetchFailed || rate == null || rate.visaDay == null) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NumberField(
                    manual,
                    {
                        manual = it
                        manualError = false
                    },
                    label = "${currency.name} per $1",
                    supportingText = if (manualError) {
                        "Enter ${currency.name} per $1, for example ${currency.example}."
                    } else {
                        "For example ${currency.example}"
                    },
                    isError = manualError,
                    modifier = Modifier.weight(1f),
                )
                Button(onClick = { manualError = !store.useManualRate(manual) }, Modifier.padding(top = 8.dp)) {
                    Text("Use")
                }
            }
            Text(
                buildAnnotatedString {
                    append("Look it up on ")
                    val linkStyle = SpanStyle(color = MaterialTheme.colorScheme.primary, textDecoration = TextDecoration.Underline)
                    withLink(LinkAnnotation.Url(VISA_CALCULATOR_URL, TextLinkStyles(linkStyle))) {
                        append("Visa's exchange rate calculator")
                    }
                    append(" (card currency USD, transaction currency ${currency.name}, bank fee 0).")
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun rateStatus(store: CalcStore): String {
    if (store.isFetching) return "Fetching Visa rate…"
    val parts = mutableListOf<String>()
    store.rate?.let {
        parts += if (it.visaDay != null) "Visa rate for ${it.visaDay}, fetched ${clock(it.time)}." else "Entered by you at ${clock(it.time)}."
        // A manual rate has no set update time: the next successful automatic fetch replaces it.
        when {
            !it.isFresh -> parts += "Older than 4 hours."
            it.visaDay != null -> parts += "Next automatic update after ${clock(it.time + RATE_MAX_AGE_MS)}."
        }
    }
    if (store.fetchFailed) parts += "Couldn't reach Visa. Enter today's rate below."
    return parts.joinToString(" ").ifEmpty { "No rate yet." }
}

internal fun clock(time: Long) = Instant.ofEpochMilli(time).atZone(ZoneId.systemDefault()).format(clockFormat)

@Composable
private fun FeeSettingsDialog(mode: CalcMode, fees: Fees, onDismiss: () -> Unit, onSave: (Fees) -> Unit) {
    fun plain(value: Double) = decimalFormat(0, 6).format(value).replace(",", "")

    var currencyPct by rememberSaveable { mutableStateOf(plain(fees.currencyPct)) }
    var atmPct by rememberSaveable { mutableStateOf(plain(fees.atmPct)) }
    var atmFlat by rememberSaveable { mutableStateOf(plain(fees.atmFlat)) }
    var limit by rememberSaveable { mutableStateOf(plain(fees.limit)) }
    var perDay by rememberSaveable { mutableStateOf(fees.perDay.toString()) }
    var smallPurchase by rememberSaveable { mutableStateOf(plain(fees.smallPurchase)) }

    val days = perDay.toIntOrNull()?.takeIf { it >= 1 }
    val values = listOf(currencyPct, atmPct, atmFlat, limit, smallPurchase).map(::parseNumberOrNull)
    val valid = days != null && values.all { it != null }

    CompactAlertDialog(
        onDismissRequest = onDismiss,
        title = "Fee Settings",
        confirmButton = {
            TextButton(
                enabled = valid,
                onClick = {
                    val (c, a, f, l, s) = values.map { it ?: 0.0 }
                    onSave(Fees(c, a, f, l, days ?: 1, s))
                },
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            NumberField(currencyPct, { currencyPct = it }, "Currency fee %", isError = parseNumberOrNull(currencyPct) == null)
            if (mode == CalcMode.Atm) {
                NumberField(atmPct, { atmPct = it }, "ATM fee %", isError = parseNumberOrNull(atmPct) == null)
                NumberField(atmFlat, { atmFlat = it }, "ATM flat fee $", isError = parseNumberOrNull(atmFlat) == null)
                NumberField(
                    limit,
                    { limit = it },
                    "Max per withdrawal $",
                    supportingText = "0 means no limit",
                    isError = parseNumberOrNull(limit) == null,
                )
                NumberField(perDay, { perDay = it }, "Withdrawals per day", isError = days == null)
            } else {
                NumberField(smallPurchase, { smallPurchase = it }, "Fee under $25 $", isError = parseNumberOrNull(smallPurchase) == null)
            }
            Text(
                "Defaults are KAST's published fees.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun NumberField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    supportingText: String? = null,
    isError: Boolean = false,
    selectAllOnFocus: Boolean = false,
) {
    val focusManager = LocalFocusManager.current
    // Holds the selection; the text always comes from [value], so outside updates (chips, formatting) show.
    var field by remember { mutableStateOf(TextFieldValue(value)) }
    val current = if (field.text == value) field else TextFieldValue(value, TextRange(value.length))
    var focused by remember { mutableStateOf(false) }
    // Runs after the tap that focused the field has placed its cursor, so the selection sticks.
    LaunchedEffect(focused) {
        if (selectAllOnFocus && focused) field = TextFieldValue(value, TextRange(0, value.length))
    }
    OutlinedTextField(
        value = current,
        onValueChange = {
            if (!isNumberInput(it.text)) return@OutlinedTextField
            field = it
            if (it.text != value) onValueChange(it.text)
        },
        label = { Text(label) },
        supportingText = supportingText?.let { { Text(it) } },
        isError = isError,
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
        modifier = modifier.onFocusChanged { focused = it.isFocused },
    )
}
