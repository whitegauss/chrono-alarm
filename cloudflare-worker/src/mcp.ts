import type { AlarmRecord, StorageAdapter } from "./storage.ts";

interface JsonRpcRequest {
  jsonrpc?: string;
  id?: string | number | null;
  method?: string;
  params?: Record<string, unknown>;
}

const DATE_RE = /^\d{4}-\d{2}-\d{2}$/;
const TIME_RE = /^(\d{1,2}):(\d{2})$/;

export async function handleMcpJsonRpc(
  rawBody: string,
  storage: StorageAdapter,
  todayProvider: () => string = () => new Date().toISOString().slice(0, 10)
): Promise<string | null> {
  let req: JsonRpcRequest;
  try {
    req = JSON.parse(rawBody) as JsonRpcRequest;
  } catch (e) {
    return JSON.stringify(errorResp(null, -32700, `Parse error: ${String(e)}`));
  }

  if (!req.method || typeof req.method !== "string") {
    return JSON.stringify(errorResp(req.id ?? null, -32600, "Invalid Request: missing method"));
  }

  // Notification (no id) -> 202 Accepted
  if (req.id === undefined) {
    return null;
  }

  const params = req.params ?? {};

  switch (req.method) {
    case "initialize":
      return JSON.stringify(
        okResp(req.id, {
          protocolVersion: "2025-03-26",
          capabilities: { tools: { listChanged: false } },
          serverInfo: { name: "chrono-mcp-alarm", version: "1.0.0" },
          instructions:
            "Date-based Android alarm manager. All alarms are bound to specific YYYY-MM-DD dates and HH:mm times."
        })
      );
    case "ping":
      return JSON.stringify(okResp(req.id, {}));
    case "tools/list":
      return JSON.stringify(okResp(req.id, { tools: TOOL_DEFINITIONS }));
    case "tools/call":
      return JSON.stringify(await handleToolCall(req.id, params, storage, todayProvider));
    default:
      return JSON.stringify(errorResp(req.id, -32601, `Method not found: ${req.method}`));
  }
}

async function handleToolCall(
  id: string | number | null,
  params: Record<string, unknown>,
  storage: StorageAdapter,
  todayProvider: () => string
) {
  const name = typeof params.name === "string" ? params.name : "";
  const args = (params.arguments && typeof params.arguments === "object"
    ? params.arguments
    : {}) as Record<string, unknown>;

  if (!name) return errorResp(id, -32602, "Missing tool name");

  try {
    let payload: unknown;
    switch (name) {
      case "list_alarms":
        payload = await execListAlarms(args, storage, todayProvider);
        break;
      case "set_alarm":
        payload = await execSetAlarm(args, storage);
        break;
      case "batch_set_alarms":
        payload = await execBatchSetAlarms(args, storage);
        break;
      case "update_alarm":
        payload = await execUpdateAlarm(args, storage);
        break;
      case "delete_alarm":
        payload = await execDeleteAlarm(args, storage);
        break;
      case "clear_date_alarms":
        payload = await execClearDateAlarms(args, storage);
        break;
      default:
        return okResp(id, toolError(`Unknown tool: ${name}`));
    }
    return okResp(id, toolSuccess(payload));
  } catch (err) {
    const msg = err instanceof Error ? err.message : String(err);
    await storage.addAgentLog({
      timestamp_millis: Date.now(),
      tool_name: name,
      summary: `エラー: ${msg}`,
      success: false
    });
    return okResp(id, toolError(msg));
  }
}

async function execListAlarms(
  args: Record<string, unknown>,
  storage: StorageAdapter,
  todayProvider: () => string
) {
  const start = typeof args.start_date === "string" ? validateDate(args.start_date) : todayProvider();
  const end = typeof args.end_date === "string" ? validateDate(args.end_date) : addDays(start, 14);
  if (end < start) throw new Error("end_date must not be before start_date");

  const alarms = await storage.listAlarms(start, end);
  await storage.addAgentLog({
    timestamp_millis: Date.now(),
    tool_name: "list_alarms",
    summary: `${start}〜${end} のアラーム一覧取得 (${alarms.length}件)`,
    success: true
  });

  return {
    start_date: start,
    end_date: end,
    count: alarms.length,
    alarms: alarms.map(formatAlarm)
  };
}

