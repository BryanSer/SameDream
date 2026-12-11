package app.samedream.core.engine

import app.samedream.core.condition.ConditionEvalTrace
import app.samedream.core.condition.ConditionEvaluator
import app.samedream.core.condition.ConditionSpec
import app.samedream.core.condition.ConditionVisibility
import app.samedream.core.level.LevelPackV1
import app.samedream.core.model.*
import kotlinx.serialization.Serializable

@Serializable
data class TurnHistoryEntry(
    val round: Int,
    val actorId: String,
    val actorName: String,
    val action: PlayerAction,
    val reactions: Map<String, ReactionType> = emptyMap(),
)

data class ServerPlayerSlot(
    val playerId: String,
    val nickname: String,
    val seatIndex: Int,
    val isReady: Boolean = false,
    val isConnected: Boolean = true,
    val secretConditions: List<ConditionSpec> = emptyList(),
)

/**
 * Full authoritative server-side match state. NEVER sent directly to clients.
 * Always projected per player via [StateProjector.projectFor].
 */
data class ServerMatchState(
    val roomCode: String,
    val version: Long = 1L,
    val hostPlayerId: String,
    val level: LevelPackV1,
    val phase: GamePhase = GamePhase.LOBBY,
    val players: List<ServerPlayerSlot> = emptyList(),
    val house: HouseState = level.initialHouse,
    val prevHouse: HouseState? = null,
    val round: Int = 1,
    val activeSeatIndex: Int = 0,
    val turnTimeoutSec: Int? = null,
    val remainingHeartTokens: Int = initialHeartTokens(level.victoryConfig.milestone),
    val pendingAction: PlayerAction? = null,
    val pendingReactions: Map<String, ReactionType> = emptyMap(),
    /** 2P Heart-to-Heart publicly revealed condition IDs. */
    val publiclyRevealedConditionIds: Set<String> = emptySet(),
    /**
     * 3-4P House Meeting private Little Condition Note sharing table:
     * ownerConditionId -> currently held recipientPlayerId (can be recalled and re-handed in later meetings!).
     */
    val privateNoteHolder: Map<String, String> = emptyMap(),
    /** Players who have already completed their share selection in the current MILESTONE_SHARE phase. */
    val milestoneSubmittedPlayerIds: Set<String> = emptySet(),
    val history: List<TurnHistoryEntry> = emptyList(),
) {
    val activePlayer: ServerPlayerSlot?
        get() = players.firstOrNull { it.seatIndex == activeSeatIndex }

    fun isPlayerFulfilled(playerId: String): Boolean {
        val p = players.firstOrNull { it.playerId == playerId } ?: return false
        return p.secretConditions.isNotEmpty() && p.secretConditions.all { ConditionEvaluator.isSatisfied(house, it) }
    }

    fun allPlayersFulfilled(): Boolean =
        players.isNotEmpty() && players.all { isPlayerFulfilled(it.playerId) }

    companion object {
        fun initialHeartTokens(milestone: MilestoneConfig): Int = when (milestone) {
            is MilestoneConfig.HeartToHeart -> milestone.rounds.size
            is MilestoneConfig.HouseMeeting -> milestone.heartTokens
        }
    }
}

sealed interface EngineOutcome {
    data class Ok(val state: ServerMatchState) : EngineOutcome
    data class Rejected(val reason: String) : EngineOutcome
}

object MatchEngine {

    fun startMatch(state: ServerMatchState): EngineOutcome {
        if (state.phase != GamePhase.LOBBY && state.phase != GamePhase.VICTORY && state.phase != GamePhase.DEFEAT) {
            return EngineOutcome.Rejected("当前状态无法开始对局")
        }
        val count = state.players.size
        if (count !in state.level.meta.minPlayers..state.level.meta.maxPlayers) {
            return EngineOutcome.Rejected("当前人数为 $count，该关卡需要 ${state.level.meta.minPlayers}-${state.level.meta.maxPlayers} 人")
        }
        val resolvedConditions = state.level.resolveSeatConditions(count)
        val assignedPlayers = state.players
            .sortedBy { it.seatIndex }
            .mapIndexed { idx, slot ->
                slot.copy(seatIndex = idx, secretConditions = resolvedConditions[idx])
            }
        val next = state.copy(
            version = state.version + 1,
            phase = GamePhase.PLAYING_ACTION,
            players = assignedPlayers,
            house = state.level.initialHouse,
            prevHouse = null,
            round = 1,
            activeSeatIndex = 0,
            remainingHeartTokens = ServerMatchState.initialHeartTokens(state.level.victoryConfig.milestone),
            pendingAction = null,
            pendingReactions = emptyMap(),
            publiclyRevealedConditionIds = emptySet(),
            privateNoteHolder = emptyMap(),
            milestoneSubmittedPlayerIds = emptySet(),
            history = emptyList(),
        )
        return EngineOutcome.Ok(next)
    }

