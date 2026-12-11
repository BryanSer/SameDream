package app.samedream.core.level

import app.samedream.core.condition.*
import app.samedream.core.model.*

/**
 * Built-in classic-progression levels inspired by the tabletop difficulty curve:
 * - Level 1..4: Progressive 2-player campaign scenarios (Heart-to-Heart at rounds 15, 20, 25)
 * - Level 5: Classic 3-4 player House Meeting scenario with 4th-seat overflow little note mapping
 */
object BuiltInLevels {

    val tutorial: LevelPackV1 = level00InteractiveTutorial()

    val all: List<LevelPackV1> = listOf(
        level01FirstMoveIn(),
        level02StyleClash(),
        level03UpstairsDownstairs(),
        level04MinimalistSymmetry(),
        level05LeftRightBalance(),
        level06PreciousGift(),
        level07MovinOutCar(),
        level08LittleKidHome(),
        level05FourRoommatesMeeting(),
    )

    fun byId(id: String): LevelPackV1? =
        if (id == tutorial.meta.levelId) tutorial else all.firstOrNull { it.meta.levelId == id }

    /**
     * Solo interactive tutorial level (played with built-in AI Roommate "奶油助教").
     * Designed to teach every core mechanic in 4-6 turns:
     * 1) Secret conditions & Hover-to-Highlight spotlight
     * 2) Preview + Confirm (Paint wall & Add furniture)
     * 3) Qualitative Reactions (心动 / 皱眉 / 无感)
     * 4) Early Heart-to-Heart at round 4 so players experience condition reveal naturally
     * 5) Fulfilled Pass (满愿静观) & cooperative victory!
     */
    private fun level00InteractiveTutorial() = LevelPackV1(
        meta = LevelMeta(
            levelId = "tutorial_00_guided",
            title = "新手互动教程 · 认识同梦",
            author = "同梦教学",
            description = "2 分钟单人互动上手！与 AI 助教搭档装修小屋，亲手体验秘密心愿、悬停高亮、预览提交、行动评价与心愿分享。",
            minPlayers = 2,
            maxPlayers = 2,
            difficulty = 1,
            tags = listOf("单人教学", "AI助教", "2分钟上手"),
        ),
        victoryConfig = VictoryConfig(
            maxRounds = 16,
            milestone = MilestoneConfig.HeartToHeart(listOf(4, 8, 12)),
        ),
        initialHouse = HouseState(
            mapOf(
                RoomId.BEDROOM to RoomState(
                    wallColor = ItemColor.RED,
                    lamp = FurnitureCatalog.item(ItemType.LAMP, ItemStyle.RETRO),
                ),
                RoomId.BATHROOM to RoomState(
                    wallColor = ItemColor.RED,
                ),
                RoomId.LIVING_ROOM to RoomState(
                    wallColor = ItemColor.YELLOW,
                    wallHanging = FurnitureCatalog.item(ItemType.WALL_HANGING, ItemStyle.ANTIQUE),
                ),
                RoomId.KITCHEN to RoomState(
                    wallColor = ItemColor.GREEN,
                    curio = FurnitureCatalog.item(ItemType.CURIO, ItemStyle.MODERN),
                ),
            )
        ),
        players = listOf(
            PlayerSeatConfig(
                seatIndex = 0,
                roleName = "见习设计师（你）",
                conditions = listOf(
                    ConditionSpec.WallColorRule(
                        id = "tut_p0_1",
                        scope = RoomScope.SingleRoom(RoomId.LIVING_ROOM),
                        quantifier = WallQuantifier.ALL,
                        colors = setOf(ItemColor.BLUE),
                    ),
                    ConditionSpec.ItemCountRule(
                        id = "tut_p0_2",
                        scope = RoomScope.House,
                        filter = ItemFilter(style = ItemStyle.UNUSUAL),
                        op = CompareOp.GTE,
                        target = 2,
                    ),
                ),
            ),
            PlayerSeatConfig(
                seatIndex = 1,
                roleName = "奶油助教（AI）",
                conditions = listOf(
                    ConditionSpec.WallColorRule(
                        id = "tut_p1_1",
                        scope = RoomScope.House,
                        quantifier = WallQuantifier.NONE,
                        colors = setOf(ItemColor.RED),
                    ),
                    ConditionSpec.PerRoomItemCountRule(
                        id = "tut_p1_2",
                        scope = RoomScope.Upstairs,
                        filter = ItemFilter(type = ItemType.LAMP),
                        op = CompareOp.GTE,
                        target = 1,
                    ),
                ),
            ),
        ),
    )

