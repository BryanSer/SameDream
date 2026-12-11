package app.samedream.core.level

import app.samedream.core.condition.ConditionSpec
import app.samedream.core.model.FurnitureCatalog
import app.samedream.core.model.HouseState
import app.samedream.core.model.RoomId
import app.samedream.core.model.VictoryConfig
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class LevelMeta(
    val levelId: String,
    val title: String,
    val author: String = "Same Dream",
    val description: String = "",
    val minPlayers: Int = 2,
    val maxPlayers: Int = 2,
    val difficulty: Int = 1,
    val tags: List<String> = emptyList(),
)

@Serializable
data class PlayerSeatConfig(
    val seatIndex: Int,
    val roleName: String,
    val conditions: List<ConditionSpec>,
)

/**
 * Standard v1 Level Pack format supporting both 2-player campaign scenarios and
 * 3-4 player House Meeting scenarios (where seat 3's little condition notes can be
 * distributed across seats 0..2 via [threePlayerOverflowMap] when playing with 3 players).
 */
@Serializable
data class LevelPackV1(
    val schemaVersion: Int = 1,
    val meta: LevelMeta,
    val victoryConfig: VictoryConfig = VictoryConfig(),
    val initialHouse: HouseState = HouseState.defaultEmpty(),
    val players: List<PlayerSeatConfig>,
    /** Maps conditionId from seatIndex=3 -> target seatIndex in 0..2 when activePlayerCount == 3. */
    val threePlayerOverflowMap: Map<String, Int> = emptyMap(),
) {
    /**
     * Resolves the exact list of conditions each active seat must satisfy for [activePlayerCount].
     * Strictly honors the official 3-player overflow rule where the 4th seat's little notes
     * are merged into the 3 active players' secret conditions.
     */
    fun resolveSeatConditions(activePlayerCount: Int): List<List<ConditionSpec>> {
        require(activePlayerCount in meta.minPlayers..meta.maxPlayers) {
            "关卡【${meta.title}】仅支持 ${meta.minPlayers}-${meta.maxPlayers} 人游玩，当前为 $activePlayerCount 人"
        }
        val sorted = players.sortedBy { it.seatIndex }
        if (activePlayerCount == sorted.size) {
            return sorted.map { it.conditions }
        }
        if (activePlayerCount == 3 && sorted.size == 4) {
            val base = List(3) { idx -> sorted[idx].conditions.toMutableList() }
            val seat4 = sorted[3].conditions
            seat4.forEachIndexed { idx, cond ->
                val targetSeat = (threePlayerOverflowMap[cond.id] ?: (idx % 3)).coerceIn(0, 2)
                base[targetSeat] += cond
            }
            return base
        }
        error("Unsupported player mapping: active=$activePlayerCount, seats=${sorted.size}")
    }
}

object LevelCodec {
    val json: Json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
        classDiscriminator = "type"
    }

    private const val MAX_JSON_BYTES = 32 * 1024
    private const val MAX_CONDITIONS_PER_SEAT = 8

    fun encode(level: LevelPackV1): String = json.encodeToString(level)

    fun decodeAndValidate(rawJson: String): Result<LevelPackV1> = runCatching {
        require(rawJson.encodeToByteArray().size <= MAX_JSON_BYTES) { "关卡代码超出 32KB 大小限制" }
        val pack = json.decodeFromString<LevelPackV1>(rawJson)
        require(pack.schemaVersion == 1) { "不支持的关卡版本号: ${pack.schemaVersion}" }
        require(pack.meta.title.isNotBlank()) { "关卡标题不能为空" }
        require(pack.players.size in 2..4) { "玩家人数必须在 2 到 4 人之间" }
        require(pack.meta.minPlayers in 2..pack.players.size) { "最少人数设置不合法" }
        require(pack.meta.maxPlayers == pack.players.size) { "最多人数需与角色数一致" }
        require(pack.victoryConfig.maxRounds in 5..60) { "最大回合数需在 5..60 之间" }
        val allIds = mutableSetOf<String>()
        for (seat in pack.players) {
            require(seat.conditions.isNotEmpty() && seat.conditions.size <= MAX_CONDITIONS_PER_SEAT) {
                "每位玩家需配置 1..$MAX_CONDITIONS_PER_SEAT 条心愿条件"
            }
            for (c in seat.conditions) {
                require(allIds.add(c.id)) { "条件 ID 重复: ${c.id}" }
            }
        }
        // Normalize any legacy imported house items to the canonical 12-item non-orthogonal FurnitureCatalog
        val normalizedRooms = RoomId.entries.associateWith { r ->
            val rs = pack.initialHouse[r]
            rs.copy(
                lamp = rs.lamp?.let(FurnitureCatalog::normalize),
                wallHanging = rs.wallHanging?.let(FurnitureCatalog::normalize),
                curio = rs.curio?.let(FurnitureCatalog::normalize),
            )
        }
        pack.copy(
            initialHouse = pack.initialHouse.copy(
                rooms = normalizedRooms,
                carCabin = pack.initialHouse.carCabin.map(FurnitureCatalog::normalize),
                carRoof = pack.initialHouse.carRoof.map(FurnitureCatalog::normalize),
            )
        )
    }
}
