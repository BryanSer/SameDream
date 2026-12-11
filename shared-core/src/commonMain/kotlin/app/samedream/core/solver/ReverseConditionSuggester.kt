package app.samedream.core.solver

import app.samedream.core.condition.*
import app.samedream.core.model.*

data class SuggestedCondition(
    val spec: ConditionSpec,
    val categoryZh: String,
    val formattedTextZh: String,
    val alreadyMetAtStart: Boolean,
)

/**
 * Reverse-design helper: given a creator's dream target house state and an initial house state,
 * extracts diverse, non-trivial T1..T10 ConditionSpecs that are guaranteed to hold on [targetHouse].
 */
object ReverseConditionSuggester {

    fun suggestFromTarget(
        targetHouse: HouseState,
        initialHouse: HouseState,
        existingSpecs: List<ConditionSpec> = emptyList(),
        idPrefix: String = "rev",
    ): List<SuggestedCondition> {
        val existingTexts = existingSpecs.map { ConditionFormatterZh.format(it) }.toSet()
        val candidates = mutableListOf<Pair<String, ConditionSpec>>()
        var seq = 1
        fun nextId() = "${idPrefix}_${seq++}"

        // T1: Single-room & floor wall color rules
        for (room in RoomId.entries) {
            val color = targetHouse[room].wallColor
            candidates += "墙面规则" to ConditionSpec.WallColorRule(
                id = nextId(),
                scope = RoomScope.SingleRoom(room),
                quantifier = WallQuantifier.ALL,
                colors = setOf(color),
            )
        }
        val presentWallColors = RoomId.entries.map { targetHouse[it].wallColor }.toSet()
        for (absent in ItemColor.entries - presentWallColors) {
            candidates += "墙面规则" to ConditionSpec.WallColorRule(
                id = nextId(),
                scope = RoomScope.House,
                quantifier = WallQuantifier.NONE,
                colors = setOf(absent),
            )
        }

        // T10: Adjacent rooms wall color diff
        candidates += "墙面规则" to ConditionSpec.AdjacentRoomsRule(
            id = nextId(),
            relation = AdjacentRelation.WALL_COLOR_DIFF,
        )

        // T7: Wall / Lamp uniqueness
        candidates += "多样性" to ConditionSpec.AttributeUniquenessRule(
            id = nextId(),
            scope = RoomScope.House,
            target = AttributeTarget.WALL_COLOR,
            mode = UniquenessMode.ALL_DISTINCT,
        )
        candidates += "多样性" to ConditionSpec.AttributeUniquenessRule(
            id = nextId(),
            scope = RoomScope.House,
            target = AttributeTarget.ITEM_STYLE,
            filter = ItemFilter(type = ItemType.LAMP),
            mode = UniquenessMode.ALL_DISTINCT,
        )

        // T2: Item counts by style / color / forbidden style or color
        val allItems: List<DecorItem> = RoomId.entries.flatMap { r ->
            ItemType.entries.mapNotNull { slot -> targetHouse[r][slot] }
        }
        for (style in ItemStyle.entries) {
            val count = allItems.count { it.style == style }
            if (count >= 2) {
                candidates += "数量要求" to ConditionSpec.ItemCountRule(
                    id = nextId(),
                    scope = RoomScope.House,
                    filter = ItemFilter(style = style),
                    op = CompareOp.GTE,
                    target = count,
                )
            } else if (count == 0) {
                candidates += "数量要求" to ConditionSpec.ItemCountRule(
                    id = nextId(),
                    scope = RoomScope.House,
                    filter = ItemFilter(style = style),
                    op = CompareOp.EQ,
                    target = 0,
                )
            }
        }
        for (color in ItemColor.entries) {
            val count = allItems.count { it.color == color }
            if (count >= 2) {
                candidates += "数量要求" to ConditionSpec.ItemCountRule(
                    id = nextId(),
                    scope = RoomScope.House,
                    filter = ItemFilter(color = color),
                    op = CompareOp.GTE,
                    target = count,
                )
            } else if (count == 0) {
                candidates += "数量要求" to ConditionSpec.ItemCountRule(
                    id = nextId(),
                    scope = RoomScope.House,
                    filter = ItemFilter(color = color),
                    op = CompareOp.EQ,
                    target = 0,
                )
            }
        }

        // T3: Per-room item count (e.g. every room has at least 1 lamp / at most 2 items)
        for (slot in ItemType.entries) {
            candidates += "每房要求" to ConditionSpec.PerRoomItemCountRule(
                id = nextId(),
                scope = RoomScope.House,
                filter = ItemFilter(type = slot),
                op = CompareOp.GTE,
                target = 1,
            )
            candidates += "每房要求" to ConditionSpec.PerRoomItemCountRule(
                id = nextId(),
                scope = RoomScope.Upstairs,
                filter = ItemFilter(type = slot),
                op = CompareOp.GTE,
                target = 1,
            )
        }
        val maxItemsInAnyRoom = RoomId.entries.maxOf { r -> ItemType.entries.count { targetHouse[r][it] != null } }
        if (maxItemsInAnyRoom in 1..2) {
            candidates += "每房要求" to ConditionSpec.PerRoomItemCountRule(
                id = nextId(),
                scope = RoomScope.House,
                filter = ItemFilter(),
                op = CompareOp.LTE,
                target = maxItemsInAnyRoom,
            )
        }

        // T4: Empty slot rule
        val emptyCount = RoomId.entries.sumOf { r -> ItemType.entries.count { targetHouse[r][it] == null } }
        if (emptyCount in 2..8) {
            candidates += "留空要求" to ConditionSpec.EmptySlotRule(
                id = nextId(),
                scope = RoomScope.House,
                slotType = null,
                op = CompareOp.GTE,
                target = emptyCount,
            )
        }

        // T5: Match or mismatch wall color
        for (slot in ItemType.entries) {
            if (allItems.any { it.type == slot }) {
                candidates += "配色搭配" to ConditionSpec.MatchWallColorRule(
                    id = nextId(),
                    scope = RoomScope.House,
                    filter = ItemFilter(type = slot),
                    mustMatch = true,
                )
                candidates += "配色搭配" to ConditionSpec.MatchWallColorRule(
                    id = nextId(),
                    scope = RoomScope.House,
                    filter = ItemFilter(type = slot),
                    mustMatch = false,
                )
            }
        }

        // T8: Full color / style coverage
        val allColors = allItems.map { it.color }.toSet()
        if (allColors.size == 4) {
            candidates += "全收集" to ConditionSpec.AttributeCoverageRule(
                id = nextId(),
                scope = RoomScope.House,
                target = AttributeTarget.ITEM_COLOR,
                requiredColors = ItemColor.entries.toSet(),
            )
        }
        val allStyles = allItems.map { it.style }.toSet()
        if (allStyles.size == 4) {
            candidates += "全收集" to ConditionSpec.AttributeCoverageRule(
                id = nextId(),
                scope = RoomScope.House,
                target = AttributeTarget.ITEM_STYLE,
                requiredStyles = ItemStyle.entries.toSet(),
            )
        }

        // T9: Upstairs vs Downstairs item count compare
        val upCount = RoomScope.Upstairs.resolve().sumOf { r -> ItemType.entries.count { targetHouse[r][it] != null } }
        val downCount = RoomScope.Downstairs.resolve().sumOf { r -> ItemType.entries.count { targetHouse[r][it] != null } }
        if (upCount > downCount) {
            candidates += "区域对比" to ConditionSpec.ScopeCountCompareRule(
                id = nextId(),
                leftScope = RoomScope.Upstairs,
                rightScope = RoomScope.Downstairs,
                op = CompareOp.GT,
            )
        } else if (downCount > upCount) {
            candidates += "区域对比" to ConditionSpec.ScopeCountCompareRule(
                id = nextId(),
                leftScope = RoomScope.Downstairs,
                rightScope = RoomScope.Upstairs,
                op = CompareOp.GT,
            )
        } else if (upCount > 0) {
            candidates += "区域对比" to ConditionSpec.ScopeCountCompareRule(
                id = nextId(),
                leftScope = RoomScope.Upstairs,
                rightScope = RoomScope.Downstairs,
                op = CompareOp.EQ,
            )
        }

        // T9: Left vs Right & Upstairs vs Downstairs item count compare
        val leftCount = RoomScope.LeftSide.resolve().sumOf { r -> ItemType.entries.count { targetHouse[r][it] != null } }
        val rightCount = RoomScope.RightSide.resolve().sumOf { r -> ItemType.entries.count { targetHouse[r][it] != null } }
        if (leftCount > rightCount) {
            candidates += "区域对比" to ConditionSpec.ScopeCountCompareRule(
                id = nextId(),
                leftScope = RoomScope.LeftSide,
                rightScope = RoomScope.RightSide,
                op = CompareOp.GT,
            )
        } else if (rightCount > leftCount) {
            candidates += "区域对比" to ConditionSpec.ScopeCountCompareRule(
                id = nextId(),
                leftScope = RoomScope.RightSide,
                rightScope = RoomScope.LeftSide,
                op = CompareOp.GT,
            )
        }

        // T11: Filter vs Filter comparison (e.g. dominant style > secondary style, lamp vs curio)
        val styleCounts = ItemStyle.entries.map { it to allItems.count { item -> item.style == it } }.sortedByDescending { it.second }
        if (styleCounts.first().second > styleCounts.last().second) {
            candidates += "物品对比" to ConditionSpec.FilterCountCompareRule(
                id = nextId(),
                scope = RoomScope.House,
                leftFilter = ItemFilter(style = styleCounts.first().first),
                rightFilter = ItemFilter(style = styleCounts.last().first),
                op = CompareOp.GT,
            )
        }

        // T12: Gift suggestions if target has gifts
        val gifts = targetHouse.allGiftLocations()
        if (gifts.isNotEmpty()) {
            val giftRoom = gifts.first().first
            candidates += "礼物心愿" to ConditionSpec.GiftRule(
                id = nextId(),
                requirement = GiftRequirement.IN_SCOPE,
                scope = if (giftRoom.floor == Floor.DOWNSTAIRS) RoomScope.Downstairs else RoomScope.Upstairs,
            )
            candidates += "礼物心愿" to ConditionSpec.GiftRule(
                id = nextId(),
                requirement = GiftRequirement.MATCH_WALL_COLOR,
            )
        }

        // T13: Car packing suggestions if target has car items
        if (targetHouse.allCarItems().isNotEmpty()) {
            candidates += "搬家车" to ConditionSpec.CarPackingRule(
                id = nextId(),
                zone = CarZoneScope.ANY_CAR,
                op = CompareOp.GTE,
                target = targetHouse.allCarItems().size,
            )
        }

        // T14: Child room suggestions if target has a child
        targetHouse.childRoom?.let { cr ->
            candidates += "孩童规则" to ConditionSpec.ChildRule(
                id = nextId(),
                requirement = ChildRequirement.ROOM_WALL_COLOR,
                colors = setOf(targetHouse[cr].wallColor),
            )
            candidates += "孩童规则" to ConditionSpec.ChildRule(
                id = nextId(),
                requirement = ChildRequirement.IN_SCOPE,
                scope = RoomScope.SingleRoom(cr),
            )
        }

        // Filter: MUST be satisfied on targetHouse, deduplicate by formatted text, prefer NOT yet met at initialHouse
        val seen = existingTexts.toMutableSet()
        return candidates
            .filter { (_, spec) -> ConditionEvaluator.isSatisfied(targetHouse, spec) }
            .mapNotNull { (cat, spec) ->
                val text = ConditionFormatterZh.format(spec)
                if (!seen.add(text)) return@mapNotNull null
                SuggestedCondition(
                    spec = spec,
                    categoryZh = cat,
                    formattedTextZh = text,
                    alreadyMetAtStart = ConditionEvaluator.isSatisfied(initialHouse, spec),
                )
            }
            .sortedWith(compareBy<SuggestedCondition> { it.alreadyMetAtStart }.thenBy { it.categoryZh })
            .take(18)
    }
}
