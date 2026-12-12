package app.samedream.server.agent

import app.samedream.core.engine.ProjectedPlayerView
import app.samedream.core.engine.ServerMatchState
import app.samedream.core.level.LevelCodec
import app.samedream.core.model.*
import app.samedream.protocol.CreateRoomRequest
import app.samedream.protocol.JoinRoomRequest
import app.samedream.server.room.RoomManager
import io.ktor.http.*
import io.ktor.server.application.*
import io.ktor.server.plugins.*
import io.ktor.server.request.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import kotlinx.serialization.json.*

private fun ApplicationCall.publicOrigin(): String {
    val scheme = request.origin.scheme
    val host = request.origin.serverHost
    val port = request.origin.serverPort
    val defaultPort = (scheme == "http" && port == 80) || (scheme == "https" && port == 443)
    return if (defaultPort) "$scheme://$host" else "$scheme://$host:$port"
}

private fun ApplicationCall.extractToken(bodyObj: JsonObject? = null): String {
    request.queryParameters["token"]?.takeIf { it.isNotBlank() }?.let { return it.trim() }
    val auth = request.headers[HttpHeaders.Authorization]
    if (auth != null && auth.startsWith("Bearer ", ignoreCase = true)) {
        return auth.removePrefix("Bearer ").removePrefix("bearer ").trim()
    }
    return bodyObj?.get("token")?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
}

private fun buildCatalogJson(origin: String): JsonObject = buildJsonObject {
    put("game", "Same Dream (同梦)")
    put("inspiredBy", "Décorum (同房异梦)")
    put("origin", origin)
    putJsonArray("furnitureCatalog12") {
        for (item in FurnitureCatalog.all12) {
            addJsonObject {
                put("type", item.type.name)
                put("typeZh", item.type.zhLabel)
                put("style", item.style.name)
                put("styleZh", item.style.zhLabel)
                put("color", item.color.name)
                put("colorZh", item.color.zhLabel)
            }
        }
    }
    putJsonArray("reactions") { ReactionType.entries.forEach { add(it.name) } }
    putJsonArray("quickEmotes") { QuickEmote.entries.forEach { add(it.name) } }
    putJsonObject("endpoints") {
        put("guideHtml", "$origin/agent")
        put("guideMarkdown", "$origin/agent/skill.md")
        put("roomInvitePage", "$origin/agent/join/{ROOM_CODE}")
        put("catalog", "$origin/api/agent/catalog")
        put("createRoom", "POST $origin/api/agent/rooms")
        put("joinRoom", "POST $origin/api/agent/rooms/{ROOM_CODE}/join")
        put("getState", "GET $origin/api/agent/rooms/{ROOM_CODE}/state?token={TOKEN}&sinceVersion={V}&wait={SEC}")
        put("submitAction", "POST $origin/api/agent/rooms/{ROOM_CODE}/action")
        put("submitFeedback", "POST $origin/api/agent/rooms/{ROOM_CODE}/feedback")
        put("submitMilestone", "POST $origin/api/agent/rooms/{ROOM_CODE}/milestone")
        put("sendEmote", "POST $origin/api/agent/rooms/{ROOM_CODE}/emote")
    }
}

