import test from "node:test";
import assert from "node:assert/strict";
import worker from "../worker/src/index.js";

test("health endpoint reports safe service and configuration diagnostics without exposing secrets", async () => {
  const response = await worker.fetch(new Request("https://example.test/health"), {});
  assert.equal(response.status, 200);
  const body = await response.json();
  assert.equal(body.ok, true);
  assert.equal(body.service, "arohi-ai-api");
  assert.equal(body.aiConfigured, false);
  assert.equal(body.databaseConfigured, false);
  assert.equal(body.visionModelConfigured, false);
  assert.equal(body.model, "gemini-3.5-flash-lite");
  assert.equal(body.visionModel, "gemini-2.5-flash");
  assert.equal(JSON.stringify(body).includes("test-only-secret"), false);
});

test("health endpoint reports configured bindings and model names without exposing key values", async () => {
  const response = await worker.fetch(new Request("https://example.test/health"), {
    GEMINI_API_KEY: "test-only-secret",
    GEMINI_MODEL: "gemini-test-chat",
    GEMINI_VISION_MODEL: "gemini-test-vision",
    DB: {}
  });
  assert.equal(response.status, 200);
  const body = await response.json();
  assert.equal(body.aiConfigured, true);
  assert.equal(body.databaseConfigured, true);
  assert.equal(body.visionModelConfigured, true);
  assert.equal(body.model, "gemini-test-chat");
  assert.equal(body.visionModel, "gemini-test-vision");
  assert.equal(JSON.stringify(body).includes("test-only-secret"), false);
});

test("unknown routes return 404", async () => {
  const response = await worker.fetch(new Request("https://example.test/missing"), {});
  assert.equal(response.status, 404);
  assert.equal((await response.json()).ok, false);
});

test("chat rejects non-JSON content types", async () => {
  const request = new Request("https://example.test/api/chat", {
    method: "POST",
    headers: { "Content-Type": "text/plain" },
    body: "hello"
  });
  const response = await worker.fetch(request, { GEMINI_API_KEY: "test-only" });
  assert.equal(response.status, 415);
  assert.equal((await response.json()).error, "Content-Type must be application/json");
});

test("chat rejects an oversized body even when Content-Length is absent", async () => {
  const request = new Request("https://example.test/api/chat", {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ message: "a".repeat(20001) })
  });
  const response = await worker.fetch(request, { GEMINI_API_KEY: "test-only" });
  assert.equal(response.status, 413);
  assert.equal((await response.json()).error, "Request too large");
});

test("chat rejects malformed JSON with a controlled client error", async () => {
  const request = new Request("https://example.test/api/chat", {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: "{not-json"
  });
  const response = await worker.fetch(request, { GEMINI_API_KEY: "test-only" });
  assert.equal(response.status, 400);
  assert.equal((await response.json()).error, "Invalid JSON request");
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

test("chat preserves the client contract and keeps the API key server-side", async () => {
  const originalFetch = globalThis.fetch;
  let captured;
  globalThis.fetch = async (url, options) => {
    captured = { url: String(url), options };
    return new Response(JSON.stringify({
      candidates: [{ content: { parts: [{ text: "नमस्ते सूरज" }] } }]
    }), { status: 200, headers: { "Content-Type": "application/json" } });
  };

  try {
    const request = new Request("https://example.test/api/chat", {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        "Origin": "https://surajstarff-svg.github.io"
      },
      body: JSON.stringify({
        message: "नमस्ते",
        history: [{ role: "user", text: "पहले का सवाल" }, { role: "model", text: "पहला जवाब" }]
      })
    });
    const response = await worker.fetch(request, {
      GEMINI_API_KEY: "test-secret"
    });
    const result = await response.json();

    assert.equal(response.status, 200);
    assert.deepEqual(result, { ok: true, reply: "नमस्ते सूरज" });
    assert.equal(response.headers.get("Access-Control-Allow-Origin"), "https://surajstarff-svg.github.io");
    assert.equal(captured.url, "https://generativelanguage.googleapis.com/v1beta/models/gemini-3.5-flash-lite:generateContent");
    assert.equal(captured.options.headers["x-goog-api-key"], "test-secret");
    const sent = JSON.parse(captured.options.body);
    assert.match(sent.systemInstruction.parts[0].text, /AI manager/);
    assert.match(sent.systemInstruction.parts[0].text, /final authority/);
    assert.match(sent.systemInstruction.parts[0].text, /Never claim/);
    assert.equal(sent.contents.length, 3);
    assert.equal(sent.contents[0].role, "user");
    assert.equal(sent.contents[1].role, "model");
    assert.equal(sent.contents[2].parts[0].text, "नमस्ते");
    assert.equal(sent.generationConfig.thinkingConfig.thinkingLevel, "minimal");
    assert.equal(sent.generationConfig.maxOutputTokens, 1024);
    assert.equal(JSON.stringify(result).includes("test-secret"), false);
  } finally {
    globalThis.fetch = originalFetch;
  }
});

test("session and Owner controls reject requests without a device token", async () => {
  const db = { prepare() { return { bind() { return this; }, first: async () => null }; } };
  const session = await worker.fetch(new Request("https://example.test/api/session"), { DB: db });
  assert.equal(session.status, 401);
  const admin = await worker.fetch(new Request("https://example.test/api/admin/users"), { DB: db });
  assert.equal(admin.status, 403);
});

test("new tester registration rejects an invalid or reused invitation", async () => {
  const db = { prepare() { return { bind() { return this; }, first: async () => null }; } };
  const response = await worker.fetch(new Request("https://example.test/api/register", {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ displayName: "Tester", inviteCode: "not-valid" })
  }), { DB: db });
  assert.equal(response.status, 401);
  assert.match((await response.json()).error, /invalid|expired|already used/i);
});

