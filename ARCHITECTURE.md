# 《同梦》（Same Dream）游戏系统架构设计文档

> **文档定位**：本架构文档为桌游《同房异梦》（*Décorum*）玩法复刻项目 **《同梦》（Same Dream）** 的系统架构设计文档，关联文档：[RESEARCH.md](./RESEARCH.md)、[ART_AND_TERMINOLOGY.md](./ART_AND_TERMINOLOGY.md)、[CONDITION_AND_INTERACTION_SPEC.md](./CONDITION_AND_INTERACTION_SPEC.md) 及 **E3 奶油粉彩像素美术包**（[assets/e3-pixel/README.md](./assets/e3-pixel/README.md)）。采用 **Cloudflare Workers / Pages（前端与联机）+ Ktor 3 JVM（可选自托管服务端）+ Compose Multiplatform（Web `wasmJs` 为主）** 架构。

---

## 一、总体 C/S 系统架构与核心原则

### 1.1 系统全景架构图

```mermaid
flowchart TB
    subgraph Edge["边缘接入层 (Cloudflare Pages + DNS/Tunnel - 自动 HTTPS/WSS)"]
        CDN["Cloudflare Pages ($0/月, 无限流量 + Brotli): wasmJs 产物 + E3 WebP 美术包"]
        WSProxy["Cloudflare DNS / Tunnel 代理: api.domain/api/* & wss://api.domain/ws/room/{code}"]
    end

    subgraph Client["Compose Multiplatform 客户端 (Web wasmJs 为主 + Android/Desktop)"]
        UI["Compose UI 页面层 (大厅 / 联机房间 / 5层E3房屋画板 / 推理笔记 / 关卡编辑器)"]
        MVI["MVI Store (StateFlow + 单向事件流)"]
        Port["GameSessionPort 抽象接口"]
        RemoteRepo["Ktor 3 WebSocket Client (联机模式)"]
        LocalRepo["LocalGameEngine (单机演练 / 关卡编辑器试玩)"]
        UI --> MVI --> Port
        Port --> RemoteRepo
        Port --> LocalRepo
    end

    subgraph Shared["KMP 纯 Kotlin 共享层 (commonMain — 零 UI / 零平台依赖)"]
        Core["shared-core: 房屋模型 / Condition AST / 求值器 / 规则引擎 / CSP可解性校验器"]
        Proto["shared-protocol: kotlinx.serialization WS帧 & REST DTO"]
    end

    subgraph Server["Ktor 3 JVM 权威服务端 (Netty + Coroutines)"]
        REST["REST 路由: 创建房间 / 关卡校验 / 预设关卡列表"]
        WSHub["WebSocket 路由: 会话鉴权 / 心跳保活 / 重连恢复"]
        Registry["RoomRegistry (ConcurrentHashMap)"]
        Actor["单写者 RoomActor (每房间独立 Channel 串行处理指令)"]
        Projector["隐私投影器 StateProjector (按 playerId 裁剪底牌)"]
        REST --> Registry
        WSHub --> Registry
        Registry --> Actor
        Actor --> Projector
        Projector --> WSHub
    end

    RemoteRepo <--> WSProxy
    WSProxy <--> REST
    WSProxy <--> WSHub
    UI -. 加载静态资源 .-> CDN
    LocalRepo --> Core
    RemoteRepo --> Proto
    Actor --> Core
    Actor --> Proto
```

### 1.2 四大架构铁律

1. **服务端唯一权威（Server-Authoritative）**：所有房屋修改、回合流转、反馈收集、坦白局揭示、胜负判定均由 Ktor Server 裁决，客户端绝不信任本地判定结果。
2. **隐藏信息零泄露（Zero-Leak Privacy Projection）**：服务端内存保存完整的 `ServerRoomState`（包含全体玩家的秘密条件），但每次广播前必须经过 `StateProjector.projectFor(playerId)` 裁剪——客户端收到的永远只有**自己的秘密条件 + 已公开的坦白条件 + 他人是否已满足的脱敏状态**，从协议层彻底杜绝浏览器 DevTools 抓包看底牌。
3. **规则引擎 100% 共享（Single Source of Truth）**：领域模型、Condition AST、规则校验、中文文案生成全部写在 `shared-core`（`commonMain`）中。服务端直接复用做权威判定，客户端直接复用做热座/关卡编辑器实时验算，杜绝双端逻辑漂移。
4. **单写者房间并发模型（Per-Room Single-Writer Actor）**：每个联机房间对应一个轻量级 Kotlin 协程，通过有序 `Channel<RoomCommand>` 串行消费所有玩家动作、反馈、断线和超时事件，天然无锁且彻底避免多人并发点击导致的状态竞态。

