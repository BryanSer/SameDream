package app.samedream.ui.studio

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.samedream.core.condition.*
import app.samedream.core.model.*
import app.samedream.ui.theme.ColorSymbolIcon
import app.samedream.ui.theme.E3ButtonStyles
import app.samedream.ui.theme.E3Colors

enum class ConditionCategory(val zhLabel: String) {
    WALL("墙面与格局"),
    COUNT("数量与对比"),
    PAIRING("搭配与冲突"),
    COLLECTION("收集与统一"),
    SPECIAL("礼物/车/孩童"),
}

enum class ConditionTemplateKind(
    val category: ConditionCategory,
    val zhTitle: String,
    val exampleZh: String,
) {
    T1_WALL_COLOR(ConditionCategory.WALL, "房间墙色要求", "例：客厅必须蓝墙 / 全屋不能有红墙"),
    T10_ADJACENT(ConditionCategory.WALL, "相邻房间关系", "例：相邻房间不能同色墙 / 物品数不同"),
    T2_ITEM_COUNT(ConditionCategory.COUNT, "区域物品总数", "例：全屋至少 2 件奇趣物品 / 不能有红色"),
    T3_PER_ROOM(ConditionCategory.COUNT, "每间房各自要求", "例：二楼每间房至少 1 盏灯 / 至多 2 件"),
    T4_EMPTY_SLOT(ConditionCategory.COUNT, "留空槽位要求", "例：厨房摆件位留空 / 全屋至少留 3 空位"),
    T9_SCOPE_COMPARE(ConditionCategory.COUNT, "两区域数量对比", "例：左半边物品数多于右半边 / 二楼摆件 ≥ 一楼"),
    T11_FILTER_COMPARE(ConditionCategory.COUNT, "两种物品数量对比", "例：全屋奇趣物品多于极简物品 / 红物品多于蓝物品"),
    T5_MATCH_WALL(ConditionCategory.PAIRING, "物品与墙色呼应", "例：所有壁画颜色必须与所在房间墙色一致"),
    T6_COEXISTENCE(ConditionCategory.PAIRING, "同房搭配或互斥", "例：蓝墙房间不能放红物品 / 有 A 必有 B"),
    T7_UNIQUENESS(ConditionCategory.COLLECTION, "全部不同 / 完全一致", "例：全屋 4 间墙色各不相同 / 灯风格互异"),
    T8_COVERAGE(ConditionCategory.COLLECTION, "集齐颜色或风格", "例：全屋集齐全部 4 种颜色 / 含古典和奇趣"),
    T12_GIFT(ConditionCategory.SPECIAL, "礼物家具心愿", "例：礼物必须摆在一楼 / 礼物与墙同色 / 房内配灯"),
    T13_CAR(ConditionCategory.SPECIAL, "搬家车打包心愿", "例：车内至少 2 件古典 / 车顶不能放灯 / 全装上车"),
    T14_CHILD(ConditionCategory.SPECIAL, "孩童房间心愿", "例：萌娃所在房必须暖色墙 / 不能有古典易碎品");

    fun createDefault(id: String): ConditionSpec = when (this) {
        T1_WALL_COLOR -> ConditionSpec.WallColorRule(
            id = id,
            scope = RoomScope.SingleRoom(RoomId.LIVING_ROOM),
            quantifier = WallQuantifier.ALL,
            colors = setOf(ItemColor.BLUE),
        )
        T2_ITEM_COUNT -> ConditionSpec.ItemCountRule(
            id = id,
            scope = RoomScope.House,
            filter = ItemFilter(style = ItemStyle.UNUSUAL),
            op = CompareOp.GTE,
            target = 2,
        )
        T3_PER_ROOM -> ConditionSpec.PerRoomItemCountRule(
            id = id,
            scope = RoomScope.Upstairs,
            filter = ItemFilter(type = ItemType.LAMP),
            op = CompareOp.GTE,
            target = 1,
        )
        T4_EMPTY_SLOT -> ConditionSpec.EmptySlotRule(
            id = id,
            scope = RoomScope.House,
            slotType = null,
            op = CompareOp.GTE,
            target = 3,
        )
        T5_MATCH_WALL -> ConditionSpec.MatchWallColorRule(
            id = id,
            scope = RoomScope.House,
            filter = ItemFilter(type = ItemType.WALL_HANGING),
            mustMatch = true,
        )
        T6_COEXISTENCE -> ConditionSpec.RoomCoexistenceRule(
            id = id,
            scope = RoomScope.House,
            triggerWallColor = ItemColor.BLUE,
            triggerItem = null,
            subjectItem = ItemFilter(color = ItemColor.RED),
            mode = CoexistenceMode.FORBID_TOGETHER,
        )
        T7_UNIQUENESS -> ConditionSpec.AttributeUniquenessRule(
            id = id,
            scope = RoomScope.House,
            target = AttributeTarget.WALL_COLOR,
            filter = ItemFilter(),
            mode = UniquenessMode.ALL_DISTINCT,
        )
        T8_COVERAGE -> ConditionSpec.AttributeCoverageRule(
            id = id,
            scope = RoomScope.House,
            target = AttributeTarget.ITEM_COLOR,
            requiredColors = ItemColor.entries.toSet(),
        )
        T9_SCOPE_COMPARE -> ConditionSpec.ScopeCountCompareRule(
            id = id,
            leftScope = RoomScope.LeftSide,
            rightScope = RoomScope.RightSide,
            filter = ItemFilter(),
            op = CompareOp.GT,
        )
        T10_ADJACENT -> ConditionSpec.AdjacentRoomsRule(
            id = id,
            relation = AdjacentRelation.WALL_COLOR_DIFF,
        )
        T11_FILTER_COMPARE -> ConditionSpec.FilterCountCompareRule(
            id = id,
            scope = RoomScope.House,
            leftFilter = ItemFilter(style = ItemStyle.UNUSUAL),
            rightFilter = ItemFilter(style = ItemStyle.MODERN),
            op = CompareOp.GT,
        )
        T12_GIFT -> ConditionSpec.GiftRule(
            id = id,
            requirement = GiftRequirement.IN_SCOPE,
            scope = RoomScope.Downstairs,
        )
        T13_CAR -> ConditionSpec.CarPackingRule(
            id = id,
            zone = CarZoneScope.CABIN,
            filter = ItemFilter(style = ItemStyle.ANTIQUE),
            op = CompareOp.GTE,
            target = 2,
        )
        T14_CHILD -> ConditionSpec.ChildRule(
            id = id,
            requirement = ChildRequirement.ROOM_WALL_COLOR,
            colors = setOf(ItemColor.YELLOW, ItemColor.GREEN),
        )
    }

    companion object {
        fun of(spec: ConditionSpec): ConditionTemplateKind = when (spec) {
            is ConditionSpec.WallColorRule -> T1_WALL_COLOR
            is ConditionSpec.ItemCountRule -> T2_ITEM_COUNT
            is ConditionSpec.PerRoomItemCountRule -> T3_PER_ROOM
            is ConditionSpec.EmptySlotRule -> T4_EMPTY_SLOT
            is ConditionSpec.MatchWallColorRule -> T5_MATCH_WALL
            is ConditionSpec.RoomCoexistenceRule -> T6_COEXISTENCE
            is ConditionSpec.AttributeUniquenessRule -> T7_UNIQUENESS
            is ConditionSpec.AttributeCoverageRule -> T8_COVERAGE
            is ConditionSpec.ScopeCountCompareRule -> T9_SCOPE_COMPARE
            is ConditionSpec.AdjacentRoomsRule -> T10_ADJACENT
            is ConditionSpec.FilterCountCompareRule -> T11_FILTER_COMPARE
            is ConditionSpec.GiftRule -> T12_GIFT
            is ConditionSpec.CarPackingRule -> T13_CAR
            is ConditionSpec.ChildRule -> T14_CHILD
        }
    }
}

