import { DurableObject } from "cloudflare:workers";
import { SameDreamEngineBridge } from "./engine/samedream-shared-core.mjs";

const bridge = SameDreamEngineBridge.getInstance();
const CODE_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";

function generateRoomCode(): string {
  const arr = new Uint8Array(6);
  crypto.getRandomValues(arr);
  let out = "";
  for (let i = 0; i < 6; i++) {
    out += CODE_CHARS[arr[i] % CODE_CHARS.length];
  }
  return out;
}

function randomId(prefix: string): string {
  return prefix + crypto.randomUUID().replace(/-/g, "").slice(0, 10);
}

const CORS_HEADERS = {
  "access-control-allow-origin": "*",
  "access-control-allow-methods": "GET, POST, DELETE, OPTIONS",
  "access-control-allow-headers": "Content-Type",
};

function jsonResponse(body: unknown, status = 200): Response {
  const text = typeof body === "string" ? body : JSON.stringify(body);
  return new Response(text, {
    status,
    headers: {
      "content-type": "application/json; charset=utf-8",
      ...CORS_HEADERS,
    },
  });
}

export interface Env {
  ASSETS: Fetcher;
  ROOMS: DurableObjectNamespace<RoomDurableObject>;
  CATALOG: DurableObjectNamespace<LevelCatalogDurableObject>;
}

function generateLevelCode(): string {
  const arr = new Uint8Array(4);
  crypto.getRandomValues(arr);
  let out = "LV-";
  for (let i = 0; i < 4; i++) {
    out += CODE_CHARS[arr[i] % CODE_CHARS.length];
  }
  return out;
}

export class LevelCatalogDurableObject extends DurableObject<Env> {
  private initialized = false;

  private ensureTable() {
    if (this.initialized) return;
    this.ctx.storage.sql.exec(`
      CREATE TABLE IF NOT EXISTS community_levels (
        level_code TEXT PRIMARY KEY,
        edit_key TEXT NOT NULL,
        meta_json TEXT NOT NULL,
        pack_json TEXT NOT NULL,
        play_count INTEGER NOT NULL DEFAULT 0,
        clear_count INTEGER NOT NULL DEFAULT 0,
        likes INTEGER NOT NULL DEFAULT 0,
        created_at_ms INTEGER NOT NULL
      )
    `);
    this.initialized = true;
  }

