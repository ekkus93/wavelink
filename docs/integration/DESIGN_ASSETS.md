# Shared design assets

design/tokens.json now includes supplemental Material 3 fixed, surface dim/bright/tint and semantic success/warning/info on-color/container roles. The original published palette is preserved. Supplemental values are proposed implementation defaults, not a change to normative design text. Static WCAG contrast pairs are tested for both themes; this does not validate actual UI text, disabled states, keyboard focus, or screenshots.

Run python3 design/generate.py --output /tmp/wavelink-tokens, then repeat with --check to detect drift in that output. Generators produce CSS (rem typography/spacing, reduced-motion), TypeScript typed constants, Kotlin color and typography constants. They intentionally do not overwrite platform files. Platform owners map constants to their pinned Material 3 Compose/MUI APIs and should regenerate snapshots at a pinned revision. Font and icon dependencies still require verified license notices and local packaging.

Original SVG waveform master and monochrome vector under design/assets are preliminary brand assets; verify small-size legibility, adaptive Android safe zones and Linux raster sizes when building release packages. No final visual review or naming clearance implied.
