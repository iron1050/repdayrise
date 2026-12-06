import { useEffect, useMemo, useState, type CSSProperties } from "react";
import { deleteHabit, setArchived } from "../actions";
import { HabitBadge, HabitControls, Icon, IconButton, Modal, ValueField } from "../components/ui";
import { pickDay, usePickedDay } from "../daystate";
import { addMonths, HabitLogic, monthEnd, monthStart, toDate, type EntryMap, type Habit } from "../logic";
import { countLabel, goalLabel, habitColor, onColor, progressLabel, scheduleLabel } from "../look";
import { useWeekStart } from "../prefs";
import { closeHabit, openEditor, useToday } from "../router";
import { useStore } from "../store";

const MONTH = new Intl.DateTimeFormat(undefined, { month: "long", year: "numeric", timeZone: "UTC" });
const LONG_DATE = new Intl.DateTimeFormat(undefined, { weekday: "long", month: "long", day: "numeric", timeZone: "UTC" });
const WEEKDAY_SHORT = new Intl.DateTimeFormat(undefined, { weekday: "narrow", timeZone: "UTC" });

/** A habit's details in a panel beside the board: streaks, a month calendar, and editing any past day. */
export function Inspector({ uid }: { uid: string }) {
  const s = useStore();
  const weekStart = useWeekStart();
  const logic = useMemo(() => new HabitLogic(weekStart), [weekStart]);
  const today = useToday();
  const day = usePickedDay(today);
  const [month, setMonth] = useState(() => monthStart(day));
  const [confirmDelete, setConfirmDelete] = useState(false);
  // Follow the day picked on the board into its month.
  useEffect(() => setMonth(monthStart(day)), [day]);

  const h = s.habits.find((x) => x.uid === uid);
  if (!h) {
    return (
      <aside className="inspector">
        <div className="inspector-bar">
          <IconButton icon="close" label="Close (Esc)" onClick={closeHabit} />
        </div>
        <p className="empty muted">This habit was deleted, maybe on another device.</p>
      </aside>
    );
  }

  const stats = logic.stats(h, s.entries, today);
  const value = logic.value(s.entries, h, day);
  const color = habitColor(h.colorIndex);
  const measured = h.type !== "CHECK" && h.healthSource === "NONE";
  const last30 = Array.from({ length: 30 }, (_, i) => today - i).filter((d) => d >= h.startDate && logic.isScheduledDay(h, d));
  const rate = last30.length ? last30.filter((d) => logic.isCompleted(h, s.entries, d)).length / last30.length : 0;

  return (
    <aside className="inspector" style={{ "--c": color, "--on": onColor(color) } as CSSProperties} aria-label={h.name}>
      <div className="inspector-bar">
        <IconButton icon="close" label="Close (Esc)" onClick={closeHabit} />
        <span className="spacer" />
        <IconButton icon="edit" label="Edit (E)" onClick={() => openEditor(h.uid)} />
      </div>

      <div className="inspector-scroll">
        <header className="inspector-head">
          <div className="inspector-glow" aria-hidden="true" />
          <HabitBadge h={h} size={64} />
          <h2>{h.name}</h2>
          <p className="muted">
            {scheduleLabel(h)} · {goalLabel(h)}
            {h.archived && " · Archived"}
          </p>
          {h.note && <p className="note">{h.note}</p>}
        </header>

        <section className="stats">
          <Stat icon="local_fire_department" label="Streak" value={countLabel(stats.current, stats.unit)} />
          <Stat icon="emoji_events" label="Best" value={countLabel(stats.best, stats.unit)} />
          <Stat icon="percent" label="Last 30 days" value={`${Math.round(rate * 100)}%`} />
        </section>

        <section className="card day-edit">
          <div>
            <p className="day-edit-date">{day === today ? "Today" : LONG_DATE.format(toDate(day))}</p>
            <p className="muted">
              {h.type === "CHECK" ? (logic.isCompletedValue(h, value) ? "Done" : "Not done") : progressLabel(h, value)}
            </p>
          </div>
          <div className="day-edit-controls">
            {measured && <ValueField h={h} day={day} value={value} />}
            <HabitControls h={h} day={day} value={value} logic={logic} size={40} />
          </div>
        </section>

        <section className="card calendar">
          <div className="cal-head">
            <IconButton icon="chevron_left" label="Previous month" onClick={() => setMonth(addMonths(month, -1))} />
            <h3>{MONTH.format(toDate(month))}</h3>
            <IconButton icon="chevron_right" label="Next month" onClick={() => setMonth(addMonths(month, 1))} disabled={month >= monthStart(today)} />
          </div>
          <Calendar h={h} month={month} day={day} today={today} logic={logic} entries={s.entries} onPick={(d) => pickDay(d >= today ? null : d)} />
          <p className="fine">Pick a day to see or change it.</p>
        </section>

        <section className="inspector-actions">
          <button className="btn" onClick={() => setArchived(h, !h.archived)}>
            <Icon name={h.archived ? "unarchive" : "archive"} /> {h.archived ? "Restore" : "Archive"}
          </button>
          <button className="btn danger" onClick={() => setConfirmDelete(true)}>
            <Icon name="delete" /> Delete
          </button>
        </section>
      </div>

      {confirmDelete && (
        <Modal title={`Delete “${h.name}”?`} onClose={() => setConfirmDelete(false)}>
          <p className="muted">
            Its whole history goes too, on every device you've signed in on. To keep the history, archive it instead.
          </p>
          <div className="modal-actions">
            <button className="btn" onClick={() => setConfirmDelete(false)}>Cancel</button>
            <button
              className="btn danger solid"
              onClick={() => {
                deleteHabit(h);
                closeHabit();
              }}
            >
              Delete
            </button>
          </div>
        </Modal>
      )}
    </aside>
  );
}

function Stat({ icon, label, value }: { icon: string; label: string; value: string }) {
  return (
    <div className="stat">
      <Icon name={icon} fill className="stat-icon" />
      <span className="stat-value">{value}</span>
      <span className="stat-label">{label}</span>
    </div>
  );
}

function Calendar({ h, month, day, today, logic, entries, onPick }: {
  h: Habit; month: number; day: number; today: number; logic: HabitLogic; entries: EntryMap; onPick: (d: number) => void;
}) {
  const first = logic.weekStartOf(month);
  const last = monthEnd(month);
  const cells: number[] = [];
  for (let d = first; d <= last || cells.length % 7 !== 0; d++) cells.push(d);
  return (
    <div className="cal-grid">
      {cells.slice(0, 7).map((d) => (
        <span key={`h${d}`} className="cal-dow">{WEEKDAY_SHORT.format(toDate(d))}</span>
      ))}
      {cells.map((d) => {
        if (d < month || d > last) return <span key={d} className="cal-cell outside" />;
        const f = logic.fraction(h, logic.value(entries, h, d));
        const done = f >= 1 - 1e-9;
        return (
          <button
            key={d}
            className={`cal-cell ${done ? "done" : ""} ${d === day ? "picked" : ""} ${d === today ? "is-today" : ""} ${!logic.isScheduledDay(h, d) ? "off" : ""}`}
            style={{ "--f": f } as CSSProperties}
            disabled={d > today || d < h.startDate}
            onClick={() => onPick(d)}
            aria-label={`${LONG_DATE.format(toDate(d))}${done ? ", done" : ""}`}
          >
            {toDate(d).getUTCDate()}
          </button>
        );
      })}
    </div>
  );
}
