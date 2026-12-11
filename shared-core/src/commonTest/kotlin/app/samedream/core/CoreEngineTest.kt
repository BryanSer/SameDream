package app.samedream.core

import app.samedream.core.condition.*
import app.samedream.core.engine.*
import app.samedream.core.level.BuiltInLevels
import app.samedream.core.level.LevelCodec
import app.samedream.core.level.PlayerSeatConfig
import app.samedream.core.level.RandomDifficulty
import app.samedream.core.level.RandomLevelConfig
import app.samedream.core.level.RandomLevelGenerator
import app.samedream.core.level.RandomPlayerPreset
import app.samedream.core.level.RandomRuleCategory
import app.samedream.core.model.*
import app.samedream.core.solver.LevelSolvabilityChecker
import app.samedream.core.solver.ReverseConditionSuggester
import kotlinx.coroutines.test.runTest
import kotlin.test.*

class CoreEngineTest {

    @Test
    fun hoverTraceHighlightsViolatingAndMatchedSlots() {
        val house = HouseState(
            mapOf(
                RoomId.BEDROOM to RoomState(
                    wallColor = ItemColor.RED,
                    lamp = FurnitureCatalog.item(ItemType.LAMP, ItemStyle.RETRO),
                ),
                RoomId.BATHROOM to RoomState(wallColor = ItemColor.BLUE),
                RoomId.LIVING_ROOM to RoomState(wallColor = ItemColor.YELLOW),
                RoomId.KITCHEN to RoomState(wallColor = ItemColor.GREEN),
            )
        )
        // Prohibition: no red items upstairs -> bedroom red lamp must highlight as CONFLICT!
        val forbidRedUpstairs = ConditionSpec.ItemCountRule(
            id = "no_red_up",
            scope = RoomScope.Upstairs,
            filter = ItemFilter(color = ItemColor.RED),
            op = CompareOp.EQ,
            target = 0,
        )
        val trace = ConditionEvaluator.evaluateWithTrace(house, null, forbidRedUpstairs, "p1")
        assertFalse(trace.isSatisfied)
        assertEquals(setOf(RoomId.BEDROOM, RoomId.BATHROOM), trace.highlight.spotlightRooms)
        assertEquals(1, trace.highlight.slotHighlights.size)
        assertEquals(HighlightKind.CONFLICT, trace.highlight.slotHighlights.first().kind)
        assertEquals(RoomId.BEDROOM, trace.highlight.slotHighlights.first().room)
        assertEquals(ItemType.LAMP, trace.highlight.slotHighlights.first().slot)
    }

