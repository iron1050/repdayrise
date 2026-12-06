// End-to-end check of a running backend: node scripts/smoke.mjs [baseUrl]
// The account and sync checks need the server from `npm run dev:smoke`, which trusts the test
// signing key served below instead of Google's. Against any other server they are skipped.
import { createServer } from "node:http";
import { generateKeyPairSync, sign } from "node:crypto";

const base = (process.argv[2] ?? "http://localhost:8787").replace(/\/+$/, "");
let failed = 0;

const { publicKey, privateKey } = generateKeyPairSync("rsa", { modulusLength: 2048 });
const KID = "smoke-key";
const jwks = createServer((_req, res) => {
  res.setHeader("content-type", "application/json");
  res.end(JSON.stringify({ keys: [{ ...publicKey.export({ format: "jwk" }), kid: KID, alg: "RS256", use: "sig" }] }));
}).listen(8788, "127.0.0.1");

const b64 = (v) => Buffer.from(typeof v === "string" ? v : JSON.stringify(v)).toString("base64url");
function idToken(claims, { key = privateKey, kid = KID } = {}) {
  const now = Math.floor(Date.now() / 1000);
  const head = `${b64({ alg: "RS256", kid, typ: "JWT" })}.${b64({
    iss: "https://accounts.google.com", aud: "smoke-client", sub: "smoke-user", email: "smoke@example.com",
    email_verified: true, name: "Smoke Tester", iat: now, exp: now + 3600, ...claims,
  })}`;
  return `${head}.${sign("sha256", Buffer.from(head), key).toString("base64url")}`;
}

async function call(method, path, { token, body, headers } = {}) {
  const res = await fetch(base + path, {
    method,
    headers: {
      ...(body ? { "content-type": "application/json" } : {}),
      ...(token ? { authorization: `Bearer ${token}` } : {}),
      ...headers,
    },
    body: body ? JSON.stringify(body) : undefined,
  });
  const text = await res.text();
  let data = null;
  try { data = text ? JSON.parse(text) : null; } catch { data = text; }
  return { status: res.status, data, etag: res.headers.get("etag"), cookie: res.headers.get("set-cookie") };
}

function check(label, ok, detail = "") {
  if (!ok) failed++;
  console.log(`${ok ? "ok  " : "FAIL"} ${label}${ok ? "" : "  " + detail}`);
}

const created = await call("POST", "/v1/shares", { body: { name: "  Smoke   Owner " } });
check("create share", created.status === 201 && /^[A-Z2-9]{5}-[A-Z2-9]{5}$/.test(created.data.code), JSON.stringify(created));
const { id, token: owner, code } = created.data;

const snapshot = { schema: 1, habits: [{ id: 1, name: "Read" }], entries: { 1: { 20000: 1 } } };
const pub = await call("PUT", `/v1/shares/${id}`, { token: owner, body: { snapshot } });
check("publish snapshot", pub.status === 200 && pub.data.version === 1, JSON.stringify(pub));

check("publish rejects wrong token", (await call("PUT", `/v1/shares/${id}`, { token: "nope", body: { snapshot } })).status === 401);
check("publish rejects non-object snapshot", (await call("PUT", `/v1/shares/${id}`, { token: owner, body: { snapshot: [1] } })).status === 400);
check("join rejects unknown code", (await call("POST", "/v1/join", { body: { code: "AAAAA-AAAAA", name: "x" } })).status === 404);
check("join rejects blank name", (await call("POST", "/v1/join", { body: { code, name: "   " } })).status === 400);

const joined = await call("POST", "/v1/join", { body: { code: code.toLowerCase().replace("-", " "), name: "Partner" } });
check("join with sloppy code", joined.status === 201 && joined.data.ownerName === "Smoke Owner", JSON.stringify(joined));
const partner = joined.data.token;

const feed = await call("GET", "/v1/feed", { token: partner });
check("feed returns snapshot", feed.status === 200 && feed.data.snapshot.habits[0].name === "Read" && feed.data.version === 1, JSON.stringify(feed));
check("feed honours etag", (await call("GET", "/v1/feed", { token: partner, headers: { "if-none-match": feed.etag } })).status === 304);
check("feed rejects owner token", (await call("GET", "/v1/feed", { token: owner })).status === 401);

