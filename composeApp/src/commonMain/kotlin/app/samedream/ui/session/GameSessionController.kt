package app.samedream.ui.session

import app.samedream.core.engine.*
import app.samedream.core.level.BuiltInLevels
import app.samedream.core.level.LevelCodec
import app.samedream.core.level.LevelPackV1
import app.samedream.core.model.GamePhase
import app.samedream.core.model.PlayerAction
import app.samedream.core.model.QuickEmote
import app.samedream.core.model.ReactionType
import app.samedream.protocol.*
import app.samedream.ui.platform.loadLocalStorage
import app.samedream.ui.platform.saveLocalStorage
import io.ktor.client.*
import io.ktor.client.call.*
import io.ktor.client.plugins.contentnegotiation.*
import io.ktor.client.plugins.websocket.*
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import io.ktor.serialization.kotlinx.json.*
import io.ktor.websocket.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.encodeToString

const val TUTORIAL_DONE_STORAGE_KEY = "samedream_tutorial_done_v1"

fun isTutorialCompletedLocally(): Boolean = loadLocalStorage(TUTORIAL_DONE_STORAGE_KEY) == "1"

data class FloatingEmoteEvent(
    val id: Long,
    val playerId: String,
    val nickname: String,
    val emote: QuickEmote,
    val lane: Int,
)

data class ReactionBurstItem(
    val responderId: String,
    val responderName: String,
    val reaction: ReactionType,
)

data class ReactionBurstEvent(
    val id: Long,
    val round: Int,
    val actorName: String,
    val actionSummary: String,
    val items: List<ReactionBurstItem>,
)

data class SessionUiState(
    val myPlayerId: String = "",
    val view: ProjectedPlayerView? = null,
    val previewAction: PlayerAction? = null,
    val errorBanner: String? = null,
    val infoBanner: String? = null,
    val emoteFeed: List<FloatingEmoteEvent> = emptyList(),
    val reactionBurst: ReactionBurstEvent? = null,
    val isConnecting: Boolean = false,
    val isTutorial: Boolean = false,
    val aiThinking: Boolean = false,
)

