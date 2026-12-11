package app.samedream.core.condition

import app.samedream.core.model.HouseState
import app.samedream.core.model.ItemType
import app.samedream.core.model.RoomId
import kotlinx.serialization.Serializable

@Serializable
enum class ConditionVisibility {
    MY_SECRET,
    PUBLIC_REVEALED,
    PRIVATE_NOTE_RECEIVED,
}

@Serializable
enum class ConditionDelta {
    NEWLY_SATISFIED,
    NEWLY_BROKEN,
    STAYED_SATISFIED,
    STAYED_UNSATISFIED,
}

@Serializable
enum class HighlightKind {
    POSITIVE,
    CONFLICT,
    ACTIONABLE_EMPTY,
    COMPARE_A,
    COMPARE_B,
}

@Serializable
data class SlotHighlight(
    val room: RoomId,
    val slot: ItemType,
    val kind: HighlightKind,
    val badgeSymbol: String? = null,
)

@Serializable
data class RoomEdgeHighlight(
    val roomA: RoomId,
    val roomB: RoomId,
    val kind: HighlightKind,
)

@Serializable
data class ConditionHighlightSet(
    val spotlightRooms: Set<RoomId> = emptySet(),
    val wallHighlights: Map<RoomId, HighlightKind> = emptyMap(),
    val slotHighlights: List<SlotHighlight> = emptyList(),
    val linkEdges: List<RoomEdgeHighlight> = emptyList(),
)

@Serializable
data class ConditionEvalTrace(
    val conditionId: String,
    val ownerPlayerId: String,
    val ownerName: String = "",
    val visibility: ConditionVisibility = ConditionVisibility.MY_SECRET,
    val isSatisfied: Boolean,
    val formattedTextZh: String,
    val progressBadge: String? = null,
    val delta: ConditionDelta = ConditionDelta.STAYED_UNSATISFIED,
    val highlight: ConditionHighlightSet = ConditionHighlightSet(),
)

object ConditionEvaluator {

    fun isSatisfied(house: HouseState, spec: ConditionSpec): Boolean =
        evaluateRaw(house, spec).satisfied

    fun evaluateWithTrace(
        house: HouseState,
        prevHouse: HouseState?,
        spec: ConditionSpec,
        ownerPlayerId: String,
        ownerName: String = "",
        visibility: ConditionVisibility = ConditionVisibility.MY_SECRET,
    ): ConditionEvalTrace {
        val now = evaluateRaw(house, spec)
        val prevSat = prevHouse?.let { evaluateRaw(it, spec).satisfied } ?: now.satisfied
        val delta = when {
            !prevSat && now.satisfied -> ConditionDelta.NEWLY_SATISFIED
            prevSat && !now.satisfied -> ConditionDelta.NEWLY_BROKEN
            now.satisfied -> ConditionDelta.STAYED_SATISFIED
            else -> ConditionDelta.STAYED_UNSATISFIED
        }
        return ConditionEvalTrace(
            conditionId = spec.id,
            ownerPlayerId = ownerPlayerId,
            ownerName = ownerName,
            visibility = visibility,
            isSatisfied = now.satisfied,
            formattedTextZh = ConditionFormatterZh.format(spec),
            progressBadge = now.progress,
            delta = delta,
            highlight = now.highlight,
        )
    }

    private data class RawEval(
        val satisfied: Boolean,
        val progress: String?,
        val highlight: ConditionHighlightSet,
    )

    private fun evaluateRaw(house: HouseState, spec: ConditionSpec): RawEval = when (spec) {
        is ConditionSpec.WallColorRule -> evalWallColor(house, spec)
        is ConditionSpec.ItemCountRule -> evalItemCount(house, spec)
        is ConditionSpec.PerRoomItemCountRule -> evalPerRoomItemCount(house, spec)
        is ConditionSpec.EmptySlotRule -> evalEmptySlot(house, spec)
        is ConditionSpec.MatchWallColorRule -> evalMatchWall(house, spec)
        is ConditionSpec.RoomCoexistenceRule -> evalCoexistence(house, spec)
        is ConditionSpec.AttributeUniquenessRule -> evalUniqueness(house, spec)
        is ConditionSpec.AttributeCoverageRule -> evalCoverage(house, spec)
        is ConditionSpec.ScopeCountCompareRule -> evalScopeCompare(house, spec)
        is ConditionSpec.AdjacentRoomsRule -> evalAdjacent(house, spec)
        is ConditionSpec.FilterCountCompareRule -> evalFilterCompare(house, spec)
        is ConditionSpec.GiftRule -> evalGiftRule(house, spec)
        is ConditionSpec.CarPackingRule -> evalCarPacking(house, spec)
        is ConditionSpec.ChildRule -> evalChildRule(house, spec)
    }