await call("PUT", `/v1/shares/${id}`, { token: owner, body: { snapshot, name: "Renamed" } });
const feed2 = await call("GET", "/v1/feed", { token: partner, headers: { "if-none-match": feed.etag } });
check("feed changes after republish", feed2.status === 200 && feed2.data.version === 2 && feed2.data.ownerName === "Renamed", JSON.stringify(feed2));

const status = await call("GET", `/v1/shares/${id}`, { token: owner });
check("owner sees partner", status.status === 200 && status.data.subscribers.length === 1 && status.data.subscribers[0].name === "Partner", JSON.stringify(status));

const rotated = await call("POST", `/v1/shares/${id}/rotate-code`, { token: owner });
check("rotate code", rotated.status === 200 && rotated.data.code !== code);
check("old code stops working", (await call("POST", "/v1/join", { body: { code, name: "Late" } })).status === 404);
check("existing partner survives rotation", (await call("GET", "/v1/feed", { token: partner })).status === 200);

const second = await call("POST", "/v1/join", { body: { code: rotated.data.code, name: "Second" } });
check("unsubscribe", (await call("DELETE", "/v1/feed", { token: second.data.token })).status === 204);
check("unsubscribed token is dead", (await call("GET", "/v1/feed", { token: second.data.token })).status === 401);

const removed = await call("DELETE", `/v1/shares/${id}/subscribers/${status.data.subscribers[0].id}`, { token: owner });
check("owner removes partner", removed.status === 204);
check("removed partner is locked out", (await call("GET", "/v1/feed", { token: partner })).status === 401);

const third = await call("POST", "/v1/join", { body: { code: rotated.data.code, name: "Third" } });
check("delete share", (await call("DELETE", `/v1/shares/${id}`, { token: owner })).status === 204);
check("deleting a share ends subscriptions", (await call("GET", "/v1/feed", { token: third.data.token })).status === 401);
check("deleted share is gone", (await call("GET", `/v1/shares/${id}`, { token: owner })).status === 401);

const big = await call("POST", "/v1/shares", { body: { name: "Big" } });
const huge = { blob: "x".repeat(300 * 1024) };
check("oversized snapshot rejected", (await call("PUT", `/v1/shares/${big.data.id}`, { token: big.data.token, body: { snapshot: huge } })).status === 413);
await call("DELETE", `/v1/shares/${big.data.id}`, { token: big.data.token });

// ---- Cloud backup ----
const backup = await call("POST", "/v1/backups");
check("create backup", backup.status === 201 && /^([A-Z2-9]{5}-){5}[A-Z2-9]{5}$/.test(backup.data.code), JSON.stringify(backup));
const rc = backup.data.code;
const data = { app: "dayrise", version: 1, habits: [{ id: 1, name: "Read" }], entries: [[1, 20000, 1]], groups: [], reminders: [] };

const empty = await call("GET", "/v1/backups", { token: rc });
check("new backup is empty", empty.status === 200 && empty.data.version === 0 && empty.data.data === null, JSON.stringify(empty));
const w1 = await call("PUT", "/v1/backups", { token: rc, body: { data, baseVersion: 0 } });
check("write backup", w1.status === 200 && w1.data.version === 1, JSON.stringify(w1));
const r1 = await call("GET", "/v1/backups", { token: rc.toLowerCase() });
check("read backup with lower-case code", r1.status === 200 && r1.data.data.habits[0].name === "Read" && r1.data.version === 1, JSON.stringify(r1));
check("backup honours etag", (await call("GET", "/v1/backups", { token: rc, headers: { "if-none-match": r1.etag } })).status === 304);
check("backup rejects wrong code", (await call("GET", "/v1/backups", { token: "A".repeat(30) })).status === 401);
check("backup rejects share token", (await call("GET", "/v1/backups", { token: owner })).status === 401);
const fast = await call("PUT", "/v1/backups", { token: rc, body: { data, baseVersion: 1 } });
check("backup write throttled", fast.status === 429, JSON.stringify(fast));
console.log("     (waiting out the 10 s write throttle)");
await new Promise((r) => setTimeout(r, 10_500));
check("backup rejects stale baseVersion", (await call("PUT", "/v1/backups", { token: rc, body: { data, baseVersion: 0 } })).status === 409);
check("backup rejects non-dayrise data", (await call("PUT", "/v1/backups", { token: rc, body: { data: { app: "other" } } })).status === 400);
check("backup rejects oversized data", (await call("PUT", "/v1/backups", { token: rc, body: { data: { app: "dayrise", blob: "x".repeat(1100 * 1024) } } })).status === 413);
const w2 = await call("PUT", "/v1/backups", { token: rc, body: { data } });
check("forced write without baseVersion", w2.status === 200 && w2.data.version === 2, JSON.stringify(w2));
check("delete backup", (await call("DELETE", "/v1/backups", { token: rc })).status === 204);
check("deleted backup is gone", (await call("GET", "/v1/backups", { token: rc })).status === 401);

