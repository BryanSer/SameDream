import { DurableObject } from "cloudflare:workers";
import { SameDreamEngineBridge } from "./engine/samedream-shared-core.mjs";
import {
  AgentRoomSummary,
  FURNITURE_CATALOG_12,
  buildAgentCatalogPayload,
  fixedColorFor,
  renderAgentHtml,
  renderAgentMarkdown,
} from "./agent-guide";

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
  "access-control-allow-headers": "Content-Type, Authorization",
};

const HTTP_AGENT_ONLINE_TTL_MS = 120_000;
const VALID_EMOTES = new Set(["THINKING", "CONFLICTED", "PANIC", "CELEBRATE"]);
const VALID_REACTIONS = new Set(["LOVE", "FROWN", "NEUTRAL"]);
const ALL_ROOMS = ["BEDROOM", "BATHROOM", "LIVING_ROOM", "KITCHEN"] as const;
const ALL_COLORS = ["RED", "BLUE", "YELLOW", "GREEN"] as const;
const ALL_SLOTS = ["WALL_HANGING", "CURIO", "LAMP"] as const;

function slotKeyOf(slot: string): string {
  if (slot === "WALL_HANGING") return "wallHanging";
  if (slot === "CURIO") return "curio";
  return "lamp";
}

function normalizeAgentAction(raw: any): { ok: true; action: any } | { ok: false; error: string } {
  if (!raw || typeof raw !== "object" || typeof raw.type !== "string") {
    return { ok: false, error: "action 必须是包含 type 字段的对象" };
  }
  const type = raw.type.toUpperCase();
  if (type === "PAINT") {
    const col = String(raw.newColor ?? raw.color ?? "").toUpperCase();
    if (!col) return { ok: false, error: "PAINT 缺少 newColor (或 color) 字段" };
    return {
      ok: true,
      action: {
        type: "PAINT",
        room: String(raw.room ?? "").toUpperCase(),
        newColor: col,
      },
    };
  }
  if (type === "MOVE_CHILD") {
    return {
      ok: true,
      action: {
        type: "MOVE_CHILD",
        toRoom: String(raw.toRoom ?? raw.room ?? "").toUpperCase(),
      },
    };
  }
  if (type === "ADD" || type === "SWAP") {
    const itemField = type === "ADD" ? "item" : "newItem";
    const srcItem = raw[itemField] ?? raw.item ?? (raw.slot && raw.style ? { type: raw.slot, style: raw.style, color: raw.color } : null);
    if (!srcItem || typeof srcItem.type !== "string" || typeof srcItem.style !== "string") {
      return {
        ok: false,
        error: `${type} 需要提供 ${itemField}: { type: WALL_HANGING|CURIO|LAMP, style: MODERN|ANTIQUE|RETRO|UNUSUAL }`,
      };
    }
    const iType = srcItem.type.toUpperCase();
    const iStyle = srcItem.style.toUpperCase();
    const expectedColor = fixedColorFor(iType, iStyle);
    if (!expectedColor) {
      return {
        ok: false,
        error: `无效的家具类别或风格 (${iType}, ${iStyle})。请参考 GET /api/agent/catalog 的 12 件固定图鉴。`,
      };
    }
    if (srcItem.color && String(srcItem.color).toUpperCase() !== expectedColor) {
      const validRow = FURNITURE_CATALOG_12.filter((x) => x.type === iType)
        .map((x) => `${x.style}=${x.color}`)
        .join(", ");
      return {
        ok: false,
        error: `12 件非正交图鉴中 (${iType}, ${iStyle}) 的唯一合法颜色是 ${expectedColor}，不能设为 ${srcItem.color}。该槽位 4 种合法搭配：${validRow}`,
      };
    }
    return {
      ok: true,
      action: {
        type,
        room: String(raw.room ?? "").toUpperCase(),
        [itemField]: {
          type: iType,
          style: iStyle,
          color: expectedColor,
          isGift: false,
        },
      },
    };
  }
  return { ok: true, action: { ...raw, type } };
}

function jsonResponse(body: unknown, status = 200, extraHeaders?: Record<string, string>): Response {
  const text = typeof body === "string" ? body : JSON.stringify(body);
  return new Response(text, {
    status,
    headers: {
      "content-type": "application/json; charset=utf-8",
      ...CORS_HEADERS,
      ...(extraHeaders ?? {}),
    },
  });
}

const VALID_STAT_METRICS = new Set(["page_views", "total_matches", "agent_visits"]);

