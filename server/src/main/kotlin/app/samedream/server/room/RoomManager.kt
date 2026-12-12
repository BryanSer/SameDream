package app.samedream.server.room

import app.samedream.core.engine.*
import app.samedream.core.level.BuiltInLevels
import app.samedream.core.level.LevelCodec
import app.samedream.core.level.LevelPackV1
import app.samedream.core.model.GamePhase
import app.samedream.core.model.PlayerAction
import app.samedream.core.model.QuickEmote
import app.samedream.core.model.ReactionType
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

    suspend fun createRoom(req: CreateRoomRequest, isHttpAgent: Boolean = false): RoomJoinResponse {
        val nick = req.nickname.trim().ifBlank { if (isHttpAgent) "AI房主" else "室友房主" }.take(16)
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
            hostConnectedInitially = isHttpAgent,
            initialLevel = level,
            turnTimeoutSec = req.turnTimeoutSec,
            levelResolver = ::resolveLevel,
            onMatchStarted = {
                levelStore.incrementGlobalStat("total_matches")
            },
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
            invitePath = if (isHttpAgent) "/agent/join/$code" else "/#/join/$code",
        )
    }

    suspend fun joinRoom(roomCode: String, req: JoinRoomRequest, isHttpAgent: Boolean = false): RoomJoinResponse {
        val actor = rooms[roomCode.uppercase()] ?: error("房间 $roomCode 不存在或已关闭")
        val nick = req.nickname.trim().ifBlank { if (isHttpAgent) "AI室友" else "新室友" }.take(16)
        return actor.joinPlayer(nick, req.takeoverOfflineSeat, isHttpAgent)
    }

    fun getActor(roomCode: String): RoomActor? = rooms[roomCode.uppercase()]

    private fun generateCode(): String =
        (1..6).map { codeChars[rng.nextInt(codeChars.length)] }.joinToString("")
}

data class AgentOpOutcome(
    val ok: Boolean,
    val statusCode: Int,
    val error: String? = null,
    val code: String? = null,
    val view: ProjectedPlayerView? = null,
    val playerId: String? = null,
)

sealed interface RoomCommand {
    data class Join(
        val nickname: String,
        val takeoverOfflineSeat: Boolean,
        val isHttpAgent: Boolean,
        val reply: CompletableDeferred<Result<RoomJoinResponse>>,
    ) : RoomCommand

    data class AttachSession(
        val token: String,
        val session: WebSocketSession,
        val reply: CompletableDeferred<String?>,
    ) : RoomCommand

    data class DetachSession(val playerId: String, val session: WebSocketSession) : RoomCommand
    data class Packet(val playerId: String, val packet: ClientPacket) : RoomCommand

