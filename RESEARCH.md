# 《同房异梦》（Décorum）跨端 Web 玩法复刻与联机架构调研报告

> **文档定位**：本报告为**纯前期调研与架构设计参考**（不涉及代码开发与工程脚手架创建），面向“基于 Compose Multiplatform（以 Web `wasmJs` 为主）、支持在线联机与自定义关卡导入导出的《同房异梦》玩法复刻项目”。

---

## 一、游戏本体规则与机制深度拆解

### 1.1 基本信息与核心定位

* **英文原名**：*Décorum*（中文常见译名：《同房异梦》 / 《同床异梦》）
* **出版商**：Floodgate Games
* **玩家人数**：2–4 人（普遍公认 **2 人局体验最佳**，3–4 人局具有独立规则变体）
* **游戏时长 / 复杂度**：30–45 分钟；BGG 评分约 7.3–7.4，重度（Weight）约 2.02 / 5，属于“规则极简但逻辑与沟通张力极高”的轻策合作解谜桌游。
* **核心机制标签**：完全合作（Cooperative）、隐藏信息（Hidden Information）、沟通限制（Communication Limits）、逻辑推理（Deduction）、妥协博弈。
* **一句话体验**：玩家们扮演合租室友或伴侣，在**不能直接说出各自底牌条件**的前提下，轮流对同一栋房子进行粉刷和家具摆设，仅凭队友的定性情绪反馈（“喜欢/讨厌/无所谓”）推理彼此诉求，在有限回合内找到所有人的最大公约数。

---

### 1.2 空间与物品的正交状态模型

《同房异梦》最适合数字化的特征在于其**高度正交、有限离散的状态空间**。整栋房屋的状态可以完全无歧义地数学化建模：

| 维度 | 数量 | 具体枚举值 | 说明 |
| :--- | :---: | :--- | :--- |
| **房间（Rooms）** | 4 | 卧室（Bedroom）、浴室（Bathroom）、客厅（Living Room）、厨房（Kitchen） | 分为**楼上（Upstairs）**2 间与**楼下（Downstairs）**2 间，存在左右/上下空间拓扑关系 |
| **墙面颜色（Wall Color）** | 4 | 红（Red）、蓝（Blue）、黄（Yellow）、绿（Green） | 每个房间有且仅有 1 种当前墙面颜色 |
| **家具槽位（Slot / Type）** | 3 | 灯具（Lamp）、摆件/古玩（Curio）、挂画（Wall Hanging） | 每个房间固定有这 3 个槽位，**每个槽位要么为空，要么放置 1 件对应类型的物品** |
| **物品风格（Style）** | 4 | 现代（Modern）、古董/古典（Antique）、复古（Retro）、奇特/另类（Unusual） | 所有 3 类物品均具备此 4 种风格 |
| **物品颜色（Color）** | 4 | 红（Red）、蓝（Blue）、黄（Yellow）、绿（Green） | 所有 3 类物品均具备此 4 种颜色 |

> **状态空间规模计算**：
> * 单个物品共有 $3 \text{（类型）} \times 4 \text{（风格）} \times 4 \text{（颜色）} = 48$ 种标准实体组合（若包含“空槽位”，每个槽位有 $4 \times 4 + 1 = 17$ 种状态）。
> * 单个房间共有 $4 \text{（墙色）} \times 17^3 \text{（3 个槽位）} = 19,652$ 种状态。
> * 整栋 4 房间房屋的状态完全由 `4 × (1 墙色 + 3 槽位)` 共 **16 个离散字段**唯一决定。这种极度规整的结构为前端渲染、网络状态同步及**自动化关卡求解器**奠定了极佳基础。

---

### 1.3 核心回合循环（Game Loop）

游戏采用严格的顺时针回合制，核心交互闭环如下：

```mermaid
flowchart TD
    A["回合开始：当前玩家轮次"] --> B{"是否已满足个人全部条件?"}
    B -- "是" --> C["可执行常规改动 或 选择 Pass（跳过）"]
    B -- "否" --> D["必须对房屋执行 1 项且仅 1 项改动"]
    C --> E["执行行动：添加 / 移除 / 替换同类型物品 / 粉刷墙面"]
    D --> E
    E --> F["所有其他玩家依次/同时给出定性反馈"]
    F --> G["反馈三选一：喜欢 / 讨厌 / 无所谓"]
    G --> H{"检查是否全员同时满足条件?"}
    H -- "是" --> I["立即胜利：房屋装修达成共识"]
    H -- "否" --> J["推进回合标记并检查是否触发阶段沟通"]
    J --> K{"是否耗尽最大回合数?"}
    K -- "是" --> L["游戏失败：室友分歧过大搬离"]
    K -- "否" --> A
```

