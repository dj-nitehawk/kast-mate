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
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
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
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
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
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import kotlin.math.ceil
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
    var showingBackup by rememberSaveable { mutableStateOf(false) }
    var confirmingClear by rememberSaveable { mutableStateOf(false) }
    var editingCategories by rememberSaveable { mutableStateOf(false) }
    var editingId by rememberSaveable { mutableStateOf<String?>(null) }
    // Editing a KAST import just to pick its category, so no keyboard.
    var pickingCategory by rememberSaveable { mutableStateOf(false) }
    // KAST imports whose category pickers wait for an open dialog to close, so dialogs don't stack. Oldest first.
    var pendingPicks by rememberSaveable { mutableStateOf(listOf<String>()) }
    // The week (by start, so a payday change or a new month can't move it onto another, maybe upcoming, week) and
    // category picked in the balance card's breakdown, whose shared expenses alone show in the log. They outlive
    // collapsing the card and swiping its pages, so the log can have the room while filtered.
    var filterWeek by rememberSaveable { mutableStateOf<LocalDate?>(null) }
    var filterCategory by rememberSaveable { mutableStateOf<String?>(null) }
    fun showAll() {
        filterWeek = null
        filterCategory = null
    }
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
    val dialogOpen = showingBackup || editingCategories || confirmingClear || addingExpense || editing != null
    LaunchedEffect(pendingPicks, dialogOpen) {
        if (pendingPicks.isEmpty() || dialogOpen) return@LaunchedEffect
        editingId = pendingPicks.first()
        pickingCategory = true
        pendingPicks = pendingPicks.drop(1)
    }

    // Keeps the rate behind the foreign amounts fresh, as the calculator tabs do.
    RefreshRateOnResume(calc)

    val today = rememberToday()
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
    val inPickedCategory = { e: Expense -> pickedCategory == null || e.category == pickedCategory.category.id }
    val shown = when {
        pickedWeek != null -> pickedWeek.value.expenses.filter(inPickedCategory)
        pickedCategory != null -> pickedCategory.expenses
        else -> store.expenses
    }

    // Pulling the log down past its top expands the card, as tapping it does.
    val hasBreakdown by rememberUpdatedState(weeks != null || categories != null)
    val pullThreshold = with(LocalDensity.current) { 48.dp.toPx() }
    val pullToExpand = remember(pullThreshold) {
        object : NestedScrollConnection {
            var pulled = 0f

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                pulled = if (source == NestedScrollSource.UserInput && available.y > 0) pulled + available.y else 0f
                if (pulled > pullThreshold && hasBreakdown) showingBreakdown = true
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                pulled = 0f
                return Velocity.Zero
            }
        }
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
                    OverflowMenu {
                        OverflowMenuItem(
                            if (store.travel) "Switch to Home" else "Switch to Travel",
                            if (store.travel) R.drawable.ic_home else R.drawable.ic_flight,
                            onClick = {
                                // A pending Undo would restore the entry into the other ledger.
                                snackbarHostState.currentSnackbarData?.dismiss()
                                // The pick belongs to this ledger, and the pager settling elsewhere may not clear it.
                                showAll()
                                store.switchMode(calc.currency.name)
                                    ?.let(Currency::named)
                                    ?.let(calc::selectCurrency)
                                scope.launch { listState.scrollToItem(0) }
                            },
                        )
                        OverflowMenuItem("Edit Budget", R.drawable.ic_tune, onClick = { editingCategories = true })
                        OverflowMenuItem(
                            "KAST Notifications",
                            R.drawable.ic_notifications,
                            onClick = { notificationAccess.launch(Manifest.permission.POST_NOTIFICATIONS) },
                        )
                        OverflowMenuItem("Backup & Restore", R.drawable.ic_cloud_done, onClick = { showingBackup = true })
                        HorizontalDivider(Modifier.padding(vertical = 4.dp))
                        OverflowMenuItem("Clear All", R.drawable.ic_delete, onClick = { confirmingClear = true }, destructive = true)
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
            store.categories,
            empty = store.expenses.isEmpty(),
            shown,
            calc,
            listState,
            today,
            onDelete = ::delete,
            onEdit = {
                editingId = it.id
                pickingCategory = false
            },
            modifier = Modifier.weight(1f).nestedScroll(pullToExpand),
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
                    val spent = store.periodSpent(today)
                    val budget = store.periodBudget(today)
                    if (budget > 0) {
                        SpendBar(spent, budget, Modifier.padding(start = 24.dp, end = 24.dp, top = 16.dp, bottom = 8.dp))
                        Text(
                            "${formatMoney(spent)} of ${formatMoney(budget)} spent ${if (store.travel) "this trip" else "this month"}",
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
                                            WeekBreakdownList(weeks, pickedWeek, today, calc, editBudget, fits = inPickedCategory, onPick = { filterWeek = it })
                                        } else {
                                            categories?.let { CategoryBreakdownList(it, pickedCategory, pickedWeek, calc, editBudget) { id -> filterCategory = id } }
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
                    pickedWeek != null && pickedCategory != null -> "${pickedCategory.category.name} expenses in week ${pickedWeek.index + 1}"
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
                store.updateCategories(categories, totalChange, payday)
                editingCategories = false
            },
        )
    }

    if (showingBackup) {
        BackupDialog(
            remember { BackupStore(context.applicationContext) },
            store,
            calc,
            onRestored = {
                snackbarHostState.currentSnackbarData?.dismiss()
                pendingPicks = emptyList()
                showAll()
                showingBreakdown = false
                scope.launch { listState.scrollToItem(0) }
            },
            onDismiss = { showingBackup = false },
        )
    }

    if (confirmingClear) {
        CompactAlertDialog(
            onDismissRequest = { confirmingClear = false },
            title = "Clear All Entries?",
            confirmButton = {
                TextButton(
                    onClick = {
                        store.clearAll()
                        // Nothing is left to pick, and a kept pick would title the empty log.
                        showAll()
                        snackbarHostState.currentSnackbarData?.dismiss()
                        confirmingClear = false
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) { Text("Clear") }
            },
            dismissButton = { TextButton(onClick = { confirmingClear = false }) { Text("Cancel") } },
        ) {
            val categories = if (store.travel && store.categories.isNotEmpty()) " Categories stay, with nothing allocated." else ""
            Text("This deletes every ${if (store.travel) "travel " else ""}expense and resets the balance to ${formatMoney(0)}.$categories")
        }
    }
}

