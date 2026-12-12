package app.samedream.server

import app.samedream.core.level.LevelCodec
import app.samedream.core.model.GamePhase
import app.samedream.core.model.ItemColor
import app.samedream.core.model.PlayerAction
import app.samedream.core.model.RoomId
import app.samedream.protocol.*
import io.ktor.client.call.*
import io.ktor.client.plugins.contentnegotiation.*
import io.ktor.client.plugins.websocket.*
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import io.ktor.serialization.kotlinx.json.*
import io.ktor.server.testing.*
import io.ktor.websocket.*
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import kotlin.test.*

class ServerIntegrationTest {

    @Test
    fun twoPlayerRoomFlowPreservesZeroLeakPrivacy() = testApplication {
        val tempDb = File.createTempFile("samedream-test-", ".db").apply { deleteOnExit() }
        application { sameDreamModule(tempDb.absolutePath) }

        val http = createClient {
            install(ContentNegotiation) { json(LevelCodec.json) }
            install(WebSockets)
        }

        // 1. Host creates room with classic_2p_01
        val hostRes = http.post("/api/rooms") {
            contentType(ContentType.Application.Json)
            setBody(CreateRoomRequest(nickname = "室友甲", presetLevelId = "classic_2p_01"))
        }
        assertEquals(HttpStatusCode.Created, hostRes.status)
        val hostJoin = hostRes.body<RoomJoinResponse>()

        // 2. Guest joins via roomCode
        val guestRes = http.post("/api/rooms/${hostJoin.roomCode}/join") {
            contentType(ContentType.Application.Json)
            setBody(JoinRoomRequest(nickname = "室友乙"))
        }
        assertEquals(HttpStatusCode.OK, guestRes.status)
        val guestJoin = guestRes.body<RoomJoinResponse>()

        // 3. Host connects WebSocket, starts game, and performs a Paint action
        http.webSocket("/ws/room/${hostJoin.roomCode}?token=${hostJoin.sessionToken}") {
            // Initial lobby snapshot
            val lobbySnap = LevelCodec.json.decodeFromString<ServerPacket>((incoming.receive() as Frame.Text).readText())
            assertTrue(lobbySnap is ServerPacket.Snapshot)
            assertEquals(GamePhase.LOBBY, lobbySnap.view.phase)

            // Start match
            send(Frame.Text(LevelCodec.json.encodeToString<ClientPacket>(ClientPacket.StartGame)))
            val started = LevelCodec.json.decodeFromString<ServerPacket>((incoming.receive() as Frame.Text).readText()) as ServerPacket.Snapshot
            assertEquals(GamePhase.PLAYING_ACTION, started.view.phase)
            assertEquals(3, started.view.myConditions.size)
            // Zero-leak: guest's secret conditions MUST NOT appear in host's snapshot!
            assertTrue(started.view.knownTeammateConditions.isEmpty())

            // Host paints living room blue
            send(
                Frame.Text(
                    LevelCodec.json.encodeToString<ClientPacket>(
                        ClientPacket.PerformAction(
                            expectedVersion = started.view.version,
                            action = PlayerAction.PaintWall(RoomId.LIVING_ROOM, ItemColor.BLUE),
                        )
                    )
                )
            )
            val afterPaint = LevelCodec.json.decodeFromString<ServerPacket>((incoming.receive() as Frame.Text).readText()) as ServerPacket.Snapshot
            assertEquals(GamePhase.AWAITING_FEEDBACK, afterPaint.view.phase)
            assertEquals(ItemColor.BLUE, afterPaint.view.house[RoomId.LIVING_ROOM].wallColor)
            assertTrue(afterPaint.view.myConditions.first().isSatisfied)
        }
    }

