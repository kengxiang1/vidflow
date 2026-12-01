# VidFlow Design System

> Styling-only spec. Defines **how existing components look and move**, never which components exist or where they sit.
> Target: Jetpack Compose + Material 3 (BOM 2024.12.01). All tokens live in `ui/theme/` and are read through `MaterialTheme` / `VidFlowTheme` — no hardcoded colors, sizes or durations in screens.

**Direction:** Notion decides the static look (calm neutrals, type weight, buttons, cards, rows). Apple decides spacing feel and motion. YouTube decides video-specific parts. Material decides platform behavior (back gesture, insets, 48dp targets, menu anchoring).

---

## 1. Color

### 1.1 Theme modes
Three modes only: **Automatic** (follows system), **Light** (white), **Dark** (true black, OLED). The old grey "Dark" scheme is removed; the current "Black" becomes "Dark".

### 1.2 Neutral tokens

| Role (M3 name) | Light | Dark (true black) | Use |
|---|---|---|---|
| `background` | `#FFFFFF` | `#000000` | Screen background |
| `surface` | `#FFFFFF` | `#000000` | Top bars, same plane as background |
| `surfaceContainerLow` | `#F7F7F5` | `#0F0F0F` | Cards, grouped settings sections, video card body |
| `surfaceContainer` | `#F1F1EF` | `#161616` | Search fields, address bar, chips (unselected), segmented track |
| `surfaceContainerHigh` | `#EAEAE8` | `#1E1E1E` | Bottom sheets, dialogs, menus, nav bar / browser toolbar |
| `surfaceContainerHighest` | `#E3E3E1` | `#262626` | Segmented selected thumb, pressed rows, icon tiles |
| `onSurface` | `#1F1F1F` | `#F5F5F5` | Primary text and icons |
| `onSurfaceVariant` | `#6B6B6B` | `#A3A3A3` | Secondary text (meta, URLs, values) |
| `textTertiary` *(custom)* | `#8F8F8F` | `#7A7A7A` | Placeholders, disabled, inactive nav icons |
| `outline` | `#D9D9D6` | `#2E2E2E` | Unselected chip/radio border, focused field ring |
| `outlineVariant` | `#ECECEA` | `#1C1C1C` | Hairline dividers |
| `scrim` | `#000000` @ 40% | `#000000` @ 60% | Behind sheets/dialogs |
| `videoScrim` *(custom)* | `#000000` @ 0→55% gradient | same | Player overlay top/bottom, thumbnail badge |

Warm-neutral light greys are Notion-like; dark greys are pure neutral so they sit cleanly on OLED black.

### 1.3 Accent (drives every interactive color)
Accent = `primary`. It drives: filled buttons, selected chips, radio/check, switches, seekbar fill + thumb, progress bars, selected nav icon, focused field ring, links/text buttons, active segmented label. Text may use accent for links and text buttons.

| Accent | Light `primary` / `onPrimary` | Dark `primary` / `onPrimary` |
|---|---|---|
| **Monochrome (default)** | `#1F1F1F` / `#FFFFFF` | `#FFFFFF` / `#000000` |
| Beige | `#7A6342` / `#FFFFFF` | `#D4C2A8` / `#000000` |
| Blue | `#0066CC` / `#FFFFFF` | `#0A84FF` / `#000000` |
| Purple | `#5856D6` / `#FFFFFF` | `#7D7AFF` / `#000000` |
| Green | `#1A752F` / `#FFFFFF` | `#30D158` / `#000000` |
| Orange | `#C23200` / `#FFFFFF` | `#FF9F0A` / `#000000` |

- Monochrome contains **no beige or any hue** — it is pure black/white.
- `primaryContainer` = accent @ 12% over the current surface; `onPrimaryContainer` = accent. Used for selected-but-quiet states (selected list row, Ad Shield chip when accent is not monochrome).
- Light-mode accents are darkened from Apple's system colors and verified WCAG 2.1 AA (`>= 4.5:1`) against light surfaces (`#FFFFFF`, `#F7F7F5`, `#EAEAE8`).

### 1.4 Semantic colors (state only, always paired with icon or text)
| Role | Light | Dark | Use |
|---|---|---|---|
| `error` | `#D93025` | `#FF6B6B` | Failed download, destructive actions |
| `success` *(custom)* | `#1A752F` | `#30D158` | Ad Shield active, download complete |
| `warning` *(custom)* | `#B06000` | `#FFB340` | Paused / blocked-count badge |

