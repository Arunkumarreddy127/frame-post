#!/usr/bin/env python3
"""Convert a ComfyUI/RunningHub API-format workflow JSON into the pieces of a
`generation_definitions` Mongo document (inputs, execution, output).

Usage:
  python3 scripts/convert_workflow.py "resources/Qwen Image 2.1_ Image_api.json" \
      [--key qwen-image-2-1] [--label "Qwen Image 2.1"] [--operation IMAGE_GENERATION] \
      [--out resources/generation_definition.txt]

The result overwrites the --out file (default: resources/generation_definition.txt, git-ignored).
The conversion is heuristic: review the output and adjust labels, ranges and select options.
"""
import argparse
import json
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent

TEXT_FIELDS = {"prompt", "text", "negative_prompt", "positive_prompt", "negative", "positive"}
SKIP_FIELDS = {
    "seed", "noise_seed", "sampler_name", "scheduler", "denoise", "multiple", "batch_size",
    "weight_dtype", "device", "type", "filename_prefix", "resolution", "upload",
}
SKIP_SUFFIXES = ("_name", "_path")
SKIP_PREFIXES = ("format",)
NUMBER_RANGES = {
    "steps": (1, 100), "cfg": (0, 20), "megapixels": (0.25, 4),
    "length": (1, 241), "frames": (1, 241), "fps": (1, 60), "duration": (1, 30),
    "width": (64, 4096), "height": (64, 4096), "strength": (0, 2), "scale": (0.1, 8),
}
KNOWN_OPTIONS = {
    "aspect_ratio": [
        "1:1 (Square)", "3:2 (Landscape)", "2:3 (Portrait)", "4:3 (Landscape)",
        "3:4 (Portrait)", "16:9 (Widescreen)", "9:16 (Portrait Widescreen)", "21:9 (Ultrawide)",
    ],
}
IMAGE_ACCEPT = ["image/png", "image/jpeg", "image/webp"]
VIDEO_ACCEPT = ["video/mp4", "video/quicktime", "video/webm"]


def camel(field):
    parts = re.split(r"[^A-Za-z0-9]+", field)
    return parts[0].lower() + "".join(p[:1].upper() + p[1:] for p in parts[1:])


def label_of(field):
    return re.sub(r"[_.]+", " ", field).strip().capitalize()


def classify(class_type, field, value):
    """Return the UI input type for a literal node field, or None to skip it."""
    cls = class_type.lower()
    if "load" in cls and "image" in cls and field == "image":
        return "image"
    if "load" in cls and "video" in cls and field in ("video", "file"):
        return "video"
    if field in SKIP_FIELDS or field.startswith(SKIP_PREFIXES) or field.endswith(SKIP_SUFFIXES):
        return None
    if cls.startswith("save") or "preview" in cls:
        return None
    if isinstance(value, bool):
        return None
    if field in TEXT_FIELDS and isinstance(value, str):
        return "textarea"
    if field in KNOWN_OPTIONS:
        return "select"
    if isinstance(value, (int, float)):
        return "number"
    return None


def build_input(name, kind, field, value):
    item = {"name": name, "type": kind, "label": label_of(field), "required": True}
    if kind == "textarea":
        item["required"] = field in ("prompt", "text", "positive_prompt", "positive")
        item["maxLength"] = 7000
    elif kind == "select":
        options = list(KNOWN_OPTIONS[field])
        if value not in options:
            options.insert(0, value)
        item["required"] = False
        item["options"] = options
        item["defaultValue"] = value
    elif kind == "number":
        low, high = NUMBER_RANGES.get(field, (0, max(10, value * 10)))
        item["defaultValue"] = str(value)
        item["min"] = low
        item["max"] = high
    elif kind == "image":
        item["accept"] = IMAGE_ACCEPT
        item["maxBytes"] = 20971520
    elif kind == "video":
        item["accept"] = VIDEO_ACCEPT
        item["maxBytes"] = 104857600
    return item


