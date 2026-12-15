// Unit tests for the REST client's tool-level audit header, with global fetch
// mocked so no network access is needed. Run with: npm test
import test from "node:test";
import assert from "node:assert/strict";
import { loadConfig } from "../src/config.js";
import { IbmiClient } from "../src/ibmiClient.js";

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

function header(call, name) {
  const headers = call.options.headers ?? {};
  const key = Object.keys(headers).find((candidate) => candidate.toLowerCase() === name.toLowerCase());
  return key ? headers[key] : undefined;
}

function isTokenCall(call) {
  return call.url === "http://api.test/api/v1/auth/token";
}

test("query_table sends X-MCP-Tool and the token request does not", async (t) => {
  const calls = installFetch(t, (call) =>
    isTokenCall(call)
      ? jsonResponse({ access_token: "t1", expires_in: 3600 })
      : jsonResponse({ data: { rows: [] } })
  );
  const client = new IbmiClient(loadConfig(env()));

  await client.queryTable("US400CND", "MYLIB", "ORDERS", 0, 20, "query_table");

  assert.equal(calls.length, 2);
  const [tokenCall, apiCall] = calls;
  assert.ok(isTokenCall(tokenCall), "first call is the token request");
  assert.equal(header(tokenCall, "X-MCP-Tool"), undefined);
  assert.equal(header(apiCall, "X-MCP-Tool"), "query_table");
  assert.equal(header(apiCall, "authorization"), "Bearer t1");
});

test("describe_table reports describe_table, not the nested query_table", async (t) => {
  const calls = installFetch(t, (call) =>
    isTokenCall(call)
      ? jsonResponse({ access_token: "t1", expires_in: 3600 })
      : jsonResponse({ data: { columns: ["ID"], totalElements: 3 } })
  );
  const client = new IbmiClient(loadConfig(env()));

  const result = await client.describeTable("US400CND", "MYLIB", "ORDERS", "describe_table");

  assert.equal(result.totalRows, 3);
  const apiCalls = calls.filter((call) => !isTokenCall(call));
  assert.equal(apiCalls.length, 1);
  assert.equal(header(apiCalls[0], "X-MCP-Tool"), "describe_table");
});

test("find_object tags every request it makes", async (t) => {
  const calls = installFetch(t, (call) => {
    if (isTokenCall(call)) {
      return jsonResponse({ access_token: "t1", expires_in: 3600 });
    }
    return jsonResponse({ data: call.url.includes("/ibmi/libraries") ? ["MYLIB"] : ["ORDERS"] });
  });
  const client = new IbmiClient(loadConfig(env()));

  await client.findObject("US400CND", "ORD", "find_object");

  const apiCalls = calls.filter((call) => !isTokenCall(call));
  assert.equal(apiCalls.length, 2);
  for (const call of apiCalls) {
    assert.equal(header(call, "X-MCP-Tool"), "find_object");
  }
});

test("calls without a tool name (resources) send no X-MCP-Tool header", async (t) => {
  const calls = installFetch(t, (call) =>
    isTokenCall(call)
      ? jsonResponse({ access_token: "t1", expires_in: 3600 })
      : jsonResponse({ data: ["US400CND"] })
  );
  const client = new IbmiClient(loadConfig(env()));

  await client.listServers();

  const apiCall = calls.find((call) => !isTokenCall(call));
  assert.equal(header(apiCall, "X-MCP-Tool"), undefined);
});

test("an invalid tool name is rejected instead of being sent", async (t) => {
  installFetch(t, (call) =>
    isTokenCall(call)
      ? jsonResponse({ access_token: "t1", expires_in: 3600 })
      : jsonResponse({ data: [] })
  );
  const client = new IbmiClient(loadConfig(env()));

  await assert.rejects(client.listServers("bad tool name"), /Invalid MCP tool name/);
});
