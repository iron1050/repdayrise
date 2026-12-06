import { useEffect, useMemo, useState, type CSSProperties } from "react";
import { increment, toggle } from "../actions";
import { Sky } from "../components/Sky";
import { HabitBadge, HabitControls, Icon, IconButton, Kbd, PageHeader, stepFor } from "../components/ui";
import { isTyping, pickDay, usePickedDay } from "../daystate";
import { HabitLogic, toDate, type EntryMap, type Group, type Habit } from "../logic";
import { formatDuration, formatValue, habitColor, onColor, progressLabel, scheduleLabel, singularUnit } from "../look";
import { useWeekStart } from "../prefs";
import { openEditor, openHabit, useToday } from "../router";
import { useStore } from "../store";

const LONG_DATE = new Intl.DateTimeFormat(undefined, { weekday: "long", month: "long", day: "numeric", timeZone: "UTC" });
const SHORT_DATE = new Intl.DateTimeFormat(undefined, { weekday: "short", month: "short", day: "numeric", timeZone: "UTC" });
const DOW = new Intl.DateTimeFormat(undefined, { weekday: "short", timeZone: "UTC" });
const WEEKDAY = new Intl.DateTimeFormat(undefined, { weekday: "long", timeZone: "UTC" });

interface Section { key: string; title: string | null; habits: Habit[]; muted?: boolean }

export function Today({ openHabit: openUid }: { openHabit?: string }) {
  const s = useStore();
  const weekStart = useWeekStart();
  const logic = useMemo(() => new HabitLogic(weekStart), [weekStart]);
  const today = useToday();
  const day = usePickedDay(today);
  const [focus, setFocus] = useState(0);

  const active = s.habits.filter((h) => !h.archived && h.startDate <= day);
  const due = active.filter((h) => logic.isDue(h, s.entries, day));
  const notDue = active.filter((h) => !due.includes(h));
  const progress = logic.dayProgress(s.habits, s.entries, day);
  const [done, total] = logic.dayCounts(s.habits, s.entries, day);
  const sections = groupSections(due, notDue, s.groups, day === today);
  const rows = sections.flatMap((sec) => sec.habits);
  const weekFirst = logic.weekStartOf(day);
  const week = Array.from({ length: 7 }, (_, i) => weekFirst + i);
  const go = (d: number) => pickDay(d >= today ? null : d);

  // Board shortcuts; the global ones live in App.
  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (isTyping(e)) return;
      const h = rows[Math.min(focus, rows.length - 1)];
      switch (e.key) {
        case "ArrowLeft": go(day - 1); break;
        case "ArrowRight": if (day < today) go(day + 1); break;
        case "t": case "T": go(today); break;
        case "ArrowDown": case "j": setFocus((f) => Math.min(rows.length - 1, f + 1)); break;
        case "ArrowUp": case "k": setFocus((f) => Math.max(0, f - 1)); break;
        case " ": case "x": if (h) toggle(h, day); break;
        case "+": case "=": if (h && h.type !== "CHECK") increment(h, day, stepFor(h)); break;
        case "-": case "_": if (h && h.type !== "CHECK") increment(h, day, -stepFor(h)); break;
        case "Enter": if (h) openHabit(h.uid); break;
        case "e": case "E": if (openUid) openEditor(openUid); break;
        default: return;
      }
      e.preventDefault();
    };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  });

  const headline =
    s.habits.length === 0 ? "Let's set your first habit"
      : total === 0 ? "A rest day"
        : done === total ? "All done. Enjoy the light."
          : `${done} of ${total} done`;
  const line =
    total === 0 ? "Nothing is due. The sky's yours."
      : done === total ? "Every habit finished. The sun is all the way up."
        : progress >= 0.5 ? "Past halfway. Keep the sun climbing."
          : progress > 0 ? "The sun's on its way up."
            : "Still dark out. Every habit raises the sun.";

  return (
    <div className="today">
      <PageHeader title={day === today ? "Today" : day === today - 1 ? "Yesterday" : WEEKDAY.format(toDate(day))} sub={LONG_DATE.format(toDate(day))}>
        <div className="day-nav">
          <IconButton icon="chevron_left" label="Previous day (←)" onClick={() => go(day - 1)} />
          <button className="btn compact ghost" onClick={() => go(today)} disabled={day === today}>Today</button>
          <IconButton icon="chevron_right" label="Next day (→)" onClick={() => go(day + 1)} disabled={day >= today} />
        </div>
      </PageHeader>

      <section className="banner">
        <Sky progress={progress} className="banner-sky" hillFraction={0.26} />
        <div className="banner-text">
          <div>
            <h2 className="banner-headline">{headline}</h2>
            <p className="banner-line">{line}</p>
          </div>
          <div className="banner-pct" aria-label={`${Math.round(progress * 100)} percent of the day done`}>
            {Math.round(progress * 100)}
            <span>%</span>
          </div>
        </div>
      </section>

      {s.habits.length === 0 ? (
        <section className="empty">
          <Icon name="wb_twilight" size={44} />
          <p>Habits you add here show up on your phone too, and the ones you track there appear here.</p>
          <button className="btn primary" onClick={() => openEditor()}>
            <Icon name="add" /> New habit
          </button>
        </section>
      ) : (
        <section className="board" role="grid" aria-label="Habits this week">
          <div className="board-row board-head" role="row">
            <span className="col-habit" role="columnheader">Habit</span>
            <span className="col-week" role="presentation">
              {week.map((d) => (
                <button
                  key={d}
                  role="columnheader"
                  className={`day-head ${d === day ? "picked" : ""} ${d === today ? "is-today" : ""}`}
                  onClick={() => go(d)}
                  disabled={d > today}
                  title={SHORT_DATE.format(toDate(d))}
                >
                  <span>{DOW.format(toDate(d)).slice(0, 2)}</span>
                  <b>{toDate(d).getUTCDate()}</b>
                </button>
              ))}
            </span>
            <span className="col-day" role="columnheader">{day === today ? "Today" : SHORT_DATE.format(toDate(day))}</span>
            <span className="col-streak" role="columnheader" title="Current streak"><Icon name="local_fire_department" size={18} /></span>
          </div>
          {sections.map((sec) => (
            <div key={sec.key} className={`board-section ${sec.muted ? "muted-section" : ""}`} role="rowgroup">
              {sec.title && <div className="board-group" role="row">{sec.title}</div>}
              {sec.habits.map((h) => (
                <BoardRow
                  key={h.uid}
                  h={h}
                  day={day}
                  today={today}
                  week={week}
                  logic={logic}
                  entries={s.entries}
                  focused={rows[focus]?.uid === h.uid}
                  open={openUid === h.uid}
                  onFocus={() => setFocus(rows.indexOf(h))}
                />
              ))}
            </div>
          ))}
          <button className="board-add" onClick={() => openEditor()}>
            <Icon name="add" /> New habit
          </button>
        </section>
      )}

      <p className="hints">
        <Kbd>Space</Kbd> check off <Kbd>←</Kbd><Kbd>→</Kbd> change day <Kbd>↑</Kbd><Kbd>↓</Kbd> move <Kbd>?</Kbd> all shortcuts
      </p>
    </div>
  );
}