test("cloud memory reads are scoped to the authenticated tenant ID", async () => {
  const { createHash } = await import("node:crypto");
  const tokens = ["private-user-one", "private-user-two"];
  const owners = ["tenant_one", "tenant_two"];
  const tokenHashes = new Map(tokens.map((token, i) => [
    createHash("sha256").update(token).digest("hex"),
    { id: "device_" + i, owner_id: owners[i] }
  ]));
  const memoryOwners = [];
  const db = {
    prepare(sql) {
      let args = [];
      return {
        bind(...values) { args = values; return this; },
        async first() {
          if (sql.includes("FROM arohi_devices")) return tokenHashes.get(args[0]) || null;
          return null;
        },
        async all() {
          if (sql.includes("FROM arohi_memory")) memoryOwners.push(args[0]);
          return { results: [] };
        }
      };
    }
  };
  for (const token of tokens) {
    const response = await worker.fetch(new Request("https://example.test/api/memory", {
      headers: { Authorization: "Bearer " + token }
    }), { DB: db });
    assert.equal(response.status, 200);
  }
  assert.deepEqual(memoryOwners, owners);
});


test("Owner can generate invitation batches larger than the original five-user test batch", async () => {
  const { createHash } = await import("node:crypto");
  const token = "primary-owner-test-token";
  const tokenHash = createHash("sha256").update(token).digest("hex");
  const db = {
    prepare(sql) {
      let args = [];
      return {
        bind(...values) { args = values; return this; },
        async first() {
          if (sql.includes("FROM arohi_devices")) return args[0] === tokenHash ? { id: "owner-device", owner_id: "primary-owner" } : null;
          return null;
        },
        async run() { return { success: true }; }
      };
    }
  };
  const response = await worker.fetch(new Request("https://example.test/api/admin/invites", {
    method: "POST",
    headers: { "Content-Type": "application/json", Authorization: "Bearer " + token },
    body: JSON.stringify({ count: 9 })
  }), { DB: db });
  const result = await response.json();
  assert.equal(response.status, 201);
  assert.equal(result.invites.length, 9);
});

test("employee, task and app approval APIs require a signed-in tenant", async () => {
  const db = { prepare() { return { bind() { return this; }, first: async () => null }; } };
  for (const path of ["/api/employees", "/api/tasks", "/api/action-approvals"]) {
    const response = await worker.fetch(new Request("https://example.test" + path), { DB: db });
    assert.equal(response.status, 401, path + " must reject anonymous requests");
  }
});

test("employee and task records are disabled until Owner enables the employee beta", async () => {
  const { createHash } = await import("node:crypto");
  const token = "tester-token";
  const tokenHash = createHash("sha256").update(token).digest("hex");
  const db = {
    prepare(sql) {
      let args = [];
      return {
        bind(...values) { args = values; return this; },
        async first() {
          if (sql.includes("FROM arohi_devices")) return args[0] === tokenHash ? { id: "tester-device", owner_id: "tenant_test" } : null;
          return null;
        },
        async all() { return { results: [] }; }
      };
    }
  };
  const response = await worker.fetch(new Request("https://example.test/api/employees", {
    headers: { Authorization: "Bearer " + token }
  }), { DB: db });
  assert.equal(response.status, 403);
});


test("signed-in tenant can execute its queued Gemini task and save the result", async () => {
  const { createHash } = await import("node:crypto");
  const token = "employee-run-test-token";
  const tokenHash = createHash("sha256").update(token).digest("hex");
  const writes = [];
  const db = {
    prepare(sql) {
      let args = [];
      return {
        bind(...values) { args = values; return this; },
        async first() {
          if (sql.includes("FROM arohi_devices")) return args[0] === tokenHash ? { id: "device-one", owner_id: "tenant-one" } : null;
          if (sql.includes("UPDATE arohi_tasks SET status = 'in_progress'")) return args[0] === "task-one" && args[1] === "tenant-one" ? { task_id: "task-one", employee_id: null, title: "सारांश बनाओ", details: "इस विषय का छोटा सारांश बनाओ" } : null;
          if (sql.includes("FROM arohi_permission_grants")) return { grant_id: "grant-ai-text", limits_json: "{}" };
          if (sql.includes("SELECT status FROM arohi_tasks")) return null;
          return null;
        },
        async all() { return { results: [{ feature_key: "employee_beta", enabled: 1 }] }; },
        async run() { writes.push({ sql, args }); return { success: true }; }
      };
    }
  };
  const originalFetch = globalThis.fetch;
  let called = false;
  globalThis.fetch = async (url, options) => {
    called = true;
    assert.match(String(url), /generativelanguage.googleapis.com/);
    assert.equal(options.headers["x-goog-api-key"], "server-only-test-key");
    return new Response(JSON.stringify({ candidates: [{ content: { parts: [{ text: "यह तैयार सारांश है।" }] } }] }), { status: 200 });
  };
  try {
    const response = await worker.fetch(new Request("https://example.test/api/tasks/run", {
      method: "POST",
      headers: { "Content-Type": "application/json", Authorization: "Bearer " + token },
      body: JSON.stringify({ taskId: "task-one" })
    }), { DB: db, GEMINI_API_KEY: "server-only-test-key" });
    const result = await response.json();
    assert.equal(response.status, 200);
    assert.equal(result.execution, "gemini_task_completed");
    assert.equal(result.task.result, "यह तैयार सारांश है।");
    assert.equal(called, true);
    assert.ok(writes.some(x => x.sql.includes("status = 'completed'") && x.args[0] === "यह तैयार सारांश है।"));
    assert.ok(writes.some(x => x.sql.includes("task.completed")));
    assert.equal(JSON.stringify(result).includes("server-only-test-key"), false);
  } finally {
    globalThis.fetch = originalFetch;
  }
});

