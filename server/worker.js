const HEADERS = { "content-type": "application/json; charset=utf-8", "cache-control": "no-store" };
const json = (data, status = 200) => new Response(JSON.stringify(data), { status, headers: HEADERS });
const id = (prefix) => prefix + "_" + Array.from(crypto.getRandomValues(new Uint8Array(16)), b => b.toString(16).padStart(2, "0")).join("");
const hash = async (value) => {
  const bytes = await crypto.subtle.digest("SHA-256", new TextEncoder().encode(value));
  return Array.from(new Uint8Array(bytes), b => b.toString(16).padStart(2, "0")).join("");
};
const text = (v, max) => typeof v === "string" ? v.trim().slice(0, max) : "";
const cors = (request) => {
  const origin = request.headers.get("Origin");
  const headers = {
    "Access-Control-Allow-Methods": "GET, POST, OPTIONS",
    "Access-Control-Allow-Headers": "Content-Type, Authorization, X-Admin-Key",
    "Access-Control-Max-Age": "86400",
    "Vary": "Origin"
  };
  // Native Android clients do not depend on browser CORS. For browser tools,
  // permit only the configured origin; otherwise keep the API usable by app clients.
  const allowedOrigins = new Set(["https://surajstarff-svg.github.io", "http://localhost:8787", "http://127.0.0.1:8787"]);
  if (origin && allowedOrigins.has(origin)) headers["Access-Control-Allow-Origin"] = origin;
  return headers;
};
const response = (request, data, status = 200) => {
  const h = cors(request);
  return new Response(JSON.stringify(data), { status, headers: { ...HEADERS, ...h } });
};
async function body(request, max = 5000) {
  const raw = await request.text();
  if (raw.length > max) return null;
  try { return JSON.parse(raw); } catch { return null; }
}
async function player(request, env) {
  const auth = request.headers.get("Authorization") || "";
  if (!auth.startsWith("Bearer ")) return null;
  const token = auth.slice(7).trim();
  if (token.length < 32 || token.length > 200) return null;
  return env.DB.prepare("SELECT id,nickname,ff_uid,points FROM players WHERE token_hash=? AND disabled=0")
    .bind(await hash(token)).first();
}
async function admin(request, env) {
  const supplied = request.headers.get("X-Admin-Key") || "";
  if (!env.ADMIN_API_KEY || supplied.length < 24 || supplied.length > 200) return false;
  return (await hash(supplied)) === (await hash(env.ADMIN_API_KEY));
}
function validDate(value) {
  if (typeof value !== "string" || value.length > 40) return false;
  return Number.isFinite(Date.parse(value));
}
export default {
  async fetch(request, env) {
    const url = new URL(request.url);
    if (request.method === "OPTIONS") return new Response(null, { status: 204, headers: cors(request) });
    if (url.pathname === "/health" && request.method === "GET") {
      return response(request, { ok: true, service: "suraj-rud-ff-api", databaseConfigured: !!env.DB });
    }
    if (!env.DB) return response(request, { ok: false, error: "Database is not configured." }, 503);

    if (url.pathname === "/api/player/register" && request.method === "POST") {
      const data = await body(request);
      const nickname = text(data?.nickname, 40);
      const ffUid = text(data?.ffUid, 20);
      if (nickname.length < 2 || !/^\d{5,20}$/.test(ffUid)) return response(request, { ok: false, error: "Valid nickname and 5–20 digit Free Fire UID are required." }, 400);
      const existing = await env.DB.prepare("SELECT id FROM players WHERE ff_uid=?").bind(ffUid).first();
      if (existing) return response(request, { ok: false, error: "This Free Fire UID is already registered." }, 409);
      const token = id("player");
      const playerId = id("usr");
      try {
        await env.DB.prepare("INSERT INTO players (id,nickname,ff_uid,token_hash) VALUES (?,?,?,?)")
          .bind(playerId, nickname, ffUid, await hash(token)).run();
      } catch (_) { return response(request, { ok: false, error: "Registration failed. Please try again." }, 409); }
      return response(request, { ok: true, player: { id: playerId, nickname, ffUid, points: 0 }, token }, 201);
    }

    if (url.pathname === "/api/player/me" && request.method === "GET") {
      const p = await player(request, env);
      return p ? response(request, { ok: true, player: p }) : response(request, { ok: false, error: "Sign-in required." }, 401);
    }

    if (url.pathname === "/api/matches" && request.method === "GET") {
      const rows = await env.DB.prepare(
        "SELECT m.id,m.title,m.mode,m.starts_at AS startsAt,m.slots,m.status,COUNT(e.player_id) AS joined FROM matches m LEFT JOIN match_entries e ON e.match_id=m.id WHERE m.status IN ('open','full','live') GROUP BY m.id ORDER BY m.starts_at LIMIT 100"
      ).all();
      return response(request, { ok: true, matches: rows.results || [] });
    }

    const joinMatch = url.pathname.match(/^\/api\/matches\/([A-Za-z0-9_-]{1,100})\/join$/);
    if (joinMatch && request.method === "POST") {
      const p = await player(request, env);
      if (!p) return response(request, { ok: false, error: "Sign-in required." }, 401);
      const match = await env.DB.prepare("SELECT id,slots,status FROM matches WHERE id=?").bind(joinMatch[1]).first();
      if (!match || match.status !== "open") return response(request, { ok: false, error: "Match is not open." }, 409);
      // Conditional INSERT keeps capacity enforcement inside one database statement.
      const inserted = await env.DB.prepare(
        "INSERT INTO match_entries (match_id,player_id) SELECT ?,? WHERE EXISTS (SELECT 1 FROM matches WHERE id=? AND status='open' AND (SELECT COUNT(*) FROM match_entries WHERE match_id=?) < slots)"
      ).bind(match.id,p.id,match.id,match.id).run();
      if (!inserted.meta || inserted.meta.changes !== 1) return response(request, { ok: false, error: "Match is full or no longer open." }, 409);
      const count = await env.DB.prepare("SELECT COUNT(*) AS n FROM match_entries WHERE match_id=?").bind(match.id).first();
      if ((count?.n || 0) >= match.slots) await env.DB.prepare("UPDATE matches SET status='full' WHERE id=? AND status='open'").bind(match.id).run();
      return response(request, { ok: true, joined: true });
    }

    const roomInfo = url.pathname.match(/^\\/api\\/matches\\/([A-Za-z0-9_-]{1,100})\\/room$/);
    if (roomInfo && request.method === "GET") {
      const p = await player(request, env);
      if (!p) return response(request, { ok: false, error: "Sign-in required." }, 401);
      const joined = await env.DB.prepare("SELECT 1 AS yes FROM match_entries WHERE match_id=? AND player_id=?").bind(roomInfo[1], p.id).first();
      if (!joined) return response(request, { ok: false, error: "Join this match first." }, 403);
      const room = await env.DB.prepare("SELECT room_id AS roomId,room_password AS roomPassword,status FROM matches WHERE id=?").bind(roomInfo[1]).first();
      if (!room) return response(request, { ok: false, error: "Match not found." }, 404);
      if (!room.roomId || !room.roomPassword) return response(request, { ok: false, error: "Room details are not published yet." }, 404);
      return response(request, { ok: true, room });
    }

    if (url.pathname === "/api/leaderboard" && request.method === "GET") {
      const rows = await env.DB.prepare("SELECT nickname,points FROM players WHERE disabled=0 ORDER BY points DESC, nickname ASC LIMIT 50").all();
      return response(request, { ok: true, leaderboard: rows.results || [] });
    }

    if (url.pathname === "/api/claims" && request.method === "POST") {
      const p = await player(request, env);
      if (!p) return response(request, { ok: false, error: "Sign-in required." }, 401);
      const data = await body(request);
      const note = text(data?.note, 500);
      if (note.length < 5) return response(request, { ok: false, error: "Please enter a note of at least 5 characters." }, 400);
      const claimId = id("claim");
      await env.DB.prepare("INSERT INTO claim_requests (id,player_id,note) VALUES (?,?,?)").bind(claimId, p.id, note).run();
      return response(request, { ok: true, claim: { id: claimId, status: "pending" }, message: "Your support request has been recorded. This is not a cash withdrawal or payment request." }, 201);
    }

    if (url.pathname.startsWith("/api/admin/")) {
      if (request.method !== "GET" && request.method !== "POST") return response(request, { ok: false, error: "Method not allowed." }, 405);
      if (!(await admin(request, env))) return response(request, { ok: false, error: "Admin authorization required." }, 403);

      if (url.pathname === "/api/admin/matches" && request.method === "POST") {
        const data = await body(request);
        const title = text(data?.title, 80), mode = text(data?.mode, 10), startsAt = data?.startsAt, slots = Number(data?.slots);
        if (title.length < 3 || !["Solo","Duo","Squad"].includes(mode) || !validDate(startsAt) || !Number.isInteger(slots) || slots < 2 || slots > 100) {
          return response(request, { ok: false, error: "Valid title, mode, start time and 2–100 slots are required." }, 400);
        }
        const matchId = id("match");
        await env.DB.prepare("INSERT INTO matches (id,title,mode,starts_at,slots) VALUES (?,?,?,?,?)").bind(matchId,title,mode,new Date(startsAt).toISOString(),slots).run();
        return response(request, { ok: true, matchId }, 201);
      }

      const room = url.pathname.match(/^\/api\/admin\/matches\/([A-Za-z0-9_-]{1,100})\/room$/);
      if (room && request.method === "POST") {
        const data = await body(request);
        const roomId = text(data?.roomId, 40), password = text(data?.roomPassword, 40);
        if (!roomId || !password) return response(request, { ok: false, error: "Room ID and password are required." }, 400);
        await env.DB.prepare("UPDATE matches SET room_id=?,room_password=? WHERE id=? AND status IN ('open','full','live')").bind(roomId,password,room[1]).run();
        return response(request, { ok: true });
      }

      const result = url.pathname.match(/^\/api\/admin\/matches\/([A-Za-z0-9_-]{1,100})\/result$/);
      if (result && request.method === "POST") {
        const data = await body(request);
        const ffUid = text(data?.ffUid, 20), delta = Number(data?.points), reason = text(data?.reason, 160);
        if (!/^\d{5,20}$/.test(ffUid) || !Number.isInteger(delta) || delta < 0 || delta > 10000 || reason.length < 3) return response(request, { ok: false, error: "Valid player UID, 0–10000 points and reason required." }, 400);
        const match = await env.DB.prepare("SELECT id FROM matches WHERE id=?").bind(result[1]).first();
        const p = await env.DB.prepare("SELECT id FROM players WHERE ff_uid=? AND disabled=0").bind(ffUid).first();
        if (!match || !p) return response(request, { ok: false, error: "Match or player not found." }, 404);
        const entry = await env.DB.prepare("SELECT player_id FROM match_entries WHERE match_id=? AND player_id=?").bind(match.id,p.id).first();
        if (!entry) return response(request, { ok: false, error: "Player did not join this match." }, 409);
        await env.DB.batch([
          env.DB.prepare("INSERT INTO point_events (id,player_id,delta,reason) VALUES (?,?,?,?)").bind(id("pts"),p.id,delta,reason),
          env.DB.prepare("UPDATE players SET points=points+? WHERE id=?").bind(delta,p.id)
        ]);
        return response(request, { ok: true, awarded: delta });
      }

      const matchState = url.pathname.match(/^\\/api\\/admin\\/matches\\/([A-Za-z0-9_-]{1,100})\\/status$/);
      if (matchState && request.method === "POST") {
        const data = await body(request);
        const status = text(data?.status, 20);
        if (!["open","live","completed","cancelled"].includes(status)) return response(request, { ok: false, error: "Invalid match status." }, 400);
        const result = await env.DB.prepare("UPDATE matches SET status=? WHERE id=? RETURNING id").bind(status,matchState[1]).first();
        if (!result) return response(request, { ok: false, error: "Match not found." }, 404);
        return response(request, { ok: true, status });
      }

      if (url.pathname === "/api/admin/claims" && request.method === "GET") {
        const rows = await env.DB.prepare("SELECT c.id,p.nickname,p.ff_uid,c.note,c.status,c.created_at AS createdAt FROM claim_requests c JOIN players p ON p.id=c.player_id ORDER BY c.created_at DESC LIMIT 100").all();
        return response(request, { ok: true, claims: rows.results || [] });
      }
      const claimStatus = url.pathname.match(/^\/api\/admin\/claims\/([A-Za-z0-9_-]{1,100})$/);
      if (claimStatus && request.method === "POST") {
        const data = await body(request);
        const status = text(data?.status, 20);
        if (!["reviewed","closed"].includes(status)) return response(request, { ok: false, error: "Status must be reviewed or closed." }, 400);
        await env.DB.prepare("UPDATE claim_requests SET status=?,admin_note=? WHERE id=?").bind(status,text(data?.adminNote,300),claimStatus[1]).run();
        return response(request, { ok: true });
      }
      return response(request, { ok: false, error: "Admin route not found." }, 404);
    }
    return response(request, { ok: false, error: "Route not found." }, 404);
  }
};