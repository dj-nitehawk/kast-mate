---
type: Reference
title: Conventions
description: Coding and design rules observed across the kCalc source.
tags: [conventions]
---

# Conventions

- New feature state goes in a `*Store` class backed by its own `SharedPreferences` file; UI goes in a `*Screen`
  composable. A new tab is a new `Tab` enum entry plus a `when` branch in `MainActivity`.
- Budget money is `Long` cents. Parse with `parseMoney`, format with `formatMoney`, and prefill money fields with
  `moneyInputText` (`BudgetStore.kt`); Budget money inputs use `MoneyField` (`BudgetScreen.kt`), which gates on
  `isMoneyInput`; calculator
  values are `Double` formatted via the `Currency` enum and `decimalFormat` helpers (`CalcStore.kt`).
- Displayed negatives use a true minus sign (U+2212 `−`), not a hyphen. `formatMoney` and `Currency.format` own it,
  so format a negated value rather than prefixing the sign (expense rows pass `-cents`). UI tests must assert `"−$5.00"`; a hyphen never matches.
- Composables get the current date from `rememberToday()` (`BudgetScreen.kt`), not `LocalDate.now()`: the app stays
  open overnight, and a date read in composition never recomposes, so it goes stale until the screen is recreated.
- Number formats use `Locale.US` symbols so input and display do not depend on the phone locale.
- Expenses stay sorted newest first (`BudgetStore.insert` places by `time`); keep that when adding entries.
- Network I/O runs in `withContext(Dispatchers.IO)` with plain `HttpURLConnection`. Visa failures return null for
  fallback. Keep Drive failures distinct from a successful empty search so a failed lookup cannot create a duplicate.
- Colors come from `MaterialTheme.colorScheme` roles (palette in `Theme.kt`), not hardcoded values; `primary` marks
  headline amounts and section labels.
- The app is portrait only (`screenOrientation` in the manifest, owner choice); don't add landscape layouts.
- Icons are vector drawables in `app/src/main/res/drawable/`; there is no icon library dependency. They are Material
  Icons filled (`google/material-design-icons`, `src/<group>/<name>/materialicons/24px.svg`), converted by hand; add
  new ones from the same set so the style matches.
- Top bar ⋮ menus use `OverflowMenu` / `OverflowMenuItem` (`Theme.kt`) as the bar's `actions`: `OverflowMenu` owns the
  ⋮ button (`"Menu"`, which tests open) and its open state, and each item closes the menu before its `onClick`. Leading
  icon per item, Title Case labels, destructive items last with `destructive = true` after a `HorizontalDivider`.
- Dialogs use `CompactAlertDialog` (`Theme.kt`), not `AlertDialog`, so every button bar has the same tighter spacing
  (owner choice); it takes the same text and button slots, with a plain-string title.
- A dialog with text fields that can be taller than the space above the keyboard (`CategoriesDialog`, `ExpenseDialog`)
  also passes `DialogProperties(decorFitsSystemWindows = false)` with `Modifier.safeDrawingPadding()` and scrolls its
  content; by default the keyboard covers its bottom, buttons included. Robolectric can't show a keyboard, so check
  these on the phone.
- Keep comments short and explain why (e.g. platform quirks), as in `KastImport.kt`.
