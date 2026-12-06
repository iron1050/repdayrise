/** The backend's account and sync endpoints. The session is an HttpOnly cookie, so requests carry no token. */

export interface User {
  id: string;
  email: string;
  name: string;
  createdAt: number;
}

export type Kind = "group" | "habit" | "reminder" | "entry";

export interface SyncRecord {
  kind: Kind;
  id: string;
  updatedAt: number;
  deleted: boolean;
  data: Record<string, unknown> | null;
}

export class ApiError extends Error {
  constructor(readonly status: number, message: string) {
    super(message);
  }
}

async function call<T>(method: string, path: string, body?: unknown): Promise<T> {
  let res: Response;
  try {
    res = await fetch(path, {
      method,
      credentials: "same-origin",
      headers: body === undefined ? {} : { "content-type": "application/json" },
      body: body === undefined ? undefined : JSON.stringify(body),
    });
  } catch {
    throw new ApiError(0, "Couldn't reach Dayrise. Check your connection.");
  }
  if (res.status === 204) return undefined as T;
  const data = await res.json().catch(() => null);
  if (!res.ok) throw new ApiError(res.status, data?.message ?? `Something went wrong (${res.status}).`);
  return data as T;
}

export const api = {
  signIn: (idToken: string) => call<{ user: User }>("POST", "/v1/auth/google", { idToken, client: "web" }),
  me: () => call<{ user: User }>("GET", "/v1/me"),
  signOut: () => call<void>("POST", "/v1/auth/signout"),
  deleteAccount: () => call<void>("DELETE", "/v1/me"),
  pull: (since: number) => call<{ records: SyncRecord[]; cursor: number; more: boolean }>("GET", `/v1/sync?since=${since}`),
  push: (changes: SyncRecord[]) => call<{ applied: number }>("POST", "/v1/sync", { changes }),
};
