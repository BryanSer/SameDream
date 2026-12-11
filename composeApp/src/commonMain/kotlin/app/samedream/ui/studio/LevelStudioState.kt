package app.samedream.ui.studio

import app.samedream.core.condition.*
import app.samedream.core.level.*
import app.samedream.core.model.*
import app.samedream.core.solver.LevelValidationReport
import app.samedream.ui.platform.loadLocalStorage
import app.samedream.ui.platform.saveLocalStorage
import kotlinx.serialization.encodeToString
import kotlin.random.Random

enum class StudioTab(val label: String, val shortLabel: String) {
    RULES("基础与规则", "基础"),
    HOUSE("初始装修", "装修"),
    CONDITIONS("室友心愿", "心愿"),
    SHARE("验关与发布", "发布"),
    JSON("关卡代码", "代码"),
}

enum class BoardViewMode(val label: String) {
    INITIAL_HOUSE("初始格局"),
    SAMPLE_SOLUTION("参考通关方案"),
    TARGET_DRAFT("理想终局"),
}

enum class PlayerModePreset(val label: String, val minPlayers: Int, val maxPlayers: Int) {
    TWO_PLAYER("2人经典（互相公开心愿）", 2, 2),
    THREE_PLAYER("3人专属（室友例会）", 3, 3),
    THREE_TO_FOUR("3-4人通用（私密纸条）", 3, 4),
}

object StudioStorage {
    private const val KEY_DRAFT = "samedream_studio_draft_v1"
    private const val KEY_SAVED_LEVELS = "samedream_my_custom_levels_v1"
    private const val KEY_EDIT_KEYS = "samedream_community_edit_keys_v1"

    fun saveDraft(pack: LevelPackV1) {
        runCatching { saveLocalStorage(KEY_DRAFT, LevelCodec.encode(pack)) }
    }

    fun loadDraft(): LevelPackV1? {
        val raw = loadLocalStorage(KEY_DRAFT) ?: return null
        return LevelCodec.decodeAndValidate(raw).getOrNull()
    }

    fun loadSavedLevels(): List<LevelPackV1> {
        val raw = loadLocalStorage(KEY_SAVED_LEVELS) ?: return emptyList()
        return runCatching { LevelCodec.json.decodeFromString<List<LevelPackV1>>(raw) }.getOrDefault(emptyList())
    }

    fun saveCustomLevel(pack: LevelPackV1): List<LevelPackV1> {
        val current = loadSavedLevels()
        val updated = listOf(pack) + current.filterNot { it.meta.levelId == pack.meta.levelId }
        runCatching { saveLocalStorage(KEY_SAVED_LEVELS, LevelCodec.json.encodeToString(updated.take(24))) }
        return updated.take(24)
    }

    fun deleteCustomLevel(levelId: String): List<LevelPackV1> {
        val updated = loadSavedLevels().filterNot { it.meta.levelId == levelId }
        runCatching { saveLocalStorage(KEY_SAVED_LEVELS, LevelCodec.json.encodeToString(updated)) }
        return updated
    }

    fun saveCommunityEditKey(levelCode: String, editKey: String) {
        val map = loadCommunityEditKeys().toMutableMap()
        map[levelCode.uppercase()] = editKey
        runCatching { saveLocalStorage(KEY_EDIT_KEYS, LevelCodec.json.encodeToString(map)) }
    }

    fun loadCommunityEditKeys(): Map<String, String> {
        val raw = loadLocalStorage(KEY_EDIT_KEYS) ?: return emptyMap()
        return runCatching { LevelCodec.json.decodeFromString<Map<String, String>>(raw) }.getOrDefault(emptyMap())
    }
}

object StudioTemplates {
    fun generateId(prefix: String): String {
        val chars = "abcdefghjkmnpqrstuvwxyz23456789"
        val suffix = buildString {
            repeat(6) { append(chars[Random.nextInt(chars.length)]) }
        }
        return "${prefix}_$suffix"
    }

    fun blank2P(author: String): LevelPackV1 {
        val house = randomStarterHouse(seed = Random.nextInt(10000))
        return LevelPackV1(
            meta = LevelMeta(
                levelId = generateId("custom"),
                title = "我的双人新居",
                author = author.ifBlank { "匿名设计师" },
                description = "自定义双人协作装修推理关卡。",
                minPlayers = 2,
                maxPlayers = 2,
                difficulty = 2,
                tags = listOf("双人", "自制"),
            ),
            victoryConfig = VictoryConfig(
                maxRounds = 30,
                milestone = MilestoneConfig.HeartToHeart(listOf(15, 20, 25)),
            ),
            initialHouse = house,
            players = listOf(
                PlayerSeatConfig(
                    seatIndex = 0,
                    roleName = "室友甲",
                    conditions = listOf(
                        ConditionSpec.WallColorRule(
                            id = generateId("c"),
                            scope = RoomScope.SingleRoom(RoomId.BEDROOM),
                            quantifier = WallQuantifier.ALL,
                            colors = setOf(ItemColor.BLUE),
                        ),
                        ConditionSpec.ItemCountRule(
                            id = generateId("c"),
                            scope = RoomScope.House,
                            filter = ItemFilter(style = ItemStyle.MODERN),
                            op = CompareOp.GTE,
                            target = 2,
                        ),
                    ),
                ),
                PlayerSeatConfig(
                    seatIndex = 1,
                    roleName = "室友乙",
                    conditions = listOf(
                        ConditionSpec.AdjacentRoomsRule(
                            id = generateId("c"),
                            relation = AdjacentRelation.WALL_COLOR_DIFF,
                        ),
                        ConditionSpec.PerRoomItemCountRule(
                            id = generateId("c"),
                            scope = RoomScope.Upstairs,
                            filter = ItemFilter(type = ItemType.LAMP),
                            op = CompareOp.GTE,
                            target = 1,
                        ),
                    ),
                ),
            ),
        )
    }