---

## 二、KMP 多模块 Gradle 工程分层

项目采用标准的 Kotlin Multiplatform + Ktor 3 Monorepo 结构（5 个核心模块）：

```text
decorum-kmp/
├── settings.gradle.kts
├── gradle/libs.versions.toml         # 集中版本管理 (Kotlin 2.x, CMP 1.12+, Ktor 3.x, Serialization, FileKit)
│
├── shared-core/                      # [KMP: jvm, wasmJs, android, ios] 纯业务逻辑（零网络、零UI）
│   └── src/commonMain/kotlin/
│       ├── model/                    # HouseState, RoomId, SlotType, ItemStyle, ItemColor, DecorItem
│       ├── condition/                # ConditionAst (sealed interface), ConditionEvaluator, ConditionFormatterZh
│       ├── engine/                   # GameRules, ActionValidator, MatchReducer (纯函数状态机)
│       ├── level/                    # LevelSchemaV1, LevelCodec (JSON + 压缩分享码)
│       └── solver/                   # LevelSolvabilityChecker (分片协程 CSP 求解器)
│
├── shared-protocol/                  # [KMP: jvm, wasmJs, android, ios] C/S 通信契约
│   └── src/commonMain/kotlin/
│       ├── dto/                      # ClientGameSnapshot, PublicPlayerView, HistoryEntry
│       ├── ws/                       # ClientPacket (Intent), ServerPacket (Event/Snapshot)
│       └── rest/                     # CreateRoomRequest/Response, PresetLevelMeta
│
├── shared-ui/                        # [KMP Compose: wasmJs, android, jvmDesktop] 全端共享 UI 与 MVI
│   └── src/
│       ├── commonMain/
│       │   ├── composeResources/     # 压缩优化后的 E3 像素 WebP/PNG 资产 (assets/e3-pixel/)
│       │   ├── network/              # Ktor Client 封装 + 重连管理器 + expect createHttpClient()
│       │   ├── state/                # LobbyStore, RoomStore, EditorStore (MVI)
│       │   ├── ui/theme/             # E3 奶油粉彩色板、圆角像素卡片样式与排版体系
│       │   ├── ui/board/             # 5层E3房屋画板 (HouseBoardCanvas / RoomOverlay / SlotPicker)
│       │   ├── ui/screens/           # LobbyScreen, WaitingRoomScreen, GamePlayScreen, LevelEditorScreen
│       │   └── platform/             # expect 接口: 剪贴板 / URL Hash 读写 / FileKit 文件导入导出
│       ├── wasmJsMain/               # Ktor Js Engine, 浏览器 window.location.hash & Clipboard 互操作
│       ├── androidMain/              # Ktor OkHttp Engine, Android 触控与返回键适配
│       └── desktopMain/              # Ktor CIO Engine, 桌面窗口适配
│
├── composeApp/                       # 极薄的各端启动外壳 (Web index.html + ComposeViewport / Android Activity / Desktop main)
│
└── server/                           # [JVM Only] Ktor 3 权威联机服务端
    └── src/main/kotlin/
        ├── Application.kt            # Netty 启动、WebSockets/ContentNegotiation/CORS/StatusPages 插件
        ├── routes/                   # RestRoutes (/api/rooms, /api/levels), WsRoomRoutes (/ws/room/{code})
        ├── room/                     # RoomRegistry, RoomActor, StateProjector, RoomCleaner
        ├── auth/                     # SessionTokenManager (无账号轻量匿名会话 + 断线重连凭证)
        └── storage/                  # 内存房间表 + 轻量 SQLite/JSON 社区公开关卡库 (无需用户账号表)
```

**依赖方向铁律**（严格有向无环图 DAG）：
* `shared-core` 零外部框架依赖（仅依赖 `kotlinx-serialization-json` 与 `kotlinx-coroutines-core`）。
* `shared-protocol` 仅依赖 `shared-core`。
* `server` 依赖 `shared-core` + `shared-protocol` + Ktor Server（Netty）。
* `shared-ui` 依赖 `shared-core` + `shared-protocol` + Compose Multiplatform + Ktor Client + FileKit。

---

