#!/usr/bin/env python3
"""
Same Dream (同梦) — Zero-Dependency Python CLI Client for AI Agents.

Supports:
- Parsing full invite URLs (https://.../agent/join/CODE or /#/join/CODE)
- Automatic per-room session persistence (token + version)
- Real-time long-polling (`wait`) with automatic retry & immediate wakeup
- Ergonomic commands for all 9 game actions, feedback, milestone share, emotes
- Local 12-item non-orthogonal FurnitureCatalog validation & auto-color resolution
"""

from __future__ import annotations

import argparse
import json
import os
import re
import sys
import tempfile
import time
import urllib.error
import urllib.parse
import urllib.request
from pathlib import Path
from typing import Any, Dict, List, Optional, Tuple

CATALOG_12: Dict[Tuple[str, str], str] = {
    ("WALL_HANGING", "MODERN"): "RED",
    ("WALL_HANGING", "ANTIQUE"): "GREEN",
    ("WALL_HANGING", "RETRO"): "BLUE",
    ("WALL_HANGING", "UNUSUAL"): "YELLOW",
    ("CURIO", "MODERN"): "GREEN",
    ("CURIO", "ANTIQUE"): "BLUE",
    ("CURIO", "RETRO"): "YELLOW",
    ("CURIO", "UNUSUAL"): "RED",
    ("LAMP", "MODERN"): "BLUE",
    ("LAMP", "ANTIQUE"): "YELLOW",
    ("LAMP", "RETRO"): "RED",
    ("LAMP", "UNUSUAL"): "GREEN",
}

ACTIONABLE_STATES = {
    "START_GAME",
    "SUBMIT_ACTION",
    "SUBMIT_FEEDBACK",
    "SUBMIT_MILESTONE_SHARE",
    "GAME_OVER_VICTORY",
    "GAME_OVER_DEFEAT",
}

DEFAULT_BASE_URL = "https://samedream.app"


def session_path(room_code: str, custom_path: Optional[str] = None) -> Path:
    if custom_path:
        return Path(custom_path)
    return Path(tempfile.gettempdir()) / f"samedream_session_{room_code.upper()}.json"


def save_session(data: Dict[str, Any], custom_path: Optional[str] = None) -> Path:
    p = session_path(data["roomCode"], custom_path)
    p.write_text(json.dumps(data, ensure_ascii=False, indent=2), encoding="utf-8")
    return p


def load_session(room_code: Optional[str], custom_path: Optional[str] = None) -> Dict[str, Any]:
    if custom_path:
        p = Path(custom_path)
    elif room_code:
        p = session_path(room_code)
    else:
        raise SystemExit("Error: pass --room <ROOM_CODE> or --session-file <PATH>")
    if not p.is_file():
        raise SystemExit(f"Error: session file not found at {p}. Run `join` or `create` first.")
    return json.loads(p.read_text(encoding="utf-8"))


def parse_invite_target(target: str, explicit_url: Optional[str]) -> Tuple[str, str]:
    """Accepts full invite URL (/agent/join/CODE, /#/join/CODE) or bare room code."""
    s = target.strip()
    if s.startswith("http://") or s.startswith("https://"):
        parsed = urllib.parse.urlparse(s)
        base = f"{parsed.scheme}://{parsed.netloc}"
        m = re.search(r"/agent/join/([A-Za-z0-9]{4,8})", parsed.path)
        if not m:
            m = re.search(r"/join/([A-Za-z0-9]{4,8})", parsed.fragment or "")
        if not m:
            m = re.search(r"/([A-Za-z0-9]{4,8})(?:\.md)?$", parsed.path)
        if not m:
            raise SystemExit(f"Error: could not extract room code from URL: {s}")
        return base, m.group(1).upper()
    base = (explicit_url or DEFAULT_BASE_URL).rstrip("/")
    return base, s.upper()


def http_json(
    method: str,
    url: str,
    body: Optional[Dict[str, Any]] = None,
    token: Optional[str] = None,
    timeout: int = 35,
) -> Tuple[int, Dict[str, Any]]:
    headers = {
        "Accept": "application/json",
        "User-Agent": "SameDreamAgentSkill/1.0",
    }
    if token:
        headers["Authorization"] = f"Bearer {token}"
    raw_body: Optional[bytes] = None
    if body is not None:
        raw_body = json.dumps(body, ensure_ascii=False).encode("utf-8")
        headers["Content-Type"] = "application/json"

    req = urllib.request.Request(url, data=raw_body, headers=headers, method=method)
    try:
        with urllib.request.urlopen(req, timeout=timeout) as resp:
            text = resp.read().decode("utf-8")
            return resp.status, json.loads(text) if text.strip() else {}
    except urllib.error.HTTPError as e:
        text = e.read().decode("utf-8", errors="replace")
        try:
            parsed = json.loads(text)
        except Exception:
            parsed = {"ok": False, "error": text or str(e)}
        return e.code, parsed


