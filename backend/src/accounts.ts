/**
 * Accounts and sync.
 *
 * Signing in: a client gets an ID token from Google (Sign in with Google on the web, Credential
 * Manager on Android) and posts it here. The Worker checks Google's signature itself, then issues
 * its own random session token, of which only the SHA-256 is stored. The web app gets it as an
 * HttpOnly cookie; the phone gets it in the body and sends it as a bearer token.
 *
 * Sync: the server stores opaque records, each a (kind, id) pair with a JSON body and the client's
 * last-modified time. A newer updatedAt wins; ties keep what is already stored. Every accepted
 * write takes the user's next sequence number, so a client asks for "everything after N" and gets
 * other devices' changes in order. Deleting a record keeps a tombstone (data null) so the deletion
 * reaches other devices. The server never looks inside a record: the clients own its shape.
 */
import { DAY_MS, HOUR_MS, HttpError, bearerOrNull, hit, hitPerIp, json, randomToken, readJson, sha256, type Env } from "./common";

/** A session ends this long after it was last used. */
const SESSION_TTL_MS = 365 * DAY_MS;
/** How stale a session's last use may get before a request turns into a row write. */
const SESSION_TOUCH_MS = DAY_MS;
const COOKIE = "dayrise_session";
const KINDS = new Set(["habit", "entry", "group", "reminder"]);
const MAX_ID = 100;
const MAX_RECORD_BYTES = 16 * 1024;
/**
 * D1's free plan allows 50 queries per request, so pushes are capped by statement count, not
 * bytes alone: each statement upserts ROWS_PER_INSERT records within D1's 100 bound parameters.
 */
const MAX_CHANGES = 200;
const ROWS_PER_INSERT = 19;
const MAX_PUSH_BYTES = 1024 * 1024;
const PULL_LIMIT = 1000;
const GOOGLE_JWKS = "https://www.googleapis.com/oauth2/v3/certs";
const GOOGLE_ISSUERS = ["accounts.google.com", "https://accounts.google.com"];
const CAPS = {
  signInPerIp: [30, HOUR_MS],
  // A phone pushes at most every 15 s while in use; a first upload of years of history is a few hundred pushes.
  pushPerUser: [400, HOUR_MS],
} as const;

export const ACCOUNT_SCHEMA = [
  `CREATE TABLE IF NOT EXISTS users (
     id TEXT PRIMARY KEY,
     google_sub TEXT NOT NULL UNIQUE,
     email TEXT NOT NULL,
     name TEXT NOT NULL,
     seq INTEGER NOT NULL DEFAULT 0,
     created_at INTEGER NOT NULL
   )`,
  `CREATE TABLE IF NOT EXISTS sessions (
     token_hash TEXT PRIMARY KEY,
     user_id TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
     created_at INTEGER NOT NULL,
     last_used_at INTEGER NOT NULL
   )`,
  `CREATE INDEX IF NOT EXISTS sessions_user ON sessions(user_id)`,
  `CREATE INDEX IF NOT EXISTS sessions_used ON sessions(last_used_at)`,
  `CREATE TABLE IF NOT EXISTS records (
     user_id TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
     kind TEXT NOT NULL,
     id TEXT NOT NULL,
     data TEXT,
     updated_at INTEGER NOT NULL,
     seq INTEGER NOT NULL,
     PRIMARY KEY (user_id, kind, id)
   )`,
  `CREATE INDEX IF NOT EXISTS records_seq ON records(user_id, seq)`,
];

export function accountCleanup(env: Env, now: number): D1PreparedStatement[] {
  return [env.DB.prepare("DELETE FROM sessions WHERE last_used_at < ?").bind(now - SESSION_TTL_MS)];
}

interface User {
  id: string;
  email: string;
  name: string;
  seq: number;
  created_at: number;
}

function publicUser(u: User) {
  return { id: u.id, email: u.email, name: u.name, createdAt: u.created_at };
}

// ---- Google ID tokens ---------------------------------------------------------------------

type Jwk = JsonWebKey & { kid?: string };
let jwksCache: { url: string; keys: Jwk[]; expires: number } | null = null;

/** Google's public signing keys, cached for as long as Google's Cache-Control allows. */
async function googleKeys(env: Env, refresh: boolean): Promise<Jwk[]> {
  const url = env.GOOGLE_JWKS_URL || GOOGLE_JWKS;
  if (!refresh && jwksCache?.url === url && jwksCache.expires > Date.now()) return jwksCache.keys;
  const unavailable = () => new HttpError(503, "signin_unavailable", "Couldn't reach Google to check the sign-in. Try again in a moment.");
  let res: Response;
  try {
    res = await fetch(url);
  } catch (e) {
    console.error("Fetching Google's keys failed", e);
    throw unavailable();
  }
  if (!res.ok) {
    console.error(`Fetching Google's keys failed: ${res.status}`);
    throw unavailable();
  }
  const { keys } = await res.json<{ keys: Jwk[] }>();
  const maxAge = Number(/max-age=(\d+)/.exec(res.headers.get("cache-control") ?? "")?.[1] ?? 3600);
  jwksCache = { url, keys, expires: Date.now() + maxAge * 1000 };
  return keys;
}