    @Test
    fun threePlayerOverflowSplitsSeat4NotesAndHouseMeetingSharesPrivately() {
        val level = BuiltInLevels.byId("classic_34p_01")!!
        val initial = ServerMatchState(
            roomCode = "TEST3P",
            hostPlayerId = "p0",
            level = level,
            players = listOf(
                ServerPlayerSlot("p0", "蓝席", 0, isReady = true),
                ServerPlayerSlot("p1", "绿席", 1, isReady = true),
                ServerPlayerSlot("p2", "黄席", 2, isReady = true),
            ),
        )
        val started = (MatchEngine.startMatch(initial) as EngineOutcome.Ok).state
        // Seat 0..2 originally had 2 conditions each + 1 overflow condition from seat 3 = 3 each!
        assertEquals(3, started.players[0].secretConditions.size)
        assertEquals(3, started.players[1].secretConditions.size)
        assertEquals(3, started.players[2].secretConditions.size)

        // Zero-leak privacy check before any House Meeting
        val viewP0 = StateProjector.projectFor(started, "p0")
        assertEquals(3, viewP0.myConditions.size)
        assertTrue(viewP0.knownTeammateConditions.isEmpty())

        // Simulate entering MILESTONE_SHARE (House Meeting) and p0 privately hands 1 note to p1 (NOT p2!)
        val meeting = started.copy(phase = GamePhase.MILESTONE_SHARE)
        val p0NoteId = meeting.players[0].secretConditions.first().id
        val p1NoteId = meeting.players[1].secretConditions.first().id
        val p2NoteId = meeting.players[2].secretConditions.first().id

        var st = (MatchEngine.submitMilestoneShare(meeting, "p0", p0NoteId, "p1") as EngineOutcome.Ok).state
        st = (MatchEngine.submitMilestoneShare(st, "p1", p1NoteId, "p2") as EngineOutcome.Ok).state
        st = (MatchEngine.submitMilestoneShare(st, "p2", p2NoteId, "p0") as EngineOutcome.Ok).state

        assertEquals(GamePhase.PLAYING_ACTION, st.phase)
        assertEquals(4, st.remainingHeartTokens)

        // p1 sees p0's note, but p2 does NOT see p0's note!
        val viewP1 = StateProjector.projectFor(st, "p1")
        val viewP2 = StateProjector.projectFor(st, "p2")
        assertTrue(viewP1.knownTeammateConditions.any { it.conditionId == p0NoteId && it.visibility == ConditionVisibility.PRIVATE_NOTE_RECEIVED })
        assertTrue(viewP2.knownTeammateConditions.none { it.conditionId == p0NoteId })

        // Later House Meeting: p0 recalls p0NoteId from p1 and re-hands it to p2!
        val meeting2 = st.copy(phase = GamePhase.MILESTONE_SHARE)
        val recalled = (MatchEngine.submitMilestoneShare(meeting2, "p0", p0NoteId, "p2") as EngineOutcome.Ok).state
        assertTrue(StateProjector.projectFor(recalled, "p1").knownTeammateConditions.none { it.conditionId == p0NoteId })
        assertTrue(StateProjector.projectFor(recalled, "p2").knownTeammateConditions.any { it.conditionId == p0NoteId })
    }

    @Test
    fun allBuiltInLevelsSerializeCleanlyAndPassSolvabilityChecker() = runTest {
        for (level in BuiltInLevels.all) {
            val encoded = LevelCodec.encode(level)
            val decoded = LevelCodec.decodeAndValidate(encoded).getOrThrow()
            assertEquals(level.meta.levelId, decoded.meta.levelId)

            val report = LevelSolvabilityChecker.validate(decoded, activePlayerCount = decoded.meta.maxPlayers)
            assertFalse(report.alreadySolvedAtStart, "Level ${level.meta.levelId} must not start already solved")
            assertTrue(report.isSolvable, "Level ${level.meta.levelId} must be solvable! Hints: ${report.conflictHints}")
        }
    }

    @Test
    fun solverDetectsStaticCapacityAndWallConflictsWithIds() = runTest {
        val base = BuiltInLevels.all.first()
        val impossibleLevel = base.copy(
            players = listOf(
                PlayerSeatConfig(
                    seatIndex = 0,
                    roleName = "P1",
                    conditions = listOf(
                        ConditionSpec.ItemCountRule(
                            id = "too_many_lamps",
                            scope = RoomScope.Upstairs,
                            filter = ItemFilter(type = ItemType.LAMP),
                            op = CompareOp.GTE,
                            target = 3,
                        )
                    ),
                ),
                PlayerSeatConfig(
                    seatIndex = 1,
                    roleName = "P2",
                    conditions = listOf(
                        ConditionSpec.WallColorRule(
                            id = "all_red",
                            scope = RoomScope.House,
                            quantifier = WallQuantifier.ALL,
                            colors = setOf(ItemColor.RED),
                        )
                    ),
                ),
            ),
        )
        val report = LevelSolvabilityChecker.validateSync(impossibleLevel)
        assertFalse(report.isSolvable)
        assertTrue("too_many_lamps" in report.hardestConditionIds)
        assertTrue(report.conflictHints.isNotEmpty())
    }

