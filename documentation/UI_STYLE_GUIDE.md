# Dos4All UI Style Guide

**Status:** Working UI specification, based on the current source tree on 23 December 2026.
**Applies to:** Android launcher, catalogue, dialogs, and the embedded js-dos player overlay.
**Source of truth:** `MainActivity.kt`, `player.css`, and this guide. If implementation and this guide differ, update the guide and tests in the same change.

## 1. Typography system

### Android native UI

- Typeface choices are `SYSTEM` (Android system UI), `MONOSPACE` (Android monospace), and `DOS_BITMAP` (bundled Spleen 8x16 OTF). The DOS Game Launcher theme picker automatically selects DOS Bitmap when the current font is still System UI.
- `text(value, size, color, bold)` is the shared native text factory. Its size is in **sp**, its colour is an ARGB integer, and its typeface is monospace with normal or bold weight.
- The DOS Game Launcher theme applies a **1.32x scale to every non-button TextView**. Android buttons stay at 1.00x. Other launcher themes stay at 1.00x. This means an authored 12sp TextView renders at 15.84sp in DOS Game Launcher mode; a 12sp Button remains 12sp.
- Keep section labels at or above the visual weight of their explanatory copy. Use the caption tier for helper/status copy. Do not give a secondary sentence a larger authored size than the section label.

| Authored native size | Typical role |
|---:|---|
| 9sp | Dense status / micro-label |
| 10sp | Card metadata, compact filter labels |
| 11sp | Caption, footer action, helper text |
| 12sp | Section eyebrow, compact action, table metadata |
| 13sp | Standard dialog button / compact body |
| 14sp | Table heading, top action, normal body |
| 15-17sp | Search/input and prominent controls |
| 19-21sp | Detail heading / emphasis |
| 23-25sp | Large icon or navigation glyph |
| 26-29sp | Hero/brand display text |

The source currently uses these additional authored sizes as one-off values: `10, 11, 12, 13, 14, 15, 16, 17, 19, 20, 21, 23, 25, 29sp` in direct `textSize` assignments, and `10, 11, 12, 13, 14, 15, 26, 28sp` in the shared `text()` factory. Keep new values on the role scale above; introduce another size only when a genuine component role requires it.

### Current local-save copy correction

The Local Installs section heading is authored at **12sp**. Its sentence, "Ready offline. Removing a game keeps its saves." was authored at **14sp**. The DOS Game Launcher theme multiplied both by 1.32, so the helper sentence rendered at **18.48sp** while the heading rendered at **15.84sp**. This reversed the expected hierarchy. The helper sentence is now **11sp** (14.52sp effective in DOS Game Launcher mode), using the existing muted colour `#8F9AAA`.

The 1.32x DOS text multiplier is a deliberate global readability rule for native non-button TextViews; do not change it to fix an isolated label. Fix the authored component size instead. Buttons are deliberately excluded from that multiplier.

### Embedded player overlay (CSS)

- Base font stack: `"Lucida Console", "Cascadia Mono", monospace`; `applyPlayerOverlayTheme()` injects the selected Android font into the toolbar, pause menu, and gamepad menu.
- DOS Bitmap uses the bundled `spleen-8x16.otf` face as `Dos4AllSpleen` in the WebView overlay.
- Explicit CSS font sizes present in the player stylesheet: `11, 13, 14, 18, 20, 22, 24px`, plus responsive touch-key sizing `clamp(10px, 1.4vw, 12px)`. The default browser body size is inherited when a selector does not set its own size.

| CSS size | Role |
|---:|---|
| 11px | Eyebrow / compact touch-key labels |
| 13px | Pause-menu explanatory/status paragraphs and settings description |
| 14px | Toolbar and pause action button labels |
| 18px | Large touch key labels |
| 20px | Loading heading |
| 22px | DOS cycle-control button glyph |
| 24px | Pause / gamepad dialog title |
| `clamp(10px, 1.4vw, 12px)` | Responsive touch-fallback key labels |

