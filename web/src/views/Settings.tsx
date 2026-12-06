import { useState } from "react";
import { setArchived } from "../actions";
import { HabitBadge, Icon, Modal, PageHeader } from "../components/ui";
import { scheduleLabel } from "../look";
import { setWeekStart, useWeekStart } from "../prefs";
import { goPage, openHabit } from "../router";
import { store, useStore } from "../store";

const TIME = new Intl.DateTimeFormat(undefined, { hour: "numeric", minute: "2-digit" });

export function Settings() {
  const s = useStore();
  const weekStart = useWeekStart();
  const [confirm, setConfirm] = useState<"signout" | "delete" | null>(null);
  const [typed, setTyped] = useState("");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const archived = s.habits.filter((h) => h.archived);

  const signOut = async () => {
    setBusy(true);
    await store.signOut();
    window.google?.accounts.id.disableAutoSelect();
    goPage("today");
  };

  const deleteAccount = async () => {
    setBusy(true);
    setError(null);
    try {
      await store.deleteAccount();
      window.google?.accounts.id.disableAutoSelect();
      goPage("today");
    } catch (e) {
      setError((e as Error).message);
      setBusy(false);
    }
  };

  return (
    <div className="settings">
      <PageHeader title="Settings" sub="Your account, and how Dayrise behaves in this browser." />
      <div className="settings-grid">

      <section className="card account">
        <span className="avatar" aria-hidden="true">{(s.user?.name || s.user?.email || "?").slice(0, 1).toUpperCase()}</span>
        <div>
          <p className="strong">{s.user?.name || s.user?.email}</p>
          {s.user?.name && <p className="muted">{s.user.email}</p>}
          <p className="fine">
            {s.error ? `Not synced: ${s.error}` : s.lastSyncedAt ? `Synced at ${TIME.format(s.lastSyncedAt)}` : "Syncing…"}
          </p>
        </div>
      </section>

      <section className="card">
        <h2 className="label">Week starts on</h2>
        <div className="segmented">
          <button className={weekStart === 1 ? "on" : ""} onClick={() => setWeekStart(1)} aria-pressed={weekStart === 1}>Monday</button>
          <button className={weekStart === 7 ? "on" : ""} onClick={() => setWeekStart(7)} aria-pressed={weekStart === 7}>Sunday</button>
        </div>
        <p className="fine">Used for weekly goals and the calendar in this browser.</p>
      </section>

      <section className="card">
        <h2 className="label">Archived habits</h2>
        {archived.length === 0 ? (
          <p className="muted">Nothing archived. Archive a habit to pause it and keep its history.</p>
        ) : (
          <div className="archived">
            {archived.map((h) => (
              <div key={h.uid} className="archived-row">
                <button className="habit-main" onClick={() => openHabit(h.uid)}>
                  <HabitBadge h={h} size={36} />
                  <span className="habit-text">
                    <span className="habit-name">{h.name}</span>
                    <span className="habit-sub">{scheduleLabel(h)}</span>
                  </span>
                </button>
                <button className="btn compact" onClick={() => setArchived(h, false)}>
                  <Icon name="unarchive" /> Restore
                </button>
              </div>
            ))}
          </div>
        )}
      </section>

      <section className="card stack">
        <button className="row-btn" onClick={() => setConfirm("signout")}>
          <Icon name="logout" /> Sign out
        </button>
        <button className="row-btn danger" onClick={() => { setTyped(""); setConfirm("delete"); }}>
          <Icon name="delete" /> Delete account
        </button>
      </section>

      </div>
      <p className="fine center">Dayrise web · Reminders, widgets and Health Connect live in the Android app.</p>

      {confirm === "signout" && (
        <Modal title="Sign out?" onClose={() => setConfirm(null)}>
          <p className="muted">Your habits stay in your account. Sign in again to see them.</p>
          <div className="modal-actions">
            <button className="btn" onClick={() => setConfirm(null)}>Cancel</button>
            <button className="btn primary" onClick={signOut} disabled={busy}>Sign out</button>
          </div>
        </Modal>
      )}
      {confirm === "delete" && (
        <Modal title="Delete your account?" onClose={() => setConfirm(null)}>
          <p className="muted">
            This removes every habit and its history from Dayrise's server, and signs out every device. Habits already on
            your phone stay there. This can't be undone.
          </p>
          <label>
            <span className="label">Type DELETE to confirm</span>
            <input className="field" value={typed} onChange={(e) => setTyped(e.target.value)} autoComplete="off" />
          </label>
          {error && <p className="error" role="alert">{error}</p>}
          <div className="modal-actions">
            <button className="btn" onClick={() => setConfirm(null)}>Cancel</button>
            <button className="btn danger solid" onClick={deleteAccount} disabled={busy || typed.trim() !== "DELETE"}>
              Delete account
            </button>
          </div>
        </Modal>
      )}
    </div>
  );
}
