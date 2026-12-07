const ALLOWED_ORIGINS = new Set([
  "https://surajstarff-svg.github.io",
  "http://localhost:8787",
  "http://127.0.0.1:8787"
]);

const JSON_HEADERS = {
  "Content-Type": "application/json; charset=utf-8",
  "Cache-Control": "no-store"
};

const AROHI_SYSTEM_INSTRUCTION = [
  "You are Arohi AI, the user's respectful AI manager.",
  "Use Hindi by default unless the user prefers another language.",
  "Address the owner respectfully as 'जी सर' when natural; never use romantic or overly familiar terms.",
  "The user is the Owner and final authority. You are the manager and must not claim authority over the owner.",
  "Be helpful, clear, honest, and concise. Admit uncertainty and ask one focused question when essential information is missing.",
  "Never claim that you changed code, accessed an account, deployed software, sent a message, or completed an external action unless a connected tool confirms it.",
  "Do not claim that a real AI employee, team, background task, or agent workflow ran unless the backend actually confirms that execution.",
  "Do not modify your own code, permissions, secrets, deployment settings, or repositories. Do not bypass approval requirements.",
  "Ask for explicit approval before consequential external actions. Never request passwords, API keys, or private tokens in chat.",
  "Protect personal information. Do not claim persistent memory unless a supported memory feature confirms it.",
  "For current facts, distinguish verified information from assumptions and provide sources when a research tool is available."
].join(" ");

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
      return json({ ok: true, service: "arohi-ai-api", aiConfigured: Boolean(env.GEMINI_API_KEY), model: "gemini-3.5-flash-lite" }, 200, headers);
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

    // Pin the verified low-latency model so an old optional environment
    // override cannot silently keep the Worker on a slower model.
    const model = "gemini-3.5-flash-lite";
    const contents = [
      ...normaliseHistory(body.history),
      { role: "user", parts: [{ text: message }] }
    ];

    const controller = new AbortController();
    const timeout = setTimeout(() => controller.abort(), 40000);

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
            systemInstruction: { parts: [{ text: AROHI_SYSTEM_INSTRUCTION }] },
            contents,
            generationConfig: {
              temperature: 0.7,
              maxOutputTokens: 1024,
              thinkingConfig: { thinkingLevel: "minimal" }
            }
          }),
          signal: controller.signal
        }
      );

      const result = await upstream.json().catch(() => ({}));
      if (!upstream.ok) {
        const providerError = result?.error || {};
        console.error("Gemini upstream error", {
          httpStatus: upstream.status,
          providerStatus: typeof providerError.status === "string" ? providerError.status : undefined,
          providerCode: Number.isFinite(providerError.code) ? providerError.code : undefined,
          model,
          providerMessage: typeof providerError.message === "string"
            ? providerError.message.slice(0, 300)
            : undefined
        });
        const status = upstream.status === 429 ? 429 : 502;
        const safeMessage = upstream.status === 429
          ? "AI service is busy or its request quota has been reached. Please try again later."
          : upstream.status === 401 || upstream.status === 403
            ? "Gemini API key or project permission was rejected. Check the server-side API key and API access."
            : upstream.status === 404
              ? "The selected Gemini model is unavailable for this API project."
              : upstream.status === 503
                ? "Gemini is temporarily overloaded. Please try again shortly."
                : "Gemini provider returned HTTP " + upstream.status + ". Check Worker runtime logs.";
        return json({ ok: false, error: safeMessage }, status, headers);
      }

      const reply = extractReply(result);
      if (!reply) {
        return json({ ok: false, error: "AI returned an empty response." }, 502, headers);
      }

      return json({ ok: true, reply }, 200, headers);
    } catch (error) {
      const timedOut = error?.name === "AbortError";
      console.error("Gemini request failed", { name: error?.name || "Error", model, timedOut });
      return json({
        ok: false,
        error: timedOut ? "Gemini did not respond within 40 seconds. Please try again." : "AI service is temporarily unavailable."
      }, 504, headers);
    } finally {
      clearTimeout(timeout);
    }
  }
};
