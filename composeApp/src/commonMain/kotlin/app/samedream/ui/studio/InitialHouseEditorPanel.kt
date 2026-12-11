package app.samedream.ui.studio

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.samedream.core.model.*
import app.samedream.ui.assets.E3Assets
import app.samedream.ui.components.FurnitureCatalogGrid
import app.samedream.ui.theme.ColorSymbolIcon
import app.samedream.ui.theme.E3ButtonStyles
import app.samedream.ui.theme.E3Colors
import org.jetbrains.compose.resources.imageResource

@Composable
fun InitialHouseEditorPanel(
    house: HouseState,
    specialRules: SpecialRulesConfig,
    editingTargetDraft: Boolean,
    selectedRoom: RoomId,
    selectedSlot: ItemType?,
    onSelectRoom: (RoomId) -> Unit,
    onSelectSlot: (ItemType?) -> Unit,
    onSetWallColor: (RoomId, ItemColor) -> Unit,
    onSetSlotItem: (RoomId, ItemType, DecorItem?) -> Unit,
    onToggleSlotGift: (RoomId, ItemType) -> Unit,
    onSetChildRoom: (RoomId?) -> Unit,
    onClearAllFurniture: () -> Unit,
    onRandomizeHouse: () -> Unit,
    onCopyInitialToTarget: () -> Unit,
) {
    val roomState = house[selectedRoom]

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // Context header
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(if (editingTargetDraft) E3Colors.GoldBg else E3Colors.CreamBg, RoundedCornerShape(10.dp))
                .border(1.dp, if (editingTargetDraft) E3Colors.GoldAccent else E3Colors.CardBorderSoft, RoundedCornerShape(10.dp))
                .padding(9.dp),
        ) {
            Text(
                text = if (editingTargetDraft) {
                    "当前正在编辑【理想通关终局】：摆出你期望玩家最终达成的房屋样子，然后切到「室友心愿」点击「反向出题推荐」即可一键生成条件！"
                } else {
                    "直接点击房屋画板的任意房间或家具槽位，或在下方选择房间来刷墙、摆设初始家具。"
                },
                fontSize = 11.5.sp,
                color = E3Colors.InkBrown,
                lineHeight = 16.sp,
            )
        }

        // Quick tools
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            OutlinedButton(
                onClick = onRandomizeHouse,
                colors = E3ButtonStyles.secondaryColors(),
                border = E3ButtonStyles.secondaryBorder(true),
                contentPadding = PaddingValues(horizontal = 11.dp, vertical = 5.dp),
                modifier = Modifier.height(34.dp),
            ) {
                Text("随机舒适装修", fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
            }
            OutlinedButton(
                onClick = onClearAllFurniture,
                colors = E3ButtonStyles.secondaryColors(),
                border = E3ButtonStyles.secondaryBorder(true),
                contentPadding = PaddingValues(horizontal = 11.dp, vertical = 5.dp),
                modifier = Modifier.height(34.dp),
            ) {
                Text("清空全部家具", fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
            }
            if (!editingTargetDraft) {
                OutlinedButton(
                    onClick = onCopyInitialToTarget,
                    colors = E3ButtonStyles.secondaryColors(),
                    border = E3ButtonStyles.secondaryBorder(true),
                    contentPadding = PaddingValues(horizontal = 11.dp, vertical = 5.dp),
                    modifier = Modifier.height(34.dp),
                ) {
                    Text("复制到理想终局", fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                }
            }
        }

        // Child room picker if child special rule is enabled
        if (specialRules.enableChild) {
            FormSectionLabel("小萌娃所在房间")
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (r in RoomId.entries) {
                    val active = house.childRoom == r
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (active) E3Colors.CoralRed else Color.White)
                            .border(1.5.dp, if (active) E3Colors.CoralRed else E3Colors.ButtonBorderStrong, RoundedCornerShape(8.dp))
                            .clickable { onSetChildRoom(r) }
                            .padding(vertical = 5.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = if (active) "萌娃·${r.zhLabel}" else r.zhLabel,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (active) Color.White else E3Colors.InkBrown,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }
        }

        // Room selector
        FormSectionLabel("选择房间")
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (r in RoomId.entries) {
                val active = selectedRoom == r
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (active) E3Colors.CoralRed else Color.White)
                        .border(1.2.dp, if (active) E3Colors.CoralRed else E3Colors.CardBorderSoft, RoundedCornerShape(8.dp))
                        .clickable { onSelectRoom(r) }
                        .padding(vertical = 6.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = r.zhLabel,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (active) Color.White else E3Colors.InkBrown,
                    )
                }
            }
        }

        // Wall color paint swatches
        FormSectionLabel("${selectedRoom.zhLabel}墙色（当前：${roomState.wallColor.zhLabel}色墙）")
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (c in ItemColor.entries) {
                val active = roomState.wallColor == c
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (active) E3Colors.of(c).copy(alpha = 0.2f) else Color.White)
                        .border(if (active) 2.dp else 1.dp, if (active) E3Colors.of(c) else E3Colors.CardBorderSoft, RoundedCornerShape(10.dp))
                        .clickable { onSetWallColor(selectedRoom, c) }
                        .padding(horizontal = 6.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    ColorSymbolIcon(color = c, size = 12.dp, showOutline = false)
                    Spacer(Modifier.width(3.dp))
                    Image(
                        bitmap = imageResource(E3Assets.paintBucket(c)),
                        contentDescription = c.zhLabel,
                        filterQuality = FilterQuality.None,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(3.dp))
                    Text(
                        text = c.zhLabel,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = E3Colors.InkBrown,
                    )
                }
            }
        }

        // Slot selector (Lamp / Wall Hanging / Curio)
        FormSectionLabel("${selectedRoom.zhLabel}家具槽位")
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (slot in ItemType.entries) {
                val active = selectedSlot == slot
                val existing = roomState[slot]
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (active) E3Colors.SkyBlue.copy(alpha = 0.14f) else Color.White)
                        .border(if (active) 2.dp else 1.dp, if (active) E3Colors.SkyBlue else E3Colors.CardBorderSoft, RoundedCornerShape(10.dp))
                        .clickable { onSelectSlot(if (active) null else slot) }
                        .padding(6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    if (existing != null) {
                        Image(
                            bitmap = imageResource(E3Assets.furniture(existing)),
                            contentDescription = existing.zhName(),
                            filterQuality = FilterQuality.None,
                            modifier = Modifier.size(34.dp),
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .background(E3Colors.CreamBg, RoundedCornerShape(6.dp))
                                .border(1.dp, E3Colors.CardBorderSoft, RoundedCornerShape(6.dp)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text("空", fontSize = 11.sp, color = E3Colors.MutedBrown)
                        }
                    }
                    Text(slot.zhLabel, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = E3Colors.InkBrown)
                    Text(
                        text = existing?.let { "${it.style.zhLabel}·${it.color.zhLabel}" } ?: "点击摆设",
                        fontSize = 9.5.sp,
                        color = E3Colors.MutedBrown,
                        maxLines = 1,
                    )
                }
            }
        }

        // 4-item Non-Orthogonal Catalog Picker for the selected slot
        val activeSlot = selectedSlot ?: ItemType.LAMP
        val currentInSlot = roomState[activeSlot]
        var showFullCatalog by remember { mutableStateOf(false) }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color.White, RoundedCornerShape(12.dp))
                .border(1.2.dp, E3Colors.CardBorderSoft, RoundedCornerShape(12.dp))
                .padding(9.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "选择${selectedRoom.zhLabel}的【${activeSlot.zhLabel}】（4 种固定配色）",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = E3Colors.InkBrown,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = if (showFullCatalog) "收起图鉴" else "12件图鉴",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = E3Colors.InkBrown,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(E3Colors.GoldBg)
                            .border(1.dp, E3Colors.GoldAccent, RoundedCornerShape(6.dp))
                            .clickable { showFullCatalog = !showFullCatalog }
                            .padding(horizontal = 7.dp, vertical = 3.dp),
                    )
                    if (currentInSlot != null) {
                        if (specialRules.enableGifts) {
                            Text(
                                text = if (currentInSlot.isGift) "★ 已设礼物" else "设为礼物",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = if (currentInSlot.isGift) Color.White else E3Colors.InkBrown,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(if (currentInSlot.isGift) E3Colors.GoldAccent else E3Colors.GoldBg)
                                    .border(1.dp, E3Colors.GoldAccent, RoundedCornerShape(6.dp))
                                    .clickable { onToggleSlotGift(selectedRoom, activeSlot) }
                                    .padding(horizontal = 7.dp, vertical = 3.dp),
                            )
                        }
                        Text(
                            text = "清空此槽位",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = E3Colors.ConflictRed,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(E3Colors.ConflictBg)
                                .clickable { onSetSlotItem(selectedRoom, activeSlot, null) }
                                .padding(horizontal = 7.dp, vertical = 3.dp),
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                for (candidate in FurnitureCatalog.itemsForSlot(activeSlot)) {
                    val isCurrent = currentInSlot?.sameAppearance(candidate) == true
                    val colorTint = E3Colors.of(candidate.color)
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (isCurrent) E3Colors.PositiveBg else colorTint.copy(alpha = 0.12f))
                            .border(
                                width = if (isCurrent) 2.2.dp else 1.5.dp,
                                color = if (isCurrent) E3Colors.PositiveGreen else colorTint.copy(alpha = 0.72f),
                                shape = RoundedCornerShape(10.dp),
                            )
                            .clickable { onSetSlotItem(selectedRoom, activeSlot, candidate) }
                            .padding(vertical = 6.dp, horizontal = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Image(
                            bitmap = imageResource(E3Assets.furniture(candidate)),
                            contentDescription = candidate.zhName(),
                            filterQuality = FilterQuality.None,
                            modifier = Modifier.size(38.dp),
                        )
                        Text(
                            text = candidate.style.zhLabel,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = E3Colors.InkBrown,
                            maxLines = 1,
                            softWrap = false,
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            ColorSymbolIcon(color = candidate.color, size = 10.dp, showOutline = false)
                            Text(
                                text = candidate.color.zhLabel,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = E3Colors.MutedBrown,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                }
            }

            if (showFullCatalog) {
                FurnitureCatalogGrid(compact = true, highlightSlot = activeSlot)
            }
        }

        // Live inventory summary
        HouseInventorySummary(house)
    }
}

