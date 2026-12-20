/**
 * Habit rules, ported from the Android app's HabitLogic.kt so streaks and progress match on every device.
 * Days are epoch days (days since 1970-01-01, local time), the same numbers the phone stores.
 */

export type HabitType = "CHECK" | "COUNT" | "TIMER";
export type ScheduleType = "DAILY" | "WEEKLY" | "MONTHLY";

/** A habit as synced (HabitRecord on Android), plus its sync id. */
export interface Habit {
  uid: string;
  name: string;
  icon: string;
  colorIndex: number;
  type: HabitType;
  goal: number;
  unit: string;
  scheduleType: ScheduleType;
  /** Bit 0 = Monday … bit 6 = Sunday. */
  daysMask: number;
  timesPerPeriod: number;
  groupUid: string | null;
  startDate: number;
  createdAt: number;
  archived: boolean;
  archivedAt: number | null;
  sortOrder: number;
  healthSource: string;
  note: string;
  /** Sleep habits only: wake-up time in minutes after midnight. Set on the phone; kept as-is when edited here. */
  wakeMinutes?: number | null;
}

export interface Group {
  uid: string;
  name: string;
  sortOrder: number;
  collapsed: boolean;
}

/** habitUid -> epochDay -> value */
export type EntryMap = Map<string, Map<number, number>>;

export const ALL_DAYS = 0b1111111;
export const WEEKDAYS = 0b0011111;
export const WEEKEND = 0b1100000;

export function todayEpochDay(now = new Date()): number {
  return Math.floor((now.getTime() - now.getTimezoneOffset() * 60_000) / 86_400_000);
}

/** 1 = Monday … 7 = Sunday, like java.time.DayOfWeek. 1970-01-01 was a Thursday. */
export function dayOfWeek(day: number): number {
  return ((((day + 3) % 7) + 7) % 7) + 1;
}

/** The local calendar date of an epoch day. Built in UTC so time zones can't shift it. */
export function toDate(day: number): Date {
  return new Date(day * 86_400_000);
}

export function fromParts(year: number, month0: number, date: number): number {
  return Math.floor(Date.UTC(year, month0, date) / 86_400_000);
}

export function monthStart(day: number): number {
  const d = toDate(day);
  return fromParts(d.getUTCFullYear(), d.getUTCMonth(), 1);
}

export function monthEnd(day: number): number {
  const d = toDate(day);
  return fromParts(d.getUTCFullYear(), d.getUTCMonth() + 1, 0);
}

export function addMonths(day: number, months: number): number {
  const d = toDate(day);
  return fromParts(d.getUTCFullYear(), d.getUTCMonth() + months, 1);
}

export function daysMaskContains(mask: number, dow: number): boolean {
  return ((mask >> (dow - 1)) & 1) === 1;
}

/** A lifting habit counts a day as soon as there is one session; its weekly target lives in timesPerPeriod. */
export function effectiveGoal(h: Habit): number {
  if (h.type === "CHECK" || h.healthSource === "LIFTING") return 1;
  return Math.max(h.goal, 0.0001);
}

export class HabitLogic {
  /** 1 = weeks start on Monday, 7 = on Sunday. */
  constructor(private readonly weekStart: 1 | 7 = 1) {}

  value(entries: EntryMap, h: Habit, day: number): number {
    return entries.get(h.uid)?.get(day) ?? 0;
  }

  fraction(h: Habit, value: number): number {
    return Math.min(1, Math.max(0, value / effectiveGoal(h)));
  }

  isCompletedValue(h: Habit, value: number): boolean {
    return value + 1e-9 >= effectiveGoal(h);
  }

  isCompleted(h: Habit, entries: EntryMap, day: number): boolean {
    return this.isCompletedValue(h, this.value(entries, h, day));
  }

  /** Daily habits: whether the weekday is in the schedule. Weekly and monthly habits can be done any day. */
  isScheduledDay(h: Habit, day: number): boolean {
    if (day < h.startDate) return false;
    return h.scheduleType === "DAILY" ? daysMaskContains(h.daysMask, dayOfWeek(day)) : true;
  }

  weekStartOf(day: number): number {
    const back = (dayOfWeek(day) - this.weekStart + 7) % 7;
    return day - back;
  }

