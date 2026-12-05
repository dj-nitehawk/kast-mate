package com.djnitehawk.kcalc

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FabPosition
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.lifecycle.lifecycleScope

class MainActivity : ComponentActivity() {
    /** Expense just added from a KAST prompt: switches to the Budget tab, which scrolls to it and clears this. */
    private var addedExpenseId by mutableStateOf<String?>(null)
    private lateinit var calc: CalcStore

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        calc = CalcStore(applicationContext, lifecycleScope)
        // A recreated or relaunched activity gets its old launch intent again, whose prompt id a KAST repost may have
        // made pending again. Only a fresh launch carries a new Add.
        if (savedInstanceState == null && intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0) handlePrompt(intent)
        val budget = BudgetStore.get(applicationContext)
        setContent {
            val colors = if (isSystemInDarkTheme()) darkColors else lightColors

            MaterialTheme(colorScheme = colors, typography = typography) {
                var tab by rememberSaveable { mutableStateOf(Tab.Budget) }
                val stateHolder = rememberSaveableStateHolder()
                val snackbarHostState = remember { SnackbarHostState() }
                var addingExpense by rememberSaveable { mutableStateOf(false) }
                LaunchedEffect(addedExpenseId) { if (addedExpenseId != null) tab = Tab.Budget }

                Scaffold(
                    snackbarHost = { SnackbarHost(snackbarHostState) },
                    // Here rather than in BudgetScreen so the Scaffold lifts it above the Undo snackbar.
                    floatingActionButtonPosition = FabPosition.Center,
                    floatingActionButton = {
                        if (tab == Tab.Budget) {
                            FloatingActionButton(onClick = { addingExpense = true }, shape = CircleShape) {
                                Icon(painterResource(R.drawable.ic_add), contentDescription = "Add expense")
                            }
                        }
                    },
                    bottomBar = {
                        NavigationBar {
                            Tab.entries.forEach {
                                NavigationBarItem(
                                    selected = tab == it,
                                    onClick = { tab = it },
                                    icon = { Icon(painterResource(it.icon), contentDescription = null) },
                                    label = { Text(it.label) },
                                )
                            }
                        }
                    },
                ) { padding ->
                    val modifier = Modifier
                        .fillMaxSize()
                        .padding(padding)
                        .consumeWindowInsets(padding)
                    stateHolder.SaveableStateProvider(tab) {
                        when (tab) {
                            Tab.Budget -> BudgetScreen(
                                budget,
                                calc,
                                snackbarHostState,
                                scrollToId = addedExpenseId,
                                onScrolled = { addedExpenseId = null },
                                addingExpense = addingExpense,
                                onAddingDone = { addingExpense = false },
                                modifier,
                            )
                            Tab.Atm -> CalcScreen(calc, CalcMode.Atm, tab.title, modifier)
                            Tab.Card -> CalcScreen(calc, CalcMode.Purchase, tab.title, modifier)
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handlePrompt(intent)
    }

    private fun handlePrompt(intent: Intent) {
        handleExpensePrompt(this, intent, calc.expenseRate)?.let { addedExpenseId = it.id }
    }
}

private enum class Tab(val icon: Int, val title: String, val label: String) {
    Budget(R.drawable.ic_wallet, "Budget", "Budget"),
    Card(R.drawable.ic_credit_card, "Card Purchase Fees", "Card"),
    Atm(R.drawable.ic_atm, "ATM Withdrawal", "ATM"),
}

