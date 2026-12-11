package app.samedream.core.condition

object ConditionFormatterZh {

    fun format(spec: ConditionSpec): String = when (spec) {
        is ConditionSpec.WallColorRule -> {
            val colorText = spec.colors.joinToString("或") { "【${it.zhLabel}】" }
            when (spec.quantifier) {
                WallQuantifier.ALL -> "${spec.scope.zhLabel()}的墙面必须都是${colorText}色"
                WallQuantifier.NONE -> "${spec.scope.zhLabel()}不能有${colorText}色墙面"
                WallQuantifier.AT_LEAST -> "${spec.scope.zhLabel()}至少有 ${spec.minCount} 间是${colorText}色墙面"
            }
        }

        is ConditionSpec.ItemCountRule -> {
            val itemText = spec.filter.zhDescription()
            if (spec.op == CompareOp.EQ && spec.target == 0) {
                "${spec.scope.zhLabel()}不能有任何$itemText"
            } else {
                "${spec.scope.zhLabel()}${spec.op.zhLabel}有 ${spec.target} 件$itemText"
            }
        }

        is ConditionSpec.PerRoomItemCountRule -> {
            val itemText = spec.filter.zhDescription()
            val scopePrefix = if (spec.scope is RoomScope.SingleRoom) spec.scope.zhLabel() else "${spec.scope.zhLabel()}每间房"
            if (spec.op == CompareOp.EQ && spec.target == 0) {
                "${scopePrefix}都不能有$itemText"
            } else {
                "${scopePrefix}都必须${spec.op.zhLabel}有 ${spec.target} 件$itemText"
            }
        }

        is ConditionSpec.EmptySlotRule -> {
            val slotText = spec.slotType?.let { "【${it.zhLabel}】槽位" } ?: "空槽位"
            if (spec.slotType != null && spec.scope is RoomScope.SingleRoom && spec.op == CompareOp.GTE && spec.target >= 1) {
                "${spec.scope.zhLabel()}的${slotText}必须留空"
            } else {
                "${spec.scope.zhLabel()}${spec.op.zhLabel}保留 ${spec.target} 个$slotText"
            }
        }

        is ConditionSpec.MatchWallColorRule -> {
            val itemText = spec.filter.zhDescription()
            val verb = if (spec.mustMatch) "必须与所在房间墙色一致" else "颜色都不能与所在房间墙色相同"
            "${spec.scope.zhLabel()}所有$itemText$verb"
        }

        is ConditionSpec.RoomCoexistenceRule -> {
            val triggerText = buildString {
                if (spec.triggerWallColor != null) append("【${spec.triggerWallColor.zhLabel}】色墙")
                if (spec.triggerWallColor != null && spec.triggerItem != null) append("且有")
                if (spec.triggerItem != null) append(spec.triggerItem.zhDescription())
            }
            val subjectText = spec.subjectItem.zhDescription()
            when (spec.mode) {
                CoexistenceMode.FORBID_TOGETHER -> "${spec.scope.zhLabel()}中，凡是${triggerText}的房间不能放$subjectText"
                CoexistenceMode.REQUIRE_B_IF_A -> "${spec.scope.zhLabel()}中，凡是${triggerText}的房间必须同时有$subjectText"
            }
        }

        is ConditionSpec.AttributeUniquenessRule -> {
            val subject = when (spec.target) {
                AttributeTarget.WALL_COLOR -> "${spec.scope.zhLabel()}所有房间的墙色"
                AttributeTarget.ITEM_COLOR -> "${spec.scope.zhLabel()}所有${spec.filter.zhDescription()}的颜色"
                AttributeTarget.ITEM_STYLE -> "${spec.scope.zhLabel()}所有${spec.filter.zhDescription()}的风格"
            }
            val suffix = if (spec.mode == UniquenessMode.ALL_DISTINCT) "必须互不相同" else "必须完全一致"
            "$subject$suffix"
        }

        is ConditionSpec.AttributeCoverageRule -> {
            val values = when (spec.target) {
                AttributeTarget.WALL_COLOR, AttributeTarget.ITEM_COLOR ->
                    spec.requiredColors.joinToString("、") { it.zhLabel } + "色"
                AttributeTarget.ITEM_STYLE ->
                    spec.requiredStyles.joinToString("、") { it.zhLabel } + "风格"
            }
            val noun = if (spec.target == AttributeTarget.WALL_COLOR) "墙面" else spec.filter.zhDescription()
            "${spec.scope.zhLabel()}必须集齐【$values】的$noun"
        }

        is ConditionSpec.ScopeCountCompareRule -> {
            val leftText = spec.filter.zhDescription()
            val rightText = (spec.rightFilter ?: spec.filter).zhDescription()
            val cmp = when (spec.op) {
                CompareOp.GT -> "多于"
                CompareOp.GTE -> "不少于"
                CompareOp.EQ -> "等于"
                CompareOp.LTE -> "不多于"
                CompareOp.LT -> "少于"
                CompareOp.NEQ -> "不同于"
            }
            if (spec.rightFilter == null || spec.rightFilter == spec.filter) {
                "${spec.leftScope.zhLabel()}的${leftText}总数必须${cmp}${spec.rightScope.zhLabel()}"
            } else {
                "${spec.leftScope.zhLabel()}的${leftText}必须${cmp}${spec.rightScope.zhLabel()}的${rightText}"
            }
        }

        is ConditionSpec.AdjacentRoomsRule -> when (spec.relation) {
            AdjacentRelation.WALL_COLOR_DIFF -> "所有相邻房间的墙色不能相同"
            AdjacentRelation.WALL_COLOR_SAME -> "所有相邻房间的墙色必须相同"
            AdjacentRelation.ITEM_COUNT_DIFF -> "所有相邻房间的物品数量不能相同"
        }

        is ConditionSpec.FilterCountCompareRule -> {
            val cmp = when (spec.op) {
                CompareOp.GT -> "多于"
                CompareOp.GTE -> "不少于"
                CompareOp.EQ -> "等于"
                CompareOp.LTE -> "不多于"
                CompareOp.LT -> "少于"
                CompareOp.NEQ -> "不同于"
            }
            "${spec.scope.zhLabel()}的${spec.leftFilter.zhDescription()}数量必须${cmp}${spec.rightFilter.zhDescription()}"
        }

        is ConditionSpec.GiftRule -> when (spec.requirement) {
            GiftRequirement.IN_SCOPE -> "所有礼物家具必须摆放在${spec.scope.zhLabel()}"
            GiftRequirement.NOT_IN_SCOPE -> "所有礼物家具都不能摆放在${spec.scope.zhLabel()}"
            GiftRequirement.MATCH_WALL_COLOR -> "礼物家具的颜色必须与所在房间的墙色一致"
            GiftRequirement.ROOM_HAS_COMPANION -> "礼物家具所在的房间必须同时放有${spec.companionFilter.zhDescription()}"
        }

        is ConditionSpec.CarPackingRule -> {
            val itemText = spec.filter.zhDescription()
            if (spec.allMatchingMustBeLoaded) {
                "所有${itemText}都必须装上${spec.zone.zhLabel}（屋内不能残留）"
            } else if (spec.op == CompareOp.EQ && spec.target == 0) {
                "${spec.zone.zhLabel}不能放任何${itemText}"
            } else {
                "${spec.zone.zhLabel}${spec.op.zhLabel}装有 ${spec.target} 件${itemText}"
            }
        }

        is ConditionSpec.ChildRule -> when (spec.requirement) {
            ChildRequirement.IN_SCOPE -> "小萌娃必须待在${spec.scope.zhLabel()}"
            ChildRequirement.ROOM_WALL_COLOR -> {
                val colorText = spec.colors.joinToString("或") { "【${it.zhLabel}】" }
                "小萌娃所在房间的墙色必须是${colorText}色"
            }
            ChildRequirement.ROOM_FORBID_ITEM -> "小萌娃所在的房间不能有任何${spec.filter.zhDescription()}"
            ChildRequirement.ROOM_REQUIRE_ITEM -> "小萌娃所在的房间必须至少有 1 件${spec.filter.zhDescription()}"
        }
    }
}
