# BT Graphite — Design Spec v1.0 (Approved selections)

> Every screen below was mocked up and **user-selected** from `design/*.jpg`.
> This document is the single source of truth for the redesign. No feature ships
> unless it matches its mockup and the performance budget.

## 0. Locked decisions (from user)

| Decision | Choice |
|---|---|
| Overall direction | **BT Graphite + Vitals** (performance-dashboard identity) |
| Grid | **4×5**, medium icons (52 dp), even gaps |
| Wallpaper treatment | **Global dim (~35%) + stronger bottom gradient** — no realtime blur |
| App drawer | **REMOVED** — swipe-up opens the **Command Palette** instead |
| Edge sidebar | **Broken → redesign** per `design/sidebar-v1.jpg` (option 2) |
| Navigation | Dock must float **above** system nav bar with correct insets (current build clips it) |
| Accent | Default **Electric Cyan `#38E1FF`**; switchable presets: BT Orange `#FF8A3D`, Signal Lime `#B6F03C`, Ultra Violet `#8B7CFF` — one-tap Accent Switcher in Control Center → Themes |
| Navigation | **System nav + Clean Mode toggle** — dock always floats above system nav via insets; optional Clean Mode hides the nav bar *inside the launcher only* (edge-back still works, nav returns in any app). Never draw a competing nav bar |
| BT ecosystem | Integrate **BT Phone** (`com.btsoftware.btphone`, `ACTION_DIAL`/`tel:`) and **BT Player** (`com.btplayer.app`, `btplayer://`, Media3 MediaSession) — dock, palette dial, island call/media cards |
| Features | **All 10 approved**: BT Ecosystem Dock · Island Call+Media Bridge · Auto Performance Booster · Smart Charging Guard · Universal T9 Dial Search · Native Quick Tiles · Vitals Home Page · Gesture Power Deck · App Focus Timer · Notification VIP Intelligence |

## 1. Identity

- **Look:** near-black graphite glass over a dimmed personal photo; one electric accent used sparingly.
- **Personality:** the launcher that doubles as the phone's dashboard — live vitals (°C, RAM %, battery) are part of the chrome, not buried in a menu.
- **Never:** stock icons on raw wallpaper, loud multi-color UI, realtime blur, jank.

## 2. Color tokens

| Token | Value | Use |
|---|---|---|
| `bg` | `#0B0C0E` | solid backgrounds (settings, sheets) |
| `scrim` | `#000000` @ 35% + bottom gradient to 80% | wallpaper treatment |
| `surfaceGlass` | `#14161A` @ 78% + 1 px `#FFFFFF` @ 8% border | dock, search, chips, panels |
| `surfaceRaised` | `#1C1F24` | cards, menus |
| `textPrimary` | `#F5F7FA` | labels, titles |
| `textSecondary` | `#9AA3AD` | subtitles |
| `accent` | `#38E1FF` (default) | selected chips, borders, island, vitals, toggles |
| `warning` | `#FFB020` | thermal alerts (island "HOT") |
| `danger` | `#FF5A5A` | errors, uninstall |

**Accent presets (Accent Switcher):** Cyan `#38E1FF` · Orange `#FF8A3D` · Lime `#B6F03C` · Violet `#8B7CFF`.
Accent only appears on: selected states, thin borders, island glyphs, vitals text, active toggles. Never large fills except primary buttons.

## 3. Typography

- Family: system sans (Roboto/MiSans) — **never serif**.
- App labels: **11 sp, medium, 1-line ellipsis**, `textPrimary`, soft shadow halo (0/1/4 @ 60%) so they read on photos; max width = cell width − 8 dp (no edge clipping like "BT LEARNING" today).
- Clock (status bar): 14 sp medium. Island text: 13 sp semibold. Search hint: 14 sp regular `textSecondary`.
- Settings titles: 20 sp semibold; section titles 16 sp medium; subtitles 13 sp `textSecondary`.
- Vitals strip: 11 sp medium, accent color, tabular numerals.

## 4. Grid, icons, spacing (`design/home-v1.jpg` ✓ option 2)

- **4 columns × 5 rows** (default; user-switchable later), horizontal margin 16 dp.
- Icon: **52 dp**, uniform **squircle mask** (superellipse) applied to every icon incl. adaptive; label gap 6 dp; row pitch = (available height − status − vitals − search − dock) / 5, symmetric.
- Min touch target 48 dp; long-press → context menu (`design/folder-menu-v1.jpg` ✓ option 2).
- Folders: frosted glass panel, 3×3 mini grid, editable name (`folder-menu` mockup).
- Bottom stack (top→bottom): **vitals strip** (under status bar) · grid · **search pill** (cyan gradient border) · **glass dock (4 icons)** · gesture/3-button nav — every element `WindowInsets`-aware, dock baseline ≥ 8 dp above nav handle.

## 5. Screens & selected mockups

