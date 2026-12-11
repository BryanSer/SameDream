package app.samedream.core.level

import app.samedream.core.condition.*
import app.samedream.core.model.*
import kotlin.random.Random

enum class RandomRuleGroup(val zhLabel: String) {
    BASIC("基础规则"),
    ADVANCED("进阶推理"),
    SPECIAL("特色玩法"),
}

enum class RandomRuleCategory(
    val zhLabel: String,
    val group: RandomRuleGroup,
    val shortDesc: String,
) {
    WALL_COLOR("墙面颜色", RandomRuleGroup.BASIC, "指定房间或楼层的墙色要求"),
    ITEM_COUNT("家具数量", RandomRuleGroup.BASIC, "全屋、分区或每房的家具件数"),
    EMPTY_SLOT("留白空位", RandomRuleGroup.BASIC, "保持指定位置或若干槽位留空"),
    WALL_MATCH("同色/撞色", RandomRuleGroup.ADVANCED, "家具颜色与所在房间墙色一致或不同"),
    COEXISTENCE("共存/排斥", RandomRuleGroup.ADVANCED, "同房内元素必须共存或禁止同处"),
    UNIQUENESS_COVERAGE("全齐/不重复", RandomRuleGroup.ADVANCED, "四色四风格齐全或互不重复"),
    ADJACENT_ROOMS("相邻房间", RandomRuleGroup.ADVANCED, "相邻两房墙色或风格相同/不同"),
    QUANTITY_COMPARE("区域/数量对比", RandomRuleGroup.ADVANCED, "左右楼层对比或某类多于另一类"),
    SPECIAL_GIFT("难舍的礼物", RandomRuleGroup.SPECIAL, "屋中含不可撤走的礼物家具"),
    SPECIAL_CAR("搬家打包车", RandomRuleGroup.SPECIAL, "开启车内与车顶打包区"),
    SPECIAL_CHILD("萌娃当家", RandomRuleGroup.SPECIAL, "小萌娃居住屋中并可带娃换房"),
}

enum class RandomDifficulty(
    val zhLabel: String,
    val conditionsPerPlayer: Int,
    val maxRounds: Int,
    val starLevel: Int,
) {
    EASY("轻松", 2, 25, 2),
    STANDARD("标准", 3, 30, 3),
    HARD("挑战", 4, 35, 4),
}

enum class RandomPlayerPreset(
    val zhLabel: String,
    val minPlayers: Int,
    val maxPlayers: Int,
) {
    TWO("2人局", 2, 2),
    THREE("3人局", 3, 3),
    THREE_TO_FOUR("3-4人局", 3, 4),
}

data class RandomLevelConfig(
    val enabledRules: Set<RandomRuleCategory> = defaultRules,
    val playerPreset: RandomPlayerPreset = RandomPlayerPreset.TWO,
    val difficulty: RandomDifficulty = RandomDifficulty.STANDARD,
    val carDisableAdd: Boolean = false,
    val childWanderInterval: Int = 4,
) {
    val enableGifts: Boolean get() = RandomRuleCategory.SPECIAL_GIFT in enabledRules
    val enableCar: Boolean get() = RandomRuleCategory.SPECIAL_CAR in enabledRules
    val enableChild: Boolean get() = RandomRuleCategory.SPECIAL_CHILD in enabledRules

    companion object {
        val defaultRules: Set<RandomRuleCategory> = setOf(
            RandomRuleCategory.WALL_COLOR,
            RandomRuleCategory.ITEM_COUNT,
            RandomRuleCategory.EMPTY_SLOT,
            RandomRuleCategory.WALL_MATCH,
            RandomRuleCategory.UNIQUENESS_COVERAGE,
            RandomRuleCategory.QUANTITY_COMPARE,
        )
    }
}

data class GeneratedRandomLevel(
    val level: LevelPackV1,
    val witnessSolution: HouseState,
    val seedCode: String,
)

private data class CategorizedCandidate(
    val category: RandomRuleCategory,
    val spec: ConditionSpec,
    val dedupKey: String,
    val unsatisfiedAtStart: Boolean,
)

/**
 * Reverse-design procedural level generator guaranteeing 100% legality & solvability:
 * 1) Synthesizes a rich witness target house using ONLY the 12-item non-orthogonal [FurnitureCatalog]
 *    (plus Gift, Moving Car, and Child placements when enabled).
 * 2) Synthesizes a perturbed initial house preserving strict reachability (same Gift item in another room,
 *    car starts empty with all needed item types unloaded into rooms if ADD is disabled, Child in another room).
 * 3) Extracts non-vacuous conditions from the host's enabled [RandomRuleCategory] pool that ALL hold on the
 *    witness target house, strongly preferring conditions NOT satisfied at start.
 * 4) Verifies every condition on witnessTargetHouse, verifies initialHouse is NOT solved, and emits
 *    a spoiler-free [LevelPackV1].
 */
object RandomLevelGenerator {

    fun generate(
        config: RandomLevelConfig,
        author: String = "随机工坊",
        seed: Int = Random.nextInt(100_000, 999_999),
    ): GeneratedRandomLevel {
        val effectiveRules = config.enabledRules.ifEmpty { RandomLevelConfig.defaultRules }
        val normalizedConfig = config.copy(enabledRules = effectiveRules)

        for (attempt in 0 until 24) {
            val attemptSeed = seed + attempt * 7919
            val generated = tryGenerateOnce(normalizedConfig, author, attemptSeed)
            if (generated != null) return generated
        }
        // Guaranteed fallback with standard basic rules included
        val fallbackConfig = normalizedConfig.copy(
            enabledRules = effectiveRules + setOf(RandomRuleCategory.WALL_COLOR, RandomRuleCategory.ITEM_COUNT)
        )
        return tryGenerateOnce(fallbackConfig, author, seed + 999_983)
            ?: error("Unable to synthesize random level for config=$config")
    }

