package app.samedream.ui.board

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.samedream.core.condition.ConditionHighlightSet
import app.samedream.core.condition.HighlightKind
import app.samedream.core.model.*
import app.samedream.ui.assets.E3Assets
import app.samedream.ui.theme.ColorSymbolIcon
import app.samedream.ui.theme.E3Colors
import org.jetbrains.compose.resources.imageResource

private data class NormRect(val x: Float, val y: Float, val w: Float, val h: Float)
private data class NormSlot(val cx: Float, val cy: Float, val sizeFrac: Float)

// Exact normalized coordinates verified from assets/e3-pixel/README.md
private val ROOM_RECTS = mapOf(
    RoomId.BEDROOM to NormRect(0.1387f, 0.1895f, 0.3527f, 0.3459f),
    RoomId.BATHROOM to NormRect(0.5081f, 0.1895f, 0.3532f, 0.3459f),
    RoomId.LIVING_ROOM to NormRect(0.1387f, 0.5576f, 0.3527f, 0.3419f),
    RoomId.KITCHEN to NormRect(0.5081f, 0.5576f, 0.3532f, 0.3419f),
)

private val SLOT_ANCHORS = mapOf(
    RoomId.BEDROOM to mapOf(
        ItemType.LAMP to NormSlot(0.115f, 0.655f, 0.27f),
        ItemType.WALL_HANGING to NormSlot(0.390f, 0.260f, 0.34f),
        ItemType.CURIO to NormSlot(0.675f, 0.345f, 0.24f),
    ),
    RoomId.BATHROOM to mapOf(
        ItemType.LAMP to NormSlot(0.410f, 0.435f, 0.27f),
        ItemType.WALL_HANGING to NormSlot(0.215f, 0.260f, 0.30f),
        ItemType.CURIO to NormSlot(0.890f, 0.365f, 0.23f),
    ),
    RoomId.LIVING_ROOM to mapOf(
        ItemType.LAMP to NormSlot(0.175f, 0.725f, 0.31f),
        ItemType.WALL_HANGING to NormSlot(0.480f, 0.240f, 0.34f),
        ItemType.CURIO to NormSlot(0.785f, 0.255f, 0.23f),
    ),
    RoomId.KITCHEN to mapOf(
        ItemType.LAMP to NormSlot(0.515f, 0.465f, 0.26f),
        ItemType.WALL_HANGING to NormSlot(0.145f, 0.250f, 0.30f),
        ItemType.CURIO to NormSlot(0.890f, 0.380f, 0.23f),
    ),
)

/**
 * 5-Layer E3 Pixel House Board with crisp FilterQuality.None rendering,
 * live action preview ghosting, clickable rooms/slots, and Layer 5 Hover-to-Highlight spotlight!
 */
