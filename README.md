# BT Launcher

**Ultra-fast, lightweight native Android home launcher** — 100% Kotlin + Jetpack Compose (Material 3).

- **Package:** `com.btsoftware.launcher`
- **Owner / Author:** Bongani Tshuma
- **Targets:** Android 14/15 (`compileSdk = 35`, `targetSdk = 35`, `minSdk = 26`)
- **Hardware focus:** Xiaomi HyperOS / Redmi 14C, plus standard AOSP / Pixel / Samsung devices
- **No** React Native, Flutter, WebViews or heavy third-party UI libraries

## Feature highlights

| Area | What you get |
| --- | --- |
| Custom status bar | Hidden system bar (`BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE`), cutout-aware clock, notification dots, 4 battery styles |
| BT Island | Auto-relaxing dynamic island: `SLEEP` hairline halo → `MINIMAL` live pill → `EXPANDED` card, spring physics (0.82 damping), 4.5 s idle collapse |
| Hybrid home canvas | 3-page `HorizontalPager`, 4×5 / 4×6 / 5×6 grids, 4 icon masks, icon-pack `appfilter.xml` parsing, glass folders with badges, drag & drop |
| Built-in widgets | Battery/Charging monitor, Performance cleaner, BT Player mini-deck, Speed-dial, Focus timer + math scratchpad — plus full `AppWidgetHost` support |
| Command Palette | T9 + fuzzy search, live arithmetic (`145 * 1.15` → `= 166.75`, one-tap copy), Gemini forwarding |
| Edge Sidebar | Curved frosted rail, Gemini orb (tap → `ACTION_ASSIST`, long-press → `ACTION_VOICE_ASSIST` + edge glow), tri-action pinned apps, torch / calc / Wi-Fi / lock, optional global overlay |
| BT System Monitor | Live `V × A` wattage, mA/mV/°C telemetry, target charge alarm (chime + haptic + island alert), thermal sampling, self-refreshing engine |
| BT Shield | Mandatory protection for `com.btsoftware.*` and any label containing **BT** — never killed during 1-Tap Boost; exact MB-freed reporting |
| Lock screen | Secure, lightweight: island media controls, torch, self-contained Quick Math keypad, `requestDismissKeyguard()` launch-through |
| HyperOS setup | One-tap checklist: default home, battery unrestricted, overlay, notification access, Xiaomi other-permissions |
| BT Control Center | 4 tabs — Modules, Sidebar & Gestures, Themes & Wallpaper (5 themes + auto-monochrome schedule + Wallpaper Studio), BT Shield & Cleaner |

## Build

```bash
# Requires JDK 17 + Android SDK 35.
gradle assembleRelease        # or: ./gradlew (generate the wrapper first with `gradle wrapper`)
gradle assembleDebug
```

Release signing reads (in order) `keystore.properties` or environment variables:

```
BT_KEYSTORE_FILE, BT_KEYSTORE_PASSWORD, BT_KEY_ALIAS, BT_KEY_PASSWORD
```

Without them the release build falls back to the debug key so CI always succeeds.

### GitHub Actions

`.github/workflows/build-apk.yml` builds, signs and uploads the release APK
artifact on every push. Optional repository secrets for a proper release key:

| Secret | Purpose |
| --- | --- |
| `BT_KEYSTORE_BASE64` | base64-encoded `.jks` keystore |
| `BT_KEYSTORE_PASSWORD` | keystore password |
| `BT_KEY_ALIAS` | key alias (defaults to `btlauncher`) |
| `BT_KEY_PASSWORD` | key password |

## Project layout

```
app/src/main/java/com/btsoftware/launcher/
├── BTLauncherApp.kt              # Application + onTrimMemory purge
├── MainActivity.kt               # Home activity (singleTask, status-bar override)
├── core/LauncherGraph.kt         # Manual DI container + home layout operations
├── data/                         # AppRepository, icon cache, DataStore prefs, Room DB
├── monitor/                      # BTSystemMonitor (charging/thermal/junk), BTShieldManager
├── services/                     # Notification listener, accessibility, MediaHub
├── overlay/                      # Global TYPE_APPLICATION_OVERLAY sidebar service
├── widget/                       # AppWidgetHost pick/place/resize/remove
├── util/MathEvaluator.kt         # Dependency-free expression engine
└── ui/
    ├── theme/ statusbar/ island/ home/ drawer/
    ├── sidebar/ settings/ wallpaper/ search/ lock/
```

## Performance architecture

- All state models are `@Immutable` — Compose skips untouched subtrees.
- Island morphing, sidebar sliding and drag visuals run in `Modifier.graphicsLayer { }` / `Modifier.offset { }` (layout/draw phase, zero recomposition).
- Icons downsampled to grid pixel size on `Dispatchers.IO` inside an LruCache capped at **12% of app heap**.
- Every BT Control Center module toggle unregisters its `BroadcastReceiver` and cancels its coroutine `Job` — disabled features hold **0 CPU / 0 listener memory**.
- `ComponentCallbacks2.onTrimMemory` purges non-visible icon cache entries when backgrounded.
- R8 full mode + resource shrinking + Baseline Profile (`baseline-prof.txt` + `profileinstaller`) for instant cold-start compilation.
