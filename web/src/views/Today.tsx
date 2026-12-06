import { useMemo, useState, type CSSProperties } from "react";
import { Sky } from "../components/Sky";
import { HabitBadge, HabitControls, Icon, IconButton, Ring } from "../components/ui";
import { HabitLogic, toDate, type EntryMap, type Group, type Habit } from "../logic";
import { habitColor, progressLabel, scheduleLabel } from "../look";
import { useWeekStart } from "../prefs";
import { go, useToday } from "../router";
import { useStore } from "../store";

const LONG_DATE = new Intl.DateTimeFormat(undefined, { weekday: "long", month: "long", day: "numeric", timeZone: "UTC" });
const WEEKDAY_LETTER = new Intl.DateTimeFormat(undefined, { weekday: "narrow", timeZone: "UTC" });

/** The day picked on Today, kept while the person looks at a habit and comes back. */
let pickedDay: number | null = null;

export function Today() {
  const s = useStore();
  const weekStart = useWeekStart();
  const logic = useMemo(() => new HabitLogic(weekStart), [weekStart]);
  const today = useToday();
  const [picked, setPicked] = useState(pickedDay ?? today);
  const day = Math.min(picked, today);
  const pick = (d: number) => {
    pickedDay = d === today ? null : d;
    setPicked(d);
  };

  const active = s.habits.filter((h) => !h.archived && h.startDate <= day);
  const due = active.filter((h) => logic.isDue(h, s.entries, day));
  const notDue = active.filter((h) => !due.includes(h));
  const progress = logic.dayProgress(s.habits, s.entries, day);
  const [done, total] = logic.dayCounts(s.habits, s.entries, day);

  const headline =
    s.habits.length === 0 ? "Let's set your first habit"
      : total === 0 ? "Nothing due. A rest day."
        : done === total ? "All done. Enjoy the light."
          : `${done} of ${total} done`;

  return (
    <main className="page today">
      <section className="hero">
        <Sky progress={progress} className="hero-sky" />
        <div className="hero-top">
          <span className="wordmark small">Dayrise</span>
          <span className="hero-actions">
            <SyncDot syncing={s.syncing} error={s.error} />
            <IconButton icon="settings" label="Settings" onClick={() => go("/settings")} className="on-sky" />
          </span>
        </div>
        <div className="hero-text">
          <p className="hero-date">{day === today ? "Today" : LONG_DATE.format(toDate(day))}</p>
          <h1 className="hero-headline">{headline}</h1>
        </div>
      </section>

      <WeekStrip day={day} today={today} logic={logic} habits={s.habits} entries={s.entries} onPick={pick} />

      {s.habits.length === 0 ? (
        <EmptyState />
      ) : (
        <>
          <HabitSections habits={due} groups={s.groups} day={day} logic={logic} entries={s.entries} />
          {notDue.length > 0 && (
            <details className="later">
              <summary>
                <Icon name="expand_more" className="chev" /> Not due {day === today ? "today" : "this day"} · {notDue.length}
              </summary>
              <div className="list">
                {notDue.map((h) => <HabitRow key={h.uid} h={h} day={day} logic={logic} entries={s.entries} />)}
              </div>
            </details>
          )}
          <button className="add-habit" onClick={() => go("/new")}>
            <Icon name="add" /> New habit
          </button>
        </>
      )}
    </main>
  );
}

function SyncDot({ syncing, error }: { syncing: boolean; error: string | null }) {
  const label = error ? `Not synced: ${error}` : syncing ? "Syncing…" : "Synced";
  return (
    <span className={`sync-dot ${error ? "bad" : syncing ? "busy" : ""}`} title={label} aria-label={label} role="status">
      <Icon name={error ? "cloud_off" : syncing ? "sync" : "cloud_done"} size={18} />
    </span>
  );
}

