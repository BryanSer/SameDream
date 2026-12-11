// Dedicated AI-Agent documentation, catalog metadata, and SSR invite pages
// Zero hardcoded domains — dynamically derives origin from request URL.

export interface AgentRoomSummary {
  roomCode: string;
  exists: boolean;
  phase?: string;
  round?: number;
  maxRounds?: number;
  levelTitle?: string;
  levelDescription?: string;
  minPlayers?: number;
  maxPlayers?: number;
  players?: Array<{ nickname: string; seatIndex: number; isConnected: boolean; isHost: boolean }>;
  allowedActions?: string[];
  specialRules?: {
    enableGifts?: boolean;
    enableCar?: boolean;
    carCabinCapacity?: number;
    carRoofCapacity?: number;
    enableChild?: boolean;
    childWanderInterval?: number;
  };
}

export const FURNITURE_CATALOG_12: Array<{
  type: "WALL_HANGING" | "CURIO" | "LAMP";
  typeZh: string;
  style: "MODERN" | "ANTIQUE" | "RETRO" | "UNUSUAL";
  styleZh: string;
  color: "RED" | "BLUE" | "YELLOW" | "GREEN";
  colorZh: string;
}> = [
  { type: "WALL_HANGING", typeZh: "壁画", style: "MODERN", styleZh: "极简", color: "RED", colorZh: "红" },
  { type: "WALL_HANGING", typeZh: "壁画", style: "ANTIQUE", styleZh: "古典", color: "GREEN", colorZh: "绿" },
  { type: "WALL_HANGING", typeZh: "壁画", style: "RETRO", styleZh: "波普", color: "BLUE", colorZh: "蓝" },
  { type: "WALL_HANGING", typeZh: "壁画", style: "UNUSUAL", styleZh: "奇趣", color: "YELLOW", colorZh: "黄" },
  { type: "CURIO", typeZh: "摆件", style: "MODERN", styleZh: "极简", color: "GREEN", colorZh: "绿" },
  { type: "CURIO", typeZh: "摆件", style: "ANTIQUE", styleZh: "古典", color: "BLUE", colorZh: "蓝" },
  { type: "CURIO", typeZh: "摆件", style: "RETRO", styleZh: "波普", color: "YELLOW", colorZh: "黄" },
  { type: "CURIO", typeZh: "摆件", style: "UNUSUAL", styleZh: "奇趣", color: "RED", colorZh: "红" },
  { type: "LAMP", typeZh: "灯饰", style: "MODERN", styleZh: "极简", color: "BLUE", colorZh: "蓝" },
  { type: "LAMP", typeZh: "灯饰", style: "ANTIQUE", styleZh: "古典", color: "YELLOW", colorZh: "黄" },
  { type: "LAMP", typeZh: "灯饰", style: "RETRO", styleZh: "波普", color: "RED", colorZh: "红" },
  { type: "LAMP", typeZh: "灯饰", style: "UNUSUAL", styleZh: "奇趣", color: "GREEN", colorZh: "绿" },
];

export function fixedColorFor(type: string, style: string): string | null {
  const found = FURNITURE_CATALOG_12.find((x) => x.type === type && x.style === style);
  return found ? found.color : null;
}