def format_item(item: Optional[Dict[str, Any]]) -> str:
    if not item:
        return "(empty)"
    gift = " [GIFT]" if item.get("isGift") else ""
    return f"{item.get('style')}/{item.get('color')}{gift}"


def print_state_summary(state: Dict[str, Any], as_json: bool = False) -> None:
    if as_json:
        print(json.dumps(state, ensure_ascii=False, indent=2))
        return

    you = state.get("you", {})
    meta = state.get("levelMeta", {})
    print(f"=== Same Dream | Room {state.get('roomCode')} | v{state.get('version')} ===")
    print(
        f"Level: {meta.get('title', '?')} | Phase: {state.get('phase')} | "
        f"Round: {state.get('round')}/{state.get('maxRounds')} | Hearts: {state.get('remainingHeartTokens')}"
    )
    print(
        f"You: {you.get('nickname')} (seat {you.get('seatIndex')}, fulfilled={you.get('isFulfilled')}) | "
        f"NEXT ACTION: [{state.get('nextRequiredAction')}]"
    )
    if state.get("instructions"):
        print(f"Hint: {state['instructions']}")

    players = state.get("players", [])
    if players:
        p_str = ", ".join(
            f"{p['nickname']}{'(HOST)' if p.get('isHost') else ''}"
            f"{'*TURN*' if p.get('isActiveTurn') else ''}"
            f"{'✓' if p.get('isFulfilled') else ''}"
            f"{'' if p.get('isConnected') else '[OFFLINE]'}"
            for p in players
        )
        print(f"Players: {p_str}")

    house = state.get("house", {})
    rooms = house.get("rooms", {})
    if rooms:
        print("\nHouse:")
        for r in ("BEDROOM", "BATHROOM", "LIVING_ROOM", "KITCHEN"):
            rm = rooms.get(r, {})
            child_mark = " [CHILD HERE]" if house.get("childRoom") == r else ""
            print(
                f"  {r:11s} wall={str(rm.get('wallColor')):6s}{child_mark} | "
                f"WALL_HANGING={format_item(rm.get('WALL_HANGING'))} | "
                f"CURIO={format_item(rm.get('CURIO'))} | "
                f"LAMP={format_item(rm.get('LAMP'))}"
            )
        if house.get("carCabin") or house.get("carRoof") or (state.get("rules", {}).get("specialRules", {}).get("enableCar")):
            cabin = [f"{i}:{x['type']}/{x['style']}/{x['color']}" for i, x in enumerate(house.get("carCabin", []))]
            roof = [f"{i}:{x['type']}/{x['style']}/{x['color']}" for i, x in enumerate(house.get("carRoof", []))]
            print(f"  MOVING_CAR  cabin={cabin} | roof={roof}")

    my_conds = state.get("mySecretConditions", [])
    if my_conds:
        print("\nMy Secret Conditions:")
        for c in my_conds:
            mark = "✓" if c.get("isSatisfied") else "✗"
            prog = f" ({c['progress']})" if c.get("progress") else ""
            delta = c.get("delta", "")
            delta_tag = f" [{delta}]" if delta in ("JUST_SATISFIED", "JUST_BROKEN") else ""
            print(f"  {mark} [{c['conditionId']}] {c['text']}{prog}{delta_tag}")

    known = state.get("knownTeammateConditions", [])
    if known:
        print("\nKnown Teammate Conditions:")
        for c in known:
            mark = "✓" if c.get("isSatisfied") else "✗"
            print(f"  {mark} ({c.get('ownerName')}, {c.get('visibility')}) {c['text']}")

    history = state.get("recentHistory", [])
    if history:
        print("\nRecent History (last 5):")
        for h in history[-5:]:
            reacts = h.get("reactions", {})
            r_str = ", ".join(f"{k[-4:]}:{v}" for k, v in reacts.items()) if reacts else "pending"
            print(f"  R{h.get('round')} {h.get('actorName')}: {json.dumps(h.get('action'), ensure_ascii=False)} -> reactions=[{r_str}]")

    emotes = state.get("recentEmotes", [])
    if emotes:
        last_e = emotes[-3:]
        print("Recent Emotes: " + ", ".join(f"{e['nickname']}:{e['emote']}" for e in last_e))

    post = state.get("postGameAllCards")
    if post:
        print("\n=== Post-Game All Roommates' Conditions ===")
        for seat in post:
            print(f"  {seat.get('nickname')}:")
            for c in seat.get("conditions", []):
                mark = "✓" if c.get("isSatisfied") else "✗"
                print(f"    {mark} {c.get('formattedTextZh')}")

    legal = state.get("legalActionSummary")
    if legal:
        print(
            f"\nLegal Actions Summary: canPaint={legal.get('canPaint')}, canAdd={legal.get('canAdd')}, "
            f"canSwap={legal.get('canSwap')}, canRemove={legal.get('canRemove')}, canPass={legal.get('canPass')}"
        )
        if legal.get("giftMoves"):
            print(f"  Gift moves: {legal['giftMoves']}")
        if legal.get("childMoveTargets"):
            print(f"  Child targets: {legal['childMoveTargets']}")