    private fun tryGenerateOnce(
        config: RandomLevelConfig,
        author: String,
        seed: Int,
    ): GeneratedRandomLevel? {
        val rng = Random(seed)
        val seatCount = config.playerPreset.maxPlayers
        val perSeat = config.difficulty.conditionsPerPlayer
        val totalNeeded = seatCount * perSeat

        val specialRules = SpecialRulesConfig(
            enableGifts = config.enableGifts,
            enableCar = config.enableCar,
            carCabinCapacity = 2,
            carRoofCapacity = 2,
            enableChild = config.enableChild,
            childWanderInterval = if (config.enableChild) config.childWanderInterval.coerceIn(0, 8) else 0,
        )

        val allowedActions = buildSet {
            if (!(config.enableCar && config.carDisableAdd)) add(ActionKind.ADD)
            add(ActionKind.REMOVE)
            add(ActionKind.SWAP)
            add(ActionKind.PAINT)
            add(ActionKind.PASS)
            if (config.enableGifts) add(ActionKind.MOVE_GIFT)
            if (config.enableCar) {
                add(ActionKind.LOAD_TO_CAR)
                add(ActionKind.UNLOAD_FROM_CAR)
            }
            if (config.enableChild) add(ActionKind.MOVE_CHILD)
        }

        // Step 1: Synthesize a diverse, pattern-rich witness solution house
        val witness = buildWitnessTargetHouse(config, rng)

        // Step 2: Synthesize a strictly reachable perturbed initial house
        val initial = buildPerturbedInitialHouse(witness, config, rng)

        // Step 3: Harvest all valid, non-vacuous candidate conditions that hold on witness
        val rawPool = harvestCandidates(witness, initial, config, rng)

        // Ensure we have enough distinct candidates; if user selected ultra-narrow rule set, supplement gently
        val pool = if (rawPool.size >= totalNeeded) {
            rawPool
        } else {
            val extra = harvestBasicSupplements(witness, initial, rng)
            val seenKeys = rawPool.map { it.dedupKey }.toMutableSet()
            rawPool + extra.filter { seenKeys.add(it.dedupKey) }
        }
        if (pool.size < totalNeeded) return null

        // Step 4: Balanced selection across enabled categories, prioritizing unsatisfied-at-start
        val chosen = selectBalancedConditions(pool, config.enabledRules, totalNeeded, rng)
        if (chosen.size < totalNeeded) return null

        // Double-check every chosen condition holds on witness
        if (!chosen.all { ConditionEvaluator.isSatisfied(witness, it.spec) }) return null

        // Step 5: Distribute across seats so EVERY seat starts with at least 1 unsatisfied condition
        val shuffledChosen = chosen.shuffled(rng).sortedByDescending { it.unsatisfiedAtStart }
        val seatBuckets = List(seatCount) { mutableListOf<ConditionSpec>() }
        shuffledChosen.forEachIndexed { idx, cand ->
            seatBuckets[idx % seatCount].add(cand.spec)
        }

        // Verify no seat starts already 100% fulfilled and overall house is not solved at start
        if (seatBuckets.any { bucket -> bucket.all { ConditionEvaluator.isSatisfied(initial, it) } }) {
            return null
        }

        val roleNames = when (seatCount) {
            2 -> listOf("灵感室友", "匠心室友")
            3 -> listOf("蓝席室友", "绿席室友", "黄席室友")
            else -> listOf("蓝席室友", "绿席室友", "黄席室友", "红席室友")
        }

        val seats = seatBuckets.mapIndexed { seatIdx, conds ->
            val numbered = conds.mapIndexed { cIdx, spec -> spec.reId("rnd_p${seatIdx}_${cIdx + 1}") }
            PlayerSeatConfig(
                seatIndex = seatIdx,
                roleName = roleNames[seatIdx],
                conditions = numbered,
            )
        }

        val overflowMap = if (config.playerPreset == RandomPlayerPreset.THREE_TO_FOUR && seats.size == 4) {
            seats[3].conditions.mapIndexed { idx, c -> c.id to (idx % 3) }.toMap()
        } else {
            emptyMap()
        }

        val milestone = if (config.playerPreset == RandomPlayerPreset.TWO) {
            val maxR = config.difficulty.maxRounds
            val m1 = (maxR * 0.45).toInt().coerceAtLeast(10)
            val m2 = (maxR * 0.65).toInt().coerceAtLeast(m1 + 4)
            val m3 = (maxR * 0.82).toInt().coerceAtLeast(m2 + 4)
            MilestoneConfig.HeartToHeart(listOf(m1, m2, m3).distinct())
        } else {
            MilestoneConfig.HouseMeeting(intervalRounds = 5, heartTokens = 5)
        }

        val seedCode = seedToShortCode(seed)
        val enabledNames = RandomRuleCategory.entries
            .filter { it in config.enabledRules }
            .joinToString("、") { it.zhLabel }

        val publicTwistNotes = buildList {
            if (config.enableGifts) add("礼物家具不可撤走或替换，仅可在空房位间挪动")
            if (config.enableCar) {
                add(
                    if (config.carDisableAdd) "无法新购家具，可将屋内家具装入搬家车车内/车顶"
                    else "开启搬家车车内与车顶打包区"
                )
            }
            if (config.enableChild) {
                add(
                    if (specialRules.childWanderInterval > 0) "可带小萌娃换房，每 ${specialRules.childWanderInterval} 回合会顺时针串门"
                    else "可随时带小萌娃换房"
                )
            }
        }

        val description = buildString {
            append("随机生成关卡（开启规则：")
            append(enabledNames)
            append("）。")
            if (publicTwistNotes.isNotEmpty()) {
                append("公开规则：")
                append(publicTwistNotes.joinToString("；"))
                append("。")
            }
        }

        val tags = buildList {
            add("随机关卡")
            add(config.playerPreset.zhLabel)
            if (config.enableGifts) add("礼物规则")
            if (config.enableCar) add("搬家车")
            if (config.enableChild) add("孩童规则")
        }

        val level = LevelPackV1(
            meta = LevelMeta(
                levelId = "random_${seedCode.lowercase()}",
                title = "随机小屋 #$seedCode",
                author = author.ifBlank { "随机工坊" },
                description = description,
                minPlayers = config.playerPreset.minPlayers,
                maxPlayers = config.playerPreset.maxPlayers,
                difficulty = config.difficulty.starLevel,
                tags = tags,
            ),
            victoryConfig = VictoryConfig(
                maxRounds = config.difficulty.maxRounds,
                milestone = milestone,
                allowedActions = allowedActions,
                specialRules = specialRules,
            ),
            initialHouse = initial,
            players = seats,
            threePlayerOverflowMap = overflowMap,
        )

        // Final sanity validation via codec + 12-item catalog check
        val encoded = LevelCodec.encode(level)
        if (LevelCodec.decodeAndValidate(encoded).isFailure) return null
        val allInitialItems = initial.rooms.values.flatMap { it.allItems() } + initial.carCabin + initial.carRoof
        if (allInitialItems.any { !FurnitureCatalog.isValid(it) }) return null

        return GeneratedRandomLevel(
            level = level,
            witnessSolution = witness,
            seedCode = seedCode,
        )
    }

