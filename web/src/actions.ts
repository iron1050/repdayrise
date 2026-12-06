import { effectiveGoal, type Habit } from "./logic";
import { store } from "./store";

/** Edits, written as sync records in the same shapes the phone uses (see AccountApi.kt). */

function habitData(h: Habit): Record<string, unknown> {
  const { uid: _uid, ...data } = h;
  return data;
}

export function setValue(h: Habit, day: number, value: number) {
  const id = `${h.uid}:${day}`;
  store.write([{ kind: "entry", id, data: value > 0 ? { habitUid: h.uid, date: day, value } : null }]);
}

/** The stored value right now, which may be ahead of what's rendered when taps come quickly. */
function current(h: Habit, day: number): number {
  return store.getSnapshot().entries.get(h.uid)?.get(day) ?? 0;
}

/** A check habit flips between done and not done; a measured one jumps to its goal or back to nothing. */
export function toggle(h: Habit, day: number) {
  const goal = effectiveGoal(h);
  setValue(h, day, current(h, day) + 1e-9 >= goal ? 0 : goal);
}

export function increment(h: Habit, day: number, delta: number) {
  setValue(h, day, Math.max(0, current(h, day) + delta));
}

export function saveHabit(h: Habit) {
  store.write([{ kind: "habit", id: h.uid, data: habitData(h) }]);
}

export function setArchived(h: Habit, archived: boolean) {
  saveHabit({ ...h, archived, archivedAt: archived ? Date.now() : null });
}

/** Other devices drop a deleted habit's entries and reminders along with it. */
export function deleteHabit(h: Habit) {
  store.write([{ kind: "habit", id: h.uid, data: null }]);
}
