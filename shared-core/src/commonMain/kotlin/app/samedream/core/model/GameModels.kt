package app.samedream.core.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class Floor(val zhLabel: String) {
    UPSTAIRS("二楼"),
    DOWNSTAIRS("一楼"),
}

@Serializable
enum class RoomId(
    val zhLabel: String,
    val floor: Floor,
    val isLeftSide: Boolean,
) {
    BEDROOM("卧室", Floor.UPSTAIRS, true),
    BATHROOM("浴室", Floor.UPSTAIRS, false),
    LIVING_ROOM("客厅", Floor.DOWNSTAIRS, true),
    KITCHEN("厨房", Floor.DOWNSTAIRS, false);

    fun adjacentRooms(): Set<RoomId> = when (this) {
        BEDROOM -> setOf(BATHROOM, LIVING_ROOM)
        BATHROOM -> setOf(BEDROOM, KITCHEN)
        LIVING_ROOM -> setOf(BEDROOM, KITCHEN)
        KITCHEN -> setOf(BATHROOM, LIVING_ROOM)
    }

    fun nextClockwise(): RoomId = when (this) {
        BEDROOM -> BATHROOM
        BATHROOM -> KITCHEN
        KITCHEN -> LIVING_ROOM
        LIVING_ROOM -> BEDROOM
    }

    companion object {
        val ADJACENT_PAIRS: List<Pair<RoomId, RoomId>> = listOf(
            BEDROOM to BATHROOM,
            LIVING_ROOM to KITCHEN,
            BEDROOM to LIVING_ROOM,
            BATHROOM to KITCHEN,
        )
    }
}

@Serializable
enum class ItemType(val zhLabel: String) {
    LAMP("灯饰"),
    WALL_HANGING("壁画"),
    CURIO("摆件"),
}

@Serializable
enum class ItemStyle(val zhLabel: String, val motifHint: String) {
    MODERN("极简", "光面无纹几何"),
    ANTIQUE("古典", "皇冠金雕花"),
    RETRO("波普", "波浪条纹旋钮"),
    UNUSUAL("奇趣", "猫耳小星星"),
}

@Serializable
enum class ItemColor(val zhLabel: String, val hex: Long) {
    RED("红", 0xFFE86B62),
    BLUE("蓝", 0xFF5B92D6),
    YELLOW("黄", 0xFFF2C547),
    GREEN("绿", 0xFF5DB889),
}

@Serializable
enum class CarZone(val zhLabel: String) {
    CABIN("车内"),
    ROOF("车顶"),
}

@Serializable
data class DecorItem(
    val type: ItemType,
    val style: ItemStyle,
    val color: ItemColor,
    val isGift: Boolean = false,
) {
    fun zhName(): String = (if (isGift) "礼物·" else "") + "${style.zhLabel}·${color.zhLabel}${type.zhLabel}"

    fun sameAppearance(other: DecorItem?): Boolean =
        other != null && type == other.type && style == other.style && color == other.color
}

/**
 * Authentic non-orthogonal 12-item furniture catalog (3 types x 4 styles -> fixed Latin-square color):
 * - WALL_HANGING: MODERN=RED, ANTIQUE=GREEN, RETRO=BLUE, UNUSUAL=YELLOW
 * - CURIO:        MODERN=GREEN, ANTIQUE=BLUE, RETRO=YELLOW, UNUSUAL=RED
 * - LAMP:         MODERN=BLUE, ANTIQUE=YELLOW, RETRO=RED, UNUSUAL=GREEN
 */
object FurnitureCatalog {
    fun fixedColorFor(type: ItemType, style: ItemStyle): ItemColor = when (type) {
        ItemType.WALL_HANGING -> when (style) {
            ItemStyle.MODERN -> ItemColor.RED
            ItemStyle.ANTIQUE -> ItemColor.GREEN
            ItemStyle.RETRO -> ItemColor.BLUE
            ItemStyle.UNUSUAL -> ItemColor.YELLOW
        }
        ItemType.CURIO -> when (style) {
            ItemStyle.MODERN -> ItemColor.GREEN
            ItemStyle.ANTIQUE -> ItemColor.BLUE
            ItemStyle.RETRO -> ItemColor.YELLOW
            ItemStyle.UNUSUAL -> ItemColor.RED
        }
        ItemType.LAMP -> when (style) {
            ItemStyle.MODERN -> ItemColor.BLUE
            ItemStyle.ANTIQUE -> ItemColor.YELLOW
            ItemStyle.RETRO -> ItemColor.RED
            ItemStyle.UNUSUAL -> ItemColor.GREEN
        }
    }

    fun item(type: ItemType, style: ItemStyle, isGift: Boolean = false): DecorItem =
        DecorItem(type = type, style = style, color = fixedColorFor(type, style), isGift = isGift)

    fun itemsForSlot(slot: ItemType): List<DecorItem> =
        ItemStyle.entries.map { style -> item(slot, style) }

    val all12: List<DecorItem> =
        ItemType.entries.flatMap { t -> itemsForSlot(t) }

    fun isValid(item: DecorItem): Boolean =
        fixedColorFor(item.type, item.style) == item.color