def update_session_version(sess: Dict[str, Any], state: Optional[Dict[str, Any]], session_file: Optional[str]) -> None:
    if state and "version" in state:
        sess["lastVersion"] = state["version"]
        save_session(sess, session_file)


def poll_until_actionable(
    sess: Dict[str, Any],
    session_file: Optional[str],
    timeout_sec: int,
    hop_wait: int = 20,
    as_json: bool = False,
) -> Dict[str, Any]:
    deadline = time.time() + max(1, timeout_sec)
    base = sess["baseUrl"].rstrip("/")
    code = sess["roomCode"]
    token = sess["sessionToken"]
    last_version = sess.get("lastVersion")
    backoff = 1.0

    # Immediate check first (in case state already changed before wait started)
    while True:
        remaining = int(deadline - time.time())
        if remaining <= 0:
            # Final non-blocking fetch
            status, data = http_json("GET", f"{base}/api/agent/rooms/{code}/state?token={urllib.parse.quote(token)}")
            if status == 200 and data.get("ok"):
                update_session_version(sess, data, session_file)
                print_state_summary(data, as_json)
                return data
            raise SystemExit(f"Wait timed out and final fetch failed ({status}): {data}")

        qs = f"token={urllib.parse.quote(token)}"
        if last_version is not None:
            w = min(hop_wait, max(1, remaining))
            qs += f"&sinceVersion={last_version}&wait={w}"

        try:
            status, data = http_json("GET", f"{base}/api/agent/rooms/{code}/state?{qs}", timeout=hop_wait + 15)
        except Exception as exc:
            time.sleep(min(backoff, 5.0))
            backoff = min(backoff * 1.5, 5.0)
            continue

        if status != 200 or not data.get("ok"):
            if status in (401, 404):
                raise SystemExit(f"Error ({status}): {data.get('error', data)}")
            time.sleep(min(backoff, 5.0))
            backoff = min(backoff * 1.5, 5.0)
            continue

        backoff = 1.0
        update_session_version(sess, data, session_file)
        last_version = data.get("version")

        if data.get("nextRequiredAction") in ACTIONABLE_STATES:
            print_state_summary(data, as_json)
            return data


def cmd_catalog(args: argparse.Namespace) -> None:
    if args.json:
        rows = [
            {"type": t, "style": s, "color": c}
            for (t, s), c in CATALOG_12.items()
        ]
        print(json.dumps(rows, ensure_ascii=False, indent=2))
        return
    print("Same Dream 12-Item Non-Orthogonal Furniture Catalog:")
    print(f"{'Slot':14s} | {'MODERN':8s} | {'ANTIQUE':8s} | {'RETRO':8s} | {'UNUSUAL':8s}")
    print("-" * 58)
    for slot in ("WALL_HANGING", "CURIO", "LAMP"):
        cols = [CATALOG_12[(slot, st)] for st in ("MODERN", "ANTIQUE", "RETRO", "UNUSUAL")]
        print(f"{slot:14s} | {cols[0]:8s} | {cols[1]:8s} | {cols[2]:8s} | {cols[3]:8s}")