### 1.5 Color rules
- One accent per screen. Settings icon tiles become **neutral**: `surfaceContainerHighest` tile, `onSurface` icon.
- Video content is the hero: chrome is neutral; never tint thumbnails or the player surface.
- System bars are transparent; content draws edge-to-edge. Fix: area under the download sheet must use the sheet color, not light grey.

---

## 2. Typography — Inter

Bundle Inter (Regular 400, Medium 500, SemiBold 600, Bold 700) in `res/font/`. One `FontFamily` used by every style. Times, durations, sizes and counters use tabular figures (`fontFeatureSettings = "tnum"`).

**Body size: 16sp.** Notion's mobile body is 16; Apple's 17pt Body is optically matched by 16sp Inter, which runs larger than SF Pro. Matches M3 Body Large.

| Token (M3 role) | Size / Line | Weight | Tracking | Used for |
|---|---|---|---|---|
| `headlineLarge` | 32 / 38 | Bold | −0.4sp | Screen titles ("Downloads", "Settings"), browser hero "VidFlow" |
| `headlineSmall` | 24 / 30 | SemiBold | −0.2sp | Sheet titles ("Detected Videos (1)") |
| `titleLarge` | 20 / 26 | SemiBold | −0.1sp | Dialog titles, settings app card name |
| `titleMedium` | 17 / 22 | SemiBold | 0 | Video card title, tab switcher title, player title, popup video title |
| `bodyLarge` | 16 / 24 | Regular | 0 | Row labels, inputs, body copy |
| `bodyMedium` | 14 / 20 | Regular | 0 | Meta (domain • size), URLs, row values, subtitle |
| `labelLarge` | 16 / 20 | SemiBold | 0 | Primary/secondary buttons |
| `labelMedium` | 14 / 18 | Medium | 0 | Chips, segmented control, text buttons, tab card title |
| `labelSmall` | 12 / 16 | Medium | +0.4sp | Section headers (existing caps text kept as-is), helper text |
| `caption` *(custom)* | 12 / 14 | SemiBold, tnum | 0 | Duration badge, player time, badge counts |

> ⚠️ Baseline note: the iOS Large Title is 34pt. I use **32sp** because Inter Bold at 34sp is noticeably heavier than SF at 34pt and already crowds the action icons on Downloads. Say if you want 34.

Rules:
- Hierarchy = size + weight first, then `onSurface` vs `onSurfaceVariant`. Never more than 3 styles in one component.
- All sizes in `sp`; layouts must survive 1.3× font scale (titles wrap to 2 lines, then ellipsize; labels like "Accent Color" get priority over values, values ellipsize first).
- Titles of videos: max 2 lines. Domains/URLs: 1 line, middle-ellipsis not required.

---

## 3. Spacing (4dp grid)

| Token | dp | Typical use |
|---|---|---|
| `space2` | 2 | Title ↔ meta line nudge |
| `space4` | 4 | Icon ↔ tight label, badge padding vertical |
| `space8` | 8 | Chip gap, icon ↔ text, between related lines |
| `space12` | 12 | Inside compact containers, row vertical padding |
| `space16` | 16 | **Screen margin**, card padding, row horizontal padding |
| `space20` | 20 | Sheet horizontal padding |
| `space24` | 24 | Between cards in a list, between header and content |
| `space32` | 32 | Between settings groups / sections |
| `space48` | 48 | Hero block separation (browser start page) |

Rules: related items 4–8dp apart, groups 24–32dp apart. Minimum touch target **48×48dp** (invisible hit area allowed around smaller visuals, e.g. card overflow ⋮, tab close ×).

---

## 4. Shape

| Token | dp | Use |
|---|---|---|
| `extraSmall` | 4 | Duration badge, progress bar ends |
| `small` | 8 | Icon tiles, segmented thumb (= track 12 − 4 padding) |
| `medium` | 12 | Buttons, segmented track, thumbnails inside padded containers, tab preview |
| `large` | 16 | Cards (video, settings group, tab card, popup content), menus |
| `extraLarge` | 28 | Bottom sheet top corners, dialogs |
| `full` | 50% | Search/address fields, chips, FABs, radio, avatars, swatches |

