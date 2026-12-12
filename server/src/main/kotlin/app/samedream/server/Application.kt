package app.samedream.server

import app.samedream.core.level.BuiltInLevels
import app.samedream.core.level.LevelCodec
import app.samedream.core.solver.LevelSolvabilityChecker
import app.samedream.protocol.*
import app.samedream.server.agent.agentRoutes
import app.samedream.server.room.RoomManager
import app.samedream.server.storage.CommunityLevelStore
import io.ktor.http.*
import io.ktor.serialization.kotlinx.json.*
import io.ktor.server.application.*
import io.ktor.server.engine.*
import io.ktor.server.netty.*
import io.ktor.server.plugins.contentnegotiation.*
import io.ktor.server.plugins.cors.routing.*
import io.ktor.server.plugins.statuspages.*
import io.ktor.server.request.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import io.ktor.server.websocket.*
import io.ktor.websocket.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlin.time.Duration.Companion.seconds

fun main() {
    val port = System.getenv("PORT")?.toIntOrNull() ?: 8080
    val dbPath = System.getenv("SAMEDREAM_DB_PATH") ?: "samedream_levels.db"
    embeddedServer(Netty, port = port, host = "0.0.0.0") {
        sameDreamModule(dbPath)
    }.start(wait = true)
}

fun Application.sameDreamModule(dbPath: String = "samedream_levels.db") {
    val store = CommunityLevelStore(dbPath)
    val roomScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val roomManager = RoomManager(store, roomScope)

    install(ContentNegotiation) {
        json(LevelCodec.json)
    }
    install(WebSockets) {
        pingPeriod = 15.seconds
        timeout = 30.seconds
        maxFrameSize = 64 * 1024L
        masking = false
    }
    install(CORS) {
        val extraHosts = System.getenv("SAMEDREAM_ALLOWED_HOSTS")
            ?.split(",")
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            .orEmpty()
        for (host in extraHosts) {
            allowHost(host, schemes = listOf("https", "http"))
        }
        allowHost("localhost:8080", schemes = listOf("http", "https"))
        allowHost("localhost:8081", schemes = listOf("http", "https"))
        allowHost("127.0.0.1:8080", schemes = listOf("http", "https"))
        allowHeader(HttpHeaders.ContentType)
        allowHeader(HttpHeaders.Authorization)
        allowMethod(HttpMethod.Get)
        allowMethod(HttpMethod.Post)
        allowMethod(HttpMethod.Delete)
        allowMethod(HttpMethod.Options)
    }
    install(StatusPages) {
        exception<IllegalArgumentException> { call, cause ->
            call.respond(HttpStatusCode.BadRequest, mapOf("error" to (cause.message ?: "参数错误")))
        }
        exception<IllegalStateException> { call, cause ->
            call.respond(HttpStatusCode.Conflict, mapOf("error" to (cause.message ?: "状态冲突")))
        }
    }

    routing {
        agentRoutes(roomManager) {
            store.incrementGlobalStat("agent_visits")
        }

        get("/api/health") {
            call.respond(mapOf("status" to "ok", "service" to "samedream-server"))
        }

        get("/api/stats") {
            call.response.header(HttpHeaders.CacheControl, "no-store")
            call.respond(store.getGlobalStats())
        }

        post("/api/stats/event") {
            val req = runCatching { call.receive<StatsEventRequest>() }.getOrNull()
            val metric = when (req?.event?.trim()?.lowercase()) {
                "pv" -> "page_views"
                "tutorial_match" -> "total_matches"
                else -> null
            }
            if (metric == null) {
                call.respond(HttpStatusCode.BadRequest, mapOf("error" to "不支持的统计事件类型"))
                return@post
            }
            call.response.header(HttpHeaders.CacheControl, "no-store")
            call.respond(store.incrementGlobalStat(metric))
        }

        // Built-in levels metadata only (zero spoilers!)
        get("/api/levels/presets") {
            call.respond(BuiltInLevels.all.map { it.meta })
        }

        // Community plaza summaries
        get("/api/levels/community") {
            call.respond(store.listSummaries())
        }

        // Validate level solvability
        post("/api/levels/validate") {
            val req = call.receive<PublishLevelRequest>()
            val report = LevelSolvabilityChecker.validate(req.level)
            call.respond(report)
        }

        // Anonymous publish (returns 6-char levelCode + one-time editKey)
        post("/api/levels/publish") {
            val req = call.receive<PublishLevelRequest>()
            val validated = LevelCodec.decodeAndValidate(LevelCodec.encode(req.level)).getOrThrow()
            val report = LevelSolvabilityChecker.validate(validated)
            if (report.alreadySolvedAtStart || !report.isSolvable) {
                call.respond(HttpStatusCode.BadRequest, report)
                return@post
            }
            val (code, editKey) = store.publish(validated)
            call.respond(HttpStatusCode.Created, PublishLevelResponse(code, editKey, report))
        }

        post("/api/levels/{code}/like") {
            val code = call.parameters["code"] ?: return@post call.respond(HttpStatusCode.BadRequest)
            if (store.like(code)) call.respond(mapOf("liked" to true))
            else call.respond(HttpStatusCode.NotFound, mapOf("error" to "关卡不存在"))
        }

        delete("/api/levels/{code}") {
            val code = call.parameters["code"] ?: return@delete call.respond(HttpStatusCode.BadRequest)
            val editKey = call.request.queryParameters["editKey"]
                ?: return@delete call.respond(HttpStatusCode.BadRequest, mapOf("error" to "缺少 editKey"))
            if (store.deleteWithEditKey(code, editKey)) call.respond(mapOf("deleted" to true))
            else call.respond(HttpStatusCode.Forbidden, mapOf("error" to "关卡不存在或管理口令错误"))
        }

        // Create & Join multiplayer rooms (no login required)
        post("/api/rooms") {
            val req = call.receive<CreateRoomRequest>()
            call.respond(HttpStatusCode.Created, roomManager.createRoom(req))
        }

        post("/api/rooms/{code}/join") {
            val code = call.parameters["code"] ?: return@post call.respond(HttpStatusCode.BadRequest)
            val req = call.receive<JoinRoomRequest>()
            call.respond(roomManager.joinRoom(code, req))
        }

        // Authoritative WebSocket endpoint (token via query param for browser wasmJs compatibility!)
        webSocket("/ws/room/{code}") {
            val code = call.parameters["code"]
            val token = call.request.queryParameters["token"]
            val actor = code?.let { roomManager.getActor(it) }
            if (actor == null || token.isNullOrBlank()) {
                close(CloseReason(CloseReason.Codes.VIOLATED_POLICY, "房间或会话无效"))
                return@webSocket
            }
            val playerId = actor.attachSession(token, this)
            if (playerId == null) {
                close(CloseReason(CloseReason.Codes.VIOLATED_POLICY, "鉴权失败"))
                return@webSocket
            }
            try {
                for (frame in incoming) {
                    if (frame is Frame.Text) {
                        val raw = frame.readText()
                        val packet = runCatching {
                            LevelCodec.json.decodeFromString<ClientPacket>(raw)
                        }.getOrNull() ?: continue
                        actor.onClientPacket(playerId, packet)
                    }
                }
            } finally {
                actor.detachSession(playerId, this)
            }
        }
    }
}