function base64UrlBytes(s: string): Uint8Array {
  const bin = atob(s.replace(/-/g, "+").replace(/_/g, "/").padEnd(Math.ceil(s.length / 4) * 4, "="));
  return Uint8Array.from(bin, (c) => c.charCodeAt(0));
}

function base64UrlJson(s: string): Record<string, unknown> {
  const value: unknown = JSON.parse(new TextDecoder().decode(base64UrlBytes(s)));
  if (typeof value !== "object" || value === null) throw new Error("not an object");
  return value as Record<string, unknown>;
}

interface GoogleIdentity {
  sub: string;
  email: string;
  name: string;
}

async function verifyGoogleToken(env: Env, token: unknown): Promise<GoogleIdentity> {
  const audiences = (env.GOOGLE_CLIENT_ID ?? "").split(",").map((s) => s.trim()).filter(Boolean);
  if (!audiences.length) throw new HttpError(503, "signin_unavailable", "Sign-in isn't set up on this server.");
  const invalid = () => new HttpError(401, "bad_token", "Google sign-in didn't go through. Try again.");
  if (typeof token !== "string" || token.length > 4096) throw invalid();
  const parts = token.split(".");
  if (parts.length !== 3) throw invalid();
  let header: Record<string, unknown>;
  let claims: Record<string, unknown>;
  try {
    header = base64UrlJson(parts[0]);
    claims = base64UrlJson(parts[1]);
  } catch {
    throw invalid();
  }
  if (header.alg !== "RS256" || typeof header.kid !== "string") {
    console.warn("Google sign-in rejected: header");
    throw invalid();
  }
  // Google rotates its keys, so a key id we haven't seen means our copy is stale: fetch once more.
  const jwk = (await googleKeys(env, false)).find((k) => k.kid === header.kid)
    ?? (await googleKeys(env, true)).find((k) => k.kid === header.kid);
  if (!jwk) {
    console.warn("Google sign-in rejected: unknown key");
    throw invalid();
  }
  const key = await crypto.subtle.importKey("jwk", jwk, { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" }, false, ["verify"]);
  const signed = new TextEncoder().encode(`${parts[0]}.${parts[1]}`);
  let valid: boolean;
  try {
    valid = await crypto.subtle.verify("RSASSA-PKCS1-v1_5", key, base64UrlBytes(parts[2]), signed);
  } catch {
    throw invalid();
  }
  const nowSec = Date.now() / 1000;
  // Named so a failed sign-in logs which check it failed (never the token or the person's details).
  const failed = !valid ? "signature"
    : !GOOGLE_ISSUERS.includes(claims.iss as string) ? "issuer"
    : !audiences.includes(claims.aud as string) ? "audience"
    : !(typeof claims.exp === "number" && claims.exp > nowSec - 60) ? "expired"
    : !(typeof claims.sub === "string" && claims.sub.length > 0) ? "subject"
    : typeof claims.email !== "string" ? "email"
    : !(claims.email_verified === true || claims.email_verified === "true") ? "email_unverified"
    : null;
  if (failed) {
    console.warn(`Google sign-in rejected: ${failed}`);
    throw invalid();
  }
  return {
    sub: claims.sub as string,
    email: claims.email as string,
    name: typeof claims.name === "string" ? claims.name.slice(0, 80) : "",
  };
}

// ---- Sessions -----------------------------------------------------------------------------

function sessionCookie(token: string, maxAgeSec: number): string {
  return `${COOKIE}=${token}; Path=/; HttpOnly; Secure; SameSite=Lax; Max-Age=${maxAgeSec}`;
}

function cookieValue(req: Request, name: string): string | null {
  for (const part of (req.headers.get("cookie") ?? "").split(";")) {
    const [k, ...v] = part.trim().split("=");
    if (k === name) return v.join("=") || null;
  }
  return null;
}

/**
 * Cookies ride along on cross-site requests, so a cookie-authenticated write must come from our
 * own pages. Browsers send Sec-Fetch-Site; older ones only send Origin.
 */
function fromOwnSite(req: Request): boolean {
  const site = req.headers.get("sec-fetch-site");
  if (site) return site === "same-origin";
  return req.headers.get("origin") === new URL(req.url).origin;
}

interface Session extends User {
  tokenHash: string;
  viaCookie: boolean;
}

async function session(env: Env, req: Request, ctx: ExecutionContext): Promise<Session> {
  let token = bearerOrNull(req);
  const viaCookie = !token;
  if (!token) {
    token = cookieValue(req, COOKIE);
    if (token && req.method !== "GET" && !fromOwnSite(req)) {
      throw new HttpError(403, "cross_site", "Cross-site request refused.");
    }
  }
  if (!token) throw new HttpError(401, "unauthorized", "Sign in first.");
  const tokenHash = await sha256(token);
  const row = await env.DB.prepare(
    `SELECT u.id, u.email, u.name, u.seq, u.created_at, s.last_used_at
       FROM sessions s JOIN users u ON u.id = s.user_id
      WHERE s.token_hash = ?`,
  ).bind(tokenHash).first<User & { last_used_at: number }>();
  const now = Date.now();
  if (!row || now - row.last_used_at > SESSION_TTL_MS) {
    throw new HttpError(401, "unauthorized", "You've been signed out. Sign in again.");
  }
  if (now - row.last_used_at > SESSION_TOUCH_MS) {
    ctx.waitUntil(env.DB.prepare("UPDATE sessions SET last_used_at = ? WHERE token_hash = ?").bind(now, tokenHash).run());
  }
  return { ...row, tokenHash, viaCookie };
}

async function signInWithGoogle(env: Env, req: Request): Promise<Response> {
  const body = await readJson(req, 8192);
  await hitPerIp(env, req, "signin", CAPS.signInPerIp);
  const identity = await verifyGoogleToken(env, body.idToken);
  const now = Date.now();
  const user = await env.DB.prepare(
    `INSERT INTO users (id, google_sub, email, name, created_at) VALUES (?, ?, ?, ?, ?)
     ON CONFLICT(google_sub) DO UPDATE SET email = excluded.email, name = excluded.name
     RETURNING id, email, name, seq, created_at`,
  ).bind(crypto.randomUUID(), identity.sub, identity.email, identity.name, now).first<User>();
  if (!user) throw new Error("Creating the user returned no row.");
  const token = randomToken();
  await env.DB.prepare("INSERT INTO sessions (token_hash, user_id, created_at, last_used_at) VALUES (?, ?, ?, ?)")
    .bind(await sha256(token), user.id, now, now).run();
  // The web app never sees the token: it only lives in an HttpOnly cookie.
  if (body.client === "web") {
    return json({ user: publicUser(user) }, 200, { "set-cookie": sessionCookie(token, SESSION_TTL_MS / 1000) });
  }
  return json({ user: publicUser(user), token });
}

async function signOut(env: Env, req: Request, ctx: ExecutionContext): Promise<Response> {
  const s = await session(env, req, ctx);
  await env.DB.prepare("DELETE FROM sessions WHERE token_hash = ?").bind(s.tokenHash).run();
  return new Response(null, { status: 204, headers: { "set-cookie": sessionCookie("", 0) } });
}

async function deleteAccount(env: Env, req: Request, ctx: ExecutionContext): Promise<Response> {
  const s = await session(env, req, ctx);
  await env.DB.batch([
    env.DB.prepare("DELETE FROM records WHERE user_id = ?").bind(s.id),
    env.DB.prepare("DELETE FROM sessions WHERE user_id = ?").bind(s.id),
    env.DB.prepare("DELETE FROM users WHERE id = ?").bind(s.id),
  ]);
  return new Response(null, { status: 204, headers: { "set-cookie": sessionCookie("", 0) } });
}

// ---- Sync ---------------------------------------------------------------------------------

interface RecordRow {
  kind: string;
  id: string;
  data: string | null;
  updated_at: number;
  seq: number;
}

/**
 * Returns up to PULL_LIMIT records changed after `since`, oldest first. Keep calling with the
 * returned cursor while `more` is true. A cursor ahead of the server means the client's state
 * belongs to an account that no longer exists, so it gets 409 and should start again from 0.
 */
async function pull(env: Env, req: Request, ctx: ExecutionContext): Promise<Response> {
  const s = await session(env, req, ctx);
  const since = Number(new URL(req.url).searchParams.get("since") ?? 0);
  if (!Number.isSafeInteger(since) || since < 0) throw new HttpError(400, "bad_cursor", "since must be a cursor.");
  if (since > s.seq) throw new HttpError(409, "cursor_reset", "Sync from the start again.");
  const { results } = await env.DB.prepare(
    "SELECT kind, id, data, updated_at, seq FROM records WHERE user_id = ? AND seq > ? ORDER BY seq LIMIT ?",
  ).bind(s.id, since, PULL_LIMIT + 1).all<RecordRow>();
  const page = results.slice(0, PULL_LIMIT);
  return json({
    records: page.map((r) => ({
      kind: r.kind,
      id: r.id,
      updatedAt: r.updated_at,
      deleted: r.data === null,
      data: r.data === null ? null : JSON.parse(r.data),
    })),
    cursor: page.length ? page[page.length - 1].seq : since,
    more: results.length > PULL_LIMIT,
  });
}

interface Change {
  kind: string;
  id: string;
  data: string | null;
  updatedAt: number;
}

function parseChange(raw: unknown, now: number): Change {
  const bad = (why: string) => new HttpError(400, "bad_change", why);
  if (typeof raw !== "object" || raw === null || Array.isArray(raw)) throw bad("Each change must be an object.");
  const c = raw as Record<string, unknown>;
  if (typeof c.kind !== "string" || !KINDS.has(c.kind)) throw bad("Unknown record kind.");
  if (typeof c.id !== "string" || !c.id || c.id.length > MAX_ID) throw bad("A record id must be 1 to 100 characters.");
  if (typeof c.updatedAt !== "number" || !Number.isSafeInteger(c.updatedAt) || c.updatedAt <= 0) {
    throw bad("updatedAt must be epoch milliseconds.");
  }
  let data: string | null = null;
  if (c.deleted !== true) {
    if (typeof c.data !== "object" || c.data === null || Array.isArray(c.data)) throw bad("data must be an object.");
    data = JSON.stringify(c.data);
    if (data.length > MAX_RECORD_BYTES) throw bad("A record is too large.");
  }
  // A phone with its clock far ahead would otherwise win every conflict for as long as it's wrong.
  return { kind: c.kind, id: c.id, data, updatedAt: Math.min(c.updatedAt, now) };
}

/**
 * Applies a batch of changes in one transaction. It doesn't return a cursor: another device may
 * have written in between, so the client pulls from its last pull cursor afterwards, and gets its
 * own changes back along with theirs.
 */
async function push(env: Env, req: Request, ctx: ExecutionContext): Promise<Response> {
  const s = await session(env, req, ctx);
  const body = await readJson(req, MAX_PUSH_BYTES);
  if (!Array.isArray(body.changes)) throw new HttpError(400, "bad_change", "changes must be an array.");
  if (body.changes.length > MAX_CHANGES) {
    throw new HttpError(413, "too_many_changes", `Send at most ${MAX_CHANGES} changes at a time.`);
  }
  const now = Date.now();
  const changes = body.changes.map((c) => parseChange(c, now));
  if (!changes.length) return json({ applied: 0 });
  await hit(env, `sync:${s.id}`, CAPS.pushPerUser);

  // The first statement reserves seq numbers (old+1 … old+n); each row then takes
  // new - offset, counting down, so later changes in the batch get later numbers.
  const n = changes.length;
  const statements = [env.DB.prepare("UPDATE users SET seq = seq + ? WHERE id = ?").bind(n, s.id)];
  for (let start = 0; start < n; start += ROWS_PER_INSERT) {
    const chunk = changes.slice(start, start + ROWS_PER_INSERT);
    const params: unknown[] = [s.id];
    const rows = chunk.map((c, i) => {
      const p = params.length + 1;
      params.push(c.kind, c.id, c.data, c.updatedAt, n - 1 - (start + i));
      return `(?1, ?${p}, ?${p + 1}, ?${p + 2}, ?${p + 3}, (SELECT seq FROM users WHERE id = ?1) - ?${p + 4})`;
    });
    statements.push(env.DB.prepare(
      `INSERT INTO records (user_id, kind, id, data, updated_at, seq) VALUES ${rows.join(", ")}
       ON CONFLICT(user_id, kind, id) DO UPDATE SET data = excluded.data, updated_at = excluded.updated_at, seq = excluded.seq
       WHERE excluded.updated_at > records.updated_at`,
    ).bind(...params));
  }
  const results = await env.DB.batch(statements);
  const applied = results.slice(1).reduce((sum, r) => sum + (r.meta.changes ?? 0), 0);
  return json({ applied });
}

// ---- Routing ------------------------------------------------------------------------------

/** Handles /v1/auth, /v1/me and /v1/sync. Returns null for every other path. */
export async function routeAccounts(req: Request, env: Env, ctx: ExecutionContext, parts: string[]): Promise<Response | null> {
  const [, resource, action] = parts;
  const method = req.method;
  if (resource === "auth" && parts.length === 3 && method === "POST") {
    if (action === "google") return signInWithGoogle(env, req);
    if (action === "signout") return signOut(env, req, ctx);
  }
  if (resource === "me" && parts.length === 2) {
    if (method === "GET") return json({ user: publicUser(await session(env, req, ctx)) });
    if (method === "DELETE") return deleteAccount(env, req, ctx);
  }
  if (resource === "sync" && parts.length === 2) {
    if (method === "GET") return pull(env, req, ctx);
    if (method === "POST") return push(env, req, ctx);
  }
  return null;
}
