package app.samedream.ui.board

import androidx.compose.animation.core.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.samedream.core.model.ReactionType
import app.samedream.ui.assets.E3Assets
import app.samedream.ui.session.FloatingEmoteEvent
import app.samedream.ui.session.ReactionBurstEvent
import app.samedream.ui.theme.E3Colors
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.imageResource
import kotlin.math.roundToInt

/**
 * Dual-channel live visual feedback overlay floating over the HouseBoard (non-blocking):
 * 1) Casual Waiting Emotes -> soft translucent pill Danmaku drifting across 3 upper lanes.
 * 2) Post-Action Reactions (心动 / 皱眉 / 无感) -> bold, high-contrast tabletop stamp banner
 *    with spring pop-in, large pixel reaction icon, and unmistakable color-coded framing.
 */
@Composable
fun GameBoardFeedbackOverlay(
    emoteFeed: List<FloatingEmoteEvent>,
    reactionBurst: ReactionBurstEvent?,
    compact: Boolean,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val widthPx = constraints.maxWidth.toFloat().coerceAtLeast(300f)

        // Channel 1: Floating Danmaku Speech Bubbles (upper 3 lanes)
        for (event in emoteFeed) {
            key(event.id) {
                FloatingEmoteDanmakuBubble(
                    event = event,
                    containerWidthPx = widthPx,
                    compact = compact,
                )
            }
        }

        // Channel 2: Prominent Post-Action Reaction Feedback Showcase (distinct stamp card)
        if (reactionBurst != null) {
            key(reactionBurst.id) {
                ReactionShowcaseCard(
                    burst = reactionBurst,
                    compact = compact,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(
                            horizontal = if (compact) 8.dp else 18.dp,
                            vertical = if (compact) 8.dp else 16.dp,
                        ),
                )
            }
        }
    }
}