**玩家行动五选一（官方规则严格约束）**：
1. **添加（Add）**：从公共备品区选取 1 件物品，放入任意房间的对应**空槽位**中。
2. **移除（Remove）**：将任意房间中已放置的 1 件物品移出房屋（放回备品区）。
3. **替换（Swap）**：将某房间槽位上的 1 件物品，替换为公共区中**同类型（槽位相同）**的另 1 件物品。*(注：基础版不允许跨房间直接“移动”物品，移动等价于移除+添加两回合操作)*。
4. **粉刷（Paint）**：改变任意 1 个房间的墙面颜色。
5. **跳过（Pass）**：**仅当**当前玩家自己的所有秘密条件已全部满足时才允许执行（防止僵持状态下无限空过）。

**反馈机制（Passive-Aggressive Feedback）**：
* 严禁透露任何具体条件词汇（如颜色、风格、房间名、物品类型）。
* 只能给出定性反应：
  * **喜欢（Love it）**：此次改动有助于或达成了某条个人条件。
  * **讨厌（Hate it）**：此次改动破坏了某条个人条件，或与期望方向相悖。
  * **无所谓（That's fine / I don't care）**：该改动不影响自身条件的满足度。

---

### 1.4 2 人局 vs 3–4 人局核心差异

线上复刻若要完整覆盖 2–4 人游玩，必须在状态机中显式区分两套剧本与沟通节奏：

| 对比维度 | 2 人模式（推荐核心体验） | 3–4 人模式 |
| :--- | :--- | :--- |
| **剧本结构** | 20 个顺序推进的战役剧本（含双人角色剧情文案） | 10 个独立剧本（按难度分级，通常无深度剧情文案） |
| **条件卡构成** | 每人 1 张**大条件卡**（通常含 3–5 条秘密条件） | 每人 1 张**大条件卡** + 若干**小条件卡（Little Condition Cards）**；3 人局需按剧本背面指引分配特定红色小条件卡 |
| **进度与爱心标记** | 使用 2 人面版图与回合轨，起始配备 **3 个爱心标记** | 使用 3–4 人面版图与 5 格循环回合轨，起始配备 **5 个爱心标记** |
| **破冰沟通机制** | **交心时刻（Heart-to-Heart）**：分别在**第 15、20、25 回合**结束时触发，双方各公开 1 条隐藏条件 | **家庭会议（House Meeting）**：每满 **5 回合**（即回合指示物到达第 5 格）触发，使用小条件卡向全员分享特定信息，消耗/翻转 1 个爱心标记并将回合轨重置回 1 |
| **推理复杂度** | 一对一博弈，反馈归因唯一 | 多人同时反馈，需要记录“谁讨厌哪一次改动”，记忆与归因负担显著增大 |

---

### 1.5 扩充机制参考与版权合规边界

1. **扩充《同房异梦：迁居新梦》（*Décorum: Movin' Out*）启发**：
   * 该 2 人扩充将主题从“同居装修”反转为“分手打包搬家”，引入了**禁止新增物品**（只能操作初始给定物品）、**7 种交通工具版图**（从轻便摩托到搬家卡车甚至宇宙飞船）以及**打包箱与防震气泡膜托盘**。
   * **对本项目的启示**：线上复刻的一期核心应聚焦基础版的“4 房间 × 3 槽位”，但在设计底层架构与关卡 Schema 时，可预留 `allowedActions`（如禁用 `ADD`）或扩展容器属性，方便未来平滑支持此类高限制变体玩法。
2. **版权与合规边界（极重要）**：
   * 根据游戏行业知识产权通行原则，**抽象游戏规则与机制不受著作权保护**，但原版桌游的**名称商标（*Décorum* / *同房异梦*）、官方美术素材、角色剧情文本、以及官方 30 个剧本的具体条件组合**均受版权/商标保护。
   * **建议策略**：本项目在公开上线或开源时，应当采用**原创世界观与品牌命名**（如“合租美学 / Roommate Decor”）、**原创矢量/SVG 家具与房间美术**、以及**自研教学关卡 + 玩家社区创作（UGC）关卡体系**，绝不直接内置或爬取官方剧本内容。

---

## 二、条件系统（Condition）分类与 DSL 建模

