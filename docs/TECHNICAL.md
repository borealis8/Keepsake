# Keepsake — technical notes

This is the detailed engineering guide. Start with the [README](../README.md) for the quick overview, downloads and simple explanation.

Turn a folder of photos into watch faces for a Google Pixel Watch, and keep a
battery-first copy of the same face one tap away.

Two apps in one repository:

- **`:app`** — the phone designer (Kotlin + Jetpack Compose, Pixel 6a and up).
  Reads a folder you pick, builds a dial from any photo, previews it on a round
  Pixel Watch mock, and models the battery cost of leaner copies.
- **`:wear`** — the watch face itself (Wear OS 5 and below). It draws your
  photo with the time and **up to seven real complication lanes** the wearer fills from
  the watch's own complication picker, drawn without the stock box or border so
  they sit on the photo rather than on a plate inside it. It renders offline
  from what the phone sent it.

```
phone:  Faces ──► Folders ──► Compose ──► Design / Watch ──► Lean ──► Install on watch
                                                                            │
                                        Wearable Data Layer  /keepsake/face  │
                                                                            ▼
watch:                                             Keepsake watch face (canvas)
```

## Install

Release APKs are minified and resource-shrunk, and signed with a dedicated
release key stored outside this repository.

| APK | Debug | Release |
| --- | --- | --- |
| Phone (`com.keepsake`) | 52.0 MB | **2.2 MB** |
| Watch (`com.keepsake`) | 11.8 MB | **1.7 MB** |

```bash
./gradlew :app:assembleRelease :wear:assembleRelease
```

### Release signing

The phone and watch release APKs use the same dedicated release key. The key is
not in this repository. Gradle reads it from
`~/.config/keepsake/keystore.properties`, or from the file named by the
`KEEPSAKE_KEYSTORE_PROPERTIES` environment variable. That file names the
keystore and holds its passwords:

```properties
storeFile=keepsake-release.jks
storePassword=<password>
keyAlias=keepsake-release
keyPassword=<password>
```

A relative `storeFile` is resolved from the properties file's folder. Keep both
files out of git and back them up. A release build fails when the properties
file is missing, so it never falls back to the debug key. APKs signed with the
old debug key cannot update over this key: uninstall older debug-signed phone and
watch builds before installing the release-signed APKs.

#### GitHub Actions release signing

The Android CI workflow builds both release APKs on Ubuntu. Add these repository
secrets under **Settings → Secrets and variables → Actions**:

| Secret | Value |
| --- | --- |
| `KEEPSAKE_KEYSTORE_BASE64` | Base64 text of `keepsake-release.jks` |
| `KEEPSAKE_KEY_ALIAS` | `keyAlias` from `keystore.properties` (usually `keepsake-release`) |
| `KEEPSAKE_KEY_PASSWORD` | `keyPassword` from `keystore.properties` |
| `KEEPSAKE_KEYSTORE_PASSWORD` | `storePassword` from `keystore.properties` |

On Git Bash, print the keystore's base64 text with:

```bash
base64 -w0 ~/.config/keepsake/keepsake-release.jks
```

On Windows PowerShell, use:

```powershell
[Convert]::ToBase64String([IO.File]::ReadAllBytes("$HOME\.config\keepsake\keepsake-release.jks"))
```

The workflow writes the keystore and `keystore.properties` into
`~/.config/keepsake/` on the runner, then Gradle reads them. Secrets are not
stored in the repository. Do not commit the keystore or the properties file.

**Phone (Pixel 6a)**

```bash
adb install -r app/build/outputs/apk/release/app-release.apk
```

Or push to GitHub and download both APKs from the run's artifacts, or open the
folder in Android Studio and Run.

**Watch (Pixel Watch)**

1. On the watch: **Settings → System → About → versions** and tap the build number
   seven times to unlock **Developer options**.
2. **Developer options → Wireless debugging → Pair new device**. Keep that screen
   open; it shows a pairing code and an IP:port.
3. On the computer:

```bash
adb pair <watch-ip>:<pair-port>       # enter the code shown on the watch
adb connect <watch-ip>:<debug-port>   # the port on the Wireless debugging screen
adb -s <watch-ip>:<debug-port> install -r wear/build/outputs/apk/release/wear-release.apk
```