    private fun evalWallColor(house: HouseState, spec: ConditionSpec.WallColorRule): RawEval {
        val rooms = spec.scope.resolve()
        val matching = rooms.filter { house[it].wallColor in spec.colors }
        val wallMap = mutableMapOf<RoomId, HighlightKind>()
        val satisfied = when (spec.quantifier) {
            WallQuantifier.ALL -> {
                rooms.forEach { r ->
                    wallMap[r] = if (r in matching) HighlightKind.POSITIVE else HighlightKind.CONFLICT
                }
                matching.size == rooms.size
            }
            WallQuantifier.NONE -> {
                rooms.forEach { r ->
                    wallMap[r] = if (r in matching) HighlightKind.CONFLICT else HighlightKind.POSITIVE
                }
                matching.isEmpty()
            }
            WallQuantifier.AT_LEAST -> {
                val ok = matching.size >= spec.minCount
                rooms.forEach { r ->
                    wallMap[r] = when {
                        r in matching -> HighlightKind.POSITIVE
                        !ok -> HighlightKind.ACTIONABLE_EMPTY
                        else -> HighlightKind.POSITIVE
                    }
                }
                ok
            }
        }
        val badge = when (spec.quantifier) {
            WallQuantifier.ALL -> "${matching.size}/${rooms.size}"
            WallQuantifier.NONE -> if (matching.isEmpty()) "0 违规" else "违规 ${matching.size}"
            WallQuantifier.AT_LEAST -> "${matching.size}/${spec.minCount}"
        }
        return RawEval(satisfied, badge, ConditionHighlightSet(spotlightRooms = rooms, wallHighlights = wallMap))
    }

    private fun evalItemCount(house: HouseState, spec: ConditionSpec.ItemCountRule): RawEval {
        val rooms = spec.scope.resolve()
        val matched = mutableListOf<Pair<RoomId, ItemType>>()
        val emptySlots = mutableListOf<Pair<RoomId, ItemType>>()
        for (r in rooms) {
            for ((slot, item) in house[r].slotEntries()) {
                if (item != null && spec.filter.matches(item)) {
                    matched += r to slot
                } else if (item == null && (spec.filter.type == null || spec.filter.type == slot)) {
                    emptySlots += r to slot
                }
            }
        }
        val ok = spec.op.test(matched.size, spec.target)
        val isProhibition = (spec.op == CompareOp.EQ && spec.target == 0) ||
            (spec.op == CompareOp.LTE && matched.size > spec.target) ||
            (spec.op == CompareOp.LT && matched.size >= spec.target) ||
            (spec.op == CompareOp.EQ && matched.size > spec.target)

        val slots = buildList {
            for ((r, s) in matched) {
                add(
                    SlotHighlight(
                        room = r,
                        slot = s,
                        kind = if (!ok && isProhibition) HighlightKind.CONFLICT else HighlightKind.POSITIVE,
                        badgeSymbol = if (!ok && isProhibition) "!" else "✓",
                    )
                )
            }
            if (!ok && !isProhibition) {
                for ((r, s) in emptySlots) {
                    add(SlotHighlight(r, s, HighlightKind.ACTIONABLE_EMPTY, "+"))
                }
            }
        }
        val badge = if (spec.op == CompareOp.EQ && spec.target == 0) {
            if (ok) "0 违规" else "违规 ${matched.size}"
        } else {
            "${matched.size}/${spec.target}"
        }
        return RawEval(ok, badge, ConditionHighlightSet(spotlightRooms = rooms, slotHighlights = slots))
    }

