# VidFlow – Design Decisions

> This file records decisions made for **OPEN** items and other architectural choices.
> Updated as the project progresses.

---

## 1. App Name & Identity

| Item | Decision | Rationale |
|------|----------|-----------|
| App name | **VidFlow** | Original name, no resemblance to the reference app. Suggests smooth video playback. |
| Package name | `com.vidflow.app` | Standard reverse-domain naming. |
| Icon | TBD – will design a minimal, original icon (gradient play-button motif) | Must be original per spec §12.1 |

## 2. Minimum SDK

| Item | Decision | Rationale |
|------|----------|-----------|
| minSdk | **API 26 (Android 8.0)** | As suggested in spec. Covers 95%+ of active devices. Gives us access to notification channels, adaptive icons, and Java 8+ APIs. |

## 3. Architecture

| Item | Decision | Rationale |
|------|----------|-----------|
| Architecture pattern | **MVVM + Clean-ish** | ViewModels + Repository + Room. Simple and standard for this scope. Full Clean Architecture (use cases layer) deferred unless complexity demands it. |
| Navigation | **Compose Navigation with type-safe routes** | Single-activity, three bottom tabs. |

## 4. Player Decoder Defaults

| Item | Decision | Rationale |
|------|----------|-----------|
| Default decoder mode | **Auto** (HW → HW+ → SW) | Spec §5 recommendation. Maximizes battery efficiency by defaulting to hardware `mediacodec`, seamlessly cascading to `mediacodec-copy` or software if decode drops or fails. |
| Video output configuration | `vo=gpu`, `gpu-context=android`, `opengl-es=yes`, `video-sync=audio`, `framedrop=vo`, `keep-open=yes`, `hwdec-codecs=all` | Proven zero-copy OpenGL ES rendering pipeline on Android SurfaceView. `video-sync=audio` prevents AV desync. `framedrop=vo` avoids stuttering when rendering high-bitrate frames under load. |
| Auto fallback threshold | Spiking >25 dropped frames within 3s, premature EOF, or `hwdec-current=="no"` while requesting `mediacodec` | Empirically calibrated: 25 dropped frames over 3 seconds indicates hardware decoder stalls or unsupported profile level; fallback restores smooth presentation before user notices prolonged stutter. |
| Hold-speed default | **2×** | Simplest default; user can change to 4× or 8× in settings. |
| Skip duration default | **10 seconds** | YouTube convention, most familiar to users. |

## 5. Downloads

| Item | Decision | Rationale |
|------|----------|-----------|
| Concurrent downloads | **3** (default, configurable 1–5) | Per spec §4. |
| Storage | **App-specific external directory** (fallback to MediaStore on API 29+) | Avoids MANAGE_EXTERNAL_STORAGE permission. |
| Foreground service type (`M-10`) | `foregroundServiceType="dataSync"` | Chosen over `JobScheduler.setUserInitiated` because interactive downloads require instant startup upon user tap, granular sub-second pause/resume/cancel controls from notification action intents, and continuous progress reporting without job execution quota throttling or deferral under battery saver. Android 14+ explicitly supports `dataSync` for user-initiated data transfers. |

## 6. Theme & Typography

