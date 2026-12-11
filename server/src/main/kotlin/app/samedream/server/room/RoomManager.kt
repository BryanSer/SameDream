package app.samedream.server.room

import app.samedream.core.engine.*
import app.samedream.core.level.BuiltInLevels
import app.samedream.core.level.LevelCodec
import app.samedream.core.level.LevelPackV1
import app.samedream.core.model.GamePhase
import app.samedream.protocol.*
import app.samedream.server.storage.CommunityLevelStore
import io.ktor.websocket.*
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.serialization.encodeToString
import java.security.SecureRandom
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

class RoomManager(
    private val levelStore: CommunityLevelStore,
    private val scope: CoroutineScope,
) {
    private val rooms = ConcurrentHashMap<String, RoomActor>()
    private val rng = SecureRandom()
    private val codeChars = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"

    fun resolveLevel(presetId: String?, communityCode: String?, customLevel: LevelPackV1?): LevelPackV1 {
        if (customLevel != null) return customLevel
        if (!communityCode.isNullOrBlank()) {
            return levelStore.getLevel(communityCode)
                ?: error("找不到社区关卡码: $communityCode")
        }
        if (!presetId.isNullOrBlank()) {
            return BuiltInLevels.byId(presetId)
                ?: error("找不到内置关卡: $presetId")
        }
        return BuiltInLevels.all.first()
    }

    suspend fun createRoom(req: CreateRoomRequest): RoomJoinResponse {
        val nick = req.nickname.trim().ifBlank { "室友房主" }.take(16)
        val level = resolveLevel(req.presetLevelId, req.communityLevelCode, req.customLevel)
        var code = generateCode()
        while (rooms.containsKey(code)) code = generateCode()

        val playerId = "p_" + UUID.randomUUID().toString().take(8)
        val token = UUID.randomUUID().toString().replace("-", "")

        val actor = RoomActor(
            roomCode = code,
            hostPlayerId = playerId,
            hostNickname = nick,
            hostToken = token,
            initialLevel = level,
            turnTimeoutSec = req.turnTimeoutSec,
            levelResolver = ::resolveLevel,
            onMatchCompleted = { levelId, cleared ->
                if (levelId.startsWith("LV-")) levelStore.recordPlay(levelId, cleared)
            },
            scope = scope,
        )
        rooms[code] = actor
        return RoomJoinResponse(
            roomCode = code,
            playerId = playerId,
            sessionToken = token,
            invitePath = "/#/join/$code",
        )
    }

    suspend fun joinRoom(roomCode: String, req: JoinRoomRequest): RoomJoinResponse {
        val actor = rooms[roomCode.uppercase()] ?: error("房间 $roomCode 不存在或已关闭")
        val nick = req.nickname.trim().ifBlank { "新室友" }.take(16)
        return actor.joinPlayer(nick, req.takeoverOfflineSeat)
    }

    fun getActor(roomCode: String): RoomActor? = rooms[roomCode.uppercase()]

    private fun generateCode(): String =
        (1..6).map { codeChars[rng.nextInt(codeChars.length)] }.joinToString("")
}

sealed interface RoomCommand {
    data class Join(
        val nickname: String,
        val takeoverOfflineSeat: Boolean,
        val reply: CompletableDeferred<Result<RoomJoinResponse>>,
    ) : RoomCommand

    data class AttachSession(
        val token: String,
        val session: WebSocketSession,
        val reply: CompletableDeferred<String?>,
    ) : RoomCommand

    data class DetachSession(val playerId: String, val session: WebSocketSession) : RoomCommand
    data class Packet(val playerId: String, val packet: ClientPacket) : RoomCommand
}

/**
 * Per-room Single-Writer Actor coroutine ensuring strict serial ordering of all
 * game actions, feedbacks, private note handovers, and zero-leak broadcasts.
 */
