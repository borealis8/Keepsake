import { useState } from "react";
import { Dial, type Treatment } from "./Dial";
import { measurements, oled } from "../data";

const fmt = (n: number) => n.toLocaleString("en-GB");

const full = measurements.find((m) => m.id === "full")!;
const mono = measurements.find((m) => m.id === "mono")!;

function previewImage(treatment: Treatment, oledOn: boolean) {
  if (treatment === "mono") return "/media/dial-mono.webp";
  return oledOn ? "/media/dial-oled-on.webp" : "/media/dial-full.webp";
}

function pushedImage(treatment: Treatment, oledOn: boolean) {
  if (treatment === "mono") return "/media/push-mono.webp";
  return oledOn ? "/media/push-oled-on.webp" : "/media/push-full.webp";
}

function assetBytes(treatment: Treatment, oledOn: boolean) {
  if (treatment === "mono") return mono.assetBytes;
  return oledOn ? oled.assetBytes : full.assetBytes;
}

const stepNames = ["folder", "compose", "encode", "send", "draw"] as const;

function captionFor(phase: number, reused: boolean, bytes: number) {
  switch (phase) {
    case 0:
      return {
        title: "Grant one photo folder",
        body: "Keepsake reads one folder you pick through the system file picker. The grant is read-only and asks for no storage permission. The watch has no face yet.",
      };
    case 1:
      return {
        title: "Compose the face",
        body: "Pick a photo and tune it: Full or Mono treatment, and OLED blacks to crush near-black pixels to true black. The preview uses the same crop and colour matrix as the push, so what you see here is what gets encoded. Change the settings below and the preview follows.",
      };
    case 2:
      return {
        title: "Encode one photo",
        body: `The push decodes the photo at 384 px, crops to a square and applies one colour matrix. Posterising keeps four levels per channel: 0, 85, 170 and 255. The WebP encoder steps quality 85, 70, 55, 40, then size 384, 288, 192, 144, until the file fits under the 92 KB ceiling. This face is ${fmt(bytes)} B.`,
      };
    case 3:
      return {
        title: "Send over the data layer",
        body: "Tap Install on watch. The photo travels as an asset on /keepsake/face beside a small settings map: treatment, OLED blacks, hand colour and the lane names. The data layer rejects a data item over 100 KB, which is why the photo stays under 92 KB.",
      };
    default:
      return reused
        ? {
            title: "Only the settings travel",
            body: "The phone asks the watch for its photo hash first. The hashes match, so the photo did not travel again: only the changed settings did. The wrist keeps its own source for every slot, and a push carries lane names and order, never a binding.",
          }
        : {
            title: "The watch draws the face",
            body: "The watch stores the photo and settings in its own storage, so the face keeps working when the phone is away. It draws the time, date, layout and up to seven complication lanes itself. A lane's source stays with the wrist: a push carries names and order, never a binding.",
          };
  }
}

/**
 * A step-through of one push: folder grant on the phone, compose and encode,
 * send over the data layer, then the watch draws the face. Every image is the
 * app's own export for this face; combinations with no export are disabled.
 */