    private fun level01FirstMoveIn() = LevelPackV1(
        meta = LevelMeta(
            levelId = "classic_2p_01",
            title = "第 1 关 · 初次同居",
            author = "同梦官方",
            description = "钥匙刚拿到手，两层小屋还空荡荡的。第一天搬进新家，试着用行动与表情摸清彼此的喜好吧。",
            minPlayers = 2,
            maxPlayers = 2,
            difficulty = 1,
            tags = listOf("2人入门", "轻松上手"),
        ),
        victoryConfig = VictoryConfig(
            maxRounds = 30,
            milestone = MilestoneConfig.HeartToHeart(listOf(15, 20, 25)),
        ),
        initialHouse = HouseState(
            mapOf(
                RoomId.BEDROOM to RoomState(
                    wallColor = ItemColor.RED,
                    lamp = FurnitureCatalog.item(ItemType.LAMP, ItemStyle.RETRO),
                ),
                RoomId.BATHROOM to RoomState(
                    wallColor = ItemColor.YELLOW,
                    curio = FurnitureCatalog.item(ItemType.CURIO, ItemStyle.MODERN),
                ),
                RoomId.LIVING_ROOM to RoomState(
                    wallColor = ItemColor.GREEN,
                    wallHanging = FurnitureCatalog.item(ItemType.WALL_HANGING, ItemStyle.ANTIQUE),
                ),
                RoomId.KITCHEN to RoomState(
                    wallColor = ItemColor.RED,
                ),
            )
        ),
        players = listOf(
            PlayerSeatConfig(
                seatIndex = 0,
                roleName = "冷调室友",
                conditions = listOf(
                    ConditionSpec.WallColorRule("c1_p0_1", RoomScope.SingleRoom(RoomId.LIVING_ROOM), WallQuantifier.ALL, setOf(ItemColor.BLUE)),
                    ConditionSpec.ItemCountRule("c1_p0_2", RoomScope.House, ItemFilter(style = ItemStyle.MODERN), CompareOp.GTE, 2),
                    ConditionSpec.ItemCountRule("c1_p0_3", RoomScope.Upstairs, ItemFilter(color = ItemColor.RED), CompareOp.EQ, 0),
                ),
            ),
            PlayerSeatConfig(
                seatIndex = 1,
                roleName = "猫星室友",
                conditions = listOf(
                    ConditionSpec.PerRoomItemCountRule("c1_p1_1", RoomScope.Upstairs, ItemFilter(type = ItemType.LAMP), CompareOp.GTE, 1),
                    ConditionSpec.ItemCountRule("c1_p1_2", RoomScope.House, ItemFilter(style = ItemStyle.UNUSUAL), CompareOp.GTE, 2),
                    ConditionSpec.WallColorRule("c1_p1_3", RoomScope.SingleRoom(RoomId.BEDROOM), WallQuantifier.ALL, setOf(ItemColor.YELLOW, ItemColor.GREEN)),
                ),
            ),
        ),
    )

