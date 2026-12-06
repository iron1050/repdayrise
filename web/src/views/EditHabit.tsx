import { useState, type CSSProperties, type FormEvent } from "react";
import { saveHabit } from "../actions";
import { HabitBadge, Icon, IconButton, TopBar } from "../components/ui";
import { ALL_DAYS, todayEpochDay, WEEKDAYS, WEEKEND, type Habit, type HabitType, type ScheduleType } from "../logic";
import { HABIT_COLORS, HABIT_ICONS, habitColor, onColor } from "../look";
import { go } from "../router";
import { useStore } from "../store";

const DAY_LETTERS = ["M", "T", "W", "T", "F", "S", "S"];
const DAY_NAMES = ["Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday"];

const TYPES: Array<{ type: HabitType; label: string; hint: string }> = [
  { type: "CHECK", label: "Check off", hint: "Done or not" },
  { type: "COUNT", label: "Count", hint: "Glasses, pages, reps" },
  { type: "TIMER", label: "Time", hint: "Minutes spent" },
];

const SCHEDULES: Array<{ type: ScheduleType; label: string }> = [
  { type: "DAILY", label: "On set days" },
  { type: "WEEKLY", label: "Times a week" },
  { type: "MONTHLY", label: "Times a month" },
];

function blank(habits: Habit[]): Habit {
  return {
    uid: crypto.randomUUID(), name: "", icon: "sun", colorIndex: 0, type: "CHECK", goal: 1, unit: "", scheduleType: "DAILY",
    daysMask: ALL_DAYS, timesPerPeriod: 3, groupUid: null, startDate: todayEpochDay(), createdAt: Date.now(),
    archived: false, archivedAt: null, sortOrder: habits.reduce((m, h) => Math.max(m, h.sortOrder), -1) + 1,
    healthSource: "NONE", note: "",
  };
}

