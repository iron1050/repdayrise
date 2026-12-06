import { useMemo, type CSSProperties } from "react";
import { HabitBadge, Icon, PageHeader } from "../components/ui";
import { HabitLogic, toDate, type EntryMap, type Habit } from "../logic";
import { countLabel, habitColor, scheduleLabel } from "../look";
import { useWeekStart } from "../prefs";
import { openHabit, useToday } from "../router";
import { useStore } from "../store";

const SHORT_DATE = new Intl.DateTimeFormat(undefined, { weekday: "short", month: "short", day: "numeric", year: "numeric", timeZone: "UTC" });
const MONTH_SHORT = new Intl.DateTimeFormat(undefined, { month: "short", timeZone: "UTC" });
const DOW = new Intl.DateTimeFormat(undefined, { weekday: "short", timeZone: "UTC" });

/** Night to full sun: the colour a day gets for how much of it was done. */
const RAMP = ["#3A2F6B", "#B14E63", "#F79B5E", "#FFD08A"];

function sunriseColor(p: number): string {
  const x = Math.min(1, Math.max(0, p)) * (RAMP.length - 1);
  const i = Math.min(RAMP.length - 2, Math.floor(x));
  const t = x - i;
  const a = parseInt(RAMP[i].slice(1), 16);
  const b = parseInt(RAMP[i + 1].slice(1), 16);
  const ch = (s: number) => Math.round(((a >> s) & 255) + (((b >> s) & 255) - ((a >> s) & 255)) * t);
  return `rgb(${ch(16)},${ch(8)},${ch(0)})`;
}

interface DayInfo { day: number; progress: number; done: number; due: number }

export function Progress() {
  const s = useStore();
  const weekStart = useWeekStart();
  const logic = useMemo(() => new HabitLogic(weekStart), [weekStart]);
  const today = useToday();

  const weeks = 53;
  const first = logic.weekStartOf(today) - (weeks - 1) * 7;
  const days: DayInfo[] = useMemo(() => {
    const out: DayInfo[] = [];
    for (let d = first; d <= today; d++) {
      const [done, due] = logic.dayCounts(s.habits, s.entries, d);
      out.push({ day: d, progress: logic.dayProgress(s.habits, s.entries, d), done, due });
    }
    return out;
  }, [first, today, logic, s.habits, s.entries]);

  const yearDays = days.filter((d) => d.day > today - 365);
  const perfect = yearDays.filter((d) => d.due > 0 && d.done === d.due).length;
  const checkIns = yearDays.reduce((n, d) => n + d.done, 0);
  let perfectRun = 0;
  for (let i = days.length - 1; i >= 0; i--) {
    const d = days[i];
    if (d.due === 0) continue;
    if (d.done === d.due) perfectRun++;
    else if (d.day !== today) break;
  }
  const month = days.slice(-30).filter((d) => d.due > 0);
  const avg = month.length ? month.reduce((n, d) => n + d.progress, 0) / month.length : 0;

  const habits = s.habits.filter((h) => !h.archived);

  return (
    <div className="progress">
      <PageHeader title="Progress" sub="Every day of the past year, from night to full sun." />

      <section className="tiles">
        <Tile icon="wb_sunny" value={String(perfect)} label="Perfect days this year" />
        <Tile icon="local_fire_department" value={countLabel(perfectRun, "days")} label="Perfect streak" />
        <Tile icon="check_circle" value={checkIns.toLocaleString()} label="Check-ins this year" />
        <Tile icon="percent" value={`${Math.round(avg * 100)}%`} label="Average, last 30 days" />
      </section>

      <section className="card year">
        <div className="year-scroll">
          <div className="year-grid" style={{ "--weeks": weeks } as CSSProperties}>
            <span className="year-corner" />
            {Array.from({ length: weeks }, (_, w) => {
              const start = first + w * 7;
              const d = toDate(start);
              const prev = toDate(start - 7);
              const label = w === 0 || d.getUTCMonth() !== prev.getUTCMonth() ? MONTH_SHORT.format(d) : "";
              return <span key={`m${w}`} className="year-month">{label}</span>;
            })}
            {Array.from({ length: 7 }, (_, row) => (
              <YearRow key={row} row={row} first={first} weeks={weeks} days={days} today={today} />
            ))}
          </div>
        </div>
        <div className="year-legend">
          <span>Night</span>
          {[0, 0.25, 0.5, 0.75, 1].map((p) => (
            <span key={p} className={`year-cell ${p === 0 ? "zero" : ""}`} style={p ? { background: sunriseColor(p) } : undefined} />
          ))}
          <span>Full sun</span>
        </div>
      </section>

      <h2 className="section-title">Habits</h2>
      {habits.length === 0 ? (
        <p className="muted">No habits yet.</p>
      ) : (
        <section className="habit-cards">
          {habits.map((h) => <HabitCard key={h.uid} h={h} logic={logic} entries={s.entries} today={today} />)}
        </section>
      )}
    </div>
  );
}