    private fun evalPerRoomItemCount(house: HouseState, spec: ConditionSpec.PerRoomItemCountRule): RawEval {
        val rooms = spec.scope.resolve()
        var okRooms = 0
        val wallMap = mutableMapOf<RoomId, HighlightKind>()
        val slots = mutableListOf<SlotHighlight>()
        for (r in rooms) {
            val matched = house[r].slotEntries().filter { (_, item) -> item != null && spec.filter.matches(item) }
            val roomOk = spec.op.test(matched.size, spec.target)
            if (roomOk) okRooms++
            wallMap[r] = if (roomOk) HighlightKind.POSITIVE else HighlightKind.CONFLICT
            val tooMany = !roomOk && (
                (spec.op == CompareOp.EQ && matched.size > spec.target) ||
                    spec.op == CompareOp.LTE || spec.op == CompareOp.LT
                )
            for ((slot, _) in matched) {
                slots += SlotHighlight(
                    room = r,
                    slot = slot,
                    kind = if (tooMany) HighlightKind.CONFLICT else HighlightKind.POSITIVE,
                    badgeSymbol = if (tooMany) "!" else "✓",
                )
            }
            if (!roomOk && !tooMany) {
                for ((slot, item) in house[r].slotEntries()) {
                    if (item == null && (spec.filter.type == null || spec.filter.type == slot)) {
                        slots += SlotHighlight(r, slot, HighlightKind.ACTIONABLE_EMPTY, "+")
                    }
                }
            }
        }
        val allOk = okRooms == rooms.size
        return RawEval(allOk, "$okRooms/${rooms.size} 房", ConditionHighlightSet(rooms, wallMap, slots))
    }

    private fun evalEmptySlot(house: HouseState, spec: ConditionSpec.EmptySlotRule): RawEval {
        val rooms = spec.scope.resolve()
        val empties = mutableListOf<Pair<RoomId, ItemType>>()
        val occupied = mutableListOf<Pair<RoomId, ItemType>>()
        for (r in rooms) {
            for ((slot, item) in house[r].slotEntries()) {
                if (spec.slotType != null && slot != spec.slotType) continue
                if (item == null) empties += r to slot else occupied += r to slot
            }
        }
        val ok = spec.op.test(empties.size, spec.target)
        val slots = buildList {
            for ((r, s) in empties) add(SlotHighlight(r, s, HighlightKind.POSITIVE, "✓"))
            if (!ok) {
                for ((r, s) in occupied) add(SlotHighlight(r, s, HighlightKind.CONFLICT, "!"))
            }
        }
        return RawEval(ok, "空位 ${empties.size}/${spec.target}", ConditionHighlightSet(rooms, slotHighlights = slots))
    }

    private fun evalMatchWall(house: HouseState, spec: ConditionSpec.MatchWallColorRule): RawEval {
        val rooms = spec.scope.resolve()
        val wallMap = mutableMapOf<RoomId, HighlightKind>()
        val slots = mutableListOf<SlotHighlight>()
        var violations = 0
        var checked = 0
        for (r in rooms) {
            val wall = house[r].wallColor
            var roomConflict = false
            var roomMatched = false
            for ((slot, item) in house[r].slotEntries()) {
                if (item == null || !spec.filter.matches(item)) continue
                checked++
                val ok = if (spec.mustMatch) item.color == wall else item.color != wall
                if (ok) {
                    roomMatched = true
                    slots += SlotHighlight(r, slot, HighlightKind.POSITIVE, "✓")
                } else {
                    roomConflict = true
                    violations++
                    slots += SlotHighlight(r, slot, HighlightKind.CONFLICT, "!")
                }
            }
            if (roomConflict) wallMap[r] = HighlightKind.CONFLICT
            else if (roomMatched) wallMap[r] = HighlightKind.POSITIVE
        }
        val ok = violations == 0
        val badge = if (ok) "匹配 $checked" else "冲突 $violations"
        return RawEval(ok, badge, ConditionHighlightSet(rooms, wallMap, slots))
    }

