function trimTrailingSlash(value) {
  let result = value ?? "";
  while (result.endsWith("/")) {
    result = result.slice(0, -1);
  }
  return result;
}

export function loadConfig(env = process.env) {
  return {
    apiUrl: trimTrailingSlash(env.IBMI_API_URL ?? "http://localhost:8080"),
    clientId: env.IBMI_CLIENT_ID ?? "ai-agent",
    clientSecret: env.IBMI_CLIENT_SECRET ?? "change-me-ai",
    scope: env.IBMI_SCOPE ?? "ibmi.read",
    requestTimeoutMs: Number(env.IBMI_TIMEOUT_MS ?? 15000)
  };
}