fun roomsToCanonicalScope(rooms: Set<RoomId>): RoomScope {
    val safe = if (rooms.isEmpty()) setOf(RoomId.BEDROOM) else rooms
    return when {
        safe.size == 4 -> RoomScope.House
        safe == setOf(RoomId.BEDROOM, RoomId.BATHROOM) -> RoomScope.Upstairs
        safe == setOf(RoomId.LIVING_ROOM, RoomId.KITCHEN) -> RoomScope.Downstairs
        safe == setOf(RoomId.BEDROOM, RoomId.LIVING_ROOM) -> RoomScope.LeftSide
        safe == setOf(RoomId.BATHROOM, RoomId.KITCHEN) -> RoomScope.RightSide
        safe.size == 1 -> RoomScope.SingleRoom(safe.first())
        else -> RoomScope.RoomSet(safe)
    }
}

@Composable
fun TemplatePickerGrid(
    onPickTemplate: (ConditionTemplateKind) -> Unit,
    onCancel: () -> Unit,
) {
    var selectedCategory by remember { mutableStateOf(ConditionCategory.WALL) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(E3Colors.GoldBg, RoundedCornerShape(12.dp))
            .border(1.5.dp, E3Colors.GoldAccent, RoundedCornerShape(12.dp))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("选择一条心愿类型", fontWeight = FontWeight.Bold, fontSize = 12.5.sp, color = E3Colors.InkBrown)
            Text(
                text = "取消",
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Bold,
                color = E3Colors.MutedBrown,
                modifier = Modifier.clickable(onClick = onCancel).padding(horizontal = 4.dp),
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            for (cat in ConditionCategory.entries) {
                StudioChip(
                    label = cat.zhLabel,
                    selected = selectedCategory == cat,
                    activeColor = E3Colors.CoralRed,
                    onClick = { selectedCategory = cat },
                )
            }
        }

        val templates = ConditionTemplateKind.entries.filter { it.category == selectedCategory }
        for (tpl in templates) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color.White)
                    .border(1.dp, E3Colors.CardBorderSoft, RoundedCornerShape(10.dp))
                    .clickable { onPickTemplate(tpl) }
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(tpl.zhTitle, fontWeight = FontWeight.Bold, fontSize = 12.5.sp, color = E3Colors.InkBrown)
                Text(tpl.exampleZh, fontSize = 11.sp, color = E3Colors.MutedBrown)
            }
        }
    }
}