@Composable
private fun ExpenseLog(
    categories: List<Category>,
    empty: Boolean,
    expenses: List<Expense>,
    calc: CalcStore,
    listState: LazyListState,
    today: LocalDate,
    onDelete: (Expense) -> Unit,
    onEdit: (Expense) -> Unit,
    modifier: Modifier = Modifier,
    header: @Composable ColumnScope.() -> Unit,
) {
    val categoriesById = categories.associateBy { it.id }
    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxWidth(),
        // Lets the last row scroll clear of MainActivity's + button (56dp plus its 16dp margin).
        contentPadding = PaddingValues(bottom = 72.dp),
    ) {
        // Scrolls with the log, so an expanded balance card can't push the log off screen.
        // One item, as LOG_HEADER_ITEMS tells logIndex.
        item(key = "header") {
            Column(Modifier.padding(bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = header)
        }
        if (empty) {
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
        logDays(expenses).forEach { (day, dayExpenses) ->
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

/**
 * Today's date, refreshed whenever the app returns to the foreground and at midnight while it's shown. A plain
 * `LocalDate.now()` in composition stays stale when the app is left open overnight, as nothing recomposes it.
 */
@Composable
internal fun rememberToday(now: () -> LocalDate = LocalDate::now): LocalDate {
    var today by remember { mutableStateOf(now()) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                today = now()
                val zone = ZoneId.systemDefault()
                val time = ZonedDateTime.now(zone)
                delay(Duration.between(time, time.toLocalDate().plusDays(1).atStartOfDay(zone)).toMillis() + 1)
            }
        }
    }
    return today
}

/** Position of the expense [id] in [ExpenseLog], counting its header and the day headers, or -1. */
private fun logIndex(expenses: List<Expense>, id: String): Int {
    var index = LOG_HEADER_ITEMS
    for (dayExpenses in logDays(expenses).values) {
        val position = dayExpenses.indexOfFirst { it.id == id }
        if (position >= 0) return index + 1 + position // after the day header
        index += 1 + dayExpenses.size
    }
    return -1
}

/** [ExpenseLog]'s grouping: one sticky header per day, then that day's expenses. */
private fun logDays(expenses: List<Expense>) = expenses.groupBy { it.day() }

/** Items in [ExpenseLog] before the first day: the header. */
private const val LOG_HEADER_ITEMS = 1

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
internal fun InitialBadge(name: String, icon: CategoryIcon? = null, size: Dp = 40.dp, modifier: Modifier = Modifier) {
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
                    Text(formatMoney(-expense.cents), style = MaterialTheme.typography.titleMedium)
                    LocalAmount(calc.localAmount(expense, negate = true))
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
 * [onClick] picks a started week (without it, or before the week starts, a tap shakes it), and [picked] outlines it as
 * the one filtering the log.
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
        BreakdownLine(
            label,
            formatMoney(week.allotment),
            calc.localAmount(week.allotment, spendable = true),
            tile = true,
            modifier = Modifier.pickable(picked = false, onClick = null, onLongClick),
        )
        return
    }
    val current = today <= week.end
    val left = week.allotment - week.spent
    // Highlighted for this week, else the neutral tile categories use, so weeks don't run together.
    PickableTile(if (current) colors.secondaryContainer else colors.surfaceContainerLow, picked, onClick, onLongClick) {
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
                left < 0 || current -> leftOrOver(left)
                else -> "Saved ${formatMoney(left)}"
            },
            if (left < 0) colors.error else if (current) colors.onSurface else colors.primary,
            calc,
        )
    }
}

