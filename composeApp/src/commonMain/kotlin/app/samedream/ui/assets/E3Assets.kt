package app.samedream.ui.assets

import app.samedream.core.model.*
import org.jetbrains.compose.resources.DrawableResource
import samedream.composeapp.generated.resources.*

object E3Assets {
    val backdrop: DrawableResource = Res.drawable.bg_backdrop
    val houseFrame: DrawableResource = Res.drawable.house_frame

    fun wallpaper(color: ItemColor): DrawableResource = when (color) {
        ItemColor.RED -> Res.drawable.wallpaper_red
        ItemColor.BLUE -> Res.drawable.wallpaper_blue
        ItemColor.YELLOW -> Res.drawable.wallpaper_yellow
        ItemColor.GREEN -> Res.drawable.wallpaper_green
    }

    fun roomBase(room: RoomId): DrawableResource = when (room) {
        RoomId.BEDROOM -> Res.drawable.room_bedroom_base
        RoomId.BATHROOM -> Res.drawable.room_bathroom_base
        RoomId.LIVING_ROOM -> Res.drawable.room_livingroom_base
        RoomId.KITCHEN -> Res.drawable.room_kitchen_base
    }

    fun furniture(item: DecorItem): DrawableResource = when (item.type) {
        ItemType.LAMP -> when (item.style) {
            ItemStyle.MODERN -> when (item.color) {
                ItemColor.RED -> Res.drawable.lamp_modern_red
                ItemColor.BLUE -> Res.drawable.lamp_modern_blue
                ItemColor.YELLOW -> Res.drawable.lamp_modern_yellow
                ItemColor.GREEN -> Res.drawable.lamp_modern_green
            }
            ItemStyle.ANTIQUE -> when (item.color) {
                ItemColor.RED -> Res.drawable.lamp_antique_red
                ItemColor.BLUE -> Res.drawable.lamp_antique_blue
                ItemColor.YELLOW -> Res.drawable.lamp_antique_yellow
                ItemColor.GREEN -> Res.drawable.lamp_antique_green
            }
            ItemStyle.RETRO -> when (item.color) {
                ItemColor.RED -> Res.drawable.lamp_retro_red
                ItemColor.BLUE -> Res.drawable.lamp_retro_blue
                ItemColor.YELLOW -> Res.drawable.lamp_retro_yellow
                ItemColor.GREEN -> Res.drawable.lamp_retro_green
            }
            ItemStyle.UNUSUAL -> when (item.color) {
                ItemColor.RED -> Res.drawable.lamp_unusual_red
                ItemColor.BLUE -> Res.drawable.lamp_unusual_blue
                ItemColor.YELLOW -> Res.drawable.lamp_unusual_yellow
                ItemColor.GREEN -> Res.drawable.lamp_unusual_green
            }
        }
        ItemType.WALL_HANGING -> when (item.style) {
            ItemStyle.MODERN -> when (item.color) {
                ItemColor.RED -> Res.drawable.hanging_modern_red
                ItemColor.BLUE -> Res.drawable.hanging_modern_blue
                ItemColor.YELLOW -> Res.drawable.hanging_modern_yellow
                ItemColor.GREEN -> Res.drawable.hanging_modern_green
            }
            ItemStyle.ANTIQUE -> when (item.color) {
                ItemColor.RED -> Res.drawable.hanging_antique_red
                ItemColor.BLUE -> Res.drawable.hanging_antique_blue
                ItemColor.YELLOW -> Res.drawable.hanging_antique_yellow
                ItemColor.GREEN -> Res.drawable.hanging_antique_green
            }
            ItemStyle.RETRO -> when (item.color) {
                ItemColor.RED -> Res.drawable.hanging_retro_red
                ItemColor.BLUE -> Res.drawable.hanging_retro_blue
                ItemColor.YELLOW -> Res.drawable.hanging_retro_yellow
                ItemColor.GREEN -> Res.drawable.hanging_retro_green
            }
            ItemStyle.UNUSUAL -> when (item.color) {
                ItemColor.RED -> Res.drawable.hanging_unusual_red
                ItemColor.BLUE -> Res.drawable.hanging_unusual_blue
                ItemColor.YELLOW -> Res.drawable.hanging_unusual_yellow
                ItemColor.GREEN -> Res.drawable.hanging_unusual_green
            }
        }
        ItemType.CURIO -> when (item.style) {
            ItemStyle.MODERN -> when (item.color) {
                ItemColor.RED -> Res.drawable.curio_modern_red
                ItemColor.BLUE -> Res.drawable.curio_modern_blue
                ItemColor.YELLOW -> Res.drawable.curio_modern_yellow
                ItemColor.GREEN -> Res.drawable.curio_modern_green
            }
            ItemStyle.ANTIQUE -> when (item.color) {
                ItemColor.RED -> Res.drawable.curio_antique_red
                ItemColor.BLUE -> Res.drawable.curio_antique_blue
                ItemColor.YELLOW -> Res.drawable.curio_antique_yellow
                ItemColor.GREEN -> Res.drawable.curio_antique_green
            }
            ItemStyle.RETRO -> when (item.color) {
                ItemColor.RED -> Res.drawable.curio_retro_red
                ItemColor.BLUE -> Res.drawable.curio_retro_blue
                ItemColor.YELLOW -> Res.drawable.curio_retro_yellow
                ItemColor.GREEN -> Res.drawable.curio_retro_green
            }
            ItemStyle.UNUSUAL -> when (item.color) {
                ItemColor.RED -> Res.drawable.curio_unusual_red
                ItemColor.BLUE -> Res.drawable.curio_unusual_blue
                ItemColor.YELLOW -> Res.drawable.curio_unusual_yellow
                ItemColor.GREEN -> Res.drawable.curio_unusual_green
            }
        }
    }

    fun reaction(type: ReactionType): DrawableResource = when (type) {
        ReactionType.LOVE -> Res.drawable.react_love
        ReactionType.FROWN -> Res.drawable.react_frown
        ReactionType.NEUTRAL -> Res.drawable.react_neutral
    }

    fun emote(emote: QuickEmote): DrawableResource = when (emote) {
        QuickEmote.THINKING -> Res.drawable.emote_thinking
        QuickEmote.CONFLICTED -> Res.drawable.emote_conflicted
        QuickEmote.PANIC -> Res.drawable.emote_panic
        QuickEmote.CELEBRATE -> Res.drawable.emote_celebrate
    }

    fun paintBucket(color: ItemColor): DrawableResource = when (color) {
        ItemColor.RED -> Res.drawable.paint_red
        ItemColor.BLUE -> Res.drawable.paint_blue
        ItemColor.YELLOW -> Res.drawable.paint_yellow
        ItemColor.GREEN -> Res.drawable.paint_green
    }

    val badgeFulfilled: DrawableResource = Res.drawable.badge_fulfilled
    val tokenHeart: DrawableResource = Res.drawable.token_heart_to_heart
    val iconPrivateNote: DrawableResource = Res.drawable.icon_private_note
    val iconDecorate: DrawableResource = Res.drawable.icon_decorate
    val iconScratchpad: DrawableResource = Res.drawable.icon_scratchpad
}