class GameSessionController(
    private val scope: CoroutineScope,
) {
    private val _state = MutableStateFlow(SessionUiState())
    val state: StateFlow<SessionUiState> = _state.asStateFlow()

    private val httpClient = HttpClient {
        install(ContentNegotiation) { json(LevelCodec.json) }
        install(WebSockets)
    }
    private var wsJob: Job? = null
    private var wsSession: DefaultClientWebSocketSession? = null
    private var nextEventId: Long = 1L
    private var seenHistoryReactionKeys: MutableSet<String> = mutableSetOf()
    private var reactionBurstDismissJob: Job? = null

    // Solo interactive tutorial local engine state (strictly 1st-person view vs AI roommate, never hot-seat)
    private var tutorialState: ServerMatchState? = null
    private var tutorialAiJob: Job? = null
    private val tutorialHumanId = "human"
    private val tutorialAiId = "ai_coach"

    fun startInteractiveTutorial(nickname: String) {
        disconnect()
        val humanNick = nickname.trim().ifBlank { "见习设计师" }
        val init = ServerMatchState(
            roomCode = "TUTOR",
            hostPlayerId = tutorialHumanId,
            level = BuiltInLevels.tutorial,
            players = listOf(
                ServerPlayerSlot(tutorialHumanId, humanNick, 0, isReady = true, isConnected = true),
                ServerPlayerSlot(tutorialAiId, "奶油助教(AI)", 1, isReady = true, isConnected = true),
            ),
        )
        val started = (MatchEngine.startMatch(init) as EngineOutcome.Ok).state
        tutorialState = started
        seenHistoryReactionKeys.clear()
        val projected = StateProjector.projectFor(started, tutorialHumanId)
        seedSeenReactions(projected)
        _state.value = SessionUiState(
            myPlayerId = tutorialHumanId,
            view = projected,
            isTutorial = true,
            infoBanner = null,
        )
    }

    fun createOnlineRoom(
        serverBaseUrl: String,
        nickname: String,
        level: LevelPackV1,
    ) {
        disconnect()
        _state.value = _state.value.copy(isConnecting = true, errorBanner = null, isTutorial = false)
        scope.launch {
            runCatching {
                val base = serverBaseUrl.trimEnd('/')
                val response = httpClient.post("$base/api/rooms") {
                    contentType(ContentType.Application.Json)
                    setBody(
                        CreateRoomRequest(
                            nickname = nickname.ifBlank { "室友房主" },
                            presetLevelId = if (BuiltInLevels.byId(level.meta.levelId) != null) level.meta.levelId else null,
                            customLevel = if (BuiltInLevels.byId(level.meta.levelId) == null) level else null,
                        )
                    )
                }
                if (!response.status.isSuccess()) {
                    error("暂时无法创建房间，请稍后重试")
                }
                val res = response.body<RoomJoinResponse>()
                connectWebSocket(base, res)
            }.onFailure { err ->
                _state.value = _state.value.copy(
                    isConnecting = false,
                    errorBanner = "创建联机房间失败：${err.message ?: "请检查网络后重试"}",
                )
            }
        }
    }

    fun joinOnlineRoom(
        serverBaseUrl: String,
        roomCode: String,
        nickname: String,
        takeoverOffline: Boolean = false,
    ) {
        disconnect()
        _state.value = _state.value.copy(isConnecting = true, errorBanner = null, isTutorial = false)
        scope.launch {
            runCatching {
                val base = serverBaseUrl.trimEnd('/')
                val code = roomCode.trim().uppercase()
                val response = httpClient.post("$base/api/rooms/$code/join") {
                    contentType(ContentType.Application.Json)
                    setBody(JoinRoomRequest(nickname.ifBlank { "新室友" }, takeoverOffline))
                }
                if (!response.status.isSuccess()) {
                    error("房间不存在、已满员或对局已开始")
                }
                val res = response.body<RoomJoinResponse>()
                connectWebSocket(base, res)
            }.onFailure { err ->
                _state.value = _state.value.copy(
                    isConnecting = false,
                    errorBanner = "加入房间失败：${err.message ?: "房间不存在或已开始"}",
                )
            }
        }
    }

    private fun connectWebSocket(httpBase: String, join: RoomJoinResponse) {
        val wsBase = when {
            httpBase.startsWith("https://") -> "wss://" + httpBase.removePrefix("https://")
            httpBase.startsWith("http://") -> "ws://" + httpBase.removePrefix("http://")
            else -> "wss://$httpBase"
        }
        val url = "$wsBase/ws/room/${join.roomCode}?token=${join.sessionToken}"
        wsJob = scope.launch {
            try {
                httpClient.webSocket(urlString = url) {
                    wsSession = this
                    _state.value = _state.value.copy(
                        myPlayerId = join.playerId,
                        isConnecting = false,
                        errorBanner = null,
                        infoBanner = "已进入联机房间 ${join.roomCode}，可点击「复制邀请链接」发给好友加入！",
                    )
                    val pingJob = launch {
                        while (isActive) {
                            delay(20_000)
                            sendPacket(ClientPacket.Ping)
                        }
                    }
                    try {
                        for (frame in incoming) {
                            if (frame is Frame.Text) {
                                val packet = runCatching {
                                    LevelCodec.json.decodeFromString<ServerPacket>(frame.readText())
                                }.getOrNull() ?: continue
                                handleServerPacket(packet)
                            }
                        }
                    } finally {
                        pingJob.cancel()
                    }
                }
            } catch (e: Exception) {
                if (e !is CancellationException) {
                    _state.value = _state.value.copy(
                        isConnecting = false,
                        errorBanner = "联机连接中断：${e.message ?: "请检查网络后重试"}",
                    )
                }
            } finally {
                wsSession = null
            }
        }
    }

    private fun handleServerPacket(packet: ServerPacket) {
        when (packet) {
            ServerPacket.Pong -> Unit
            is ServerPacket.Snapshot -> {
                val hadView = _state.value.view != null
                val burst = if (hadView) extractNewReactionBurst(packet.view) else {
                    seedSeenReactions(packet.view)
                    null
                }
                _state.value = _state.value.copy(
                    view = packet.view,
                    previewAction = null,
                    errorBanner = null,
                    reactionBurst = burst ?: _state.value.reactionBurst,
                )
                if (burst != null) scheduleReactionBurstDismiss(burst.id)
            }
            is ServerPacket.EmoteBroadcast -> {
                pushFloatingEmote(packet.playerId, packet.nickname, packet.emote)
            }
            is ServerPacket.ErrorNotice -> {
                _state.value = _state.value.copy(errorBanner = packet.message)
            }
        }
    }

    fun setPreviewAction(action: PlayerAction?) {
        _state.value = _state.value.copy(previewAction = action, errorBanner = null)
    }

    fun showInfo(msg: String) {
        _state.value = _state.value.copy(infoBanner = msg)
    }

    fun clearBanners() {
        _state.value = _state.value.copy(errorBanner = null, infoBanner = null)
    }

    fun startOnlineMatch() = sendPacket(ClientPacket.StartGame)

    fun toggleReady(ready: Boolean) = sendPacket(ClientPacket.SetReady(ready))

    fun confirmPreviewAction() {
        val action = _state.value.previewAction ?: return
        submitAction(action)
    }

    fun submitAction(action: PlayerAction) {
        if (_state.value.isTutorial) {
            val st = tutorialState ?: return
            when (val out = MatchEngine.submitAction(st, tutorialHumanId, action)) {
                is EngineOutcome.Ok -> {
                    applyTutorialState(out.state)
                    driveTutorialAiIfNeeded()
                }
                is EngineOutcome.Rejected -> {
                    _state.value = _state.value.copy(errorBanner = out.reason)
                }
            }
            return
        }
        val v = _state.value.view?.version ?: return
        sendPacket(ClientPacket.PerformAction(v, action))
    }

    fun submitFeedback(reaction: ReactionType) {
        if (_state.value.isTutorial) {
            val st = tutorialState ?: return
            when (val out = MatchEngine.submitReaction(st, tutorialHumanId, reaction)) {
                is EngineOutcome.Ok -> {
                    applyTutorialState(out.state)
                    driveTutorialAiIfNeeded()
                }
                is EngineOutcome.Rejected -> {
                    _state.value = _state.value.copy(errorBanner = out.reason)
                }
            }
            return
        }
        val v = _state.value.view?.version ?: return
        sendPacket(ClientPacket.SubmitFeedback(v, reaction))
    }

    fun submitMilestoneShare(conditionId: String, targetPlayerId: String?) {
        if (_state.value.isTutorial) {
            val st = tutorialState ?: return
            when (val out = MatchEngine.submitMilestoneShare(st, tutorialHumanId, conditionId, targetPlayerId)) {
                is EngineOutcome.Ok -> {
                    applyTutorialState(out.state, info = "你公开了 1 条心愿！奶油助教也在准备分享 TA 的秘密心愿...")
                    driveTutorialAiIfNeeded()
                }
                is EngineOutcome.Rejected -> {
                    _state.value = _state.value.copy(errorBanner = out.reason)
                }
            }
            return
        }
        val v = _state.value.view?.version ?: return
        sendPacket(ClientPacket.SubmitMilestoneShare(v, conditionId, targetPlayerId))
    }

    fun forceSkipIdle(targetPlayerId: String) {
        val v = _state.value.view?.version ?: return
        sendPacket(ClientPacket.ForceSkipIdle(v, targetPlayerId))
    }

    fun sendEmote(emote: QuickEmote) {
        if (_state.value.isTutorial) {
            val nick = tutorialState?.players?.firstOrNull { it.playerId == tutorialHumanId }?.nickname ?: "我"
            pushFloatingEmote(tutorialHumanId, nick, emote)
            return
        }
        sendPacket(ClientPacket.SendEmote(emote))
    }

    private fun pushFloatingEmote(playerId: String, nickname: String, emote: QuickEmote) {
        val eid = nextEventId++
        val item = FloatingEmoteEvent(
            id = eid,
            playerId = playerId,
            nickname = nickname,
            emote = emote,
            lane = (eid % 3).toInt(),
        )
        _state.value = _state.value.copy(
            emoteFeed = (_state.value.emoteFeed + item).takeLast(8),
        )
        scope.launch {
            delay(4_200)
            _state.value = _state.value.copy(
                emoteFeed = _state.value.emoteFeed.filterNot { it.id == eid },
            )
        }
    }

    private fun seedSeenReactions(view: ProjectedPlayerView) {
        seenHistoryReactionKeys.clear()
        view.history.forEachIndexed { idx, entry ->
            entry.reactions.keys.forEach { responderId ->
                seenHistoryReactionKeys.add("${idx}_${entry.round}_${entry.actorId}_$responderId")
            }
        }
    }

    private fun extractNewReactionBurst(view: ProjectedPlayerView): ReactionBurstEvent? {
        if (view.history.isEmpty()) {
            seenHistoryReactionKeys.clear()
            return null
        }
        val idx = view.history.lastIndex
        val latest = view.history[idx]
        val playerNames = view.players.associate { it.playerId to it.nickname }
        val newlyArrived = mutableListOf<ReactionBurstItem>()
        for ((responderId, reaction) in latest.reactions) {
            val key = "${idx}_${latest.round}_${latest.actorId}_$responderId"
            if (seenHistoryReactionKeys.add(key)) {
                newlyArrived += ReactionBurstItem(
                    responderId = responderId,
                    responderName = playerNames[responderId] ?: "室友",
                    reaction = reaction,
                )
            }
        }
        // Also mark any older entries as seen to avoid stale pops after reconnect
        for (i in 0 until idx) {
            val e = view.history[i]
            e.reactions.keys.forEach { rid ->
                seenHistoryReactionKeys.add("${i}_${e.round}_${e.actorId}_$rid")
            }
        }
        if (newlyArrived.isEmpty()) return null
        val allOnLatest = latest.reactions.map { (rid, r) ->
            ReactionBurstItem(
                responderId = rid,
                responderName = playerNames[rid] ?: "室友",
                reaction = r,
            )
        }
        return ReactionBurstEvent(
            id = nextEventId++,
            round = latest.round,
            actorName = latest.actorName,
            actionSummary = latest.action.describeZh(),
            items = allOnLatest,
        )
    }

    private fun scheduleReactionBurstDismiss(burstId: Long) {
        reactionBurstDismissJob?.cancel()
        reactionBurstDismissJob = scope.launch {
            delay(3_600)
            if (_state.value.reactionBurst?.id == burstId) {
                _state.value = _state.value.copy(reactionBurst = null)
            }
        }
    }

    private fun applyTutorialState(next: ServerMatchState, info: String? = null) {
        tutorialState = next
        if (next.phase == GamePhase.VICTORY) {
            saveLocalStorage(TUTORIAL_DONE_STORAGE_KEY, "1")
        }
        val projected = StateProjector.projectFor(next, tutorialHumanId)
        val burst = extractNewReactionBurst(projected)
        _state.value = _state.value.copy(
            view = projected,
            previewAction = null,
            errorBanner = null,
            infoBanner = info ?: _state.value.infoBanner,
            reactionBurst = burst ?: _state.value.reactionBurst,
            aiThinking = false,
        )
        if (burst != null) scheduleReactionBurstDismiss(burst.id)
    }

    private fun driveTutorialAiIfNeeded() {
        tutorialAiJob?.cancel()
        tutorialAiJob = scope.launch {
            while (isActive) {
                val st = tutorialState ?: break
                when (st.phase) {
                    GamePhase.AWAITING_FEEDBACK -> {
                        val actorId = st.activePlayer?.playerId
                        if (actorId == tutorialHumanId && tutorialAiId !in st.pendingReactions) {
                            _state.value = _state.value.copy(aiThinking = true)
                            delay(650)
                            val reaction = TutorialAiRoommate.chooseReaction(st, tutorialAiId)
                            val out = MatchEngine.submitReaction(st, tutorialAiId, reaction)
                            if (out is EngineOutcome.Ok) {
                                val hint = when (reaction) {
                                    ReactionType.LOVE -> "奶油助教给了【心动】！说明你刚才那步正好帮到了 TA。"
                                    ReactionType.FROWN -> "奶油助教给了【皱眉】！说明你刚才那步触犯了 TA 的某条心愿。"
                                    ReactionType.NEUTRAL -> "奶油助教给了【无感】，说明刚才的改动不影响 TA 的心愿。"
                                }
                                applyTutorialState(out.state, info = hint)
                                continue
                            }
                        }
                        break
                    }

                    GamePhase.PLAYING_ACTION -> {
                        if (st.activePlayer?.playerId == tutorialAiId) {
                            _state.value = _state.value.copy(aiThinking = true)
                            delay(750)
                            val aiAction = TutorialAiRoommate.chooseAction(st, tutorialAiId)
                            val out = MatchEngine.submitAction(st, tutorialAiId, aiAction)
                            if (out is EngineOutcome.Ok) {
                                val msg = "奶油助教行动：${aiAction.describeZh()}"
                                applyTutorialState(out.state, info = msg)
                                if (out.state.phase == GamePhase.MILESTONE_SHARE) continue
                            }
                        }
                        break
                    }

                    GamePhase.MILESTONE_SHARE -> {
                        if (tutorialAiId !in st.milestoneSubmittedPlayerIds) {
                            _state.value = _state.value.copy(aiThinking = true)
                            delay(600)
                            val cid = TutorialAiRoommate.chooseMilestoneConditionId(st, tutorialAiId) ?: break
                            val out = MatchEngine.submitMilestoneShare(st, tutorialAiId, cid, null)
                            if (out is EngineOutcome.Ok) {
                                applyTutorialState(
                                    out.state,
                                    info = "心愿分享完成！奶油助教公开了 1 条心愿，快在右侧「已知心愿」悬停查看吧！",
                                )
                                continue
                            }
                        }
                        break
                    }

                    else -> break
                }
            }
            _state.value = _state.value.copy(aiThinking = false)
        }
    }

    fun disconnect() {
        wsJob?.cancel()
        wsJob = null
        wsSession = null
        tutorialAiJob?.cancel()
        tutorialAiJob = null
        tutorialState = null
        reactionBurstDismissJob?.cancel()
        reactionBurstDismissJob = null
        seenHistoryReactionKeys.clear()
        _state.value = SessionUiState()
    }

    private fun sendPacket(packet: ClientPacket) {
        val session = wsSession ?: return
        scope.launch {
            runCatching {
                val text = LevelCodec.json.encodeToString<ClientPacket>(packet)
                session.send(Frame.Text(text))
            }
        }
    }
}