test("Gemini task execution cannot claim a task from another tenant", async () => {
  const { createHash } = await import("node:crypto");
  const token = "other-tenant-token";
  const tokenHash = createHash("sha256").update(token).digest("hex");
  const db = {
    prepare(sql) {
      let args = [];
      return {
        bind(...values) { args = values; return this; },
        async first() {
          if (sql.includes("FROM arohi_devices")) return args[0] === tokenHash ? { id: "device-two", owner_id: "tenant-two" } : null;
          if (sql.includes("FROM arohi_permission_grants")) return { grant_id: "grant-ai-text" };
          return null;
        },
        async all() { return { results: [{ feature_key: "employee_beta", enabled: 1 }] }; }
      };
    }
  };
  const response = await worker.fetch(new Request("https://example.test/api/tasks/run", {
    method: "POST",
    headers: { "Content-Type": "application/json", Authorization: "Bearer " + token },
    body: JSON.stringify({ taskId: "tenant-one-task" })
  }), { DB: db, GEMINI_API_KEY: "unused-test-key" });
  assert.equal(response.status, 404);
  assert.equal((await response.json()).ok, false);
});


test("only the primary CEO identity can approve a request from any tenant", async () => {
  const { createHash } = await import("node:crypto");
  const ownerToken = "global-ceo-approval-token";
  const tenantToken = "ordinary-tenant-token";
  const hashes = new Map([
    [createHash("sha256").update(ownerToken).digest("hex"), { id: "owner-device", owner_id: "primary-owner" }],
    [createHash("sha256").update(tenantToken).digest("hex"), { id: "tenant-device", owner_id: "tenant-a" }]
  ]);
  const writes = [];
  const db = {
    prepare(sql) {
      let args = [];
      return {
        bind(...values) { args = values; return this; },
        async first() {
          if (sql.includes("FROM arohi_devices")) return hashes.get(args[0]) || null;
          if (sql.includes("FROM arohi_action_approvals WHERE action_id")) return { owner_id: "tenant-a", expires_at: new Date(Date.now() + 60000).toISOString(), parameters_hash: "hash-test" };
          if (sql.includes("UPDATE arohi_action_approvals")) return { action_id: "act-1" };
          return null;
        },
        async all() {
          if (sql.includes("SELECT feature_key, enabled")) return { results: [{ feature_key: "app_control", enabled: 1 }] };
          if (sql.includes("FROM arohi_action_approvals ORDER BY")) return { results: [{ action_id: "act-1", owner_id: "tenant-a", action_type: "post", status: "pending" }] };
          return { results: [] };
        },
        async run() { writes.push({ sql, args }); return { success: true }; }
      };
    }
  };
  const denied = await worker.fetch(new Request("https://example.test/api/action-approvals/decision", {
    method: "POST",
    headers: { "Content-Type": "application/json", Authorization: "Bearer " + tenantToken },
    body: JSON.stringify({ actionId: "act-1", decision: "approved" })
  }), { DB: db });
  assert.equal(denied.status, 403);

  const list = await worker.fetch(new Request("https://example.test/api/action-approvals", {
    headers: { Authorization: "Bearer " + ownerToken }
  }), { DB: db });
  const listed = await list.json();
  assert.equal(list.status, 200);
  assert.equal(listed.ownerReview, true);
  assert.equal(listed.approvals[0].owner_id, "tenant-a");

  const approved = await worker.fetch(new Request("https://example.test/api/action-approvals/decision", {
    method: "POST",
    headers: { "Content-Type": "application/json", Authorization: "Bearer " + ownerToken },
    body: JSON.stringify({ actionId: "act-1", decision: "approved" })
  }), { DB: db });
  const decision = await approved.json();
  assert.equal(approved.status, 200);
  assert.equal(decision.tenantId, "tenant-a");
  assert.equal(decision.execution, "approval_record_only_no_external_action_executed");
  assert.ok(writes.some(x => x.args[1] === "tenant-a" && x.args[3] === "action.approved"));
});

test("CEO Emergency Stop is global and blocks a tenant task before calling Gemini", async () => {
  const { createHash } = await import("node:crypto");
  const token = "emergency-stop-tenant-token";
  const tokenHash = createHash("sha256").update(token).digest("hex");
  let providerCalled = false;
  const db = {
    prepare(sql) {
      let args = [];
      return {
        bind(...values) { args = values; return this; },
        async first() {
          if (sql.includes("FROM arohi_devices")) return args[0] === tokenHash ? { id: "tenant-device", owner_id: "tenant-a" } : null;
          if (sql.includes("feature_key = 'emergency_stop'")) return { enabled: 1 };
          return null;
        },
        async all() { return { results: [{ feature_key: "employee_beta", enabled: 1 }] }; }
      };
    }
  };
  const originalFetch = globalThis.fetch;
  globalThis.fetch = async () => { providerCalled = true; throw new Error("Gemini must not be called while stopped"); };
  try {
    const response = await worker.fetch(new Request("https://example.test/api/tasks/run", {
      method: "POST",
      headers: { "Content-Type": "application/json", Authorization: "Bearer " + token },
      body: JSON.stringify({ taskId: "task-blocked" })
    }), { DB: db, GEMINI_API_KEY: "server-only-test-key" });
    assert.equal(response.status, 423);
    assert.match((await response.json()).error, /Emergency Stop/);
    assert.equal(providerCalled, false);
  } finally {
    globalThis.fetch = originalFetch;
  }
});

