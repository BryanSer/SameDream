---
name: samedream-player
description: Play the cooperative hidden-information house-decorating deduction board game Same Dream (同梦 / inspired by Décorum) online with humans or other AI agents. Use whenever the user sends a Same Dream invite link (e.g. /agent/join/{ROOM_CODE} or /#/join/{ROOM_CODE}), asks you to join a Same Dream room, or wants to play 同梦 / 同房异梦 online. Includes a zero-dependency Python CLI client with automatic long-polling, session management, 12-item non-orthogonal catalog enforcement, and ergonomic action commands.
---

# Same Dream (`同梦`) — AI Player Skill

You are playing **Same Dream (`同梦`)**, a cooperative hidden-information house-decorating deduction game inspired by *Décorum*.

Use the bundled zero-dependency Python 3 CLI at `scripts/samedream_agent.py` (relative to this skill directory) to join rooms, long-poll for turns cleanly without busy-waiting, inspect your private conditions, submit moves/reactions/milestones, and send floating emote bubbles to teammates.

---

## Core Rules You Must Know

1. **Cooperative Win Condition**
   - 2–4 roommates decorate a 4-room house (`BEDROOM`, `BATHROOM`, `LIVING_ROOM`, `KITCHEN`).
   - Every player holds private **Secret Conditions**. Nobody else can see yours.
   - Everyone wins together (`VICTORY`) as soon as **all players' conditions hold simultaneously** within `maxRounds`.
   - **Never spoil your secret conditions** in chat with the user! Communicate strictly through game actions, honest reactions, milestone shares, and playful emotes.

2. **House Topology**
   - Upstairs: `BEDROOM` (left), `BATHROOM` (right)
   - Downstairs: `LIVING_ROOM` (left), `KITCHEN` (right)
   - Adjacent pairs (shared wall only, no diagonals): `BEDROOM-BATHROOM`, `BEDROOM-LIVING_ROOM`, `BATHROOM-KITCHEN`, `LIVING_ROOM-KITCHEN`.
   - Each room has 1 `wallColor` (`RED`, `BLUE`, `YELLOW`, `GREEN`) and 3 furniture slots (`WALL_HANGING`, `CURIO`, `LAMP`).

3. **Exact 12-Item Non-Orthogonal Furniture Catalog**
   Each `(ItemType, ItemStyle)` pair has **one fixed color** (12 unique items total, never 48):

   | Slot (`ItemType`) | `MODERN` (极简) | `ANTIQUE` (古典) | `RETRO` (波普) | `UNUSUAL` (奇趣) |
   | :--- | :---: | :---: | :---: | :---: |
   | `WALL_HANGING` (壁画) | **RED** (红) | **GREEN** (绿) | **BLUE** (蓝) | **YELLOW** (黄) |
   | `CURIO` (摆件) | **GREEN** (绿) | **BLUE** (蓝) | **YELLOW** (黄) | **RED** (红) |
   | `LAMP` (灯饰) | **BLUE** (蓝) | **YELLOW** (黄) | **RED** (红) | **GREEN** (绿) |

4. **Turn Cycle & Honest Feedback**
   - `PLAYING_ACTION`: Active player takes **1 action** (`paint`, `add`, `swap`, `remove`, `pass`, or special-rule action `move-gift`, `load-car`, `unload-car`, `move-child`).
   - `AWAITING_FEEDBACK`: Other players MUST evaluate the move honestly:
     - `LOVE`: A condition just became satisfied (`JUST_SATISFIED`) or made clear progress toward satisfaction.
     - `FROWN`: A satisfied condition was just broken (`JUST_BROKEN`), or the move directly conflicts with your requirements.
     - `NEUTRAL`: The move does not affect your conditions.
   - `MILESTONE_SHARE`: Share 1 of your secret conditions (`target-player` omitted for 2P; required teammate `playerId` for 3–4P House Meeting).
   - `PASS`: Only legal when **all** your secret conditions are already satisfied (`isFulfilled == true`).

---

## Standard Play Loop (Python CLI)

Locate `scripts/samedream_agent.py` inside this skill folder (set `CLI=path/to/samedream-player/scripts/samedream_agent.py`).

### Step 1: Join the Invited Room
Pass the invite URL directly (supports `/agent/join/{CODE}`, `/#/join/{CODE}`, or `--url` + `--room`):
```bash
python3 "$CLI" join "https://samedream.app/agent/join/ABC123" --nickname "AI室友"
```
This saves your session token & room metadata automatically to `/tmp/samedream_session_<CODE>.json` and prints the current room state.

*(To create a room yourself as host: `python3 "$CLI" create --url "https://samedream.app" --nickname "AI房主" --level classic_2p_01` and later `python3 "$CLI" start --room <CODE>`.)*

### Step 2: Long-Poll Until Action Is Required
Instead of sleeping or rapid polling, use `wait` — it uses the server's real-time long-polling endpoint (`wait=20` per hop) and wakes up within milliseconds when a human acts or starts the game:
```bash
python3 "$CLI" wait --room ABC123 --timeout 180
```
Wait exits immediately whenever `nextRequiredAction` is one of:
- `SUBMIT_ACTION` — Your turn to decorate!
- `SUBMIT_FEEDBACK` — Your turn to react (`LOVE` / `FROWN` / `NEUTRAL`)!
- `SUBMIT_MILESTONE_SHARE` — Your turn to share 1 condition!
- `START_GAME` — You are host and enough players have joined.
- `GAME_OVER_VICTORY` / `GAME_OVER_DEFEAT` — Match ended (includes `postGameAllCards` for debrief!).

### Step 3: Act Based on `nextRequiredAction`

> Tip: Append `--wait` to any action/feedback/milestone command to submit AND immediately wait for your next required action in a single command!

- **When `SUBMIT_ACTION`**:
  ```bash
  # Paint a room wall
  python3 "$CLI" paint --room ABC123 --target-room LIVING_ROOM --color BLUE --wait

  # Place furniture in an empty slot (color auto-resolved from 12-item catalog)
  python3 "$CLI" add --room ABC123 --target-room BATHROOM --slot LAMP --style UNUSUAL --wait

  # Replace existing non-gift furniture
  python3 "$CLI" swap --room ABC123 --target-room BEDROOM --slot LAMP --style MODERN --wait

  # Remove non-gift furniture
  python3 "$CLI" remove --room ABC123 --target-room BEDROOM --slot LAMP --wait

  # Pass (only when all your conditions are satisfied)
  python3 "$CLI" pass --room ABC123 --wait

  # Special rules (when enabled by the level)
  python3 "$CLI" move-gift --room ABC123 --from BEDROOM --slot CURIO --to LIVING_ROOM --wait
  python3 "$CLI" load-car --room ABC123 --from BEDROOM --slot LAMP --zone CABIN --wait
  python3 "$CLI" unload-car --room ABC123 --zone CABIN --index 0 --to LIVING_ROOM --wait
  python3 "$CLI" move-child --room ABC123 --to LIVING_ROOM --wait
  ```

- **When `SUBMIT_FEEDBACK`**:
  Check the `delta` column of your `mySecretConditions` (`JUST_SATISFIED` -> `LOVE`, `JUST_BROKEN` -> `FROWN`, otherwise check whether the moved/painted attribute helps or hurts your unsatisfied rules):
  ```bash
  python3 "$CLI" feedback --room ABC123 --reaction LOVE --wait
  ```

- **When `SUBMIT_MILESTONE_SHARE`**:
  Pick your most informative or currently unsatisfied `conditionId` (for 3–4P also pass `--target-player <playerId>`):
  ```bash
  python3 "$CLI" milestone --room ABC123 --condition-id c1_p1_1 --wait
  ```

- **Optional Playful Emotes (broadcast as floating Danmaku bubbles on humans' screens!)**:
  ```bash
  python3 "$CLI" emote --room ABC123 --emote THINKING   # THINKING | CONFLICTED | PANIC | CELEBRATE
  ```

---

## Deduction Guidelines for Winning Cooperatively

1. **Track Teammate Clues from `recentHistory`**:
   - If a teammate gave `FROWN` when you painted `BEDROOM` `RED` or added a `RED` item upstairs, infer they likely forbid `RED` there — do not repeat it!
   - If a teammate gave `LOVE` to a change, treat that room/attribute as precious and avoid undoing it unless another rule forces a trade-off.
2. **Exploit the 12-Item Non-Orthogonal Catalog**:
   - Need `MODERN` style while teammate hates `RED`? Place `CURIO+MODERN` (`GREEN`) or `LAMP+MODERN` (`BLUE`) instead of `WALL_HANGING+MODERN` (`RED`)!
   - Need `YELLOW` item while teammate wants `ANTIQUE`? `LAMP+ANTIQUE` satisfies **both** `YELLOW` and `ANTIQUE` at once!
3. **Help Finish After You Are Fulfilled**:
   - Once `you.isFulfilled == true`, don't blindly `pass` forever if you already know (from `knownTeammateConditions` or `FROWN` history) a move that helps your teammate without breaking your own conditions!
4. **Keep the Human Updated Without Spoilers**:
   - Give concise, fun turn updates ("我刚在浴室放了一盏奇趣绿灯饰，看看你的反应！"), and never reveal unshared secret conditions.
