package app.samedream.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.samedream.core.level.*
import app.samedream.ui.studio.StudioChip
import app.samedream.ui.theme.E3ButtonStyles
import app.samedream.ui.theme.E3Colors

/**
 * Host configuration panel for generating a guaranteed-legal, guaranteed-solvable random level
 * right before creating an online room. Zero spoilers: only configures rule categories & difficulty.
 */
@Composable
fun RandomLevelConfigPanel(
    config: RandomLevelConfig,
    onConfigChange: (RandomLevelConfig) -> Unit,
    onOpenGeneratedInStudio: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Intro + Quick presets
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(E3Colors.GoldBg, RoundedCornerShape(10.dp))
                .border(1.2.dp, E3Colors.GoldAccent, RoundedCornerShape(10.dp))
                .padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "自选规则 · 即时生成 100% 可解随机关卡",
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = E3Colors.InkBrown,
                )
                Text(
                    text = "建房时按所选规则即时生成全新格局，不剧透任何秘密心愿。",
                    fontSize = 11.sp,
                    color = E3Colors.MutedBrown,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                SmallPresetPill("经典默认") {
                    onConfigChange(config.copy(enabledRules = RandomLevelConfig.defaultRules))
                }
                SmallPresetPill("全开挑战") {
                    onConfigChange(config.copy(enabledRules = RandomRuleCategory.entries.toSet()))
                }
            }
        }

        // Players & Difficulty row
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("对局人数", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = E3Colors.InkBrown)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (preset in RandomPlayerPreset.entries) {
                    StudioChip(
                        label = preset.zhLabel,
                        selected = config.playerPreset == preset,
                        activeColor = E3Colors.SkyBlue,
                        onClick = { onConfigChange(config.copy(playerPreset = preset)) },
                    )
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("心愿难度", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = E3Colors.InkBrown)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (diff in RandomDifficulty.entries) {
                    StudioChip(
                        label = "${diff.zhLabel}（${diff.conditionsPerPlayer}条/人 · ${diff.maxRounds}回合）",
                        selected = config.difficulty == diff,
                        activeColor = E3Colors.CoralRed,
                        onClick = { onConfigChange(config.copy(difficulty = diff)) },
                    )
                }
            }
        }

        // Rule categories by group
        for (group in RandomRuleGroup.entries) {
            val rulesInGroup = RandomRuleCategory.entries.filter { it.group == group }
            val accent = when (group) {
                RandomRuleGroup.BASIC -> E3Colors.MintGreen
                RandomRuleGroup.ADVANCED -> E3Colors.ComparePurple
                RandomRuleGroup.SPECIAL -> E3Colors.CoralRed
            }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "${group.zhLabel}（点选开关）",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = E3Colors.InkBrown,
                )
                // 2-column grid of clean rule toggle cards
                val rows = rulesInGroup.chunked(2)
                for (rowItems in rows) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        for (rule in rowItems) {
                            val checked = rule in config.enabledRules
                            RuleToggleCard(
                                rule = rule,
                                checked = checked,
                                accent = accent,
                                onToggle = {
                                    val next = if (checked) {
                                        if (config.enabledRules.size <= 1) config.enabledRules else config.enabledRules - rule
                                    } else {
                                        config.enabledRules + rule
                                    }
                                    onConfigChange(config.copy(enabledRules = next))
                                },
                                modifier = Modifier.weight(1f),
                            )
                        }
                        if (rowItems.size == 1) {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }

        // Contextual options for Car & Child special rules
        if (config.enableCar || config.enableChild) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(E3Colors.CreamBg, RoundedCornerShape(10.dp))
                    .border(1.dp, E3Colors.CardBorderSoft, RoundedCornerShape(10.dp))
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                Text("特色玩法细节设置", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = E3Colors.InkBrown)
                if (config.enableCar) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("搬家车模式：", fontSize = 11.5.sp, color = E3Colors.MutedBrown, fontWeight = FontWeight.SemiBold)
                        StudioChip("允许新购家具", !config.carDisableAdd, E3Colors.SkyBlue) {
                            onConfigChange(config.copy(carDisableAdd = false))
                        }
                        StudioChip("禁止新购（纯打包）", config.carDisableAdd, E3Colors.CoralRed) {
                            onConfigChange(config.copy(carDisableAdd = true))
                        }
                    }
                }
                if (config.enableChild) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("萌娃串门：", fontSize = 11.5.sp, color = E3Colors.MutedBrown, fontWeight = FontWeight.SemiBold)
                        StudioChip("每4回合自动串门", config.childWanderInterval > 0, E3Colors.CoralRed) {
                            onConfigChange(config.copy(childWanderInterval = 4))
                        }
                        StudioChip("仅手动带娃换房", config.childWanderInterval == 0, E3Colors.SkyBlue) {
                            onConfigChange(config.copy(childWanderInterval = 0))
                        }
                    }
                }
            }
        }

        // Bottom guarantee + optional open-in-studio
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "✓ 已开启 ${config.enabledRules.size} 项规则 · 必合法必有解",
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Bold,
                color = E3Colors.PositiveGreen,
                modifier = Modifier.weight(1f),
            )
            OutlinedButton(
                onClick = onOpenGeneratedInStudio,
                colors = E3ButtonStyles.secondaryColors(),
                border = E3ButtonStyles.secondaryBorder(true),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                modifier = Modifier.height(32.dp),
            ) {
                Text("生成并进工坊查看", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
            }
        }
    }
}

@Composable
private fun RuleToggleCard(
    rule: RandomRuleCategory,
    checked: Boolean,
    accent: Color,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (checked) accent.copy(alpha = 0.13f) else E3Colors.CreamBg)
            .border(
                width = if (checked) 1.8.dp else 1.dp,
                color = if (checked) accent else E3Colors.CardBorderSoft,
                shape = RoundedCornerShape(10.dp),
            )
            .clickable(onClick = onToggle)
            .padding(horizontal = 9.dp, vertical = 7.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(16.dp)
                    .background(if (checked) accent else Color.White, RoundedCornerShape(4.dp))
                    .border(1.2.dp, if (checked) accent else E3Colors.ButtonBorderStrong, RoundedCornerShape(4.dp)),
                contentAlignment = Alignment.Center,
            ) {
                if (checked) {
                    Text("✓", fontSize = 10.sp, fontWeight = FontWeight.Black, color = Color.White)
                }
            }
            Text(
                text = rule.zhLabel,
                fontSize = 12.sp,
                fontWeight = FontWeight.ExtraBold,
                color = E3Colors.InkBrown,
                maxLines = 1,
                softWrap = false,
            )
        }
        Text(
            text = rule.shortDesc,
            fontSize = 10.5.sp,
            lineHeight = 14.sp,
            color = E3Colors.MutedBrown,
            maxLines = 2,
        )
    }
}

@Composable
private fun SmallPresetPill(label: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(7.dp))
            .background(Color.White)
            .border(1.dp, E3Colors.ButtonBorderStrong, RoundedCornerShape(7.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 4.dp),
    ) {
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            color = E3Colors.InkBrown,
            maxLines = 1,
            softWrap = false,
        )
    }
}