    fun submitAction(state: ServerMatchState, playerId: String, action: PlayerAction): EngineOutcome {
        if (state.phase != GamePhase.PLAYING_ACTION) {
            return EngineOutcome.Rejected("当前不是行动阶段")
        }
        val actor = state.activePlayer ?: return EngineOutcome.Rejected("找不到当前行动玩家")
        if (actor.playerId != playerId) {
            return EngineOutcome.Rejected("还未轮到你行动")
        }
        if (action.kind !in state.level.victoryConfig.allowedActions) {
            return EngineOutcome.Rejected("本关卡禁止执行该类操作")
        }

        val validationErr = validateAction(state, actor.playerId, action)
        if (validationErr != null) return EngineOutcome.Rejected(validationErr)

        val newHouse = state.house.applyAction(action)
        val entry = TurnHistoryEntry(
            round = state.round,
            actorId = actor.playerId,
            actorName = actor.nickname,
            action = action,
        )

        val afterAction = state.copy(
            version = state.version + 1,
            prevHouse = state.house,
            house = newHouse,
            pendingAction = action,
            pendingReactions = emptyMap(),
            history = state.history + entry,
        )

        // Pass skips reaction collection and proceeds directly to end-of-turn checks
        if (action is PlayerAction.Pass) {
            return EngineOutcome.Ok(advanceAfterTurn(afterAction))
        }

        // Wait for all other players to submit qualitative feedback
        return EngineOutcome.Ok(afterAction.copy(phase = GamePhase.AWAITING_FEEDBACK))
    }

    fun submitReaction(state: ServerMatchState, playerId: String, reaction: ReactionType): EngineOutcome {
        if (state.phase != GamePhase.AWAITING_FEEDBACK) {
            return EngineOutcome.Rejected("当前不是反馈阶段")
        }
        val actor = state.activePlayer ?: return EngineOutcome.Rejected("缺少当前行动者")
        if (actor.playerId == playerId) {
            return EngineOutcome.Rejected("行动者本人无需给自己打分")
        }
        if (state.players.none { it.playerId == playerId }) {
            return EngineOutcome.Rejected("你不在该房间中")
        }

        val updatedReactions = state.pendingReactions + (playerId to reaction)
        val expectedResponders = state.players.filter { it.playerId != actor.playerId }.map { it.playerId }.toSet()
        val updatedHistory = state.history.dropLast(1) + state.history.last().copy(reactions = updatedReactions)

        val next = state.copy(
            version = state.version + 1,
            pendingReactions = updatedReactions,
            history = updatedHistory,
        )
        return if (updatedReactions.keys.containsAll(expectedResponders)) {
            EngineOutcome.Ok(advanceAfterTurn(next))
        } else {
            EngineOutcome.Ok(next)
        }
    }

    /** Host/majority skip for an idle player during AWAITING_FEEDBACK (defaults to NEUTRAL) or PLAYING_ACTION. */
    fun forceSkipIdle(state: ServerMatchState, targetPlayerId: String): EngineOutcome {
        return when (state.phase) {
            GamePhase.AWAITING_FEEDBACK -> submitReaction(state, targetPlayerId, ReactionType.NEUTRAL)
            GamePhase.PLAYING_ACTION -> {
                if (state.activePlayer?.playerId != targetPlayerId) {
                    EngineOutcome.Rejected("目标玩家并非当前行动者")
                } else {
                    val skipped = state.copy(version = state.version + 1)
                    EngineOutcome.Ok(advanceAfterTurn(skipped))
                }
            }
            else -> EngineOutcome.Rejected("当前阶段无需跳过")
        }
    }

