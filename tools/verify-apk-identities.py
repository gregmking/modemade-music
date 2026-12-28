"""Validate AGP's output metadata and the presence of all four assembled APKs."""
import json
from pathlib import Path


base = "com.gregmking.modemade.music"
expected = {
    "materialDebug": f"{base}.material.debug",
    "nothingDebug": f"{base}.nothing.debug",
    "materialRelease": base,
    "nothingRelease": base,
}
apk_root = Path("app/build/outputs/apk")
seen = {}
for path in apk_root.rglob("output-metadata.json"):
    data = json.loads(path.read_text(encoding="utf-8"))
    variant = data["variantName"]
    if variant not in expected:
        continue
    if variant in seen:
        raise SystemExit(f"Multiple metadata files found for {variant}")
    actual = data["applicationId"]
    if actual != expected[variant]:
        raise SystemExit(f"{variant}: expected {expected[variant]}, got {actual}")
    elements = data["elements"]
    if not elements or any(
        not (path.parent / item["outputFile"]).is_file() for item in elements
    ):
        raise SystemExit(f"{variant}: missing APK output")
    seen[variant] = {item["versionCode"] for item in elements}
    print(f"{variant}: {actual}")

missing = expected.keys() - seen.keys()
if missing:
    raise SystemExit(f"Missing APK metadata for: {', '.join(sorted(missing))}")
if seen["materialRelease"] != seen["nothingRelease"]:
    raise SystemExit("Release version codes differ between skins")
