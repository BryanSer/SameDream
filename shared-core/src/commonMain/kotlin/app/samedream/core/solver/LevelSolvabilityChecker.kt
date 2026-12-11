package app.samedream.core.solver

import app.samedream.core.condition.*
import app.samedream.core.level.LevelPackV1
import app.samedream.core.model.*
import kotlinx.coroutines.yield
import kotlinx.serialization.Serializable
import kotlin.random.Random

@Serializable
data class LevelValidationReport(
    val isSolvable: Boolean,
    val alreadySolvedAtStart: Boolean,
    val estimatedMinMoves: Int?,
    val sampleSolution: HouseState? = null,
    val conflictHints: List<String> = emptyList(),
    val hardestConditionIds: List<String> = emptyList(),
)

/**
 * Cooperative coroutine-chunked CSP + guided local search solver.
 * Yields periodically so Kotlin/Wasm single-threaded browser UI stays 60fps responsive.
 */
object LevelSolvabilityChecker {

    suspend fun validate(
        level: LevelPackV1,
        activePlayerCount: Int = level.meta.maxPlayers,
        maxIterations: Int = 2400,
        seed: Int = 42,
    ): LevelValidationReport = runSearch(level, activePlayerCount, maxIterations, seed) { yield() }

    /** Non-suspending variant for Cloudflare Worker / JS bridge validation (budgeted for <15ms CPU). */
    fun validateSync(
        level: LevelPackV1,
        activePlayerCount: Int = level.meta.maxPlayers,
        maxIterations: Int = 1400,
        seed: Int = 42,
    ): LevelValidationReport {
        val allConditions = level.resolveSeatConditions(activePlayerCount).flatten()
        val early = preCheck(level, allConditions)
        if (early != null) return early

        val rng = Random(seed)
        val restarts = 6
        val stepsPerRestart = maxIterations / restarts
        return executeSearchLoop(level, allConditions, restarts, stepsPerRestart, rng)
    }

    private suspend fun runSearch(
        level: LevelPackV1,
        activePlayerCount: Int,
        maxIterations: Int,
        seed: Int,
        onCheckpoint: suspend () -> Unit,
    ): LevelValidationReport {
        val allConditions = level.resolveSeatConditions(activePlayerCount).flatten()
        val early = preCheck(level, allConditions)
        if (early != null) return early

        val rng = Random(seed)
        val restarts = 8
        val stepsPerRestart = maxIterations / restarts
        var bestSolution: HouseState? = null
        var bestMoves = Int.MAX_VALUE
        var lowestUnsat = Int.MAX_VALUE
        val unsatVotes = mutableMapOf<String, Int>()

        for (r in 0 until restarts) {
            var current = if (r == 0) level.initialHouse else randomPerturb(level.initialHouse, level.victoryConfig, rng, 6)
            var currentCost = countUnsatisfied(current, allConditions)

            for (step in 0 until stepsPerRestart) {
                if (step % 200 == 0) onCheckpoint()
                if (currentCost == 0) {
                    val moves = minMovesDistance(level.initialHouse, current)
                    if (moves < bestMoves) {
                        bestMoves = moves
                        bestSolution = current
                    }
                    break
                }

                var bestNeighbor = current
                var bestNeighborCost = Int.MAX_VALUE
                repeat(14) {
                    val candidate = randomNeighbor(current, level.victoryConfig, rng)
                    val c = countUnsatisfied(candidate, allConditions)
                    if (c < bestNeighborCost || (c == bestNeighborCost && rng.nextBoolean())) {
                        bestNeighbor = candidate
                        bestNeighborCost = c
                    }
                }
                if (bestNeighborCost <= currentCost || rng.nextDouble() < 0.08) {
                    current = bestNeighbor
                    currentCost = bestNeighborCost
                }
            }
            if (currentCost == 0) {
                val moves = minMovesDistance(level.initialHouse, current)
                if (moves < bestMoves) {
                    bestMoves = moves
                    bestSolution = current
                }
            } else {
                if (currentCost <= lowestUnsat + 1) {
                    if (currentCost < lowestUnsat) lowestUnsat = currentCost
                    for (cond in allConditions) {
                        if (!ConditionEvaluator.isSatisfied(current, cond)) {
                            unsatVotes[cond.id] = (unsatVotes[cond.id] ?: 0) + 1
                        }
                    }
                }
            }
        }

        return buildFinalReport(level, allConditions, bestSolution, bestMoves, unsatVotes)
    }