  async fetch(request: Request): Promise<Response> {
    this.ensureTable();
    const url = new URL(request.url);

    if (url.pathname === "/list" && request.method === "GET") {
      const rows = this.ctx.storage.sql
        .exec(
          `SELECT level_code, meta_json, play_count, clear_count, likes, created_at_ms
           FROM community_levels ORDER BY created_at_ms DESC LIMIT 40`
        )
        .toArray();
      const summaries = rows.map((r: any) => ({
        levelCode: r.level_code,
        meta: JSON.parse(String(r.meta_json)),
        playCount: Number(r.play_count),
        clearCount: Number(r.clear_count),
        likes: Number(r.likes),
        createdAtEpochMs: Number(r.created_at_ms),
      }));
      return jsonResponse(summaries, 200);
    }

    const getMatch = url.pathname.match(/^\/item\/([A-Za-z0-9\-]{4,12})$/);
    if (getMatch && request.method === "GET") {
      const code = getMatch[1].toUpperCase();
      const rows = this.ctx.storage.sql
        .exec(`SELECT pack_json FROM community_levels WHERE level_code = ?`, code)
        .toArray();
      if (rows.length === 0) {
        return jsonResponse({ error: "未找到该社区关卡码" }, 404);
      }
      this.ctx.storage.sql.exec(
        `UPDATE community_levels SET play_count = play_count + 1 WHERE level_code = ?`,
        code
      );
      return jsonResponse(String((rows[0] as any).pack_json), 200);
    }

    if (getMatch && request.method === "DELETE") {
      const code = getMatch[1].toUpperCase();
      const editKey = url.searchParams.get("editKey") ?? "";
      const rows = this.ctx.storage.sql
        .exec(`SELECT edit_key FROM community_levels WHERE level_code = ?`, code)
        .toArray();
      if (rows.length === 0) return jsonResponse({ error: "关卡不存在" }, 404);
      if (String((rows[0] as any).edit_key) !== editKey) {
        return jsonResponse({ error: "管理密钥不匹配，无权下架" }, 403);
      }
      this.ctx.storage.sql.exec(`DELETE FROM community_levels WHERE level_code = ?`, code);
      return jsonResponse({ ok: true }, 200);
    }

    if (url.pathname === "/publish" && request.method === "POST") {
      const body = (await request.json()) as { level?: unknown };
      if (!body || !body.level) {
        return jsonResponse({ error: "缺少 level 字段" }, 400);
      }
      const packJson = JSON.stringify(body.level);
      const val = JSON.parse(bridge.validateLevelJson(packJson)) as {
        ok: boolean;
        error?: string;
        levelMetaJson?: string;
        report?: unknown;
      };
      if (!val.ok || !val.levelMetaJson) {
        return jsonResponse({ error: val.error ?? "关卡未通过服务端可解性校验" }, 400);
      }

      let code = generateLevelCode();
      for (let attempt = 0; attempt < 6; attempt++) {
        const exists = this.ctx.storage.sql
          .exec(`SELECT 1 FROM community_levels WHERE level_code = ?`, code)
          .toArray();
        if (exists.length === 0) break;
        code = generateLevelCode();
      }
      const editKey = randomId("ek_");
      const now = Date.now();
      this.ctx.storage.sql.exec(
        `INSERT INTO community_levels (level_code, edit_key, meta_json, pack_json, created_at_ms)
         VALUES (?, ?, ?, ?, ?)`,
        code,
        editKey,
        val.levelMetaJson,
        packJson,
        now
      );
      return jsonResponse(
        {
          levelCode: code,
          editKey,
          validation: val.report,
        },
        201
      );
    }

    return jsonResponse({ error: "Not Found" }, 404);
  }
}

export class RoomDurableObject extends DurableObject<Env> {
  private stateJson: string | null = null;
  private tokenMap: Record<string, string> = {};
  private loaded = false;

  private async ensureLoaded() {
    if (this.loaded) return;
    this.stateJson = (await this.ctx.storage.get<string>("stateJson")) ?? null;
    this.tokenMap = (await this.ctx.storage.get<Record<string, string>>("tokenMap")) ?? {};
    this.loaded = true;
  }

  private async persist() {
    if (this.stateJson != null) {
      await this.ctx.storage.put("stateJson", this.stateJson);
    }
    await this.ctx.storage.put("tokenMap", this.tokenMap);
  }

  private getStateObj(): any | null {
    return this.stateJson ? JSON.parse(this.stateJson) : null;
  }

  private setStateObj(obj: any) {
    this.stateJson = JSON.stringify(obj);
  }

  private getConnectedPlayerIds(): Set<string> {
    const ids = new Set<string>();
    for (const ws of this.ctx.getWebSockets()) {
      const tags = this.ctx.getTags(ws);
      if (tags.length > 0) ids.add(tags[0]);
    }
    return ids;
  }

  private syncConnectedFlags() {
    const st = this.getStateObj();
    if (!st) return;
    const online = this.getConnectedPlayerIds();
    st.players = st.players.map((p: any) => ({ ...p, isConnected: online.has(p.playerId) }));
    this.setStateObj(st);
  }

  private broadcastSnapshots() {
    if (!this.stateJson) return;
    this.syncConnectedFlags();
    for (const ws of this.ctx.getWebSockets()) {
      const tags = this.ctx.getTags(ws);
      const pid = tags[0];
      if (!pid) continue;
      this.sendSnapshotToSocket(ws, pid);
    }
  }

  private sendSnapshotToSocket(ws: WebSocket, playerId: string) {
    if (!this.stateJson) return;
    try {
      const viewJson = bridge.projectForPlayerJson(this.stateJson, playerId);
      ws.send(`{"type":"SNAPSHOT","view":${viewJson}}`);
    } catch {
      // ignore broken socket
    }
  }