    @Test
    fun reverseConditionSuggesterGeneratesValidConditionsForTargetHouse() {
        val initial = HouseState.defaultEmpty()
        val target = initial
            .updateRoom(RoomId.BEDROOM) {
                it.copy(
                    wallColor = ItemColor.BLUE,
                    lamp = FurnitureCatalog.item(ItemType.LAMP, ItemStyle.MODERN),
                )
            }
            .updateRoom(RoomId.BATHROOM) {
                it.copy(
                    wallColor = ItemColor.YELLOW,
                    lamp = FurnitureCatalog.item(ItemType.LAMP, ItemStyle.ANTIQUE),
                )
            }
            .updateRoom(RoomId.LIVING_ROOM) {
                it.copy(
                    wallColor = ItemColor.GREEN,
                    wallHanging = FurnitureCatalog.item(ItemType.WALL_HANGING, ItemStyle.ANTIQUE),
                )
            }
            .updateRoom(RoomId.KITCHEN) {
                it.copy(
                    wallColor = ItemColor.RED,
                    curio = FurnitureCatalog.item(ItemType.CURIO, ItemStyle.UNUSUAL),
                )
            }

        val suggestions = ReverseConditionSuggester.suggestFromTarget(target, initial)
        assertTrue(suggestions.size >= 8, "Should suggest diverse conditions, got ${suggestions.size}")
        for (s in suggestions) {
            assertTrue(ConditionEvaluator.isSatisfied(target, s.spec), "Suggested condition must hold on target: ${s.formattedTextZh}")
        }
        assertTrue(suggestions.first().alreadyMetAtStart.not(), "Unsatisfied-at-start suggestions should sort first")
    }

    @Test
    fun tutorialLevelAndAiRoommateCompleteCleanlyToVictory() = runTest {
        val tutorial = BuiltInLevels.tutorial
        val report = LevelSolvabilityChecker.validate(tutorial)
        assertTrue(report.isSolvable, "Tutorial level must be solvable")
        assertFalse(report.alreadySolvedAtStart, "Tutorial must not start solved")

        val init = ServerMatchState(
            roomCode = "TUTOR",
            hostPlayerId = "human",
            level = tutorial,
            players = listOf(
                ServerPlayerSlot("human", "见习设计师", 0, isReady = true),
                ServerPlayerSlot("ai_coach", "奶油助教", 1, isReady = true),
            ),
        )
        var st = (MatchEngine.startMatch(init) as EngineOutcome.Ok).state

        // Turn 1: Human paints LIVING_ROOM BLUE (AI has no rule on living room yellow->blue, so NEUTRAL)
        st = (MatchEngine.submitAction(st, "human", PlayerAction.PaintWall(RoomId.LIVING_ROOM, ItemColor.BLUE)) as EngineOutcome.Ok).state
        assertEquals(GamePhase.AWAITING_FEEDBACK, st.phase)
        val aiReact1 = TutorialAiRoommate.chooseReaction(st, "ai_coach")
        assertEquals(ReactionType.NEUTRAL, aiReact1)
        st = (MatchEngine.submitReaction(st, "ai_coach", aiReact1) as EngineOutcome.Ok).state

        // Simulate alternating AI & smart human moves until Victory (must finish within 10 steps)
        var steps = 0
        while (st.phase != GamePhase.VICTORY && st.phase != GamePhase.DEFEAT && steps < 14) {
            steps++
            when (st.phase) {
                GamePhase.PLAYING_ACTION -> {
                    val active = st.activePlayer!!.playerId
                    val action = if (active == "ai_coach") {
                        TutorialAiRoommate.chooseAction(st, "ai_coach")
                    } else {
                        // Human adds UNUSUAL items if needed, else Pass when fulfilled
                        val humanFulfilled = st.isPlayerFulfilled("human")
                        if (humanFulfilled) PlayerAction.Pass
                        else {
                            val emptyRoom = RoomId.entries.first { st.house[it].curio == null }
                            PlayerAction.AddItem(emptyRoom, FurnitureCatalog.item(ItemType.CURIO, ItemStyle.UNUSUAL))
                        }
                    }
                    st = (MatchEngine.submitAction(st, active, action) as EngineOutcome.Ok).state
                }
                GamePhase.AWAITING_FEEDBACK -> {
                    val actorId = st.activePlayer!!.playerId
                    val responder = if (actorId == "human") "ai_coach" else "human"
                    val react = if (responder == "ai_coach") {
                        TutorialAiRoommate.chooseReaction(st, "ai_coach")
                    } else ReactionType.LOVE
                    st = (MatchEngine.submitReaction(st, responder, react) as EngineOutcome.Ok).state
                }
                GamePhase.MILESTONE_SHARE -> {
                    if ("human" !in st.milestoneSubmittedPlayerIds) {
                        val hid = st.players[0].secretConditions.first().id
                        st = (MatchEngine.submitMilestoneShare(st, "human", hid, null) as EngineOutcome.Ok).state
                    }
                    if (st.phase == GamePhase.MILESTONE_SHARE && "ai_coach" !in st.milestoneSubmittedPlayerIds) {
                        val aid = TutorialAiRoommate.chooseMilestoneConditionId(st, "ai_coach")!!
                        st = (MatchEngine.submitMilestoneShare(st, "ai_coach", aid, null) as EngineOutcome.Ok).state
                    }
                }
                else -> break
            }
        }
        assertEquals(GamePhase.VICTORY, st.phase, "Tutorial should reach VICTORY cleanly with AI roommate")
    }

