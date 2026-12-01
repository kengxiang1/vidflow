# VidFlow

A modern Android video downloader with a built-in browser (ad blocking + pop-up blocking), a libmpv-based player with YouTube-style gestures, and an Apple-inspired minimalist UI.

## Features

- **Downloads** — Direct MP4 link downloads with pause/resume, foreground service, concurrent downloads
- **Built-in Browser** — WebView with Brave's `adblock-rust` engine, pop-up blocking, video sniffing
- **Built-in Player** — libmpv with custom Compose controls, hold-to-speed, double-tap skip, decoder selection (HW/HW+/SW/Auto)
- **Apple-style Design** — Minimalist UI with large titles, frosted glass bars, spring animations, Inter typography

## Tech Stack

| Area | Choice |
|------|--------|
| Language / UI | Kotlin, Jetpack Compose, Material3 (restyled) |
| Player | libmpv (via mpv-android) |
| Browser | Android WebView + adblock-rust JNI |
| Downloads | OkHttp foreground service with pause/resume |
| Storage | Room (metadata), scoped storage (files) |
| DI / Async | Hilt, Kotlin Coroutines + Flow |
| Min SDK | API 26 (Android 8.0) |

## Building

```bash
# Ensure ANDROID_HOME or local.properties points to your Android SDK
./gradlew assembleDebug
```

## Project Structure

```
app/src/main/java/com/vidflow/app/
├── VidFlowApp.kt              # Hilt Application
├── MainActivity.kt            # Single-activity entry point
├── navigation/                # Nav host + routes
├── ui/
│   ├── theme/                 # Colors, typography, shapes
│   ├── components/            # Shared components (bottom bar, etc.)
│   ├── downloads/             # Downloads screen + VM
│   ├── browser/               # Browser screen + VM
│   ├── player/                # Player screen + VM
│   ├── settings/              # Settings screen + VM
│   └── legal/                 # Legal notice (first launch)
├── data/
│   ├── local/                 # Room database, entities, DAOs
│   └── repository/            # Data repositories
├── di/                        # Hilt modules
├── service/                   # Download foreground service
└── util/                      # Blocked domains, helpers
```

## Milestones

1. ✅ Project setup — Compose app, theme, design tokens, bottom navigation
2. 🔲 Downloader core — URL input, foreground service, pause/resume, Room, Downloads UI
3. 🔲 Player — libmpv integration, controls, gestures, decoder modes
4. 🔲 Browser — WebView, tabs, video sniffing, download integration
5. 🔲 Ad block + pop-up block — adblock-rust JNI, filter lists, per-site toggles
6. 🔲 Polish — animations, haptics, empty/error states, settings, device testing
7. 🔲 Post-MVP — HLS (.m3u8), PiP, folders, cloud backup

## Google Play Compliance

This app is designed for Google Play from day one:
- Domain blocklist for YouTube, Netflix, and other streaming platforms
- No DRM bypass or platform API scraping
- First-launch legal notice requiring user acceptance
- Proper foreground service declarations
- Scoped storage (no broad permissions)

See [DECISIONS.md](DECISIONS.md) for all design decisions.

## License

TBD