  private sendError(ws: WebSocket, code: string, message: string) {
    try {
      ws.send(JSON.stringify({ type: "ERROR", code, message }));
    } catch {
      // ignore
    }
  }

  async fetch(request: Request): Promise<Response> {
    await this.ensureLoaded();
    const url = new URL(request.url);

    // 1. Create room inside this Durable Object
    if (url.pathname === "/create" && request.method === "POST") {
      const req = (await request.json()) as {
        roomCode: string;
        nickname?: string;
        presetLevelId?: string | null;
        customLevel?: unknown | null;
        turnTimeoutSec?: number | null;
      };
      const nick = (req.nickname ?? "").trim().slice(0, 16) || "室友房主";
      const hostId = randomId("p_");
      const token = randomId("t_");
      const customJson = req.customLevel ? JSON.stringify(req.customLevel) : null;

      try {
        this.stateJson = bridge.createInitialStateJson(
          req.roomCode,
          hostId,
          nick,
          req.presetLevelId ?? null,
          customJson,
          req.turnTimeoutSec ?? null
        );
      } catch (e: any) {
        return jsonResponse({ error: e?.message ?? "关卡配置不合法" }, 400);
      }

      this.tokenMap = { [token]: hostId };
      await this.persist();
      return jsonResponse(
        {
          roomCode: req.roomCode,
          playerId: hostId,
          sessionToken: token,
          invitePath: `/#/join/${req.roomCode}`,
        },
        201
      );
    }

    // 2. Join existing room
    if (url.pathname === "/join" && request.method === "POST") {
      const st = this.getStateObj();
      if (!st) {
        return jsonResponse({ error: "房间不存在或已过期" }, 404);
      }
      const req = (await request.json()) as { nickname?: string; takeoverOfflineSeat?: boolean };
      const nick = (req.nickname ?? "").trim().slice(0, 16) || "新室友";

      this.syncConnectedFlags();
      const refreshed = this.getStateObj();

      if (refreshed.phase !== "LOBBY") {
        const offline = refreshed.players.find((p: any) => !p.isConnected);
        if (req.takeoverOfflineSeat && offline) {
          const newToken = randomId("t_");
          for (const [tk, pid] of Object.entries(this.tokenMap)) {
            if (pid === offline.playerId) delete this.tokenMap[tk];
          }
          this.tokenMap[newToken] = offline.playerId;
          refreshed.version += 1;
          refreshed.players = refreshed.players.map((p: any) =>
            p.playerId === offline.playerId ? { ...p, nickname: nick } : p
          );
          this.setStateObj(refreshed);
          await this.persist();
          this.broadcastSnapshots();
          return jsonResponse({
            roomCode: refreshed.roomCode,
            playerId: offline.playerId,
            sessionToken: newToken,
            invitePath: `/#/join/${refreshed.roomCode}`,
          });
        }
        return jsonResponse({ error: "对局已开始，且当前无离线空位可接管" }, 409);
      }

      const maxPlayers = refreshed.level.meta.maxPlayers ?? 2;
      if (refreshed.players.length >= maxPlayers) {
        return jsonResponse({ error: `房间已满（最多 ${maxPlayers} 人）` }, 409);
      }

      const playerId = randomId("p_");
      const token = randomId("t_");
      this.tokenMap[token] = playerId;
      refreshed.version += 1;
      refreshed.players.push({
        playerId,
        nickname: nick,
        seatIndex: refreshed.players.length,
        isReady: false,
        isConnected: false,
        secretConditions: [],
      });
      this.setStateObj(refreshed);
      await this.persist();
      this.broadcastSnapshots();

      return jsonResponse({
        roomCode: refreshed.roomCode,
        playerId,
        sessionToken: token,
        invitePath: `/#/join/${refreshed.roomCode}`,
      });
    }

    // 3. WebSocket upgrade
    if (request.headers.get("Upgrade")?.toLowerCase() === "websocket") {
      const token = url.searchParams.get("token") ?? "";
      const playerId = this.tokenMap[token];
      if (!playerId || !this.stateJson) {
        return new Response("房间或会话鉴权失败", { status: 403 });
      }
      const pair = new WebSocketPair();
      const [client, server] = Object.values(pair);
      this.ctx.acceptWebSocket(server, [playerId]);

      this.syncConnectedFlags();
      await this.persist();
      this.broadcastSnapshots();
      return new Response(null, { status: 101, webSocket: client });
    }

    return jsonResponse({ error: "Not Found" }, 404);
  }

