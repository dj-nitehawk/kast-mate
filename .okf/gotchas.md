---
type: Reference
title: Gotchas
description: Non-obvious traps in kCalc and when to update OKF.
tags: [gotcha, maintain]
---

# Gotchas

- After changing Google Cloud projects, Play services may return a cached token for the previous project.
  Drive can reply with HTTP 403 `CONSUMER_INVALID`. Clear only the rejected token before reauthorizing.
  Retry the file lookup once. Other 403s such as `SERVICE_DISABLED` need a configuration check.
- Visa rates come from the undocumented endpoint behind Visa's old public calculator (`usa.visa.com/cmsapi/fx/rates`);
  it may change or start blocking requests (its calculator page now redirects to the new one below). Visa's
  Cloudflare accepts Android's default `HttpURLConnection` user agent but blocks some others (e.g. curl's default);
  don't set a custom user agent, and expect curl probes to fail. Fetches fall back to the previous two days, then cached rates (Visa ones fresh for 4 hours), then a manual rate. A manual rate never counts as fresh, so automatic
  fetches keep trying to replace it with Visa's (owner choice). Automatic
  fetches (every screen appearance) skip a currency for 1 minute after a failed fetch; keep that so a failing
  endpoint isn't hit on each tab switch. "Update rate" (`force`) skips both checks but is disabled while a fresh
  Visa rate exists.
- Replacement endpoint, if the old one stops working: the current calculator page
  (`visa.com/en-us/personal/travel/exchange-rate-calculator`) calls `https://www.visa.com/en-us/api/currency-exchange`
  with the same query params and the same JSON shape (`originalValues.fxRateVisa`). Both worked (checked 2026-12-04). The
  direction differs: the old endpoint answers `fromCurr=X&toCurr=USD` with X per USD, the new one with USD per X. To
  switch, change the `endpoint` default in `fetchVisaRate` and swap the params to `fromCurr=USD&toCurr=${c.name}`,
  which returns X per USD (and update `VisaRateTest`'s request checks). Don't rely on `parseVisaRate`'s inverse
  fallback instead: for currencies near 1 (EUR, GBP, CHF) both directions fall inside `min..max`, so it would keep the
  inverted rate. Not yet tested from the app, so check the Cloudflare user-agent behavior above still holds on that
  host.
- Both endpoints accept currencies missing from the page's dropdown (e.g. LKR, KHR). The `Currency` enum covers the
  dropdown except USD and the euro-replaced HRK and BGN, plus LKR.
- `handleExpensePrompt` answers each prompt id once via the `kast_prompts` prefs: Android can redeliver an old Add
  intent (e.g. on task relaunch), sometimes without extras. Don't remove that guard. It isn't enough alone: a repost
  makes an answered id pending again, so `MainActivity.onCreate` also skips its launch intent when recreated
  (`savedInstanceState`) or launched from Recents (`FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY`).
- Prompt ids hash `cents|description|sbn.key` so an update or repost of a KAST notification reuses the same pending
  prompt (Android resets `postTime` on every post, so don't hash it). Answered ids are forgotten, so a repost after
  Add / Ignore prompts again (owner choice). The Add `PendingIntent` targets `MainActivity` with
  `NEW_TASK | SINGLE_TOP`, so it arrives via `onNewIntent` when the app is open.
- If import silently stops, check the [KAST package and message formats](project-overview.md#architecture).
  `lastPostTime` advances even for unrecognized messages, so a parser fix won't replay an already seen purchase.
- The OEM's clear-all (OxygenOS "oneclick") kills `KastListener` too, and Android restarts it with a backoff;
  notifications posted meanwhile never reach `onNotificationPosted`. `onListenerConnected` catches up on active KAST
  notifications newer than `lastPostTime`, which also keeps answered ones still in the shade from prompting again.
- Debug APKs are over 30 MB (no R8; release builds need a signing config). The "Unable to strip
  libandroidx.graphics.path.so" build warning is harmless.
- Robolectric tests run on a 320dp-wide screen (`app/src/test/resources/robolectric.properties`), the platform's
  preferred dialog width. On a wider screen, a platform-width dialog (e.g. `AlertDialog`) holding a focused text field
  is re-measured forever: Compose never goes idle, the test fails after 60 s with `AppNotIdleException`, and later
  tests in the run may fail with out-of-memory errors.
- The balance card's chevron merges into the card's clickable node, and a click on that merged node lands at the
  card's center, often on a breakdown tile (tapping one filters the log). Tests collapse the card with
  `onNodeWithContentDescription("Hide …", useUnmergedTree = true)` so the tap hits the chevron itself.
  Call `performScrollTo()` before tapping it. As more weeks start, their taller progress tiles can push the
  chevron off-screen.

## When to update OKF
Evaluate OKF (per [AGENTS.md](../AGENTS.md)) when a change touches:
- app structure, tabs, store/screen split, or manifest components and permissions;
- persisted prefs files, keys, or JSON fields;
- external integrations (Visa endpoint, KAST notification format);
- Gradle, SDK levels, dependencies, or build/deploy/verification commands;
- conventions, layout, or new non-obvious traps.

## Sources
- `app/build.gradle.kts`
- `app/src/main/kotlin/com/djnitehawk/kcalc/KastImport.kt`
- `app/src/main/kotlin/com/djnitehawk/kcalc/CalcStore.kt`
- `.gitignore`
