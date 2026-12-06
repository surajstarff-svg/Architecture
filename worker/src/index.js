const ALLOWED_ORIGINS = new Set([
  "https://surajstarff-svg.github.io",
  "http://localhost:8787",
  "http://127.0.0.1:8787"
]);

const JSON_HEADERS = {
  "Content-Type": "application/json; charset=utf-8",
  "Cache-Control": "no-store"
};

function json(data, status = 200, extraHeaders = {}) {
  return new Response(JSON.stringify(data), {
    status,
    headers: { ...JSON_HEADERS, ...extraHeaders }
  });
}

function corsHeaders(request) {
  const origin = request.headers.get("Origin");
  const headers = {
    "Access-Control-Allow-Methods": "GET, POST, OPTIONS",
    "Access-Control-Allow-Headers": "Content-Type",
    "Access-Control-Max-Age": "86400",
    "Vary": "Origin"
  };

  if (origin && ALLOWED_ORIGINS.has(origin)) {
    headers["Access-Control-Allow-Origin"] = origin;
  }
  return headers;
}

function extractReply(payload) {
  const parts = payload?.candidates?.[0]?.content?.parts;
  if (!Array.isArray(parts)) return "";
  return parts.map(part => typeof part?.text === "string" ? part.text : "").join("").trim();
}

function normaliseHistory(history) {
  if (!Array.isArray(history)) return [];
  return history.slice(-10).flatMap(item => {
    if (!item || typeof item.text !== "string") return [];
    const text = item.text.trim();
    if (!text || text.length > 8000) return [];
    const role = item.role === "model" ? "model" : item.role === "user" ? "user" : null;
    return role ? [{ role, parts: [{ text }] }] : [];
  });
}

async function readBodyWithLimit(request, maxBytes) {
  if (!request.body) return "";
  const reader = request.body.getReader();
  const chunks = [];
  let total = 0;

  try {
    while (true) {
      const { done, value } = await reader.read();
      if (done) break;
      total += value.byteLength;
      if (total > maxBytes) {
        await reader.cancel("Request body too large");
        throw new Error("Request too large");
      }
      chunks.push(value);
    }
  } finally {
    reader.releaseLock();
  }

  const bytes = new Uint8Array(total);
  let offset = 0;
  for (const chunk of chunks) {
    bytes.set(chunk, offset);
    offset += chunk.byteLength;
  }
  return new TextDecoder().decode(bytes);
}

export default {
  async fetch(request, env) {
    const headers = corsHeaders(request);
    const url = new URL(request.url);

    if (request.method === "OPTIONS") {
      return new Response(null, { status: 204, headers });
    }

    if (url.pathname === "/health" && request.method === "GET") {
      return json({ ok: true, service: "arohi-ai-api" }, 200, headers);
    }

    if (url.pathname !== "/api/chat") {
      return json({ ok: false, error: "Not found" }, 404, headers);
    }

    if (request.method !== "POST") {
      return json({ ok: false, error: "Method not allowed" }, 405, {
        ...headers,
        Allow: "POST, OPTIONS"
      });
    }

    const maxRequestBytes = 20000;
    const contentLengthHeader = request.headers.get("Content-Length");
    if (contentLengthHeader !== null) {
      const contentLength = Number(contentLengthHeader);
      if (Number.isFinite(contentLength) && contentLength > maxRequestBytes) {
        return json({ ok: false, error: "Request too large" }, 413, headers);
      }
    }

    const contentType = request.headers.get("Content-Type") || "";
    if (!contentType.toLowerCase().startsWith("application/json")) {
      return json({ ok: false, error: "Content-Type must be application/json" }, 415, headers);
    }

    let rawBody;
    try {
      rawBody = await readBodyWithLimit(request, maxRequestBytes);
    } catch (error) {
      if (error?.message === "Request too large") {
        return json({ ok: false, error: "Request too large" }, 413, headers);
      }
      return json({ ok: false, error: "Invalid request body" }, 400, headers);
    }

    let body;
    try {
      body = JSON.parse(rawBody);
    } catch {
      return json({ ok: false, error: "Invalid JSON request" }, 400, headers);
    }

    const message = typeof body?.message === "string" ? body.message.trim() : "";
    if (!message) {
      return json({ ok: false, error: "Message is required" }, 400, headers);
    }
    if (message.length > 8000) {
      return json({ ok: false, error: "Message is too long" }, 413, headers);
    }

    if (!env.GEMINI_API_KEY) {
      return json({ ok: false, error: "AI service is not configured" }, 503, headers);
    }

    const model = typeof env.GEMINI_MODEL === "string" && env.GEMINI_MODEL.trim()
      ? env.GEMINI_MODEL.trim()
      : "gemini-3.8-flash";
    const contents = [
      ...normaliseHistory(body.history),
      { role: "user", parts: [{ text: message }] }
    ];

    const controller = new AbortController();
    const timeout = setTimeout(() => controller.abort(), 25000);

    try {
      const upstream = await fetch(
        `https://generativelanguage.googleapis.com/v1beta/models/${encodeURIComponent(model)}:generateContent`,
        {
          method: "POST",
          headers: {
            "Content-Type": "application/json",
            "x-goog-api-key": env.GEMINI_API_KEY
          },
          body: JSON.stringify({
            contents,
            generationConfig: { temperature: 0.7, maxOutputTokens: 2048 }
          }),
          signal: controller.signal
        }
      );

      const result = await upstream.json().catch(() => ({}));
      if (!upstream.ok) {
        const status = upstream.status === 429 ? 429 : 502;
        return json({
          ok: false,
          error: upstream.status === 429
            ? "AI service is busy. Please try again shortly."
            : "AI service request failed."
        }, status, headers);
      }

      const reply = extractReply(result);
      if (!reply) {
        return json({ ok: false, error: "AI returned an empty response." }, 502, headers);
      }

      return json({ ok: true, reply }, 200, headers);
    } catch (error) {
      const timedOut = error?.name === "AbortError";
      return json({
        ok: false,
        error: timedOut ? "AI response timed out. Please try again." : "AI service is temporarily unavailable."
      }, 504, headers);
    } finally {
      clearTimeout(timeout);
    }
  }
};