Additional overlay type rules: eyebrow uses weight 750 and 0.12em letter spacing; pause/gamepad title uses weight 700; regular paragraphs use 13px with line-height 1.4; button labels use weight 600-650. New save-status and help copy should use the 13px paragraph tier rather than inheriting the 24px heading tier.

## 2. Semantic colour palettes

These are the four `LauncherPalette` themes from `launcherPalette()`. Use the semantic token, not a nearby one-off shade, for new UI.

| Token | Original Dos4All | Classic DOS Blue | Amber CRT | DOS Game Launcher |
|---|---:|---:|---:|---:|
| Background | `#0B1220` | `#020719` | `#100B04` | `#000012` |
| Panel | `#14243A` | `#06102B` | `#1D1408` | `#000724` |
| Card | `#1C232D` | `#030B20` | `#170F05` | `#00051D` |
| Field | `#1C232D` | `#030A1E` | `#120C03` | `#00051D` |
| Button | `#26364C` | `#0A1A48` | `#30200A` | `#000A32` |
| Border | `#31435A` | `#244BFF` | `#98651A` | `#304BFF` |
| Accent | `#75D6C1` | `#16DDEB` | `#FFBE45` | `#10DDE8` |
| Primary text | `#F4F6FA` | `#F5F7FF` | `#FFE8C2` | `#F6F6FF` |
| Muted text | `#AAB3C1` | `#ADBBD6` | `#C8A97B` | `#CBD3E8` |
| Selected | `#1E4772` | `#102FC2` | `#50320A` | `#142EDB` |
| Good / working | `#75D6C1` | `#3FEA35` | `#80DB62` | `#36EF19` |
| Warning / unknown | `#FFC857` | `#FFD928` | `#FFC044` | `#FFE31B` |
| Danger / not working | `#FF8A80` | `#FF514F` | `#FF6B58` | `#FF4542` |

### Status and action colours

- DOS catalogue status: working = palette green; not working = palette red; unknown uses palette muted in the DOS table and palette warning in the generic card/detail treatment.
- Native ANSI Play action: fill `#000B05`, border `#43F02B`, pressed fill `#123A17`.
- Native ANSI Install action: fill `#06143B`, border `#4C83FF`, pressed fill `#17265B`.
- Native ANSI Details action: fill `#07112D`, border `#B9C7F4`, pressed fill `#17265B`.
- Other / compatibility action: fill `#171303`, border `#FFD21F`, pressed fill `#17265B`.
- Focus outline: accent colour, normally 2dp/px depending on native/WebView implementation, offset by 2-3 units.
- Disabled controls: palette field/border surface, muted text, reduced opacity; do not substitute a bright accent.

### Player overlay CSS variables

`applyPlayerOverlayTheme()` injects these variables from the selected `LauncherPalette`: `--dos-background`, `--dos-panel`, `--dos-card`, `--dos-field`, `--dos-button`, `--dos-border`, `--dos-accent`, `--dos-text`, `--dos-muted`, `--dos-selected`, `--dos-good`, `--dos-warning`, `--dos-danger`, and matching raster frame variables `--dos-frame-border-image`, `--dos-accent-frame-image`, `--dos-warning-frame-image`, `--dos-danger-frame-image`, `--dos-good-frame-image`.

Do not hard-code a theme colour in player components when one of these semantic variables exists. Theme-specific exception fills belong in the dedicated action selector/state, not in general body text.

## 3. Surface, border, and control styles

### Native DOS launcher

