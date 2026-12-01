I'm building an Android video downloader and player app. It has a built-in browser, a download popup that detects videos on a page, a video library, and a video player. The MVP is almost complete and works. I now want to refine the UI.

TECH: 100% Jetpack Compose (no XML layouts exist). Material 3, Compose BOM 2024.12.01, Navigation Compose 2.8.5, Coil 2.7.0, minSdk 26, targetSdk 35. Theme files: Color.kt, Theme.kt, Type.kt. The built-in browser uses an Android WebView and the player uses MPV, both through AndroidView.

SCREENS: BrowserScreen (browser plus the detected-videos download popup/sheet), DownloadsScreen (library and download queue), PlayerScreen, SettingsScreen, LegalNoticeScreen (first-launch gate).

LIMITS TO RESPECT:
- Web page content inside the WebView and the MPV video surface cannot be restyled. Only the app chrome around them can (toolbars, address bar, popup, player controls overlay).
- minSdk is 26, so blur and translucency effects (Modifier.blur, RenderEffect) only work on Android 12+ (API 31). Any frosted-glass look needs a solid or semi-transparent fallback for older devices.
- Compose does not have continuous (squircle) corners built in. Plain RoundedCornerShape is fine; use a custom shape only if the difference is clearly worth it.
- Shared-element transitions are available in this Compose version but still marked experimental. Use them only where they clearly improve a transition (e.g. thumbnail to player).

SCOPE (important):
The layout, screen structure, navigation, and all functionality are already implemented and must not change. This is a styling-only pass. The design system should define how the existing components look (colors, typography, spacing, corner radii, elevation, motion), not what components exist. Do not move, add, or remove UI elements. Base everything on the screenshots of my current app in the screenshots/ folder.

STYLE DIRECTION:
Minimal, sleek, modern, and intuitive.
- Notion: spacing, typography, buttons, cards, list rows, and the calm neutral feel.
- iOS / Apple apps: spacing feel and motion. Animations must be refined, elegant, and smooth, never choppy. Use spring-based and soft-eased transitions, gentle press feedback, and smooth bottom sheets.
- YouTube: video cards (16:9 thumbnail, title, duration badge), player controls, mini player, and navigation.
- Font: Inter.

STANDARDS TO FOLLOW (reference content, use these as the baseline rules):

APPLE HUMAN INTERFACE GUIDELINES (the iOS feel)
- Layout: standard screen margins of about 16pt. Spacing follows a rhythm of 4/8pt steps. Group related items closely and separate groups with clearly larger gaps. Content should breathe; avoid crowding edges.
- Touch targets: minimum 44x44pt for anything tappable. Small visuals can have a larger invisible hit area.
- Typography: a clear hierarchy built from a few styles, not many sizes. Reference iOS scale (pt): Large Title 34, Title 28, Title 2 22, Title 3 20, Headline 17 (semibold), Body 17, Callout 16, Subheadline 15, Footnote 13, Caption 12 and 11. Hierarchy comes from size and weight, rarely from color alone. Text must stay readable at larger user font sizes.
- Shape: rounded corners should be continuous (smooth, squircle-like) rather than plain circular arcs where Compose allows it. Nested shapes should have concentric radii (inner radius = outer radius minus padding).
- Depth and materials: use subtle blur, translucency and very soft shadows to show layering. Avoid heavy borders and hard drop shadows.
- Color: restrained palette, one accent color for interactive elements, semantic colors for states, full dark mode with proper contrast. Do not rely on color alone to convey meaning.
- Motion: motion should explain what is happening (where something came from, where it went), never decorate. Use spring-based, interruptible animations that feel physical, with gentle overshoot only where it adds life. Keep transitions short and responsive (roughly 200-400ms for most), respond to touch immediately, and make gestures (drag, swipe, pull) track the finger one-to-one. Respect the "reduce motion" accessibility setting.
- Feedback: every tap gets instant visual feedback (subtle highlight or slight scale on press).
- Clarity: one primary action per screen, familiar patterns, plain labels, deference to content (the video should be the hero, not the chrome).

MATERIAL DESIGN 3 (Android conventions to keep)
- Touch targets: minimum 48x48dp. Spacing grid based on 4dp and 8dp.
- Navigation: bottom navigation bar for 3 to 5 top-level destinations, with an icon and a label each and a clear selected state. Respect system back gesture and predictive back; never block or override it. Content must handle edge-to-edge insets for both gesture navigation and 3-button navigation.
- Type scale roles: Display, Headline, Title, Body, Label, each in large/medium/small. Reference sizes (sp): Body Large 16, Body Medium 14, Body Small 12, Title Large 22, Title Medium 16, Label Large 14, Label Medium 12.
- Shape scale (dp): extra small 4, small 8, medium 12, large 16, extra large 28.
- Color: use semantic roles (primary, surface, on-surface, outline, error and so on) instead of hardcoded colors, and define light and dark schemes.
- Motion tokens: short durations about 50-200ms for small elements, medium about 250-400ms for larger transitions, long about 450-600ms for full-screen. Standard easing curve: cubic-bezier(0.2, 0, 0, 1). Emphasized decelerate (for things entering): cubic-bezier(0.05, 0.7, 0.1, 1). Emphasized accelerate (for things leaving): cubic-bezier(0.3, 0, 0.8, 0.15).
- Components: dialogs, bottom sheets, menus, snackbars and lists follow standard Android behavior (menus anchor to their trigger, sheets are draggable and dismissible, snackbars for transient feedback).
- Accessibility: contrast of at least 4.5:1 for body text and 3:1 for large text and icons, content descriptions on icons, text scales with system font size.

HOW TO COMBINE THEM
- Where Apple and Material conflict, use Apple's look and motion feel, but keep Material's platform behavior (back gesture, insets, 48dp touch targets, menu anchoring).
- Notion decides the static look (spacing, type weight, buttons, cards, list rows). YouTube decides the video-specific parts.

STEPS:
1. Audit my screenshots. List the styling inconsistencies you see (spacing, colors, font sizes, corner radii, elevation, button styles).
2. Ask me any questions you need about my preferences.
3. Write DESIGN_SYSTEM.md containing:
   - Color tokens (light and dark mode)
   - Type scale using Inter
   - Spacing scale
   - Corner radii
   - Elevation and divider rules
   - Component specs for: buttons, cards, list rows, bottom sheets, dialogs, navigation bar, video card, download popup, player controls, mini player
   - A motion section: durations, easing curves, spring parameters, and which interactions get which animation
   - Do's and don'ts for each component
4. Save the file, then STOP and wait for my approval. Do not change any app code yet.

After I approve: convert the tokens into theme code in one central place, replace hardcoded values screen by screen, then do a final animation pass.
