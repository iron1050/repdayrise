// Serves Google's ID-token signing keys on http://127.0.0.1:8789/certs, for `npm run dev:mirror`.
// Wrangler's local runtime can't always reach the internet (its own DNS resolver trips on some networks),
// but it can reach this machine, and Node can reach Google.
import { createServer } from "node:http";

const GOOGLE = "https://www.googleapis.com/oauth2/v3/certs";

createServer(async (_req, res) => {
  try {
    const upstream = await fetch(GOOGLE);
    res.writeHead(upstream.status, { "content-type": "application/json", "cache-control": upstream.headers.get("cache-control") ?? "" });
    res.end(await upstream.text());
  } catch (e) {
    res.writeHead(502).end(String(e));
  }
}).listen(8789, "127.0.0.1", () => console.log("Mirroring Google's keys on http://127.0.0.1:8789/certs"));