/**
 * A breakdown tile's tap: a [picked] tile unpicks, any other picks [key] if it [hasExpenses] to show, else null, which
 * [pickable] answers with a shake.
 */
private fun <K> pickClick(key: K, picked: Boolean, hasExpenses: Boolean, onPick: (K?) -> Unit): (() -> Unit)? = when {
    picked -> { { onPick(null) } }
    hasExpenses -> { { onPick(key) } }
    else -> null
}

/**
 * The balance card's week breakdown. Tapping a week with spending that [fits] the picked category picks its start
 * through [onPick], leaving only [picked] (indexed, to keep its number) until it is tapped again.
 */
@Composable
private fun WeekBreakdownList(
    weeks: List<BudgetWeek>,
    picked: IndexedValue<BudgetWeek>?,
    today: LocalDate,
    calc: CalcStore,
    onLongClick: () -> Unit,
    fits: (Expense) -> Boolean,
    onPick: (LocalDate?) -> Unit,
) {
    if (picked != null) {
        val (index, week) = picked
        WeekSummary(index + 1, week, today, calc, onLongClick, picked = true, onClick = pickClick(week.start, picked = true, hasExpenses = true, onPick = onPick))
        return
    }
    weeks.forEachIndexed { index, week ->
        WeekSummary(index + 1, week, today, calc, onLongClick, onClick = pickClick(week.start, picked = false, hasExpenses = week.expenses.any(fits), onPick = onPick))
    }
}

/**
 * Show spending in the picked week, or the full budget period with allocations. A picked category stays
 * visible on its own until tapped again.
 */
