# 《同梦》（Same Dream）可配置胜利条件、小纸条机制与悬停高亮交互规范

> **关联文档**：[ARCHITECTURE.md](./ARCHITECTURE.md) | [ART_AND_TERMINOLOGY.md](./ART_AND_TERMINOLOGY.md) | [assets/e3-pixel/README.md](./assets/e3-pixel/README.md)  
> **适用范围**：本规范定义 **《同梦》（Same Dream）** 的（1）无账号联机与社区关卡发布流程；（2）100% 可配置、支持 2 人坦白局与 **3–4 人原版私密小纸条递送** 的胜利条件体系；（3）玩家主视角的条件动态达成展示、行动预演确认与「鼠标悬停 / 触控聚焦 → 高亮相关房间/墙面/家具/空槽位」的完整溯源机制。

---

## 一、无账号联机邀请与关卡发布机制

遵循**零门槛、不要求注册账号**的原则，所有联机与创作行为仅依赖轻量本地匿名身份：

### 1.1 匿名身份与邀请链接联机
* **本地档案（`localStorage`）**：首次打开网页自动生成 `clientUuid` 与随机可爱昵称（如“奶油猫猫”“波普室友”，随时可改），无需密码或邮箱。
* **一键邀请入房**：房主创建房间后生成邀请链接 `https://host/#/join/{ROOM_CODE}`（6 位防混淆房间码）。好友点击链接 → 确认/修改昵称 → 直接落座，服务端签发本房专属 `sessionToken`（用于断线重连）。

### 1.2 创作模式与免登录「发布关卡」设计
玩家随时可以从首页进入**创作模式（Level Studio）**，设计完关卡并运行本地可解性校验后，提供三种发布/分享方式：

| 方式 | 是否依赖服务端存储 | 适用场景 | 核心设计 |
| :--- | :---: | :--- | :--- |
| **1. 发布到社区关卡广场（推荐）** | 是（Ktor 轻量 SQLite/JSON 存储） | 让所有陌生人/好友按难度浏览游玩 | 点击「发布」→ 填写关卡名、署名昵称、简介 → 服务端二次验证 `LevelSchemaV1` 合法性与可解性 → 生成 **6 位公开关卡码（如 `LV-8K2M`）** 并返回给作者一个**一次性管理密钥 `editKey`**（保存在本地 `localStorage`，用于后续下架/更新自己的关卡，全程无需注册账号！） |
| **2. 链接一键分享（免存后端）** | 否 | 微信/QQ 群发给朋友直接开黑 | 关卡 JSON 经 Deflate + Base64URL 编码进 `#/import?v=1&d=...` |
| **3. 导出/导入 `.decor.json`** | 否 | 本地备份或二次编辑 | FileKit 跨端文件下载与拖拽导入 |

* **防刷与风控**：单 IP 每小时最多发布 5 个公开关卡；公开关卡强制通过可解性校验（**无解或开局即胜利的关卡禁止公开发布**）；敏感词过滤关卡名与简介。

---

## 二、可配置胜利条件体系设计（Configuration-Driven Victory System）

整局游戏的胜利由**全局胜利配置（`VictoryConfig`）**与**每位玩家的个人条件列表（`List<ConditionSpec>`）**共同驱动。

### 2.1 全局胜利规则配置（关卡级）

```json
{
  "victoryConfig": {
    "mode": "ALL_PLAYERS_FULFILLED",
    "maxRounds": 30,
    "allowPassWhenFulfilled": true,
    "milestone": {
      "type": "FIXED_ROUNDS",
      "rounds": [15, 20, 25],
      "revealCountPerPlayer": 1
    },
    "allowedActions": ["ADD", "REMOVE", "SWAP", "PAINT", "PASS"]
  }
}
```