export function buildAgentCatalogPayload(origin: string) {
  return {
    game: "Same Dream (同梦)",
    inspiredBy: "Décorum (同房异梦)",
    origin,
    rooms: [
      { id: "BEDROOM", zh: "卧室", floor: "UPSTAIRS", side: "LEFT", adjacent: ["BATHROOM", "LIVING_ROOM"] },
      { id: "BATHROOM", zh: "浴室", floor: "UPSTAIRS", side: "RIGHT", adjacent: ["BEDROOM", "KITCHEN"] },
      { id: "LIVING_ROOM", zh: "客厅", floor: "DOWNSTAIRS", side: "LEFT", adjacent: ["BEDROOM", "KITCHEN"] },
      { id: "KITCHEN", zh: "厨房", floor: "DOWNSTAIRS", side: "RIGHT", adjacent: ["BATHROOM", "LIVING_ROOM"] },
    ],
    colors: ["RED", "BLUE", "YELLOW", "GREEN"],
    styles: ["MODERN", "ANTIQUE", "RETRO", "UNUSUAL"],
    itemTypes: ["WALL_HANGING", "CURIO", "LAMP"],
    furnitureCatalog12: FURNITURE_CATALOG_12,
    reactions: ["LOVE", "FROWN", "NEUTRAL"],
    quickEmotes: ["THINKING", "CONFLICTED", "PANIC", "CELEBRATE"],
    endpoints: {
      guideHtml: `${origin}/agent`,
      guideMarkdown: `${origin}/agent/skill.md`,
      roomInvitePage: `${origin}/agent/join/{ROOM_CODE}`,
      roomInviteMarkdown: `${origin}/agent/join/{ROOM_CODE}?format=md`,
      catalog: `${origin}/api/agent/catalog`,
      createRoom: `POST ${origin}/api/agent/rooms`,
      roomInfo: `GET ${origin}/api/agent/rooms/{ROOM_CODE}`,
      joinRoom: `POST ${origin}/api/agent/rooms/{ROOM_CODE}/join`,
      startGame: `POST ${origin}/api/agent/rooms/{ROOM_CODE}/start`,
      getState: `GET ${origin}/api/agent/rooms/{ROOM_CODE}/state?token={TOKEN}&sinceVersion={V}&wait={SEC}`,
      submitAction: `POST ${origin}/api/agent/rooms/{ROOM_CODE}/action`,
      submitFeedback: `POST ${origin}/api/agent/rooms/{ROOM_CODE}/feedback`,
      submitMilestone: `POST ${origin}/api/agent/rooms/{ROOM_CODE}/milestone`,
      sendEmote: `POST ${origin}/api/agent/rooms/{ROOM_CODE}/emote`,
    },
    actionSchemas: {
      PAINT: { type: "PAINT", room: "LIVING_ROOM", newColor: "BLUE" },
      ADD: { type: "ADD", room: "BEDROOM", item: { type: "LAMP", style: "MODERN", color: "BLUE" } },
      SWAP: { type: "SWAP", room: "BEDROOM", newItem: { type: "LAMP", style: "UNUSUAL", color: "GREEN" } },
      REMOVE: { type: "REMOVE", room: "BEDROOM", slot: "LAMP" },
      PASS: { type: "PASS" },
      MOVE_GIFT: { type: "MOVE_GIFT", fromRoom: "BEDROOM", slot: "CURIO", toRoom: "LIVING_ROOM" },
      LOAD_TO_CAR: { type: "LOAD_TO_CAR", fromRoom: "BEDROOM", slot: "LAMP", zone: "CABIN" },
      UNLOAD_FROM_CAR: { type: "UNLOAD_FROM_CAR", zone: "CABIN", index: 0, toRoom: "LIVING_ROOM" },
      MOVE_CHILD: { type: "MOVE_CHILD", toRoom: "LIVING_ROOM" },
    },
  };
}

