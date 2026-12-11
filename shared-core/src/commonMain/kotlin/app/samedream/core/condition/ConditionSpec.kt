package app.samedream.core.condition

import app.samedream.core.model.ItemColor
import app.samedream.core.model.ItemStyle
import app.samedream.core.model.ItemType
import app.samedream.core.model.RoomId
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
sealed interface RoomScope {
    fun resolve(): Set<RoomId>
    fun zhLabel(): String

    @Serializable
    @SerialName("HOUSE")
    data object House : RoomScope {
        override fun resolve() = RoomId.entries.toSet()
        override fun zhLabel() = "全屋"
    }

    @Serializable
    @SerialName("UPSTAIRS")
    data object Upstairs : RoomScope {
        override fun resolve() = setOf(RoomId.BEDROOM, RoomId.BATHROOM)
        override fun zhLabel() = "二楼"
    }

    @Serializable
    @SerialName("DOWNSTAIRS")
    data object Downstairs : RoomScope {
        override fun resolve() = setOf(RoomId.LIVING_ROOM, RoomId.KITCHEN)
        override fun zhLabel() = "一楼"
    }

    @Serializable
    @SerialName("LEFT_SIDE")
    data object LeftSide : RoomScope {
        override fun resolve() = setOf(RoomId.BEDROOM, RoomId.LIVING_ROOM)
        override fun zhLabel() = "左侧两间"
    }

    @Serializable
    @SerialName("RIGHT_SIDE")
    data object RightSide : RoomScope {
        override fun resolve() = setOf(RoomId.BATHROOM, RoomId.KITCHEN)
        override fun zhLabel() = "右侧两间"
    }

    @Serializable
    @SerialName("SINGLE_ROOM")
    data class SingleRoom(val room: RoomId) : RoomScope {
        override fun resolve() = setOf(room)
        override fun zhLabel() = room.zhLabel
    }

    @Serializable
    @SerialName("ROOM_SET")
    data class RoomSet(val rooms: Set<RoomId>) : RoomScope {
        override fun resolve() = rooms
        override fun zhLabel() = rooms.joinToString("和") { it.zhLabel }
    }
}

@Serializable
data class ItemFilter(
    val type: ItemType? = null,
    val style: ItemStyle? = null,
    val color: ItemColor? = null,
) {
    fun matches(item: app.samedream.core.model.DecorItem): Boolean {
        if (type != null && item.type != type) return false
        if (style != null && item.style != style) return false
        if (color != null && item.color != color) return false
        return true
    }

    fun zhDescription(): String {
        val parts = buildList {
            if (style != null) add("【${style.zhLabel}】")
            if (color != null) add("${color.zhLabel}色")
        }
        val noun = type?.zhLabel ?: "物品"
        return if (parts.isEmpty()) noun else "${parts.joinToString("")}$noun"
    }
}

@Serializable
enum class CompareOp(val zhLabel: String) {
    EQ("恰好"),
    GTE("至少"),
    LTE("至多"),
    GT("多于"),
    LT("少于"),
    NEQ("不等于");

    fun test(actual: Int, target: Int): Boolean = when (this) {
        EQ -> actual == target
        GTE -> actual >= target
        LTE -> actual <= target
        GT -> actual > target
        LT -> actual < target
        NEQ -> actual != target
    }
}

@Serializable
enum class WallQuantifier {
    ALL, AT_LEAST, NONE
}

@Serializable
enum class CoexistenceMode {
    FORBID_TOGETHER, REQUIRE_B_IF_A
}

@Serializable
enum class AttributeTarget(val zhLabel: String) {
    WALL_COLOR("墙色"),
    ITEM_COLOR("物品颜色"),
    ITEM_STYLE("物品风格"),
}

@Serializable
enum class UniquenessMode {
    ALL_DISTINCT, ALL_SAME
}

@Serializable
enum class AdjacentRelation {
    WALL_COLOR_DIFF, WALL_COLOR_SAME, ITEM_COUNT_DIFF
}

@Serializable
enum class GiftRequirement(val zhLabel: String) {
    IN_SCOPE("必须在指定区域内"),
    NOT_IN_SCOPE("不能摆在指定区域"),
    MATCH_WALL_COLOR("必须与所在房墙色一致"),
    ROOM_HAS_COMPANION("所在房必须有搭配物品"),
}

@Serializable
enum class CarZoneScope(val zhLabel: String) {
    ANY_CAR("搬家车上（车内+车顶）"),
    CABIN("车内空间"),
    ROOF("车顶行李架"),
}

@Serializable
enum class ChildRequirement(val zhLabel: String) {
    IN_SCOPE("必须在指定区域内"),
    ROOM_WALL_COLOR("所在房墙色要求"),
    ROOM_FORBID_ITEM("所在房不能有指定物品"),
    ROOM_REQUIRE_ITEM("所在房必须有指定物品"),
}

/**
 * 10 flat, form-configurable condition templates covering all Decorum/Same Dream puzzle mechanics.
 */
@Serializable
sealed interface ConditionSpec {
    val id: String

    /** T1: Wall color rule across a scope. */
    @Serializable
    @SerialName("WALL_COLOR_RULE")
    data class WallColorRule(
        override val id: String,
        val scope: RoomScope,
        val quantifier: WallQuantifier,
        val colors: Set<ItemColor>,
        val minCount: Int = 1,
    ) : ConditionSpec