    private fun evalCoexistence(house: HouseState, spec: ConditionSpec.RoomCoexistenceRule): RawEval {
        val rooms = spec.scope.resolve()
        val wallMap = mutableMapOf<RoomId, HighlightKind>()
        val slots = mutableListOf<SlotHighlight>()
        var violations = 0
        for (r in rooms) {
            val rs = house[r]
            val wallMatch = spec.triggerWallColor == null || rs.wallColor == spec.triggerWallColor
            val itemMatch = spec.triggerItem == null || rs.allItems().any { spec.triggerItem.matches(it) }
            if (!(wallMatch && itemMatch)) continue

            val subjectSlots = rs.slotEntries().filter { (_, item) -> item != null && spec.subjectItem.matches(item) }
            when (spec.mode) {
                CoexistenceMode.FORBID_TOGETHER -> {
                    if (subjectSlots.isNotEmpty()) {
                        violations++
                        wallMap[r] = HighlightKind.CONFLICT
                        subjectSlots.forEach { (slot, _) -> slots += SlotHighlight(r, slot, HighlightKind.CONFLICT, "!") }
                    } else {
                        wallMap[r] = HighlightKind.POSITIVE
                    }
                }
                CoexistenceMode.REQUIRE_B_IF_A -> {
                    if (subjectSlots.isEmpty()) {
                        violations++
                        wallMap[r] = HighlightKind.CONFLICT
                        rs.slotEntries().forEach { (slot, item) ->
                            if (item == null && (spec.subjectItem.type == null || spec.subjectItem.type == slot)) {
                                slots += SlotHighlight(r, slot, HighlightKind.ACTIONABLE_EMPTY, "+")
                            }
                        }
                    } else {
                        wallMap[r] = HighlightKind.POSITIVE
                        subjectSlots.forEach { (slot, _) -> slots += SlotHighlight(r, slot, HighlightKind.POSITIVE, "✓") }
                    }
                }
            }
        }
        return RawEval(violations == 0, if (violations == 0) "合规" else "冲突 $violations", ConditionHighlightSet(rooms, wallMap, slots))
    }

    private fun evalUniqueness(house: HouseState, spec: ConditionSpec.AttributeUniquenessRule): RawEval {
        val rooms = spec.scope.resolve()
        val wallMap = mutableMapOf<RoomId, HighlightKind>()
        val slots = mutableListOf<SlotHighlight>()

        if (spec.target == AttributeTarget.WALL_COLOR) {
            val groups = rooms.groupBy { house[it].wallColor }
            val ok = when (spec.mode) {
                UniquenessMode.ALL_DISTINCT -> groups.size == rooms.size
                UniquenessMode.ALL_SAME -> groups.size <= 1
            }
            for ((_, groupRooms) in groups) {
                val conflict = when (spec.mode) {
                    UniquenessMode.ALL_DISTINCT -> groupRooms.size > 1
                    UniquenessMode.ALL_SAME -> !ok
                }
                groupRooms.forEach { wallMap[it] = if (conflict) HighlightKind.CONFLICT else HighlightKind.POSITIVE }
            }
            val badge = if (spec.mode == UniquenessMode.ALL_DISTINCT) "${groups.size}/${rooms.size} 色" else if (ok) "已统一" else "${groups.size} 种墙色"
            return RawEval(ok, badge, ConditionHighlightSet(rooms, wallMap))
        }

        val entries = buildList {
            for (r in rooms) {
                for ((slot, item) in house[r].slotEntries()) {
                    if (item != null && spec.filter.matches(item)) {
                        val key: Any = if (spec.target == AttributeTarget.ITEM_COLOR) item.color else item.style
                        add(Triple(r, slot, key))
                    }
                }
            }
        }
        val groups = entries.groupBy { it.third }
        val ok = when (spec.mode) {
            UniquenessMode.ALL_DISTINCT -> groups.size == entries.size
            UniquenessMode.ALL_SAME -> groups.size <= 1
        }
        for ((_, list) in groups) {
            val conflict = when (spec.mode) {
                UniquenessMode.ALL_DISTINCT -> list.size > 1
                UniquenessMode.ALL_SAME -> !ok
            }
            list.forEach { (r, slot, _) ->
                slots += SlotHighlight(r, slot, if (conflict) HighlightKind.CONFLICT else HighlightKind.POSITIVE, if (conflict) "!" else "✓")
            }
        }
        val badge = if (ok) "合规 (${entries.size})" else "重复/冲突"
        return RawEval(ok, badge, ConditionHighlightSet(rooms, slotHighlights = slots))
    }