    private fun executeSearchLoop(
        level: LevelPackV1,
        allConditions: List<ConditionSpec>,
        restarts: Int,
        stepsPerRestart: Int,
        rng: Random,
    ): LevelValidationReport {
        var bestSolution: HouseState? = null
        var bestMoves = Int.MAX_VALUE
        var lowestUnsat = Int.MAX_VALUE
        val unsatVotes = mutableMapOf<String, Int>()

        for (r in 0 until restarts) {
            var current = if (r == 0) level.initialHouse else randomPerturb(level.initialHouse, level.victoryConfig, rng, 6)
            var currentCost = countUnsatisfied(current, allConditions)

            for (step in 0 until stepsPerRestart) {
                if (currentCost == 0) {
                    val moves = minMovesDistance(level.initialHouse, current)
                    if (moves < bestMoves) {
                        bestMoves = moves
                        bestSolution = current
                    }
                    break
                }
                var bestNeighbor = current
                var bestNeighborCost = Int.MAX_VALUE
                repeat(12) {
                    val candidate = randomNeighbor(current, level.victoryConfig, rng)
                    val c = countUnsatisfied(candidate, allConditions)
                    if (c < bestNeighborCost || (c == bestNeighborCost && rng.nextBoolean())) {
                        bestNeighbor = candidate
                        bestNeighborCost = c
                    }
                }
                if (bestNeighborCost <= currentCost || rng.nextDouble() < 0.08) {
                    current = bestNeighbor
                    currentCost = bestNeighborCost
                }
            }
            if (currentCost == 0) {
                val moves = minMovesDistance(level.initialHouse, current)
                if (moves < bestMoves) {
                    bestMoves = moves
                    bestSolution = current
                }
            } else if (currentCost <= lowestUnsat + 1) {
                if (currentCost < lowestUnsat) lowestUnsat = currentCost
                for (cond in allConditions) {
                    if (!ConditionEvaluator.isSatisfied(current, cond)) {
                        unsatVotes[cond.id] = (unsatVotes[cond.id] ?: 0) + 1
                    }
                }
            }
        }
        return buildFinalReport(level, allConditions, bestSolution, bestMoves, unsatVotes)
    }

    private fun preCheck(
        level: LevelPackV1,
        allConditions: List<ConditionSpec>,
    ): LevelValidationReport? {
        val startUnsat = countUnsatisfied(level.initialHouse, allConditions)
        if (startUnsat == 0) {
            return LevelValidationReport(
                isSolvable = true,
                alreadySolvedAtStart = true,
                estimatedMinMoves = 0,
                sampleSolution = level.initialHouse,
                conflictHints = listOf("初始房屋状态已经满足全部条件，开局即胜利，请调整初始摆设或添加新条件。"),
            )
        }

        val (staticConflicts, conflictIds) = detectStaticConflicts(allConditions)
        if (staticConflicts.isNotEmpty()) {
            return LevelValidationReport(
                isSolvable = false,
                alreadySolvedAtStart = false,
                estimatedMinMoves = null,
                conflictHints = staticConflicts,
                hardestConditionIds = conflictIds.distinct().take(4),
            )
        }
        return null
    }