- **Concentric rule:** inner radius = outer radius − padding (e.g. tab card 16 with 4dp inset → preview 12).
- Edge-to-edge thumbnails in a card clip to the card's top corners (16), bottom corners square.
- Plain `RoundedCornerShape` everywhere. No squircle shape (difference too small to justify).

---

## 5. Elevation, borders, dividers

- **Depth = tonal steps, not borders.** Remove 1px outlines from video cards, tab cards, settings groups and the popup card.
- **Shadows** only on things that float above content: FABs, bottom sheets (light mode), menus, snackbars. Soft: `shadowElevation 6dp`, ambient/spot color black @ 8% (light), none in dark (tone does the work).
- **Blur:** browser bottom toolbar + nav bar, player overlay buttons may use `RenderEffect` blur (radius 24dp) over a 80% `surfaceContainerHigh` fill on API 31+. API 26–30 fallback: solid `surfaceContainerHigh`. Never blur video content itself.
- **Dividers:** 1px (`Dp.Hairline`) `outlineVariant`. In grouped lists, inset to the text start (after the icon tile). No divider between toolbar and nav bar — use one shared surface.
- Selected/outlined controls (unselected chip, radio) use 1dp `outline`.

---

## 6. Components

Each spec covers existing components only.

### 6.1 Buttons
| Variant | Spec |
|---|---|
| Primary (filled) | Height 48, radius `medium`, `primary` / `onPrimary`, `labelLarge`, 16dp horiz padding, leading icon 20dp + 8dp gap |
| Secondary (tonal) | Same size, `surfaceContainer` fill, `onSurface` text (e.g. "+ New tab") |
| Text button | `labelMedium`/`labelLarge` in `primary`, 48dp target, no fill ("Done") |
| Icon button | 48dp target, 24dp icon, `onSurface`; disabled = `textTertiary` |
| FAB | 56dp circle, `primary` / `onPrimary`, 24dp icon, soft shadow |
Pressed: scale 0.97 + 8% `onSurface` overlay. Disabled: 38% opacity.
- ✅ One primary button per screen/sheet. ✅ Consistent icon weight (outlined, 2dp stroke).
- ❌ No gradients, no hard shadows, no pill-shaped full-width buttons, no accent on secondary buttons.

### 6.2 Cards
`surfaceContainerLow`, radius `large`, padding 16, no border, 24dp between cards.
- ✅ Press = scale 0.98 + overlay. ✅ Content clipped to shape.
- ❌ No card inside a card or inside a sheet (popup content sits directly on sheet). ❌ No outlines in either mode.

### 6.3 List rows (settings, menus, history/bookmarks)
Min height 56 (single line) / 72 (two line). Padding 16 horiz, 12 vert. Leading icon tile 32dp, radius `small`, `surfaceContainerHighest`, 20dp `onSurface` icon, 16dp gap. Label `bodyLarge`; value `bodyMedium onSurfaceVariant`, right-aligned, trailing chevron/selector 20dp `textTertiary`. Inset hairline dividers.
- ✅ Whole row is the tap target. ✅ Labels never truncate before values.
- ❌ No colored icon tiles. ❌ No full-bleed dividers inside groups.

### 6.4 Inputs (search & address fields)
Height 48, radius `full`, `surfaceContainer` fill, no border; focused = 1.5dp `primary` ring. Leading icon 20dp `onSurfaceVariant`, text `bodyLarge`, placeholder `textTertiary`. Library search uses the same pill style (replaces underline).
- ❌ No underline fields. ❌ No different heights between the hero search and address bar visuals beyond 48 vs 52 (hero may be 52).

### 6.5 Chips & segmented control
Chips: height 36 (48dp target), radius `full`, 14dp horiz padding, `labelMedium`. Unselected `surfaceContainer` + `onSurface`; selected `primary` / `onPrimary`. 8dp gap; horizontally scrolling rows bleed to the screen/sheet edge (content padding, not clip).
Segmented: track `surfaceContainer` radius `medium` padding 4, thumb `surfaceContainerHighest` radius `small`, active label `onSurface` SemiBold, inactive `onSurfaceVariant`.
Status chips (Ad Shield, Open Tabs): `surfaceContainer`, icon + text; Ad Shield icon uses `success`.

