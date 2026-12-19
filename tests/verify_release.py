"""Read-only smoke check for a generic public release. No credentials required."""
from pathlib import Path
import hashlib
import json
import re
import urllib.request

ROOT = Path(__file__).resolve().parents[1]
REPO = "Lawnzo/orbita-android"


def fetch(url):
    with urllib.request.urlopen(url, timeout=30) as response:
        return response.read()


def main():
    defaults = (ROOT / "android/src/br/com/lucas/pcremote/ConnectionDefaults.java").read_text(encoding="utf-8")
    assert 'PC="",RELAY=""' in defaults, "Public build contains default connection targets"
    own_source = ROOT / "android/src/br/com/lucas/pcremote"
    for file in own_source.glob("*.java"):
        assert not re.search(r"\b100\.\d+\.\d+\.\d+\b", file.read_text(encoding="utf-8")), file.name
    release = json.loads(fetch(f"https://api.github.com/repos/{REPO}/releases/latest"))
    assert not release["draft"] and not release["prerelease"]
    assets = {asset["name"]: asset["browser_download_url"] for asset in release["assets"]}
    assert set(assets) == {"Orbita.apk", "update.json"}
    assert all(url.startswith(f"https://github.com/{REPO}/releases/download/") for url in assets.values())
    metadata = json.loads(fetch(assets["update.json"]))
    assert metadata["versionCode"] > 0 and re.fullmatch("[0-9a-f]{64}", metadata["sha256"])
    apk = fetch(assets["Orbita.apk"])
    assert hashlib.sha256(apk).hexdigest() == metadata["sha256"]
    print("Generic source, public release assets, metadata and APK integrity: OK")


if __name__ == "__main__":
    main()