@Composable
private fun HouseInventorySummary(house: HouseState) {
    val allItems = RoomId.entries.flatMap { r -> ItemType.entries.mapNotNull { house[r][it] } }
    val emptySlots = 12 - allItems.size
    val styleStats = ItemStyle.entries.joinToString(" · ") { st -> "${st.zhLabel}${allItems.count { it.style == st }}" }
    val colorStats = ItemColor.entries.joinToString(" · ") { c -> "${c.zhLabel}${allItems.count { it.color == c }}" }
    val wallStats = ItemColor.entries.joinToString(" · ") { c -> "${c.zhLabel}${RoomId.entries.count { house[it].wallColor == c }}" }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(E3Colors.CreamBg, RoundedCornerShape(10.dp))
            .border(1.dp, E3Colors.CardBorderSoft, RoundedCornerShape(10.dp))
            .padding(9.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Text("全屋实时统计（家具 ${allItems.size} 件 / 空槽位 $emptySlots 个）", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = E3Colors.InkBrown)
        Text("墙色分布：$wallStats", fontSize = 10.5.sp, color = E3Colors.MutedBrown)
        Text("家具风格：$styleStats", fontSize = 10.5.sp, color = E3Colors.MutedBrown)
        Text("家具颜色：$colorStats", fontSize = 10.5.sp, color = E3Colors.MutedBrown)
    }
}