    private fun level02StyleClash() = LevelPackV1(
        meta = LevelMeta(
            levelId = "classic_2p_02",
            title = "第 2 关 · 审美碰撞",
            author = "同梦官方",
            description = "刚住下没几天，你们就发现彼此对屋内风格的执念似乎不太一样，看来得找个折中的法子。",
            minPlayers = 2,
            maxPlayers = 2,
            difficulty = 2,
            tags = listOf("2人进阶", "默契磨合"),
        ),
        victoryConfig = VictoryConfig(
            maxRounds = 30,
            milestone = MilestoneConfig.HeartToHeart(listOf(15, 20, 25)),
        ),
        initialHouse = HouseState(
            mapOf(
                RoomId.BEDROOM to RoomState(
                    wallColor = ItemColor.RED,
                    lamp = FurnitureCatalog.item(ItemType.LAMP, ItemStyle.UNUSUAL),
                    wallHanging = FurnitureCatalog.item(ItemType.WALL_HANGING, ItemStyle.MODERN),
                ),
                RoomId.BATHROOM to RoomState(
                    wallColor = ItemColor.RED,
                    wallHanging = FurnitureCatalog.item(ItemType.WALL_HANGING, ItemStyle.ANTIQUE),
                ),
                RoomId.LIVING_ROOM to RoomState(
                    wallColor = ItemColor.YELLOW,
                    curio = FurnitureCatalog.item(ItemType.CURIO, ItemStyle.RETRO),
                ),
                RoomId.KITCHEN to RoomState(
                    wallColor = ItemColor.GREEN,
                    lamp = FurnitureCatalog.item(ItemType.LAMP, ItemStyle.RETRO),
                ),
            )
        ),
        players = listOf(
            PlayerSeatConfig(
                seatIndex = 0,
                roleName = "强迫症设计师",
                conditions = listOf(
                    ConditionSpec.AttributeUniquenessRule("c2_p0_1", RoomScope.House, AttributeTarget.WALL_COLOR, mode = UniquenessMode.ALL_DISTINCT),
                    ConditionSpec.MatchWallColorRule("c2_p0_2", RoomScope.House, ItemFilter(type = ItemType.WALL_HANGING), mustMatch = true),
                    ConditionSpec.PerRoomItemCountRule("c2_p0_3", RoomScope.House, ItemFilter(), CompareOp.LTE, 2),
                ),
            ),
            PlayerSeatConfig(
                seatIndex = 1,
                roleName = "复古收藏家",
                conditions = listOf(
                    ConditionSpec.ItemCountRule("c2_p1_1", RoomScope.House, ItemFilter(type = ItemType.WALL_HANGING), CompareOp.GTE, 3),
                    ConditionSpec.ItemCountRule("c2_p1_2", RoomScope.House, ItemFilter(style = ItemStyle.ANTIQUE), CompareOp.GTE, 2),
                    ConditionSpec.EmptySlotRule("c2_p1_3", RoomScope.SingleRoom(RoomId.KITCHEN), ItemType.CURIO, CompareOp.GTE, 1),
                ),
            ),
        ),
    )

    private fun level03UpstairsDownstairs() = LevelPackV1(
        meta = LevelMeta(
            levelId = "classic_2p_03",
            title = "第 3 关 · 同屋异趣",
            author = "同梦官方",
            description = "屋子渐渐热闹起来，可每次随手挪动一件小摆设，总感觉对面悄悄皱起了眉头。",
            minPlayers = 2,
            maxPlayers = 2,
            difficulty = 3,
            tags = listOf("2人挑战", "细致观察"),
        ),
        victoryConfig = VictoryConfig(
            maxRounds = 30,
            milestone = MilestoneConfig.HeartToHeart(listOf(15, 20, 25)),
        ),
        initialHouse = HouseState(
            mapOf(
                RoomId.BEDROOM to RoomState(
                    wallColor = ItemColor.BLUE,
                    curio = FurnitureCatalog.item(ItemType.CURIO, ItemStyle.UNUSUAL),
                ),
                RoomId.BATHROOM to RoomState(
                    wallColor = ItemColor.BLUE,
                ),
                RoomId.LIVING_ROOM to RoomState(
                    wallColor = ItemColor.YELLOW,
                    lamp = FurnitureCatalog.item(ItemType.LAMP, ItemStyle.MODERN),
                    curio = FurnitureCatalog.item(ItemType.CURIO, ItemStyle.RETRO),
                ),
                RoomId.KITCHEN to RoomState(
                    wallColor = ItemColor.YELLOW,
                    curio = FurnitureCatalog.item(ItemType.CURIO, ItemStyle.ANTIQUE),
                ),
            )
        ),
        players = listOf(
            PlayerSeatConfig(
                seatIndex = 0,
                roleName = "二楼原住民",
                conditions = listOf(
                    ConditionSpec.ScopeCountCompareRule("c3_p0_1", RoomScope.Upstairs, RoomScope.Downstairs, ItemFilter(type = ItemType.CURIO), CompareOp.GTE),
                    ConditionSpec.RoomCoexistenceRule("c3_p0_2", RoomScope.House, triggerWallColor = ItemColor.BLUE, subjectItem = ItemFilter(color = ItemColor.RED), mode = CoexistenceMode.FORBID_TOGETHER),
                    ConditionSpec.AdjacentRoomsRule("c3_p0_3", AdjacentRelation.WALL_COLOR_DIFF),
                ),
            ),
            PlayerSeatConfig(
                seatIndex = 1,
                roleName = "波普鉴赏家",
                conditions = listOf(
                    ConditionSpec.AttributeCoverageRule("c3_p1_1", RoomScope.House, AttributeTarget.ITEM_STYLE, requiredStyles = setOf(ItemStyle.MODERN, ItemStyle.ANTIQUE, ItemStyle.RETRO, ItemStyle.UNUSUAL)),
                    ConditionSpec.AttributeUniquenessRule("c3_p1_2", RoomScope.House, AttributeTarget.ITEM_STYLE, filter = ItemFilter(type = ItemType.LAMP), mode = UniquenessMode.ALL_DISTINCT),
                    ConditionSpec.ItemCountRule("c3_p1_3", RoomScope.Downstairs, ItemFilter(type = ItemType.LAMP), CompareOp.GTE, 2),
                ),
            ),
        ),
    )

