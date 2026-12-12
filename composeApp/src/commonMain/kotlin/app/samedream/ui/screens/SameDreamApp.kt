package app.samedream.ui.screens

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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.samedream.core.condition.*
import app.samedream.core.engine.ProjectedPlayerView
import app.samedream.core.level.BuiltInLevels
import app.samedream.core.level.LevelCodec
import app.samedream.core.level.LevelPackV1
import app.samedream.core.level.RandomLevelConfig
import app.samedream.core.level.RandomLevelGenerator
import app.samedream.core.model.*
import app.samedream.protocol.CommunityLevelSummary
import app.samedream.protocol.GlobalStats
import app.samedream.ui.assets.E3Assets
import app.samedream.ui.board.GameBoardFeedbackOverlay
import app.samedream.ui.board.HouseBoard
import app.samedream.ui.board.MovingCarBar
import app.samedream.ui.components.DraggedFurnitureGhostOverlay
import app.samedream.ui.components.FurnitureCatalogDialog
import app.samedream.ui.components.RandomLevelConfigPanel
import app.samedream.ui.components.TabletopFurnitureSupplyPanel
import app.samedream.ui.platform.ShareLinkCodec
import app.samedream.ui.platform.buildAgentGuideUrl
import app.samedream.ui.platform.buildAgentInviteUrl
import app.samedream.ui.platform.buildInviteUrl
import app.samedream.ui.platform.copyTextToClipboard
import app.samedream.ui.platform.defaultServerBaseUrl
import app.samedream.ui.platform.openExternalUrl
import app.samedream.ui.session.CommunityLevelClient
import app.samedream.ui.session.FloatingEmoteEvent
import app.samedream.ui.session.GameSessionController
import app.samedream.ui.session.ReactionBurstEvent
import app.samedream.ui.session.isTutorialCompletedLocally
import app.samedream.ui.studio.StudioChip
import app.samedream.ui.studio.StudioStorage
import app.samedream.ui.studio.VisualLevelStudioScreen
import app.samedream.ui.theme.ColorSymbolIcon
import app.samedream.ui.theme.ColorSymbolLegendBar
import app.samedream.ui.theme.E3ButtonStyles
import app.samedream.ui.theme.E3Colors
import app.samedream.ui.theme.SameDreamTheme
import app.samedream.ui.tutorial.TutorialCoachBanner
import app.samedream.ui.tutorial.TutorialLobbyBanner
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.imageResource

private enum class AppPage {
    LOBBY,
    PLAY,
    STUDIO_IMPORT,
    ABOUT,
}

private enum class InfoTab(val label: String) {
    WISHES("已知心愿"),
    HISTORY("回溯日志"),
    SCRATCHPAD("推理草稿"),
}

private enum class LevelSourceTab(val label: String) {
    OFFICIAL("官方经典"),
    RANDOM("随机关卡"),
    MY_CUSTOM("我的自制"),
    COMMUNITY("社区广场"),
}