async function execSetAlarm(args: Record<string, unknown>, storage: StorageAdapter) {
  if (typeof args.date !== "string") throw new Error("date is required (YYYY-MM-DD)");
  if (typeof args.time !== "string") throw new Error("time is required (HH:mm)");

  const date = validateDate(args.date);
  const { hour, minute } = parseTime(args.time);
  const label = typeof args.label === "string" ? args.label.trim() : "";
  const enabled = typeof args.enabled === "boolean" ? args.enabled : true;
  const snooze = typeof args.snooze_minutes === "number" ? clamp(Math.round(args.snooze_minutes), 1, 60) : 5;

  const alarm: AlarmRecord = {
    id: crypto.randomUUID(),
    date,
    hour,
    minute,
    label,
    enabled,
    snooze_minutes: snooze,
    source: "MCP_AGENT",
    updated_at_millis: Date.now(),
    deleted: false
  };
  await storage.upsertAlarm(alarm);

  const summary = `${alarm.date} ${pad2(hour)}:${pad2(minute)}` + (label ? ` 「${label}」` : "");
  await storage.addAgentLog({
    timestamp_millis: Date.now(),
    tool_name: "set_alarm",
    summary: `${summary} を設定`,
    success: true
  });

  return { status: "created", alarm: formatAlarm(alarm) };
}

async function execBatchSetAlarms(args: Record<string, unknown>, storage: StorageAdapter) {
  if (!Array.isArray(args.alarms) || args.alarms.length === 0) {
    throw new Error("alarms non-empty array is required");
  }

  const created: AlarmRecord[] = [];
  for (const item of args.alarms) {
    if (!item || typeof item !== "object") throw new Error("Invalid alarm item");
    const obj = item as Record<string, unknown>;
    if (typeof obj.date !== "string" || typeof obj.time !== "string") {
      throw new Error("Each alarm requires date (YYYY-MM-DD) and time (HH:mm)");
    }
    const date = validateDate(obj.date);
    const { hour, minute } = parseTime(obj.time);
    const alarm: AlarmRecord = {
      id: crypto.randomUUID(),
      date,
      hour,
      minute,
      label: typeof obj.label === "string" ? obj.label.trim() : "",
      enabled: typeof obj.enabled === "boolean" ? obj.enabled : true,
      snooze_minutes: typeof obj.snooze_minutes === "number" ? clamp(Math.round(obj.snooze_minutes), 1, 60) : 5,
      source: "MCP_AGENT",
      updated_at_millis: Date.now(),
      deleted: false
    };
    await storage.upsertAlarm(alarm);
    created.push(alarm);
  }

  await storage.addAgentLog({
    timestamp_millis: Date.now(),
    tool_name: "batch_set_alarms",
    summary: `${created.length}件のアラームを一括設定`,
    success: true
  });

  return { status: "created", count: created.length, alarms: created.map(formatAlarm) };
}

async function execUpdateAlarm(args: Record<string, unknown>, storage: StorageAdapter) {
  const id = typeof args.id === "string" ? args.id : "";
  if (!id) throw new Error("id (UUID string) is required");

  const existing = await storage.getAlarm(id);
  if (!existing || existing.deleted) throw new Error(`Alarm not found: id=${id}`);

  const date = typeof args.date === "string" ? validateDate(args.date) : existing.date;
  const parsedTime = typeof args.time === "string" ? parseTime(args.time) : { hour: existing.hour, minute: existing.minute };
  const updated: AlarmRecord = {
    ...existing,
    date,
    hour: parsedTime.hour,
    minute: parsedTime.minute,
    label: typeof args.label === "string" ? args.label.trim() : existing.label,
    enabled: typeof args.enabled === "boolean" ? args.enabled : existing.enabled,
    snooze_minutes:
      typeof args.snooze_minutes === "number"
        ? clamp(Math.round(args.snooze_minutes), 1, 60)
        : existing.snooze_minutes,
    updated_at_millis: Date.now()
  };
  await storage.upsertAlarm(updated);

  await storage.addAgentLog({
    timestamp_millis: Date.now(),
    tool_name: "update_alarm",
    summary: `${updated.date} ${pad2(updated.hour)}:${pad2(updated.minute)} (有効=${updated.enabled}) に更新`,
    success: true
  });

  return { status: "updated", alarm: formatAlarm(updated) };
}

async function execDeleteAlarm(args: Record<string, unknown>, storage: StorageAdapter) {
  const id = typeof args.id === "string" ? args.id : "";
  if (!id) throw new Error("id (UUID string) is required");
  const ok = await storage.markDeleted(id, Date.now());
  if (!ok) throw new Error(`Alarm not found: id=${id}`);

  await storage.addAgentLog({
    timestamp_millis: Date.now(),
    tool_name: "delete_alarm",
    summary: `アラーム ${id.slice(0, 8)} を削除`,
    success: true
  });

  return { status: "deleted", id };
}