def detect_output(workflow):
    for node in workflow.values():
        cls = node.get("class_type", "").lower()
        fmt = str(node.get("inputs", {}).get("format", "")).lower()
        if "video" in cls and ("save" in cls or "combine" in cls):
            return {"type": "video", "contentType": "video/mp4", "extensions": ["mp4"]}
        if cls.startswith("saveimage") and fmt in ("jpg", "jpeg", "webp"):
            ext = "jpg" if fmt in ("jpg", "jpeg") else "webp"
            return {"type": "image", "contentType": "image/" + ("jpeg" if ext == "jpg" else ext),
                    "extensions": [ext]}
    return {"type": "image", "contentType": "image/png", "extensions": ["png"]}


def convert(workflow, key, operation, label):
    inputs, mappings, taken = [], [], set()
    for node_id, node in workflow.items():
        for field, value in node.get("inputs", {}).items():
            if isinstance(value, list):  # link to another node, not user-editable
                continue
            kind = classify(node.get("class_type", ""), field, value)
            if kind is None:
                continue
            name = camel(field)
            if name in taken:
                name += re.sub(r"[^A-Za-z0-9]", "", node_id)
            taken.add(name)
            inputs.append(build_input(name, kind, field, value))
            mappings.append({"input": name, "nodeId": node_id, "fieldName": field})

    output = detect_output(workflow)
    if operation is None:
        operation = "VIDEO_GENERATION" if output["type"] == "video" else "IMAGE_GENERATION"
    env = "RUNNINGHUB_WORKFLOW_ID_" + re.sub(r"[^A-Za-z0-9]+", "_", key).upper()
    top = {
        "key": key, "provider": "RUNNINGHUB", "operation": operation,
        "tool": "VIDEO" if output["type"] == "video" else "IMAGE",
        "label": label, "description": f"Generate with {label}.", "group": "RH", "enabled": True,
    }
    execution = {
        "type": "RUNNINGHUB_WORKFLOW", "workflowIdEnv": env,
        "nodeMappings": mappings, "transforms": [],
    }
    return top, inputs, execution, output, env


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("workflow", help="ComfyUI API-format JSON file")
    parser.add_argument("--key")
    parser.add_argument("--label")
    parser.add_argument("--operation", choices=["IMAGE_GENERATION", "VIDEO_GENERATION", "UPSCALE"])
    parser.add_argument("--out", default=str(ROOT / "resources" / "generation_definition.txt"))
    args = parser.parse_args()

    path = Path(args.workflow)
    workflow = json.loads(path.read_text(encoding="utf-8"))
    if not isinstance(workflow, dict) or not all(
            isinstance(v, dict) and "class_type" in v for v in workflow.values()):
        sys.exit("Not an API-format workflow (expected node IDs mapping to objects with class_type).")

    stem = re.sub(r"[_\s]*api(\s*\(\d+\))?$", "", path.stem, flags=re.I)
    key = args.key or re.sub(r"[^a-z0-9]+", "-", stem.lower()).strip("-")
    label = args.label or re.sub(r"[_\s]+", " ", stem).strip(" :")
    top, inputs, execution, output, env = convert(workflow, key, args.operation, label)

    def block(title, data):
        return f"### {title}\n{json.dumps(data, indent=2, ensure_ascii=False)}\n"

    text = (
        f"Source: {path.name}\n"
        f"Set {env} in .env to the RunningHub workflow ID of this exact export, then restart the backend.\n"
        "Review generated labels, number ranges and select options; seeds, model names and\n"
        "sampler settings are skipped on purpose.\n\n"
        + block("Top-level fields", top) + "\n"
        + block("Input JSON", inputs) + "\n"
        + block("Execution JSON", execution) + "\n"
        + block("Output JSON", output)
    )
    Path(args.out).write_text(text, encoding="utf-8")
    print(f"Wrote {args.out} ({len(inputs)} inputs, {len(execution['nodeMappings'])} mappings)")


if __name__ == "__main__":
    main()
