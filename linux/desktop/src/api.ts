import { invoke } from "@tauri-apps/api/core";

export interface Preferences {
  version: 1; profile: string; bitrate_kbps: number; frame_ms: number; buffer_ms: number;
  auto_route: boolean; reconnect: boolean; autostart: boolean;
}
export interface Device {
  id: string; name: string; suffix: string; paired: boolean; bonded: boolean; adapter_powered: boolean;
}
export interface Snapshot {
  state: string; backend_ready: boolean; sink_available: boolean; phone: string | null;
  rtt_ms: number | null; level: number | null; volume: number | null; muted: boolean | null;
  preferences: Preferences; notice: string; devices: Device[];
}
export type Command = "status" | "diagnostics" | "profile" | "custom" | "auto_route" | "reconnect" |
  "autostart" | "scan" | "list" | "pair" | "authorize" | "connect" | "disconnect" | "forget" |
  "route" | "mute" | "volume" | "test_sound" | "shutdown";
let nextId = 1;
export async function send<T>(command: Command, arg?: unknown): Promise<T> {
  const id = nextId++ >>> 0;
  const raw = await invoke<string>("ipc_request", { request: JSON.stringify({ version: 1, id, command, ...(arg === undefined ? {} : { arg }) }) });
  const r = JSON.parse(raw) as { version: number; id: number; ok: boolean; result: T & { code?: string } };
  if (r.version !== 1 || r.id !== id || typeof r.ok !== "boolean") throw new Error("Daemon protocol mismatch");
  if (!r.ok) throw new Error(r.result?.code === "backend_unavailable" ? "This backend is not available yet." : r.result?.code ?? "Request failed");
  return r.result;
}