    private fun buildFinalReport(
        level: LevelPackV1,
        allConditions: List<ConditionSpec>,
        bestSolution: HouseState?,
        bestMoves: Int,
        unsatVotes: Map<String, Int>,
    ): LevelValidationReport {
        if (bestSolution != null) {
            val hints = buildList {
                if (bestMoves > level.victoryConfig.maxRounds) {
                    add("当前估算最少需要 $bestMoves 步，超过最大回合数 ${level.victoryConfig.maxRounds}，建议调大回合上限。")
                }
            }
            return LevelValidationReport(
                isSolvable = true,
                alreadySolvedAtStart = false,
                estimatedMinMoves = bestMoves,
                sampleSolution = bestSolution,
                conflictHints = hints,
            )
        }

        val hardestIds = unsatVotes.entries
            .sortedByDescending { it.value }
            .take(3)
            .map { it.key }
        val condMap = allConditions.associateBy { it.id }
        val hints = buildList {
            add("暂时未能找到全部满足的摆放方案，部分室友心愿可能存在冲突。")
            if (hardestIds.isNotEmpty()) {
                val names = hardestIds.mapNotNull { id -> condMap[id]?.let { "「${ConditionFormatterZh.format(it)}」" } }
                if (names.isNotEmpty()) {
                    add("较容易互相冲突的心愿：${names.joinToString("、")}")
                }
            }
        }
        return LevelValidationReport(
            isSolvable = false,
            alreadySolvedAtStart = false,
            estimatedMinMoves = null,
            conflictHints = hints,
            hardestConditionIds = hardestIds,
        )
    }

    private fun countUnsatisfied(house: HouseState, conditions: List<ConditionSpec>): Int =
        conditions.count { !ConditionEvaluator.isSatisfied(house, it) }

