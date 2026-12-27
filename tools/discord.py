"""Posts to Discord (components v2). The webhook address is in discord-webhook.txt, which is not in the repository.

python tools/discord.py intro
python tools/discord.py release 1.8.0 [--restart]    after the GitHub release; --restart = cannot be installed in the running game
Add --dry to only print the message, or --edit=<message ID> to change one that is already posted.
"""
import json
import re
import subprocess
import sys
import urllib.error
import urllib.request
import uuid
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
REPO = "Oelweb/HugoSMP-Utility"
URL = f"https://github.com/{REPO}"
LOGO = f"https://raw.githubusercontent.com/{REPO}/main/branding/logo.png"
MINECRAFT = ["26.4.1", "26.4", "26.3", "26.2", "26.1.2", "1.21.11"]
RED, PURPLE = 0xE8141C, 0x9B30E8


def text(s):
    return {"type": 10, "content": s}


def line():
    return {"type": 14, "divider": True, "spacing": 1}


def header(s):
    return {"type": 9, "components": [text(s)], "accessory": {"type": 11, "media": {"url": LOGO}, "description": "HugoUtility logo"}}


def links(*pairs):
    return {"type": 1, "components": [{"type": 2, "style": 5, "label": label, "url": url} for label, url in pairs]}


def box(color, *components):
    return {"type": 17, "accent_color": color, "components": list(components)}


UPDATER = """### In-game updater
The mod finds new versions **by itself** when you start the game. You never have to download it again.
> **Safe way:** it is installed as soon as you close the game
> **Early access:** `Right Shift` → **General** → **Update** → **Right now in the game**, no restart needed"""


def intro():
    return [box(PURPLE,
        header("# HugoUtility\nThe utility mod for **HugoSMP**: auction house prices, alerts, friends, HUD and more in one menu.\n-# Client-side Fabric mod · English and German · Unofficial, not made by HugoSMP"),
        line(),
        text("""### Trading
Market window with auction house, orders and flips · price alerts · shopping list · price tooltips · good listings glow
### Friends
Requests, messages, status and who is online. Our logo marks everyone who uses the mod
### HUD & comfort
FPS, coordinates, armor, potions, totems · copy block names · shulker preview · zoom · command wheel
### Chat
Spam filter, alerts for your name, protection against wrong payments, notes about players"""),
        line(),
        text(UPDATER),
        line(),
        text("### 📦 Install\n1. Install **Fabric** and put the **Fabric API** into your `mods` folder\n2. Add the HugoUtility file for your Minecraft version\n3. Press `Right Shift` in the game\n\n**Minecraft versions:** " + " · ".join(f"`{v}`" for v in MINECRAFT)),
        line(),
        text("""### Versions so far
```diff
+ 1.8.0  Friend messages, waving, status, friends HUD
+ 1.7.0  New friends page with heads, updates in the running game
+ 1.6.0  Friends with requests, badge for players with the mod
+ 1.5.0  English and German
+ 1.4.0  Automatic updates
+ 1.3.0  Shopping list, own profiles, player notes, sell helper
+ 1.2.0  Price filter and price alerts
+ 1.1.0  New design
```"""),
        text("-# The mod only knows prices you have seen yourself in /ah or /order. The friend list uses our own server; turn off the Friends module and there is no connection."),
        links(("Download", URL + "/releases/latest"), ("Fabric API", "https://modrinth.com/mod/fabric-api"), ("Source code", URL)),
    )], []


def changelog(notes):
    """Bullet points of the GitHub release as a green diff block."""
    out = []
    for row in notes.splitlines():
        row = re.sub(r"\[([^\]]+)\]\([^)]+\)", r"\1", row.strip()).replace("**", "").replace("`", "")
        if row.startswith("## "):
            out.append(f"# {row[3:]}")
        elif row.startswith("- "):
            out.append(f"+ {row[2:]}")
    block = "\n".join(out)
    if not block or len(block) > 2500:
        raise SystemExit(f"Changelog has {len(block)} characters, needs 1 to 2500")
    return f"```diff\n{block}\n```"


def release(version, restart):
    notes = subprocess.run(["gh", "release", "view", "v" + version, "-R", REPO, "--json", "body", "--jq", ".body"],
                           capture_output=True, check=True, encoding="utf-8").stdout
    files = [ROOT / "build/libs" / f"hugoutility-{version}+{mc}.jar" for mc in MINECRAFT]
    missing = [f.name for f in files if not f.is_file()]
    if missing:
        raise SystemExit(f"Missing: {missing}")
    how = ("This update needs a restart: close the game and it is installed." if restart
           else "This update can also be installed **right in the running game** if you have 1.7.0 or newer.")
    return [box(RED,
        header(f"# HugoUtility {version}\n**New update!** Here is what changed.\n-# For Minecraft " + " · ".join(MINECRAFT)),
        line(),
        text("### Changelog\n" + changelog(notes)),
        line(),
        text(UPDATER + "\n" + how),
        line(),
        text("### 📥 Files\nTake the one that ends with your Minecraft version. Requires the Fabric API."),
        *({"type": 13, "file": {"url": f"attachment://{f.name}"}} for f in files),
        links(("Release on GitHub", f"{URL}/releases/tag/v{version}"), ("Fabric API", "https://modrinth.com/mod/fabric-api")),
    )], files


def post(components, files):
    payload = {"username": "HugoUtility", "avatar_url": LOGO, "flags": 1 << 15, "allowed_mentions": {"parse": []}, "components": components,
               "attachments": [{"id": i, "filename": f.name} for i, f in enumerate(files)]}
    if "--dry" in sys.argv:
        print(json.dumps(payload, indent=1, ensure_ascii=False))
        return
    mark = uuid.uuid4().hex
    parts = [('name="payload_json"\r\nContent-Type: application/json', json.dumps(payload).encode())]
    parts += [(f'name="files[{i}]"; filename="{f.name}"\r\nContent-Type: application/java-archive', f.read_bytes()) for i, f in enumerate(files)]
    body = b"".join(f"--{mark}\r\nContent-Disposition: form-data; {head}\r\n\r\n".encode() + data + b"\r\n" for head, data in parts) + f"--{mark}--\r\n".encode()
    webhook = (ROOT / "discord-webhook.txt").read_text(encoding="utf-8").strip()
    edit = next((a[7:] for a in sys.argv if a.startswith("--edit=")), None)
    request = urllib.request.Request(webhook + (f"/messages/{edit}" if edit else "") + "?wait=true&with_components=true", body,
                                     {"Content-Type": f"multipart/form-data; boundary={mark}", "User-Agent": "HugoUtility-Release"}, method="PATCH" if edit else "POST")
    try:
        with urllib.request.urlopen(request, timeout=60) as r:
            message = json.load(r)
    except urllib.error.HTTPError as e:
        raise SystemExit(f"Discord refused it ({e.code}): {e.read().decode()}")
    print("posted", message["id"])


if __name__ == "__main__":
    sys.stdout.reconfigure(encoding="utf-8")
    match [a for a in sys.argv[1:] if not a.startswith("--")]:
        case ["intro"]:
            post(*intro())
        case ["release", version]:
            post(*release(version, "--restart" in sys.argv))
        case _:
            raise SystemExit(__doc__)