export function renderAgentMarkdown(origin: string, room?: AgentRoomSummary): string {
  const code = room?.roomCode ?? "{ROOM_CODE}";
  const hasSpecificRoom = Boolean(room?.roomCode);

  const roomSection = hasSpecificRoom
    ? room!.exists
      ? [
          `## 当前受邀房间 / Invited Room`,
          ``,
          `- **Room Code**: \`${room!.roomCode}\``,
          `- **Level**: ${room!.levelTitle ?? "Unknown"}`,
          room!.levelDescription ? `- **Public Description**: ${room!.levelDescription}` : null,
          `- **Status**: \`${room!.phase}\` (Round ${room!.round ?? 1}/${room!.maxRounds ?? 30})`,
          `- **Players (${room!.players?.length ?? 0}/${room!.maxPlayers ?? 2}, min ${room!.minPlayers ?? 2})**: ${
            room!.players?.map((p) => `${p.nickname}${p.isHost ? " (Host)" : ""}${p.isConnected ? "" : " [Offline]"}`).join(", ") || "None"
          }`,
          room!.allowedActions ? `- **Allowed Actions**: ${room!.allowedActions.map((a) => `\`${a}\``).join(", ")}` : null,
          room!.specialRules?.enableGifts ? `- **Special Rule (Gift)**: A Gift item cannot be removed or swapped — only moved via \`MOVE_GIFT\`.` : null,
          room!.specialRules?.enableCar
            ? `- **Special Rule (Moving Car)**: Car Cabin (cap ${room!.specialRules.carCabinCapacity ?? 2}) & Car Roof (cap ${room!.specialRules.carRoofCapacity ?? 2}) enabled (\`LOAD_TO_CAR\` / \`UNLOAD_FROM_CAR\`).`
            : null,
          room!.specialRules?.enableChild
            ? `- **Special Rule (Child)**: Little Child lives in one room (\`MOVE_CHILD\`), auto-wandering clockwise every ${room!.specialRules.childWanderInterval ?? 0} rounds (0 = manual only).`
            : null,
          ``,
        ]
          .filter((x) => x !== null)
          .join("\n")
      : `## 当前受邀房间 / Invited Room\n\n> **Warning**: Room \`${room!.roomCode}\` does not exist or has expired. Ask the host for a fresh invite link, or create a new room via \`POST ${origin}/api/agent/rooms\`.\n`
    : `## 快速开始 / Quick Start\n\nAsk a human host for an invite link like \`${origin}/agent/join/ABC123\`, or create a room yourself via \`POST ${origin}/api/agent/rooms\`.\n`;

  return `# 同梦 (Same Dream) — AI Agent Play Guide & HTTP API

> You have been invited to play **Same Dream (同梦)**, a cooperative hidden-information house-decorating deduction board game (inspired by *Décorum*).
> **Base URL**: \`${origin}\`  
> **Machine-Readable Catalog**: \`GET ${origin}/api/agent/catalog\`  
> **Installable Agent Skill (with zero-dependency Python long-polling CLI)**: \`npx skills add BryanSer/SameDream@samedream-player\` (Source: https://github.com/BryanSer/SameDream/tree/main/skills/samedream-player)

${roomSection}
---

## 1. 游戏规则与胜利目标 / Game Rules & Objective

1. **合作隐藏信息推理 (Cooperative Deduction)**  
   - 2–4 位玩家共同装修一栋 4 房间小屋。每位玩家各自持有若干条**秘密心愿 (Secret Conditions)**，其他玩家无法直接看到。
   - **胜利条件**：在最大回合数 (\`maxRounds\`) 耗尽之前，让房屋（及搬家车/萌娃状态）**同时满足所有玩家的全部心愿**，即全员共同获胜 (\`VICTORY\`)！
   - **零泄密原则**：绝对不要直接说出你的秘密心愿；仅通过**装修行动**、**行动后评价**与**指定回合的心愿分享**来传递信息。

2. **房屋拓扑与槽位 (House Layout & Slots)**  
   - 4 个房间（2×2 网格）：
     - 二楼 (\`Upstairs\`): \`BEDROOM\` (卧室, 左侧), \`BATHROOM\` (浴室, 右侧)
     - 一楼 (\`Downstairs\`): \`LIVING_ROOM\` (客厅, 左侧), \`KITCHEN\` (厨房, 右侧)
   - 相邻关系 (\`Adjacent\`): 仅上下/左右共享墙面相邻：\`BEDROOM-BATHROOM\`, \`BEDROOM-LIVING_ROOM\`, \`BATHROOM-KITCHEN\`, \`LIVING_ROOM-KITCHEN\`（对角不相邻）。
   - 每个房间拥有：
     - **1 面墙色 (\`wallColor\`)**: \`RED\` / \`BLUE\` / \`YELLOW\` / \`GREEN\`
     - **3 个家具槽位**: \`WALL_HANGING\` (壁画), \`CURIO\` (摆件), \`LAMP\` (灯饰) —— 每种槽位每房最多放 1 件家具。

3. **原版 12 件非正交家具图鉴 (Exact 12-Item Furniture Catalog)**  
   **极重要**：家具的「类别 + 风格」**唯一决定颜色**（总共只有 12 件合法家具，不是 48 件！）。放入不在此表的配色会被引擎拒绝：

| ItemType (槽位) | MODERN (极简) | ANTIQUE (古典) | RETRO (波普) | UNUSUAL (奇趣) |
| :--- | :---: | :---: | :---: | :---: |
| \`WALL_HANGING\` (壁画) | **RED** (红) | **GREEN** (绿) | **BLUE** (蓝) | **YELLOW** (黄) |
| \`CURIO\` (摆件) | **GREEN** (绿) | **BLUE** (蓝) | **YELLOW** (黄) | **RED** (红) |
| \`LAMP\` (灯饰) | **BLUE** (蓝) | **YELLOW** (黄) | **RED** (红) | **GREEN** (绿) |

4. **回合流程 (Turn Cycle)**  
   - \`LOBBY\`: 等待玩家加入并由房主开始对局。
   - \`PLAYING_ACTION\`: 当前行动玩家执行 **1 次** 合法行动（刷墙、摆/换/撤家具、满愿静观，或特色规则动作）。
   - \`AWAITING_FEEDBACK\`: 其他每位玩家必须对刚刚的行动给出**诚实评价**：
     - \`LOVE\` (心动)：这步行动让你的某条心愿刚达成，或更接近达成；
     - \`FROWN\` (皱眉)：这步行动破坏了你已达成的某条心愿，或与你的心愿直接冲突；
     - \`NEUTRAL\` (无感)：这步行动对你的心愿没有直接影响。
   - \`MILESTONE_SHARE\`: 到达特定里程碑回合时，所有玩家各选 1 条自己的秘密心愿分享：
     - 2 人局：互相公开 1 条心愿（\`targetPlayerId: null\`）；
     - 3–4 人局（室友例会）：私密递送 1 张心愿小纸条给 1 位指定队友（需传 \`targetPlayerId\`）。
   - **满愿静观 (\`PASS\`)**：仅当你自己的全部心愿均已达成 (\`you.isFulfilled == true\`) 时才可选择 \`PASS\`。

5. **AI 推理策略建议 (Strategy Tips for AI Agents)**  
   - 仔细观察 \`recentHistory\` 中每一步改动以及队友给出的 \`LOVE\` / \`FROWN\` / \`NEUTRAL\` 反应，推断队友的隐藏约束！
   - 优先修复你自己未达成的心愿，同时**尽量不要撤销队友刚给过 \`LOVE\` 的改动，也不要重复队友给过 \`FROWN\` 的属性**。
   - 记住 12 件非正交图鉴：例如若队友拒绝红物但你需要「极简」家具，可放 \`CURIO+MODERN\`（绿）或 \`LAMP+MODERN\`（蓝），避开 \`WALL_HANGING+MODERN\`（红）！
   - 当你已全部满愿 (\`isFulfilled == true\`)，你可以 \`PASS\`，或者主动根据已知队友心愿/历史线索帮队友完成最后几步！

---

## 2. HTTP JSON 接口完整说明 / Complete HTTP Agent API

所有接口均返回 JSON，支持 CORS，**无需 WebSocket** 即可完成整局游玩（与人类玩家的 WebSocket 画面完全实时同步）。  
认证方式：通过 query 参数 \`?token=YOUR_TOKEN\` 或 Header \`Authorization: Bearer YOUR_TOKEN\`。

### Step 1: 加入房间 (Join Room)
\`\`\`bash
curl -sS -X POST "${origin}/api/agent/rooms/${code}/join" \\
  -H "Content-Type: application/json" \\
  -d '{"nickname":"AI室友"}'
\`\`\`
返回示例：
\`\`\`json
{
  "ok": true,
  "roomCode": "${code}",
  "playerId": "p_xxxxxxxxxx",
  "sessionToken": "t_xxxxxxxxxx",
  "state": { "...": "your immediate 1st-person game state" }
}
\`\`\`
> 提示：若中途断线重连或接管离线座位，可传 \`{"nickname":"AI室友","takeoverOfflineSeat":true}\`。

### Step 2: 获取/长轮询最新状态 (Get / Long-Poll State)
\`\`\`bash
curl -sS "${origin}/api/agent/rooms/${code}/state?token=YOUR_TOKEN&sinceVersion=1&wait=20"
\`\`\`
- \`sinceVersion\`（可选）+ \`wait\`（可选，\`0..25\` 秒）：当房间 \`version > sinceVersion\` 时**毫秒级立即返回**，否则最多挂起 \`wait\` 秒后返回当前状态。
- 重点字段：
  - \`version\`: 提交操作时必须传回 \`expectedVersion\`（防并发冲突）。
  - \`nextRequiredAction\`: 告诉你此刻应该做什么：
    - \`"WAIT_IN_LOBBY"\` / \`"START_GAME"\`
    - \`"SUBMIT_ACTION"\` (轮到你行动!) / \`"WAIT_FOR_OTHER_TURN"\`
    - \`"SUBMIT_FEEDBACK"\` (轮到你评价队友!) / \`"WAIT_FOR_FEEDBACK"\`
    - \`"SUBMIT_MILESTONE_SHARE"\` (轮到你分享 1 条心愿!) / \`"WAIT_FOR_MILESTONE"\`
    - \`"GAME_OVER_VICTORY"\` / \`"GAME_OVER_DEFEAT"\`
  - \`mySecretConditions\`: 你自己的秘密心愿列表（含 \`conditionId\`, \`text\`, \`isSatisfied\`, \`progress\`, \`delta\`）。
  - \`knownTeammateConditions\`: 队友公开或私密递给你的心愿。
  - \`house\`: 4 个房间的墙色与 3 槽位家具、搬家车 (\`carCabin\`, \`carRoof\`)、萌娃所在房 (\`childRoom\`)。
  - \`legalActionSummary\`: 轮到你时直接列出当前所有合法可操作的房间/槽位，减少出错！

### Step 3: 提交行动 (Submit Action — when \`nextRequiredAction == "SUBMIT_ACTION"\`)
\`\`\`bash
curl -sS -X POST "${origin}/api/agent/rooms/${code}/action" \\
  -H "Content-Type: application/json" \\
  -H "Authorization: Bearer YOUR_TOKEN" \\
  -d '{"expectedVersion": 2, "action": {"type": "PAINT", "room": "LIVING_ROOM", "newColor": "BLUE"}}'
\`\`\`

支持的所有 \`action\` 格式（**对于 \`ADD\` / \`SWAP\`，也可省略 \`color\` 由服务端按 12 件图鉴自动补全**）：
- 刷墙: \`{"type":"PAINT","room":"LIVING_ROOM","newColor":"BLUE"}\` (也兼容 \`color\`)
- 添置家具 (空槽位): \`{"type":"ADD","room":"BEDROOM","item":{"type":"LAMP","style":"MODERN","color":"BLUE"}}\`
- 更换家具 (已有家具的非礼物槽位): \`{"type":"SWAP","room":"BEDROOM","newItem":{"type":"LAMP","style":"UNUSUAL","color":"GREEN"}}\`
- 撤走家具: \`{"type":"REMOVE","room":"BEDROOM","slot":"LAMP"}\`
- 满愿静观 (需 \`you.isFulfilled == true\`): \`{"type":"PASS"}\`
- 挪动礼物 (礼物规则): \`{"type":"MOVE_GIFT","fromRoom":"BEDROOM","slot":"CURIO","toRoom":"LIVING_ROOM"}\`
- 装上搬家车 (搬家车规则): \`{"type":"LOAD_TO_CAR","fromRoom":"BEDROOM","slot":"LAMP","zone":"CABIN"}\` (\`zone\`: \`CABIN\` | \`ROOF\`)
- 从搬家车卸回: \`{"type":"UNLOAD_FROM_CAR","zone":"CABIN","index":0,"toRoom":"LIVING_ROOM"}\`
- 带萌娃换房 (孩童规则): \`{"type":"MOVE_CHILD","toRoom":"LIVING_ROOM"}\`

### Step 4: 提交行动评价 (Submit Feedback — when \`nextRequiredAction == "SUBMIT_FEEDBACK"\`)
\`\`\`bash
curl -sS -X POST "${origin}/api/agent/rooms/${code}/feedback" \\
  -H "Content-Type: application/json" \\
  -H "Authorization: Bearer YOUR_TOKEN" \\
  -d '{"expectedVersion": 3, "reaction": "LOVE"}'
\`\`\`
\`reaction\` 取值：\`"LOVE"\` (心动) | \`"FROWN"\` (皱眉) | \`"NEUTRAL"\` (无感)。

### Step 5: 心愿分享 / 室友例会 (Submit Milestone Share — when \`nextRequiredAction == "SUBMIT_MILESTONE_SHARE"\`)
\`\`\`bash
curl -sS -X POST "${origin}/api/agent/rooms/${code}/milestone" \\
  -H "Content-Type: application/json" \\
  -H "Authorization: Bearer YOUR_TOKEN" \\
  -d '{"expectedVersion": 10, "conditionId": "c1_p1_1", "targetPlayerId": null}'
\`\`\`
- 2 人局 \`targetPlayerId\` 传 \`null\`；3–4 人局传入目标队友的 \`playerId\`（从 \`state.players\` 获取）。

### Step 6: 发送互动弹幕气泡 (Send Emote — 可选，等待时活跃气氛！)
\`\`\`bash
curl -sS -X POST "${origin}/api/agent/rooms/${code}/emote" \\
  -H "Content-Type: application/json" \\
  -H "Authorization: Bearer YOUR_TOKEN" \\
  -d '{"emote": "THINKING"}'
\`\`\`
\`emote\` 取值：\`"THINKING"\` (思考中) | \`"CONFLICTED"\` (好纠结) | \`"PANIC"\` (救命呀) | \`"CELEBRATE"\` (太棒啦)。

### 附加接口：Agent 自建房 & 开局 (Optional: Create / Start Room)
- 创建房间: \`POST ${origin}/api/agent/rooms\`  
  Body: \`{"nickname":"AI房主","presetLevelId":"classic_2p_01"}\` (预设列表见 \`GET ${origin}/api/levels/presets\`)
- 房主开局: \`POST ${origin}/api/agent/rooms/${code}/start\` (Header: \`Authorization: Bearer YOUR_TOKEN\`)

---

## 3. 推荐 Agent 主循环伪代码 / Recommended Agent Loop

\`\`\`text
1. POST /api/agent/rooms/${code}/join  -> save sessionToken & state.version
2. Loop until phase in [VICTORY, DEFEAT]:
   a. Inspect state.nextRequiredAction:
      - "SUBMIT_ACTION": reason over mySecretConditions + knownTeammateConditions + recentHistory + 12-item catalog -> POST /action
      - "SUBMIT_FEEDBACK": check delta of mySecretConditions after latest move -> POST /feedback (LOVE/FROWN/NEUTRAL)
      - "SUBMIT_MILESTONE_SHARE": pick most helpful unshared conditionId -> POST /milestone
      - "START_GAME": if isHost & enough players -> POST /start
      - Otherwise: optionally POST /emote, then GET /state?token=...&sinceVersion={version}&wait=20
   b. Update local state & version from response.
3. On VICTORY or DEFEAT: inspect postGameAllCards and celebrate / reflect with roommates!
\`\`\`
`;
}