private fun buildAgentStateJson(playerId: String, view: ProjectedPlayerView): JsonObject {
    val me = view.players.firstOrNull { it.playerId == playerId }
    val active = view.players.firstOrNull { it.seatIndex == view.activeSeatIndex }
    val isHost = view.hostPlayerId == playerId
    val isMyTurn = view.phase == GamePhase.PLAYING_ACTION && active?.playerId == playerId
    val canGiveFeedback = view.phase == GamePhase.AWAITING_FEEDBACK &&
        active?.playerId != playerId &&
        me?.hasSubmittedFeedback == false
    val canShareMilestone = view.phase == GamePhase.MILESTONE_SHARE && me?.hasSubmittedMilestone == false
    val enoughPlayers = view.players.size in view.levelMeta.minPlayers..view.levelMeta.maxPlayers

    val nextRequiredAction = when {
        view.phase == GamePhase.LOBBY && isHost && enoughPlayers -> "START_GAME"
        view.phase == GamePhase.LOBBY -> "WAIT_IN_LOBBY"
        view.phase == GamePhase.VICTORY -> "GAME_OVER_VICTORY"
        view.phase == GamePhase.DEFEAT -> "GAME_OVER_DEFEAT"
        isMyTurn -> "SUBMIT_ACTION"
        canGiveFeedback -> "SUBMIT_FEEDBACK"
        view.phase == GamePhase.AWAITING_FEEDBACK -> "WAIT_FOR_FEEDBACK"
        canShareMilestone -> "SUBMIT_MILESTONE_SHARE"
        view.phase == GamePhase.MILESTONE_SHARE -> "WAIT_FOR_MILESTONE"
        else -> "WAIT_FOR_OTHER_TURN"
    }

    return buildJsonObject {
        put("ok", true)
        put("roomCode", view.roomCode)
        put("version", view.version)
        put("phase", view.phase.name)
        put("round", view.round)
        put("maxRounds", view.victoryConfig.maxRounds)
        put("remainingHeartTokens", view.remainingHeartTokens)
        put("nextRequiredAction", nextRequiredAction)
        putJsonObject("you") {
            put("playerId", playerId)
            put("nickname", me?.nickname ?: "")
            put("seatIndex", me?.seatIndex ?: 0)
            put("isHost", isHost)
            put("isFulfilled", me?.isFulfilled == true)
            put("isMyTurn", isMyTurn)
            put("canGiveFeedback", canGiveFeedback)
            put("canShareMilestone", canShareMilestone)
        }
        put("levelMeta", LevelCodec.json.encodeToJsonElement(view.levelMeta))
        put("rules", LevelCodec.json.encodeToJsonElement(view.victoryConfig))
        putJsonArray("players") {
            for (p in view.players) {
                addJsonObject {
                    put("playerId", p.playerId)
                    put("nickname", p.nickname)
                    put("seatIndex", p.seatIndex)
                    put("isHost", p.playerId == view.hostPlayerId)
                    put("isActiveTurn", p.seatIndex == view.activeSeatIndex && view.phase != GamePhase.LOBBY)
                    put("isConnected", p.isConnected)
                    put("isFulfilled", p.isFulfilled)
                    put("hasSubmittedFeedback", p.hasSubmittedFeedback)
                    put("hasSubmittedMilestone", p.hasSubmittedMilestone)
                }
            }
        }
        putJsonObject("house") {
            putJsonObject("rooms") {
                for (r in RoomId.entries) {
                    val rm = view.house[r]
                    putJsonObject(r.name) {
                        put("wallColor", rm.wallColor.name)
                        put("WALL_HANGING", rm.wallHanging?.let { LevelCodec.json.encodeToJsonElement(it) } ?: JsonNull)
                        put("CURIO", rm.curio?.let { LevelCodec.json.encodeToJsonElement(it) } ?: JsonNull)
                        put("LAMP", rm.lamp?.let { LevelCodec.json.encodeToJsonElement(it) } ?: JsonNull)
                    }
                }
            }
            put("carCabin", LevelCodec.json.encodeToJsonElement(view.house.carCabin))
            put("carRoof", LevelCodec.json.encodeToJsonElement(view.house.carRoof))
            put("childRoom", view.house.childRoom?.name?.let { JsonPrimitive(it) } ?: JsonNull)
        }
        putJsonArray("mySecretConditions") {
            for (c in view.myConditions) {
                addJsonObject {
                    put("conditionId", c.conditionId)
                    put("text", c.formattedTextZh)
                    put("isSatisfied", c.isSatisfied)
                    put("progress", c.progressBadge)
                    put("delta", c.delta.name)
                }
            }
        }
        putJsonArray("knownTeammateConditions") {
            for (c in view.knownTeammateConditions) {
                addJsonObject {
                    put("conditionId", c.conditionId)
                    put("ownerPlayerId", c.ownerPlayerId)
                    put("ownerName", c.ownerName)
                    put("visibility", c.visibility.name)
                    put("text", c.formattedTextZh)
                    put("isSatisfied", c.isSatisfied)
                    put("progress", c.progressBadge)
                }
            }
        }
        put("recentHistory", LevelCodec.json.encodeToJsonElement(view.history.takeLast(10)))
    }
}