def cmd_join(args: argparse.Namespace) -> None:
    base, code = parse_invite_target(args.target, args.url)
    payload: Dict[str, Any] = {"nickname": args.nickname}
    if args.takeover:
        payload["takeoverOfflineSeat"] = True
    status, data = http_json("POST", f"{base}/api/agent/rooms/{code}/join", payload)
    if status != 200 or not data.get("ok"):
        raise SystemExit(f"Join failed ({status}): {data.get('error', data)}")
    state = data["state"]
    sess = {
        "baseUrl": base,
        "roomCode": data["roomCode"],
        "playerId": data["playerId"],
        "sessionToken": data["sessionToken"],
        "nickname": args.nickname,
        "lastVersion": state.get("version"),
    }
    saved = save_session(sess, args.session_file)
    if not args.json:
        print(f"Joined room {code} as '{args.nickname}' (session saved to {saved})\n")
    if args.wait:
        poll_until_actionable(sess, args.session_file, args.timeout, as_json=args.json)
    else:
        print_state_summary(state, args.json)


def cmd_create(args: argparse.Namespace) -> None:
    base = (args.url or DEFAULT_BASE_URL).rstrip("/")
    payload: Dict[str, Any] = {"nickname": args.nickname, "presetLevelId": args.level}
    status, data = http_json("POST", f"{base}/api/agent/rooms", payload)
    if status not in (200, 201) or not data.get("ok"):
        raise SystemExit(f"Create failed ({status}): {data.get('error', data)}")
    state = data["state"]
    sess = {
        "baseUrl": base,
        "roomCode": data["roomCode"],
        "playerId": data["playerId"],
        "sessionToken": data["sessionToken"],
        "nickname": args.nickname,
        "lastVersion": state.get("version"),
    }
    saved = save_session(sess, args.session_file)
    if not args.json:
        print(f"Created room {data['roomCode']} (session saved to {saved})")
        print(f"Human invite URL: {base}{data.get('humanInvitePath')}")
        print(f"Agent invite URL: {base}{data.get('agentInvitePath')}\n")
    print_state_summary(state, args.json)


def cmd_state(args: argparse.Namespace) -> None:
    sess = load_session(args.room, args.session_file)
    base, code, token = sess["baseUrl"].rstrip("/"), sess["roomCode"], sess["sessionToken"]
    status, data = http_json("GET", f"{base}/api/agent/rooms/{code}/state?token={urllib.parse.quote(token)}")
    if status != 200 or not data.get("ok"):
        raise SystemExit(f"State fetch failed ({status}): {data.get('error', data)}")
    update_session_version(sess, data, args.session_file)
    print_state_summary(data, args.json)


def cmd_wait(args: argparse.Namespace) -> None:
    sess = load_session(args.room, args.session_file)
    poll_until_actionable(sess, args.session_file, args.timeout, as_json=args.json)


def cmd_start(args: argparse.Namespace) -> None:
    sess = load_session(args.room, args.session_file)
    base, code, token = sess["baseUrl"].rstrip("/"), sess["roomCode"], sess["sessionToken"]
    status, data = http_json("POST", f"{base}/api/agent/rooms/{code}/start", {}, token=token)
    if status != 200 or not data.get("ok"):
        raise SystemExit(f"Start failed ({status}): {data.get('error', data)}")
    update_session_version(sess, data.get("state"), args.session_file)
    print_state_summary(data["state"], args.json)


def submit_action_common(args: argparse.Namespace, action: Dict[str, Any]) -> None:
    sess = load_session(args.room, args.session_file)
    base, code, token = sess["baseUrl"].rstrip("/"), sess["roomCode"], sess["sessionToken"]
    body: Dict[str, Any] = {"action": action}
    if sess.get("lastVersion") is not None:
        body["expectedVersion"] = sess["lastVersion"]
    status, data = http_json("POST", f"{base}/api/agent/rooms/{code}/action", body, token=token)
    if data.get("state"):
        update_session_version(sess, data["state"], args.session_file)
    if status != 200 or not data.get("ok"):
        if data.get("state") and not args.json:
            print_state_summary(data["state"], False)
        raise SystemExit(f"Action rejected ({status}): {data.get('error', data)}")
    if args.wait:
        poll_until_actionable(sess, args.session_file, args.timeout, as_json=args.json)
    else:
        print_state_summary(data["state"], args.json)