* `mode`：默认 `ALL_PLAYERS_FULFILLED`（所有玩家全部秘密条件同时为 `true` 立即胜利）；预留扩展位（如未来支持共享公共目标 `GLOBAL_SHARED_CONDITIONS`）。
* `milestone`（严格还原原版 2 人 vs 3–4 人机制）：
  * **2 人经典模式（坦白局）**：`type = "HEART_TO_HEART"`, `rounds = [15, 20, 25]`，触发时双方各选 1 条自己的秘密条件向对方公开。
  * **3–4 人经典模式（室友例会 + 私密小纸条递送）**：`type = "HOUSE_MEETING"`, `interval = 5`, `heartTokens = 5`：
    * **小纸条的本质（核实自原版规则书）**：每位玩家的大条件卡包含若干条条件，**每条条件在物理上同时对应 1 张可独立递出的「小纸条（Little Condition Card）」**——它们不是额外重复的规则，只要玩家本人所有条件达成，小纸条自然全部满足。
    * **定向私密递送（而非全屋广播）**：每满 5 回合召开「室友例会」时，每位玩家挑选自己的 1 张小纸条**悄悄递给指定的某 1 位队友**（仅收件人可见！）；在后续的室友例会中，你可以选择递出新纸条，或**将之前递出的纸条收回并转递给另一位室友**。
    * **3 人局兼容 4 人剧本（红色小纸条拆分机制）**：4 人关卡配置 4 个席位（席位 0–3）的条件组，并附带 `threePlayerOverflowMap`（指明当仅 3 人开局时，第 4 席位的每条小纸条分别分发给 0/1/2 中的哪位玩家）。3 人开局时，被分到的额外小纸条直接并入对应玩家的个人秘密胜利条件中，一套 4 人关卡天然同时支持 3 人与 4 人游玩！
* `allowedActions`：默认全开；创作者可关闭 `ADD` 来复刻扩充版“只能挪动/替换现有物品”的高难变体！
* **防误触交互**：所有动作（添置/撤走/更换/刷墙）点击后均先在本地画板进入**半透明实时预演态**（同时实时预览对自己已知心愿的影响），点击「确认提交」后才发送至 Ktor 服务端（不设联机悔棋）。

---

### 2.2 基础可配置选择器（正交构建块）

所有条件原子都复用以下 3 个极简可配置选择器，既对应数据库枚举，也直接映射为创作模式里的下拉积木：

1. **房间作用域（`RoomScope`）**：
   * `HOUSE`（全屋 4 间）
   * `UPSTAIRS`（二楼：卧室 + 浴室）
   * `DOWNSTAIRS`（一楼：客厅 + 厨房）
   * `LEFT_SIDE`（左侧两间：卧室 + 客厅） / `RIGHT_SIDE`（右侧两间：浴室 + 厨房）
   * `SINGLE_ROOM(roomId)`（指定某 1 间：卧室 / 浴室 / 客厅 / 厨房）
   * `ROOM_SET(rooms)`（自定义勾选的任意 2–3 间）
2. **物品过滤器（`ItemFilter`）**（三个维度均可留空 `null` 表示“任意”）：
   * `type`: `LAMP`（灯饰） | `WALL_HANGING`（壁画） | `CURIO`（摆件） | `null`（任意槽位）
   * `style`: `MODERN`（极简） | `ANTIQUE`（古典） | `RETRO`（波普） | `UNUSUAL`（奇趣） | `null`（任意风格）
   * `color`: `RED`（红） | `BLUE`（蓝） | `YELLOW`（黄） | `GREEN`（绿） | `null`（任意颜色）
3. **比较运算符（`CompareOp`）**：`EQ`（恰好等于）、`GTE`（至少）、`LTE`（至多）、`GT`（多于）、`LT`（少于）、`NEQ`（不等于）。

---

### 2.3 10 大标准可配置条件模板（原子库）

为了避免玩家在创作模式中面对复杂难懂的嵌套编程语法，同时完整覆盖《同房异梦》的深度推理乐趣，系统抽象出 **10 种扁平、正交、100% 表单可配置的条件模板**（`ConditionSpec` 密封类）。每一条都同时具备：**确定性求值逻辑 + 自动中文文案生成 + 精确高亮溯源规则**。