@Composable
fun ConditionEditorPanel(
    initialSpec: ConditionSpec,
    isNew: Boolean,
    onLivePreview: (ConditionSpec) -> Unit,
    onSave: (ConditionSpec) -> Unit,
    onCancel: () -> Unit,
) {
    var draft by remember(initialSpec.id) { mutableStateOf(initialSpec) }
    val kind = ConditionTemplateKind.of(draft)

    LaunchedEffect(draft) {
        onLivePreview(draft)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color.White, RoundedCornerShape(12.dp))
            .border(2.dp, E3Colors.SkyBlue, RoundedCornerShape(12.dp))
            .padding(11.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "${if (isNew) "新建" else "编辑"}：${kind.zhTitle}",
                fontWeight = FontWeight.ExtraBold,
                fontSize = 13.sp,
                color = E3Colors.SkyBlue,
            )
            Text(
                text = "取消",
                fontSize = 11.5.sp,
                color = E3Colors.MutedBrown,
                modifier = Modifier.clickable(onClick = onCancel).padding(4.dp),
            )
        }

        // Live Chinese translation preview banner
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(E3Colors.CreamBg, RoundedCornerShape(8.dp))
                .border(1.dp, E3Colors.CardBorderSoft, RoundedCornerShape(8.dp))
                .padding(horizontal = 9.dp, vertical = 7.dp),
        ) {
            Text(
                text = "预览：${ConditionFormatterZh.format(draft)}",
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = E3Colors.InkBrown,
            )
        }

        // Per-template visual form controls
        when (val s = draft) {
            is ConditionSpec.WallColorRule -> {
                RoomScopePicker("生效房间范围", s.scope) { draft = s.copy(scope = it) }
                FormSectionLabel("规则方式")
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                    StudioChip("全部必须为", s.quantifier == WallQuantifier.ALL, E3Colors.CoralRed) {
                        draft = s.copy(quantifier = WallQuantifier.ALL)
                    }
                    StudioChip("至少几间为", s.quantifier == WallQuantifier.AT_LEAST, E3Colors.CoralRed) {
                        draft = s.copy(quantifier = WallQuantifier.AT_LEAST, minCount = s.minCount.coerceIn(1, s.scope.resolve().size))
                    }
                    StudioChip("不能包含", s.quantifier == WallQuantifier.NONE, E3Colors.CoralRed) {
                        draft = s.copy(quantifier = WallQuantifier.NONE)
                    }
                }
                if (s.quantifier == WallQuantifier.AT_LEAST) {
                    IntStepperRow("至少满足房间数", s.minCount, 1, s.scope.resolve().size) {
                        draft = s.copy(minCount = it)
                    }
                }
                ColorMultiPicker("选择墙色（可多选）", s.colors) { nextColors ->
                    if (nextColors.isNotEmpty()) draft = s.copy(colors = nextColors)
                }
            }

            is ConditionSpec.ItemCountRule -> {
                RoomScopePicker("统计房间范围", s.scope) { scope ->
                    val maxSlots = if (s.filter.type != null) scope.resolve().size else scope.resolve().size * 3
                    draft = s.copy(scope = scope, target = s.target.coerceIn(0, maxSlots))
                }
                ItemFilterPicker("物品条件（留空=任意）", s.filter) { f ->
                    val maxSlots = if (f.type != null) s.scope.resolve().size else s.scope.resolve().size * 3
                    draft = s.copy(filter = f, target = s.target.coerceIn(0, maxSlots))
                }
                val maxSlots = if (s.filter.type != null) s.scope.resolve().size else s.scope.resolve().size * 3
                CompareOpStepper("数量判定", s.op, s.target, 0, maxSlots) { op, target ->
                    draft = s.copy(op = op, target = target)
                }
            }

            is ConditionSpec.PerRoomItemCountRule -> {
                RoomScopePicker("生效房间范围（每间房单独判定）", s.scope) { draft = s.copy(scope = it) }
                ItemFilterPicker("物品条件（留空=任意）", s.filter) { f ->
                    val maxPerRoom = if (f.type != null) 1 else 3
                    draft = s.copy(filter = f, target = s.target.coerceIn(0, maxPerRoom))
                }
                val maxPerRoom = if (s.filter.type != null) 1 else 3
                CompareOpStepper("每间房数量判定", s.op, s.target, 0, maxPerRoom) { op, target ->
                    draft = s.copy(op = op, target = target)
                }
            }

            is ConditionSpec.EmptySlotRule -> {
                RoomScopePicker("留空检查范围", s.scope) { scope ->
                    val maxSlots = if (s.slotType != null) scope.resolve().size else scope.resolve().size * 3
                    draft = s.copy(scope = scope, target = s.target.coerceIn(0, maxSlots))
                }
                FormSectionLabel("指定槽位（留空=所有槽位）")
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                    StudioChip("任意槽位", s.slotType == null, E3Colors.SkyBlue) {
                        draft = s.copy(slotType = null)
                    }
                    for (t in ItemType.entries) {
                        StudioChip(t.zhLabel, s.slotType == t, E3Colors.SkyBlue) {
                            val maxSlots = s.scope.resolve().size
                            draft = s.copy(slotType = t, target = s.target.coerceIn(1, maxSlots))
                        }
                    }
                }
                val maxSlots = if (s.slotType != null) s.scope.resolve().size else s.scope.resolve().size * 3
                CompareOpStepper("空槽位数量", s.op, s.target, 0, maxSlots) { op, target ->
                    draft = s.copy(op = op, target = target)
                }
            }

            is ConditionSpec.MatchWallColorRule -> {
                RoomScopePicker("生效房间范围", s.scope) { draft = s.copy(scope = it) }
                ItemFilterPicker("目标物品（建议只选类别或风格）", s.filter) { draft = s.copy(filter = it) }
                FormSectionLabel("配色关系")
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    StudioChip("必须与墙色一致", s.mustMatch, E3Colors.MintGreen) { draft = s.copy(mustMatch = true) }
                    StudioChip("不能与墙色相同", !s.mustMatch, E3Colors.CoralRed) { draft = s.copy(mustMatch = false) }
                }
            }

            is ConditionSpec.RoomCoexistenceRule -> {
                RoomScopePicker("生效房间范围", s.scope) { draft = s.copy(scope = it) }
                FormSectionLabel("触发条件（当房间满足以下情况时）")
                val triggerIsWall = s.triggerWallColor != null
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    StudioChip("房间墙色为...", triggerIsWall, E3Colors.SkyBlue) {
                        draft = s.copy(triggerWallColor = s.triggerWallColor ?: ItemColor.BLUE, triggerItem = null)
                    }
                    StudioChip("房间内有物品...", !triggerIsWall, E3Colors.SkyBlue) {
                        draft = s.copy(triggerWallColor = null, triggerItem = s.triggerItem ?: ItemFilter(style = ItemStyle.UNUSUAL))
                    }
                }
                if (triggerIsWall) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        for (c in ItemColor.entries) {
                            ColorDotChip(c, s.triggerWallColor == c) { draft = s.copy(triggerWallColor = c) }
                        }
                    }
                } else {
                    ItemFilterPicker("房间内已有的物品", s.triggerItem ?: ItemFilter()) {
                        draft = s.copy(triggerItem = it)
                    }
                }
                FormSectionLabel("搭配要求")
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    StudioChip("不能同时摆放", s.mode == CoexistenceMode.FORBID_TOGETHER, E3Colors.CoralRed) {
                        draft = s.copy(mode = CoexistenceMode.FORBID_TOGETHER)
                    }
                    StudioChip("必须同时摆放", s.mode == CoexistenceMode.REQUIRE_B_IF_A, E3Colors.MintGreen) {
                        draft = s.copy(mode = CoexistenceMode.REQUIRE_B_IF_A)
                    }
                }
                ItemFilterPicker("对应物品", s.subjectItem) { draft = s.copy(subjectItem = it) }
            }

            is ConditionSpec.AttributeUniquenessRule -> {
                RoomScopePicker("检查房间范围", s.scope) { draft = s.copy(scope = it) }
                FormSectionLabel("检查属性")
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                    for (t in AttributeTarget.entries) {
                        StudioChip(t.zhLabel, s.target == t, E3Colors.SkyBlue) { draft = s.copy(target = t) }
                    }
                }
                if (s.target != AttributeTarget.WALL_COLOR) {
                    ItemFilterPicker("限定物品范围（留空=全部物品）", s.filter) { draft = s.copy(filter = it) }
                }
                FormSectionLabel("判定方式")
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    StudioChip("必须互不相同", s.mode == UniquenessMode.ALL_DISTINCT, E3Colors.CoralRed) {
                        draft = s.copy(mode = UniquenessMode.ALL_DISTINCT)
                    }
                    StudioChip("必须完全一致", s.mode == UniquenessMode.ALL_SAME, E3Colors.MintGreen) {
                        draft = s.copy(mode = UniquenessMode.ALL_SAME)
                    }
                }
            }

            is ConditionSpec.AttributeCoverageRule -> {
                RoomScopePicker("收集房间范围", s.scope) { draft = s.copy(scope = it) }
                FormSectionLabel("收集属性")
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                    for (t in AttributeTarget.entries) {
                        StudioChip(t.zhLabel, s.target == t, E3Colors.SkyBlue) {
                            draft = when (t) {
                                AttributeTarget.ITEM_STYLE -> s.copy(
                                    target = t,
                                    requiredStyles = s.requiredStyles.ifEmpty { setOf(ItemStyle.ANTIQUE, ItemStyle.UNUSUAL) },
                                    requiredColors = emptySet(),
                                )
                                else -> s.copy(
                                    target = t,
                                    requiredColors = s.requiredColors.ifEmpty { ItemColor.entries.toSet() },
                                    requiredStyles = emptySet(),
                                )
                            }
                        }
                    }
                }
                if (s.target == AttributeTarget.ITEM_STYLE) {
                    StyleMultiPicker("必须集齐的风格（多选）", s.requiredStyles) { next ->
                        if (next.isNotEmpty()) draft = s.copy(requiredStyles = next)
                    }
                } else {
                    ColorMultiPicker("必须集齐的颜色（多选）", s.requiredColors) { next ->
                        if (next.isNotEmpty()) draft = s.copy(requiredColors = next)
                    }
                }
                if (s.target != AttributeTarget.WALL_COLOR) {
                    ItemFilterPicker("限定物品类别（可选）", s.filter) { draft = s.copy(filter = it) }
                }
            }

            is ConditionSpec.ScopeCountCompareRule -> {
                FormSectionLabel("快捷对称对比")
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                    StudioChip("左半边 vs 右半边", s.leftScope is RoomScope.LeftSide && s.rightScope is RoomScope.RightSide, E3Colors.SkyBlue) {
                        draft = s.copy(leftScope = RoomScope.LeftSide, rightScope = RoomScope.RightSide)
                    }
                    StudioChip("二楼 vs 一楼", s.leftScope is RoomScope.Upstairs && s.rightScope is RoomScope.Downstairs, E3Colors.SkyBlue) {
                        draft = s.copy(leftScope = RoomScope.Upstairs, rightScope = RoomScope.Downstairs)
                    }
                }
                RoomScopePicker("左侧对比区域", s.leftScope) { draft = s.copy(leftScope = it) }
                FormSectionLabel("比较关系（左 vs 右）")
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                    for (op in listOf(CompareOp.GT, CompareOp.GTE, CompareOp.EQ, CompareOp.LTE, CompareOp.LT)) {
                        StudioChip(op.zhLabel, s.op == op, E3Colors.ComparePurple) { draft = s.copy(op = op) }
                    }
                }
                RoomScopePicker("右侧对比区域", s.rightScope) { draft = s.copy(rightScope = it) }
                ItemFilterPicker("统计的物品（留空=全部物品）", s.filter) { draft = s.copy(filter = it) }
                val distinctRight = s.rightFilter != null
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    StudioChip("左右统计同类物品", !distinctRight, E3Colors.InkBrown) { draft = s.copy(rightFilter = null) }
                    StudioChip("右侧单独指定物品", distinctRight, E3Colors.ComparePurple) {
                        draft = s.copy(rightFilter = s.rightFilter ?: ItemFilter(style = ItemStyle.MODERN))
                    }
                }
                if (distinctRight) {
                    ItemFilterPicker("右侧统计的物品", s.rightFilter ?: ItemFilter()) { draft = s.copy(rightFilter = it) }
                }
            }

            is ConditionSpec.AdjacentRoomsRule -> {
                FormSectionLabel("相邻房间关系（水平与垂直相邻共 4 组）")
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    StudioChip("所有相邻房间墙色不能相同", s.relation == AdjacentRelation.WALL_COLOR_DIFF, E3Colors.CoralRed) {
                        draft = s.copy(relation = AdjacentRelation.WALL_COLOR_DIFF)
                    }
                    StudioChip("所有相邻房间墙色必须相同", s.relation == AdjacentRelation.WALL_COLOR_SAME, E3Colors.MintGreen) {
                        draft = s.copy(relation = AdjacentRelation.WALL_COLOR_SAME)
                    }
                    StudioChip("所有相邻房间物品总数不能相同", s.relation == AdjacentRelation.ITEM_COUNT_DIFF, E3Colors.SkyBlue) {
                        draft = s.copy(relation = AdjacentRelation.ITEM_COUNT_DIFF)
                    }
                }
            }

            is ConditionSpec.FilterCountCompareRule -> {
                RoomScopePicker("统计房间范围", s.scope) { draft = s.copy(scope = it) }
                ItemFilterPicker("第一种物品（左侧数量）", s.leftFilter) { draft = s.copy(leftFilter = it) }
                FormSectionLabel("比较关系（第一种 vs 第二种）")
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                    for (op in listOf(CompareOp.GT, CompareOp.GTE, CompareOp.EQ, CompareOp.LTE, CompareOp.LT)) {
                        StudioChip(op.zhLabel, s.op == op, E3Colors.ComparePurple) { draft = s.copy(op = op) }
                    }
                }
                ItemFilterPicker("第二种物品（右侧数量）", s.rightFilter) { draft = s.copy(rightFilter = it) }
            }

            is ConditionSpec.GiftRule -> {
                FormSectionLabel("礼物要求类型")
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    for (req in GiftRequirement.entries) {
                        StudioChip(req.zhLabel, s.requirement == req, E3Colors.GoldAccent) {
                            draft = s.copy(requirement = req)
                        }
                    }
                }
                if (s.requirement == GiftRequirement.IN_SCOPE || s.requirement == GiftRequirement.NOT_IN_SCOPE) {
                    RoomScopePicker("指定区域", s.scope) { draft = s.copy(scope = it) }
                }
                if (s.requirement == GiftRequirement.ROOM_HAS_COMPANION) {
                    ItemFilterPicker("同房搭配物品", s.companionFilter) { draft = s.copy(companionFilter = it) }
                }
            }

            is ConditionSpec.CarPackingRule -> {
                FormSectionLabel("搬家车区域")
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                    for (z in CarZoneScope.entries) {
                        StudioChip(z.zhLabel, s.zone == z, E3Colors.SkyBlue) { draft = s.copy(zone = z) }
                    }
                }
                ItemFilterPicker("装车物品筛选（留空=任意家具）", s.filter) { draft = s.copy(filter = it) }
                FormSectionLabel("打包判定方式")
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    StudioChip("按数量判定", !s.allMatchingMustBeLoaded, E3Colors.CoralRed) {
                        draft = s.copy(allMatchingMustBeLoaded = false)
                    }
                    StudioChip("所有匹配物品全装车", s.allMatchingMustBeLoaded, E3Colors.MintGreen) {
                        draft = s.copy(allMatchingMustBeLoaded = true)
                    }
                }
                if (!s.allMatchingMustBeLoaded) {
                    CompareOpStepper("车上数量要求", s.op, s.target, 0, 8) { op, target ->
                        draft = s.copy(op = op, target = target)
                    }
                }
            }

            is ConditionSpec.ChildRule -> {
                FormSectionLabel("孩童房间要求类型")
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    for (req in ChildRequirement.entries) {
                        StudioChip(req.zhLabel, s.requirement == req, E3Colors.CoralRed) {
                            draft = s.copy(requirement = req)
                        }
                    }
                }
                when (s.requirement) {
                    ChildRequirement.IN_SCOPE -> RoomScopePicker("小萌娃应在区域", s.scope) { draft = s.copy(scope = it) }
                    ChildRequirement.ROOM_WALL_COLOR -> ColorMultiPicker("允许的墙色（可多选）", s.colors) { next ->
                        if (next.isNotEmpty()) draft = s.copy(colors = next)
                    }
                    ChildRequirement.ROOM_FORBID_ITEM, ChildRequirement.ROOM_REQUIRE_ITEM -> {
                        ItemFilterPicker("对应物品筛选", s.filter) { draft = s.copy(filter = it) }
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedButton(
                onClick = onCancel,
                colors = E3ButtonStyles.secondaryColors(),
                border = E3ButtonStyles.secondaryBorder(true),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
            ) {
                Text("取消", fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.width(8.dp))
            Button(
                onClick = { onSave(draft) },
                colors = E3ButtonStyles.primaryColors(E3Colors.MintGreen),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
            ) {
                Text(if (isNew) "确认添加心愿" else "保存修改", fontSize = 12.5.sp, fontWeight = FontWeight.ExtraBold)
            }
        }
    }
}

