const encode = encodeURIComponent;

// find_object never scans more libraries than this, to keep a single call fast.
const FIND_OBJECT_MAX_LIBRARIES = 5;

export class IbmiClient {
  #config;
  #token;
  #expiresAt = 0;

  constructor(config) {
    this.#config = config;
  }

  async #getToken() {
    // A token injected via IBMI_TOKEN is used as-is: the caller owns its
    // lifetime and must refresh it (or restart the client) once it expires.
    if (this.#config.token) {
      return this.#config.token;
    }

    if (this.#token && Date.now() < this.#expiresAt - 60000) {
      return this.#token;
    }

    const body = new URLSearchParams({
      grant_type: "client_credentials",
      client_id: this.#config.clientId,
      client_secret: this.#config.clientSecret,
      scope: this.#config.scope
    });

    const response = await fetch(`${this.#config.apiUrl}/api/v1/auth/token`, {
      method: "POST",
      headers: { "content-type": "application/x-www-form-urlencoded" },
      body
    });

    if (!response.ok) {
      throw new Error(`Token request failed (${response.status}): ${await response.text()}`);
    }

    const json = await response.json();
    this.#token = json.access_token;
    this.#expiresAt = Date.now() + Number(json.expires_in ?? 0) * 1000;
    return this.#token;
  }

  async #get(path, query = {}) {
    const url = new URL(this.#config.apiUrl + path);
    for (const [key, value] of Object.entries(query)) {
      if (value !== undefined && value !== null) {
        url.searchParams.set(key, String(value));
      }
    }

    const token = await this.#getToken();
    const controller = new AbortController();
    const timer = setTimeout(() => controller.abort(), this.#config.requestTimeoutMs);

    try {
      const response = await fetch(url, {
        headers: { authorization: `Bearer ${token}`, accept: "application/json" },
        signal: controller.signal
      });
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

  listServers() {
    return this.#get("/api/v1/servers");
  }

  getSystemInfo(server) {
    return this.#get(`/api/v1/servers/${encode(server)}/ibmi/system`);
  }

  listLibraries(server) {
    return this.#get(`/api/v1/servers/${encode(server)}/ibmi/libraries`);
  }

  listTables(server, library) {
    return this.#get(`/api/v1/servers/${encode(server)}/ibmi/${encode(library)}/tables`);
  }

  queryTable(server, library, table, page, size) {
    return this.#get(`/api/v1/servers/${encode(server)}/${encode(library)}/${encode(table)}`, { page, size });
  }

  /**
   * Search library and table names for `term` (case-insensitive).
   * Libraries are listed first; tables are only read for the libraries that
   * are scanned, and at most FIND_OBJECT_MAX_LIBRARIES libraries are scanned.
   * When no library name matches, the first libraries are scanned so that a
   * table-name search still works.
   */
  async findObject(server, term) {
    const needle = term.toLowerCase();
    const libraries = (await this.listLibraries(server))?.data ?? [];
    const matchingLibraries = libraries.filter((library) => library.toLowerCase().includes(needle));
    const scanned = (matchingLibraries.length > 0 ? matchingLibraries : libraries).slice(
      0,
      FIND_OBJECT_MAX_LIBRARIES
    );

    const matches = [];
    for (const library of scanned) {
      const tables = (await this.listTables(server, library))?.data ?? [];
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
  async describeTable(server, library, table) {
    const response = await this.queryTable(server, library, table, 0, 1);
    const data = response?.data ?? {};
    return {
      server,
      library,
      table,
      columns: data.columns ?? [],
      totalRows: data.totalElements ?? null
    };
  }

  listOrders(server, page, size) {
    return this.#get(`/api/v1/servers/${encode(server)}/orders`, { page, size });
  }

  listCustomers(server, page, size) {
    return this.#get(`/api/v1/servers/${encode(server)}/customers`, { page, size });
  }
}
