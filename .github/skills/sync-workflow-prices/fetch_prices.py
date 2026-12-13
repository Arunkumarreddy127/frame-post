#!/usr/bin/env python3
"""Read priced RunningHub generations for one workflowKey from MongoDB `content_generations`.

Usage:
  python3 fetch_prices.py --workflow-key qwen-image-2-1 [--since ISO8601] [--group-by aspectRatio,longestSide]

Connection settings come from MONGODB_URI / MONGODB_DATABASE (environment or the repo-root .env).
Prints JSON to stdout. Requires: python3 -m pip install pymongo
"""
import argparse
import json
import os
import statistics
import sys
from collections import defaultdict
from datetime import datetime, timezone
from pathlib import Path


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


def parse_instant(value):
    return datetime.fromisoformat(value.replace("Z", "+00:00")).astimezone(timezone.utc)


def iso(value):
    if value.tzinfo is None:
        value = value.replace(tzinfo=timezone.utc)
    return value.astimezone(timezone.utc).isoformat(timespec="milliseconds").replace("+00:00", "Z")


def to_float(value):
    try:
        return float(value)
    except (TypeError, ValueError):
        return None


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--workflow-key", required=True)
    parser.add_argument("--since", help="Only generations created strictly after this ISO-8601 instant")
    parser.add_argument("--group-by", help="Comma-separated input names; adds an aggregated `groups` list")
    args = parser.parse_args()

    load_env()
    try:
        from pymongo import MongoClient
    except ImportError:
        sys.exit("pymongo missing: run `python3 -m pip install pymongo`")

    uri = os.environ.get("MONGODB_URI", "mongodb://localhost:27017/framepost-phase-1")
    client = MongoClient(uri, serverSelectionTimeoutMS=5000)
    db = client[os.environ.get("MONGODB_DATABASE") or client.get_default_database().name]

    query = {"workflowKey": args.workflow_key, "status": "COMPLETED"}
    if args.since:
        query["createdAt"] = {"$gt": parse_instant(args.since)}
    docs = list(db["content_generations"].find(query).sort("createdAt", 1))

    rows, unpriced = [], 0
    for doc in docs:
        meta = doc.get("providerMetadata") or {}
        usage = meta.get("usage") or {}
        price = to_float(usage.get("consumeMoney"))
        if price is None:
            unpriced += 1
            continue
        rows.append({
            "id": str(doc["_id"]),
            "createdAt": iso(doc["createdAt"]),
            "instanceType": meta.get("instanceType"),
            "inputs": doc.get("inputs") or {},
            "consumeMoney": price,
            "consumeCoins": usage.get("consumeCoins"),
            "taskCostTime": usage.get("taskCostTime"),
        })

    result = {
        "workflowKey": args.workflow_key,
        "since": args.since,
        "completedScanned": len(docs),
        "unpricedSkipped": unpriced,
        "pricedCount": len(rows),
        "latestCreatedAt": rows[-1]["createdAt"] if rows else None,
        "generations": rows,
    }

    if args.group_by:
        dims = [d.strip() for d in args.group_by.split(",") if d.strip()]
        buckets = defaultdict(list)
        for row in rows:
            key = tuple([row["inputs"].get(d) for d in dims] + [row["instanceType"]])
            buckets[key].append(row)
        result["groups"] = [
            {
                "dimensions": dict(zip(dims, key[:-1])),
                "instanceType": key[-1],
                "count": len(items),
                "average": round(statistics.mean(i["consumeMoney"] for i in items), 6),
                "min": min(i["consumeMoney"] for i in items),
                "max": max(i["consumeMoney"] for i in items),
                "prices": sorted(i["consumeMoney"] for i in items),
                "latestCreatedAt": max(i["createdAt"] for i in items),
                "generationIds": [i["id"] for i in items],
            }
            for key, items in sorted(buckets.items(), key=lambda kv: [str(x) for x in kv[0]])
        ]

    print(json.dumps(result, indent=2, default=str))


if __name__ == "__main__":
    main()