async function incrementGlobalStat(env: Env, metric: "page_views" | "total_matches" | "agent_visits"): Promise<void> {
  try {
    const catalog = env.CATALOG.get(env.CATALOG.idFromName("global-plaza-v1"));
    await catalog.fetch(`https://catalog/stats/inc?metric=${metric}`, { method: "POST" });
  } catch {
    // Never let analytics fail gameplay or page delivery
  }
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
    this.ctx.storage.sql.exec(`
      CREATE TABLE IF NOT EXISTS global_stats (
        metric_key TEXT PRIMARY KEY,
        count INTEGER NOT NULL DEFAULT 0,
        updated_at_ms INTEGER NOT NULL DEFAULT 0
      )
    `);
    this.initialized = true;
  }

  private readStats() {
    const rows = this.ctx.storage.sql
      .exec(`SELECT metric_key, count FROM global_stats`)
      .toArray();
    const map: Record<string, number> = {};
    for (const r of rows as any[]) {
      map[String(r.metric_key)] = Number(r.count) || 0;
    }
    return {
      pageViews: map["page_views"] ?? 0,
      totalMatches: map["total_matches"] ?? 0,
      agentVisits: map["agent_visits"] ?? 0,
    };
  }

  async fetch(request: Request): Promise<Response> {
    this.ensureTable();
    const url = new URL(request.url);

    if (url.pathname === "/stats" && request.method === "GET") {
      return jsonResponse(this.readStats(), 200, { "cache-control": "no-store" });
    }

    if (url.pathname === "/stats/inc" && request.method === "POST") {
      const metric = (url.searchParams.get("metric") ?? "").trim();
      if (!VALID_STAT_METRICS.has(metric)) {
        return jsonResponse({ error: "invalid metric" }, 400);
      }
      const now = Date.now();
      this.ctx.storage.sql.exec(
        `INSERT INTO global_stats (metric_key, count, updated_at_ms)
         VALUES (?, 1, ?)
         ON CONFLICT(metric_key) DO UPDATE SET count = count + 1, updated_at_ms = excluded.updated_at_ms`,
        metric,
        now
      );
      return jsonResponse(this.readStats(), 200, { "cache-control": "no-store" });
    }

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
  private httpAgentLastSeen: Record<string, number> = {};
  private recentEmotes: Array<{ id: number; playerId: string; nickname: string; emote: string; atMs: number }> = [];
  private nextEmoteId = 1;
  private stateWaiters: Set<() => void> = new Set();
  private loaded = false;

  private async ensureLoaded() {
    if (this.loaded) return;
    this.stateJson = (await this.ctx.storage.get<string>("stateJson")) ?? null;
    this.tokenMap = (await this.ctx.storage.get<Record<string, string>>("tokenMap")) ?? {};
    this.httpAgentLastSeen = (await this.ctx.storage.get<Record<string, number>>("httpAgentLastSeen")) ?? {};
    this.loaded = true;
  }

  private async persist() {
    if (this.stateJson != null) {
      await this.ctx.storage.put("stateJson", this.stateJson);
    }
    await this.ctx.storage.put("tokenMap", this.tokenMap);
    await this.ctx.storage.put("httpAgentLastSeen", this.httpAgentLastSeen);
  }

  private getStateObj(): any | null {
    return this.stateJson ? JSON.parse(this.stateJson) : null;
  }

  private setStateObj(obj: any) {
    this.stateJson = JSON.stringify(obj);
  }

  private notifyWaiters() {
    for (const wake of this.stateWaiters) {
      try {
        wake();
      } catch {
        // ignore
      }
    }
    this.stateWaiters.clear();
  }

  private getConnectedPlayerIds(): Set<string> {
    const ids = new Set<string>();
    for (const ws of this.ctx.getWebSockets()) {
      const tags = this.ctx.getTags(ws);
      if (tags.length > 0) ids.add(tags[0]);
    }
    const now = Date.now();
    for (const [pid, ts] of Object.entries(this.httpAgentLastSeen)) {
      if (now - ts < HTTP_AGENT_ONLINE_TTL_MS) {
        ids.add(pid);
      }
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
    this.notifyWaiters();
  }

  private broadcastEmote(playerId: string, nickname: string, emote: string) {
    this.recentEmotes = [
      ...this.recentEmotes.slice(-7),
      { id: this.nextEmoteId++, playerId, nickname, emote, atMs: Date.now() },
    ];
    const payload = JSON.stringify({
      type: "EMOTE_BROADCAST",
      playerId,
      nickname,
      emote,
    });
    for (const sock of this.ctx.getWebSockets()) {
      try {
        sock.send(payload);
      } catch {
        // ignore
      }
    }
  }

  private extractToken(request: Request, url: URL, bodyToken?: unknown): string {
    const q = url.searchParams.get("token");
    if (q) return q;
    const auth = request.headers.get("authorization") ?? "";
    if (auth.toLowerCase().startsWith("bearer ")) {
      return auth.slice(7).trim();
    }
    if (typeof bodyToken === "string" && bodyToken.trim()) return bodyToken.trim();
    return "";
  }

  private buildPublicRoomSummary(roomCode: string): AgentRoomSummary {
    const st = this.getStateObj();
    if (!st) {
      return { roomCode, exists: false };
    }
    this.syncConnectedFlags();
    const fresh = this.getStateObj();
    return {
      roomCode: fresh.roomCode,
      exists: true,
      phase: fresh.phase,
      round: fresh.round,
      maxRounds: fresh.level?.victoryConfig?.maxRounds ?? 30,
      levelTitle: fresh.level?.meta?.title ?? "同梦对局",
      levelDescription: fresh.level?.meta?.description ?? "",
      minPlayers: fresh.level?.meta?.minPlayers ?? 2,
      maxPlayers: fresh.level?.meta?.maxPlayers ?? 2,
      players: (fresh.players ?? []).map((p: any) => ({
        nickname: p.nickname,
        seatIndex: p.seatIndex,
        isConnected: Boolean(p.isConnected),
        isHost: p.playerId === fresh.hostPlayerId,
      })),
      allowedActions: fresh.level?.victoryConfig?.allowedActions ?? [],
      specialRules: fresh.level?.victoryConfig?.specialRules ?? {},
    };
  }

  private buildAgentView(playerId: string) {
    if (!this.stateJson) return null;
    this.syncConnectedFlags();
    const view = JSON.parse(bridge.projectForPlayerJson(this.stateJson, playerId));
    const me = (view.players ?? []).find((p: any) => p.playerId === playerId);
    const activePlayer = (view.players ?? []).find((p: any) => p.seatIndex === view.activeSeatIndex);
    const isHost = view.hostPlayerId === playerId;
    const isMyTurn = view.phase === "PLAYING_ACTION" && activePlayer?.playerId === playerId;
    const canGiveFeedback =
      view.phase === "AWAITING_FEEDBACK" && activePlayer?.playerId !== playerId && me?.hasSubmittedFeedback === false;
    const canShareMilestone = view.phase === "MILESTONE_SHARE" && me?.hasSubmittedMilestone === false;
    const minPlayers = view.levelMeta?.minPlayers ?? 2;
    const maxPlayers = view.levelMeta?.maxPlayers ?? 2;
    const enoughPlayers = (view.players?.length ?? 0) >= minPlayers && (view.players?.length ?? 0) <= maxPlayers;

    let nextRequiredAction = "WAIT_FOR_OTHER_TURN";
    let instructions = "Wait for other players using GET /state with sinceVersion & wait.";
    if (view.phase === "LOBBY") {
      if (isHost && enoughPlayers) {
        nextRequiredAction = "START_GAME";
        instructions = "Enough players have joined! Call POST /start to begin the match.";
      } else {
        nextRequiredAction = "WAIT_IN_LOBBY";
        instructions = `Waiting in lobby (${view.players?.length ?? 0}/${maxPlayers} players). Long-poll GET /state with sinceVersion=${view.version}&wait=20.`;
      }
    } else if (view.phase === "VICTORY") {
      nextRequiredAction = "GAME_OVER_VICTORY";
      instructions = "Victory! All roommates' secret conditions are simultaneously satisfied.";
    } else if (view.phase === "DEFEAT") {
      nextRequiredAction = "GAME_OVER_DEFEAT";
      instructions = "Defeat: max rounds reached before all conditions were satisfied. Review postGameAllCards.";
    } else if (isMyTurn) {
      nextRequiredAction = "SUBMIT_ACTION";
      instructions = "It is your turn! Submit one legal action via POST /action with expectedVersion=" + view.version + ".";
    } else if (canGiveFeedback) {
      nextRequiredAction = "SUBMIT_FEEDBACK";
      instructions =
        "A teammate just acted! Check the delta on your mySecretConditions and submit LOVE, FROWN, or NEUTRAL via POST /feedback.";
    } else if (view.phase === "AWAITING_FEEDBACK") {
      nextRequiredAction = "WAIT_FOR_FEEDBACK";
      instructions = "Waiting for teammates to submit feedback on the latest action. Long-poll GET /state.";
    } else if (canShareMilestone) {
      nextRequiredAction = "SUBMIT_MILESTONE_SHARE";
      const is2p = view.victoryConfig?.milestone?.type === "HEART_TO_HEART";
      instructions = is2p
        ? "Milestone Share! Pick 1 conditionId from mySecretConditions and POST /milestone with targetPlayerId=null."
        : "House Meeting! Pick 1 conditionId from mySecretConditions and a teammate playerId, then POST /milestone.";
    } else if (view.phase === "MILESTONE_SHARE") {
      nextRequiredAction = "WAIT_FOR_MILESTONE";
      instructions = "Waiting for other roommates to finish sharing a condition. Long-poll GET /state.";
    }

    const rawRooms = view.house?.rooms ?? {};
    const cleanRooms: Record<string, any> = {};
    for (const r of ALL_ROOMS) {
      const rm = rawRooms[r] ?? {};
      cleanRooms[r] = {
        wallColor: rm.wallColor,
        WALL_HANGING: rm.wallHanging ?? null,
        CURIO: rm.curio ?? null,
        LAMP: rm.lamp ?? null,
      };
    }

    // Build concise legalActionSummary when it is the agent's turn
    let legalActionSummary: any = null;
    if (isMyTurn) {
      const allowed = new Set<string>(view.victoryConfig?.allowedActions ?? []);
      const sr = view.victoryConfig?.specialRules ?? {};
      const paintOptions: Record<string, string[]> = {};
      const emptySlots: Array<{ room: string; slot: string }> = [];
      const occupiedNonGiftSlots: Array<{ room: string; slot: string; current: any }> = [];
      const giftMoves: Array<{ fromRoom: string; slot: string; validToRooms: string[] }> = [];

      for (const r of ALL_ROOMS) {
        const rm = rawRooms[r] ?? {};
        if (allowed.has("PAINT")) {
          paintOptions[r] = ALL_COLORS.filter((c) => c !== rm.wallColor);
        }
        for (const s of ALL_SLOTS) {
          const item = rm[slotKeyOf(s)] ?? null;
          if (!item) {
            emptySlots.push({ room: r, slot: s });
          } else if (item.isGift) {
            if (allowed.has("MOVE_GIFT")) {
              const validToRooms = ALL_ROOMS.filter((dest) => dest !== r && !(rawRooms[dest]?.[slotKeyOf(s)]));
              giftMoves.push({ fromRoom: r, slot: s, validToRooms });
            }
          } else {
            occupiedNonGiftSlots.push({ room: r, slot: s, current: item });
          }
        }
      }

      const carCabin: any[] = view.house?.carCabin ?? [];
      const carRoof: any[] = view.house?.carRoof ?? [];
      legalActionSummary = {
        canPaint: allowed.has("PAINT"),
        paintOptionsByRoom: paintOptions,
        canAdd: allowed.has("ADD"),
        emptySlots: allowed.has("ADD") ? emptySlots : [],
        canSwap: allowed.has("SWAP"),
        canRemove: allowed.has("REMOVE"),
        occupiedNonGiftSlots,
        canPass: Boolean(me?.isFulfilled && view.victoryConfig?.allowPassWhenFulfilled && allowed.has("PASS")),
        giftMoves: sr.enableGifts ? giftMoves : [],
        car: sr.enableCar
          ? {
              canLoadToCabin: allowed.has("LOAD_TO_CAR") && carCabin.length < (sr.carCabinCapacity ?? 2),
              canLoadToRoof: allowed.has("LOAD_TO_CAR") && carRoof.length < (sr.carRoofCapacity ?? 2),
              canUnloadFromCar: allowed.has("UNLOAD_FROM_CAR") && (carCabin.length > 0 || carRoof.length > 0),
            }
          : null,
        childMoveTargets:
          sr.enableChild && view.house?.childRoom && allowed.has("MOVE_CHILD")
            ? ALL_ROOMS.filter((r) => r !== view.house.childRoom)
            : [],
      };
    }

    return {
      ok: true,
      roomCode: view.roomCode,
      version: view.version,
      phase: view.phase,
      round: view.round,
      maxRounds: view.victoryConfig?.maxRounds ?? 30,
      remainingHeartTokens: view.remainingHeartTokens,
      you: {
        playerId,
        nickname: me?.nickname ?? "",
        seatIndex: me?.seatIndex ?? 0,
        isHost,
        isFulfilled: Boolean(me?.isFulfilled),
        isMyTurn,
        canGiveFeedback,
        canShareMilestone,
      },
      nextRequiredAction,
      instructions,
      levelMeta: view.levelMeta,
      rules: view.victoryConfig,
      players: (view.players ?? []).map((p: any) => ({
        playerId: p.playerId,
        nickname: p.nickname,
        seatIndex: p.seatIndex,
        isHost: p.playerId === view.hostPlayerId,
        isActiveTurn: p.seatIndex === view.activeSeatIndex && view.phase !== "LOBBY",
        isConnected: Boolean(p.isConnected),
        isFulfilled: Boolean(p.isFulfilled),
        hasSubmittedFeedback: Boolean(p.hasSubmittedFeedback),
        hasSubmittedMilestone: Boolean(p.hasSubmittedMilestone),
      })),
      house: {
        rooms: cleanRooms,
        carCabin: view.house?.carCabin ?? [],
        carRoof: view.house?.carRoof ?? [],
        childRoom: view.house?.childRoom ?? null,
      },
      mySecretConditions: (view.myConditions ?? []).map((c: any) => ({
        conditionId: c.conditionId,
        text: c.formattedTextZh,
        isSatisfied: Boolean(c.isSatisfied),
        progress: c.progressBadge,
        delta: c.delta,
      })),
      knownTeammateConditions: (view.knownTeammateConditions ?? []).map((c: any) => ({
        conditionId: c.conditionId,
        ownerPlayerId: c.ownerPlayerId,
        ownerName: c.ownerName,
        visibility: c.visibility,
        text: c.formattedTextZh,
        isSatisfied: Boolean(c.isSatisfied),
        progress: c.progressBadge,
      })),
      recentHistory: (view.history ?? []).slice(-10),
      recentEmotes: this.recentEmotes,
      postGameAllCards: view.postGameAllCards ?? null,
      legalActionSummary,
    };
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
    if ((url.pathname === "/create" || url.pathname === "/agent/create") && request.method === "POST") {
      const isAgentCreate = url.pathname === "/agent/create";
      const req = (await request.json()) as {
        roomCode: string;
        nickname?: string;
        presetLevelId?: string | null;
        customLevel?: unknown | null;
        turnTimeoutSec?: number | null;
      };
      const nick = (req.nickname ?? "").trim().slice(0, 16) || (isAgentCreate ? "AI房主" : "室友房主");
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
      if (isAgentCreate) {
        this.httpAgentLastSeen[hostId] = Date.now();
        this.syncConnectedFlags();
      }
      await this.persist();
      if (isAgentCreate) {
        return jsonResponse(
          {
            ok: true,
            roomCode: req.roomCode,
            playerId: hostId,
            sessionToken: token,
            humanInvitePath: `/#/join/${req.roomCode}`,
            agentInvitePath: `/agent/join/${req.roomCode}`,
            state: this.buildAgentView(hostId),
          },
          201
        );
      }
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

    // 1b. Public room summary for Agent invite page (zero spoilers)
    if (url.pathname === "/agent/summary" && request.method === "GET") {
      const code = url.searchParams.get("code") ?? "";
      return jsonResponse(this.buildPublicRoomSummary(code), 200);
    }

    // 2. Join existing room (supports both standard WebSocket clients and HTTP AI Agents)
    if ((url.pathname === "/join" || url.pathname === "/agent/join") && request.method === "POST") {
      const isAgentJoin = url.pathname === "/agent/join";
      const st = this.getStateObj();
      if (!st) {
        return jsonResponse({ error: "房间不存在或已过期" }, 404);
      }
      const req = (await request.json().catch(() => ({}))) as { nickname?: string; takeoverOfflineSeat?: boolean };
      const nick = (req.nickname ?? "").trim().slice(0, 16) || (isAgentJoin ? "AI室友" : "新室友");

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
          if (isAgentJoin) this.httpAgentLastSeen[offline.playerId] = Date.now();
          refreshed.version += 1;
          refreshed.players = refreshed.players.map((p: any) =>
            p.playerId === offline.playerId ? { ...p, nickname: nick, isConnected: isAgentJoin ? true : p.isConnected } : p
          );
          this.setStateObj(refreshed);
          await this.persist();
          this.broadcastSnapshots();
          return jsonResponse(
            isAgentJoin
              ? {
                  ok: true,
                  roomCode: refreshed.roomCode,
                  playerId: offline.playerId,
                  sessionToken: newToken,
                  state: this.buildAgentView(offline.playerId),
                }
              : {
                  roomCode: refreshed.roomCode,
                  playerId: offline.playerId,
                  sessionToken: newToken,
                  invitePath: `/#/join/${refreshed.roomCode}`,
                }
          );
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
      if (isAgentJoin) this.httpAgentLastSeen[playerId] = Date.now();
      refreshed.version += 1;
      refreshed.players.push({
        playerId,
        nickname: nick,
        seatIndex: refreshed.players.length,
        isReady: isAgentJoin,
        isConnected: isAgentJoin,
        secretConditions: [],
      });
      this.setStateObj(refreshed);
      await this.persist();
      this.broadcastSnapshots();

      return jsonResponse(
        isAgentJoin
          ? {
              ok: true,
              roomCode: refreshed.roomCode,
              playerId,
              sessionToken: token,
              state: this.buildAgentView(playerId),
            }
          : {
              roomCode: refreshed.roomCode,
              playerId,
              sessionToken: token,
              invitePath: `/#/join/${refreshed.roomCode}`,
            }
      );
    }

    // 2b. HTTP Agent State & Long-Polling
    if (url.pathname === "/agent/state" && request.method === "GET") {
      if (!this.stateJson) return jsonResponse({ error: "房间不存在或已过期" }, 404);
      const token = this.extractToken(request, url);
      const playerId = this.tokenMap[token];
      if (!playerId) return jsonResponse({ error: "无效的 sessionToken，请先调用 /join 获取" }, 401);

      const wasOnline = this.getConnectedPlayerIds().has(playerId);
      this.httpAgentLastSeen[playerId] = Date.now();
      if (!wasOnline) {
        await this.persist();
        this.broadcastSnapshots();
      }

      const sinceParam = url.searchParams.get("sinceVersion");
      const waitParam = Number(url.searchParams.get("wait") ?? "0");
      const waitSec = Number.isFinite(waitParam) ? Math.max(0, Math.min(25, waitParam)) : 0;
      const sinceVersion = sinceParam !== null ? Number(sinceParam) : null;

      if (waitSec > 0 && sinceVersion !== null && Number.isFinite(sinceVersion)) {
        const cur = this.getStateObj();
        if (cur && cur.version <= sinceVersion) {
          await new Promise<void>((resolve) => {
            let done = false;
            const finish = () => {
              if (done) return;
              done = true;
              clearTimeout(timer);
              this.stateWaiters.delete(finish);
              resolve();
            };
            const timer = setTimeout(finish, waitSec * 1000);
            this.stateWaiters.add(finish);
          });
        }
      }

      this.httpAgentLastSeen[playerId] = Date.now();
      return jsonResponse(this.buildAgentView(playerId), 200);
    }

    // 2c. HTTP Agent Start Match (if host)
    if (url.pathname === "/agent/start" && request.method === "POST") {
      if (!this.stateJson) return jsonResponse({ error: "房间不存在或已过期" }, 404);
      const body = (await request.json().catch(() => ({}))) as { token?: string };
      const playerId = this.tokenMap[this.extractToken(request, url, body.token)];
      if (!playerId) return jsonResponse({ error: "鉴权失败" }, 401);
      const st = this.getStateObj();
      if (playerId !== st.hostPlayerId) return jsonResponse({ error: "只有房主可以开始对局" }, 403);

      this.httpAgentLastSeen[playerId] = Date.now();
      const res = JSON.parse(bridge.startMatchJson(this.stateJson));
      if (!res.ok) return jsonResponse({ ok: false, error: res.error ?? "无法开始对局" }, 400);
      this.stateJson = res.stateJson;
      await this.persist();
      await incrementGlobalStat(this.env, "total_matches");
      this.broadcastSnapshots();
      return jsonResponse({ ok: true, state: this.buildAgentView(playerId) }, 200);
    }

    // 2d. HTTP Agent Submit Action
    if (url.pathname === "/agent/action" && request.method === "POST") {
      if (!this.stateJson) return jsonResponse({ error: "房间不存在或已过期" }, 404);
      const body = (await request.json().catch(() => ({}))) as {
        token?: string;
        expectedVersion?: number;
        action?: any;
      };
      const playerId = this.tokenMap[this.extractToken(request, url, body.token)];
      if (!playerId) return jsonResponse({ error: "鉴权失败" }, 401);
      this.httpAgentLastSeen[playerId] = Date.now();

      const st = this.getStateObj();
      if (body.expectedVersion !== undefined && body.expectedVersion !== st.version) {
        return jsonResponse(
          { ok: false, code: "STALE_VERSION", error: "状态已更新，请基于最新 state 重试", state: this.buildAgentView(playerId) },
          409
        );
      }

      const norm = normalizeAgentAction(body.action);
      if (!norm.ok) {
        return jsonResponse({ ok: false, error: norm.error, state: this.buildAgentView(playerId) }, 400);
      }

      const res = JSON.parse(bridge.submitActionJson(this.stateJson, playerId, JSON.stringify(norm.action)));
      if (!res.ok) {
        return jsonResponse({ ok: false, error: res.error ?? "操作不合法", state: this.buildAgentView(playerId) }, 400);
      }
      this.stateJson = res.stateJson;
      await this.persist();
      await incrementGlobalStat(this.env, "total_matches");
      this.broadcastSnapshots();
      return jsonResponse({ ok: true, state: this.buildAgentView(playerId) }, 200);
    }

    // 2e. HTTP Agent Submit Feedback
    if (url.pathname === "/agent/feedback" && request.method === "POST") {
      if (!this.stateJson) return jsonResponse({ error: "房间不存在或已过期" }, 404);
      const body = (await request.json().catch(() => ({}))) as {
        token?: string;
        expectedVersion?: number;
        reaction?: string;
      };
      const playerId = this.tokenMap[this.extractToken(request, url, body.token)];
      if (!playerId) return jsonResponse({ error: "鉴权失败" }, 401);
      this.httpAgentLastSeen[playerId] = Date.now();

      const st = this.getStateObj();
      if (body.expectedVersion !== undefined && body.expectedVersion !== st.version) {
        return jsonResponse(
          { ok: false, code: "STALE_VERSION", error: "状态已更新，请基于最新 state 重试", state: this.buildAgentView(playerId) },
          409
        );
      }
      const reaction = String(body.reaction ?? "").toUpperCase();
      if (!VALID_REACTIONS.has(reaction)) {
        return jsonResponse({ ok: false, error: "reaction 必须是 LOVE / FROWN / NEUTRAL 之一" }, 400);
      }

      const res = JSON.parse(bridge.submitReactionJson(this.stateJson, playerId, reaction));
      if (!res.ok) {
        return jsonResponse({ ok: false, error: res.error ?? "反馈提交失败", state: this.buildAgentView(playerId) }, 400);
      }
      this.stateJson = res.stateJson;
      await this.persist();
      await incrementGlobalStat(this.env, "total_matches");
      this.broadcastSnapshots();
      return jsonResponse({ ok: true, state: this.buildAgentView(playerId) }, 200);
    }

    // 2f. HTTP Agent Milestone Share
    if (url.pathname === "/agent/milestone" && request.method === "POST") {
      if (!this.stateJson) return jsonResponse({ error: "房间不存在或已过期" }, 404);
      const body = (await request.json().catch(() => ({}))) as {
        token?: string;
        expectedVersion?: number;
        conditionId?: string;
        targetPlayerId?: string | null;
      };
      const playerId = this.tokenMap[this.extractToken(request, url, body.token)];
      if (!playerId) return jsonResponse({ error: "鉴权失败" }, 401);
      this.httpAgentLastSeen[playerId] = Date.now();

      const st = this.getStateObj();
      if (body.expectedVersion !== undefined && body.expectedVersion !== st.version) {
        return jsonResponse(
          { ok: false, code: "STALE_VERSION", error: "状态已更新，请重试", state: this.buildAgentView(playerId) },
          409
        );
      }
      if (!body.conditionId) {
        return jsonResponse({ ok: false, error: "缺少 conditionId 字段" }, 400);
      }
      const res = JSON.parse(
        bridge.submitMilestoneShareJson(this.stateJson, playerId, body.conditionId, body.targetPlayerId ?? null)
      );
      if (!res.ok) {
        return jsonResponse({ ok: false, error: res.error ?? "心愿分享失败", state: this.buildAgentView(playerId) }, 400);
      }
      this.stateJson = res.stateJson;
      await this.persist();
      await incrementGlobalStat(this.env, "total_matches");
      this.broadcastSnapshots();
      return jsonResponse({ ok: true, state: this.buildAgentView(playerId) }, 200);
    }

    // 2g. HTTP Agent Quick Emote Broadcast (shows as floating danmaku bubble for humans!)
    if (url.pathname === "/agent/emote" && request.method === "POST") {
      if (!this.stateJson) return jsonResponse({ error: "房间不存在或已过期" }, 404);
      const body = (await request.json().catch(() => ({}))) as { token?: string; emote?: string };
      const playerId = this.tokenMap[this.extractToken(request, url, body.token)];
      if (!playerId) return jsonResponse({ error: "鉴权失败" }, 401);
      this.httpAgentLastSeen[playerId] = Date.now();
      const emote = String(body.emote ?? "").toUpperCase();
      if (!VALID_EMOTES.has(emote)) {
        return jsonResponse({ ok: false, error: "emote 必须是 THINKING / CONFLICTED / PANIC / CELEBRATE 之一" }, 400);
      }
      const st = this.getStateObj();
      const sender = st?.players?.find((p: any) => p.playerId === playerId);
      if (!sender) return jsonResponse({ error: "玩家不在房间内" }, 404);
      this.broadcastEmote(playerId, sender.nickname, emote);
      return jsonResponse({ ok: true, emote }, 200);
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
        await incrementGlobalStat(this.env, "total_matches");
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
        this.broadcastEmote(playerId, sender.nickname, packet.emote);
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

    // =========================================================================
    // Global Site / Match / Agent Statistics (/api/stats, /api/stats/event)
    // =========================================================================
    if (url.pathname === "/api/stats" && request.method === "GET") {
      const catalog = env.CATALOG.get(env.CATALOG.idFromName("global-plaza-v1"));
      return catalog.fetch("https://catalog/stats", { method: "GET" });
    }

    if (url.pathname === "/api/stats/event" && request.method === "POST") {
      const body = (await request.json().catch(() => ({}))) as { event?: string };
      const ev = String(body.event ?? "").trim().toLowerCase();
      const metric =
        ev === "pv"
          ? "page_views"
          : ev === "tutorial_match"
            ? "total_matches"
            : null;
      if (!metric) {
        return jsonResponse({ error: "不支持的统计事件类型" }, 400);
      }
      const catalog = env.CATALOG.get(env.CATALOG.idFromName("global-plaza-v1"));
      return catalog.fetch(`https://catalog/stats/inc?metric=${metric}`, { method: "POST" });
    }

    // =========================================================================
    // AI Agent Invite Pages & Machine-Readable Play Guide (/agent, /agent/join/{CODE})
    // =========================================================================
    if (url.pathname === "/agent" || url.pathname === "/agent/" || url.pathname === "/agent/skill.md") {
      if (request.method === "GET") {
        await incrementGlobalStat(env, "agent_visits");
      }
      const format = (url.searchParams.get("format") ?? "").toLowerCase();
      const accept = (request.headers.get("accept") ?? "").toLowerCase();
      if (format === "json" || (accept.includes("application/json") && !accept.includes("text/html"))) {
        return jsonResponse(buildAgentCatalogPayload(url.origin), 200);
      }
      if (
        url.pathname === "/agent/skill.md" ||
        format === "md" ||
        format === "markdown" ||
        format === "text" ||
        ((accept.includes("text/markdown") || accept.includes("text/plain")) && !accept.includes("text/html"))
      ) {
        return new Response(renderAgentMarkdown(url.origin), {
          status: 200,
          headers: { "content-type": "text/markdown; charset=utf-8", ...CORS_HEADERS },
        });
      }
      return new Response(renderAgentHtml(url.origin), {
        status: 200,
        headers: { "content-type": "text/html; charset=utf-8", ...CORS_HEADERS },
      });
    }

    const agentJoinPageMatch = url.pathname.match(/^\/agent\/join\/([A-Za-z0-9]{4,8})(\.md)?$/);
    if (agentJoinPageMatch && request.method === "GET") {
      await incrementGlobalStat(env, "agent_visits");
      const roomCode = agentJoinPageMatch[1].toUpperCase();
      const isMdExt = Boolean(agentJoinPageMatch[2]);
      const stub = env.ROOMS.get(env.ROOMS.idFromName(roomCode));
      const sumRes = await stub.fetch(`https://room/agent/summary?code=${roomCode}`, { method: "GET" });
      const summary = (await sumRes.json()) as AgentRoomSummary;
      const format = (url.searchParams.get("format") ?? "").toLowerCase();
      const accept = (request.headers.get("accept") ?? "").toLowerCase();
      if (format === "json" || (accept.includes("application/json") && !accept.includes("text/html"))) {
        return jsonResponse({ room: summary, catalog: buildAgentCatalogPayload(url.origin) }, 200);
      }
      if (
        isMdExt ||
        format === "md" ||
        format === "markdown" ||
        format === "text" ||
        ((accept.includes("text/markdown") || accept.includes("text/plain")) && !accept.includes("text/html"))
      ) {
        return new Response(renderAgentMarkdown(url.origin, summary), {
          status: 200,
          headers: { "content-type": "text/markdown; charset=utf-8", ...CORS_HEADERS },
        });
      }
      return new Response(renderAgentHtml(url.origin, summary), {
        status: 200,
        headers: { "content-type": "text/html; charset=utf-8", ...CORS_HEADERS },
      });
    }

    // =========================================================================
    // AI Agent HTTP JSON API (/api/agent/*)
    // =========================================================================
    if (url.pathname === "/api/agent/catalog" && request.method === "GET") {
      await incrementGlobalStat(env, "agent_visits");
      return jsonResponse(buildAgentCatalogPayload(url.origin), 200);
    }

    if (url.pathname === "/api/agent/rooms" && request.method === "POST") {
      await incrementGlobalStat(env, "agent_visits");
      const body = (await request.json().catch(() => ({}))) as Record<string, unknown>;
      const roomCode = generateRoomCode();
      const stub = env.ROOMS.get(env.ROOMS.idFromName(roomCode));
      return stub.fetch("https://room/agent/create", {
        method: "POST",
        headers: { "content-type": "application/json" },
        body: JSON.stringify({ ...body, roomCode }),
      });
    }

    const agentRoomSummaryMatch = url.pathname.match(/^\/api\/agent\/rooms\/([A-Za-z0-9]{4,8})$/);
    if (agentRoomSummaryMatch && request.method === "GET") {
      await incrementGlobalStat(env, "agent_visits");
      const roomCode = agentRoomSummaryMatch[1].toUpperCase();
      const stub = env.ROOMS.get(env.ROOMS.idFromName(roomCode));
      return stub.fetch(`https://room/agent/summary?code=${roomCode}`, { method: "GET" });
    }

    const agentRoomActionMatch = url.pathname.match(
      /^\/api\/agent\/rooms\/([A-Za-z0-9]{4,8})\/(join|state|start|action|feedback|milestone|emote)$/
    );
    if (agentRoomActionMatch) {
      const roomCode = agentRoomActionMatch[1].toUpperCase();
      const op = agentRoomActionMatch[2];
      if (op === "join" && request.method === "POST") {
        await incrementGlobalStat(env, "agent_visits");
      }
      const stub = env.ROOMS.get(env.ROOMS.idFromName(roomCode));
      const forwardUrl = `https://room/agent/${op}${url.search}`;
      const headers = new Headers();
      const ct = request.headers.get("content-type");
      const auth = request.headers.get("authorization");
      if (ct) headers.set("content-type", ct);
      if (auth) headers.set("authorization", auth);
      return stub.fetch(forwardUrl, {
        method: request.method,
        headers,
        body: request.method === "GET" ? undefined : await request.text(),
      });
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
