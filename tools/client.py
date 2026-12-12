"""Starts a separate off-screen Minecraft client for visual tests.

Uses the libraries and assets a Prism Launcher install already has, an offline name and its own
game folder. It never reads launcher accounts. Usage: client.py <prism dir> <java> [host:port]
"""
import json, os, pathlib, subprocess, sys

prism, java = pathlib.Path(sys.argv[1]), sys.argv[2]
server = sys.argv[3] if len(sys.argv) > 3 else None
here = pathlib.Path(__file__).resolve().parent.parent
game = here / "run/client"
game.mkdir(parents=True, exist_ok=True)
version = "26.3"


def allowed(rules):
    ok = not rules
    for r in rules or []:
        name = r.get("os", {}).get("name")
        if name in (None, "linux", "linux-x86_64"):
            ok = r["action"] == "allow"
    return ok


def meta(uid, v):
    return json.loads((prism / "meta" / uid / f"{v}.json").read_text())


mc = meta("net.minecraft", version)
parts = [mc] + [meta(r["uid"], r.get("suggests") or r.get("equals")) for r in mc["requires"]]
cp = []
for part in parts:
    for lib in part.get("libraries", []) + ([part["mainJar"]] if "mainJar" in part else []):
        if not allowed(lib.get("rules")):
            continue
        g, a, v, *c = lib["name"].split(":")
        path = prism / "libraries" / g.replace(".", "/") / a / v / f"{a}-{v}{'-' + c[0] if c else ''}.jar"
        if path.exists():
            cp.append(str(path))
        else:
            print("missing", path)
args = [java, "-Xmx2G", "-cp", ":".join(cp), mc["mainClass"], "--username", "Tester", "--version", version,
        "--accessToken", "0", "--uuid", "00000000-0000-0000-0000-000000000001", "--gameDir", str(game),
        "--assetsDir", str(prism / "assets"), "--assetIndex", mc["assetIndex"]["id"], "--width", "1280", "--height", "720"]
if server:
    args += ["--quickPlayMultiplayer", server]
os.chdir(game)
env = {k: v for k, v in os.environ.items() if k != "WAYLAND_DISPLAY"}
subprocess.run(args, env=env)
