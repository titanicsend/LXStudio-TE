#!/usr/bin/env python3
"""Copy saved TE car mappings into LXF defaults without reformatting the files."""

import argparse
import ast
import json
from pathlib import Path
import re
import sys


APP_DIR = Path(__file__).resolve().parents[2]
FIXTURE_TYPE = re.compile(r"TE/(?:edge|edgeChain|panel)/[A-Za-z0-9_-]+")
MAPPING_KEY = re.compile(
    r"(?:strand\d+)?(?:host|output)|edge\d+(?:Points|Reverse)|points|ledOffset|reverse|hasOutput|artnetSequence"
)
# LXF is lenient JSON. Token spans let us edit scalar defaults while retaining
# comments, unquoted keys, whitespace, and the rest of the fixture definition.
TOKEN = re.compile(
    r'''\s+|//[^\n]*|/\*[\s\S]*?\*/|"(?:\\.|[^"\\])*"|'(?:\\.|[^'\\])*'|[{}\[\]:,]|[^\s{}\[\]:,"']+'''
)


def scalar(text):
    if text.startswith("'"):
        return ast.literal_eval(text)
    return json.loads(text)


class FixtureText:
    def __init__(self, text):
        self.text = text
        self.tokens = [
            match for match in TOKEN.finditer(text)
            if not match[0].isspace() and not match[0].startswith(("//", "/*"))
        ]

    def value_end(self, index):
        token = self.tokens[index][0]
        if token not in ("{", "["):
            return index + 1
        closing = "}" if token == "{" else "]"
        index += 1
        while self.tokens[index][0] != closing:
            index = self.value_end(index)
        return index + 1

    def properties(self, index):
        if self.tokens[index][0] != "{":
            raise ValueError("Expected an object")
        result = {}
        index += 1
        while self.tokens[index][0] != "}":
            token = self.tokens[index][0]
            key = scalar(token) if token.startswith(('"', "'")) else token
            if key in result:
                raise ValueError(f"Duplicate property: {key}")
            if self.tokens[index + 1][0] != ":":
                raise ValueError(f"Expected ':' after {key}")
            start = index + 2
            end = self.value_end(start)
            result[key] = (start, end)
            index = end
            if self.tokens[index][0] == ",":
                index += 1
            elif self.tokens[index][0] != "}":
                raise ValueError(f"Expected ',' after {key}")
        return result

    def read_scalar(self, span):
        start, end = span
        if end != start + 1:
            raise ValueError("Expected a scalar default")
        return scalar(self.tokens[start][0])

    def update(self, mappings):
        parameters = self.properties(self.properties(0)["parameters"][0])
        edits = []
        changes = []
        for key, value in sorted(mappings.items()):
            definition = self.properties(parameters[key][0])
            span = definition["default"]
            old = self.read_scalar(span)
            kind = self.read_scalar(definition["type"])
            valid = (
                (kind == "string" and type(value) is str)
                or (kind == "int" and type(value) is int)
                or (kind == "boolean" and type(value) is bool)
            )
            if not valid:
                raise ValueError(f"{key}: model value {value!r} is not {kind}")
            for bound, compare in (("min", lambda a, b: a < b), ("max", lambda a, b: a > b)):
                if kind == "int" and bound in definition:
                    limit = self.read_scalar(definition[bound])
                    if compare(value, limit):
                        raise ValueError(f"{key}: {value} violates {bound}={limit}")
            if type(old) is type(value) and old == value:
                continue
            token = self.tokens[span[0]]
            edits.append((token.start(), token.end(), json.dumps(value)))
            changes.append(f"{key}: {json.dumps(old)} -> {json.dumps(value)}")
        text = self.text
        for start, end, replacement in sorted(edits, reverse=True):
            text = text[:start] + replacement + text[end:]
        return text, changes


def plan_sync(model_path, fixtures_dir):
    model = json.loads(model_path.read_text(encoding="utf-8"))
    mappings_by_type = {}
    for fixture in model["fixtures"]:
        fixture_type = fixture.get("jsonFixtureType", "")
        if not FIXTURE_TYPE.fullmatch(fixture_type):
            continue
        mappings = {
            key: value for key, value in fixture["jsonParameters"].items()
            if MAPPING_KEY.fullmatch(key)
        }
        if not mappings:
            raise ValueError(f"{fixture_type}: no saved mapping parameters")
        if fixture_type in mappings_by_type and mappings_by_type[fixture_type] != mappings:
            raise ValueError(f"Conflicting mappings for multiple instances of {fixture_type}")
        mappings_by_type[fixture_type] = mappings
    if not mappings_by_type:
        raise ValueError("No TE edge, edge-chain, or panel fixtures found; use a full TE car model")

    plan = []
    for fixture_type, mappings in sorted(mappings_by_type.items()):
        path = fixtures_dir / (fixture_type + ".lxf")
        try:
            # Path.read_text normalizes line endings; preserve the original bytes.
            original = path.read_bytes().decode("utf-8")
            updated, changes = FixtureText(original).update(mappings)
        except (OSError, ValueError, KeyError, IndexError, SyntaxError) as error:
            raise ValueError(f"{path}: {error}") from error
        if changes:
            plan.append((path, updated, changes))
    return plan, len(mappings_by_type)


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--model", type=Path, default=APP_DIR / "Models/TE_car.lxm")
    parser.add_argument("--fixtures-dir", type=Path, default=APP_DIR / "Fixtures")
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument("--dry-run", action="store_true", help="Preview changes without writing")
    mode.add_argument("--check", action="store_true", help="Do not write; exit 1 if defaults differ")
    args = parser.parse_args(argv)
    try:
        plan, fixture_count = plan_sync(args.model, args.fixtures_dir)
        for path, updated, changes in plan:
            print(path)
            for change in changes:
                print(f"  {change}")
        if not (args.dry_run or args.check):
            # Every fixture is validated before any writes take place.
            for path, updated, _ in plan:
                path.write_bytes(updated.encode("utf-8"))
        action = "Would update" if args.dry_run or args.check else "Updated"
        total = sum(len(changes) for _, _, changes in plan)
        print(f"{action} {total} defaults in {len(plan)} files; checked {fixture_count} fixtures.")
        return 1 if args.check and plan else 0
    except (OSError, ValueError, KeyError, TypeError) as error:
        print(f"Error: {error}", file=sys.stderr)
        return 2


if __name__ == "__main__":
    sys.exit(main())