    private fun buildWitnessTargetHouse(config: RandomLevelConfig, rng: Random): HouseState {
        // Choose wall colors: distinct or checkerboard if adjacent/uniqueness rules enabled
        val wallPalette = ItemColor.entries.shuffled(rng)
        val wallByRoom = when {
            RandomRuleCategory.UNIQUENESS_COVERAGE in config.enabledRules ||
                RandomRuleCategory.ADJACENT_ROOMS in config.enabledRules -> {
                if (rng.nextBoolean()) {
                    // All 4 walls distinct (satisfies BOTH ALL_DISTINCT wall & ADJACENT WALL_COLOR_DIFF!)
                    RoomId.entries.zip(wallPalette).toMap()
                } else {
                    // Checkerboard A/B/B/A (satisfies ADJACENT WALL_COLOR_DIFF!)
                    mapOf(
                        RoomId.BEDROOM to wallPalette[0],
                        RoomId.BATHROOM to wallPalette[1],
                        RoomId.LIVING_ROOM to wallPalette[1],
                        RoomId.KITCHEN to wallPalette[0],
                    )
                }
            }
            else -> RoomId.entries.associateWith { wallPalette[rng.nextInt(wallPalette.size)] }
        }

        // If Car is enabled, pick 2-3 car items first and track remaining slot-type budget (<= 4 per type total!)
        val carCabin = mutableListOf<DecorItem>()
        val carRoof = mutableListOf<DecorItem>()
        val typeBudget = mutableMapOf(
            ItemType.LAMP to 4,
            ItemType.WALL_HANGING to 4,
            ItemType.CURIO to 4,
        )
        if (config.enableCar) {
            val cabinCount = 1 + rng.nextInt(2) // 1..2
            val roofCount = 1 + rng.nextInt(2)  // 1..2
            // Pick a themed style for cabin so CarPackingRule feels cohesive
            val cabinThemeStyle = ItemStyle.entries[rng.nextInt(ItemStyle.entries.size)]
            val cabinTypes = ItemType.entries.shuffled(rng).take(cabinCount)
            for (t in cabinTypes) {
                carCabin += FurnitureCatalog.item(t, cabinThemeStyle)
                typeBudget[t] = typeBudget.getValue(t) - 1
            }
            val roofPool = ItemType.entries.filter { typeBudget.getValue(it) > 1 }.shuffled(rng)
            for (i in 0 until roofCount) {
                val t = roofPool[i % roofPool.size]
                val st = ItemStyle.entries[rng.nextInt(ItemStyle.entries.size)]
                carRoof += FurnitureCatalog.item(t, st)
                typeBudget[t] = typeBudget.getValue(t) - 1
            }
        }

        // Place house furniture respecting typeBudget (important when ADD is disabled!)
        val rooms = RoomId.entries.associateWith { r -> RoomState(wallColor = wallByRoom.getValue(r)) }.toMutableMap()
        val desiredHouseCount = if (config.enableCar) 4 + rng.nextInt(3) else 6 + rng.nextInt(4) // 4-6 with car, 6-9 without

        // Guarantee style diversity across placed items
        val stylesQueue = (ItemStyle.entries.shuffled(rng) + ItemStyle.entries.shuffled(rng)).toMutableList()

        // First place Gift if enabled
        var giftRoom: RoomId? = null
        var giftSlot: ItemType? = null
        if (config.enableGifts) {
            giftRoom = RoomId.entries[rng.nextInt(RoomId.entries.size)]
            giftSlot = ItemType.entries.filter { typeBudget.getValue(it) >= 1 }.random(rng)
            val wallCol = wallByRoom.getValue(giftRoom)
            // 50% match wall color for GiftRequirement.MATCH_WALL_COLOR variety
            val giftStyle = if (rng.nextBoolean()) {
                ItemStyle.entries.first { FurnitureCatalog.fixedColorFor(giftSlot, it) == wallCol }
            } else {
                stylesQueue.removeFirst()
            }
            rooms[giftRoom] = rooms.getValue(giftRoom).withSlot(giftSlot, FurnitureCatalog.item(giftSlot, giftStyle, isGift = true))
            typeBudget[giftSlot] = typeBudget.getValue(giftSlot) - 1
            // Also place a companion item in giftRoom so ROOM_HAS_COMPANION is synthesizable
            val companionSlot = ItemType.entries.filter { it != giftSlot && typeBudget.getValue(it) >= 1 }.randomOrNull(rng)
            if (companionSlot != null) {
                val compStyle = stylesQueue.removeFirstOrNull() ?: ItemStyle.entries.random(rng)
                rooms[giftRoom] = rooms.getValue(giftRoom).withSlot(companionSlot, FurnitureCatalog.item(companionSlot, compStyle))
                typeBudget[companionSlot] = typeBudget.getValue(companionSlot) - 1
            }
        }

        // Choose child room if enabled and give it 1-2 items
        val childRoom = if (config.enableChild) RoomId.entries[rng.nextInt(RoomId.entries.size)] else null
        if (childRoom != null) {
            val childSlot = ItemType.entries.filter { rooms.getValue(childRoom)[it] == null && typeBudget.getValue(it) >= 1 }.randomOrNull(rng)
            if (childSlot != null) {
                val st = stylesQueue.removeFirstOrNull() ?: ItemStyle.entries.random(rng)
                rooms[childRoom] = rooms.getValue(childRoom).withSlot(childSlot, FurnitureCatalog.item(childSlot, st))
                typeBudget[childSlot] = typeBudget.getValue(childSlot) - 1
            }
        }

        // Optionally match a specific ItemType to room wall colors when WALL_MATCH is enabled
        val matchWallType = if (RandomRuleCategory.WALL_MATCH in config.enabledRules && rng.nextBoolean()) {
            ItemType.entries.random(rng)
        } else null

        // Fill remaining slots up to desiredHouseCount
        val candidateSlots = RoomId.entries.flatMap { r -> ItemType.entries.map { t -> r to t } }.shuffled(rng)
        var currentCount = rooms.values.sumOf { it.allItems().size }
        for ((r, t) in candidateSlots) {
            if (currentCount >= desiredHouseCount) break
            if (rooms.getValue(r)[t] != null) continue
            if (typeBudget.getValue(t) <= 0) continue
            val style = when {
                t == matchWallType -> {
                    val wc = wallByRoom.getValue(r)
                    ItemStyle.entries.first { FurnitureCatalog.fixedColorFor(t, it) == wc }
                }
                stylesQueue.isNotEmpty() -> stylesQueue.removeFirst()
                else -> ItemStyle.entries[rng.nextInt(ItemStyle.entries.size)]
            }
            rooms[r] = rooms.getValue(r).withSlot(t, FurnitureCatalog.item(t, style))
            typeBudget[t] = typeBudget.getValue(t) - 1
            currentCount++
        }

        return HouseState(
            rooms = rooms,
            carCabin = carCabin,
            carRoof = carRoof,
            childRoom = childRoom,
        )
    }

