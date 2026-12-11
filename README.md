# 同梦 · Same Dream

> 奶油粉彩像素风 · 跨端在线协作装修推理游戏（无需注册，开箱即玩）

[![Online Demo](https://img.shields.io/badge/Online%20Demo-samedream.app-E06D53?style=for-the-badge)](https://samedream.app)
[![License: CC BY-SA 4.0](https://img.shields.io/badge/License-CC%20BY--SA%204.0-4D9E7E?style=for-the-badge)](./LICENSE)
[![Kotlin Multiplatform](https://img.shields.io/badge/Kotlin-Multiplatform%20WasmJS-7F52FF?style=for-the-badge)](https://kotlinlang.org/docs/multiplatform.html)

**立即在线试玩 Demo**：👉 **[https://samedream.app](https://samedream.app)**

![同梦像素小屋装配预览](./assets/e3-pixel/preview_assembly_demo.png)

---

## 游戏简介

**《同梦》（Same Dream）** 是一款支持 2–4 人实时在线联机（以及单人 AI 助教互动教学）的协作装修推理游戏。每位室友都会拿到若干条**只有自己能看见的秘密装修心愿**——例如偏爱的墙色、某类家具的数量、左右楼层对比、同色搭配，甚至礼物、搬家打包车或小萌娃的照看要求。

大家轮流粉刷墙面或添置/更换/撤走家具，每次行动后，其他室友只能通过**「心动 / 皱眉 / 无感」**表达感受。你们需要在有限回合内默契推理彼此的心意，最终让整栋小屋同时满足所有人的心愿！

---

## 核心特性

### 1. 零门槛上手与实时联机
- **单人新手互动教程**：内置 AI 助教「奶油助教」，无需等待好友，2 分钟亲手体验秘密心愿、悬停高亮、预览提交、行动评价与心愿分享。
- **免注册在线联机**：输入昵称一键建房，通过 6 位房间码或邀请链接即可拉好友入座；支持 **2 人心愿分享** 与 **3–4 人室友例会**（私密小纸条递送与收回）。
- **画板双通道即时反馈**：
  - 等待队友思考/评价时可发送**浮动表情弹幕气泡**，实时飘过所有室友的画板上方；
  - 每次行动后的**心动 / 皱眉 / 无感**评价以醒目的弹簧卡片在画板下方展示，清晰呈现队友反馈。

### 2. 原版 12 件非正交家具图鉴 & 宽屏 PC 桌游拖拽板
严格还原实体桌游的 **3 类 × 4 风格 = 12 件固定配色拉丁方阵**（每行四色齐全、每列三色各异），本身即是重要的共同推理线索：

| 家具类别 | 极简（现代） | 古典（古董） | 波普（复古） | 奇趣（定制） |
| :--- | :---: | :---: | :---: | :---: |
| **壁画（壁挂）** | 红（◆ 菱形） | 绿（▲ 三角） | 蓝（● 圆形） | 黄（✦ 四角星） |
| **摆件（古玩）** | 绿（▲ 三角） | 蓝（● 圆形） | 黄（✦ 四角星） | 红（◆ 菱形） |
| **灯饰（灯具）** | 蓝（● 圆形） | 黄（✦ 四角星） | 红（◆ 菱形） | 绿（▲ 三角） |

- **宽屏 PC（`≥ 1120dp`）三栏桌游布局**：左侧常驻深木色「桌游家具板」，轮到自己行动时可直接**按住任意家具拖拽到房间松手预览**。
- **单行 4 选 1 快捷操作**：中屏与移动端点击槽位直接呈现该位置 4 种固定配色家具，点选即预览。
- **色盲友好几何符号系统**：红（◆）、蓝（●）、黄（✦）、绿（▲）全界面配套矢量几何符号，无需依赖色彩辨识即可轻松游玩。

### 3. 随机关卡（自选规则 · 100% 合法有解）
- 房主创建联机房间前可切换至「**随机关卡 · 自选规则**」分页，自由组合开启：
  - **基础规则**：墙面颜色、家具数量、留白空位
  - **进阶推理**：同色/撞色、共存/排斥、全齐/不重复、相邻房间、区域/数量对比
  - **特色玩法**：难舍的礼物（不可撤走仅可挪动）、搬家打包车（车内/车顶打包，可选禁止新购纯打包模式）、萌娃当家（可带娃换房，可选定期顺时针串门）
- 采用「先构合法终局 → 扰动初态校验可达性 → 反向合成不冲突心愿」算法，确保生成的每一局**100% 合法、必定有解且开局未达成**，且绝不剧透秘密心愿。

### 4. 可视化关卡工坊 & 社区广场
- **所见即所得像素编辑器**：直接点击画板刷墙、摆家具、设礼物与萌娃初始房，支持撤销/重做与本地草稿自动保存。
- **14 种可视化心愿积木 + 反向出题推荐**：只需摆出理想终局，即可一键推荐满足终局且开局未达成的心愿条件；物品筛选器实时提示 12 件图鉴匹配件数与 0 匹配告警。
- **自动验关与分享发布**：内置可解性检查与参考通关方案预览，支持一键生成分享链接或免登录发布至社区广场（`LV-XXXX`）。

### 5. AI Agent 专属联机接入 & 可安装 Agent Skill（邀请任意 AI 一起玩）
- **AI 联机接入页**：👉 **[https://samedream.app/agent](https://samedream.app/agent)**（纯 Markdown 版：[https://samedream.app/agent/skill.md](https://samedream.app/agent/skill.md)）
- 房主建房后在等待界面点击「**邀请 AI 加入**」，即可复制专属邀请链接 `https://samedream.app/agent/join/{ROOM_CODE}` 发给任意支持联网或 HTTP 工具的 AI Agent（支持 HTML、纯 Markdown `?format=md` 与 JSON `?format=json` 内容协商）。
- 页面自动附带完整游戏规则、12 件非正交图鉴表、房间实时状态与全套 HTTP/JSON 接口（`/api/agent/rooms/{code}/join|state|action|feedback|milestone|emote`），支持 `sinceVersion` + `wait` 实时长轮询唤醒，并与人类玩家的 WebSocket 画板完全实时同步。

#### 一键安装可复用 Agent Skill（推荐 · 含零依赖 Python 长轮询脚本）
本仓库内置标准 Agent Skill **[`skills/samedream-player`](./skills/samedream-player/SKILL.md)**，包含完整玩法推理手册与纯 Python 3 标准库 CLI（[`scripts/samedream_agent.py`](./skills/samedream-player/scripts/samedream_agent.py)），支持自动解析邀请链接、会话持久保存、断线重试实时长轮询（`wait` / `--wait`）以及 12 件图鉴本地自动配色校验：

```bash
# 通过开源 Agent Skills CLI 一键安装（支持 Claude Code / Antigravity / Cursor / Codex 等）
npx skills add BryanSer/SameDream@samedream-player

# 或安装整个仓库内的 Skill
npx skills add BryanSer/SameDream
```

安装后，直接把房间邀请链接发给你的 Agent 即可开玩；Agent 内部会使用内置脚本完成全流程：

```bash
# 1. 解析邀请链接并加入房间（自动保存 sessionToken）
python3 skills/samedream-player/scripts/samedream_agent.py join "https://samedream.app/agent/join/{ROOM_CODE}" --nickname "AI室友" --wait

# 2. 轮到行动时：刷墙 / 放家具（自动按 12 件图鉴补全颜色）并链式长轮询等待下一轮
python3 skills/samedream-player/scripts/samedream_agent.py paint --room {ROOM_CODE} --target-room LIVING_ROOM --color BLUE --wait
python3 skills/samedream-player/scripts/samedream_agent.py add   --room {ROOM_CODE} --target-room BATHROOM --slot LAMP --style UNUSUAL --wait

# 3. 轮到评价或发弹幕时
python3 skills/samedream-player/scripts/samedream_agent.py feedback --room {ROOM_CODE} --reaction LOVE --wait
python3 skills/samedream-player/scripts/samedream_agent.py emote    --room {ROOM_CODE} --emote CELEBRATE
```

---

## 技术架构与模块结构

项目基于 **Kotlin Multiplatform** 实现前后端与多端规则引擎共享（100% 单一规则真源）：

```text
.
├── shared-core/          # KMP 核心规则引擎、12件家具图鉴、14种心愿求值与高亮追踪、
│                         # 随机关卡生成器、AI 教学室友、可解性校验与 JS Bridge
├── shared-protocol/      # KMP 联机通信协议 DTO（REST + WebSocket）
├── composeApp/           # Compose Multiplatform Web (wasmJs) 客户端（大厅、对局、教学、工坊）
├── server/               # Ktor 3 JVM 自托管权威联机服务端（Netty + WebSocket + SQLite）
├── deploy/
│   └── cloudflare-web/   # Cloudflare Workers + SQLite Durable Objects 边缘部署层
├── skills/
│   └── samedream-player/ # 可安装 AI Agent Skill（SKILL.md + 零依赖 Python 长轮询 CLI）
├── assets/e3-pixel/      # E3 奶油粉彩像素风美术切片资源
├── art-concepts/         # 视觉风格探索概念图
├── local.properties.example  # 本地专用配置模板（代理、端口、域名等）
└── docs (*.md)           # 调研、架构、交互规格与美术设计文档
```

更多设计细节可查阅：
- [系统架构设计](./ARCHITECTURE.md)
- [胜利条件与交互规格](./CONDITION_AND_INTERACTION_SPEC.md)
- [术语重构与美术风格](./ART_AND_TERMINOLOGY.md)
- [像素美术切片说明](./assets/e3-pixel/README.md)
- [玩法调研笔记](./RESEARCH.md)

---

## 本地开发与构建

### 环境要求
- **JDK 17+**
- **Node.js 20+**（仅 Cloudflare Workers 边缘部署需要）

### 1. 初始化本地配置（不会提交至 Git）

所有本机专用参数（Gradle 代理、本地服务端口、CORS 白名单、自定义部署域名等）统一通过 git-ignored 的 `local.properties` 注入 Gradle 与部署脚本：

```bash
cp local.properties.example local.properties
# 按需编辑 local.properties（例如配置本机代理或部署域名）
```

### 2. 运行测试与本地启动

```bash
# 运行核心规则引擎、随机关卡压力测试与 Ktor 服务端集成测试
./gradlew :shared-core:jvmTest :server:test

# 本地启动 Ktor 权威联机服务端（默认端口 8080，读取 local.properties 配置）
./gradlew :server:run

# 本地启动 Compose WasmJS 开发服务器
./gradlew :composeApp:wasmJsBrowserDevelopmentRun
```

### 3. 生产构建与 Cloudflare 部署

```bash
# 一键编译 shared-core JS 引擎与 Compose WasmJS 前端并同步至 deploy/cloudflare-web
./gradlew :syncCloudflareAssets

# 进入 Cloudflare 部署目录构建并发布（域名与 workerName 自动读取 local.properties 或环境变量）
cd deploy/cloudflare-web
npm install
npx wrangler deploy   # 或使用 Cloudflare CLI (cf deploy)
```

---

## 玩法来源与致敬

本项目的核心游戏玩法、12 件非正交家具体系与合作推理机制源自实体桌游 **《同房异梦》（Décorum）**（设计师：Charlie Mackin、Harry Mackin、Drew Tenenbaum；出版商：Floodgate Games，2022）。

本项目为非商业开源致敬重制作品，与原版出版商及设计师无官方关联。如果你喜欢这种独特的合作推理体验，非常欢迎购买并支持原版实体桌游。

---

## 开源协议

本项目采用 **[Creative Commons Attribution-ShareAlike 4.0 International (CC BY-SA 4.0)](./LICENSE)**（知识共享 署名-相同方式共享 4.0 国际许可协议）开源。

详情请参见根目录 [LICENSE](./LICENSE) 或访问：https://creativecommons.org/licenses/by-sa/4.0/deed.zh-hans