private fun parseAgentAction(raw: JsonObject): Result<PlayerAction> = runCatching {
    val type = raw["type"]?.jsonPrimitive?.content?.uppercase()
        ?: error("action 缺少 type 字段")
    when (type) {
        "PAINT" -> {
            val room = RoomId.valueOf(raw["room"]!!.jsonPrimitive.content.uppercase())
            val colorStr = (raw["newColor"] ?: raw["color"])?.jsonPrimitive?.content?.uppercase()
                ?: error("PAINT 缺少 newColor/color 字段")
            PlayerAction.PaintWall(room, ItemColor.valueOf(colorStr))
        }
        "MOVE_CHILD" -> {
            val toRoomStr = (raw["toRoom"] ?: raw["room"])?.jsonPrimitive?.content?.uppercase()
                ?: error("MOVE_CHILD 缺少 toRoom 字段")
            PlayerAction.MoveChild(RoomId.valueOf(toRoomStr))
        }
        "ADD", "SWAP" -> {
            val itemKey = if (type == "ADD") "item" else "newItem"
            val itemObj = raw[itemKey]?.jsonObject ?: raw["item"]?.jsonObject
            val iTypeStr = (itemObj?.get("type") ?: raw["slot"])?.jsonPrimitive?.content?.uppercase()
                ?: error("$type 缺少家具 type/slot")
            val iStyleStr = (itemObj?.get("style") ?: raw["style"])?.jsonPrimitive?.content?.uppercase()
                ?: error("$type 缺少家具 style")
            val iType = ItemType.valueOf(iTypeStr)
            val iStyle = ItemStyle.valueOf(iStyleStr)
            val expectedColor = FurnitureCatalog.fixedColorFor(iType, iStyle)
            val rawColor = (itemObj?.get("color") ?: raw["color"])?.jsonPrimitive?.contentOrNull?.uppercase()
            if (rawColor != null && rawColor != expectedColor.name) {
                error("12 件图鉴中 ($iType, $iStyle) 的唯一颜色是 ${expectedColor.name}，不能为 $rawColor")
            }
            val room = RoomId.valueOf(raw["room"]!!.jsonPrimitive.content.uppercase())
            val decor = FurnitureCatalog.item(iType, iStyle)
            if (type == "ADD") PlayerAction.AddItem(room, decor) else PlayerAction.SwapItem(room, decor)
        }
        else -> LevelCodec.json.decodeFromJsonElement<PlayerAction>(raw)
    }
}