    /**
     * Milestone sharing:
     * - 2P HeartToHeart: reveals [conditionId] publicly to partner.
     * - 3-4P HouseMeeting: privately hands [conditionId] (a Little Condition Note) to [targetPlayerId],
     *   replacing any previous holder of that same note (supporting recall & re-pass in later meetings).
     */
    fun submitMilestoneShare(
        state: ServerMatchState,
        playerId: String,
        conditionId: String,
        targetPlayerId: String?,
    ): EngineOutcome {
        if (state.phase != GamePhase.MILESTONE_SHARE) {
            return EngineOutcome.Rejected("当前不在心愿分享/室友例会阶段")
        }
        val player = state.players.firstOrNull { it.playerId == playerId }
            ?: return EngineOutcome.Rejected("玩家不存在")
        if (player.secretConditions.none { it.id == conditionId }) {
            return EngineOutcome.Rejected("只能分享你自己的心愿小纸条")
        }

        var nextPublic = state.publiclyRevealedConditionIds
        var nextPrivate = state.privateNoteHolder

        when (state.level.victoryConfig.milestone) {
            is MilestoneConfig.HeartToHeart -> {
                nextPublic = nextPublic + conditionId
            }
            is MilestoneConfig.HouseMeeting -> {
                val recipient = targetPlayerId
                    ?: return EngineOutcome.Rejected("室友例会必须指定一位接收小纸条的队友")
                if (recipient == playerId || state.players.none { it.playerId == recipient }) {
                    return EngineOutcome.Rejected("接收队友不合法")
                }
                nextPrivate = nextPrivate + (conditionId to recipient)
            }
        }

        val submitted = state.milestoneSubmittedPlayerIds + playerId
        val allSubmitted = submitted.containsAll(state.players.map { it.playerId })

        val next = state.copy(
            version = state.version + 1,
            publiclyRevealedConditionIds = nextPublic,
            privateNoteHolder = nextPrivate,
            milestoneSubmittedPlayerIds = if (allSubmitted) emptySet() else submitted,
            remainingHeartTokens = if (allSubmitted) (state.remainingHeartTokens - 1).coerceAtLeast(0) else state.remainingHeartTokens,
            phase = if (allSubmitted) GamePhase.PLAYING_ACTION else GamePhase.MILESTONE_SHARE,
        )
        return EngineOutcome.Ok(next)
    }

    private fun validateAction(state: ServerMatchState, playerId: String, action: PlayerAction): String? = when (action) {
        is PlayerAction.AddItem -> {
            when {
                !FurnitureCatalog.isValid(action.item) -> "图鉴中不存在该颜色与风格组合的家具"
                state.house[action.room][action.item.type] != null -> "目标位置已有物品，请使用「更换」"
                else -> null
            }
        }
        is PlayerAction.RemoveItem -> {
            val existing = state.house[action.room][action.slot]
            when {
                existing == null -> "目标位置为空，无法撤走"
                existing.isGift -> "礼物家具不能撤走，只能挪到其他房间！"
                else -> null
            }
        }
        is PlayerAction.SwapItem -> {
            val existing = state.house[action.room][action.newItem.type]
            when {
                !FurnitureCatalog.isValid(action.newItem) -> "图鉴中不存在该颜色与风格组合的家具"
                existing == null -> "目标位置为空，请使用「添置」"
                existing.isGift -> "礼物家具不能被替换，只能挪到其他房间！"
                existing.sameAppearance(action.newItem) -> "更换的新物品不能与原物品完全相同"
                else -> null
            }
        }
        is PlayerAction.PaintWall -> {
            if (state.house[action.room].wallColor == action.newColor) "墙面已经是该颜色" else null
        }
        is PlayerAction.MoveGift -> {
            val existing = state.house[action.fromRoom][action.slot]
            when {
                existing == null || !existing.isGift -> "该位置没有可移动的礼物家具"
                action.fromRoom == action.toRoom -> "请选择另一个房间来摆放礼物"
                state.house[action.toRoom][action.slot] != null -> "${action.toRoom.zhLabel}的${action.slot.zhLabel}位置已被占用，请先腾出空位"
                else -> null
            }
        }
        is PlayerAction.LoadToCar -> {
            val sr = state.level.victoryConfig.specialRules
            val existing = state.house[action.fromRoom][action.slot]
            val cap = if (action.zone == CarZone.CABIN) sr.carCabinCapacity else sr.carRoofCapacity
            when {
                !sr.enableCar -> "本关卡未开启搬家车规则"
                existing == null -> "目标位置没有可装车的家具"
                state.house.carItems(action.zone).size >= cap -> "${action.zone.zhLabel}已满（最多 $cap 件）"
                else -> null
            }
        }
        is PlayerAction.UnloadFromCar -> {
            val sr = state.level.victoryConfig.specialRules
            val item = state.house.carItems(action.zone).getOrNull(action.index)
            when {
                !sr.enableCar -> "本关卡未开启搬家车规则"
                item == null -> "搬家车对应位置为空"
                state.house[action.toRoom][item.type] != null -> "${action.toRoom.zhLabel}的${item.type.zhLabel}位置已被占用"
                else -> null
            }
        }
        is PlayerAction.MoveChild -> {
            val sr = state.level.victoryConfig.specialRules
            when {
                !sr.enableChild -> "本关卡未开启孩童规则"
                state.house.childRoom == action.toRoom -> "小萌娃已经在${action.toRoom.zhLabel}里了"
                else -> null
            }
        }
        PlayerAction.Pass -> {
            when {
                !state.level.victoryConfig.allowPassWhenFulfilled -> "本关卡不允许静观跳过"
                !state.isPlayerFulfilled(playerId) -> "只有当你的全部心愿均已达成时才能选择「静观」"
                else -> null
            }
        }
    }