test("only the primary CEO identity can activate or clear Emergency Stop", async () => {
  const { createHash } = await import("node:crypto");
  const token = "emergency-stop-owner-token";
  const tokenHash = createHash("sha256").update(token).digest("hex");
  const writes = [];
  const db = {
    prepare(sql) {
      let args = [];
      return {
        bind(...values) { args = values; return this; },
        async first() {
          if (sql.includes("FROM arohi_devices")) return args[0] === tokenHash ? { id: "owner-device", owner_id: "primary-owner" } : null;
          return null;
        },
        async run() { writes.push({ sql, args }); return { success: true }; }
      };
    }
  };
  const response = await worker.fetch(new Request("https://example.test/api/admin/emergency-stop", {
    method: "POST",
    headers: { "Content-Type": "application/json", Authorization: "Bearer " + token },
    body: JSON.stringify({ enabled: true })
  }), { DB: db });
  assert.equal(response.status, 200);
  assert.equal((await response.json()).emergencyStop, true);
  assert.ok(writes.some(x => x.sql.includes("emergency_stop") && x.args[0] === 1));
  assert.ok(writes.some(x => x.args[1] === "company.emergency_stop.activated"));
});


test("GEMINI_KEY legacy server binding is accepted without exposing its value", async () => {
  const response = await worker.fetch(new Request("https://example.test/health"), {
    GEMINI_KEY: "server-only-alias-test"
  });
  assert.equal(response.status, 200);
  assert.equal((await response.json()).aiConfigured, true);
});

test("global Emergency Stop also blocks new chat requests", async () => {
  const db = {
    prepare(sql) {
      return {
        bind() { return this; },
        async first() {
          if (sql.includes("feature_key = 'emergency_stop'")) return { enabled: 1 };
          return null;
        }
      };
    }
  };
  let providerCalled = false;
  const originalFetch = globalThis.fetch;
  globalThis.fetch = async () => { providerCalled = true; throw new Error("Provider must remain unused"); };
  try {
    const response = await worker.fetch(new Request("https://example.test/api/chat", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ message: "नमस्ते" })
    }), { DB: db, GEMINI_API_KEY: "server-only" });
    assert.equal(response.status, 423);
    assert.match((await response.json()).error, /Emergency Stop/);
    assert.equal(providerCalled, false);
  } finally {
    globalThis.fetch = originalFetch;
  }
});

test("CEO can activate permanent scoped permissions once and revoke them", async () => {
  const { createHash } = await import("node:crypto");
  const token = "ceo-permission-center-token";
  const tokenHash = createHash("sha256").update(token).digest("hex");
  const grants = [];
  const writes = [];
  const db = {
    prepare(sql) {
      let args = [];
      return {
        bind(...values) { args = values; return this; },
        async first() {
          if (sql.includes("FROM arohi_devices")) return args[0] === tokenHash ? { id: "owner-device", owner_id: "primary-owner" } : null;
          if (sql.includes("UPDATE arohi_permission_grants")) {
            const index = grants.findIndex(x => x.grant_id === args[0] && !x.revoked_at);
            if (index < 0) return null;
            grants[index].revoked_at = "now";
            return { grant_id: args[0] };
          }
          return null;
        },
        async all() {
          if (sql.includes("FROM arohi_permission_grants")) return { results: grants.map(x => ({...x})) };
          if (sql.includes("SELECT permission_key FROM arohi_permission_grants")) return { results: grants.filter(x => !x.revoked_at).map(x => ({permission_key:x.permission_key})) };
          return { results: [] };
        },
        async run() {
          writes.push({sql,args});
          if (sql.includes("INSERT INTO arohi_permission_grants")) grants.push({grant_id:args[0],permission_key:args[1],scope:args[2],limits_json:args[3],revoked_at:null,expires_at:null});
          return { success: true };
        }
      };
    }
  };
  const activate = await worker.fetch(new Request("https://example.test/api/admin/permissions", {
    method: "POST",
    headers: { "Content-Type": "application/json", Authorization: "Bearer " + token },
    body: JSON.stringify({ action: "activate_defaults" })
  }), { DB: db });
  assert.equal(activate.status, 200);
  assert.equal(grants.length, 2);
  assert.ok(grants.every(x => x.expires_at === null));
  assert.ok(grants.every(x => JSON.parse(x.limits_json).external_actions === false));

  const list = await worker.fetch(new Request("https://example.test/api/admin/permissions", {
    headers: { Authorization: "Bearer " + token }
  }), { DB: db });
  const listed = await list.json();
  assert.equal(list.status, 200);
  assert.equal(listed.permanentAuthorizationReady, true);

  const revoke = await worker.fetch(new Request("https://example.test/api/admin/permissions", {
    method: "POST",
    headers: { "Content-Type": "application/json", Authorization: "Bearer " + token },
    body: JSON.stringify({ action: "revoke", grantId: grants[0].grant_id })
  }), { DB: db });
  assert.equal(revoke.status, 200);
  assert.ok(grants[0].revoked_at);
});


test("CEO cannot approve an expired action request", async () => {
  const { createHash } = await import("node:crypto");
  const token = "expired-approval-ceo-token";
  const tokenHash = createHash("sha256").update(token).digest("hex");
  const writes = [];
  const db = {
    prepare(sql) {
      let args = [];
      return {
        bind(...values) { args = values; return this; },
        async first() {
          if (sql.includes("FROM arohi_devices")) return args[0] === tokenHash ? { id: "owner-device", owner_id: "primary-owner" } : null;
          if (sql.includes("FROM arohi_action_approvals WHERE action_id")) return { owner_id: "tenant-a", expires_at: "2020-01-01T00:00:00.000Z", parameters_hash: "expired-hash" };
          return null;
        },
        async all() { return { results: [{ feature_key: "app_control", enabled: 1 }] }; },
        async run() { writes.push({sql,args}); return { success: true }; }
      };
    }
  };
  const response = await worker.fetch(new Request("https://example.test/api/action-approvals/decision", {
    method: "POST",
    headers: { "Content-Type": "application/json", Authorization: "Bearer " + token },
    body: JSON.stringify({ actionId: "act-expired", decision: "approved" })
  }), { DB: db });
  assert.equal(response.status, 410);
  assert.match((await response.json()).error, /expired/i);
  assert.ok(writes.some(x => x.sql.includes("status = 'expired'")));
});


