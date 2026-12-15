import { TokenProvider } from "./tokenProvider.js";

const encode = encodeURIComponent;

// find_object never scans more libraries than this, to keep a single call fast.
const FIND_OBJECT_MAX_LIBRARIES = 5;

// The API audits the MCP tool behind each request through this header. Keep the
// value safe for a header: only the characters an MCP tool name can contain.
const TOOL_NAME_PATTERN = /^[A-Za-z0-9._-]{1,40}$/;

function toolHeaders(toolName) {
  if (toolName === undefined || toolName === null) {
    return {};
  }
  if (typeof toolName !== "string" || !TOOL_NAME_PATTERN.test(toolName)) {
    throw new Error(`Invalid MCP tool name for X-MCP-Tool: ${String(toolName)}`);
  }
  return { "X-MCP-Tool": toolName };
}

export class IbmiClient {
  #config;
  #tokens;

  constructor(config) {
    this.#config = config;
    this.#tokens = new TokenProvider(config);
  }

  // toolName identifies the MCP tool that triggered this business request. It
  // is never passed to the token request: TokenProvider owns that fetch, so the
  // X-MCP-Tool header only ever reaches the REST API.
  async #request(url, signal, toolName) {
    const token = await this.#tokens.getAccessToken();
    const response = await fetch(url, {
      headers: { authorization: `Bearer ${token}`, accept: "application/json", ...toolHeaders(toolName) },
      signal
    });

    // An expired or revoked token: drop it and retry once with a fresh one.
    if (response.status === 401) {
      if (response.body) {
        await response.body.cancel().catch(() => {});
      }
      this.#tokens.invalidate();
      const retryToken = await this.#tokens.getAccessToken();
      return fetch(url, {
        headers: {
          authorization: `Bearer ${retryToken}`,
          accept: "application/json",
          ...toolHeaders(toolName)
        },
        signal
      });
    }

    return response;
  }

  async #get(path, query = {}, toolName) {
    const url = new URL(this.#config.apiUrl + path);
    for (const [key, value] of Object.entries(query)) {
      if (value !== undefined && value !== null) {
        url.searchParams.set(key, String(value));
      }
    }

    const controller = new AbortController();
    const timer = setTimeout(() => controller.abort(), this.#config.requestTimeoutMs);

    try {
      const response = await this.#request(url, controller.signal, toolName);
      const text = await response.text();

      if (!response.ok) {
        let message = text;
        try {
          const json = JSON.parse(text);
          message = `${json.code ?? response.status}: ${json.message ?? text}`;
        } catch {
          // keep raw body
        }
        throw new Error(`IBM i API ${response.status}: ${message}`);
      }

      return text ? JSON.parse(text) : null;
    } finally {
      clearTimeout(timer);
    }
  }

  listServers(toolName) {
    return this.#get("/api/v1/servers", {}, toolName);
  }

  getSystemInfo(server, toolName) {
    return this.#get(`/api/v1/servers/${encode(server)}/ibmi/system`, {}, toolName);
  }

  listLibraries(server, toolName) {
    return this.#get(`/api/v1/servers/${encode(server)}/ibmi/libraries`, {}, toolName);
  }

  listTables(server, library, toolName) {
    return this.#get(`/api/v1/servers/${encode(server)}/ibmi/${encode(library)}/tables`, {}, toolName);
  }

  queryTable(server, library, table, page, size, toolName) {
    return this.#get(
      `/api/v1/servers/${encode(server)}/${encode(library)}/${encode(table)}`,
      { page, size },
      toolName
    );
  }

  /**
   * Search library and table names for `term` (case-insensitive).
   * Libraries are listed first; tables are only read for the libraries that
   * are scanned, and at most FIND_OBJECT_MAX_LIBRARIES libraries are scanned.
   * When no library name matches, the first libraries are scanned so that a
   * table-name search still works.
   */
  async findObject(server, term, toolName) {
    const needle = term.toLowerCase();
    const libraries = (await this.listLibraries(server, toolName))?.data ?? [];
    const matchingLibraries = libraries.filter((library) => library.toLowerCase().includes(needle));
    const scanned = (matchingLibraries.length > 0 ? matchingLibraries : libraries).slice(
      0,
      FIND_OBJECT_MAX_LIBRARIES
    );

    const matches = [];
    for (const library of scanned) {
      const tables = (await this.listTables(server, library, toolName))?.data ?? [];
      const matchingTables = tables.filter((table) => table.toLowerCase().includes(needle));
      if (library.toLowerCase().includes(needle) || matchingTables.length > 0) {
        matches.push({ library, tables: matchingTables });
      }
    }

    return {
      server,
      term,
      scannedLibraries: scanned,
      matches
    };
  }

  /**
   * Column names and total row count for one allow-listed table, read with a
   * single-row query so no data is transferred beyond size=1.
   */
  async describeTable(server, library, table, toolName) {
    const response = await this.queryTable(server, library, table, 0, 1, toolName);
    const data = response?.data ?? {};
    return {
      server,
      library,
      table,
      columns: data.columns ?? [],
      totalRows: data.totalElements ?? null
    };
  }

  listOrders(server, page, size, toolName) {
    return this.#get(`/api/v1/servers/${encode(server)}/orders`, { page, size }, toolName);
  }

  listCustomers(server, page, size, toolName) {
    return this.#get(`/api/v1/servers/${encode(server)}/customers`, { page, size }, toolName);
  }
}
