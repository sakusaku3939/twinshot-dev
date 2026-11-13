"""Command line interface.

Exit codes: 0 when the target matches the base, 1 when there are findings,
2 on usage or input errors.
"""

from __future__ import annotations

import argparse
import sys
from pathlib import Path

from . import __version__, report
from .compare import compare
from .config import Config
from .model import Capture


def _compare(args: argparse.Namespace) -> int:
    config = Config.load(args.config)
    result = compare(Capture.load(args.base), Capture.load(args.target), config)
    json_path, image_path = report.write(result, args.out)
    print(report.summary(result))
    print(f"report: {json_path}\nimage:  {image_path}")
    return 0 if result.passed else 1


def _capture_android(args: argparse.Namespace) -> int:
    from .capture import android

    result = android.capture(args.out, serial=args.serial)
    count = sum(1 for _ in _walk(result.root))
    print(f"captured {count} nodes at {result.size[0]:.0f}x{result.size[1]:.0f}dp (scale {result.scale:g}) to {args.out}")
    return 0


def _walk(node):
    yield node
    for child in node.children:
        yield from _walk(child)


def build_parser() -> argparse.ArgumentParser:
    parser = argparse.ArgumentParser(prog="twinshot", description="Visual parity checker for iOS ⇔ Android UIs.")
    parser.add_argument("--version", action="version", version=f"twinshot {__version__}")
    sub = parser.add_subparsers(dest="command", required=True)

    cmp = sub.add_parser("compare", help="compare a target capture against a base capture")
    cmp.add_argument("base", type=Path, help="capture directory (or capture.json) used as the reference")
    cmp.add_argument("target", type=Path, help="capture directory (or capture.json) to check")
    cmp.add_argument("--config", type=Path, help="twinshot.toml with tolerances and mode overrides")
    cmp.add_argument("--out", type=Path, default=Path("twinshot-out"), help="report directory (default: twinshot-out)")
    cmp.set_defaults(func=_compare)

    cap = sub.add_parser("capture", help="capture the current screen of a device")
    cap_sub = cap.add_subparsers(dest="platform", required=True)
    android = cap_sub.add_parser("android", help="capture through adb")
    android.add_argument("--out", type=Path, required=True, help="capture directory to write")
    android.add_argument("--serial", help="adb device serial")
    android.set_defaults(func=_capture_android)
    return parser


def main(argv: list[str] | None = None) -> int:
    args = build_parser().parse_args(argv)
    try:
        return args.func(args)
    except (OSError, ValueError) as error:
        print(f"twinshot: error: {error}", file=sys.stderr)
        return 2


if __name__ == "__main__":
    sys.exit(main())