private fun renderKtorAgentMarkdown(origin: String, roomCode: String?, state: ServerMatchState?): String {
    val code = roomCode ?: "{ROOM_CODE}"
    val roomInfo = if (roomCode != null) {
        if (state != null) {
            "## 当前受邀房间\n- Room Code: `$roomCode`\n- Level: ${state.level.meta.title}\n- Phase: `${state.phase}` (Round ${state.round}/${state.level.victoryConfig.maxRounds})\n- Players: ${state.players.size}/${state.level.meta.maxPlayers} (${state.players.joinToString { it.nickname }})\n"
        } else {
            "## 当前受邀房间\n> 房间 `$roomCode` 不存在或已关闭。\n"
        }
    } else ""
    return """
# 同梦 (Same Dream) — AI Agent Play Guide & HTTP API

Base URL: `$origin`
Catalog: `GET $origin/api/agent/catalog`

$roomInfo
## 12-Item Non-Orthogonal Furniture Catalog
- `WALL_HANGING`: MODERN=RED, ANTIQUE=GREEN, RETRO=BLUE, UNUSUAL=YELLOW
- `CURIO`: MODERN=GREEN, ANTIQUE=BLUE, RETRO=YELLOW, UNUSUAL=RED
- `LAMP`: MODERN=BLUE, ANTIQUE=YELLOW, RETRO=RED, UNUSUAL=GREEN

## Endpoints
- Join: `POST $origin/api/agent/rooms/$code/join` `{"nickname":"AI室友"}`
- State / Long-Poll: `GET $origin/api/agent/rooms/$code/state?token={TOKEN}&sinceVersion={V}&wait=20`
- Action: `POST $origin/api/agent/rooms/$code/action` `{"expectedVersion":V,"action":{...}}`
- Feedback: `POST $origin/api/agent/rooms/$code/feedback` `{"expectedVersion":V,"reaction":"LOVE|FROWN|NEUTRAL"}`
- Milestone: `POST $origin/api/agent/rooms/$code/milestone` `{"expectedVersion":V,"conditionId":"...","targetPlayerId":null}`
- Emote: `POST $origin/api/agent/rooms/$code/emote` `{"emote":"THINKING|CONFLICTED|PANIC|CELEBRATE"}`
""".trimIndent()
}

