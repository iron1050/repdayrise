import { useSyncExternalStore } from "react";
import { ApiError, api, type Kind, type SyncRecord, type User } from "./api";
import type { EntryMap, Group, Habit } from "./logic";

/**
 * The signed-in person's data, kept in step with the server.
 *
 * Every record lives in memory. An edit is applied here at once and queued; the queue is uploaded straight away and
 * the server's copy pulled back. While a change is queued, a downloaded version of the same record only replaces it
 * if it is newer, the same rule the phone uses. Queued changes are kept in localStorage so a closed tab doesn't lose
 * them.
 */

/** unreachable: the session couldn't be checked (offline, or the server failed), which is not the same as signed out. */
export type Status = "loading" | "signedOut" | "ready" | "unreachable";

export interface Snapshot {
  status: Status;
  user: User | null;
  habits: Habit[];
  groups: Group[];
  entries: EntryMap;
  syncing: boolean;
  error: string | null;
  lastSyncedAt: number;
}

const POLL_MS = 30_000;
const UNREACHABLE_RETRY_MS = 10_000;
const PUSH_BATCH = 200;
const PENDING_KEY = "dayrise.pending";

const key = (kind: Kind, id: string) => `${kind}/${id}`;

class SyncStore {
  private records = new Map<string, SyncRecord>();
  private pending = new Map<string, SyncRecord>();
  private cursor = 0;
  private listeners = new Set<() => void>();
  private snapshot: Snapshot = {
    status: "loading", user: null, habits: [], groups: [], entries: new Map(), syncing: false, error: null, lastSyncedAt: 0,
  };
  private running: Promise<void> | null = null;
  private again = false;
  private timer: number | undefined;
  private wired = false;
  private wiredOnline = false;
  private retryTimer: number | undefined;

  subscribe = (listener: () => void) => {
    this.listeners.add(listener);
    return () => this.listeners.delete(listener);
  };

  getSnapshot = () => this.snapshot;

  private set(patch: Partial<Snapshot>, rebuild = false) {
    this.snapshot = { ...this.snapshot, ...patch, ...(rebuild ? this.derive() : {}) };
    this.listeners.forEach((l) => l());
  }

  /** Records as the app sees them: the server's, overlaid with changes not yet uploaded. */
  private current(): Iterable<SyncRecord> {
    const merged = new Map(this.records);
    for (const [k, r] of this.pending) merged.set(k, r);
    return merged.values();
  }

  private derive(): Pick<Snapshot, "habits" | "groups" | "entries"> {
    const habits: Habit[] = [];
    const groups: Group[] = [];
    const entries: EntryMap = new Map();
    for (const r of this.current()) {
      if (r.deleted || !r.data) continue;
      if (r.kind === "habit") habits.push({ ...(r.data as Omit<Habit, "uid">), uid: r.id });
      else if (r.kind === "group") groups.push({ ...(r.data as Omit<Group, "uid">), uid: r.id });
      else if (r.kind === "entry") {
        const { habitUid, date, value } = r.data as { habitUid: string; date: number; value: number };
        if (!(value > 0)) continue;
        let m = entries.get(habitUid);
        if (!m) entries.set(habitUid, (m = new Map()));
        m.set(date, value);
      }
    }
    habits.sort((a, b) => a.sortOrder - b.sortOrder || a.createdAt - b.createdAt);
    groups.sort((a, b) => a.sortOrder - b.sortOrder);
    return { habits, groups, entries };
  }

  async start() {
    this.loadPending();
    try {
      const { user } = await api.me();
      this.set({ user, status: "loading" });
      await this.sync();
      this.set({ status: "ready" });
      window.clearInterval(this.timer);
      this.timer = window.setInterval(() => void this.sync(), POLL_MS);
      if (!this.wired) {
        this.wired = true;
        window.addEventListener("focus", () => void this.sync());
        document.addEventListener("visibilitychange", () => {
          if (document.visibilityState === "visible") void this.sync();
        });
      }
    } catch (e) {
      if (e instanceof ApiError && e.status === 401) {
        this.set({ status: "signedOut" });
        return;
      }
      // Keep the session: try again shortly, and as soon as the browser is back online.
      this.set({ status: "unreachable", error: (e as Error).message });
      window.clearTimeout(this.retryTimer);
      this.retryTimer = window.setTimeout(() => void this.retry(), UNREACHABLE_RETRY_MS);
      if (!this.wiredOnline) {
        this.wiredOnline = true;
        window.addEventListener("online", () => void this.retry());
      }
    }
  }

