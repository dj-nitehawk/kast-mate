# KASTmate

**Know what your KAST card really costs abroad, and keep your spending on track at home and on the road.**

KASTmate is a small Android companion for the KAST card. It turns a foreign price into the USD that will actually leave
your KAST account, fees included, and keeps a simple budget that can fill itself in from KAST's own notifications.

<p align="center">
  <img src="docs/screenshots/home-weeks.png" width="260" alt="Home budget with this month's weekly breakdown">
  <img src="docs/screenshots/home-categories.png" width="260" alt="Home budget swiped to its monthly categories">
  <img src="docs/screenshots/budget-editor.png" width="260" alt="Budget editor with balance, payday and categories">
  <br>
  <img src="docs/screenshots/travel-expenses.png" width="260" alt="Travel expense log">
  <img src="docs/screenshots/card.png" width="260" alt="Card purchase cost with the currency fee">
  <img src="docs/screenshots/atm.png" width="260" alt="ATM withdrawal cost with every fee itemized">
</p>

## Why KASTmate

- **No fee surprises.** Before you tap your card or hit an ATM, see the full USD cost with the currency fee, ATM fees
  and the effective rate spelled out.
- **Real exchange rates.** Rates come from Visa's public exchange rate calculator. No signal? The last rate is reused,
  or you can type one in.
- **A budget that keeps itself up to date.** KASTmate can watch KAST's transaction notifications and offer to log each
  purchase with one tap. Split it into monthly categories to see where your money goes.
- **A separate budget for every trip.** Set a trip total, split it into categories and see what's left in each,
  without mixing trip spending into your everyday budget.
- **Both currencies, everywhere.** Every amount shows in USD and in the local currency, so you always know your
  spending power in baht, rupees or euros.

## Using KASTmate

The app has three tabs: **Budget**, **Card** and **ATM**.

### Budget

- Long press the balance card (or ⋮ > **Edit Budget**) to set your balance and payday. Your budget month runs from
  one payday to the day before the next (the 1st by default). You can also split it into monthly categories like
  Groceries, Transport and Fun; each starts fresh on payday. Then log spending with **+**.
- Tap an expense to edit it. Swipe it away to delete it, and tap **Undo** if that was a mistake.
- Tap the balance card to see this month's spending week by week. Swipe sideways to see how much you've spent
  and have left in each category. Tap a week to see just that week's expenses and category spending, highest first.
  Tap the week again to restore monthly totals. You can also tap a category to filter the expense list.

### Travel budget

- Open Budget ⋮ > **Switch to Travel** before a trip. Travel mode has its own balance, expenses and currency, and
  switching back to Home brings your everyday budget back exactly as you left it.
- Open ⋮ > **Edit Budget** to set the trip total and split it into categories like Flights, Accommodation and Food.
  Icons are picked from each category's name, or you can choose your own. Drag categories to reorder them.
- Pick a category when you add an expense. Tap the balance card to see spent and left for each category, which ones
  went over, and what's still unallocated.
- When you're home, ⋮ > **Clear All** wipes the trip's expenses and total. Your categories stay, ready for the next
  trip.

### Backup and restore

Open **Budget ⋮ > Backup & Restore > Connect Google Drive** and choose a Google account. Turn on **Automatic Backup**
to save immediately and then roughly once a day when online. Android can delay a run. **Back Up Now** also works
with automatic backup off. Check **Last backup** in the same dialog.

KASTmate keeps one file in its private Google Drive folder. It includes both budgets, saved expenses and their
exchange rates, categories, payday, calculator settings and cached rates. The usual Home history limit still applies
after restore (this budget month and the previous three). Travel keeps the whole trip.

On a new phone or after reinstalling, connect the same account, choose **Restore Backup** and confirm. This replaces
local data. If a different device updates the file, automatic uploads pause for review. **Disconnect** stops uploads
on this phone and leaves the Drive file in place. Enable KAST notification access separately on each phone.

Google Play services and a [configured build](BUILDING.md#google-drive-backup) are required for Drive backup.

### Card and ATM

- Choose the currency you're spending in (over 40, from euros and yen to baht and rupees) and enter an amount, or
  tap a quick amount button.
- **Card** shows what a purchase will cost in USD. Tap the USD total, enter what you want to spend including fees,
  and tap **Save** to update the local amount.
- **ATM** also adds the ATM's own fee (shown on its screen before you
  confirm) and splits large amounts into several withdrawals when they're over the per-withdrawal limit.
- Set your KAST plan's fees and limits once in ⋮ > **Fee Settings**. Both tabs use them.
- Tip: when an ATM or card terminal offers to charge you in USD, decline and pay in the local currency.

### KAST notifications

Turn this on from Budget ⋮ > **KAST Notifications**: allow KASTmate to post notifications, then grant it notification
access. Each time KAST reports a purchase, KASTmate asks "Add expense?" with Add and Ignore buttons. If your budget has
categories, Add asks which one it belongs to.

## Install

1. Download the latest `KASTmate-<version>.apk` from the Releases page on your phone and open it. Allow your browser to
   install unknown apps when Android asks.
2. To use KAST notifications on Android 13 or later, Android first blocks notification access for apps installed this
   way. Open Settings > Apps > KASTmate, tap ⋮ > Allow restricted settings, then turn on KAST notifications in KASTmate.

To get updates automatically, add this repository's URL to [Obtainium](https://github.com/ImranR98/Obtainium).

KASTmate is an independent personal project, not affiliated with KAST or Visa. Its numbers are estimates; the KAST app
shows the final amount.

## Building from source

See [BUILDING.md](BUILDING.md) for prerequisites, building, installing on a phone over USB, and publishing releases.