    fun blank3to4P(author: String): LevelPackV1 {
        val house = randomStarterHouse(seed = Random.nextInt(10000))
        val s3c1 = ConditionSpec.WallColorRule(
            id = generateId("c"),
            scope = RoomScope.SingleRoom(RoomId.KITCHEN),
            quantifier = WallQuantifier.ALL,
            colors = setOf(ItemColor.YELLOW),
        )
        val s3c2 = ConditionSpec.EmptySlotRule(
            id = generateId("c"),
            scope = RoomScope.House,
            slotType = null,
            op = CompareOp.GTE,
            target = 3,
        )
        return LevelPackV1(
            meta = LevelMeta(
                levelId = generateId("custom"),
                title = "四人合租大作战",
                author = author.ifBlank { "匿名设计师" },
                description = "支持 3-4 人游玩的室友例会与私密小纸条关卡。",
                minPlayers = 3,
                maxPlayers = 4,
                difficulty = 3,
                tags = listOf("3-4人", "小纸条", "自制"),
            ),
            victoryConfig = VictoryConfig(
                maxRounds = 25,
                milestone = MilestoneConfig.HouseMeeting(intervalRounds = 5, heartTokens = 5),
            ),
            initialHouse = house,
            players = listOf(
                PlayerSeatConfig(
                    seatIndex = 0,
                    roleName = "室友 1",
                    conditions = listOf(
                        ConditionSpec.WallColorRule(
                            id = generateId("c"),
                            scope = RoomScope.SingleRoom(RoomId.BEDROOM),
                            quantifier = WallQuantifier.ALL,
                            colors = setOf(ItemColor.RED),
                        ),
                        ConditionSpec.ItemCountRule(
                            id = generateId("c"),
                            scope = RoomScope.House,
                            filter = ItemFilter(style = ItemStyle.UNUSUAL),
                            op = CompareOp.GTE,
                            target = 2,
                        ),
                    ),
                ),
                PlayerSeatConfig(
                    seatIndex = 1,
                    roleName = "室友 2",
                    conditions = listOf(
                        ConditionSpec.AttributeUniquenessRule(
                            id = generateId("c"),
                            scope = RoomScope.House,
                            target = AttributeTarget.WALL_COLOR,
                            mode = UniquenessMode.ALL_DISTINCT,
                        ),
                        ConditionSpec.PerRoomItemCountRule(
                            id = generateId("c"),
                            scope = RoomScope.Downstairs,
                            filter = ItemFilter(type = ItemType.CURIO),
                            op = CompareOp.GTE,
                            target = 1,
                        ),
                    ),
                ),
                PlayerSeatConfig(
                    seatIndex = 2,
                    roleName = "室友 3",
                    conditions = listOf(
                        ConditionSpec.MatchWallColorRule(
                            id = generateId("c"),
                            scope = RoomScope.House,
                            filter = ItemFilter(type = ItemType.WALL_HANGING),
                            mustMatch = true,
                        ),
                        ConditionSpec.ItemCountRule(
                            id = generateId("c"),
                            scope = RoomScope.House,
                            filter = ItemFilter(color = ItemColor.GREEN),
                            op = CompareOp.GTE,
                            target = 2,
                        ),
                    ),
                ),
                PlayerSeatConfig(
                    seatIndex = 3,
                    roleName = "室友 4",
                    conditions = listOf(s3c1, s3c2),
                ),
            ),
            threePlayerOverflowMap = mapOf(
                s3c1.id to 0,
                s3c2.id to 1,
            ),
        )
    }

    fun cloneFrom(source: LevelPackV1, author: String): LevelPackV1 {
        val idMap = mutableMapOf<String, String>()
        val clonedPlayers = source.players.map { seat ->
            seat.copy(
                conditions = seat.conditions.map { cond ->
                    val newId = generateId("c")
                    idMap[cond.id] = newId
                    cond.withId(newId)
                }
            )
        }
        val clonedOverflow = source.threePlayerOverflowMap.mapNotNull { (oldId, target) ->
            idMap[oldId]?.let { it to target }
        }.toMap()
        return source.copy(
            meta = source.meta.copy(
                levelId = generateId("custom"),
                title = "${source.meta.title}（改版）",
                author = author.ifBlank { source.meta.author },
            ),
            players = clonedPlayers,
            threePlayerOverflowMap = clonedOverflow,
        )
    }

