<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/brand/kuro-logo-full-on-dark.svg">
  <img alt="kuro." src="docs/brand/kuro-logo-full-on-light.svg" height="56">
</picture>

# kuro-android

Kuro is an open-source, on-device ad blocker. This is the Android app. In the official YouTube
app it **mutes ads and skips them** as soon as YouTube allows, then restores the sound. It does
not block YouTube ads outright: that isn't possible from outside the app (see
[Known limitations](#known-limitations)).

Everything runs on the phone. Kuro has no internet permission, keeps no record of what it sees,
and has no accounts or analytics.

**[How Kuro works](https://kuro-adblock.github.io/kuro-android/how-kuro-works.html)** is an illustrated
guide to the whole project, from Android's accessibility service to the ad engine and the rules.

> **Status: Phase 1 proof of concept, not yet working.** The code builds and its logic is tested,
> but it has not been tried on a phone yet, and the YouTube rules (which Kuro needs to recognise
> ads) haven't been written. They will be taken from real screen dumps, never guessed. Until
> then the app installs but does nothing.

## How it works

```
 YouTube app ──UI events──▶ KuroService (app) ──snapshot──▶ AdEngine (core) ──▶ Mute / Unmute / Tap
                                   ▲                                 │
                                   └──────── carries out actions ◀───┘
```

1. **Rules say what an ad looks like.** [kuro-rules](https://github.com/kuro-adblock/kuro-rules)
   describes, per app, the screen element that only exists during an ad and the Skip button.
   No app-specific knowledge is in this repository's code.
2. **The service watches only those apps.** Android delivers UI events from the packages in the
   rules and no others. Bursts of events are folded into one screen read every 150 ms at most.
3. **The screen becomes a snapshot.** The visible views are copied into a small,
   platform-neutral tree (view ID, text, description, class, clickable). Hidden views are left out.
4. **The core engine decides.** `:core` is plain Kotlin with no Android code, so it can later be
   replaced by a shared Rust core for other platforms. Given a snapshot and the time, it returns
   actions:
   - **Mute** when an ad appears, unless the sound was already muted.
   - **Tap** the Skip button once per appearance, after a short random 300–900 ms delay.
   - **Unmute** about a second after the ad is gone, when you leave the app, or when Kuro stops.
     Back-to-back ads stay muted in between.
5. **No polling.** While no ad is on screen Kuro does nothing between UI events. During an ad
   it re-checks about once a second, to notice the ad ending or you leaving the app.

**Your sound is respected.** Kuro only unmutes sound it muted itself. If you had muted the phone,
Kuro leaves it muted; if you turn the sound up during an ad, Kuro leaves that ad alone. Whether
Kuro muted the sound is saved, so after a crash the sound is restored when the service restarts or
when you open the app.

## Permissions

| Permission | Why |
|------------|-----|
| **Accessibility service** (`BIND_ACCESSIBILITY_SERVICE`) | To read the screen of the apps in the rules and to tap their Skip button. You turn it on yourself in Accessibility settings. Kuro does not declare itself an accessibility tool, because it isn't one. |
| `DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION` | Added automatically by AndroidX. It is private to Kuro and grants nothing. |

Not requested: **INTERNET** (the manifest actively removes it, in case a library adds it),
storage, location, notifications or anything else. Backups are disabled.

What the accessibility permission lets Kuro do, in practice:

- read the screen of the apps in its rules, to see whether an ad is playing;
- tap a Skip button matched by a rule, or its nearest clickable parent, and nothing else;
- for any other app, only check which app is in front, so it knows you have left.

Release builds never log screen text. The debug-only inspector (below) is not part of release builds.

## Setup

### Build

Needs JDK 17 or newer and the Android SDK with platform `android-37.2`.

```sh
git clone --recurse-submodules https://github.com/kuro-adblock/kuro-android.git
cd kuro-android
echo "sdk.dir=/path/to/Android/Sdk" > local.properties
./gradlew build
```

Already cloned without the submodule? Run `git submodule update --init`.
`./gradlew build` runs all tests and Android lint.

### Install on a phone

1. On the phone: Settings → About phone → tap **Build number** 7 times, then turn on
   **Developer options → USB debugging**. Connect it and allow debugging.
2. `./gradlew :app:installDebug`
3. Open **Kuro** and tap **Open Accessibility settings**, then turn on **Kuro ad muter**.
   On Android 13+ a sideloaded app may first need **App info → ⋮ → Allow restricted settings**.

## Layout

| Path | What |
|------|------|
| `core/` | Pure Kotlin/JVM: snapshot model, rule parser, matcher, `AdEngine`. The build fails if it gains an Android dependency. |
| `app/` | Android: `KuroService`, snapshot converter, sound control, settings, the home screen. |
| `app/src/debug/` | The UI tree inspector (debug builds only). |
| `rules/` | The [kuro-rules](https://github.com/kuro-adblock/kuro-rules) submodule. `rules/rules.json` is copied into the app at build time. |
| `tools/dumps.py` | Turns inspector output into readable trees and scrubbed test fixtures. |
| `docs/` | The [How Kuro works](https://kuro-adblock.github.io/kuro-android/how-kuro-works.html) guide, published with GitHub Pages. |
| `docs/brand/` | The logo files and colours. |

## Finding selectors

Rules must come from real screens, not guesses. With a debug build installed and the service on:

```sh
adb shell am broadcast -a dev.kuro.app.inspect.AUTO --es package com.google.android.youtube
# ...play a video until an ad shows, and wait for the Skip button...
adb shell am broadcast -a dev.kuro.app.inspect.AUTO          # stop
adb logcat -d -v raw -s KuroInspector > dump.log
python tools/dumps.py extract dump.log dumps/
python tools/dumps.py outline dumps/3.json
```

Dumps contain whatever was on screen (titles, names, comments). Keep them private, and run
`tools/dumps.py scrub` before saving one as a test fixture. The rule format is described in
[kuro-rules/docs/rule-format.md](https://github.com/kuro-adblock/kuro-rules/blob/main/docs/rule-format.md).

## Known limitations

- **No real blocking in the YouTube app.** Its traffic is encrypted and, since Android 7, apps
  don't trust user-installed certificates, so ads can't be filtered out of the stream. Patching
  the app is out of scope. Kuro mutes and skips instead.
- **All media is muted, not just YouTube.** Android doesn't let one app mute another app alone.
  Music playing in another app is silent while a YouTube ad plays.
- **Unskippable ads still play,** muted.
- **Rules break when apps change.** An app update can rename the views the rules rely on; the
  rules then need to be updated from a fresh dump. Text-based rules also only work in one language.
- **Short flickers.** Opening the notification shade or another overlay during an ad may count as
  leaving the app, briefly restoring the sound until the ad is seen again.
- **Accessibility services can be stopped by the system.** Some phones kill background services
  to save battery. Kuro restores the sound when it is next started or opened.
- **Using it with YouTube** may be against YouTube's terms of service. Kuro is distributed as
  source and APKs, not through Google Play.

## Licence

Copyright (C) 2026 the Kuro contributors.

This program is free software: you can redistribute it and/or modify it under the terms of the
GNU General Public License as published by the Free Software Foundation, either version 3 of the
License, or (at your option) any later version. See [LICENSE](LICENSE).

The rules in `rules/` are a separate project, released under CC0 1.0.
