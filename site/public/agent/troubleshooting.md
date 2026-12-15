# Keepsake troubleshooting

Each entry: what the user says, the evidence that settles it, and the check that
produces that evidence. Never answer from the symptom alone.

---

## "The photo looks banded / posterised on the watch"

**Expected, by design.** The pushed frame is two bits per channel: 0, 85, 170,
255. Confirm with the exporter:

```
adb shell am start -n com.keepsake/.debug.PushFrameActivity --es face <id>
# Save frame, then:
adb pull /sdcard/Android/data/com.keepsake/files/push-frame.png <dest>
```

Every channel value in that PNG will be one of the four levels. If the user
dislikes it, the fix is the "reduced-colour photo" switch in Lean, not a change
to the pipeline. A frame with values outside the four levels means posterising
did not run — check `face.lean.sixteenColour` in `keepsake.json`.

## "The preview and the watch look different"

They are two different renders and will never match pixel for pixel. What was
measured on the Image face: 0.7% identical before matching posterisation, 23.4%
still differing after it, 66% of those within six levels of a 43/128/213 edge.
Pull both frames and compare them yourself before agreeing a change:

```
push-frame.png     # what the watch draws
preview-frame.png  # what the phone showed
```

Then posterise the preview frame (round to the nearest of 0/85/170/255) and
compare again — a large residual after that is a real bug, the expected residual
is decode sampling.

## "The lane shows a different app than its name"

A slot keeps the binding it had. Wear OS binds a provider to a slot id, a push
never rewrites one, and watchface 1.2.1 has no public API that could (`javap`
the AAR: `setDefaultDataSourcePolicy` and `setComplicationSlotBounds` are
`$watchface_release`).