  /** Checks the session again after it couldn't be reached. */
  async retry() {
    if (this.snapshot.status !== "unreachable") return;
    window.clearTimeout(this.retryTimer);
    this.set({ status: "loading" });
    await this.start();
  }

  async signedIn(user: User) {
    this.records.clear();
    this.cursor = 0;
    this.set({ user, status: "loading", error: null });
    await this.start();
  }

  async signOut() {
    await api.signOut().catch(() => undefined);
    this.reset();
  }

  async deleteAccount() {
    await api.deleteAccount();
    this.reset();
  }

  private reset() {
    window.clearInterval(this.timer);
    this.records.clear();
    this.pending.clear();
    this.savePending();
    this.cursor = 0;
    this.set({ status: "signedOut", user: null, error: null, lastSyncedAt: 0 }, true);
  }

  /** Applies changes here at once and uploads them. */
  write(changes: Array<Pick<SyncRecord, "kind" | "id"> & { data: Record<string, unknown> | null }>) {
    const now = Date.now();
    for (const c of changes) {
      this.pending.set(key(c.kind, c.id), { kind: c.kind, id: c.id, updatedAt: now, deleted: c.data === null, data: c.data });
    }
    this.savePending();
    this.set({}, true);
    void this.sync();
  }

  /** One sync at a time; a request made while one runs triggers one more afterwards. */
  sync(): Promise<void> {
    if (this.running) {
      this.again = true;
      return this.running;
    }
    this.running = (async () => {
      do {
        this.again = false;
        await this.syncOnce();
      } while (this.again);
    })().finally(() => (this.running = null));
    return this.running;
  }

  private async syncOnce() {
    if (!this.snapshot.user) return;
    this.set({ syncing: true });
    try {
      await this.push();
      await this.pull();
      this.set({ syncing: false, error: null, lastSyncedAt: Date.now() }, true);
    } catch (e) {
      if (e instanceof ApiError && e.status === 401) {
        this.reset();
        this.set({ error: "You were signed out. Sign in again." });
        return;
      }
      this.set({ syncing: false, error: (e as Error).message });
    }
  }

  private async push() {
    while (this.pending.size) {
      const batch = [...this.pending.values()].slice(0, PUSH_BATCH);
      await api.push(batch);
      for (const sent of batch) {
        const k = key(sent.kind, sent.id);
        // Keep a change made while the upload was in flight.
        if (this.pending.get(k) === sent) {
          this.pending.delete(k);
          this.records.set(k, sent);
        }
      }
      this.savePending();
    }
  }

  private async pull() {
    let more = true;
    while (more) {
      let page;
      try {
        page = await api.pull(this.cursor);
      } catch (e) {
        if (!(e instanceof ApiError && e.status === 409)) throw e;
        // The account was reset under us: start over.
        this.records.clear();
        this.cursor = 0;
        continue;
      }
      for (const r of page.records) {
        const k = key(r.kind, r.id);
        const mine = this.pending.get(k);
        if (mine && mine.updatedAt > r.updatedAt) continue;
        this.pending.delete(k);
        this.records.set(k, r);
      }
      this.cursor = page.cursor;
      more = page.more;
    }
    this.savePending();
  }

  private loadPending() {
    try {
      const saved = JSON.parse(localStorage.getItem(PENDING_KEY) ?? "[]") as SyncRecord[];
      for (const r of saved) this.pending.set(key(r.kind, r.id), r);
    } catch {
      // Storage blocked or corrupt: start with nothing queued.
    }
  }

  private savePending() {
    try {
      localStorage.setItem(PENDING_KEY, JSON.stringify([...this.pending.values()]));
    } catch {
      // Storage blocked: changes still upload while the tab is open.
    }
  }
}

export const store = new SyncStore();

export function useStore(): Snapshot {
  return useSyncExternalStore(store.subscribe, store.getSnapshot);
}
