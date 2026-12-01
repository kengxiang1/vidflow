# VidFlow — Claude Code Project Guide

## Project Overview
VidFlow is an Android video downloader and player with a built-in browser, a download popup that detects videos on a page, a video library, and a video player. MVP works.

## Tech Stack & Project Facts
- **Package Name / Namespace**: `com.vidflow.app`
- **SDK Versions**: `minSdk = 26`, `targetSdk = 35`, `compileSdk = 35`
- **Language & Toolchain**: Kotlin 2.1.0, AGP 8.7.3, KSP, Java/JVM Target 17
- **UI Framework**: 100% Jetpack Compose (Material 3, Compose BOM `2024.12.01`, Navigation Compose `2.8.5`, Activity Compose `1.9.3`, Coil Compose `2.7.0`, Android `WebView` + MPV `AndroidView` interop). No XML screen layouts (`app/src/main/res/layout` does not exist; XML is only used for app icons, strings, base theme, and FileProvider paths).
- **Architecture & Libraries**: MVVM with Dagger Hilt (`2.53.1`), Room (`2.6.1`), DataStore Preferences (`1.1.1`), OkHttp (`4.12.0`), Kotlin Coroutines/Flow (`1.9.0`), MPV Android Library (`io.github.abdallahmehiz:mpv-android-lib:0.1.9`).
- **Theme & Color Files**:
  - `app/src/main/java/com/vidflow/app/ui/theme/Color.kt`
  - `app/src/main/java/com/vidflow/app/ui/theme/Theme.kt`
  - `app/src/main/java/com/vidflow/app/ui/theme/Type.kt`

## Screens
- **Browser Screen** (`ui/browser/BrowserScreen.kt`): Built-in ad-blocking browser with tab switcher, bookmarks/history, and the detected-videos **Download Popup / Sheet** triggered by the video sniffer.
- **Downloads / Video Library Screen** (`ui/downloads/DownloadsScreen.kt`): Video library and active/completed download manager, including add-URL sheet, batch selection, sorting/filtering, and item actions.
- **Video Player Screen** (`ui/player/PlayerScreen.kt`): Full-screen hardware/MPV video player with gesture controls (double-tap skip arc, brightness/volume sliders, seekbar, speed/decoder menus).
- **Settings Screen** (`ui/settings/SettingsScreen.kt`): App configuration (theme mode, download threads, Wi-Fi only, ad-blocker toggle, storage management).
- **Legal Notice Screen** (`ui/legal/LegalNoticeScreen.kt`): First-launch legal compliance gate.

## Folder Structure (One Line Per Folder)
- `app/schemas/` — Exported Room database schemas.
- `app/src/main/java/com/vidflow/app/` — App entry points (`MainActivity.kt`, `VidFlowApp.kt`).
- `app/src/main/java/com/vidflow/app/data/local/` — Room database, DAO, entities, and download status enum.
- `app/src/main/java/com/vidflow/app/data/network/` — Multi-threaded HTTP and HLS download engine (`DownloadEngine.kt`).
- `app/src/main/java/com/vidflow/app/data/preferences/` — DataStore user preferences repository (`UserPreferencesRepository.kt`).
- `app/src/main/java/com/vidflow/app/data/repository/` — Download repository coordinating Room and download engine (`DownloadRepository.kt`).
- `app/src/main/java/com/vidflow/app/di/` — Hilt dependency injection modules (`DatabaseModule.kt`, `NetworkModule.kt`, `RepositoryModule.kt`).
- `app/src/main/java/com/vidflow/app/navigation/` — Navigation routes (`Screen.kt`) and root Compose `NavHost` (`VidFlowNavHost.kt`).
- `app/src/main/java/com/vidflow/app/service/` — Foreground download service, download queue manager, and boot receiver.
- `app/src/main/java/com/vidflow/app/ui/browser/` — Browser screen, ViewModel, ad-block engine, and video sniffer engine.
- `app/src/main/java/com/vidflow/app/ui/components/` — Shared UI components (`VidFlowBottomBar.kt`, `VidFlowIcons.kt`).
- `app/src/main/java/com/vidflow/app/ui/downloads/` — Video library / downloads screen and ViewModel.
- `app/src/main/java/com/vidflow/app/ui/legal/` — First-run legal notice screen (`LegalNoticeScreen.kt`).
- `app/src/main/java/com/vidflow/app/ui/player/` — Video player screen, ViewModel, and MPV player controller.
- `app/src/main/java/com/vidflow/app/ui/settings/` — Settings screen and ViewModel.
- `app/src/main/java/com/vidflow/app/ui/theme/` — Compose design tokens: colors (`Color.kt`), theme (`Theme.kt`), and typography (`Type.kt`).
- `app/src/main/java/com/vidflow/app/util/` — Utility helpers and blocked ad domains list (`BlockedDomains.kt`).
- `app/src/main/res/` — Android resources (`drawable/`, `mipmap-*/`, `values/`, `xml/`).

