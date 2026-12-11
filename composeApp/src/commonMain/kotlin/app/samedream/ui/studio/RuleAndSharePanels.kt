package app.samedream.ui.studio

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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.samedream.core.condition.ConditionFormatterZh
import app.samedream.core.level.LevelPackV1
import app.samedream.core.model.ActionKind
import app.samedream.core.model.MilestoneConfig
import app.samedream.core.model.RoomId
import app.samedream.core.solver.LevelValidationReport
import app.samedream.ui.theme.E3ButtonStyles
import app.samedream.ui.theme.E3Colors

private val QUICK_TAGS = listOf("入门", "烧脑", "配色控", "风格博弈", "多人互坑", "高难变体")

@Composable
fun RulesMetaPanel(
    pack: LevelPackV1,
    onUpdatePack: (LevelPackV1) -> Unit,
) {
    val currentPreset = when {
        pack.meta.maxPlayers == 2 -> PlayerModePreset.TWO_PLAYER
        pack.meta.minPlayers == 3 && pack.meta.maxPlayers == 3 -> PlayerModePreset.THREE_PLAYER
        else -> PlayerModePreset.THREE_TO_FOUR
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(
            value = pack.meta.title,
            onValueChange = { onUpdatePack(pack.copy(meta = pack.meta.copy(title = it.take(28)))) },
            label = { Text("关卡名称") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )

        OutlinedTextField(
            value = pack.meta.author,
            onValueChange = { onUpdatePack(pack.copy(meta = pack.meta.copy(author = it.take(18)))) },
            label = { Text("创作者署名（无需注册账号）") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )

        OutlinedTextField(
            value = pack.meta.description,
            onValueChange = { onUpdatePack(pack.copy(meta = pack.meta.copy(description = it.take(120)))) },
            label = { Text("关卡简介（只写故事氛围或公开规则，避免剧透秘密心愿）") },
            maxLines = 3,
            modifier = Modifier.fillMaxWidth(),
        )

        // Difficulty stars
        FormSectionLabel("难度星级")
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (star in 1..5) {
                val active = star <= pack.meta.difficulty
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (active) E3Colors.GoldBg else Color.White)
                        .border(1.2.dp, if (active) E3Colors.GoldAccent else E3Colors.CardBorderSoft, RoundedCornerShape(8.dp))
                        .clickable { onUpdatePack(pack.copy(meta = pack.meta.copy(difficulty = star))) }
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                ) {
                    Text(
                        text = "${"★".repeat(star)}",
                        fontSize = 11.5.sp,
                        color = if (active) E3Colors.GoldAccent else E3Colors.MutedBrown,
                    )
                }
            }
        }

        // Quick tags
        FormSectionLabel("关卡标签（点击多选）")
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            for (tag in QUICK_TAGS) {
                val active = tag in pack.meta.tags
                StudioChip(tag, active, E3Colors.SkyBlue) {
                    val nextTags = if (active) pack.meta.tags - tag else (pack.meta.tags + tag).take(4)
                    onUpdatePack(pack.copy(meta = pack.meta.copy(tags = nextTags)))
                }
            }
        }

        HorizontalDivider(color = E3Colors.CardBorderSoft)

        // Player mode preset
        FormSectionLabel("游玩人数与沟通规则")
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            for (preset in PlayerModePreset.entries) {
                StudioChip(
                    label = preset.label,
                    selected = currentPreset == preset,
                    activeColor = E3Colors.CoralRed,
                ) {
                    if (currentPreset != preset) {
                        onUpdatePack(StudioTemplates.switchPlayerMode(pack, preset))
                    }
                }
            }
        }

        // Max rounds
        IntStepperRow(
            label = "最大回合数上限（5–60 回合）",
            value = pack.victoryConfig.maxRounds,
            minVal = 8,
            maxVal = 60,
        ) { nextRounds ->
            onUpdatePack(pack.copy(victoryConfig = pack.victoryConfig.copy(maxRounds = nextRounds)))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (quick in listOf(20, 25, 30, 40)) {
                StudioChip("${quick}回合", pack.victoryConfig.maxRounds == quick, E3Colors.MintGreen) {
                    onUpdatePack(pack.copy(victoryConfig = pack.victoryConfig.copy(maxRounds = quick)))
                }
            }
        }

        // Milestone configuration
        when (val ms = pack.victoryConfig.milestone) {
            is MilestoneConfig.HeartToHeart -> {
                FormSectionLabel("2人分享心愿触发回合（点选开关）")
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    for (r in listOf(10, 15, 20, 25, 30)) {
                        val active = r in ms.rounds
                        StudioChip("第${r}回合", active, E3Colors.CoralRed) {
                            val next = if (active) (ms.rounds - r).sorted() else (ms.rounds + r).sorted()
                            if (next.isNotEmpty()) {
                                onUpdatePack(pack.copy(victoryConfig = pack.victoryConfig.copy(milestone = ms.copy(rounds = next))))
                            }
                        }
                    }
                }
            }
            is MilestoneConfig.HouseMeeting -> {
                IntStepperRow("室友例会间隔回合（每 N 回合递小纸条）", ms.intervalRounds, 3, 10) { next ->
                    onUpdatePack(pack.copy(victoryConfig = pack.victoryConfig.copy(milestone = ms.copy(intervalRounds = next))))
                }
                IntStepperRow("爱心代币数量（例会次数上限）", ms.heartTokens, 2, 8) { next ->
                    onUpdatePack(pack.copy(victoryConfig = pack.victoryConfig.copy(milestone = ms.copy(heartTokens = next))))
                }
            }
        }

        // Special Scenario Rules: Gifts / Car / Child
        HorizontalDivider(color = E3Colors.CardBorderSoft)
        val sr = pack.victoryConfig.specialRules
        FormSectionLabel("特色玩法机制（可自由组合开启）")
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            StudioChip("礼物规则", sr.enableGifts, E3Colors.GoldAccent) {
                val nextSr = sr.copy(enableGifts = !sr.enableGifts)
                onUpdatePack(pack.copy(victoryConfig = pack.victoryConfig.copy(specialRules = nextSr)))
            }
            StudioChip("搬家车打包", sr.enableCar, E3Colors.SkyBlue) {
                val nextSr = sr.copy(enableCar = !sr.enableCar)
                val nextHouse = if (!nextSr.enableCar) pack.initialHouse.copy(carCabin = emptyList(), carRoof = emptyList()) else pack.initialHouse
                onUpdatePack(pack.copy(initialHouse = nextHouse, victoryConfig = pack.victoryConfig.copy(specialRules = nextSr)))
            }
            StudioChip("孩童萌娃", sr.enableChild, E3Colors.CoralRed) {
                val enable = !sr.enableChild
                val nextSr = sr.copy(enableChild = enable)
                val nextHouse = pack.initialHouse.copy(
                    childRoom = if (enable) (pack.initialHouse.childRoom ?: RoomId.BEDROOM) else null
                )
                onUpdatePack(pack.copy(initialHouse = nextHouse, victoryConfig = pack.victoryConfig.copy(specialRules = nextSr)))
            }
        }
        if (sr.enableGifts) {
            Text(
                text = "• 礼物已开启：请在「初始装修」选中任意已摆家具标记为「礼物」，礼物不可撤走或替换，仅可挪去其他空房。",
                fontSize = 11.sp,
                color = E3Colors.MutedBrown,
            )
        }
        if (sr.enableCar) {
            IntStepperRow("车内空间容量（格）", sr.carCabinCapacity, 1, 4) { next ->
                onUpdatePack(pack.copy(victoryConfig = pack.victoryConfig.copy(specialRules = sr.copy(carCabinCapacity = next))))
            }
            IntStepperRow("车顶行李架容量（格）", sr.carRoofCapacity, 1, 4) { next ->
                onUpdatePack(pack.copy(victoryConfig = pack.victoryConfig.copy(specialRules = sr.copy(carRoofCapacity = next))))
            }
        }
        if (sr.enableChild) {
            IntStepperRow("小萌娃顺时针串门间隔（0 = 仅玩家带娃换房）", sr.childWanderInterval, 0, 6) { next ->
                onUpdatePack(pack.copy(victoryConfig = pack.victoryConfig.copy(specialRules = sr.copy(childWanderInterval = next))))
            }
        }

        HorizontalDivider(color = E3Colors.CardBorderSoft)

        // Allowed Actions
        FormSectionLabel("允许的玩家动作（关闭「添置家具」可制作迁居高难变体）")
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            val labels = mapOf(
                ActionKind.ADD to "添置家具",
                ActionKind.REMOVE to "撤走家具",
                ActionKind.SWAP to "更换家具",
                ActionKind.PAINT to "粉刷墙面",
                ActionKind.PASS to "满愿静观",
                ActionKind.MOVE_GIFT to "挪动礼物",
                ActionKind.LOAD_TO_CAR to "装车",
                ActionKind.UNLOAD_FROM_CAR to "卸车",
                ActionKind.MOVE_CHILD to "带娃换房",
            )
            for (action in ActionKind.entries) {
                val active = action in pack.victoryConfig.allowedActions
                StudioChip(labels[action] ?: action.name, active, E3Colors.MintGreen) {
                    val next = if (active) pack.victoryConfig.allowedActions - action else pack.victoryConfig.allowedActions + action
                    if (next.isNotEmpty()) {
                        onUpdatePack(pack.copy(victoryConfig = pack.victoryConfig.copy(allowedActions = next)))
                    }
                }
            }
        }
    }
}