| # | Screen | Mockup | Status |
|---|---|---|---|
| 1 | Home (grid/labels/vitals/search/dock) | `design/home-v1.jpg` | ✓ opt 2 |
| 2 | Dock + navigation insets | `design/dock-v1.jpg` | ✓ opt 1 |
| 3 | Edge sidebar (rebuilt) | `design/sidebar-v1.jpg` | ✓ opt 2 |
| 4 | Status bar + BT Island | `design/statusbar-island-v1.jpg` | ✓ opt 2 |
| 5 | Command palette (swipe-up) | `design/palette-v1.jpg` | ✓ opt 1 |
| 6 | BT Control Center | `design/controlcenter-v1.jpg` | ✓ opt 1 |
| 7 | Settings | `design/settings-v1.jpg` | ✓ opt 2 |
| 8 | Lock screen (QuickMath) | `design/lockscreen-v1.jpg` | ✓ opt 1 |
| 9 | Folder + long-press menu | `design/folder-menu-v1.jpg` | ✓ opt 2 |
| 10 | Wallpaper studio | `design/wallpaper-v1.jpg` | ✓ opt 1 |
| 11 | BT Shield / performance dashboard | `design/shield-v1.jpg` | ✓ opt 1 |
| 12 | Widget picker | `design/widgets-v1.jpg` | ✓ opt 2 |

### Screen notes

- **Home:** dimmed wallpaper, halo labels, vitals strip (`⚡ 44°C · RAM 42% free`, updates every 5 s only while visible), bottom search pill "Search apps, math, or ask Gemini…", glass dock fully above nav bar.
- **Sidebar (rebuilt):** right-edge glass handle (2–12 dp wide, 40–160 dp tall, accent glow line) → expand panel: Gemini orb, pinned apps, torch/calculator/Wi-Fi/lock. Drag-to-expand from handle; must not intercept grid touches when collapsed (hit-slop only on the handle).
- **Island:** cutout-aware pill — thermal alert (warning color), media, charging, calls; spring expansion; 13 sp.
- **Command palette:** replaces drawer — math row (live result), app results with squircle icons + highlight row, T9/Math/Gemini chips, recents row.
- **Control Center:** 4×3 toggle tiles (active = accent fill), brightness/volume sliders, RAM boost ring tile, bottom shortcuts Settings/Wallpaper/Shield, + **Accent Switcher** under Themes (4 swatches).
- **Settings:** dark bg, glass section cards w/ cyan line icons: Home grid · Icons & packs · Gestures · Status bar & Island · Themes (4 accent dots) · App protection · Battery & performance · Lock screen; bottom **Apply** button.
- **Lock screen:** island w/ Shield glyph, big clock, QuickMath keypad (fingerprint key), phone/camera shortcuts.
- **Wallpaper studio:** crop frame + thirds grid, filmstrip, Dim/Blur/Saturation sliders (blur = one-time bake, never realtime), aspect chips, Set/Random.
- **Shield dashboard:** circular performance gauge (87), RAM + temp cards, Boost button, Junk/Protection/Battery rows, 3-tab bar (Dashboard/Shield/Logs).
- **Widget picker:** 2-col glass preview cards (weather/clock/battery/notes), drag handle, "Hold and drag to home screen".

## 6. Performance budget (hard requirements)

- **60 fps** during page swipe, drawer/palette open, island spring — measured on Redmi 14C class hardware.
- **No realtime blur anywhere.** "Glass" = fixed translucent tint + border. Wallpaper blur only as one-time baked bitmap in Wallpaper Studio.
- **Vitals:** 5 s cadence while visible, paused on `onStop`; single `StateFlow` collector per screen; text-only recomposition.
- Cold start → first frame ≤ 700 ms; baseline profile covers launch path.
- RAM: launcher process target ≤ 120 MB PSS; icon LRU = 12% maxMemory.
- One shared spring spec for all motion; respect system animator scale.
- No polling loops in composition; all monitors push into flows.

## 7. Build plan (after sign-off)

1. **Tokens first** — Theme.kt (colors/type/shapes), insets helpers, glass primitives.
2. **Home rebuild** — scrim + halo labels + 4×5 grid + vitals strip + search pill + dock w/ insets.
3. **Remove drawer** — swipe-up → Command Palette; delete drawer route.
4. **Rebuild sidebar** — handle hit-testing + panel per mockup.
5. **Island/status bar polish** per mockup.
6. **Control Center / Settings / Shield / Wallpaper / Widgets / Lock** per mockups.
7. CI → new APK → link delivered.

## 8. Acceptance checklist

- [ ] Matches every selected mockup in `design/`
- [ ] No drawer anywhere; swipe-up = palette
- [ ] Sidebar expands reliably; grid touches never stolen
- [ ] Dock fully visible on gesture **and** 3-button nav
- [ ] No label clipping at screen edges
- [ ] No SecurityException-class crashes (guarded system calls)
- [ ] 60 fps swipe on device; no realtime blur in code
- [ ] Accent switcher changes accent live
- [ ] APK: `BT-Launcher-v1.0.0-release.apk` via CI, link delivered