  async webSocketMessage(ws: WebSocket, message: string | ArrayBuffer) {
    await this.ensureLoaded();
    if (typeof message !== "string" || !this.stateJson) return;
    const playerId = this.ctx.getTags(ws)[0];
    if (!playerId) return;

    let packet: any;
    try {
      packet = JSON.parse(message);
    } catch {
      return;
    }

    const st = this.getStateObj();
    if (!st) return;

    switch (packet.type) {
      case "PING": {
        ws.send('{"type":"PONG"}');
        return;
      }

      case "SET_READY": {
        if (st.phase !== "LOBBY") return;
        st.version += 1;
        st.players = st.players.map((p: any) =>
          p.playerId === playerId ? { ...p, isReady: Boolean(packet.ready) } : p
        );
        this.setStateObj(st);
        await this.persist();
        this.broadcastSnapshots();
        return;
      }

      case "START_GAME": {
        if (playerId !== st.hostPlayerId) {
          this.sendError(ws, "NOT_HOST", "只有房主可以开始对局");
          return;
        }
        const res = JSON.parse(bridge.startMatchJson(this.stateJson));
        if (!res.ok) {
          this.sendError(ws, "REJECTED", res.error ?? "无法开始对局");
          return;
        }
        this.stateJson = res.stateJson;
        await this.persist();
        this.broadcastSnapshots();
        return;
      }

      case "PERFORM_ACTION": {
        if (packet.expectedVersion !== st.version) {
          this.sendError(ws, "STALE_VERSION", "状态已更新，请重试");
          this.sendSnapshotToSocket(ws, playerId);
          return;
        }
        const res = JSON.parse(
          bridge.submitActionJson(this.stateJson, playerId, JSON.stringify(packet.action))
        );
        if (!res.ok) {
          this.sendError(ws, "REJECTED", res.error ?? "操作不合法");
          return;
        }
        this.stateJson = res.stateJson;
        await this.persist();
        this.broadcastSnapshots();
        return;
      }

      case "SUBMIT_FEEDBACK": {
        if (packet.expectedVersion !== st.version) {
          this.sendError(ws, "STALE_VERSION", "状态已更新，请重试");
          this.sendSnapshotToSocket(ws, playerId);
          return;
        }
        const res = JSON.parse(bridge.submitReactionJson(this.stateJson, playerId, packet.reaction));
        if (!res.ok) {
          this.sendError(ws, "REJECTED", res.error ?? "反馈提交失败");
          return;
        }
        this.stateJson = res.stateJson;
        await this.persist();
        this.broadcastSnapshots();
        return;
      }

      case "SUBMIT_MILESTONE_SHARE": {
        if (packet.expectedVersion !== st.version) {
          this.sendError(ws, "STALE_VERSION", "状态已更新，请重试");
          this.sendSnapshotToSocket(ws, playerId);
          return;
        }
        const res = JSON.parse(
          bridge.submitMilestoneShareJson(
            this.stateJson,
            playerId,
            packet.conditionId,
            packet.targetPlayerId ?? null
          )
        );
        if (!res.ok) {
          this.sendError(ws, "REJECTED", res.error ?? "小纸条分享失败");
          return;
        }
        this.stateJson = res.stateJson;
        await this.persist();
        this.broadcastSnapshots();
        return;
      }

      case "FORCE_SKIP_IDLE": {
        if (playerId !== st.hostPlayerId) {
          this.sendError(ws, "NOT_HOST", "仅房主可跳过挂机状态");
          return;
        }
        const res = JSON.parse(bridge.forceSkipIdleJson(this.stateJson, packet.targetPlayerId));
        if (!res.ok) {
          this.sendError(ws, "REJECTED", res.error ?? "跳过失败");
          return;
        }
        this.stateJson = res.stateJson;
        await this.persist();
        this.broadcastSnapshots();
        return;
      }

      case "SEND_EMOTE": {
        const sender = st.players.find((p: any) => p.playerId === playerId);
        if (!sender) return;
        const payload = JSON.stringify({
          type: "EMOTE_BROADCAST",
          playerId,
          nickname: sender.nickname,
          emote: packet.emote,
        });
        for (const sock of this.ctx.getWebSockets()) {
          try {
            sock.send(payload);
          } catch {
            // ignore
          }
        }
        return;
      }
    }
  }