    private fun level04MinimalistSymmetry() = LevelPackV1(
        meta = LevelMeta(
            levelId = "classic_2p_04",
            title = "第 4 关 · 完美合拍",
            author = "同梦官方",
            description = "理想之家近在眼前，可两个人的小坚持层层交错，想让整栋小屋同时称心如意并不容易。",
            minPlayers = 2,
            maxPlayers = 2,
            difficulty = 4,
            tags = listOf("2人高难", "默契考验"),
        ),
        victoryConfig = VictoryConfig(
            maxRounds = 30,
            milestone = MilestoneConfig.HeartToHeart(listOf(15, 20, 25)),
        ),
        initialHouse = HouseState(
            mapOf(
                RoomId.BEDROOM to RoomState(
                    wallColor = ItemColor.RED,
                    lamp = FurnitureCatalog.item(ItemType.LAMP, ItemStyle.ANTIQUE),
                    wallHanging = FurnitureCatalog.item(ItemType.WALL_HANGING, ItemStyle.ANTIQUE),
                ),
                RoomId.BATHROOM to RoomState(
                    wallColor = ItemColor.GREEN,
                    curio = FurnitureCatalog.item(ItemType.CURIO, ItemStyle.MODERN),
                ),
                RoomId.LIVING_ROOM to RoomState(
                    wallColor = ItemColor.RED,
                    lamp = FurnitureCatalog.item(ItemType.LAMP, ItemStyle.ANTIQUE),
                ),
                RoomId.KITCHEN to RoomState(
                    wallColor = ItemColor.GREEN,
                    wallHanging = FurnitureCatalog.item(ItemType.WALL_HANGING, ItemStyle.RETRO),
                ),
            )
        ),
        players = listOf(
            PlayerSeatConfig(
                seatIndex = 0,
                roleName = "色彩大师",
                conditions = listOf(
                    ConditionSpec.AttributeCoverageRule("c4_p0_1", RoomScope.House, AttributeTarget.ITEM_COLOR, requiredColors = ItemColor.entries.toSet()),
                    ConditionSpec.MatchWallColorRule("c4_p0_2", RoomScope.House, ItemFilter(type = ItemType.LAMP), mustMatch = false),
                    ConditionSpec.ScopeCountCompareRule("c4_p0_3", RoomScope.LeftSide, RoomScope.RightSide, ItemFilter(), CompareOp.EQ),
                ),
            ),
            PlayerSeatConfig(
                seatIndex = 1,
                roleName = "奇趣主义者",
                conditions = listOf(
                    ConditionSpec.ItemCountRule("c4_p1_1", RoomScope.Downstairs, ItemFilter(style = ItemStyle.ANTIQUE), CompareOp.EQ, 0),
                    ConditionSpec.RoomCoexistenceRule("c4_p1_2", RoomScope.House, triggerItem = ItemFilter(style = ItemStyle.UNUSUAL), subjectItem = ItemFilter(type = ItemType.LAMP), mode = CoexistenceMode.REQUIRE_B_IF_A),
                    ConditionSpec.ItemCountRule("c4_p1_3", RoomScope.House, ItemFilter(style = ItemStyle.UNUSUAL), CompareOp.GTE, 2),
                    ConditionSpec.EmptySlotRule("c4_p1_4", RoomScope.House, slotType = null, op = CompareOp.GTE, target = 4),
                ),
            ),
        ),
    )

