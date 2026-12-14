// Smoke test: starts the MCP server over stdio, lists tools and calls a few
// of them against a running ibmirestapi instance.
//
//   node test/smoke.mjs
//
// Requires ibmirestapi on IBMI_API_URL (default http://localhost:8080).
import { Client } from "@modelcontextprotocol/sdk/client/index.js";
import { StdioClientTransport } from "@modelcontextprotocol/sdk/client/stdio.js";

const env = {
  ...process.env,
  IBMI_API_URL: process.env.IBMI_API_URL ?? "http://localhost:8080",
  IBMI_CLIENT_ID: process.env.IBMI_CLIENT_ID ?? "ibmiops",
  IBMI_CLIENT_SECRET: process.env.IBMI_CLIENT_SECRET ?? "change-me-iops",
  IBMI_SCOPE: process.env.IBMI_SCOPE ?? "ibmi.read orders.read customers.read"
};

const transport = new StdioClientTransport({
  command: process.execPath,
  args: ["src/index.js"],
  env
});

const client = new Client({ name: "ibmi-rest-mcp-smoke", version: "0.1.0" });
await client.connect(transport);

const { tools } = await client.listTools();
console.log("tools:", tools.map((tool) => tool.name).join(", "));

const servers = await client.callTool({ name: "list_servers", arguments: {} });
console.log("list_servers:", servers.content[0].text);

const libraries = await client.callTool({
  name: "list_libraries",
  arguments: { server: "US400CND" }
});
console.log("list_libraries(US400CND):", libraries.content[0].text);

const orders = await client.callTool({
  name: "list_orders",
  arguments: { server: "US400CND", size: 2 }
});
console.log("list_orders(US400CND, size=2):", orders.content[0].text);

const denied = await client.callTool({
  name: "list_customers",
  arguments: { server: "US400CND" }
});
console.log("list_customers(US400CND) isError:", denied.isError, "->", denied.content[0].text);

await client.close();