    private fun buildPerturbedInitialHouse(
        witness: HouseState,
        config: RandomLevelConfig,
        rng: Random,
    ): HouseState {
        // Perturb wall colors: shift at least 3 rooms to a different color
        val perturbedWalls = RoomId.entries.associateWith { r ->
            val targetCol = witness[r].wallColor
            val others = ItemColor.entries.filter { it != targetCol }
            others[rng.nextInt(others.size)]
        }

        val initRooms = RoomId.entries.associateWith { r ->
            RoomState(wallColor = perturbedWalls.getValue(r))
        }.toMutableMap()

        // Preserve Gift item exactly, but move it to a DIFFERENT room!
        var giftItem: DecorItem? = null
        var giftTargetRoom: RoomId? = null
        for (r in RoomId.entries) {
            for (t in ItemType.entries) {
                val it = witness[r][t]
                if (it?.isGift == true) {
                    giftItem = it
                    giftTargetRoom = r
                }
            }
        }
        if (giftItem != null && giftTargetRoom != null) {
            val startRoom = RoomId.entries.filter { it != giftTargetRoom }.random(rng)
            initRooms[startRoom] = initRooms.getValue(startRoom).withSlot(giftItem.type, giftItem)
        }

        if (config.enableCar && config.carDisableAdd) {
            // Strict reachability when ADD is disabled:
            // Unload ALL non-gift items from witness (house + cabin + roof) into rooms so players can pack them!
            val allNonGift = (witness.rooms.values.flatMap { it.allItems() } + witness.carCabin + witness.carRoof)
                .filterNot { it.isGift }
                .shuffled(rng)
            for (item in allNonGift) {
                val freeRoom = RoomId.entries.shuffled(rng).firstOrNull { initRooms.getValue(it)[item.type] == null }
                if (freeRoom != null) {
                    // Keep exact item (so car-packing without ADD can load all matching items cleanly)
                    initRooms[freeRoom] = initRooms.getValue(freeRoom).withSlot(item.type, item)
                }
            }
        } else {
            // Standard perturbation: place 4-6 valid 12-item catalog items with different styles/positions
            val desiredInitCount = 4 + rng.nextInt(3)
            val allSlots = RoomId.entries.flatMap { r -> ItemType.entries.map { t -> r to t } }.shuffled(rng)
            var placed = initRooms.values.sumOf { it.allItems().size }
            for ((r, t) in allSlots) {
                if (placed >= desiredInitCount) break
                if (initRooms.getValue(r)[t] != null) continue
                val targetItem = witness[r][t]
                val styleCandidates = ItemStyle.entries.filter { it != targetItem?.style }
                val style = styleCandidates[rng.nextInt(styleCandidates.size)]
                initRooms[r] = initRooms.getValue(r).withSlot(t, FurnitureCatalog.item(t, style))
                placed++
            }
        }

        val initChildRoom = witness.childRoom?.let { targetCr ->
            RoomId.entries.filter { it != targetCr }.random(rng)
        }

        return HouseState(
            rooms = initRooms,
            carCabin = emptyList(),
            carRoof = emptyList(),
            childRoom = initChildRoom,
        )
    }