test("Arohi Manager splits a goal into tenant-scoped employee subtasks", async () => {
  const { createHash } = await import("node:crypto");
  const token = "manager-plan-tenant-token";
  const tokenHash = createHash("sha256").update(token).digest("hex");
  const writes = [];
  const db = {
    prepare(sql) {
      let args = [];
      return {
        bind(...values) { args = values; return this; },
        async first() {
          if (sql.includes("FROM arohi_devices")) return args[0] === tokenHash ? { id: "tenant-device", owner_id: "tenant-manager" } : null;
          if (sql.includes("feature_key = 'emergency_stop'")) return { enabled: 0 };
          if (sql.includes("FROM arohi_permission_grants")) return { limits_json: JSON.stringify({daily_task_limit:50,max_task_chars:4160}) };
          if (sql.includes("COUNT(*) AS total FROM arohi_tasks")) return { total: 0 };
          return null;
        },
        async all() {
          if (sql.includes("FROM arohi_feature_flags")) return { results: [{feature_key:"employee_beta",enabled:1}] };
          if (sql.includes("FROM arohi_employees")) return { results: [{employee_id:"emp-design",display_name:"डिजाइन कर्मचारी",department:"design"}] };
          return { results: [] };
        },
        async run() { writes.push({sql,args}); return {success:true}; }
      };
    }
  };
  const originalFetch = globalThis.fetch;
  globalThis.fetch = async () => new Response(JSON.stringify({
    candidates: [{ content: { parts: [{ text: JSON.stringify({tasks:[
      {title:"पहला ड्राफ्ट",details:"मूल जानकारी का ड्राफ्ट बनाओ",department:"design"},
      {title:"समीक्षा",details:"ड्राफ्ट की स्पष्टता जाँचो",department:"general"}
    ]}) }] } }]
  }), {status:200});
  try {
    const response = await worker.fetch(new Request("https://example.test/api/manager/plan", {
      method:"POST",
      headers:{"Content-Type":"application/json",Authorization:"Bearer "+token},
      body:JSON.stringify({goal:"एक जानकारी पेज तैयार करना"})
    }), {DB:db,GEMINI_KEY:"server-only-manager-test"});
    const result = await response.json();
    assert.equal(response.status,201);
    assert.equal(result.tasks.length,2);
    assert.equal(result.tasks[0].employee_id,"emp-design");
    assert.equal(result.tasks[1].employee_id,null);
    assert.equal(result.execution,"manager_delegated_subtasks_queued_not_executed");
    assert.equal(writes.filter(x=>x.sql.includes("INSERT INTO arohi_tasks")).length,2);
    assert.ok(writes.some(x=>x.sql.includes("manager.plan_created")));
  } finally {
    globalThis.fetch = originalFetch;
  }
});

test("Arohi Manager cannot plan or queue subtasks during CEO Emergency Stop", async () => {
  const { createHash } = await import("node:crypto");
  const token = "manager-plan-stop-token";
  const tokenHash = createHash("sha256").update(token).digest("hex");
  let providerCalled = false;
  const db = {
    prepare(sql) {
      let args=[];
      return {
        bind(...values){args=values;return this;},
        async first(){
          if(sql.includes("FROM arohi_devices")) return args[0]===tokenHash?{id:"device",owner_id:"tenant"}:null;
          if(sql.includes("feature_key = 'emergency_stop'")) return {enabled:1};
          return null;
        },
        async all(){return {results:[{feature_key:"employee_beta",enabled:1}]};}
      };
    }
  };
  const originalFetch=globalThis.fetch;
  globalThis.fetch=async()=>{providerCalled=true;throw new Error("Gemini should not be called");};
  try{
    const response=await worker.fetch(new Request("https://example.test/api/manager/plan",{
      method:"POST",
      headers:{"Content-Type":"application/json",Authorization:"Bearer "+token},
      body:JSON.stringify({goal:"कर्मचारी काम बाँटें"})
    }),{DB:db,GEMINI_API_KEY:"server-only"});
    assert.equal(response.status,423);
    assert.equal(providerCalled,false);
  }finally{globalThis.fetch=originalFetch;}
});


