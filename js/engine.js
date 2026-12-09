// Pure run logic: no DOM, no storage, so it can be tested on its own.

export const SEGMENT_LABELS = {
  warmup: "WARM UP",
  run: "RUN",
  walk: "WALK",
  cooldown: "COOL DOWN",
};

const SPOKEN_LABELS = {
  warmup: "Warm up walk",
  run: "Run",
  walk: "Walk",
  cooldown: "Cool down walk",
};

export const WARNING_SECONDS = 10;
export const SWITCH_RUNNER_SECONDS = 120;
export const HR_PEAK_READINGS = 5;
const ZONE_START_RESERVE = [0, 0.4, 0.6, 0.75, 0.9];
const GARMIN_ZONE_START_MAX = [0.5, 0.6, 0.7, 0.8, 0.9];

export const ZONE_INFO = [
  { name: "Recovery", purpose: "Recovery" },
  { name: "Aerobic base", purpose: "Endurance" },
  { name: "Tempo", purpose: "Stamina" },
  { name: "Threshold", purpose: "Threshold" },
  { name: "Max", purpose: "Power" },
];

export const GARMIN_ZONE_INFO = [
  {
    name: "Warm up",
    purpose: "Recovery",
    blurb: "Gets blood flowing to your muscles and helps you recover between the harder parts.",
  },
  {
    name: "Easy",
    purpose: "Endurance",
    blurb: "Builds your aerobic base: more tiny blood vessels and mitochondria in your muscles, and better use of fat for fuel.",
  },
  {
    name: "Aerobic",
    purpose: "Stamina",
    blurb: "Strengthens your heart and lungs so steady running feels easier for longer.",
  },
  {
    name: "Threshold",
    purpose: "Threshold",
    blurb: "Raises the pace you can hold before lactate builds up and forces you to slow down.",
  },
  {
    name: "Maximum",
    purpose: "Power",
    blurb: "Pushes your top-end capacity (VO2 max). Very hard to hold, so short bursts only.",
  },
];

export function totalSeconds(segments) {
  return segments.reduce((sum, segment) => sum + segment.seconds, 0);
}

export function locate(segments, elapsed) {
  let end = 0;
  for (let i = 0; i < segments.length; i++) {
    end += segments[i].seconds;
    if (elapsed < end) {
      return {
        index: i,
        segment: segments[i],
        next: segments[i + 1] ?? null,
        remaining: end - elapsed,
      };
    }
  }
  return null;
}

// Cues whose moment falls in the (from, to] window of elapsed seconds.
// Which run or walk this is, and how many of each come after it.
export function intervalProgress(segments, elapsed) {
  const place = locate(segments, elapsed);
  const index = place?.index ?? segments.length;
  const count = (type, list) => list.filter((segment) => segment.type === type).length;
  const before = segments.slice(0, index);
  const after = segments.slice(index + 1);
  return {
    type: place?.segment.type ?? null,
    runNumber: count("run", before) + 1,
    walkNumber: count("walk", before) + 1,
    runTotal: count("run", segments),
    walkTotal: count("walk", segments),
    runsAfter: count("run", after),
    walksAfter: count("walk", after),
  };
}

export function describeProgress(progress) {
  const now = {
    run: `Run ${progress.runNumber} of ${progress.runTotal}`,
    walk: `Walk ${progress.walkNumber} of ${progress.walkTotal}`,
    warmup: "Warm-up",
    cooldown: "Cool-down",
  }[progress.type] ?? "Finished";
  const plural = (n, word) => `${n} ${word}${n === 1 ? "" : "s"}`;
  const parts = [];
  if (progress.runsAfter) parts.push(plural(progress.runsAfter, "run"));
  if (progress.walksAfter) parts.push(plural(progress.walksAfter, "walk"));
  let ahead = `${parts.join(" and ")} to go`;
  if (!parts.length) ahead = progress.type === "run" ? "Last run" : "All runs done";
  return { now, ahead };
}