@Composable
fun ShareAndPublishPanel(
    pack: LevelPackV1,
    validationReport: LevelValidationReport?,
    isValidating: Boolean,
    isPublishing: Boolean,
    publishedCode: String?,
    publishError: String?,
    onRunValidation: () -> Unit,
    onJumpToConflictCondition: (String) -> Unit,
    onViewSampleSolution: () -> Unit,
    onSaveToMyLevels: () -> Unit,
    onCreateOnlineRoom: () -> Unit,
    onCopyShareLink: () -> Unit,
    onPublishToCommunity: () -> Unit,
) {
    val passed = validationReport != null && validationReport.isSolvable && !validationReport.alreadySolvedAtStart
    val allConditionsById = remember(pack) {
        pack.players.flatMap { seat -> seat.conditions.map { it.id to (seat.roleName to it) } }.toMap()
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // Step 1: Solvability check card
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color.White, RoundedCornerShape(12.dp))
                .border(1.5.dp, E3Colors.CardBorder, RoundedCornerShape(12.dp))
                .padding(11.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("1. 自动验关与冲突检查", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = E3Colors.InkBrown)
                Button(
                    onClick = onRunValidation,
                    enabled = !isValidating,
                    colors = ButtonDefaults.buttonColors(containerColor = E3Colors.SkyBlue),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                    modifier = Modifier.height(32.dp),
                ) {
                    Text(if (isValidating) "验关中..." else "开始自动验关", fontSize = 11.5.sp)
                }
            }

            if (validationReport == null) {
                Text(
                    text = "在发布或联机开黑前，点击「开始自动验关」自动检查是否存在无法达成的冲突、开局即胜，并估算最少步数。",
                    fontSize = 11.5.sp,
                    color = E3Colors.MutedBrown,
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(if (passed) E3Colors.PositiveBg else E3Colors.ConflictBg, RoundedCornerShape(10.dp))
                        .border(1.5.dp, if (passed) E3Colors.PositiveGreen else E3Colors.ConflictRed, RoundedCornerShape(10.dp))
                        .padding(10.dp),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text(
                            text = if (passed) {
                                "✓ 验关通过！存在可行通关方案且非开局即胜 · 估算最少 ${validationReport.estimatedMinMoves} 步"
                            } else {
                                "× 尚未通过验关：请根据下方提示调整心愿或初始房屋"
                            },
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            color = if (passed) E3Colors.PositiveGreen else E3Colors.ConflictRed,
                        )
                        for (hint in validationReport.conflictHints) {
                            Text("• $hint", fontSize = 11.5.sp, color = E3Colors.InkBrown)
                        }
                        if (passed && validationReport.sampleSolution != null) {
                            OutlinedButton(
                                onClick = onViewSampleSolution,
                                colors = E3ButtonStyles.secondaryColors(),
                                border = E3ButtonStyles.secondaryBorder(true),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 5.dp),
                                modifier = Modifier.height(34.dp),
                            ) {
                                Text("在房屋画板查看参考通关方案", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                        if (!passed && validationReport.hardestConditionIds.isNotEmpty()) {
                            Text("点击疑似冲突条件，立即跳转高亮：", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = E3Colors.ConflictRed)
                            for (cid in validationReport.hardestConditionIds) {
                                val pair = allConditionsById[cid] ?: continue
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(Color.White)
                                        .border(1.dp, E3Colors.ConflictRed, RoundedCornerShape(8.dp))
                                        .clickable { onJumpToConflictCondition(cid) }
                                        .padding(horizontal = 8.dp, vertical = 6.dp),
                                ) {
                                    Text(
                                        text = "[${pair.first}] ${ConditionFormatterZh.format(pair.second)} · 点击定位",
                                        fontSize = 11.sp,
                                        color = E3Colors.InkBrown,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Step 2: Play & Share actions
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color.White, RoundedCornerShape(12.dp))
                .border(1.5.dp, E3Colors.CardBorder, RoundedCornerShape(12.dp))
                .padding(11.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("2. 立即开黑与链接分享", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = E3Colors.InkBrown)
            Button(
                onClick = onCreateOnlineRoom,
                enabled = passed,
                colors = ButtonDefaults.buttonColors(containerColor = E3Colors.CoralRed),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("立即创建联机房间并生成邀请链接", fontWeight = FontWeight.Bold, fontSize = 13.sp)
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = onSaveToMyLevels,
                    colors = E3ButtonStyles.secondaryColors(),
                    border = E3ButtonStyles.secondaryBorder(true),
                    modifier = Modifier.weight(1f),
                ) {
                    Text("保存到我的自制", fontSize = 12.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                }
                OutlinedButton(
                    onClick = onCopyShareLink,
                    enabled = passed,
                    colors = E3ButtonStyles.secondaryColors(),
                    border = E3ButtonStyles.secondaryBorder(passed),
                    modifier = Modifier.weight(1f),
                ) {
                    Text("复制关卡分享链接", fontSize = 12.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                }
            }
            if (!passed) {
                Text("提示：通过上方自动验关后，即可解锁联机开房、分享链接与社区发布。", fontSize = 11.sp, color = E3Colors.MutedBrown)
            }
        }

        // Step 3: Anonymous Community Plaza publishing
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(E3Colors.GoldBg, RoundedCornerShape(12.dp))
                .border(1.5.dp, E3Colors.GoldAccent, RoundedCornerShape(12.dp))
                .padding(11.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("3. 免登录发布到「社区关卡广场」", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = E3Colors.InkBrown)
            Text(
                text = "发布后生成 6 位公开关卡码（如 LV-8K2M），所有玩家可在大厅「社区广场」查看并开黑游玩；管理密钥自动保存在当前设备本地，无需注册账号。",
                fontSize = 11.5.sp,
                color = E3Colors.MutedBrown,
            )
            Button(
                onClick = onPublishToCommunity,
                enabled = passed && !isPublishing,
                colors = ButtonDefaults.buttonColors(containerColor = E3Colors.MintGreen),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(if (isPublishing) "发布并验关中..." else "公开发布到社区广场", fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
            }
            if (publishedCode != null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(E3Colors.PositiveBg, RoundedCornerShape(8.dp))
                        .border(1.dp, E3Colors.PositiveGreen, RoundedCornerShape(8.dp))
                        .padding(9.dp),
                ) {
                    Text(
                        text = "✓ 发布成功！公开关卡码：$publishedCode（已自动保存管理密钥，好友可直接在大厅社区广场搜索游玩）",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = E3Colors.PositiveGreen,
                    )
                }
            }
            if (publishError != null) {
                Text("× 发布失败：$publishError", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = E3Colors.ConflictRed)
            }
        }
    }
}