    fun randomStarterHouse(seed: Int = Random.nextInt()): HouseState {
        val rng = Random(seed)
        val colors = ItemColor.entries
        val styles = ItemStyle.entries
        val rooms = RoomId.entries.associateWith {
            val wall = colors[rng.nextInt(colors.size)]
            val slotsToFill = ItemType.entries.shuffled(rng).take(1 + rng.nextInt(2))
            RoomState(
                wallColor = wall,
                lamp = if (ItemType.LAMP in slotsToFill) {
                    FurnitureCatalog.item(ItemType.LAMP, styles[rng.nextInt(styles.size)])
                } else null,
                wallHanging = if (ItemType.WALL_HANGING in slotsToFill) {
                    FurnitureCatalog.item(ItemType.WALL_HANGING, styles[rng.nextInt(styles.size)])
                } else null,
                curio = if (ItemType.CURIO in slotsToFill) {
                    FurnitureCatalog.item(ItemType.CURIO, styles[rng.nextInt(styles.size)])
                } else null,
            )
        }
        return HouseState(rooms)
    }

    fun switchPlayerMode(pack: LevelPackV1, preset: PlayerModePreset): LevelPackV1 {
        val currentSeats = pack.players.sortedBy { it.seatIndex }
        val targetSeatCount = preset.maxPlayers
        val updatedSeats = when {
            currentSeats.size == targetSeatCount -> currentSeats
            currentSeats.size > targetSeatCount -> currentSeats.take(targetSeatCount)
            else -> currentSeats + (currentSeats.size until targetSeatCount).map { idx ->
                PlayerSeatConfig(
                    seatIndex = idx,
                    roleName = "室友 ${idx + 1}",
                    conditions = listOf(
                        ConditionSpec.ItemCountRule(
                            id = generateId("c"),
                            scope = RoomScope.House,
                            filter = ItemFilter(color = ItemColor.entries[idx % ItemColor.entries.size]),
                            op = CompareOp.GTE,
                            target = 2,
                        )
                    ),
                )
            }
        }
        val milestone = if (preset == PlayerModePreset.TWO_PLAYER) {
            MilestoneConfig.HeartToHeart(listOf(15, 20, 25))
        } else {
            MilestoneConfig.HouseMeeting(intervalRounds = 5, heartTokens = 5)
        }
        val overflow = if (preset == PlayerModePreset.THREE_TO_FOUR) {
            val seat4 = updatedSeats.getOrNull(3)?.conditions.orEmpty()
            seat4.mapIndexed { idx, cond ->
                cond.id to (pack.threePlayerOverflowMap[cond.id] ?: (idx % 3)).coerceIn(0, 2)
            }.toMap()
        } else {
            emptyMap()
        }
        return pack.copy(
            meta = pack.meta.copy(minPlayers = preset.minPlayers, maxPlayers = preset.maxPlayers),
            victoryConfig = pack.victoryConfig.copy(milestone = milestone),
            players = updatedSeats,
            threePlayerOverflowMap = overflow,
        )
    }
}

fun ConditionSpec.withId(newId: String): ConditionSpec = when (this) {
    is ConditionSpec.WallColorRule -> copy(id = newId)
    is ConditionSpec.ItemCountRule -> copy(id = newId)
    is ConditionSpec.PerRoomItemCountRule -> copy(id = newId)
    is ConditionSpec.EmptySlotRule -> copy(id = newId)
    is ConditionSpec.MatchWallColorRule -> copy(id = newId)
    is ConditionSpec.RoomCoexistenceRule -> copy(id = newId)
    is ConditionSpec.AttributeUniquenessRule -> copy(id = newId)
    is ConditionSpec.AttributeCoverageRule -> copy(id = newId)
    is ConditionSpec.ScopeCountCompareRule -> copy(id = newId)
    is ConditionSpec.AdjacentRoomsRule -> copy(id = newId)
    is ConditionSpec.FilterCountCompareRule -> copy(id = newId)
    is ConditionSpec.GiftRule -> copy(id = newId)
    is ConditionSpec.CarPackingRule -> copy(id = newId)
    is ConditionSpec.ChildRule -> copy(id = newId)
}

data class StudioUiState(
    val pack: LevelPackV1,
    val targetDraftHouse: HouseState,
    val undoStack: List<LevelPackV1> = emptyList(),
    val redoStack: List<LevelPackV1> = emptyList(),
    val validationReport: LevelValidationReport? = null,
    val isValidating: Boolean = false,
    val statusBanner: String? = null,
    val errorBanner: String? = null,
)