## 三、核心领域模型与条件引擎（`shared-core`）

### 3.1 不可变状态模型（精确对应 E3 美术与重构术语）

所有核心游戏状态均为不可变 `data class`，便于做时间轴历史回放、差异计算（Diff）与单元测试：

* **`RoomId`**：`BEDROOM`（卧室）、`BATHROOM`（浴室）、`LIVING_ROOM`（客厅）、`KITCHEN`（厨房），内置 `floor: Floor`（`UPSTAIRS` / `DOWNSTAIRS`）及邻接关系 `adjacentRooms`。
* **`ItemType`（槽位）**：`LAMP`（灯饰）、`WALL_HANGING`（壁画）、`CURIO`（摆件）。
* **`ItemStyle`（4 大统一母题风格）**：`MODERN`（极简·光面几何）、`ANTIQUE`（古典·皇冠金雕花）、`RETRO`（波普·波浪条纹旋钮）、`UNUSUAL`（奇趣·猫耳星星）。
* **`ItemColor`（4 色）**：`RED`（珊瑚红）、`BLUE`（天空蓝）、`YELLOW`（奶油黄）、`GREEN`（薄荷绿）。
* **`HouseState`**：`Map<RoomId, RoomState>`，每个 `RoomState` 包含 `wallColor: ItemColor` 与 `slots: Map<ItemType, DecorItem?>`（精确 16 个离散状态槽）。
* **`PlayerAction`（密封类）**：
  * `AddItem(room, item)`：目标槽位必须为空。
  * `RemoveItem(room, slot)`：目标槽位必须非空。
  * `SwapItem(room, newItem)`：目标槽位必须非空且 `newItem != oldItem`。
  * `PaintWall(room, newColor)`：`newColor != currentWallColor`。
  * `Pass`：**仅当**当前玩家所有秘密条件已全部满足时合法。

### 3.2 Condition AST 与双功能求值器

采用 `@Serializable` 多态密封类定义条件树，支持所有《同房异梦》经典逻辑（单房、楼层、全屋、计数、属性匹配/互斥、唯一性、邻接对比）：

```mermaid
classDiagram
    class ConditionNode {
        <<sealed interface>>
        +id: String
    }
    class RoomWallCondition {
        +scope: RoomScope
        +quantifier: ALL | ANY | NONE
        +color: ItemColor
    }
    class ItemCountCondition {
        +scope: RoomScope
        +filter: ItemFilter
        +op: EQ | GTE | LTE
        +target: Int
    }
    class RoomItemRelationCondition {
        +scope: RoomScope
        +relation: MATCH_WALL_COLOR | NO_DUPLICATE_COLOR | NO_DUPLICATE_STYLE | SAME_COUNT_AS_PAIR
    }
    class CompareScopeCountCondition {
        +leftScope: RoomScope
        +rightScope: RoomScope
        +filter: ItemFilter
        +op: GT | GTE | EQ
    }
    class LogicalCompositeCondition {
        +op: AND | OR | NOT | IMPLIES
        +children: List~ConditionNode~
    }
    ConditionNode <|-- RoomWallCondition
    ConditionNode <|-- ItemCountCondition
    ConditionNode <|-- RoomItemRelationCondition
    ConditionNode <|-- CompareScopeCountCondition
    ConditionNode <|-- LogicalCompositeCondition
```

* **`ConditionEvaluator.evaluateWithTrace(house, prevHouse?, spec)`**：不再仅返回 `Boolean`，而是返回完整的 `ConditionEvalTrace`（含 `isSatisfied`、`progressBadge`、`delta` 变化状态以及 **`ConditionHighlightSet` 悬停高亮目标集合**），详见 [CONDITION_AND_INTERACTION_SPEC.md](./CONDITION_AND_INTERACTION_SPEC.md)。
* **`ConditionFormatterZh.format(spec)`**：自动将 10 大标准可配置条件模板渲染为通顺的中文口语（例如：*“二楼所有房间都必须有【奇趣】风格的灯饰”*），与自制关卡编辑器保持 100% 图文一致。

---

## 四、Ktor 3 权威服务端架构（`server`）

### 4.1 轻量匿名会话与断线重连机制

