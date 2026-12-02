import type { StorageAdapter } from "./storage.ts";

export interface OAuthConfig {
  githubClientId: string;
  githubClientSecret: string;
  allowedGithubUsers: string[];
  /** Optional hook for unit tests to mock GitHub OAuth exchange */
  exchangeGithubCode?: (code: string, redirectUri: string) => Promise<string>;
}

export function randomToken(prefix: string, byteLen = 24): string {
  const bytes = new Uint8Array(byteLen);
  crypto.getRandomValues(bytes);
  const hex = Array.from(bytes, (b) => b.toString(16).padStart(2, "0")).join("");
  return `${prefix}${hex}`;
}

export async function sha256Base64Url(input: string): Promise<string> {
  const data = new TextEncoder().encode(input);
  const digest = await crypto.subtle.digest("SHA-256", data);
  const bytes = new Uint8Array(digest);
  let binary = "";
  for (const b of bytes) binary += String.fromCharCode(b);
  return btoa(binary).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/g, "");
}

export function buildProtectedResourceMetadata(origin: string) {
  return {
    resource: `${origin}/mcp`,
    authorization_servers: [origin],
    bearer_methods_supported: ["header"],
    scopes_supported: ["alarms:read", "alarms:write"]
  };
}

export function buildAuthorizationServerMetadata(origin: string) {
  return {
    issuer: origin,
    authorization_endpoint: `${origin}/oauth/authorize`,
    token_endpoint: `${origin}/oauth/token`,
    registration_endpoint: `${origin}/oauth/register`,
    response_types_supported: ["code"],
    grant_types_supported: ["authorization_code"],
    code_challenge_methods_supported: ["S256"],
    token_endpoint_auth_methods_supported: ["none"],
    scopes_supported: ["alarms:read", "alarms:write"]
  };
}

export async function handleOAuthRegister(req: Request, storage: StorageAdapter): Promise<Response> {
  let body: Record<string, unknown>;
  try {
    body = (await req.json()) as Record<string, unknown>;
  } catch {
    return jsonResponse({ error: "invalid_client_metadata" }, 400);
  }

  const redirectUris = Array.isArray(body.redirect_uris)
    ? body.redirect_uris.filter((u): u is string => typeof u === "string" && u.length > 0)
    : [];
  if (redirectUris.length === 0) {
    return jsonResponse({ error: "invalid_redirect_uri", error_description: "redirect_uris is required" }, 400);
  }

  const clientId = randomToken("cli_", 16);
  const clientName = typeof body.client_name === "string" ? body.client_name : "MCP Client";
  const now = Date.now();

  await storage.saveOAuthClient({
    client_id: clientId,
    client_name: clientName,
    redirect_uris: redirectUris,
    created_at_millis: now
  });

  return jsonResponse(
    {
      client_id: clientId,
      client_name: clientName,
      redirect_uris: redirectUris,
      grant_types: ["authorization_code"],
      response_types: ["code"],
      token_endpoint_auth_method: "none"
    },
    201
  );
}

export async function handleOAuthAuthorize(
  req: Request,
  origin: string,
  storage: StorageAdapter,
  config: OAuthConfig
): Promise<Response> {
  const url = new URL(req.url);
  const clientId = url.searchParams.get("client_id") ?? "";
  const redirectUri = url.searchParams.get("redirect_uri") ?? "";
  const responseType = url.searchParams.get("response_type") ?? "";
  const codeChallenge = url.searchParams.get("code_challenge") ?? "";
  const codeChallengeMethod = url.searchParams.get("code_challenge_method") ?? "S256";
  const clientState = url.searchParams.get("state");
  const scope = url.searchParams.get("scope");

  if (responseType !== "code") {
    return jsonResponse({ error: "unsupported_response_type" }, 400);
  }
  if (!clientId || !redirectUri || !codeChallenge || codeChallengeMethod !== "S256") {
    return jsonResponse({ error: "invalid_request", error_description: "Missing required PKCE S256 parameters" }, 400);
  }

  const client = await storage.getOAuthClient(clientId);
  if (!client || !client.redirect_uris.includes(redirectUri)) {
    return jsonResponse({ error: "invalid_client", error_description: "Unknown client_id or redirect_uri" }, 400);
  }

  const internalState = randomToken("st_", 16);
  await storage.saveOAuthPending({
    state: internalState,
    client_id: clientId,
    redirect_uri: redirectUri,
    code_challenge: codeChallenge,
    code_challenge_method: codeChallengeMethod,
    client_state: clientState,
    scope,
    expires_at_millis: Date.now() + 10 * 60_000
  });

  const ghCallback = `${origin}/oauth/github/callback`;
  const ghAuthUrl = new URL("https://github.com/login/oauth/authorize");
  ghAuthUrl.searchParams.set("client_id", config.githubClientId);
  ghAuthUrl.searchParams.set("redirect_uri", ghCallback);
  ghAuthUrl.searchParams.set("scope", "read:user");
  ghAuthUrl.searchParams.set("state", internalState);

  return Response.redirect(ghAuthUrl.toString(), 302);
}

