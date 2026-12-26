# kuro-android

Kuro is an open-source, on-device ad blocker. This is the Android app: it detects ads in the
official YouTube app, mutes them, taps "Skip" as soon as it can, and restores the sound
afterwards. Everything runs on the phone; Kuro has no internet permission.

**Status:** work in progress (Phase 1 proof of concept). Not ready for everyday use yet.

## Getting the code

The rules live in a separate repository,
[kuro-rules](https://github.com/kuro-adblock/kuro-rules), included here as a git submodule in
`rules/`. Clone with:

```sh
git clone --recurse-submodules https://github.com/kuro-adblock/kuro-android.git
```

If you already cloned without it: `git submodule update --init`.

## Building

Needs JDK 17 or newer and the Android SDK (platform 37). Point Gradle at the SDK with a
`local.properties` file containing `sdk.dir=<path to your SDK>`, then:

```sh
./gradlew build
```

## Layout

| Module  | What                                                                                   |
|---------|----------------------------------------------------------------------------------------|
| `core`  | Pure Kotlin, no Android: rule parser, matcher and the ad decision engine. Fully unit-tested. |
| `app`   | Android: the accessibility service, screen-to-snapshot converter, debug inspector.     |
| `rules` | The kuro-rules submodule. Rule format: [rules/docs/rule-format.md](https://github.com/kuro-adblock/kuro-rules/blob/main/docs/rule-format.md). |
| `tools` | `dumps.py`, for turning inspector output into readable trees and scrubbed fixtures.    |

Setup, how it works, permissions and known limitations will be documented here once the first
version runs on a phone.

## Licence

Copyright (C) 2026 the Kuro contributors.

This program is free software: you can redistribute it and/or modify it under the terms of the
GNU General Public License as published by the Free Software Foundation, either version 3 of the
License, or (at your option) any later version. See [LICENSE](LICENSE).

The rules in `rules/` are a separate project, released under CC0 1.0.
