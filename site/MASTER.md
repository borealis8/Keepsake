# MASTER — Keepsake site

Condensed paint run. Theses below are assumptions taken from the brief and the
product, not validated by a human turn; they are recorded so a later change can
be measured against them.

## Visual thesis

An OLED night dial: a near-black ground (`#07080a`), one amber (`#f0a03c`) that
marks the hands and every action, warm paper text (`#ece8e1`) for everything
read; hairline rules instead of boxes, because a watch spec sheet is ruled, not
shadowed.

- **Colour** — ground `--ink`, panel `--ink-2`, surface `--surface`; amber is the
  single action/attention mark; green `--green` marks a live lane, `--warn` a
  lane waiting on a permission or a source, `--idle` a bound lane with nothing to
  say. One hue per meaning, no decorative colour.
- **Type** — display: Instrument Serif, because a photo print and a dial both
  read as press work rather than software; measurements, labels and the whole
  agent surface: IBM Plex Mono, so numbers never look decorative; body:
  the system sans, which keeps the page readable on a phone.
- **Spacing** — 8 px base, `--gutter` clamp(20px, 5vw, 72px), sections at
  clamp(56px, 8vw, 112px); reading measure 56ch for prose, tables full width.
- **Component style** — flat, 1 px `--line` borders, radii 8–14 px, no shadow
  except the dial's own glow.
- **First screen** — the dial at 430 px showing the real exported preview frame,
  live hands and the six lane readouts, beside a spec rail of the measured
  numbers (52,546 B, mean Δ 34.70, 0.7% identical, 23.4% residual).

Allowed patterns: mono labels, hairline rules, grain overlay, a live clock, a
circular dial with hands, real exported bitmaps standing in for screenshots.

## Interaction thesis

Motion is the watch acknowledging the wrist: 160–260 ms ease-outs on hover and
state change, one 900 ms sweep of the hands on load, nothing that loops.

- **Timing** — `--fast` 160 ms, `--med` 260 ms, hand sweep 900 ms.
- **Hover** — border warms to amber, 1 px lift on cards and buttons; no scale.
- **Scroll** — no reveals, no parallax; the OLED pair sticks while its section
  scrolls.
- **Forbidden** — scroll hijacking, marquee, glow pulses, animated gradients,
  motion on the tables.
- **The one motion** — the hands sweep from 12 to now on arrival; before it runs
  the dial still reads, and with `prefers-reduced-motion` the hands are simply at
  the time.

## Token source

`src/styles.css` `:root` is the only source of colour, type, spacing, easing and
duration. No component hard-codes a hex or a duration outside it (the dial's
black is `#000` on purpose: it stands for an off OLED pixel).