@Composable
fun RoomScopePicker(
    title: String,
    scope: RoomScope,
    onChange: (RoomScope) -> Unit,
) {
    val selectedRooms = scope.resolve()
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        FormSectionLabel("$title：${scope.zhLabel()}")
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            StudioChip("全屋", scope is RoomScope.House, E3Colors.SkyBlue) { onChange(RoomScope.House) }
            StudioChip("二楼", scope is RoomScope.Upstairs, E3Colors.SkyBlue) { onChange(RoomScope.Upstairs) }
            StudioChip("一楼", scope is RoomScope.Downstairs, E3Colors.SkyBlue) { onChange(RoomScope.Downstairs) }
            StudioChip("左侧", scope is RoomScope.LeftSide, E3Colors.SkyBlue) { onChange(RoomScope.LeftSide) }
            StudioChip("右侧", scope is RoomScope.RightSide, E3Colors.SkyBlue) { onChange(RoomScope.RightSide) }
        }
        // Mini 2x2 clickable house grid
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(E3Colors.CreamBg, RoundedCornerShape(8.dp))
                .border(1.dp, E3Colors.CardBorderSoft, RoundedCornerShape(8.dp))
                .padding(6.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                MiniRoomCell(RoomId.BEDROOM, RoomId.BEDROOM in selectedRooms, Modifier.weight(1f)) {
                    onChange(toggleRoomInScope(selectedRooms, RoomId.BEDROOM))
                }
                MiniRoomCell(RoomId.BATHROOM, RoomId.BATHROOM in selectedRooms, Modifier.weight(1f)) {
                    onChange(toggleRoomInScope(selectedRooms, RoomId.BATHROOM))
                }
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                MiniRoomCell(RoomId.LIVING_ROOM, RoomId.LIVING_ROOM in selectedRooms, Modifier.weight(1f)) {
                    onChange(toggleRoomInScope(selectedRooms, RoomId.LIVING_ROOM))
                }
                MiniRoomCell(RoomId.KITCHEN, RoomId.KITCHEN in selectedRooms, Modifier.weight(1f)) {
                    onChange(toggleRoomInScope(selectedRooms, RoomId.KITCHEN))
                }
            }
        }
    }
}

