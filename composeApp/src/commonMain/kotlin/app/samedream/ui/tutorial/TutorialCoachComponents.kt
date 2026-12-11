package app.samedream.ui.tutorial

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.samedream.core.engine.ProjectedPlayerView
import app.samedream.core.model.GamePhase
import app.samedream.core.model.PlayerAction
import app.samedream.ui.theme.E3ButtonStyles
import app.samedream.ui.theme.E3Colors

@Composable
fun TutorialLobbyBanner(
    completed: Boolean,
    isCompact: Boolean,
    onStartTutorial: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val bg = if (completed) E3Colors.PositiveBg else E3Colors.GoldBg
    val borderColor = if (completed) E3Colors.PositiveGreen else E3Colors.GoldAccent

    if (isCompact) {
        Column(
            modifier = modifier
                .fillMaxWidth()
                .background(bg, RoundedCornerShape(14.dp))
                .border(1.8.dp, borderColor, RoundedCornerShape(14.dp))
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(
                    modifier = Modifier
                        .background(if (completed) E3Colors.PositiveGreen else E3Colors.CoralRed, RoundedCornerShape(6.dp))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = if (completed) "已通关 ✓" else "新手必玩",
                        color = Color.White,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Text(
                    text = "新手互动教程（单人 + AI 助教）",
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = E3Colors.InkBrown,
                )
            }
            Text(
                text = "无需等好友！2 分钟亲手体验秘密心愿、悬停高亮、预览提交、行动评价与心愿分享。",
                fontSize = 11.5.sp,
                color = E3Colors.MutedBrown,
                lineHeight = 16.sp,
            )
            Button(
                onClick = onStartTutorial,
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (completed) E3Colors.MintGreen else E3Colors.CoralRed,
                ),
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(vertical = 8.dp),
            ) {
                Text(
                    text = if (completed) "再玩一次新手教程" else "立即开始 2 分钟互动教程",
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.5.sp,
                )
            }
        }
    } else {
        Row(
            modifier = modifier
                .fillMaxWidth()
                .background(bg, RoundedCornerShape(14.dp))
                .border(1.8.dp, borderColor, RoundedCornerShape(14.dp))
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(
                modifier = Modifier.weight(1f).padding(end = 14.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .background(if (completed) E3Colors.PositiveGreen else E3Colors.CoralRed, RoundedCornerShape(6.dp))
                            .padding(horizontal = 7.dp, vertical = 2.dp),
                    ) {
                        Text(
                            text = if (completed) "已通关 ✓" else "推荐首次游玩",
                            color = Color.White,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    Text(
                        text = "新手互动教程 · 单人搭档 AI 助教（2 分钟上手）",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = E3Colors.InkBrown,
                    )
                }
                Text(
                    text = "无需等待好友加入，立即进入实战教学：亲手体验秘密心愿、悬停高亮提示、先预览再提交、心动/皱眉推理与心愿分享。",
                    fontSize = 12.sp,
                    color = E3Colors.MutedBrown,
                )
            }
            Button(
                onClick = onStartTutorial,
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (completed) E3Colors.MintGreen else E3Colors.CoralRed,
                ),
                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 11.dp),
            ) {
                Text(
                    text = if (completed) "再玩一次教程" else "立即开始教程",
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}

private data class CoachStepInfo(
    val badge: String,
    val title: String,
    val body: String,
    val quickHighlightConditionId: String? = null,
)

@Composable
fun TutorialCoachBanner(
    view: ProjectedPlayerView,
    myPlayerId: String,
    previewAction: PlayerAction?,
    aiThinking: Boolean,
    isCompact: Boolean,
    onHighlightCondition: (String) -> Unit,
    onRestartTutorial: () -> Unit,
    onBackToLobby: () -> Unit,
    onOpenStudio: () -> Unit,
) {
    val me = view.players.firstOrNull { it.playerId == myPlayerId }
    val active = view.players.firstOrNull { it.seatIndex == view.activeSeatIndex }
    val isMyTurn = view.phase == GamePhase.PLAYING_ACTION && active?.playerId == myPlayerId
    val canGiveFeedback = view.phase == GamePhase.AWAITING_FEEDBACK &&
        active?.playerId != myPlayerId &&
        me?.hasSubmittedFeedback == false
    val firstUnsat = view.myConditions.firstOrNull { !it.isSatisfied }

    val info = when {
        view.phase == GamePhase.VICTORY -> CoachStepInfo(
            badge = "通关 ✓",
            title = "恭喜完成新手互动教程！",
            body = "你已掌握全部核心玩法：秘密心愿、悬停高亮、预览确认、心动/皱眉线索推理与心愿分享。快回大厅创建联机房邀请好友，或去关卡工坊自由出题吧！",
        )
        view.phase == GamePhase.DEFEAT -> CoachStepInfo(
            badge = "超时",
            title = "回合用完啦，再来一局！",
            body = "记住观察奶油助教的「心动/皱眉」和心愿分享公开的条件，点击下方即可一键重玩。",
        )
        view.phase == GamePhase.MILESTONE_SHARE -> CoachStepInfo(
            badge = "教学 5/6",
            title = "进入「心愿分享」：互相公开 1 条心愿",
            body = "当游戏进行到关键回合会触发心愿分享。请在右侧「已知心愿」点击一条你想公开给助教的条件，助教也会同步向你公开 TA 的一条心愿！",
        )
        aiThinking -> CoachStepInfo(
            badge = "助教回合",
            title = "奶油助教正在思考与行动...",
            body = "注意观察助教给你的评价（心动/皱眉/无感）和 TA 改动了哪个房间，这些都是推理 TA 秘密心愿的关键线索！",
        )
        canGiveFeedback -> CoachStepInfo(
            badge = "教学 3/6",
            title = "给奶油助教的行动打分（心动 / 皱眉 / 无感）",
            body = "看看「已知心愿」面板里你的心愿有没有「刚达成」或「刚被破坏」，然后点击下方「心动 / 皱眉 / 无感」诚实告诉助教你的感受！",
        )
        previewAction != null -> CoachStepInfo(
            badge = "教学 2/6",
            title = "改动预览：确认效果后提交",
            body = "每次点选刷墙或摆家具都会先在画板上预览效果，防止误触。满意的话请点击下方「确认提交」，提交后等待助教给出反应！",
        )
        isMyTurn && me?.isFulfilled == true -> CoachStepInfo(
            badge = "教学 6/6",
            title = "★ 你的心愿已全部达成！",
            body = "当你的全部心愿都变绿 ✓ 时，可以点击「满愿静观」把机会让给助教，或直接根据助教公开的心愿/之前的皱眉线索主动帮 TA 完成！",
        )
        isMyTurn && view.round == 1 -> CoachStepInfo(
            badge = "教学 1/6",
            title = "第一步：悬停看高亮，再把客厅刷成蓝色",
            body = "「已知心愿」只有你能看见。先将指针悬停（或轻点）心愿卡看画板高亮提示，再点击左下角「客厅」刷成【蓝】色墙（圆形符号）！",
            quickHighlightConditionId = firstUnsat?.conditionId,
        )
        else -> CoachStepInfo(
            badge = "教学 4/6",
            title = "继续推进你的剩余心愿，并留意助教线索",
            body = if (firstUnsat != null) {
                "当前待完成：「${firstUnsat.formattedTextZh}」。点击画板任意空槽位（虚线框）可添置【奇趣】风格家具；悬停心愿卡可随时高亮位置。"
            } else {
                "点击画板房间刷墙，或点击槽位添置/更换家具，与助教默契达成全员满愿！"
            },
            quickHighlightConditionId = firstUnsat?.conditionId,
        )
    }

    val bg = if (view.phase == GamePhase.VICTORY) E3Colors.PositiveBg else E3Colors.GoldBg
    val border = if (view.phase == GamePhase.VICTORY) E3Colors.PositiveGreen else E3Colors.GoldAccent

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(bg, RoundedCornerShape(10.dp))
            .border(1.5.dp, border, RoundedCornerShape(10.dp))
            .padding(horizontal = if (isCompact) 9.dp else 12.dp, vertical = if (isCompact) 7.dp else 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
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
                        .background(if (view.phase == GamePhase.VICTORY) E3Colors.PositiveGreen else E3Colors.CoralRed, RoundedCornerShape(6.dp))
                        .padding(horizontal = 6.dp, vertical = 1.dp),
                ) {
                    Text(info.badge, color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                }
                Text(
                    text = info.title,
                    fontSize = if (isCompact) 11.5.sp else 12.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = E3Colors.InkBrown,
                )
            }
            if (info.quickHighlightConditionId != null) {
                Text(
                    text = "试看高亮",
                    fontSize = if (isCompact) 11.sp else 12.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = Color.White,
                    modifier = Modifier
                        .clip(RoundedCornerShape(7.dp))
                        .background(E3Colors.SkyBlue)
                        .clickable { onHighlightCondition(info.quickHighlightConditionId) }
                        .padding(horizontal = 9.dp, vertical = 3.dp),
                )
            }
        }

        Text(
            text = info.body,
            fontSize = if (isCompact) 10.5.sp else 11.5.sp,
            lineHeight = if (isCompact) 14.5.sp else 16.sp,
            color = E3Colors.InkBrown,
        )

        if (view.phase == GamePhase.VICTORY || view.phase == GamePhase.DEFEAT) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 3.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = onBackToLobby,
                    colors = E3ButtonStyles.primaryColors(E3Colors.CoralRed),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 5.dp),
                    modifier = Modifier.height(34.dp),
                ) {
                    Text("回大厅去联机", fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    onClick = onOpenStudio,
                    colors = E3ButtonStyles.secondaryColors(),
                    border = E3ButtonStyles.secondaryBorder(true),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 5.dp),
                    modifier = Modifier.height(34.dp),
                ) {
                    Text("去关卡工坊", fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    onClick = onRestartTutorial,
                    colors = E3ButtonStyles.secondaryColors(),
                    border = E3ButtonStyles.secondaryBorder(true),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 5.dp),
                    modifier = Modifier.height(34.dp),
                ) {
                    Text("重玩教程", fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
