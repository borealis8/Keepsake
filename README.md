# Keepsake

Turn a folder of photos into watch faces for a Google Pixel Watch, and keep a
battery-first copy of the same face one tap away.

Two apps in one repository:

- **`:app`** — the phone designer (Kotlin + Jetpack Compose, Pixel 6a and up).
  Reads a folder you pick, builds a dial from any photo, previews it on a round
  Pixel Watch mock, and models the battery cost of leaner copies.
- **`:wear`** — the watch face itself (Wear OS 5.1 and below). It draws your
  photo with the time and **two real complication slots** the wearer fills from
  the watch's own complication picker, and it renders offline from what the phone
  sent it.

```
phone:  Faces ──► Folders ──► Compose ──► Design / Watch ──► Lean ──► Install on watch
                                                                            │
                                        Wearable Data Layer  /keepsake/face  │
                                                                            ▼
watch:                                             Keepsake watch face (canvas)
```

## Install

**Phone (Pixel 6a)**

```bash
./gradlew :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Or push to GitHub and download the `keepsake-debug-apk` artifact from the run, or
open the folder in Android Studio and Run. Android will ask you to allow installs
from the app you downloaded it with.

**Watch (Pixel Watch)**

```bash
./gradlew :wear:assembleDebug
adb connect <watch-ip>:5555          # Wireless debugging on the watch
adb install -r wear/build/outputs/apk/debug/wear-debug.apk
```

Then on the watch: **Settings → Display → Watch face → Keepsake**. Both APKs use
the same application id (`com.keepsake`) because Wearable Data Layer data is
private to the package: the phone can only talk to the watch face if they match.

Requirements: JDK 17+, Android SDK platform 34 (compileSdk 34, minSdk 30, which
covers Wear OS 3 through 5.1). Wrapper pins Gradle 8.7, AGP 8.6.0.

## How the install actually works

Facer and friends work the same way: the phone is the editor, and the watch runs a
face that can draw anything.

1. `WearSync` crops the photo to the dial (zoom + focus), applies the treatment
   colour matrix, scales it to 480 px, optionally drops it to two bits per
   channel, and encodes one JPEG at about 50 KB.
2. That image goes up as an **Asset** beside a small **DataMap** (hand colour, first
   complication, lean switches) on path `/keepsake/face`.
3. `KeepsakeDataListener` on the watch writes both into app storage, so the face
   keeps working when the phone is away.
4. `KeepsakeWatchFaceService` renders the photo, the time, and two
   `ComplicationSlot`s. The wearer picks what fills them — steps, battery, heart
   rate, date — from the system complication picker; the phone's first selected
   complication is applied as the default.

The Lean switches are wired to the watch, not just the model: dim or black
ambient dial, minute-tick redraws when minute-resolution time is on, and
the reduced-colour photo.

## What works today

- **Faces / Folders / Compose / Detail / Lean** — folder picker (SAF, read-only,
  no storage permission), photo grid, layout (Full bleed / Window / Dial),
  treatment (Full / Dim / Bloom / Mono), hand colour, zoom, tap-to-refocus,
  complications, ambient preview, per-face editing and delete.
- **Install on watch** — pushes the flattened face over the data layer and reports
  what happened ("On your watch: Pixel Watch", "No watch connected yet", or the
  error). The Lean tab installs its own version the same way.
- **Watch face** — photo dial, digital time, date, two complication slots,
  ambient mode with a battery-first render, second-level time when
  minute-resolution is off.
- Faces, the active face and the folder grant persist in `filesDir/keepsake.json`.

## Checks run

The phone APK was installed and driven on an API 35 emulator (Pixel-class
1080×2400): cold launch, Faces, Detail with a decoded photo in the dial, the Lean
tab, a Lean install, and an "Install on watch" attempt all rendered and returned
without a single entry in the crash log. That emulator has no Wear OS app, so the
install correctly reported *"Open the Wear OS app on this phone, then try again"*
and logged the underlying `Wearable.API is not available` exception.

## What this build does not do

- **Nothing here has run on a watch yet.** The phone app and the watch face both
  compile and package, and the watch APK's manifest declares the wallpaper
  service, `BIND_WALLPAPER`, the `WATCH_FACE` category and its preview, but there
  is no watch or watch emulator in this environment, so the rendering, the
  complication picker and the phone→watch transfer are unverified.
- **Not Play-publishable as-is.** Google requires new watch face listings to be
  Watch Face Format packages (XML only, no code), which cannot paint a user photo
  before WFF v4 / Wear OS 6. This canvas face is for sideloading your own watch,
  which is what the design targets.
- **Folders are not watched in the background.** The auto-face preference is
  stored and applied when you open the folder.
- **Battery numbers are a model, not a measurement.** They come from the four
  switches, calibrated to the design's 4.2% full-face figure.

## Layout

```
app/src/main/java/com/keepsake/
  MainActivity.kt        activity, routes, app shell
  data/                  models, JSON store, SAF folder reading, WearSync
  ui/                    screens, nav, design-system pieces
  ui/WatchPreview.kt     the phone-side dial renderer
wear/src/main/java/com/keepsake/wear/
  KeepsakeWatchFaceService.kt   the face, its renderer and complication slots
  FaceConfig.kt                 settings model + on-watch cache
  KeepsakeDataListener.kt       receives photo + settings from the phone
```

## Licence

MIT. The sample photography in screenshots is not part of this repository; the
app reads whatever folder you point it at.