@Composable
private fun CategoryBreakdownList(
    breakdown: CategoryBreakdown,
    picked: CategorySpend?,
    week: IndexedValue<BudgetWeek>?,
    calc: CalcStore,
    onLongClick: () -> Unit,
    onPick: (String?) -> Unit,
) {
    val days = week?.value?.let { it.start..it.end }
    fun List<Expense>.inWeek() = if (days == null) this else filter { it.day() in days }

    if (week != null) {
        Text(
            "Week ${week.index + 1} · Category Spending",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
        )
    }
    val categories = if (picked == null) breakdown.categories else listOf(picked)
    val spends = if (week == null) categories else categories.map { CategorySpend(it.category, it.expenses.inWeek()) }
    spends.sortedByDescending { it.spent }.forEach { spend ->
        CategorySummary(
            spend, calc, onLongClick,
            spentOnly = week != null || spend.tracked,
            picked = picked != null,
            onClick = pickClick(spend.category.id, picked != null, spend.expenses.isNotEmpty(), onPick),
        )
    }
    if (picked != null) return
    val uncategorized = breakdown.uncategorized.inWeek()
    if (uncategorized.isNotEmpty()) {
        BreakdownLine(
            "Uncategorized",
            "${formatMoney(uncategorized.sumOf { it.cents })} spent",
            calc.localAmount(uncategorized),
        )
    }
    if (week == null) {
        BreakdownLine(
            "Unallocated",
            formatMoney(breakdown.unallocated),
            calc.localAmount(breakdown.unallocated, spendable = true),
            error = breakdown.unallocated < 0,
        )
    }
}

/**
 * Weekly totals and categories without an allocation show [spentOnly]. Otherwise show progress and
 * what's left or over. [picked] outlines the category filtering the log.
 */
@Composable
private fun CategorySummary(
    spend: CategorySpend,
    calc: CalcStore,
    onLongClick: () -> Unit,
    spentOnly: Boolean,
    picked: Boolean,
    onClick: (() -> Unit)?,
) {
    val colors = MaterialTheme.colorScheme
    // A tile like the current week's, in a neutral tone, so neighboring categories don't run together.
    PickableTile(colors.surfaceContainerLow, picked, onClick, onLongClick) {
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
            if (spentOnly) {
                Column(horizontalAlignment = Alignment.End) {
                    Text("${formatMoney(spend.spent)} spent", style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                    LocalAmount(calc.localAmount(spend.expenses))
                }
            }
        }
        if (!spentOnly) {
            val left = spend.left
            SpendProgress(
                spend.spent,
                spend.category.allocated,
                calc.localAmount(spend.expenses),
                left,
                leftOrOver(left),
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
            LocalAmount(calc.localAmount(left, spendable = true, unsigned = true))
        }
    }
}

/** The rounded tile a breakdown entry sits on, so neighboring entries don't run together. */
@Composable
internal fun Modifier.breakdownTile(color: Color, horizontal: Dp = 12.dp, vertical: Dp = 10.dp) =
    background(color, MaterialTheme.shapes.medium).padding(horizontal = horizontal, vertical = vertical)

/** A week or category tile in the balance card's breakdown, [pickable] to filter the log. */
@Composable
private fun PickableTile(
    color: Color,
    picked: Boolean,
    onClick: (() -> Unit)?,
    onLongClick: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    // pickable (clip, outline, tap target) must come before breakdownTile's background and padding.
    Column(
        Modifier.fillMaxWidth().pickable(picked, onClick, onLongClick).breakdownTile(color),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        content = content,
    )
}

/**
 * Lets a breakdown tile be tapped to filter the log by it, or once [picked], to show everything again. Without
 * [onClick] there's nothing to show, so a tap shakes the tile instead; either way the tap doesn't reach the card, which
 * would collapse. Picked shows as an outline rather than a fill, since any container fill hides the badges colored like
 * it. A tappable tile would swallow the card's long press, so it takes [onLongClick] too.
 */
@Composable
private fun Modifier.pickable(picked: Boolean, onClick: (() -> Unit)?, onLongClick: () -> Unit): Modifier {
    val shape = MaterialTheme.shapes.medium
    val shake = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val shakeOff: () -> Unit = {
        haptics.performHapticFeedback(HapticFeedbackType.Reject)
        scope.launch {
            shake.animateTo(0f, keyframes {
                durationMillis = 300
                (-8f) at 50
                8f at 100
                (-6f) at 150
                6f at 200
                (-3f) at 250
            })
        }
    }
    return graphicsLayer { translationX = shake.value.dp.toPx() }
        .clip(shape)
        .then(if (picked) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, shape) else Modifier)
        .semantics {
            selected = picked
            // A state rather than a click label, which TalkBack reads as "Double-tap to …".
            if (onClick == null) stateDescription = "No expenses to show"
        }
        .combinedClickable(
            onClickLabel = when {
                onClick == null -> null
                picked -> "Show all expenses"
                else -> "Show only these expenses"
            },
            onLongClick = onLongClick,
            onClick = onClick ?: shakeOff,
        )
}

