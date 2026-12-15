import { dialMap } from "../data";

/**
 * The lanes as places on the dial, from the bounds the watch builds its slots
 * from, so a row in the report can be matched to something the wearer can tap.
 * The markers are numbered by slot; the key names each one and what it shows
 * when it has no value.
 */
export function DialMap() {
  return (
    <figure className="map">
      <div className="map__dial" role="img" aria-label="Dial map with six numbered lane positions, L1 to L6">
        <span className="map__date mono">FRI 04</span>
        {dialMap.map((lane) => (
          <span
            key={lane.slot}
            className="map__mark"
            style={{ left: `${lane.x}%`, top: `${lane.y}%` }}
            aria-hidden
          >
            {lane.slot}
          </span>
        ))}
      </div>
      <figcaption>
        <ol className="map__key">
          {dialMap.map((lane) => (
            <li key={lane.slot}>
              <span className="map__slot mono">{lane.slot}</span>
              <span className="map__body">
                <span className="map__name">
                  {lane.name} <span className="map__where">· {lane.where}</span>
                </span>
                <span className="map__idle">{lane.idle}</span>
                <span className="map__feeds">from {lane.feeds}</span>
              </span>
            </li>
          ))}
        </ol>
      </figcaption>
    </figure>
  );
}
