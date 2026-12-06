/** Helpers shared by the sharing, backup and account routes. */

export interface Env {
  DB: D1Database;
  /** Per-IP burst limiter. Optional so a copy deployed without it still works. */
  BURST?: RateLimit;
  /** "off" disables the per-IP and global caps, for local testing only. */
  RATE_LIMITS?: string;
  /** OAuth client ids whose Google ID tokens may sign in, comma-separated. Unset turns sign-in off. */
  GOOGLE_CLIENT_ID?: string;
  /** Where Google's signing keys are fetched from. Only the smoke test overrides it. */
  GOOGLE_JWKS_URL?: string;
}

export const HOUR_MS = 60 * 60 * 1000;
export const DAY_MS = 24 * HOUR_MS;

export class HttpError extends Error {
  constructor(readonly status: number, readonly code: string, message: string, readonly retryAfterSec?: number) {
    super(message);
  }
}

export function tooMany(retryAfterMs: number, message = "Too many requests. Try again later."): HttpError {
  return new HttpError(429, "rate_limited", message, Math.max(1, Math.ceil(retryAfterMs / 1000)));
}

export function json(body: unknown, status = 200, headers: Record<string, string> = {}): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: { "content-type": "application/json; charset=utf-8", "cache-control": "no-store", ...headers },
  });
}

export function randomToken(bytes = 32): string {
  const buf = crypto.getRandomValues(new Uint8Array(bytes));
  return btoa(String.fromCharCode(...buf)).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
}

export async function sha256(text: string): Promise<string> {
  const digest = await crypto.subtle.digest("SHA-256", new TextEncoder().encode(text));
  return [...new Uint8Array(digest)].map((b) => b.toString(16).padStart(2, "0")).join("");
}

export function bearerOrNull(req: Request): string | null {
  return /^Bearer\s+(\S+)$/i.exec(req.headers.get("authorization") ?? "")?.[1] ?? null;
}

export function bearer(req: Request): string {
  const token = bearerOrNull(req);
  if (!token) throw new HttpError(401, "unauthorized", "Missing bearer token.");
  return token;
}

/** Reads at most [maxBytes] of the body, stopping as soon as it goes over rather than buffering it all. */
export async function readBody(req: Request, maxBytes: number): Promise<string> {
  const tooLarge = () => new HttpError(413, "too_large", "Request body is too large.");
  if (Number(req.headers.get("content-length") ?? 0) > maxBytes) throw tooLarge();
  if (!req.body) return "";
  const reader = req.body.getReader();
  const chunks: Uint8Array[] = [];
  let total = 0;
  for (;;) {
    const { done, value } = await reader.read();
    if (done) break;
    total += value.byteLength;
    if (total > maxBytes) {
      await reader.cancel();
      throw tooLarge();
    }
    chunks.push(value);
  }
  const all = new Uint8Array(total);
  let offset = 0;
  for (const c of chunks) {
    all.set(c, offset);
    offset += c.byteLength;
  }
  return new TextDecoder().decode(all);
}

export async function readJson(req: Request, maxBytes: number): Promise<Record<string, unknown>> {
  const text = await readBody(req, maxBytes);
  let body: unknown;
  try {
    body = JSON.parse(text);
  } catch {
    throw new HttpError(400, "bad_json", "Request body must be JSON.");
  }
  if (typeof body !== "object" || body === null || Array.isArray(body)) {
    throw new HttpError(400, "bad_json", "Request body must be a JSON object.");
  }
  return body as Record<string, unknown>;
}

export function clientIp(req: Request): string {
  return req.headers.get("cf-connecting-ip") ?? "unknown";
}

/**
 * Counts one request against [key] in a fixed window and rejects it past [limit]. One row write.
 * IPs are hashed first so the table never holds a raw address.
 */
export async function hit(env: Env, key: string, [limit, windowMs]: readonly [number, number]): Promise<void> {
  if (env.RATE_LIMITS === "off") return;
  const now = Date.now();
  // The window's start time, so the cron can clear old rows whatever their window length.
  const window = Math.floor(now / windowMs) * windowMs;
  const row = await env.DB.prepare(
    `INSERT INTO rate_limits (key, window, count) VALUES (?, ?, 1)
     ON CONFLICT(key) DO UPDATE SET
       count = CASE WHEN window = excluded.window THEN count + 1 ELSE 1 END,
       window = excluded.window
     RETURNING count`,
  ).bind(key, window).first<{ count: number }>();
  if ((row?.count ?? 0) > limit) throw tooMany(window + windowMs - now);
}

export async function hitPerIp(env: Env, req: Request, name: string, cap: readonly [number, number]): Promise<void> {
  if (env.RATE_LIMITS === "off") return;
  await hit(env, `${name}:${(await sha256(clientIp(req))).slice(0, 32)}`, cap);
}