test("Arohi Manager runs assigned employee subtasks and returns a reviewed result", async () => {
  const { createHash } = await import("node:crypto");
  const token = "manager-run-owner-token";
  const tokenHash = createHash("sha256").update(token).digest("hex");
  const batchId = "mgr_0123456789abcdef01234567";
  const writes = [];
  const db = {
    prepare(sql) {
      let args = [];
      return {
        bind(...values) { args = values; return this; },
        async first() {
          if (sql.includes("FROM arohi_devices")) return args[0] === tokenHash ? {id:"device",owner_id:"tenant-run"} : null;
          if (sql.includes("feature_key = 'emergency_stop'")) return {enabled:0};
          if (sql.includes("FROM arohi_permission_grants")) return {limits_json:"{}"};
          if (sql.includes("FROM arohi_manager_runs WHERE batch_id")) return {batch_id:batchId,goal:"एक छोटा परिचय पेज तैयार करना",status:"pending",review_text:null};
          if (sql.includes("UPDATE arohi_manager_runs SET status = 'in_progress'")) return {batch_id:batchId};
          if (sql.includes("UPDATE arohi_tasks SET status = 'in_progress'")) return {task_id:args[0]};
          return null;
        },
        async all() {
          if (sql.includes("FROM arohi_feature_flags")) return {results:[{feature_key:"employee_beta",enabled:1}]};
          if (sql.includes("FROM arohi_tasks t LEFT JOIN")) return {results:[
            {task_id:"task-a",employee_id:"emp-a",title:"परिचय लिखें",details:"संक्षिप्त परिचय तैयार करें",status:"queued",employee_name:"लेखन कर्मचारी",employee_department:"writing"},
            {task_id:"task-b",employee_id:"emp-b",title:"भाषा जाँचें",details:"भाषा और स्पष्टता जाँचें",status:"queued",employee_name:"समीक्षा कर्मचारी",employee_department:"review"}
          ]};
          return {results:[]};
        },
        async run() { writes.push({sql,args}); return {success:true}; }
      };
    }
  };
  const originalFetch = globalThis.fetch;
  let calls = 0;
  let activeCalls = 0;
  let maxConcurrentCalls = 0;
  globalThis.fetch = async () => {
    const callNumber = ++calls;
    activeCalls++;
    maxConcurrentCalls = Math.max(maxConcurrentCalls, activeCalls);
    await new Promise(resolve => setTimeout(resolve, 10));
    activeCalls--;
    const text = callNumber === 1 ? "परिचय का पहला ड्राफ्ट।" : callNumber === 2 ? "भाषा सरल और स्पष्ट है।" : "दोनों कर्मचारियों के परिणाम जाँचे गए। परिचय तैयार है।";
    return new Response(JSON.stringify({candidates:[{content:{parts:[{text}]}}]}),{status:200});
  };
  try {
    const response = await worker.fetch(new Request("https://example.test/api/manager/run",{
      method:"POST",
      headers:{"Content-Type":"application/json",Authorization:"Bearer "+token},
      body:JSON.stringify({batchId})
    }),{DB:db,GEMINI_API_KEY:"server-only-manager-run"});
    const result = await response.json();
    assert.equal(response.status,200);
    assert.equal(result.status,"completed");
    assert.equal(result.tasks.length,2);
    assert.match(result.review,/दोनों कर्मचारियों/);
    assert.equal(calls,3);
    assert.ok(maxConcurrentCalls >= 2, "specialist employee calls should overlap instead of running sequentially");
    assert.ok(writes.some(x=>x.sql.includes("status = 'completed'") && x.args[0] === "परिचय का पहला ड्राफ्ट।"));
    assert.ok(writes.some(x=>x.sql.includes("manager.run_completed")));
  } finally {
    globalThis.fetch = originalFetch;
  }
});


test("CEO can review existing approvals while external app control stays disabled", async () => {
  const { createHash } = await import("node:crypto");
  const token = "ceo-review-while-app-control-off";
  const tokenHash = createHash("sha256").update(token).digest("hex");
  const db = {
    prepare(sql) {
      let args=[];
      return {
        bind(...values){args=values;return this;},
        async first(){
          if(sql.includes("FROM arohi_devices")) return args[0]===tokenHash?{id:"owner-device",owner_id:"primary-owner"}:null;
          return null;
        },
        async all(){
          if(sql.includes("FROM arohi_feature_flags")) return {results:[]};
          if(sql.includes("FROM arohi_action_approvals ORDER BY")) return {results:[]};
          return {results:[]};
        }
      };
    }
  };
  const response=await worker.fetch(new Request("https://example.test/api/action-approvals",{
    headers:{Authorization:"Bearer "+token}
  }),{DB:db});
  const result=await response.json();
  assert.equal(response.status,200);
  assert.equal(result.ownerReview,true);
  assert.deepEqual(result.approvals,[]);
});


test("completed Arohi Manager batch returns cached employee results after reopening", async () => {
  const { createHash } = await import("node:crypto");
  const token = "manager-cached-result-owner-token";
  const tokenHash = createHash("sha256").update(token).digest("hex");
  const batchId = "mgr_0123456789abcdef01234567";
  const db = {
    prepare(sql) {
      let args = [];
      return {
        bind(...values) { args = values; return this; },
        async first() {
          if (sql.includes("FROM arohi_devices")) {
            return args[0] === tokenHash ? { id: "device", owner_id: "tenant-cache" } : null;
          }
          if (sql.includes("feature_key = 'emergency_stop'")) return { enabled: 0 };
          if (sql.includes("FROM arohi_permission_grants")) return { grant_id: "permanent-grant", limits_json: "{}" };
          if (sql.includes("FROM arohi_manager_runs WHERE batch_id")) {
            return { batch_id: batchId, goal: "एक परिचय तैयार करना", status: "completed", review_text: "आरोही की अंतिम समीक्षा।" };
          }
          return null;
        },
        async all() {
          if (sql.includes("FROM arohi_feature_flags")) return { results: [{ feature_key: "employee_beta", enabled: 1 }] };
          if (sql.includes("SELECT task_id, title, result_text FROM arohi_tasks")) {
            return { results: [
              { task_id: "task-a", title: "परिचय लिखें", result_text: "पहला तैयार परिणाम।" },
              { task_id: "task-b", title: "भाषा जाँचें", result_text: "दूसरा तैयार परिणाम।" }
            ] };
          }
          return { results: [] };
        }
      };
    }
  };
  const originalFetch = globalThis.fetch;
  globalThis.fetch = async () => { throw new Error("Gemini must not be called for a cached completed batch."); };
  try {
    const response = await worker.fetch(new Request("https://example.test/api/manager/run", {
      method: "POST",
      headers: { "Content-Type": "application/json", Authorization: "Bearer " + token },
      body: JSON.stringify({ batchId })
    }), { DB: db, GEMINI_API_KEY: "server-only-cached-test" });
    const result = await response.json();
    assert.equal(response.status, 200);
    assert.equal(result.cached, true);
    assert.equal(result.status, "completed");
    assert.equal(result.tasks.length, 2);
    assert.equal(result.tasks[0].result, "पहला तैयार परिणाम।");
    assert.equal(result.review, "आरोही की अंतिम समीक्षा।");
  } finally {
    globalThis.fetch = originalFetch;
  }
});


