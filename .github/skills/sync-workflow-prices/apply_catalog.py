#!/usr/bin/env python3
"""Upsert prices into MongoDB `cost_catalog_entries`, mirroring CostCatalogService.save.

Usage:
  python3 apply_catalog.py entries.json            # dry run (default): prints the planned changes
  python3 apply_catalog.py entries.json --apply    # writes
  python3 apply_catalog.py - < entries.json        # read stdin

entries.json:
  {"catalogKey": "qwen-image-2-1",
   "entries": [{"dimensions": {"instanceType": "default", "longestSide": "2560", "aspectRatio": "9:16"},
                "amountUsd": "0.016", "priceAccuracy": "ESTIMATE"}]}

`dimensions` MUST be in the catalogue's definition order (CostCatalogRegistry.java); the order builds
`dimensionsKey` ("name=value" joined by "|"). Existing ACCURATE entries are never overwritten unless
--overwrite-accurate is passed. Connection settings: MONGODB_URI / MONGODB_DATABASE (env or repo .env).
Requires pymongo.
"""
import argparse
import json
import os
import sys
from datetime import datetime, timezone
from decimal import Decimal, InvalidOperation
from pathlib import Path

UPDATED_BY = "sync-workflow-prices-skill"
MAX_SCALE = 6


def load_env():
    for directory in [Path.cwd(), *Path(__file__).resolve().parents]:
        env_file = directory / ".env"
        if env_file.is_file():
            for line in env_file.read_text().splitlines():
                line = line.strip()
                if line and not line.startswith("#") and "=" in line:
                    key, value = line.split("=", 1)
                    os.environ.setdefault(key.strip(), value.strip().strip('"').strip("'"))
            return


def parse_amount(raw):
    try:
        amount = Decimal(str(raw).strip())
    except (InvalidOperation, AttributeError):
        sys.exit(f"Invalid amount: {raw!r}")
    if amount < 0:
        sys.exit(f"Amount cannot be negative: {raw}")
    if -amount.as_tuple().exponent > MAX_SCALE:
        sys.exit(f"Amount can have at most {MAX_SCALE} decimal places: {raw}")
    return amount


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("file", help="JSON file, or - for stdin")
    parser.add_argument("--apply", action="store_true", help="Write changes (default is a dry run)")
    parser.add_argument("--overwrite-accurate", action="store_true")
    args = parser.parse_args()

    payload = json.load(sys.stdin if args.file == "-" else open(args.file))
    catalog_key = payload["catalogKey"]
    entries = payload["entries"]

    load_env()
    try:
        from bson.decimal128 import Decimal128
        from pymongo import MongoClient
    except ImportError:
        sys.exit("pymongo missing: install it (e.g. in a venv: python3 -m venv /tmp/pm-venv && /tmp/pm-venv/bin/pip install pymongo)")

    client = MongoClient(os.environ.get("MONGODB_URI", "mongodb://localhost:27017/framepost-phase-1"),
                         serverSelectionTimeoutMS=5000)
    db = client[os.environ.get("MONGODB_DATABASE") or client.get_default_database().name]
    coll = db["cost_catalog_entries"]

    existing = {d["dimensionsKey"]: d for d in coll.find({"catalogKey": catalog_key})}
    known_names = {tuple(d["dimensions"].keys()) for d in existing.values()}
    known_sets = {frozenset(n) for n in known_names}

    plan, seen = [], set()
    for entry in entries:
        dims = {k: str(v).strip() for k, v in entry["dimensions"].items()}
        if known_sets and frozenset(dims) not in known_sets:
            sys.exit(f"Dimension names {list(dims)} differ from existing entries of {catalog_key}")
        key = "|".join(f"{k}={v}" for k, v in dims.items())
        if key in seen:
            sys.exit(f"Duplicate combination: {key}")
        seen.add(key)
        amount = parse_amount(entry["amountUsd"])
        accuracy = entry.get("priceAccuracy") or "ESTIMATE"
        if accuracy not in ("ACCURATE", "ESTIMATE"):
            sys.exit(f"Invalid priceAccuracy: {accuracy}")
        current = existing.get(key)
        if current is None:
            action = "insert"
        elif current.get("priceAccuracy") == "ACCURATE" and not args.overwrite_accurate:
            action = "skip-accurate"
        elif current["amountUsd"].to_decimal() == amount and current.get("priceAccuracy") == accuracy:
            action = "unchanged"
        else:
            action = "update"
        plan.append({"action": action, "dimensionsKey": key, "dimensions": dims, "amount": amount,
                     "accuracy": accuracy, "current": current})

    now = datetime.now(timezone.utc)
    for item in plan:
        old = item["current"]["amountUsd"].to_decimal() if item["current"] else None
        print(f"{item['action']:<14} {item['dimensionsKey']}  {old if old is not None else '-'} -> {item['amount']} ({item['accuracy']})")
        if not args.apply or item["action"] not in ("insert", "update"):
            continue
        doc = {
            "catalogKey": catalog_key, "dimensionsKey": item["dimensionsKey"], "dimensions": item["dimensions"],
            "amountUsd": Decimal128(item["amount"]), "updatedBy": UPDATED_BY, "updatedAt": now,
            "priceAccuracy": item["accuracy"],
            "_class": "com.example.framepost.cost.CostCatalogEntry",
        }
        if item["current"]:
            coll.replace_one({"_id": item["current"]["_id"]}, doc)
        else:
            coll.insert_one(doc)

    counts = {}
    for item in plan:
        counts[item["action"]] = counts.get(item["action"], 0) + 1
    print(("APPLIED " if args.apply else "DRY RUN ") + json.dumps(counts))


if __name__ == "__main__":
    main()