If the watch is paired to the phone with Bluetooth debugging instead, run
`adb forward tcp:4444 localabstract:/adb-hub` and `adb connect 127.0.0.1:4444`
from the phone's side; Wi-Fi is the shorter path.

4. On the watch: **Settings → Display → Watch face**, scroll to the end, pick
   **Keepsake**, then open its editor to assign complications.

Both APKs use the same application id (`com.keepsake`) and must be signed with the
same key: the Wearable Data Layer is private to the package, so the phone can only
talk to the watch face when both come from the same build machine (or the same CI
run). Mixing a locally built phone APK with a CI-built watch APK silently breaks
the transfer.

Requirements: JDK 17+, Android SDK platform 34 (compileSdk 34, minSdk 30, which
covers Wear OS 3 through 5.1). Wrapper pins Gradle 8.7, AGP 8.6.0.

## How the install actually works

Facer and friends work the same way: the phone is the editor, and the watch runs a
face that can draw anything.

1. `WearSync` crops the photo to the dial (zoom + focus), applies the treatment
   colour matrix, scales it to 384 px, optionally drops it to two bits per
   channel, and encodes one WebP, stepping quality and then size down until it is
   under 92 KB. The Data Layer rejects a data item, asset included, over 100 KB
   outright, so the ceiling is the transfer's own limit rather than a preference:
   a busy frame steps down in size until it fits instead of failing to send.
2. That image goes up as an **Asset** beside a small **DataMap** (hand colour, first
   complication, lean switches) on path `/keepsake/face`.
3. `KeepsakeDataListener` on the watch writes both into app storage, so the face
   keeps working when the phone is away.
4. `KeepsakeWatchFaceService` renders the photo, the time, and seven
   `ComplicationSlot`s — one across the top, a pair beside the date, then two
   rows of two under the digits, so a face can carry weather, battery, steps,
   sunset and an icon lane at once. Each lane accepts short text, long text, a
   ranged value, an icon or a small image, because a lane that accepts only
   short text goes blank on a provider that answers with an icon. The wearer picks what fills each one from the system
   complication picker (this watch lists 47 providers); the phone's picks are
   applied to the lanes in order as the defaults. The phone offers fifteen:
   steps, battery, date, day, weather, next event, sunrise, world clock, alarm,
   timer, notifications, app shortcut, moon phase, Gemini and media.
   `LaneRouting` is the one table that turns a saved name into a source: a
   system lane names a system data source, an app lane names that app's
   complication provider and the type that provider declares. Wear OS stores a
   slot's source against its slot id and 1.2.1 exposes no API to rebind one, and
   it enumerates a face's slots only when the face starts: so the ids are the
   dial's positions (`500 + index`), one slot built for each of the seven on
   every start. A lane the phone adds later lands in the slot its position always
   had and draws at once, instead of having no slot at all — name-keyed ids were
   tried, and a newly named lane could not be drawn or reported, which is five
   lanes on the phone and two on the wrist. What a position keeps is its binding:
   name a different app there and the old one stays until it is picked in the
   watch face editor.
   The type matters as much as the provider — media and assistant declare
   LONG_TEXT and no SHORT_TEXT — because a default type a provider does not
   declare is never seeded. Pinning (`setFixedComplicationDataSource`) is **per
   lane and off by default**, turned on in the face's Complications list: pinned,
   the wrist cannot repoint the lane, which is the only way the name stays true
   once the wearer edits it. Unpinned, the name is only the source the slot
   starts with, and the wearer can change it on the watch. Weather has no
   fallback source: a watch without the weather app leaves that lane empty and
   reporting why, instead of borrowing sunrise and sunset; the clock app's lanes
   keep the date behind them. The drawable's background and border are stripped,
   so a complication reads as icon plus value on the photo instead of a box with
   the value inside it. Defaults and pins are built when the face starts; a push
   updates the host's recorded defaults on a running face, but a lane added later
   takes its binding when it is picked in the editor, and a fresh pin takes effect
   when the face next starts. The report's `match` field marks any lane answering
   with an app other than the one its name asks for, pinned or not, and `pinned`
   says whether that is a fault or the wearer's own pick on the wrist. A lane
   changed on the watch itself applies immediately.

