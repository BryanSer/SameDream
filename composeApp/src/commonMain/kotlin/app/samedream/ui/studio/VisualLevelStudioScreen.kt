package app.samedream.ui.studio

import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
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
import app.samedream.core.level.BuiltInLevels
import app.samedream.core.level.LevelCodec
import app.samedream.core.level.LevelPackV1
import app.samedream.core.model.*
import app.samedream.core.solver.LevelSolvabilityChecker
import app.samedream.core.solver.LevelValidationReport
import app.samedream.core.solver.ReverseConditionSuggester
import app.samedream.ui.board.HouseBoard
import app.samedream.ui.board.MovingCarBar
import app.samedream.ui.platform.ShareLinkCodec
import app.samedream.ui.platform.buildImportUrl
import app.samedream.ui.platform.copyTextToClipboard
import app.samedream.ui.session.CommunityLevelClient
import app.samedream.ui.theme.ColorSymbolLegendBar
import app.samedream.ui.theme.E3ButtonStyles
import app.samedream.ui.theme.E3Colors
import kotlinx.coroutines.launch

@Composable
fun VisualLevelStudioScreen(
    seedLevel: LevelPackV1,
    authorDefaultNickname: String,
    serverBaseUrl: String,
    onBack: () -> Unit,
    onSaveToMyLevels: (LevelPackV1) -> Unit,
    onCreateOnlineRoom: (LevelPackV1) -> Unit,
    onPublishedCommunityLevel: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val communityClient = remember { CommunityLevelClient() }

    var pack by remember {
        mutableStateOf(
            StudioStorage.loadDraft() ?: StudioTemplates.cloneFrom(seedLevel, authorDefaultNickname)
        )
    }
    var targetDraftHouse by remember { mutableStateOf(pack.initialHouse) }
    var undoStack by remember { mutableStateOf<List<LevelPackV1>>(emptyList()) }
    var redoStack by remember { mutableStateOf<List<LevelPackV1>>(emptyList()) }

    var activeTab by remember { mutableStateOf(StudioTab.CONDITIONS) }
    var boardViewMode by remember { mutableStateOf(BoardViewMode.INITIAL_HOUSE) }
    var showBoardOnMobile by remember { mutableStateOf(true) }
    var showTemplateMenu by remember { mutableStateOf(false) }

    var selectedRoom by remember { mutableStateOf(RoomId.BEDROOM) }
    var selectedSlot by remember { mutableStateOf<ItemType?>(ItemType.LAMP) }

    var selectedSeatIdx by remember { mutableStateOf(0) }
    var showConditionTemplatePicker by remember { mutableStateOf(false) }
    var editingCondition by remember { mutableStateOf<Pair<ConditionSpec, Boolean>?>(null) } // spec, isNew
    var liveEditingPreviewSpec by remember { mutableStateOf<ConditionSpec?>(null) }
    var hoveredConditionSpec by remember { mutableStateOf<ConditionSpec?>(null) }
    var pinnedConditionSpec by remember { mutableStateOf<ConditionSpec?>(null) }
    var showReverseSuggester by remember { mutableStateOf(false) }

    var validationReport by remember { mutableStateOf<LevelValidationReport?>(null) }
    var isValidating by remember { mutableStateOf(false) }

    var isPublishing by remember { mutableStateOf(false) }
    var publishedCode by remember { mutableStateOf<String?>(null) }
    var publishError by remember { mutableStateOf<String?>(null) }
    var toastBanner by remember { mutableStateOf<String?>(null) }

    var jsonBuffer by remember(pack) { mutableStateOf(LevelCodec.encode(pack)) }
    var jsonError by remember { mutableStateOf<String?>(null) }

    fun mutatePack(next: LevelPackV1, recordUndo: Boolean = true) {
        if (recordUndo && next != pack) {
            undoStack = (undoStack + pack).takeLast(20)
            redoStack = emptyList()
        }
        pack = next
        validationReport = null
        publishedCode = null
        publishError = null
        StudioStorage.saveDraft(next)
        if (selectedSeatIdx >= next.players.size) {
            selectedSeatIdx = 0
        }
    }

    fun undo() {
        val prev = undoStack.lastOrNull() ?: return
        redoStack = (redoStack + pack).takeLast(20)
        undoStack = undoStack.dropLast(1)
        pack = prev
        validationReport = null
        StudioStorage.saveDraft(prev)
    }

    fun redo() {
        val next = redoStack.lastOrNull() ?: return
        undoStack = (undoStack + pack).takeLast(20)
        redoStack = redoStack.dropLast(1)
        pack = next
        validationReport = null
        StudioStorage.saveDraft(next)
    }

    fun runValidation(onFinished: ((LevelValidationReport) -> Unit)? = null) {
        isValidating = true
        toastBanner = null
        scope.launch {
            val reportMax = LevelSolvabilityChecker.validate(pack, activePlayerCount = pack.meta.maxPlayers)
            val finalReport = if (reportMax.isSolvable && !reportMax.alreadySolvedAtStart && pack.meta.minPlayers == 3 && pack.meta.maxPlayers == 4) {
                val report3 = LevelSolvabilityChecker.validate(pack, activePlayerCount = 3)
                if (!report3.isSolvable || report3.alreadySolvedAtStart) {
                    report3.copy(conflictHints = listOf("【3人局心愿分配未通过】") + report3.conflictHints)
                } else {
                    reportMax
                }
            } else {
                reportMax
            }
            validationReport = finalReport
            isValidating = false
            onFinished?.invoke(finalReport)
        }
    }

    // Determine displayed house on HouseBoard
    val displayedHouse = when (boardViewMode) {
        BoardViewMode.INITIAL_HOUSE -> pack.initialHouse
        BoardViewMode.SAMPLE_SOLUTION -> validationReport?.sampleSolution ?: pack.initialHouse
        BoardViewMode.TARGET_DRAFT -> targetDraftHouse
    }

    // Active spotlight condition highlight (priority: editing live preview > hovered > pinned)
    val spotlightSpec = liveEditingPreviewSpec ?: hoveredConditionSpec ?: pinnedConditionSpec
    val activeHighlight = remember(spotlightSpec, displayedHouse) {
        spotlightSpec?.let { spec ->
            ConditionEvaluator.evaluateWithTrace(
                house = displayedHouse,
                prevHouse = null,
                spec = spec,
                ownerPlayerId = "studio",
                visibility = ConditionVisibility.MY_SECRET,
            ).highlight
        }
    }

    BoxWithConstraints(
        modifier = Modifier.fillMaxSize().background(E3Colors.CreamBg),
        contentAlignment = Alignment.TopCenter,
    ) {
        val isWide = maxWidth >= 820.dp

        Column(
            modifier = Modifier
                .widthIn(max = 1480.dp)
                .fillMaxSize()
                .padding(if (isWide) 14.dp else 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // Top Header Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(E3Colors.CardSurface, RoundedCornerShape(12.dp))
                    .border(1.5.dp, E3Colors.CardBorder, RoundedCornerShape(12.dp))
                    .padding(horizontal = 10.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    OutlinedButton(
                        onClick = onBack,
                        colors = E3ButtonStyles.secondaryColors(),
                        border = E3ButtonStyles.secondaryBorder(true),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                        modifier = Modifier.height(34.dp),
                    ) {
                        Text("返回", fontSize = 12.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                    }
                    Text(
                        text = if (isWide) "可视化关卡工坊 · ${pack.meta.title.ifBlank { "未命名" }}" else pack.meta.title.ifBlank { "关卡工坊" },
                        fontSize = if (isWide) 16.sp else 13.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = E3Colors.InkBrown,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box {
                        OutlinedButton(
                            onClick = { showTemplateMenu = true },
                            colors = E3ButtonStyles.secondaryColors(),
                            border = E3ButtonStyles.secondaryBorder(true),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            modifier = Modifier.height(34.dp),
                        ) {
                            Text("模板/新建", fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                        }
                        DropdownMenu(
                            expanded = showTemplateMenu,
                            onDismissRequest = { showTemplateMenu = false },
                        ) {
                            DropdownMenuItem(
                                text = { Text("新建 2 人经典关卡", fontSize = 12.5.sp) },
                                onClick = {
                                    showTemplateMenu = false
                                    val fresh = StudioTemplates.blank2P(authorDefaultNickname)
                                    mutatePack(fresh)
                                    targetDraftHouse = fresh.initialHouse
                                    boardViewMode = BoardViewMode.INITIAL_HOUSE
                                    toastBanner = "已新建 2 人空白关卡模板"
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("新建 3-4 人小纸条关卡", fontSize = 12.5.sp) },
                                onClick = {
                                    showTemplateMenu = false
                                    val fresh = StudioTemplates.blank3to4P(authorDefaultNickname)
                                    mutatePack(fresh)
                                    targetDraftHouse = fresh.initialHouse
                                    boardViewMode = BoardViewMode.INITIAL_HOUSE
                                    toastBanner = "已新建 3-4 人室友例会模板"
                                },
                            )
                            HorizontalDivider()
                            for (preset in BuiltInLevels.all) {
                                DropdownMenuItem(
                                    text = { Text("基于此关改编：${preset.meta.title}", fontSize = 12.sp) },
                                    onClick = {
                                        showTemplateMenu = false
                                        val cloned = StudioTemplates.cloneFrom(preset, authorDefaultNickname)
                                        mutatePack(cloned)
                                        targetDraftHouse = cloned.initialHouse
                                        boardViewMode = BoardViewMode.INITIAL_HOUSE
                                        toastBanner = "已复制「${preset.meta.title}」作为新关卡起点"
                                    },
                                )
                            }
                        }
                    }

                    OutlinedButton(
                        onClick = { undo() },
                        enabled = undoStack.isNotEmpty(),
                        colors = E3ButtonStyles.secondaryColors(),
                        border = E3ButtonStyles.secondaryBorder(undoStack.isNotEmpty()),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = Modifier.height(34.dp),
                    ) {
                        Text("撤销", fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                    }
                    if (isWide) {
                        OutlinedButton(
                            onClick = { redo() },
                            enabled = redoStack.isNotEmpty(),
                            colors = E3ButtonStyles.secondaryColors(),
                            border = E3ButtonStyles.secondaryBorder(redoStack.isNotEmpty()),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            modifier = Modifier.height(34.dp),
                        ) {
                            Text("重做", fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                        }
                    }
                    Button(
                        onClick = {
                            activeTab = StudioTab.SHARE
                            runValidation()
                        },
                        enabled = !isValidating,
                        colors = E3ButtonStyles.primaryColors(E3Colors.SkyBlue),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                        modifier = Modifier.height(34.dp),
                    ) {
                        Text(if (isValidating) "验关中" else "一键验关", fontSize = 12.5.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, softWrap = false)
                    }
                }
            }

            if (toastBanner != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(E3Colors.PositiveBg, RoundedCornerShape(8.dp))
                        .border(1.dp, E3Colors.PositiveGreen, RoundedCornerShape(8.dp))
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(toastBanner!!, fontSize = 11.5.sp, color = E3Colors.InkBrown, modifier = Modifier.weight(1f))
                    Text(
                        text = "关闭",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = E3Colors.MutedBrown,
                        modifier = Modifier.clickable { toastBanner = null },
                    )
                }
            }

            val boardSection: @Composable (Modifier) -> Unit = { mod ->
                Column(
                    modifier = mod,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    // View mode switcher + spotlight hint
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        StudioChip(
                            label = "初始格局",
                            selected = boardViewMode == BoardViewMode.INITIAL_HOUSE,
                            activeColor = E3Colors.CoralRed,
                        ) { boardViewMode = BoardViewMode.INITIAL_HOUSE }

                        StudioChip(
                            label = "理想终局(反向出题)",
                            selected = boardViewMode == BoardViewMode.TARGET_DRAFT,
                            activeColor = E3Colors.GoldAccent,
                        ) { boardViewMode = BoardViewMode.TARGET_DRAFT }

                        if (validationReport?.sampleSolution != null) {
                            StudioChip(
                                label = "参考通关方案 ✓",
                                selected = boardViewMode == BoardViewMode.SAMPLE_SOLUTION,
                                activeColor = E3Colors.MintGreen,
                            ) { boardViewMode = BoardViewMode.SAMPLE_SOLUTION }
                        }

                        if (!isWide) {
                            StudioChip(
                                label = if (showBoardOnMobile) "收起画板" else "展开画板",
                                selected = false,
                                activeColor = E3Colors.InkBrown,
                            ) { showBoardOnMobile = !showBoardOnMobile }
                        }
                    }

                    ColorSymbolLegendBar(compact = !isWide)

                    if (isWide || showBoardOnMobile) {
                        val canEditHouse = boardViewMode != BoardViewMode.SAMPLE_SOLUTION
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .then(if (isWide) Modifier.weight(1f, fill = false) else Modifier),
                            contentAlignment = Alignment.Center,
                        ) {
                            HouseBoard(
                                house = displayedHouse,
                                previewAction = null,
                                activeHighlight = activeHighlight,
                                selectedRoom = if (activeTab == StudioTab.HOUSE && canEditHouse) selectedRoom else null,
                                selectedSlot = if (activeTab == StudioTab.HOUSE && canEditHouse && selectedSlot != null) {
                                    selectedRoom to selectedSlot!!
                                } else null,
                                interactive = canEditHouse,
                                onRoomWallClick = { room ->
                                    selectedRoom = room
                                    activeTab = StudioTab.HOUSE
                                },
                                onSlotClick = { room, slot ->
                                    selectedRoom = room
                                    selectedSlot = slot
                                    activeTab = StudioTab.HOUSE
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .then(if (!isWide) Modifier.heightIn(max = 260.dp) else Modifier),
                            )
                        }

                        MovingCarBar(
                            house = displayedHouse,
                            specialRules = pack.victoryConfig.specialRules,
                            selectedCarSlot = null,
                            interactive = false,
                            compact = !isWide,
                            onCarItemClick = { _, _ -> },
                        )

                        // Compact status strip below board
                        val statusText = when {
                            spotlightSpec != null -> "当前高亮：${ConditionFormatterZh.format(spotlightSpec)}"
                            boardViewMode == BoardViewMode.SAMPLE_SOLUTION -> "当前正在查看自动验关找到的参考通关方案（只读）"
                            boardViewMode == BoardViewMode.TARGET_DRAFT -> "正在编辑「理想终局」：点击画板房间/家具，再到「室友心愿」开启反向出题推荐"
                            else -> "点击房间可刷墙，点击家具槽位可摆设；悬停或点击任意心愿可实时高亮画板"
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(E3Colors.CardSurface, RoundedCornerShape(8.dp))
                                .border(1.dp, E3Colors.CardBorderSoft, RoundedCornerShape(8.dp))
                                .padding(horizontal = 9.dp, vertical = 5.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = statusText,
                                fontSize = 11.sp,
                                color = if (spotlightSpec != null) E3Colors.SkyBlue else E3Colors.MutedBrown,
                                fontWeight = if (spotlightSpec != null) FontWeight.Bold else FontWeight.Normal,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            if (pinnedConditionSpec != null && liveEditingPreviewSpec == null) {
                                Text(
                                    text = "取消锁定",
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = E3Colors.CoralRed,
                                    modifier = Modifier.clickable { pinnedConditionSpec = null }.padding(start = 6.dp),
                                )
                            }
                        }
                    }
                }
            }

            val editorSection: @Composable (Modifier) -> Unit = { mod ->
                Column(
                    modifier = mod
                        .background(E3Colors.CardSurface, RoundedCornerShape(14.dp))
                        .border(1.5.dp, E3Colors.CardBorder, RoundedCornerShape(14.dp))
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(9.dp),
                ) {
                    // 5-Tab Bar
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        for (tab in StudioTab.entries) {
                            StudioChip(
                                label = if (isWide) tab.label else tab.shortLabel,
                                selected = activeTab == tab,
                                activeColor = E3Colors.CoralRed,
                            ) {
                                activeTab = tab
                                if (tab != StudioTab.CONDITIONS) {
                                    liveEditingPreviewSpec = null
                                }
                            }
                        }
                    }

                    // Active Tab Scrollable Content
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        when (activeTab) {
                            StudioTab.RULES -> RulesMetaPanel(
                                pack = pack,
                                onUpdatePack = { mutatePack(it) },
                            )

                            StudioTab.HOUSE -> {
                                val editingTarget = boardViewMode == BoardViewMode.TARGET_DRAFT
                                if (boardViewMode == BoardViewMode.SAMPLE_SOLUTION) {
                                    boardViewMode = BoardViewMode.INITIAL_HOUSE
                                }
                                InitialHouseEditorPanel(
                                    house = if (editingTarget) targetDraftHouse else pack.initialHouse,
                                    specialRules = pack.victoryConfig.specialRules,
                                    editingTargetDraft = editingTarget,
                                    selectedRoom = selectedRoom,
                                    selectedSlot = selectedSlot,
                                    onSelectRoom = { selectedRoom = it },
                                    onSelectSlot = { selectedSlot = it },
                                    onSetWallColor = { room, color ->
                                        if (editingTarget) {
                                            targetDraftHouse = targetDraftHouse.updateRoom(room) { it.copy(wallColor = color) }
                                        } else {
                                            mutatePack(pack.copy(initialHouse = pack.initialHouse.updateRoom(room) { it.copy(wallColor = color) }))
                                        }
                                    },
                                    onSetSlotItem = { room, slot, item ->
                                        val keepGift = item != null && (if (editingTarget) targetDraftHouse else pack.initialHouse)[room][slot]?.isGift == true
                                        val finalItem = item?.copy(isGift = keepGift)
                                        if (editingTarget) {
                                            targetDraftHouse = targetDraftHouse.updateRoom(room) { it.withSlot(slot, finalItem) }
                                        } else {
                                            mutatePack(pack.copy(initialHouse = pack.initialHouse.updateRoom(room) { it.withSlot(slot, finalItem) }))
                                        }
                                    },
                                    onToggleSlotGift = { room, slot ->
                                        val base = if (editingTarget) targetDraftHouse else pack.initialHouse
                                        val cur = base[room][slot] ?: return@InitialHouseEditorPanel
                                        val toggled = cur.copy(isGift = !cur.isGift)
                                        if (editingTarget) {
                                            targetDraftHouse = targetDraftHouse.updateRoom(room) { it.withSlot(slot, toggled) }
                                        } else {
                                            mutatePack(pack.copy(initialHouse = pack.initialHouse.updateRoom(room) { it.withSlot(slot, toggled) }))
                                        }
                                    },
                                    onSetChildRoom = { cr ->
                                        if (editingTarget) {
                                            targetDraftHouse = targetDraftHouse.copy(childRoom = cr)
                                        } else {
                                            mutatePack(pack.copy(initialHouse = pack.initialHouse.copy(childRoom = cr)))
                                        }
                                    },
                                    onClearAllFurniture = {
                                        val base = if (editingTarget) targetDraftHouse else pack.initialHouse
                                        val cleared = base.copy(
                                            rooms = RoomId.entries.associateWith { r -> RoomState(wallColor = base[r].wallColor) }
                                        )
                                        if (editingTarget) targetDraftHouse = cleared else mutatePack(pack.copy(initialHouse = cleared))
                                    },
                                    onRandomizeHouse = {
                                        val base = if (editingTarget) targetDraftHouse else pack.initialHouse
                                        val rnd = StudioTemplates.randomStarterHouse().copy(childRoom = base.childRoom)
                                        if (editingTarget) targetDraftHouse = rnd else mutatePack(pack.copy(initialHouse = rnd))
                                    },
                                    onCopyInitialToTarget = {
                                        targetDraftHouse = pack.initialHouse
                                        boardViewMode = BoardViewMode.TARGET_DRAFT
                                        toastBanner = "已复制到「理想终局」，修改房屋后去「室友心愿」点「反向出题推荐」"
                                    },
                                )
                            }

                            StudioTab.CONDITIONS -> {
                                val safeSeatIdx = selectedSeatIdx.coerceIn(0, pack.players.lastIndex)
                                val activeSeat = pack.players[safeSeatIdx]
                                val conflictIdSet = validationReport?.hardestConditionIds.orEmpty().toSet()

                                // Seat switcher bar
                                Row(
                                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    pack.players.forEachIndexed { idx, seat ->
                                        val hasConflict = seat.conditions.any { it.id in conflictIdSet }
                                        StudioChip(
                                            label = "${seat.roleName} (${seat.conditions.size})${if (hasConflict) " !" else ""}",
                                            selected = safeSeatIdx == idx,
                                            activeColor = if (hasConflict) E3Colors.ConflictRed else E3Colors.SkyBlue,
                                        ) {
                                            selectedSeatIdx = idx
                                            editingCondition = null
                                            liveEditingPreviewSpec = null
                                            showConditionTemplatePicker = false
                                        }
                                    }
                                }

                                // Role name field
                                OutlinedTextField(
                                    value = activeSeat.roleName,
                                    onValueChange = { nextName ->
                                        val updated = pack.players.mapIndexed { idx, s ->
                                            if (idx == safeSeatIdx) s.copy(roleName = nextName.take(12)) else s
                                        }
                                        mutatePack(pack.copy(players = updated))
                                    },
                                    label = { Text("当前席位角色名（席位 ${safeSeatIdx + 1}）") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth(),
                                )

                                // Action buttons: + Add Condition | Reverse Design Suggester
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Button(
                                        onClick = {
                                            editingCondition = null
                                            liveEditingPreviewSpec = null
                                            showReverseSuggester = false
                                            showConditionTemplatePicker = !showConditionTemplatePicker
                                        },
                                        enabled = activeSeat.conditions.size < 8,
                                        colors = ButtonDefaults.buttonColors(containerColor = E3Colors.CoralRed),
                                        modifier = Modifier.weight(1f),
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                                    ) {
                                        Text("+ 添加心愿 (${activeSeat.conditions.size}/8)", fontSize = 12.sp, maxLines = 1, softWrap = false)
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            showConditionTemplatePicker = false
                                            editingCondition = null
                                            liveEditingPreviewSpec = null
                                            showReverseSuggester = !showReverseSuggester
                                        },
                                        colors = E3ButtonStyles.secondaryColors(),
                                        border = E3ButtonStyles.secondaryBorder(true),
                                        modifier = Modifier.weight(1f),
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                                    ) {
                                        Text(
                                            text = if (showReverseSuggester) "收起反向推荐" else "反向出题推荐",
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            softWrap = false,
                                        )
                                    }
                                }

                                // Reverse-Design Condition Suggester drawer
                                if (showReverseSuggester) {
                                    val allExisting = pack.players.flatMap { it.conditions }
                                    val suggestions = remember(targetDraftHouse, pack.initialHouse, allExisting) {
                                        ReverseConditionSuggester.suggestFromTarget(
                                            targetHouse = targetDraftHouse,
                                            initialHouse = pack.initialHouse,
                                            existingSpecs = allExisting,
                                            idPrefix = StudioTemplates.generateId("rev"),
                                        )
                                    }
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .background(E3Colors.GoldBg, RoundedCornerShape(12.dp))
                                            .border(1.5.dp, E3Colors.GoldAccent, RoundedCornerShape(12.dp))
                                            .padding(10.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Text("反向出题辅助（基于「理想终局」自动推荐）", fontWeight = FontWeight.Bold, fontSize = 12.sp, color = E3Colors.InkBrown)
                                            Text(
                                                text = "去编辑终局",
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = E3Colors.SkyBlue,
                                                modifier = Modifier.clickable {
                                                    boardViewMode = BoardViewMode.TARGET_DRAFT
                                                    activeTab = StudioTab.HOUSE
                                                },
                                            )
                                        }
                                        if (targetDraftHouse == pack.initialHouse) {
                                            Text(
                                                text = "提示：当前「理想终局」与「初始格局」完全一样！请先在画板上方切换到「理想终局」摆出你心目中的通关房屋，下面就会出现高质量的未达成推理条件。",
                                                fontSize = 11.sp,
                                                color = E3Colors.MutedBrown,
                                            )
                                        }
                                        for (sug in suggestions) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .background(Color.White)
                                                    .border(1.dp, E3Colors.CardBorderSoft, RoundedCornerShape(8.dp))
                                                    .clickable { pinnedConditionSpec = sug.spec }
                                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                            ) {
                                                Column(modifier = Modifier.weight(1f).padding(end = 6.dp)) {
                                                    Text(
                                                        text = "[${sug.categoryZh}] ${sug.formattedTextZh}",
                                                        fontSize = 11.5.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = E3Colors.InkBrown,
                                                    )
                                                    Text(
                                                        text = if (sug.alreadyMetAtStart) "初始已满足（可用于维持类心愿）" else "★ 初始未满足 · 优质目标",
                                                        fontSize = 10.sp,
                                                        color = if (sug.alreadyMetAtStart) E3Colors.MutedBrown else E3Colors.PositiveGreen,
                                                    )
                                                }
                                                Button(
                                                    onClick = {
                                                        if (activeSeat.conditions.size < 8) {
                                                            val newSpec = sug.spec.withId(StudioTemplates.generateId("c"))
                                                            val updatedPlayers = pack.players.mapIndexed { idx, s ->
                                                                if (idx == safeSeatIdx) s.copy(conditions = s.conditions + newSpec) else s
                                                            }
                                                            val nextOverflow = if (safeSeatIdx == 3 && pack.meta.minPlayers == 3 && pack.meta.maxPlayers == 4) {
                                                                pack.threePlayerOverflowMap + (newSpec.id to (activeSeat.conditions.size % 3))
                                                            } else pack.threePlayerOverflowMap
                                                            mutatePack(pack.copy(players = updatedPlayers, threePlayerOverflowMap = nextOverflow))
                                                            pinnedConditionSpec = newSpec
                                                        }
                                                    },
                                                    enabled = activeSeat.conditions.size < 8,
                                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                                    modifier = Modifier.height(26.dp),
                                                ) {
                                                    Text("+加入", fontSize = 11.sp)
                                                }
                                            }
                                        }
                                    }
                                }

                                // Template Picker
                                if (showConditionTemplatePicker) {
                                    TemplatePickerGrid(
                                        onPickTemplate = { tpl ->
                                            showConditionTemplatePicker = false
                                            val newSpec = tpl.createDefault(StudioTemplates.generateId("c"))
                                            editingCondition = newSpec to true
                                            liveEditingPreviewSpec = newSpec
                                        },
                                        onCancel = { showConditionTemplatePicker = false },
                                    )
                                }

                                // Active Condition Editor
                                editingCondition?.let { (spec, isNew) ->
                                    ConditionEditorPanel(
                                        initialSpec = spec,
                                        isNew = isNew,
                                        onLivePreview = { liveEditingPreviewSpec = it },
                                        onSave = { saved ->
                                            val updatedPlayers = pack.players.mapIndexed { idx, s ->
                                                if (idx != safeSeatIdx) s
                                                else if (isNew) s.copy(conditions = s.conditions + saved)
                                                else s.copy(conditions = s.conditions.map { if (it.id == saved.id) saved else it })
                                            }
                                            val nextOverflow = if (isNew && safeSeatIdx == 3 && pack.meta.minPlayers == 3 && pack.meta.maxPlayers == 4) {
                                                pack.threePlayerOverflowMap + (saved.id to (activeSeat.conditions.size % 3))
                                            } else {
                                                pack.threePlayerOverflowMap
                                            }
                                            mutatePack(pack.copy(players = updatedPlayers, threePlayerOverflowMap = nextOverflow))
                                            editingCondition = null
                                            liveEditingPreviewSpec = null
                                            pinnedConditionSpec = saved
                                        },
                                        onCancel = {
                                            editingCondition = null
                                            liveEditingPreviewSpec = null
                                        },
                                    )
                                }

                                // Existing condition list for active seat
                                val is3to4Seat4 = safeSeatIdx == 3 && pack.meta.minPlayers == 3 && pack.meta.maxPlayers == 4
                                if (is3to4Seat4) {
                                    Text(
                                        text = "3–4 人小纸条说明：当 3 人开局时，下方第 4 席的每条心愿会自动转交给指定的室友 1–3。",
                                        fontSize = 11.sp,
                                        color = E3Colors.SkyBlue,
                                    )
                                }

                                for (cond in activeSeat.conditions) {
                                    val trace = ConditionEvaluator.evaluateWithTrace(
                                        house = displayedHouse,
                                        prevHouse = null,
                                        spec = cond,
                                        ownerPlayerId = activeSeat.roleName,
                                        visibility = ConditionVisibility.MY_SECRET,
                                    )
                                    val isConflict = cond.id in conflictIdSet
                                    val isPinned = pinnedConditionSpec?.id == cond.id
                                    val interaction = remember(cond.id) { MutableInteractionSource() }
                                    val isHovered by interaction.collectIsHoveredAsState()
                                    LaunchedEffect(isHovered) {
                                        if (isHovered) hoveredConditionSpec = cond
                                        else if (hoveredConditionSpec?.id == cond.id) hoveredConditionSpec = null
                                    }

                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(
                                                when {
                                                    isConflict -> E3Colors.ConflictBg
                                                    trace.isSatisfied -> E3Colors.PositiveBg
                                                    else -> Color.White
                                                }
                                            )
                                            .border(
                                                width = if (isHovered || isPinned || isConflict) 2.dp else 1.2.dp,
                                                color = when {
                                                    isConflict -> E3Colors.ConflictRed
                                                    isHovered || isPinned -> E3Colors.SkyBlue
                                                    trace.isSatisfied -> E3Colors.PositiveGreen
                                                    else -> E3Colors.CardBorderSoft
                                                },
                                                shape = RoundedCornerShape(10.dp),
                                            )
                                            .hoverable(interaction)
                                            .clickable {
                                                pinnedConditionSpec = if (isPinned) null else cond
                                            }
                                            .padding(9.dp),
                                        verticalArrangement = Arrangement.spacedBy(5.dp),
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                modifier = Modifier.weight(1f),
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(16.dp)
                                                        .background(if (trace.isSatisfied) E3Colors.PositiveGreen else E3Colors.CoralRed, CircleShape),
                                                    contentAlignment = Alignment.Center,
                                                ) {
                                                    Text(if (trace.isSatisfied) "✓" else "!", fontSize = 9.5.sp, fontWeight = FontWeight.Black, color = Color.White)
                                                }
                                                Text(
                                                    text = trace.formattedTextZh,
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = E3Colors.InkBrown,
                                                )
                                            }
                                            trace.progressBadge?.let { b ->
                                                Text(
                                                    text = b,
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = E3Colors.MutedBrown,
                                                    modifier = Modifier.padding(start = 4.dp),
                                                )
                                            }
                                        }

                                        if (isConflict) {
                                            Text("! 这条心愿较容易与其他室友冲突，建议调整或放宽", fontSize = 10.5.sp, fontWeight = FontWeight.Bold, color = E3Colors.ConflictRed)
                                        }

                                        if (is3to4Seat4) {
                                            val assignedTarget = (pack.threePlayerOverflowMap[cond.id] ?: 0).coerceIn(0, 2)
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                            ) {
                                                Text("3人局转交：", fontSize = 10.5.sp, color = E3Colors.MutedBrown)
                                                for (tSeat in 0..2) {
                                                    val targetName = pack.players.getOrNull(tSeat)?.roleName ?: "室友${tSeat + 1}"
                                                    StudioChip(
                                                        label = targetName,
                                                        selected = assignedTarget == tSeat,
                                                        activeColor = E3Colors.SkyBlue,
                                                    ) {
                                                        mutatePack(pack.copy(threePlayerOverflowMap = pack.threePlayerOverflowMap + (cond.id to tSeat)))
                                                    }
                                                }
                                            }
                                        }

                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.End,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Text(
                                                text = "编辑",
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = E3Colors.SkyBlue,
                                                modifier = Modifier.clickable {
                                                    showConditionTemplatePicker = false
                                                    editingCondition = cond to false
                                                    liveEditingPreviewSpec = cond
                                                }.padding(horizontal = 6.dp, vertical = 2.dp),
                                            )
                                            if (activeSeat.conditions.size > 1) {
                                                Text(
                                                    text = "删除",
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = E3Colors.ConflictRed,
                                                    modifier = Modifier.clickable {
                                                        val updatedPlayers = pack.players.mapIndexed { idx, s ->
                                                            if (idx == safeSeatIdx) s.copy(conditions = s.conditions.filterNot { it.id == cond.id }) else s
                                                        }
                                                        val nextOverflow = pack.threePlayerOverflowMap - cond.id
                                                        if (pinnedConditionSpec?.id == cond.id) pinnedConditionSpec = null
                                                        if (editingCondition?.first?.id == cond.id) {
                                                            editingCondition = null
                                                            liveEditingPreviewSpec = null
                                                        }
                                                        mutatePack(pack.copy(players = updatedPlayers, threePlayerOverflowMap = nextOverflow))
                                                    }.padding(horizontal = 6.dp, vertical = 2.dp),
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            StudioTab.SHARE -> ShareAndPublishPanel(
                                pack = pack,
                                validationReport = validationReport,
                                isValidating = isValidating,
                                isPublishing = isPublishing,
                                publishedCode = publishedCode,
                                publishError = publishError,
                                onRunValidation = { runValidation() },
                                onJumpToConflictCondition = { cid ->
                                    val seatIdx = pack.players.indexOfFirst { seat -> seat.conditions.any { it.id == cid } }
                                    if (seatIdx >= 0) {
                                        selectedSeatIdx = seatIdx
                                        pinnedConditionSpec = pack.players[seatIdx].conditions.firstOrNull { it.id == cid }
                                        activeTab = StudioTab.CONDITIONS
                                    }
                                },
                                onViewSampleSolution = {
                                    if (validationReport?.sampleSolution != null) {
                                        boardViewMode = BoardViewMode.SAMPLE_SOLUTION
                                        showBoardOnMobile = true
                                    }
                                },
                                onSaveToMyLevels = {
                                    onSaveToMyLevels(pack)
                                    toastBanner = "已保存「${pack.meta.title}」到本地自制关卡库！"
                                },
                                onCreateOnlineRoom = {
                                    onSaveToMyLevels(pack)
                                    onCreateOnlineRoom(pack)
                                },
                                onCopyShareLink = {
                                    val encoded = ShareLinkCodec.encodeLevel(pack)
                                    val url = buildImportUrl(encoded)
                                    copyTextToClipboard(url)
                                    toastBanner = "已复制分享链接！发给好友打开即可直接游玩或导入编辑。"
                                },
                                onPublishToCommunity = {
                                    isPublishing = true
                                    publishError = null
                                    publishedCode = null
                                    scope.launch {
                                        val res = communityClient.publishLevel(serverBaseUrl, pack)
                                        isPublishing = false
                                        res.onSuccess { pub ->
                                            publishedCode = pub.levelCode
                                            StudioStorage.saveCommunityEditKey(pub.levelCode, pub.editKey)
                                            onSaveToMyLevels(pack)
                                            onPublishedCommunityLevel()
                                            toastBanner = "已公开发布到社区广场！关卡码：${pub.levelCode}"
                                        }.onFailure { err ->
                                            publishError = err.message ?: "请检查网络"
                                        }
                                    }
                                },
                            )

                            StudioTab.JSON -> {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Button(
                                            onClick = {
                                                val decoded = LevelCodec.decodeAndValidate(jsonBuffer)
                                                if (decoded.isSuccess) {
                                                    jsonError = null
                                                    mutatePack(decoded.getOrThrow())
                                                    toastBanner = "已从关卡代码同步更新关卡！"
                                                } else {
                                                    jsonError = decoded.exceptionOrNull()?.message ?: "关卡代码格式有误"
                                                }
                                            },
                                            colors = ButtonDefaults.buttonColors(containerColor = E3Colors.MintGreen),
                                        ) {
                                            Text("应用代码修改", fontSize = 12.sp)
                                        }
                                        OutlinedButton(
                                            onClick = {
                                                copyTextToClipboard(jsonBuffer)
                                                toastBanner = "已复制完整关卡代码到剪贴板"
                                            },
                                            colors = E3ButtonStyles.secondaryColors(),
                                            border = E3ButtonStyles.secondaryBorder(true),
                                        ) {
                                            Text("复制关卡代码", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                    if (jsonError != null) {
                                        Text("× $jsonError", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = E3Colors.ConflictRed)
                                    }
                                    OutlinedTextField(
                                        value = jsonBuffer,
                                        onValueChange = { jsonBuffer = it; jsonError = null },
                                        label = { Text("关卡代码（支持复制分享与粘贴导入）") },
                                        modifier = Modifier.fillMaxWidth().height(380.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (isWide) {
                Row(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    boardSection(Modifier.weight(1.08f).fillMaxHeight())
                    editorSection(Modifier.weight(0.92f).fillMaxHeight())
                }
            } else {
                Column(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    boardSection(Modifier.fillMaxWidth())
                    editorSection(Modifier.weight(1f).fillMaxWidth())
                }
            }
        }
    }
}