    private fun evalCoverage(house: HouseState, spec: ConditionSpec.AttributeCoverageRule): RawEval {
        val rooms = spec.scope.resolve()
        val wallMap = mutableMapOf<RoomId, HighlightKind>()
        val slots = mutableListOf<SlotHighlight>()

        return when (spec.target) {
            AttributeTarget.WALL_COLOR -> {
                val present = rooms.map { house[it].wallColor }.toSet()
                val missing = spec.requiredColors - present
                rooms.forEach { r ->
                    if (house[r].wallColor in spec.requiredColors) wallMap[r] = HighlightKind.POSITIVE
                }
                val badge = if (missing.isEmpty()) "已集齐" else "缺:${missing.joinToString("") { it.zhLabel }}"
                RawEval(missing.isEmpty(), badge, ConditionHighlightSet(rooms, wallMap))
            }
            AttributeTarget.ITEM_COLOR -> {
                val found = mutableSetOf<app.samedream.core.model.ItemColor>()
                for (r in rooms) {
                    for ((slot, item) in house[r].slotEntries()) {
                        if (item != null && spec.filter.matches(item) && item.color in spec.requiredColors) {
                            found += item.color
                            slots += SlotHighlight(r, slot, HighlightKind.POSITIVE, "✓")
                        }
                    }
                }
                val missing = spec.requiredColors - found
                val badge = if (missing.isEmpty()) "已集齐" else "缺:${missing.joinToString("") { it.zhLabel }}"
                RawEval(missing.isEmpty(), badge, ConditionHighlightSet(rooms, slotHighlights = slots))
            }
            AttributeTarget.ITEM_STYLE -> {
                val found = mutableSetOf<app.samedream.core.model.ItemStyle>()
                for (r in rooms) {
                    for ((slot, item) in house[r].slotEntries()) {
                        if (item != null && spec.filter.matches(item) && item.style in spec.requiredStyles) {
                            found += item.style
                            slots += SlotHighlight(r, slot, HighlightKind.POSITIVE, "✓")
                        }
                    }
                }
                val missing = spec.requiredStyles - found
                val badge = if (missing.isEmpty()) "已集齐" else "缺:${missing.joinToString("/") { it.zhLabel }}"
                RawEval(missing.isEmpty(), badge, ConditionHighlightSet(rooms, slotHighlights = slots))
            }
        }
    }

    private fun evalScopeCompare(house: HouseState, spec: ConditionSpec.ScopeCountCompareRule): RawEval {
        val leftRooms = spec.leftScope.resolve()
        val rightRooms = spec.rightScope.resolve()
        val slots = mutableListOf<SlotHighlight>()
        val wallMap = mutableMapOf<RoomId, HighlightKind>()

        var leftCount = 0
        for (r in leftRooms) {
            wallMap[r] = HighlightKind.COMPARE_A
            for ((slot, item) in house[r].slotEntries()) {
                if (item != null && spec.filter.matches(item)) {
                    leftCount++
                    slots += SlotHighlight(r, slot, HighlightKind.COMPARE_A)
                }
            }
        }
        val rightFilter = spec.rightFilter ?: spec.filter
        var rightCount = 0
        for (r in rightRooms) {
            wallMap[r] = HighlightKind.COMPARE_B
            for ((slot, item) in house[r].slotEntries()) {
                if (item != null && rightFilter.matches(item)) {
                    rightCount++
                    slots += SlotHighlight(r, slot, HighlightKind.COMPARE_B)
                }
            }
        }
        val ok = spec.op.test(leftCount, rightCount)
        return RawEval(
            ok,
            "${spec.leftScope.zhLabel()} $leftCount vs ${spec.rightScope.zhLabel()} $rightCount",
            ConditionHighlightSet(leftRooms + rightRooms, wallMap, slots),
        )
    }

    private fun evalAdjacent(house: HouseState, spec: ConditionSpec.AdjacentRoomsRule): RawEval {
        val edges = mutableListOf<RoomEdgeHighlight>()
        val wallMap = mutableMapOf<RoomId, HighlightKind>()
        var violations = 0
        for ((a, b) in RoomId.ADJACENT_PAIRS) {
            val pairOk = when (spec.relation) {
                AdjacentRelation.WALL_COLOR_DIFF -> house[a].wallColor != house[b].wallColor
                AdjacentRelation.WALL_COLOR_SAME -> house[a].wallColor == house[b].wallColor
                AdjacentRelation.ITEM_COUNT_DIFF -> house[a].allItems().size != house[b].allItems().size
            }
            if (!pairOk) {
                violations++
                edges += RoomEdgeHighlight(a, b, HighlightKind.CONFLICT)
                wallMap[a] = HighlightKind.CONFLICT
                wallMap[b] = HighlightKind.CONFLICT
            } else {
                edges += RoomEdgeHighlight(a, b, HighlightKind.POSITIVE)
            }
        }
        RoomId.entries.forEach { r -> if (r !in wallMap) wallMap[r] = HighlightKind.POSITIVE }
        return RawEval(
            violations == 0,
            if (violations == 0) "全部合规" else "冲突 $violations 处",
            ConditionHighlightSet(RoomId.entries.toSet(), wallMap, linkEdges = edges),
        )
    }