    private fun advanceAfterTurn(state: ServerMatchState): ServerMatchState {
        if (state.allPlayersFulfilled()) {
            return state.copy(phase = GamePhase.VICTORY, pendingAction = null, pendingReactions = emptyMap())
        }
        if (state.round >= state.level.victoryConfig.maxRounds) {
            return state.copy(phase = GamePhase.DEFEAT, pendingAction = null, pendingReactions = emptyMap())
        }

        // Child rule: if periodic wandering is configured, little kid playfully wanders to the next room clockwise
        val sr = state.level.victoryConfig.specialRules
        val houseAfterEvents = if (
            sr.enableChild &&
            sr.childWanderInterval > 0 &&
            state.round % sr.childWanderInterval == 0 &&
            state.house.childRoom != null
        ) {
            state.house.copy(childRoom = state.house.childRoom.nextClockwise())
        } else {
            state.house
        }
        val stateAfterEvents = if (houseAfterEvents != state.house) {
            state.copy(prevHouse = state.house, house = houseAfterEvents)
        } else state

        if (stateAfterEvents.allPlayersFulfilled()) {
            return stateAfterEvents.copy(phase = GamePhase.VICTORY, pendingAction = null, pendingReactions = emptyMap())
        }

        val triggerMilestone = shouldTriggerMilestone(stateAfterEvents)
        val nextRound = stateAfterEvents.round + 1
        val nextSeat = (stateAfterEvents.activeSeatIndex + 1) % stateAfterEvents.players.size

        return stateAfterEvents.copy(
            round = nextRound,
            activeSeatIndex = nextSeat,
            pendingAction = null,
            pendingReactions = emptyMap(),
            milestoneSubmittedPlayerIds = emptySet(),
            phase = if (triggerMilestone) GamePhase.MILESTONE_SHARE else GamePhase.PLAYING_ACTION,
        )
    }

    private fun shouldTriggerMilestone(state: ServerMatchState): Boolean {
        if (state.remainingHeartTokens <= 0) return false
        return when (val m = state.level.victoryConfig.milestone) {
            is MilestoneConfig.HeartToHeart -> state.round in m.rounds
            is MilestoneConfig.HouseMeeting -> state.round % m.intervalRounds == 0
        }
    }
}

@Serializable
data class ProjectedPlayerInfo(
    val playerId: String,
    val nickname: String,
    val seatIndex: Int,
    val isReady: Boolean,
    val isConnected: Boolean,
    val isFulfilled: Boolean,
    val hasSubmittedFeedback: Boolean,
    val hasSubmittedMilestone: Boolean,
    val totalConditionCount: Int,
)

@Serializable
data class ProjectedPostGameCard(
    val playerId: String,
    val nickname: String,
    val conditions: List<ConditionEvalTrace>,
)

/**
 * Zero-Leak Privacy Projection for a single player [viewerId].
 * Guarantees unrevealed secret conditions of other players NEVER leave the server.
 */