class RoomActor(
    val roomCode: String,
    hostPlayerId: String,
    hostNickname: String,
    hostToken: String,
    initialLevel: LevelPackV1,
    turnTimeoutSec: Int?,
    private val levelResolver: (String?, String?, LevelPackV1?) -> LevelPackV1,
    private val onMatchCompleted: (String, Boolean) -> Unit,
    scope: CoroutineScope,
) {
    private val mailbox = Channel<RoomCommand>(capacity = 64)
    private val tokenToPlayerId = mutableMapOf(hostToken to hostPlayerId)
    private val sessions = mutableMapOf<String, WebSocketSession>()

    private var state = ServerMatchState(
        roomCode = roomCode,
        hostPlayerId = hostPlayerId,
        level = initialLevel,
        turnTimeoutSec = turnTimeoutSec,
        players = listOf(
            ServerPlayerSlot(
                playerId = hostPlayerId,
                nickname = hostNickname,
                seatIndex = 0,
                isReady = true,
                isConnected = false,
            )
        ),
    )

    init {
        scope.launch {
            for (cmd in mailbox) {
                handle(cmd)
            }
        }
    }

    suspend fun joinPlayer(nickname: String, takeoverOfflineSeat: Boolean): RoomJoinResponse {
        val deferred = CompletableDeferred<Result<RoomJoinResponse>>()
        mailbox.send(RoomCommand.Join(nickname, takeoverOfflineSeat, deferred))
        return deferred.await().getOrThrow()
    }

    suspend fun attachSession(token: String, session: WebSocketSession): String? {
        val deferred = CompletableDeferred<String?>()
        mailbox.send(RoomCommand.AttachSession(token, session, deferred))
        return deferred.await()
    }

    suspend fun detachSession(playerId: String, session: WebSocketSession) {
        mailbox.send(RoomCommand.DetachSession(playerId, session))
    }

    suspend fun onClientPacket(playerId: String, packet: ClientPacket) {
        mailbox.send(RoomCommand.Packet(playerId, packet))
    }

    private suspend fun handle(cmd: RoomCommand) {
        when (cmd) {
            is RoomCommand.Join -> handleJoin(cmd)
            is RoomCommand.AttachSession -> handleAttach(cmd)
            is RoomCommand.DetachSession -> handleDetach(cmd)
            is RoomCommand.Packet -> handlePacket(cmd.playerId, cmd.packet)
        }
    }

    private suspend fun handleJoin(cmd: RoomCommand.Join) {
        // Hot seat takeover of an offline seat mid-match
        if (state.phase != GamePhase.LOBBY) {
            val offlineSlot = state.players.firstOrNull { !it.isConnected }
            if (cmd.takeoverOfflineSeat && offlineSlot != null) {
                val newToken = UUID.randomUUID().toString().replace("-", "")
                tokenToPlayerId.entries.removeIf { it.value == offlineSlot.playerId }
                tokenToPlayerId[newToken] = offlineSlot.playerId
                state = state.copy(
                    version = state.version + 1,
                    players = state.players.map {
                        if (it.playerId == offlineSlot.playerId) it.copy(nickname = cmd.nickname) else it
                    },
                )
                broadcastSnapshots()
                cmd.reply.complete(
                    Result.success(
                        RoomJoinResponse(roomCode, offlineSlot.playerId, newToken, "/#/join/$roomCode")
                    )
                )
                return
            }
            cmd.reply.complete(Result.failure(IllegalStateException("对局已开始，且当前无待接管离线席位")))
            return
        }

        if (state.players.size >= state.level.meta.maxPlayers) {
            cmd.reply.complete(Result.failure(IllegalStateException("房间已满（最多 ${state.level.meta.maxPlayers} 人）")))
            return
        }
        val playerId = "p_" + UUID.randomUUID().toString().take(8)
        val token = UUID.randomUUID().toString().replace("-", "")
        tokenToPlayerId[token] = playerId
        val seatIdx = state.players.size
        state = state.copy(
            version = state.version + 1,
            players = state.players + ServerPlayerSlot(
                playerId = playerId,
                nickname = cmd.nickname,
                seatIndex = seatIdx,
                isReady = false,
                isConnected = false,
            ),
        )
        broadcastSnapshots()
        cmd.reply.complete(Result.success(RoomJoinResponse(roomCode, playerId, token, "/#/join/$roomCode")))
    }

    private suspend fun handleAttach(cmd: RoomCommand.AttachSession) {
        val playerId = tokenToPlayerId[cmd.token]
        if (playerId == null) {
            cmd.reply.complete(null)
            return
        }
        sessions[playerId] = cmd.session
        state = state.copy(
            players = state.players.map { if (it.playerId == playerId) it.copy(isConnected = true) else it }
        )
        cmd.reply.complete(playerId)
        broadcastSnapshots()
    }

    private suspend fun handleDetach(cmd: RoomCommand.DetachSession) {
        if (sessions[cmd.playerId] === cmd.session) {
            sessions.remove(cmd.playerId)
            state = state.copy(
                players = state.players.map { if (it.playerId == cmd.playerId) it.copy(isConnected = false) else it }
            )
            broadcastSnapshots()
        }
    }

    private suspend fun handlePacket(playerId: String, packet: ClientPacket) {
        when (packet) {
            ClientPacket.Ping -> sendTo(playerId, ServerPacket.Pong)

            is ClientPacket.SetReady -> {
                if (state.phase != GamePhase.LOBBY) return
                state = state.copy(
                    version = state.version + 1,
                    players = state.players.map { if (it.playerId == playerId) it.copy(isReady = packet.ready) else it },
                )
                broadcastSnapshots()
            }

            is ClientPacket.ChangeLevel -> {
                if (playerId != state.hostPlayerId) {
                    sendTo(playerId, ServerPacket.ErrorNotice("NOT_HOST", "只有房主可以切换关卡"))
                    return
                }
                val newLevel = runCatching {
                    levelResolver(packet.presetLevelId, packet.communityLevelCode, packet.customLevel)
                }.getOrElse {
                    sendTo(playerId, ServerPacket.ErrorNotice("INVALID_LEVEL", it.message ?: "关卡加载失败"))
                    return
                }
                state = state.copy(
                    version = state.version + 1,
                    level = newLevel,
                    house = newLevel.initialHouse,
                    phase = GamePhase.LOBBY,
                )
                broadcastSnapshots()
            }

            ClientPacket.StartGame -> {
                if (playerId != state.hostPlayerId) {
                    sendTo(playerId, ServerPacket.ErrorNotice("NOT_HOST", "只有房主可以开始游戏"))
                    return
                }
                applyOutcome(playerId, MatchEngine.startMatch(state))
            }

            is ClientPacket.PerformAction -> {
                if (packet.expectedVersion != state.version) {
                    sendTo(playerId, ServerPacket.ErrorNotice("STALE_VERSION", "状态已更新，请重试"))
                    sendSnapshotTo(playerId)
                    return
                }
                applyOutcome(playerId, MatchEngine.submitAction(state, playerId, packet.action))
            }

            is ClientPacket.SubmitFeedback -> {
                if (packet.expectedVersion != state.version) {
                    sendTo(playerId, ServerPacket.ErrorNotice("STALE_VERSION", "状态已更新，请重试"))
                    sendSnapshotTo(playerId)
                    return
                }
                applyOutcome(playerId, MatchEngine.submitReaction(state, playerId, packet.reaction))
            }

            is ClientPacket.SubmitMilestoneShare -> {
                if (packet.expectedVersion != state.version) {
                    sendTo(playerId, ServerPacket.ErrorNotice("STALE_VERSION", "状态已更新，请重试"))
                    sendSnapshotTo(playerId)
                    return
                }
                applyOutcome(
                    playerId,
                    MatchEngine.submitMilestoneShare(state, playerId, packet.conditionId, packet.targetPlayerId),
                )
            }

            is ClientPacket.ForceSkipIdle -> {
                if (playerId != state.hostPlayerId) {
                    sendTo(playerId, ServerPacket.ErrorNotice("NOT_HOST", "仅房主可跳过挂机状态"))
                    return
                }
                applyOutcome(playerId, MatchEngine.forceSkipIdle(state, packet.targetPlayerId))
            }

            is ClientPacket.SendEmote -> {
                val sender = state.players.firstOrNull { it.playerId == playerId } ?: return
                val broadcast = ServerPacket.EmoteBroadcast(playerId, sender.nickname, packet.emote)
                for (pid in sessions.keys) sendTo(pid, broadcast)
            }
        }
    }

    private suspend fun applyOutcome(playerId: String, outcome: EngineOutcome) {
        when (outcome) {
            is EngineOutcome.Rejected -> sendTo(playerId, ServerPacket.ErrorNotice("REJECTED", outcome.reason))
            is EngineOutcome.Ok -> {
                val prevPhase = state.phase
                state = outcome.state
                if (prevPhase != state.phase && (state.phase == GamePhase.VICTORY || state.phase == GamePhase.DEFEAT)) {
                    onMatchCompleted(state.level.meta.levelId, state.phase == GamePhase.VICTORY)
                }
                broadcastSnapshots()
            }
        }
    }

    private suspend fun broadcastSnapshots() {
        for (pid in sessions.keys.toList()) {
            sendSnapshotTo(pid)
        }
    }

    private suspend fun sendSnapshotTo(playerId: String) {
        val view = StateProjector.projectFor(state, playerId)
        sendTo(playerId, ServerPacket.Snapshot(view))
    }

    private suspend fun sendTo(playerId: String, packet: ServerPacket) {
        val session = sessions[playerId] ?: return
        val text = LevelCodec.json.encodeToString<ServerPacket>(packet)
        runCatching { session.send(Frame.Text(text)) }
    }
}
