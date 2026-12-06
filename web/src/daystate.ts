import { useSyncExternalStore } from "react";

/** The day Today shows, shared with the sidebar and the habit panel. null means "today", so it follows midnight. */

let picked: number | null = null;
const listeners = new Set<() => void>();

export function pickDay(day: number | null) {
  picked = day;
  listeners.forEach((l) => l());
}

export function usePickedDay(today: number): number {
  const p = useSyncExternalStore(
    (l) => {
      listeners.add(l);
      return () => listeners.delete(l);
    },
    () => picked,
  );
  return p === null ? today : Math.min(p, today);
}

/** True when a key press is meant for a field or an open dialog rather than a page shortcut. */
export function isTyping(e: KeyboardEvent): boolean {
  const t = e.target as HTMLElement | null;
  if (e.metaKey || e.ctrlKey || e.altKey) return true;
  if (document.querySelector("dialog[open]")) return true;
  return !!t && (t.isContentEditable || ["INPUT", "TEXTAREA", "SELECT"].includes(t.tagName));
}