@Composable
private fun FloatingEmoteDanmakuBubble(
    event: FloatingEmoteEvent,
    containerWidthPx: Float,
    compact: Boolean,
) {
    val progress = remember(event.id) { Animatable(0f) }
    LaunchedEffect(event.id) {
        progress.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 4_000, easing = LinearEasing),
        )
    }

    val p = progress.value
    val alphaVal = when {
        p < 0.08f -> p / 0.08f
        p > 0.85f -> ((1f - p) / 0.15f).coerceIn(0f, 1f)
        else -> 1f
    }
    // Glide smoothly from right edge across to left edge
    val xPx = ((1.02f - p * 1.25f) * containerWidthPx).roundToInt()
    val laneTopDp = if (compact) (6 + event.lane * 30).dp else (12 + event.lane * 38).dp

    Box(
        modifier = Modifier
            .padding(top = laneTopDp)
            .offset { IntOffset(xPx, 0) }
            .alpha(alphaVal),
    ) {
        Surface(
            shape = RoundedCornerShape(999.dp),
            color = Color(0xECFFFDF8),
            shadowElevation = 4.dp,
            modifier = Modifier.border(1.4.dp, E3Colors.CardBorder, RoundedCornerShape(999.dp)),
        ) {
            Row(
                modifier = Modifier.padding(
                    horizontal = if (compact) 8.dp else 11.dp,
                    vertical = if (compact) 4.dp else 5.dp,
                ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Image(
                    bitmap = imageResource(E3Assets.emote(event.emote)),
                    contentDescription = event.emote.zhLabel,
                    filterQuality = FilterQuality.None,
                    modifier = Modifier.size(if (compact) 16.dp else 20.dp),
                )
                Text(
                    text = event.nickname,
                    fontSize = if (compact) 10.5.sp else 12.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = E3Colors.CoralRed,
                    maxLines = 1,
                    softWrap = false,
                )
                Text(
                    text = "· ${event.emote.zhLabel}",
                    fontSize = if (compact) 10.5.sp else 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = E3Colors.InkBrown,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}

@Composable
private fun ReactionShowcaseCard(
    burst: ReactionBurstEvent,
    compact: Boolean,
    modifier: Modifier = Modifier,
) {
    val scaleAnim = remember(burst.id) { Animatable(0.76f) }
    val alphaAnim = remember(burst.id) { Animatable(0f) }

    LaunchedEffect(burst.id) {
        alphaAnim.animateTo(1f, tween(160))
    }
    LaunchedEffect(burst.id) {
        scaleAnim.animateTo(
            targetValue = 1f,
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioMediumBouncy,
                stiffness = Spring.StiffnessMedium,
            ),
        )
        delay(2_900)
        alphaAnim.animateTo(0f, tween(450))
    }

    // Accent palette reflects the dominant reaction (LOVE > FROWN > NEUTRAL)
    val dominant = when {
        burst.items.any { it.reaction == ReactionType.FROWN } && burst.items.none { it.reaction == ReactionType.LOVE } -> ReactionType.FROWN
        burst.items.any { it.reaction == ReactionType.LOVE } -> ReactionType.LOVE
        else -> ReactionType.NEUTRAL
    }
    val (borderColor, bgColor, headerBg) = when (dominant) {
        ReactionType.LOVE -> Triple(Color(0xFFD94A4A), Color(0xF8FFF2F0), Color(0xFFD94A4A))
        ReactionType.FROWN -> Triple(Color(0xFF2B6CB0), Color(0xF8EEF6FF), Color(0xFF2B6CB0))
        ReactionType.NEUTRAL -> Triple(Color(0xFF8C725E), Color(0xF8FBF6EF), Color(0xFF8C725E))
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = bgColor,
        shadowElevation = 12.dp,
        modifier = modifier
            .scale(scaleAnim.value)
            .alpha(alphaAnim.value)
            .widthIn(min = if (compact) 230.dp else 320.dp, max = if (compact) 340.dp else 500.dp)
            .border(3.dp, borderColor, RoundedCornerShape(16.dp)),
    ) {
        Column(
            modifier = Modifier.padding(bottom = if (compact) 8.dp else 11.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 8.dp),
        ) {
            // Bold colored header strip distinguishing Reaction Evaluation from casual emotes
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(headerBg)
                    .padding(horizontal = if (compact) 10.dp else 14.dp, vertical = if (compact) 4.dp else 5.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "★ 行动评价反馈",
                    fontSize = if (compact) 10.5.sp else 12.sp,
                    fontWeight = FontWeight.Black,
                    color = Color.White,
                    maxLines = 1,
                    softWrap = false,
                )
                Text(
                    text = "${burst.actorName}：${burst.actionSummary}",
                    fontSize = if (compact) 10.sp else 11.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xEEFFFDF8),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }

            // Large expressive reaction badges for each responder
            Row(
                modifier = Modifier.padding(horizontal = if (compact) 10.dp else 16.dp),
                horizontalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                for (item in burst.items) {
                    val (pillBg, pillBorder, labelColor, verb) = when (item.reaction) {
                        ReactionType.LOVE -> Quad(Color(0xFFFFE2DF), Color(0xFFD94A4A), Color(0xFFB32626), "非常心动！")
                        ReactionType.FROWN -> Quad(Color(0xFFDCEEFF), Color(0xFF2B6CB0), Color(0xFF1D4E89), "不太满意...")
                        ReactionType.NEUTRAL -> Quad(Color(0xFFF0E6DA), Color(0xFF8C725E), Color(0xFF5C4332), "表示无感")
                    }
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(pillBg)
                            .border(2.dp, pillBorder, RoundedCornerShape(12.dp))
                            .padding(
                                horizontal = if (compact) 9.dp else 13.dp,
                                vertical = if (compact) 5.dp else 7.dp,
                            ),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 9.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(if (compact) 30.dp else 40.dp)
                                .background(Color.White, CircleShape)
                                .border(1.5.dp, pillBorder, CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Image(
                                bitmap = imageResource(E3Assets.reaction(item.reaction)),
                                contentDescription = item.reaction.zhLabel,
                                filterQuality = FilterQuality.None,
                                modifier = Modifier.size(if (compact) 24.dp else 32.dp),
                            )
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                            Text(
                                text = item.responderName,
                                fontSize = if (compact) 10.5.sp else 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = E3Colors.InkBrown,
                                maxLines = 1,
                                softWrap = false,
                            )
                            Text(
                                text = "${item.reaction.zhLabel} · $verb",
                                fontSize = if (compact) 12.5.sp else 15.sp,
                                fontWeight = FontWeight.Black,
                                color = labelColor,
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

private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