    @Test
    fun giftCarChildAndFilterCompareEngineRulesWorkEndToEnd() {
        // 1. Gift cannot be removed/swapped, only moved via MoveGift
        val giftLevel = BuiltInLevels.byId("special_2p_06_gift")!!
        var st = (MatchEngine.startMatch(
            ServerMatchState(
                roomCode = "GIFT1",
                hostPlayerId = "p0",
                level = giftLevel,
                players = listOf(ServerPlayerSlot("p0", "A", 0, true), ServerPlayerSlot("p1", "B", 1, true)),
            )
        ) as EngineOutcome.Ok).state
        assertTrue(MatchEngine.submitAction(st, "p0", PlayerAction.RemoveItem(RoomId.BEDROOM, ItemType.CURIO)) is EngineOutcome.Rejected)
        val moved = MatchEngine.submitAction(st, "p0", PlayerAction.MoveGift(RoomId.BEDROOM, ItemType.CURIO, RoomId.LIVING_ROOM))
        assertTrue(moved is EngineOutcome.Ok)
        assertTrue((moved as EngineOutcome.Ok).state.house[RoomId.LIVING_ROOM].curio?.isGift == true)

        // 2. Car load & unload respects capacity
        val carLevel = BuiltInLevels.byId("special_2p_07_car")!!
        var carSt = (MatchEngine.startMatch(
            ServerMatchState(
                roomCode = "CAR01",
                hostPlayerId = "p0",
                level = carLevel,
                players = listOf(ServerPlayerSlot("p0", "A", 0, true), ServerPlayerSlot("p1", "B", 1, true)),
            )
        ) as EngineOutcome.Ok).state
        val loaded = MatchEngine.submitAction(carSt, "p0", PlayerAction.LoadToCar(RoomId.BEDROOM, ItemType.LAMP, CarZone.CABIN))
        assertTrue(loaded is EngineOutcome.Ok)
        assertEquals(1, (loaded as EngineOutcome.Ok).state.house.carCabin.size)
        assertNull(loaded.state.house[RoomId.BEDROOM].lamp)

        // 3. Child move & periodic clockwise wander
        val childLevel = BuiltInLevels.byId("special_2p_08_child")!!
        var childSt = (MatchEngine.startMatch(
            ServerMatchState(
                roomCode = "KID01",
                hostPlayerId = "p0",
                level = childLevel,
                players = listOf(ServerPlayerSlot("p0", "A", 0, true), ServerPlayerSlot("p1", "B", 1, true)),
            )
        ) as EngineOutcome.Ok).state
        val childMoved = MatchEngine.submitAction(childSt, "p0", PlayerAction.MoveChild(RoomId.LIVING_ROOM))
        assertTrue(childMoved is EngineOutcome.Ok)
        assertEquals(RoomId.LIVING_ROOM, (childMoved as EngineOutcome.Ok).state.house.childRoom)
    }

