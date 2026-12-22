<div align="center">
  <img src="docs/hero.png" alt="Keepsake: your photo, on your wrist" width="100%">
</div>

<p align="center">
  <a href="https://github.com/borealis8/Keepsake/releases/latest"><img src="https://img.shields.io/github/v/release/borealis8/Keepsake?style=for-the-badge&label=release&color=f0a03c" alt="Latest release"></a>
  <a href="https://github.com/borealis8/Keepsake/actions/workflows/android.yml"><img src="https://github.com/borealis8/Keepsake/actions/workflows/android.yml/badge.svg?branch=main" alt="Android CI"></a>
  <img src="https://img.shields.io/badge/Android-10%2B-3ddc84?style=for-the-badge&logo=android&logoColor=white" alt="Android 10 or newer">
  <img src="https://img.shields.io/badge/Wear%20OS-5-4285f4?style=for-the-badge&logo=wearos&logoColor=white" alt="Wear OS 5">
  <a href="#licence"><img src="https://img.shields.io/badge/License-MIT-f0a03c?style=for-the-badge" alt="MIT license"></a>
</p>

<p align="center">
  <a href="#download-keepsake"><b>Download</b></a> ·
  <a href="#what-is-keepsake"><b>What it does</b></a> ·
  <a href="#how-it-works"><b>How it works</b></a> ·
  <a href="#build-from-source"><b>Build it yourself</b></a>
</p>

## What is Keepsake?

**Keepsake turns one photo into a custom watch face for a Pixel Watch.**

Pick a photo on your phone. The app crops it to fit the round watch screen, lets you style it, and sends it to your watch. Your watch then shows that photo behind the time, the date and up to seven small live panels.

It is made for people who want their own photo on their wrist without uploading it to a website or paying for a subscription. There is no account and no telemetry. Keepsake reads only the photo folder you choose.

Built and tested with:

- **Phone:** Android 10 or newer (tested on a Pixel 6a).
- **Watch:** Wear OS 5 (tested on a first-generation Pixel Watch).

## What you can do

| You want to… | Keepsake lets you… |
| --- | --- |
| **Use your own photo** | Choose a folder and pick any photo. The original stays on your phone. |
| **Make the face yours** | Crop, zoom, move the focus, change the colour treatment, pick the hand colour, move the clock, and add a seconds ring or hand. |
| **See useful info at a glance** | Add up to seven live panels from apps on your watch: steps, battery, weather, sunrise, date, moon phase, timer, alarm, next event, media controls, Gemini and more. |
| **Save battery** | Switch to **Lean** for a dim or black ambient screen, minute updates and a reduced-colour photo. Your full design stays saved for one-tap restore. |
| **Keep things private** | Use the face offline. Photos go straight from your phone to your watch, not through a server. |

> **What is a complication?**
> On a smartwatch, a small live panel such as the weather or your step count is called a *complication*. Keepsake has room for up to seven of them. Your watch apps fill them in, and each app can be changed later from the watch face editor.

## Download Keepsake