function WeekStrip({ day, today, logic, habits, entries, onPick }: {
  day: number; today: number; logic: HabitLogic; habits: Habit[]; entries: EntryMap; onPick: (d: number) => void;
}) {
  const start = logic.weekStartOf(day);
  const days = Array.from({ length: 7 }, (_, i) => start + i);
  return (
    <nav className="week" aria-label="Pick a day">
      <button className="icon-btn" onClick={() => onPick(day - 7)} aria-label="Previous week">
        <Icon name="chevron_left" />
      </button>
      <div className="week-days">
        {days.map((d) => {
          const future = d > today;
          const p = future ? 0 : logic.dayProgress(habits, entries, d);
          return (
            <button
              key={d}
              className={`week-day ${d === day ? "picked" : ""} ${d === today ? "is-today" : ""}`}
              disabled={future}
              onClick={() => onPick(d)}
              aria-label={LONG_DATE.format(toDate(d))}
              aria-current={d === day ? "date" : undefined}
            >
              <span className="week-letter">{WEEKDAY_LETTER.format(toDate(d))}</span>
              <Ring fraction={p} color="var(--accent)" size={34} stroke={3}>
                <span className="week-num">{toDate(d).getUTCDate()}</span>
              </Ring>
            </button>
          );
        })}
      </div>
      <button className="icon-btn" onClick={() => onPick(Math.min(today, day + 7))} disabled={day >= today} aria-label="Next week">
        <Icon name="chevron_right" />
      </button>
    </nav>
  );
}

function HabitSections({ habits, groups, day, logic, entries }: {
  habits: Habit[]; groups: Group[]; day: number; logic: HabitLogic; entries: EntryMap;
}) {
  const known = new Set(groups.map((g) => g.uid));
  const loose = habits.filter((h) => !h.groupUid || !known.has(h.groupUid));
  return (
    <>
      {loose.length > 0 && (
        <div className="list">
          {loose.map((h) => <HabitRow key={h.uid} h={h} day={day} logic={logic} entries={entries} />)}
        </div>
      )}
      {groups.map((g) => {
        const inGroup = habits.filter((h) => h.groupUid === g.uid);
        if (!inGroup.length) return null;
        return (
          <section key={g.uid} className="group">
            <h2 className="group-name">{g.name}</h2>
            <div className="list">
              {inGroup.map((h) => <HabitRow key={h.uid} h={h} day={day} logic={logic} entries={entries} />)}
            </div>
          </section>
        );
      })}
    </>
  );
}

export function HabitRow({ h, day, logic, entries }: { h: Habit; day: number; logic: HabitLogic; entries: EntryMap }) {
  const value = logic.value(entries, h, day);
  const done = logic.isCompletedValue(h, value);
  let sub = h.type === "CHECK" ? (done ? "Done" : scheduleLabel(h)) : progressLabel(h, value);
  if (h.scheduleType !== "DAILY") {
    const count = logic.completedCountInPeriod(h, entries, day);
    sub += ` · ${count}/${h.timesPerPeriod} this ${h.scheduleType === "WEEKLY" ? "week" : "month"}`;
  }
  return (
    <article
      className={`habit ${done ? "done" : ""}`}
      style={{ "--c": habitColor(h.colorIndex), "--f": logic.fraction(h, value) } as CSSProperties}
    >
      <button className="habit-main" onClick={() => go(`/habit/${h.uid}`)}>
        <HabitBadge h={h} />
        <span className="habit-text">
          <span className="habit-name">{h.name}</span>
          <span className="habit-sub">{sub}</span>
        </span>
      </button>
      <HabitControls h={h} day={day} value={value} logic={logic} />
    </article>
  );
}

function EmptyState() {
  return (
    <section className="empty">
      <Icon name="wb_twilight" size={44} />
      <p>
        Habits you add here show up on your phone too, and the ones you track there appear here. Start with something
        small you'd like to do every day.
      </p>
      <button className="btn primary" onClick={() => go("/new")}>
        <Icon name="add" /> New habit
      </button>
    </section>
  );
}