复刻项目最大的工程挑战不是界面绘制，而是如何让**机器自动实时判定条件是否满足（`Fulfilled`）**，并且支持**自定义关卡编辑与导入**。因此必须将自然语言条件抽象为结构化 DSL（领域特定语言）。

### 2.1 常见条件语义分类梳理

通过归纳桌游中出现的各类条件句式，所有条件均可拆解为“**作用域（Scope） + 过滤选择器（Filter） + 断言算子（Assertion）**”的组合：

| 条件大类 | 自然语言典型示例 | 抽象逻辑表达 |
| :--- | :--- | :--- |
| **单房间确定约束** | “客厅的墙必须是蓝色的”；“卧室里必须有一件红色摆件” | `Scope(Room=LivingRoom)` -> `wallColor == BLUE` / `count(curio.color == RED) >= 1` |
| **楼层聚合约束** | “楼上所有房间都必须有一盏现代风格灯”；“楼下不能有任何复古物品”；“楼上的摆件总数 ≥ 楼下” | `Scope(Floor=Upstairs)` -> `allRoomsSatisfy(...)` / `compare(count(Upstairs), >=, count(Downstairs))` |
| **全屋数量约束** | “全屋至少有 2 件另类风格物品”；“全屋最多只能有 1 盏灯”；“全屋每种颜色的物品至少各 1 件” | `Scope(House)` -> `count(filter) >= 2` / `distinctCount(item.color) == 4` |
| **槽位/属性匹配与互斥** | “所有挂画的颜色必须与其所在房间的墙色一致”；“同一房间内不能同时出现蓝色墙和红色物品” | `PerRoom` -> `wallHanging.color == room.wallColor` / `!(wall == BLUE && hasItem(color=RED))` |
| **唯一性/多样性约束** | “所有灯具的风格必须互不相同”；“4 个房间的墙色必须各不相同” | `allDistinct(items(type=LAMP).style)` / `allDistinct(rooms.wallColor)` |
| **邻接/对称空间约束** | “所有相邻房间的墙色不能相同”；“同一楼层左右两个房间必须包含相同数量的物品” | `Topology(AdjacentRooms)` -> `r1.wallColor != r2.wallColor` |
| **空槽位约束** | “厨房不能放置任何摆件”；“全屋至少保留 3 个空槽位” | `room(Kitchen).curio == null` / `emptySlotCount(House) >= 3` |

---

### 2.2 面向 JSON 与 Kotlin 的条件 DSL 概念设计

为了在 KMP（`commonMain`）中同时实现**服务端规则校验、客户端单人/编辑器实时求值、以及可读中文文案自动生成**，推荐采用基于 Kotlin `@Serializable` 多态密封类（`sealed interface`）的 AST（抽象语法树）模型，而非硬编码字符串脚本。

**设计原则：双向一致性（Single Source of Truth）**
* **求值引擎**：直接解释执行 AST，返回 `Boolean`（是否满足）以及**贡献度 Diff**（对比行动前后，受影响条件的变化状态，用于给玩家提示“刚才那步操作可能触发了某条喜欢/讨厌”）。
* **文案生成器**：根据 AST 节点自动渲染为标准化的中文自然语言描述（支持多语言 i18n），彻底消除“关卡作者写了中文描述但底层逻辑对不上”的 Bug。

**JSON Schema 概念示例**：

```json
{
  "id": "cond_upstairs_modern_lamp",
  "type": "FOR_EACH_ROOM",
  "scope": { "floor": "UPSTAIRS" },
  "predicate": {
    "type": "HAS_ITEM",
    "slot": "LAMP",
    "style": "MODERN"
  },
  "customLabel": null
}
```

再看一个跨属性联动条件（“所有挂画颜色必须与所在房间墙色一致”）：

```json
{
  "id": "cond_hanging_matches_wall",
  "type": "FOR_EACH_ROOM",
  "scope": { "floor": "ALL" },
  "predicate": {
    "type": "IMPLIES",
    "if": { "type": "SLOT_OCCUPIED", "slot": "WALL_HANGING" },
    "then": { "type": "ITEM_MATCHES_WALL_COLOR", "slot": "WALL_HANGING" }
  }
}
```

**优势总结**：
1. **100% 安全性**：无 `eval()` 注入风险，所有导入的自定义关卡都经过严格 Schema 校验。
2. **可做自动化求解**：布尔逻辑清晰的 AST 可直接转换为约束满足问题（CSP）的约束条件，用于验证自定义关卡是否有解（详见第五章）。
3. **支持“交心时刻”**：在联机模式中，玩家可点击某条自己的条件 AST（仅发送该条 `conditionId` 给服务端），由服务端向队友精准揭示该单条条件文本。

