#!/usr/bin/env node
import { McpServer } from "@modelcontextprotocol/sdk/server/mcp.js";
import { StdioServerTransport } from "@modelcontextprotocol/sdk/server/stdio.js";
import { z } from "zod";
import { loadConfig } from "./config.js";
import { IbmiClient } from "./ibmiClient.js";

const config = loadConfig();
const client = new IbmiClient(config);

const server = new McpServer(
  { name: "ibmi-rest-mcp", version: "0.1.0" },
  {
    instructions:
      "Read-only access to IBM i data through the ibmirestapi REST API. " +
      "Call list_servers first to discover server ids and capabilities. " +
      "Use ibmi.read tools freely; module tools (orders, customers) only exist on servers that support them. " +
      "Never guess table names: use list_libraries and list_tables first."
  }
);

function ok(value) {
  return {
    content: [
      {
        type: "text",
        text: typeof value === "string" ? value : JSON.stringify(value, null, 2)
      }
    ]
  };
}

function failure(error) {
  const message = error instanceof Error ? error.message : String(error);
  return { isError: true, content: [{ type: "text", text: message }] };
}

async function run(action) {
  try {
    return ok(await action());
  } catch (error) {
    return failure(error);
  }
}

const serverArg = z.string().min(1).describe("IBM i server id, e.g. US400CND");
const pageArg = z.number().int().min(0).optional().describe("Page number, 0-based (default 0)");
const sizeArg = z.number().int().min(1).max(100).optional().describe("Page size, max 100 (default 20)");

server.registerTool(
  "list_servers",
  {
    title: "List IBM i servers",
    description: "List the IBM i servers available to this client, with capabilities and mock flag.",
    inputSchema: {}
  },
  async () => run(() => client.listServers())
);

server.registerTool(
  "get_system_info",
  {
    title: "Get IBM i system info",
    description: "Database product, version and driver information for one server.",
    inputSchema: { server: serverArg }
  },
  async ({ server: serverId }) => run(() => client.getSystemInfo(serverId))
);

server.registerTool(
  "list_libraries",
  {
    title: "List libraries",
    description: "List the libraries (schemas) visible on one server.",
    inputSchema: { server: serverArg }
  },
  async ({ server: serverId }) => run(() => client.listLibraries(serverId))
);

server.registerTool(
  "list_tables",
  {
    title: "List tables",
    description: "List tables and views inside one library.",
    inputSchema: { server: serverArg, library: z.string().min(1).describe("Library (schema) name") }
  },
  async ({ server: serverId, library }) => run(() => client.listTables(serverId, library))
);

server.registerTool(
  "query_table",
  {
    title: "Query table",
    description:
      "Read rows from an allow-listed table. Only tables configured in the API whitelist can be queried.",
    inputSchema: {
      server: serverArg,
      library: z.string().min(1).describe("Library (schema) name"),
      table: z.string().min(1).describe("Table name"),
      page: pageArg,
      size: sizeArg
    }
  },
  async ({ server: serverId, library, table, page, size }) =>
    run(() => client.queryTable(serverId, library, table, page, size))
);

server.registerTool(
  "list_orders",
  {
    title: "List orders",
    description: "Orders module. Only available on servers with the 'orders' capability (e.g. US400CND).",
    inputSchema: { server: serverArg, page: pageArg, size: sizeArg }
  },
  async ({ server: serverId, page, size }) => run(() => client.listOrders(serverId, page, size))
);

server.registerTool(
  "list_customers",
  {
    title: "List customers",
    description: "Customers module. Only available on servers with the 'customers' capability (e.g. US400HKD).",
    inputSchema: { server: serverArg, page: pageArg, size: sizeArg }
  },
  async ({ server: serverId, page, size }) => run(() => client.listCustomers(serverId, page, size))
);

async function main() {
  const transport = new StdioServerTransport();
  await server.connect(transport);
  console.error(`ibmi-rest-mcp connected (API ${config.apiUrl}, scope ${config.scope})`);
}

main().catch((error) => {
  console.error("Fatal error:", error);
  process.exit(1);
});
