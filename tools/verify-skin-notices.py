"""Check exact included-skin attribution bytes in every APK; reject opposite-skin resources."""
import json
from pathlib import Path
from zipfile import ZipFile

root = Path("modemade-ui/licenses")
notices = {
    "material": ["GoogleSansFlex-OFL.txt", "Apache-2.0.txt", "MaterialKolor-MIT.txt"],
    "nothing": ["Geist-OFL.txt", "Geist-Legacy-OFL.txt", "Lucide-ISC-MIT.txt", "MaterialKolor-MIT.txt", "Apache-2.0.txt"],
}
payloads = {skin: [(name, (root / name).read_bytes()) for name in names]
            for skin, names in notices.items()}
for skin in payloads:
    payloads[skin].append(("Reorderable-Apache-2.0.txt", Path("licenses/Reorderable-Apache-2.0.txt").read_bytes()))
# The instrumentation APK is a separate harness, not the distributed app.
# Verify every application APK and fail if any expected app variant is missing.
expected = {"materialDebug", "nothingDebug", "materialRelease", "nothingRelease"}
seen = set()
for path in Path("app/build/outputs/apk").rglob("output-metadata.json"):
    meta = json.loads(path.read_text(encoding="utf-8"))
    variant = meta["variantName"]
    if variant not in expected:
        continue
    assert variant not in seen, f"Duplicate metadata for {variant}"
    seen.add(variant)
    assert meta["elements"], f"{variant}: no application APK output"
    skin = "material" if variant.startswith("material") else "nothing"
    other = "nothing" if skin == "material" else "material"
    for item in meta["elements"]:
        apk_path = path.parent / item["outputFile"]
        with ZipFile(apk_path) as apk:
            for name, content in dict(payloads[skin] + payloads[other]).items():
                matches = [entry.filename for entry in apk.infolist()
                           if entry.file_size == len(content) and apk.read(entry) == content]
                # Apache-2.0 is a generic license also used by dependencies; do not
                # reject those bytes in Nothing, where the Material font and palette are absent.
                if (name, content) in payloads[skin]:
                    assert matches, f"{variant}: missing exact {name}"
                    print(f"{variant}: verified exact {name} at {matches}")
                elif name != "Apache-2.0.txt":
                    assert not matches, f"{variant}: unexpected opposite-skin notice {name}"

assert seen == expected, f"Missing application APK metadata: {sorted(expected - seen)}"