---

## 三、Compose Multiplatform（Web 为主）跨端技术方案

用户明确目标为**基于 Compose 的跨端、以 Web 为主**。当前 Kotlin Multiplatform (KMP) + Compose Multiplatform (CMP) 的 Web 主流路线为 **`wasmJs`（Kotlin/Wasm + Skiko Canvas）**。

### 3.1 `wasmJs` 生产现状与浏览器兼容性评估

| 评估项 | 当前现状与调研结论 | 对本项目的实际影响 |
| :--- | :--- | :--- |
| **成熟度定位** | CMP Web (`wasmJs`) 自 1.9.0 进入 Beta 并在 1.10–1.12 持续完善，已在内部控制台、交互式展示及轻量 Web 应用中投入使用 | 非常适合桌游这类**强交互、重图形状态、非传统 SEO 内容站**的应用；不依赖 DOM 排版，天然跨端复用 UI |
| **WasmGC 浏览器支持** | 主流现代浏览器（Chrome、Edge、Firefox 及 **Safari 18+**）已全面原生支持 WasmGC | 覆盖绝大多数桌面与 iOS/Android 现代浏览器，无需回退到性能较差的纯 JS 编译 |
| **部署与传输优化** | `.wasm` 二进制体量通常数 MB，对服务器配置敏感 | 必须在 CDN/Nginx（如 Cloudflare、Vercel、Nginx）正确配置 `application/wasm` MIME 类型及 **Brotli/Gzip 预压缩**，显著降低首屏加载时间 |
| **SEO 与传统网页特性** | 所有界面绘制在 HTML `<canvas>` 上，不支持浏览器原生文本选中与搜索引擎抓取 | 桌游对正文 SEO 需求极低（仅落地页可用静态 HTML 包装），但“房间号/口令复制”需显式调用浏览器剪贴板 API |

---

### 3.2 中文场景核心痛点与应对策略

在以中文玩家为主的 Web Compose 应用中，有两个必须提前规避的技术坑点：

1. **CJK 字体渲染（豆腐块问题与包体积膨胀）**
   * **历史痛点**：早期 Skiko Canvas 缺失系统字体回退，中文会显示为方块（Tofu），若直接打包 Noto Sans SC 字体会导致资源包暴增 15MB+。
   * **最新解法**：**Compose Multiplatform 1.12.0+ 已在 Web 端原生引入自动字体回退（Automatic Font Fallback）**，框架会按需动态拉取所需的 Noto 字体子集（Font Subsetting）。
   * **额外建议**：对于桌游标题、艺术字等少量固定汉字，可使用精简子集字体；正文与规则描述直接依赖 CMP 1.12+ 的动态回退机制，兼顾首屏速度与中文完整性。

2. **中文输入法（IME）兼容与混合渲染策略**
   * **痛点**：由于 Skiko 在 `<canvas>` 内绘制，网页输入框（如输入房间密码、联机昵称、自定义关卡名称、局内聊天）依赖隐藏的 DOM input 代理来捕获 IME 组合态，在部分移动端浏览器（尤其是微信内置浏览器或部分国产安卓 WebView）上可能出现候选词框位置偏移或吞字现象。
   * **工程建议**：
     * 尽量减少局内重度文字输入：采用**预设头像/随机昵称 + 数字/字母房间码 + 快捷表情/情绪气泡**。
     * 对必须输入长文本的场景（如关卡编辑器的关卡标题/作者说明、复杂 JSON 粘贴框），可使用 CMP 提供的 `HtmlElementView` 嵌入原生 HTML `<input>` / `<textarea>`，彻底绕开 Canvas IME 边缘缺陷。

---

### 3.3 KMP 跨端模块分层架构

为了同时保持 Web 为主、未来无缝导出 Android / iOS / Desktop 客户端的能力，推荐以下分层：