    private fun harvestCandidates(
        witness: HouseState,
        initial: HouseState,
        config: RandomLevelConfig,
        rng: Random,
    ): List<CategorizedCandidate> {
        val out = mutableListOf<CategorizedCandidate>()
        val seen = mutableSetOf<String>()

        fun offer(cat: RandomRuleCategory, spec: ConditionSpec, key: String) {
            if (cat !in config.enabledRules) return
            if (!ConditionEvaluator.isSatisfied(witness, spec)) return
            if (!seen.add(key)) return
            val unsat = !ConditionEvaluator.isSatisfied(initial, spec)
            out += CategorizedCandidate(cat, spec, key, unsat)
        }

        // 1. WALL_COLOR
        if (RandomRuleCategory.WALL_COLOR in config.enabledRules) {
            for (r in RoomId.entries) {
                val c = witness[r].wallColor
                offer(
                    RandomRuleCategory.WALL_COLOR,
                    ConditionSpec.WallColorRule("tmp", RoomScope.SingleRoom(r), WallQuantifier.ALL, setOf(c)),
                    "wall_exact_${r.name}",
                )
                val pairOther = ItemColor.entries.filter { it != c }.random(rng)
                offer(
                    RandomRuleCategory.WALL_COLOR,
                    ConditionSpec.WallColorRule("tmp", RoomScope.SingleRoom(r), WallQuantifier.ALL, setOf(c, pairOther)),
                    "wall_pair_${r.name}",
                )
            }
            for (scope in listOf(RoomScope.House, RoomScope.Upstairs, RoomScope.Downstairs, RoomScope.LeftSide, RoomScope.RightSide)) {
                val cols = scope.resolve().map { witness[it].wallColor }.toSet()
                val absent = ItemColor.entries.filter { it !in cols }
                for (a in absent.shuffled(rng).take(1)) {
                    offer(
                        RandomRuleCategory.WALL_COLOR,
                        ConditionSpec.WallColorRule("tmp", scope, WallQuantifier.NONE, setOf(a)),
                        "wall_none_${scope.zhLabel()}_${a.name}",
                    )
                }
                if (cols.size == 2 && scope != RoomScope.House) {
                    offer(
                        RandomRuleCategory.WALL_COLOR,
                        ConditionSpec.WallColorRule("tmp", scope, WallQuantifier.ALL, cols),
                        "wall_all2_${scope.zhLabel()}",
                    )
                }
            }
        }

        // 2. ITEM_COUNT (total & per-room)
        if (RandomRuleCategory.ITEM_COUNT in config.enabledRules) {
            val houseItems = witness.rooms.values.flatMap { it.allItems() }
            for (st in ItemStyle.entries) {
                val cnt = houseItems.count { it.style == st }
                if (cnt >= 2) {
                    offer(
                        RandomRuleCategory.ITEM_COUNT,
                        ConditionSpec.ItemCountRule("tmp", RoomScope.House, ItemFilter(style = st), CompareOp.GTE, cnt.coerceAtMost(3)),
                        "cnt_house_style_${st.name}_gte",
                    )
                }
                if (cnt == 0) {
                    offer(
                        RandomRuleCategory.ITEM_COUNT,
                        ConditionSpec.ItemCountRule("tmp", RoomScope.House, ItemFilter(style = st), CompareOp.EQ, 0),
                        "cnt_house_style_${st.name}_zero",
                    )
                }
            }
            for (col in ItemColor.entries) {
                val cnt = houseItems.count { it.color == col }
                if (cnt >= 2) {
                    offer(
                        RandomRuleCategory.ITEM_COUNT,
                        ConditionSpec.ItemCountRule("tmp", RoomScope.House, ItemFilter(color = col), CompareOp.GTE, cnt.coerceAtMost(3)),
                        "cnt_house_color_${col.name}_gte",
                    )
                }
            }
            for (t in ItemType.entries) {
                val cnt = houseItems.count { it.type == t }
                if (cnt >= 2) {
                    offer(
                        RandomRuleCategory.ITEM_COUNT,
                        ConditionSpec.ItemCountRule("tmp", RoomScope.House, ItemFilter(type = t), CompareOp.GTE, cnt.coerceAtMost(3)),
                        "cnt_house_type_${t.name}_gte",
                    )
                }
            }
            // Floor-scoped prohibition or count
            for (scope in listOf(RoomScope.Upstairs, RoomScope.Downstairs, RoomScope.LeftSide, RoomScope.RightSide)) {
                val scItems = scope.resolve().flatMap { witness[it].allItems() }
                for (col in ItemColor.entries.shuffled(rng)) {
                    if (scItems.none { it.color == col }) {
                        offer(
                            RandomRuleCategory.ITEM_COUNT,
                            ConditionSpec.ItemCountRule("tmp", scope, ItemFilter(color = col), CompareOp.EQ, 0),
                            "cnt_${scope.zhLabel()}_no_${col.name}",
                        )
                        break
                    }
                }
                for (st in ItemStyle.entries.shuffled(rng)) {
                    if (scItems.none { it.style == st }) {
                        offer(
                            RandomRuleCategory.ITEM_COUNT,
                            ConditionSpec.ItemCountRule("tmp", scope, ItemFilter(style = st), CompareOp.EQ, 0),
                            "cnt_${scope.zhLabel()}_no_style_${st.name}",
                        )
                        break
                    }
                }
                // Per-room item type >= 1
                for (t in ItemType.entries) {
                    if (scope.resolve().all { witness[it][t] != null }) {
                        offer(
                            RandomRuleCategory.ITEM_COUNT,
                            ConditionSpec.PerRoomItemCountRule("tmp", scope, ItemFilter(type = t), CompareOp.GTE, 1),
                            "perroom_${scope.zhLabel()}_has_${t.name}",
                        )
                    }
                }
            }
            // Per-room max items LTE 2
            val maxPerRoom = RoomId.entries.maxOf { witness[it].allItems().size }
            if (maxPerRoom <= 2) {
                offer(
                    RandomRuleCategory.ITEM_COUNT,
                    ConditionSpec.PerRoomItemCountRule("tmp", RoomScope.House, ItemFilter(), CompareOp.LTE, 2),
                    "perroom_house_lte2",
                )
            }
        }

        // 3. EMPTY_SLOT
        if (RandomRuleCategory.EMPTY_SLOT in config.enabledRules) {
            val totalEmpty = RoomId.entries.sumOf { r -> ItemType.entries.count { witness[r][it] == null } }
            if (totalEmpty in 3..8) {
                offer(
                    RandomRuleCategory.EMPTY_SLOT,
                    ConditionSpec.EmptySlotRule("tmp", RoomScope.House, null, CompareOp.GTE, totalEmpty.coerceAtMost(5)),
                    "empty_house_gte",
                )
            }
            for (r in RoomId.entries.shuffled(rng)) {
                val emptyT = ItemType.entries.firstOrNull { witness[r][it] == null }
                if (emptyT != null) {
                    offer(
                        RandomRuleCategory.EMPTY_SLOT,
                        ConditionSpec.EmptySlotRule("tmp", RoomScope.SingleRoom(r), emptyT, CompareOp.GTE, 1),
                        "empty_${r.name}_${emptyT.name}",
                    )
                }
            }
        }

        // 4. WALL_MATCH
        if (RandomRuleCategory.WALL_MATCH in config.enabledRules) {
            for (t in ItemType.entries) {
                val matchingItems = RoomId.entries.mapNotNull { r -> witness[r][t]?.let { r to it } }
                if (matchingItems.size >= 2) {
                    if (matchingItems.all { (r, it) -> it.color == witness[r].wallColor }) {
                        offer(
                            RandomRuleCategory.WALL_MATCH,
                            ConditionSpec.MatchWallColorRule("tmp", RoomScope.House, ItemFilter(type = t), mustMatch = true),
                            "match_wall_true_${t.name}",
                        )
                    }
                    if (matchingItems.all { (r, it) -> it.color != witness[r].wallColor }) {
                        offer(
                            RandomRuleCategory.WALL_MATCH,
                            ConditionSpec.MatchWallColorRule("tmp", RoomScope.House, ItemFilter(type = t), mustMatch = false),
                            "match_wall_false_${t.name}",
                        )
                    }
                }
            }
            for (st in ItemStyle.entries) {
                val matchingItems = RoomId.entries.flatMap { r -> witness[r].allItems().filter { it.style == st }.map { r to it } }
                if (matchingItems.size >= 2) {
                    if (matchingItems.all { (r, it) -> it.color == witness[r].wallColor }) {
                        offer(
                            RandomRuleCategory.WALL_MATCH,
                            ConditionSpec.MatchWallColorRule("tmp", RoomScope.House, ItemFilter(style = st), mustMatch = true),
                            "match_wall_style_true_${st.name}",
                        )
                    }
                    if (matchingItems.all { (r, it) -> it.color != witness[r].wallColor }) {
                        offer(
                            RandomRuleCategory.WALL_MATCH,
                            ConditionSpec.MatchWallColorRule("tmp", RoomScope.House, ItemFilter(style = st), mustMatch = false),
                            "match_wall_style_false_${st.name}",
                        )
                    }
                }
            }
        }

        // 5. COEXISTENCE
        if (RandomRuleCategory.COEXISTENCE in config.enabledRules) {
            for (wc in ItemColor.entries) {
                val roomsWithWall = RoomId.entries.filter { witness[it].wallColor == wc }
                if (roomsWithWall.isEmpty()) continue
                for (itemCol in ItemColor.entries) {
                    if (roomsWithWall.all { r -> witness[r].allItems().none { it.color == itemCol } }) {
                        offer(
                            RandomRuleCategory.COEXISTENCE,
                            ConditionSpec.RoomCoexistenceRule(
                                id = "tmp",
                                scope = RoomScope.House,
                                triggerWallColor = wc,
                                subjectItem = ItemFilter(color = itemCol),
                                mode = CoexistenceMode.FORBID_TOGETHER,
                            ),
                            "coex_forbid_wall_${wc.name}_col_${itemCol.name}",
                        )
                    }
                }
            }
            for (st in ItemStyle.entries) {
                val roomsWithSt = RoomId.entries.filter { r -> witness[r].allItems().any { it.style == st } }
                if (roomsWithSt.isEmpty()) continue
                for (t in ItemType.entries) {
                    if (roomsWithSt.all { r -> witness[r][t] != null }) {
                        offer(
                            RandomRuleCategory.COEXISTENCE,
                            ConditionSpec.RoomCoexistenceRule(
                                id = "tmp",
                                scope = RoomScope.House,
                                triggerItem = ItemFilter(style = st),
                                subjectItem = ItemFilter(type = t),
                                mode = CoexistenceMode.REQUIRE_B_IF_A,
                            ),
                            "coex_req_${st.name}_with_${t.name}",
                        )
                    }
                }
            }
        }

        // 6. UNIQUENESS_COVERAGE
        if (RandomRuleCategory.UNIQUENESS_COVERAGE in config.enabledRules) {
            val allWallColors = RoomId.entries.map { witness[it].wallColor }
            if (allWallColors.toSet().size == 4) {
                offer(
                    RandomRuleCategory.UNIQUENESS_COVERAGE,
                    ConditionSpec.AttributeUniquenessRule("tmp", RoomScope.House, AttributeTarget.WALL_COLOR, mode = UniquenessMode.ALL_DISTINCT),
                    "uniq_wall_distinct",
                )
            }
            val houseItems = witness.rooms.values.flatMap { it.allItems() }
            if (houseItems.map { it.style }.toSet().size == 4) {
                offer(
                    RandomRuleCategory.UNIQUENESS_COVERAGE,
                    ConditionSpec.AttributeCoverageRule("tmp", RoomScope.House, AttributeTarget.ITEM_STYLE, requiredStyles = ItemStyle.entries.toSet()),
                    "cov_all_styles",
                )
            }
            if (houseItems.map { it.color }.toSet().size == 4) {
                offer(
                    RandomRuleCategory.UNIQUENESS_COVERAGE,
                    ConditionSpec.AttributeCoverageRule("tmp", RoomScope.House, AttributeTarget.ITEM_COLOR, requiredColors = ItemColor.entries.toSet()),
                    "cov_all_colors",
                )
            }
            for (t in ItemType.entries) {
                val itemsOfType = houseItems.filter { it.type == t }
                if (itemsOfType.size >= 2 && itemsOfType.map { it.style }.toSet().size == itemsOfType.size) {
                    offer(
                        RandomRuleCategory.UNIQUENESS_COVERAGE,
                        ConditionSpec.AttributeUniquenessRule("tmp", RoomScope.House, AttributeTarget.ITEM_STYLE, filter = ItemFilter(type = t), mode = UniquenessMode.ALL_DISTINCT),
                        "uniq_style_of_${t.name}",
                    )
                }
            }
        }

        // 7. ADJACENT_ROOMS
        if (RandomRuleCategory.ADJACENT_ROOMS in config.enabledRules) {
            for (rel in AdjacentRelation.entries) {
                offer(
                    RandomRuleCategory.ADJACENT_ROOMS,
                    ConditionSpec.AdjacentRoomsRule("tmp", rel),
                    "adj_${rel.name}",
                )
            }
        }

        // 8. QUANTITY_COMPARE (Scope compare + Filter compare)
        if (RandomRuleCategory.QUANTITY_COMPARE in config.enabledRules) {
            val scopePairs = listOf(
                RoomScope.LeftSide to RoomScope.RightSide,
                RoomScope.Upstairs to RoomScope.Downstairs,
            )
            val filters = listOf(
                ItemFilter(),
                ItemFilter(type = ItemType.LAMP),
                ItemFilter(type = ItemType.CURIO),
                ItemFilter(type = ItemType.WALL_HANGING),
            )
            for ((left, right) in scopePairs) {
                for (f in filters) {
                    val lc = left.resolve().sumOf { r -> witness[r].allItems().count { f.matches(it) } }
                    val rc = right.resolve().sumOf { r -> witness[r].allItems().count { f.matches(it) } }
                    if (lc + rc < 2) continue
                    val op = when {
                        lc > rc -> CompareOp.GT
                        lc < rc -> CompareOp.LT
                        else -> CompareOp.EQ
                    }
                    offer(
                        RandomRuleCategory.QUANTITY_COMPARE,
                        ConditionSpec.ScopeCountCompareRule("tmp", left, right, f, op),
                        "sc_cmp_${left.zhLabel()}_${right.zhLabel()}_${f.type?.name ?: "ALL"}",
                    )
                }
            }
            val houseItems = witness.rooms.values.flatMap { it.allItems() }
            // Style vs Style
            for (s1 in ItemStyle.entries) {
                for (s2 in ItemStyle.entries) {
                    if (s1.ordinal >= s2.ordinal) continue
                    val c1 = houseItems.count { it.style == s1 }
                    val c2 = houseItems.count { it.style == s2 }
                    if (c1 == c2 || (c1 == 0 && c2 == 0)) continue
                    val (win, lose) = if (c1 > c2) s1 to s2 else s2 to s1
                    offer(
                        RandomRuleCategory.QUANTITY_COMPARE,
                        ConditionSpec.FilterCountCompareRule("tmp", RoomScope.House, ItemFilter(style = win), ItemFilter(style = lose), CompareOp.GT),
                        "fc_style_${win.name}_gt_${lose.name}",
                    )
                }
            }
            // Color vs Color
            for (c1 in ItemColor.entries) {
                for (c2 in ItemColor.entries) {
                    if (c1.ordinal >= c2.ordinal) continue
                    val n1 = houseItems.count { it.color == c1 }
                    val n2 = houseItems.count { it.color == c2 }
                    if (n1 == n2 || (n1 == 0 && n2 == 0)) continue
                    val (win, lose) = if (n1 > n2) c1 to c2 else c2 to c1
                    offer(
                        RandomRuleCategory.QUANTITY_COMPARE,
                        ConditionSpec.FilterCountCompareRule("tmp", RoomScope.House, ItemFilter(color = win), ItemFilter(color = lose), CompareOp.GT),
                        "fc_color_${win.name}_gt_${lose.name}",
                    )
                }
            }
        }

        // 9. SPECIAL_GIFT
        if (RandomRuleCategory.SPECIAL_GIFT in config.enabledRules) {
            val giftLoc = RoomId.entries.firstNotNullOfOrNull { r ->
                ItemType.entries.firstNotNullOfOrNull { t ->
                    witness[r][t]?.takeIf { it.isGift }?.let { r to it }
                }
            }
            if (giftLoc != null) {
                val (gRoom, gItem) = giftLoc
                val halfScopes = listOf(RoomScope.Upstairs, RoomScope.Downstairs, RoomScope.LeftSide, RoomScope.RightSide)
                val inScope = halfScopes.filter { gRoom in it.resolve() }.random(rng)
                offer(
                    RandomRuleCategory.SPECIAL_GIFT,
                    ConditionSpec.GiftRule("tmp", GiftRequirement.IN_SCOPE, scope = inScope),
                    "gift_in_${inScope.zhLabel()}",
                )
                val otherRoom = RoomId.entries.filter { it != gRoom }.random(rng)
                offer(
                    RandomRuleCategory.SPECIAL_GIFT,
                    ConditionSpec.GiftRule("tmp", GiftRequirement.NOT_IN_SCOPE, scope = RoomScope.SingleRoom(otherRoom)),
                    "gift_not_${otherRoom.name}",
                )
                if (witness[gRoom].wallColor == gItem.color) {
                    offer(
                        RandomRuleCategory.SPECIAL_GIFT,
                        ConditionSpec.GiftRule("tmp", GiftRequirement.MATCH_WALL_COLOR),
                        "gift_match_wall",
                    )
                }
                val comp = witness[gRoom].allItems().firstOrNull { !it.isGift }
                if (comp != null) {
                    offer(
                        RandomRuleCategory.SPECIAL_GIFT,
                        ConditionSpec.GiftRule("tmp", GiftRequirement.ROOM_HAS_COMPANION, companionFilter = ItemFilter(type = comp.type)),
                        "gift_comp_${comp.type.name}",
                    )
                }
            }
        }

        // 10. SPECIAL_CAR
        if (RandomRuleCategory.SPECIAL_CAR in config.enabledRules) {
            val allCar = witness.carCabin + witness.carRoof
            if (allCar.isNotEmpty()) {
                offer(
                    RandomRuleCategory.SPECIAL_CAR,
                    ConditionSpec.CarPackingRule("tmp", CarZoneScope.ANY_CAR, ItemFilter(), CompareOp.GTE, allCar.size),
                    "car_total_gte",
                )
                // Cabin style/type count
                for (st in ItemStyle.entries) {
                    val cnt = witness.carCabin.count { it.style == st }
                    if (cnt >= 1) {
                        offer(
                            RandomRuleCategory.SPECIAL_CAR,
                            ConditionSpec.CarPackingRule("tmp", CarZoneScope.CABIN, ItemFilter(style = st), CompareOp.GTE, cnt),
                            "car_cabin_style_${st.name}",
                        )
                    }
                }
                // Roof prohibition for a type not on roof
                val absentRoofType = ItemType.entries.firstOrNull { t -> witness.carRoof.none { it.type == t } }
                if (absentRoofType != null) {
                    offer(
                        RandomRuleCategory.SPECIAL_CAR,
                        ConditionSpec.CarPackingRule("tmp", CarZoneScope.ROOF, ItemFilter(type = absentRoofType), CompareOp.EQ, 0),
                        "car_roof_no_${absentRoofType.name}",
                    )
                }
                // All matching color/style loaded in car
                val houseItems = witness.rooms.values.flatMap { it.allItems() }
                for (col in ItemColor.entries) {
                    if (allCar.any { it.color == col } && houseItems.none { it.color == col }) {
                        offer(
                            RandomRuleCategory.SPECIAL_CAR,
                            ConditionSpec.CarPackingRule("tmp", CarZoneScope.ANY_CAR, ItemFilter(color = col), allMatchingMustBeLoaded = true),
                            "car_all_col_${col.name}",
                        )
                    }
                }
            }
        }

        // 11. SPECIAL_CHILD
        if (RandomRuleCategory.SPECIAL_CHILD in config.enabledRules) {
            val cr = witness.childRoom
            if (cr != null) {
                val halfScopes = listOf(RoomScope.Upstairs, RoomScope.Downstairs, RoomScope.LeftSide, RoomScope.RightSide)
                val inSc = halfScopes.filter { cr in it.resolve() }.random(rng)
                offer(
                    RandomRuleCategory.SPECIAL_CHILD,
                    ConditionSpec.ChildRule("tmp", ChildRequirement.IN_SCOPE, scope = inSc),
                    "child_in_${inSc.zhLabel()}",
                )
                val wc = witness[cr].wallColor
                val otherWc = ItemColor.entries.filter { it != wc }.random(rng)
                offer(
                    RandomRuleCategory.SPECIAL_CHILD,
                    ConditionSpec.ChildRule("tmp", ChildRequirement.ROOM_WALL_COLOR, colors = setOf(wc, otherWc)),
                    "child_wall_pair",
                )
                val presentItem = witness[cr].allItems().firstOrNull()
                if (presentItem != null) {
                    offer(
                        RandomRuleCategory.SPECIAL_CHILD,
                        ConditionSpec.ChildRule("tmp", ChildRequirement.ROOM_REQUIRE_ITEM, filter = ItemFilter(type = presentItem.type)),
                        "child_req_${presentItem.type.name}",
                    )
                }
                val absentStyle = ItemStyle.entries.firstOrNull { st -> witness[cr].allItems().none { it.style == st } }
                if (absentStyle != null) {
                    offer(
                        RandomRuleCategory.SPECIAL_CHILD,
                        ConditionSpec.ChildRule("tmp", ChildRequirement.ROOM_FORBID_ITEM, filter = ItemFilter(style = absentStyle)),
                        "child_forbid_${absentStyle.name}",
                    )
                }
            }
        }

        return out
    }