/**
 * A muted breakdown entry with nothing to track progress against: a label and an amount with its local amount. [tile]
 * sets it on the neutral tile, for upcoming weeks among the other weeks' tiles.
 */
@Composable
private fun BreakdownLine(
    label: String,
    amount: String,
    local: String?,
    error: Boolean = false,
    tile: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier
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

/** A dollar amount field: takes only what [isMoneyInput] accepts, so the text always parses with [parseMoney]. */
@Composable
internal fun MoneyField(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    placeholder: String? = null,
    isError: Boolean = false,
    imeAction: ImeAction,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
) {
    OutlinedTextField(
        value = value,
        onValueChange = { if (isMoneyInput(it.text)) onValueChange(it) },
        label = if (label != null) { { Text(label) } } else null,
        placeholder = if (placeholder != null) { { Text(placeholder) } } else null,
        prefix = { Text("$") },
        isError = isError,
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = imeAction),
        keyboardActions = keyboardActions,
        modifier = modifier,
    )
}

/** A field's text as it opens: [selected], so typing replaces it, or else with the cursor at the end. */
internal fun openingValue(text: String, selected: Boolean = true) =
    TextFieldValue(text, TextRange(if (selected) 0 else text.length, text.length))

/** What's [left] of an allowance, or how far over it is once negative. */
internal fun leftOrOver(left: Long) = if (left < 0) "Over by ${formatMoney(-left)}" else "${formatMoney(left)} left"

/** "Dec 6". */
internal fun dateLabel(day: LocalDate): String = dayFormat.format(day)

/** How long a KAST import's picked category shows selected before its dialog saves and closes. */
internal const val PICK_PAUSE = 400L

/**
 * Edits [expense], or adds a new one when it is null. Shows [categories] in a [CategoryGrid] to pick from.
 * [pickingCategory] is for a KAST import, already recorded: the keyboard stays down, picking a category saves a moment
 * later (with any edits), Save only shows once the text is edited, and dismissing leaves it as imported.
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
        mutableStateOf(openingValue(initialDescription, autoFocus))
    }
    val initialAmount = expense?.let { moneyInputText(it.cents) }.orEmpty()
    var amount by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue(initialAmount)) }
    var category by rememberSaveable { mutableStateOf(expense?.category) }
    val focusRequester = remember { FocusRequester() }
    val scope = rememberCoroutineScope()
    var closing by remember { mutableStateOf(false) }
    val cents = parseMoney(amount.text)
    val valid = cents != null && cents > 0
    val edited = description.text != initialDescription || amount.text != initialAmount

    fun save() {
        // A category deleted since the expense was added saves as uncategorized.
        if (valid) onSave(cents, description.text.trim(), category?.takeIf { id -> categories.any { it.id == id } })
    }

    CompactAlertDialog(
        onDismissRequest = onDismiss,
        title = if (expense == null) "Add Expense" else if (pickingCategory) "Select Category" else "Edit Expense",
        // Not fitting system windows, so safeDrawingPadding keeps it above the keyboard, as in EditBudgetDialog.
        properties = DialogProperties(decorFitsSystemWindows = false),
        modifier = Modifier.safeDrawingPadding(),
        confirmButton = {
            // An untouched import has nothing to save but a category, which saves on its own. One picked while the amount
            // was invalid didn't, so it keeps Save until saved.
            val unsavedPick = category != expense?.category && !closing
            if (!pickingCategory || edited || unsavedPick) TextButton(onClick = ::save, enabled = valid) { Text(if (expense == null) "Add" else "Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(if (pickingCategory) "Dismiss" else "Cancel") } },
    ) {
        // Scrolls once there are more categories than fit.
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
            MoneyField(
                amount,
                { amount = it },
                label = "Amount",
                imeAction = ImeAction.Done,
                keyboardActions = KeyboardActions(onDone = { save() }),
                modifier = Modifier.fillMaxWidth(),
            )
            if (categories.isNotEmpty()) {
                // A grid rather than a dropdown, so every category is one tap away; tapping the selected one clears it.
                // The fields' boxes sit 8dp below their tops, where the label floats, so this matches their gap.
                CategoryGrid(categories, category, Modifier.padding(top = 8.dp)) {
                    if (closing) return@CategoryGrid
                    category = it
                    // An import's category is its last step, so picking one saves, edits included. An invalid amount
                    // can't save, so the pick just stays selected until it's fixed.
                    if (pickingCategory && it != null && valid) {
                        closing = true
                        scope.launch { delay(PICK_PAUSE); save() }
                    }
                }
            }
        }
    }

    if (autoFocus) LaunchedEffect(Unit) { focusRequester.requestFocus() }
}

/**
 * [categories] inside one outlined box, cells split by lines, like the calculator's amount buttons. Each row holds as
 * many as fit at their natural width and shares what's left among them, so every row spans the box. Tapping [selected]
 * clears it.
 */