    private fun evalFilterCompare(house: HouseState, spec: ConditionSpec.FilterCountCompareRule): RawEval {
        val rooms = spec.scope.resolve()
        val slots = mutableListOf<SlotHighlight>()
        var leftCount = 0
        var rightCount = 0
        for (r in rooms) {
            for ((slot, item) in house[r].slotEntries()) {
                if (item == null) continue
                val mLeft = spec.leftFilter.matches(item)
                val mRight = spec.rightFilter.matches(item)
                if (mLeft) {
                    leftCount++
                    slots += SlotHighlight(r, slot, HighlightKind.COMPARE_A)
                }
                if (mRight) {
                    rightCount++
                    if (!mLeft) slots += SlotHighlight(r, slot, HighlightKind.COMPARE_B)
                }
            }
        }
        val ok = spec.op.test(leftCount, rightCount)
        return RawEval(
            ok,
            "$leftCount vs $rightCount",
            ConditionHighlightSet(rooms, slotHighlights = slots),
        )
    }

    private fun evalGiftRule(house: HouseState, spec: ConditionSpec.GiftRule): RawEval {
        val gifts = house.allGiftLocations()
        if (gifts.isEmpty()) {
            return RawEval(false, "无礼物", ConditionHighlightSet(RoomId.entries.toSet()))
        }
        val wallMap = mutableMapOf<RoomId, HighlightKind>()
        val slots = mutableListOf<SlotHighlight>()
        val targetRooms = spec.scope.resolve()
        var okCount = 0

        for ((room, gift) in gifts) {
            val satisfied = when (spec.requirement) {
                GiftRequirement.IN_SCOPE -> room in targetRooms
                GiftRequirement.NOT_IN_SCOPE -> room !in targetRooms
                GiftRequirement.MATCH_WALL_COLOR -> house[room].wallColor == gift.color
                GiftRequirement.ROOM_HAS_COMPANION -> house[room].slotEntries().any { (_, other) ->
                    other != null && other != gift && spec.companionFilter.matches(other)
                }
            }
            if (satisfied) okCount++
            val kind = if (satisfied) HighlightKind.POSITIVE else HighlightKind.CONFLICT
            slots += SlotHighlight(room, gift.type, kind, if (satisfied) "✓" else "!")
            if (spec.requirement == GiftRequirement.MATCH_WALL_COLOR || spec.requirement == GiftRequirement.IN_SCOPE || spec.requirement == GiftRequirement.NOT_IN_SCOPE) {
                wallMap[room] = kind
            }
        }
        val spotlight = when (spec.requirement) {
            GiftRequirement.IN_SCOPE, GiftRequirement.NOT_IN_SCOPE -> targetRooms + gifts.map { it.first }
            else -> gifts.map { it.first }.toSet()
        }
        val allOk = okCount == gifts.size
        return RawEval(
            allOk,
            "$okCount/${gifts.size}",
            ConditionHighlightSet(spotlight, wallMap, slots),
        )
    }