```mermaid
flowchart TB
    subgraph Platforms["薄平台外壳层 (Platform Entry Points)"]
        W["webApp (wasmJsMain) - ComposeViewport / URL Hash / FileKit"]
        A["androidApp (androidMain) - Activity / 触控适配"]
        D["desktopApp (jvmMain) - Window / 本地文件保存"]
    end

    subgraph SharedUI["shared-ui (Compose Multiplatform commonMain)"]
        UI1["2.5D/平面房屋画板 (Canvas / Box 布局)"]
        UI2["条件卡与私人底牌抽屉"]
        UI3["推理笔记面板 (本地辅助勾选矩阵)"]
        UI4["可视化关卡编辑器"]
    end

    subgraph SharedCore["shared-core (纯 Kotlin commonMain - 零 UI 依赖)"]
        C1["领域模型: House, Room, Item, ConditionAST"]
        C2["规则引擎: ActionValidator, ConditionEvaluator"]
        C3["可解性校验器: CSP / 回溯求解器"]
        C4["网络协议: WebSocket DTO (kotlinx.serialization)"]
    end

    subgraph Server["game-server (JVM / Ktor)"]
        S1["房间管理 & WebSocket 状态同步"]
        S2["权威状态机 (直接依赖 shared-core)"]
    end

    W --> SharedUI
    A --> SharedUI
    D --> SharedUI
    SharedUI --> SharedCore
    Server --> SharedCore
```

> **核心收益**：`shared-core` 被 Web 客户端与 Ktor 服务端**100% 共享**。同一套条件求值逻辑和行动合法性校验既能跑在服务端防作弊，也能跑在浏览器本地做“单人调试/关卡编辑器实时验算”。

---

## 四、联机游玩（Multiplayer）架构选型与同步设计

### 4.1 核心安全约束：绝对不可泄露的隐藏信息

与普通的同步合作游戏（如双人成行）不同，《同房异梦》属于**强非对称隐藏信息游戏**。
* **致命错误**：如果采用纯 P2P 或将整个关卡 JSON（包含所有玩家的秘密条件）下发到所有客户端、仅靠 UI 隐藏显示，任何懂浏览器 DevTools（Network / Memory 检查）的玩家都能直接看到队友底牌，瞬间毁掉推理乐趣。
* **铁律**：**必须存在一个可信的权威状态持有者（Authoritative Server）**。每位玩家连接的 WebSocket 会话中，**只允许下发该玩家自己的秘密条件列表**，以及“已通过交心时刻公开的条件”。其他玩家的秘密条件仅下发脱敏状态（如：`fulfilledCount: 2/4` 或仅布尔值 `isFulfilled: false`，视规则严格程度可配置）。

---

### 4.2 联机技术方案对比与选型

| 对比维度 | 方案 A：Kotlin Ktor Server + WebSocket（**强烈推荐**） | 方案 B：Serverless / BaaS（如 Cloudflare Durable Objects / Supabase） | 方案 C：WebRTC P2P（房主做主机） |
| :--- | :--- | :--- | :--- |
| **代码复用率** | **极高**：服务端与 Compose Web 均用 Kotlin，直接复用 `shared-core` 规则引擎 | **低**：需用 TypeScript/JS 重写一遍条件 DSL 求值与规则判定逻辑 | 中（仅靠浏览器运行，房主端可直接用 `shared-core`） |
| **隐藏信息安全性** | **高**：服务端严格按 `playerId` 裁剪投影数据 | **高**：Worker/Edge 函数同样可做数据投影 | **低**：房主玩家本身能通过本地浏览器内存看到其他人的条件 |
| **状态实时性与断线重连** | **极佳**：内存驻留房间状态 + 快照全量同步，毫秒级响应 | **良**：Durable Objects 内存特性极佳；Supabase Realtime 偏数据库广播，写自定义逻辑略繁琐 | **差**：房主切后台或关网页导致全员掉线，NAT 穿透在部分校园网/企业网下不稳定 |
| **运维成本** | 需一台轻量 VPS/容器（1C1G 即可支撑数百并发房间） | 按量付费，免运维，冷启动极低 | 几乎零服务器成本（仅需信令服务器） |

**选型结论**：由于本项目已选定 **Kotlin + Compose Multiplatform**，采用 **Ktor Server（JVM）+ WebSocket** 是工程效率与架构一致性最高的选择，彻底避免“在 TypeScript 里维护第二套条件解析器”的双端逻辑漂移问题。

---

### 4.3 `wasmJs` + Ktor WebSocket 实战避坑要点