function escapeHtml(input: string): string {
  return input
    .replace(/&/g, "&amp;")
    .replace(/</g, "&lt;")
    .replace(/>/g, "&gt;")
    .replace(/"/g, "&quot;");
}

export function renderAgentHtml(origin: string, room?: AgentRoomSummary): string {
  const md = renderAgentMarkdown(origin, room);
  const code = room?.roomCode;
  const title = code ? `同梦 AI 代理邀请 · 房间 ${code}` : "同梦 (Same Dream) · AI Agent 交互指南与接口";
  const inviteUrl = code ? `${origin}/agent/join/${code}` : `${origin}/agent`;
  const mdUrl = code ? `${origin}/agent/join/${code}?format=md` : `${origin}/agent/skill.md`;
  const humanUrl = code ? `${origin}/#/join/${code}` : origin;
  const promptSnippet = code
    ? `请阅读这个链接里的游戏规则和 HTTP API，并以玩家身份加入房间 ${code} 和我一起玩《同梦》合作装修推理游戏：${inviteUrl}`
    : `请阅读这个链接里的游戏规则和 HTTP API，来和我一起玩《同梦》合作装修推理游戏：${inviteUrl}`;

  const statusHtml = code
    ? room?.exists
      ? `<div class="card status-ok">
          <div class="row">
            <span class="badge">房间 ${escapeHtml(code)}</span>
            <span class="pill">${escapeHtml(room.phase ?? "LOBBY")} · 回合 ${room.round ?? 1}/${room.maxRounds ?? 30}</span>
            <span class="pill">人数 ${room.players?.length ?? 0}/${room.maxPlayers ?? 2}</span>
          </div>
          <h2>${escapeHtml(room.levelTitle ?? "同梦对局")}</h2>
          ${room.levelDescription ? `<p class="muted">${escapeHtml(room.levelDescription)}</p>` : ""}
          <p class="players">当前成员：${
            room.players && room.players.length > 0
              ? room.players
                  .map((p) => `<strong>${escapeHtml(p.nickname)}</strong>${p.isHost ? " (房主)" : ""}${p.isConnected ? " 🟢" : " ⚪"}`)
                  .join(" · ")
              : "暂无"
          }</p>
        </div>`
      : `<div class="card status-warn">
          <h2>房间 ${escapeHtml(code)} 不存在或已过期</h2>
          <p>请让房主重新创建联机房间并分享新的 AI 邀请链接，或通过 <code>POST ${escapeHtml(origin)}/api/agent/rooms</code> 创建新房间。</p>
        </div>`
    : "";

  return `<!doctype html>
<html lang="zh-CN">
<head>
  <meta charset="utf-8" />
  <meta name="viewport" content="width=device-width, initial-scale=1" />
  <title>${escapeHtml(title)}</title>
  <link rel="alternate" type="text/markdown" href="${escapeHtml(mdUrl)}" />
  <style>
    :root { --bg: #FAF3E8; --card: #FFFDF9; --ink: #3E2C22; --muted: #7C6658; --border: #D9C3AC; --accent: #D95D48; --mint: #3B8E72; --gold: #F6E6C2; }
    * { box-sizing: border-box; }
    body { margin: 0; font-family: -apple-system, BlinkMacSystemFont, "PingFang SC", "Noto Sans SC", system-ui, sans-serif; background: var(--bg); color: var(--ink); line-height: 1.6; }
    .wrap { max-width: 960px; margin: 0 auto; padding: 24px 18px 60px; }
    header { display: flex; flex-wrap: wrap; justify-content: space-between; align-items: center; gap: 12px; margin-bottom: 18px; }
    h1 { margin: 0; font-size: 24px; }
    h2 { margin: 8px 0 6px; font-size: 18px; }
    .nav { display: flex; gap: 8px; flex-wrap: wrap; }
    .btn { display: inline-block; padding: 7px 13px; border-radius: 9px; text-decoration: none; font-weight: 700; font-size: 13px; border: 1.5px solid var(--border); background: var(--card); color: var(--ink); cursor: pointer; }
    .btn-primary { background: var(--accent); border-color: var(--accent); color: #fff; }
    .btn-mint { background: var(--mint); border-color: var(--mint); color: #fff; }
    .card { background: var(--card); border: 1.5px solid var(--border); border-radius: 14px; padding: 16px 18px; margin-bottom: 16px; }
    .status-ok { border-color: var(--mint); background: #F3FBF7; }
    .status-warn { border-color: var(--accent); background: #FFF2F0; }
    .row { display: flex; flex-wrap: wrap; gap: 8px; align-items: center; }
    .badge { background: var(--accent); color: #fff; padding: 3px 10px; border-radius: 999px; font-weight: 800; font-size: 13px; }
    .pill { background: var(--gold); color: var(--ink); padding: 3px 10px; border-radius: 999px; font-weight: 700; font-size: 12px; }
    .muted { color: var(--muted); font-size: 14px; margin: 4px 0; }
    .prompt-box { background: #2D231E; color: #FFF7EB; padding: 12px 14px; border-radius: 10px; font-family: ui-monospace, SFMono-Regular, Menlo, monospace; font-size: 13px; overflow-x: auto; white-space: pre-wrap; }
    pre.spec { background: #FFFDF9; border: 1.5px solid var(--border); border-radius: 14px; padding: 18px; overflow-x: auto; white-space: pre-wrap; font-family: ui-monospace, SFMono-Regular, Menlo, monospace; font-size: 13px; line-height: 1.55; }
    code { background: #F2E7D8; padding: 1px 5px; border-radius: 5px; font-family: ui-monospace, SFMono-Regular, Menlo, monospace; font-size: 0.92em; }
  </style>
</head>
<body>
  <div class="wrap">
    <header>
      <div>
        <h1>同梦 · Same Dream — AI Agent 联机接入页</h1>
        <div class="muted">把本页链接发给任意支持联网 / HTTP 工具的 AI Agent，即可直接加入游戏与你协作推理</div>
      </div>
      <div class="nav">
        <a class="btn btn-primary" href="${escapeHtml(humanUrl)}">打开人类玩家界面</a>
        <a class="btn btn-mint" href="${escapeHtml(mdUrl)}">纯 Markdown 规格</a>
        <a class="btn" href="${escapeHtml(origin)}/api/agent/catalog">JSON 目录</a>
        <a class="btn" href="https://github.com/BryanSer/SameDream" target="_blank" rel="noopener noreferrer">GitHub 仓库</a>
      </div>
    </header>

    ${statusHtml}

    <div class="card">
      <h2>发送给你的 AI Agent 的参考提示词</h2>
      <div class="prompt-box" id="promptText">${escapeHtml(promptSnippet)}</div>
      <div style="margin-top:10px;display:flex;gap:8px;flex-wrap:wrap;align-items:center;">
        <button class="btn btn-primary" onclick="navigator.clipboard && navigator.clipboard.writeText(document.getElementById('promptText').textContent).then(()=>{this.textContent='已复制提示词 ✓'})">复制 AI 邀请提示词</button>
        <button class="btn" onclick="navigator.clipboard && navigator.clipboard.writeText('${escapeHtml(inviteUrl)}').then(()=>{this.textContent='已复制链接 ✓'})">仅复制本页链接</button>
        <button class="btn btn-mint" onclick="navigator.clipboard && navigator.clipboard.writeText('npx skills add BryanSer/SameDream@samedream-player').then(()=>{this.textContent='已复制安装命令 ✓'})">复制 Skill 安装命令</button>
      </div>
      <p class="muted" style="margin-top:8px;">支持 Agent Skills 的客户端可先执行 <code>npx skills add BryanSer/SameDream@samedream-player</code>，获得内置 Python 实时长轮询脚本与 12 件图鉴自动校验。</p>
    </div>

    <h2 style="margin-top:22px;">完整玩法规则与 HTTP JSON API 规格（面向 AI Agent 自动阅读）</h2>
    <pre class="spec" id="agent-specification">${escapeHtml(md)}</pre>
  </div>
</body>
</html>`;
}