The latest release is **[Keepsake 1.0.0](https://github.com/borealis8/Keepsake/releases/latest)**. Both APKs are attached to the [Releases page](https://github.com/borealis8/Keepsake/releases).

<p align="center">
  <a href="https://github.com/borealis8/Keepsake/releases/download/v1.0.0/keepsake-wear-1.0.0.apk"><img src="https://img.shields.io/badge/Download-Watch%20APK-f0a03c?style=for-the-badge&logo=wearos&logoColor=white" alt="Download the watch APK"></a>
  <a href="https://github.com/borealis8/Keepsake/releases/download/v1.0.0/keepsake-1.0.0.apk"><img src="https://img.shields.io/badge/Download-Phone%20APK-2c2926?style=for-the-badge&logo=android&logoColor=white" alt="Download the phone APK"></a>
</p>

| File | Put it on | Size |
| --- | --- | --- |
| `keepsake-wear-1.0.0.apk` | Your Wear OS 5 watch, first | About 1.8 MB |
| `keepsake-1.0.0.apk` | Your Android phone, second | About 2.3 MB |

### Install in four steps

1. **Install the watch APK first.** Open Keepsake once on the watch. This creates the link the phone can send to.
2. **Install the phone APK.** Allow installs from your browser or the Files app when Android asks.
3. **Make a face.** Pick a photo folder in Keepsake, choose a photo, adjust the face, then tap **Install on watch**.
4. **Pick Keepsake on the watch.** Go to **Settings → Display → Watch face**, scroll to **Keepsake**, and select it. To change the live panels, long-press the dial, tap **Edit watch face**, tap a panel, and choose an app.

Both APKs in a release are signed with the same key, so they can talk to each other. Install both from the same release. If an older debug-signed 1.0.0 build is on your phone or watch, uninstall it first.

## How it works

```mermaid
flowchart LR
    A["1. You pick a photo<br/>on your phone"] --> B["2. Keepsake crops and styles it<br/>for the round watch screen"]
    B --> C["3. The phone sends the photo<br/>to the watch"]
    C --> D["4. The watch draws your face<br/>and keeps it offline"]
```

1. **Choose a photo.** Keepsake reads one folder that you approve. It does not need access to all your storage.
2. **Design the face.** The phone crops the photo to a square, scales it to 384 × 384 pixels, applies your chosen colour effect, and compresses it under 92 KB so it fits the Wear OS data link.
3. **Send it to the watch.** The phone sends the picture and your settings over the Wear OS Data Layer, using Bluetooth or Wi-Fi. The watch saves them in its own storage.
4. **Wear it.** The watch draws the photo, time, date and your panels. It still works when your phone is away, because the saved copy lives on the watch.

Your phone is the design studio. Your watch is the display. Live panels like steps, weather and battery come from apps on the watch itself.

### Changing the live panels

Wear OS remembers which app fills each position on the watch face. A new push from the phone can change the layout names and pins, but it cannot replace an app that is already bound to a position. To change one:

1. Long-press the watch face.
2. Tap **Edit watch face**.
3. Tap the panel and choose an app.

A **pinned** panel stays fixed to the app chosen on the phone. An unpinned panel can be changed on the watch at any time.

### Lean mode

Lean mode sends the switches you choose on the Lean tab:

- Dim ambient screen, with the display off between glances.
- Minute-resolution time, or a seconds ring/hand if you turn it off.
- Reduced-colour photo, so the watch has less to draw.
- Black ambient dial, so dark pixels stay off on OLED screens.

Keepsake keeps your full design saved. Tap **Restore full face** to send it back.

## See the showcase

The repository includes a website in [`site/`](site/) that shows how a photo travels from phone to watch. It uses exported frames, a step-by-step simulator, the measured image numbers and the lane report states.

**[Open the live showcase →](https://keepsake-wkrai9.freebuff.site/)**

## Build from source

You need JDK 17 or newer and Android SDK platform 34. The Gradle wrapper is included.

```bash
# Build debug APKs
./gradlew :app:assembleDebug :wear:assembleDebug

# Run phone unit tests
./gradlew :app:testDebugUnitTest

# Preview the showcase site
cd site
npm install
npm run dev
```

Release builds use a signing key kept outside this repository. See [docs/TECHNICAL.md](docs/TECHNICAL.md) for release signing, the full technical explanation, frame measurements, checks and known limits.

GitHub Actions builds both release APKs on every push to `main`. The workflow is in [`.github/workflows/android.yml`](.github/workflows/android.yml).

## Project layout

| Folder | What is inside |
| --- | --- |
| [`app/`](app/) | Phone app in Kotlin and Jetpack Compose |
| [`wear/`](wear/) | Wear OS watch face in Kotlin |
| [`site/`](site/) | Vite + React showcase site and agent docs |
| [`docs/`](docs/) | README banner and detailed technical notes |
| [`.github/workflows/`](.github/workflows/) | Android CI workflow |

## Good to know

- **Sideload only.** The watch face is a canvas app, so it is not published on Google Play. Google Play requires Watch Face Format packages for new watch faces.
- **Tested on real hardware.** The watch face and complication flows were checked on a Pixel Watch with Wear OS 5. Other watches may behave differently.
- **Battery numbers are estimates.** The app models battery use from the Lean switches; it does not measure every watch.
- **No automated test covers the photo renderer yet.** The debug exporter checks that the pushed frame matches the preview by rebuilding it.

## Licence

MIT. See the licence note in [docs/TECHNICAL.md](docs/TECHNICAL.md#licence). Sample photography is not part of this repository; the app reads whatever folder you choose.