function YearRow({ row, first, weeks, days, today }: { row: number; first: number; weeks: number; days: DayInfo[]; today: number }) {
  return (
    <>
      <span className="year-dow">{row % 2 === 0 ? DOW.format(toDate(first + row)) : ""}</span>
      {Array.from({ length: weeks }, (_, w) => {
        const day = first + w * 7 + row;
        if (day > today) return <span key={w} className="year-cell future" />;
        const info = days[day - first];
        const title = `${SHORT_DATE.format(toDate(day))} · ${info.due ? `${info.done} of ${info.due} done` : "Nothing due"}`;
        return (
          <span
            key={w}
            className={`year-cell ${info.progress === 0 ? "zero" : ""} ${info.due > 0 && info.done === info.due ? "perfect" : ""} ${day === today ? "is-today" : ""}`}
            style={info.progress > 0 ? { background: sunriseColor(info.progress) } : undefined}
            title={title}
          />
        );
      })}
    </>
  );
}

function Tile({ icon, value, label }: { icon: string; value: string; label: string }) {
  return (
    <div className="tile">
      <Icon name={icon} fill className="tile-icon" />
      <span className="tile-value">{value}</span>
      <span className="tile-label">{label}</span>
    </div>
  );
}

function HabitCard({ h, logic, entries, today }: { h: Habit; logic: HabitLogic; entries: EntryMap; today: number }) {
  const stats = logic.stats(h, entries, today);
  const weeks = 18;
  const first = logic.weekStartOf(today) - (weeks - 1) * 7;
  const scheduled = Array.from({ length: 30 }, (_, i) => today - i).filter((d) => d >= h.startDate && logic.isScheduledDay(h, d));
  const rate = scheduled.length ? scheduled.filter((d) => logic.isCompleted(h, entries, d)).length / scheduled.length : 0;
  return (
    <button className="habit-card" onClick={() => openHabit(h.uid)} style={{ "--c": habitColor(h.colorIndex) } as CSSProperties}>
      <div className="habit-card-head">
        <HabitBadge h={h} size={40} />
        <span className="habit-text">
          <span className="habit-name">{h.name}</span>
          <span className="habit-sub">{scheduleLabel(h)}</span>
        </span>
      </div>
      <div className="mini-grid" style={{ "--weeks": weeks } as CSSProperties} aria-hidden="true">
        {Array.from({ length: 7 * weeks }, (_, i) => {
          // Filled column by column: week i / 7, weekday i % 7.
          const day = first + Math.floor(i / 7) * 7 + (i % 7);
          if (day > today || day < h.startDate) return <span key={i} className="mini-cell empty" />;
          const f = logic.fraction(h, logic.value(entries, h, day));
          return <span key={i} className="mini-cell" style={{ "--f": f } as CSSProperties} />;
        })}
      </div>
      <div className="habit-card-stats">
        <span><b>{countLabel(stats.current, stats.unit)}</b> streak</span>
        <span><b>{countLabel(stats.best, stats.unit)}</b> best</span>
        <span><b>{Math.round(rate * 100)}%</b> last 30 days</span>
      </div>
    </button>
  );
}