    private fun detectStaticConflicts(conditions: List<ConditionSpec>): Pair<List<String>, List<String>> {
        val hints = mutableListOf<String>()
        val ids = mutableListOf<String>()

        // 1. Wall color hard contradictions per room
        val allowedPerRoom = RoomId.entries.associateWith { ItemColor.entries.toMutableSet() }
        val wallRuleIdsByRoom = RoomId.entries.associateWith { mutableListOf<String>() }
        for (c in conditions) {
            if (c is ConditionSpec.WallColorRule) {
                val rooms = c.scope.resolve()
                when (c.quantifier) {
                    WallQuantifier.ALL -> rooms.forEach { r ->
                        allowedPerRoom[r]!!.retainAll(c.colors)
                        wallRuleIdsByRoom[r]!!.add(c.id)
                    }
                    WallQuantifier.NONE -> rooms.forEach { r ->
                        allowedPerRoom[r]!!.removeAll(c.colors)
                        wallRuleIdsByRoom[r]!!.add(c.id)
                    }
                    WallQuantifier.AT_LEAST -> {
                        if (c.minCount > rooms.size) {
                            hints += "心愿「${ConditionFormatterZh.format(c)}」要求数量超过该区域房间数（${rooms.size} 间）。"
                            ids += c.id
                        }
                    }
                }
            }
        }
        for ((room, allowed) in allowedPerRoom) {
            if (allowed.isEmpty()) {
                hints += "${room.zhLabel}的墙色要求互相矛盾，不存在任何可选墙色。"
                ids += wallRuleIdsByRoom[room]!!
            }
        }

        // 2. Wall distinctness vs available colors & adjacent wall contradictions
        val hasAdjDiff = conditions.firstOrNull { it is ConditionSpec.AdjacentRoomsRule && it.relation == AdjacentRelation.WALL_COLOR_DIFF }
        val hasAdjSame = conditions.firstOrNull { it is ConditionSpec.AdjacentRoomsRule && it.relation == AdjacentRelation.WALL_COLOR_SAME }
        if (hasAdjDiff != null && hasAdjSame != null) {
            hints += "相邻房间墙色不能同时要求「全部不同」和「全部相同」。"
            ids += listOf(hasAdjDiff.id, hasAdjSame.id)
        }
        for (c in conditions) {
            if (c is ConditionSpec.AttributeUniquenessRule && c.target == AttributeTarget.WALL_COLOR) {
                val rooms = c.scope.resolve()
                if (c.mode == UniquenessMode.ALL_DISTINCT) {
                    val unionColors = rooms.flatMap { allowedPerRoom[it]!! }.toSet()
                    if (unionColors.size < rooms.size) {
                        hints += "条件「${ConditionFormatterZh.format(c)}」需要 ${rooms.size} 种不同墙色，但当前可用墙色仅剩 ${unionColors.size} 种。"
                        ids += c.id
                    }
                } else if (c.mode == UniquenessMode.ALL_SAME && rooms.size == 4 && hasAdjDiff != null) {
                    hints += "「全屋墙色完全一致」与「相邻房间墙色不能相同」互相矛盾。"
                    ids += listOf(c.id, hasAdjDiff.id)
                }
            }
        }

        // 3. Slot capacity & impossible non-orthogonal item filter checks
        for (c in conditions) {
            when (c) {
                is ConditionSpec.ItemCountRule -> {
                    val catalogMatches = FurnitureCatalog.all12.filter { c.filter.matches(it) }
                    val roomCount = c.scope.resolve().size
                    val distinctSlotTypes = catalogMatches.map { it.type }.toSet().size
                    val maxSlots = distinctSlotTypes * roomCount
                    val impossible = when (c.op) {
                        CompareOp.EQ, CompareOp.GTE -> c.target > maxSlots
                        CompareOp.GT -> c.target >= maxSlots
                        else -> false
                    }
                    if (impossible) {
                        val reason = if (catalogMatches.isEmpty()) {
                            "心愿「${ConditionFormatterZh.format(c)}」中的物品在 12 件家具图鉴中不存在。"
                        } else {
                            "心愿「${ConditionFormatterZh.format(c)}」超出该区域可摆放位置上限（$maxSlots 个）。"
                        }
                        hints += reason
                        ids += c.id
                    }
                }
                is ConditionSpec.PerRoomItemCountRule -> {
                    val catalogMatches = FurnitureCatalog.all12.filter { c.filter.matches(it) }
                    val maxPerRoom = catalogMatches.map { it.type }.toSet().size
                    val impossible = when (c.op) {
                        CompareOp.EQ, CompareOp.GTE -> c.target > maxPerRoom
                        CompareOp.GT -> c.target >= maxPerRoom
                        else -> false
                    }
                    if (impossible) {
                        val reason = if (catalogMatches.isEmpty()) {
                            "心愿「${ConditionFormatterZh.format(c)}」中的物品在 12 件家具图鉴中不存在。"
                        } else {
                            "心愿「${ConditionFormatterZh.format(c)}」超过单间房可摆放位置上限（$maxPerRoom 个）。"
                        }
                        hints += reason
                        ids += c.id
                    }
                }
                is ConditionSpec.EmptySlotRule -> {
                    val roomCount = c.scope.resolve().size
                    val maxSlots = if (c.slotType != null) roomCount else roomCount * 3
                    val impossible = when (c.op) {
                        CompareOp.EQ, CompareOp.GTE -> c.target > maxSlots
                        CompareOp.GT -> c.target >= maxSlots
                        else -> false
                    }
                    if (impossible) {
                        hints += "心愿「${ConditionFormatterZh.format(c)}」要求的留空位置超出上限（$maxSlots 个）。"
                        ids += c.id
                    }
                }
                else -> Unit
            }
        }

        return hints to ids
    }

    private fun randomPerturb(base: HouseState, config: VictoryConfig, rng: Random, count: Int): HouseState {
        var h = base
        repeat(count) {
            h = randomNeighbor(h, config, rng)
        }
        return h
    }

