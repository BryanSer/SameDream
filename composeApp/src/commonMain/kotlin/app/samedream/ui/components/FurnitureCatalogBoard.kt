package app.samedream.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import app.samedream.core.model.*
import app.samedream.ui.assets.E3Assets
import app.samedream.ui.theme.ColorSymbolIcon
import app.samedream.ui.theme.E3ButtonStyles
import app.samedream.ui.theme.E3Colors
import org.jetbrains.compose.resources.imageResource
import kotlin.math.roundToInt

/**
 * 3x4 non-orthogonal furniture supply reference matrix matching the tabletop board:
 * Rows (exact order): WALL_HANGING (壁画), CURIO (摆件), LAMP (灯饰)
 * Cols (exact order): MODERN (极简), ANTIQUE (古典), RETRO (波普), UNUSUAL (奇趣)
 */
@Composable
fun FurnitureCatalogGrid(
    compact: Boolean = false,
    highlightSlot: ItemType? = null,
    modifier: Modifier = Modifier,
) {
    val rowOrder = listOf(ItemType.WALL_HANGING, ItemType.CURIO, ItemType.LAMP)
    val colOrder = listOf(ItemStyle.MODERN, ItemStyle.ANTIQUE, ItemStyle.RETRO, ItemStyle.UNUSUAL)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(E3Colors.CardSurface, RoundedCornerShape(12.dp))
            .border(1.5.dp, E3Colors.CardBorder, RoundedCornerShape(12.dp))
            .padding(if (compact) 8.dp else 12.dp),
        verticalArrangement = Arrangement.spacedBy(if (compact) 5.dp else 7.dp),
    ) {
        // Column headers: 4 Styles
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 6.dp),
        ) {
            Spacer(Modifier.width(if (compact) 34.dp else 44.dp))
            for (style in colOrder) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .background(E3Colors.CreamBg, RoundedCornerShape(6.dp))
                        .border(1.dp, E3Colors.CardBorderSoft, RoundedCornerShape(6.dp))
                        .padding(vertical = if (compact) 3.dp else 4.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = style.zhLabel,
                        fontSize = if (compact) 11.sp else 12.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = E3Colors.InkBrown,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }

        // 3 Rows: WALL_HANGING / CURIO / LAMP
        for (type in rowOrder) {
            val isRowHighlighted = highlightSlot == type
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        if (isRowHighlighted) E3Colors.GoldBg.copy(alpha = 0.6f) else Color.Transparent,
                        RoundedCornerShape(8.dp),
                    )
                    .padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 6.dp),
            ) {
                Text(
                    text = type.zhLabel,
                    fontSize = if (compact) 11.sp else 12.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = if (isRowHighlighted) E3Colors.CoralRed else E3Colors.InkBrown,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.width(if (compact) 34.dp else 44.dp),
                )
                for (style in colOrder) {
                    val item = FurnitureCatalog.item(type, style)
                    val colorTint = E3Colors.of(item.color)
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(9.dp))
                            .background(colorTint.copy(alpha = 0.14f))
                            .border(1.5.dp, colorTint.copy(alpha = 0.72f), RoundedCornerShape(9.dp))
                            .padding(vertical = if (compact) 4.dp else 6.dp, horizontal = 3.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Image(
                            bitmap = imageResource(E3Assets.furniture(item)),
                            contentDescription = item.zhName(),
                            filterQuality = FilterQuality.None,
                            modifier = Modifier.size(if (compact) 30.dp else 40.dp),
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            ColorSymbolIcon(
                                color = item.color,
                                size = if (compact) 10.dp else 12.dp,
                                showOutline = false,
                            )
                            Text(
                                text = item.color.zhLabel,
                                fontSize = if (compact) 10.sp else 11.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = E3Colors.InkBrown,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun FurnitureCatalogDialog(
    highlightSlot: ItemType? = null,
    onDismiss: () -> Unit,
) {
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .widthIn(min = 320.dp, max = 520.dp)
                .background(E3Colors.CreamBg, RoundedCornerShape(16.dp))
                .border(2.dp, E3Colors.CardBorder, RoundedCornerShape(16.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "家具图鉴 · 12 件固定配色",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = E3Colors.InkBrown,
                )
                Button(
                    onClick = onDismiss,
                    colors = E3ButtonStyles.primaryColors(E3Colors.CoralRed),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                    modifier = Modifier.height(32.dp),
                ) {
                    Text("关闭", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
            Text(
                text = "每类家具的 4 种风格各自对应唯一颜色（每行四色齐全，每种风格三色各异），是重要的共同推理线索。",
                fontSize = 12.sp,
                lineHeight = 17.sp,
                color = E3Colors.MutedBrown,
            )
            FurnitureCatalogGrid(compact = false, highlightSlot = highlightSlot)
        }
    }
}

/**
 * Wide-PC Tabletop Furniture Supply Tray inspired by the physical board-game piece board.
 * Renders all 12 non-orthogonal furniture pieces in an espresso-wood 3x4 layout.
 * During the player's turn, each piece can be dragged directly onto any room on the HouseBoard
 * (or clicked when a room/slot is selected) for tactile tabletop placement!
 */
@Composable
fun TabletopFurnitureSupplyPanel(
    isMyTurn: Boolean,
    allowAdd: Boolean,
    allowSwap: Boolean,
    draggingItem: DecorItem?,
    selectedRoom: RoomId?,
    onDragStart: (DecorItem, Offset) -> Unit,
    onDragMove: (Offset) -> Unit,
    onDragEnd: () -> Unit,
    onDragCancel: () -> Unit,
    onTokenClick: (DecorItem) -> Unit,
    canSendEmote: Boolean,
    onSendEmote: (QuickEmote) -> Unit,
    modifier: Modifier = Modifier,
) {
    val canDragAny = isMyTurn && (allowAdd || allowSwap)
    val rowOrder = listOf(ItemType.WALL_HANGING, ItemType.CURIO, ItemType.LAMP)
    val colOrder = listOf(ItemStyle.MODERN, ItemStyle.ANTIQUE, ItemStyle.RETRO, ItemStyle.UNUSUAL)

    Column(
        modifier = modifier
            .background(Color(0xFF332924), RoundedCornerShape(16.dp))
            .border(2.dp, Color(0xFF6B5446), RoundedCornerShape(16.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        // Tray title & drag instruction
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "桌游家具板",
                fontSize = 15.sp,
                fontWeight = FontWeight.ExtraBold,
                color = Color(0xFFFFF6EA),
            )
            Box(
                modifier = Modifier
                    .background(
                        if (canDragAny) E3Colors.GoldAccent else Color(0xFF4D4039),
                        RoundedCornerShape(999.dp),
                    )
                    .padding(horizontal = 8.dp, vertical = 2.dp),
            ) {
                Text(
                    text = when {
                        canDragAny -> "可拖拽放进房间"
                        isMyTurn -> "本关禁买/换"
                        else -> "仅供对照"
                    },
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = if (canDragAny) Color(0xFF2D211A) else Color(0xFFD5C4B4),
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }

        Text(
            text = when {
                canDragAny && selectedRoom != null -> "按住家具拖入房间，或点选直接放入「${selectedRoom.zhLabel}」"
                canDragAny -> "按住下方任意家具拖到房屋房间松手即可预览"
                else -> "12 件固定配色图鉴（每行四色齐全，每列三色各异）"
            },
            fontSize = 11.sp,
            lineHeight = 15.sp,
            color = Color(0xFFD9C7B7),
        )

        // Column headers (4 Styles)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Spacer(Modifier.width(34.dp))
            for (style in colOrder) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .background(Color(0xFF473A33), RoundedCornerShape(6.dp))
                        .padding(vertical = 3.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = style.zhLabel,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color(0xFFFCEEE0),
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }

        // 3x4 Draggable Tabletop Tokens
        for (type in rowOrder) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Text(
                    text = type.zhLabel,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = Color(0xFFF3DEC8),
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.width(34.dp),
                )
                for (style in colOrder) {
                    val item = FurnitureCatalog.item(type, style)
                    DraggableTabletopToken(
                        item = item,
                        canDrag = canDragAny,
                        isDraggingThis = draggingItem?.sameAppearance(item) == true,
                        onDragStart = onDragStart,
                        onDragMove = onDragMove,
                        onDragEnd = onDragEnd,
                        onDragCancel = onDragCancel,
                        onClick = { onTokenClick(item) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        // Subtle divider + quick emote bubbles tray so teammates can banter anytime
        if (canSendEmote) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(Color(0xFF54453D)),
            )
            Text(
                text = "互动气泡弹幕（点击广播给室友）",
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = Color(0xFFE7D3BE),
            )
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                val emotes = QuickEmote.entries
                for (rowIdx in 0..1) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        for (colIdx in 0..1) {
                            val e = emotes[rowIdx * 2 + colIdx]
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(9.dp))
                                    .background(Color(0xFF473A33))
                                    .border(1.dp, Color(0xFF7B6456), RoundedCornerShape(9.dp))
                                    .clickable { onSendEmote(e) }
                                    .padding(horizontal = 7.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center,
                            ) {
                                Image(
                                    bitmap = imageResource(E3Assets.emote(e)),
                                    contentDescription = e.zhLabel,
                                    filterQuality = FilterQuality.None,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(Modifier.width(5.dp))
                                Text(
                                    text = e.zhLabel,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFFFFF5E8),
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DraggableTabletopToken(
    item: DecorItem,
    canDrag: Boolean,
    isDraggingThis: Boolean,
    onDragStart: (DecorItem, Offset) -> Unit,
    onDragMove: (Offset) -> Unit,
    onDragEnd: () -> Unit,
    onDragCancel: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var tileOriginInWindow by remember { mutableStateOf(Offset.Zero) }
    val latestCanDrag by rememberUpdatedState(canDrag)
    val latestOnDragStart by rememberUpdatedState(onDragStart)
    val latestOnDragMove by rememberUpdatedState(onDragMove)
    val latestOnDragEnd by rememberUpdatedState(onDragEnd)
    val latestOnDragCancel by rememberUpdatedState(onDragCancel)

    val colorAccent = E3Colors.of(item.color)

    Column(
        modifier = modifier
            .onGloballyPositioned { coords ->
                tileOriginInWindow = coords.positionInWindow()
            }
            .alpha(if (isDraggingThis) 0.45f else 1f)
            .clip(RoundedCornerShape(10.dp))
            .background(colorAccent.copy(alpha = 0.24f))
            .border(
                width = if (canDrag) 1.8.dp else 1.2.dp,
                color = colorAccent.copy(alpha = if (canDrag) 0.95f else 0.65f),
                shape = RoundedCornerShape(10.dp),
            )
            .pointerInput(item) {
                var currentWindowPos = Offset.Zero
                detectDragGestures(
                    onDragStart = { localOffset ->
                        if (latestCanDrag) {
                            currentWindowPos = tileOriginInWindow + localOffset
                            latestOnDragStart(item, currentWindowPos)
                        }
                    },
                    onDrag = { change, dragAmount ->
                        if (latestCanDrag) {
                            change.consume()
                            currentWindowPos += dragAmount
                            latestOnDragMove(currentWindowPos)
                        }
                    },
                    onDragEnd = {
                        if (latestCanDrag) latestOnDragEnd()
                    },
                    onDragCancel = {
                        if (latestCanDrag) latestOnDragCancel()
                    },
                )
            }
            .clickable(enabled = canDrag, onClick = onClick)
            .padding(vertical = 5.dp, horizontal = 3.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .background(Color(0xEEFFFDF9), RoundedCornerShape(8.dp))
                .padding(2.dp),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                bitmap = imageResource(E3Assets.furniture(item)),
                contentDescription = item.zhName(),
                filterQuality = FilterQuality.None,
                modifier = Modifier.fillMaxSize(),
            )
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            ColorSymbolIcon(
                color = item.color,
                size = 9.5.dp,
                outlineColor = Color.White,
                showOutline = true,
            )
            Text(
                text = item.color.zhLabel,
                fontSize = 10.sp,
                fontWeight = FontWeight.ExtraBold,
                color = Color(0xFFFFF8EE),
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

/**
 * Elevated floating token ghost following the user's pointer while dragging a piece
 * from [TabletopFurnitureSupplyPanel] onto the [app.samedream.ui.board.HouseBoard].
 */
@Composable
fun DraggedFurnitureGhostOverlay(
    item: DecorItem,
    pointerInWindow: Offset,
    rootOriginInWindow: Offset,
    hoveredDropRoom: RoomId?,
    canDropHovered: Boolean,
) {
    val rel = pointerInWindow - rootOriginInWindow
    val badgeColor = when {
        hoveredDropRoom != null && canDropHovered -> E3Colors.PositiveGreen
        hoveredDropRoom != null && !canDropHovered -> E3Colors.ConflictRed
        else -> E3Colors.GoldAccent
    }

    Box(
        modifier = Modifier
            .offset {
                IntOffset(
                    x = (rel.x - 42f).roundToInt(),
                    y = (rel.y - 42f).roundToInt(),
                )
            },
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = Color(0xFAFFFDF8),
                shadowElevation = 12.dp,
                modifier = Modifier
                    .size(72.dp)
                    .border(2.5.dp, badgeColor, RoundedCornerShape(14.dp)),
            ) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(6.dp)) {
                    Image(
                        bitmap = imageResource(E3Assets.furniture(item)),
                        contentDescription = item.zhName(),
                        filterQuality = FilterQuality.None,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
            Box(
                modifier = Modifier
                    .background(badgeColor, RoundedCornerShape(999.dp))
                    .padding(horizontal = 8.dp, vertical = 2.dp),
            ) {
                Text(
                    text = when {
                        hoveredDropRoom != null && canDropHovered -> "松手放入 ${hoveredDropRoom.zhLabel}"
                        hoveredDropRoom != null -> "${hoveredDropRoom.zhLabel}不可放"
                        else -> item.zhName()
                    },
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = Color.White,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}