private fun toggleRoomInScope(current: Set<RoomId>, room: RoomId): RoomScope {
    val next = if (room in current) {
        if (current.size <= 1) current else current - room
    } else {
        current + room
    }
    return roomsToCanonicalScope(next)
}

@Composable
private fun MiniRoomCell(
    room: RoomId,
    selected: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(if (selected) E3Colors.SkyBlue else Color.White)
            .border(1.dp, if (selected) E3Colors.SkyBlue else E3Colors.CardBorderSoft, RoundedCornerShape(6.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 5.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = "${if (selected) "✓ " else ""}${room.zhLabel}",
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            color = if (selected) Color.White else E3Colors.InkBrown,
        )
    }
}

@Composable
fun ItemFilterPicker(
    title: String,
    filter: ItemFilter,
    onChange: (ItemFilter) -> Unit,
) {
    val matchedItems = FurnitureCatalog.all12.filter { filter.matches(it) }
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        FormSectionLabel("$title（当前：${filter.zhDescription()}）")
        Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            StudioChip("任意类别", filter.type == null, E3Colors.InkBrown) { onChange(filter.copy(type = null)) }
            for (t in ItemType.entries) {
                StudioChip(t.zhLabel, filter.type == t, E3Colors.InkBrown) { onChange(filter.copy(type = t)) }
            }
        }
        Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            StudioChip("任意风格", filter.style == null, E3Colors.ComparePurple) { onChange(filter.copy(style = null)) }
            for (st in ItemStyle.entries) {
                StudioChip(st.zhLabel, filter.style == st, E3Colors.ComparePurple) { onChange(filter.copy(style = st)) }
            }
        }
        Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            StudioChip("任意颜色", filter.color == null, E3Colors.MutedBrown) { onChange(filter.copy(color = null)) }
            for (c in ItemColor.entries) {
                ColorDotChip(c, filter.color == c) { onChange(filter.copy(color = c)) }
            }
        }
        if (matchedItems.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(E3Colors.ConflictBg, RoundedCornerShape(8.dp))
                    .border(1.dp, E3Colors.ConflictRed, RoundedCornerShape(8.dp))
                    .padding(horizontal = 8.dp, vertical = 5.dp),
            ) {
                Text(
                    text = "! 12 件家具图鉴中不存在该搭配（例如极简不含黄色、古典不含红色），请调整筛选。",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = E3Colors.ConflictRed,
                    lineHeight = 15.sp,
                )
            }
        } else {
            val detail = if (matchedItems.size <= 4) {
                "：" + matchedItems.joinToString("、") { "${it.color.zhLabel}${it.style.zhLabel}${it.type.zhLabel}" }
            } else {
                ""
            }
            Text(
                text = "图鉴匹配：${matchedItems.size} / 12 件家具$detail",
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = E3Colors.PositiveGreen,
            )
        }
    }
}