- Main background: `#000012`; workspace/header surfaces use the palette panel/background tokens.
- Main header: 42dp high; brand wordmark 29sp authored size; version and right-side launcher label 14sp.
- Command panel: 34dp high; horizontal buttons use 14sp monospace bold and transparent backgrounds; yellow command text `#FFE21A`.
- Catalogue heading: 14sp cyan, bold; count 12sp cyan, bold.
- Table headings: 14sp monospace bold; white text; year/status centred, size right-aligned.
- Footer: 30dp high, 11sp monospace bold; key glyphs use green `#39E822`, red `#FF5555`, blue `#348CFF`, yellow `#FFD928`; action copy is white.
- Standard retro surface: 1dp stroke; radius is forced to 0 in DOS Game Launcher mode, otherwise the caller's dp radius is used.
- DOS ANSI panel: two stepped strokes. Outer border is 2px with inset 2/step 3 geometry; inner rule is 1px with inset 6/step 2 geometry and a darkened border colour. Keep the pixel corners square; do not replace with rounded Material cards.
- Native ANSI action buttons: 12sp monospace bold; minimum height 40dp; horizontal padding 6dp; use the action-specific fill/stroke palette above.
- Modal ANSI dialog: panel fill `#000724`, border palette border `#304BFF`, 3dp inset; title cyan `#10DDE8`, message white `#F4F6FF`.
- Native progress meter: dark track `#080F1B`, 2dp `#3D586F` border, left-to-right fill `#1769B2 -> #248ED0 -> #36C9BD -> #9BE8A4`, 12dp repeat segment with 3dp dark stripe.

### Player overlay

- Toolbar: minimum 48px, 8px/12px padding, 6px gap, 2px accent bottom rule.
- Pause/gamepad/loading overlay: dark scrim, stepped raster panel frame, no rounded Material border; panel shadow is `0 18px 52px rgb(0 0 0 / 58%)` unless the selected theme supplies its overlay shadow.
- Standard overlay control: minimum 48px; select controls minimum 48px; pause actions use 44px minimum; gamepad actions use 40px minimum.
- Pause action grid: 4 equal columns with 8px gaps on wide screens; 2 columns at max-width 480px.
- Resume uses the accent frame/fill; Save progress and Settings use blue; Favourite uses amber; Save to library uses a muted blue/text fill; Close game uses danger red. Keep fills dark-tinted, not full-strength neon.
- Input fields use `--dos-field`, 1px `--dos-border`, theme overlay radius, and `--dos-text`. Focus uses 2px accent outline with 2px offset.
- Touch keys: minimum 48px, 18px bold labels; active state uses `--dos-selected` with accent border. Compact DOS shortcut rows use 11px labels and responsive side keys use the clamp rule.
- The js-dos sidebar and thin sidebar inherit overlay text, border and accent; sidebar form controls use the same field/button/border tokens.

### Theme geometry variants

| Theme | Overlay radius | Scrim | Overlay shadow / glow |
|---|---:|---|---|
| Original | 8px | `rgb(4 10 18 / 78%)` | `0 14px 38px rgb(0 0 0 / 42%)` |
| Classic DOS Blue | 0px | `rgb(0 4 18 / 88%)` | blue 2px halo + `0 18px 52px rgb(0 0 0 / 62%)`; subtle blue glow |
| Amber CRT | 0px | `rgb(12 7 1 / 90%)` | amber glow + `0 18px 52px rgb(0 0 0 / 70%)` |
| DOS Game Launcher | 2px | `rgb(2 7 21 / 92%)` | blue 3px halo + `0 22px 56px rgb(0 0 0 / 62%)`; subtle cyan glow |

## 4. Spacing and dimensions

Use dp for Android native layout and CSS px for the WebView. Do not compare dp and CSS px as if they are interchangeable.

| Component | Android / CSS dimension |
|---|---:|
| Native launcher header | 42dp |
| Native command panel | 34dp |
| Native action footer | 30dp control height |
| Search field | 42dp high |
| Native clear-search control | 36x42dp |
| Native filter control | 76x42dp |
| Native view toggle | 42x42dp |
| Native table row | 22dp |
| Native table status badge | 36x22dp |
| Native game card artwork | 104dp high; compact/list artwork 84dp |
| Native details artwork | 145-160dp depending on layout |
| Player toolbar | 48px minimum |
| Player overlay control | 48px minimum; pause action 44px |
| Player gamepad action | 40px minimum |
| Player button radius | 0/theme radius; ANSI frames remain stepped and square |

