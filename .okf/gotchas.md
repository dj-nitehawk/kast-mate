---
type: Reference
title: Gotchas
description: Non-obvious traps in kCalc and when to update OKF.
tags: [gotcha, maintain]
---

# Gotchas

- Visa rates come from the undocumented endpoint behind Visa's public calculator (`usa.visa.com/cmsapi/fx/rates`);
  it may change or start blocking requests. Visa's Cloudflare accepts Android's default `HttpURLConnection` user
  agent but blocks some others (e.g. curl's default); don't set a custom user agent, and expect curl probes to fail. Fetches
  fall back to the previous two days, then cached rates (fresh for 4 hours), then a manual rate. Automatic
  fetches (every screen appearance) skip a currency for 1 minute after a failed fetch; keep that so a failing
  endpoint isn't hit on each tab switch. "Update rate" (`force`) skips both checks but is disabled while a fresh
  Visa rate exists.
- `handleExpensePrompt` answers each prompt id once via the `kast_prompts` prefs: Android can redeliver an old Add
  intent (e.g. on task relaunch), sometimes without extras. Don't remove that guard.
- Prompt ids hash `cents|description|sbn.key` so an update or repost of a KAST notification reuses the same pending
  prompt (Android resets `postTime` on every post, so don't hash it). Answered ids are forgotten, so a repost after
  Add / Ignore prompts again (owner choice). The Add `PendingIntent` targets `MainActivity` with
  `NEW_TASK | SINGLE_TOP`, so it arrives via `onNewIntent` when the app is open.
- `KastListener` depends on KAST's package name and notification text format (`$8.12 spent at MERCHANT`). If KAST
  changes either, import silently stops.
- The OEM's clear-all (OxygenOS "oneclick") kills `KastListener` too, and Android restarts it with a backoff;
  notifications posted meanwhile never reach `onNotificationPosted`. `onListenerConnected` catches up on active KAST
  notifications newer than `lastPostTime`, which also keeps answered ones still in the shade from prompting again.
- Debug APKs are over 30 MB (no R8; release builds need a signing config). The "Unable to strip
  libandroidx.graphics.path.so" build warning is harmless.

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
