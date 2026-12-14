// Obtains and caches an OAuth 2.0 access token for the IBM i REST API.
//
// Only non-interactive grants are supported, which is what a stdio MCP server
// needs: a static bearer token, the refresh_token grant, or client_credentials.
// Tokens live in memory only and are never logged.

const EXPIRY_SKEW_MS = 60_000;

export class TokenProvider {
  #config;
  #accessToken = null;
  #expiresAt = 0;
  #refreshToken;
  #pending = null;

  constructor(config) {
    this.#config = config;
    this.#refreshToken = config.refreshToken ?? null;
  }

  /**
   * Returns a valid access token.
   *
   * Priority:
   *   1. IBMI_TOKEN (static bearer token, caller owns its lifetime)
   *   2. refresh_token grant (when a refresh token is configured)
   *   3. client_credentials grant
   */
  async getAccessToken() {
    if (this.#config.token) {
      return this.#config.token;
    }

    // Reuse the cached token until 60 seconds before it expires.
    if (this.#accessToken && Date.now() < this.#expiresAt - EXPIRY_SKEW_MS) {
      return this.#accessToken;
    }

    // Share one in-flight request between concurrent callers.
    if (!this.#pending) {
      this.#pending = this.#requestToken().finally(() => {
        this.#pending = null;
      });
    }
    return this.#pending;
  }

  /** Drops the cached token so the next call requests a new one. */
  invalidate() {
    this.#accessToken = null;
    this.#expiresAt = 0;
  }

  async #requestToken() {
    const body = new URLSearchParams();
    if (this.#refreshToken) {
      body.set("grant_type", "refresh_token");
      body.set("refresh_token", this.#refreshToken);
    } else {
      body.set("grant_type", "client_credentials");
    }
    body.set("client_id", this.#config.clientId);
    body.set("client_secret", this.#config.clientSecret);
    body.set("scope", this.#config.scope);

    const response = await fetch(this.#config.tokenUrl, {
      method: "POST",
      headers: { "content-type": "application/x-www-form-urlencoded" },
      body
    });

    if (!response.ok) {
      throw new Error(`Token request failed (${response.status}): ${await response.text()}`);
    }

    const json = await response.json();
    if (!json.access_token) {
      throw new Error("Token response did not include access_token");
    }

    this.#accessToken = json.access_token;
    this.#expiresAt = Date.now() + Number(json.expires_in ?? 0) * 1000;
    // Keep a rotated refresh token in memory for the next request.
    if (json.refresh_token) {
      this.#refreshToken = json.refresh_token;
    }
    return this.#accessToken;
  }
}
