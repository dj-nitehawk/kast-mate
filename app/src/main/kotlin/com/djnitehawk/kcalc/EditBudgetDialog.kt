package com.djnitehawk.kcalc

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import java.util.UUID

/** A row of [CategoriesDialog]; [amount] is the allocation as typed and [icon] the override, empty meaning none. */
private data class CategoryDraft(val id: String, val name: String, val amount: String, val icon: String)

private val categoryDraftsSaver = listSaver<SnapshotStateList<CategoryDraft>, String>(
    save = { drafts -> drafts.flatMap { listOf(it.id, it.name, it.amount, it.icon) } },
    restore = { flat -> flat.chunked(4) { (id, name, amount, icon) -> CategoryDraft(id, name, amount, icon) }.toMutableStateList() },
)

/**
 * Edits the active ledger's total (travel's trip total, home's remaining balance) and its categories (names,
 * allocations, adding and deleting) in one go, so leftovers can be moved between categories through the unallocated
 * pool. Saving is blocked while categories would claim more than is left.
 */
@Composable
internal fun CategoriesDialog(
    store: BudgetStore,
    onDismiss: () -> Unit,
    onSave: (categories: List<Category>, totalChange: Long, payday: Int) -> Unit,
) {
    val home = !store.travel
    var payday by rememberSaveable { mutableIntStateOf(store.payday) }
    // As at opening, like the field: a KAST Add while the dialog is open moves the balance, and saving must keep that.
    val total = rememberSaveable { if (home) store.balance else store.periodBudget() }
    // Without categories, home's balance is focused and selected, since retyping it is the only edit there. With them,
    // the dialog may be opened for a category instead, so it opens without the keyboard.
    val focusTotal = remember { home && store.categories.isEmpty() }
    var totalText by rememberSaveable(stateSaver = TextFieldValue.Saver) {
        val text = if (total >= 0) moneyInputText(total) else ""
        mutableStateOf(openingValue(text, focusTotal))
    }
    val totalFocus = remember { FocusRequester() }
    val drafts = rememberSaveable(saver = categoryDraftsSaver) {
        store.categories.map {
            CategoryDraft(it.id, it.name, if (it.allocated == 0L) "" else moneyInputText(it.allocated), it.icon.orEmpty())
        }.toMutableStateList()
    }
    // The one category open for editing; the others show as compact rows. A new one opens with its name focused, an
    // existing one with its amount, since that's the usual edit.
    var editingId by rememberSaveable { mutableStateOf<String?>(null) }
    val editName = remember(editingId) { drafts.find { it.id == editingId }?.name.isNullOrBlank() }
    val editFocus = remember { FocusRequester() }
    var pickingIconFor by rememberSaveable { mutableStateOf<String?>(null) }

    // Drag to reorder; the gap matches the list's spacing.
    val listScroll = rememberScrollState()
    val reorder = rememberReorderState(drafts, listScroll, gap = 8.dp) { it.id }

    val newTotal = parseMoney(totalText.text)
    val categories = drafts.map { Category(it.id, it.name.trim(), parseMoney(it.amount) ?: 0, it.icon.ifEmpty { null }) }
    val balance = store.balance + (newTotal ?: total) - total
    val breakdown = store.categoryBreakdown(categories, balance, payday = payday)
    val pool = breakdown.unallocated
    val overallocated = store.overallocated(breakdown, balance, payday)
    // Rows added and left empty are dropped on save rather than blocking it.
    val saved = store.categories.map { it.id }.toSet()
    val dropped = drafts.map { it.id !in saved && it.name.isBlank() && it.amount.isBlank() }
    val names = categories.map { it.name.lowercase() }
    val nameErrors = categories.mapIndexed { i, c ->
        when {
            dropped[i] -> null
            c.name.isEmpty() -> "Name needed"
            // Only on the later copy, so the first keeps its name unflagged.
            names.indexOf(names[i]) < i -> "Name already used"
            else -> null
        }
    }
    val valid = newTotal != null && !overallocated && nameErrors.all { it == null }

    AlertDialog(
        onDismissRequest = onDismiss,
        // Wider than the platform default, to fit the rows. Not fitting system windows, so safeDrawingPadding can keep
        // it above the keyboard; otherwise the bottom rows sit behind it and can't be scrolled into view.
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
        modifier = Modifier
            .safeDrawingPadding()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        title = { Text("Edit Budget") },
        text = {
            // The dialog's own window, so read here rather than in the caller's.
            val focusManager = LocalFocusManager.current
            Column(
                // Taps on empty space drop focus, closing the open category and the keyboard; Compose keeps focus
                // otherwise. Fields and rows handle their own taps first.
                Modifier.pointerInput(Unit) { detectTapGestures { focusManager.clearFocus() } },
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MoneyField(
                        totalText,
                        { totalText = it },
                        label = if (home) "Remaining balance" else "Trip total",
                        isError = overallocated,
                        imeAction = ImeAction.Next,
                        modifier = Modifier
                            .weight(1f)
                            .focusRequester(totalFocus),
                    )
                    // Home only: travel's budget is the whole trip, not a month.
                    if (home) PaydayField(payday, { payday = it }, Modifier.width(paydayWidth))
                }
                // Under both fields rather than as the balance's supporting text, which wraps badly beside the payday.
                Column(Modifier.padding(start = 16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    val colors = MaterialTheme.colorScheme
                    // Spaced like the fields above, so the month's dates sit centered under the payday.
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            "${formatMoney(pool)} unallocated",
                            Modifier.weight(1f),
                            style = MaterialTheme.typography.bodySmall,
                            color = if (overallocated) colors.error else colors.onSurfaceVariant,
                        )
                        if (home) {
                            val month = store.budgetMonth(payday = payday)
                            Text(
                                dayRange(month.start, month.endInclusive),
                                Modifier.width(paydayWidth),
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                    if (overallocated) {
                        Text(
                            "Lower a category or raise the ${if (home) "balance" else "total"}",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.error,
                        )
                    }
                }
                // Inside the dialog's content: requested from outside it, the focus doesn't take in this dialog.
                LaunchedEffect(Unit) { if (focusTotal) totalFocus.requestFocus() }
                // Sets the categories apart from the total and payday above.
                HorizontalDivider(Modifier.padding(vertical = 4.dp))
                // Only the categories scroll, so the total and the pool stay in view.
                Column(
                    Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(listScroll),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    drafts.forEachIndexed { i, draft ->
                        val spend = breakdown.categories[i]
                        key(draft.id) {
                            val rowModifier = Modifier.reorderable(reorder, draft.id)
                            val badgeModifier = Modifier
                                .clip(CircleShape)
                                .clickable(onClickLabel = "Change icon") { pickingIconFor = draft.id }
                            if (draft.id != editingId) {
                                CategorySummaryRow(draft.name, spend, nameErrors[i], badgeModifier, { editingId = draft.id }, rowModifier) {
                                    ReorderHandle(reorder, draft.id)
                                }
                            } else {
                                // Selected on opening, so typing replaces it, like the balance.
                                var amountField by remember { mutableStateOf(openingValue(draft.amount)) }
                                // Closes once focus settles elsewhere. Not before it first arrives, since the row starts
                                // unfocused, and not on the brief loss while focus moves between its own fields: the
                                // effect only sees where focus ends up by the next frame.
                                var rowFocused by remember { mutableStateOf(false) }
                                val hadFocus = remember { booleanArrayOf(false) }
                                LaunchedEffect(rowFocused) {
                                    if (rowFocused) hadFocus[0] = true else if (hadFocus[0] && editingId == draft.id) editingId = null
                                }
                                // Two lines, so the name keeps a usable width beside the icon and delete button.
                                Column(
                                    rowModifier.onFocusChanged { rowFocused = it.hasFocus },
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        InitialBadge(draft.name, spend.category.shownIcon, modifier = badgeModifier)
                                        OutlinedTextField(
                                            value = draft.name,
                                            onValueChange = { drafts[i] = draft.copy(name = it) },
                                            placeholder = { Text("Name") },
                                            isError = nameErrors[i] != null,
                                            supportingText = nameErrors[i]?.let { error -> { Text(error) } },
                                            singleLine = true,
                                            keyboardOptions = KeyboardOptions(
                                                capitalization = KeyboardCapitalization.Words,
                                                imeAction = ImeAction.Next,
                                            ),
                                            modifier = Modifier
                                                .weight(1f)
                                                .then(if (editName) Modifier.focusRequester(editFocus) else Modifier),
                                        )
                                        IconButton(onClick = { drafts.removeAt(i) }) {
                                            Icon(painterResource(R.drawable.ic_delete), contentDescription = "Delete category")
                                        }
                                    }
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        // Under the badge, so the amount lines up under the name. No drag handle: only closed rows
                                        // can be reordered.
                                        Spacer(Modifier.width(40.dp))
                                        MoneyField(
                                            amountField,
                                            {
                                                amountField = it
                                                // Text changes only: the field also reports when it loses focus,
                                                // even as its row is deleted, when [i] is another row's.
                                                if (it.text != draft.amount) drafts[i] = draft.copy(amount = it.text)
                                            },
                                            placeholder = "0",
                                            imeAction = ImeAction.Done,
                                            keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
                                            modifier = Modifier
                                                .width(128.dp)
                                                .then(if (editName) Modifier else Modifier.focusRequester(editFocus)),
                                        )
                                        spendNote(spend)?.let {
                                            Text(
                                                it,
                                                Modifier.weight(1f),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = if (spend.over) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    TextButton(onClick = {
                        val id = UUID.randomUUID().toString()
                        drafts += CategoryDraft(id, "", "", "")
                        editingId = id
                    }) {
                        Icon(painterResource(R.drawable.ic_add), contentDescription = null, Modifier.size(ButtonDefaults.IconSize))
                        Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                        Text("Add Category")
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { if (valid) onSave(categories.filterIndexed { i, _ -> !dropped[i] }, newTotal - total, payday) }, enabled = valid) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )

    LaunchedEffect(editingId) { if (editingId != null) editFocus.requestFocus() }

    val pickingIndex = drafts.indexOfFirst { it.id == pickingIconFor }
    if (pickingIndex >= 0) {
        IconPickerDialog(
            current = CategoryIcon.named(drafts[pickingIndex].icon),
            detected = CategoryIcon.detect(drafts[pickingIndex].name),
            onDismiss = { pickingIconFor = null },
            onPick = { icon ->
                drafts[pickingIndex] = drafts[pickingIndex].copy(icon = icon?.name.orEmpty())
                pickingIconFor = null
            },
        )
    }
}

/**
 * A category in the Edit Budget dialog while it isn't being edited: its allocation and spending, or its [error]. Tapping
 * it calls [onEdit]; the badge (with [badgeModifier]) still picks the icon, and [handle] drags it.
 */
@Composable
private fun CategorySummaryRow(
    name: String,
    spend: CategorySpend,
    error: String?,
    badgeModifier: Modifier,
    onEdit: () -> Unit,
    modifier: Modifier = Modifier,
    handle: @Composable () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        // A tile, like the balance card's categories, so neighboring rows don't run together. The handle stays
        // outside it, in line with the payday field.
        Row(
            Modifier
                .weight(1f)
                .clip(MaterialTheme.shapes.medium)
                .clickable(onClickLabel = "Edit category", onClick = onEdit)
                .breakdownTile(colors.surfaceContainerLow, 8.dp, 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            InitialBadge(name, spend.category.shownIcon, modifier = badgeModifier)
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        name.ifBlank { "Name" },
                        Modifier.weight(1f),
                        color = if (name.isBlank()) colors.onSurfaceVariant else colors.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(formatMoney(spend.category.allocated))
                }
                if (error != null) {
                    Text(error, style = MaterialTheme.typography.bodySmall, color = colors.error)
                } else {
                    spendNote(spend)?.let {
                        // Right-aligned under the allocation it's measured against, and fainter than the usual muted
                        // text so the name and amount lead. Overspending keeps its full error color.
                        Text(
                            it,
                            Modifier.fillMaxWidth(),
                            style = MaterialTheme.typography.bodySmall,
                            color = if (spend.over) colors.error else colors.onSurfaceVariant.copy(alpha = 0.7f),
                            textAlign = TextAlign.End,
                        )
                    }
                }
            }
        }
        handle()
    }
}

/**
 * What a category in the Edit Budget dialog has spent, with what's left or how far over; null while nothing is spent.
 * Nothing allocated means only tracked, as on the balance card.
 */
private fun spendNote(spend: CategorySpend): String? {
    if (spend.spent == 0L) return null
    return "${formatMoney(spend.spent)} spent" + when {
        spend.tracked -> ""
        else -> ", " + leftOrOver(spend.left).replaceFirstChar(Char::lowercase)
    }
}

/** The payday field's width, which the month's dates under it share. */
private val paydayWidth = 112.dp

/**
 * Home's payday picker in the Edit Budget dialog; see [BudgetStore.budgetMonth]. A month-style grid rather than a list,
 * so any day is one tap away without scrolling.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PaydayField(day: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    var expanded by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }, modifier = modifier) {
        OutlinedTextField(
            value = ordinal(day),
            onValueChange = {},
            readOnly = true,
            singleLine = true,
            label = { Text("Payday") },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
            modifier = Modifier
                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                .fillMaxWidth(),
        )
        // Wider than the field, to fit a week per row.
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }, matchAnchorWidth = false) {
            Column(Modifier.padding(horizontal = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                (1..31).chunked(7).forEach { week ->
                    Row {
                        week.forEach {
                            val selected = it == day
                            Box(
                                Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .then(if (selected) Modifier.background(colors.secondaryContainer) else Modifier)
                                    .selectable(selected, role = Role.RadioButton) {
                                        onSelect(it)
                                        expanded = false
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text("$it", color = if (selected) colors.onSecondaryContainer else colors.onSurface)
                            }
                        }
                    }
                }
                Text(
                    "29th to 31st fall on the last day of shorter months.",
                    // The grid's width, so the note wraps instead of widening the menu.
                    Modifier
                        .width(280.dp)
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
            }
        }
    }
}

internal fun ordinal(day: Int) = "$day" + if (day in 11..13) "th" else when (day % 10) {
    1 -> "st"
    2 -> "nd"
    3 -> "rd"
    else -> "th"
}

/**
 * Picks a category's icon; [current] is its override, and null (Automatic) goes back to detecting it from the name.
 * While on Automatic, the [detected] icon is outlined, so it shows as current without looking picked.
 */
@Composable
private fun IconPickerDialog(current: CategoryIcon?, detected: CategoryIcon?, onDismiss: () -> Unit, onPick: (CategoryIcon?) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val outlined = if (current == null) detected else null
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Category Icon") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (outlined != null) {
                    Text("Outlined: picked automatically from the name.", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                }
                CategoryIcon.sections.forEach { (title, icons) ->
                    Text(title, Modifier.padding(top = 12.dp, bottom = 4.dp), style = MaterialTheme.typography.labelLarge, color = colors.primary)
                    FlowRow {
                        icons.forEach { icon ->
                            val selected = icon == current
                            IconButton(
                                onClick = { onPick(icon) },
                                modifier = when {
                                    selected -> Modifier.background(colors.secondaryContainer, CircleShape)
                                    icon == outlined -> Modifier.border(1.dp, colors.outline, CircleShape)
                                    else -> Modifier
                                },
                            ) {
                                Icon(
                                    painterResource(icon.drawable),
                                    contentDescription = icon.label,
                                    tint = if (selected) colors.onSecondaryContainer else LocalContentColor.current,
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onPick(null) }) { Text("Automatic") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