桌游开黑场景追求**零注册、打开链接输昵称即玩**：
1. 玩家通过 `POST /api/rooms` 创建房间或 `POST /api/rooms/{code}/join` 加入房间，服务端签发一个随机高熵 `sessionToken`（UUID + HMAC 签名）与 `playerId`，客户端持久化存入浏览器 `localStorage`。
2. 建立 WebSocket 连接时，遵循 **浏览器 `wasmJs` 原生 WebSocket 不可传自定义 Header** 的硬约束，通过 **URL Query 参数**建连：
   `wss://host/ws/room/{roomCode}?token={sessionToken}`
3. 若玩家刷新网页、手机切后台锁屏或网络抖动，客户端自动带原 `sessionToken` 指数退避重连，服务端核验身份后立即下发最新的 `ClientGameSnapshot` 完成无损断点续玩。

### 4.2 Per-Room Single-Writer Actor 模型

每个活跃房间（6 位大写防混淆房间码，如 `K7M3P9`，剔除 `0/O/1/I`）在 `RoomRegistry` 中维护一个 `RoomActor`：

* **串行输入通道**：`Channel<RoomCommand>(capacity = 64)`，统一接收：
  * `PlayerConnected(playerId, session)` / `PlayerDisconnected(playerId)`
  * `UpdateReady / SelectLevel / ImportCustomLevel / StartMatch`
  * `SubmitAction(playerId, action, clientSeq)`
  * `SubmitFeedback(playerId, feedback)`
  * `SubmitRevealCondition(playerId, conditionId)`（坦白局/室友例会）
  * `HostForceSkip / RequestRematch`
* **幂等与防连点**：每次状态变更递增服务端 `stateVersion: Long`。客户端发送动作必须携带 `expectedVersion`，若网络重发或延迟导致版本过期，Actor 直接拒绝并返回错误码，绝不会产生重复扣回合。
* **内存回收守护**：独立定时协程每 5 分钟巡检 `RoomRegistry`，自动清理“全员离线超过 15 分钟”或“对局结束超过 30 分钟”的僵尸房间，单台 1C1G 容器即可轻松支撑 500+ 并发联机房间。

### 4.3 隐私投影器（`StateProjector`）安全设计

这是本游戏最核心的安全边界——服务端**绝不**直接序列化内部 `ServerRoomState` 下发，而是严格按接收方转换：

| 字段 | 服务端内部状态 `ServerRoomState` | 投影给玩家 A 的 `ClientGameSnapshot` |
| :--- | :--- | :--- |
| 房屋与历史日志 | `houseState`, `history` | 全量下发（公开信息） |
| 玩家 A 的秘密条件 | `players[A].secretConditions` | 全量下发（含每条当前是否满足 `isSatisfied`） |
| 玩家 B/C/D 的秘密条件 | `players[other].secretConditions` + `privateShares` | **按定向权限裁剪！** 2人局仅下发坦白局公开的条目；3–4人局仅下发**当前通过室友例会悄悄递给玩家 A 的小纸条**（若后续例会被对方收回转递给他人，则从 A 的视图移除！） |
| 玩家 B/C/D 的满足状态 | `isFulfilled`, `satisfiedCount` | 仅下发 `isFulfilled: Boolean`（是否“心愿已满”）；不暴露具体满足了几条，严格忠于桌游原规则 |
| 本回合待反馈状态 | `pendingFeedbacks` | 仅下发“谁已提交/谁还在思考”，全员提交后统一揭晓情绪气泡（防止后手看先手脸色） |

---

## 五、C/S 通信协议与局内状态机（`shared-protocol`）

### 5.1 房间与对局全生命周期状态机

```mermaid
stateDiagram-v2
    [*] --> LOBBY: 创建房间 (选预设关卡或导入自定义JSON)
    LOBBY --> PLAYING_ACTION: 房主开始 (人数匹配关卡 seatCount)

    state "对局进行中" as InGame {
        PLAYING_ACTION --> AWAITING_FEEDBACK: 当前玩家提交 Add/Remove/Swap/Paint
        PLAYING_ACTION --> CHECK_WIN_OR_NEXT: 当前玩家提交 Pass (仅心愿已满允许)
        AWAITING_FEEDBACK --> CHECK_WIN_OR_NEXT: 所有其他玩家提交 心动/皱眉/无感
        CHECK_WIN_OR_NEXT --> VICTORY: 全员 isFulfilled == true
        CHECK_WIN_OR_NEXT --> DEFEAT: round >= maxRounds 且未全员满足
        CHECK_WIN_OR_NEXT --> HEART_TO_HEART: 2人局命中第15/20/25回合 或 3-4人局每满5回合
        HEART_TO_HEART --> PLAYING_ACTION: 全员选定并公开1条条件/小纸条
        CHECK_WIN_OR_NEXT --> PLAYING_ACTION: 推进至下一顺位玩家
    }

    VICTORY --> LOBBY: 再来一局 / 换下一关 (揭晓全体底牌复盘)
    DEFEAT --> LOBBY: 重新挑战 / 揭晓全体底牌复盘
```

