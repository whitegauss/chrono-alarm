export interface AlarmRecord {
  id: string;
  date: string; // YYYY-MM-DD
  hour: number;
  minute: number;
  label: string;
  enabled: boolean;
  snooze_minutes: number;
  source: string; // USER | MCP_AGENT | INTENT
  updated_at_millis: number;
  deleted: boolean;
}

export interface AgentLogRecord {
  id?: number;
  timestamp_millis: number;
  tool_name: string;
  summary: string;
  success: boolean;
}

export interface OAuthClientRecord {
  client_id: string;
  client_name: string;
  redirect_uris: string[];
  created_at_millis: number;
}

export interface OAuthPendingRecord {
  state: string;
  client_id: string;
  redirect_uri: string;
  code_challenge: string;
  code_challenge_method: string;
  client_state: string | null;
  scope: string | null;
  expires_at_millis: number;
}

export interface OAuthCodeRecord {
  code: string;
  client_id: string;
  redirect_uri: string;
  code_challenge: string;
  github_user: string;
  expires_at_millis: number;
}

export interface OAuthTokenRecord {
  access_token: string;
  client_id: string;
  github_user: string;
  expires_at_millis: number;
}

export interface StorageAdapter {
  listAlarms(startDate: string, endDate: string): Promise<AlarmRecord[]>;
  listAllAlarmsIncludingDeleted(): Promise<AlarmRecord[]>;
  getAlarm(id: string): Promise<AlarmRecord | null>;
  upsertAlarm(alarm: AlarmRecord): Promise<void>;
  markDeleted(id: string, nowMillis: number): Promise<boolean>;
  clearDateAlarms(date: string, nowMillis: number): Promise<number>;

  addAgentLog(log: AgentLogRecord): Promise<void>;
  listRecentAgentLogs(limit: number): Promise<AgentLogRecord[]>;

  saveOAuthClient(client: OAuthClientRecord): Promise<void>;
  getOAuthClient(clientId: string): Promise<OAuthClientRecord | null>;

  saveOAuthPending(pending: OAuthPendingRecord): Promise<void>;
  consumeOAuthPending(state: string): Promise<OAuthPendingRecord | null>;

  saveOAuthCode(code: OAuthCodeRecord): Promise<void>;
  consumeOAuthCode(code: string): Promise<OAuthCodeRecord | null>;

  saveOAuthToken(token: OAuthTokenRecord): Promise<void>;
  getOAuthToken(accessToken: string): Promise<OAuthTokenRecord | null>;
}

export interface Env {
  DB: D1Database;
  GITHUB_CLIENT_ID: string;
  GITHUB_CLIENT_SECRET: string;
  ALLOWED_GITHUB_USERS: string;
  SYNC_API_TOKEN: string;
}

export class D1StorageAdapter implements StorageAdapter {
  constructor(private readonly db: D1Database) {}

  async listAlarms(startDate: string, endDate: string): Promise<AlarmRecord[]> {
    const res = await this.db
      .prepare(
        `SELECT * FROM alarms WHERE deleted = 0 AND date >= ? AND date <= ? ORDER BY date ASC, hour ASC, minute ASC`
      )
      .bind(startDate, endDate)
      .all<Record<string, unknown>>();
    return (res.results ?? []).map(rowToAlarm);
  }

  async listAllAlarmsIncludingDeleted(): Promise<AlarmRecord[]> {
    const res = await this.db
      .prepare(`SELECT * FROM alarms ORDER BY date ASC, hour ASC, minute ASC`)
      .all<Record<string, unknown>>();
    return (res.results ?? []).map(rowToAlarm);
  }

  async getAlarm(id: string): Promise<AlarmRecord | null> {
    const row = await this.db
      .prepare(`SELECT * FROM alarms WHERE id = ? LIMIT 1`)
      .bind(id)
      .first<Record<string, unknown>>();
    return row ? rowToAlarm(row) : null;
  }

  async upsertAlarm(alarm: AlarmRecord): Promise<void> {
    await this.db
      .prepare(
        `INSERT INTO alarms (id, date, hour, minute, label, enabled, snooze_minutes, source, updated_at_millis, deleted)
         VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
         ON CONFLICT(id) DO UPDATE SET
           date = excluded.date,
           hour = excluded.hour,
           minute = excluded.minute,
           label = excluded.label,
           enabled = excluded.enabled,
           snooze_minutes = excluded.snooze_minutes,
           source = excluded.source,
           updated_at_millis = excluded.updated_at_millis,
           deleted = excluded.deleted`
      )
      .bind(
        alarm.id,
        alarm.date,
        alarm.hour,
        alarm.minute,
        alarm.label,
        alarm.enabled ? 1 : 0,
        alarm.snooze_minutes,
        alarm.source,
        alarm.updated_at_millis,
        alarm.deleted ? 1 : 0
      )
      .run();
  }

  async markDeleted(id: string, nowMillis: number): Promise<boolean> {
    const existing = await this.getAlarm(id);
    if (!existing || existing.deleted) return false;
    await this.db
      .prepare(`UPDATE alarms SET deleted = 1, enabled = 0, updated_at_millis = ? WHERE id = ?`)
      .bind(nowMillis, id)
      .run();
    return true;
  }

  async clearDateAlarms(date: string, nowMillis: number): Promise<number> {
    const res = await this.db
      .prepare(`UPDATE alarms SET deleted = 1, enabled = 0, updated_at_millis = ? WHERE date = ? AND deleted = 0`)
      .bind(nowMillis, date)
      .run();
    return res.meta?.changes ?? 0;
  }

