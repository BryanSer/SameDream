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
import io.ktor.http.*
import io.ktor.serialization.kotlinx.json.*
import io.ktor.server.testing.*
import io.ktor.websocket.*
import kotlinx.serialization.encodeToString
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
}