async function execClearDateAlarms(args: Record<string, unknown>, storage: StorageAdapter) {
  if (typeof args.date !== "string") throw new Error("date is required (YYYY-MM-DD)");
  const date = validateDate(args.date);
  const count = await storage.clearDateAlarms(date, Date.now());

  await storage.addAgentLog({
    timestamp_millis: Date.now(),
    tool_name: "clear_date_alarms",
    summary: `${date} のアラームを全削除 (${count}件)`,
    success: true
  });

  return { status: "cleared", date, deleted_count: count };
}

function validateDate(value: string): string {
  const trimmed = value.trim();
  if (!DATE_RE.test(trimmed)) {
    throw new Error(`Invalid date format '${value}'. Expected YYYY-MM-DD.`);
  }
  const d = new Date(`${trimmed}T00:00:00Z`);
  if (Number.isNaN(d.getTime()) || d.toISOString().slice(0, 10) !== trimmed) {
    throw new Error(`Invalid calendar date '${value}'.`);
  }
  return trimmed;
}

function parseTime(value: string): { hour: number; minute: number } {
  const m = TIME_RE.exec(value.trim());
  if (!m) throw new Error(`Invalid time format '${value}'. Expected HH:mm.`);
  const hour = Number(m[1]);
  const minute = Number(m[2]);
  if (hour < 0 || hour > 23 || minute < 0 || minute > 59) {
    throw new Error(`Invalid time value '${value}'. Expected 00:00..23:59.`);
  }
  return { hour, minute };
}

function addDays(isoDate: string, days: number): string {
  const d = new Date(`${isoDate}T00:00:00Z`);
  d.setUTCDate(d.getUTCDate() + days);
  return d.toISOString().slice(0, 10);
}

function pad2(n: number): string {
  return String(n).padStart(2, "0");
}

function clamp(n: number, min: number, max: number): number {
  return Math.max(min, Math.min(max, n));
}

function formatAlarm(a: AlarmRecord) {
  return {
    id: a.id,
    date: a.date,
    time: `${pad2(a.hour)}:${pad2(a.minute)}`,
    label: a.label,
    enabled: a.enabled,
    snooze_minutes: a.snooze_minutes,
    source: a.source
  };
}

function toolSuccess(payload: unknown) {
  return {
    isError: false,
    content: [{ type: "text", text: JSON.stringify(payload) }]
  };
}

function toolError(message: string) {
  return {
    isError: true,
    content: [{ type: "text", text: message }]
  };
}

function okResp(id: string | number | null, result: unknown) {
  return { jsonrpc: "2.0", id, result };
}

function errorResp(id: string | number | null, code: number, message: string) {
  return { jsonrpc: "2.0", id, error: { code, message } };
}

const TOOL_DEFINITIONS = [
  {
    name: "list_alarms",
    description: "List date-based alarms in a date range (defaults to today through +14 days).",
    inputSchema: {
      type: "object",
      properties: {
        start_date: { type: "string", description: "YYYY-MM-DD (inclusive)" },
        end_date: { type: "string", description: "YYYY-MM-DD (inclusive)" }
      }
    }
  },
  {
    name: "set_alarm",
    description: "Create a new alarm on a specific calendar date (YYYY-MM-DD) and time (HH:mm).",
    inputSchema: {
      type: "object",
      properties: {
        date: { type: "string", description: "YYYY-MM-DD" },
        time: { type: "string", description: "24-hour HH:mm" },
        label: { type: "string" },
        enabled: { type: "boolean" },
        snooze_minutes: { type: "integer" }
      },
      required: ["date", "time"]
    }
  },
  {
    name: "batch_set_alarms",
    description: "Create multiple date-based alarms in one call (ideal for weekly schedules or shift patterns).",
    inputSchema: {
      type: "object",
      properties: {
        alarms: {
          type: "array",
          items: {
            type: "object",
            properties: {
              date: { type: "string" },
              time: { type: "string" },
              label: { type: "string" },
              enabled: { type: "boolean" },
              snooze_minutes: { type: "integer" }
            },
            required: ["date", "time"]
          }
        }
      },
      required: ["alarms"]
    }
  },
  {
    name: "update_alarm",
    description: "Update an existing alarm by ID.",
    inputSchema: {
      type: "object",
      properties: {
        id: { type: "string" },
        date: { type: "string" },
        time: { type: "string" },
        label: { type: "string" },
        enabled: { type: "boolean" },
        snooze_minutes: { type: "integer" }
      },
      required: ["id"]
    }
  },
  {
    name: "delete_alarm",
    description: "Delete a single alarm by ID.",
    inputSchema: {
      type: "object",
      properties: { id: { type: "string" } },
      required: ["id"]
    }
  },
  {
    name: "clear_date_alarms",
    description: "Delete all alarms scheduled on a specific date (YYYY-MM-DD).",
    inputSchema: {
      type: "object",
      properties: { date: { type: "string" } },
      required: ["date"]
    }
  }
];