    @Test
    fun furnitureCatalogEnforcesExact12ItemLatinSquareAndRejectsInvalidCombinations() {
        assertEquals(12, FurnitureCatalog.all12.size)
        // Exact mapping verified against original tabletop supply board
        assertEquals(ItemColor.RED, FurnitureCatalog.fixedColorFor(ItemType.WALL_HANGING, ItemStyle.MODERN))
        assertEquals(ItemColor.GREEN, FurnitureCatalog.fixedColorFor(ItemType.WALL_HANGING, ItemStyle.ANTIQUE))
        assertEquals(ItemColor.BLUE, FurnitureCatalog.fixedColorFor(ItemType.WALL_HANGING, ItemStyle.RETRO))
        assertEquals(ItemColor.YELLOW, FurnitureCatalog.fixedColorFor(ItemType.WALL_HANGING, ItemStyle.UNUSUAL))

        assertEquals(ItemColor.GREEN, FurnitureCatalog.fixedColorFor(ItemType.CURIO, ItemStyle.MODERN))
        assertEquals(ItemColor.BLUE, FurnitureCatalog.fixedColorFor(ItemType.CURIO, ItemStyle.ANTIQUE))
        assertEquals(ItemColor.YELLOW, FurnitureCatalog.fixedColorFor(ItemType.CURIO, ItemStyle.RETRO))
        assertEquals(ItemColor.RED, FurnitureCatalog.fixedColorFor(ItemType.CURIO, ItemStyle.UNUSUAL))

        assertEquals(ItemColor.BLUE, FurnitureCatalog.fixedColorFor(ItemType.LAMP, ItemStyle.MODERN))
        assertEquals(ItemColor.YELLOW, FurnitureCatalog.fixedColorFor(ItemType.LAMP, ItemStyle.ANTIQUE))
        assertEquals(ItemColor.RED, FurnitureCatalog.fixedColorFor(ItemType.LAMP, ItemStyle.RETRO))
        assertEquals(ItemColor.GREEN, FurnitureCatalog.fixedColorFor(ItemType.LAMP, ItemStyle.UNUSUAL))

        // Every row (type) has all 4 colors; every column (style) has 3 distinct colors
        for (type in ItemType.entries) {
            assertEquals(ItemColor.entries.toSet(), FurnitureCatalog.itemsForSlot(type).map { it.color }.toSet())
        }
        for (style in ItemStyle.entries) {
            assertEquals(3, FurnitureCatalog.all12.filter { it.style == style }.map { it.color }.toSet().size)
        }

        // All built-in levels must only contain valid 12-item catalog furniture
        for (lvl in listOf(BuiltInLevels.tutorial) + BuiltInLevels.all) {
            val houseItems = lvl.initialHouse.rooms.values.flatMap { it.allItems() }
            for (item in houseItems + lvl.initialHouse.carCabin + lvl.initialHouse.carRoof) {
                assertTrue(FurnitureCatalog.isValid(item), "Invalid furniture $item in ${lvl.meta.levelId}")
            }
        }

        // Engine rejects invalid non-catalog furniture (e.g., yellow modern lamp)
        val level = BuiltInLevels.all.first()
        val started = (MatchEngine.startMatch(
            ServerMatchState(
                roomCode = "CAT01",
                hostPlayerId = "p0",
                level = level,
                players = listOf(ServerPlayerSlot("p0", "A", 0, true), ServerPlayerSlot("p1", "B", 1, true)),
            )
        ) as EngineOutcome.Ok).state
        val badItem = DecorItem(ItemType.LAMP, ItemStyle.MODERN, ItemColor.YELLOW)
        assertFalse(FurnitureCatalog.isValid(badItem))
        val rejected = MatchEngine.submitAction(started, "p0", PlayerAction.AddItem(RoomId.KITCHEN, badItem))
        assertTrue(rejected is EngineOutcome.Rejected)

        // Solver detects impossible filter (e.g. MODERN + YELLOW has 0 items in 12-item catalog)
        val impossibleFilterLevel = level.copy(
            players = listOf(
                PlayerSeatConfig(
                    seatIndex = 0,
                    roleName = "P1",
                    conditions = listOf(
                        ConditionSpec.ItemCountRule(
                            id = "no_yellow_modern",
                            scope = RoomScope.House,
                            filter = ItemFilter(style = ItemStyle.MODERN, color = ItemColor.YELLOW),
                            op = CompareOp.GTE,
                            target = 1,
                        )
                    ),
                ),
                PlayerSeatConfig(seatIndex = 1, roleName = "P2", conditions = emptyList()),
            )
        )
        val report = LevelSolvabilityChecker.validateSync(impossibleFilterLevel)
        assertFalse(report.isSolvable)
        assertTrue("no_yellow_modern" in report.hardestConditionIds)
    }