@Composable
private fun CategoryGrid(categories: List<Category>, selected: String?, modifier: Modifier = Modifier, onSelect: (String?) -> Unit) {
    val shape = MaterialTheme.shapes.large
    val line = MaterialTheme.colorScheme.outline
    Layout(
        content = {
            categories.forEach { c ->
                val isSelected = c.id == selected
                Row(
                    Modifier
                        // Each cell draws its right and bottom lines; on the outer edges they land on the box's border.
                        .drawWithContent {
                            drawContent()
                            val px = ceil(1.dp.toPx()) // as Modifier.border rounds it, so all lines match
                            drawRect(line, Offset(size.width - px, 0f), Size(px, size.height))
                            drawRect(line, Offset(0f, size.height - px), Size(size.width, px))
                        }
                        .background(if (isSelected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
                        .selectable(isSelected, role = Role.Checkbox) { onSelect(if (isSelected) null else c.id) }
                        // Under the usual 48dp tall, so four rows fit above the keyboard (owner choice).
                        .sizeIn(minWidth = 48.dp, minHeight = 40.dp)
                        .padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    // Centered, so a stretched cell's extra width splits evenly around the icon and name.
                    horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                ) {
                    val color = if (isSelected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface
                    c.shownIcon?.let { Icon(painterResource(it.drawable), contentDescription = null, Modifier.size(18.dp), tint = color) }
                    Text(
                        c.name,
                        color = color,
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        },
        modifier = modifier
            .fillMaxWidth()
            .border(1.dp, line, shape)
            .clip(shape),
    ) { measurables, constraints ->
        val width = constraints.maxWidth
        val natural = measurables.map { it.maxIntrinsicWidth(constraints.maxHeight) }
        val rows = mutableListOf<MutableList<Int>>()
        var used = 0
        natural.forEachIndexed { i, w ->
            if (rows.isEmpty() || used + w > width) {
                rows += mutableListOf<Int>()
                used = 0
            }
            rows.last() += i
            used += w
        }
        val placeables = rows.map { row ->
            // Negative only for a lone name wider than the box, which this squeezes to fit, so it ellipsizes.
            val extra = width - row.sumOf { natural[it] }
            val widths = row.mapIndexed { j, i -> natural[i] + extra / row.size + if (j < extra % row.size) 1 else 0 }
            val height = row.indices.maxOf { j -> measurables[row[j]].minIntrinsicHeight(widths[j]) }
            row.mapIndexed { j, i -> measurables[i].measure(Constraints.fixed(widths[j], height)) }
        }
        layout(width, placeables.sumOf { it.first().height }) {
            var y = 0
            placeables.forEach { row ->
                var x = 0
                row.forEach {
                    it.placeRelative(x, y)
                    x += it.width
                }
                y += row.first().height
            }
        }
    }
}
