#!/usr/bin/env python3
"""Work with Kuro inspector dumps (debug builds only).

Collect:
    adb logcat -d -v raw -s KuroInspector > dump.log

Commands:
    python tools/dumps.py extract dump.log out/
        Reassemble every dump in the log into out/<n>.json.
    python tools/dumps.py outline out/3.json
        Print the tree as an indented outline.
    python tools/dumps.py scrub out/3.json fixture.json --keep-id REGEX --keep-text REGEX
        Replace all text and content descriptions with "<redacted>", except on nodes whose
        viewId matches --keep-id or whose own value matches --keep-text. Use it to turn a dump
        into a test fixture with no personal text in it (titles, names, comments, ...).
"""
import argparse
import json
import re
import sys
from pathlib import Path

LINE = re.compile(r"(BEGIN|PART|END) (\d+)(?: (.*))?$")
REDACTED = "<redacted>"


def extract(log_path: Path, out_dir: Path) -> None:
    dumps: dict[str, dict] = {}
    for raw in log_path.read_text(encoding="utf-8", errors="replace").splitlines():
        m = LINE.search(raw.rstrip("\r"))
        if not m:
            continue
        kind, dump_id, rest = m.group(1), m.group(2), m.group(3) or ""
        if kind == "BEGIN":
            header = dict(kv.split("=", 1) for kv in rest.split(" ") if "=" in kv)
            dumps[dump_id] = {"header": header, "parts": {}, "ended": False}
        elif kind == "PART" and dump_id in dumps:
            index, _, data = rest.partition(" ")
            dumps[dump_id]["parts"][int(index)] = data
        elif kind == "END" and dump_id in dumps:
            dumps[dump_id]["ended"] = True

    out_dir.mkdir(parents=True, exist_ok=True)
    for dump_id, d in dumps.items():
        h = d["header"]
        expected = int(h.get("parts", -1))
        parts = d["parts"]
        problem = None
        if not d["ended"]:
            problem = "no END line"
        elif sorted(parts) != list(range(expected)):
            problem = f"has {len(parts)} of {expected} parts (logcat dropped lines?)"
        text = "".join(parts[i] for i in sorted(parts))
        if problem is None and len(text) != int(h.get("chars", -1)):
            problem = f"length {len(text)} != {h.get('chars')}"
        if problem:
            print(f"dump {dump_id}: skipped, {problem}", file=sys.stderr)
            continue
        data = json.loads(text)
        target = out_dir / f"{dump_id}.json"
        target.write_text(json.dumps(data, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
        print(f"{target}  reason={h.get('reason')} package={h.get('package')} "
              f"nodes={h.get('nodes')} windows={h.get('windows')}")


def outline(path: Path) -> None:
    dump = json.loads(path.read_text(encoding="utf-8"))
    print(f"package {dump['packageName']}")

    def short(value: str | None, limit: int = 60) -> str:
        value = (value or "").replace("\n", " ")
        return value if len(value) <= limit else value[: limit - 1] + "…"

    def walk(node: dict, depth: int) -> None:
        parts = [f"#{node['id']}", (node.get("className") or "?").rsplit(".", 1)[-1]]
        if node.get("viewId"):
            parts.append(f"id={node['viewId']}")
        if node.get("clickable"):
            parts.append("[clickable]")
        if node.get("text"):
            parts.append(f"text={short(node['text'])!r}")
        if node.get("contentDescription"):
            parts.append(f"desc={short(node['contentDescription'])!r}")
        print("  " * depth + " ".join(parts))
        for child in node.get("children", []):
            walk(child, depth + 1)

    walk(dump["root"], 0)


def scrub(src: Path, dst: Path, keep_ids: list[str], keep_texts: list[str]) -> None:
    dump = json.loads(src.read_text(encoding="utf-8"))
    id_patterns = [re.compile(p) for p in keep_ids]
    text_patterns = [re.compile(p) for p in keep_texts]
    kept = redacted = 0

    def walk(node: dict) -> None:
        nonlocal kept, redacted
        keep_node = any(p.search(node.get("viewId") or "") for p in id_patterns)
        for field in ("text", "contentDescription"):
            value = node.get(field)
            if value is None:
                continue
            if keep_node or any(p.search(value) for p in text_patterns):
                kept += 1
            else:
                node[field] = REDACTED
                redacted += 1
        for child in node.get("children", []):
            walk(child)

    walk(dump["root"])
    dst.parent.mkdir(parents=True, exist_ok=True)
    dst.write_text(json.dumps(dump, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
    print(f"{dst}: kept {kept} text value(s), redacted {redacted}")


def main() -> None:
    sys.stdout.reconfigure(encoding="utf-8")  # Windows consoles default to a legacy code page
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    sub = parser.add_subparsers(dest="command", required=True)
    p = sub.add_parser("extract")
    p.add_argument("log", type=Path)
    p.add_argument("out", type=Path)
    p = sub.add_parser("outline")
    p.add_argument("dump", type=Path)
    p = sub.add_parser("scrub")
    p.add_argument("dump", type=Path)
    p.add_argument("out", type=Path)
    p.add_argument("--keep-id", action="append", default=[], help="regex on viewId; keep that node's text")
    p.add_argument("--keep-text", action="append", default=[], help="regex on a value; keep values that match")
    args = parser.parse_args()

    if args.command == "extract":
        extract(args.log, args.out)
    elif args.command == "outline":
        outline(args.dump)
    else:
        scrub(args.dump, args.out, args.keep_id, args.keep_text)


if __name__ == "__main__":
    main()
