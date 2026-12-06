import { useEffect, useState } from "react";
import { todayEpochDay } from "./logic";

/**
 * Hash routes, so every address is the one index.html. A route is a page plus optional overlays:
 *   #/                      Today
 *   #/progress              Progress
 *   #/settings              Settings
 *   …/habit/<uid>           a habit open in the side panel
 *   …/new, …/edit/<uid>     the habit editor over the page
 */

export type Page = "today" | "progress" | "settings";

export interface Route {
  page: Page;
  habit?: string;
  editor?: { uid?: string };
}

function parse(hash: string): Route {
  const parts = hash.replace(/^#\/?/, "").split("/").filter(Boolean);
  const route: Route = { page: "today" };
  if (parts[0] === "progress" || parts[0] === "settings") route.page = parts.shift() as Page;
  while (parts.length) {
    const p = parts.shift();
    if (p === "habit" && parts[0]) route.habit = parts.shift();
    else if (p === "edit" && parts[0]) route.editor = { uid: parts.shift() };
    else if (p === "new") route.editor = {};
  }
  return route;
}

function build(r: Route): string {
  let path = r.page === "today" ? "" : `/${r.page}`;
  if (r.habit) path += `/habit/${r.habit}`;
  if (r.editor) path += r.editor.uid ? `/edit/${r.editor.uid}` : "/new";
  return path || "/";
}

let current = parse(location.hash);

export function useRoute(): Route {
  const [route, setRoute] = useState(current);
  useEffect(() => {
    const onChange = () => {
      const next = parse(location.hash);
      if (next.page !== current.page) document.querySelector(".main")?.scrollTo(0, 0);
      current = next;
      setRoute(next);
    };
    window.addEventListener("hashchange", onChange);
    return () => window.removeEventListener("hashchange", onChange);
  }, []);
  return route;
}

function navigate(r: Route) {
  location.hash = build(r);
}

export const goPage = (page: Page) => navigate({ page, habit: page === current.page ? current.habit : undefined });
export const openHabit = (uid: string) => navigate({ page: current.page, habit: uid });
export const closeHabit = () => navigate({ page: current.page });
export const openEditor = (uid?: string) => navigate({ ...current, editor: { uid } });
export const closeEditor = () => navigate({ ...current, editor: undefined });
/** After saving a new habit, show it. */
export const showHabitAfterSave = (uid: string) => navigate({ page: current.page, habit: uid });
export const currentRoute = () => current;

/** Today's epoch day, updated when the date changes. */
export function useToday(): number {
  const [today, setToday] = useState(todayEpochDay);
  useEffect(() => {
    const id = window.setInterval(() => setToday(todayEpochDay()), 30_000);
    return () => window.clearInterval(id);
  }, []);
  return today;
}

/** Whether the viewport is at least [px] wide. */
export function useWide(px: number): boolean {
  const query = `(min-width: ${px}px)`;
  const [wide, setWide] = useState(() => window.matchMedia(query).matches);
  useEffect(() => {
    const mq = window.matchMedia(query);
    const on = () => setWide(mq.matches);
    mq.addEventListener("change", on);
    return () => mq.removeEventListener("change", on);
  }, [query]);
  return wide;
}