    @Test
    fun externalAiAgentCanReadInvitePageJoinPlayAndSubmitFeedbackOverHttp() = testApplication {
        val tempDb = File.createTempFile("samedream-agent-test-", ".db").apply { deleteOnExit() }
        application { sameDreamModule(tempDb.absolutePath) }

        val http = createClient {
            install(ContentNegotiation) { json(LevelCodec.json) }
        }

        // 1. Human host creates room
        val hostRes = http.post("/api/agent/rooms") {
            contentType(ContentType.Application.Json)
            setBody(CreateRoomRequest(nickname = "房主A", presetLevelId = "classic_2p_01"))
        }
        assertEquals(HttpStatusCode.Created, hostRes.status)
        val hostBody = LevelCodec.json.parseToJsonElement(hostRes.bodyAsText()).jsonObject
        val roomCode = hostBody["roomCode"]!!.jsonPrimitive.content
        val hostToken = hostBody["sessionToken"]!!.jsonPrimitive.content

        // 2. AI Agent fetches the dedicated invite URL /agent/join/{roomCode} and /api/agent/catalog
        val invitePage = http.get("/agent/join/$roomCode")
        assertEquals(HttpStatusCode.OK, invitePage.status)
        val inviteText = invitePage.bodyAsText()
        assertTrue(inviteText.contains(roomCode))
        assertTrue(inviteText.contains("WALL_HANGING"))

        val catalogRes = http.get("/api/agent/catalog")
        assertEquals(HttpStatusCode.OK, catalogRes.status)
        val catalogObj = LevelCodec.json.parseToJsonElement(catalogRes.bodyAsText()).jsonObject
        assertEquals(12, catalogObj["furnitureCatalog12"]!!.jsonArray.size)

        // 3. AI Agent joins room via HTTP
        val joinRes = http.post("/api/agent/rooms/$roomCode/join") {
            contentType(ContentType.Application.Json)
            setBody(JoinRoomRequest(nickname = "外部AI室友"))
        }
        assertEquals(HttpStatusCode.OK, joinRes.status)
        val joinObj = LevelCodec.json.parseToJsonElement(joinRes.bodyAsText()).jsonObject
        val aiToken = joinObj["sessionToken"]!!.jsonPrimitive.content
        assertEquals("WAIT_IN_LOBBY", joinObj["state"]!!.jsonObject["nextRequiredAction"]!!.jsonPrimitive.content)

        // 4. Host starts match via HTTP
        val startRes = http.post("/api/agent/rooms/$roomCode/start") {
            header(HttpHeaders.Authorization, "Bearer $hostToken")
        }
        assertEquals(HttpStatusCode.OK, startRes.status)
        val startedState = LevelCodec.json.parseToJsonElement(startRes.bodyAsText()).jsonObject["state"]!!.jsonObject
        assertEquals("SUBMIT_ACTION", startedState["nextRequiredAction"]!!.jsonPrimitive.content)

        // 5. Host submits PAINT action via HTTP
        val v1 = startedState["version"]!!.jsonPrimitive.content.toLong()
        val actRes = http.post("/api/agent/rooms/$roomCode/action") {
            header(HttpHeaders.Authorization, "Bearer $hostToken")
            contentType(ContentType.Application.Json)
            setBody("""{"expectedVersion":$v1,"action":{"type":"PAINT","room":"LIVING_ROOM","color":"BLUE"}}""")
        }
        assertEquals(HttpStatusCode.OK, actRes.status)

        // 6. AI polls state and sees SUBMIT_FEEDBACK, then submits NEUTRAL
        val aiStateRes = http.get("/api/agent/rooms/$roomCode/state?token=$aiToken")
        assertEquals(HttpStatusCode.OK, aiStateRes.status)
        val aiState = LevelCodec.json.parseToJsonElement(aiStateRes.bodyAsText()).jsonObject
        assertEquals("SUBMIT_FEEDBACK", aiState["nextRequiredAction"]!!.jsonPrimitive.content)
        val v2 = aiState["version"]!!.jsonPrimitive.content.toLong()

        val fbRes = http.post("/api/agent/rooms/$roomCode/feedback") {
            header(HttpHeaders.Authorization, "Bearer $aiToken")
            contentType(ContentType.Application.Json)
            setBody("""{"expectedVersion":$v2,"reaction":"NEUTRAL"}""")
        }
        assertEquals(HttpStatusCode.OK, fbRes.status)
        val afterFb = LevelCodec.json.parseToJsonElement(fbRes.bodyAsText()).jsonObject["state"]!!.jsonObject
        assertEquals("SUBMIT_ACTION", afterFb["nextRequiredAction"]!!.jsonPrimitive.content)

        // 7. AI submits ADD action using shorthand (omitting color -> auto-resolved to GREEN for LAMP+UNUSUAL!)
        val v3 = afterFb["version"]!!.jsonPrimitive.content.toLong()
        val aiAddRes = http.post("/api/agent/rooms/$roomCode/action") {
            header(HttpHeaders.Authorization, "Bearer $aiToken")
            contentType(ContentType.Application.Json)
            setBody("""{"expectedVersion":$v3,"action":{"type":"ADD","room":"BATHROOM","slot":"LAMP","style":"UNUSUAL"}}""")
        }
        assertEquals(HttpStatusCode.OK, aiAddRes.status)
        val afterAiAdd = LevelCodec.json.parseToJsonElement(aiAddRes.bodyAsText()).jsonObject["state"]!!.jsonObject
        val bathLamp = afterAiAdd["house"]!!.jsonObject["rooms"]!!.jsonObject["BATHROOM"]!!.jsonObject["LAMP"]!!.jsonObject
        assertEquals("GREEN", bathLamp["color"]!!.jsonPrimitive.content)

        // 8. AI sends an emote
        val emoteRes = http.post("/api/agent/rooms/$roomCode/emote") {
            header(HttpHeaders.Authorization, "Bearer $aiToken")
            contentType(ContentType.Application.Json)
            setBody("""{"emote":"CELEBRATE"}""")
        }
        assertEquals(HttpStatusCode.OK, emoteRes.status)

        // 9. Verify global statistics tracked PV, match start, and agent visits accurately
        val pvRes = http.post("/api/stats/event") {
            contentType(ContentType.Application.Json)
            setBody(StatsEventRequest(event = "pv"))
        }
        assertEquals(HttpStatusCode.OK, pvRes.status)
        val afterPv = pvRes.body<GlobalStats>()
        assertEquals(1L, afterPv.pageViews)
        assertEquals(1L, afterPv.totalMatches)
        // createRoom (1) + /agent/join (1) + /api/agent/catalog (1) + /join (1) = 4
        assertEquals(4L, afterPv.agentVisits)

        val tutRes = http.post("/api/stats/event") {
            contentType(ContentType.Application.Json)
            setBody(StatsEventRequest(event = "tutorial_match"))
        }
        assertEquals(HttpStatusCode.OK, tutRes.status)
        val afterTut = tutRes.body<GlobalStats>()
        assertEquals(2L, afterTut.totalMatches)

        val getStatsRes = http.get("/api/stats")
        assertEquals(HttpStatusCode.OK, getStatsRes.status)
        assertEquals(afterTut, getStatsRes.body<GlobalStats>())
    }
}