Keepsake's answer is that a slot id is a dial position: `500 + index`, one slot
for each of the seven positions, all built when the face starts. The ids have to
be positions because Wear OS enumerates a face's slots once, when it starts, and
cannot add one to a running face — ids keyed to the lane name were tried, and a
lane added on the phone had no slot at all, so it could neither draw nor be
reported: five lanes on the phone, two on the wrist. With positions, a lane the
phone adds lands in the slot that was always there and draws straight away (as
the ringed cross until it has a source, if the phone's push cannot seed it).

The cost is the case this section is about: a position that already held an app
keeps that app when the phone names a different one there. The report says so —
`source` is the component answering and `match` is false when the slot is
answering with an app other than the lane's name — a fault on a pinned lane,
and on an unpinned one as likely the wearer's own pick.

What does not fix it, measured on a Pixel Watch with the release build: applying
the face again from the picker. The system keeps pushing the old provider's data
to the old slot id, and giving the position a fresh id instead is worse — a slot
id the system has not seen is never seeded from its default source, not even
when the face is chosen again, so the lane comes up empty and the app is gone.
That revision experiment was built and reverted. The only lever is the wearer's
own pick: tap that lane on the wrist and choose the app. The phone's Complications
list moves lanes with the up and down arrows; that changes the order and the
names in the next push, and the report says when a position still answers with
another app.

When that happens the dial leaves the lane blank instead of drawing the app a
second time: the report says `state: other-app`, the lane counts as not live, and
the phone's wording says what to do. Two copies of one temperature is how a
steps lane ends up reading as weather twice; a blank lane with a source mark on
it is the honest version of the same fact.

Provider types still matter: media and assistant offer LONG_TEXT and no
SHORT_TEXT, and a default type a provider does not declare is never seeded.

A face saved before this id range landed has none of those ids, so its lanes
come up blank as soon as the watch app is updated. That is the update, not a
fault: apply the face again from the picker and the lanes arrive with their apps.
Nothing else clears it, and re-sending from the phone does not. This is the one
case where applying the face again does bind lanes, because the ids themselves
changed; a rename alone does not.

Pinning is still per lane and off by default. Pin a lane in the face's
Complications list and it is built with `setFixedComplicationDataSource(true)`:
the wearer cannot repoint it on the wrist. Leave it unpinned and the name is only
the source the slot starts with — whatever the wearer picks there is theirs to
keep, so a different app in an unpinned lane is not a bug.

Fix, in order:

1. Read the report first. `match: false` means another app is answering than the
   lane names, and `pinned` says whether that is a fault or the wearer's choice.
   A pinned lane with an empty `source` never took its pin; that is a state of
   needs-source or no-data, not a mismatch.
2. Tap that lane on the watch and choose the app the name asks for. Do not
   promise that re-applying the face or re-sending from the phone will change it:
   measured on hardware, neither does.
3. If a pinned lane is still empty, the app is missing on the watch or is
   denying a permission — never a phone-side setting. Unpin it if you would
   rather choose the source on the wrist.

Evidence, on the watch:

```
adb logcat -d | grep -E "KeepsakeSlots|ComplicationController"
```

Each `KeepsakeSlots` line carries `intended=` (the pushed lane name),
`source=` (the component actually answering) and the type. A `match=false` in
the report is that line, read from the phone.

## "A Gemini or Weather lane is empty"

Both lanes name an app's complication provider instead of a system data source,
and neither falls back to anything else. Pinned, there is nothing to pick: the
phone's name already chose the app, so a "pick the app" answer is wrong there.
Unpinned — the default — the wrist may have been pointed elsewhere, which is the
wearer's choice rather than a fault.

1. Read the state before touching a permission. `needs-permission` means the
   watch denied a grant to something in the chain; `needs-source` means nothing
   is bound to the slot; `no-data` means a source is bound and has no value yet.
   Only the first is fixed in Settings, and only the first should be reported as
   a permission problem.
2. Weather needs location for the weather app, granted on the watch: Settings →
   Apps → Weather → Permissions → Location → Allow. That grant belongs to the
   provider app, so a phone-side grant and a Keepsake permission change both do
   nothing.
3. Keepsake needs a grant of its own on the watch:
   `com.google.android.wearable.permission.RECEIVE_COMPLICATION_DATA`. A clean
   `adb install` of the watch APK can arrive without it, and the face then
   replaces the provider's data with `provider has no permission` while the
   weather app's location is already allowed. That is the case that makes the
   phone say "allow Watch permissions" for a lane whose app is configured
   correctly. Check it with
   `adb shell dumpsys package com.keepsake | grep RECEIVE_COMPLICATION_DATA`;
   grant it, then restart the face.
4. Gemini needs the assistant app installed on the watch. There is no
   app-shortcut fallback, so a watch without it leaves the lane empty instead of
   quietly showing something else.
5. Weather has no fallback either: `LaneRoute("Weather")` has `NO_DATA_SOURCE`
   behind the provider, so a watch without the weather app leaves the lane empty
   rather than showing a sunset time under a weather label. If you would rather
   have something else there, unpin the lane on the phone and pick it on the
   wrist.

```
adb shell dumpsys package com.google.android.wearable.weather | grep -i location
adb logcat -d | grep ComplicationController
```

`Replacing complication data because provider has no permission.` means the
binding is correct and only the permission is missing. No provider line at all
means no app is bound to that slot yet.

## "Nothing reached the watch"

```
adb shell run-as com.keepsake cat files/keepsake.json   # debuggable build only
adb logcat -d -s KeepsakeSync:*
```

`outgoingFrame` returning null means the photo no longer decodes (the SAF grant
may be gone after a reboot); the push reports `NoPhoto` and the UI says so.
`SyncResult.NoWatch` means the data layer sees no node — open the Wear OS app
once. A `photoSent: false` result is the hash path working: the watch already
holds those bytes.

## "Taps on the phone do nothing / an export never saved"

Check the foreground window and the power state before re-running anything:

```
adb shell dumpsys window | grep mCurrentFocus
adb shell dumpsys power | grep mWakefulness
```

`NotificationShade` or `AlternateBouncerView` in front means the tap lands on the
lock screen. The exporter renders while the device sleeps, so a blank save is
usually an asleep or locked phone rather than a rendering failure.

## "Which frame is which?"

- `push-frame.webp` — the exact bytes the data layer receives.
- `push-frame.png` — the flattened bitmap before WebP encoding.
- `push-frame-before-posterise.png` — the same decode and matrix with the
  posteriser skipped; the only frame where the 43–54, 128–139 and 213–224 bands
  exist.
- `preview-frame.png` — the phone's preview from the 900 px decode.

The exporter's status line posterises the third and compares it with the second;
if it says MISMATCH, none of the numbers you derive from these files mean
anything, and that is the thing to fix first.