    private fun randomNeighbor(house: HouseState, config: VictoryConfig, rng: Random): HouseState {
        val allowed = config.allowedActions
        val sr = config.specialRules
        val roll = rng.nextInt(100)

        // Special actions: MoveGift / LoadToCar / UnloadFromCar / MoveChild
        if (sr.enableChild && house.childRoom != null && ActionKind.MOVE_CHILD in allowed && roll in 0..14) {
            val dest = RoomId.entries[rng.nextInt(RoomId.entries.size)]
            return house.copy(childRoom = dest)
        }
        if (sr.enableGifts && ActionKind.MOVE_GIFT in allowed && roll in 15..29) {
            val gifts = house.allGiftLocations()
            if (gifts.isNotEmpty()) {
                val (fromRoom, gift) = gifts[rng.nextInt(gifts.size)]
                val emptyTargets = RoomId.entries.filter { it != fromRoom && house[it][gift.type] == null }
                if (emptyTargets.isNotEmpty()) {
                    val dest = emptyTargets[rng.nextInt(emptyTargets.size)]
                    return house.applyAction(PlayerAction.MoveGift(fromRoom, gift.type, dest))
                }
            }
        }
        if (sr.enableCar && roll in 30..58) {
            val tryLoad = rng.nextInt(100) < 65
            if (tryLoad && ActionKind.LOAD_TO_CAR in allowed) {
                val zone = if (rng.nextBoolean()) CarZone.CABIN else CarZone.ROOF
                val cap = if (zone == CarZone.CABIN) sr.carCabinCapacity else sr.carRoofCapacity
                if (house.carItems(zone).size < cap) {
                    val occupied = RoomId.entries.flatMap { r ->
                        house[r].slotEntries().mapNotNull { (s, it) -> if (it != null) r to s else null }
                    }
                    if (occupied.isNotEmpty()) {
                        val (r, s) = occupied[rng.nextInt(occupied.size)]
                        return house.applyAction(PlayerAction.LoadToCar(r, s, zone))
                    }
                }
            } else if (ActionKind.UNLOAD_FROM_CAR in allowed) {
                val zone = if (house.carCabin.isNotEmpty() && (house.carRoof.isEmpty() || rng.nextBoolean())) CarZone.CABIN else CarZone.ROOF
                val list = house.carItems(zone)
                if (list.isNotEmpty()) {
                    val idx = rng.nextInt(list.size)
                    val item = list[idx]
                    val emptyRooms = RoomId.entries.filter { house[it][item.type] == null }
                    if (emptyRooms.isNotEmpty()) {
                        val dest = emptyRooms[rng.nextInt(emptyRooms.size)]
                        return house.applyAction(PlayerAction.UnloadFromCar(zone, idx, dest))
                    }
                }
            }
        }

        val room = RoomId.entries[rng.nextInt(RoomId.entries.size)]
        val rs = house[room]
        return when {
            roll < 35 && ActionKind.PAINT in allowed -> {
                val color = ItemColor.entries[rng.nextInt(ItemColor.entries.size)]
                house.updateRoom(room) { it.copy(wallColor = color) }
            }
            roll < 55 && ActionKind.REMOVE in allowed -> {
                val slot = ItemType.entries[rng.nextInt(ItemType.entries.size)]
                val existing = rs[slot]
                if (existing == null || existing.isGift) return house
                house.updateRoom(room) { it.withSlot(slot, null) }
            }
            else -> {
                val slot = ItemType.entries[rng.nextInt(ItemType.entries.size)]
                val existing = rs[slot]
                if (existing != null && existing.isGift) return house
                if (existing == null && ActionKind.ADD !in allowed) return house
                if (existing != null && ActionKind.SWAP !in allowed) return house
                val item = FurnitureCatalog.item(
                    type = slot,
                    style = ItemStyle.entries[rng.nextInt(ItemStyle.entries.size)],
                )
                house.updateRoom(room) { it.withSlot(slot, item) }
            }
        }
    }

    fun minMovesDistance(a: HouseState, b: HouseState): Int {
        var moves = 0
        for (room in RoomId.entries) {
            val ra = a[room]
            val rb = b[room]
            if (ra.wallColor != rb.wallColor) moves++
            for (slot in ItemType.entries) {
                if (ra[slot] != rb[slot]) moves++
            }
        }
        if (a.childRoom != b.childRoom) moves++
        moves += kotlin.math.abs(a.carCabin.size - b.carCabin.size) + kotlin.math.abs(a.carRoof.size - b.carRoof.size)
        return moves.coerceAtLeast(1)
    }
}
