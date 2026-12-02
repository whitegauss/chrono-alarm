import assert from "node:assert/strict";
import { describe, it } from "node:test";
import { createWorkerHandler } from "../src/app.ts";
import { sha256Base64Url } from "../src/oauth.ts";
import type {
  AgentLogRecord,
  AlarmRecord,
  OAuthClientRecord,
  OAuthCodeRecord,
  OAuthPendingRecord,
  OAuthTokenRecord,
  StorageAdapter
} from "../src/storage.ts";

class InMemoryStorage implements StorageAdapter {
  alarms = new Map<string, AlarmRecord>();
  logs: AgentLogRecord[] = [];
  clients = new Map<string, OAuthClientRecord>();
  pending = new Map<string, OAuthPendingRecord>();
  codes = new Map<string, OAuthCodeRecord>();
  tokens = new Map<string, OAuthTokenRecord>();

  async listAlarms(startDate: string, endDate: string): Promise<AlarmRecord[]> {
    return Array.from(this.alarms.values())
      .filter((a) => !a.deleted && a.date >= startDate && a.date <= endDate)
      .sort((a, b) => a.date.localeCompare(b.date) || a.hour - b.hour || a.minute - b.minute);
  }
  async listAllAlarmsIncludingDeleted(): Promise<AlarmRecord[]> {
    return Array.from(this.alarms.values());
  }
  async getAlarm(id: string): Promise<AlarmRecord | null> {
    return this.alarms.get(id) ?? null;
  }
  async upsertAlarm(alarm: AlarmRecord): Promise<void> {
    this.alarms.set(alarm.id, alarm);
  }
  async markDeleted(id: string, nowMillis: number): Promise<boolean> {
    const a = this.alarms.get(id);
    if (!a || a.deleted) return false;
    this.alarms.set(id, { ...a, deleted: true, enabled: false, updated_at_millis: nowMillis });
    return true;
  }
  async clearDateAlarms(date: string, nowMillis: number): Promise<number> {
    let count = 0;
    for (const [id, a] of this.alarms.entries()) {
      if (!a.deleted && a.date === date) {
        this.alarms.set(id, { ...a, deleted: true, enabled: false, updated_at_millis: nowMillis });
        count++;
      }
    }
    return count;
  }
  async addAgentLog(log: AgentLogRecord): Promise<void> {
    this.logs.unshift({ ...log, id: this.logs.length + 1 });
  }
  async listRecentAgentLogs(limit: number): Promise<AgentLogRecord[]> {
    return this.logs.slice(0, limit);
  }
  async saveOAuthClient(client: OAuthClientRecord): Promise<void> {
    this.clients.set(client.client_id, client);
  }
  async getOAuthClient(clientId: string): Promise<OAuthClientRecord | null> {
    return this.clients.get(clientId) ?? null;
  }
  async saveOAuthPending(p: OAuthPendingRecord): Promise<void> {
    this.pending.set(p.state, p);
  }
  async consumeOAuthPending(state: string): Promise<OAuthPendingRecord | null> {
    const p = this.pending.get(state) ?? null;
    this.pending.delete(state);
    return p;
  }
  async saveOAuthCode(code: OAuthCodeRecord): Promise<void> {
    this.codes.set(code.code, code);
  }
  async consumeOAuthCode(code: string): Promise<OAuthCodeRecord | null> {
    const c = this.codes.get(code) ?? null;
    this.codes.delete(code);
    return c;
  }
  async saveOAuthToken(token: OAuthTokenRecord): Promise<void> {
    this.tokens.set(token.access_token, token);
  }
  async getOAuthToken(accessToken: string): Promise<OAuthTokenRecord | null> {
    return this.tokens.get(accessToken) ?? null;
  }
}