    data class GetPublicState(val reply: CompletableDeferred<ServerMatchState>) : RoomCommand
    data class AgentGetView(
        val token: String,
        val reply: CompletableDeferred<Pair<String, ProjectedPlayerView>?>,
    ) : RoomCommand
    data class AgentWaitVersion(
        val sinceVersion: Long,
        val waiter: CompletableDeferred<Unit>,
    ) : RoomCommand
    data class AgentStart(val token: String, val reply: CompletableDeferred<AgentOpOutcome>) : RoomCommand
    data class AgentAction(
        val token: String,
        val expectedVersion: Long?,
        val action: PlayerAction,
        val reply: CompletableDeferred<AgentOpOutcome>,
    ) : RoomCommand
    data class AgentFeedback(
        val token: String,
        val expectedVersion: Long?,
        val reaction: ReactionType,
        val reply: CompletableDeferred<AgentOpOutcome>,
    ) : RoomCommand
    data class AgentMilestone(
        val token: String,
        val expectedVersion: Long?,
        val conditionId: String,
        val targetPlayerId: String?,
        val reply: CompletableDeferred<AgentOpOutcome>,
    ) : RoomCommand
    data class AgentEmote(
        val token: String,
        val emote: QuickEmote,
        val reply: CompletableDeferred<AgentOpOutcome>,
    ) : RoomCommand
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
    hostConnectedInitially: Boolean = false,
    initialLevel: LevelPackV1,
    turnTimeoutSec: Int?,
    private val levelResolver: (String?, String?, LevelPackV1?) -> LevelPackV1,
    private val onMatchStarted: () -> Unit,
    private val onMatchCompleted: (String, Boolean) -> Unit,
    scope: CoroutineScope,
) {
    private val mailbox = Channel<RoomCommand>(capacity = 64)
    private val tokenToPlayerId = mutableMapOf(hostToken to hostPlayerId)
    private val sessions = mutableMapOf<String, WebSocketSession>()
    private val versionWaiters = mutableListOf<CompletableDeferred<Unit>>()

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
                isConnected = hostConnectedInitially,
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

    suspend fun joinPlayer(nickname: String, takeoverOfflineSeat: Boolean, isHttpAgent: Boolean = false): RoomJoinResponse {
        val deferred = CompletableDeferred<Result<RoomJoinResponse>>()
        mailbox.send(RoomCommand.Join(nickname, takeoverOfflineSeat, isHttpAgent, deferred))
        return deferred.await().getOrThrow()
    }

    suspend fun getPublicState(): ServerMatchState {
        val d = CompletableDeferred<ServerMatchState>()
        mailbox.send(RoomCommand.GetPublicState(d))
        return d.await()
    }

    suspend fun agentGetView(token: String, sinceVersion: Long? = null, waitSec: Int = 0): Pair<String, ProjectedPlayerView>? {
        val first = CompletableDeferred<Pair<String, ProjectedPlayerView>?>()
        mailbox.send(RoomCommand.AgentGetView(token, first))
        val initial = first.await() ?: return null
        if (sinceVersion != null && waitSec > 0 && initial.second.version <= sinceVersion) {
            val waiter = CompletableDeferred<Unit>()
            mailbox.send(RoomCommand.AgentWaitVersion(sinceVersion, waiter))
            withTimeoutOrNull(waitSec.coerceIn(1, 25) * 1000L) { waiter.await() }
            val second = CompletableDeferred<Pair<String, ProjectedPlayerView>?>()
            mailbox.send(RoomCommand.AgentGetView(token, second))
            return second.await()
        }
        return initial
    }

    suspend fun agentStart(token: String): AgentOpOutcome {
        val d = CompletableDeferred<AgentOpOutcome>()
        mailbox.send(RoomCommand.AgentStart(token, d))
        return d.await()
    }

    suspend fun agentAction(token: String, expectedVersion: Long?, action: PlayerAction): AgentOpOutcome {
        val d = CompletableDeferred<AgentOpOutcome>()
        mailbox.send(RoomCommand.AgentAction(token, expectedVersion, action, d))
        return d.await()
    }

    suspend fun agentFeedback(token: String, expectedVersion: Long?, reaction: ReactionType): AgentOpOutcome {
        val d = CompletableDeferred<AgentOpOutcome>()
        mailbox.send(RoomCommand.AgentFeedback(token, expectedVersion, reaction, d))
        return d.await()
    }

    suspend fun agentMilestone(token: String, expectedVersion: Long?, conditionId: String, targetPlayerId: String?): AgentOpOutcome {
        val d = CompletableDeferred<AgentOpOutcome>()
        mailbox.send(RoomCommand.AgentMilestone(token, expectedVersion, conditionId, targetPlayerId, d))
        return d.await()
    }

    suspend fun agentEmote(token: String, emote: QuickEmote): AgentOpOutcome {
        val d = CompletableDeferred<AgentOpOutcome>()
        mailbox.send(RoomCommand.AgentEmote(token, emote, d))
        return d.await()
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
            is RoomCommand.GetPublicState -> cmd.reply.complete(state)
            is RoomCommand.AgentGetView -> {
                val pid = tokenToPlayerId[cmd.token]
                if (pid == null) cmd.reply.complete(null)
                else {
                    if (state.players.any { it.playerId == pid && !it.isConnected }) {
                        state = state.copy(players = state.players.map { if (it.playerId == pid) it.copy(isConnected = true) else it })
                        broadcastSnapshots()
                    }
                    cmd.reply.complete(pid to StateProjector.projectFor(state, pid))
                }
            }
            is RoomCommand.AgentWaitVersion -> {
                if (state.version > cmd.sinceVersion) cmd.waiter.complete(Unit)
                else versionWaiters.add(cmd.waiter)
            }
            is RoomCommand.AgentStart -> handleAgentStart(cmd)
            is RoomCommand.AgentAction -> handleAgentAction(cmd)
            is RoomCommand.AgentFeedback -> handleAgentFeedback(cmd)
            is RoomCommand.AgentMilestone -> handleAgentMilestone(cmd)
            is RoomCommand.AgentEmote -> handleAgentEmote(cmd)
        }
    }

    private suspend fun handleAgentStart(cmd: RoomCommand.AgentStart) {
        val pid = tokenToPlayerId[cmd.token]
        if (pid == null) {
            cmd.reply.complete(AgentOpOutcome(false, 401, "鉴权失败"))
            return
        }
        if (pid != state.hostPlayerId) {
            cmd.reply.complete(AgentOpOutcome(false, 403, "只有房主可以开始游戏"))
            return
        }
        when (val out = MatchEngine.startMatch(state)) {
            is EngineOutcome.Rejected -> cmd.reply.complete(AgentOpOutcome(false, 400, out.reason, view = StateProjector.projectFor(state, pid), playerId = pid))
            is EngineOutcome.Ok -> {
                state = out.state
                runCatching { onMatchStarted() }
                broadcastSnapshots()
                cmd.reply.complete(AgentOpOutcome(true, 200, view = StateProjector.projectFor(state, pid), playerId = pid))
            }
        }
    }

    private suspend fun handleAgentAction(cmd: RoomCommand.AgentAction) {
        val pid = tokenToPlayerId[cmd.token]
        if (pid == null) {
            cmd.reply.complete(AgentOpOutcome(false, 401, "鉴权失败"))
            return
        }
        if (cmd.expectedVersion != null && cmd.expectedVersion != state.version) {
            cmd.reply.complete(AgentOpOutcome(false, 409, "状态已更新，请重试", "STALE_VERSION", StateProjector.projectFor(state, pid), pid))
            return
        }
        when (val out = MatchEngine.submitAction(state, pid, cmd.action)) {
            is EngineOutcome.Rejected -> cmd.reply.complete(AgentOpOutcome(false, 400, out.reason, view = StateProjector.projectFor(state, pid), playerId = pid))
            is EngineOutcome.Ok -> {
                val prevPhase = state.phase
                state = out.state
                if (prevPhase != state.phase && (state.phase == GamePhase.VICTORY || state.phase == GamePhase.DEFEAT)) {
                    onMatchCompleted(state.level.meta.levelId, state.phase == GamePhase.VICTORY)
                }
                broadcastSnapshots()
                cmd.reply.complete(AgentOpOutcome(true, 200, view = StateProjector.projectFor(state, pid), playerId = pid))
            }
        }
    }

    private suspend fun handleAgentFeedback(cmd: RoomCommand.AgentFeedback) {
        val pid = tokenToPlayerId[cmd.token]
        if (pid == null) {
            cmd.reply.complete(AgentOpOutcome(false, 401, "鉴权失败"))
            return
        }
        if (cmd.expectedVersion != null && cmd.expectedVersion != state.version) {
            cmd.reply.complete(AgentOpOutcome(false, 409, "状态已更新，请重试", "STALE_VERSION", StateProjector.projectFor(state, pid), pid))
            return
        }
        when (val out = MatchEngine.submitReaction(state, pid, cmd.reaction)) {
            is EngineOutcome.Rejected -> cmd.reply.complete(AgentOpOutcome(false, 400, out.reason, view = StateProjector.projectFor(state, pid), playerId = pid))
            is EngineOutcome.Ok -> {
                val prevPhase = state.phase
                state = out.state
                if (prevPhase != state.phase && (state.phase == GamePhase.VICTORY || state.phase == GamePhase.DEFEAT)) {
                    onMatchCompleted(state.level.meta.levelId, state.phase == GamePhase.VICTORY)
                }
                broadcastSnapshots()
                cmd.reply.complete(AgentOpOutcome(true, 200, view = StateProjector.projectFor(state, pid), playerId = pid))
            }
        }
    }

    private suspend fun handleAgentMilestone(cmd: RoomCommand.AgentMilestone) {
        val pid = tokenToPlayerId[cmd.token]
        if (pid == null) {
            cmd.reply.complete(AgentOpOutcome(false, 401, "鉴权失败"))
            return
        }
        if (cmd.expectedVersion != null && cmd.expectedVersion != state.version) {
            cmd.reply.complete(AgentOpOutcome(false, 409, "状态已更新，请重试", "STALE_VERSION", StateProjector.projectFor(state, pid), pid))
            return
        }
        when (val out = MatchEngine.submitMilestoneShare(state, pid, cmd.conditionId, cmd.targetPlayerId)) {
            is EngineOutcome.Rejected -> cmd.reply.complete(AgentOpOutcome(false, 400, out.reason, view = StateProjector.projectFor(state, pid), playerId = pid))
            is EngineOutcome.Ok -> {
                state = out.state
                broadcastSnapshots()
                cmd.reply.complete(AgentOpOutcome(true, 200, view = StateProjector.projectFor(state, pid), playerId = pid))
            }
        }
    }

    private suspend fun handleAgentEmote(cmd: RoomCommand.AgentEmote) {
        val pid = tokenToPlayerId[cmd.token]
        if (pid == null) {
            cmd.reply.complete(AgentOpOutcome(false, 401, "鉴权失败"))
            return
        }
        val sender = state.players.firstOrNull { it.playerId == pid }
        if (sender == null) {
            cmd.reply.complete(AgentOpOutcome(false, 404, "玩家不在房间中"))
            return
        }
        val broadcast = ServerPacket.EmoteBroadcast(pid, sender.nickname, cmd.emote)
        for (sid in sessions.keys) sendTo(sid, broadcast)
        cmd.reply.complete(AgentOpOutcome(true, 200, playerId = pid))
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
                        if (it.playerId == offlineSlot.playerId) {
                            it.copy(nickname = cmd.nickname, isConnected = if (cmd.isHttpAgent) true else it.isConnected)
                        } else it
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
                isReady = cmd.isHttpAgent,
                isConnected = cmd.isHttpAgent,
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
                val startOutcome = MatchEngine.startMatch(state)
                if (startOutcome is EngineOutcome.Ok) {
                    runCatching { onMatchStarted() }
                }
                applyOutcome(playerId, startOutcome)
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
        val waiters = versionWaiters.toList()
        versionWaiters.clear()
        for (w in waiters) w.complete(Unit)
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