| Item | Decision | Rationale |
|------|----------|-----------|
| Font | **Inter** (bundled) | Spec §3 recommends Inter as SF Pro equivalent. Will bundle as an asset. Initially using system sans-serif until Inter font files are added. |
| OLED dark mode | **Separate toggle** in appearance settings | True black (#000000) background option. |

## 7. Browser

| Item | Decision | Rationale |
|------|----------|-----------|
| Ad-block engine | **Pure Kotlin In-Memory EasyList / EasyPrivacy Evaluator** | Avoids heavy NDK toolchain dependency in local builds while achieving sub-millisecond rule evaluation, exception checking, and cosmetic rule generation. |
| Filter lists | **EasyList + EasyPrivacy** | Standard, well-maintained lists with local persistent cache and remote background refresh. |

## 8. Downloader Core (Milestone 2)

| Item | Decision | Rationale |
|------|----------|-----------|
| Network engine | **OkHttp streaming with 32KB buffer** | Lightweight, robust, connection pooling. |
| Resumption | **HTTP Range header + `.part` temporary file** | Preserves partial bytes across pauses/restarts. Atomic rename upon completion. |
| Progress throttling | **400ms interval** | Avoids SQLite/Room write thrashing and excessive UI recompositions. |
| Thumbnail generation | **`MediaMetadataRetriever` keyframe extraction** | Automatic generation of video preview thumbnails saved to cache. |
| File access | **`FileProvider` (`${applicationId}.fileprovider`)** | Android 7+ safe content URI generation without file exposure exceptions. |

---

## 9. Built-in Player (Milestone 3)

| Item | Decision | Rationale |
|------|----------|-----------|
| Engine | **libmpv via `mpv-android-lib:0.1.9`** | Comprehensive codec coverage (AV1, HEVC, VP9, H.264, Vorbis, Opus, FLAC), native ASS subtitle styling, and fine-grained runtime property control. |
| Surface Lifecycle | `SurfaceHolder.Callback` with clean detach (`vo=null`) | Prevents EGL crash when destroying/recreating SurfaceView across screen orientation changes and back stack transitions. |
| Decoder Modes & Fallback | `HW` (`mediacodec`), `HW+` (`mediacodec-copy`), `SW` (`no`), `AUTO` | Auto mode defaults to hardware acceleration (`mediacodec`). If hardware decoding stalls (>25 frame drop spikes in 3s) or fails with premature EOF, runtime transitions to `mediacodec-copy` then `no` (software) with seamless resume. |
| Aspect Ratio Modes | `Fit` (`panscan=0`), `Fill` (`video-aspect-override`), `Zoom` (`panscan=1`) | Fits letterbox, fills screen dimensions, or crops borders to zoom. |
| Gesture Architecture | Unified `awaitEachGesture` pointer loop | Eliminates gesture conflicts between double-tap seek stacking (+10s, +20s, +30s), long-press hold-speed with vertical modulation, horizontal middle scrubbing, and vertical edge drag for brightness/volume. |

---

## 10. Built-in Browser & Video Sniffer (Milestone 4)

| Item | Decision | Rationale |
|------|----------|-----------|
| Multi-Tab Architecture | `BrowserTab` entity with in-memory map & active tab tracking | Full multi-tab state isolation with URL, title, navigation stack (`canGoBack`, `canGoForward`), and per-tab video detection list. |
| Sniffing Pipeline | Two-stage detection: network request interception + DOM JS bridge | Intercepts direct `.mp4` and `video/*` requests in `WebViewClient.shouldInterceptRequest`, supplemented by injected DOM MutationObserver scanning `<video>` and `<source>` tags. |
| Probing & Verification | Lightweight HTTP `HEAD` with fallback `Range: bytes=0-0` | Validates file size, mime type, and Content-Disposition filename without downloading full stream payloads. |
| DRM & Unsupported Stream Handling | Neutral status message `"This video can't be saved"` (Spec §12.2) | Detects EME key-system access, DASH (`.mpd`), SmoothStreaming (`.ism`), and DRM response headers (`X-DRM`, `Content-Protection`), disabling download actions cleanly. |

---

## 11. Ad Blocking & Pop-up Blocking (Milestone 5)

| Item | Decision | Rationale |
|------|----------|-----------|
| Rule Evaluation Engine | `AdBlockEngine` with Fast Hash Sets & Domain Anchor matching | ABP rule format parser (`||domain^`, `@@||`, `##selector`) evaluating exception rules first, protecting first-party assets from false positives. |
| Cosmetic CSS Injection | Dynamic `<style>` injection with `display: none !important;` | Injected into DOM upon `onPageFinished` to collapse placeholder advertisement frames and banner space. |
| Pop-up Blocking | `WebChromeClient.onCreateWindow` suppression | Blocks unsolicited new windows/pop-unders, surfacing subtle non-intrusive notification toast. |
| Per-Site Shield Controls | Persistent `disabledShieldDomains` in DataStore | Users can toggle shield protection on a per-domain basis via address bar shield popover. |

---

## 12. Polish & Play Compliance (Milestone 6)

| Item | Decision | Rationale |
|------|----------|-----------|
| Haptic Feedback | `LocalHapticFeedback` (`LongPress`) on key gestures | Delivers subtle tactile feedback for hold-to-speed activation, double-tap skip, multi-select long press, and video download confirmation. |
| Version Dynamic Binding | `BuildConfig.VERSION_NAME` | Replaces hardcoded version placeholders in settings with true build metadata. |
| Data Clearing | `clearBrowsingAndAppData` in Settings & Browser | Cleans WebView cache, cookies, web storage, and per-site shield preferences on demand. |
| Prohibited Domains Compliance | Strict refusal via `BlockedDomains` | Prevents detection, link preview, or downloading from YouTube, Netflix, Disney+, Prime Video, Spotify, etc., with zero promotional tiles on start page. |

---

*Last updated: 2026-10-23*