在浏览器端使用 Ktor Client 连接 WebSocket 时，受限于浏览器沙箱机制（底层走原生 `WebSocket` API），需特别注意以下几点：
1. **禁止自定义握手 Header**：浏览器原生 `WebSocket` 构造函数**不支持**传递 `Authorization: Bearer ...` 等自定义 HTTP Header。玩家会话 Token / 重连凭证必须通过 **URL Query 参数**（如 `wss://api.example.com/room/1234?token=xxx`）或连接建立后的首条鉴权帧传递。
2. **混合内容拦截（Mixed Content）**：生产环境页面若部署在 `https://` 下，WebSocket 必须使用 **`wss://`**（经 Nginx / Caddy / Cloudflare 终止 TLS），否则浏览器会直接静默拦截 `ws://`。
3. **Origin 校验**：服务端 Ktor `CORS` 与 WebSocket 升级路由需正确放行前端域名（包括本地开发端口）。

---

### 4.4 联机交互与状态机流转设计

桌游线下面对面时，玩家靠眼神、叹气和口头说出“我讨厌这样”进行交流；搬到线上后，交互设计必须显式结构化，同时保留“不可明说”的限制：

```mermaid
sequenceDiagram
    participant P1 as "玩家 A (当前行动者)"
    participant S as "Ktor 权威服务端"
    participant P2 as "玩家 B (队友)"

    P1->>S: "Action(Paint LivingRoom -> BLUE)"
    S->>S: "1. 校验行动合法性 & 更新房屋状态"
    S->>S: "2. 重新计算 P1/P2 各条件满足状态"
    S-->>P1: "StatePatch(房间变蓝, 进入等待反馈阶段)"
    S-->>P2: "StatePatch(房间变蓝, 提示你的条件受影响: -1)"
    Note over P2: "仅自己可见系统辅助提示(可选辅助模式)"
    P2->>S: "Feedback(HATE_IT)"
    S-->>P1: "BroadcastFeedback(P2: 讨厌)"
    S-->>P2: "BroadcastFeedback(P2: 讨厌)"
    S->>S: "3. 检查是否全员 Fulfilled -> 否, 推进回合"
    S-->>P1: "TurnChanged(轮到 P2)"
    S-->>P2: "TurnChanged(轮到 P2)"
```

**线上联机体验增强设计（原版桌游的数字化升级）**：
1. **断线重连（Snapshot Sync）**：每次客户端重连时，服务端根据 `playerToken` 直接下发当前完整脱敏快照（房屋状态、回合数、历史动作与反馈流、自己的条件及实时满足状态）。
2. **行动历史与反馈回溯轴**：桌游痛点之一是“忘了第 4 回合是谁把客厅灯拆了然后谁讨厌了”。线上版可提供结构化操作日志（例如：`R3 [玩家A] 客厅放入现代红灯 -> 玩家B: 讨厌 | 玩家C: 无所谓`），极大降低多人局的纯记忆负担。
3. **内置推理草稿本（Scratchpad）**：客户端本地提供非同步的“猜测便签/排除矩阵”（例如手动标记“猜测 B 讨厌红色”、“猜测 C 需要全屋 2 个古董”），提升网页端单人推理体验。
4. **交心时刻 / 家庭会议弹窗流**：到达触发回合（如第 15/20/25 回合）时，游戏进入 `HEART_TO_HEART` 锁定态，全员各自点选 1 条秘密条件提交，确认齐备后统一向全屋公开揭示。

---

## 五、自定义关卡设计、导入导出与可解性校验

用户明确要求**“设计导入关卡”**，这不仅是文件读写问题，更是一个涉及**数据格式标准化、分享链路、以及关卡质量控制（防止死局）**的系统工程。

### 5.1 关卡包（Level Pack）JSON Schema 设计

关卡文件应支持单关或合集包导入，核心数据结构建议如下：

```json
{
  "schemaVersion": 1,
  "levelId": "custom-cozy-conflict-01",
  "meta": {
    "title": "极简主义与复古控的碰撞",
    "author": "PlayerOne",
    "playerCount": 2,
    "difficulty": 3,
    "maxRounds": 30,
    "heartToHeartRounds": [15, 20, 25],
    "description": "一位只爱留白的现代派，与一位热爱对称的复古收藏家。"
  },
  "initialHouse": {
    "bedroom":    { "wall": "YELLOW", "lamp": {"style": "RETRO", "color": "RED"}, "curio": null, "wallHanging": null },
    "bathroom":   { "wall": "BLUE",   "lamp": null, "curio": null, "wallHanging": null },
    "livingRoom": { "wall": "GREEN",  "lamp": null, "curio": {"style": "ANTIQUE", "color": "YELLOW"}, "wallHanging": null },
    "kitchen":    { "wall": "RED",    "lamp": null, "curio": null, "wallHanging": null }
  },
  "players": [
    {
      "seatIndex": 0,
      "roleName": "室友甲",
      "conditions": [
        { "type": "FOR_EACH_ROOM", "scope": { "floor": "UPSTAIRS" }, "predicate": { "type": "HAS_ITEM", "slot": "LAMP", "style": "MODERN" } },
        { "type": "GLOBAL_COUNT", "filter": { "color": "RED" }, "op": "EQ", "value": 0 }
      ]
    },
    {
      "seatIndex": 1,
      "roleName": "室友乙",
      "conditions": [
        { "type": "GLOBAL_COUNT", "filter": { "style": "RETRO" }, "op": "GTE", "value": 2 }
      ]
    }
  ]
}
```