test("Arohi Manager execution is blocked by CEO Emergency Stop before Gemini is called", async () => {
  const { createHash } = await import("node:crypto");
  const token = "manager-run-emergency-stop-token";
  const tokenHash = createHash("sha256").update(token).digest("hex");
  let providerCalled = false;
  const db = {
    prepare(sql) {
      let args = [];
      return {
        bind(...values) { args = values; return this; },
        async first() {
          if (sql.includes("FROM arohi_devices")) {
            return args[0] === tokenHash ? { id: "device", owner_id: "tenant-stop" } : null;
          }
          if (sql.includes("feature_key = 'emergency_stop'")) return { enabled: 1 };
          return null;
        },
        async all() {
          if (sql.includes("FROM arohi_feature_flags")) return { results: [{ feature_key: "employee_beta", enabled: 1 }] };
          return { results: [] };
        }
      };
    }
  };
  const originalFetch = globalThis.fetch;
  globalThis.fetch = async () => {
    providerCalled = true;
    throw new Error("Gemini must not be called during Emergency Stop.");
  };
  try {
    const response = await worker.fetch(new Request("https://example.test/api/manager/run", {
      method: "POST",
      headers: { "Content-Type": "application/json", Authorization: "Bearer " + token },
      body: JSON.stringify({ batchId: "mgr_0123456789abcdef01234567" })
    }), { DB: db, GEMINI_API_KEY: "server-only-emergency-stop-test" });
    assert.equal(response.status, 423);
    assert.match((await response.json()).error, /Emergency Stop/);
    assert.equal(providerCalled, false);
  } finally {
    globalThis.fetch = originalFetch;
  }
});


test("tenant can safely reset a failed manager batch for an explicit retry", async () => {
  const { createHash } = await import("node:crypto");
  const token = "manager-retry-tenant-token";
  const tokenHash = createHash("sha256").update(token).digest("hex");
  const writes = [];
  const db = {
    prepare(sql) {
      let args = [];
      return {
        bind(...values) { args = values; return this; },
        async first() {
          if (sql.includes("FROM arohi_devices")) return args[0] === tokenHash ? { id: "tenant-device", owner_id: "tenant-retry" } : null;
          if (sql.includes("feature_key = 'emergency_stop'")) return { enabled: 0 };
          if (sql.includes("permission_key = 'ai_text_tasks'")) return { grant_id: "ai-grant" };
          if (sql.includes("permission_key = 'employee_delegation'")) return { grant_id: "delegation-grant" };
          if (sql.includes("FROM arohi_manager_runs")) return args[0] === "mgr_0123456789abcdef01234567" && args[1] === "tenant-retry" ? { batch_id: args[0], status: "failed" } : null;
          if (sql.includes("UPDATE arohi_manager_runs SET status = 'pending'")) return { batch_id: args[0] };
          return null;
        },
        async all() {
          if (sql.includes("SELECT feature_key, enabled")) return { results: [{ feature_key: "employee_beta", enabled: 1 }] };
          if (sql.includes("SELECT task_id, status FROM arohi_tasks")) return { results: [{ task_id: "task-a", status: "completed" }, { task_id: "task-b", status: "queued" }] };
          return { results: [] };
        },
        async run() { writes.push({ sql, args }); return { success: true }; }
      };
    }
  };
  const response = await worker.fetch(new Request("https://example.test/api/manager/retry", {
    method: "POST",
    headers: { "Content-Type": "application/json", Authorization: "Bearer " + token },
    body: JSON.stringify({ batchId: "mgr_0123456789abcdef01234567" })
  }), { DB: db, GEMINI_API_KEY: "server-only-test-key" });
  const result = await response.json();
  assert.equal(response.status, 200);
  assert.equal(result.status, "pending");
  assert.equal(result.tasks_reset, 2);
  assert.equal(result.execution, "retry_queued_not_executed");
  assert.ok(writes.some(x => x.sql.includes("SET status = 'queued', result_text = NULL") && x.args[0] === "mgr_0123456789abcdef01234567" && x.args[1] === "tenant-retry"));
  assert.ok(writes.some(x => x.sql.includes("manager.retry_requested") && x.args[1] === "tenant-retry"));
});

test("CEO Emergency Stop blocks manager retry before any batch reset", async () => {
  const { createHash } = await import("node:crypto");
  const token = "manager-retry-stopped-token";
  const tokenHash = createHash("sha256").update(token).digest("hex");
  let resetAttempted = false;
  const db = {
    prepare(sql) {
      let args = [];
      return {
        bind(...values) { args = values; return this; },
        async first() {
          if (sql.includes("FROM arohi_devices")) return args[0] === tokenHash ? { id: "tenant-device", owner_id: "tenant-stopped" } : null;
          if (sql.includes("feature_key = 'emergency_stop'")) return { enabled: 1 };
          if (sql.includes("UPDATE arohi_manager_runs")) resetAttempted = true;
          return null;
        },
        async all() { return { results: [{ feature_key: "employee_beta", enabled: 1 }] }; },
        async run() { resetAttempted = true; return { success: true }; }
      };
    }
  };
  const response = await worker.fetch(new Request("https://example.test/api/manager/retry", {
    method: "POST",
    headers: { "Content-Type": "application/json", Authorization: "Bearer " + token },
    body: JSON.stringify({ batchId: "mgr_0123456789abcdef01234567" })
  }), { DB: db, GEMINI_API_KEY: "server-only-test-key" });
  assert.equal(response.status, 423);
  assert.match((await response.json()).error, /Emergency Stop/);
  assert.equal(resetAttempted, false);
});