    fun normalize(item: DecorItem): DecorItem =
        item.copy(color = fixedColorFor(item.type, item.style))
}

@Serializable
data class RoomState(
    val wallColor: ItemColor,
    val lamp: DecorItem? = null,
    val wallHanging: DecorItem? = null,
    val curio: DecorItem? = null,
) {
    operator fun get(slot: ItemType): DecorItem? = when (slot) {
        ItemType.LAMP -> lamp
        ItemType.WALL_HANGING -> wallHanging
        ItemType.CURIO -> curio
    }

    fun withSlot(slot: ItemType, item: DecorItem?): RoomState = when (slot) {
        ItemType.LAMP -> copy(lamp = item)
        ItemType.WALL_HANGING -> copy(wallHanging = item)
        ItemType.CURIO -> copy(curio = item)
    }

    fun allItems(): List<DecorItem> = listOfNotNull(lamp, wallHanging, curio)

    fun slotEntries(): List<Pair<ItemType, DecorItem?>> = listOf(
        ItemType.LAMP to lamp,
        ItemType.WALL_HANGING to wallHanging,
        ItemType.CURIO to curio,
    )
}

@Serializable
data class HouseState(
    val rooms: Map<RoomId, RoomState>,
    val carCabin: List<DecorItem> = emptyList(),
    val carRoof: List<DecorItem> = emptyList(),
    val childRoom: RoomId? = null,
) {
    operator fun get(roomId: RoomId): RoomState =
        rooms[roomId] ?: error("Missing room state for $roomId")

    fun updateRoom(roomId: RoomId, transform: (RoomState) -> RoomState): HouseState {
        val current = get(roomId)
        return copy(rooms = rooms + (roomId to transform(current)))
    }

    fun carItems(zone: CarZone): List<DecorItem> = when (zone) {
        CarZone.CABIN -> carCabin
        CarZone.ROOF -> carRoof
    }

    fun allCarItems(): List<DecorItem> = carCabin + carRoof

    fun allGiftLocations(): List<Pair<RoomId, DecorItem>> = buildList {
        for (room in RoomId.entries) {
            for ((_, item) in get(room).slotEntries()) {
                if (item != null && item.isGift) add(room to item)
            }
        }
    }

    fun applyAction(action: PlayerAction): HouseState = when (action) {
        is PlayerAction.AddItem -> updateRoom(action.room) { it.withSlot(action.item.type, action.item) }
        is PlayerAction.RemoveItem -> updateRoom(action.room) { it.withSlot(action.slot, null) }
        is PlayerAction.SwapItem -> updateRoom(action.room) { it.withSlot(action.newItem.type, action.newItem) }
        is PlayerAction.PaintWall -> updateRoom(action.room) { it.copy(wallColor = action.newColor) }
        is PlayerAction.MoveGift -> {
            val gift = get(action.fromRoom)[action.slot] ?: return this
            updateRoom(action.fromRoom) { it.withSlot(action.slot, null) }
                .updateRoom(action.toRoom) { it.withSlot(action.slot, gift) }
        }
        is PlayerAction.LoadToCar -> {
            val item = get(action.fromRoom)[action.slot] ?: return this
            val removed = updateRoom(action.fromRoom) { it.withSlot(action.slot, null) }
            when (action.zone) {
                CarZone.CABIN -> removed.copy(carCabin = removed.carCabin + item)
                CarZone.ROOF -> removed.copy(carRoof = removed.carRoof + item)
            }
        }
        is PlayerAction.UnloadFromCar -> {
            val list = carItems(action.zone)
            val item = list.getOrNull(action.index) ?: return this
            val remaining = list.filterIndexed { idx, _ -> idx != action.index }
            val updatedCar = when (action.zone) {
                CarZone.CABIN -> copy(carCabin = remaining)
                CarZone.ROOF -> copy(carRoof = remaining)
            }
            updatedCar.updateRoom(action.toRoom) { it.withSlot(item.type, item) }
        }
        is PlayerAction.MoveChild -> copy(childRoom = action.toRoom)
        PlayerAction.Pass -> this
    }

    companion object {
        fun defaultEmpty(): HouseState = HouseState(
            mapOf(
                RoomId.BEDROOM to RoomState(ItemColor.RED),
                RoomId.BATHROOM to RoomState(ItemColor.BLUE),
                RoomId.LIVING_ROOM to RoomState(ItemColor.YELLOW),
                RoomId.KITCHEN to RoomState(ItemColor.GREEN),
            )
        )
    }
}

@Serializable
enum class ActionKind {
    ADD,
    REMOVE,
    SWAP,
    PAINT,
    PASS,
    MOVE_GIFT,
    LOAD_TO_CAR,
    UNLOAD_FROM_CAR,
    MOVE_CHILD,
}

@Serializable
sealed interface PlayerAction {
    val kind: ActionKind

    @Serializable
    @SerialName("ADD")
    data class AddItem(val room: RoomId, val item: DecorItem) : PlayerAction {
        override val kind: ActionKind get() = ActionKind.ADD
    }

