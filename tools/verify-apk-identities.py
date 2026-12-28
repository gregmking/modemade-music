"""Validate output metadata and actual manifest identities of all four APKs."""
import json
import os
import re
import shutil
import subprocess
from pathlib import Path


base = "com.gregmking.modemade.music"
expected = {
    "materialDebug": f"{base}.material.debug",
    "nothingDebug": f"{base}.nothing.debug",
    "materialRelease": base,
    "nothingRelease": base,
}
apk_root = Path("app/build/outputs/apk")
sdk = Path(os.environ.get("ANDROID_HOME", os.environ.get("ANDROID_SDK_ROOT", "")))
tools = sorted(sdk.glob("build-tools/*/aapt"), reverse=True)
aapt = shutil.which("aapt") or (str(tools[0]) if tools else None)
if not aapt:
    raise SystemExit("Android build-tools aapt is required to inspect packaged manifests")

def verify_manifest(apk, expected_id, version_code):
    info = subprocess.check_output([aapt, "dump", "badging", str(apk)], text=True)
    package = re.search(r"^package: name='([^']+)' versionCode='([^']+)' versionName='([^']+)'", info, re.M)
    if package is None or package.group(1) != expected_id or int(package.group(2)) != int(version_code):
        raise SystemExit(f"{apk}: packaged application ID/version did not match output metadata")
    if "sdkVersion:'33'" not in info or "targetSdkVersion:'37'" not in info:
        raise SystemExit(f"{apk}: unexpected packaged SDK bounds")
    permissions = set(re.findall(r"^uses-permission(?:-sdk-\d+)?: name='([^']+)'", info, re.M))
    required = {"android.permission.READ_MEDIA_AUDIO", "android.permission.FOREGROUND_SERVICE",
                "android.permission.FOREGROUND_SERVICE_MEDIA_PLAYBACK", "android.permission.WAKE_LOCK"}
    if not required <= permissions:
        raise SystemExit(f"{apk}: missing playback/library permissions {sorted(required - permissions)}")
    # Optional lyrics lookup uses both network permissions; consent is off by default
    # and lives in per-device settings outside platform backup.
    network = {"android.permission.INTERNET", "android.permission.ACCESS_NETWORK_STATE"}
    if not network <= permissions:
        raise SystemExit(f"{apk}: missing opt-in lyrics permissions {sorted(network - permissions)}")
    material = "material" in apk.name
    if ("android.permission.VIBRATE" in permissions) != material:
        raise SystemExit(f"{apk}: VIBRATE must be present only in the Material flavor")
    prohibited = {"android.permission.READ_EXTERNAL_STORAGE", "android.permission.MANAGE_EXTERNAL_STORAGE"}
    if prohibited & permissions:
        raise SystemExit(f"{apk}: unexpected broad storage permissions {sorted(prohibited & permissions)}")
    print(f"{apk.name}: actual manifest ID={package.group(1)}, version={package.group(2)}, permissions={sorted(permissions)}")
    return package.group(3)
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
    names = {verify_manifest(path.parent / item["outputFile"], actual, item["versionCode"]) for item in elements}
    seen[variant] = ({item["versionCode"] for item in elements}, names)
    print(f"{variant}: {actual}")

missing = expected.keys() - seen.keys()
if missing:
    raise SystemExit(f"Missing APK metadata for: {', '.join(sorted(missing))}")
if seen["materialRelease"] != seen["nothingRelease"]:
    raise SystemExit("Release version codes or names differ between skins")