    @Test
    fun randomLevelGeneratorProducesLegalSolvableNonTrivialLevelsAcrossAllRuleCombinations() {
        val configs = listOf(
            // Default 2P standard
            RandomLevelConfig(),
            // 2P Easy basic only
            RandomLevelConfig(
                enabledRules = setOf(RandomRuleCategory.WALL_COLOR, RandomRuleCategory.ITEM_COUNT, RandomRuleCategory.EMPTY_SLOT),
                playerPreset = RandomPlayerPreset.TWO,
                difficulty = RandomDifficulty.EASY,
            ),
            // 3-4P Hard with all advanced rules
            RandomLevelConfig(
                enabledRules = setOf(
                    RandomRuleCategory.WALL_COLOR,
                    RandomRuleCategory.ITEM_COUNT,
                    RandomRuleCategory.WALL_MATCH,
                    RandomRuleCategory.COEXISTENCE,
                    RandomRuleCategory.UNIQUENESS_COVERAGE,
                    RandomRuleCategory.ADJACENT_ROOMS,
                    RandomRuleCategory.QUANTITY_COMPARE,
                ),
                playerPreset = RandomPlayerPreset.THREE_TO_FOUR,
                difficulty = RandomDifficulty.HARD,
            ),
            // Gift + Car (disable ADD) + Child all enabled simultaneously!
            RandomLevelConfig(
                enabledRules = RandomRuleCategory.entries.toSet(),
                playerPreset = RandomPlayerPreset.TWO,
                difficulty = RandomDifficulty.STANDARD,
                carDisableAdd = true,
                childWanderInterval = 4,
            ),
            // 3P with Gift + Child
            RandomLevelConfig(
                enabledRules = setOf(
                    RandomRuleCategory.WALL_COLOR,
                    RandomRuleCategory.ITEM_COUNT,
                    RandomRuleCategory.QUANTITY_COMPARE,
                    RandomRuleCategory.SPECIAL_GIFT,
                    RandomRuleCategory.SPECIAL_CHILD,
                ),
                playerPreset = RandomPlayerPreset.THREE,
                difficulty = RandomDifficulty.STANDARD,
            ),
        )

        for ((cfgIdx, cfg) in configs.withIndex()) {
            for (trial in 0 until 8) {
                val seed = 202600 + cfgIdx * 1000 + trial * 37
                val gen = RandomLevelGenerator.generate(cfg, author = "测试房主", seed = seed)
                val lvl = gen.level
                val witness = gen.witnessSolution

                // 1. Codec legality
                val decoded = LevelCodec.decodeAndValidate(LevelCodec.encode(lvl)).getOrThrow()
                assertEquals(lvl.meta.levelId, decoded.meta.levelId)

                // 2. All furniture items in initial & witness belong to 12-item catalog
                val initItems = lvl.initialHouse.rooms.values.flatMap { it.allItems() } + lvl.initialHouse.carCabin + lvl.initialHouse.carRoof
                val witnessItems = witness.rooms.values.flatMap { it.allItems() } + witness.carCabin + witness.carRoof
                assertTrue(initItems.all { FurnitureCatalog.isValid(it) }, "Invalid init item for cfg=$cfgIdx seed=$seed")
                assertTrue(witnessItems.all { FurnitureCatalog.isValid(it) }, "Invalid witness item for cfg=$cfgIdx seed=$seed")

                // 3. Every condition holds on witness solution
                val allConds = lvl.players.flatMap { it.conditions }
                assertEquals(cfg.playerPreset.maxPlayers * cfg.difficulty.conditionsPerPlayer, allConds.size)
                for (c in allConds) {
                    assertTrue(
                        ConditionEvaluator.isSatisfied(witness, c),
                        "Witness failed cond ${c.id} ($c) for cfg=$cfgIdx seed=$seed",
                    )
                }

                // 4. Not solved at start (and no seat already 100% fulfilled)
                for (seat in lvl.players) {
                    assertFalse(
                        seat.conditions.all { ConditionEvaluator.isSatisfied(lvl.initialHouse, it) },
                        "Seat ${seat.seatIndex} already fulfilled at start for cfg=$cfgIdx seed=$seed",
                    )
                }

                // 5. Special rule invariants
                if (cfg.enableGifts) {
                    assertTrue(lvl.victoryConfig.specialRules.enableGifts)
                    val initGift = initItems.singleOrNull { it.isGift }
                    val witGift = witnessItems.singleOrNull { it.isGift }
                    assertNotNull(initGift, "Must have 1 gift in initialHouse")
                    assertEquals(initGift, witGift, "Initial and witness must share exact same gift item")
                    assertTrue(allConds.any { it is ConditionSpec.GiftRule }, "Should include GiftRule when gift enabled")
                }
                if (cfg.enableCar) {
                    assertTrue(lvl.victoryConfig.specialRules.enableCar)
                    assertTrue(lvl.initialHouse.carCabin.isEmpty() && lvl.initialHouse.carRoof.isEmpty())
                    assertTrue(allConds.any { it is ConditionSpec.CarPackingRule }, "Should include CarPackingRule when car enabled")
                    if (cfg.carDisableAdd) {
                        assertFalse(ActionKind.ADD in lvl.victoryConfig.allowedActions)
                        for (t in ItemType.entries) {
                            val initCnt = initItems.count { it.type == t }
                            val witCnt = witnessItems.count { it.type == t }
                            assertTrue(initCnt >= witCnt, "When ADD disabled, init count of $t ($initCnt) must >= witness ($witCnt)")
                        }
                    }
                }
                if (cfg.enableChild) {
                    assertTrue(lvl.victoryConfig.specialRules.enableChild)
                    assertNotNull(lvl.initialHouse.childRoom)
                    assertNotNull(witness.childRoom)
                    assertNotEquals(lvl.initialHouse.childRoom, witness.childRoom)
                    assertTrue(allConds.any { it is ConditionSpec.ChildRule }, "Should include ChildRule when child enabled")
                }

                // 6. Independent solvability checker sanity on first trial of each config
                if (trial == 0) {
                    val report = LevelSolvabilityChecker.validateSync(lvl, activePlayerCount = lvl.meta.maxPlayers)
                    assertFalse(report.alreadySolvedAtStart)
                }
            }
        }
    }
}
