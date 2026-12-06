import { useMemo, useState, type CSSProperties } from "react";
import { deleteHabit, setArchived } from "../actions";
import { HabitBadge, HabitControls, Icon, IconButton, Modal, TopBar, ValueField } from "../components/ui";
import { addMonths, HabitLogic, monthEnd, monthStart, toDate, type EntryMap, type Habit } from "../logic";
import { countLabel, goalLabel, habitColor, progressLabel, scheduleLabel } from "../look";
import { useWeekStart } from "../prefs";
import { go, useToday } from "../router";
import { useStore } from "../store";

const MONTH = new Intl.DateTimeFormat(undefined, { month: "long", year: "numeric", timeZone: "UTC" });
const LONG_DATE = new Intl.DateTimeFormat(undefined, { weekday: "long", month: "long", day: "numeric", timeZone: "UTC" });
const WEEKDAY_SHORT = new Intl.DateTimeFormat(undefined, { weekday: "narrow", timeZone: "UTC" });

export function HabitDetail({ uid }: { uid: string }) {
  const s = useStore();
  const weekStart = useWeekStart();
  const logic = useMemo(() => new HabitLogic(weekStart), [weekStart]);
  const today = useToday();
  const [day, setDay] = useState(today);
  const [month, setMonth] = useState(() => monthStart(today));
  const [confirmDelete, setConfirmDelete] = useState(false);

  const h = s.habits.find((x) => x.uid === uid);
  if (!h) {
    return (
      <main className="page">
        <TopBar left={<IconButton icon="arrow_back" label="Back" onClick={() => go("/")} />} />
        <p className="empty muted">This habit was deleted, maybe on another device.</p>
      </main>
    );
  }

  const stats = logic.stats(h, s.entries, today);
  const value = logic.value(s.entries, h, day);
  const color = habitColor(h.colorIndex);
  const measured = h.type !== "CHECK" && h.healthSource === "NONE";

  return (
    <main className="page detail" style={{ "--c": color } as CSSProperties}>
      <TopBar
        left={<IconButton icon="arrow_back" label="Back" onClick={() => go("/")} />}
        right={<IconButton icon="edit" label="Edit habit" onClick={() => go(`/edit/${h.uid}`)} />}
      />
      <section className="detail-head">
        <HabitBadge h={h} size={64} />
        <h1>{h.name}</h1>
        <p className="muted">
          {scheduleLabel(h)} · {goalLabel(h)}
          {h.archived && " · Archived"}
        </p>
        {h.note && <p className="note">{h.note}</p>}
      </section>

      <section className="stats">
        <Stat icon="local_fire_department" label="Current streak" value={countLabel(stats.current, stats.unit)} />
        <Stat icon="emoji_events" label="Best streak" value={countLabel(stats.best, stats.unit)} />
        <Stat icon="calendar_month" label="Days done" value={String(stats.totalDays)} />
      </section>

      <section className="card calendar">
        <div className="cal-head">
          <IconButton icon="chevron_left" label="Previous month" onClick={() => setMonth(addMonths(month, -1))} />
          <h2>{MONTH.format(toDate(month))}</h2>
          <IconButton icon="chevron_right" label="Next month" onClick={() => setMonth(addMonths(month, 1))} />
        </div>
        <Calendar h={h} month={month} day={day} today={today} logic={logic} entries={s.entries} onPick={setDay} />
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
          <HabitControls h={h} day={day} value={value} logic={logic} />
        </div>
      </section>

      <section className="actions">
        <button className="btn" onClick={() => setArchived(h, !h.archived)}>
          <Icon name={h.archived ? "unarchive" : "archive"} /> {h.archived ? "Restore" : "Archive"}
        </button>
        <button className="btn danger" onClick={() => setConfirmDelete(true)}>
          <Icon name="delete" /> Delete
        </button>
      </section>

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
                go("/");
              }}
            >
              Delete
            </button>
          </div>
        </Modal>
      )}
    </main>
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
    <div className="cal-grid" role="grid">
      {cells.slice(0, 7).map((d) => (
        <span key={`h${d}`} className="cal-dow">{WEEKDAY_SHORT.format(toDate(d))}</span>
      ))}
      {cells.map((d) => {
        const outside = d < month || d > last;
        if (outside) return <span key={d} className="cal-cell outside" />;
        const future = d > today;
        const before = d < h.startDate;
        const f = logic.fraction(h, logic.value(entries, h, d));
        const done = f >= 1 - 1e-9;
        const scheduled = logic.isScheduledDay(h, d);
        return (
          <button
            key={d}
            className={`cal-cell ${done ? "done" : ""} ${d === day ? "picked" : ""} ${d === today ? "is-today" : ""} ${!scheduled ? "off" : ""}`}
            style={{ "--f": f } as CSSProperties}
            disabled={future || before}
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