function groupSections(due: Habit[], notDue: Habit[], groups: Group[], isToday: boolean): Section[] {
  const known = new Set(groups.map((g) => g.uid));
  const out: Section[] = [{ key: "loose", title: null, habits: due.filter((h) => !h.groupUid || !known.has(h.groupUid)) }];
  for (const g of groups) out.push({ key: g.uid, title: g.name, habits: due.filter((h) => h.groupUid === g.uid) });
  out.push({ key: "later", title: `Not due ${isToday ? "today" : "this day"}`, habits: notDue, muted: true });
  return out.filter((sec) => sec.habits.length > 0);
}

function cellLabel(h: Habit, value: number): string {
  if (h.type === "CHECK") return value > 0 ? "Done" : "Not done";
  if (h.type === "TIMER") return formatDuration(value);
  return `${formatValue(value)} ${value === 1 ? singularUnit(h.unit || "times") : h.unit || "times"}`;
}

function BoardRow({ h, day, today, week, logic, entries, focused, open, onFocus }: {
  h: Habit; day: number; today: number; week: number[]; logic: HabitLogic; entries: EntryMap;
  focused: boolean; open: boolean; onFocus: () => void;
}) {
  const color = habitColor(h.colorIndex);
  const value = logic.value(entries, h, day);
  const done = logic.isCompletedValue(h, value);
  const streak = logic.stats(h, entries, today).current;
  const readOnly = h.healthSource !== "NONE" && h.healthSource !== "LIFTING";
  let sub = h.type === "CHECK" ? scheduleLabel(h) : progressLabel(h, value);
  if (h.scheduleType !== "DAILY") {
    sub = `${logic.completedCountInPeriod(h, entries, day)} of ${h.timesPerPeriod} this ${h.scheduleType === "WEEKLY" ? "week" : "month"}`;
  }

  return (
    <div
      role="row"
      className={`board-row habit-row ${done ? "done" : ""} ${focused ? "focused" : ""} ${open ? "open" : ""}`}
      style={{ "--c": color, "--on": onColor(color) } as CSSProperties}
      onMouseEnter={onFocus}
    >
      <button className="col-habit habit-cell" onClick={() => openHabit(h.uid)} role="gridcell">
        <HabitBadge h={h} size={38} />
        <span className="habit-text">
          <span className="habit-name">{h.name}</span>
          <span className="habit-sub">{sub}</span>
        </span>
      </button>
      <span className="col-week" role="presentation">
        {week.map((d) => {
          const v = logic.value(entries, h, d);
          const f = logic.fraction(h, v);
          const off = d > today || d < h.startDate;
          const scheduled = logic.isScheduledDay(h, d);
          const full = f >= 1 - 1e-9;
          return (
            <button
              key={d}
              role="gridcell"
              className={`cell ${full ? "full" : ""} ${f > 0 && !full ? "part" : ""} ${!scheduled ? "rest" : ""} ${d === day ? "picked" : ""}`}
              style={{ "--f": f } as CSSProperties}
              disabled={off || readOnly}
              onClick={() => toggle(h, d)}
              title={`${SHORT_DATE.format(toDate(d))} · ${cellLabel(h, v)}`}
              aria-label={`${h.name}, ${SHORT_DATE.format(toDate(d))}: ${cellLabel(h, v)}`}
              aria-pressed={full}
            >
              {full ? <Icon name="check" size={16} /> : null}
            </button>
          );
        })}
      </span>
      <span className="col-day" role="gridcell">
        <HabitControls h={h} day={day} value={value} logic={logic} size={36} />
      </span>
      <span className={`col-streak streak ${streak > 0 ? "hot" : ""}`} role="gridcell" title={`Current streak: ${streak}`}>
        {streak}
      </span>
    </div>
  );
}
