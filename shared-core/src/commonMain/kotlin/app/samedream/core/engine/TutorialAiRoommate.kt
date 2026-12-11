package app.samedream.core.engine

import app.samedream.core.condition.ConditionEvaluator
import app.samedream.core.condition.ConditionSpec
import app.samedream.core.model.*

/**
 * Deterministic cooperative AI roommate used exclusively by the solo interactive tutorial.
 * Always gives truthful qualitative reactions and makes helpful, readable moves so new players
 * learn secret conditions, hover-highlight, reaction deduction, Heart-to-Heart, and Pass naturally.
 */
object TutorialAiRoommate {

    /**
     * Truthfully evaluates the active player's last move from [aiPlayerId]'s secret conditions.
     */
    fun chooseReaction(state: ServerMatchState, aiPlayerId: String): ReactionType {
        val ai = state.players.firstOrNull { it.playerId == aiPlayerId } ?: return ReactionType.NEUTRAL
        val prev = state.prevHouse ?: return ReactionType.NEUTRAL
        val curr = state.house

        var newlySatisfied = 0
        var newlyBroken = 0
        for (cond in ai.secretConditions) {
            val was = ConditionEvaluator.isSatisfied(prev, cond)
            val now = ConditionEvaluator.isSatisfied(curr, cond)
            if (!was && now) newlySatisfied++
            if (was && !now) newlyBroken++
        }
        if (newlySatisfied > newlyBroken) return ReactionType.LOVE
        if (newlyBroken > newlySatisfied) return ReactionType.FROWN

        // Secondary progress check: did the move reduce wall/lamp violations for AI?
        val prevScore = progressScore(prev, ai.secretConditions)
        val currScore = progressScore(curr, ai.secretConditions)
        return when {
            currScore > prevScore -> ReactionType.LOVE
            currScore < prevScore -> ReactionType.FROWN
            else -> ReactionType.NEUTRAL
        }
    }

    /**
     * Picks the best legal cooperative action for [aiPlayerId].
     * Respects AI's own secret conditions AND any conditions the human player has publicly revealed.
     */
    fun chooseAction(state: ServerMatchState, aiPlayerId: String): PlayerAction {
        val ai = state.players.firstOrNull { it.playerId == aiPlayerId } ?: return PlayerAction.Pass
        val humanRevealed = state.players
            .filter { it.playerId != aiPlayerId }
            .flatMap { it.secretConditions }
            .filter { it.id in state.publiclyRevealedConditionIds }

        val aiFulfilled = ai.secretConditions.all { ConditionEvaluator.isSatisfied(state.house, it) }
        if (aiFulfilled && humanRevealed.all { ConditionEvaluator.isSatisfied(state.house, it) }) {
            return PlayerAction.Pass
        }

        val candidates = enumerateUsefulActions(state.house, state.level.victoryConfig.allowedActions)
        var bestAction: PlayerAction = if (aiFulfilled) PlayerAction.Pass else candidates.firstOrNull() ?: PlayerAction.Pass
        var bestScore = Int.MIN_VALUE

        for (action in candidates) {
            val next = state.house.applyAction(action)
            val aiSat = ai.secretConditions.count { ConditionEvaluator.isSatisfied(next, it) }
            val aiProg = progressScore(next, ai.secretConditions)
            val humanRevSat = humanRevealed.count { ConditionEvaluator.isSatisfied(next, it) }

            // Bonus: in tutorial, placing an UNUSUAL lamp upstairs synergizes delightfully with human's UNUSUAL goal
            val tutorialSynergyBonus = when (action) {
                is PlayerAction.AddItem -> if (action.item.style == ItemStyle.UNUSUAL) 3 else 0
                is PlayerAction.SwapItem -> if (action.newItem.style == ItemStyle.UNUSUAL) 2 else 0
                else -> 0
            }

            // Small penalty for undoing a room the human just painted blue in the tutorial
            val keepLivingBlueBonus = if (next[RoomId.LIVING_ROOM].wallColor == ItemColor.BLUE) 4 else 0

            val score = aiSat * 100 + aiProg * 15 + humanRevSat * 45 + tutorialSynergyBonus + keepLivingBlueBonus
            if (score > bestScore) {
                bestScore = score
                bestAction = action
            }
        }
        return bestAction
    }

    /**
     * Picks an unrevealed condition for AI to share during Heart-to-Heart (preferring unsatisfied ones first).
     */
    fun chooseMilestoneConditionId(state: ServerMatchState, aiPlayerId: String): String? {
        val ai = state.players.firstOrNull { it.playerId == aiPlayerId } ?: return null
        val unrevealed = ai.secretConditions.filter { it.id !in state.publiclyRevealedConditionIds }
        val pool = unrevealed.ifEmpty { ai.secretConditions }
        return pool.firstOrNull { !ConditionEvaluator.isSatisfied(state.house, it) }?.id
            ?: pool.firstOrNull()?.id
    }

    private fun progressScore(house: HouseState, conditions: List<ConditionSpec>): Int {
        var score = 0
        for (c in conditions) {
            if (ConditionEvaluator.isSatisfied(house, c)) {
                score += 10
            } else {
                when (c) {
                    is ConditionSpec.WallColorRule -> {
                        val rooms = c.scope.resolve()
                        score += when (c.quantifier) {
                            app.samedream.core.condition.WallQuantifier.NONE ->
                                rooms.count { house[it].wallColor !in c.colors } * 2
                            app.samedream.core.condition.WallQuantifier.ALL,
                            app.samedream.core.condition.WallQuantifier.AT_LEAST ->
                                rooms.count { house[it].wallColor in c.colors } * 2
                        }
                    }
                    is ConditionSpec.PerRoomItemCountRule -> {
                        score += c.scope.resolve().count { r ->
                            val count = ItemType.entries.mapNotNull { house[r][it] }.count { c.filter.matches(it) }
                            c.op.test(count, c.target)
                        } * 3
                    }
                    else -> Unit
                }
            }
        }
        return score
    }

    private fun enumerateUsefulActions(house: HouseState, allowed: Set<ActionKind>): List<PlayerAction> {
        val list = mutableListOf<PlayerAction>()
        for (room in RoomId.entries) {
            val rs = house[room]
            if (ActionKind.PAINT in allowed) {
                for (color in ItemColor.entries) {
                    if (color != rs.wallColor) {
                        list += PlayerAction.PaintWall(room, color)
                    }
                }
            }
            for (slot in ItemType.entries) {
                val existing = rs[slot]
                if (existing == null && ActionKind.ADD in allowed) {
                    for (cand in FurnitureCatalog.itemsForSlot(slot)) {
                        list += PlayerAction.AddItem(room, cand)
                    }
                } else if (existing != null && !existing.isGift) {
                    if (ActionKind.REMOVE in allowed) {
                        list += PlayerAction.RemoveItem(room, slot)
                    }
                    if (ActionKind.SWAP in allowed) {
                        for (cand in FurnitureCatalog.itemsForSlot(slot)) {
                            if (!cand.sameAppearance(existing)) list += PlayerAction.SwapItem(room, cand)
                        }
                    }
                }
            }
        }
        return list
    }
}