    /** T2: Aggregate item count across a scope. */
    @Serializable
    @SerialName("ITEM_COUNT")
    data class ItemCountRule(
        override val id: String,
        val scope: RoomScope,
        val filter: ItemFilter = ItemFilter(),
        val op: CompareOp,
        val target: Int,
    ) : ConditionSpec

    /** T3: Per-room item count requirement for every room in scope. */
    @Serializable
    @SerialName("PER_ROOM_ITEM_COUNT")
    data class PerRoomItemCountRule(
        override val id: String,
        val scope: RoomScope,
        val filter: ItemFilter = ItemFilter(),
        val op: CompareOp,
        val target: Int,
    ) : ConditionSpec

    /** T4: Empty slot rule (specific slot or total empty slots). */
    @Serializable
    @SerialName("EMPTY_SLOT_RULE")
    data class EmptySlotRule(
        override val id: String,
        val scope: RoomScope,
        val slotType: ItemType? = null,
        val op: CompareOp = CompareOp.GTE,
        val target: Int = 1,
    ) : ConditionSpec

    /** T5: Items matching filter must (or must not) match their room's wall color. */
    @Serializable
    @SerialName("MATCH_WALL_COLOR")
    data class MatchWallColorRule(
        override val id: String,
        val scope: RoomScope = RoomScope.House,
        val filter: ItemFilter = ItemFilter(),
        val mustMatch: Boolean = true,
    ) : ConditionSpec

    /** T6: Room coexistence/implication: if room matches wallA/itemA, forbid or require itemB. */
    @Serializable
    @SerialName("ROOM_COEXISTENCE")
    data class RoomCoexistenceRule(
        override val id: String,
        val scope: RoomScope = RoomScope.House,
        val triggerWallColor: ItemColor? = null,
        val triggerItem: ItemFilter? = null,
        val subjectItem: ItemFilter,
        val mode: CoexistenceMode,
    ) : ConditionSpec

    /** T7: Uniqueness or sameness of wall color / item color / item style across scope. */
    @Serializable
    @SerialName("ATTRIBUTE_UNIQUENESS")
    data class AttributeUniquenessRule(
        override val id: String,
        val scope: RoomScope = RoomScope.House,
        val target: AttributeTarget,
        val filter: ItemFilter = ItemFilter(),
        val mode: UniquenessMode = UniquenessMode.ALL_DISTINCT,
    ) : ConditionSpec

    /** T8: Coverage — scope must contain at least 1 of every listed color or style. */
    @Serializable
    @SerialName("ATTRIBUTE_COVERAGE")
    data class AttributeCoverageRule(
        override val id: String,
        val scope: RoomScope = RoomScope.House,
        val target: AttributeTarget,
        val requiredColors: Set<ItemColor> = emptySet(),
        val requiredStyles: Set<ItemStyle> = emptySet(),
        val filter: ItemFilter = ItemFilter(),
    ) : ConditionSpec

    /** T9: Compare item count between two scopes (e.g. LeftSide > RightSide, optionally with distinct rightFilter). */
    @Serializable
    @SerialName("SCOPE_COUNT_COMPARE")
    data class ScopeCountCompareRule(
        override val id: String,
        val leftScope: RoomScope,
        val rightScope: RoomScope,
        val filter: ItemFilter = ItemFilter(),
        val op: CompareOp = CompareOp.GTE,
        val rightFilter: ItemFilter? = null,
    ) : ConditionSpec

    /** T10: Adjacent room pair constraint (4 orthogonal edges in 2x2 house). */
    @Serializable
    @SerialName("ADJACENT_ROOMS_RULE")
    data class AdjacentRoomsRule(
        override val id: String,
        val relation: AdjacentRelation = AdjacentRelation.WALL_COLOR_DIFF,
    ) : ConditionSpec

    /** T11: Compare count of one item filter vs another item filter in the same scope (e.g. Unusual > Modern). */
    @Serializable
    @SerialName("FILTER_COUNT_COMPARE")
    data class FilterCountCompareRule(
        override val id: String,
        val scope: RoomScope = RoomScope.House,
        val leftFilter: ItemFilter,
        val rightFilter: ItemFilter,
        val op: CompareOp = CompareOp.GT,
    ) : ConditionSpec

    /** T12: Gift special rule (all gift items must satisfy placement / wall match / companion requirement). */
    @Serializable
    @SerialName("GIFT_RULE")
    data class GiftRule(
        override val id: String,
        val requirement: GiftRequirement = GiftRequirement.IN_SCOPE,
        val scope: RoomScope = RoomScope.Downstairs,
        val companionFilter: ItemFilter = ItemFilter(),
    ) : ConditionSpec

    /** T13: Moving car packing rule (cabin/roof/total count or all matching items packed into car). */
    @Serializable
    @SerialName("CAR_PACKING_RULE")
    data class CarPackingRule(
        override val id: String,
        val zone: CarZoneScope = CarZoneScope.ANY_CAR,
        val filter: ItemFilter = ItemFilter(),
        val op: CompareOp = CompareOp.GTE,
        val target: Int = 2,
        val allMatchingMustBeLoaded: Boolean = false,
    ) : ConditionSpec

    /** T14: Child room care rule (child's location, room wall color, safe items / required items). */
    @Serializable
    @SerialName("CHILD_RULE")
    data class ChildRule(
        override val id: String,
        val requirement: ChildRequirement = ChildRequirement.ROOM_WALL_COLOR,
        val scope: RoomScope = RoomScope.Upstairs,
        val colors: Set<ItemColor> = setOf(ItemColor.YELLOW, ItemColor.GREEN),
        val filter: ItemFilter = ItemFilter(),
    ) : ConditionSpec
}