    private fun level05FourRoommatesMeeting() = LevelPackV1(
        meta = LevelMeta(
            levelId = "classic_34p_01",
            title = "多人第 1 关 · 室友例会",
            author = "同梦官方",
            description = "三四个人合租同一栋小屋，众口难调更添欢乐！公开规则：每 5 回合召开室友例会，可悄悄递出一张心愿小纸条。",
            minPlayers = 3,
            maxPlayers = 4,
            difficulty = 3,
            tags = listOf("3-4人局", "室友例会"),
        ),
        victoryConfig = VictoryConfig(
            maxRounds = 25,
            milestone = MilestoneConfig.HouseMeeting(intervalRounds = 5, heartTokens = 5),
        ),
        initialHouse = HouseState(
            mapOf(
                RoomId.BEDROOM to RoomState(
                    wallColor = ItemColor.YELLOW,
                    lamp = FurnitureCatalog.item(ItemType.LAMP, ItemStyle.MODERN),
                ),
                RoomId.BATHROOM to RoomState(
                    wallColor = ItemColor.YELLOW,
                    curio = FurnitureCatalog.item(ItemType.CURIO, ItemStyle.RETRO),
                ),
                RoomId.LIVING_ROOM to RoomState(
                    wallColor = ItemColor.BLUE,
                    wallHanging = FurnitureCatalog.item(ItemType.WALL_HANGING, ItemStyle.ANTIQUE),
                ),
                RoomId.KITCHEN to RoomState(
                    wallColor = ItemColor.BLUE,
                ),
            )
        ),
        players = listOf(
            PlayerSeatConfig(
                seatIndex = 0,
                roleName = "蓝席室友",
                conditions = listOf(
                    ConditionSpec.WallColorRule("c5_p0_1", RoomScope.Upstairs, WallQuantifier.ALL, setOf(ItemColor.RED, ItemColor.BLUE)),
                    ConditionSpec.ItemCountRule("c5_p0_2", RoomScope.House, ItemFilter(style = ItemStyle.MODERN), CompareOp.GTE, 2),
                ),
            ),
            PlayerSeatConfig(
                seatIndex = 1,
                roleName = "绿席室友",
                conditions = listOf(
                    ConditionSpec.WallColorRule("c5_p1_1", RoomScope.SingleRoom(RoomId.KITCHEN), WallQuantifier.ALL, setOf(ItemColor.GREEN)),
                    ConditionSpec.PerRoomItemCountRule("c5_p1_2", RoomScope.Downstairs, ItemFilter(type = ItemType.LAMP), CompareOp.GTE, 1),
                ),
            ),
            PlayerSeatConfig(
                seatIndex = 2,
                roleName = "黄席室友",
                conditions = listOf(
                    ConditionSpec.ItemCountRule("c5_p2_1", RoomScope.House, ItemFilter(style = ItemStyle.UNUSUAL), CompareOp.GTE, 2),
                    ConditionSpec.EmptySlotRule("c5_p2_2", RoomScope.SingleRoom(RoomId.BATHROOM), ItemType.WALL_HANGING, CompareOp.GTE, 1),
                ),
            ),
            PlayerSeatConfig(
                seatIndex = 3,
                roleName = "红席室友",
                conditions = listOf(
                    ConditionSpec.AdjacentRoomsRule("c5_p3_1", AdjacentRelation.WALL_COLOR_DIFF),
                    ConditionSpec.ItemCountRule("c5_p3_2", RoomScope.House, ItemFilter(color = ItemColor.YELLOW), CompareOp.GTE, 2),
                    ConditionSpec.ItemCountRule("c5_p3_3", RoomScope.Upstairs, ItemFilter(style = ItemStyle.RETRO), CompareOp.EQ, 0),
                ),
            ),
        ),
        threePlayerOverflowMap = mapOf(
            "c5_p3_1" to 0,
            "c5_p3_2" to 1,
            "c5_p3_3" to 2,
        ),
    )