@Serializable
data class ProjectedPlayerView(
    val roomCode: String,
    val version: Long,
    val hostPlayerId: String,
    val levelMeta: app.samedream.core.level.LevelMeta,
    val victoryConfig: VictoryConfig,
    val phase: GamePhase,
    val round: Int,
    val activeSeatIndex: Int,
    val remainingHeartTokens: Int,
    val turnTimeoutSec: Int?,
    val house: HouseState,
    val players: List<ProjectedPlayerInfo>,
    /** Viewer's own secret conditions evaluated with live status & Hover-to-Highlight targets. */
    val myConditions: List<ConditionEvalTrace>,
    /** Teammates' conditions known to viewer (either Heart-to-Heart public OR House Meeting private notes handed to viewer). */
    val knownTeammateConditions: List<ConditionEvalTrace>,
    /** Map of my conditionId -> recipientPlayerId for notes I currently handed out in House Meeting. */
    val myHandedOutNotes: Map<String, String>,
    val history: List<TurnHistoryEntry>,
    /** Only populated when phase is VICTORY or DEFEAT so everyone can review all cards together. */
    val postGameAllCards: List<ProjectedPostGameCard>? = null,
)

object StateProjector {

    fun projectFor(state: ServerMatchState, viewerId: String): ProjectedPlayerView {
        val viewer = state.players.firstOrNull { it.playerId == viewerId }
        val myTraces = viewer?.secretConditions?.map { spec ->
            ConditionEvaluator.evaluateWithTrace(
                house = state.house,
                prevHouse = state.prevHouse,
                spec = spec,
                ownerPlayerId = viewer.playerId,
                ownerName = viewer.nickname,
                visibility = ConditionVisibility.MY_SECRET,
            )
        } ?: emptyList()

        val knownTeammateTraces = buildList {
            for (other in state.players) {
                if (other.playerId == viewerId) continue
                for (spec in other.secretConditions) {
                    val isPublic = spec.id in state.publiclyRevealedConditionIds
                    val isHandedToMe = state.privateNoteHolder[spec.id] == viewerId
                    if (isPublic || isHandedToMe) {
                        add(
                            ConditionEvaluator.evaluateWithTrace(
                                house = state.house,
                                prevHouse = state.prevHouse,
                                spec = spec,
                                ownerPlayerId = other.playerId,
                                ownerName = other.nickname,
                                visibility = if (isPublic) ConditionVisibility.PUBLIC_REVEALED else ConditionVisibility.PRIVATE_NOTE_RECEIVED,
                            )
                        )
                    }
                }
            }
        }

        val myConditionIds = viewer?.secretConditions?.map { it.id }?.toSet() ?: emptySet()
        val myHandedOut = state.privateNoteHolder.filterKeys { it in myConditionIds }

        val postGame = if (state.phase == GamePhase.VICTORY || state.phase == GamePhase.DEFEAT) {
            state.players.map { p ->
                ProjectedPostGameCard(
                    playerId = p.playerId,
                    nickname = p.nickname,
                    conditions = p.secretConditions.map { spec ->
                        ConditionEvaluator.evaluateWithTrace(
                            house = state.house,
                            prevHouse = null,
                            spec = spec,
                            ownerPlayerId = p.playerId,
                            ownerName = p.nickname,
                            visibility = ConditionVisibility.PUBLIC_REVEALED,
                        )
                    }
                )
            }
        } else null

        return ProjectedPlayerView(
            roomCode = state.roomCode,
            version = state.version,
            hostPlayerId = state.hostPlayerId,
            levelMeta = state.level.meta,
            victoryConfig = state.level.victoryConfig,
            phase = state.phase,
            round = state.round,
            activeSeatIndex = state.activeSeatIndex,
            remainingHeartTokens = state.remainingHeartTokens,
            turnTimeoutSec = state.turnTimeoutSec,
            house = state.house,
            players = state.players.map { p ->
                ProjectedPlayerInfo(
                    playerId = p.playerId,
                    nickname = p.nickname,
                    seatIndex = p.seatIndex,
                    isReady = p.isReady,
                    isConnected = p.isConnected,
                    isFulfilled = state.isPlayerFulfilled(p.playerId),
                    hasSubmittedFeedback = p.playerId in state.pendingReactions,
                    hasSubmittedMilestone = p.playerId in state.milestoneSubmittedPlayerIds,
                    totalConditionCount = p.secretConditions.size,
                )
            },
            myConditions = myTraces,
            knownTeammateConditions = knownTeammateTraces,
            myHandedOutNotes = myHandedOut,
            history = state.history,
            postGameAllCards = postGame,
        )
    }
}