### 6.6 Bottom sheets
`ModalBottomSheet`, `surfaceContainerHigh`, top radius `extraLarge`, drag handle 36×4dp `outline` with 12dp top margin, horizontal padding 20, title `headlineSmall`, close button = icon button. Scrim per §1.2. Navigation-bar inset filled with sheet color.
- ✅ Draggable, dismiss on swipe/scrim/back (predictive back honored).
- ❌ No inner bordered card. ❌ Never block the back gesture.

### 6.7 Dialogs
`surfaceContainerHigh`, radius `extraLarge`, padding 24, title `titleLarge`, body `bodyMedium onSurfaceVariant`, actions as text buttons right-aligned (destructive in `error`).
- ❌ No icons on every dialog; ❌ no full-width filled buttons.

### 6.8 Navigation bar (bottom)
Icon-only (per your decision). Shares one surface with the browser toolbar (`surfaceContainerHigh`, blur rule §5), no top divider. Height 64 + nav inset. Icons 24dp: selected `primary` + filled variant, unselected `textTertiary` outlined. Selected indicator: 48×32 pill `primaryContainer`-style (accent @ 12%; in Monochrome = `onSurface` @ 10%).
- ✅ Every icon has a `contentDescription` ("Browser", "Downloads", "Settings").
- ✅ Labels appear wherever these destinations show in menus or Settings.
- ❌ No glow. ❌ No color as the only selected cue (fill + indicator too).
> Note: M3 recommends labels on bottom nav; icon-only is a deliberate deviation you chose. It's acceptable with 3 recognizable icons.

### 6.9 Video card (library, YouTube-inspired)
- Thumbnail 16:9, full card width, top corners `large`, `surfaceContainer` placeholder while loading (Coil crossfade 200ms).
- Duration badge: bottom-right, 8dp inset, `#000000` @ 75%, white `caption` tnum, padding 6×2, radius `extraSmall`.
- Progress (active downloads): one continuous 3dp bar on the thumbnail's bottom edge, track white @ 30%, fill `primary` (Monochrome dark = white). Replaces segmented bar.
- Body: padding 16; title `titleMedium` 2 lines; meta `bodyMedium onSurfaceVariant` ("domain • size", tnum); overflow ⋮ icon button top-aligned with title.
- ❌ No border, ❌ no text directly on thumbnails without the badge background.

### 6.10 Download popup (Detected Videos sheet)
Uses §6.6. Content directly on sheet: title `titleMedium`, duration `bodyMedium onSurfaceVariant`, 16dp gap, "Select Resolution" `labelSmall onSurfaceVariant`, 8dp, chip row (§6.5, bleeds to edge), 24dp, primary button full content width (§6.1). Multiple videos separated by 24dp + hairline.
- ❌ No beige unless Beige accent is selected.

### 6.11 Player controls
Overlay on video: top and bottom gradients `videoScrim`. All content white (`#FFFFFF`), independent of theme — player is always dark.
- Top bar: back chevron, title `titleMedium` (1 line, uses full available width), domain `bodyMedium` white @ 70%; action icons 24dp outlined, consistent weight (decoder icon white, not accent).
- Center: skip ±10 icons 36dp, play/pause 56dp, with 48dp+ targets; optional circular black @ 35% backdrop (blur API 31+).
- Bottom: time `caption`-style 14sp tnum, current white SemiBold / total white @ 70%. Seekbar: track 3dp white @ 30%, buffered white @ 50%, played `primary`; thumb 12dp `primary`, grows to 18dp while dragging.
- Double-tap skip arc and brightness/volume sliders: white @ 20% fill, white icons, `caption` value.
- ✅ Respect display cutout + nav insets. ❌ No accent-colored icons other than the seekbar.

### 6.12 Tab switcher cards
`surfaceContainerLow`, radius `large`, padding 4 around preview (preview radius `medium`, concentric). Header row: favicon 24dp circle, title `labelMedium` 1 line, close × 20dp in 48dp target. Selected tab: 2dp `primary` ring.

### 6.13 Mini player (spec for later — NOT to be built now)
Height 64, `surfaceContainerHigh`, docked above the nav bar, top radius `large`. 16:9 thumbnail 48dp tall radius `small`, title `labelMedium` + domain `labelSmall`, play/pause + close icon buttons, 2dp progress line on top edge in `primary`. Expands to player via shared element (thumbnail → video surface) with smooth spring; swipe down to dismiss.

---

## 7. Motion

