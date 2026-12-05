package com.djnitehawk.kcalc

import android.content.ComponentName
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Rule
import org.junit.rules.ExternalResource
import org.robolectric.Shadows.shadowOf

/**
 * Compose UI tests hosted in a bare [ComponentActivity], registered with Robolectric so the app's manifest needn't
 * declare it.
 */
abstract class ComposeTest : AppTest() {
    @get:Rule(order = 0)
    val registerHost = object : ExternalResource() {
        override fun before() {
            shadowOf(app.packageManager).addActivityIfNotPresent(ComponentName(app, ComponentActivity::class.java))
        }
    }

    @get:Rule(order = 1)
    val compose = createAndroidComposeRule<ComponentActivity>()

    /** Opens the top bar's ⋮ menu and picks [item]. */
    fun menu(item: String) {
        compose.onNodeWithContentDescription("Menu").performClick()
        compose.onNodeWithText(item).performClick()
    }
}

/** Nodes whose click action has [label] (e.g. a clickable's onClickLabel). */
fun hasClickLabel(label: String) =
    SemanticsMatcher("click label \"$label\"") { it.config.getOrNull(SemanticsActions.OnClick)?.label == label }

/** The app's dark theme, as on the phone. */
@Composable
fun TestTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = darkColors, typography = typography, content = content)
}

/** [BudgetScreen] in a stand-in for [MainActivity]'s scaffold: the snackbar host and the Add expense button. */
class BudgetHost(private val budget: BudgetStore, private val calc: CalcStore) {
    var scrollToId by mutableStateOf<String?>(null)
    var adding by mutableStateOf(false)

    @Composable
    fun Content() {
        TestTheme {
            val snackbar = remember { SnackbarHostState() }
            Scaffold(
                snackbarHost = { SnackbarHost(snackbar) },
                floatingActionButton = {
                    FloatingActionButton(onClick = { adding = true }) {
                        Icon(painterResource(R.drawable.ic_add), contentDescription = "Add expense")
                    }
                },
            ) { padding ->
                BudgetScreen(
                    budget,
                    calc,
                    snackbar,
                    scrollToId = scrollToId,
                    onScrolled = { scrollToId = null },
                    addingExpense = adding,
                    onAddingDone = { adding = false },
                    Modifier.padding(padding),
                )
            }
        }
    }
}