| 编号 | 条件类型 (`type`) | 关键配置参数 | 自动生成中文文案示例 | 悬停高亮溯源逻辑（详见第四章） |
| :--- | :--- | :--- | :--- | :--- |
| **T1** | `WALL_COLOR_RULE` | `scope`, `quantifier (ALL / AT_LEAST / NONE)`, `colors: Set<ItemColor>`, `count?` | “客厅的墙面必须是【蓝】色”；“全屋不能有【红】色墙面”；“二楼至少有 1 间是【黄】或【绿】色墙” | 高亮 `scope` 房间墙面边框：达标墙面=**正向绿光**，违背墙面=**冲突红光** |
| **T2** | `ITEM_COUNT` | `scope`, `filter`, `op`, `target` | “全屋至少有 2 件【奇趣】风格的物品”；“厨房不能有任何【红】色物品”；“二楼恰好有 1 盏【极简】灯饰” | 框出 `scope` 房间；匹配物品标**正向绿光**（若 `op` 为禁止 `EQ 0` 或超上限，则超出/违规物品标**冲突红光**）；若数量不足，高亮相关**空槽位虚线提示** |
| **T3** | `PER_ROOM_ITEM_COUNT` | `scope`, `filter`, `op`, `target` | “二楼每间房都必须至少有 1 盏灯饰”；“每间房最多放 2 件物品”；“每间房都不能有【波普】摆件” | 逐房检查：达标房间标淡绿底框 + 贡献物品绿光；未达标房间标红框 + 违背物品红光或缺失空槽位闪烁 |
| **T4** | `EMPTY_SLOT_RULE` | `scope`, `slotType?`, `op`, `target` | “厨房的【摆件】槽位必须留空”；“全屋至少保留 3 个空槽位” | 高亮所有空槽位为**正向绿光**；若某必须留空的槽位放了物品，该物品标**冲突红光** |
| **T5** | `MATCH_WALL_COLOR` | `scope`, `filter`, `mustMatch (true/false)` | “所有【壁画】的颜色必须与其所在房间的墙色一致”；“卧室里所有物品的颜色都不能与墙色相同” | 同时高亮目标物品及其所在房间墙面：配对成功=**双绿连线/同色绿光**，冲突=**双红告警** |
| **T6** | `ROOM_COEXISTENCE` | `scope`, `conditionA (wallColor / filter)`, `conditionB (filter)`, `mode (FORBID_TOGETHER / REQUIRE_B_IF_A)` | “有【蓝】墙的房间不能放任何【红】色物品”；“只要房间里有【奇趣】摆件，就必须同时有【极简】灯饰” | 仅当房间触发 `conditionA` 时激活溯源：满足 B 标**正向绿光**，违背 B 标**冲突红光**（或缺 B 时高亮对应空槽位） |
| **T7** | `ATTRIBUTE_UNIQUENESS` | `scope`, `target (WALL_COLOR / ITEM_COLOR / ITEM_STYLE)`, `filter?`, `mode (ALL_DISTINCT / ALL_SAME)` | “全屋 4 间房的墙色必须各不相同”；“全屋所有【灯饰】的风格必须互不相同”；“二楼所有物品的颜色必须完全一致” | 全部不重复/一致时全体标**正向绿光**；若出现重复项（如两盏都是极简灯），将**所有互相冲突的重复项**标**冲突红光** |
| **T8** | `ATTRIBUTE_COVERAGE` | `scope`, `target (WALL_COLOR / ITEM_COLOR / ITEM_STYLE)`, `requiredValues: Set<Enum>`, `filter?` | “全屋必须集齐全部 4 种颜色的物品（各至少 1 件）”；“楼下必须同时包含【古典】和【奇趣】风格” | 已集齐的对应代表物品标**正向绿光**；文案末尾动态列出尚未集齐的缺失徽章（如 `缺：绿`） |
| **T9** | `SCOPE_COUNT_COMPARE` | `leftScope`, `rightScope`, `filter`, `op (GT / GTE / EQ)` | “二楼的【摆件】总数必须 ≥ 一楼”；“左侧两间的物品总数必须等于右侧两间” | 左作用域房间与匹配物品标**主色光（蓝/金）**，右作用域标**对比色光（紫/青）**，实时显示两侧数值如 `2 vs 1` |
| **T10** | `ADJACENT_ROOMS_RULE` | `relation (WALL_COLOR_DIFF / WALL_COLOR_SAME / ITEM_COUNT_DIFF)` | “所有相邻房间的墙色不能相同”（水平+垂直相邻共 4 对边） | 违背相邻规则的**两间相邻房间及其中间分隔木梁**亮起**冲突红光**；全部合规时 4 间房整体淡绿微光 |