@Composable
fun SameDreamApp(
    initialJoinRoomCode: String? = null,
    initialImportPayload: String? = null,
    initialCommunityLevelCode: String? = null,
) {
    SameDreamTheme {
        val scope = rememberCoroutineScope()
        val controller = remember { GameSessionController(scope) }
        val communityClient = remember { CommunityLevelClient() }
        val session by controller.state.collectAsState()

        var page by remember { mutableStateOf(AppPage.LOBBY) }
        var myCustomLevels by remember { mutableStateOf(StudioStorage.loadSavedLevels()) }
        var tutorialCompleted by remember { mutableStateOf(isTutorialCompletedLocally()) }
        var communityLevels by remember { mutableStateOf<List<CommunityLevelSummary>>(emptyList()) }
        var isLoadingCommunity by remember { mutableStateOf(false) }
        var globalStats by remember { mutableStateOf<GlobalStats?>(null) }
        var hasRecordedPv by remember { mutableStateOf(false) }
        var lobbyNotice by remember { mutableStateOf<String?>(null) }

        var selectedLevel by remember { mutableStateOf(BuiltInLevels.all.first()) }
        var levelSourceTab by remember { mutableStateOf(LevelSourceTab.OFFICIAL) }
        var randomConfig by remember { mutableStateOf(RandomLevelConfig()) }
        var studioSeedLevel by remember { mutableStateOf(BuiltInLevels.all.first()) }
        var nickname by remember { mutableStateOf("奶油猫室友") }
        var serverUrl by remember { mutableStateOf(defaultServerBaseUrl()) }
        var joinCodeInput by remember { mutableStateOf(initialJoinRoomCode ?: "") }

        fun refreshCommunity() {
            isLoadingCommunity = true
            scope.launch {
                communityClient.listCommunityLevels(serverUrl).onSuccess { list ->
                    communityLevels = list
                }
                isLoadingCommunity = false
            }
        }

        fun refreshStats() {
            scope.launch {
                communityClient.getGlobalStats(serverUrl).onSuccess { stats ->
                    globalStats = stats
                }
            }
        }

        LaunchedEffect(serverUrl) {
            refreshCommunity()
            if (!hasRecordedPv) {
                hasRecordedPv = true
                communityClient.recordStatsEvent(serverUrl, "pv")
                    .onSuccess { globalStats = it }
                    .onFailure {
                        communityClient.getGlobalStats(serverUrl).onSuccess { globalStats = it }
                    }
            } else {
                refreshStats()
            }
        }

        LaunchedEffect(initialImportPayload, initialCommunityLevelCode) {
            if (!initialImportPayload.isNullOrBlank()) {
                ShareLinkCodec.decodeLevel(initialImportPayload)
                    .onSuccess { imported ->
                        myCustomLevels = StudioStorage.saveCustomLevel(imported)
                        selectedLevel = imported
                        studioSeedLevel = imported
                        lobbyNotice = "✓ 已从分享链接导入关卡「${imported.meta.title}」！可直接建房开黑，或进入可视化关卡工坊编辑。"
                    }
                    .onFailure { err ->
                        lobbyNotice = "× 分享链接解析失败：${err.message ?: "链接已损坏"}"
                    }
            } else if (!initialCommunityLevelCode.isNullOrBlank()) {
                communityClient.getCommunityLevel(serverUrl, initialCommunityLevelCode)
                    .onSuccess { loaded ->
                        myCustomLevels = StudioStorage.saveCustomLevel(loaded)
                        selectedLevel = loaded
                        studioSeedLevel = loaded
                        lobbyNotice = "✓ 已加载社区关卡「${loaded.meta.title}」($initialCommunityLevelCode)！"
                    }
                    .onFailure { err ->
                        lobbyNotice = "× 加载社区关卡失败：${err.message ?: "未找到"}"
                    }
            }
        }

        LaunchedEffect(session.view) {
            if (session.view != null) page = AppPage.PLAY
            if (session.isTutorial && session.view?.phase == GamePhase.VICTORY) {
                tutorialCompleted = true
            }
        }

        Surface(
            modifier = Modifier.fillMaxSize(),
            color = E3Colors.CreamBg,
        ) {
            when (page) {
                AppPage.LOBBY -> LobbyScreen(
                    tutorialCompleted = tutorialCompleted,
                    globalStats = globalStats,
                    officialLevels = BuiltInLevels.all,
                    myCustomLevels = myCustomLevels,
                    communityLevels = communityLevels,
                    isLoadingCommunity = isLoadingCommunity,
                    selectedLevel = selectedLevel,
                    sourceTab = levelSourceTab,
                    randomConfig = randomConfig,
                    nickname = nickname,
                    serverUrl = serverUrl,
                    joinCode = joinCodeInput,
                    errorBanner = session.errorBanner,
                    noticeBanner = lobbyNotice,
                    isConnecting = session.isConnecting,
                    onStartTutorial = {
                        scope.launch {
                            communityClient.recordStatsEvent(serverUrl, "tutorial_match")
                                .onSuccess { globalStats = it }
                        }
                        controller.startInteractiveTutorial(nickname)
                    },
                    onNicknameChange = { nickname = it },
                    onServerUrlChange = { serverUrl = it },
                    onJoinCodeChange = { joinCodeInput = it.uppercase() },
                    onSourceTabChange = { levelSourceTab = it },
                    onRandomConfigChange = { randomConfig = it },
                    onSelectLevel = { selectedLevel = it },
                    onDeleteCustomLevel = { levelId ->
                        myCustomLevels = StudioStorage.deleteCustomLevel(levelId)
                        if (selectedLevel.meta.levelId == levelId) {
                            selectedLevel = BuiltInLevels.all.first()
                        }
                    },
                    onRefreshCommunity = { refreshCommunity() },
                    onLoadCommunityLevel = { code ->
                        scope.launch {
                            communityClient.getCommunityLevel(serverUrl, code)
                                .onSuccess { loaded ->
                                    selectedLevel = loaded
                                    lobbyNotice = "✓ 已选中社区关卡「${loaded.meta.title}」($code)，点击右侧即可建房开黑！"
                                }
                                .onFailure { err ->
                                    lobbyNotice = "× 无法加载社区关卡 $code：${err.message ?: "不存在"}"
                                }
                        }
                    },
                    onCreateOnline = {
                        val levelToPlay = if (levelSourceTab == LevelSourceTab.RANDOM) {
                            val generated = RandomLevelGenerator.generate(randomConfig, author = nickname)
                            selectedLevel = generated.level
                            generated.level
                        } else {
                            selectedLevel
                        }
                        controller.createOnlineRoom(serverUrl, nickname, levelToPlay)
                    },
                    onJoinOnline = { controller.joinOnlineRoom(serverUrl, joinCodeInput, nickname) },
                    onOpenStudio = { seed ->
                        studioSeedLevel = seed
                        StudioStorage.saveDraft(seed)
                        page = AppPage.STUDIO_IMPORT
                    },
                    onOpenRandomInStudio = {
                        val generated = RandomLevelGenerator.generate(randomConfig, author = nickname)
                        studioSeedLevel = generated.level
                        StudioStorage.saveDraft(generated.level)
                        page = AppPage.STUDIO_IMPORT
                    },
                    onOpenAbout = { page = AppPage.ABOUT },
                    onDismissNotice = { lobbyNotice = null },
                )

                AppPage.ABOUT -> AboutScreen(
                    globalStats = globalStats,
                    onBack = {
                        page = AppPage.LOBBY
                        refreshStats()
                    },
                )

                AppPage.STUDIO_IMPORT -> VisualLevelStudioScreen(
                    seedLevel = studioSeedLevel,
                    authorDefaultNickname = nickname,
                    serverBaseUrl = serverUrl,
                    onBack = { page = AppPage.LOBBY },
                    onSaveToMyLevels = { saved ->
                        myCustomLevels = StudioStorage.saveCustomLevel(saved)
                        selectedLevel = saved
                    },
                    onCreateOnlineRoom = { created ->
                        myCustomLevels = StudioStorage.saveCustomLevel(created)
                        selectedLevel = created
                        controller.createOnlineRoom(serverUrl, nickname, created)
                    },
                    onPublishedCommunityLevel = { refreshCommunity() },
                )

                AppPage.PLAY -> {
                    val view = session.view
                    if (view == null) {
                        page = AppPage.LOBBY
                    } else {
                        GamePlayScreen(
                            myPlayerId = session.myPlayerId,
                            view = view,
                            isTutorial = session.isTutorial,
                            aiThinking = session.aiThinking,
                            previewAction = session.previewAction,
                            errorBanner = session.errorBanner,
                            infoBanner = session.infoBanner,
                            emoteFeed = session.emoteFeed,
                            reactionBurst = session.reactionBurst,
                            onBackToLobby = {
                                tutorialCompleted = isTutorialCompletedLocally()
                                controller.disconnect()
                                page = AppPage.LOBBY
                                refreshStats()
                            },
                            onRestartTutorial = {
                                scope.launch {
                                    communityClient.recordStatsEvent(serverUrl, "tutorial_match")
                                        .onSuccess { globalStats = it }
                                }
                                controller.startInteractiveTutorial(nickname)
                            },
                            onOpenStudioFromTutorial = {
                                tutorialCompleted = isTutorialCompletedLocally()
                                controller.disconnect()
                                page = AppPage.STUDIO_IMPORT
                            },
                            onCopyInviteLink = { code ->
                                val link = buildInviteUrl(code)
                                copyTextToClipboard(link)
                                controller.showInfo("已复制邀请链接：$link")
                            },
                            onCopyAgentInviteLink = { code ->
                                val link = buildAgentInviteUrl(code)
                                copyTextToClipboard(link)
                                controller.showInfo("已复制 AI 邀请链接：$link（发给任意 AI 即可直接加入本局）")
                            },
                            onStartOnlineMatch = controller::startOnlineMatch,
                            onSetPreviewAction = controller::setPreviewAction,
                            onConfirmPreviewAction = controller::confirmPreviewAction,
                            onPass = { controller.submitAction(PlayerAction.Pass) },
                            onSubmitFeedback = controller::submitFeedback,
                            onSubmitMilestoneShare = controller::submitMilestoneShare,
                            onSendEmote = controller::sendEmote,
                            onClearBanners = controller::clearBanners,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LobbyScreen(
    tutorialCompleted: Boolean,
    globalStats: GlobalStats?,
    officialLevels: List<LevelPackV1>,
    myCustomLevels: List<LevelPackV1>,
    communityLevels: List<CommunityLevelSummary>,
    isLoadingCommunity: Boolean,
    selectedLevel: LevelPackV1,
    sourceTab: LevelSourceTab,
    randomConfig: RandomLevelConfig,
    nickname: String,
    serverUrl: String,
    joinCode: String,
    errorBanner: String?,
    noticeBanner: String?,
    isConnecting: Boolean,
    onStartTutorial: () -> Unit,
    onNicknameChange: (String) -> Unit,
    onServerUrlChange: (String) -> Unit,
    onJoinCodeChange: (String) -> Unit,
    onSourceTabChange: (LevelSourceTab) -> Unit,
    onRandomConfigChange: (RandomLevelConfig) -> Unit,
    onSelectLevel: (LevelPackV1) -> Unit,
    onDeleteCustomLevel: (String) -> Unit,
    onRefreshCommunity: () -> Unit,
    onLoadCommunityLevel: (String) -> Unit,
    onCreateOnline: () -> Unit,
    onJoinOnline: () -> Unit,
    onOpenStudio: (LevelPackV1) -> Unit,
    onOpenRandomInStudio: () -> Unit,
    onOpenAbout: () -> Unit,
    onDismissNotice: () -> Unit,
) {
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isWide = maxWidth >= 760.dp

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = if (isWide) 24.dp else 14.dp, vertical = if (isWide) 24.dp else 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = "同梦 · Same Dream",
                fontSize = if (isWide) 32.sp else 24.sp,
                fontWeight = FontWeight.ExtraBold,
                color = E3Colors.InkBrown,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "奶油粉彩像素风 · 免注册在线协作装修推理 · 支持自由创作与社区关卡广场",
                fontSize = if (isWide) 13.sp else 11.5.sp,
                color = E3Colors.MutedBrown,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(if (isWide) 10.dp else 8.dp))
            GlobalStatsStrip(
                stats = globalStats,
                isCompact = !isWide,
                modifier = Modifier.widthIn(max = 1040.dp),
            )
            Spacer(Modifier.height(if (isWide) 14.dp else 10.dp))

            TutorialLobbyBanner(
                completed = tutorialCompleted,
                isCompact = !isWide,
                onStartTutorial = onStartTutorial,
                modifier = Modifier.widthIn(max = 1040.dp),
            )
            Spacer(Modifier.height(if (isWide) 14.dp else 10.dp))

            if (noticeBanner != null) {
                Row(
                    modifier = Modifier
                        .widthIn(max = 1040.dp)
                        .fillMaxWidth()
                        .background(E3Colors.PositiveBg, RoundedCornerShape(12.dp))
                        .border(1.5.dp, E3Colors.PositiveGreen, RoundedCornerShape(12.dp))
                        .padding(10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(noticeBanner, color = E3Colors.InkBrown, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    Text("关闭", color = E3Colors.MutedBrown, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clickable(onClick = onDismissNotice).padding(start = 8.dp))
                }
                Spacer(Modifier.height(10.dp))
            }

            if (errorBanner != null) {
                Box(
                    modifier = Modifier
                        .widthIn(max = 1040.dp)
                        .fillMaxWidth()
                        .background(E3Colors.ConflictBg, RoundedCornerShape(12.dp))
                        .border(1.5.dp, E3Colors.ConflictRed, RoundedCornerShape(12.dp))
                        .padding(12.dp),
                ) {
                    Text(errorBanner, color = E3Colors.ConflictRed, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
                Spacer(Modifier.height(12.dp))
            }

            if (isWide) {
                Row(
                    modifier = Modifier.widthIn(max = 1040.dp).fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(18.dp),
                ) {
                    LevelPickerCard(
                        officialLevels = officialLevels,
                        myCustomLevels = myCustomLevels,
                        communityLevels = communityLevels,
                        isLoadingCommunity = isLoadingCommunity,
                        selectedLevel = selectedLevel,
                        sourceTab = sourceTab,
                        randomConfig = randomConfig,
                        isCompact = false,
                        onSourceTabChange = onSourceTabChange,
                        onRandomConfigChange = onRandomConfigChange,
                        onSelectLevel = onSelectLevel,
                        onDeleteCustomLevel = onDeleteCustomLevel,
                        onRefreshCommunity = onRefreshCommunity,
                        onLoadCommunityLevel = onLoadCommunityLevel,
                        onOpenStudio = onOpenStudio,
                        onOpenRandomInStudio = onOpenRandomInStudio,
                        modifier = Modifier.weight(1.25f),
                    )
                    OnlineRoomCard(
                        selectedLevel = selectedLevel,
                        isRandomMode = sourceTab == LevelSourceTab.RANDOM,
                        randomConfig = randomConfig,
                        nickname = nickname,
                        serverUrl = serverUrl,
                        joinCode = joinCode,
                        isConnecting = isConnecting,
                        onNicknameChange = onNicknameChange,
                        onServerUrlChange = onServerUrlChange,
                        onJoinCodeChange = onJoinCodeChange,
                        onCreateOnline = onCreateOnline,
                        onJoinOnline = onJoinOnline,
                        modifier = Modifier.weight(1f),
                    )
                }
            } else {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    OnlineRoomCard(
                        selectedLevel = selectedLevel,
                        isRandomMode = sourceTab == LevelSourceTab.RANDOM,
                        randomConfig = randomConfig,
                        nickname = nickname,
                        serverUrl = serverUrl,
                        joinCode = joinCode,
                        isConnecting = isConnecting,
                        onNicknameChange = onNicknameChange,
                        onServerUrlChange = onServerUrlChange,
                        onJoinCodeChange = onJoinCodeChange,
                        onCreateOnline = onCreateOnline,
                        onJoinOnline = onJoinOnline,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    LevelPickerCard(
                        officialLevels = officialLevels,
                        myCustomLevels = myCustomLevels,
                        communityLevels = communityLevels,
                        isLoadingCommunity = isLoadingCommunity,
                        selectedLevel = selectedLevel,
                        sourceTab = sourceTab,
                        randomConfig = randomConfig,
                        isCompact = true,
                        onSourceTabChange = onSourceTabChange,
                        onRandomConfigChange = onRandomConfigChange,
                        onSelectLevel = onSelectLevel,
                        onDeleteCustomLevel = onDeleteCustomLevel,
                        onRefreshCommunity = onRefreshCommunity,
                        onLoadCommunityLevel = onLoadCommunityLevel,
                        onOpenStudio = onOpenStudio,
                        onOpenRandomInStudio = onOpenRandomInStudio,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            Spacer(Modifier.height(if (isWide) 20.dp else 14.dp))
            Row(
                modifier = Modifier
                    .widthIn(max = 1040.dp)
                    .fillMaxWidth()
                    .background(E3Colors.CardSurface, RoundedCornerShape(12.dp))
                    .border(1.2.dp, E3Colors.CardBorder, RoundedCornerShape(12.dp))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "开源协议：CC BY-SA 4.0（知识共享 署名-相同方式共享 4.0 国际许可协议）",
                    fontSize = if (isWide) 11.5.sp else 10.5.sp,
                    color = E3Colors.MutedBrown,
                    modifier = Modifier
                        .weight(1f)
                        .clickable { openExternalUrl("https://creativecommons.org/licenses/by-sa/4.0/deed.zh-hans") }
                        .padding(end = 10.dp),
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedButton(
                        onClick = { openExternalUrl("https://github.com/BryanSer/SameDream") },
                        colors = E3ButtonStyles.secondaryColors(),
                        border = E3ButtonStyles.secondaryBorder(true),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = Modifier.height(30.dp),
                    ) {
                        Text("GitHub", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                    }
                    OutlinedButton(
                        onClick = { openExternalUrl(buildAgentGuideUrl()) },
                        colors = E3ButtonStyles.secondaryColors(),
                        border = E3ButtonStyles.secondaryBorder(true),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = Modifier.height(30.dp),
                    ) {
                        Text("AI 联机接入", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                    }
                    OutlinedButton(
                        onClick = { openExternalUrl("https://creativecommons.org/licenses/by-sa/4.0/deed.zh-hans") },
                        colors = E3ButtonStyles.secondaryColors(),
                        border = E3ButtonStyles.secondaryBorder(true),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = Modifier.height(30.dp),
                    ) {
                        Text("查看协议", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                    }
                    Button(
                        onClick = onOpenAbout,
                        colors = E3ButtonStyles.primaryColors(E3Colors.SkyBlue),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                        modifier = Modifier.height(30.dp),
                    ) {
                        Text("关于本项目", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                    }
                }
            }
        }
    }
}

@Composable
private fun GlobalStatsStrip(
    stats: GlobalStats?,
    isCompact: Boolean,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(if (isCompact) 6.dp else 10.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GlobalStatPill(
            label = "网站访问 (PV)",
            value = stats?.pageViews?.let(::formatStatCount) ?: "—",
            accentColor = E3Colors.SkyBlue,
            isCompact = isCompact,
            modifier = if (isCompact) Modifier.weight(1f) else Modifier,
        )
        GlobalStatPill(
            label = "游戏对局",
            value = stats?.totalMatches?.let(::formatStatCount) ?: "—",
            accentColor = E3Colors.PositiveGreen,
            isCompact = isCompact,
            modifier = if (isCompact) Modifier.weight(1f) else Modifier,
        )
        GlobalStatPill(
            label = "Agent 访问",
            value = stats?.agentVisits?.let(::formatStatCount) ?: "—",
            accentColor = E3Colors.GoldAccent,
            isCompact = isCompact,
            modifier = if (isCompact) Modifier.weight(1f) else Modifier,
        )
    }
}

@Composable
private fun GlobalStatPill(
    label: String,
    value: String,
    accentColor: Color,
    isCompact: Boolean,
    modifier: Modifier = Modifier,
) {
    if (isCompact) {
        Column(
            modifier = modifier
                .background(E3Colors.CardSurface, RoundedCornerShape(12.dp))
                .border(1.2.dp, E3Colors.CardBorder, RoundedCornerShape(12.dp))
                .padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .background(accentColor, CircleShape),
                )
                Text(
                    text = label,
                    fontSize = 10.sp,
                    color = E3Colors.MutedBrown,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = value,
                fontSize = 13.sp,
                fontWeight = FontWeight.ExtraBold,
                color = E3Colors.InkBrown,
                maxLines = 1,
                softWrap = false,
            )
        }
    } else {
        Row(
            modifier = modifier
                .background(E3Colors.CardSurface, RoundedCornerShape(999.dp))
                .border(1.2.dp, E3Colors.CardBorder, RoundedCornerShape(999.dp))
                .padding(horizontal = 14.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(7.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .background(accentColor, CircleShape),
            )
            Text(
                text = label,
                fontSize = 11.5.sp,
                color = E3Colors.MutedBrown,
                maxLines = 1,
                softWrap = false,
            )
            Text(
                text = value,
                fontSize = 13.sp,
                fontWeight = FontWeight.ExtraBold,
                color = E3Colors.InkBrown,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

private fun formatStatCount(value: Long): String {
    val digits = value.coerceAtLeast(0L).toString()
    if (digits.length <= 3) return digits
    val sb = StringBuilder()
    for (i in digits.indices) {
        val remaining = digits.length - i
        if (i > 0 && remaining % 3 == 0) sb.append(',')
        sb.append(digits[i])
    }
    return sb.toString()
}

@Composable
private fun AboutScreen(
    globalStats: GlobalStats?,
    onBack: () -> Unit,
) {
    BoxWithConstraints(
        modifier = Modifier.fillMaxSize().background(E3Colors.CreamBg),
        contentAlignment = Alignment.TopCenter,
    ) {
        val isWide = maxWidth >= 760.dp

        Column(
            modifier = Modifier
                .widthIn(max = 860.dp)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = if (isWide) 24.dp else 14.dp, vertical = if (isWide) 22.dp else 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedButton(
                    onClick = onBack,
                    colors = E3ButtonStyles.secondaryColors(),
                    border = E3ButtonStyles.secondaryBorder(true),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                ) {
                    Text("返回大厅", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
                Text(
                    text = "关于《同梦》（Same Dream）",
                    fontSize = if (isWide) 22.sp else 18.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = E3Colors.InkBrown,
                )
            }

            // Card 1: Original Board Game Attribution
            GlobalStatsStrip(
                stats = globalStats,
                isCompact = !isWide,
                modifier = Modifier.fillMaxWidth(),
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(E3Colors.GoldBg, RoundedCornerShape(16.dp))
                    .border(1.8.dp, E3Colors.GoldAccent, RoundedCornerShape(16.dp))
                    .padding(if (isWide) 18.dp else 14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "玩法来源与原版桌游致敬",
                    fontSize = if (isWide) 16.sp else 14.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = E3Colors.InkBrown,
                )
                Text(
                    text = "《同梦》（Same Dream）的核心游戏玩法与协作推理机制源自实体桌游《同房异梦》（英文原名：Decorum）。",
                    fontSize = if (isWide) 13.5.sp else 12.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = E3Colors.InkBrown,
                    lineHeight = 20.sp,
                )
                Text(
                    text = "原版桌游信息：设计师 Charlie Mackin、Harry Mackin、Drew Tenenbaum；出版商 Floodgate Games（2022 年出版）。",
                    fontSize = if (isWide) 13.sp else 12.sp,
                    color = E3Colors.InkBrown,
                    lineHeight = 19.sp,
                )
                Text(
                    text = "声明：本项目为面向桌游爱好者的非商业开源学习与数字体验致敬项目，与原版桌游出版商 Floodgate Games 及设计师无官方授权或商业关联。游戏内的奶油粉彩像素美术、中文界面文案、颜色符号与关卡工坊均为独立原创重制。如果你喜欢这一玩法，强烈推荐购买并支持原版实体桌游《同房异梦》（Decorum）！",
                    fontSize = if (isWide) 12.5.sp else 11.5.sp,
                    color = E3Colors.MutedBrown,
                    lineHeight = 19.sp,
                )
                OutlinedButton(
                    onClick = { openExternalUrl("https://floodgate.games") },
                    colors = E3ButtonStyles.secondaryColors(),
                    border = E3ButtonStyles.secondaryBorder(true),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                ) {
                    Text("访问原版出版商 Floodgate Games 官网", fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                }
            }

            // Card 2: Game Highlights & Accessibility
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(E3Colors.CardSurface, RoundedCornerShape(16.dp))
                    .border(1.5.dp, E3Colors.CardBorder, RoundedCornerShape(16.dp))
                    .padding(if (isWide) 18.dp else 14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "游戏特色与无障碍设计",
                    fontSize = if (isWide) 16.sp else 14.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = E3Colors.InkBrown,
                )
                Text(
                    text = "• 免注册在线联机：支持 2 人心愿分享与 3-4 人室友例会（私密小纸条递送与收回），一键邀请链接即可开黑。",
                    fontSize = if (isWide) 13.sp else 12.sp,
                    color = E3Colors.InkBrown,
                    lineHeight = 19.sp,
                )
                Text(
                    text = "• 单人新手互动教程：内置 AI 助教，2 分钟亲手体验秘密心愿、悬停高亮、改动预览与心动/皱眉反馈。",
                    fontSize = if (isWide) 13.sp else 12.sp,
                    color = E3Colors.InkBrown,
                    lineHeight = 19.sp,
                )
                Text(
                    text = "• 颜色符号辅助：全界面为红、蓝、黄、绿四种颜色配套独立几何符号（菱形、圆形、四角星、三角形），方便不同视觉习惯的玩家轻松游玩。",
                    fontSize = if (isWide) 13.sp else 12.sp,
                    color = E3Colors.InkBrown,
                    lineHeight = 19.sp,
                )
                ColorSymbolLegendBar(compact = !isWide)
                Text(
                    text = "• 可视化关卡工坊与社区广场：自由布置房屋与心愿规则，支持反向出题推荐、自动验关、链接分享与公开投稿。",
                    fontSize = if (isWide) 13.sp else 12.sp,
                    color = E3Colors.InkBrown,
                    lineHeight = 19.sp,
                )
            }

            // Card 3: Open-Source Repository & License (CC BY-SA 4.0)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(E3Colors.CardSurface, RoundedCornerShape(16.dp))
                    .border(1.5.dp, E3Colors.CardBorder, RoundedCornerShape(16.dp))
                    .padding(if (isWide) 18.dp else 14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "开源仓库与协议：CC BY-SA 4.0",
                    fontSize = if (isWide) 16.sp else 14.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = E3Colors.InkBrown,
                )
                Text(
                    text = "项目代码、像素美术与 AI Agent Skill 已全部开源：https://github.com/BryanSer/SameDream",
                    fontSize = if (isWide) 13.sp else 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = E3Colors.InkBrown,
                    lineHeight = 19.sp,
                )
                Text(
                    text = "本项目的原创代码、像素美术与文档均采用 Creative Commons Attribution-ShareAlike 4.0 International（知识共享 署名-相同方式共享 4.0 国际许可协议）开源。你可以自由共享、修改和二次创作，前提是保留合理署名并以相同许可协议分享衍生作品。",
                    fontSize = if (isWide) 12.5.sp else 11.5.sp,
                    color = E3Colors.MutedBrown,
                    lineHeight = 19.sp,
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Button(
                        onClick = { openExternalUrl("https://github.com/BryanSer/SameDream") },
                        colors = E3ButtonStyles.primaryColors(E3Colors.InkBrown),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 7.dp),
                    ) {
                        Text("访问 GitHub 仓库", fontSize = 12.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                    }
                    Button(
                        onClick = { openExternalUrl("https://creativecommons.org/licenses/by-sa/4.0/deed.zh-hans") },
                        colors = E3ButtonStyles.primaryColors(E3Colors.MintGreen),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 7.dp),
                    ) {
                        Text("查看 CC BY-SA 4.0 协议详情", fontSize = 12.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                    }
                }
            }
        }
    }
}

@Composable
private fun LevelPickerCard(
    officialLevels: List<LevelPackV1>,
    myCustomLevels: List<LevelPackV1>,
    communityLevels: List<CommunityLevelSummary>,
    isLoadingCommunity: Boolean,
    selectedLevel: LevelPackV1,
    sourceTab: LevelSourceTab,
    randomConfig: RandomLevelConfig,
    isCompact: Boolean,
    onSourceTabChange: (LevelSourceTab) -> Unit,
    onRandomConfigChange: (RandomLevelConfig) -> Unit,
    onSelectLevel: (LevelPackV1) -> Unit,
    onDeleteCustomLevel: (String) -> Unit,
    onRefreshCommunity: () -> Unit,
    onLoadCommunityLevel: (String) -> Unit,
    onOpenStudio: (LevelPackV1) -> Unit,
    onOpenRandomInStudio: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var communityCodeInput by remember { mutableStateOf("") }

    Column(
        modifier = modifier
            .background(E3Colors.CardSurface, RoundedCornerShape(16.dp))
            .border(2.dp, E3Colors.CardBorder, RoundedCornerShape(16.dp))
            .padding(if (isCompact) 14.dp else 18.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (isCompact) {
            Text("选择联机剧本", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = E3Colors.InkBrown)
            Button(
                onClick = { onOpenStudio(selectedLevel) },
                colors = ButtonDefaults.buttonColors(containerColor = E3Colors.SkyBlue),
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
            ) {
                Text("打开可视化关卡工坊", fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("选择联机剧本", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = E3Colors.InkBrown)
                Button(
                    onClick = { onOpenStudio(selectedLevel) },
                    colors = ButtonDefaults.buttonColors(containerColor = E3Colors.SkyBlue),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    Text("打开可视化关卡工坊", fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        // Source tab strip: Official | Random | My Custom | Community Plaza
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            StudioChip("官方经典 (${officialLevels.size})", sourceTab == LevelSourceTab.OFFICIAL, E3Colors.CoralRed) {
                onSourceTabChange(LevelSourceTab.OFFICIAL)
            }
            StudioChip("随机关卡 · 自选规则", sourceTab == LevelSourceTab.RANDOM, E3Colors.ComparePurple) {
                onSourceTabChange(LevelSourceTab.RANDOM)
            }
            StudioChip("我的自制 (${myCustomLevels.size})", sourceTab == LevelSourceTab.MY_CUSTOM, E3Colors.CoralRed) {
                onSourceTabChange(LevelSourceTab.MY_CUSTOM)
            }
            StudioChip("社区广场 (${communityLevels.size})", sourceTab == LevelSourceTab.COMMUNITY, E3Colors.MintGreen) {
                onSourceTabChange(LevelSourceTab.COMMUNITY)
                onRefreshCommunity()
            }
        }

        when (sourceTab) {
            LevelSourceTab.RANDOM -> {
                RandomLevelConfigPanel(
                    config = randomConfig,
                    onConfigChange = onRandomConfigChange,
                    onOpenGeneratedInStudio = onOpenRandomInStudio,
                )
            }

            LevelSourceTab.OFFICIAL -> {
                for (lv in officialLevels) {
                    LevelListItemRow(
                        level = lv,
                        selected = lv.meta.levelId == selectedLevel.meta.levelId,
                        onSelect = { onSelectLevel(lv) },
                        onEditInStudio = null,
                        onDelete = null,
                    )
                }
            }

            LevelSourceTab.MY_CUSTOM -> {
                if (myCustomLevels.isEmpty()) {
                    Text(
                        text = "还没有自制关卡，点击上方「打开可视化关卡工坊」即可在像素房屋画板上自由创作！",
                        fontSize = 12.sp,
                        color = E3Colors.MutedBrown,
                        modifier = Modifier.padding(vertical = 8.dp),
                    )
                } else {
                    for (lv in myCustomLevels) {
                        LevelListItemRow(
                            level = lv,
                            selected = lv.meta.levelId == selectedLevel.meta.levelId,
                            onSelect = { onSelectLevel(lv) },
                            onEditInStudio = { onOpenStudio(lv) },
                            onDelete = { onDeleteCustomLevel(lv.meta.levelId) },
                        )
                    }
                }
            }

            LevelSourceTab.COMMUNITY -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedTextField(
                        value = communityCodeInput,
                        onValueChange = { communityCodeInput = it.uppercase().take(8) },
                        label = { Text("输入关卡码（如 LV-8K2M）") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    Button(
                        onClick = { if (communityCodeInput.isNotBlank()) onLoadCommunityLevel(communityCodeInput) },
                        enabled = communityCodeInput.length >= 4,
                        colors = ButtonDefaults.buttonColors(containerColor = E3Colors.MintGreen),
                    ) {
                        Text("加载", fontSize = 12.sp)
                    }
                }

                if (isLoadingCommunity) {
                    Text("正在拉取社区广场关卡...", fontSize = 12.sp, color = E3Colors.MutedBrown)
                } else if (communityLevels.isEmpty()) {
                    Text(
                        text = "社区广场暂时空空如也！快去「可视化关卡工坊」创作并发布第一个公开关卡吧。",
                        fontSize = 12.sp,
                        color = E3Colors.MutedBrown,
                        modifier = Modifier.padding(vertical = 6.dp),
                    )
                } else {
                    for (item in communityLevels) {
                        val isSel = selectedLevel.meta.levelId == item.meta.levelId
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (isSel) E3Colors.GoldBg else E3Colors.CreamBg)
                                .border(if (isSel) 2.dp else 1.dp, if (isSel) E3Colors.GoldAccent else E3Colors.CardBorderSoft, RoundedCornerShape(12.dp))
                                .clickable { onLoadCommunityLevel(item.levelCode) }
                                .padding(11.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "${item.meta.title}  [${item.levelCode}]",
                                    fontWeight = FontWeight.Bold,
                                    color = E3Colors.InkBrown,
                                    fontSize = 13.5.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f).padding(end = 6.dp),
                                )
                                Text(
                                    text = "${item.meta.minPlayers}${if (item.meta.maxPlayers > item.meta.minPlayers) "-${item.meta.maxPlayers}" else ""}人 · ★${item.meta.difficulty}",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = E3Colors.CoralRed,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                            Text(
                                text = "作者：${item.meta.author} · 游玩 ${item.playCount} 次" +
                                    if (item.meta.description.isNotBlank()) " · ${item.meta.description}" else "",
                                fontSize = 11.5.sp,
                                color = E3Colors.MutedBrown,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LevelListItemRow(
    level: LevelPackV1,
    selected: Boolean,
    onSelect: () -> Unit,
    onEditInStudio: (() -> Unit)?,
    onDelete: (() -> Unit)?,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) E3Colors.GoldBg else E3Colors.CreamBg)
            .border(if (selected) 2.dp else 1.dp, if (selected) E3Colors.GoldAccent else E3Colors.CardBorderSoft, RoundedCornerShape(12.dp))
            .clickable(onClick = onSelect)
            .padding(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = level.meta.title,
                fontWeight = FontWeight.Bold,
                color = E3Colors.InkBrown,
                fontSize = 14.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).padding(end = 8.dp),
            )
            Text(
                text = "${level.meta.minPlayers}${if (level.meta.maxPlayers > level.meta.minPlayers) "-${level.meta.maxPlayers}" else ""}人 · ★${level.meta.difficulty}",
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = E3Colors.CoralRed,
                maxLines = 1,
                softWrap = false,
            )
        }
        if (level.meta.description.isNotBlank()) {
            Spacer(Modifier.height(3.dp))
            Text(
                text = level.meta.description,
                fontSize = 12.sp,
                color = E3Colors.MutedBrown,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (onEditInStudio != null || onDelete != null) {
            Spacer(Modifier.height(5.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (onEditInStudio != null) {
                    Text(
                        text = "继续编辑",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = E3Colors.SkyBlue,
                        modifier = Modifier.clickable(onClick = onEditInStudio).padding(horizontal = 6.dp),
                    )
                }
                if (onDelete != null) {
                    Text(
                        text = "删除",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = E3Colors.ConflictRed,
                        modifier = Modifier.clickable(onClick = onDelete).padding(horizontal = 6.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun OnlineRoomCard(
    selectedLevel: LevelPackV1,
    isRandomMode: Boolean,
    randomConfig: RandomLevelConfig,
    nickname: String,
    serverUrl: String,
    joinCode: String,
    isConnecting: Boolean,
    onNicknameChange: (String) -> Unit,
    onServerUrlChange: (String) -> Unit,
    onJoinCodeChange: (String) -> Unit,
    onCreateOnline: () -> Unit,
    onJoinOnline: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var showAdvancedServer by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .background(E3Colors.CardSurface, RoundedCornerShape(16.dp))
            .border(2.dp, E3Colors.CardBorder, RoundedCornerShape(16.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("在线联机大厅（免注册登录）", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = E3Colors.InkBrown)

        OutlinedTextField(
            value = nickname,
            onValueChange = onNicknameChange,
            label = { Text("你的室友昵称") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )

        // Create room with currently selected level or on-the-fly Random Level
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(if (isRandomMode) Color(0xFFF6F0FF) else E3Colors.CreamBg, RoundedCornerShape(12.dp))
                .border(1.2.dp, if (isRandomMode) E3Colors.ComparePurple else E3Colors.CardBorderSoft, RoundedCornerShape(12.dp))
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = if (isRandomMode) {
                    "当前已选：随机关卡（${randomConfig.playerPreset.zhLabel} · ${randomConfig.difficulty.zhLabel} · ${randomConfig.enabledRules.size} 类规则）"
                } else {
                    "当前已选：${selectedLevel.meta.title}（${selectedLevel.meta.minPlayers}${if (selectedLevel.meta.maxPlayers > selectedLevel.meta.minPlayers) "-${selectedLevel.meta.maxPlayers}" else ""}人）"
                },
                fontSize = 12.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = E3Colors.InkBrown,
            )
            Button(
                onClick = onCreateOnline,
                enabled = !isConnecting,
                colors = ButtonDefaults.buttonColors(containerColor = if (isRandomMode) E3Colors.ComparePurple else E3Colors.CoralRed),
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(vertical = 12.dp),
            ) {
                Text(
                    text = when {
                        isConnecting -> "正在创建联机房间..."
                        isRandomMode -> "随机生成可解关卡并创建房间"
                        else -> "创建联机房间并生成邀请链接"
                    },
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        HorizontalDivider(color = E3Colors.CardBorderSoft)

        // Join existing room
        Text("已有房间码？直接加入好友的房间：", fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp, color = E3Colors.InkBrown)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedTextField(
                value = joinCode,
                onValueChange = onJoinCodeChange,
                label = { Text("6位房间码", maxLines = 1) },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
            Button(
                onClick = onJoinOnline,
                enabled = !isConnecting && joinCode.length >= 4,
                colors = ButtonDefaults.buttonColors(containerColor = E3Colors.SkyBlue),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            ) {
                Text("加入", maxLines = 1, softWrap = false, fontWeight = FontWeight.Bold)
            }
        }

        // Optional custom room server setting (collapsed by default)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("联机状态：在线直连", fontSize = 11.sp, color = E3Colors.MutedBrown, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            TextButton(onClick = { showAdvancedServer = !showAdvancedServer }, contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)) {
                Text(if (showAdvancedServer) "收起设置" else "连接设置", fontSize = 11.sp)
            }
        }
        if (showAdvancedServer) {
            OutlinedTextField(
                value = serverUrl,
                onValueChange = onServerUrlChange,
                label = { Text("自定义联机地址") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun GamePlayScreen(
    myPlayerId: String,
    view: ProjectedPlayerView,
    isTutorial: Boolean,
    aiThinking: Boolean,
    previewAction: PlayerAction?,
    errorBanner: String?,
    infoBanner: String?,
    emoteFeed: List<FloatingEmoteEvent>,
    reactionBurst: ReactionBurstEvent?,
    onBackToLobby: () -> Unit,
    onRestartTutorial: () -> Unit,
    onOpenStudioFromTutorial: () -> Unit,
    onCopyInviteLink: (String) -> Unit,
    onCopyAgentInviteLink: (String) -> Unit,
    onStartOnlineMatch: () -> Unit,
    onSetPreviewAction: (PlayerAction?) -> Unit,
    onConfirmPreviewAction: () -> Unit,
    onPass: () -> Unit,
    onSubmitFeedback: (ReactionType) -> Unit,
    onSubmitMilestoneShare: (String, String?) -> Unit,
    onSendEmote: (QuickEmote) -> Unit,
    onClearBanners: () -> Unit,
) {
    var activeTab by remember { mutableStateOf(InfoTab.WISHES) }
    var hoveredHighlight by remember { mutableStateOf<ConditionHighlightSet?>(null) }
    var pinnedConditionId by remember { mutableStateOf<String?>(null) }
    var selectedRoom by remember { mutableStateOf<RoomId?>(null) }
    var selectedSlot by remember { mutableStateOf<Pair<RoomId, ItemType>?>(null) }
    var selectedCarSlot by remember { mutableStateOf<Pair<CarZone, Int>?>(null) }
    var showCatalogDialog by remember { mutableStateOf(false) }
    var scratchpadText by remember { mutableStateOf("在此记录你的推理笔记（仅本地可见）：\n- ") }

    // Tabletop drag-and-drop state (active on wide PC layout)
    var rootOriginInWindow by remember { mutableStateOf(Offset.Zero) }
    var draggingItem by remember { mutableStateOf<DecorItem?>(null) }
    var dragPointerInWindow by remember { mutableStateOf(Offset.Zero) }
    val roomBoundsMap = remember { mutableStateMapOf<RoomId, Rect>() }
    val slotBoundsMap = remember { mutableStateMapOf<Pair<RoomId, ItemType>, Rect>() }

    if (showCatalogDialog) {
        FurnitureCatalogDialog(
            highlightSlot = selectedSlot?.second,
            onDismiss = { showCatalogDialog = false },
        )
    }

    val allKnownTraces = remember(view) { view.myConditions + view.knownTeammateConditions }
    val pinnedHighlight = remember(pinnedConditionId, allKnownTraces) {
        allKnownTraces.firstOrNull { it.conditionId == pinnedConditionId }?.highlight
    }
    val effectiveHighlight = hoveredHighlight ?: pinnedHighlight

    val me = view.players.firstOrNull { it.playerId == myPlayerId }
    val activePlayer = view.players.firstOrNull { it.seatIndex == view.activeSeatIndex }
    val isHost = view.hostPlayerId == myPlayerId
    val isMyTurn = view.phase == GamePhase.PLAYING_ACTION && activePlayer?.playerId == myPlayerId
    val canGiveFeedback = view.phase == GamePhase.AWAITING_FEEDBACK &&
        activePlayer?.playerId != myPlayerId &&
        me?.hasSubmittedFeedback == false

    fun canDropItemInRoom(item: DecorItem, room: RoomId): Boolean {
        if (!isMyTurn) return false
        val existing = view.house[room][item.type]
        if (existing?.isGift == true) return false
        if (existing != null && existing.sameAppearance(item)) return false
        return if (existing == null) ActionKind.ADD in view.victoryConfig.allowedActions
        else ActionKind.SWAP in view.victoryConfig.allowedActions
    }

    fun placeItemInRoom(item: DecorItem, room: RoomId) {
        if (!canDropItemInRoom(item, room)) return
        val existing = view.house[room][item.type]
        val action = if (existing == null) PlayerAction.AddItem(room, item) else PlayerAction.SwapItem(room, item)
        selectedRoom = room
        selectedSlot = room to item.type
        selectedCarSlot = null
        onSetPreviewAction(action)
    }

    val hoveredDropRoom: RoomId? = remember(draggingItem, dragPointerInWindow, roomBoundsMap.size, slotBoundsMap.size) {
        val item = draggingItem ?: return@remember null
        val p = dragPointerInWindow
        // Priority 1: exact matching slot hitbox (generously inflated)
        val bySlot = RoomId.entries.firstOrNull { room ->
            slotBoundsMap[room to item.type]?.inflate(20f)?.contains(p) == true
        }
        if (bySlot != null) return@remember bySlot
        // Priority 2: anywhere inside a room snaps cleanly to that room's slot for item.type
        RoomId.entries.firstOrNull { room ->
            roomBoundsMap[room]?.contains(p) == true
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .onGloballyPositioned { coords -> rootOriginInWindow = coords.positionInWindow() },
    ) {
        val isWide = maxWidth >= 820.dp
        val isExtraWide = maxWidth >= 1120.dp

        Column(modifier = Modifier.fillMaxSize()) {
            // Responsive Header Bar
            if (isWide) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFFF3E6D6))
                        .border(1.dp, E3Colors.CardBorder)
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedButton(
                            onClick = onBackToLobby,
                            colors = E3ButtonStyles.secondaryColors(),
                            border = E3ButtonStyles.secondaryBorder(true),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                        ) {
                            Text(if (isTutorial) "退出教程" else "离开房间", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        }
                        Text("同梦 · ${view.levelMeta.title}", fontWeight = FontWeight.ExtraBold, fontSize = 17.sp, color = E3Colors.InkBrown)
                        if (isTutorial) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(E3Colors.GoldBg)
                                    .border(1.5.dp, E3Colors.GoldAccent, RoundedCornerShape(8.dp))
                                    .clickable(onClick = onRestartTutorial)
                                    .padding(horizontal = 10.dp, vertical = 5.dp),
                            ) {
                                Text("互动教学 · 重玩", fontSize = 12.5.sp, fontWeight = FontWeight.ExtraBold, color = E3Colors.InkBrown, maxLines = 1, softWrap = false)
                            }
                        } else {
                            RoomCodeBadge(view.roomCode, onClick = { onCopyInviteLink(view.roomCode) })
                        }
                    }

                    RoundAndHeartsBadge(view.round, view.victoryConfig.maxRounds, view.remainingHeartTokens, compact = false)

                    PlayerStatusRow(view = view, myPlayerId = myPlayerId, compact = false)
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFFF3E6D6))
                        .border(1.dp, E3Colors.CardBorder)
                        .padding(horizontal = 10.dp, vertical = 6.dp),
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
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(E3Colors.CardSurface)
                                    .border(1.dp, E3Colors.CardBorder, RoundedCornerShape(8.dp))
                                    .clickable(onClick = onBackToLobby)
                                    .padding(horizontal = 8.dp, vertical = 3.dp),
                            ) {
                                Text("返回", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = E3Colors.InkBrown, maxLines = 1, softWrap = false)
                            }
                            Text(
                                text = view.levelMeta.title,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 13.sp,
                                color = E3Colors.InkBrown,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Spacer(Modifier.width(6.dp))
                        RoundAndHeartsBadge(view.round, view.victoryConfig.maxRounds, view.remainingHeartTokens, compact = true)
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        if (isTutorial) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(E3Colors.GoldBg)
                                    .border(1.dp, E3Colors.GoldAccent, RoundedCornerShape(6.dp))
                                    .clickable(onClick = onRestartTutorial)
                                    .padding(horizontal = 7.dp, vertical = 2.dp),
                            ) {
                                Text("AI教学 · 重玩", fontSize = 10.5.sp, fontWeight = FontWeight.Bold, color = E3Colors.InkBrown, maxLines = 1, softWrap = false)
                            }
                        } else {
                            RoomCodeBadge(view.roomCode, onClick = { onCopyInviteLink(view.roomCode) })
                        }
                        PlayerStatusRow(view = view, myPlayerId = myPlayerId, compact = true)
                    }
                }
            }

            // Status / Error Banner (Emotes now float as live danmaku bubbles directly over the HouseBoard!)
            if (errorBanner != null || infoBanner != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(if (errorBanner != null) E3Colors.ConflictBg else E3Colors.GoldBg)
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = errorBanner ?: infoBanner.orEmpty(),
                        fontSize = 11.sp,
                        lineHeight = 14.sp,
                        color = if (errorBanner != null) E3Colors.ConflictRed else E3Colors.InkBrown,
                        modifier = Modifier.weight(1f),
                    )
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable(onClick = onClearBanners)
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    ) {
                        Text("关闭", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = E3Colors.CoralRed, maxLines = 1, softWrap = false)
                    }
                }
            }

            // Main Body: 3-column Tabletop Layout on wide PC (>=1120dp), 2-column on medium (>=820dp), stacked on mobile
            if (isWide) {
                Box(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentAlignment = Alignment.TopCenter,
                ) {
                Row(
                    modifier = Modifier
                        .widthIn(max = if (isExtraWide) 1680.dp else 1480.dp)
                        .fillMaxSize()
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    if (isExtraWide) {
                        Column(
                            modifier = Modifier
                                .width(296.dp)
                                .fillMaxHeight()
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            TabletopFurnitureSupplyPanel(
                                isMyTurn = isMyTurn,
                                allowAdd = ActionKind.ADD in view.victoryConfig.allowedActions,
                                allowSwap = ActionKind.SWAP in view.victoryConfig.allowedActions,
                                draggingItem = draggingItem,
                                selectedRoom = selectedRoom,
                                onDragStart = { item, winPos ->
                                    draggingItem = item
                                    dragPointerInWindow = winPos
                                },
                                onDragMove = { winPos ->
                                    dragPointerInWindow = winPos
                                },
                                onDragEnd = {
                                    val item = draggingItem
                                    val dropRoom = hoveredDropRoom
                                    if (item != null && dropRoom != null) {
                                        placeItemInRoom(item, dropRoom)
                                    }
                                    draggingItem = null
                                },
                                onDragCancel = {
                                    draggingItem = null
                                },
                                onTokenClick = { item ->
                                    val targetRoom = selectedRoom ?: selectedSlot?.first
                                    if (targetRoom != null) {
                                        placeItemInRoom(item, targetRoom)
                                    }
                                },
                                canSendEmote = view.phase == GamePhase.PLAYING_ACTION || view.phase == GamePhase.AWAITING_FEEDBACK,
                                onSendEmote = onSendEmote,
                            )
                        }
                    }

                    Column(
                        modifier = Modifier.weight(1.75f).fillMaxHeight(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (isTutorial) {
                            TutorialCoachBanner(
                                view = view,
                                myPlayerId = myPlayerId,
                                previewAction = previewAction,
                                aiThinking = aiThinking,
                                isCompact = false,
                                onHighlightCondition = { cid -> pinnedConditionId = cid },
                                onRestartTutorial = onRestartTutorial,
                                onBackToLobby = onBackToLobby,
                                onOpenStudio = onOpenStudioFromTutorial,
                            )
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            ColorSymbolLegendBar(compact = false)
                            if (!isExtraWide) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(E3Colors.GoldBg)
                                        .border(1.5.dp, E3Colors.GoldAccent, RoundedCornerShape(8.dp))
                                        .clickable { showCatalogDialog = true }
                                        .padding(horizontal = 10.dp, vertical = 4.dp),
                                ) {
                                    Text(
                                        text = "12件家具图鉴",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = E3Colors.InkBrown,
                                        maxLines = 1,
                                        softWrap = false,
                                    )
                                }
                            }
                        }
                        Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                            HouseBoard(
                                house = view.house,
                                previewAction = previewAction,
                                activeHighlight = effectiveHighlight,
                                selectedRoom = selectedRoom,
                                selectedSlot = selectedSlot,
                                interactive = isMyTurn,
                                onRoomWallClick = { room -> selectedRoom = room; selectedSlot = null; selectedCarSlot = null },
                                onSlotClick = { room, slot -> selectedRoom = room; selectedSlot = room to slot; selectedCarSlot = null },
                                draggingItem = draggingItem,
                                hoveredDropRoom = hoveredDropRoom,
                                canDropInRoom = { room -> draggingItem?.let { canDropItemInRoom(it, room) } == true },
                                onRoomBoundsChanged = { room, rect -> roomBoundsMap[room] = rect },
                                onSlotBoundsChanged = { room, slot, rect -> slotBoundsMap[room to slot] = rect },
                            )
                            GameBoardFeedbackOverlay(
                                emoteFeed = emoteFeed,
                                reactionBurst = reactionBurst,
                                compact = false,
                            )
                        }
                        val displayedForCar = previewAction?.let { view.house.applyAction(it) } ?: view.house
                        MovingCarBar(
                            house = displayedForCar,
                            specialRules = view.victoryConfig.specialRules,
                            selectedCarSlot = selectedCarSlot,
                            interactive = isMyTurn,
                            compact = false,
                            onCarItemClick = { zone, idx ->
                                selectedCarSlot = zone to idx
                                selectedRoom = null
                                selectedSlot = null
                            },
                        )
                        ActionControlBar(
                            view = view,
                            isCompact = false,
                            isHost = isHost,
                            isMyTurn = isMyTurn,
                            meFulfilled = me?.isFulfilled == true,
                            canGiveFeedback = canGiveFeedback,
                            selectedRoom = selectedRoom,
                            selectedSlot = selectedSlot,
                            selectedCarSlot = selectedCarSlot,
                            previewAction = previewAction,
                            onCopyInviteLink = { onCopyInviteLink(view.roomCode) },
                            onCopyAgentInviteLink = { onCopyAgentInviteLink(view.roomCode) },
                            onStartOnlineMatch = onStartOnlineMatch,
                            onSetPreviewAction = onSetPreviewAction,
                            onConfirmPreviewAction = {
                                onConfirmPreviewAction()
                                selectedSlot = null
                                selectedRoom = null
                                selectedCarSlot = null
                            },
                            onPass = onPass,
                            onSubmitFeedback = onSubmitFeedback,
                            onSendEmote = onSendEmote,
                        )
                    }
                    SideInfoPanel(
                        view = view,
                        myPlayerId = myPlayerId,
                        isCompact = false,
                        activeTab = activeTab,
                        pinnedConditionId = pinnedConditionId,
                        scratchpadText = scratchpadText,
                        onTabChange = { activeTab = it },
                        onHoverCondition = { hoveredHighlight = it },
                        onTogglePin = { id -> pinnedConditionId = if (pinnedConditionId == id) null else id },
                        onScratchpadChange = { scratchpadText = it },
                        onSubmitMilestoneShare = onSubmitMilestoneShare,
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                    )
                }
                }
            } else {
                Column(
                    modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    if (isTutorial) {
                        TutorialCoachBanner(
                            view = view,
                            myPlayerId = myPlayerId,
                            previewAction = previewAction,
                            aiThinking = aiThinking,
                            isCompact = true,
                            onHighlightCondition = { cid -> pinnedConditionId = cid },
                            onRestartTutorial = onRestartTutorial,
                            onBackToLobby = onBackToLobby,
                            onOpenStudio = onOpenStudioFromTutorial,
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        ColorSymbolLegendBar(compact = true)
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(E3Colors.GoldBg)
                                .border(1.2.dp, E3Colors.GoldAccent, RoundedCornerShape(8.dp))
                                .clickable { showCatalogDialog = true }
                                .padding(horizontal = 8.dp, vertical = 3.dp),
                        ) {
                            Text(
                                text = "家具图鉴",
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = E3Colors.InkBrown,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                    Box(
                        modifier = Modifier.fillMaxWidth().heightIn(max = if (isTutorial) 215.dp else 255.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        HouseBoard(
                            house = view.house,
                            previewAction = previewAction,
                            activeHighlight = effectiveHighlight,
                            selectedRoom = selectedRoom,
                            selectedSlot = selectedSlot,
                            interactive = isMyTurn,
                            onRoomWallClick = { room -> selectedRoom = room; selectedSlot = null; selectedCarSlot = null },
                            onSlotClick = { room, slot -> selectedRoom = room; selectedSlot = room to slot; selectedCarSlot = null },
                            modifier = Modifier.fillMaxHeight(),
                        )
                        GameBoardFeedbackOverlay(
                            emoteFeed = emoteFeed,
                            reactionBurst = reactionBurst,
                            compact = true,
                        )
                    }

                    val displayedForCarM = previewAction?.let { view.house.applyAction(it) } ?: view.house
                    MovingCarBar(
                        house = displayedForCarM,
                        specialRules = view.victoryConfig.specialRules,
                        selectedCarSlot = selectedCarSlot,
                        interactive = isMyTurn,
                        compact = true,
                        onCarItemClick = { zone, idx ->
                            selectedCarSlot = zone to idx
                            selectedRoom = null
                            selectedSlot = null
                        },
                    )

                    ActionControlBar(
                        view = view,
                        isCompact = true,
                        isHost = isHost,
                        isMyTurn = isMyTurn,
                        meFulfilled = me?.isFulfilled == true,
                        canGiveFeedback = canGiveFeedback,
                        selectedRoom = selectedRoom,
                        selectedSlot = selectedSlot,
                        selectedCarSlot = selectedCarSlot,
                        previewAction = previewAction,
                        onCopyInviteLink = { onCopyInviteLink(view.roomCode) },
                        onCopyAgentInviteLink = { onCopyAgentInviteLink(view.roomCode) },
                        onStartOnlineMatch = onStartOnlineMatch,
                        onSetPreviewAction = onSetPreviewAction,
                        onConfirmPreviewAction = {
                            onConfirmPreviewAction()
                            selectedSlot = null
                            selectedRoom = null
                            selectedCarSlot = null
                        },
                        onPass = onPass,
                        onSubmitFeedback = onSubmitFeedback,
                        onSendEmote = onSendEmote,
                    )

                    SideInfoPanel(
                        view = view,
                        myPlayerId = myPlayerId,
                        isCompact = true,
                        activeTab = activeTab,
                        pinnedConditionId = pinnedConditionId,
                        scratchpadText = scratchpadText,
                        onTabChange = { activeTab = it },
                        onHoverCondition = { hoveredHighlight = it },
                        onTogglePin = { id -> pinnedConditionId = if (pinnedConditionId == id) null else id },
                        onScratchpadChange = { scratchpadText = it },
                        onSubmitMilestoneShare = onSubmitMilestoneShare,
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                    )
                }
            }
        }

        // Floating dragged furniture token following pointer over the whole game screen
        val currentDrag = draggingItem
        if (currentDrag != null) {
            DraggedFurnitureGhostOverlay(
                item = currentDrag,
                pointerInWindow = dragPointerInWindow,
                rootOriginInWindow = rootOriginInWindow,
                hoveredDropRoom = hoveredDropRoom,
                canDropHovered = hoveredDropRoom?.let { canDropItemInRoom(currentDrag, it) } == true,
            )
        }
    }
}

@Composable
private fun RoomCodeBadge(roomCode: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(E3Colors.GoldBg)
            .border(1.5.dp, E3Colors.GoldAccent, RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 4.dp),
    ) {
        Text("房间 $roomCode · 复制邀请", fontSize = 12.5.sp, fontWeight = FontWeight.ExtraBold, color = E3Colors.InkBrown, maxLines = 1, softWrap = false)
    }
}

@Composable
private fun RoundAndHeartsBadge(round: Int, maxRounds: Int, hearts: Int, compact: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 8.dp)) {
        Text(
            text = if (compact) "R$round/$maxRounds" else "回合 $round / $maxRounds",
            fontWeight = FontWeight.Bold,
            color = E3Colors.InkBrown,
            fontSize = if (compact) 11.5.sp else 14.sp,
            maxLines = 1,
            softWrap = false,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
            repeat(hearts) {
                Image(
                    bitmap = imageResource(E3Assets.tokenHeart),
                    contentDescription = "默契值",
                    filterQuality = FilterQuality.None,
                    modifier = Modifier.size(if (compact) 14.dp else 20.dp),
                )
            }
        }
    }
}

@Composable
private fun PlayerStatusRow(
    view: ProjectedPlayerView,
    myPlayerId: String,
    compact: Boolean,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        for (p in view.players) {
            val isMe = p.playerId == myPlayerId
            val isActor = p.seatIndex == view.activeSeatIndex && view.phase != GamePhase.LOBBY
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(if (isMe) E3Colors.CoralRed else E3Colors.CardSurface)
                    .border(if (isActor) 2.dp else 1.dp, if (isActor) E3Colors.GoldAccent else E3Colors.CardBorder, RoundedCornerShape(999.dp))
                    .padding(horizontal = if (compact) 8.dp else 10.dp, vertical = if (compact) 2.dp else 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = p.nickname + (if (isMe) "(我)" else "") + (if (isActor) " ★" else ""),
                    fontSize = if (compact) 11.sp else 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (isMe) Color.White else E3Colors.InkBrown,
                    maxLines = 1,
                    softWrap = false,
                )
                if (!p.isConnected) {
                    Text("离线", fontSize = 9.5.sp, color = if (isMe) Color.White else E3Colors.ConflictRed)
                } else if (p.isFulfilled) {
                    Text("✓", fontSize = 11.sp, fontWeight = FontWeight.Black, color = if (isMe) Color.White else E3Colors.PositiveGreen)
                }
            }
        }
    }
}

@Composable
private fun QuickEmoteStrip(
    isCompact: Boolean,
    onSendEmote: (QuickEmote) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        for (e in QuickEmote.entries) {
            OutlinedButton(
                onClick = { onSendEmote(e) },
                colors = E3ButtonStyles.secondaryColors(),
                border = E3ButtonStyles.secondaryBorder(true),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 5.dp),
            ) {
                Image(
                    bitmap = imageResource(E3Assets.emote(e)),
                    contentDescription = e.zhLabel,
                    filterQuality = FilterQuality.None,
                    modifier = Modifier.size(if (isCompact) 16.dp else 18.dp),
                )
                Spacer(Modifier.width(4.dp))
                Text(e.zhLabel, fontSize = if (isCompact) 11.5.sp else 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
            }
        }
    }
}

@Composable
private fun ActionControlBar(
    view: ProjectedPlayerView,
    isCompact: Boolean,
    isHost: Boolean,
    isMyTurn: Boolean,
    meFulfilled: Boolean,
    canGiveFeedback: Boolean,
    selectedRoom: RoomId?,
    selectedSlot: Pair<RoomId, ItemType>?,
    selectedCarSlot: Pair<CarZone, Int>?,
    previewAction: PlayerAction?,
    onCopyInviteLink: () -> Unit,
    onCopyAgentInviteLink: () -> Unit,
    onStartOnlineMatch: () -> Unit,
    onSetPreviewAction: (PlayerAction?) -> Unit,
    onConfirmPreviewAction: () -> Unit,
    onPass: () -> Unit,
    onSubmitFeedback: (ReactionType) -> Unit,
    onSendEmote: (QuickEmote) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(E3Colors.CardSurface, RoundedCornerShape(12.dp))
            .border(1.5.dp, E3Colors.CardBorder, RoundedCornerShape(12.dp))
            .padding(horizontal = if (isCompact) 10.dp else 12.dp, vertical = if (isCompact) 7.dp else 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        when (view.phase) {
            GamePhase.LOBBY -> {
                val enoughPlayers = view.players.size in view.levelMeta.minPlayers..view.levelMeta.maxPlayers
                Text(
                    text = "等待室友加入：${view.players.size}/${view.levelMeta.maxPlayers} 人（本关需 ${view.levelMeta.minPlayers}-${view.levelMeta.maxPlayers} 人）· 房间码 ${view.roomCode}",
                    fontWeight = FontWeight.Bold,
                    color = E3Colors.InkBrown,
                    fontSize = if (isCompact) 11.5.sp else 13.sp,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedButton(
                        onClick = onCopyInviteLink,
                        colors = E3ButtonStyles.secondaryColors(),
                        border = E3ButtonStyles.secondaryBorder(true),
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                    ) {
                        Text("邀请好友", fontSize = if (isCompact) 11.5.sp else 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                    }
                    OutlinedButton(
                        onClick = onCopyAgentInviteLink,
                        colors = E3ButtonStyles.secondaryColors(),
                        border = BorderStroke(1.5.dp, E3Colors.ComparePurple),
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                    ) {
                        Text("邀请 AI 加入", fontSize = if (isCompact) 11.5.sp else 13.sp, fontWeight = FontWeight.Bold, color = E3Colors.ComparePurple, maxLines = 1, softWrap = false)
                    }
                    if (isHost) {
                        Button(
                            onClick = onStartOnlineMatch,
                            enabled = enoughPlayers,
                            colors = E3ButtonStyles.primaryColors(E3Colors.MintGreen),
                            modifier = Modifier.weight(1.1f),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                        ) {
                            Text(if (enoughPlayers) "开始联机对局" else "等待加入...", fontSize = if (isCompact) 11.5.sp else 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                        }
                    } else {
                        Text("等待房主开始...", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = E3Colors.MutedBrown)
                    }
                }
            }

            GamePhase.VICTORY, GamePhase.DEFEAT -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = if (view.phase == GamePhase.VICTORY) "★ 恭喜达成【同梦】！全员底牌已公开复盘" else "× 回合耗尽未能达成共识，全员底牌已公开复盘",
                        fontWeight = FontWeight.ExtraBold,
                        color = if (view.phase == GamePhase.VICTORY) E3Colors.PositiveGreen else E3Colors.ConflictRed,
                        fontSize = if (isCompact) 11.5.sp else 13.5.sp,
                        modifier = Modifier.weight(1f),
                    )
                    if (isHost) {
                        Button(onClick = onStartOnlineMatch, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)) {
                            Text("再来一局", fontSize = 12.sp, maxLines = 1, softWrap = false)
                        }
                    }
                }
            }

            GamePhase.MILESTONE_SHARE -> {
                val label = if (view.victoryConfig.milestone is MilestoneConfig.HeartToHeart) "心愿分享" else "室友例会（私密递送小纸条）"
                Text("★ 进入【$label】：请在心愿列表中选择 1 条进行分享！", fontWeight = FontWeight.Bold, color = E3Colors.CoralRed, fontSize = 12.sp)
            }

            GamePhase.AWAITING_FEEDBACK -> {
                val last = view.history.lastOrNull()
                Text(
                    text = if (last != null) "${last.actorName} ${last.action.describeZh()} — 请表态：" else "等待队友表态...",
                    fontSize = if (isCompact) 11.5.sp else 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = E3Colors.InkBrown,
                )
                if (canGiveFeedback) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (r in ReactionType.entries) {
                            Button(
                                onClick = { onSubmitFeedback(r) },
                                colors = E3ButtonStyles.primaryColors(
                                    when (r) {
                                        ReactionType.LOVE -> E3Colors.CoralRed
                                        ReactionType.FROWN -> E3Colors.SkyBlue
                                        ReactionType.NEUTRAL -> E3Colors.MutedBrown
                                    }
                                ),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = if (isCompact) 7.dp else 10.dp),
                                modifier = Modifier.weight(1f),
                            ) {
                                Image(
                                    bitmap = imageResource(E3Assets.reaction(r)),
                                    contentDescription = r.zhLabel,
                                    filterQuality = FilterQuality.None,
                                    modifier = Modifier.size(if (isCompact) 17.dp else 20.dp),
                                )
                                Spacer(Modifier.width(5.dp))
                                Text(r.zhLabel, fontSize = if (isCompact) 12.5.sp else 14.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, softWrap = false)
                            }
                        }
                    }
                } else {
                    Text("等待其他室友给出评价（可发气泡互动）：", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = E3Colors.MutedBrown)
                    QuickEmoteStrip(isCompact = isCompact, onSendEmote = onSendEmote)
                }
            }

            GamePhase.PLAYING_ACTION -> {
                if (!isMyTurn) {
                    val activeNick = view.players.firstOrNull { it.seatIndex == view.activeSeatIndex }?.nickname ?: "队友"
                    Text("正在等待【$activeNick】思考装修（点选发送气泡弹幕）：", fontSize = 12.sp, color = E3Colors.MutedBrown)
                    QuickEmoteStrip(isCompact = isCompact, onSendEmote = onSendEmote)
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val prompt = when {
                            previewAction != null -> "预览：${previewAction.describeZh()}"
                            selectedCarSlot != null -> "${selectedCarSlot.first.zhLabel}物品：选择要卸回哪个房间"
                            selectedSlot != null -> {
                                val ex = view.house[selectedSlot.first][selectedSlot.second]
                                if (ex?.isGift == true) "${selectedSlot.first.zhLabel} · 礼物${selectedSlot.second.zhLabel}（不可撤走，可挪去其他空房）"
                                else "${selectedSlot.first.zhLabel} · ${selectedSlot.second.zhLabel}位置（4 种固定配色）"
                            }
                            selectedRoom != null -> "${selectedRoom.zhLabel}：选择要粉刷的墙色，或点击房内家具位置"
                            else -> "轮到你了！点房间刷墙，或点位置放/换/撤家具"
                        }
                        Text(
                            text = prompt,
                            fontSize = if (isCompact) 12.sp else 13.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = E3Colors.InkBrown,
                            modifier = Modifier.weight(1f),
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (selectedSlot != null) {
                                val (rSel, sSel) = selectedSlot
                                val exSel = view.house[rSel][sSel]
                                if (exSel != null && !exSel.isGift && ActionKind.REMOVE in view.victoryConfig.allowedActions) {
                                    val isRemovePicked = previewAction == PlayerAction.RemoveItem(rSel, sSel)
                                    OutlinedButton(
                                        onClick = { onSetPreviewAction(PlayerAction.RemoveItem(rSel, sSel)) },
                                        colors = if (isRemovePicked) E3ButtonStyles.primaryColors(E3Colors.ConflictRed) else E3ButtonStyles.secondaryColors(),
                                        border = BorderStroke(1.5.dp, E3Colors.ConflictRed),
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                        modifier = Modifier.height(if (isCompact) 30.dp else 34.dp),
                                    ) {
                                        Text(
                                            text = "撤走",
                                            fontSize = if (isCompact) 11.5.sp else 13.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = if (isRemovePicked) Color.White else E3Colors.ConflictRed,
                                            maxLines = 1,
                                            softWrap = false,
                                        )
                                    }
                                }
                            }
                            if (meFulfilled && view.victoryConfig.allowPassWhenFulfilled) {
                                Button(
                                    onClick = onPass,
                                    colors = E3ButtonStyles.primaryColors(E3Colors.MintGreen),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 5.dp),
                                ) {
                                    Text("★ 满愿静观", fontSize = if (isCompact) 11.5.sp else 13.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, softWrap = false)
                                }
                            }
                        }
                    }

                    // Special Rule: Child quick move bar
                    val sr = view.victoryConfig.specialRules
                    if (sr.enableChild && view.house.childRoom != null) {
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = "带娃换房" + if (sr.childWanderInterval > 0) "(每${sr.childWanderInterval}回合串门)：" else "：",
                                fontSize = if (isCompact) 10.5.sp else 12.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = E3Colors.CoralRed,
                                maxLines = 1,
                                softWrap = false,
                            )
                            for (r in RoomId.entries) {
                                val here = view.house.childRoom == r
                                val isPrev = previewAction == PlayerAction.MoveChild(r)
                                OutlinedButton(
                                    onClick = { onSetPreviewAction(PlayerAction.MoveChild(r)) },
                                    enabled = !here,
                                    colors = if (isPrev) E3ButtonStyles.primaryColors(E3Colors.CoralRed) else E3ButtonStyles.secondaryColors(),
                                    border = E3ButtonStyles.secondaryBorder(!here),
                                    contentPadding = PaddingValues(horizontal = 9.dp, vertical = 3.dp),
                                    modifier = Modifier.height(if (isCompact) 28.dp else 32.dp),
                                ) {
                                    Text(if (here) "${r.zhLabel}(在)" else r.zhLabel, fontSize = if (isCompact) 10.5.sp else 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                                }
                            }
                        }
                    }

                    // Special Rule: Car unload picker when a car item is selected
                    if (selectedCarSlot != null && sr.enableCar) {
                        val (cZone, cIdx) = selectedCarSlot
                        val carItem = view.house.carItems(cZone).getOrNull(cIdx)
                        if (carItem != null) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text("卸回：", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = E3Colors.InkBrown)
                                for (r in RoomId.entries) {
                                    val canUnload = view.house[r][carItem.type] == null
                                    val isPrev = previewAction == PlayerAction.UnloadFromCar(cZone, cIdx, r)
                                    OutlinedButton(
                                        onClick = { onSetPreviewAction(PlayerAction.UnloadFromCar(cZone, cIdx, r)) },
                                        enabled = canUnload,
                                        colors = if (isPrev) E3ButtonStyles.primaryColors(E3Colors.SkyBlue) else E3ButtonStyles.secondaryColors(),
                                        border = E3ButtonStyles.secondaryBorder(canUnload),
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                        modifier = Modifier.weight(1f),
                                    ) {
                                        Text(if (canUnload) r.zhLabel else "${r.zhLabel}满", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                                    }
                                }
                            }
                        }
                    }

                    if (selectedRoom != null && selectedSlot == null) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            for (col in ItemColor.entries) {
                                val currentWall = view.house[selectedRoom].wallColor
                                val isCurrent = col == currentWall
                                val isPreview = previewAction == PlayerAction.PaintWall(selectedRoom, col)
                                OutlinedButton(
                                    onClick = { onSetPreviewAction(PlayerAction.PaintWall(selectedRoom, col)) },
                                    enabled = !isCurrent,
                                    colors = if (isPreview) E3ButtonStyles.primaryColors(E3Colors.SkyBlue) else E3ButtonStyles.secondaryColors(),
                                    border = BorderStroke(
                                        width = if (isPreview) 2.dp else 1.5.dp,
                                        color = if (isPreview) E3Colors.SkyBlue else if (isCurrent) E3Colors.CardBorderSoft else E3Colors.ButtonBorderStrong,
                                    ),
                                    contentPadding = PaddingValues(horizontal = if (isCompact) 6.dp else 10.dp, vertical = if (isCompact) 6.dp else 9.dp),
                                    modifier = Modifier.weight(1f),
                                ) {
                                    ColorSymbolIcon(
                                        color = col,
                                        size = if (isCompact) 12.dp else 14.dp,
                                        fillOverride = if (isPreview) Color.White else null,
                                        showOutline = false,
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Image(
                                        bitmap = imageResource(E3Assets.paintBucket(col)),
                                        contentDescription = col.zhLabel,
                                        filterQuality = FilterQuality.None,
                                        modifier = Modifier.size(if (isCompact) 15.dp else 18.dp),
                                    )
                                    Spacer(Modifier.width(3.dp))
                                    Text(
                                        text = if (isCurrent) "当前" else "${col.zhLabel}墙",
                                        fontSize = if (isCompact) 11.5.sp else 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        softWrap = false,
                                    )
                                }
                            }
                        }
                    }

                    if (selectedSlot != null) {
                        val (room, slot) = selectedSlot
                        val existing = view.house[room][slot]

                        // Special Rule: Load occupied furniture into Car
                        if (sr.enableCar && existing != null && ActionKind.LOAD_TO_CAR in view.victoryConfig.allowedActions) {
                            val canCabin = view.house.carCabin.size < sr.carCabinCapacity
                            val canRoof = view.house.carRoof.size < sr.carRoofCapacity
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text("装上搬家车：", fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, color = E3Colors.SkyBlue)
                                val prevCabin = previewAction == PlayerAction.LoadToCar(room, slot, CarZone.CABIN)
                                OutlinedButton(
                                    onClick = { onSetPreviewAction(PlayerAction.LoadToCar(room, slot, CarZone.CABIN)) },
                                    enabled = canCabin,
                                    colors = if (prevCabin) E3ButtonStyles.primaryColors(E3Colors.SkyBlue) else E3ButtonStyles.secondaryColors(),
                                    border = E3ButtonStyles.secondaryBorder(canCabin),
                                    modifier = Modifier.weight(1f),
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                ) {
                                    Text(if (canCabin) "装入车内" else "车内已满", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                                val prevRoof = previewAction == PlayerAction.LoadToCar(room, slot, CarZone.ROOF)
                                OutlinedButton(
                                    onClick = { onSetPreviewAction(PlayerAction.LoadToCar(room, slot, CarZone.ROOF)) },
                                    enabled = canRoof,
                                    colors = if (prevRoof) E3ButtonStyles.primaryColors(E3Colors.SkyBlue) else E3ButtonStyles.secondaryColors(),
                                    border = E3ButtonStyles.secondaryBorder(canRoof),
                                    modifier = Modifier.weight(1f),
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                ) {
                                    Text(if (canRoof) "绑上车顶" else "车顶已满", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }

                        if (existing != null && existing.isGift) {
                            // Gift furniture: cannot remove or replace, only move to another room with matching empty slot
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text("挪去：", fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, color = E3Colors.GoldAccent)
                                for (dest in RoomId.entries) {
                                    if (dest == room) continue
                                    val canMove = view.house[dest][slot] == null
                                    val isPrev = previewAction == PlayerAction.MoveGift(room, slot, dest)
                                    OutlinedButton(
                                        onClick = { onSetPreviewAction(PlayerAction.MoveGift(room, slot, dest)) },
                                        enabled = canMove,
                                        colors = if (isPrev) E3ButtonStyles.primaryColors(E3Colors.GoldAccent) else E3ButtonStyles.secondaryColors(),
                                        border = E3ButtonStyles.secondaryBorder(canMove),
                                        modifier = Modifier.weight(1f),
                                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 5.dp),
                                    ) {
                                        Text(if (canMove) dest.zhLabel else "${dest.zhLabel}有物", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                                    }
                                }
                            }
                        } else if (existing == null && ActionKind.ADD !in view.victoryConfig.allowedActions) {
                            Text(
                                text = "本关禁止新购家具，请点击已有家具装车/更换，或点击上方搬家车物品卸回此空位。",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = E3Colors.MutedBrown,
                            )
                        } else {
                            // Single row of the 4 valid non-orthogonal catalog items for this slot
                            val allowPlaceOrSwap = if (existing == null) ActionKind.ADD in view.victoryConfig.allowedActions else ActionKind.SWAP in view.victoryConfig.allowedActions
                            if (allowPlaceOrSwap) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    for (candidate in FurnitureCatalog.itemsForSlot(slot)) {
                                        val isExisting = candidate.sameAppearance(existing)
                                        val action = if (existing == null) PlayerAction.AddItem(room, candidate) else PlayerAction.SwapItem(room, candidate)
                                        val isPicked = previewAction == action
                                        val colorTint = E3Colors.of(candidate.color)
                                        Row(
                                            modifier = Modifier
                                                .weight(1f)
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(
                                                    when {
                                                        isPicked -> E3Colors.GoldBg
                                                        isExisting -> E3Colors.DisabledSurface
                                                        else -> colorTint.copy(alpha = 0.12f)
                                                    }
                                                )
                                                .border(
                                                    width = if (isPicked) 2.2.dp else 1.5.dp,
                                                    color = if (isPicked) E3Colors.GoldAccent else if (isExisting) E3Colors.CardBorderSoft else colorTint.copy(alpha = 0.72f),
                                                    shape = RoundedCornerShape(10.dp),
                                                )
                                                .clickable(enabled = !isExisting) { onSetPreviewAction(action) }
                                                .padding(horizontal = if (isCompact) 4.dp else 8.dp, vertical = if (isCompact) 6.dp else 8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.Center,
                                        ) {
                                            Image(
                                                bitmap = imageResource(E3Assets.furniture(candidate)),
                                                contentDescription = candidate.zhName(),
                                                filterQuality = FilterQuality.None,
                                                modifier = Modifier.size(if (isCompact) 28.dp else 38.dp),
                                            )
                                            Spacer(Modifier.width(if (isCompact) 4.dp else 6.dp))
                                            Column(horizontalAlignment = Alignment.Start) {
                                                Text(
                                                    text = candidate.style.zhLabel,
                                                    fontSize = if (isCompact) 11.sp else 12.5.sp,
                                                    fontWeight = FontWeight.ExtraBold,
                                                    color = if (isExisting) E3Colors.DisabledText else E3Colors.InkBrown,
                                                    maxLines = 1,
                                                    softWrap = false,
                                                )
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                                                ) {
                                                    ColorSymbolIcon(
                                                        color = candidate.color,
                                                        size = if (isCompact) 10.dp else 12.dp,
                                                        showOutline = false,
                                                    )
                                                    Text(
                                                        text = if (isExisting) "已有" else candidate.color.zhLabel,
                                                        fontSize = if (isCompact) 10.sp else 11.5.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = if (isExisting) E3Colors.DisabledText else E3Colors.MutedBrown,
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

                    if (previewAction != null) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            OutlinedButton(
                                onClick = { onSetPreviewAction(null) },
                                colors = E3ButtonStyles.secondaryColors(),
                                border = E3ButtonStyles.secondaryBorder(true),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 7.dp),
                            ) {
                                Text("取消预览", fontSize = if (isCompact) 12.sp else 13.5.sp, fontWeight = FontWeight.Bold)
                            }
                            Spacer(Modifier.width(10.dp))
                            Button(
                                onClick = onConfirmPreviewAction,
                                colors = E3ButtonStyles.primaryColors(E3Colors.MintGreen),
                                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 7.dp),
                            ) {
                                Text("确认提交", fontSize = if (isCompact) 12.5.sp else 14.sp, fontWeight = FontWeight.ExtraBold)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SideInfoPanel(
    view: ProjectedPlayerView,
    myPlayerId: String,
    isCompact: Boolean,
    activeTab: InfoTab,
    pinnedConditionId: String?,
    scratchpadText: String,
    onTabChange: (InfoTab) -> Unit,
    onHoverCondition: (ConditionHighlightSet?) -> Unit,
    onTogglePin: (String) -> Unit,
    onScratchpadChange: (String) -> Unit,
    onSubmitMilestoneShare: (String, String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val isMilestoneMyTurn = view.phase == GamePhase.MILESTONE_SHARE &&
        view.players.firstOrNull { it.playerId == myPlayerId }?.hasSubmittedMilestone == false
    val otherPlayers = view.players.filter { it.playerId != myPlayerId }
    var selectedRecipientId by remember(otherPlayers) { mutableStateOf(otherPlayers.firstOrNull()?.playerId) }

    Column(
        modifier = modifier
            .background(E3Colors.CardSurface, RoundedCornerShape(14.dp))
            .border(1.5.dp, E3Colors.CardBorder, RoundedCornerShape(14.dp))
            .padding(if (isCompact) 8.dp else 12.dp),
        verticalArrangement = Arrangement.spacedBy(if (isCompact) 6.dp else 10.dp),
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (tab in InfoTab.entries) {
                val sel = tab == activeTab
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (sel) E3Colors.CoralRed else E3Colors.CreamBg)
                        .clickable { onTabChange(tab) }
                        .padding(vertical = if (isCompact) 5.dp else 7.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = tab.label,
                        fontSize = if (isCompact) 11.5.sp else 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (sel) Color.White else E3Colors.InkBrown,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }

        when (activeTab) {
            InfoTab.WISHES -> {
                Column(
                    modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(if (isCompact) 6.dp else 8.dp),
                ) {
                    if (view.phase == GamePhase.LOBBY) {
                        Text("准备就绪后，房主点击「开始联机对局」即可分发各自的秘密心愿卡！", fontSize = 12.sp, color = E3Colors.MutedBrown)
                    } else {
                        val satCount = view.myConditions.count { it.isSatisfied }
                        val totalCount = view.myConditions.size
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = if (isCompact) "我的秘密心愿（点击高亮画板）" else "我的秘密心愿（悬停/点击高亮画板）",
                                fontWeight = FontWeight.Bold,
                                fontSize = if (isCompact) 12.sp else 13.sp,
                                color = E3Colors.InkBrown,
                            )
                            Text(
                                text = if (totalCount > 0 && satCount == totalCount) "★ 全部达成" else "$satCount / $totalCount",
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 12.sp,
                                color = if (totalCount > 0 && satCount == totalCount) E3Colors.PositiveGreen else E3Colors.CoralRed,
                            )
                        }

                        if (isMilestoneMyTurn && view.victoryConfig.milestone is MilestoneConfig.HouseMeeting) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(E3Colors.GoldBg, RoundedCornerShape(10.dp))
                                    .horizontalScroll(rememberScrollState())
                                    .padding(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text("悄悄递给：", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = E3Colors.InkBrown)
                                for (other in otherPlayers) {
                                    val sel = selectedRecipientId == other.playerId
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(if (sel) E3Colors.CoralRed else Color.White)
                                            .clickable { selectedRecipientId = other.playerId }
                                            .padding(horizontal = 8.dp, vertical = 3.dp),
                                    ) {
                                        Text(other.nickname, fontSize = 11.sp, color = if (sel) Color.White else E3Colors.InkBrown)
                                    }
                                }
                            }
                        }

                        for (trace in view.myConditions) {
                            val handedRecipient = view.myHandedOutNotes[trace.conditionId]?.let { rid ->
                                view.players.firstOrNull { it.playerId == rid }?.nickname
                            }
                            ConditionCard(
                                trace = trace,
                                isCompact = isCompact,
                                isPinned = pinnedConditionId == trace.conditionId,
                                subtitle = handedRecipient?.let { "已悄悄递给：$it" },
                                actionButtonLabel = if (isMilestoneMyTurn) {
                                    if (view.victoryConfig.milestone is MilestoneConfig.HeartToHeart) "公开此条" else "递出纸条"
                                } else null,
                                onActionClick = { onSubmitMilestoneShare(trace.conditionId, selectedRecipientId) },
                                onHover = onHoverCondition,
                                onClick = { onTogglePin(trace.conditionId) },
                            )
                        }

                        if (view.knownTeammateConditions.isNotEmpty()) {
                            Spacer(Modifier.height(2.dp))
                            HorizontalDivider(color = E3Colors.CardBorderSoft)
                            Text("队友公开 / 递给我的小纸条", fontWeight = FontWeight.Bold, fontSize = 12.sp, color = E3Colors.InkBrown)
                            for (trace in view.knownTeammateConditions) {
                                val tag = if (trace.visibility == ConditionVisibility.PRIVATE_NOTE_RECEIVED) {
                                    "[私密纸条] 来自 ${trace.ownerName}"
                                } else {
                                    "[公开心愿] 来自 ${trace.ownerName}"
                                }
                                ConditionCard(
                                    trace = trace,
                                    isCompact = isCompact,
                                    isPinned = pinnedConditionId == trace.conditionId,
                                    subtitle = tag,
                                    actionButtonLabel = null,
                                    onActionClick = {},
                                    onHover = onHoverCondition,
                                    onClick = { onTogglePin(trace.conditionId) },
                                )
                            }
                        }

                        if (view.postGameAllCards != null) {
                            Spacer(Modifier.height(4.dp))
                            HorizontalDivider(color = E3Colors.CardBorderSoft)
                            Text("复盘：全员底牌大公开", fontWeight = FontWeight.ExtraBold, fontSize = 12.5.sp, color = E3Colors.CoralRed)
                            for (card in view.postGameAllCards!!) {
                                Text("【${card.nickname}】", fontWeight = FontWeight.Bold, fontSize = 11.5.sp, color = E3Colors.InkBrown)
                                for (trace in card.conditions) {
                                    ConditionCard(
                                        trace = trace,
                                        isCompact = isCompact,
                                        isPinned = pinnedConditionId == trace.conditionId,
                                        subtitle = null,
                                        actionButtonLabel = null,
                                        onActionClick = {},
                                        onHover = onHoverCondition,
                                        onClick = { onTogglePin(trace.conditionId) },
                                    )
                                }
                            }
                        }
                    }
                }
            }

            InfoTab.HISTORY -> {
                Column(
                    modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (view.history.isEmpty()) {
                        Text("尚无装修记录", fontSize = 12.sp, color = E3Colors.MutedBrown)
                    } else {
                        for (entry in view.history.asReversed()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(E3Colors.CreamBg, RoundedCornerShape(10.dp))
                                    .border(1.dp, E3Colors.CardBorderSoft, RoundedCornerShape(10.dp))
                                    .padding(8.dp),
                            ) {
                                Text(
                                    "R${entry.round} · ${entry.actorName} ${entry.action.describeZh()}",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = E3Colors.InkBrown,
                                )
                                if (entry.reactions.isNotEmpty()) {
                                    Spacer(Modifier.height(2.dp))
                                    val summary = entry.reactions.entries.joinToString(" | ") { (pid, r) ->
                                        val nick = view.players.firstOrNull { it.playerId == pid }?.nickname ?: pid
                                        "$nick: ${r.zhLabel}"
                                    }
                                    Text(summary, fontSize = 11.sp, color = E3Colors.MutedBrown)
                                }
                            }
                        }
                    }
                }
            }

            InfoTab.SCRATCHPAD -> {
                OutlinedTextField(
                    value = scratchpadText,
                    onValueChange = onScratchpadChange,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    label = { Text("本地私密推理笔记（不会同步给队友）") },
                )
            }
        }
    }
}

@Composable
private fun ConditionCard(
    trace: ConditionEvalTrace,
    isCompact: Boolean,
    isPinned: Boolean,
    subtitle: String?,
    actionButtonLabel: String?,
    onActionClick: () -> Unit,
    onHover: (ConditionHighlightSet?) -> Unit,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isHovered by interactionSource.collectIsHoveredAsState()

    LaunchedEffect(isHovered, trace.highlight) {
        if (isHovered) onHover(trace.highlight) else onHover(null)
    }
    DisposableEffect(Unit) {
        onDispose { onHover(null) }
    }

    val bg = when {
        isHovered || isPinned -> E3Colors.GoldBg
        trace.isSatisfied -> E3Colors.PositiveBg
        else -> E3Colors.CreamBg
    }
    val borderColor = when {
        isHovered || isPinned -> E3Colors.GoldAccent
        trace.delta == ConditionDelta.NEWLY_BROKEN -> E3Colors.ConflictRed
        trace.isSatisfied -> E3Colors.PositiveGreen
        else -> E3Colors.CardBorderSoft
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(bg)
            .border(if (isHovered || isPinned) 2.dp else 1.2.dp, borderColor, RoundedCornerShape(10.dp))
            .hoverable(interactionSource = interactionSource)
            .clickable(onClick = onClick)
            .padding(horizontal = if (isCompact) 8.dp else 10.dp, vertical = if (isCompact) 7.dp else 9.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.weight(1f).padding(end = 6.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(16.dp)
                        .background(if (trace.isSatisfied) E3Colors.PositiveGreen else E3Colors.CoralRed, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = if (trace.isSatisfied) "✓" else "!",
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Black,
                        color = Color.White,
                    )
                }
                Text(
                    text = trace.formattedTextZh,
                    fontSize = if (isCompact) 11.5.sp else 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = E3Colors.InkBrown,
                )
            }
            trace.progressBadge?.let { badge ->
                Box(
                    modifier = Modifier
                        .background(Color.White, RoundedCornerShape(6.dp))
                        .border(1.dp, borderColor, RoundedCornerShape(6.dp))
                        .padding(horizontal = 5.dp, vertical = 1.dp),
                ) {
                    Text(badge, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = E3Colors.InkBrown, maxLines = 1, softWrap = false)
                }
            }
        }

        val deltaTag = when (trace.delta) {
            ConditionDelta.NEWLY_SATISFIED -> "★ 刚达成！"
            ConditionDelta.NEWLY_BROKEN -> "! 刚被破坏"
            else -> null
        }
        if (subtitle != null || deltaTag != null || actionButtonLabel != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = listOfNotNull(subtitle, deltaTag).joinToString(" · "),
                    fontSize = 10.sp,
                    color = if (trace.delta == ConditionDelta.NEWLY_BROKEN) E3Colors.ConflictRed else E3Colors.MutedBrown,
                    modifier = Modifier.weight(1f),
                )
                if (actionButtonLabel != null) {
                    Button(
                        onClick = onActionClick,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                        modifier = Modifier.height(24.dp),
                    ) {
                        Text(actionButtonLabel, fontSize = 10.5.sp)
                    }
                }
            }
        }
    }
}