## Rules (Strict)
1. The current task is a STYLING-ONLY restyle. Layout, screen structure, navigation, and functionality must not change.
2. Do not add, remove, or move UI elements.
3. Follow `DESIGN_SYSTEM.md` for all UI work once it exists (and see `docs/design-prompt.md` for the baseline standards).
4. Keep Android's native back gesture and system navigation behavior.
5. Work on the `ui-refresh` branch only. Commit after each finished screen.
6. Before editing any code, show a plan and wait for approval.
7. Do not run Gradle builds or install APKs unless I ask.

---

## STANDARDS TO FOLLOW (reference content, use these as the baseline rules)

### APPLE HUMAN INTERFACE GUIDELINES (the iOS feel)
- **Layout**: standard screen margins of about 16pt. Spacing follows a rhythm of 4/8pt steps. Group related items closely and separate groups with clearly larger gaps. Content should breathe; avoid crowding edges.
- **Touch targets**: minimum 44x44pt for anything tappable. Small visuals can have a larger invisible hit area.
- **Typography**: a clear hierarchy built from a few styles, not many sizes. Reference iOS scale (pt): Large Title 34, Title 28, Title 2 22, Title 3 20, Headline 17 (semibold), Body 17, Callout 16, Subheadline 15, Footnote 13, Caption 12 and 11. Hierarchy comes from size and weight, rarely from color alone. Text must stay readable at larger user font sizes.
- **Shape**: rounded corners should be continuous (smooth, squircle-like) rather than plain circular arcs where Compose allows it. Nested shapes should have concentric radii (inner radius = outer radius minus padding).
- **Depth and materials**: use subtle blur, translucency and very soft shadows to show layering. Avoid heavy borders and hard drop shadows.
- **Color**: restrained palette, one accent color for interactive elements, semantic colors for states, full dark mode with proper contrast. Do not rely on color alone to convey meaning.
- **Motion**: motion should explain what is happening (where something came from, where it went), never decorate. Use spring-based, interruptible animations that feel physical, with gentle overshoot only where it adds life. Keep transitions short and responsive (roughly 200-400ms for most), respond to touch immediately, and make gestures (drag, swipe, pull) track the finger one-to-one. Respect the "reduce motion" accessibility setting.
- **Feedback**: every tap gets instant visual feedback (subtle highlight or slight scale on press).
- **Clarity**: one primary action per screen, familiar patterns, plain labels, deference to content (the video should be the hero, not the chrome).

### MATERIAL DESIGN 3 (Android conventions to keep)
- **Touch targets**: minimum 48x48dp. Spacing grid based on 4dp and 8dp.
- **Navigation**: bottom navigation bar for 3 to 5 top-level destinations, with an icon and a label each and a clear selected state. Respect system back gesture and predictive back; never block or override it. Content must handle edge-to-edge insets for both gesture navigation and 3-button navigation.
- **Type scale roles**: Display, Headline, Title, Body, Label, each in large/medium/small. Reference sizes (sp): Body Large 16, Body Medium 14, Body Small 12, Title Large 22, Title Medium 16, Label Large 14, Label Medium 12.
- **Shape scale (dp)**: extra small 4, small 8, medium 12, large 16, extra large 28.
- **Color**: use semantic roles (primary, surface, on-surface, outline, error and so on) instead of hardcoded colors, and define light and dark schemes.
- **Motion tokens**: short durations about 50-200ms for small elements, medium about 250-400ms for larger transitions, long about 450-600ms for full-screen. Standard easing curve: `cubic-bezier(0.2, 0, 0, 1)`. Emphasized decelerate (for things entering): `cubic-bezier(0.05, 0.7, 0.1, 1)`. Emphasized accelerate (for things leaving): `cubic-bezier(0.3, 0, 0.8, 0.15)`.
- **Components**: dialogs, bottom sheets, menus, snackbars and lists follow standard Android behavior (menus anchor to their trigger, sheets are draggable and dismissible, snackbars for transient feedback).
- **Accessibility**: contrast of at least 4.5:1 for body text and 3:1 for large text and icons, content descriptions on icons, text scales with system font size.

### HOW TO COMBINE THEM
- Where Apple and Material conflict, use Apple's look and motion feel, but keep Material's platform behavior (back gesture, insets, 48dp touch targets, menu anchoring).
- Notion decides the static look (spacing, type weight, buttons, cards, list rows). YouTube decides the video-specific parts.

### Notes & Typography Guidance
- These values are a baseline, not the official source. Both Apple and Google update their guidelines (including Material 3 Expressive).
- Apple's exact iOS fonts aren't available on Android (Apple's system font is restricted to Apple platforms), so keep **Inter** — it is the closest free match for the iOS and Notion look.
- **Reference Sources**:
  - **Apple Human Interface Guidelines**: the source for iOS spacing, typography, motion principles and component behavior. Main reference for the iOS feel.
  - **Material Design 3**: Android's official system. Useful for the platform conventions to keep (navigation, back behavior, touch targets), even with an iOS-inspired look.