> **为什么是这 10 个模板？**
> 1. **表达力完备**：已覆盖《同房异梦》官方 30 个剧本及玩家脑洞中绝大多数推理逻辑（位置、数量、配色、风格、唯一性、覆盖度、条件蕴含、楼层博弈、空间邻接）。
> 2. **零语法门槛**：创作者在 UI 里不需要写任何代码，只需选模板 + 点选几个可视化标签（如点击“二楼”+“灯饰”+“奇趣”+“≥ 1”）即可生成合法 JSON。
> 3. **求解器友好**：10 种固定结构让 `LevelSolvabilityChecker` 能做精准的静态冲突检测（例如秒查 T1“客厅必须红墙”与 T1“全屋不能有红墙”的死局冲突）。

---

## 三、求值溯源引擎与玩家主视角动态反馈

### 3.1 统一求值输出契约（`ConditionEvalTrace`）

客户端与服务端共享的 `ConditionEvaluator.evaluateWithTrace(house, prevHouse?, spec)` 每次状态刷新均产出结构化溯源结果：

```kotlin
@Serializable
data class ConditionEvalTrace(
    val conditionId: String,
    val ownerPlayerId: String,
    val visibility: ConditionVisibility,   // MY_SECRET | PUBLIC_REVEALED
    val isSatisfied: Boolean,
    val formattedTextZh: String,           // 自动生成的中文描述
    val progressBadge: String?,            // 如 "2/2 ✓"、"1/3"、"违规 1"、"二楼 2 vs 一楼 1"
    val delta: ConditionDelta,             // NEWLY_SATISFIED | NEWLY_BROKEN | STAYED_SATISFIED | STAYED_UNSATISFIED
    val highlight: ConditionHighlightSet,  // 悬停/聚焦时直接驱动 5 层房屋画板的高亮指令！
)
```

### 3.2 玩家主视角的动态达成展示

在 `GamePlayScreen` 的「心愿卡面板」中，玩家实时看到**自己已知的两组条件**（绝不包含队友未公开的秘密条件）：

1. **我的秘密心愿（顶部常驻，展示总进度如 `已达成 3/4`）**：
   * **单条实时状态**：每条条件左侧带像素圆点徽章——已达成显示**抹茶绿打勾 `✓`** + 柔和浅绿底卡；未达成显示**琥珀/珊瑚红进度胶囊**（如 `1/2` 或 `缺蓝墙`）。
   * **改动瞬间动态反馈（`ConditionDelta` 驱动）**：
     * 队友或自己执行一步动作后，若某条条件从「未达成 → 已达成」（`NEWLY_SATISFIED`），该条件卡闪烁柔光微弹跳 + 轻快像素叮咚音效，并短暂浮现 `+1 达成` 小标签。
     * 若从「已达成 → 被破坏」（`NEWLY_BROKEN`），该条件卡轻微左右抖动 + 珊瑚红提示 `被破坏`，**立刻帮玩家判断这回合应该给队友点「心动」还是「皱眉」**！
   * **全部达成态（`isFulfilled == true`）**：整个心愿卡面板顶部亮起金色像素星辉横幅「✨ 你的全部心愿已满足！轮到你时可选择【静观】」。
2. **队友已公开 / 悄悄递来的小纸条（下方折叠/分栏区）**：
   * 2 人局展示「坦白局」中对方公开的条件；3–4 人局展示「室友例会」中**其他室友私密递给你本人的小纸条**（带发件人头像标签，若后续例会被对方收回则平滑移除并留痕提示）。
   * 客户端同样调用 `ConditionEvaluator.evaluateWithTrace` 对你手上所有可见的队友小纸条进行实时判定与**鼠标悬停聚光灯高亮**，让你清晰掌握“自己和已托付纸条的队友”的双重诉求！

---

## 四、悬停 / 聚焦高亮交互与 E3 画板视觉规范

当玩家把**鼠标悬停在任意一条已知条件卡上**（桌面端 `onHover`），或在**手机端轻点该条件卡切换锁定**时，右侧条件卡将 `activeHighlight: ConditionHighlightSet` 推送给左侧 **5 层 E3 像素房屋画板**的 Layer 5（交互高亮浮层）。

