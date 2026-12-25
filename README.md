# Vellum Launcher

An ultra-lightweight, restrained glassmorphism Android launcher built for speed, low memory overhead, and quiet daily craftsmanship — no neon gimmicks, no bloat, no background services.

- **Release APK size:** `~318.5 KB` (`0.31 MB`, R8 minified + resource-shrunk)
- **Target hardware tuned for:** 4 GB RAM phones & mid-range GPUs (built around Samsung Galaxy SM-E166P · Dimensity 6300 · Mali-G57 MC2 · Android 16 / SDK 36)
- **Stack:** Pure native Kotlin + Android Views (`androidx.core:core-ktx` & `androidx.recyclerview:recyclerview` only — zero Compose/Flutter runtime)
- **Privacy:** Zero internet permission, zero analytics, zero ads, zero persistent background services

## Features

- **Editorial Frosted List + Smoked Glass Memory Card** — One-handed vertical pinned list paired with a live RAM card (`used / total GB`, dynamic progress bar, live `60 Hz` / `90 Hz` display refresh rate).
- **Real, Honest `Clean` Trim** — Calls `ActivityManager.killBackgroundProcesses` for idle background packages, trims the launcher's compact 64-icon LRU cache, hints GC, and reports the actual observed MB freed (never fabricated).
- **Calm `Focus` Mode** — Hide distracting apps from home and the drawer with a single tap.
- **Instant Search & A–Z Drawer** — Prefix / word-start / initials fuzzy matching, right-edge quick-index rail, swipe-up to open, swipe-down for notifications (where allowed), and Android 16 predictive-back support.
- **Long-Press App Actions** — Pin/unpin favorites, hide in Focus mode, open App info & storage, or uninstall.
- **Settings Sheet** — Toggle monochrome glass icons, zero-animation speed mode, wallpaper tint depth, and default launcher shortcut.

## Build from Source

Requires JDK 17/21 and Android SDK platform `android-36`.

```bash
./gradlew assembleRelease
```

*(If running on Windows without the wrapper script, use a local Gradle 8.14+ installation: `gradle assembleRelease`.)*

Output APK: `app/build/outputs/apk/release/app-release.apk`

## Install via ADB

```bash
adb install -r app/build/outputs/apk/release/app-release.apk
```
