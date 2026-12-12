package app.samedream.protocol

import app.samedream.core.engine.ProjectedPlayerView
import app.samedream.core.level.LevelMeta
import app.samedream.core.level.LevelPackV1
import app.samedream.core.model.PlayerAction
import app.samedream.core.model.QuickEmote
import app.samedream.core.model.ReactionType
import app.samedream.core.solver.LevelValidationReport
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class CreateRoomRequest(
    val nickname: String,
    val presetLevelId: String? = null,
    val communityLevelCode: String? = null,
    val customLevel: LevelPackV1? = null,
    val turnTimeoutSec: Int? = null,
)

@Serializable
data class RoomJoinResponse(
    val roomCode: String,
    val playerId: String,
    val sessionToken: String,
    val invitePath: String,
)

@Serializable
data class JoinRoomRequest(
    val nickname: String,
    val takeoverOfflineSeat: Boolean = false,
)

@Serializable
data class CommunityLevelSummary(
    val levelCode: String,
    val meta: LevelMeta,
    val playCount: Int = 0,
    val clearCount: Int = 0,
    val likes: Int = 0,
    val createdAtEpochMs: Long = 0L,
)

@Serializable
data class PublishLevelRequest(
    val level: LevelPackV1,
)

@Serializable
data class PublishLevelResponse(
    val levelCode: String,
    val editKey: String,
    val validation: LevelValidationReport,
)

@Serializable
data class GlobalStats(
    val pageViews: Long = 0L,
    val totalMatches: Long = 0L,
    val agentVisits: Long = 0L,
)

@Serializable
data class StatsEventRequest(
    val event: String,
)

@Serializable
sealed interface ClientPacket {
    @Serializable
    @SerialName("PING")
    data object Ping : ClientPacket

    @Serializable
    @SerialName("SET_READY")
    data class SetReady(val ready: Boolean) : ClientPacket

    @Serializable
    @SerialName("CHANGE_LEVEL")
    data class ChangeLevel(
        val presetLevelId: String? = null,
        val communityLevelCode: String? = null,
        val customLevel: LevelPackV1? = null,
    ) : ClientPacket

    @Serializable
    @SerialName("START_GAME")
    data object StartGame : ClientPacket

    @Serializable
    @SerialName("PERFORM_ACTION")
    data class PerformAction(
        val expectedVersion: Long,
        val action: PlayerAction,
    ) : ClientPacket

    @Serializable
    @SerialName("SUBMIT_FEEDBACK")
    data class SubmitFeedback(
        val expectedVersion: Long,
        val reaction: ReactionType,
    ) : ClientPacket

    @Serializable
    @SerialName("SUBMIT_MILESTONE_SHARE")
    data class SubmitMilestoneShare(
        val expectedVersion: Long,
        val conditionId: String,
        val targetPlayerId: String? = null,
    ) : ClientPacket

    @Serializable
    @SerialName("FORCE_SKIP_IDLE")
    data class ForceSkipIdle(
        val expectedVersion: Long,
        val targetPlayerId: String,
    ) : ClientPacket

    @Serializable
    @SerialName("SEND_EMOTE")
    data class SendEmote(val emote: QuickEmote) : ClientPacket
}

@Serializable
sealed interface ServerPacket {
    @Serializable
    @SerialName("PONG")
    data object Pong : ServerPacket

    @Serializable
    @SerialName("SNAPSHOT")
    data class Snapshot(val view: ProjectedPlayerView) : ServerPacket

    @Serializable
    @SerialName("EMOTE_BROADCAST")
    data class EmoteBroadcast(
        val playerId: String,
        val nickname: String,
        val emote: QuickEmote,
    ) : ServerPacket

    @Serializable
    @SerialName("ERROR")
    data class ErrorNotice(
        val code: String,
        val message: String,
    ) : ServerPacket
}