### 4.1 高亮目标数据结构（`ConditionHighlightSet`）

```kotlin
@Serializable
data class ConditionHighlightSet(
    val spotlightRooms: Set<RoomId>,                  // 参与判定的作用域房间（其余房间轻度压暗聚焦）
    val wallHighlights: Map<RoomId, HighlightKind>,   // 需要高亮墙面的房间及语义色
    val slotHighlights: List<SlotHighlight>,          // 需要高亮的具体家具或空槽位
    val linkEdges: List<RoomEdgeHighlight>,           // 仅 T10 相邻规则使用：高亮两房间之间的木梁边
)

@Serializable
data class SlotHighlight(
    val room: RoomId,
    val slot: ItemType,
    val kind: HighlightKind,                          // POSITIVE | CONFLICT | ACTIONABLE_EMPTY | COMPARE_A | COMPARE_B
    val badgeSymbol: String? = null,                  // 可选极简像素角标: "✓" | "!" | "?" | "+"
)
```

### 4.2 五种视觉高亮语义与 E3 像素风配色规范

为了与 **E3 奶油粉彩像素风**和谐融合、同时确保在红/蓝/黄/绿 4 色墙面上都醒目清晰，所有高亮框均采用**双层像素描边（内层纯白 2dp + 外层语义色 3dp）**：

| 高亮类型 | 触发场景举例 | 在 E3 房屋画板上的呈现效果 | 配色规范 |
| :--- | :--- | :--- | :--- |
| **聚光灯压暗遮罩** | 非 `spotlightRooms` 的无关房间 | 叠一层半透明暖灰奶油暗罩（`#2B241E` 透明度 `35%`），瞬间把视线聚焦到目标房间 | `rgba(43,36,30,0.35)` |
| **`POSITIVE`（正向贡献）** | 满足条件的家具、墙面或空槽位 | 柔和呼吸脉动的圆角像素实线框 + 右上角迷你绿底白勾 `✓` | 抹茶绿 `#4CB37A` + 柔光外晕 |
| **`CONFLICT`（冲突/违规）** | 违背禁止条件、颜色不匹配、重复风格的家具或墙面 | 高对比虚线像素框 + 轻微脉冲放大 + 右上角珊瑚红感叹号 `!` | 警示红 `#E3524F` + 白内边 |
| **`ACTIONABLE_EMPTY`（待填补空位）** | 条件要求放某类物品但目前数量不足时的相关空槽位 | 在对应空槽位显示清晰闪烁虚线圆角框 + 居中 `+` 图标，暗示“往这里放” | 暖金黄 `#F0B429` + 40% 奶白底 |
| **`COMPARE_A / B`（对比分组）** | T9 楼层/区域数量对比（如楼上 vs 楼下） | 两组作用域分别使用蓝/紫双色外框，并在对应区域角落浮现当前计数胶囊（如 `楼上: 2` / `楼下: 1`） | 组A `#4E86D6` / 组B `#9B6BD6` |

### 4.3 典型交互场景推演

* **场景 1：悬停「全屋至少有 2 件【奇趣】物品」（当前卧室有奇趣红猫灯，其它房没有，显示 `1/2`）**
  * 全屋 4 间房都在聚光灯内；
  * 卧室床头柜上的红猫灯亮起 **`POSITIVE` 绿框 + `✓`**；
  * 其余空置槽位以极柔和的 **`ACTIONABLE_EMPTY` 淡金虚线框**提示可添置位置。
* **场景 2：悬停「二楼不能有【红】色物品」（当前卧室放着奇趣红猫灯，显示 `违规 1`）**
  * 一楼两间房（客厅、厨房）压暗聚光灯；二楼两间房（卧室、浴室）外围出现亮框；
  * 卧室里的红猫灯立刻亮起 **`CONFLICT` 珊瑚红虚线框 + `!`**，玩家 0.1 秒锁定罪魁祸首！