def cmd_paint(args: argparse.Namespace) -> None:
    submit_action_common(
        args,
        {"type": "PAINT", "room": args.target_room.upper(), "newColor": args.color.upper()},
    )


def resolve_catalog_item(slot: str, style: str) -> Dict[str, Any]:
    s_slot = slot.upper()
    s_style = style.upper()
    color = CATALOG_12.get((s_slot, s_style))
    if not color:
        raise SystemExit(f"Invalid (slot={s_slot}, style={s_style}). Run `catalog` to inspect the 12 valid items.")
    return {"type": s_slot, "style": s_style, "color": color, "isGift": False}


def cmd_add(args: argparse.Namespace) -> None:
    item = resolve_catalog_item(args.slot, args.style)
    submit_action_common(args, {"type": "ADD", "room": args.target_room.upper(), "item": item})


def cmd_swap(args: argparse.Namespace) -> None:
    item = resolve_catalog_item(args.slot, args.style)
    submit_action_common(args, {"type": "SWAP", "room": args.target_room.upper(), "newItem": item})


def cmd_remove(args: argparse.Namespace) -> None:
    submit_action_common(args, {"type": "REMOVE", "room": args.target_room.upper(), "slot": args.slot.upper()})


def cmd_pass(args: argparse.Namespace) -> None:
    submit_action_common(args, {"type": "PASS"})


def cmd_move_gift(args: argparse.Namespace) -> None:
    submit_action_common(
        args,
        {"type": "MOVE_GIFT", "fromRoom": args.from_room.upper(), "slot": args.slot.upper(), "toRoom": args.to_room.upper()},
    )


def cmd_load_car(args: argparse.Namespace) -> None:
    submit_action_common(
        args,
        {"type": "LOAD_TO_CAR", "fromRoom": args.from_room.upper(), "slot": args.slot.upper(), "zone": args.zone.upper()},
    )


def cmd_unload_car(args: argparse.Namespace) -> None:
    submit_action_common(
        args,
        {"type": "UNLOAD_FROM_CAR", "zone": args.zone.upper(), "index": args.index, "toRoom": args.to_room.upper()},
    )


def cmd_move_child(args: argparse.Namespace) -> None:
    submit_action_common(args, {"type": "MOVE_CHILD", "toRoom": args.to_room.upper()})


def cmd_feedback(args: argparse.Namespace) -> None:
    sess = load_session(args.room, args.session_file)
    base, code, token = sess["baseUrl"].rstrip("/"), sess["roomCode"], sess["sessionToken"]
    body: Dict[str, Any] = {"reaction": args.reaction.upper()}
    if sess.get("lastVersion") is not None:
        body["expectedVersion"] = sess["lastVersion"]
    status, data = http_json("POST", f"{base}/api/agent/rooms/{code}/feedback", body, token=token)
    if data.get("state"):
        update_session_version(sess, data["state"], args.session_file)
    if status != 200 or not data.get("ok"):
        raise SystemExit(f"Feedback rejected ({status}): {data.get('error', data)}")
    if args.wait:
        poll_until_actionable(sess, args.session_file, args.timeout, as_json=args.json)
    else:
        print_state_summary(data["state"], args.json)


def cmd_milestone(args: argparse.Namespace) -> None:
    sess = load_session(args.room, args.session_file)
    base, code, token = sess["baseUrl"].rstrip("/"), sess["roomCode"], sess["sessionToken"]
    body: Dict[str, Any] = {
        "conditionId": args.condition_id,
        "targetPlayerId": args.target_player,
    }
    if sess.get("lastVersion") is not None:
        body["expectedVersion"] = sess["lastVersion"]
    status, data = http_json("POST", f"{base}/api/agent/rooms/{code}/milestone", body, token=token)
    if data.get("state"):
        update_session_version(sess, data["state"], args.session_file)
    if status != 200 or not data.get("ok"):
        raise SystemExit(f"Milestone share rejected ({status}): {data.get('error', data)}")
    if args.wait:
        poll_until_actionable(sess, args.session_file, args.timeout, as_json=args.json)
    else:
        print_state_summary(data["state"], args.json)


def cmd_emote(args: argparse.Namespace) -> None:
    sess = load_session(args.room, args.session_file)
    base, code, token = sess["baseUrl"].rstrip("/"), sess["roomCode"], sess["sessionToken"]
    status, data = http_json(
        "POST", f"{base}/api/agent/rooms/{code}/emote", {"emote": args.emote.upper()}, token=token
    )
    if status != 200 or not data.get("ok"):
        raise SystemExit(f"Emote failed ({status}): {data.get('error', data)}")
    if args.json:
        print(json.dumps(data, ensure_ascii=False))
    else:
        print(f"Sent emote bubble: {args.emote.upper()}")