@Composable
fun CompareOpStepper(
    title: String,
    op: CompareOp,
    target: Int,
    minVal: Int,
    maxVal: Int,
    onChange: (CompareOp, Int) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        FormSectionLabel(title)
        Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            for (candidate in listOf(CompareOp.GTE, CompareOp.EQ, CompareOp.LTE, CompareOp.GT, CompareOp.LT, CompareOp.NEQ)) {
                StudioChip(candidate.zhLabel, op == candidate, E3Colors.CoralRed) {
                    onChange(candidate, target.coerceIn(minVal, maxVal))
                }
            }
        }
        IntStepperRow("目标数量", target, minVal, maxVal) { onChange(op, it) }
    }
}

@Composable
fun IntStepperRow(
    label: String,
    value: Int,
    minVal: Int,
    maxVal: Int,
    onChange: (Int) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, fontSize = 11.5.sp, color = E3Colors.InkBrown, fontWeight = FontWeight.Medium)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = { if (value > minVal) onChange(value - 1) },
                enabled = value > minVal,
                colors = E3ButtonStyles.secondaryColors(),
                border = E3ButtonStyles.secondaryBorder(value > minVal),
                contentPadding = PaddingValues(0.dp),
                modifier = Modifier.size(32.dp),
            ) {
                Text("-", fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
            }
            Text("$value", fontWeight = FontWeight.ExtraBold, fontSize = 15.sp, color = E3Colors.InkBrown)
            OutlinedButton(
                onClick = { if (value < maxVal) onChange(value + 1) },
                enabled = value < maxVal,
                colors = E3ButtonStyles.secondaryColors(),
                border = E3ButtonStyles.secondaryBorder(value < maxVal),
                contentPadding = PaddingValues(0.dp),
                modifier = Modifier.size(32.dp),
            ) {
                Text("+", fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
            }
        }
    }
}