* **场景 3：悬停「所有【壁画】的颜色必须与所在房间墙色一致」（当前浴室蓝墙配蓝壁画，卧室红墙配黄壁画）**
  * 浴室壁画 + 浴室墙面内缘同时亮 **`POSITIVE` 绿框**；
  * 卧室壁画 + 卧室墙面内缘同时亮 **`CONFLICT` 红框 + `!`**；
  * 没有放壁画的房间不报错（若未放置则默认不违背蕴含条件）。
* **场景 4：移动端触控适配**
  * 无鼠标悬停，改为**点击条件卡**进入“聚焦锁定态”（条件卡边缘高亮 + 房屋实时亮起对应高亮层），此时玩家甚至可以直接点击房屋里闪烁的 `ACTIONABLE_EMPTY` 空槽位或 `CONFLICT` 冲突家具执行操作；再次点击条件卡或点击空白处解除聚焦。

---

## 五、完整可配置关卡 JSON 示例（可直接用于创作与联机加载）

下面是一个符合 `LevelSchemaV1`、展示多种条件模板组合的 2 人原创标准关卡示例：

```json
{
  "schemaVersion": 1,
  "meta": {
    "levelId": "preset_cozy_cats_01",
    "title": "极简洁癖与猫星收藏家",
    "author": "官方原创教学",
    "description": "一位只爱清爽留白与冷色调，另一位则是走到哪都要藏一只猫耳摆件的暖色狂魔。",
    "playerCount": 2,
    "difficulty": 2,
    "tags": ["入门推荐", "风格冲突"]
  },
  "victoryConfig": {
    "mode": "ALL_PLAYERS_FULFILLED",
    "maxRounds": 30,
    "allowPassWhenFulfilled": true,
    "milestone": {
      "type": "FIXED_ROUNDS",
      "rounds": [15, 20, 25],
      "revealCountPerPlayer": 1
    },
    "allowedActions": ["ADD", "REMOVE", "SWAP", "PAINT", "PASS"]
  },
  "initialHouse": {
    "BEDROOM":     { "wall": "RED",    "lamp": { "type": "LAMP", "style": "UNUSUAL", "color": "RED" }, "wallHanging": null, "curio": null },
    "BATHROOM":    { "wall": "BLUE",   "lamp": null, "wallHanging": { "type": "WALL_HANGING", "style": "ANTIQUE", "color": "BLUE" }, "curio": null },
    "LIVING_ROOM": { "wall": "YELLOW", "lamp": null, "wallHanging": null, "curio": { "type": "CURIO", "style": "RETRO", "color": "YELLOW" } },
    "KITCHEN":     { "wall": "GREEN",  "lamp": null, "wallHanging": null, "curio": null }
  },
  "players": [
    {
      "seatIndex": 0,
      "roleName": "极简室友",
      "conditions": [
        {
          "id": "p0_c1",
          "type": "WALL_COLOR_RULE",
          "scope": { "kind": "UPSTAIRS" },
          "quantifier": "ALL",
          "colors": ["BLUE", "GREEN"]
        },
        {
          "id": "p0_c2",
          "type": "ITEM_COUNT",
          "scope": { "kind": "HOUSE" },
          "filter": { "style": "MODERN" },
          "op": "GTE",
          "target": 2
        },
        {
          "id": "p0_c3",
          "type": "PER_ROOM_ITEM_COUNT",
          "scope": { "kind": "HOUSE" },
          "filter": {},
          "op": "LTE",
          "target": 2
        }
      ]
    },
    {
      "seatIndex": 1,
      "roleName": "猫星室友",
      "conditions": [
        {
          "id": "p1_c1",
          "type": "ITEM_COUNT",
          "scope": { "kind": "HOUSE" },
          "filter": { "style": "UNUSUAL" },
          "op": "GTE",
          "target": 3
        },
        {
          "id": "p1_c2",
          "type": "MATCH_WALL_COLOR",
          "scope": { "kind": "HOUSE" },
          "filter": { "type": "WALL_HANGING" },
          "mustMatch": true
        },
        {
          "id": "p1_c3",
          "type": "ATTRIBUTE_UNIQUENESS",
          "scope": { "kind": "HOUSE" },
          "target": "WALL_COLOR",
          "mode": "ALL_DISTINCT"
        }
      ]
    }
  ]
}
```