*(注：对局进入 `VICTORY` 或 `DEFEAT` 终态后，服务端自动下发 `RevealAllSummary`，向全体玩家公开彼此所有隐藏条件卡，供大家复盘大笑吐槽“原来你死活不让我放红猫是因为这个！”)*

### 5.2 REST 与 WebSocket 协议拆分

**HTTP REST（短连接、可缓存，全程免注册登录）**：
* `GET /api/levels/presets`：获取内置原创关卡列表（仅元数据，不含条件底牌，防剧透！）。
* `GET /api/levels/community?page=&playerCount=&tag=`：分页浏览玩家公开发布的社区关卡广场（同样仅返回元数据，选定建房后由服务端加载底牌）。
* `POST /api/levels/publish`：免登录发布创作关卡（服务端复验 Schema 与可解性 → 落盘 SQLite → 返回 6 位公开关卡码 `LV-XXXX` 及本地保存的一次性 `editKey`）。
* `DELETE /api/levels/{levelCode}`：凭作者本地保存的 `editKey` 下架自己发布的关卡。
* `POST /api/rooms`：创建联机房间（支持传入 `presetLevelId`、社区 `levelCode` 或自定义 `LevelSchemaV1`），返回 `roomCode` + 邀请链接 + 房主 `sessionToken`。
* `POST /api/rooms/{code}/join`：点击邀请链接或输入房间码 + 昵称直接落座，返回玩家 `sessionToken`。
* `POST /api/levels/validate`：可选的服务端复核接口（主要校验在客户端本地跑）。

**WebSocket 全双工帧（`kotlinx.serialization` JSON，带 `type` 鉴别器）**：
* **Client → Server (`ClientPacket`)**：
  * `HeartbeatPing`
  * `SetReady(ready: Boolean)` / `ChangeLevel(presetId?, levelCode?, customLevel?)` / `UpdateRoomSettings(turnTimeoutSec?)` / `StartGame`
  * `PerformAction(expectedVersion: Long, action: PlayerAction)` *(客户端先本地预演再二次确认提交，无联机悔棋)*
  * `SubmitFeedback(expectedVersion: Long, reaction: ReactionType)`（`LOVE` / `FROWN` / `NEUTRAL`，玩家参考本地变化动效后自由表态）
  * `SubmitMilestoneShare(expectedVersion: Long, conditionId: String, targetPlayerId: PlayerId?)` *(2人局坦白局向对方公开；3–4人局室友例会悄悄递给指定 `targetPlayerId`，或收回旧纸条转递给新队友)*
  * `VoteSkipIdle(expectedVersion: Long, targetPlayerId: PlayerId)` *(房主或多数投票跳过长时间挂机的反馈/回合)*
  * `SendQuickEmote(emoteId: String)`（严格无自由文字聊天框，仅限非剧透像素表情：思考/纠结/救命/庆祝）
* **中途热接管（Hot Seat Takeover）**：当某位玩家离线超过宽限期（如 90 秒）且房主点击「开放空位接管」时，新好友通过同一邀请链接 `#/join/{code}` 加入即可直接继承该席位（含原底牌与已收小纸条）无缝续局。
* **Server → Client (`ServerPacket`)**：
  * `SnapshotSync(snapshot: ClientGameSnapshot)`（首次建连、重连、或关键阶段切换时全量下发，客户端逻辑最简单且绝不出现增量错位）
  * `ActionApplied(version, actorId, action, houseState, myConditionStates)`（触发平滑家具飞入/刷墙动画）
  * `FeedbackRevealed(version, reactions: Map<PlayerId, ReactionType>, nextPhase)`
  * `GameEnded(outcome, allPlayersRevealedConditions, stats)`
  * `ErrorNotice(code, message)`（如房间已满、非你的回合、版本过期）

> **架构取舍说明**：由于本游戏每次全量 `ClientGameSnapshot` 序列化后不到 **3KB**，在低频回合制（每分钟 2–6 次操作）下，**关键状态变更直接发全量投影快照 + 动作动画提示**，比复杂的客户端 Delta Patch 合并可靠十倍，几乎彻底消灭状态不同步 Bug。