    @Serializable
    @SerialName("REMOVE")
    data class RemoveItem(val room: RoomId, val slot: ItemType) : PlayerAction {
        override val kind: ActionKind get() = ActionKind.REMOVE
    }

    @Serializable
    @SerialName("SWAP")
    data class SwapItem(val room: RoomId, val newItem: DecorItem) : PlayerAction {
        override val kind: ActionKind get() = ActionKind.SWAP
    }

    @Serializable
    @SerialName("PAINT")
    data class PaintWall(val room: RoomId, val newColor: ItemColor) : PlayerAction {
        override val kind: ActionKind get() = ActionKind.PAINT
    }

    @Serializable
    @SerialName("MOVE_GIFT")
    data class MoveGift(val fromRoom: RoomId, val slot: ItemType, val toRoom: RoomId) : PlayerAction {
        override val kind: ActionKind get() = ActionKind.MOVE_GIFT
    }

    @Serializable
    @SerialName("LOAD_TO_CAR")
    data class LoadToCar(val fromRoom: RoomId, val slot: ItemType, val zone: CarZone) : PlayerAction {
        override val kind: ActionKind get() = ActionKind.LOAD_TO_CAR
    }

    @Serializable
    @SerialName("UNLOAD_FROM_CAR")
    data class UnloadFromCar(val zone: CarZone, val index: Int, val toRoom: RoomId) : PlayerAction {
        override val kind: ActionKind get() = ActionKind.UNLOAD_FROM_CAR
    }

    @Serializable
    @SerialName("MOVE_CHILD")
    data class MoveChild(val toRoom: RoomId) : PlayerAction {
        override val kind: ActionKind get() = ActionKind.MOVE_CHILD
    }

    @Serializable
    @SerialName("PASS")
    data object Pass : PlayerAction {
        override val kind: ActionKind get() = ActionKind.PASS
    }

    fun describeZh(): String = when (this) {
        is AddItem -> "在${room.zhLabel}添置了【${item.zhName()}】"
        is RemoveItem -> "撤走了${room.zhLabel}的${slot.zhLabel}"
        is SwapItem -> "将${room.zhLabel}的${newItem.type.zhLabel}更换为【${newItem.zhName()}】"
        is PaintWall -> "将${room.zhLabel}刷成了【${newColor.zhLabel}色墙】"
        is MoveGift -> "将${fromRoom.zhLabel}的礼物${slot.zhLabel}挪到了${toRoom.zhLabel}"
        is LoadToCar -> "将${fromRoom.zhLabel}的${slot.zhLabel}装上了【${zone.zhLabel}】"
        is UnloadFromCar -> "从【${zone.zhLabel}】卸下一件家具摆回${toRoom.zhLabel}"
        is MoveChild -> "把小萌娃带到了【${toRoom.zhLabel}】"
        Pass -> "选择静观其变（已满愿）"
    }
}

@Serializable
enum class ReactionType(val zhLabel: String) {
    LOVE("心动"),
    FROWN("皱眉"),
    NEUTRAL("无感"),
}

@Serializable
enum class QuickEmote(val zhLabel: String) {
    THINKING("思考中"),
    CONFLICTED("好纠结"),
    PANIC("救命呀"),
    CELEBRATE("太棒啦"),
}

@Serializable
enum class GamePhase {
    LOBBY,
    PLAYING_ACTION,
    AWAITING_FEEDBACK,
    MILESTONE_SHARE,
    VICTORY,
    DEFEAT,
}

@Serializable
sealed interface MilestoneConfig {
    /** 2P Heart-to-Heart: fixed round numbers (e.g. 15, 20, 25) where players reveal 1 condition to partner. */
    @Serializable
    @SerialName("HEART_TO_HEART")
    data class HeartToHeart(
        val rounds: List<Int> = listOf(15, 20, 25),
    ) : MilestoneConfig

    /** 3-4P House Meeting: every N rounds (default 5), each player privately hands 1 Little Condition Note to 1 chosen roommate. */
    @Serializable
    @SerialName("HOUSE_MEETING")
    data class HouseMeeting(
        val intervalRounds: Int = 5,
        val heartTokens: Int = 5,
    ) : MilestoneConfig
}

/**
 * Optional scenario twists inspired by advanced cooperative house puzzles:
 * - Gifts: marked gift furniture cannot be removed or replaced, only moved between rooms.
 * - Car (Movin' Out): players pack house items into Car Cabin / Car Roof or unload them back.
 * - Child: a little kid lives in one room, can be moved, and optionally wanders clockwise every N rounds.
 */
@Serializable
data class SpecialRulesConfig(
    val enableGifts: Boolean = false,
    val enableCar: Boolean = false,
    val carCabinCapacity: Int = 2,
    val carRoofCapacity: Int = 2,
    val enableChild: Boolean = false,
    val childWanderInterval: Int = 0,
)

@Serializable
data class VictoryConfig(
    val maxRounds: Int = 30,
    val allowPassWhenFulfilled: Boolean = true,
    val milestone: MilestoneConfig = MilestoneConfig.HeartToHeart(),
    val allowedActions: Set<ActionKind> = ActionKind.entries.toSet(),
    val specialRules: SpecialRulesConfig = SpecialRulesConfig(),
)
