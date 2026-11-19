"""Command line interface.

``twinshot compare`` exits 0 when every finding is approved, 1 when open
findings remain or screens are missing, and 2 on input errors.
"""

from __future__ import annotations

import argparse
import sys
from pathlib import Path

from . import __version__, approvals, report
from .compare import Result, compare
from .config import Tolerance
from .model import load_screens


def _run(args: argparse.Namespace) -> tuple[list[Result], list[str], list[str], Tolerance]:
    tol = Tolerance.load(args.config)
    base, target = load_screens(args.base), load_screens(args.target)
    names = [n for n in base if not args.screen or n in args.screen]
    results = [compare(base[n], target[n], tol) for n in names if n in target]
    missing = [n for n in names if n not in target]
    extra = [n for n in target if n not in base and not args.screen]
    return results, missing, extra, tol


def _compare(args: argparse.Namespace) -> int:
    results, missing, extra, tol = _run(args)
    stale = approvals.apply(args.approvals, results, tol) if args.approvals else []
    json_path = report.write(results, missing, extra, stale, args.out)
    print(report.summary(results, missing, extra, stale))
    print(f"report: {json_path}")
    if args.html:
        print(f"html: {report.write_html(results, missing, extra, stale, args.out)}")
    return 0 if all(r.passed for r in results) and not missing and not extra else 1


def _approve(args: argparse.Namespace) -> int:
    results, _, _, tol = _run(args)
    approvals.apply(args.approvals, results, tol)
    checks = set(args.check or [])
    added = approvals.approve(
        args.approvals, results, args.reason, lambda screen, f: not checks or f.check in checks
    )
    for screen, finding in added:
        print(f"approved {screen} [{finding.check}] {finding.message}")
    print(f"{len(added)} finding(s) approved in {args.approvals / approvals.FILE}")
    return 0


def build_parser() -> argparse.ArgumentParser:
    parser = argparse.ArgumentParser(prog="twinshot", description="Visual parity checker for iOS ⇔ Android UIs.")
    parser.add_argument("--version", action="version", version=f"twinshot {__version__}")
    sub = parser.add_subparsers(dest="command", required=True)

    def common(p: argparse.ArgumentParser) -> None:
        p.add_argument("base", type=Path, help="reference capture directory, or a directory of them (one per screen)")
        p.add_argument("target", type=Path, help="capture directory to check, laid out like base")
        p.add_argument("--screen", action="append", help="only this screen (repeatable)")
        p.add_argument("--config", type=Path, help="twinshot.toml with tolerances")

    cmp = sub.add_parser("compare", help="compare target screens against base screens")
    common(cmp)
    cmp.add_argument("--approvals", type=Path, help="approvals directory to honor")
    cmp.add_argument("--out", type=Path, default=Path("twinshot-out"), help="report directory (default: twinshot-out)")
    cmp.add_argument("--html", action="store_true", help="also write report.html (findings next to each screen's PNG)")
    cmp.set_defaults(func=_compare)

    app = sub.add_parser("approve", help="record the current open findings as approved differences")
    common(app)
    app.add_argument("--approvals", type=Path, required=True, help="approvals directory to write")
    app.add_argument("--reason", required=True, help="why these differences are intended")
    app.add_argument("--check", action="append", help="only findings of this check (repeatable)")
    app.set_defaults(func=_approve)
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
