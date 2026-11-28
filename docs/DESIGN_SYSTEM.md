# Midnight Resonance — WaveLink design system

WaveLink — Your sound. Untethered. Premium, calm, professional audio aesthetic: deep midnight blue, electric violet, restrained aqua highlights, rounded Material 3 surfaces and actual audio-reactive visualization. Android is native Compose Material 3; Linux uses MUI with explicit M3-aligned theme/component overrides (MUI defaults are not Material 3 parity). No default-looking boilerplate, gratuitous gradients or neon text.

## Tokens and theme

Canonical source proposed: design/tokens.json, versioned schema. Generate Kotlin ColorScheme/Typography/Shapes and TypeScript CSS variables/MUI theme from same source; CI checks generated files are current. Use semantic roles, not hard-coded palette in feature screens. Fixed brand theme default follows system light/dark; Android dynamic wallpaper colors optional, off by default, never override semantic warning/error without contrast validation.

| Token | Midnight Dark | Porcelain Light |
|---|---|---|
| primary | #A78BFA | #6944C1 |
| onPrimary | #20153B | #FFFFFF |
| primaryContainer | #30264A | #E5DAFF |
| onPrimaryContainer | #E5DAFF | #27164B |
| secondary | #2DD4BF | #087F72 |
| onSecondary | #003731 | #FFFFFF |
| secondaryContainer | #123D3A | #C9F5ED |
| onSecondaryContainer | #B1F0E4 | #003C35 |
| tertiary / brand indigo | #A5B4FC | #4F46B8 |
| onTertiary | #1D245B | #FFFFFF |
| tertiaryContainer | #292F60 | #E0E3FF |
| onTertiaryContainer | #E0E3FF | #222A63 |
| background / surface | #0B0E17 | #F7F7FC |
| onSurface / onBackground | #F1F3FA | #151A28 |
| surfaceContainerLowest | #090C14 | #FFFFFF |
| surfaceContainerLow | #111522 | #F3F1F9 |
| surfaceContainer | #151A28 | #EFEDF6 |
| surfaceContainerHigh | #1D2335 | #E9E6F1 |
| surfaceContainerHighest | #242C3E | #E2DFED |
| surfaceVariant | #242C3E | #E7E3F3 |
| onSurfaceVariant | #9CA8BF | #51586B |
| outline | #78849D | #71697F |
| outlineVariant | #41495F | #C9C2D5 |
| error | #F87171 | #B42318 |
| onError | #380909 | #FFFFFF |
| errorContainer | #4C1D22 | #FEE4E2 |
| onErrorContainer | #FFDAD6 | #670B09 |
| inverseSurface | #F1F3FA | #242C3E |
| inverseOnSurface | #151A28 | #F1F3FA |
| inversePrimary | #6944C1 | #A78BFA |
| scrim / shadow | #000000 | #000000 |

Brand indigo base #6366F1; gradient from #A78BFA to #2DD4BF reserved for logo, small waveform and hero accents, not body text or semantic buttons. Semantic success #34D399 dark / #047857 light; warning #FBBF24 / #925700; info #60A5FA / #1757A5. Use matching accessible on-color/container tokens and state icons. Verify all actual foreground/background pairs, disabled/focus/hover/selected states, gradients and text contrast (normal text >=4.5:1, large text and meaningful non-text UI >=3:1 where WCAG applicable). Table is a proposed token baseline, not a completed contrast audit; adjust failing pairs consistently. Include missing Material 3 fixed/dim/bright roles supported by pinned library, generated and audited.

## Typography

Bundle font assets locally (SIL OFL or verified actual upstream licenses, include license notices). No Google Fonts network call at runtime. Manrope 600/700/800 headings; Inter 400/500/600 UI; JetBrains Mono 400/500 metrics and diagnostics, tabular numbers. Android use sp and fontScale; web use rem relative to user settings. Fallback system sans/monospace for missing glyphs.

| Role | Family | Size / line height | Weight |
|---|---|---|---|
| Product/display | Manrope | 32/40 | 800 |
| Large heading | Manrope | 28/36 | 700 |
| Screen title | Manrope | 24/32 | 700 |
| Card title | Manrope | 18/26 | 600 |
| Body | Inter | 16/24 | 400 |
| Body small | Inter | 14/20 | 400 |
| Button/label | Inter | 14/20 | 600 |
| Caption | Inter | 12/18 | 500 |
| Primary metric | JetBrains Mono | 24/32 | 500 |
| Technical details | JetBrains Mono | 12/18 | 400 |

## Layout, components and motion

Spacing multiples of 4: 4,8,12,16,20,24,32,40; phone outer padding 16–24, card internal 16–24. Corner radii 4,8,12,16,24,28, full; cards 20–24, dialog 28, pills full. Tonal elevation rather than heavy shadow; outlines distinguish adjacent surfaces where needed. One primary filled action per context; secondary tonal/outlined and text actions. Material Symbols Rounded icons bundled or converted to vector assets with verified licenses; icons with text labels for critical states. Android system bars edge-to-edge with insets and correct contrast. Desktop sidebar 200–240 px expanded, compact rail 64–72 px; responsive layout and OS scale. Use Material 3 app bars, navigation bars, cards, sliders, switches, dialog, snackbar, progress indicators; no custom control if accessible native component adequate.

Waveform/level meter is derived from downsampled PCM amplitude/RMS, zero when idle/muted according to displayed stage; distinguish sender activity from actual phone playout. No animated fake activity in production. Update <=30 fps only when visible; no raw PCM transferred to UI. Hero circular connection graphic optional; no giant empty decorative panels on small screens. Motion 100 ms immediate, 200 ms standard, 300 ms emphasized; reduced-motion disables decorative pulsing, waveform can use static meter, no rapid flashing. Haptics only user action, follow OS settings.

## Logo and application assets

Use a stylized W-shaped waveform mark with rounded ends, violet-to-aqua gradient on Graphite/Midnight background, simple silhouette legible at 16/24 px. Wordmark Manrope ExtraBold, Wave in Porcelain and Link in violet on dark, accessible inverse on light. Produce original SVG master, monochrome variants, Android adaptive foreground/background/monochrome layers and Linux SVG/PNG sizes 16/24/32/48/64/128/256; safe zones and legibility tested. Do not reuse Bluetooth trademark or Elgato branding. Tagline "Your sound. Untethered." Optional, never required for controls.

## Design review gates

Implement deterministic screenshot fixtures (explicit simulated state, not production fabricated stats): Android portrait/landscape, small and large text, light/dark; desktop 720x480 and 1280x800 light/dark. Include home/disconnected/connecting/authorization/streaming/idle/muted/error/devices/settings/diagnostics. Store reviewed reference screenshots with version and exact SHA; CI attaches actuals/diffs, stable fonts and animation disabled. Require explicit baseline update and explanation for intentional changes. Automated accessibility checks plus manual keyboard/TalkBack review, no truncation or contrast failures. All font/icon dependencies audited and notices packaged. Review actual visual output before calling Phase 1 polished.