The Lean switches are wired to the watch, not just the model: dim or black
ambient dial, minute-tick redraws when minute-resolution time is on, and
the reduced-colour photo.

## The site

`site/` is a Vite + React page that shows the app in action without a phone: the
exported frames, the measured numbers, an interactive dial built from those same
exports, a lane table in the order the restored face uses (Steps, Gemini, Media,
Weather, Battery, Sunrise) with the wrist-side method for binding the two
provider lanes and the per-lane pin that fixes one to its app, and an agent
surface (`site/public/agent/`) with the manifest,
the schema and the symptom-to-evidence guide an assistant can be handed.

```bash
cd site && npm install && npm run dev     # 127.0.0.1:5180
```

`site/MASTER.md` records the visual and interaction theses the page was built
from. `npm run apk:publish` builds both release APKs, copies them into
`site/public/` under the version in `scripts/apk-version.mjs`, updates the
metadata in `src/data.ts` and the agent JSON, and rebuilds the site. It checks
the version inside each APK and removes older keepsake files from `public/`.

## Version 1.0

- Reliable transfer: every push carries a revision and photo digest. The watch
  stages and validates the photo, keeps one previous copy for rollback, ignores
  an older revision (save or delete), and confirms a save or delete with an ack.
  The phone shows "Saved on watch" only after the ack, checks whether the face is
  active separately, and keeps one pending edit with manual Retry and Cancel. A
  confirmed save clears the pending edit it answers; a confirmed delete clears
  any pending edit. Older phone or watch builds have no ack path, so upgrade
  both APKs together.
- Framing: zoom, pan, background shade and clock height, with buttons as well as
  dragging for TalkBack users.
- Saved faces: favourites, one-tap restore of the previous face, a draft
  suggestion after 8 new photos, and a confirmation before replacing the face on
  the watch. New faces start with Steps and Battery. A face saved before 1.0
  with the old default lanes (Steps, Battery, Date) loads with Steps and Battery
  only; any other saved lane arrangement is kept.
- Lean: installs the switches chosen on the Lean tab (dim ambient, minute
  updates, reduced colour and black ambient), with the full design kept for
  one-tap restore. Seconds use the chosen ring or hand when minute updates are off.
- Privacy: Android backup is off, so face records and private image caches stay
  out of backups. The watch copy, including the previous copy, can be deleted
  from the phone and the watch confirms it. The watch receives a cropped WebP
  built from pixels, so it carries no EXIF or location data. Manual crop export
  writes a 384 px JPEG after EXIF, XMP and other metadata segments are stripped.
  Decodes convert to sRGB on Android 12+ and follow the photo's EXIF orientation.
- Compatibility: the watch was confirmed as a first-generation Pixel Watch on
  Wear OS 5 (Android 15). Watch Face Format v4 and Watch Face Push need Wear OS
  6, so the canvas face stays and manual export is the fallback.

## Reliability update (build 4)

Both modules keep `versionName` 1.0.0 and move to `versionCode` 4 so the update
installs over an existing 1.0.0 build. No new GitHub release is published, so
the README and site downloads still name the 1.0.0 release assets.

- **Transfer queue and automatic resume.** One queued edit is kept per watch
  across app restarts, with the encoded photo beside it so the source folder is
  not needed for a retry. A newer edit for that watch replaces the older one; an
  older revision can never replace a newer queued edit. Automatic resume tries at
  0, 3, 12 and 30 seconds on app resume, a network change or a new queued edit,
  then stops; there is no continuous polling. One send runs at a time. A late
  receipt older than the stored receipt is ignored, and a newer queued edit is
  not cleared or marked active by an older save. Manual Retry and Cancel stay.