export function cuesBetween(segments, from, to) {
  const cues = [];
  let end = 0;
  segments.forEach((segment, i) => {
    end += segment.seconds;
    const next = segments[i + 1] ?? null;
    const warnAt = end - WARNING_SECONDS;
    if (from < warnAt && to >= warnAt) cues.push({ kind: "warning", next });
    if (from < end && to >= end) cues.push({ kind: "change", next });
  });
  return cues;
}

export function nextDay(week, day, lastWeek = 9) {
  if (day < 3) return { week, day: day + 1 };
  if (week < lastWeek) return { week: week + 1, day: 1 };
  return null;
}

// Zones are the five "starts at" bpm values. Returns 1 to 5, 0 below zone 1,
// or null when zones haven't been entered.
export function zoneFor(bpm, zones) {
  if (!zones || bpm == null) return null;
  for (let i = zones.length - 1; i >= 0; i--) {
    if (bpm >= zones[i]) return i + 1;
  }
  return 0;
}

// Heart rate reserve (Karvonen) zones. A measured max HR always beats the
// Tanaka age estimate.
export function calculateZones({ age, maxHr, restingHr }) {
  const max = maxHr || (age ? Math.round(208 - 0.7 * age) : null);
  if (!max || !restingHr || restingHr >= max) return null;
  return ZONE_START_RESERVE.map((share) => Math.round(restingHr + (max - restingHr) * share));
}

// Garmin's default zones, so the app agrees with the watch. The broadcast only
// carries bpm, so the max HR has to be typed in.
export function calculateGarminZones(maxHr) {
  if (!maxHr) return null;
  return GARMIN_ZONE_START_MAX.map((share) => Math.round(maxHr * share));
}

// The highest level held for a run of readings, so one bad reading can't
// count as a new max HR. The watch sends about one reading a second.
export function sustainedPeak(readings, peak) {
  if (readings.length < HR_PEAK_READINGS) return peak;
  return Math.max(peak, Math.min(...readings.slice(-HR_PEAK_READINGS)));
}

export function formatClock(seconds) {
  const whole = Math.max(0, Math.ceil(seconds));
  const m = Math.floor(whole / 60);
  const s = String(whole % 60).padStart(2, "0");
  return `${m}:${s}`;
}

export function spokenDuration(seconds) {
  if (seconds < 60 || seconds === 90) return `${seconds} seconds`;
  const minutes = Math.floor(seconds / 60);
  const unit = minutes === 1 ? "minute" : "minutes";
  return seconds % 60 === 30 ? `${minutes} and a half minutes` : `${minutes} ${unit}`;
}

export function spokenSegment(segment) {
  return `${SPOKEN_LABELS[segment.type]} for ${spokenDuration(segment.seconds)}`;
}

export function shortDuration(seconds) {
  if (seconds < 60) return `${seconds} s`;
  return `${Number((seconds / 60).toFixed(1))} min`;
}

export function describeSession(segments) {
  const runs = segments.filter((segment) => segment.type === "run");
  const running = totalSeconds(runs);
  const count = runs.length === 1 ? "1 run" : `${runs.length} runs`;
  return `${count}, ${shortDuration(running)} running, ${shortDuration(totalSeconds(segments))} total`;
}

// Plain-English run and walk steps, without the warm-up and cool-down.
export function describeIntervals(segments) {
  const steps = segments.filter((segment) => segment.type === "run" || segment.type === "walk");
  const step = (segment) => `${segment.type} ${shortDuration(segment.seconds)}`;
  const repeating = steps.length >= 5 && steps.every((segment, i) => {
    const pair = steps[i % 2];
    return segment.type === pair.type && segment.seconds === pair.seconds;
  });
  const text = repeating
    ? `repeat ${Math.floor(steps.length / 2)} times: ${step(steps[0])}, ${step(steps[1])}, then ${step(steps.at(-1))}`
    : steps.map(step).join(", ");
  return text.charAt(0).toUpperCase() + text.slice(1);
}

// Standard Heart Rate Measurement (0x2A37): bit 0 of the flags byte says
// whether the value is one byte or two.
export function parseHeartRate(dataView) {
  const flags = dataView.getUint8(0);
  return flags & 1 ? dataView.getUint16(1, true) : dataView.getUint8(1);
}
