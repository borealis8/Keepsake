/** Everything on this page that claims a number comes from here. */

export const apk = {
  file: "keepsake-1.0.0.apk",
  bytes: 2_364_345,
  sha256: "82d3208e4fe39afbbebfb77fe28610b0d7927084bafd00bdeef089b5ff08f349",
  built: "2026-12-22",
};

/** The watch side: the phone app pushes the face, this draws it. */
export const wearApk = {
  file: "keepsake-wear-1.0.0.apk",
  bytes: 1_882_587,
  sha256: "fa3c2ef2c0eb62dad47b2169edde966e4038d71be8bb93dbfce4731364bec640",
  built: "2026-12-22",
};

export type Measurement = {
  id: string;
  treatment: string;
  assetBytes: number;
  identical: number;
  mean: number;
  over16: number;
  residual: number;
  nearEdge: number;
  signed: number;
};

/** One saved face ("Image"), 384 px dial, six lanes, Enhance on. */
export const measurements: Measurement[] = [
  {
    id: "full",
    treatment: "Full",
    assetBytes: 52_546,
    identical: 0.7,
    mean: 34.7,
    over16: 89.1,
    residual: 23.4,
    nearEdge: 66,
    signed: 3.99,
  },
  {
    id: "mono",
    treatment: "Mono",
    assetBytes: 39_368,
    identical: 2.7,
    mean: 25.5,
    over16: 67.4,
    residual: 12.0,
    nearEdge: 46,
    signed: -1.04,
  },
];

/** OLED blacks, measured on the pre-posterise frame rather than inferred. */
export const oled = {
  crush: 12,
  changedChannels: 15.14,
  bands: [
    { range: "43–54", from: 85, to: 0, channels: 25_206, share: 5.7 },
    { range: "128–139", from: 170, to: 85, channels: 18_091, share: 4.09 },
    { range: "213–224", from: 255, to: 170, channels: 23_665, share: 5.35 },
  ],
  assetBytes: 45_606,
};

export const frames = [
  {
    file: "push-frame.webp",
    label: "pushed asset",
    note: "The exact bytes the data layer receives. Four levels per channel, 52,546 B.",
    when: "the asset's size, or what the wrist decodes — it cannot show what the watch draws around it.",
    image: "/media/push-full.webp",
    kind: "pushed" as const,
  },
  {
    file: "push-frame.png",
    label: "pushed, before encoding",
    note: "The flattened bitmap the encoder was handed, so a compression artefact is not mistaken for a pipeline step.",
    when: "telling a WebP artefact from a pipeline step; it says nothing about a lane.",
    image: "/media/push-full.webp",
    kind: "pushed" as const,
  },
  {
    file: "push-frame-before-posterise.png",
    label: "pushed, before posterising",
    note: "The push's own 384 px decode, crop and matrix with the posteriser skipped. The 43–54 band only exists here.",
    when: "the OLED crush, or a band edge you suspect; it is not what the watch received.",
    image: "/media/pre-posterise.webp",
    kind: "before" as const,
  },
  {
    file: "preview-frame.png",
    label: "phone preview",
    note: "The screen's pipeline at the dial's size, from the 900 px decode. Continuous tone, no encoding.",
    when: "colour, crop or vibrancy looks off beside the push; it says nothing about a lane.",
    image: "/media/dial-full.webp",
    kind: "preview" as const,
  },
];

export type LaneState = "live" | "no-data" | "needs-source" | "needs-permission";

export type Lane = {
  slot: string;
  name: string;
  value: string;
  state: LaneState;
  advice?: string;
};

/**
 * The lane order on the restored face: Steps, Gemini, Media controls, Weather,
 * Battery, Sunrise, with what the wrist reported for each state.
 */
export const lanes: Lane[] = [
  { slot: "L1", name: "Steps", value: "6,412", state: "live" },
  { slot: "L2", name: "Gemini", value: "n/a", state: "needs-source", advice: "Nothing picked on the wrist yet" },
  { slot: "L3", name: "Media", value: "n/a", state: "no-data", advice: "Nothing is playing" },
  {
    slot: "L4",
    name: "Weather",
    value: "n/a",
    state: "needs-permission",
    advice: "The watch denies a grant; if both are allowed, the slot has no source",
  },
  { slot: "L5", name: "Battery", value: "82%", state: "live" },
  { slot: "L6", name: "Sunrise", value: "7:42", state: "live" },
];

/**
 * Where each lane sits on the dial, as fractions of its width and height — the
 * same rectangles the watch builds its slots from. Numbers are the slot index;
 * a lane's name follows the position, so this is what a wearer taps.
 */
export type LanePlace = {
  slot: string;
  name: string;
  where: string;
  idle: string;
  feeds: string;
  x: number;
  y: number;
};

export const dialMap: LanePlace[] = [
  {
    slot: "L1",
    name: "Steps",
    where: "top centre",
    idle: "always answers — the system has a count",
    feeds: "the system's step count",
    x: 50,
    y: 15.5,
  },
  {
    slot: "L2",
    name: "Gemini",
    where: "upper left of the date",
    idle: "a ringed cross until a source is picked",
    feeds: "the assistant app, unless repointed",
    x: 25,
    y: 37.75,
  },
  {
    slot: "L3",
    name: "Media",
    where: "upper right of the date",
    idle: "a dot when nothing is playing",
    feeds: "the media session, unless repointed",
    x: 75,
    y: 37.75,
  },
  {
    slot: "L4",
    name: "Weather",
    where: "lower left",
    idle: "blank; no fallback value",
    feeds: "the weather app, unless repointed",
    x: 34,
    y: 75.5,
  },
  {
    slot: "L5",
    name: "Battery",
    where: "lower right",
    idle: "always answers — the watch's own charge",
    feeds: "the watch's own charge",
    x: 66,
    y: 75.5,
  },
  {
    slot: "L6",
    name: "Sunrise",
    where: "bottom left",
    idle: "always answers — the system's sun times",
    feeds: "the system's sun times (never pinned)",
    x: 35.5,
    y: 87.5,
  },
];

export const laneStateCopy: Record<LaneState, string> = {
  live: "the provider answered",
  "no-data": "bound, but the source has nothing to say yet",
  "needs-source": "nobody has chosen a source for the slot on the wrist",
  "needs-permission": "the slot has a source and the watch denies it a grant",
};