    private fun harvestBasicSupplements(
        witness: HouseState,
        initial: HouseState,
        rng: Random,
    ): List<CategorizedCandidate> {
        val tempCfg = RandomLevelConfig(
            enabledRules = setOf(RandomRuleCategory.WALL_COLOR, RandomRuleCategory.ITEM_COUNT, RandomRuleCategory.EMPTY_SLOT)
        )
        return harvestCandidates(witness, initial, tempCfg, rng)
    }

    private fun selectBalancedConditions(
        pool: List<CategorizedCandidate>,
        enabledRules: Set<RandomRuleCategory>,
        totalNeeded: Int,
        rng: Random,
    ): List<CategorizedCandidate> {
        val chosen = mutableListOf<CategorizedCandidate>()
        val usedKeys = mutableSetOf<String>()
        val byCategory = pool.groupBy { it.category }.mapValues { (_, list) ->
            list.shuffled(rng).sortedByDescending { it.unsatisfiedAtStart }.toMutableList()
        }

        // Priority pass 1: Guarantee representation from enabled Special rules first, then Advanced, then Basic
        val priorityOrder = enabledRules.sortedByDescending {
            when (it.group) {
                RandomRuleGroup.SPECIAL -> 3
                RandomRuleGroup.ADVANCED -> 2
                RandomRuleGroup.BASIC -> 1
            }
        }
        // Special rules get up to 2 conditions if space allows; others 1 in pass 1
        for (cat in priorityOrder) {
            if (chosen.size >= totalNeeded) break
            val list = byCategory[cat] ?: continue
            val quota = if (cat.group == RandomRuleGroup.SPECIAL && totalNeeded >= 6) 2 else 1
            var taken = 0
            while (taken < quota && list.isNotEmpty() && chosen.size < totalNeeded) {
                val next = list.removeFirst()
                if (usedKeys.add(next.dedupKey)) {
                    chosen += next
                    taken++
                }
            }
        }

        // Fill remaining slots round-robin across all remaining candidates, favoring unsatisfiedAtStart
        val remaining = byCategory.values.flatten()
            .filter { it.dedupKey !in usedKeys }
            .shuffled(rng)
            .sortedByDescending { it.unsatisfiedAtStart }

        for (cand in remaining) {
            if (chosen.size >= totalNeeded) break
            if (usedKeys.add(cand.dedupKey)) {
                chosen += cand
            }
        }
        return chosen
    }

    private fun seedToShortCode(seed: Int): String {
        val alphabet = "23456789ABCDEFGHJKLMNPQRSTUVWXYZ"
        var n = (seed.toLong() and 0x7FFFFFFFL)
        return buildString {
            repeat(4) {
                append(alphabet[(n % alphabet.length).toInt()])
                n /= alphabet.length
            }
        }
    }

    private fun ConditionSpec.reId(newId: String): ConditionSpec = when (this) {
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
}