## 5. Save-related UI hierarchy

- Save data means DOS filesystem files, not emulator RAM/CPU save states. Keep this distinction in copy.
- Local Installs heading: 12sp authored, accent/mint in the non-DOS legacy palette; palette accent after theme application.
- Local save-retention helper: 11sp authored, muted `#8F9AAA`; 14.52sp effective under the DOS 1.32x native text scale.
- Player pause status/explanation paragraphs: 13px muted text (`--dos-muted`), line-height 1.4. Empty `#save-status`, `#speed-status`, and `#library-status` are hidden.
- Save progress button: normal secondary button treatment. Save to library: muted blue-tinted action. Close game: danger treatment. Do not style save data copy as a page title.

## 6. Change rules (keep the UI consistent)

1. Read this guide before changing a visible Android or player UI component.
2. Prefer `LauncherPalette`, injected `--dos-*` tokens, `retroSurface()`, `dosAnsiPanelDrawable()`, `styleDosAnsiActionButton()`, and the shared `text()` / `button()` helpers.
3. Reuse an existing typography role and colour token. A new one-off size or colour needs a short role explanation in this guide.
4. Do not use uppercase text as a colour heuristic for game titles or data; use explicit tags for semantic styling.
5. Do not put helper copy above its section heading in size or contrast. Use 11sp native / 13px player body copy for save/status explanations.
6. When a palette, type scale, effective size multiplier, component dimension, or frame treatment changes, update this guide and its regression test in the same change.
7. `player.css` has accumulated legacy declarations and later overrides. Edit the effective final rule or semantic variable; avoid adding another duplicate override block at the end.

## Appendix A - direct colour literals currently present in MainActivity.kt

This is an audit list of opaque `0xFFRRGGBB` literals, including palette tokens, state colours and component-specific decorations. It is not a second semantic palette; new UI should use the tables above.

`#000006`, `#000012`, `#00051D`, `#000724`, `#000725`, `#000A32`, `#000B05`, `#001005`, `#001008`, `#02030D`, `#02060D`, `#020711`, `#020719`, `#030A1E`, `#030B20`, `#04130B`, `#050C19`, `#06102B`, `#06143B`, `#061846`, `#07112D`, `#071326`, `#071A55`, `#071A59`, `#080F1B`, `#0879E9`, `#0A1A48`, `#0B1220`, `#0B4E9A`, `#100B04`, `#10245F`, `#102B54`, `#102D50`, `#102FC2`, `#10DDE8`, `#111E32`, `#111F35`, `#120C03`, `#123A17`, `#123F7B`, `#12DFE8`, `#132D4D`, `#14243A`, `#142A83`, `#142CC4`, `#142EDB`, `#152338`, `#16DDEB`, `#170F05`, `#171303`, `#172438`, `#17265B`, `#174A20`, `#1769B2`, `#18283F`, `#19DCE8`, `#1A1A1A`, `#1B2B43`, `#1B2EAA`, `#1C232D`, `#1D1408`, `#1D38FF`, `#1E4772`, `#211B05`, `#243B5A`, `#244BFF`, `#248ED0`, `#253D54`, `#254940`, `#259CFF`, `#26364C`, `#2678C8`, `#268EFF`, `#27313E`, `#27B4FF`, `#2A526D`, `#2B405F`, `#2B4668`, `#30200A`, `#304BFF`, `#31435A`, `#314766`, `#314E73`, `#327DBD`, `#348CFF`, `#35404D`, `#354D68`, `#35E875`, `#36C9BD`, `#36EF19`, `#38280B`, `#39E822`, `#3A5269`, `#3B5272`, `#3D586F`, `#3E8AFF`, `#3FEA35`, `#4258FF`, `#425B7B`, `#42B8FF`, `#43F02B`, `#4C83FF`, `#50320A`, `#54BCFF`, `#55DE49`, `#55EB27`, `#637DFF`, `#70400A`, `#75D6C1`, `#80DB62`, `#8DA6C2`, `#8F9AAA`, `#98651A`, `#9AB7DA`, `#9AFF86`, `#9BAAC7`, `#9BAFC9`, `#9BE8A4`, `#9CA8B7`, `#9FB0C4`, `#9FB1C8`, `#AAB3C1`, `#ADBBD6`, `#B5FF9A`, `#B9822D`, `#B9C7F4`, `#C5CBE0`, `#C8A97B`, `#CBD3E8`, `#CBD5F0`, `#CC8116`, `#D0DDF0`, `#D4DAE3`, `#D5DFEC`, `#DCE8FA`, `#E4C55B`, `#E6EBFA`, `#E7EBFA`, `#E8ECFF`, `#E9EEFF`, `#EAF1FB`, `#EAF1FC`, `#F0F2FF`, `#F0F6FF`, `#F1F5FC`, `#F3F5FF`, `#F4F5FF`, `#F4F6FA`, `#F4F6FF`, `#F4F7FD`, `#F5F7FF`, `#F6F6FF`, `#F6F7FF`, `#F6FAFF`, `#FF4542`, `#FF514F`, `#FF554D`, `#FF5555`, `#FF6B58`, `#FF8A80`, `#FFA59C`, `#FFB4A9`, `#FFBE45`, `#FFC044`, `#FFC857`, `#FFD21F`, `#FFD64A`, `#FFD928`, `#FFDF35`, `#FFE21A`, `#FFE31B`, `#FFE8C2`, `#FFF8C9`, `#FFFFFF`