### 7.1 Durations (tweens)
| Token | ms | Use |
|---|---|---|
| `short1` / `short2` / `short3` / `short4` | 50 / 100 / 150 / 200 | Press overlays, icon swaps, fades, color changes |
| `medium1` / `medium2` / `medium4` | 250 / 300 / 400 | Chip/segment selection, expand/collapse, dialogs |
| `long2` | 500 | Full-screen route transitions |

### 7.2 Easing
| Token | Curve | Use |
|---|---|---|
| `standard` | `CubicBezierEasing(0.2f, 0f, 0f, 1f)` | Anything that moves on screen and stays |
| `emphasizedDecelerate` | `CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)` | Entering (sheets, dialogs, overlays appearing) |
| `emphasizedAccelerate` | `CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)` | Leaving (dismiss, overlay hide) |

### 7.3 Springs (preferred for anything physical / interruptible)
| Token | `dampingRatio` | `stiffness` | Feel / use |
|---|---|---|---|
| `springSnappy` | 1.0 | 1500 (`StiffnessMedium`) | Press scale, toggles, thumb grow |
| `springSmooth` | 1.0 | 400 (`StiffnessMediumLow`) | Sheets settling, expand/collapse, layout size changes, seekbar release |
| `springGentle` | 0.8 | 400 | Selected indicators (nav pill, segmented thumb, chip), FAB appear — slight overshoot |
| `springSlow` | 1.0 | 200 (`StiffnessLow`) | Route transitions, shared element |

> Baseline note: M3 Expressive moves to a spring `MotionScheme`, but it isn't available in BOM 2024.12.01, so springs are defined directly as `spring(...)` specs. Your easing/duration baseline is correct and kept for tweens.

### 7.4 Interaction map
| Interaction | Animation |
|---|---|
| Any tap | Instant (0ms delay) 8% overlay, `short2` fade; scale 0.97 (buttons) / 0.98 (cards) via `springSnappy`, release with same |
| Nav tab switch | Content crossfade `short4` `standard`; indicator pill slides/scales `springGentle`; icon outlined→filled `short3` |
| Screen push (e.g. library → player) | Fade + 4% scale-up, `springSlow`; optional shared element thumbnail → player |
| Bottom sheet open / close | Slide via `springSmooth` (open), `emphasizedAccelerate` `medium2` (close); scrim fade `medium1`; drag tracks finger 1:1, release uses velocity |
| Dialog | Fade + scale 0.94→1, `emphasizedDecelerate` `medium1`; exit `short4` accelerate |
| Chip / segmented selection | Fill color `short4`; segmented thumb slides `springGentle` |
| Player overlay show/hide | Fade `short4` in (`emphasizedDecelerate`), `medium1` out (`emphasizedAccelerate`); auto-hide after 3s |
| Play ↔ pause icon | Crossfade + scale 0.8→1 `springSnappy` |
| Seek thumb | Grows on drag `springSnappy`; position tracks finger 1:1 |
| Double-tap skip arc | Ripple-out fade `medium2` `standard` |
| Download progress | `animateFloatAsState` with `springSmooth`, never jumps backward visibly |
| List item add/remove | `animateItem()` with `springSmooth` placement, fade `short4` |
| Thumbnail load | Coil crossfade 200ms |
| Snackbar | Slide-up + fade `medium1` decelerate; exit `short4` accelerate |
| FAB show/hide on scroll | Scale + fade `springGentle` |

### 7.5 Reduce motion
Read `Settings.Global.ANIMATOR_DURATION_SCALE`; when 0 (or the user disabled animations): replace slides/scales with `short3` crossfades, disable overshoot (all springs → `dampingRatio 1`), no shared elements. Gestures still track the finger.

### 7.6 Motion don'ts
- ❌ No decorative/looping animation, no animation > 500ms, no delay before tap feedback.
- ❌ Never animate back/predictive-back with custom overrides that block the system gesture.

---

## 8. Global do's and don'ts
- ✅ Every color/size/duration from theme tokens. ✅ 48dp targets. ✅ Edge-to-edge with correct insets (gesture + 3-button). ✅ `contentDescription` on every icon-only control. ✅ 4.5:1 body / 3:1 large text & icons.
- ❌ Don't add, remove or move UI elements. ❌ Don't change navigation or behavior. ❌ Don't restyle WebView page content or the MPV surface. ❌ Don't use color as the only signal.