    private fun level05LeftRightBalance() = LevelPackV1(
        meta = LevelMeta(
            levelId = "classic_2p_05_compare",
            title = "第 5 关 · 微妙天平",
            author = "同梦官方",
            description = "谁说好看只看单件家具？这回你们心里各自端着一杆秤，多一件少一件都牵动全局。",
            minPlayers = 2,
            maxPlayers = 2,
            difficulty = 3,
            tags = listOf("2人进阶", "全局布局"),
        ),
        victoryConfig = VictoryConfig(
            maxRounds = 30,
            milestone = MilestoneConfig.HeartToHeart(listOf(15, 20, 25)),
        ),
        initialHouse = HouseState(
            mapOf(
                RoomId.BEDROOM to RoomState(
                    wallColor = ItemColor.RED,
                    lamp = FurnitureCatalog.item(ItemType.LAMP, ItemStyle.MODERN),
                ),
                RoomId.BATHROOM to RoomState(
                    wallColor = ItemColor.BLUE,
                    lamp = FurnitureCatalog.item(ItemType.LAMP, ItemStyle.RETRO),
                    curio = FurnitureCatalog.item(ItemType.CURIO, ItemStyle.ANTIQUE),
                ),
                RoomId.LIVING_ROOM to RoomState(
                    wallColor = ItemColor.YELLOW,
                    wallHanging = FurnitureCatalog.item(ItemType.WALL_HANGING, ItemStyle.UNUSUAL),
                ),
                RoomId.KITCHEN to RoomState(
                    wallColor = ItemColor.GREEN,
                    curio = FurnitureCatalog.item(ItemType.CURIO, ItemStyle.MODERN),
                ),
            )
        ),
        players = listOf(
            PlayerSeatConfig(
                seatIndex = 0,
                roleName = "左派室友",
                conditions = listOf(
                    ConditionSpec.ScopeCountCompareRule(
                        id = "c6_p0_1",
                        leftScope = RoomScope.LeftSide,
                        rightScope = RoomScope.RightSide,
                        filter = ItemFilter(),
                        op = CompareOp.GT,
                    ),
                    ConditionSpec.FilterCountCompareRule(
                        id = "c6_p0_2",
                        scope = RoomScope.House,
                        leftFilter = ItemFilter(style = ItemStyle.UNUSUAL),
                        rightFilter = ItemFilter(style = ItemStyle.MODERN),
                        op = CompareOp.GT,
                    ),
                    ConditionSpec.WallColorRule("c6_p0_3", RoomScope.LeftSide, WallQuantifier.NONE, setOf(ItemColor.RED)),
                ),
            ),
            PlayerSeatConfig(
                seatIndex = 1,
                roleName = "色彩天平师",
                conditions = listOf(
                    ConditionSpec.FilterCountCompareRule(
                        id = "c6_p1_1",
                        scope = RoomScope.House,
                        leftFilter = ItemFilter(color = ItemColor.YELLOW),
                        rightFilter = ItemFilter(color = ItemColor.RED),
                        op = CompareOp.GT,
                    ),
                    ConditionSpec.ScopeCountCompareRule(
                        id = "c6_p1_2",
                        leftScope = RoomScope.LeftSide,
                        rightScope = RoomScope.RightSide,
                        filter = ItemFilter(type = ItemType.LAMP),
                        op = CompareOp.GTE,
                    ),
                    ConditionSpec.ItemCountRule("c6_p1_3", RoomScope.House, ItemFilter(style = ItemStyle.UNUSUAL), CompareOp.GTE, 2),
                ),
            ),
        ),
    )