export function EditHabit({ uid }: { uid?: string }) {
  const s = useStore();
  const existing = uid ? s.habits.find((h) => h.uid === uid) : undefined;
  const [h, setH] = useState<Habit>(() => existing ?? blank(s.habits));
  const [showIcons, setShowIcons] = useState(false);
  const patch = (p: Partial<Habit>) => setH((cur) => ({ ...cur, ...p }));

  if (uid && !existing) {
    return (
      <main className="page">
        <TopBar left={<IconButton icon="arrow_back" label="Back" onClick={() => go("/")} />} />
        <p className="empty muted">This habit was deleted, maybe on another device.</p>
      </main>
    );
  }

  const linked = h.healthSource !== "NONE";
  const valid = h.name.trim().length > 0 && h.goal > 0 && (h.scheduleType === "DAILY" ? (h.daysMask & ALL_DAYS) !== 0 : h.timesPerPeriod > 0);

  const submit = (e: FormEvent) => {
    e.preventDefault();
    if (!valid) return;
    const goal = h.type === "CHECK" ? 1 : h.goal;
    const unit = h.type === "COUNT" ? h.unit.trim() || "times" : h.unit;
    saveHabit({ ...h, name: h.name.trim(), note: h.note.trim(), goal, unit });
    go(existing ? `/habit/${h.uid}` : "/");
  };

  const setType = (type: HabitType) => {
    if (type === h.type) return;
    patch({ type, goal: type === "CHECK" ? 1 : type === "TIMER" ? 20 : Math.max(2, h.goal), unit: type === "COUNT" ? h.unit || "times" : h.unit });
  };

  const color = habitColor(h.colorIndex);

  return (
    <main className="page editor" style={{ "--c": color } as CSSProperties}>
      <form onSubmit={submit}>
        <TopBar
          left={<IconButton icon="close" label="Cancel" onClick={() => go(existing ? `/habit/${h.uid}` : "/")} />}
          title={existing ? "Edit habit" : "New habit"}
          right={<button className="btn primary compact" type="submit" disabled={!valid}>Save</button>}
        />

        <section className="editor-head">
          <button type="button" className="badge-btn" onClick={() => setShowIcons((v) => !v)} aria-label="Choose icon" aria-expanded={showIcons}>
            <HabitBadge h={h} size={60} />
          </button>
          <input
            className="field name-field"
            value={h.name}
            onChange={(e) => patch({ name: e.target.value })}
            placeholder="Drink water, read, stretch…"
            aria-label="Name"
            maxLength={60}
            autoFocus={!existing}
          />
        </section>

        {showIcons && (
          <section className="card icon-grid" aria-label="Icon">
            {Object.entries(HABIT_ICONS).map(([key, glyph]) => (
              <button
                type="button"
                key={key}
                className={`icon-choice ${h.icon === key ? "picked" : ""}`}
                onClick={() => patch({ icon: key })}
                aria-label={key}
                aria-pressed={h.icon === key}
              >
                <Icon name={glyph} fill={h.icon === key} />
              </button>
            ))}
          </section>
        )}

        <section className="card">
          <h2 className="label">Colour</h2>
          <div className="swatches">
            {HABIT_COLORS.map((c, i) => (
              <button
                type="button"
                key={c}
                className={`swatch ${h.colorIndex === i ? "picked" : ""}`}
                style={{ background: c, color: onColor(c) }}
                onClick={() => patch({ colorIndex: i })}
                aria-label={`Colour ${i + 1}`}
                aria-pressed={h.colorIndex === i}
              >
                {h.colorIndex === i && <Icon name="check" size={18} />}
              </button>
            ))}
            {h.colorIndex < 0 && (
              <span className="swatch picked" style={{ background: color, color: onColor(color) }} title="Custom colour from your phone">
                <Icon name="check" size={18} />
              </span>
            )}
          </div>
        </section>

        <section className="card">
          <h2 className="label">Track by</h2>
          {linked ? (
            <p className="muted">Filled in from Health Connect on your phone. Change this in the phone app.</p>
          ) : (
            <div className="segmented three">
              {TYPES.map((t) => (
                <button type="button" key={t.type} className={h.type === t.type ? "on" : ""} onClick={() => setType(t.type)} aria-pressed={h.type === t.type}>
                  <span>{t.label}</span>
                  <small>{t.hint}</small>
                </button>
              ))}
            </div>
          )}
          {h.type !== "CHECK" && (
            <div className="goal-row">
              <label>
                <span className="label">Goal{h.type === "TIMER" ? " (minutes)" : ""}</span>
                <input
                  className="field"
                  type="number"
                  min={h.type === "TIMER" ? 1 : 0.1}
                  step="any"
                  inputMode="decimal"
                  value={h.goal || ""}
                  onChange={(e) => patch({ goal: Number(e.target.value) })}
                />
              </label>
              {h.type === "COUNT" && (
                <label>
                  <span className="label">Unit</span>
                  <input className="field" value={h.unit} onChange={(e) => patch({ unit: e.target.value })} placeholder="times" maxLength={20} disabled={linked} />
                </label>
              )}
            </div>
          )}
        </section>

        <section className="card">
          <h2 className="label">Schedule</h2>
          <div className="segmented three">
            {SCHEDULES.map((t) => (
              <button type="button" key={t.type} className={h.scheduleType === t.type ? "on" : ""} onClick={() => patch({ scheduleType: t.type })} aria-pressed={h.scheduleType === t.type}>
                <span>{t.label}</span>
              </button>
            ))}
          </div>
          {h.scheduleType === "DAILY" ? (
            <>
              <div className="days">
                {DAY_LETTERS.map((letter, i) => {
                  const on = ((h.daysMask >> i) & 1) === 1;
                  return (
                    <button type="button" key={i} className={`day-toggle ${on ? "on" : ""}`} onClick={() => patch({ daysMask: h.daysMask ^ (1 << i) })} aria-label={DAY_NAMES[i]} aria-pressed={on}>
                      {letter}
                    </button>
                  );
                })}
              </div>
              <div className="chips">
                <button type="button" className="chip" onClick={() => patch({ daysMask: ALL_DAYS })}>Every day</button>
                <button type="button" className="chip" onClick={() => patch({ daysMask: WEEKDAYS })}>Weekdays</button>
                <button type="button" className="chip" onClick={() => patch({ daysMask: WEEKEND })}>Weekends</button>
              </div>
            </>
          ) : (
            <div className="times">
              <button type="button" className="step" onClick={() => patch({ timesPerPeriod: Math.max(1, h.timesPerPeriod - 1) })} aria-label="Fewer times">
                <Icon name="remove" />
              </button>
              <span className="times-value">
                {h.timesPerPeriod}× a {h.scheduleType === "WEEKLY" ? "week" : "month"}
              </span>
              <button
                type="button"
                className="step"
                onClick={() => patch({ timesPerPeriod: Math.min(h.scheduleType === "WEEKLY" ? 7 : 31, h.timesPerPeriod + 1) })}
                aria-label="More times"
              >
                <Icon name="add" />
              </button>
            </div>
          )}
        </section>

        {s.groups.length > 0 && (
          <section className="card">
            <label>
              <span className="label">Group</span>
              <select className="field" value={h.groupUid ?? ""} onChange={(e) => patch({ groupUid: e.target.value || null })}>
                <option value="">No group</option>
                {s.groups.map((g) => <option key={g.uid} value={g.uid}>{g.name}</option>)}
              </select>
            </label>
          </section>
        )}

        <section className="card">
          <label>
            <span className="label">Note</span>
            <textarea className="field" rows={3} value={h.note} onChange={(e) => patch({ note: e.target.value })} placeholder="Why this matters, or how you'll do it" maxLength={500} />
          </label>
        </section>

        {!existing && <p className="fine center">Reminders are set on your phone.</p>}
      </form>
    </main>
  );
}