export async function handleGithubCallback(
  req: Request,
  origin: string,
  storage: StorageAdapter,
  config: OAuthConfig
): Promise<Response> {
  const url = new URL(req.url);
  const ghCode = url.searchParams.get("code");
  const internalState = url.searchParams.get("state");

  if (!ghCode || !internalState) {
    return jsonResponse({ error: "invalid_request", error_description: "Missing code or state" }, 400);
  }

  const pending = await storage.consumeOAuthPending(internalState);
  if (!pending || pending.expires_at_millis < Date.now()) {
    return jsonResponse({ error: "invalid_grant", error_description: "Expired or unknown OAuth state" }, 400);
  }

  const ghCallback = `${origin}/oauth/github/callback`;
  let githubUsername: string;
  try {
    githubUsername = config.exchangeGithubCode
      ? await config.exchangeGithubCode(ghCode, ghCallback)
      : await defaultExchangeGithubCode(ghCode, ghCallback, config.githubClientId, config.githubClientSecret);
  } catch (err) {
    return jsonResponse({ error: "access_denied", error_description: String(err) }, 403);
  }

  const allowed = config.allowedGithubUsers.map((u) => u.trim().toLowerCase()).filter(Boolean);
  if (allowed.length > 0 && !allowed.includes(githubUsername.toLowerCase())) {
    return jsonResponse(
      { error: "access_denied", error_description: `GitHub user '${githubUsername}' is not authorized` },
      403
    );
  }

  const authCode = randomToken("code_", 20);
  await storage.saveOAuthCode({
    code: authCode,
    client_id: pending.client_id,
    redirect_uri: pending.redirect_uri,
    code_challenge: pending.code_challenge,
    github_user: githubUsername,
    expires_at_millis: Date.now() + 5 * 60_000
  });

  const redirect = new URL(pending.redirect_uri);
  redirect.searchParams.set("code", authCode);
  if (pending.client_state) {
    redirect.searchParams.set("state", pending.client_state);
  }
  return Response.redirect(redirect.toString(), 302);
}

export async function handleOAuthToken(req: Request, storage: StorageAdapter): Promise<Response> {
  const contentType = req.headers.get("content-type") ?? "";
  let params: Record<string, string> = {};

  if (contentType.includes("application/x-www-form-urlencoded")) {
    const form = new URLSearchParams(await req.text());
    form.forEach((v, k) => {
      params[k] = v;
    });
  } else {
    try {
      const json = (await req.json()) as Record<string, unknown>;
      for (const [k, v] of Object.entries(json)) {
        if (typeof v === "string") params[k] = v;
      }
    } catch {
      return jsonResponse({ error: "invalid_request" }, 400);
    }
  }

  if (params.grant_type !== "authorization_code") {
    return jsonResponse({ error: "unsupported_grant_type" }, 400);
  }

  const code = params.code ?? "";
  const codeVerifier = params.code_verifier ?? "";
  const redirectUri = params.redirect_uri ?? "";
  const clientId = params.client_id ?? "";

  if (!code || !codeVerifier) {
    return jsonResponse({ error: "invalid_request", error_description: "code and code_verifier required" }, 400);
  }

  const record = await storage.consumeOAuthCode(code);
  if (!record || record.expires_at_millis < Date.now()) {
    return jsonResponse({ error: "invalid_grant", error_description: "Invalid or expired authorization code" }, 400);
  }
  if (clientId && record.client_id !== clientId) {
    return jsonResponse({ error: "invalid_grant", error_description: "client_id mismatch" }, 400);
  }
  if (redirectUri && record.redirect_uri !== redirectUri) {
    return jsonResponse({ error: "invalid_grant", error_description: "redirect_uri mismatch" }, 400);
  }

  const computedChallenge = await sha256Base64Url(codeVerifier);
  if (computedChallenge !== record.code_challenge) {
    return jsonResponse({ error: "invalid_grant", error_description: "PKCE verification failed" }, 400);
  }

  const accessToken = randomToken("mcp_tok_", 28);
  const ttlSeconds = 30 * 24 * 60 * 60; // 30 days
  await storage.saveOAuthToken({
    access_token: accessToken,
    client_id: record.client_id,
    github_user: record.github_user,
    expires_at_millis: Date.now() + ttlSeconds * 1000
  });

  return jsonResponse({
    access_token: accessToken,
    token_type: "Bearer",
    expires_in: ttlSeconds,
    scope: "alarms:read alarms:write"
  });
}

async function defaultExchangeGithubCode(
  code: string,
  redirectUri: string,
  clientId: string,
  clientSecret: string
): Promise<string> {
  const tokenRes = await fetch("https://github.com/login/oauth/access_token", {
    method: "POST",
    headers: {
      Accept: "application/json",
      "Content-Type": "application/json"
    },
    body: JSON.stringify({
      client_id: clientId,
      client_secret: clientSecret,
      code,
      redirect_uri: redirectUri
    })
  });
  const tokenJson = (await tokenRes.json()) as { access_token?: string; error?: string };
  if (!tokenJson.access_token) {
    throw new Error(`GitHub token exchange failed: ${tokenJson.error ?? "unknown"}`);
  }

  const userRes = await fetch("https://api.github.com/user", {
    headers: {
      Authorization: `Bearer ${tokenJson.access_token}`,
      Accept: "application/vnd.github+json",
      "User-Agent": "chrono-mcp-alarm"
    }
  });
  const userJson = (await userRes.json()) as { login?: string };
  if (!userJson.login) {
    throw new Error("Failed to resolve GitHub user login");
  }
  return userJson.login;
}

export function jsonResponse(body: unknown, status = 200, extraHeaders?: Record<string, string>): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: {
      "Content-Type": "application/json; charset=utf-8",
      ...extraHeaders
    }
  });
}
