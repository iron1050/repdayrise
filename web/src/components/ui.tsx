import { useEffect, useRef, type CSSProperties, type ReactNode } from "react";
import { increment, setValue, toggle } from "../actions";
import { HabitLogic, type Habit } from "../logic";
import { habitColor, iconGlyph, onColor } from "../look";

export function Icon({ name, fill, className, size }: { name: string; fill?: boolean; className?: string; size?: number }) {
  const style: CSSProperties = {};
  if (fill) style.fontVariationSettings = "'FILL' 1";
  if (size) style.fontSize = size;
  return (
    <span className={`ms ${className ?? ""}`} style={style} aria-hidden="true">
      {name}
    </span>
  );
}

export function HabitBadge({ h, size = 44 }: { h: Habit; size?: number }) {
  const color = habitColor(h.colorIndex);
  return (
    <span className="badge" style={{ background: color, color: onColor(color), width: size, height: size }}>
      <Icon name={iconGlyph(h.icon)} fill size={size * 0.52} />
    </span>
  );
}

/** A progress ring; [fraction] 0..1. */
export function Ring({ fraction, color, size = 40, stroke = 4, children }: {
  fraction: number; color: string; size?: number; stroke?: number; children?: ReactNode;
}) {
  const r = (size - stroke) / 2;
  const c = 2 * Math.PI * r;
  return (
    <span className="ring" style={{ width: size, height: size }}>
      <svg width={size} height={size} viewBox={`0 0 ${size} ${size}`} aria-hidden="true">
        <circle cx={size / 2} cy={size / 2} r={r} fill="none" stroke="var(--track)" strokeWidth={stroke} />
        <circle
          cx={size / 2} cy={size / 2} r={r} fill="none" stroke={color} strokeWidth={stroke} strokeLinecap="round"
          strokeDasharray={c} strokeDashoffset={c * (1 - Math.min(1, Math.max(0, fraction)))}
          transform={`rotate(-90 ${size / 2} ${size / 2})`} style={{ transition: "stroke-dashoffset .4s ease" }}
        />
      </svg>
      {children && <span className="ring-inner">{children}</span>}
    </span>
  );
}

/** How much one tap of + or − changes a measured habit. */
export function stepFor(h: Habit): number {
  if (h.type === "TIMER") return h.goal >= 60 ? 15 : 5;
  if (h.goal >= 1000) return Math.round(h.goal / 10);
  if (h.goal >= 100) return 10;
  return 1;
}

/** The check button, or − and + for counts and timers. Health-linked habits are filled in by the phone. */
export function HabitControls({ h, day, value, logic, size = 44 }: {
  h: Habit; day: number; value: number; logic: HabitLogic; size?: number;
}) {
  const color = habitColor(h.colorIndex);
  const done = logic.isCompletedValue(h, value);
  if (h.healthSource !== "NONE" && h.healthSource !== "LIFTING") {
    return (
      <span className="health-chip" title="Filled in from Health Connect on your phone">
        <Icon name="favorite" fill size={16} /> Phone
      </span>
    );
  }
  const check = (
    <button
      className={`check ${done ? "on" : ""}`}
      style={{ "--c": color, "--on": onColor(color), width: size, height: size } as CSSProperties}
      onClick={() => toggle(h, day)}
      aria-label={done ? `Mark ${h.name} not done` : `Mark ${h.name} done`}
      aria-pressed={done}
    >
      <Icon name="check" size={size * 0.55} />
    </button>
  );
  if (h.type === "CHECK" || h.healthSource === "LIFTING") return check;
  const step = stepFor(h);
  return (
    <span className="stepper">
      <button className="step" onClick={() => increment(h, day, -step)} disabled={value <= 0} aria-label={`Less ${h.name}`}>
        <Icon name="remove" />
      </button>
      <Ring fraction={logic.fraction(h, value)} color={color} size={size} stroke={4}>
        {done ? <Icon name="check" size={20} className="ring-check" /> : null}
      </Ring>
      <button className="step" onClick={() => increment(h, day, step)} aria-label={`More ${h.name}`}>
        <Icon name="add" />
      </button>
    </span>
  );
}

/** A number field for typing an exact amount on a given day. */
export function ValueField({ h, day, value }: { h: Habit; day: number; value: number }) {
  return (
    <input
      className="field small"
      type="number"
      min={0}
      step="any"
      inputMode="decimal"
      key={`${h.uid}:${day}:${value}`}
      defaultValue={value || ""}
      placeholder="0"
      aria-label={h.type === "TIMER" ? "Minutes" : h.unit || "Amount"}
      onBlur={(e) => {
        const v = Number(e.currentTarget.value);
        if (Number.isFinite(v) && v !== value) setValue(h, day, Math.max(0, v));
      }}
      onKeyDown={(e) => e.key === "Enter" && e.currentTarget.blur()}
    />
  );
}

export function Modal({ title, children, onClose, className }: {
  title?: string; children: ReactNode; onClose: () => void; className?: string;
}) {
  const dialog = useRef<HTMLDialogElement>(null);
  useEffect(() => {
    const d = dialog.current;
    d?.showModal();
    return () => d?.close();
  }, []);
  return (
    <dialog
      ref={dialog}
      className={`modal ${className ?? ""}`}
      onCancel={(e) => { e.preventDefault(); onClose(); }}
      onMouseDown={(e) => e.target === dialog.current && onClose()}
    >
      <div className="modal-body">
        {title && <h2>{title}</h2>}
        {children}
      </div>
    </dialog>
  );
}

/** A page's title row: a big title, an optional line under it, and actions on the right. */
export function PageHeader({ title, sub, children }: { title: ReactNode; sub?: ReactNode; children?: ReactNode }) {
  return (
    <header className="page-header">
      <div>
        <h1 className="page-title">{title}</h1>
        {sub && <p className="page-sub">{sub}</p>}
      </div>
      {children && <div className="page-actions">{children}</div>}
    </header>
  );
}

export function IconButton({ icon, label, onClick, className, disabled }: {
  icon: string; label: string; onClick: () => void; className?: string; disabled?: boolean;
}) {
  return (
    <button className={`icon-btn ${className ?? ""}`} onClick={onClick} aria-label={label} title={label} disabled={disabled}>
      <Icon name={icon} />
    </button>
  );
}

/** A keyboard key, as shown in hints. */
export const Kbd = ({ children }: { children: ReactNode }) => <kbd className="kbd">{children}</kbd>;
