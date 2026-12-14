function trimTrailingSlash(value) {
  let result = value ?? "";
  while (result.endsWith("/")) {
    result = result.slice(0, -1);
  }
  return result;
}

export function loadConfig(env = process.env) {
  const token = env.IBMI_TOKEN?.trim();
  return {
    apiUrl: trimTrailingSlash(env.IBMI_API_URL ?? "http://localhost:8080"),
    // A short-lived bearer token wins over client credentials when present.
    token: token ? token : null,
    clientId: env.IBMI_CLIENT_ID ?? "ai-agent",
    clientSecret: env.IBMI_CLIENT_SECRET ?? "change-me-ai",
    scope: env.IBMI_SCOPE ?? "ibmi.read",
    requestTimeoutMs: Number(env.IBMI_TIMEOUT_MS ?? 15000)
  };
}