  async webSocketClose(ws: WebSocket) {
    await this.ensureLoaded();
    try {
      ws.close();
    } catch {
      // ignore
    }
    this.syncConnectedFlags();
    await this.persist();
    this.broadcastSnapshots();
  }
}

export default {
  async fetch(request: Request, env: Env): Promise<Response> {
    const url = new URL(request.url);

    if (request.method === "OPTIONS") {
      return new Response(null, { status: 204, headers: CORS_HEADERS });
    }

    if (url.pathname === "/api/health") {
      return jsonResponse({ status: "ok", service: "samedream-edge", engine: "kotlin-shared-core" });
    }

    if (url.pathname === "/api/levels/presets" && request.method === "GET") {
      return jsonResponse(bridge.listPresetsJson(), 200);
    }

    if (url.pathname === "/api/levels/community" && request.method === "GET") {
      const catalog = env.CATALOG.get(env.CATALOG.idFromName("global-plaza-v1"));
      return catalog.fetch("https://catalog/list", { method: "GET" });
    }

    if (url.pathname === "/api/levels/publish" && request.method === "POST") {
      const catalog = env.CATALOG.get(env.CATALOG.idFromName("global-plaza-v1"));
      return catalog.fetch("https://catalog/publish", {
        method: "POST",
        headers: { "content-type": "application/json" },
        body: await request.text(),
      });
    }

    const communityMatch = url.pathname.match(/^\/api\/levels\/community\/([A-Za-z0-9\-]{4,12})$/);
    if (communityMatch && (request.method === "GET" || request.method === "DELETE")) {
      const code = communityMatch[1].toUpperCase();
      const catalog = env.CATALOG.get(env.CATALOG.idFromName("global-plaza-v1"));
      const qs = url.search ? url.search : "";
      return catalog.fetch(`https://catalog/item/${code}${qs}`, { method: request.method });
    }

    if (url.pathname === "/api/rooms" && request.method === "POST") {
      const body = (await request.json()) as Record<string, unknown>;
      const roomCode = generateRoomCode();
      const stub = env.ROOMS.get(env.ROOMS.idFromName(roomCode));
      return stub.fetch("https://room/create", {
        method: "POST",
        headers: { "content-type": "application/json" },
        body: JSON.stringify({ ...body, roomCode }),
      });
    }

    const joinMatch = url.pathname.match(/^\/api\/rooms\/([A-Za-z0-9]{4,8})\/join$/);
    if (joinMatch && request.method === "POST") {
      const roomCode = joinMatch[1].toUpperCase();
      const stub = env.ROOMS.get(env.ROOMS.idFromName(roomCode));
      return stub.fetch("https://room/join", {
        method: "POST",
        headers: { "content-type": "application/json" },
        body: await request.text(),
      });
    }

    const wsMatch = url.pathname.match(/^\/ws\/room\/([A-Za-z0-9]{4,8})$/);
    if (wsMatch) {
      const roomCode = wsMatch[1].toUpperCase();
      const stub = env.ROOMS.get(env.ROOMS.idFromName(roomCode));
      return stub.fetch(request);
    }

    // Serve static Compose WebAssembly assets for everything else
    return env.ASSETS.fetch(request);
  },
};