test("integration catalog is authenticated and reports all external providers disconnected", async () => {
  const { createHash } = await import("node:crypto");
  const token = "integration-status-owner-token";
  const tokenHash = createHash("sha256").update(token).digest("hex");
  const db = {
    prepare(sql) {
      let args = [];
      return {
        bind(...values) { args = values; return this; },
        async first() {
          if (sql.includes("FROM arohi_devices")) return args[0] === tokenHash ? { id: "owner-device", owner_id: "primary-owner" } : null;
          return null;
        },
        async all() { return { results: [] }; }
      };
    }
  };
  const anonymous = await worker.fetch(new Request("https://example.test/api/integrations"), { DB: db });
  assert.equal(anonymous.status, 401);
  const response = await worker.fetch(new Request("https://example.test/api/integrations", {
    headers: { Authorization: "Bearer " + token }
  }), { DB: db });
  const result = await response.json();
  assert.equal(response.status, 200);
  assert.equal(result.externalExecutorAvailable, false);
  assert.equal(result.appControlEnabled, false);
  assert.equal(result.integrations.length, 5);
  assert.ok(result.integrations.every(item => item.connected === false && item.liveActions === false));
  assert.equal(result.localAndroidBridge.readsScreenText, false);
  assert.equal(result.localAndroidBridge.performsClicks, false);
});

test("external action executor always fails closed even with an authenticated owner", async () => {
  const { createHash } = await import("node:crypto");
  const token = "external-executor-disabled-owner-token";
  const tokenHash = createHash("sha256").update(token).digest("hex");
  const db = {
    prepare(sql) {
      let args = [];
      return {
        bind(...values) { args = values; return this; },
        async first() {
          if (sql.includes("FROM arohi_devices")) return args[0] === tokenHash ? { id: "owner-device", owner_id: "primary-owner" } : null;
          return null;
        },
        async all() { return { results: [] }; }
      };
    }
  };
  const response = await worker.fetch(new Request("https://example.test/api/action-execute", {
    method: "POST",
    headers: { "Content-Type": "application/json", Authorization: "Bearer " + token },
    body: JSON.stringify({ actionType: "post", provider: "instagram", payload: { text: "test" } })
  }), { DB: db });
  const result = await response.json();
  assert.equal(response.status, 403);
  assert.equal(result.ok, false);
  assert.match(result.error, /disabled|No verified official provider adapter/i);
  assert.equal(JSON.stringify(result).includes("test"), false);
});


test("Vision requires fresh explicit consent before accepting an image", async () => {
  const request = new Request("https://example.test/api/vision", {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ mimeType: "image/jpeg", imageBase64: "aGVsbG8=", prompt: "यह क्या है?" })
  });
  const response = await worker.fetch(request, {});
  assert.equal(response.status, 400);
  assert.match((await response.json()).error, /consent/i);
});

test("Vision rejects unsupported image formats", async () => {
  const request = new Request("https://example.test/api/vision", {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ consent: true, mimeType: "image/svg+xml", imageBase64: "aGVsbG8=" })
  });
  const response = await worker.fetch(request, {});
  assert.equal(response.status, 415);
});

test("Vision requires an authenticated paired device", async () => {
  const request = new Request("https://example.test/api/vision", {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ consent: true, mimeType: "image/jpeg", imageBase64: "aGVsbG8=" })
  });
  const response = await worker.fetch(request, { DB: { prepare() { return { bind() { return this; }, async first() { return null; } }; } } });
  assert.equal(response.status, 401);
});

test("Vision validates base64 payloads before any provider request", async () => {
  const request = new Request("https://example.test/api/vision", {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ consent: true, mimeType: "image/jpeg", imageBase64: "not base64!" })
  });
  const response = await worker.fetch(request, {});
  assert.equal(response.status, 400);
});

test("Vision is sent to Gemini only when paired, enabled, and consented", async () => {
  const originalFetch = globalThis.fetch;
  const token = "vision-test-token";
  const digest = await crypto.subtle.digest("SHA-256", new TextEncoder().encode(token));
  const tokenHash = Array.from(new Uint8Array(digest), b => b.toString(16).padStart(2, "0")).join("");
  let providerRequest;
  const DB = {
    prepare(sql) {
      return {
        bind(value) {
          this.value = value;
          return this;
        },
        async first() {
          if (sql.includes("SELECT d.id, d.owner_id")) return this.value === tokenHash ? { id: "device-1", owner_id: "primary-owner" } : null;
          if (sql.includes("feature_key = 'emergency_stop'")) return { enabled: 0 };
          if (sql.includes("feature_key = 'vision'")) return { enabled: 1 };
          return null;
        }
      };
    }
  };
  globalThis.fetch = async (url, options) => {
    providerRequest = { url: String(url), options };
    return new Response(JSON.stringify({ candidates: [{ content: { parts: [{ text: "तस्वीर में एक किताब है।" }] } }] }), { status: 200 });
  };
  try {
    const request = new Request("https://example.test/api/vision", {
      method: "POST",
      headers: { "Content-Type": "application/json", "Authorization": "Bearer " + token },
      body: JSON.stringify({ consent: true, mimeType: "image/jpeg", imageBase64: "aGVsbG8=", prompt: "क्या दिख रहा है?" })
    });
    const response = await worker.fetch(request, { DB, GEMINI_API_KEY: "server-only-test-key" });
    assert.equal(response.status, 200);
    assert.deepEqual(await response.json(), { ok: true, reply: "तस्वीर में एक किताब है।", model: "gemini-2.5-flash" });
    assert.match(providerRequest.url, /gemini-2\.5-flash:generateContent$/);
    assert.equal(providerRequest.options.headers["x-goog-api-key"], "server-only-test-key");
    const payload = JSON.parse(providerRequest.options.body);
    assert.deepEqual(payload.contents[0].parts[1].inlineData, { mimeType: "image/jpeg", data: "aGVsbG8=" });
  } finally {
    globalThis.fetch = originalFetch;
  }
});
