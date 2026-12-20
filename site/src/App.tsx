import { useState } from "react";
import { Dial, type Frame, type Layout, type Treatment } from "./components/Dial";
import { DialMap } from "./components/DialMap";
import { AgentSurface } from "./components/AgentSurface";
import { FlowSim } from "./components/FlowSim";
import { apk, frames, laneStateCopy, lanes, measurements, oled, wearApk } from "./data";

const fmt = (n: number) => n.toLocaleString("en-GB");

export default function App() {
  const [treatment, setTreatment] = useState<Treatment>("full");
  const [oledOn, setOledOn] = useState(false);
  const [frame, setFrame] = useState<Frame>("preview");
  const [layout, setLayout] = useState<Layout>("bleed");
  const full = measurements[0];

  return (
    <>
      <a className="skip" href="#setup">
        Skip to setup
      </a>

      <header className="nav">
        <span className="nav__mark">
          Keepsake<span className="nav__dot" />
        </span>
        <nav className="nav__links">
          <a href="#simulate">how it works</a>
          <a href="#setup">setup</a>
          <a href="#tuning">tuning</a>
          <a href="#lanes">lanes</a>
          <a href="#agents">for agents</a>
          <a className="nav__cta" href={`/${apk.file}`} download>
            download
          </a>
        </nav>
      </header>

      <main>
        <section className="hero">
          <div className="hero__copy">
            <p className="eyebrow">Wear OS 5 / Pixel Watch / 384 px dial</p>
            <h1>Your photo on a watch face, at 384 px.</h1>
            <p className="lede">
              Keepsake builds a watch face from one photo on the phone and sends it to the watch
              over the data layer. This page runs in three parts: install and push once, tune the
              photo and the battery, then read the lanes. Every frame on the way can be exported,
              and the numbers shown here come from those exports.
            </p>
            <div className="hero__actions">
              <a className="btn btn--primary" href={`/${apk.file}`} download={apk.file}>
                Download phone APK ({(apk.bytes / 1_048_576).toFixed(1)} MB)
              </a>
              <a className="btn btn--ghost" href="#simulate">
                See how a face travels
              </a>
              <a className="btn btn--ghost" href="#setup">
                Set up in four steps
              </a>
            </div>
            <dl className="spec">
              <div>
                <dt>pushed asset</dt>
                <dd>{fmt(full.assetBytes)} B</dd>
              </div>
              <div>
                <dt>mean Δ vs preview</dt>
                <dd>{full.mean.toFixed(2)}</dd>
              </div>
              <div>
                <dt>identical pixels</dt>
                <dd>{full.identical}%</dd>
              </div>
              <div>
                <dt>after posterising</dt>
                <dd>{full.residual}%</dd>
              </div>
            </dl>
          </div>

          <div className="hero__dial">
            <Dial treatment="full" oled={false} frame="preview" layout="bleed" size={430} />
            <p className="caption">
              The phone's preview at the dial's size, drawn from the same crop and colour matrix
              the push uses. The hands are the real time; the lane values are the face's sample
              data, not a report from the wrist.
            </p>
          </div>
        </section>

        <section className="section" id="simulate">
          <div className="section__head">
            <p className="eyebrow">how it works</p>
            <h2>One photo, from phone to wrist</h2>
            <p className="section__lede">
              Step through a single push: grant a folder on the phone, compose and encode one
              photo, send it over the data layer, and watch the wrist draw the face. Every image
              is an export from the app.
            </p>
          </div>
          <FlowSim />
          <p className="footnote">
            Each image is the app's export for one face. Lane values on the watch dial are the
            face's sample data, not a report from a real watch. Where a setting pair has no
            export yet, its button is disabled rather than faked.
          </p>
        </section>

        <section className="section" id="setup">
          <div className="section__head">
            <p className="eyebrow">setup · 1 of 3</p>
            <h2>A face on the wrist in four steps</h2>
            <p className="section__lede">
              Install the watch app, then the phone app, grant one folder, push once. Everything
              past this section is tuning you can come back to; none of it needs a decision about
              colour or lanes first.
            </p>
          </div>

          <div className="setup__body">
            <ol className="steps">
              <li>
                Install <span className="mono">{wearApk.file}</span> on the watch first, and open
                it once, so the data layer has a node to send to.
              </li>
              <li>
                Install <span className="mono">{apk.file}</span> on the phone, and allow installs
                from this browser or the Files app.
              </li>
              <li>Grant one photo folder on the phone (SAF, read-only, no storage permission).</li>
              <li>
                Compose a face and tap <em>Install on watch</em> on its detail screen, then pick
                Keepsake in the watch's own face gallery.
              </li>
            </ol>
            <aside className="slot-note">
              <p className="mono slot-note__tag">before your first push</p>
              <h3>The wrist owns the slot, not the phone</h3>
              <p>
                A lane is a position on the dial, and Wear OS stores one source per position on the
                watch. A push carries lane names and their order, never a binding: pushing again
                replaces the photo and leaves every source as the wrist left it.
              </p>
              <a className="mono" href="#connect">
                pinned, unpinned and empty slots, and what changes each →
              </a>
            </aside>
          </div>

          <div className="download">
            <div className="download__copy">
              <p className="hint">
                Older debug-signed 1.0.0 installs cannot update to these APKs. Uninstall Keepsake
                on the phone and the watch first.
              </p>
              <div className="download__meta">
                <span className="mono">{apk.file}</span>
                <span className="mono">{fmt(apk.bytes)} B</span>
                <span className="mono">built {apk.built}</span>
              </div>
              <p className="hash mono">sha256 {apk.sha256}</p>
              <a className="btn btn--primary" href={`/${apk.file}`} download={apk.file}>
                Download phone APK ({(apk.bytes / 1_048_576).toFixed(1)} MB)
              </a>
              <p className="hint">
                0.2.0 adds undo after a delete, a copy of a face, a name search in the photo
                folder, and a warning when Android drops the folder grant.
              </p>
              <div className="download__wear">
                <div className="download__meta">
                  <span className="mono">{wearApk.file}</span>
                  <span className="mono">{fmt(wearApk.bytes)} B</span>
                  <span className="mono">built {wearApk.built}</span>
                </div>
                <p className="hash mono">sha256 {wearApk.sha256}</p>
                <a className="btn btn--ghost" href={`/${wearApk.file}`} download={wearApk.file}>
                  Download watch APK ({(wearApk.bytes / 1_048_576).toFixed(1)} MB)
                </a>
                <p className="hint">
                  The phone APK goes on the phone and pushes the face; the watch APK goes on the
                  watch and draws it.
                </p>
              </div>
            </div>
            <div className="download__limits">
              <h3>Known limits</h3>
              <ul>
                <li>
                  The pushed photo is four levels per channel by design; a smooth gradient will
                  band.
                </li>
                <li>Ambient mode replaces the photo with a black, battery-first render.</li>
                <li>
                  The app sends no telemetry. Faces and the folder grant stay in one JSON file on
                  the phone.
                </li>
              </ul>
            </div>
          </div>
        </section>

        <section className="section" id="tuning">
          <div className="section__head">
            <p className="eyebrow">photo &amp; battery tuning · 2 of 3</p>
            <h2>Four frames, one decode each</h2>
            <p className="section__lede">
              A push decodes at 384 px, crops to a square, applies one colour matrix, optionally
              posterises to two bits per channel, then encodes WebP under a 92 KB ceiling. The
              exporter writes each step to its own file. Its status line posterises the
              pre-posterise frame again and compares the result with the pushed bytes, so every
              number below comes from a frame that matches what the watch received.
            </p>
          </div>

          <div className="frame-grid">
            {frames.map((f) => (
              <figure className="frame" key={f.file}>
                <div className="frame__art">
                  <img src={f.image} alt={`Exported frame: ${f.label}`} loading="lazy" />
                </div>
                <figcaption>
                  <span className="mono frame__file">{f.file}</span>
                  <strong>{f.label}</strong>
                  <span className="frame__note">{f.note}</span>
                  <span className="frame__when">Check it when {f.when}</span>
                </figcaption>
              </figure>
            ))}
          </div>

          <p className="footnote">
            An empty lane, a dot or a missing temperature is not in any of these four files — they
            are the photo only. Read the lane table in the next section for that, or hand the
            whole bundle to an assistant.
          </p>

          <table className="table">
            <caption>One saved face, six lanes, Enhance on, 384 × 384 px</caption>
            <thead>
              <tr>
                <th scope="col">treatment</th>
                <th scope="col">asset</th>
                <th scope="col">identical</th>
                <th scope="col">mean Δ</th>
                <th scope="col">&gt; 16</th>
                <th scope="col">posterised residual</th>
                <th scope="col">near a band edge</th>
                <th scope="col">bias</th>
              </tr>
            </thead>
            <tbody>
              {measurements.map((m) => (
                <tr key={m.id}>
                  <th scope="row">{m.treatment}</th>
                  <td className="mono">{fmt(m.assetBytes)} B</td>
                  <td>{m.identical}%</td>
                  <td>{m.mean.toFixed(2)}</td>
                  <td>{m.over16}%</td>
                  <td>{m.residual}%</td>
                  <td>{m.nearEdge}%</td>
                  <td>
                    {m.signed > 0 ? "+" : ""}
                    {m.signed.toFixed(2)}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
          <p className="footnote">
            The residual comes from decode sampling at the 43 / 128 / 213 boundaries. The mean
            signed offset stays under four levels in both directions, so it is not a colour shift.
            Window and full-bleed exports of the same face are byte-identical: the watch draws the
            layout after the photo arrives.
          </p>

          <div className="tuning-note">
            <h3>Battery</h3>
            <p>
              The photo is pushed once and the watch redraws it from its own copy, so changing a
              lane costs no transfer and changing the photo costs one. Ambient replaces the photo
              with a black, battery-first render, which is the setting that moves drain most; the
              phone's Watch tab projects the drain of the face it is showing.
            </p>
          </div>
        </section>

        <section className="section section--split" id="oled">
          <div className="section__head">
            <p className="eyebrow">photo tuning</p>
            <h2>What the crush does to each channel</h2>
            <p className="section__lede">
              OLED blacks subtract 12 per channel and clamp at zero; the posteriser then snaps what
              is left. A pushed frame only holds 0 / 85 / 170 / 255, which leaves no band to
              inspect, so the exporter also keeps the frame from before posterising. The counts
              below come from that frame.
            </p>
            <table className="table table--tight">
              <caption>Channels in each band, and where they land once crushed</caption>
              <thead>
                <tr>
                  <th scope="col">source range</th>
                  <th scope="col">level</th>
                  <th scope="col">becomes</th>
                  <th scope="col">channels</th>
                  <th scope="col">of the frame</th>
                </tr>
              </thead>
              <tbody>
                {oled.bands.map((b) => (
                  <tr key={b.range}>
                    <th scope="row" className="mono">
                      {b.range}
                    </th>
                    <td className="mono">{b.from}</td>
                    <td className="mono">{b.to}</td>
                    <td>{fmt(b.channels)}</td>
                    <td>{b.share}%</td>
                  </tr>
                ))}
              </tbody>
            </table>
            <p className="footnote">
              Every channel in those three bands lands on a lower level; none move up. The crush
              changes {oled.changedChannels}% of channel values and shrinks the asset to{" "}
              {fmt(oled.assetBytes)} B, since more of the frame turns into true black.
            </p>
          </div>
          <div className="section__art">
            <div className="oled-pair">
              <figure>
                <img
                  src="/media/pre-posterise-off.webp"
                  alt="Pushed photo before posterising, OLED blacks off"
                  loading="lazy"
                />
                <figcaption>before posterising, OLED off</figcaption>
              </figure>
              <figure>
                <img src="/media/push-oled-on.webp" alt="Pushed asset with OLED blacks on" loading="lazy" />
                <figcaption>pushed bytes, OLED on</figcaption>
              </figure>
            </div>
          </div>
        </section>

        <section className="section" id="try">
          <div className="section__head">
            <p className="eyebrow">photo tuning</p>
            <h2>Switch a setting, watch the same photo change</h2>
            <p className="section__lede">
              Every image below is an export from the app. Where a combination has no export yet,
              the button is disabled rather than faked.
            </p>
          </div>

          <div className="try">
            <div className="try__dial">
              <Dial treatment={treatment} oled={oledOn} frame={frame} layout={layout} size={400} />
              <p className="caption">
                Hands at the real time; lane values are the face's sample data, not this watch's
                report.
              </p>
            </div>
            <div className="try__controls">
              <fieldset>
                <legend>treatment</legend>
                <div className="seg">
                  <button
                    type="button"
                    className={treatment === "full" ? "is-on" : ""}
                    aria-pressed={treatment === "full"}
                    onClick={() => setTreatment("full")}
                  >
                    Full
                  </button>
                  <button
                    type="button"
                    className={treatment === "mono" ? "is-on" : ""}
                    aria-pressed={treatment === "mono"}
                    onClick={() => {
                      setTreatment("mono");
                      if (frame === "before") setFrame("preview");
                    }}
                  >
                    Mono
                  </button>
                </div>
              </fieldset>

              <fieldset>
                <legend>what you are looking at</legend>
                <div className="seg seg--stack">
                  <button
                    type="button"
                    className={frame === "preview" ? "is-on" : ""}
                    aria-pressed={frame === "preview"}
                    onClick={() => setFrame("preview")}
                  >
                    phone preview
                  </button>
                  <button
                    type="button"
                    className={frame === "pushed" ? "is-on" : ""}
                    aria-pressed={frame === "pushed"}
                    onClick={() => setFrame("pushed")}
                  >
                    pushed bytes (posterised)
                  </button>
                  <button
                    type="button"
                    className={frame === "before" ? "is-on" : ""}
                    aria-pressed={frame === "before"}
                    disabled={treatment === "mono"}
                    onClick={() => setFrame("before")}
                  >
                    pushed, before posterising
                  </button>
                </div>
                {treatment === "mono" && (
                  <p className="hint">Not exported for Mono yet; only Full was measured.</p>
                )}
              </fieldset>

              <fieldset>
                <legend>OLED blacks</legend>
                <div className="seg">
                  <button
                    type="button"
                    className={!oledOn ? "is-on" : ""}
                    aria-pressed={!oledOn}
                    onClick={() => setOledOn(false)}
                  >
                    off
                  </button>
                  <button
                    type="button"
                    className={oledOn ? "is-on" : ""}
                    aria-pressed={oledOn}
                    onClick={() => setOledOn(true)}
                  >
                    on
                  </button>
                </div>
              </fieldset>

              <fieldset>
                <legend>layout (drawn by the watch)</legend>
                <div className="seg">
                  {(["bleed", "window", "dial"] as Layout[]).map((l) => (
                    <button
                      key={l}
                      type="button"
                      className={layout === l ? "is-on" : ""}
                      aria-pressed={layout === l}
                      onClick={() => setLayout(l)}
                    >
                      {l === "bleed" ? "full bleed" : l}
                    </button>
                  ))}
                </div>
                <p className="hint hint--callout">
                  A CSS approximation of the layout only. The pushed photo is identical for all
                  three: no export differs, because the watch draws the layout after the photo
                  arrives.
                </p>
              </fieldset>
            </div>
          </div>
        </section>

        <section className="section" id="lanes">
          <div className="section__head">
            <p className="eyebrow">complications &amp; diagnostics · 3 of 3</p>
            <h2>An empty lane says why</h2>
            <p className="section__lede">
              Six lanes, each a place on the dial, and the phone's list moves a lane to any of them
              with the arrows beside it. The watch reports a state for every lane and the phone
              shows it. A lane whose app has no source, one whose app has no value and one whose
              grant is denied need different fixes, and the report says which one you have.
            </p>
            <p className="section__note">
              The dials on this page draw the face's sample values — 18°, a temperature, a dot where
              nothing is playing. A sample is what a lane looks like when it has a value, not a
              reading from a wrist: only this table is a report, so when a lane looks full here and
              says <span className="mono">needs-source</span> there, the table is the one to trust.
            </p>
            <ul className="lane-legend">
              {Object.entries(laneStateCopy).map(([state, copy]) => (
                <li key={state}>
                  <span className={`dot dot--${state}`} aria-hidden />
                  <span className="mono">{state}</span>: {copy}
                </li>
              ))}
            </ul>
          </div>

          <h3 className="sub-head">Where each lane sits</h3>
          <DialMap />

          <table className="table table--lanes">
            <caption>Last report from the wrist</caption>
            <thead>
              <tr>
                <th scope="col">slot</th>
                <th scope="col">lane</th>
                <th scope="col">value</th>
                <th scope="col">state</th>
                <th scope="col">what it means</th>
              </tr>
            </thead>
            <tbody>
              {lanes.map((lane) => (
                <tr key={lane.slot}>
                  <th scope="row" className="mono">
                    {lane.slot}
                  </th>
                  <td>{lane.name}</td>
                  <td className="mono">{lane.value}</td>
                  <td>
                    <span className={`pill pill--${lane.state}`}>{lane.state}</span>
                  </td>
                  <td className="muted">{lane.advice ?? "live"}</td>
                </tr>
              ))}
            </tbody>
          </table>
          <p className="footnote">
            The report names the app answering each lane. If a lane shows an app other than the
            one its name asks for, the phone says so: a fault when you pinned the lane, and most
            likely your own pick when you changed it on the wrist.
          </p>

          <aside className="lane-callout">
            <p className="mono lane-callout__tag">no fallback, by design</p>
            <h3>
              <span className="mono">L4</span> never borrows another lane
            </h3>
            <p>
              A weather lane with no weather app, no bound source or a denied grant stays blank and
              reports <span className="mono">no-data</span>, <span className="mono">needs-source</span>{" "}
              or <span className="mono">needs-permission</span>. It never falls back to sunrise and
              sunset: a sunset under a weather label is the wrong number in the right place. Check
              in this order — the weather app's location grant, then Keepsake's own
              complication-data grant (a fresh sideload can lose it), then whether anything is bound
              to the slot at all. The state in the table above names which one you have.
            </p>
          </aside>
        </section>

        <section className="section" id="connect">
          <div className="section__head">
            <p className="eyebrow">binding</p>
            <h2>Who owns a slot, and when it changes</h2>
            <p className="section__lede">
              Wear OS stores one source per position on the watch, and it keeps it. A push carries
              names and order but never a binding, and applying the face again does not replace a
              source that is already there. Pinning is per lane and off by default: pinned, the
              watch cannot repoint that lane; unpinned, the name only seeds the slot and the wearer
              may replace it. Gemini, Weather and Media point at an app's complication provider,
              using a type that provider declares, and the Watch tab names the app answering each
              lane.
            </p>
          </div>
          <div className="connect__body">
            <ol className="steps">
              <li>Long-press the dial, then tap the pencil.</li>
              <li>
                If no pencil opens, that build does not offer the editor on a canvas face: use the
                face picker instead — Settings → Display → Watch face, or the gallery — select
                Keepsake and take its edit entry.
              </li>
              <li>
                If the picker has no edit entry either, apply Keepsake again. The face restarts,
                enumerates its slots, and the phone's Watch tab reports what the wrist now holds.
              </li>
              <li>Tap the slot at the position in the map above.</li>
              <li>
                A pinned lane offers nothing to pick: its name already decided the app, so change
                the lane or unpin it on the phone. An unpinned lane takes any source you like.
              </li>
              <li>
                Weather is two faults, not one. A source the watch denies is a grant: location for
                the weather app, or Keepsake's own complication-data permission. When both are
                already allowed, nothing is bound to the slot yet — pick Weather for it. The state
                in the report above names which of the two you have.
              </li>
            </ol>
            <div className="connect__art">
              <table className="table table--lanes table--bind">
                <caption>What changes a slot's source</caption>
                <thead>
                  <tr>
                    <th scope="col">slot state</th>
                    <th scope="col">when</th>
                    <th scope="col">a re-push</th>
                    <th scope="col">applying the face</th>
                    <th scope="col">a wrist tap</th>
                  </tr>
                </thead>
                <tbody>
                  <tr>
                    <th scope="row">empty</th>
                    <td>nothing chosen for the position yet</td>
                    <td>stays empty</td>
                    <td>seeds the name's provider</td>
                    <td>sets any source you pick</td>
                  </tr>
                  <tr>
                    <th scope="row">bound, unpinned</th>
                    <td>the default, and any pick made on the wrist</td>
                    <td>keeps its source</td>
                    <td>keeps its source</td>
                    <td>replaces the source</td>
                  </tr>
                  <tr>
                    <th scope="row">pinned</th>
                    <td>set on the phone, per lane</td>
                    <td>keeps its source</td>
                    <td>re-asserts the named provider</td>
                    <td>offers nothing to pick</td>
                  </tr>
                </tbody>
              </table>
              <p className="footnote">
                A face saved before the positional slot ids landed shows blank lanes until it is
                applied again from the watch's picker, and the Watch tab says so. A lane answering
                with a different app than its name asks for is a fault when you pinned it and your
                own pick when you changed it on the wrist; a pinned lane with nothing answering gets
                its own line.
              </p>
            </div>
          </div>
        </section>

        <section className="section agents" id="agents">
          <div className="section__head">
            <p className="eyebrow">diagnostics</p>
            <h2>A debugging surface, not a bug form</h2>
            <p className="section__lede">
              A report from this page can go to an assistant with the evidence attached: the four
              exports, the adb commands that produce each frame and lane state, and a report bundle
              in the schema's shape. The files below are local copies — paste or attach them, and
              nothing is uploaded from here.
            </p>
          </div>
          <AgentSurface />
        </section>
      </main>

      <footer className="footer">
        <span className="mono">keepsake, demo build {apk.built}</span>
        <span className="mono">
          numbers from one saved face ("Image"), 384 × 384 px, six lanes, Enhance on
        </span>
      </footer>
    </>
  );
}
