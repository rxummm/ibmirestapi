function trimTrailingSlash(value) {
  let result = value ?? "";
  while (result.endsWith("/")) {
    result = result.slice(0, -1);
  }
  return result;
}

function firstNonEmpty(...values) {
  for (const value of values) {
    const trimmed = value?.trim();
    if (trimmed) {
      return trimmed;
    }
  }
  return undefined;
}

export function loadConfig(env = process.env) {
  const apiUrl = trimTrailingSlash(env.IBMI_API_URL ?? "http://localhost:8080");
  const token = env.IBMI_TOKEN?.trim();
  const refreshToken = env.IBMI_OAUTH_REFRESH_TOKEN?.trim();

  return {
    apiUrl,
    // A static bearer token wins over every token exchange when present.
    token: token ? token : null,
    tokenUrl: trimTrailingSlash(env.IBMI_OAUTH_TOKEN_URL) || `${apiUrl}/api/v1/auth/token`,
    clientId: firstNonEmpty(env.IBMI_OAUTH_CLIENT_ID, env.IBMI_CLIENT_ID) ?? "ai-agent",
    clientSecret: firstNonEmpty(env.IBMI_OAUTH_CLIENT_SECRET, env.IBMI_CLIENT_SECRET) ?? "change-me-ai",
    scope: firstNonEmpty(env.IBMI_OAUTH_SCOPE, env.IBMI_SCOPE) ?? "ibmi.read",
    refreshToken: refreshToken ? refreshToken : null,
    requestTimeoutMs: Number(env.IBMI_TIMEOUT_MS ?? 15000)
  };
}