fun Route.agentRoutes(
    roomManager: RoomManager,
    onAgentVisit: () -> Unit = {},
) {
    get("/agent") {
        runCatching { onAgentVisit() }
        val origin = call.publicOrigin()
        val md = renderKtorAgentMarkdown(origin, null, null)
        call.respondText(md, ContentType.Text.Plain.withCharset(Charsets.UTF_8))
    }
    get("/agent/skill.md") {
        runCatching { onAgentVisit() }
        val origin = call.publicOrigin()
        call.respondText(renderKtorAgentMarkdown(origin, null, null), ContentType.Text.Plain.withCharset(Charsets.UTF_8))
    }
    get("/agent/join/{code}") {
        runCatching { onAgentVisit() }
        val code = call.parameters["code"]?.uppercase() ?: return@get call.respond(HttpStatusCode.BadRequest)
        val actor = roomManager.getActor(code)
        val st = actor?.getPublicState()
        val md = renderKtorAgentMarkdown(call.publicOrigin(), code, st)
        call.respondText(md, ContentType.Text.Plain.withCharset(Charsets.UTF_8))
    }

    get("/api/agent/catalog") {
        runCatching { onAgentVisit() }
        call.respondText(
            LevelCodec.json.encodeToString(JsonObject.serializer(), buildCatalogJson(call.publicOrigin())),
            ContentType.Application.Json,
        )
    }

    post("/api/agent/rooms") {
        runCatching { onAgentVisit() }
        val req = runCatching { call.receive<CreateRoomRequest>() }.getOrDefault(CreateRoomRequest(nickname = "AI房主"))
        val join = roomManager.createRoom(req, isHttpAgent = true)
        val actor = roomManager.getActor(join.roomCode)!!
        val pair = actor.agentGetView(join.sessionToken)!!
        val payload = buildJsonObject {
            put("ok", true)
            put("roomCode", join.roomCode)
            put("playerId", join.playerId)
            put("sessionToken", join.sessionToken)
            put("agentInvitePath", "/agent/join/${join.roomCode}")
            put("humanInvitePath", "/#/join/${join.roomCode}")
            put("state", buildAgentStateJson(pair.first, pair.second))
        }
        call.respondText(LevelCodec.json.encodeToString(JsonObject.serializer(), payload), ContentType.Application.Json, HttpStatusCode.Created)
    }

    post("/api/agent/rooms/{code}/join") {
        runCatching { onAgentVisit() }
        val code = call.parameters["code"]?.uppercase() ?: return@post call.respond(HttpStatusCode.BadRequest)
        val req = runCatching { call.receive<JoinRoomRequest>() }.getOrDefault(JoinRoomRequest(nickname = "AI室友"))
        val join = roomManager.joinRoom(code, req, isHttpAgent = true)
        val actor = roomManager.getActor(code)!!
        val pair = actor.agentGetView(join.sessionToken)!!
        val payload = buildJsonObject {
            put("ok", true)
            put("roomCode", join.roomCode)
            put("playerId", join.playerId)
            put("sessionToken", join.sessionToken)
            put("state", buildAgentStateJson(pair.first, pair.second))
        }
        call.respondText(LevelCodec.json.encodeToString(JsonObject.serializer(), payload), ContentType.Application.Json)
    }

    get("/api/agent/rooms/{code}/state") {
        val code = call.parameters["code"]?.uppercase() ?: return@get call.respond(HttpStatusCode.BadRequest)
        val actor = roomManager.getActor(code) ?: return@get call.respond(HttpStatusCode.NotFound, mapOf("error" to "房间不存在"))
        val token = call.extractToken()
        val sinceVersion = call.request.queryParameters["sinceVersion"]?.toLongOrNull()
        val waitSec = call.request.queryParameters["wait"]?.toIntOrNull() ?: 0
        val pair = actor.agentGetView(token, sinceVersion, waitSec)
            ?: return@get call.respond(HttpStatusCode.Unauthorized, mapOf("error" to "无效的 sessionToken"))
        call.respondText(
            LevelCodec.json.encodeToString(JsonObject.serializer(), buildAgentStateJson(pair.first, pair.second)),
            ContentType.Application.Json,
        )
    }

    post("/api/agent/rooms/{code}/start") {
        val code = call.parameters["code"]?.uppercase() ?: return@post call.respond(HttpStatusCode.BadRequest)
        val actor = roomManager.getActor(code) ?: return@post call.respond(HttpStatusCode.NotFound, mapOf("error" to "房间不存在"))
        val body = runCatching { LevelCodec.json.parseToJsonElement(call.receiveText()).jsonObject }.getOrNull()
        val out = actor.agentStart(call.extractToken(body))
        val payload = buildJsonObject {
            put("ok", out.ok)
            out.error?.let { put("error", it) }
            if (out.view != null && out.playerId != null) put("state", buildAgentStateJson(out.playerId, out.view))
        }
        call.respondText(
            LevelCodec.json.encodeToString(JsonObject.serializer(), payload),
            ContentType.Application.Json,
            HttpStatusCode.fromValue(out.statusCode),
        )
    }

    post("/api/agent/rooms/{code}/action") {
        val code = call.parameters["code"]?.uppercase() ?: return@post call.respond(HttpStatusCode.BadRequest)
        val actor = roomManager.getActor(code) ?: return@post call.respond(HttpStatusCode.NotFound, mapOf("error" to "房间不存在"))
        val body = LevelCodec.json.parseToJsonElement(call.receiveText()).jsonObject
        val token = call.extractToken(body)
        val expectedVersion = body["expectedVersion"]?.jsonPrimitive?.longOrNull
        val rawAction = body["action"]?.jsonObject
            ?: return@post call.respond(HttpStatusCode.BadRequest, mapOf("error" to "缺少 action 字段"))
        val parsed = parseAgentAction(rawAction).getOrElse {
            return@post call.respond(HttpStatusCode.BadRequest, mapOf("error" to (it.message ?: "action 格式不合法")))
        }
        val out = actor.agentAction(token, expectedVersion, parsed)
        val payload = buildJsonObject {
            put("ok", out.ok)
            out.error?.let { put("error", it) }
            out.code?.let { put("code", it) }
            if (out.view != null && out.playerId != null) put("state", buildAgentStateJson(out.playerId, out.view))
        }
        call.respondText(
            LevelCodec.json.encodeToString(JsonObject.serializer(), payload),
            ContentType.Application.Json,
            HttpStatusCode.fromValue(out.statusCode),
        )
    }

    post("/api/agent/rooms/{code}/feedback") {
        val code = call.parameters["code"]?.uppercase() ?: return@post call.respond(HttpStatusCode.BadRequest)
        val actor = roomManager.getActor(code) ?: return@post call.respond(HttpStatusCode.NotFound, mapOf("error" to "房间不存在"))
        val body = LevelCodec.json.parseToJsonElement(call.receiveText()).jsonObject
        val token = call.extractToken(body)
        val expectedVersion = body["expectedVersion"]?.jsonPrimitive?.longOrNull
        val reactionStr = body["reaction"]?.jsonPrimitive?.content?.uppercase()
            ?: return@post call.respond(HttpStatusCode.BadRequest, mapOf("error" to "缺少 reaction 字段"))
        val reaction = runCatching { ReactionType.valueOf(reactionStr) }.getOrNull()
            ?: return@post call.respond(HttpStatusCode.BadRequest, mapOf("error" to "reaction 必须是 LOVE / FROWN / NEUTRAL"))
        val out = actor.agentFeedback(token, expectedVersion, reaction)
        val payload = buildJsonObject {
            put("ok", out.ok)
            out.error?.let { put("error", it) }
            if (out.view != null && out.playerId != null) put("state", buildAgentStateJson(out.playerId, out.view))
        }
        call.respondText(
            LevelCodec.json.encodeToString(JsonObject.serializer(), payload),
            ContentType.Application.Json,
            HttpStatusCode.fromValue(out.statusCode),
        )
    }

    post("/api/agent/rooms/{code}/milestone") {
        val code = call.parameters["code"]?.uppercase() ?: return@post call.respond(HttpStatusCode.BadRequest)
        val actor = roomManager.getActor(code) ?: return@post call.respond(HttpStatusCode.NotFound, mapOf("error" to "房间不存在"))
        val body = LevelCodec.json.parseToJsonElement(call.receiveText()).jsonObject
        val token = call.extractToken(body)
        val expectedVersion = body["expectedVersion"]?.jsonPrimitive?.longOrNull
        val conditionId = body["conditionId"]?.jsonPrimitive?.contentOrNull
            ?: return@post call.respond(HttpStatusCode.BadRequest, mapOf("error" to "缺少 conditionId"))
        val targetPlayerId = body["targetPlayerId"]?.jsonPrimitive?.contentOrNull
        val out = actor.agentMilestone(token, expectedVersion, conditionId, targetPlayerId)
        val payload = buildJsonObject {
            put("ok", out.ok)
            out.error?.let { put("error", it) }
            if (out.view != null && out.playerId != null) put("state", buildAgentStateJson(out.playerId, out.view))
        }
        call.respondText(
            LevelCodec.json.encodeToString(JsonObject.serializer(), payload),
            ContentType.Application.Json,
            HttpStatusCode.fromValue(out.statusCode),
        )
    }

    post("/api/agent/rooms/{code}/emote") {
        val code = call.parameters["code"]?.uppercase() ?: return@post call.respond(HttpStatusCode.BadRequest)
        val actor = roomManager.getActor(code) ?: return@post call.respond(HttpStatusCode.NotFound, mapOf("error" to "房间不存在"))
        val body = LevelCodec.json.parseToJsonElement(call.receiveText()).jsonObject
        val token = call.extractToken(body)
        val emoteStr = body["emote"]?.jsonPrimitive?.content?.uppercase()
            ?: return@post call.respond(HttpStatusCode.BadRequest, mapOf("error" to "缺少 emote"))
        val emote = runCatching { QuickEmote.valueOf(emoteStr) }.getOrNull()
            ?: return@post call.respond(HttpStatusCode.BadRequest, mapOf("error" to "无效的 emote"))
        val out = actor.agentEmote(token, emote)
        call.respondText(
            LevelCodec.json.encodeToString(JsonObject.serializer(), buildJsonObject { put("ok", out.ok) }),
            ContentType.Application.Json,
            HttpStatusCode.fromValue(out.statusCode),
        )
    }
}
