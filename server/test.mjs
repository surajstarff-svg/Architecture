import test from "node:test";
import assert from "node:assert/strict";
import worker from "./worker.js";

test("health reports missing D1 without exposing secrets", async () => {
  const res = await worker.fetch(new Request("https://example.test/health"), {});
  assert.equal(res.status, 200);
  assert.deepEqual(await res.json(), { ok: true, service: "suraj-rud-ff-api", databaseConfigured: false });
});
test("unknown route returns JSON 404", async () => {
  const res = await worker.fetch(new Request("https://example.test/not-found"), { DB: {} });
  assert.equal(res.status, 404);
  assert.equal((await res.json()).ok, false);
});
test("admin route rejects missing admin key", async () => {
  const res = await worker.fetch(new Request("https://example.test/api/admin/claims"), { DB: {}, ADMIN_API_KEY: "a".repeat(40) });
  assert.equal(res.status, 403);
});
test("player private route rejects missing bearer token", async () => {
  const res = await worker.fetch(new Request("https://example.test/api/player/me"), { DB: { prepare() { throw new Error("must not query unauthenticated DB"); } } });
  assert.equal(res.status, 401);
});