@Composable
fun ColorMultiPicker(
    title: String,
    selected: Set<ItemColor>,
    onChange: (Set<ItemColor>) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        FormSectionLabel(title)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (c in ItemColor.entries) {
                val active = c in selected
                ColorDotChip(c, active) {
                    val next = if (active) selected - c else selected + c
                    if (next.isNotEmpty()) onChange(next)
                }
            }
        }
    }
}

@Composable
fun StyleMultiPicker(
    title: String,
    selected: Set<ItemStyle>,
    onChange: (Set<ItemStyle>) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        FormSectionLabel(title)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
            for (st in ItemStyle.entries) {
                val active = st in selected
                StudioChip(st.zhLabel, active, E3Colors.ComparePurple) {
                    val next = if (active) selected - st else selected + st
                    if (next.isNotEmpty()) onChange(next)
                }
            }
        }
    }
}

@Composable
fun ColorDotChip(
    color: ItemColor,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val swatch = E3Colors.of(color)
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) swatch else Color.White)
            .border(1.5.dp, if (selected) swatch else E3Colors.ButtonBorderStrong, RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 9.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        ColorSymbolIcon(
            color = color,
            size = 12.dp,
            fillOverride = if (selected) Color.White else null,
            showOutline = false,
        )
        Text(
            text = "${color.zhLabel}色",
            fontSize = 12.sp,
            fontWeight = FontWeight.ExtraBold,
            color = if (selected) Color.White else E3Colors.InkBrown,
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
fun StudioChip(
    label: String,
    selected: Boolean,
    activeColor: Color,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) activeColor else Color.White)
            .border(1.5.dp, if (selected) activeColor else E3Colors.ButtonBorderStrong, RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            color = if (selected) Color.White else E3Colors.InkBrown,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun FormSectionLabel(text: String) {
    Text(
        text = text,
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold,
        color = E3Colors.MutedBrown,
    )
}
