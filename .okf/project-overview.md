---
type: Reference
title: Project Overview
description: What kCalc does, where its code lives, and how its parts and persisted state fit together.
tags: [overview, architecture, layout, data]
---

# Project Overview

## Purpose
kCalc is a personal single-module Android app (Kotlin, Jetpack Compose, Material 3) for tracking a spending budget
and estimating the USD cost of KAST card use abroad. Built and deployed from the command line with Gradle; no
Android Studio project files.

The user-visible name is **KASTmate** (launcher label, README, release APK name). Internal names stay kCalc
(`applicationId`/package `com.djnitehawk.kcalc`, Gradle project, classes, repo) on purpose: changing the
`applicationId` would install a separate app and strand the user's on-phone data.

## Capabilities
- **Budget tab**: balance, expense log, and a weekly breakdown (`BudgetStore.weeklyBreakdown`). Home's month runs
  from the payday set in Edit Budget (default 1st) to the day before the next (`BudgetStore.budgetMonth`). The month's
  budget is derived (remaining balance + this month's expenses), not stored. With home categories, the expanded balance
  card swipes (`HorizontalPager`, page dots) between the weekly and category breakdowns. Amounts also show muted in the calculator's selected
  currency via `CalcStore.localAmount`: spent amounts at the plain rate (the card charge already includes fees),
  unspent ones (remaining, budgets, left) with the currency fee taken off to show local spending power. Expense rows
  use the rate recorded with the expense when it matches the selected currency, and weekly spent totals add up those
  row amounts; everything else uses the current rate.
- **Travel mode** (Budget ⋮ menu): a second, independent ledger (one trip at a time; "Clear All" starts a new one).
  `BudgetStore.switchMode` swaps the active ledger into `balance` / `expenses`, so all budget code, including KAST
  import, acts on the active mode. Travel shows a whole-trip total instead of the monthly/weekly breakdown. Each mode
  remembers the calculator currency it was left with and restores it on switch.
- **Categories** (⋮ > "Edit Budget" or long-press the balance card): each mode has its own list of user-made categories
  with allocations (reordered by dragging), edited in one dialog together with travel's trip total or home's remaining
  balance. Spent/left are derived from expenses (`BudgetStore.categoryBreakdown`): travel counts the whole trip, home
  only the current budget month, so home allocations are monthly and start over each month. Selecting a week filters
  the category page to that week's spending and hides allocations. Edit Budget still uses the full month. The unallocated pool is
  `balance - sum of unspent allocations`, so overspending comes out of the pool. The dialog blocks saves (`BudgetStore.overallocated`) where allocations push
  the pool negative (or deeper, when overspending or a trip total below what's spent already did); without claiming
  allocations, the balance may go negative (owner choice). Clear All keeps categories; travel zeroes their allocations
  (new trip), home keeps them (owner choice). When the active mode has categories, a KAST Add opens a "Select Category"
  expense dialog (no keyboard), deferred until any open dialog closes so dialogs never stack. Tapping a category saves
  and closes it after `PICK_PAUSE` (so the pick shows), with any text edits; with an invalid amount it just selects.
  Save shows only once the description or amount differs from the import, to save edits without a category (owner
  choice), or while a pick is unsaved. Each category's icon is detected from its name by a keyword table
  (`CategoryIcon.kt`; no match shows a letter badge) unless the user picked one in the dialog.
- **ATM / Card tabs**: estimate a KAST card ATM withdrawal or purchase cost in USD. Both tabs share one `CalcStore`
  (currency, amount, bank fee, exchange rate, fee settings). Editing the Card total converts USD including fees
  back into the shared local amount. When the small-purchase fee allows two amounts, prefer the larger one.
- **KAST notification import**: a `NotificationListenerService` reads notifications from the KAST app and posts an
  "Add expense?" prompt with Add / Ignore actions. Enabled from Budget ⋮ > "KAST Notifications".
- **Backup & Restore** (Budget ⋮): opt-in manual or daily backup of both ledgers and calculator data to one private
  Google Drive file, with confirmed replacement on restore. See [Persistence](#persistence).

## Layout
All code is in one package, `app/src/main/kotlin/com/djnitehawk/kcalc/`:

| File | Role |
| --- | --- |
| `MainActivity.kt` | App shell: theme, bottom `NavigationBar` over the `Tab` enum, handles Add intents from KAST prompts |
| `BudgetScreen.kt` / `BudgetStore.kt` | Budget UI / state, persistence, money parsing and formatting |
| `EditBudgetDialog.kt` | Edit Budget dialog (total or balance, payday, categories, icon picker); drag-to-reorder lives in `Reorder.kt` |
| `CalcScreen.kt` / `CalcStore.kt` | ATM and Card UI / currencies, fees, cost math, Visa rate fetch |
| `CategoryIcon.kt` | Category icons and name-keyword detection |
| `KastImport.kt` | `KastListener`, `ExpensePromptReceiver`, `handleExpensePrompt` |
| `BackupDialog.kt` / `BackupStore.kt` | Google account selection, consent, restore, unique daily WorkManager job |
| `DriveBackup.kt` / `BackupData.kt` | Drive authorization and file requests, versioned JSON snapshot and validation |
| `Theme.kt` | Fixed teal color schemes (`darkColors` / `lightColors`, same Material tonal palettes; keep them in step), tabular-digit `typography`, and the shared overflow menu composables |

Resources: `app/src/main/res/` (drawables, adaptive launcher icon in `mipmap-anydpi/`, window theme in
`values/themes.xml`). Manifest components and permissions: `app/src/main/AndroidManifest.xml`.

## Architecture
- Screen/store pairs (see [Conventions](conventions.md)): stores hold Compose snapshot state and persistence. No
  ViewModel, DI, or navigation library.
- `BudgetStore` is a process-wide singleton (`BudgetStore.get(context)`) so expenses added from notification actions
  show up in the open UI. `CalcStore` is created per activity with `lifecycleScope` for rate fetches
  and shared by all three tabs.
- KAST import flow: `KastListener` checks complete lines in the text, expanded text and title of
  `com.kastfinance.app` notifications for USD purchases such as `8.12 USD spent at MERCHANT`,
  `$8.12 spent at MERCHANT` or `You spent USD 8.12 at MERCHANT`. Separate lines indicating a refund,
  reversal or failed purchase suppress the prompt. It skips $0 and amounts past `isMoneyInput`'s cap,
  records a pending prompt id and posts the prompt. Add goes to `MainActivity`.
  Ignore and swipe-dismiss go to `ExpensePromptReceiver`. Both paths run
  `handleExpensePrompt`, which also dismisses KAST's notification through `KastListener.cancelKast` (only a
  connected listener can cancel another app's notifications, so it's skipped while unbound).

## Persistence
Local user data uses `SharedPreferences`, JSON strings for structured values. Changing key names or JSON fields loses or breaks
existing user data on the phone (no migration layer). Read saved `Currency` / `CategoryIcon` names with
`Currency.named` / `CategoryIcon.named` (null for an unknown name), never `valueOf`, which throws.

| Prefs file | Owner | Contents |
| --- | --- | --- |
| `budget` | `BudgetStore` | `balance` (Long cents), `expenses` (JSON array: `id`, `cents`, `description`, `time`, optional `currency` + `rate` captured from the calculator's cached rate at add time, optional `category` id) and `homeCategories` for home (home `expenses` is pruned: loading keeps only this budget month and the 3 before it, and the next save drops the rest for good; balance unaffected); `travelBalance` / `travelExpenses` / `travelCategories` (same shapes) for travel. Categories: JSON array in the user-set display order (`id`, `name`, `allocated`, optional `icon` = a `CategoryIcon` entry name, so don't rename entries); `travel` (Boolean, active mode); `homeCurrency` / `travelCurrency` (`Currency` name each mode last used); `homePayday` (Int day 1 to 31, default 1) |
| `calc` | `CalcStore` | `currency`, `amount`, `bankFee`, `fees` (JSON), `rate.<CURRENCY>` (JSON: `value`, `visaDay`, `time`) |
| `kast_prompts` | `KastImport.kt` | Pending prompt ids awaiting Add / Ignore |
| `kast_listener` | `KastListener` | `lastPostTime` (Long ms) of the newest KAST notification seen |
| `backup` | `BackupStore` | Device-local Google account, file id, modified time, checksum, acceptance, automatic and failure flags. Excluded from Android backup and device transfer. |

Drive's hidden `appDataFolder/KASTmate.json` (format version 1) contains only `budget` and `calc`. Keep
`BackupData.decode` compatible when adding keys or changing formats. It validates both ledgers and restores the
original preference types. Capture and apply between edits on Main, then reload both live stores. UI and worker
serialize Drive operations. An existing file on a fresh connection or an unexpected file change requires review
before uploads resume. Never back up Google tokens or replay device-specific notification state.

## Sources
- `app/src/main/AndroidManifest.xml`
- `app/src/main/kotlin/com/djnitehawk/kcalc/MainActivity.kt`
- `app/src/main/kotlin/com/djnitehawk/kcalc/BudgetStore.kt`
- `app/src/main/kotlin/com/djnitehawk/kcalc/CalcStore.kt`
- `app/src/main/kotlin/com/djnitehawk/kcalc/KastImport.kt`