check("invite page renders", (await fetch(`${base}/j/${rotated.data.code}`)).status === 200);
check("unknown route is 404", (await call("GET", "/v1/nope")).status === 404);

// ---- Accounts and sync ----
const signIn = await call("POST", "/v1/auth/google", { body: { idToken: idToken({}) } });
if (signIn.status === 503 || (signIn.status === 401 && signIn.data?.error === "bad_token")) {
  console.log("skip account checks (start the server with `npm run dev:smoke` to run them)");
} else {
  check("sign in with Google", signIn.status === 200 && signIn.data.token && signIn.data.user.email === "smoke@example.com", JSON.stringify(signIn));
  const phone = signIn.data.token;
  // Start from an empty account whatever earlier runs left behind.
  await call("DELETE", "/v1/me", { token: phone });
  const fresh = await call("POST", "/v1/auth/google", { body: { idToken: idToken({}) } });
  const app = fresh.data.token;
  check("deleting the account ends its sessions", (await call("GET", "/v1/me", { token: phone })).status === 401);
  check("me", (await call("GET", "/v1/me", { token: app })).data?.user?.name === "Smoke Tester");

  check("rejects a token signed by another key",
    (await call("POST", "/v1/auth/google", { body: { idToken: idToken({}, { key: generateKeyPairSync("rsa", { modulusLength: 2048 }).privateKey }) } })).status === 401);
  check("rejects another app's token", (await call("POST", "/v1/auth/google", { body: { idToken: idToken({ aud: "someone-else" }) } })).status === 401);
  check("rejects an expired token", (await call("POST", "/v1/auth/google", { body: { idToken: idToken({ exp: Math.floor(Date.now() / 1000) - 600 }) } })).status === 401);
  check("rejects an unverified email", (await call("POST", "/v1/auth/google", { body: { idToken: idToken({ email_verified: false }) } })).status === 401);
  check("rejects a forged issuer", (await call("POST", "/v1/auth/google", { body: { idToken: idToken({ iss: "evil.example" }) } })).status === 401);
  check("sync needs a session", (await call("GET", "/v1/sync")).status === 401);

  const web = await call("POST", "/v1/auth/google", { body: { idToken: idToken({}), client: "web" } });
  const cookie = /dayrise_session=([^;]+)/.exec(web.cookie ?? "")?.[1];
  check("web sign-in sets an HttpOnly cookie and hides the token",
    web.status === 200 && !web.data.token && cookie && /HttpOnly/.test(web.cookie) && /SameSite=Lax/.test(web.cookie), JSON.stringify(web));
  const viaCookie = { cookie: `dayrise_session=${cookie}` };
  check("cookie reads work", (await call("GET", "/v1/me", { headers: viaCookie })).status === 200);
  check("cross-site cookie writes are refused",
    (await call("POST", "/v1/sync", { headers: { ...viaCookie, "sec-fetch-site": "cross-site" }, body: { changes: [] } })).status === 403);
  check("same-site cookie writes work",
    (await call("POST", "/v1/sync", { headers: { ...viaCookie, "sec-fetch-site": "same-origin" }, body: { changes: [] } })).status === 200);

  const t0 = Date.now() - 60_000;
  const p1 = await call("POST", "/v1/sync", { token: app, body: { changes: [
    { kind: "habit", id: "h1", updatedAt: t0, data: { name: "Read" } },
    { kind: "entry", id: "h1:20000", updatedAt: t0, data: { value: 1 } },
  ] } });
  check("push", p1.status === 200 && p1.data.applied === 2, JSON.stringify(p1));
  const all = await call("GET", "/v1/sync?since=0", { headers: viaCookie });
  check("another device pulls the changes", all.status === 200 && all.data.records.length === 2 && all.data.records[0].data.name === "Read" && !all.data.more, JSON.stringify(all));
  const cursor = all.data.cursor;

  const stale = await call("POST", "/v1/sync", { token: app, body: { changes: [{ kind: "habit", id: "h1", updatedAt: t0 - 1000, data: { name: "Old" } }] } });
  check("older change loses", stale.data.applied === 0, JSON.stringify(stale));
  const newer = await call("POST", "/v1/sync", { headers: { ...viaCookie, "sec-fetch-site": "same-origin" }, body: { changes: [
    { kind: "habit", id: "h1", updatedAt: t0 + 1000, data: { name: "Read more" } },
    { kind: "entry", id: "h1:20000", updatedAt: t0 + 1000, deleted: true },
  ] } });
  check("newer change and delete win", newer.data.applied === 2, JSON.stringify(newer));
  const delta = await call("GET", `/v1/sync?since=${cursor}`, { token: app });
  const byId = Object.fromEntries((delta.data.records ?? []).map((r) => [r.id, r]));
  check("pull returns only what changed", delta.data.records?.length === 2 && byId.h1.data.name === "Read more" && byId["h1:20000"].deleted && byId["h1:20000"].data === null, JSON.stringify(delta));
  check("pull is empty when up to date", (await call("GET", `/v1/sync?since=${delta.data.cursor}`, { token: app })).data.records.length === 0);
  check("cursor from the future is reset", (await call("GET", `/v1/sync?since=${delta.data.cursor + 100}`, { token: app })).status === 409);
  check("clock far ahead is clamped", (await call("POST", "/v1/sync", { token: app, body: { changes: [
    { kind: "group", id: "g1", updatedAt: Date.now() + 365 * 86_400_000, data: { name: "Future" } },
  ] } })).data.applied === 1);
  const fixed = await call("POST", "/v1/sync", { token: app, body: { changes: [{ kind: "group", id: "g1", updatedAt: Date.now() + 1000, data: { name: "Now" } }] } });
  check("a correct clock can overwrite it later", fixed.data.applied === 1, JSON.stringify(fixed));

  const many = Array.from({ length: 200 }, (_, i) => ({ kind: "entry", id: `h1:${30000 + i}`, updatedAt: t0, data: { value: i } }));
  check("push of 200 changes", (await call("POST", "/v1/sync", { token: app, body: { changes: many } })).data.applied === 200);
  check("push over the cap is refused", (await call("POST", "/v1/sync", { token: app, body: { changes: [...many, many[0]] } })).status === 413);
  check("unknown kind is refused", (await call("POST", "/v1/sync", { token: app, body: { changes: [{ kind: "secrets", id: "x", updatedAt: t0, data: {} }] } })).status === 400);
  const page = await call("GET", "/v1/sync?since=0", { token: app });
  check("pull returns records in order", page.data.records.length === 203 && page.data.records.every((r, i, a) => i === 0 || r.id !== a[i - 1].id), JSON.stringify(page.data).slice(0, 200));

  check("sign out", (await call("POST", "/v1/auth/signout", { token: app })).status === 204);
  check("signed-out token is dead", (await call("GET", "/v1/sync?since=0", { token: app })).status === 401);
  check("other sessions survive sign out", (await call("GET", "/v1/me", { headers: viaCookie })).status === 200);
  check("delete account", (await call("DELETE", "/v1/me", { headers: { ...viaCookie, "sec-fetch-site": "same-origin" } })).status === 204);
  const again = await call("POST", "/v1/auth/google", { body: { idToken: idToken({}) } });
  check("a deleted account comes back empty", (await call("GET", "/v1/sync?since=0", { token: again.data.token })).data.records.length === 0);
  await call("DELETE", "/v1/me", { token: again.data.token });
}

jwks.close();
console.log(failed ? `\n${failed} check(s) failed` : "\nAll checks passed");
process.exit(failed ? 1 : 0);