    private fun level06PreciousGift() = LevelPackV1(
        meta = LevelMeta(
            levelId = "special_2p_06_gift",
            title = "第 6 关 · 难舍的礼物",
            author = "同梦官方",
            description = "亲友送来了一件心意满满的「礼物家具」——公开规则：礼物不可撤走或替换，只能在空房位间挪动。",
            minPlayers = 2,
            maxPlayers = 2,
            difficulty = 3,
            tags = listOf("2人特色", "礼物规则"),
        ),
        victoryConfig = VictoryConfig(
            maxRounds = 30,
            milestone = MilestoneConfig.HeartToHeart(listOf(15, 20, 25)),
            specialRules = SpecialRulesConfig(enableGifts = true),
        ),
        initialHouse = HouseState(
            mapOf(
                RoomId.BEDROOM to RoomState(
                    wallColor = ItemColor.BLUE,
                    curio = FurnitureCatalog.item(ItemType.CURIO, ItemStyle.UNUSUAL, isGift = true),
                ),
                RoomId.BATHROOM to RoomState(
                    wallColor = ItemColor.YELLOW,
                    lamp = FurnitureCatalog.item(ItemType.LAMP, ItemStyle.MODERN),
                ),
                RoomId.LIVING_ROOM to RoomState(
                    wallColor = ItemColor.GREEN,
                    wallHanging = FurnitureCatalog.item(ItemType.WALL_HANGING, ItemStyle.ANTIQUE),
                ),
                RoomId.KITCHEN to RoomState(
                    wallColor = ItemColor.YELLOW,
                    curio = FurnitureCatalog.item(ItemType.CURIO, ItemStyle.RETRO),
                ),
            )
        ),
        players = listOf(
            PlayerSeatConfig(
                seatIndex = 0,
                roleName = "惜物室友",
                conditions = listOf(
                    ConditionSpec.GiftRule("c7_p0_1", GiftRequirement.IN_SCOPE, RoomScope.Downstairs),
                    ConditionSpec.GiftRule("c7_p0_2", GiftRequirement.MATCH_WALL_COLOR),
                    ConditionSpec.ItemCountRule("c7_p0_3", RoomScope.House, ItemFilter(style = ItemStyle.UNUSUAL), CompareOp.GTE, 2),
                ),
            ),
            PlayerSeatConfig(
                seatIndex = 1,
                roleName = "体面室友",
                conditions = listOf(
                    ConditionSpec.GiftRule("c7_p1_1", GiftRequirement.NOT_IN_SCOPE, RoomScope.SingleRoom(RoomId.BEDROOM)),
                    ConditionSpec.GiftRule("c7_p1_2", GiftRequirement.ROOM_HAS_COMPANION, companionFilter = ItemFilter(type = ItemType.LAMP)),
                    ConditionSpec.AdjacentRoomsRule("c7_p1_3", AdjacentRelation.WALL_COLOR_DIFF),
                ),
            ),
        ),
    )

    private fun level07MovinOutCar() = LevelPackV1(
        meta = LevelMeta(
            levelId = "special_2p_07_car",
            title = "第 7 关 · 迁居打包",
            author = "同梦官方",
            description = "准备搬去下一站啦！公开规则：本关无法新购家具，可将屋内家具装入搬家车「车内」或「车顶」。",
            minPlayers = 2,
            maxPlayers = 2,
            difficulty = 4,
            tags = listOf("2人挑战", "搬家车"),
        ),
        victoryConfig = VictoryConfig(
            maxRounds = 25,
            milestone = MilestoneConfig.HeartToHeart(listOf(12, 18, 22)),
            allowedActions = setOf(
                ActionKind.REMOVE,
                ActionKind.SWAP,
                ActionKind.PAINT,
                ActionKind.PASS,
                ActionKind.LOAD_TO_CAR,
                ActionKind.UNLOAD_FROM_CAR,
            ),
            specialRules = SpecialRulesConfig(
                enableCar = true,
                carCabinCapacity = 2,
                carRoofCapacity = 2,
            ),
        ),
        initialHouse = HouseState(
            mapOf(
                RoomId.BEDROOM to RoomState(
                    wallColor = ItemColor.BLUE,
                    lamp = FurnitureCatalog.item(ItemType.LAMP, ItemStyle.ANTIQUE),
                    wallHanging = FurnitureCatalog.item(ItemType.WALL_HANGING, ItemStyle.RETRO),
                ),
                RoomId.BATHROOM to RoomState(
                    wallColor = ItemColor.YELLOW,
                    curio = FurnitureCatalog.item(ItemType.CURIO, ItemStyle.ANTIQUE),
                ),
                RoomId.LIVING_ROOM to RoomState(
                    wallColor = ItemColor.GREEN,
                    lamp = FurnitureCatalog.item(ItemType.LAMP, ItemStyle.UNUSUAL),
                    curio = FurnitureCatalog.item(ItemType.CURIO, ItemStyle.RETRO),
                ),
                RoomId.KITCHEN to RoomState(
                    wallColor = ItemColor.RED,
                    wallHanging = FurnitureCatalog.item(ItemType.WALL_HANGING, ItemStyle.MODERN),
                ),
            )
        ),
        players = listOf(
            PlayerSeatConfig(
                seatIndex = 0,
                roleName = "细心打包员",
                conditions = listOf(
                    ConditionSpec.CarPackingRule("c8_p0_1", CarZoneScope.CABIN, ItemFilter(style = ItemStyle.ANTIQUE), CompareOp.GTE, 2),
                    ConditionSpec.CarPackingRule("c8_p0_2", CarZoneScope.ROOF, ItemFilter(type = ItemType.LAMP), CompareOp.EQ, 0),
                    ConditionSpec.CarPackingRule("c8_p0_3", CarZoneScope.ANY_CAR, ItemFilter(), CompareOp.GTE, 3),
                ),
            ),
            PlayerSeatConfig(
                seatIndex = 1,
                roleName = "蓝调恋旧党",
                conditions = listOf(
                    ConditionSpec.CarPackingRule(
                        id = "c8_p1_1",
                        zone = CarZoneScope.ANY_CAR,
                        filter = ItemFilter(color = ItemColor.BLUE),
                        allMatchingMustBeLoaded = true,
                    ),
                    ConditionSpec.ItemCountRule("c8_p1_2", RoomScope.House, ItemFilter(), CompareOp.LTE, 3),
                    ConditionSpec.WallColorRule("c8_p1_3", RoomScope.Downstairs, WallQuantifier.NONE, setOf(ItemColor.RED)),
                ),
            ),
        ),
    )

