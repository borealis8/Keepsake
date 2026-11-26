# Keepsake

Turn a folder of photos into watch faces for a Google Pixel Watch, and keep a
battery-first copy of the same face one tap away.

This repository is the Android phone app for the **Keepsake** design: Kotlin +
Jetpack Compose, one module, no network, no accounts. It reads a folder you pick,
builds a dial from any photo in it, previews that dial on a round Pixel Watch
mock, and models the battery cost of leaner copies of it.

```
Faces  ──►  Folders  ──►  Compose  ──►  Design / Watch  ──►  Lean
```

## Install on a Pixel 6a

**Option A — build here and sideload**

```bash
./gradlew :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

The debug APK is `app/build/outputs/apk/debug/app-debug.apk`. Android 11+ will
ask you to allow installing from your file manager or browser if you copy the
APK to the phone instead of using `adb`.

**Option B — build on GitHub, download the APK on the phone**

1. Push this folder as its own repository.
2. The included workflow (`.github/workflows/android.yml`) builds the debug APK
   on every push to `main`.
3. On the phone, open the run's **Artifacts → keepsake-debug-apk** zip, unzip it,
   tap the APK, and allow install from that app.

**Option C — Android Studio**

Open this folder, let Gradle sync, press Run with the Pixel 6a selected.

Requirements: JDK 17+, Android SDK platform 34 (compileSdk 34, minSdk 30). The
wrapper pins Gradle 8.7 and the project uses AGP 8.6.0.

## What works today

- **Faces** — the active face with a live dial preview, the faces you built, and
  the folder shortcut.
- **Folders** — the system folder picker (Storage Access Framework, read-only, no
  storage permission), a photo grid, and the "new photos become faces" preference.
- **Compose** — layout (Full bleed / Window / Dial), photo treatment
  (Full / Dim / Bloom / Mono), hand colour, zoom, tap-to-refocus, up to three
  complications, ambient preview.
- **Face detail** — Design and Watch tabs, per-face editing, delete.
- **Lean** — projected battery use, four levers with their own saving, three
  saved iterations of the same face, and an "installed" state per face.
- Faces, the active face and the folder grant persist in `filesDir/keepsake.json`.

## What this build does not do

- **It does not install a watch face on the watch.** A Wear OS companion module
  (and a Watch Face Format package, or a canvas `WatchFaceService` for Wear OS
  3–5.1) is the next step; the Watch tab says so in the app rather than
  pretending.
- **Folders are not watched in the background.** The auto-face preference is
  stored and applied when you open the folder; there is no periodic worker.
- **Battery numbers are a model, not a measurement.** They come from the four
  switches, calibrated to the design's 4.2% full-face figure. A real build would
  replace them with data reported by the watch.

## Design notes carried into the code

- Wear OS 5.1 is Watch Face Format v3; user-picked photos on the watch only
  arrive in WFF v4 (Wear OS 6). Keeping the photo on the phone is what makes one
  app work on 5.1 and below.
- Lean is a deliberately small tab in the nav, not a fifth equal destination.
- True-black surfaces, warm sand primary, sage battery accent, 44 dp minimum
  touch targets, one primary action per screen.

## Layout

```
app/src/main/java/com/keepsake/
  MainActivity.kt        activity, routes, app shell
  data/                  models, JSON store, SAF folder reading
  ui/                    screens, nav, design-system pieces
  ui/WatchPreview.kt     the dial renderer (photo + time + complications)
  ui/theme/Theme.kt      palette and type scale
```

## Licence

MIT. The sample photography in screenshots is not part of this repository; the
app reads whatever folder you point it at.
