// Unit tests for the OAuth token provider, with global fetch mocked so no
// network access is needed. Run with: npm test
import test from "node:test";
import assert from "node:assert/strict";
import { loadConfig } from "../src/config.js";
import { TokenProvider } from "../src/tokenProvider.js";

const realFetch = globalThis.fetch;

function jsonResponse(body, status = 200) {
  return new Response(JSON.stringify(body), {
    status,
    headers: { "content-type": "application/json" }
  });
}

function installFetch(t, handler) {
  const calls = [];
  globalThis.fetch = async (url, options = {}) => {
    const call = { url: String(url), options };
    calls.push(call);
    return handler(call);
  };
  t.after(() => {
    globalThis.fetch = realFetch;
  });
  return calls;
}

function env(overrides = {}) {
  return {
    IBMI_API_URL: "http://api.test",
    IBMI_OAUTH_CLIENT_ID: "test-client",
    IBMI_OAUTH_CLIENT_SECRET: "test-secret",
    ...overrides
  };
}

function formBody(call) {
  return new URLSearchParams(call.options.body);
}

test("client_credentials token is cached across calls", async (t) => {
  const calls = installFetch(t, () => jsonResponse({ access_token: "a1", expires_in: 3600 }));
  const provider = new TokenProvider(loadConfig(env()));

  assert.equal(await provider.getAccessToken(), "a1");
  assert.equal(await provider.getAccessToken(), "a1");

  assert.equal(calls.length, 1);
  assert.equal(calls[0].url, "http://api.test/api/v1/auth/token");
  assert.equal(calls[0].options.method, "POST");
  const body = formBody(calls[0]);
  assert.equal(body.get("grant_type"), "client_credentials");
  assert.equal(body.get("client_id"), "test-client");
  assert.equal(body.get("client_secret"), "test-secret");
  assert.equal(body.get("scope"), "ibmi.read");
});

test("token is requested again after it expires", async (t) => {
  let now = 1_000_000;
  t.mock.method(Date, "now", () => now);

  let count = 0;
  const calls = installFetch(t, () => jsonResponse({ access_token: `a${++count}`, expires_in: 120 }));
  const provider = new TokenProvider(loadConfig(env()));

  assert.equal(await provider.getAccessToken(), "a1");
  now += 59_000; // still outside the 60 second safety window
  assert.equal(await provider.getAccessToken(), "a1");
  assert.equal(calls.length, 1);

  now += 2_000; // 61 seconds after issue: inside the safety window
  assert.equal(await provider.getAccessToken(), "a2");
  assert.equal(calls.length, 2);
});

test("refresh_token grant is used when a refresh token is configured", async (t) => {
  const calls = installFetch(t, () =>
    jsonResponse({ access_token: "r1", refresh_token: "refresh-2", expires_in: 3600 })
  );
  const provider = new TokenProvider(loadConfig(env({ IBMI_OAUTH_REFRESH_TOKEN: "refresh-1" })));

  assert.equal(await provider.getAccessToken(), "r1");

  assert.equal(calls.length, 1);
  const body = formBody(calls[0]);
  assert.equal(body.get("grant_type"), "refresh_token");
  assert.equal(body.get("refresh_token"), "refresh-1");
  assert.equal(body.get("client_id"), "test-client");
  assert.equal(body.get("client_secret"), "test-secret");
});

test("rotated refresh token is kept for the next request", async (t) => {
  let count = 0;
  const calls = installFetch(t, () => {
    count += 1;
    return jsonResponse({ access_token: `r${count}`, refresh_token: `refresh-${count + 1}`, expires_in: 3600 });
  });
  const provider = new TokenProvider(loadConfig(env({ IBMI_OAUTH_REFRESH_TOKEN: "refresh-1" })));

  assert.equal(await provider.getAccessToken(), "r1");
  provider.invalidate();
  assert.equal(await provider.getAccessToken(), "r2");

  assert.equal(calls.length, 2);
  assert.equal(formBody(calls[1]).get("refresh_token"), "refresh-2");
});

test("static IBMI_TOKEN takes priority over every grant", async (t) => {
  const calls = installFetch(t, () => jsonResponse({ access_token: "unused", expires_in: 3600 }));
  const provider = new TokenProvider(
    loadConfig(env({ IBMI_TOKEN: "static-token", IBMI_OAUTH_REFRESH_TOKEN: "refresh-1" }))
  );

  assert.equal(await provider.getAccessToken(), "static-token");
  assert.equal(await provider.getAccessToken(), "static-token");
  assert.equal(calls.length, 0);
});

test("invalidate forces a new token request", async (t) => {
  let count = 0;
  const calls = installFetch(t, () => jsonResponse({ access_token: `a${++count}`, expires_in: 3600 }));
  const provider = new TokenProvider(loadConfig(env()));

  assert.equal(await provider.getAccessToken(), "a1");
  provider.invalidate();
  assert.equal(await provider.getAccessToken(), "a2");
  assert.equal(calls.length, 2);
});

test("failed token request throws with status and body", async (t) => {
  installFetch(t, () => jsonResponse({ error: "invalid_client" }, 401));
  const provider = new TokenProvider(loadConfig(env()));

  await assert.rejects(provider.getAccessToken(), /Token request failed \(401\).*invalid_client/s);
});
