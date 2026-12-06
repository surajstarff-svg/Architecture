import test from "node:test";
import assert from "node:assert/strict";
import worker from "../worker/src/index.js";

test("health endpoint reports service status without exposing secrets", async () => {
  const response = await worker.fetch(new Request("https://example.test/health"), {});
  assert.equal(response.status, 200);
  assert.deepEqual(await response.json(), { ok: true, service: "arohi-ai-api" });
});

test("unknown routes return 404", async () => {
  const response = await worker.fetch(new Request("https://example.test/missing"), {});
  assert.equal(response.status, 404);
  assert.equal((await response.json()).ok, false);
});

test("chat rejects an empty message before calling the provider", async () => {
  const request = new Request("https://example.test/api/chat", {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ message: "   " })
  });
  const response = await worker.fetch(request, { GEMINI_API_KEY: "test-only" });
  assert.equal(response.status, 400);
  assert.equal((await response.json()).error, "Message is required");
});

test("chat does not work without a server-side API key", async () => {
  const request = new Request("https://example.test/api/chat", {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ message: "नमस्ते" })
  });
  const response = await worker.fetch(request, {});
  assert.equal(response.status, 503);
});