describe("ChronoMCP Cloudflare Worker", () => {
  const origin = "https://chrono-mcp-alarm.example.workers.dev";

  it("completes MCP OAuth 2.1 + PKCE + GitHub whitelist flow and executes MCP tools", async () => {
    const storage = new InMemoryStorage();
    const handler = createWorkerHandler(storage, {
      githubClientId: "gh-id",
      githubClientSecret: "gh-secret",
      allowedGithubUsers: ["whitegauss"],
      syncApiToken: "sync-secret",
      todayProvider: () => "2026-12-02",
      exchangeGithubCode: async (code) => (code === "valid-gh-code" ? "whitegauss" : "intruder")
    });

    // 1. Unauthenticated /mcp returns 401 + WWW-Authenticate
    const unauth = await handler(
      new Request(`${origin}/mcp`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ jsonrpc: "2.0", id: 1, method: "ping" })
      })
    );
    assert.equal(unauth.status, 401);
    assert.ok(unauth.headers.get("www-authenticate")?.includes("oauth-protected-resource"));

    // 2. Metadata discovery
    const prm = await handler(new Request(`${origin}/.well-known/oauth-protected-resource`));
    assert.equal(prm.status, 200);
    const asm = await handler(new Request(`${origin}/.well-known/oauth-authorization-server`));
    assert.equal(asm.status, 200);

    // 3. Dynamic Client Registration
    const reg = await handler(
      new Request(`${origin}/oauth/register`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          client_name: "Claude Connector",
          redirect_uris: ["https://claude.ai/api/mcp/auth_callback"]
        })
      })
    );
    assert.equal(reg.status, 201);
    const { client_id } = (await reg.json()) as { client_id: string };

    // 4. Authorize with PKCE S256
    const codeVerifier = "super-secret-pkce-verifier-string-1234567890";
    const codeChallenge = await sha256Base64Url(codeVerifier);
    const authUrl = new URL(`${origin}/oauth/authorize`);
    authUrl.searchParams.set("response_type", "code");
    authUrl.searchParams.set("client_id", client_id);
    authUrl.searchParams.set("redirect_uri", "https://claude.ai/api/mcp/auth_callback");
    authUrl.searchParams.set("code_challenge", codeChallenge);
    authUrl.searchParams.set("code_challenge_method", "S256");
    authUrl.searchParams.set("state", "claude-state-1");

    const authRes = await handler(new Request(authUrl.toString()));
    assert.equal(authRes.status, 302);
    const ghRedirect = new URL(authRes.headers.get("location")!);
    assert.equal(ghRedirect.hostname, "github.com");
    const internalState = ghRedirect.searchParams.get("state")!;

    // 5. GitHub callback (allowed user)
    const cbRes = await handler(
      new Request(`${origin}/oauth/github/callback?code=valid-gh-code&state=${internalState}`)
    );
    assert.equal(cbRes.status, 302);
    const clientCallback = new URL(cbRes.headers.get("location")!);
    assert.equal(clientCallback.searchParams.get("state"), "claude-state-1");
    const authCode = clientCallback.searchParams.get("code")!;

    // 6. Exchange code for access token
    const tokenRes = await handler(
      new Request(`${origin}/oauth/token`, {
        method: "POST",
        headers: { "Content-Type": "application/x-www-form-urlencoded" },
        body: new URLSearchParams({
          grant_type: "authorization_code",
          code: authCode,
          client_id,
          redirect_uri: "https://claude.ai/api/mcp/auth_callback",
          code_verifier: codeVerifier
        })
      })
    );
    assert.equal(tokenRes.status, 200);
    const { access_token } = (await tokenRes.json()) as { access_token: string };
    assert.ok(access_token.startsWith("mcp_tok_"));

    // 7. Call MCP set_alarm & list_alarms with OAuth Bearer token
    const setRes = await handler(
      new Request(`${origin}/mcp`, {
        method: "POST",
        headers: {
          "Content-Type": "application/json",
          Authorization: `Bearer ${access_token}`
        },
        body: JSON.stringify({
          jsonrpc: "2.0",
          id: 2,
          method: "tools/call",
          params: {
            name: "set_alarm",
            arguments: { date: "2026-12-03", time: "06:30", label: "早番" }
          }
        })
      })
    );
    assert.equal(setRes.status, 200);
    const setJson = (await setRes.json()) as { result: { isError: boolean; content: [{ text: string }] } };
    assert.equal(setJson.result.isError, false);

    // 8. Android Sync API merges bi-directionally (Last-Write-Wins)
    const syncRes = await handler(
      new Request(`${origin}/api/v1/sync`, {
        method: "POST",
        headers: {
          "Content-Type": "application/json",
          Authorization: "Bearer sync-secret"
        },
        body: JSON.stringify({
          alarms: [
            {
              id: "android-local-uuid-1",
              date: "2026-12-04",
              hour: 8,
              minute: 0,
              label: "在宅",
              enabled: true,
              snooze_minutes: 5,
              source: "USER",
              updated_at_millis: Date.now(),
              deleted: false
            }
          ]
        })
      })
    );
    assert.equal(syncRes.status, 200);
    const syncJson = (await syncRes.json()) as { alarms: AlarmRecord[]; agent_logs: AgentLogRecord[] };
    assert.equal(syncJson.alarms.length, 2);
    assert.ok(syncJson.agent_logs.length >= 1);
  });

  it("rejects unauthorized GitHub users with 403", async () => {
    const storage = new InMemoryStorage();
    const handler = createWorkerHandler(storage, {
      githubClientId: "gh-id",
      githubClientSecret: "gh-secret",
      allowedGithubUsers: ["whitegauss"],
      syncApiToken: "sync-secret",
      exchangeGithubCode: async () => "someone-else"
    });

    const reg = await handler(
      new Request(`${origin}/oauth/register`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ redirect_uris: ["https://gemini.google.com/callback"] })
      })
    );
    const { client_id } = (await reg.json()) as { client_id: string };
    const challenge = await sha256Base64Url("verifier-xyz");
    const authRes = await handler(
      new Request(
        `${origin}/oauth/authorize?response_type=code&client_id=${client_id}&redirect_uri=https://gemini.google.com/callback&code_challenge=${challenge}&code_challenge_method=S256`
      )
    );
    const state = new URL(authRes.headers.get("location")!).searchParams.get("state")!;
    const cbRes = await handler(new Request(`${origin}/oauth/github/callback?code=any&state=${state}`));
    assert.equal(cbRes.status, 403);
  });
});
