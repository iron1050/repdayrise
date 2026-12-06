import type { Habit } from "./logic";

/** The habit palette, in the phone's order: colours are stored by index. */
export const HABIT_COLORS = [
  "#FF6B6B", "#FF8C42", "#FFB020", "#F2D14B", "#4CC28E", "#2BB5B8",
  "#4FA3E3", "#5B7CFA", "#7C6CF0", "#A86EF5", "#F06AA8", "#E8536F",
];

/** A custom colour is stored as its opaque ARGB int, which is always negative. */
export function habitColor(index: number): string {
  if (index < 0) return `#${((index >>> 0) & 0xffffff).toString(16).padStart(6, "0")}`;
  return HABIT_COLORS[index % HABIT_COLORS.length];
}

/** Dark ink on bright colours (yellow, pastels), white otherwise. */
export function onColor(hex: string): string {
  const n = parseInt(hex.slice(1), 16);
  const [r, g, b] = [(n >> 16) & 255, (n >> 8) & 255, n & 255].map((c) => {
    const s = c / 255;
    return s <= 0.03928 ? s / 12.92 : ((s + 0.055) / 1.055) ** 2.4;
  });
  return 0.2126 * r + 0.7152 * g + 0.0722 * b > 0.62 ? "#1A1B2E" : "#FFFFFF";
}

/** The phone's icon keys, as Material Symbols Rounded names (the same glyphs Android draws). */
export const HABIT_ICONS: Record<string, string> = {
  sun: "wb_sunny", sunrise: "wb_twilight", moon: "nights_stay", star: "star", heart: "favorite", bolt: "bolt",
  flame: "local_fire_department", check: "check_circle", target: "track_changes", trophy: "emoji_events", flag: "flag",
  smile: "mood", water: "water_drop", coffee: "local_cafe", food: "restaurant", cook: "soup_kitchen", apple: "local_dining",
  nosugar: "no_food", nodrink: "no_drinks", nosmoke: "smoke_free", pill: "medication", vitamin: "vaccines",
  run: "directions_run", walk: "directions_walk", bike: "directions_bike", hike: "hiking", swim: "pool",
  gym: "fitness_center", yoga: "self_improvement", stretch: "accessibility_new", soccer: "sports_soccer",
  basketball: "sports_basketball", tennis: "sports_tennis", heartbeat: "monitor_heart", scale: "scale", sleep: "bedtime",
  bed: "hotel", shower: "shower", bath: "bathtub", skin: "face", spa: "spa", leaf: "eco", plant: "yard", pet: "pets",
  book: "menu_book", study: "auto_stories", journal: "edit_note", write: "edit", draw: "draw", brush: "brush",
  palette: "palette", music: "music_note", piano: "piano", headphones: "headphones", podcast: "podcasts",
  camera: "photo_camera", language: "translate", brain: "psychology", idea: "lightbulb", code: "code", work: "work",
  school: "school", news: "newspaper", mail: "mail", inbox: "inbox", call: "call", family: "family_restroom",
  kind: "volunteer_activism", nophone: "mobile_off", game: "sports_esports", money: "savings",
  wallet: "account_balance_wallet", shop: "shopping_bag", clean: "cleaning_services", laundry: "local_laundry_service",
  kitchen: "kitchen", timer: "timer", cake: "cake", party: "celebration",
};

export const iconGlyph = (key: string) => HABIT_ICONS[key] ?? "wb_sunny";

// ---- Labels, as the phone writes them ----

export function singularUnit(unit: string): string {
  if (unit.endsWith("sses")) return unit.slice(0, -2);
  if (unit.endsWith("ss")) return unit;
  if (unit.endsWith("s")) return unit.slice(0, -1);
  return unit;
}

export function formatValue(v: number): string {
  return Number.isInteger(v) ? String(v) : v.toFixed(1);
}

export function amountLabel(value: number, unit: string): string {
  return `${formatValue(value)} ${value === 1 ? singularUnit(unit) : unit}`.trim();
}

export function countLabel(n: number, plural: string): string {
  return `${n} ${n === 1 ? singularUnit(plural) : plural}`;
}

export function formatDuration(minutes: number): string {
  const total = Math.floor(minutes);
  const h = Math.floor(total / 60);
  const m = total % 60;
  if (h && m) return `${h}h ${m}m`;
  return h ? `${h}h` : `${m}m`;
}

export function goalLabel(h: Habit): string {
  if (h.type === "CHECK") return "Complete";
  if (h.type === "TIMER") return formatDuration(h.goal);
  return amountLabel(h.goal, h.unit || "times");
}

export function progressLabel(h: Habit, value: number): string {
  if (h.type === "TIMER") return `${formatDuration(value)} of ${formatDuration(h.goal)}`;
  return `${formatValue(value)} / ${amountLabel(h.goal, h.unit || "times")}`;
}

const DAY_NAMES = ["Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"];

export function scheduleLabel(h: Habit): string {
  if (h.scheduleType === "WEEKLY") return `${h.timesPerPeriod}× a week`;
  if (h.scheduleType === "MONTHLY") return `${h.timesPerPeriod}× a month`;
  const mask = h.daysMask & 0b1111111;
  if (mask === 0b1111111) return "Every day";
  if (mask === 0b0011111) return "Weekdays";
  if (mask === 0b1100000) return "Weekends";
  return DAY_NAMES.filter((_, i) => (mask >> i) & 1).join(" ");
}

// ---- The sky, from deep night (0) to full daylight (1), as in Sky.kt ----

interface SkyStop { top: string; mid: string; horizon: string; hillBack: string; hillFront: string; sun: string }

const SKY: Array<[number, SkyStop]> = [
  [0, { top: "#05060F", mid: "#0F1633", horizon: "#1B2450", hillBack: "#0E1230", hillFront: "#06081A", sun: "#FF7A3D" }],
  [0.25, { top: "#12173A", mid: "#3A2F6B", horizon: "#B14E63", hillBack: "#241F4E", hillFront: "#0E1130", sun: "#FF8A3D" }],
  [0.5, { top: "#223066", mid: "#C2587A", horizon: "#F79B5E", hillBack: "#3A2C5C", hillFront: "#1C1740", sun: "#FFA24A" }],
  [0.75, { top: "#3F7BC4", mid: "#F2A566", horizon: "#FFD08A", hillBack: "#4B4C7A", hillFront: "#2B2A55", sun: "#FFC55C" }],
  [1, { top: "#3B8FE0", mid: "#8CC7F5", horizon: "#E2F1FF", hillBack: "#6C8FBF", hillFront: "#4A6CA0", sun: "#FFE27A" }],
];

function mix(a: string, b: string, t: number): string {
  const pa = parseInt(a.slice(1), 16);
  const pb = parseInt(b.slice(1), 16);
  const ch = (shift: number) => Math.round(((pa >> shift) & 255) + (((pb >> shift) & 255) - ((pa >> shift) & 255)) * t);
  return `#${((ch(16) << 16) | (ch(8) << 8) | ch(0)).toString(16).padStart(6, "0")}`;
}

export function skyAt(progress: number): SkyStop {
  const p = Math.min(1, Math.max(0, progress));
  for (let i = 0; i < SKY.length - 1; i++) {
    const [p0, s0] = SKY[i];
    const [p1, s1] = SKY[i + 1];
    if (p <= p1) {
      const t = (p - p0) / (p1 - p0);
      const out = {} as SkyStop;
      for (const k of Object.keys(s0) as Array<keyof SkyStop>) out[k] = mix(s0[k], s1[k], t);
      return out;
    }
  }
  return SKY[SKY.length - 1][1];
}