    private fun level08LittleKidHome() = LevelPackV1(
        meta = LevelMeta(
            levelId = "special_2p_08_child",
            title = "第 8 关 · 萌娃当家",
            author = "同梦官方",
            description = "家里迎来了精力充沛的小萌娃！公开规则：可随时带娃换房，且小萌娃每 4 回合会自己顺时针串门。",
            minPlayers = 2,
            maxPlayers = 2,
            difficulty = 4,
            tags = listOf("2人挑战", "孩童规则"),
        ),
        victoryConfig = VictoryConfig(
            maxRounds = 30,
            milestone = MilestoneConfig.HeartToHeart(listOf(15, 20, 25)),
            specialRules = SpecialRulesConfig(
                enableChild = true,
                childWanderInterval = 4,
            ),
        ),
        initialHouse = HouseState(
            rooms = mapOf(
                RoomId.BEDROOM to RoomState(
                    wallColor = ItemColor.RED,
                    curio = FurnitureCatalog.item(ItemType.CURIO, ItemStyle.ANTIQUE),
                ),
                RoomId.BATHROOM to RoomState(
                    wallColor = ItemColor.BLUE,
                    lamp = FurnitureCatalog.item(ItemType.LAMP, ItemStyle.MODERN),
                ),
                RoomId.LIVING_ROOM to RoomState(
                    wallColor = ItemColor.RED,
                    curio = FurnitureCatalog.item(ItemType.CURIO, ItemStyle.ANTIQUE),
                ),
                RoomId.KITCHEN to RoomState(
                    wallColor = ItemColor.GREEN,
                    wallHanging = FurnitureCatalog.item(ItemType.WALL_HANGING, ItemStyle.RETRO),
                ),
            ),
            childRoom = RoomId.BEDROOM,
        ),
        players = listOf(
            PlayerSeatConfig(
                seatIndex = 0,
                roleName = "安全守护爸妈",
                conditions = listOf(
                    ConditionSpec.ChildRule("c9_p0_1", ChildRequirement.ROOM_WALL_COLOR, colors = setOf(ItemColor.YELLOW, ItemColor.GREEN)),
                    ConditionSpec.ChildRule("c9_p0_2", ChildRequirement.ROOM_FORBID_ITEM, filter = ItemFilter(style = ItemStyle.ANTIQUE)),
                    ConditionSpec.ChildRule("c9_p0_3", ChildRequirement.ROOM_REQUIRE_ITEM, filter = ItemFilter(type = ItemType.LAMP)),
                ),
            ),
            PlayerSeatConfig(
                seatIndex = 1,
                roleName = "快乐陪伴爸妈",
                conditions = listOf(
                    ConditionSpec.ChildRule("c9_p1_1", ChildRequirement.IN_SCOPE, scope = RoomScope.Downstairs),
                    ConditionSpec.ChildRule("c9_p1_2", ChildRequirement.ROOM_REQUIRE_ITEM, filter = ItemFilter(style = ItemStyle.UNUSUAL)),
                    ConditionSpec.FilterCountCompareRule(
                        id = "c9_p1_3",
                        scope = RoomScope.House,
                        leftFilter = ItemFilter(style = ItemStyle.UNUSUAL),
                        rightFilter = ItemFilter(style = ItemStyle.ANTIQUE),
                        op = CompareOp.GT,
                    ),
                ),
            ),
        ),
    )
}