*(注：若要支持 3–4 人局的小条件卡，可在 `players` 中额外增加 `littleConditions` 字段，在家庭会议阶段按顺序抽取公开。)*

---

### 5.2 关卡导入、导出与一键分享方案

由于 Web 端（`wasmJs`）处于浏览器沙箱中，不能直接读写本地磁盘路径，推荐采用**“三通道导入导出策略”**：

1. **本地文件导入/导出（`.json` / `.decor.json`）**
   * **推荐库**：使用跨平台库 **FileKit**（`io.github.vinceglb:filekit-dialogs-compose`），一套 API 即可在 Web 上唤起浏览器文件选择器（`rememberFilePickerLauncher`）和触发下载（`FileKit.download`），同时在 Android/Desktop 上调用系统原生文件管理器。
   * **备选方案**：在 `wasmJsMain` 通过 JS Interop 调用浏览器 `Blob` + `URL.createObjectURL` + 隐藏 `<a>` 标签下载，以及监听页面拖拽事件（Drag & Drop）直接读取 JSON 文本。
2. **剪贴板 & URL Hash 极速分享（免服务器存储）**
   * 单个关卡 JSON 体积非常小（通常仅 1KB–3KB）。
   * 将 JSON 经 Gzip/Deflate 压缩 + Base64URL 编码后，通常只有几百个字符，可直接拼入 URL Hash：
     `https://your-game.com/#/import?data=eJyrVkr...`
   * **体验优势**：好友点击链接打开网页即可直接创建该自定义关卡的联机房间，完全不需要后端数据库托管用户关卡文件。
3. **（可选）社区关卡短码**
   * 若未来搭建了轻量化存储，可将关卡 JSON 哈希入库生成 6 位关卡码（如 `#LVL-94A2`），支持一键拉取。

---

### 5.3 关键核心技术：关卡可解性校验器（Solvability Checker）

玩家自己设计关卡时，极易写出**互相矛盾的死局条件**（例如：玩家 A 要求“全屋不能有任何红物品”，玩家 B 要求“卧室必须有红灯”），或者**初始状态即已全员满足的无效关卡**。

依托第二章的结构化条件 DSL，可以在 `shared-core`（`commonMain`）中实现一个**轻量级自动求解校验器**：

1. **求解可行性原理**：
   * 房屋共 4 个房间 ×（1 墙色 + 3 槽位），虽然全排列空间很大（$19652^4 \approx 1.49 \times 10^{17}$），但**绝大多数物品在颜色/风格上具有等价类对称性**，且条件约束极强。
   * **工程化求解策略**：
     * **快速静态矛盾检测**：在进入搜索前，先做域名剪枝（Domain Pruning）——例如统计每个槽位/房间的硬性约束交集，若出现空集（如墙色既要求红又要求蓝）直接秒级报错并高亮指出冲突的两条条件。
     * **启发式回溯 / 局部搜索（Simulated Annealing / Hill Climbing + CSP）**：以“当前不满足的条件总数”作为代价函数（Heuristic Cost = 0 即为合法解），在几百毫秒内通常即可在 Web 端找到一个可行终局状态 $S_{goal}$。
2. **校验器输出的三项核心指标**：
   * **有解性验证**：是否至少存在 1 个状态满足所有玩家条件（若无解，禁止导出或发出强警告）。
   * **初始状态检查**：初始房屋状态是否已经满足全员（避免开局即胜利）。
   * **最少理论步数（Min Moves）估算**：对比初始状态 $S_{init}$ 与可行终局状态 $S_{goal}$ 的差异：
     * 墙色不同：+1 步
     * 某槽位由空变有 / 由有变空：+1 步
     * 某槽位两端均有不同物品：+1 步（直接 Swap 替换）
     * 通过最小汉明距离即可算出该关卡的**理论最少回合数下界**，帮助关卡作者合理设定 `maxRounds`（例如：最少需要 8 步才能达成，给 30 回合则难度适中；若最少就需要 22 步，则极难）。