- **Adaptive photo quality.** Standard, Balanced and Compact profiles (384 px
  until the watch's limit, then smaller sizes and lower WebP qualities) follow
  Halocast's shape: two pressure signals inside the cooldown lower one step,
  three fast healthy confirmations after a 30 s cooldown restore one step.
  Missing watch or companion and slow confirmations never promote quality. State
  survives restarts. A queued retry at a lower profile re-encodes the stored crop
  without reading the folder again.
- **Compatibility.** `/keepsake/face`, `/keepsake/photo-hash`, `/keepsake/report`,
  `/keepsake/delete` and `/keepsake/ack` keep their existing fields. New ack
  fields (`protocol`, `autoLean`, `watchVersion`), the face field
  `autoLeanLowBattery`, and report fields (`autoLean`, `battery`) are additive.
  The feature check uses the versioned message path `/keepsake/v2/caps`; an
  older watch simply does not answer and the phone stays on the legacy path.
- **Restart-safe watch saves.** `FaceFiles` backs up the current config and
  photo, writes a journal, replaces the photo, writes the config through a temp
  file and only then clears the journal. Startup, photo queries and delete all
  run recovery first; an unfinished save restores the last usable design and a
  corrupt current photo falls back to the previous copy. Listener file
  transactions hold the same lock as recovery so a watch face start cannot roll
  back a save in progress.
- **Readability advice.** Design shows an optional on-device suggestion for clock
  height and extra shade, measured on the same cropped and treated dial the watch
  receives. Nothing changes until **Apply suggestion**; the manual sliders stay.
  On the watch, the interactive scrim adds only the contrast still missing after
  the wearer's shade, measured behind the clock/date and the filled lanes. The
  Dial layout accounts for its fixed 60% wash before adding any extra scrim.
- **Opt-in low-battery Lean.** Lean has an opt-in switch per face. At 20% or
  lower, not charging, the watch draws an effective Lean copy (dim/black ambient,
  minute updates); charging restores the chosen design immediately and the mode
  stays on until above 25%, so it does not flap. The saved watch config and the
  phone's face are never rewritten. The watch report carries the battery reading
  and whether low-battery Lean is active. No battery-saving number is claimed for
  this feature: the existing battery figures remain models, not measurements.
- **Diagnostics.** The phone keeps the last 40 transfer events (send, saved,
  queued, adaptive profile changes, capability check, automatic retry, delete,
  cancel) and can share them as plain text from the Watch tab. The report carries
  no photos or folder paths.

## Comparing the pushed frame with the preview

The debug build carries an exporter that renders the frame a push would send,
with no watch in the loop:

```bash
./gradlew :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell am start -n com.keepsake/.debug.PushFrameActivity --es face <face id>
```

Without `--es face` it exports the active face. `--es treatment Mono`,
`--es layout Window` and `--ez oled true` export a variant without editing the
saved face — useful for checking a setting the face is not currently using, or for
comparing two settings against the same photo. **Save frame** writes to
`Android/data/com.keepsake/files/`:

| file | what it is |
| --- | --- |
| `push-frame.webp` | the exact asset bytes a push would send |
| `push-frame.png` | the flattened bitmap the encoder was handed |
| `push-frame-before-posterise.png` | the same pushed photo stopped before the posteriser: `WearSync.dialPhoto`, still continuous |
| `preview-frame.png` | the phone's preview pipeline at 384 px: same crop, same matrix, from the 900 px decode, without the posterising or the encoding |

The pushed bytes come from `WearSync.outgoingFrame`, the function `push` calls
itself, and the pre-posterised photo from `WearSync.dialPhoto`, the function
`outgoingFrame` runs before the posteriser, so neither can drift from a real
push. Only the preview is built in the exporter, from the screen's decode at the
screen's size. The status line posterises the pre-posterised photo and compares
it with the pushed bitmap (`Bitmap.sameAs`), so a frame that stopped reproducing
the push reads as a mismatch rather than as numbers worth measuring.

The pre-posterised frame is the one to measure anything about the photo's own
tone on: posterising collapses every channel to `0/85/170/255`, so a band like
43–54 has no channel left to occupy in the pushed bytes and can only be inferred
there. The status line states whether that frame posterises back into the pushed
pixels exactly, so an exporter that stopped resembling the push says so instead
of producing numbers that look meaningful. On the Image face it reproduces the
push on 100.00% of channels, and the two exports differ by exactly −12 on 98.2%
of them (the rest were already 0 and stay there).

Measured at 384×384 on three variants (a dark scene, and a bright one in Full and
Mono), every pushed frame contains exactly the four posterised levels
`0/85/170/255` while its preview frame does not. Matching that posterisation
brings 77–87% of pixels into agreement; of what remains, 32–66% sits within a few
levels of a 43/128/213 band edge, and the mean signed offset is under 4 levels, so
there is no systematic colour shift. A Window and a Full-bleed export of the same
face are byte-identical: layout is drawn by the watch, not baked into the photo.

Measured directly on the pre-posterised frame, with OLED blacks on, the crush is
a flat −12 per channel that clamps at 0. On the Image face it moved 15.14% of
channel values one posterise step down and none up: 25,206 channels from 85 to 0,
18,091 from 170 to 85, 23,665 from 255 to 170 — the source values 43–54, 128–139
and 213–224 respectively, and every channel in those three bands lands on a
different level. A pixel at 43 and a pixel at 54 both go black; a pixel at 55
stays at 85.

## What works today

- **Faces / Folders / Compose / Detail / Lean** — folder picker (SAF, read-only,
  no storage permission), photo grid, layout (Full bleed / Window / Dial),
  treatment (Full / Dim / Bloom / Mono), hand colour, zoom, tap-to-refocus,
  complications with an optional per-lane pin to the app a lane names, ambient
  preview, per-face editing and delete.
- **Install on watch** — pushes the flattened face over the data layer, then asks
  the dial what it is showing and reports both: how many lanes carry a value, and
  which ones are waiting for a source on the wrist. The Lean tab installs its own
  version the same way.
- **Watch report** — the Watch tab asks the face for a lane-by-lane report at any
  time, and every lane says why it is empty: no source picked on the wrist, the
  provider needs a permission there, or the source is bound but has no value yet.
  The face sends those as `live`, `needs-source`, `needs-permission` and
  `no-data` in `/keepsake/report`, so "sent" is never mistaken for "six lanes
     arrived" and a weather lane waiting on the watch's location is not blamed on
   the phone. A face saved before the positional slot ids landed comes up with
   blank lanes until each lane is picked in the watch face editor, and the Watch tab
   says so in its own note above the report.
- **OLED blacks** — Design → OLED blacks crushes each channel under 12/255 to
  true black, so those pixels switch off on an OLED panel. It runs through the
  same colour matrix in the preview and the pushed photo, so the two cannot
  disagree, and the row reports how much of the dial is lit — the number that
  predicts ambient drain. With Reduced-colour photo on, the watch gets four steps
  per channel and the crush moves the edge of each step: three narrow bands drop
  a step, the rest of the photo keeps its value.
- **Watch face** — photo dial, digital time, date, seven complication lanes,
  ambient mode with a battery-first render, second-level time when
  minute-resolution is off.
- Faces, the active face and the folder grant persist in `filesDir/keepsake.json`.

## Checks run

The release APKs were installed on an API 35 emulator: the minified phone app cold
starts in 6.1 s (debug took 12.9 s), and the full path — system folder picker →
DCIM grant → photo tile → compose → save → face detail — ran with an empty crash
buffer. Note that Android 11+ refuses to grant the root of `Download`, which is
why the walkthrough uses `DCIM`.

The phone APK was installed and driven on an API 35 emulator (Pixel-class
1080×2400): cold launch, Faces, Detail with a decoded photo in the dial, the Lean
tab, a Lean install, and an "Install on watch" attempt all rendered and returned
without a single entry in the crash log. That emulator has no Wear OS app, so the
install correctly reported *"Open the Wear OS app on this phone, then try again"*
and logged the underlying `Wearable.API is not available` exception.

## What this build does not do

- **The watch side is verified on the wrist only for the paths that were walked.**
  The face renders, the data layer delivers photo and settings, a settings-only
  push is recognised, and the lane report comes back with its per-lane states.
  The window and dial layouts and the wider complication type list have not been
  walked on the wrist: they compile and are exercised from the phone side.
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
  data/PhotoFrame.kt     the dial photo: one crop, one matrix, any size
  ui/                    screens, nav, design-system pieces
  ui/WatchPreview.kt     the phone-side dial renderer
app/src/debug/java/com/keepsake/debug/
  PushFrameActivity.kt   exports the pushed frame + preview frame (debug only)
wear/src/main/java/com/keepsake/wear/
  KeepsakeWatchFaceService.kt   the face, its renderer and complication slots
  FaceConfig.kt                 settings model + on-watch cache
  KeepsakeDataListener.kt       receives photo + settings from the phone
```

## Licence

MIT. The sample photography in screenshots is not part of this repository; the
app reads whatever folder you point it at.