  async addAgentLog(log: AgentLogRecord): Promise<void> {
    await this.db
      .prepare(`INSERT INTO agent_logs (timestamp_millis, tool_name, summary, success) VALUES (?, ?, ?, ?)`)
      .bind(log.timestamp_millis, log.tool_name, log.summary, log.success ? 1 : 0)
      .run();
  }

  async listRecentAgentLogs(limit: number): Promise<AgentLogRecord[]> {
    const res = await this.db
      .prepare(`SELECT * FROM agent_logs ORDER BY timestamp_millis DESC LIMIT ?`)
      .bind(limit)
      .all<Record<string, unknown>>();
    return (res.results ?? []).map((r) => ({
      id: Number(r.id),
      timestamp_millis: Number(r.timestamp_millis),
      tool_name: String(r.tool_name),
      summary: String(r.summary),
      success: Number(r.success) === 1
    }));
  }

  async saveOAuthClient(client: OAuthClientRecord): Promise<void> {
    await this.db
      .prepare(
        `INSERT OR REPLACE INTO oauth_clients (client_id, client_name, redirect_uris, created_at_millis) VALUES (?, ?, ?, ?)`
      )
      .bind(client.client_id, client.client_name, JSON.stringify(client.redirect_uris), client.created_at_millis)
      .run();
  }

  async getOAuthClient(clientId: string): Promise<OAuthClientRecord | null> {
    const row = await this.db
      .prepare(`SELECT * FROM oauth_clients WHERE client_id = ? LIMIT 1`)
      .bind(clientId)
      .first<Record<string, unknown>>();
    if (!row) return null;
    return {
      client_id: String(row.client_id),
      client_name: String(row.client_name),
      redirect_uris: JSON.parse(String(row.redirect_uris)) as string[],
      created_at_millis: Number(row.created_at_millis)
    };
  }

  async saveOAuthPending(pending: OAuthPendingRecord): Promise<void> {
    await this.db
      .prepare(
        `INSERT OR REPLACE INTO oauth_pending (state, client_id, redirect_uri, code_challenge, code_challenge_method, client_state, scope, expires_at_millis)
         VALUES (?, ?, ?, ?, ?, ?, ?, ?)`
      )
      .bind(
        pending.state,
        pending.client_id,
        pending.redirect_uri,
        pending.code_challenge,
        pending.code_challenge_method,
        pending.client_state,
        pending.scope,
        pending.expires_at_millis
      )
      .run();
  }

  async consumeOAuthPending(state: string): Promise<OAuthPendingRecord | null> {
    const row = await this.db
      .prepare(`SELECT * FROM oauth_pending WHERE state = ? LIMIT 1`)
      .bind(state)
      .first<Record<string, unknown>>();
    if (!row) return null;
    await this.db.prepare(`DELETE FROM oauth_pending WHERE state = ?`).bind(state).run();
    return {
      state: String(row.state),
      client_id: String(row.client_id),
      redirect_uri: String(row.redirect_uri),
      code_challenge: String(row.code_challenge),
      code_challenge_method: String(row.code_challenge_method),
      client_state: row.client_state ? String(row.client_state) : null,
      scope: row.scope ? String(row.scope) : null,
      expires_at_millis: Number(row.expires_at_millis)
    };
  }

  async saveOAuthCode(code: OAuthCodeRecord): Promise<void> {
    await this.db
      .prepare(
        `INSERT OR REPLACE INTO oauth_codes (code, client_id, redirect_uri, code_challenge, github_user, expires_at_millis)
         VALUES (?, ?, ?, ?, ?, ?)`
      )
      .bind(code.code, code.client_id, code.redirect_uri, code.code_challenge, code.github_user, code.expires_at_millis)
      .run();
  }

  async consumeOAuthCode(code: string): Promise<OAuthCodeRecord | null> {
    const row = await this.db
      .prepare(`SELECT * FROM oauth_codes WHERE code = ? LIMIT 1`)
      .bind(code)
      .first<Record<string, unknown>>();
    if (!row) return null;
    await this.db.prepare(`DELETE FROM oauth_codes WHERE code = ?`).bind(code).run();
    return {
      code: String(row.code),
      client_id: String(row.client_id),
      redirect_uri: String(row.redirect_uri),
      code_challenge: String(row.code_challenge),
      github_user: String(row.github_user),
      expires_at_millis: Number(row.expires_at_millis)
    };
  }

  async saveOAuthToken(token: OAuthTokenRecord): Promise<void> {
    await this.db
      .prepare(`INSERT OR REPLACE INTO oauth_tokens (access_token, client_id, github_user, expires_at_millis) VALUES (?, ?, ?, ?)`)
      .bind(token.access_token, token.client_id, token.github_user, token.expires_at_millis)
      .run();
  }

  async getOAuthToken(accessToken: string): Promise<OAuthTokenRecord | null> {
    const row = await this.db
      .prepare(`SELECT * FROM oauth_tokens WHERE access_token = ? LIMIT 1`)
      .bind(accessToken)
      .first<Record<string, unknown>>();
    if (!row) return null;
    return {
      access_token: String(row.access_token),
      client_id: String(row.client_id),
      github_user: String(row.github_user),
      expires_at_millis: Number(row.expires_at_millis)
    };
  }
}

function rowToAlarm(r: Record<string, unknown>): AlarmRecord {
  return {
    id: String(r.id),
    date: String(r.date),
    hour: Number(r.hour),
    minute: Number(r.minute),
    label: String(r.label ?? ""),
    enabled: Number(r.enabled) === 1,
    snooze_minutes: Number(r.snooze_minutes ?? 5),
    source: String(r.source ?? "USER"),
    updated_at_millis: Number(r.updated_at_millis),
    deleted: Number(r.deleted) === 1
  };
}
