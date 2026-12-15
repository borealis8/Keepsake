import { useEffect, useMemo, useState, type CSSProperties } from "react";
import { lanes, type LaneState } from "../data";

export type Frame = "preview" | "pushed" | "before";
export type Treatment = "full" | "mono";
export type Layout = "bleed" | "window" | "dial";

type Props = {
  treatment: Treatment;
  oled: boolean;
  frame: Frame;
  layout: Layout;
  size?: number;
  showLanes?: boolean;
  className?: string;
};

function imageFor(treatment: Treatment, oled: boolean, frame: Frame): string {
  // The pushed and pre-posterised frames only exist as exports of this one face,
  // in Full and Mono; saying so beats faking a frame with a CSS filter.
  if (frame === "before") return oled ? "/media/pre-posterise.webp" : "/media/pre-posterise-off.webp";
  if (frame === "pushed") {
    if (treatment === "mono") return "/media/push-mono.webp";
    return oled ? "/media/push-oled-on.webp" : "/media/push-full.webp";
  }
  if (treatment === "mono") return "/media/dial-mono.webp";
  return oled ? "/media/dial-oled-on.webp" : "/media/dial-full.webp";
}

const stateMark: Record<LaneState, string> = {
  live: "l-live",
  "no-data": "l-idle",
  "needs-source": "l-warn",
  "needs-permission": "l-warn",
};

export function Dial({
  treatment,
  oled,
  frame,
  layout,
  size = 420,
  showLanes = true,
  className = "",
}: Props) {
  const [now, setNow] = useState(() => new Date());

  useEffect(() => {
    const id = window.setInterval(() => setNow(new Date()), 1000);
    return () => window.clearInterval(id);
  }, []);

  const { hour, minute, second } = useMemo(() => {
    const h = now.getHours() % 12;
    const m = now.getMinutes();
    const s = now.getSeconds();
    return {
      hour: (h + m / 60) * 30,
      minute: (m + s / 60) * 6,
      second: s * 6,
    };
  }, [now]);

  const date = now.toLocaleDateString("en-GB", { weekday: "short", day: "2-digit" }).toUpperCase();
  const sleeve = layout === "bleed" ? "bleed" : layout;

  return (
    <div
      className={`dial dial--${sleeve} ${className}`}
      style={{ "--dial-size": `${size}px` } as CSSProperties}
      role="img"
      aria-label={`Watch dial, ${treatment === "mono" ? "mono" : "full colour"} treatment, ${
        frame === "pushed" ? "pushed bytes" : frame === "before" ? "pushed before posterising" : "phone preview"
      }`}
    >
      <div className="dial__photo">
        <img src={imageFor(treatment, oled, frame)} alt="" draggable={false} />
      </div>
      <div className="dial__scrim" aria-hidden />

      {/* The hands always sit at the real time; the sweep is a CSS animation on
          the whole layer, so a still frame, a paused tab or a reduced-motion
          visitor all see the right time instead of both hands at twelve. */}
      <svg className="dial__hands" viewBox="0 0 100 100" aria-hidden>
        <g>
          <line
            x1="50"
            y1="54"
            x2="50"
            y2="33"
            strokeWidth="2.2"
            strokeLinecap="round"
            className="hand hand--hour"
            style={{ transform: `rotate(${hour}deg)` }}
          />
          <line
            x1="50"
            y1="56"
            x2="50"
            y2="24"
            strokeWidth="1.4"
            strokeLinecap="round"
            className="hand hand--minute"
            style={{ transform: `rotate(${minute}deg)` }}
          />
        </g>
        <circle cx="50" cy="50" r="1.4" className="hand-cap" />
        <circle
          cx="50"
          cy="8"
          r="1.1"
          className="hand-second"
          style={{
            transformOrigin: "50px 50px",
            transform: `rotate(${second}deg)`,
          }}
        />
      </svg>

      <div className="dial__date">{date}</div>

      {showLanes && (
        <div className="dial__lanes">
          {lanes.map((lane) => (
            <div key={lane.slot} className={`lane lane--${lane.slot.toLowerCase()}`}>
              <span className={`lane__dot ${stateMark[lane.state]}`} aria-hidden />
              <span className="lane__value">{lane.value}</span>
              <span className="lane__name">{lane.name}</span>
            </div>
          ))}
        </div>
      )}
    </div>
  );
}