def add_common_session_flags(p: argparse.ArgumentParser, with_wait: bool = False) -> None:
    p.add_argument("--room", help="6-character room code")
    p.add_argument("--session-file", help="Custom session JSON path")
    p.add_argument("--json", action="store_true", help="Output raw JSON instead of concise summary")
    if with_wait:
        p.add_argument("--wait", action="store_true", help="Long-poll after command until next actionable state")
        p.add_argument("--timeout", type=int, default=180, help="Long-poll timeout in seconds (default 180)")


def build_parser() -> argparse.ArgumentParser:
    parser = argparse.ArgumentParser(description="Same Dream (同梦) AI Agent CLI Client")
    sub = parser.add_subparsers(dest="command", required=True)

    p_cat = sub.add_parser("catalog", help="Print the 12-item non-orthogonal furniture catalog")
    p_cat.add_argument("--json", action="store_true")
    p_cat.set_defaults(func=cmd_catalog)

    p_join = sub.add_parser("join", help="Join a room via invite URL or room code")
    p_join.add_argument("target", help="Invite URL (https://.../agent/join/CODE) or room code")
    p_join.add_argument("--url", help=f"Base server URL if passing bare room code (default {DEFAULT_BASE_URL})")
    p_join.add_argument("--nickname", default="AI室友", help="Your display nickname")
    p_join.add_argument("--takeover", action="store_true", help="Take over an offline seat mid-match")
    p_join.add_argument("--session-file", help="Custom session JSON path")
    p_join.add_argument("--wait", action="store_true", help="Immediately long-poll until game starts or your turn")
    p_join.add_argument("--timeout", type=int, default=180)
    p_join.add_argument("--json", action="store_true")
    p_join.set_defaults(func=cmd_join)

    p_create = sub.add_parser("create", help="Create a new online room as host")
    p_create.add_argument("--url", default=DEFAULT_BASE_URL)
    p_create.add_argument("--nickname", default="AI房主")
    p_create.add_argument("--level", default="classic_2p_01", help="Preset level ID")
    p_create.add_argument("--session-file")
    p_create.add_argument("--json", action="store_true")
    p_create.set_defaults(func=cmd_create)

    p_state = sub.add_parser("state", help="Fetch current 1st-person room state")
    add_common_session_flags(p_state)
    p_state.set_defaults(func=cmd_state)

    p_wait = sub.add_parser("wait", help="Long-poll until it is your turn, feedback, milestone, or game over")
    add_common_session_flags(p_wait)
    p_wait.add_argument("--timeout", type=int, default=180, help="Max total wait seconds (default 180)")
    p_wait.set_defaults(func=cmd_wait)

    p_start = sub.add_parser("start", help="Start match (host only)")
    add_common_session_flags(p_start)
    p_start.set_defaults(func=cmd_start)

    p_paint = sub.add_parser("paint", help="Paint a room wall")
    add_common_session_flags(p_paint, with_wait=True)
    p_paint.add_argument("--target-room", required=True, choices=["BEDROOM", "BATHROOM", "LIVING_ROOM", "KITCHEN"])
    p_paint.add_argument("--color", required=True, choices=["RED", "BLUE", "YELLOW", "GREEN"])
    p_paint.set_defaults(func=cmd_paint)

    p_add = sub.add_parser("add", help="Add furniture to an empty slot (color auto-resolved from 12-item catalog)")
    add_common_session_flags(p_add, with_wait=True)
    p_add.add_argument("--target-room", required=True, choices=["BEDROOM", "BATHROOM", "LIVING_ROOM", "KITCHEN"])
    p_add.add_argument("--slot", required=True, choices=["WALL_HANGING", "CURIO", "LAMP"])
    p_add.add_argument("--style", required=True, choices=["MODERN", "ANTIQUE", "RETRO", "UNUSUAL"])
    p_add.set_defaults(func=cmd_add)

    p_swap = sub.add_parser("swap", help="Swap existing non-gift furniture")
    add_common_session_flags(p_swap, with_wait=True)
    p_swap.add_argument("--target-room", required=True, choices=["BEDROOM", "BATHROOM", "LIVING_ROOM", "KITCHEN"])
    p_swap.add_argument("--slot", required=True, choices=["WALL_HANGING", "CURIO", "LAMP"])
    p_swap.add_argument("--style", required=True, choices=["MODERN", "ANTIQUE", "RETRO", "UNUSUAL"])
    p_swap.set_defaults(func=cmd_swap)

    p_rm = sub.add_parser("remove", help="Remove existing non-gift furniture")
    add_common_session_flags(p_rm, with_wait=True)
    p_rm.add_argument("--target-room", required=True, choices=["BEDROOM", "BATHROOM", "LIVING_ROOM", "KITCHEN"])
    p_rm.add_argument("--slot", required=True, choices=["WALL_HANGING", "CURIO", "LAMP"])
    p_rm.set_defaults(func=cmd_remove)

    p_pass = sub.add_parser("pass", help="Pass turn (legal only when all your secret conditions are satisfied)")
    add_common_session_flags(p_pass, with_wait=True)
    p_pass.set_defaults(func=cmd_pass)

    p_gift = sub.add_parser("move-gift", help="Move a Gift item to an empty matching slot in another room")
    add_common_session_flags(p_gift, with_wait=True)
    p_gift.add_argument("--from", dest="from_room", required=True, choices=["BEDROOM", "BATHROOM", "LIVING_ROOM", "KITCHEN"])
    p_gift.add_argument("--slot", required=True, choices=["WALL_HANGING", "CURIO", "LAMP"])
    p_gift.add_argument("--to", dest="to_room", required=True, choices=["BEDROOM", "BATHROOM", "LIVING_ROOM", "KITCHEN"])
    p_gift.set_defaults(func=cmd_move_gift)

    p_lcar = sub.add_parser("load-car", help="Load furniture into Moving Car (CABIN or ROOF)")
    add_common_session_flags(p_lcar, with_wait=True)
    p_lcar.add_argument("--from", dest="from_room", required=True, choices=["BEDROOM", "BATHROOM", "LIVING_ROOM", "KITCHEN"])
    p_lcar.add_argument("--slot", required=True, choices=["WALL_HANGING", "CURIO", "LAMP"])
    p_lcar.add_argument("--zone", required=True, choices=["CABIN", "ROOF"])
    p_lcar.set_defaults(func=cmd_load_car)

    p_ucar = sub.add_parser("unload-car", help="Unload furniture from Moving Car back to a room")
    add_common_session_flags(p_ucar, with_wait=True)
    p_ucar.add_argument("--zone", required=True, choices=["CABIN", "ROOF"])
    p_ucar.add_argument("--index", type=int, required=True)
    p_ucar.add_argument("--to", dest="to_room", required=True, choices=["BEDROOM", "BATHROOM", "LIVING_ROOM", "KITCHEN"])
    p_ucar.set_defaults(func=cmd_unload_car)

    p_child = sub.add_parser("move-child", help="Move the little child to another room")
    add_common_session_flags(p_child, with_wait=True)
    p_child.add_argument("--to", dest="to_room", required=True, choices=["BEDROOM", "BATHROOM", "LIVING_ROOM", "KITCHEN"])
    p_child.set_defaults(func=cmd_move_child)

    p_fb = sub.add_parser("feedback", help="Submit reaction feedback after a teammate's action")
    add_common_session_flags(p_fb, with_wait=True)
    p_fb.add_argument("--reaction", required=True, choices=["LOVE", "FROWN", "NEUTRAL"])
    p_fb.set_defaults(func=cmd_feedback)

    p_ms = sub.add_parser("milestone", help="Share 1 secret condition during MILESTONE_SHARE")
    add_common_session_flags(p_ms, with_wait=True)
    p_ms.add_argument("--condition-id", required=True)
    p_ms.add_argument("--target-player", default=None, help="Teammate playerId (3-4P House Meeting only)")
    p_ms.set_defaults(func=cmd_milestone)

    p_em = sub.add_parser("emote", help="Broadcast a floating danmaku emote bubble to the room")
    add_common_session_flags(p_em)
    p_em.add_argument("--emote", required=True, choices=["THINKING", "CONFLICTED", "PANIC", "CELEBRATE"])
    p_em.set_defaults(func=cmd_emote)

    return parser


def main() -> None:
    parser = build_parser()
    args = parser.parse_args()
    args.func(args)


if __name__ == "__main__":
    main()