## Appendix B - direct six-digit CSS colours currently present in player.css

This is an audit list of six-digit CSS hex colours. Runtime-injected semantic variables take precedence for theme-dependent colours.

`#002126`, `#030812`, `#030918`, `#061027`, `#06143B`, `#07112D`, `#07112D`, `#071326`, `#07152F`, `#080F1B`, `#08152E`, `#0B1220`, `#0B1718`, `#10DDE8`, `#11151C`, `#11161D`, `#111D2D`, `#111E3A`, `#142B55`, `#151C25`, `#161305`, `#171300`, `#171303`, `#1769B2`, `#193769`, `#1B2EAA`, `#1C080B`, `#1C232D`, `#202B38`, `#211A08`, `#24152B`, `#244B83`, `#248ED0`, `#27313E`, `#27B9A2`, `#302708`, `#31496F`, `#35404D`, `#36C9BD`, `#3D586F`, `#425365`, `#4C83FF`, `#592A32`, `#667780`, `#6AA0FF`, `#725600`, `#75D6C1`, `#8092B1`, `#9BE8A4`, `#A8BEDB`, `#AAB3C1`, `#B88E44`, `#B9822D`, `#BF7A82`, `#CBD4DF`, `#F2F5F8`, `#F4E3A8`, `#F4F6FA`, `#F4F6FF`, `#FF8997`, `#FFB8BF`, `#FFC0C7`, `#FFD21F`, `#FFE16A`

## 7. Catalogue filter controls

- The DOS launcher Filter Catalogue dialog uses stacked section labels at 13sp monospace bold in the palette muted colour. Spinner controls are 44dp high and use the current dialog context, field surface and border palette.
- Filter order: Genre, Publisher, Year Range, Compatibility. Publisher and genre are eXoDOS metadata filters; they are disabled with an explicit source/data-unavailable message where metadata is not available.
- Publisher options are distinct, case-insensitive de-duplicated names sorted alphabetically. Selection composes with search, genre, year and compatibility/favourites; Clear resets every filter.
- RGB Classic and eXoDOS catalogue lists use 60-item initial pages and incremental append controls; new pages retain selection and scroll position.
- Publisher is source metadata, not a guessed value from game titles. Missing/blank publishers remain unclassified and do not match a selected publisher.
