import { useEffect, useState } from "react";
import { todayEpochDay } from "./logic";

/** Hash routes (#/habit/<uid>, #/new, …) so every path is the one index.html. */
export function useRoute(): string[] {
  const [hash, setHash] = useState(location.hash);
  useEffect(() => {
    const onChange = () => {
      setHash(location.hash);
      window.scrollTo(0, 0);
    };
    window.addEventListener("hashchange", onChange);
    return () => window.removeEventListener("hashchange", onChange);
  }, []);
  return hash.replace(/^#\/?/, "").split("/").filter(Boolean);
}

export function go(path: string) {
  location.hash = path;
}

/** Today's epoch day, updated when the date changes. */
export function useToday(): number {
  const [today, setToday] = useState(todayEpochDay);
  useEffect(() => {
    const id = window.setInterval(() => setToday(todayEpochDay()), 30_000);
    return () => window.clearInterval(id);
  }, []);
  return today;
}