@Composable
fun HouseBoard(
    house: HouseState,
    previewAction: PlayerAction?,
    activeHighlight: ConditionHighlightSet?,
    selectedRoom: RoomId?,
    selectedSlot: Pair<RoomId, ItemType>?,
    interactive: Boolean,
    onRoomWallClick: (RoomId) -> Unit,
    onSlotClick: (RoomId, ItemType) -> Unit,
    draggingItem: DecorItem? = null,
    hoveredDropRoom: RoomId? = null,
    canDropInRoom: (RoomId) -> Boolean = { true },
    onRoomBoundsChanged: ((RoomId, Rect) -> Unit)? = null,
    onSlotBoundsChanged: ((RoomId, ItemType, Rect) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val displayedHouse = previewAction?.let { house.applyAction(it) } ?: house
    val hasSpotlight = activeHighlight != null && activeHighlight.spotlightRooms.isNotEmpty()

    BoxWithConstraints(
        modifier = modifier
            .aspectRatio(2336f / 1752f)
            .clip(RoundedCornerShape(16.dp)),
        contentAlignment = Alignment.TopStart,
    ) {
        val boardW = maxWidth
        val boardH = maxHeight

        // Layer 0: Cozy E3 pixel backdrop
        Image(
            bitmap = imageResource(E3Assets.backdrop),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            filterQuality = FilterQuality.None,
            modifier = Modifier.fillMaxSize(),
        )

        // Layers 1, 2, 3 per room: Wallpaper -> Transparent Room Base -> 3 Furniture Slots
        for (roomId in RoomId.entries) {
            val rect = ROOM_RECTS.getValue(roomId)
            val rx = boardW * rect.x
            val ry = boardH * rect.y
            val rw = boardW * rect.w
            val rh = boardH * rect.h
            val roomState = displayedHouse[roomId]
            val wallKind = activeHighlight?.wallHighlights?.get(roomId)
            val isDimmed = hasSpotlight && roomId !in activeHighlight!!.spotlightRooms
            val isRoomSelected = selectedRoom == roomId

            Box(
                modifier = Modifier
                    .offset(x = rx, y = ry)
                    .size(width = rw, height = rh)
                    .then(
                        if (onRoomBoundsChanged != null) {
                            Modifier.onGloballyPositioned { coords ->
                                onRoomBoundsChanged(roomId, coords.boundsInWindow())
                            }
                        } else Modifier
                    )
                    .clickable(enabled = interactive) { onRoomWallClick(roomId) },
            ) {
                // Layer 1: Wallpaper
                Image(
                    bitmap = imageResource(E3Assets.wallpaper(roomState.wallColor)),
                    contentDescription = "${roomId.zhLabel}墙纸",
                    contentScale = ContentScale.FillBounds,
                    filterQuality = FilterQuality.None,
                    modifier = Modifier.fillMaxSize(),
                )

                // Layer 2: Fixed transparent room furnishings
                Image(
                    bitmap = imageResource(E3Assets.roomBase(roomId)),
                    contentDescription = "${roomId.zhLabel}硬装",
                    contentScale = ContentScale.FillBounds,
                    filterQuality = FilterQuality.None,
                    modifier = Modifier.fillMaxSize(),
                )

                val isCompactBoard = boardW < 460.dp

                // Layer 3: 3 Interactive Furniture Slots
                val anchors = SLOT_ANCHORS.getValue(roomId)
                for (slot in ItemType.entries) {
                    val anchor = anchors.getValue(slot)
                    val item = roomState[slot]
                    val slotSize = rh * anchor.sizeFrac
                    val sx = rw * anchor.cx - slotSize / 2
                    val sy = rh * anchor.cy - slotSize / 2
                    val slotHl = activeHighlight?.slotHighlights?.firstOrNull { it.room == roomId && it.slot == slot }
                    val isSelectedSlot = selectedSlot == (roomId to slot)
                    val isPreviewSlot = when (previewAction) {
                        is PlayerAction.AddItem -> previewAction.room == roomId && previewAction.item.type == slot
                        is PlayerAction.SwapItem -> previewAction.room == roomId && previewAction.newItem.type == slot
                        is PlayerAction.RemoveItem -> previewAction.room == roomId && previewAction.slot == slot
                        else -> false
                    }

                    val isDragTargetSlot = draggingItem != null && draggingItem.type == slot
                    val canDropHere = isDragTargetSlot && canDropInRoom(roomId)
                    val isDragHovered = isDragTargetSlot && hoveredDropRoom == roomId

                    Box(
                        modifier = Modifier
                            .offset(x = sx, y = sy)
                            .size(slotSize)
                            .then(
                                if (onSlotBoundsChanged != null) {
                                    Modifier.onGloballyPositioned { coords ->
                                        onSlotBoundsChanged(roomId, slot, coords.boundsInWindow())
                                    }
                                } else Modifier
                            )
                            .clickable(enabled = interactive) { onSlotClick(roomId, slot) },
                        contentAlignment = Alignment.Center,
                    ) {
                        if (item != null) {
                            Image(
                                bitmap = imageResource(E3Assets.furniture(item)),
                                contentDescription = item.zhName(),
                                contentScale = ContentScale.Fit,
                                filterQuality = FilterQuality.None,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .alpha(if (isPreviewSlot) 0.85f else 1f),
                            )
                            // Gift ribbon badge at top-start if this furniture is an irremovable Gift
                            if (item.isGift) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopStart)
                                        .background(E3Colors.GoldAccent, RoundedCornerShape(5.dp))
                                        .border(1.2.dp, Color.White, RoundedCornerShape(5.dp))
                                        .padding(horizontal = if (isCompactBoard) 3.dp else 4.dp, vertical = 1.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = "礼",
                                        fontSize = if (isCompactBoard) 8.sp else 10.sp,
                                        fontWeight = FontWeight.Black,
                                        color = Color.White,
                                        maxLines = 1,
                                        softWrap = false,
                                    )
                                }
                            }
                            // Color-blind shape symbol badge on each placed furniture item
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .background(Color(0xE8FFFDF9), CircleShape)
                                    .border(1.dp, E3Colors.CardBorder, CircleShape)
                                    .padding(if (isCompactBoard) 1.5.dp else 2.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                ColorSymbolIcon(
                                    color = item.color,
                                    size = if (isCompactBoard) 8.5.dp else 11.5.dp,
                                    showOutline = false,
                                )
                            }
                        } else if (interactive || slotHl != null) {
                            // Subtle dashed empty slot affordance
                            val dashColor = when {
                                slotHl != null -> highlightColor(slotHl.kind)
                                isSelectedSlot -> E3Colors.CoralRed
                                else -> Color(0x99FFFDF9)
                            }
                            Canvas(modifier = Modifier.fillMaxSize().padding(3.dp)) {
                                drawRoundRect(
                                    color = Color(0x33FFFDF9),
                                    cornerRadius = CornerRadius(10f, 10f),
                                )
                                drawRoundRect(
                                    color = dashColor,
                                    cornerRadius = CornerRadius(10f, 10f),
                                    style = Stroke(
                                        width = if (slotHl != null || isSelectedSlot) 4f else 2f,
                                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f)),
                                    ),
                                )
                            }
                            Text(
                                text = slotHl?.badgeSymbol ?: "+",
                                fontSize = if (slotHl != null) 15.sp else 11.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = if (slotHl != null) highlightColor(slotHl.kind) else Color(0xCC5C4332),
                            )
                        }

                        // Slot Highlight Border (Layer 5a: Hover-to-Highlight on occupied/empty slot)
                        if (slotHl != null && item != null) {
                            val hlColor = highlightColor(slotHl.kind)
                            val isDashed = slotHl.kind == HighlightKind.CONFLICT
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                drawRoundRect(
                                    color = Color.White,
                                    cornerRadius = CornerRadius(12f, 12f),
                                    style = Stroke(width = 6f),
                                )
                                drawRoundRect(
                                    color = hlColor,
                                    cornerRadius = CornerRadius(12f, 12f),
                                    style = Stroke(
                                        width = 4f,
                                        pathEffect = if (isDashed) PathEffect.dashPathEffect(floatArrayOf(10f, 6f)) else null,
                                    ),
                                )
                            }
                            slotHl.badgeSymbol?.let { sym ->
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .size(18.dp)
                                        .background(hlColor, CircleShape)
                                        .border(1.5.dp, Color.White, CircleShape),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(sym, fontSize = 10.sp, fontWeight = FontWeight.Black, color = Color.White)
                                }
                            }
                        } else if (isSelectedSlot || isPreviewSlot) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .border(2.5.dp, E3Colors.GoldAccent, RoundedCornerShape(10.dp)),
                            )
                        }

                        // Layer 5d: Drag-and-drop target halo & live ghost snap preview
                        if (isDragTargetSlot && draggingItem != null) {
                            val haloColor = when {
                                isDragHovered && canDropHere -> E3Colors.PositiveGreen
                                isDragHovered && !canDropHere -> E3Colors.ConflictRed
                                canDropHere -> E3Colors.GoldAccent
                                else -> E3Colors.MutedBrown.copy(alpha = 0.4f)
                            }
                            if (isDragHovered && canDropHere) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(E3Colors.PositiveBg.copy(alpha = 0.72f), RoundedCornerShape(10.dp))
                                        .border(3.dp, E3Colors.PositiveGreen, RoundedCornerShape(10.dp)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Image(
                                        bitmap = imageResource(E3Assets.furniture(draggingItem)),
                                        contentDescription = draggingItem.zhName(),
                                        contentScale = ContentScale.Fit,
                                        filterQuality = FilterQuality.None,
                                        modifier = Modifier.fillMaxSize().padding(3.dp).alpha(0.9f),
                                    )
                                }
                            } else {
                                Canvas(modifier = Modifier.fillMaxSize()) {
                                    drawRoundRect(
                                        color = haloColor.copy(alpha = if (canDropHere) 0.22f else 0.12f),
                                        cornerRadius = CornerRadius(12f, 12f),
                                    )
                                    drawRoundRect(
                                        color = haloColor,
                                        cornerRadius = CornerRadius(12f, 12f),
                                        style = Stroke(
                                            width = if (isDragHovered) 5.5f else 3.5f,
                                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(9f, 6f)),
                                        ),
                                    )
                                }
                            }
                        }
                    }
                }

                // Room name pill in Top-Left corner with color-blind wall symbol (no color text description)
                Row(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(
                            start = if (isCompactBoard) 4.dp else 7.dp,
                            top = if (isCompactBoard) 3.dp else 5.dp,
                        )
                        .background(Color(0xEEFFFDF9), RoundedCornerShape(6.dp))
                        .border(1.dp, E3Colors.ButtonBorderStrong.copy(alpha = 0.65f), RoundedCornerShape(6.dp))
                        .padding(
                            horizontal = if (isCompactBoard) 4.dp else 7.dp,
                            vertical = if (isCompactBoard) 1.5.dp else 2.5.dp,
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(if (isCompactBoard) 3.dp else 4.dp),
                ) {
                    ColorSymbolIcon(
                        color = roomState.wallColor,
                        size = if (isCompactBoard) 9.5.dp else 12.5.dp,
                        showOutline = false,
                    )
                    Text(
                        text = roomId.zhLabel,
                        fontSize = if (isCompactBoard) 9.sp else 11.5.sp,
                        lineHeight = if (isCompactBoard) 11.sp else 14.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = E3Colors.InkBrown,
                        maxLines = 1,
                        softWrap = false,
                    )
                }

                // Child presence badge at Top-End of the room when little kid is in this room
                if (displayedHouse.childRoom == roomId) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(
                                end = if (isCompactBoard) 4.dp else 7.dp,
                                top = if (isCompactBoard) 3.dp else 5.dp,
                            )
                            .background(E3Colors.CoralRed, RoundedCornerShape(7.dp))
                            .border(1.5.dp, Color.White, RoundedCornerShape(7.dp))
                            .padding(
                                horizontal = if (isCompactBoard) 4.dp else 7.dp,
                                vertical = if (isCompactBoard) 1.5.dp else 2.5.dp,
                            ),
                    ) {
                        Text(
                            text = "萌娃",
                            fontSize = if (isCompactBoard) 8.5.sp else 11.sp,
                            lineHeight = if (isCompactBoard) 10.sp else 13.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }

                // Layer 5b: Wall-level highlight border or Room selection outline
                if (wallKind != null) {
                    val wc = highlightColor(wallKind)
                    Canvas(modifier = Modifier.fillMaxSize().padding(2.dp)) {
                        drawRoundRect(
                            color = Color.White,
                            topLeft = Offset(2f, 2f),
                            size = Size(size.width - 4f, size.height - 4f),
                            cornerRadius = CornerRadius(6f, 6f),
                            style = Stroke(width = 6f),
                        )
                        drawRoundRect(
                            color = wc,
                            topLeft = Offset(2f, 2f),
                            size = Size(size.width - 4f, size.height - 4f),
                            cornerRadius = CornerRadius(6f, 6f),
                            style = Stroke(
                                width = 4f,
                                pathEffect = if (wallKind == HighlightKind.CONFLICT) PathEffect.dashPathEffect(floatArrayOf(12f, 8f)) else null,
                            ),
                        )
                    }
                } else if (isRoomSelected) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .border(3.dp, E3Colors.GoldAccent),
                    )
                }

                // Layer 5c: Spotlight dim veil for non-scoped rooms when hovering a condition
                if (isDimmed) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(E3Colors.SpotlightDim),
                    )
                }
            }
        }

        // Layer 4: Wooden house frame overlay on top to frame all room seams
        Image(
            bitmap = imageResource(E3Assets.houseFrame),
            contentDescription = "房屋木框",
            contentScale = ContentScale.FillBounds,
            filterQuality = FilterQuality.None,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

private fun highlightColor(kind: HighlightKind): Color = when (kind) {
    HighlightKind.POSITIVE -> E3Colors.PositiveGreen
    HighlightKind.CONFLICT -> E3Colors.ConflictRed
    HighlightKind.ACTIONABLE_EMPTY -> E3Colors.GoldAccent
    HighlightKind.COMPARE_A -> E3Colors.SkyBlue
    HighlightKind.COMPARE_B -> E3Colors.ComparePurple
}

/**
 * Compact Moving Car bar shown below HouseBoard when the Car Packing special rule is active.
 * Displays Cabin and Roof luggage slots with pixel furniture sprites and color-blind symbols.
 */
@Composable
fun MovingCarBar(
    house: HouseState,
    specialRules: SpecialRulesConfig,
    selectedCarSlot: Pair<CarZone, Int>?,
    interactive: Boolean,
    compact: Boolean,
    onCarItemClick: (CarZone, Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (!specialRules.enableCar) return

    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(E3Colors.CardSurface, RoundedCornerShape(10.dp))
            .border(1.5.dp, E3Colors.SkyBlue, RoundedCornerShape(10.dp))
            .padding(horizontal = if (compact) 8.dp else 12.dp, vertical = if (compact) 5.dp else 7.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CarZoneStrip(
            zone = CarZone.CABIN,
            items = house.carCabin,
            capacity = specialRules.carCabinCapacity,
            selectedIndex = if (selectedCarSlot?.first == CarZone.CABIN) selectedCarSlot.second else null,
            interactive = interactive,
            compact = compact,
            onItemClick = { idx -> onCarItemClick(CarZone.CABIN, idx) },
            modifier = Modifier.weight(1f),
        )
        Box(
            modifier = Modifier
                .width(1.dp)
                .height(if (compact) 28.dp else 36.dp)
                .background(E3Colors.CardBorderSoft),
        )
        CarZoneStrip(
            zone = CarZone.ROOF,
            items = house.carRoof,
            capacity = specialRules.carRoofCapacity,
            selectedIndex = if (selectedCarSlot?.first == CarZone.ROOF) selectedCarSlot.second else null,
            interactive = interactive,
            compact = compact,
            onItemClick = { idx -> onCarItemClick(CarZone.ROOF, idx) },
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun CarZoneStrip(
    zone: CarZone,
    items: List<DecorItem>,
    capacity: Int,
    selectedIndex: Int?,
    interactive: Boolean,
    compact: Boolean,
    onItemClick: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Text(
            text = "${zone.zhLabel}(${items.size}/$capacity)",
            fontSize = if (compact) 10.sp else 11.5.sp,
            fontWeight = FontWeight.ExtraBold,
            color = E3Colors.InkBrown,
            maxLines = 1,
            softWrap = false,
        )
        for (i in 0 until capacity) {
            val item = items.getOrNull(i)
            val isSel = selectedIndex == i
            Box(
                modifier = Modifier
                    .size(if (compact) 28.dp else 36.dp)
                    .clip(RoundedCornerShape(7.dp))
                    .background(if (isSel) E3Colors.GoldBg else E3Colors.CreamBg)
                    .border(
                        width = if (isSel) 2.dp else 1.2.dp,
                        color = if (isSel) E3Colors.GoldAccent else if (item != null) E3Colors.ButtonBorderStrong else E3Colors.CardBorderSoft,
                        shape = RoundedCornerShape(7.dp),
                    )
                    .clickable(enabled = interactive && item != null) { onItemClick(i) },
                contentAlignment = Alignment.Center,
            ) {
                if (item != null) {
                    Image(
                        bitmap = imageResource(E3Assets.furniture(item)),
                        contentDescription = item.zhName(),
                        filterQuality = FilterQuality.None,
                        modifier = Modifier.fillMaxSize().padding(2.dp),
                    )
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .background(Color(0xEEFFFDF9), CircleShape)
                            .padding(1.dp),
                    ) {
                        ColorSymbolIcon(color = item.color, size = if (compact) 7.5.dp else 9.5.dp, showOutline = false)
                    }
                } else {
                    Text("空", fontSize = if (compact) 9.sp else 10.sp, color = E3Colors.MutedBrown)
                }
            }
        }
    }
}
