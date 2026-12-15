import { useMemo, useState } from "react";

type Report = {
  schema: "keepsake-report/v1";
  createdAt: string;
  device: string;
  wearOs: string;
  symptom: string;
  tried: string;
  face: { treatment: string; layout: string; posterise: boolean; oledBlacks: boolean; lanes: number };
  artefacts: string[];
  prompt: string;
};

const PROMPT_HEADER =
  "You are debugging Keepsake, an Android phone app that renders a Wear OS watch face. " +
  "Read /agent/keepsake.agent.json first: it lists the pipeline, the file formats and the diagnostics. " +
  "Ask for the missing evidence instead of guessing, and never claim a fix you have not verified.";

export function AgentSurface() {
  const [device, setDevice] = useState("Pixel 8");
  const [wearOs, setWearOs] = useState("5.1");
  const [symptom, setSymptom] = useState(
    "Weather lane stays empty on the watch while Steps and Battery are live.",
  );
  const [tried, setTried] = useState("Re-pushed the face; restarted the watch face.");
  const [posterise, setPosterise] = useState(true);
  const [oledBlacks, setOledBlacks] = useState(false);
  const [layout, setLayout] = useState("FullBleed");
  const [copied, setCopied] = useState<"idle" | "bundle" | "prompt">("idle");

  const report = useMemo<Report>(
    () => ({
      schema: "keepsake-report/v1",
      createdAt: new Date().toISOString(),
      device,
      wearOs,
      symptom,
      tried,
      face: { treatment: "Full", layout, posterise, oledBlacks, lanes: 6 },
      artefacts: [
        "push-frame.webp",
        "push-frame.png",
        "push-frame-before-posterise.png",
        "preview-frame.png",
      ],
      prompt: `${PROMPT_HEADER}\n\nReported symptom: ${symptom}\nWhat has been tried: ${tried}\nDevice: ${device}, Wear OS ${wearOs}. Face: Full / ${layout}, reduced-colour photo ${posterise ? "on" : "off"}, OLED blacks ${oledBlacks ? "on" : "off"}, six lanes.`,
    }),
    [device, wearOs, symptom, tried, posterise, oledBlacks, layout],
  );

  const json = useMemo(() => JSON.stringify(report, null, 2), [report]);

  async function copy(text: string, which: "bundle" | "prompt") {
    try {
      await navigator.clipboard.writeText(text);
      setCopied(which);
      window.setTimeout(() => setCopied("idle"), 1600);
    } catch {
      setCopied("idle");
    }
  }

  function download() {
    const blob = new Blob([json], { type: "application/json" });
    const url = URL.createObjectURL(blob);
    const a = document.createElement("a");
    a.href = url;
    a.download = "keepsake-report.json";
    a.click();
    URL.revokeObjectURL(url);
  }

  return (
    <div className="agent">
      <div className="agent__files">
        <a className="file-row" href="/agent/keepsake.agent.json">
          <span className="file-row__name">keepsake.agent.json</span>
          <span className="file-row__note">pipeline, formats, diagnostics, gates, known gaps</span>
        </a>
        <a className="file-row" href="/agent/llms.txt">
          <span className="file-row__name">llms.txt</span>
          <span className="file-row__note">the short index an assistant can read in one fetch</span>
        </a>
        <a className="file-row" href="/agent/troubleshooting.md">
          <span className="file-row__name">troubleshooting.md</span>
          <span className="file-row__note">each symptom, the evidence to collect, and the check that settles it</span>
        </a>
        <a className="file-row" href="/agent/report.schema.json">
          <span className="file-row__name">report.schema.json</span>
          <span className="file-row__note">JSON Schema for a user's report, so an assistant can parse it</span>
        </a>
        <p className="agent__note">
          Local copies, nothing uploaded: paste or attach these four with the bundle when you hand
          it to an assistant or a developer.
        </p>
      </div>

      <div className="agent__builder">
        <div className="builder-grid">
          <label>
            <span>Phone</span>
            <input value={device} onChange={(e) => setDevice(e.target.value)} />
          </label>
          <label>
            <span>Wear OS</span>
            <input value={wearOs} onChange={(e) => setWearOs(e.target.value)} />
          </label>
          <label className="span-2">
            <span>Symptom</span>
            <textarea rows={2} value={symptom} onChange={(e) => setSymptom(e.target.value)} />
          </label>
          <label className="span-2">
            <span>Already tried</span>
            <textarea rows={2} value={tried} onChange={(e) => setTried(e.target.value)} />
          </label>
          <label>
            <span>Layout</span>
            <select value={layout} onChange={(e) => setLayout(e.target.value)}>
              <option>FullBleed</option>
              <option>Window</option>
              <option>Dial</option>
            </select>
          </label>
          <div className="toggles">
            <button
              type="button"
              className={`toggle ${posterise ? "is-on" : ""}`}
              aria-pressed={posterise}
              onClick={() => setPosterise((v) => !v)}
            >
              reduced-colour photo
            </button>
            <button
              type="button"
              className={`toggle ${oledBlacks ? "is-on" : ""}`}
              aria-pressed={oledBlacks}
              onClick={() => setOledBlacks((v) => !v)}
            >
              OLED blacks
            </button>
          </div>
        </div>

        <pre className="bundle" aria-label="Generated report">
          {json}
        </pre>

        <div className="builder-actions">
          <button type="button" className="btn btn--primary" onClick={() => copy(json, "bundle")}>
            {copied === "bundle" ? "copied" : "Copy report"}
          </button>
          <button type="button" className="btn" onClick={() => copy(report.prompt, "prompt")}>
            {copied === "prompt" ? "copied" : "Copy agent prompt"}
          </button>
          <button type="button" className="btn btn--ghost" onClick={download}>
            Download .json
          </button>
        </div>
      </div>
    </div>
  );
}
