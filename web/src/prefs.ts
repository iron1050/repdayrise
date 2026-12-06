import { useSyncExternalStore } from "react";

/** Settings that belong to this browser only. */

const WEEK_START_KEY = "dayrise.weekStart";
const listeners = new Set<() => void>();

function readWeekStart(): 1 | 7 {
  try {
    return localStorage.getItem(WEEK_START_KEY) === "7" ? 7 : 1;
  } catch {
    return 1;
  }
}

let weekStart = readWeekStart();

export function setWeekStart(value: 1 | 7) {
  weekStart = value;
  try {
    localStorage.setItem(WEEK_START_KEY, String(value));
  } catch {
    // Storage blocked: the choice lasts until the tab closes.
  }
  listeners.forEach((l) => l());
}

export function useWeekStart(): 1 | 7 {
  return useSyncExternalStore(
    (l) => {
      listeners.add(l);
      return () => listeners.delete(l);
    },
    () => weekStart,
  );
}