  periodRange(h: Habit, day: number): [number, number] {
    if (h.scheduleType === "WEEKLY") {
      const s = this.weekStartOf(day);
      return [s, s + 6];
    }
    if (h.scheduleType === "MONTHLY") return [monthStart(day), monthEnd(day)];
    return [day, day];
  }

  completedCountInPeriod(h: Habit, entries: EntryMap, day: number): number {
    const [start, end] = this.periodRange(h, day);
    let count = 0;
    for (let d = start; d <= end; d++) if (this.isCompleted(h, entries, d)) count++;
    return count;
  }

  /** Daily habits are due on their weekdays; weekly and monthly ones until the period's target is met, or if done that day. */
  isDue(h: Habit, entries: EntryMap, day: number): boolean {
    if (day < h.startDate) return false;
    if (h.scheduleType === "DAILY") return daysMaskContains(h.daysMask, dayOfWeek(day));
    if (this.isCompleted(h, entries, day)) return true;
    return this.completedCountInPeriod(h, entries, day) < h.timesPerPeriod;
  }

  /** Per-day progress in [0,1] that raises the sun. */
  dayProgress(habits: Habit[], entries: EntryMap, day: number): number {
    const due = habits.filter((h) => !h.archived && this.isDue(h, entries, day));
    if (!due.length) return 0;
    const total = due.reduce((sum, h) => sum + this.fraction(h, this.value(entries, h, day)), 0);
    return Math.min(1, total / due.length);
  }

  dayCounts(habits: Habit[], entries: EntryMap, day: number): [done: number, due: number] {
    const due = habits.filter((h) => !h.archived && this.isDue(h, entries, day));
    return [due.filter((h) => this.isCompleted(h, entries, day)).length, due.length];
  }

  stats(h: Habit, entries: EntryMap, today: number): Stats {
    let totalDays = 0;
    for (const [day, v] of entries.get(h.uid) ?? []) if (day <= today && this.isCompletedValue(h, v)) totalDays++;
    if (h.scheduleType === "DAILY") return this.dailyStats(h, entries, today, totalDays);
    return this.periodStats(h, entries, today, totalDays, h.scheduleType === "WEEKLY" ? "weeks" : "months");
  }

  private dailyStats(h: Habit, entries: EntryMap, today: number, totalDays: number): Stats {
    // Today counts if done; if not done yet it doesn't break the streak.
    let current = 0;
    for (let d = today; d >= h.startDate && today - d <= 3660; d--) {
      if (!this.isScheduledDay(h, d)) continue;
      if (this.isCompleted(h, entries, d)) current++;
      else if (d !== today) break;
    }
    let best = 0;
    let run = 0;
    for (let d = Math.max(h.startDate, today - 3660); d <= today; d++) {
      if (!this.isScheduledDay(h, d)) continue;
      if (this.isCompleted(h, entries, d)) best = Math.max(best, ++run);
      else if (d !== today) run = 0;
    }
    return { current, best: Math.max(best, current), totalDays, unit: "days" };
  }

  private periodStats(h: Habit, entries: EntryMap, today: number, totalDays: number, unit: "weeks" | "months"): Stats {
    const met: boolean[] = [];
    let anchor = this.periodRange(h, h.startDate)[0];
    const last = this.periodRange(h, today)[0];
    for (let guard = 0; anchor <= last && guard < 2000; guard++) {
      met.push(this.completedCountInPeriod(h, entries, anchor) >= h.timesPerPeriod);
      anchor = h.scheduleType === "WEEKLY" ? anchor + 7 : addMonths(anchor, 1);
    }
    let current = 0;
    for (let i = met.length - 1; i >= 0; i--) {
      if (met[i]) current++;
      else if (i !== met.length - 1) break;
    }
    let best = 0;
    let run = 0;
    met.forEach((m, i) => {
      if (m) best = Math.max(best, ++run);
      else if (i !== met.length - 1) run = 0;
    });
    return { current, best: Math.max(best, current), totalDays, unit };
  }
}

export interface Stats {
  current: number;
  best: number;
  totalDays: number;
  unit: "days" | "weeks" | "months";
}