    private fun evalCarPacking(house: HouseState, spec: ConditionSpec.CarPackingRule): RawEval {
        val carList = when (spec.zone) {
            CarZoneScope.ANY_CAR -> house.allCarItems()
            CarZoneScope.CABIN -> house.carCabin
            CarZoneScope.ROOF -> house.carRoof
        }
        val inCarCount = carList.count { spec.filter.matches(it) }
        val slots = mutableListOf<SlotHighlight>()

        if (spec.allMatchingMustBeLoaded) {
            var remainingInHouse = 0
            for (r in RoomId.entries) {
                for ((slot, item) in house[r].slotEntries()) {
                    if (item != null && spec.filter.matches(item)) {
                        remainingInHouse++
                        slots += SlotHighlight(r, slot, HighlightKind.CONFLICT, "!")
                    }
                }
            }
            val ok = remainingInHouse == 0 && inCarCount > 0
            val badge = if (ok) "已装车 $inCarCount" else "屋内剩 $remainingInHouse"
            return RawEval(ok, badge, ConditionHighlightSet(RoomId.entries.toSet(), slotHighlights = slots))
        }

        val ok = spec.op.test(inCarCount, spec.target)
        // Highlight candidate items still in house if more need to be packed
        if (!ok && (spec.op == CompareOp.GTE || spec.op == CompareOp.GT || spec.op == CompareOp.EQ)) {
            for (r in RoomId.entries) {
                for ((slot, item) in house[r].slotEntries()) {
                    if (item != null && spec.filter.matches(item)) {
                        slots += SlotHighlight(r, slot, HighlightKind.ACTIONABLE_EMPTY)
                    }
                }
            }
        }
        val badge = if (spec.op == CompareOp.EQ && spec.target == 0) {
            if (ok) "合规" else "违规 $inCarCount"
        } else {
            "$inCarCount/${spec.target}"
        }
        return RawEval(ok, badge, ConditionHighlightSet(RoomId.entries.toSet(), slotHighlights = slots))
    }

    private fun evalChildRule(house: HouseState, spec: ConditionSpec.ChildRule): RawEval {
        val childRoom = house.childRoom
            ?: return RawEval(false, "未放置", ConditionHighlightSet(RoomId.entries.toSet()))
        val wallMap = mutableMapOf<RoomId, HighlightKind>()
        val slots = mutableListOf<SlotHighlight>()

        return when (spec.requirement) {
            ChildRequirement.IN_SCOPE -> {
                val targetRooms = spec.scope.resolve()
                val ok = childRoom in targetRooms
                wallMap[childRoom] = if (ok) HighlightKind.POSITIVE else HighlightKind.CONFLICT
                targetRooms.forEach { if (it !in wallMap) wallMap[it] = HighlightKind.ACTIONABLE_EMPTY }
                RawEval(ok, if (ok) "在${childRoom.zhLabel}" else "需换房", ConditionHighlightSet(targetRooms + childRoom, wallMap))
            }
            ChildRequirement.ROOM_WALL_COLOR -> {
                val ok = house[childRoom].wallColor in spec.colors
                wallMap[childRoom] = if (ok) HighlightKind.POSITIVE else HighlightKind.CONFLICT
                RawEval(ok, if (ok) "墙色合规" else "墙色不符", ConditionHighlightSet(setOf(childRoom), wallMap))
            }
            ChildRequirement.ROOM_FORBID_ITEM -> {
                var bad = 0
                for ((slot, item) in house[childRoom].slotEntries()) {
                    if (item != null && spec.filter.matches(item)) {
                        bad++
                        slots += SlotHighlight(childRoom, slot, HighlightKind.CONFLICT, "!")
                    }
                }
                val ok = bad == 0
                wallMap[childRoom] = if (ok) HighlightKind.POSITIVE else HighlightKind.CONFLICT
                RawEval(ok, if (ok) "安全" else "危险 $bad", ConditionHighlightSet(setOf(childRoom), wallMap, slots))
            }
            ChildRequirement.ROOM_REQUIRE_ITEM -> {
                var matched = 0
                for ((slot, item) in house[childRoom].slotEntries()) {
                    if (item != null && spec.filter.matches(item)) {
                        matched++
                        slots += SlotHighlight(childRoom, slot, HighlightKind.POSITIVE, "✓")
                    }
                }
                val ok = matched >= 1
                wallMap[childRoom] = if (ok) HighlightKind.POSITIVE else HighlightKind.CONFLICT
                if (!ok) {
                    val emptySlots = house[childRoom].slotEntries().filter { it.second == null }
                    for ((slot, _) in emptySlots) {
                        if (spec.filter.type == null || spec.filter.type == slot) {
                            slots += SlotHighlight(childRoom, slot, HighlightKind.ACTIONABLE_EMPTY, "+")
                        }
                    }
                }
                RawEval(ok, if (ok) "已有 $matched" else "缺少", ConditionHighlightSet(setOf(childRoom), wallMap, slots))
            }
        }
    }
}