---

## 六、Compose Multiplatform 客户端架构与 UI 设计（`shared-ui`）

### 6.1 页面导航与 MVI 状态管理

客户端仅需 5 个核心高内聚页面，由轻量状态路由器管理（Web 端同步映射到 `window.location.hash`，支持直接分享链接进入房间或导入关卡）：

1. **`HomeLobbyScreen`（首页大厅）**：创建联机房间、输入 6 位房间码加入、单人试玩/热座模式入口、关卡编辑器入口、导入关卡链接/JSON 入口。
2. **`WaitingRoomScreen`（联机准备厅）**：展示 2–4 人座位卡、一键复制邀请链接（`#/join/K7M3P9`）、房主选关或拖拽导入自定义关卡 `.json`、准备状态。
3. **`GamePlayScreen`（核心对局页）**：主舞台，核心由 **5 层 E3 像素房屋画板** + **操作工具条** + **个人秘密心愿卡** + **操作历史与推理草稿本**组成。
4. **`PostGameReviewScreen`（结算复盘弹层）**：展示最终房屋快照、全员底牌大公开、总步数与默契评级、一键再来一局或下一关。
5. **`LevelEditorScreen`（可视化关卡编辑器）**：所见即所得搭建初始 4 间房、积木式拼装每位玩家 Condition AST、本地一键运行可解性校验器、导出 `.json` / 复制分享链接。

### 6.2 E3 像素风 5 层房屋画板渲染架构

严格落地我们在 [assets/e3-pixel/README.md](./assets/e3-pixel/README.md) 中已验证的 **5 层像素渲染管线**：

```mermaid
flowchart BT
    L0["Layer 0: bg_backdrop.webp (全屏 ContentScale.Crop)"] --> L1
    L1["Layer 1: 4房间 wallpaper_{color}.webp (按归一化矩形定位, 支持刷墙交叉淡入动画)"] --> L2
    L2["Layer 2: 4房间 room_{room}_base.webp (透明硬装层, 底部齐平木梁)"] --> L3
    L3["Layer 3: 12个交互槽位 furniture/{type}_{style}_{color}.webp + 空槽位虚线高亮框"] --> L4
    L4["Layer 4: house_frame.webp (2x2镂空木框与红瓦屋顶, 置顶遮挡拼缝)"] --> L5
    L5["Layer 5: 交互与条件溯源浮层 (悬停条件聚光灯压暗 + 绿/红/金双层像素高亮框 + 队友情绪气泡)"]
```

**Compose Web (`wasmJs`) 像素风渲染关键要点**：
* **锐利像素保真**：所有 `Image` / `Canvas.drawImage` 统一显式传入 `filterQuality = FilterQuality.None`（邻近插值），杜绝浏览器默认双线性缩放把 E3 精致像素描边糊掉。
* **等比例统一坐标容器**：整个房屋包裹在一个 `AspectRatio(2336f / 1752f)` 的 `BoxWithConstraints` 中，所有 4 个房间矩形与 12 个家具锚点全部乘以容器实时 `maxWidth / maxHeight`（直接使用 `README.md` 已实测校对的归一化坐标），保证在 4K 桌面屏、笔记本和手机竖屏上**零错位、零悬空**。
* **Web 异步资源预加载**：Web 端 `composeResources` 经 Fetch API 异步加载，在进入 `GamePlayScreen` 前由 `AssetPreloader` 并行预热核心纹理（背景、屋框、4 墙纸、4 房间硬装、3 张家具图集或按需精灵），配轻量化像素加载条，避免进入画面瞬间闪白。

### 6.3 桌面宽屏 vs 手机竖屏响应式布局

* **桌面端 / 平板横屏（`maxWidth >= 900.dp`）**：三栏或左右两栏布局
  * **左侧主舞台（约 65% 宽）**：顶部回合轨与默契值 + 居中 5 层 E3 房屋画板 + 底部当前动作快捷反馈条。
  * **右侧信息舱（约 35% 宽）**：固定 Tab 切换——`已知心愿`（顶部常驻「我的秘密心愿」实时达成进度与刚达成/被破坏动效 + 下方「队友已公开心愿」实时判定；**桌面鼠标悬停任意条件卡即刻触发左侧画板 Layer 5 聚光灯高亮相关房间、墙面、家具与缺失空槽位**）、`回溯日志`（每步改动 + 每位队友情绪标签，点击日志可在左侧高亮对应房间）、`推理草稿本`（本地自由勾选猜测矩阵，不发给服务端）。