export function FlowSim() {
  const [phase, setPhase] = useState(0);
  const [treatment, setTreatment] = useState<Treatment>("full");
  const [oledOn, setOledOn] = useState(false);
  const [reused, setReused] = useState(false);

  const bytes = assetBytes(treatment, oledOn);
  const sent = phase === 4;
  const sending = phase === 3;
  const { title, body } = captionFor(phase, reused, bytes);
  const statusTone = sending ? "phone__status--send" : sent ? "phone__status--done" : "";
  const status =
    phase === 1
      ? "preview on the phone"
      : phase === 2
        ? `pushed bytes · ${fmt(bytes)} B`
        : sending
          ? `sending ${fmt(bytes)} B…`
          : reused
            ? "sent · settings only"
            : "sent to watch";
  const payload =
    phase < 3
      ? "data layer idle"
      : sending
        ? `photo ${fmt(bytes)} B + settings → /keepsake/face`
        : reused
          ? "photo hash matches: settings only"
          : `photo ${fmt(bytes)} B + settings delivered`;

  const go = (next: number) => {
    setPhase(Math.max(0, Math.min(4, next)));
    setReused(false);
  };

  const chooseTreatment = (next: Treatment) => {
    setTreatment(next);
    if (next === "mono") setOledOn(false);
    setReused(false);
  };

  return (
    <div className="sim">
      <ol className="sim__steps">
        {stepNames.map((name, i) => (
          <li key={name}>
            <button
              type="button"
              className={i === phase ? "is-on" : ""}
              aria-current={i === phase ? "step" : undefined}
              onClick={() => go(i)}
            >
              <span className="mono sim__num">{String(i + 1).padStart(2, "0")}</span>
              <span>{name}</span>
            </button>
          </li>
        ))}
      </ol>

      <div className="sim__stage">
        <div className="sim__device">
          <p className="mono sim__tag">phone</p>
          <div className="phone">
            <div className="phone__notch" aria-hidden />
            <div className="phone__screen">
              {phase === 0 ? (
                <div className="phone__folder">
                  <img src="/media/dial-full.webp" alt="Photo tile in the granted folder" />
                  <span className="phone__label">
                    DCIM / Image
                    <br />
                    read-only folder grant (SAF)
                  </span>
                </div>
              ) : (
                <img
                  src={phase === 2 ? pushedImage(treatment, oledOn) : previewImage(treatment, oledOn)}
                  alt={
                    phase === 2
                      ? "Pushed photo asset as the watch receives it"
                      : "Photo preview on the phone"
                  }
                />
              )}
              {phase > 0 && <span className={`phone__status ${statusTone}`}>{status}</span>}
            </div>
          </div>
        </div>

        <div className={`sim__wire ${sending ? "is-live" : ""} ${reused ? "is-reuse" : ""}`}>
          <span className="sim__wire-line" aria-hidden>
            <span className="sim__wire-dot" />
          </span>
          <span className="sim__payload mono">{payload}</span>
        </div>

        <div className="sim__device">
          <p className="mono sim__tag">watch</p>
          <div className="sim__watch">
            {sent ? (
              <Dial treatment={treatment} oled={oledOn} frame="pushed" layout="bleed" size={220} />
            ) : (
              <div className="sim__watch-empty">
                <span>{sending ? `receiving ${fmt(bytes)} B…` : "no face yet"}</span>
                <span>{sending ? "asset on /keepsake/face" : "waiting for a push"}</span>
              </div>
            )}
          </div>
        </div>
      </div>

      <div className="sim__controls">
        <div className="sim__settings">
          <fieldset>
            <legend>treatment</legend>
            <div className="seg">
              <button
                type="button"
                className={treatment === "full" ? "is-on" : ""}
                aria-pressed={treatment === "full"}
                onClick={() => chooseTreatment("full")}
              >
                Full
              </button>
              <button
                type="button"
                className={treatment === "mono" ? "is-on" : ""}
                aria-pressed={treatment === "mono"}
                onClick={() => chooseTreatment("mono")}
              >
                Mono
              </button>
            </div>
          </fieldset>

          <fieldset>
            <legend>OLED blacks</legend>
            <div className="seg">
              <button
                type="button"
                className={!oledOn ? "is-on" : ""}
                aria-pressed={!oledOn}
                onClick={() => {
                  setOledOn(false);
                  setReused(false);
                }}
              >
                off
              </button>
              <button
                type="button"
                className={oledOn ? "is-on" : ""}
                aria-pressed={oledOn}
                disabled={treatment === "mono"}
                onClick={() => {
                  setOledOn(true);
                  setReused(false);
                }}
              >
                on
              </button>
            </div>
            {treatment === "mono" && (
              <p className="hint">Not exported for Mono yet; only Full was measured.</p>
            )}
          </fieldset>
        </div>

        <div className="sim__buttons">
          <button
            type="button"
            className="btn btn--ghost"
            disabled={phase === 0}
            onClick={() => go(phase - 1)}
          >
            Back
          </button>
          <button
            type="button"
            className="btn btn--primary"
            onClick={() => (phase === 4 ? go(0) : go(phase + 1))}
          >
            {phase === 4 ? "Start over" : "Next"}
          </button>
          {phase === 4 && (
            <button type="button" className="btn btn--ghost" onClick={() => setReused(!reused)}>
              {reused ? "Push the photo again" : "Change a lane, push again"}
            </button>
          )}
        </div>
      </div>

      <div className="sim__caption" aria-live="polite">
        <h3>{title}</h3>
        <p>{body}</p>
      </div>
    </div>
  );
}
