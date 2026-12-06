import { useMemo } from "react";
import { HabitLogic } from "../logic";
import { useWeekStart } from "../prefs";
import { goPage, openEditor, useToday, type Page } from "../router";
import { useStore } from "../store";
import { Sky } from "./Sky";
import { Icon, Kbd } from "./ui";

const NAV: Array<{ page: Page; icon: string; label: string; key: string }> = [
  { page: "today", icon: "wb_sunny", label: "Today", key: "1" },
  { page: "progress", icon: "insights", label: "Progress", key: "2" },
  { page: "settings", icon: "settings", label: "Settings", key: "3" },
];

const TIME = new Intl.DateTimeFormat(undefined, { hour: "numeric", minute: "2-digit" });

export function Logo({ size = 28 }: { size?: number }) {
  return (
    <svg width={size} height={size} viewBox="0 0 64 64" aria-hidden="true" className="logo">
      <defs>
        <linearGradient id="logo-sky" x1="0" y1="0" x2="0" y2="1">
          <stop offset="0" stopColor="#223066" />
          <stop offset=".62" stopColor="#C2587A" />
          <stop offset="1" stopColor="#F79B5E" />
        </linearGradient>
        <linearGradient id="logo-sun" x1="0" y1="0" x2="0" y2="1">
          <stop offset="0" stopColor="#FFE2B0" />
          <stop offset="1" stopColor="#FFA24A" />
        </linearGradient>
        <clipPath id="logo-clip"><rect width="64" height="64" rx="16" /></clipPath>
      </defs>
      <g clipPath="url(#logo-clip)">
        <rect width="64" height="64" fill="url(#logo-sky)" />
        <circle cx="32" cy="38" r="11" fill="url(#logo-sun)" />
        <path d="M0 46c11-6 21-5 33 0s21 3 31-2v20H0z" fill="#3A2C5C" />
        <path d="M0 53c14-5 25-6 38-1s19 2 26-1v13H0z" fill="#1C1740" />
      </g>
    </svg>
  );
}

export function Sidebar({ page }: { page: Page }) {
  const s = useStore();
  const weekStart = useWeekStart();
  const logic = useMemo(() => new HabitLogic(weekStart), [weekStart]);
  const today = useToday();
  const progress = logic.dayProgress(s.habits, s.entries, today);
  const [done, due] = logic.dayCounts(s.habits, s.entries, today);
  const status = s.error ? "Not synced" : s.syncing ? "Syncing…" : s.lastSyncedAt ? `Synced ${TIME.format(s.lastSyncedAt)}` : "";

  return (
    <aside className="sidebar">
      <div className="brand">
        <Logo />
        <span className="brand-name">Dayrise</span>
      </div>

      <button className="mini-sky" onClick={() => goPage("today")} aria-label={`Today: ${done} of ${due} done`}>
        <Sky progress={progress} className="mini-sky-canvas" hillFraction={0.3} />
        <span className="mini-sky-text">
          <span className="mini-sky-pct">{Math.round(progress * 100)}%</span>
          <span className="mini-sky-sub">{due ? `${done} of ${due} today` : "Nothing due today"}</span>
        </span>
      </button>

      <nav className="nav">
        {NAV.map((n) => (
          <button key={n.page} className={`nav-item ${page === n.page ? "on" : ""}`} onClick={() => goPage(n.page)} aria-current={page === n.page ? "page" : undefined}>
            <Icon name={n.icon} fill={page === n.page} />
            <span>{n.label}</span>
            <Kbd>{n.key}</Kbd>
          </button>
        ))}
      </nav>

      <button className="btn primary new-btn" onClick={() => openEditor()}>
        <Icon name="add" /> New habit <Kbd>N</Kbd>
      </button>

      <div className="sidebar-foot">
        <span className="avatar small" aria-hidden="true">{(s.user?.name || s.user?.email || "?").slice(0, 1).toUpperCase()}</span>
        <span className="who">
          <span className="who-name">{s.user?.name || s.user?.email}</span>
          <span className={`who-sync ${s.error ? "bad" : ""}`} title={s.error ?? undefined}>
            <Icon name={s.error ? "cloud_off" : s.syncing ? "sync" : "cloud_done"} size={14} className={s.syncing ? "spin" : ""} />
            {status}
          </span>
        </span>
      </div>
    </aside>
  );
}

/** The phone-width stand-in for the sidebar. */
export function TabBar({ page }: { page: Page }) {
  return (
    <nav className="tabbar">
      {NAV.map((n) => (
        <button key={n.page} className={page === n.page ? "on" : ""} onClick={() => goPage(n.page)} aria-current={page === n.page ? "page" : undefined}>
          <Icon name={n.icon} fill={page === n.page} />
          <span>{n.label}</span>
        </button>
      ))}
      <button className="tab-new" onClick={() => openEditor()} aria-label="New habit">
        <Icon name="add" />
      </button>
    </nav>
  );
}