* **手机竖屏（`maxWidth < 900.dp`）**：上下折叠布局
  * **上半屏**：顶部精简回合/状态栏 + 100% 宽度等比房屋画板（点击任意房间可弹出放大交互面板，点击槽位或墙面弹出 4×4 家具/4色刷墙选择器，彻底避免小屏误触！）。
  * **下半屏**：可滑动切换的底部抽屉卡片（默认展示“已知心愿”，**轻点任意条件卡锁定/取消对应画板高亮聚焦**，右滑切“回溯日志”和“推理草稿本”）。

### 6.4 局内交互与中文 IME 避坑设计

* **零打字畅玩局内**：整局游戏操作（点房间刷墙、点槽位添置/替换/撤走、点心动/皱眉/无感、坦白局点选公开条件）**100% 纯点击图形交互**，天然绕开移动浏览器 Canvas 中文输入法痛点。
* **少量文本输入隔离**：仅在“输入昵称”“关卡编辑器填写关卡名/简介”“粘贴 JSON 文本”处需要输入中文。在 `wasmJsMain` 中对长文本输入框封装 `PlatformTextInput`（必要时通过 `HtmlElementView` 挂载原生 `<input>` / `<textarea>`），确保 iOS Safari / 微信浏览器 / 桌面中文拼音候选框完全原生态丝滑。

---

## 七、自定义关卡设计、导入导出与可解性校验引擎

### 7.1 关卡包标准格式（`LevelSchemaV1`）

复用 `RESEARCH.md` 定义的 JSON 结构并补充版本兼容字段：
* `schemaVersion = 1`
* `meta`：`levelId`, `title`, `author`, `playerCount (2..4)`, `maxRounds`, `milestoneMode`（`HEART_TO_HEART_ROUNDS` 如 `[15,20,25]` 或 `HOUSE_MEETING_INTERVAL` 如每 `5` 回合）, `difficulty (1..5)`
* `initialHouse`：4 房间初始墙色与 0–12 件初始家具
* `players`：对应人数的 `roleName`、`conditions: List<ConditionNode>`、可选的 3–4 人局 `littleConditions`

### 7.2 三通道导入导出链路

1. **跨端本地文件（`.decor.json`）**：使用 **FileKit**（`io.github.vinceglb:filekit-dialogs-compose`）统一封装 `rememberFilePickerLauncher`（导入）与 `FileKit.download`（Web 端自动触发浏览器下载，桌面端弹出保存框）。
2. **URL Hash 零存储一键分享**：关卡 JSON 经 `Deflate` 压缩 + `Base64URL` 编码（通常仅 400–900 字符），拼入 `#/import?v=1&d=<encoded>`。好友打开链接自动反序列化校验并可一键创建该关卡联机房。
3. **JSON 文本剪贴板粘贴**：兜底通道，支持微信/QQ 聊天直接发压缩分享码（如 `DECOR1:eJyr...`）一键导入。

### 7.3 面向 `wasmJs` 单线程的异步可解性校验器（`LevelSolvabilityChecker`）

由于 Kotlin/Wasm 运行在浏览器的单线程事件循环中，求解器若同步死算会卡死界面动画，因此设计为**分片协程 CSP + 启发式局部搜索引擎**：

1. **阶段 1 — 瞬时静态剪枝（< 5ms）**：
   * 提取所有单房间硬约束（如“客厅必须蓝墙”与“客厅必须红墙”直接冲突），若存在域空集立刻定位并高亮**具体互相矛盾的两条条件 ID**，直接反馈给关卡作者修改！
2. **阶段 2 — 协程分片启发式搜索（带超时预算 1500ms）**：
   * 以 `cost(house) = 未满足条件总数` 为目标函数，结合模拟退火 / 禁忌搜索（Tabu Search）与约束指导邻域移动（优先修正当前未满足条件所涉及的房间或槽位）。
   * **防卡顿关键**：每迭代 200 步调用一次 `kotlinx.coroutines.yield()`，主动交还浏览器主线程渲染帧，保证进度条丝滑且随时可取消。
