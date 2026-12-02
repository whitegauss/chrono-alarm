import { handleMcpJsonRpc } from "./mcp.ts";
import {
  buildAuthorizationServerMetadata,
  buildProtectedResourceMetadata,
  handleGithubCallback,
  handleOAuthAuthorize,
  handleOAuthRegister,
  handleOAuthToken,
  jsonResponse,
  type OAuthConfig
} from "./oauth.ts";
import type { AlarmRecord, StorageAdapter } from "./storage.ts";

export interface AppConfig extends OAuthConfig {
  syncApiToken: string;
  todayProvider?: () => string;
}

export function createWorkerHandler(storage: StorageAdapter, config: AppConfig) {
  return async function handleRequest(req: Request): Promise<Response> {
    const url = new URL(req.url);
    const origin = url.origin;
    const path = url.pathname;

    // CORS preflight for web MCP clients
    if (req.method === "OPTIONS") {
      return new Response(null, { status: 204, headers: corsHeaders() });
    }

    let response: Response;

    if (req.method === "GET" && path === "/health") {
      response = jsonResponse({ status: "ok", server: "chrono-mcp-worker" });
    } else if (req.method === "GET" && path === "/.well-known/oauth-protected-resource") {
      response = jsonResponse(buildProtectedResourceMetadata(origin));
    } else if (req.method === "GET" && path === "/.well-known/oauth-authorization-server") {
      response = jsonResponse(buildAuthorizationServerMetadata(origin));
    } else if (req.method === "POST" && path === "/oauth/register") {
      response = await handleOAuthRegister(req, storage);
    } else if (req.method === "GET" && path === "/oauth/authorize") {
      response = await handleOAuthAuthorize(req, origin, storage, config);
    } else if (req.method === "GET" && path === "/oauth/github/callback") {
      response = await handleGithubCallback(req, origin, storage, config);
    } else if (req.method === "POST" && path === "/oauth/token") {
      response = await handleOAuthToken(req, storage);
    } else if (req.method === "POST" && path === "/mcp") {
      response = await handleProtectedMcp(req, origin, storage, config);
    } else if (req.method === "POST" && path === "/api/v1/sync") {
      response = await handleSync(req, storage, config.syncApiToken);
    } else {
      response = jsonResponse({ error: "not_found" }, 404);
    }

    const withCors = new Response(response.body, response);
    for (const [k, v] of Object.entries(corsHeaders())) {
      withCors.headers.set(k, v);
    }
    return withCors;
  };
}

async function handleProtectedMcp(
  req: Request,
  origin: string,
  storage: StorageAdapter,
  config: AppConfig
): Promise<Response> {
  const authHeader = req.headers.get("authorization") ?? "";
  const token = authHeader.startsWith("Bearer ") ? authHeader.slice(7).trim() : "";

  let authorized = false;
  if (token) {
    // Allow either OAuth access token (Muse/Gemini/OpenClaw) or static SYNC_API_TOKEN (direct testing)
    if (config.syncApiToken && token === config.syncApiToken) {
      authorized = true;
    } else {
      const record = await storage.getOAuthToken(token);
      if (record && record.expires_at_millis > Date.now()) {
        authorized = true;
      }
    }
  }

  if (!authorized) {
    return jsonResponse(
      { jsonrpc: "2.0", error: { code: -32001, message: "Unauthorized" } },
      401,
      {
        "WWW-Authenticate": `Bearer resource_metadata="${origin}/.well-known/oauth-protected-resource"`
      }
    );
  }

  const rawBody = await req.text();
  const result = await handleMcpJsonRpc(rawBody, storage, config.todayProvider);
  if (result === null) {
    return new Response("", { status: 202 });
  }
  return new Response(result, {
    status: 200,
    headers: { "Content-Type": "application/json; charset=utf-8" }
  });
}

async function handleSync(
  req: Request,
  storage: StorageAdapter,
  expectedSyncToken: string
): Promise<Response> {
  const authHeader = req.headers.get("authorization") ?? "";
  const token = authHeader.startsWith("Bearer ") ? authHeader.slice(7).trim() : "";
  if (!expectedSyncToken || token !== expectedSyncToken) {
    return jsonResponse({ error: "unauthorized" }, 401);
  }

  let body: { alarms?: AlarmRecord[] };
  try {
    body = (await req.json()) as { alarms?: AlarmRecord[] };
  } catch {
    return jsonResponse({ error: "invalid_json" }, 400);
  }

  // Last-Write-Wins merge for incoming client alarms
  const incoming = Array.isArray(body.alarms) ? body.alarms : [];
  for (const clientAlarm of incoming) {
    if (!clientAlarm.id || !clientAlarm.date) continue;
    const serverAlarm = await storage.getAlarm(clientAlarm.id);
    if (!serverAlarm || clientAlarm.updated_at_millis > serverAlarm.updated_at_millis) {
      await storage.upsertAlarm({
        id: clientAlarm.id,
        date: clientAlarm.date,
        hour: Number(clientAlarm.hour),
        minute: Number(clientAlarm.minute),
        label: String(clientAlarm.label ?? ""),
        enabled: Boolean(clientAlarm.enabled),
        snooze_minutes: Number(clientAlarm.snooze_minutes ?? 5),
        source: String(clientAlarm.source ?? "USER"),
        updated_at_millis: Number(clientAlarm.updated_at_millis),
        deleted: Boolean(clientAlarm.deleted)
      });
    }
  }

  const mergedAlarms = await storage.listAllAlarmsIncludingDeleted();
  const recentLogs = await storage.listRecentAgentLogs(30);

  return jsonResponse({
    server_time_millis: Date.now(),
    alarms: mergedAlarms,
    agent_logs: recentLogs
  });
}

function corsHeaders(): Record<string, string> {
  return {
    "Access-Control-Allow-Origin": "*",
    "Access-Control-Allow-Methods": "GET, POST, OPTIONS",
    "Access-Control-Allow-Headers": "Content-Type, Authorization"
  };
}
