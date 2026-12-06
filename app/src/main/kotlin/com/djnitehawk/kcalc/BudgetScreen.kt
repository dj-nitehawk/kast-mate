package com.djnitehawk.kcalc

import android.Manifest
import android.content.ComponentName
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxDefaults
import androidx.compose.material3.SwipeToDismissBoxState
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.toMutableStateList
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.UUID
import kotlin.math.abs
import kotlin.math.roundToLong

// Fits descenders on the second line (e.g. a travel category's "g").
private val rowHeight = 64.dp
private val dayHeaderFormat = DateTimeFormatter.ofPattern("EEE, MMM d")
private val dayHeaderYearFormat = DateTimeFormatter.ofPattern("EEE, MMM d, yyyy")
private val dayFormat = DateTimeFormatter.ofPattern("MMM d")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BudgetScreen(
    store: BudgetStore,
    calc: CalcStore,
    snackbarHostState: SnackbarHostState,
    scrollToId: String?,
    onScrolled: () -> Unit,
    addingExpense: Boolean,
    onAddingDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var showingBreakdown by rememberSaveable { mutableStateOf(false) }
    var confirmingClear by rememberSaveable { mutableStateOf(false) }
    var editingCategories by rememberSaveable { mutableStateOf(false) }
    var editingId by rememberSaveable { mutableStateOf<String?>(null) }
    // Editing a KAST import just to pick its category, so no keyboard.
    var pickingCategory by rememberSaveable { mutableStateOf(false) }
    // KAST imports whose category pickers wait for an open dialog to close, so dialogs don't stack. Oldest first.
    var pendingPicks by rememberSaveable { mutableStateOf(listOf<String>()) }
    // The week (by start, so a payday change or a new month can't move it onto another, maybe upcoming, week) or
    // category picked in the balance card's breakdown, whose expenses alone show in the log.
    var filterWeek by rememberSaveable { mutableStateOf<LocalDate?>(null) }
    var filterCategory by rememberSaveable { mutableStateOf<String?>(null) }
    fun showAll() {
        filterWeek = null
        filterCategory = null
    }
    var menuOpen by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    // Outlives this tab, so switching tabs doesn't drop a pending Undo.
    val activityScope = LocalLifecycleOwner.current.lifecycleScope
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    // Prompts need permission to post notifications, then the user grants access to read KAST's.
    val notificationAccess = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        // Before Android 13 there is no such permission and the request always reports denied.
        val intent = if (granted || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS).putExtra(
                Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME,
                ComponentName(context, KastListener::class.java).flattenToString(),
            )
        } else {
            // Without it prompts are silently dropped, and Android stops asking after two denials.
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        }
        context.startActivity(intent)
    }

    // Brings an expense added from outside this screen (a KAST prompt) into view.
    LaunchedEffect(scrollToId) {
        if (scrollToId == null) return@LaunchedEffect
        if (store.categories.isNotEmpty()) pendingPicks += scrollToId
        // Unfiltered, so the expense is in the log where logIndex expects it.
        showAll()
        val index = logIndex(store.expenses, scrollToId)
        // One item up, so the row isn't hidden under its sticky day header.
        if (index >= 0) listState.animateScrollToItem(index - 1)
        onScrolled()
    }

    val editing = store.expenses.find { it.id == editingId }
    val dialogOpen = editingCategories || confirmingClear || addingExpense || editing != null
    LaunchedEffect(pendingPicks, dialogOpen) {
        if (pendingPicks.isEmpty() || dialogOpen) return@LaunchedEffect
        editingId = pendingPicks.first()
        pickingCategory = true
        pendingPicks = pendingPicks.drop(1)
    }

    // Keeps the rate behind the foreign amounts fresh, as the calculator tabs do.
    LifecycleResumeEffect(calc.currency) {
        calc.refreshRate(force = false)
        onPauseOrDispose {}
    }

    val today = LocalDate.now()
    val weeks = if (store.travel) null else store.weeklyBreakdown(today)
    val categories = if (store.categories.isNotEmpty()) store.categoryBreakdown(today = today) else null
    // Home with categories swipes between the weekly and category breakdowns. Not inside the card's
    // AnimatedVisibility, so collapsing the card keeps the page.
    val pager = rememberPagerState { if (weeks != null && categories != null) 2 else 1 }
    // The card's long press, which its tappable tiles pass on.
    val editBudget = { editingCategories = true }
    val pickedWeek = weeks?.withIndex()?.find { it.value.start == filterWeek }
    // Only this month's at home, as the breakdown counts them. Null once its category is deleted.
    val pickedCategory = categories?.categories?.find { it.category.id == filterCategory }
    // Collapsing the card or swiping to the other page hides the pick, so the log shouldn't stay filtered by it.
    LaunchedEffect(showingBreakdown, pager.settledPage) {
        if (!showingBreakdown || pager.settledPage != 0) filterWeek = null
        if (!showingBreakdown || pager.settledPage != pager.pageCount - 1) filterCategory = null
    }

    fun delete(expense: Expense) {
        if (!store.deleteExpense(expense)) return
        haptics.performHapticFeedback(HapticFeedbackType.Confirm)
        // Replace any snackbar still showing; only the latest deletion can be undone.
        snackbarHostState.currentSnackbarData?.dismiss()
        activityScope.launch {
            val result = snackbarHostState.showSnackbar(
                "Deleted ${formatMoney(expense.cents)} expense",
                actionLabel = "Undo",
                duration = SnackbarDuration.Long, // 10 s; the default with an action is Indefinite
            )
            if (result == SnackbarResult.ActionPerformed) store.restoreExpense(expense)
        }
    }

    Column(modifier) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            TopAppBar(
                title = { Text(if (store.travel) "Travel Budget" else "Budget") },
                actions = {
                    Box {
                        IconButton(onClick = { menuOpen = true }) {
                            Icon(painterResource(R.drawable.ic_more_vert), contentDescription = "Menu")
                        }
                        OverflowMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            OverflowMenuItem(
                                if (store.travel) "Switch to Home" else "Switch to Travel",
                                if (store.travel) R.drawable.ic_home else R.drawable.ic_flight,
                                onClick = {
                                    menuOpen = false
                                    // A pending Undo would restore the entry into the other ledger.
                                    snackbarHostState.currentSnackbarData?.dismiss()
                                    // The pick belongs to this ledger, and the pager settling elsewhere may not clear it.
                                    showAll()
                                    store.switchMode(calc.currency.name)
                                        ?.let { name -> Currency.entries.find { it.name == name } }
                                        ?.takeIf { it != calc.currency }
                                        ?.let(calc::selectCurrency)
                                    scope.launch { listState.scrollToItem(0) }
                                },
                            )
                            OverflowMenuItem(
                                "Edit Budget",
                                R.drawable.ic_tune,
                                onClick = {
                                    menuOpen = false
                                    editingCategories = true
                                },
                            )
                            OverflowMenuItem(
                                "KAST Notifications",
                                R.drawable.ic_notifications,
                                onClick = {
                                    menuOpen = false
                                    notificationAccess.launch(Manifest.permission.POST_NOTIFICATIONS)
                                },
                            )
                            HorizontalDivider(Modifier.padding(vertical = 4.dp))
                            OverflowMenuItem(
                                "Clear All",
                                R.drawable.ic_delete,
                                onClick = {
                                    menuOpen = false
                                    confirmingClear = true
                                },
                                destructive = true,
                            )
                        }
                    }
                },
            )
            // Today's date, centered on the whole bar rather than in the start-aligned title slot. Home only: Travel's
            // longer title would run into it.
            if (!store.travel) {
                Text(dateLabel(today), color = MaterialTheme.colorScheme.outline, style = MaterialTheme.typography.bodyLarge)
            }
        }
        ExpenseLog(
            store,
            pickedWeek?.value?.expenses ?: pickedCategory?.expenses ?: store.expenses,
            calc,
            listState,
            onDelete = ::delete,
            onEdit = {
                editingId = it.id
                pickingCategory = false
            },
            modifier = Modifier.weight(1f),
        ) {
            Card(
                Modifier
                    .padding(horizontal = 16.dp)
                    .fillMaxWidth(),
            ) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .combinedClickable(
                            // Edits the balance with the categories, so it can't drop below what they claim.
                            onLongClick = editBudget,
                            onClick = { showingBreakdown = !showingBreakdown },
                        )
                        .padding(top = 16.dp, bottom = if (weeks == null && categories == null) 16.dp else 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text("Remaining", style = MaterialTheme.typography.labelLarge)
                    Balance(store.balance, calc)
                    // Home: this month's budget is what's left plus what was spent this month, as in the weekly breakdown.
                    // Travel: the whole log is the trip, so it's what's left plus everything spent.
                    val spent = weeks?.sumOf { it.spent } ?: store.expenses.sumOf { it.cents }
                    val budget = store.balance + spent
                    if (budget > 0) {
                        SpendBar(spent, budget, Modifier.padding(start = 24.dp, end = 24.dp, top = 16.dp, bottom = 8.dp))
                        Text(
                            "${formatMoney(spent)} of ${formatMoney(budget)} spent ${if (weeks == null) "this trip" else "this month"}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (weeks != null || categories != null) {
                        AnimatedVisibility(showingBreakdown) {
                            Column(Modifier.padding(top = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                // Sized to the target page, so a short page doesn't leave a gap. While swiping, the
                                // incoming page is clipped to that height and only grows once the swipe is decided.
                                val pageHeights = remember { mutableStateMapOf<Int, Int>() }
                                HorizontalPager(
                                    pager,
                                    Modifier
                                        .animateContentSize()
                                        .layout { measurable, constraints ->
                                            val placeable = measurable.measure(constraints)
                                            val height = pageHeights[pager.targetPage] ?: placeable.height
                                            layout(placeable.width, constraints.constrainHeight(height)) { placeable.place(0, 0) }
                                        },
                                    verticalAlignment = Alignment.Top,
                                ) { page ->
                                    Column(
                                        Modifier
                                            .onSizeChanged { pageHeights[page] = it.height }
                                            .padding(horizontal = 12.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        if (page == 0 && weeks != null) {
                                            if (pickedWeek != null) {
                                                val (index, week) = pickedWeek
                                                WeekSummary(index + 1, week, today, calc, editBudget, picked = true, onClick = { filterWeek = null })
                                            } else {
                                                weeks.forEachIndexed { index, week ->
                                                    // Nothing to list for a week with no spending.
                                                    val pick = { filterWeek = week.start }.takeIf { week.expenses.isNotEmpty() }
                                                    WeekSummary(index + 1, week, today, calc, editBudget, onClick = pick)
                                                }
                                            }
                                        } else {
                                            categories?.let { CategoryBreakdownList(it, pickedCategory, calc, editBudget, onPick = { id -> filterCategory = id }) }
                                        }
                                    }
                                }
                                if (pager.pageCount > 1) PageDots(pager, Modifier.padding(top = 12.dp))
                            }
                        }
                        val chevronTurn by animateFloatAsState(if (showingBreakdown) 180f else 0f)
                        val what = when {
                            categories == null -> "weekly breakdown"
                            weeks == null -> "categories"
                            else -> "breakdown"
                        }
                        Icon(
                            painterResource(R.drawable.ic_expand_more),
                            contentDescription = if (showingBreakdown) "Hide $what" else "Show $what",
                            modifier = Modifier.rotate(chevronTurn),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            Text(
                when {
                    pickedWeek != null -> "Week ${pickedWeek.index + 1} expenses"
                    pickedCategory == null -> "Recent expenses"
                    store.travel -> "${pickedCategory.category.name} expenses"
                    else -> "${pickedCategory.category.name} expenses this month"
                },
                Modifier.padding(horizontal = 16.dp),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }

    if (addingExpense) {
        ExpenseDialog(
            expense = null,
            categories = store.categories,
            onDismiss = onAddingDone,
            onSave = { cents, description, category ->
                store.addExpense(cents, description, calc.expenseRate, category = category)
                // Unfiltered unless the new expense fits the filter, so it shows. A picked week has started, so it
                // fits today's expense unless it has ended.
                if (pickedWeek != null && pickedWeek.value.end < today) filterWeek = null
                if (category != filterCategory) filterCategory = null
                haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                onAddingDone()
                scope.launch { listState.animateScrollToItem(0) }
            },
        )
    }

    editing?.let { expense ->
        // Keyed, so the fields reset if another expense takes over the dialog.
        key(expense.id) {
            ExpenseDialog(
                expense,
                categories = store.categories,
                onDismiss = { editingId = null },
                onSave = { cents, description, category ->
                    store.updateExpense(expense, cents, description, category)
                    editingId = null
                },
                pickingCategory = pickingCategory,
            )
        }
    }

    if (editingCategories) {
        CategoriesDialog(
            store,
            onDismiss = { editingCategories = false },
            onSave = { categories, totalChange, payday ->
                store.updateCategories(categories, totalChange)
                if (!store.travel) store.updatePayday(payday)
                editingCategories = false
            },
        )
    }

    if (confirmingClear) {
        AlertDialog(
            onDismissRequest = { confirmingClear = false },
            title = { Text("Clear All Entries?") },
            text = {
                val categories = if (store.travel && store.categories.isNotEmpty()) " Categories stay, with nothing allocated." else ""
                Text("This deletes every ${if (store.travel) "travel " else ""}expense and resets the balance to ${formatMoney(0)}.$categories")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        store.clearAll()
                        snackbarHostState.currentSnackbarData?.dismiss()
                        confirmingClear = false
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) { Text("Clear") }
            },
            dismissButton = { TextButton(onClick = { confirmingClear = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun ExpenseLog(
    store: BudgetStore,
    expenses: List<Expense>,
    calc: CalcStore,
    listState: LazyListState,
    onDelete: (Expense) -> Unit,
    onEdit: (Expense) -> Unit,
    modifier: Modifier = Modifier,
    header: @Composable ColumnScope.() -> Unit,
) {
    val today = LocalDate.now()
    val categoriesById = store.categories.associateBy { it.id }
    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxWidth(),
        // Lets the last row scroll clear of MainActivity's + button (56dp plus its 16dp margin).
        contentPadding = PaddingValues(bottom = 72.dp),
    ) {
        // Scrolls with the log, so an expanded balance card can't push the log off screen.
        item(key = "header") {
            Column(Modifier.padding(bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = header)
        }
        if (store.expenses.isEmpty()) {
            item {
                Column(
                    Modifier.fillParentMaxWidth().padding(horizontal = 32.dp, vertical = 48.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text("No expenses yet", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        "Tap + to add one, or turn on KAST Notifications in the ⋮ menu.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
        // Keep in step with logIndex.
        expenses.groupBy { it.day() }.forEach { (day, dayExpenses) ->
            stickyHeader(key = day.toString()) { DayHeader(day, today, dayExpenses.sumOf { it.cents }) }
            items(dayExpenses, key = { it.id }) { expense ->
                ExpenseRow(
                    expense,
                    categoriesById[expense.category],
                    calc,
                    onDelete = { onDelete(expense) },
                    onEdit = { onEdit(expense) },
                    Modifier.animateItem(),
                )
            }
        }
    }
}

/** Position of the expense [id] in [ExpenseLog], counting its header and the day headers, or -1. */
private fun logIndex(expenses: List<Expense>, id: String): Int {
    var index = 1
    var day: LocalDate? = null
    for (expense in expenses) {
        if (expense.day() != day) {
            day = expense.day()
            index++
        }
        if (expense.id == id) return index
        index++
    }
    return -1
}

@Composable
private fun DayHeader(day: LocalDate, today: LocalDate, total: Long) {
    val label = when (day) {
        today -> "Today"
        today.minusDays(1) -> "Yesterday"
        else -> (if (day.year == today.year) dayHeaderFormat else dayHeaderYearFormat).format(day)
    }
    Row(
        Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.background) // opaque, as rows scroll under it
            .padding(horizontal = 16.dp, vertical = 6.dp),
    ) {
        val style = MaterialTheme.typography.labelLarge
        val color = MaterialTheme.colorScheme.onSurfaceVariant
        Text(label, Modifier.weight(1f), style = style, color = color)
        // The day's spending, unsigned like the breakdown's "spent" totals.
        Text(formatMoney(total), style = style, color = color)
    }
}

/** KAST sends merchant names in capitals; shows those in title case. Other text is left as typed. */
private fun displayName(description: String): String {
    if (description.isBlank()) return "Expense"
    if (description != description.uppercase() || description == description.lowercase()) return description
    return description.lowercase().split(' ').joinToString(" ") { it.replaceFirstChar(Char::titlecase) }
}

/**
 * A circle with [icon], or else the name's first letter, colored by name so a merchant or category always looks the
 * same.
 */
@Composable
private fun InitialBadge(name: String, icon: CategoryIcon? = null, size: Dp = 40.dp, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val (container, content) = when (name.lowercase().hashCode().mod(3)) {
        0 -> colors.primaryContainer to colors.onPrimaryContainer
        1 -> colors.secondaryContainer to colors.onSecondaryContainer
        else -> colors.tertiaryContainer to colors.onTertiaryContainer
    }
    Box(modifier.size(size).background(container, CircleShape), contentAlignment = Alignment.Center) {
        if (icon != null) {
            Icon(painterResource(icon.drawable), contentDescription = null, Modifier.size(size * 0.55f), tint = content)
        } else {
            val initial = name.firstOrNull { it.isLetter() } ?: name.firstOrNull { it.isDigit() }
            Text(initial?.uppercase() ?: "$", style = MaterialTheme.typography.titleMedium, color = content)
        }
    }
}

/** [target] cents, counting toward each new value instead of jumping to it. */
@Composable
private fun animatedCents(target: Long): Long {
    var shown by remember { mutableLongStateOf(target) }
    LaunchedEffect(target) {
        val start = shown
        animate(0f, 1f, animationSpec = tween(500)) { fraction, _ -> shown = start + ((target - start) * fraction).roundToLong() }
        shown = target
    }
    return shown
}

/** The animated balance in USD and locally. Its own scope, so animation frames don't recompose the whole card. */
@Composable
private fun Balance(cents: Long, calc: CalcStore) {
    val shown = animatedCents(cents)
    val color = if (cents < 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
    Text(formatMoney(shown), style = MaterialTheme.typography.displaySmall, color = color)
    LocalAmount(calc.localAmount(shown, spendable = true), MaterialTheme.typography.bodyMedium)
}

@Composable
private fun ExpenseRow(
    expense: Expense,
    category: Category?,
    calc: CalcStore,
    onDelete: () -> Unit,
    onEdit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // Not rememberSwipeToDismissBoxState(): its state is saved per item key, so a row restored by
    // Undo would come back already dismissed and delete itself again.
    val threshold = SwipeToDismissBoxDefaults.positionalThreshold
    val state = remember { SwipeToDismissBoxState(SwipeToDismissBoxValue.Settled, threshold) }
    val name = displayName(expense.description)
    SwipeToDismissBox(
        state = state,
        modifier = modifier,
        onDismiss = { onDelete() },
        backgroundContent = {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.errorContainer)
                    .padding(horizontal = 24.dp),
                contentAlignment = if (state.dismissDirection == SwipeToDismissBoxValue.StartToEnd) Alignment.CenterStart else Alignment.CenterEnd,
            ) {
                Icon(
                    painterResource(R.drawable.ic_delete),
                    contentDescription = "Delete",
                    tint = MaterialTheme.colorScheme.onErrorContainer,
                )
            }
        },
    ) {
        ListItem(
            modifier = Modifier
                .height(rowHeight)
                .clickable(onClick = onEdit),
            // Square, so the swipe background doesn't show at the corners.
            shapes = ListItemDefaults.shapes(shape = RectangleShape),
            // The category's badge when it has one, so rows match the breakdown; else the merchant's initial.
            leadingContent = { if (category != null) InitialBadge(category.name, category.shownIcon) else InitialBadge(name) },
            supportingContent = {
                val time = clock(expense.time)
                Text(if (category == null) time else "$time · ${category.name}", maxLines = 1, overflow = TextOverflow.Ellipsis)
            },
            trailingContent = {
                Column(horizontalAlignment = Alignment.End) {
                    Text("\u2212" + formatMoney(expense.cents), style = MaterialTheme.typography.titleMedium)
                    LocalAmount(calc.localAmount(expense)?.let { "\u2212$it" })
                }
            },
        ) {
            Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** A [CalcStore.localAmount], muted and small so it stays secondary to the USD amount. Shows nothing without one. */
@Composable
private fun LocalAmount(text: String?, style: TextStyle = MaterialTheme.typography.bodySmall) {
    if (text != null) Text(text, style = style, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** How much of [budget] is spent; turns red once it's overspent. */
@Composable
private fun SpendBar(spent: Long, budget: Long, modifier: Modifier = Modifier) {
    val color = if (spent > budget) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
    LinearProgressIndicator(
        // Nothing allotted and nothing spent (e.g. a new travel category) is empty, not full.
        progress = { if (budget > 0) (spent.toFloat() / budget).coerceIn(0f, 1f) else if (spent == 0L && budget == 0L) 0f else 1f },
        modifier = modifier.fillMaxWidth(),
        color = color,
        // Translucent, so the track shows on any background (the default vanishes on the current week's).
        trackColor = color.copy(alpha = 0.24f),
        drawStopIndicator = {},
    )
}

/** "Dec 1-8", naming the end's month only when the range crosses into the next one. */
internal fun dayRange(start: LocalDate, end: LocalDate): String {
    val endText = if (end.month == start.month) "${end.dayOfMonth}" else dayFormat.format(end)
    return "${dayFormat.format(start)}-$endText"
}

/**
 * A week in the balance card's breakdown: just its allowance before it starts, then progress and what's left or saved.
 * [onClick] makes a started week tappable, and [picked] outlines it as the one filtering the log.
 */
@Composable
private fun WeekSummary(
    number: Int,
    week: BudgetWeek,
    today: LocalDate,
    calc: CalcStore,
    onLongClick: () -> Unit,
    picked: Boolean = false,
    onClick: (() -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    val label = "Week $number · ${dayRange(week.start, week.end)}"
    if (week.start > today) {
        BreakdownLine(label, formatMoney(week.allotment), calc.localAmount(week.allotment, spendable = true), tile = true)
        return
    }
    val current = today <= week.end
    val left = week.allotment - week.spent
    Column(
        Modifier
            .fillMaxWidth()
            .pickable(picked, onClick, onLongClick)
            // Highlighted for this week, else the neutral tile categories use, so weeks don't run together.
            .breakdownTile(if (current) colors.secondaryContainer else colors.surfaceContainerLow),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, color = colors.onSurface)
            if (current) Text("This week", style = MaterialTheme.typography.labelMedium, color = colors.primary)
        }
        SpendProgress(
            week.spent,
            week.allotment,
            calc.localAmount(week.expenses),
            left,
            when {
                left < 0 -> "Over by ${formatMoney(-left)}"
                current -> "${formatMoney(left)} left"
                else -> "Saved ${formatMoney(left)}"
            },
            if (left < 0) colors.error else if (current) colors.onSurface else colors.primary,
            calc,
        )
    }
}


/**
 * The balance card's category breakdown: each category (most spent first, ties in saved order), then spending in
 * none, then the unallocated pool. Tapping a category with spending picks it through [onPick], leaving only [picked]
 * until it is tapped again.
 */
@Composable
private fun CategoryBreakdownList(
    breakdown: CategoryBreakdown,
    picked: CategorySpend?,
    calc: CalcStore,
    onLongClick: () -> Unit,
    onPick: (String?) -> Unit,
) {
    if (picked != null) {
        CategorySummary(picked, calc, onLongClick, picked = true, onClick = { onPick(null) })
        return
    }
    breakdown.categories.sortedByDescending { it.spent }.forEach { spend ->
        // Nothing to list for a category with no spending.
        CategorySummary(spend, calc, onLongClick, onClick = { onPick(spend.category.id) }.takeIf { spend.expenses.isNotEmpty() })
    }
    if (breakdown.uncategorized.isNotEmpty()) {
        BreakdownLine(
            "Uncategorized",
            "${formatMoney(breakdown.uncategorized.sumOf { it.cents })} spent",
            calc.localAmount(breakdown.uncategorized),
        )
    }
    BreakdownLine(
        "Unallocated",
        formatMoney(breakdown.unallocated),
        calc.localAmount(breakdown.unallocated, spendable = true),
        error = breakdown.unallocated < 0,
    )
}

/**
 * A category: progress, then what's left of its allocation or how far over it is. One with nothing allocated is
 * only tracked, so it shows what was spent, like Uncategorized, rather than overspending. [onClick] makes it tappable,
 * and [picked] outlines it as the one filtering the log.
 */
@Composable
private fun CategorySummary(
    spend: CategorySpend,
    calc: CalcStore,
    onLongClick: () -> Unit,
    picked: Boolean = false,
    onClick: (() -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    val left = spend.left
    Column(
        Modifier
            .fillMaxWidth()
            .pickable(picked, onClick, onLongClick)
            // A tile like the current week's, in a neutral tone, so neighboring categories don't run together.
            .breakdownTile(colors.surfaceContainerLow),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            InitialBadge(spend.category.name, spend.category.shownIcon, size = 28.dp)
            Text(
                spend.category.name,
                Modifier.weight(1f),
                style = MaterialTheme.typography.titleSmall,
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (spend.tracked) {
                Column(horizontalAlignment = Alignment.End) {
                    Text("${formatMoney(spend.spent)} spent", style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                    LocalAmount(calc.localAmount(spend.expenses))
                }
            }
        }
        if (!spend.tracked) {
            SpendProgress(
                spend.spent,
                spend.category.allocated,
                calc.localAmount(spend.expenses),
                left,
                if (spend.over) "Over by ${formatMoney(-left)}" else "${formatMoney(left)} left",
                if (spend.over) colors.error else colors.onSurface,
                calc,
            )
        }
    }
}

/**
 * A breakdown tile's progress: the bar, then [spent] of [budget] and [leftText] (what's [left], over, or saved), each
 * with its local amount.
 */
@Composable
private fun SpendProgress(spent: Long, budget: Long, spentLocal: String?, left: Long, leftText: String, leftColor: Color, calc: CalcStore) {
    SpendBar(spent, budget)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.weight(1f)) {
            // Wraps when long, the no-break space keeping "of" with its amount: "$2,280.00" / "of $250.00".
            Text(
                "${formatMoney(spent)} of\u00A0${formatMoney(budget)}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            LocalAmount(spentLocal)
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(leftText, style = MaterialTheme.typography.bodyMedium, color = leftColor)
            // Overspending is money already charged, so no fee comes off it.
            LocalAmount(calc.localAmount(abs(left), spendable = left >= 0))
        }
    }
}

/** The rounded tile a breakdown entry sits on, so neighboring entries don't run together. */
@Composable
private fun Modifier.breakdownTile(color: Color) =
    background(color, MaterialTheme.shapes.medium).padding(horizontal = 12.dp, vertical = 10.dp)

/**
 * Lets a breakdown tile be tapped to filter the log by it, or once [picked], to show everything again. Picked shows as
 * an outline rather than a fill, since any container fill hides the badges colored like it. A tappable tile would
 * swallow the card's long press, so it takes [onLongClick] too.
 */
@Composable
private fun Modifier.pickable(picked: Boolean, onClick: (() -> Unit)?, onLongClick: () -> Unit): Modifier {
    if (onClick == null) return this
    val shape = MaterialTheme.shapes.medium
    return clip(shape)
        .then(if (picked) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, shape) else Modifier)
        .semantics { selected = picked }
        .combinedClickable(
            onClickLabel = if (picked) "Show all expenses" else "Show only these expenses",
            onLongClick = onLongClick,
            onClick = onClick,
        )
}

/**
 * A muted breakdown entry with nothing to track progress against: a label and an amount with its local amount. [tile]
 * sets it on the neutral tile, for upcoming weeks among the other weeks' tiles.
 */
@Composable
private fun BreakdownLine(label: String, amount: String, local: String?, error: Boolean = false, tile: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .then(if (tile) Modifier.breakdownTile(colors.surfaceContainerLow) else Modifier.padding(horizontal = 12.dp, vertical = 4.dp)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, color = colors.onSurfaceVariant)
        Column(horizontalAlignment = Alignment.End) {
            Text(amount, style = MaterialTheme.typography.bodyMedium, color = if (error) colors.error else colors.onSurfaceVariant)
            LocalAmount(local)
        }
    }
}

/** Which of the balance card's breakdown pages is in view. */
@Composable
private fun PageDots(pager: PagerState, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier.semantics { contentDescription = "Page ${pager.currentPage + 1} of ${pager.pageCount}" },
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        repeat(pager.pageCount) {
            val color = if (it == pager.currentPage) colors.primary else colors.onSurfaceVariant.copy(alpha = 0.38f)
            Box(Modifier.size(6.dp).background(color, CircleShape))
        }
    }
}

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
private fun CategoriesDialog(
    store: BudgetStore,
    onDismiss: () -> Unit,
    onSave: (categories: List<Category>, totalChange: Long, payday: Int) -> Unit,
) {
    val home = !store.travel
    var payday by rememberSaveable { mutableIntStateOf(store.payday) }
    // As at opening, like the field: a KAST Add while the dialog is open moves the balance, and saving must keep that.
    val total = rememberSaveable { if (home) store.balance else store.balance + store.expenses.sumOf { it.cents } }
    // Without categories, home's balance is focused and selected, since retyping it is the only edit there. With them,
    // the dialog may be opened for a category instead, so it opens without the keyboard.
    val focusTotal = remember { home && store.categories.isEmpty() }
    var totalText by rememberSaveable(stateSaver = TextFieldValue.Saver) {
        val text = if (total >= 0) moneyInputText(total) else ""
        mutableStateOf(TextFieldValue(text, TextRange(if (focusTotal) 0 else text.length, text.length)))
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

    // Drag to reorder: the dragged row, its offset from its slot, and how far the finger has moved.
    val listScroll = rememberScrollState()
    var draggingId by remember { mutableStateOf<String?>(null) }
    var dragOffset by remember { mutableFloatStateOf(0f) }
    var fingerMoved by remember { mutableFloatStateOf(0f) }
    val rowHeights = remember { mutableMapOf<String, Int>() }
    val gap = with(LocalDensity.current) { 8.dp.toPx() }
    val autoScrollStep = with(LocalDensity.current) { 4.dp.toPx() }

    // Swaps the dragged row with a neighbor once it is halfway past it, keeping it under the finger.
    fun dragBy(delta: Float) {
        dragOffset += delta
        val i = drafts.indexOfFirst { it.id == draggingId }
        if (i < 0) return
        val below = drafts.getOrNull(i + 1)?.let { (rowHeights[it.id] ?: 0) + gap }
        val above = drafts.getOrNull(i - 1)?.let { (rowHeights[it.id] ?: 0) + gap }
        if (below != null && dragOffset > below / 2) {
            drafts.add(i + 1, drafts.removeAt(i))
            dragOffset -= below
        } else if (above != null && dragOffset < -above / 2) {
            drafts.add(i - 1, drafts.removeAt(i))
            dragOffset += above
        }
    }

    // Narrow, so the category's tile gets the room, with the dots pushed to the right edge, in line with the payday
    // field's border. The glyph's dots end 7dp inside its 24dp box, so centered in 16dp they'd end 3dp short.
    @Composable
    fun DragHandle(id: String) {
        Box(
            Modifier
                .size(width = 16.dp, height = 40.dp)
                .pointerInput(id) {
                    detectVerticalDragGestures(
                        onDragStart = {
                            draggingId = id
                            dragOffset = 0f
                            fingerMoved = 0f
                        },
                        onDragEnd = { draggingId = null },
                        onDragCancel = { draggingId = null },
                    ) { change, delta ->
                        change.consume()
                        fingerMoved += delta
                        dragBy(delta)
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painterResource(R.drawable.ic_drag_indicator),
                contentDescription = "Drag to reorder",
                // Full size, overflowing the narrow box rather than shrunk into it.
                Modifier
                    .offset(x = 3.dp)
                    .requiredSize(24.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    val newTotal = parseMoney(totalText.text)
    val categories = drafts.map { Category(it.id, it.name.trim(), parseMoney(it.amount) ?: 0, it.icon.ifEmpty { null }) }
    val balance = store.balance + (newTotal ?: total) - total
    val breakdown = store.categoryBreakdown(categories, balance, payday = payday)
    val pool = breakdown.unallocated
    // Only allocations can block a save. Overspending, a new budget month, or a trip total set below what's spent can
    // push the pool negative on its own; that stays savable as long as allocations don't claim any of it or deepen the
    // shortfall. The saved state is measured in the draft payday's month, since moving the payday is like a new month.
    val overallocated = pool < 0 && pool < balance && pool < store.categoryBreakdown(payday = payday).unallocated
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
                    OutlinedTextField(
                        value = totalText,
                        onValueChange = { if (isMoneyInput(it.text)) totalText = it },
                        label = { Text(if (home) "Remaining balance" else "Trip total") },
                        prefix = { Text("$") },
                        isError = overallocated,
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next),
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
                            val rowModifier = Modifier
                                .onSizeChanged { rowHeights[draft.id] = it.height }
                                .zIndex(if (draft.id == draggingId) 1f else 0f)
                                .graphicsLayer { translationY = if (draft.id == draggingId) dragOffset else 0f }
                            val badgeModifier = Modifier
                                .clip(CircleShape)
                                .clickable(onClickLabel = "Change icon") { pickingIconFor = draft.id }
                            if (draft.id != editingId) {
                                CategorySummaryRow(draft.name, spend, nameErrors[i], badgeModifier, { editingId = draft.id }, rowModifier) {
                                    DragHandle(draft.id)
                                }
                            } else {
                                // Selected on opening, so typing replaces it, like the balance.
                                var amountField by remember { mutableStateOf(TextFieldValue(draft.amount, TextRange(0, draft.amount.length))) }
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
                                        OutlinedTextField(
                                            value = amountField,
                                            onValueChange = {
                                                if (isMoneyInput(it.text)) {
                                                    amountField = it
                                                    // Text changes only: the field also reports when it loses focus,
                                                    // even as its row is deleted, when [i] is another row's.
                                                    if (it.text != draft.amount) drafts[i] = draft.copy(amount = it.text)
                                                }
                                            },
                                            placeholder = { Text("0") },
                                            prefix = { Text("$") },
                                            singleLine = true,
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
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

    // Scrolls while the dragged row is pushed past an edge of the list, so it can reach rows out of view. Waits for
    // the finger to move that way, so grabbing a partly hidden row doesn't scroll on its own.
    LaunchedEffect(draggingId) {
        val id = draggingId ?: return@LaunchedEffect
        while (true) {
            val index = drafts.indexOfFirst { it.id == id }
            if (index < 0) break
            val top = drafts.take(index).sumOf { rowHeights[it.id] ?: 0 } + gap * index + dragOffset - listScroll.value
            val bottom = top + (rowHeights[id] ?: 0)
            val viewport = listScroll.viewportSize
            val step = when {
                top < 0 && bottom <= viewport && fingerMoved < 0 -> -autoScrollStep
                bottom > viewport && top >= 0 && fingerMoved > 0 -> autoScrollStep
                else -> 0f
            }
            if (step != 0f) dragBy(listScroll.scrollBy(step))
            withFrameNanos { }
        }
    }

    val pickingIndex = drafts.indexOfFirst { it.id == pickingIconFor }
    if (pickingIndex >= 0) {
        IconPickerDialog(
            current = CategoryIcon.entries.find { it.name == drafts[pickingIndex].icon },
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
                .background(colors.surfaceContainerLow)
                .clickable(onClickLabel = "Edit category", onClick = onEdit)
                .padding(8.dp),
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
        spend.over -> ", over by ${formatMoney(-spend.left)}"
        else -> ", ${formatMoney(spend.left)} left"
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

/** "Dec 6". */
internal fun dateLabel(day: LocalDate): String = dayFormat.format(day)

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


/**
 * Edits [expense], or adds a new one when it is null. Shows [categories] as chips to pick from.
 * [pickingCategory] is for a KAST import, already recorded: the keyboard stays down, and dismissing just leaves it
 * uncategorized.
 */
@Composable
private fun ExpenseDialog(
    expense: Expense?,
    categories: List<Category>,
    onDismiss: () -> Unit,
    onSave: (cents: Long, description: String, category: String?) -> Unit,
    pickingCategory: Boolean = false,
) {
    val autoFocus = !pickingCategory
    val initialDescription = expense?.description.orEmpty()
    var description by rememberSaveable(stateSaver = TextFieldValue.Saver) {
        // Selected for retyping only when focused; unfocused, the highlight would just look odd.
        mutableStateOf(TextFieldValue(initialDescription, TextRange(if (autoFocus) 0 else initialDescription.length, initialDescription.length)))
    }
    var amount by rememberSaveable { mutableStateOf(expense?.let { moneyInputText(it.cents) }.orEmpty()) }
    var category by rememberSaveable { mutableStateOf(expense?.category) }
    val focusRequester = remember { FocusRequester() }
    val cents = parseMoney(amount)
    val valid = cents != null && cents > 0

    fun save() {
        // A category deleted since the expense was added saves as uncategorized.
        if (valid) onSave(cents, description.text.trim(), category?.takeIf { id -> categories.any { it.id == id } })
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (expense == null) "Add Expense" else if (pickingCategory) "Select Category" else "Edit Expense") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Description") },
                    placeholder = { Text("Optional") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Next),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester),
                )
                OutlinedTextField(
                    value = amount,
                    onValueChange = { if (isMoneyInput(it)) amount = it },
                    label = { Text("Amount") },
                    prefix = { Text("$") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { save() }),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (categories.isNotEmpty()) {
                    // Chips rather than a dropdown, so every category is one tap away; tapping the selected one clears it.
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        categories.forEach { c ->
                            FilterChip(
                                selected = c.id == category,
                                onClick = { category = if (c.id == category) null else c.id },
                                label = { Text(c.name) },
                                leadingIcon = c.shownIcon?.let { icon ->
                                    { Icon(painterResource(icon.drawable), contentDescription = null, Modifier.size(FilterChipDefaults.IconSize)) }
                                },
                            )
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = ::save, enabled = valid) { Text(if (expense == null) "Add" else "Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(if (pickingCategory) "Dismiss" else "Cancel") } },
    )

    if (autoFocus) LaunchedEffect(Unit) { focusRequester.requestFocus() }
}