3. **阶段 3 — 质量报告输出**：
   * 返回 `ValidationReport(isSolvable, alreadySolvedAtStart, estimatedMinMoves, sampleSolutionHouse?, conflictHints)`。
   * 当 `estimatedMinMoves > maxRounds` 时给出明确提示（“当前最少需要 X 步，建议将最大回合数上调”）。

---

## 八、部署拓扑、性能优化与安全防线

### 8.1 确认落地的 Cloudflare 动静分离部署方案（路线 A：\$0–\$5/月）

* **静态前端（\$0/月）**：Compose `wasmJs` 生产构建产物与压缩后的 E3 WebP 美术包直接托管在 **Cloudflare Pages**（无限流量、全球边缘节点、自动 HTTPS + Brotli，正确响应 `application/wasm`）。
* **动态后端（\$0–\$5/月）**：Ktor 3 JVM 权威服务端（内置轻量 SQLite 存社区公开关卡 + 通关率/游玩次数/点赞统计）打包为 Docker 镜像，运行于以下任一低成本承载节点：
  * **超省钱方案（\$0/月）**：跑在个人闲置主机/NAS 上，通过免费 **Cloudflare Tunnel（`cloudflared`）** 安全映射至自定义域名（例如 `https://api.example.com`，无需公网 IP、无需配置防火墙端口或 SSL 证书）。
  * **稳定公开方案（\$3–\$5/月）**：跑在单台 1C1G/2C2G 轻量 VPS（如 Hetzner / Vultr / 轻量云），前方挂 Caddy 或 Cloudflare Proxy（橙色云朵透传 `wss://`）对外服务。
* **安全与跨域配置**：通过 `local.properties` 或环境变量 `SAMEDREAM_ALLOWED_HOSTS` 配置允许的前端域名白名单，Ktor `CORS` 与 WS `Origin` 校验放行配置域，并开启 15s Ping/Pong 心跳保活（防止 Cloudflare 代理 100s 无流量断连）。

### 8.2 Web 首屏与美术资产体积预算

| 资源项 | 原始开发母版 | Web 生产优化策略 | 预期传输体积 (Brotli/WebP) |
| :--- | :--- | :--- | :---: |
| Compose `wasmJs` + Skiko 运行时 | ~8–12 MB 未压缩 | Gradle 生产 DCE + Brotli 预压缩 + 强缓存 (`immutable`) | ~2.5–3.5 MB（仅首次访问） |
| 中文字体 | 15 MB+ TTF | 依赖 CMP 1.12+ 动态字体回退（按需拉取 CJK 子集） | ~200–400 KB |
| E3 全套 61 张像素美术资产 | ~65 MB 无损母版 PNG | 背景/屋框/墙纸/房间转 WebP(q88)，48 件家具直接加载 3 张 1024×1024 透明 WebP 图集切片 | **~1.2–2.0 MB** |

### 8.3 基础安全与限流

* **导入关卡防 DoS**：自定义关卡 JSON 严格限制体积上限（≤ 32 KB）、单玩家最多 8 条条件、Condition AST 最大嵌套深度 ≤ 4 层，防止恶意构造深递归 AST 拖垮服务端。
* **WS 消息限流**：每个会话限制每秒最多 10 条上行包，异常格式直接忽略或断开。
* **房间上限保护**：服务端配置全局最大活跃房间数上限与单 IP 建房速率限制。

---

## 九、后续开发实施里程碑建议（供立项参考）

当您确认架构并决定启动编码后，建议按以下 4 个清晰可验证的阶段推进：

1. **Milestone 1（领域引擎与测试闭环）**：搭好 KMP 工程框架，完成 `shared-core`（房屋模型、Condition AST、中文文案生成、行动状态机、CSP 可解性校验器）并通过完备的单元测试。
2. **Milestone 2（Ktor 权威联机后端 + 协议）**：完成 `shared-protocol` 与 `server`（REST 建房加房、WS `RoomActor`、`StateProjector` 零泄露隐私裁剪、断线重连快照测试）。
3. **Milestone 3（Compose Web 核心对局 UI + E3 美术接入）**：批量转换 E3 WebP 资源入 `composeResources`，实现 5 层像素房屋画板、完整 2–4 人联机流程、心愿卡与历史回溯日志。
4. **Milestone 4（可视化关卡编辑器 + 导入分享 + 全端验证）**：实现编辑器、FileKit 文件导入导出、URL Hash 一键分享、推理草稿本，以及 Docker/Caddy 一键部署上线。
