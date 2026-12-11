@file:OptIn(ExperimentalJsExport::class)

package app.samedream.core.jsbridge

import app.samedream.core.condition.ConditionSpec
import app.samedream.core.engine.*
import app.samedream.core.level.BuiltInLevels
import app.samedream.core.level.LevelCodec
import app.samedream.core.level.LevelPackV1
import app.samedream.core.model.*
import app.samedream.core.solver.LevelSolvabilityChecker
import app.samedream.core.solver.LevelValidationReport
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlin.js.ExperimentalJsExport
import kotlin.js.JsExport

@Serializable
data class SerializablePlayerSlot(
    val playerId: String,
    val nickname: String,
    val seatIndex: Int,
    val isReady: Boolean = false,
    val isConnected: Boolean = true,
    val secretConditions: List<ConditionSpec> = emptyList(),
)

@Serializable
data class SerializableMatchState(
    val roomCode: String,
    val version: Long = 1L,
    val hostPlayerId: String,
    val level: LevelPackV1,
    val phase: GamePhase = GamePhase.LOBBY,
    val players: List<SerializablePlayerSlot> = emptyList(),
    val house: HouseState = level.initialHouse,
    val prevHouse: HouseState? = null,
    val round: Int = 1,
    val activeSeatIndex: Int = 0,
    val turnTimeoutSec: Int? = null,
    val remainingHeartTokens: Int = 3,
    val pendingAction: PlayerAction? = null,
    val pendingReactions: Map<String, ReactionType> = emptyMap(),
    val publiclyRevealedConditionIds: Set<String> = emptySet(),
    val privateNoteHolder: Map<String, String> = emptyMap(),
    val milestoneSubmittedPlayerIds: Set<String> = emptySet(),
    val history: List<TurnHistoryEntry> = emptyList(),
)

private fun SerializableMatchState.toEngine(): ServerMatchState = ServerMatchState(
    roomCode = roomCode,
    version = version,
    hostPlayerId = hostPlayerId,
    level = level,
    phase = phase,
    players = players.map {
        ServerPlayerSlot(it.playerId, it.nickname, it.seatIndex, it.isReady, it.isConnected, it.secretConditions)
    },
    house = house,
    prevHouse = prevHouse,
    round = round,
    activeSeatIndex = activeSeatIndex,
    turnTimeoutSec = turnTimeoutSec,
    remainingHeartTokens = remainingHeartTokens,
    pendingAction = pendingAction,
    pendingReactions = pendingReactions,
    publiclyRevealedConditionIds = publiclyRevealedConditionIds,
    privateNoteHolder = privateNoteHolder,
    milestoneSubmittedPlayerIds = milestoneSubmittedPlayerIds,
    history = history,
)

private fun ServerMatchState.toSerializable(): SerializableMatchState = SerializableMatchState(
    roomCode = roomCode,
    version = version,
    hostPlayerId = hostPlayerId,
    level = level,
    phase = phase,
    players = players.map {
        SerializablePlayerSlot(it.playerId, it.nickname, it.seatIndex, it.isReady, it.isConnected, it.secretConditions)
    },
    house = house,
    prevHouse = prevHouse,
    round = round,
    activeSeatIndex = activeSeatIndex,
    turnTimeoutSec = turnTimeoutSec,
    remainingHeartTokens = remainingHeartTokens,
    pendingAction = pendingAction,
    pendingReactions = pendingReactions,
    publiclyRevealedConditionIds = publiclyRevealedConditionIds,
    privateNoteHolder = privateNoteHolder,
    milestoneSubmittedPlayerIds = milestoneSubmittedPlayerIds,
    history = history,
)

@Serializable
data class BridgeResult(
    val ok: Boolean,
    val stateJson: String? = null,
    val error: String? = null,
)

@Serializable
data class BridgeValidationResult(
    val ok: Boolean,
    val error: String? = null,
    val levelMetaJson: String? = null,
    val report: LevelValidationReport? = null,
)

@JsExport
object SameDreamEngineBridge {