---

### 5.4 可视化关卡编辑器交互思路

为了让非技术玩家也能轻松制作关卡，编辑器应做到“所见即所得”：
* **步骤 1（基础信息与人数）**：选择 2 人 / 3 人 / 4 人模板、设定最大回合数与交心回合。
* **步骤 2（初始房屋搭建）**：直接点击 4 个房间的墙面刷色、点击 12 个槽位放置初始家具（与正常游玩操作完全一致）。
* **步骤 3（积木式条件编辑器）**：为每位玩家通过下拉菜单拼装条件 AST（`作用域 [楼上/客厅/全屋]` + `目标 [墙色/灯/挂画/摆件]` + `约束 [至少/至多/等于/必须匹配]`），实时渲染对应的中文自然语言预览。
* **步骤 4（一键验算与导出）**：点击“验证关卡可解性”，运行本地 Solver 展示参考解与最少步数提示，通过后即可导出 `.json` 文件或复制分享链接。

---

## 六、竞品生态、风险清单与分阶段建议

### 6.1 现有数字化生态对比

目前 *Décorum* 的线上数字化生态存在明显空白：
* **Board Game Arena (BGA)**：暂无官方实现。
* **Tabletopia**：暂无官方授权实现。
* **Tabletop Simulator (TTS)**：仅存在少数社区玩家制作的脚本化 Mod，门槛高（需 Steam 付费、PC 端运行、加载重，且不适合手机随时开局）。
* **官方 Decorum Companion App**：仅用于生成线下实体桌游的附加剧本卡片，**不提供完整的联机桌面操作与状态同步功能**。

**本项目的差异化定位**：**免安装、跨端打开即玩（尤其是手机/PC 浏览器直接通过链接联机）、带自动判定（不担心算错条件）与推理日志回溯、支持玩家自创与分享关卡**的轻量 Web 联机体验。

---

### 6.2 核心风险与应对矩阵

| 风险类别 | 具体风险描述 | 缓解/应对策略 |
| :--- | :--- | :--- |
| **Web 首屏加载体积** | `wasmJs` 编译产物 + Skiko 资源可能导致首屏偏慢（尤其移动网络） | 1. 开启服务器 Brotli 压缩<br>2. 利用 CMP 1.12+ 按需动态加载 CJK 字体，不内置大体积 TTF<br>3. 增加轻量 HTML Loading 动画过渡 |
| **多端屏幕适配** | 桌面端宽屏横版 vs 手机竖屏，房屋 4 房间 + 个人底牌 + 推理笔记空间冲突 | 采用响应式自适应布局：桌面端“左房屋、右底牌与日志”；手机端“上房屋、下可折叠抽屉（切换底牌/日志/反馈）” |
| **纯线上沟通替代** | 现实中可以观察队友微表情，纯文字联机容易显得机械或误解 | 引入生动的视觉反馈（定性气泡动画 + 音效）以及针对**具体某一步动作**的回溯高亮 |
| **内置教学与关卡版权** | 直接搬运官方 30 个剧本存在潜在版权风险 | 完全自制 5–8 个循序渐进的新手引导与原创主题关卡，重点发力 UGC 关卡导入导出生态 |

---

### 6.3 建议的演进路线（仅调研建议）

若后续进入实际研发阶段，建议按以下四个里程碑稳步推进，避免过早陷入复杂细节：

1. **阶段一：核心领域引擎（`shared-core`）**
   * 完成正交房屋模型、Condition AST 与中文文案生成器、行动合法性与全员满足判定、基础单元测试验证。
2. **阶段二：Web 单机与关卡编辑器（`shared-ui` + `wasmJs`）**
   * 实现房间可视化画板与交互操作、热座模式（Pass & Play，两人同屏轮流看底牌）、以及内置可视化编辑器 + FileKit JSON 导入导出 + 本地 Solver 验算。
3. **阶段三：Ktor 权威联机系统（`game-server`）**
   * 实现房间创建/加入、WebSocket 增量同步与断线快照恢复、严格隐私投影（只发本人底牌）、定性反馈流与交心时刻状态机。
4. **阶段四：体验打磨与全端打包**
   * 补充推理笔记草稿本、音效反馈、URL Hash 一键分享导入，并按需导出 Android / Desktop 包验证真正的一套代码多端运行。
