const encode = encodeURIComponent;

export class IbmiClient {
  #config;
  #token;
  #expiresAt = 0;

  constructor(config) {
    this.#config = config;
  }

  async #getToken() {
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

  listOrders(server, page, size) {
    return this.#get(`/api/v1/servers/${encode(server)}/orders`, { page, size });
  }

  listCustomers(server, page, size) {
    return this.#get(`/api/v1/servers/${encode(server)}/customers`, { page, size });
  }
}