    fun validateLevelJson(levelJson: String): String {
        val decoded = LevelCodec.decodeAndValidate(levelJson)
        if (decoded.isFailure) {
            return LevelCodec.json.encodeToString(
                BridgeValidationResult(ok = false, error = decoded.exceptionOrNull()?.message ?: "关卡格式不合法")
            )
        }
        val pack = decoded.getOrThrow()
        val report = LevelSolvabilityChecker.validateSync(pack)
        val ok = report.isSolvable && !report.alreadySolvedAtStart
        return LevelCodec.json.encodeToString(
            BridgeValidationResult(
                ok = ok,
                error = if (ok) null else report.conflictHints.firstOrNull() ?: "关卡未通过可解性校验",
                levelMetaJson = LevelCodec.json.encodeToString(pack.meta),
                report = report,
            )
        )
    }

    fun listPresetsJson(): String =
        LevelCodec.json.encodeToString(BuiltInLevels.all.map { it.meta })

    fun getPresetLevelJson(levelId: String): String? =
        BuiltInLevels.byId(levelId)?.let { LevelCodec.encode(it) }

    fun createInitialStateJson(
        roomCode: String,
        hostPlayerId: String,
        hostNickname: String,
        presetLevelId: String?,
        customLevelJson: String?,
        turnTimeoutSec: Int?,
    ): String {
        val level = when {
            !customLevelJson.isNullOrBlank() -> LevelCodec.decodeAndValidate(customLevelJson).getOrThrow()
            !presetLevelId.isNullOrBlank() -> BuiltInLevels.byId(presetLevelId) ?: BuiltInLevels.all.first()
            else -> BuiltInLevels.all.first()
        }
        val state = ServerMatchState(
            roomCode = roomCode,
            hostPlayerId = hostPlayerId,
            level = level,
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
        return LevelCodec.json.encodeToString(state.toSerializable())
    }

    fun startMatchJson(stateJson: String): String = runOutcome(stateJson) { st ->
        MatchEngine.startMatch(st)
    }

    fun submitActionJson(stateJson: String, playerId: String, actionJson: String): String = runOutcome(stateJson) { st ->
        val action = LevelCodec.json.decodeFromString<PlayerAction>(actionJson)
        MatchEngine.submitAction(st, playerId, action)
    }

    fun submitReactionJson(stateJson: String, playerId: String, reactionName: String): String = runOutcome(stateJson) { st ->
        val reaction = ReactionType.valueOf(reactionName)
        MatchEngine.submitReaction(st, playerId, reaction)
    }

    fun submitMilestoneShareJson(
        stateJson: String,
        playerId: String,
        conditionId: String,
        targetPlayerId: String?,
    ): String = runOutcome(stateJson) { st ->
        MatchEngine.submitMilestoneShare(st, playerId, conditionId, targetPlayerId)
    }

    fun forceSkipIdleJson(stateJson: String, targetPlayerId: String): String = runOutcome(stateJson) { st ->
        MatchEngine.forceSkipIdle(st, targetPlayerId)
    }

    fun projectForPlayerJson(stateJson: String, viewerId: String): String {
        val st = LevelCodec.json.decodeFromString<SerializableMatchState>(stateJson).toEngine()
        val view = StateProjector.projectFor(st, viewerId)
        return LevelCodec.json.encodeToString(view)
    }

    private fun runOutcome(stateJson: String, block: (ServerMatchState) -> EngineOutcome): String {
        return try {
            val st = LevelCodec.json.decodeFromString<SerializableMatchState>(stateJson).toEngine()
            when (val out = block(st)) {
                is EngineOutcome.Ok -> LevelCodec.json.encodeToString(
                    BridgeResult(ok = true, stateJson = LevelCodec.json.encodeToString(out.state.toSerializable()))
                )
                is EngineOutcome.Rejected -> LevelCodec.json.encodeToString(
                    BridgeResult(ok = false, error = out.reason)
                )
            }
        } catch (e: Throwable) {
            LevelCodec.json.encodeToString(BridgeResult(ok = false, error = e.message ?: "引擎执行错误"))
        }
    }
}
