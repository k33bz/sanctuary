#!/usr/bin/env python3
"""Boot a real Fabric server with the freshly built Sanctuary jar and run scripted checks.

This is the CI answer to "does the jar actually load and work", which the JUnit suite (pure
logic, no game) cannot give. It needs no bots and no client: every check goes in through the
server console and reads vanilla's own answer (`execute if block ...` prints "Test passed" or
"Test failed"). Standard library only, so it runs on a stock GitHub runner.

What it covers:
  boot     the server reaches "Done", Sanctuary logs its init line, and no mixin fails to apply
           (mixins apply lazily, so each scenario below also forces its target classes to load)
  worldgen chunks in the gathering world (sanctuary:rssworld) generate from the namespaced copies
  bottle   a charged Bottle o' Enchanting pays out its stored XP when it breaks; a plain one does not
  repair   System 12: a blast inside a sanctuary drops nothing and is rebuilt; a chest breaks
           as vanilla (contents drop, not rebuilt); a torch waits for its wall; an anchor set to
           OFF journals but never rebuilds; outside every sanctuary nothing changes from vanilla
  crash    0.8.11.2: a door-breaker Drowned loaded in water must not take the server down
  grave    a headstone raised by the mod shows its stone slab (not air)
  report   /sanctuary heal report runs

Usage: python3 scripts/server_test.py [--jar build/libs/x.jar] [--workdir build/server-test]
Downloads the Fabric server launcher (meta.fabricmc.net), fabric-api and, when a build exists
for this Minecraft version, Flan (Modrinth). Writes a Markdown summary to $GITHUB_STEP_SUMMARY
when set. Exit code 0 = every check passed.
"""
import argparse
import glob
import json
import os
import queue
import re
import shutil
import subprocess
import sys
import threading
import time
import urllib.parse
import urllib.request
import zipfile

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
UA = {"User-Agent": "k33bz/sanctuary server-test (github actions)"}

# Log lines that mean a mixin (or the mod) failed. defaultRequire=1 makes a missed injection
# throw when its target class loads, so these show up the moment a scenario touches it.
FATAL = re.compile(
    r"Mixin apply failed|InvalidInjectionException|InvalidMixinException|MixinApplyError"
    r"|Critical injection failure|Exception ticking world|Encountered an unexpected exception"
    r"|Unsupported mob type for DoorInteractGoal|Could not execute entrypoint"
    # worldgen: a dangling or mistyped sanctuary: copy only throws once a gathering-world chunk
    # generates (0.8.11.1 was a boot crash; a missing noise is a per-chunk "Missing element")
    r"|Missing element|Unbound values in registry|Failed to load registries|Error generating chunk")


# ---------------------------------------------------------------- downloads

def http_json(url):
    with urllib.request.urlopen(urllib.request.Request(url, headers=UA), timeout=60) as r:
        return json.load(r)


def download(url, dest):
    with urllib.request.urlopen(urllib.request.Request(url, headers=UA), timeout=300) as r, \
            open(dest, "wb") as f:
        shutil.copyfileobj(r, f)


def props():
    out = {}
    with open(os.path.join(ROOT, "gradle.properties")) as f:
        for line in f:
            line = line.strip()
            if line and not line.startswith("#") and "=" in line:
                k, v = line.split("=", 1)
                out[k.strip()] = v.strip()
    return out


def modrinth_file(project, mc, want_version=None):
    """Primary file of a Modrinth project's Fabric build for `mc` (exact version if given)."""
    q = urllib.parse.urlencode({"game_versions": json.dumps([mc]), "loaders": json.dumps(["fabric"])})
    versions = http_json(f"https://api.modrinth.com/v2/project/{project}/version?{q}")
    if not versions:
        return None
    pick = next((v for v in versions if v["version_number"] == want_version), None) if want_version else None
    pick = pick or versions[0]
    f = next((x for x in pick["files"] if x.get("primary")), pick["files"][0])
    return pick["version_number"], f["url"], f["filename"]


# ---------------------------------------------------------------- server process

class Server:
    def __init__(self, workdir):
        self.workdir = workdir
        self.lines = queue.Queue()
        self.log = []
        self.fatal = []
        self.proc = None

    def start(self):
        self.proc = subprocess.Popen(
            ["java", "-Xms1G", "-Xmx2G", "-jar", "fabric-server-launch.jar", "nogui"],
            cwd=self.workdir, stdin=subprocess.PIPE, stdout=subprocess.PIPE,
            stderr=subprocess.STDOUT, text=True, bufsize=1)
        threading.Thread(target=self._pump, daemon=True).start()

    def _pump(self):
        for line in self.proc.stdout:
            line = line.rstrip("\n")
            self.log.append(line)
            if FATAL.search(line):
                self.fatal.append(line)
            self.lines.put(line)
        self.lines.put(None)  # process ended

    def send(self, cmd):
        self.proc.stdin.write(cmd + "\n")
        self.proc.stdin.flush()

    def wait_for(self, pattern, timeout):
        """Next line matching `pattern` (regex) within `timeout` s, else None."""
        rx = re.compile(pattern)
        end = time.time() + timeout
        while time.time() < end:
            try:
                line = self.lines.get(timeout=max(0.05, end - time.time()))
            except queue.Empty:
                break
            if line is None:
                return None
            if rx.search(line):
                return line
        return None

    def drain(self):
        while True:
            try:
                self.lines.get_nowait()
            except queue.Empty:
                return

    def test(self, cmd):
        """Run an `execute if ...` command; True = passed, False = failed, None = no answer."""
        self.drain()
        self.send(cmd)
        line = self.wait_for(r"Test (passed|failed)", 10)
        if line is None:
            return None
        return "Test passed" in line

    def poll(self, cmd, want, timeout):
        """Repeat `cmd` until it answers `want` or `timeout` s pass. Returns the last answer."""
        end = time.time() + timeout
        got = None
        while time.time() < end:
            got = self.test(cmd)
            if got == want:
                return got
            time.sleep(1)
        return got

    def alive(self):
        self.drain()
        self.send("list")
        return self.wait_for(r"There are \d+ of a max", 15) is not None

    def stop(self):
        if self.proc and self.proc.poll() is None:
            try:
                self.send("stop")
                self.proc.wait(timeout=60)
            except Exception:
                self.proc.kill()


# ---------------------------------------------------------------- setup

# What the server test actually booted with, for scripts/publish_badges.py (and humans).
TESTED = {}


def setup(workdir, jar, p):
    mc = p["minecraft_version"]
    os.makedirs(os.path.join(workdir, "mods"), exist_ok=True)
    os.makedirs(os.path.join(workdir, "config"), exist_ok=True)
    notes = []

    installer = next(i["version"] for i in http_json("https://meta.fabricmc.net/v2/versions/installer") if i["stable"])
    download(f"https://meta.fabricmc.net/v2/versions/loader/{mc}/{p['loader_version']}/{installer}/server/jar",
             os.path.join(workdir, "fabric-server-launch.jar"))
    notes.append(f"Fabric loader {p['loader_version']} (installer {installer}) for Minecraft {mc}")

    # The NEWEST fabric-api for this Minecraft version, not the compile pin: a real server runs
    # a current one, and other mods need it (Flan 1.12.8 for 26.2 demands >= 0.158.0 while the
    # pin was 0.155.2, and Fabric refuses to start at all on an unmet dependency).
    api = modrinth_file("fabric-api", mc)
    if api is None:
        raise SystemExit(f"no fabric-api build on Modrinth for {mc}")
    download(api[1], os.path.join(workdir, "mods", api[2]))
    notes.append(f"fabric-api {api[0]} (newest for {mc}; compiled against {p.get('fabric_api_version')})")
    TESTED["fabric_api_tested"] = api[0]

    flan = modrinth_file("flan", mc)
    if flan:
        download(flan[1], os.path.join(workdir, "mods", flan[2]))
        notes.append(f"Flan {flan[0]}")
        TESTED["flan_tested"] = flan[0]
    else:
        notes.append(f"Flan: no build for {mc}, integration inert (not tested)")

    shutil.copy(jar, os.path.join(workdir, "mods", os.path.basename(jar)))
    notes.append(f"under test: {os.path.basename(jar)}")

    with open(os.path.join(workdir, "eula.txt"), "w") as f:
        f.write("eula=true\n")
    with open(os.path.join(workdir, "server.properties"), "w") as f:
        f.write("\n".join([
            # A random seed can put a village farm on anchor A; its water washes the crystal away.
            "level-seed=6510472651063970188",
            "online-mode=false", "level-type=minecraft\\:flat", "spawn-protection=0",
            # A random seed can put a village farm on anchor A; its water washes the crystal away.
            "level-seed=6510472651063970188",
            "difficulty=hard", "view-distance=4", "simulation-distance=4",
            # Default 60: an empty server stops ticking, and nothing here ever joins.
            "pause-when-empty-seconds=-1",
            "enable-command-block=false", "sync-chunk-writes=false", "server-port=25599", ""]))
    # Two exempt (eternal, repair-for-free) anchors: A at the origin repairs at NORMAL speed,
    # B far away is switched OFF. Seeded before boot the same way a real server persists them.
    anchors = {"defaultRadius": 128.0, "anchors": [
        {"x": 0.5, "z": 0.5, "radius": 128.0, "y": -60, "id": "00000000-0000-4000-8000-00000000000a",
         "expiry": 0, "name": "CI Sanctuary A"},
        {"x": 1000.5, "z": 0.5, "radius": 128.0, "y": -60, "id": "00000000-0000-4000-8000-00000000000b",
         "expiry": 0, "name": "CI Sanctuary B", "repairMode": "OFF"},
    ]}
    with open(os.path.join(workdir, "config", "sanctuary_anchors.json"), "w") as f:
        json.dump(anchors, f, indent=2)
    # A grave whose headstone is still to be raised: the sweep draws it once its chunk is loaded.
    grave = {"id": "ci000001", "owner": "00000000-0000-4000-8000-0000000000c1", "ownerName": "CITester",
             "dim": "minecraft:overworld", "x": 70.5, "y": -60.0, "z": 40.5,
             "diedAtMs": int(time.time() * 1000), "displaysInOwnDim": True,
             "items": [{"id": "minecraft:diamond", "count": 1}]}
    with open(os.path.join(workdir, "config", "sanctuary_graves.json"), "w") as f:
        json.dump({"graves": [grave], "yards": []}, f, indent=2)
    # A repair still waiting from 26.2 or older, which stored block states as Name/Properties.
    stairs = {"Name": "minecraft:oak_stairs", "Properties": {
        "facing": "east", "half": "top", "shape": "straight", "waterlogged": "false"}}
    with open(os.path.join(workdir, "config", "sanctuary_repairs.json"), "w") as f:
        json.dump({"entries": [{"anchorId": anchors["anchors"][0]["id"], "x": 70, "y": -60, "z": 66,
                                "state": stairs, "original": "minecraft:oak_stairs",
                                "leftBehind": "minecraft:air", "cause": "creeper", "tier": 1}]}, f, indent=2)
    return notes


# ---------------------------------------------------------------- scenarios

def wall(s, x0, z, block="minecraft:stone_bricks"):
    s.send(f"fill {x0} -60 {z} {x0 + 4} -58 {z} {block}")


def holes(s, x0, z):
    """Wall blocks (see wall()) that are air right now. TNT rays are randomized, so a blast does
    not reliably take any one fixed block; the repair checks follow the blocks it really took."""
    return [(x, y) for x in range(x0, x0 + 5) for y in (-60, -59, -58)
            if s.test(f"execute if block {x} {y} {z} minecraft:air")]


def all_are(s, spots, z, block):
    return bool(spots) and all(s.test(f"execute if block {x} {y} {z} {block}") for x, y in spots)


def blast(s, x, z):
    s.send(f"summon minecraft:tnt {x} -59 {z} {{fuse:0}}")


def items_near(x, z, item=None):
    sel = f"type=minecraft:item,x={x - 12},y=-70,z={z - 12},dx=24,dy=30,dz=24"
    if item:
        sel += f",nbt={{Item:{{id:\"{item}\"}}}}"
    return f"execute if entity @e[{sel}]"


def run(s, results, has_repair):
    def check(name, ok, detail=""):
        results.append((name, bool(ok), detail))
        print(f"[{'PASS' if ok else 'FAIL'}] {name} {detail}", flush=True)

    if not has_repair:
        # A pre-0.8.12 jar (e.g. the 0.8.11.2 hotfix) has no System 12: skip those checks and
        # say so, rather than failing them or quietly passing.
        results.append(("repair checks", None, "skipped: this jar has no System 12 (BaseRepair)"))
        print("[SKIP] repair checks: this jar has no System 12", flush=True)

    s.send("forceload add -316 -16 -284 16")
    if has_repair:
        repair_scenarios(s, check)

    # 6. 0.8.11.2 crash: a tagged door-breaker Drowned loaded in water. Its wild_health modifier
    #    sends onSpawn down the "already baked, re-attach goals" path that used to throw.
    s.send("fill -310 -61 -6 -290 -58 6 minecraft:water")
    time.sleep(1)
    mod = ('{Tags:["sanctuary_door_breaker"],attributes:[{id:"minecraft:max_health",base:20,'
           'modifiers:[{id:"sanctuary:wild_health",amount:1.0,operation:"add_value"}]}]}')
    s.send(f"summon minecraft:drowned -300 -59 0 {mod}")
    s.send(f"summon minecraft:zombie -300 -57 10 {mod}")   # land zombie: goals DO attach
    s.send("summon minecraft:enderman 10 -60 40")            # loads the enderman mixin target
    time.sleep(5)
    check("crash fix: server survives a door-breaker Drowned in water", s.alive())

    # A charged bottle pays out the XP stored on it, not vanilla's 3-11 roll. Breaking one also
    # loads ThrownExperienceBottle, so a mixin that missed its target fails here rather than on the
    # first bottle a player throws. 500 points leave as orbs of 307 + 149 + 37 + 7; a plain bottle
    # can make none above 11.
    s.send("forceload add 120 120")
    time.sleep(1)
    s.send('summon minecraft:experience_bottle 120.5 -57.0 120.5 {Motion:[0.0,-0.5,0.0],Item:'
           '{id:"minecraft:experience_bottle",count:1,components:{"minecraft:custom_data":{sanctuary_xp:500}}}}')
    orb = "execute if entity @e[type=minecraft:experience_orb,x=120,y=-60,z=120,distance=..12,nbt={Value:%ds}]"
    check("charged bottle: breaking it pays out the stored XP",
          s.poll(orb % 307, True, 20) and s.test(orb % 149) and s.alive())
    s.send("kill @e[type=minecraft:experience_orb]")
    s.send('summon minecraft:experience_bottle 120.5 -57.0 120.5 {Motion:[0.0,-0.5,0.0]}')
    time.sleep(3)
    check("charged bottle: a plain bottle keeps vanilla's small roll",
          s.test("execute if entity @e[type=minecraft:experience_orb,x=120,y=-60,z=120,distance=..12]")
          and s.test(orb % 307) is False)

    # An orb holding more than the client can show wears a ball (an item_display riding it). The
    # summon and the resize behind it are command text built in Java, which fails silently, so only
    # a real server shows a typo in either. 2,477 points is scale 0.4; four times that is 0.64.
    here = "x=120,y=-60,z=120,distance=..12"
    ball = "execute if entity @e[type=minecraft:item_display,tag=sanctuary_orb_ball," + here + "%s]"
    sized = ",nbt={transformation:{scale:[%sf,%sf,%sf]}}"
    s.send("kill @e[type=minecraft:experience_orb]")
    s.send("summon minecraft:experience_orb 120.5 -59.0 120.5 {Value:2476}")
    time.sleep(2)
    check("orb ball: an orb the client can still draw gets none", s.test(ball % "") is False)
    s.send("kill @e[type=minecraft:experience_orb]")
    s.send("summon minecraft:experience_orb 120.5 -59.0 120.5 {Value:2477}")
    check("orb ball: an orb of 2,477 points gets a ball as wide as the largest vanilla orb",
          s.poll(ball % (sized % ("0.4", "0.4", "0.4")), True, 10) and s.alive())
    s.send("data merge entity @e[type=minecraft:experience_orb," + here + ",limit=1] {Value:9908}")
    check("orb ball: it grows when the orb holds more",
          s.poll(ball % (sized % ("0.64", "0.64", "0.64")), True, 10))
    s.send("kill @e[type=minecraft:experience_orb]")
    check("orb ball: and goes with its orb", s.poll(ball % "", False, 10) is False and s.alive())

    # XP orbs pass through hoppers and glass (the xpPassThrough list). It takes two mixins: a
    # listed block has no collision shape for an orb, and the orb's own is-my-box-clear checks are
    # asked again for the orb. The list names fabric-api's glass tags, which only a real server
    # has. The rig is in the sky: four columns, each a block four above one stone.
    s.send("kill @e[type=minecraft:experience_orb]")
    s.send("forceload add 130 130 136 130")
    time.sleep(1)
    rig = {130: "minecraft:hopper[facing=down]", 132: "minecraft:glass",
           134: "minecraft:red_stained_glass_pane", 136: "minecraft:tinted_glass"}
    for x, block in rig.items():
        s.send(f"setblock {x} 199 130 minecraft:stone")
        s.send(f"setblock {x} 204 130 {block}")
    drop = "summon minecraft:experience_orb %d.5 206.5 130.5 {Value:5}"
    at = "execute if entity @e[type=minecraft:experience_orb,x=%d,y=%d,z=130,dx=0,dy=0,dz=0]"
    for x in rig:
        s.send(drop % x)
    check("xp pass: an XP orb falls through a hopper", s.poll(at % (130, 200), True, 15) and s.alive())
    check("xp pass: and through glass and a stained glass pane",
          s.poll(at % (132, 200), True, 15) and s.poll(at % (134, 200), True, 15))
    check("xp pass: tinted glass still holds it", s.test(at % (136, 205)) and s.test(at % (136, 200)) is False)
    s.send('summon minecraft:item 130.5 206.5 130.5 {Item:{id:"minecraft:stone",count:1}}')
    check("xp pass: a hopper still collects an item",
          s.poll('execute if block 130 204 130 minecraft:hopper{Items:[{id:"minecraft:stone"}]}', True, 15))
    s.send("kill @e[type=minecraft:experience_orb]")
    s.send("sanctuary toggle xpPassThrough.hopper")
    s.send(drop % 130)
    s.send(drop % 132)
    time.sleep(4)
    check("xp pass: with the hopper entry off the orb sits in the bowl, and glass still lets one through",
          s.test(at % (130, 204)) and s.test(at % (130, 200)) is False and s.test(at % (132, 200)))
    s.send("sanctuary toggle xpPassThrough.hopper")
    check("xp pass: it drops out when the entry is switched back on",
          s.poll(at % (130, 200), True, 15) and s.alive())
    s.send("kill @e[type=minecraft:experience_orb]")

    # 8. The gathering world actually GENERATES. It runs on ~110 namespaced copies of vanilla
    #    worldgen (scripts/check_worldgen.py); a wrong copy boots fine and only fails when a chunk
    #    is built, so build some far from spawn (fresh terrain) and require the bedrock floor that
    #    the copied surface rules lay at the world's bottom (`material_rule` files on 26.3, the
    #    `surface_rule` inside noise_settings on 26.2 and 26.1).
    # Advancement JSON is version-specific and, before 26.3, a file the game cannot parse is only
    # logged and skipped, so require the mod's own count line and no parse error for its files.
    check("achievements: every shipped advancement loaded",
          any(re.search(r"\[sanctuary\] achievements: (\d+)/\1 loaded", l) for l in s.log)
          and not any("Couldn't parse data file 'sanctuary:" in l for l in s.log))

    # 9. A block state the game cannot read is only logged, and the display then shows air: 26.3
    #    renamed the keys (Name -> id) and headstones lost their slab without anything failing.
    s.send("forceload add 70 40")
    slab = None
    end = time.time() + 60
    while slab is None and time.time() < end:
        s.drain()
        s.send("data get entity @e[type=minecraft:block_display,tag=sanctuary_grave,limit=1] block_state")
        slab = s.wait_for(r"has the following entity data", 3)
    check("grave: the headstone shows its stone slab", slab and "minecraft:stone_bricks" in slab,
          (slab or "no headstone was raised").split("]: ")[-1])

    s.send("execute in sanctuary:rssworld run forceload add 4000 4000 4031 4031")
    check("worldgen: gathering-world chunks generate (bedrock floor laid)",
          s.poll("execute in sanctuary:rssworld if block 4008 -64 4008 minecraft:bedrock", True, 90)
          and s.alive())

    # A fresh server opens no rift by itself (up to 0.8.17 it opened one at gmc101's coordinates).
    with open(os.path.join(s.workdir, "config", "sanctuary.json")) as f:
        portal = json.load(f).get("riftDefaultPortal")
    check("rifts: none is opened by default",
          portal == [] and not any("default rift portal" in l for l in s.log), f"riftDefaultPortal={portal}")

    # Nobody has logged in, so the file is only there if the guard is read at server start.
    guard = os.path.join(s.workdir, "config", "sanctuary_login_guard.json")
    names = json.load(open(guard)).get("protectedNames") if os.path.exists(guard) else "no file"
    check("login guard: read at start, reserves no names by default", names == [], f"protectedNames={names}")

    # 7. The admin report command (System 12).
    if has_repair:
        s.drain()
        s.send("sanctuary heal report")
        check("report: /sanctuary heal report", s.wait_for(r"Base repair: ON", 10) is not None)


def repair_scenarios(s, check):
    # Keep the test areas loaded without a player, and make repairs quick.
    for area in ("-16 -16 80 80", "1012 -16 1048 32", "288 -16 320 32", "-316 -16 -284 16"):
        s.send(f"forceload add {area}")
    # The seeded anchors need a head standing on their spot: since 0.8.16 the sweep ends an anchor
    # whose crystal is gone from a loaded chunk. Same tick as the forceload, so no sweep gets between.
    for x in (0, 1000):
        s.send(f"setblock {x} -60 0 minecraft:player_head")
    for t, sec in ((0, 1), (1, 3), (2, 5), (3, 6)):
        s.send(f"sanctuary set repair.tier{t}.delaySeconds {sec}")
    s.send("sanctuary set repair.maxPerTick 256")
    s.send("gamerule tnt_explodes true")
    time.sleep(3)
    s.send("kill @e[type=minecraft:item]")

    # 1. Blast inside sanctuary A: nothing drops, the wall comes back.
    wall(s, 20, 20)
    time.sleep(1)
    blast(s, 22, 18)
    time.sleep(2)
    gone = holes(s, 20, 20)
    check("repair: blast removed the wall", gone, f"({len(gone)} block(s))")
    check("repair: blast inside a sanctuary drops no items", s.test(items_near(22, 20)) is False)
    end = time.time() + 30
    while not all_are(s, gone, 20, "minecraft:stone_bricks") and time.time() < end:
        time.sleep(1)
    check("repair: wall rebuilt", all_are(s, gone, 20, "minecraft:stone_bricks"))

    # 2. A chest is never journaled: it and its contents drop as vanilla, and it stays gone.
    s.send("kill @e[type=minecraft:item]")
    s.send('setblock 42 -60 20 minecraft:chest{Items:[{Slot:0b,id:"minecraft:diamond",count:5}]}')
    time.sleep(1)
    blast(s, 42, 18)
    time.sleep(2)
    check("repair: chest contents drop as vanilla", s.test(items_near(42, 20, "minecraft:diamond")))
    time.sleep(8)
    check("repair: chest is not rebuilt", s.test("execute if block 42 -60 20 minecraft:chest") is False)

    # 3. A torch waits for the wall it hangs on (tier 0 is due before tier 1) and never drops.
    s.send("kill @e[type=minecraft:item]")
    wall(s, 60, 20)
    time.sleep(1)
    s.send("setblock 62 -59 19 minecraft:wall_torch[facing=north]")
    time.sleep(1)
    blast(s, 62, 17)
    time.sleep(2)
    check("repair: blasted torch drops no item", s.test(items_near(62, 20, "minecraft:torch")) is False)
    check("repair: torch rebuilt on its wall",
          s.poll("execute if block 62 -59 19 minecraft:wall_torch", True, 30))

    # 4. Sanctuary B has repairs OFF: journaled (no drops) but never rebuilt. x=1030 keeps the
    #    wall outside B's 16-block Flan claim (Flan would block the blast outright on 26.1).
    s.send("kill @e[type=minecraft:item]")
    wall(s, 1028, 20)
    time.sleep(1)
    blast(s, 1030, 18)
    time.sleep(2)
    gone = holes(s, 1028, 20)
    check("repair OFF: no drops", s.test(items_near(1030, 20)) is False)
    time.sleep(10)
    check("repair OFF: nothing rebuilt", all_are(s, gone, 20, "minecraft:air"), f"({len(gone)} hole(s))")

    # 5. Outside every sanctuary nothing changes from vanilla: drops, no rebuild.
    s.send("kill @e[type=minecraft:item]")
    wall(s, 300, 20)
    time.sleep(1)
    blast(s, 302, 18)
    time.sleep(2)
    gone = holes(s, 300, 20)
    check("outside: vanilla drops", s.test(items_near(302, 20)))
    time.sleep(10)
    check("outside: not rebuilt", all_are(s, gone, 20, "minecraft:air"), f"({len(gone)} hole(s))")

    # 5b. A wind charge breaks nothing in vanilla, so nothing may vanish in a sanctuary either.
    wall(s, 40, 60)
    time.sleep(1)
    for x in (40, 42, 44):
        s.send(f"summon minecraft:wind_charge {x}.5 -58.5 57 {{Motion:[0.0,0.0,1.0]}}")
    time.sleep(3)
    check("repair: wind charges leave the wall standing", holes(s, 40, 60) == [])

    # 5c. The seeded repair from an older Minecraft version is read and rebuilt, facing included.
    check("repair: an entry saved on 26.2 or older is rebuilt",
          s.poll("execute if block 70 -60 66 minecraft:oak_stairs[facing=east,half=top]", True, 20))

    # 5d. A crystal that leaves the world without being broken by a player ends its sanctuary.
    s.drain()
    s.send("setblock 1000 -60 0 minecraft:air")
    check("anchor: ends when its crystal is gone",
          s.wait_for(r"Anchor at 1000,0 lost its crystal", 20) is not None)



# Columns whose bedrock-floor pattern fingerprints the gathering world's seed: the floor's roughness
# (y -62 and -61) comes from a positional random derived from the level's seed, so two seeds give two
# patterns whatever the biome on top.
FP_COLUMNS = [(4000 + i, 4000 + (i * 7) % 32) for i in range(32)]


def fingerprint(s):
    """Bedrock pattern of the gathering world under FP_COLUMNS, or None if a probe went unanswered."""
    if s.poll("execute in sanctuary:rssworld if block 4031 -64 4031 minecraft:bedrock", True, 90) is not True:
        return None
    bits = []
    for x, z in FP_COLUMNS:
        for y in (-62, -61):
            got = s.test(f"execute in sanctuary:rssworld if block {x} {y} {z} minecraft:bedrock")
            if got is None:
                return None
            bits.append("1" if got else "0")
    return "".join(bits)


def reseed_request(s, results):
    """End of the first boot: fingerprint the gathering world, then ask for a re-seed."""
    fp = fingerprint(s)
    s.drain()
    s.send("sanctuaryrift reseed 424242")
    asked = s.wait_for(r"Rift re-seed requested \(seed 424242\)", 10) is not None
    results.append(("re-seed: /sanctuaryrift reseed accepted", asked and fp is not None,
                    "" if fp is not None else "no fingerprint of the first world"))
    print(f"[{'PASS' if asked and fp is not None else 'FAIL'}] re-seed requested", flush=True)
    return fp


def reseed_verify(workdir, timeout, before, results):
    """Second boot: the folder was deleted, the seed is the one asked for, and the terrain differs."""
    def check(name, ok, detail=""):
        results.append((name, bool(ok), detail))
        print(f"[{'PASS' if ok else 'FAIL'}] {name} {detail}", flush=True)

    # A grave out there whose headstone stood in the world that is about to be deleted.
    path = os.path.join(workdir, "config", "sanctuary_graves.json")
    store = {"graves": [], "yards": []}
    if os.path.exists(path):
        with open(path) as f:
            store = json.load(f)
    store["graves"].append({
        "id": "ci000002", "owner": "00000000-0000-4000-8000-0000000000c1", "ownerName": "CITester",
        "dim": "sanctuary:rssworld", "x": 4010.5, "y": 200.0, "z": 4010.5,
        "diedAtMs": int(time.time() * 1000), "epitaphTier": 0, "displaysFresh": True, "displaysInOwnDim": True,
        "items": [{"id": "minecraft:diamond", "count": 1}]})
    with open(path, "w") as f:
        json.dump(store, f, indent=2)

    s = Server(workdir)
    s.start()
    try:
        done = s.wait_for(r"Done \(\d", timeout)
        check("re-seed: server boots after the gathering world is deleted", done is not None)
        if done is None:
            return s
        check("re-seed: the mod reports the world re-seeded",
              any("gathering world sanctuary:rssworld re-seeded" in l for l in s.log))
        s.drain()
        s.send("sanctuaryrift status")
        line = s.wait_for(r"Rift reset: ", 10) or ""
        check("re-seed: status shows the new seed, nothing pending",
              "seed=424242" in line and "re-seed at next start" not in line, line[-120:])
        s.send("execute in sanctuary:rssworld run forceload add 4000 4000 4031 4031")
        after = fingerprint(s)
        check("re-seed: the gathering world generates different terrain",
              before is not None and after is not None and after != before,
              f"before={before} after={after}" if after == before else "")
        check("re-seed: a grave in there gets its headstone back",
              s.poll("execute if entity @e[type=minecraft:interaction,tag=sanctuary_grave_ci000002]", True, 45))
    finally:
        s.stop()
    return s


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--jar")
    ap.add_argument("--workdir", default=os.path.join(ROOT, "build", "server-test"))
    ap.add_argument("--boot-timeout", type=int, default=600)
    a = ap.parse_args()
    jar = a.jar or next((j for j in sorted(glob.glob(os.path.join(ROOT, "build", "libs", "*.jar")))
                         if not j.endswith(("-sources.jar", "-dev.jar"))), None)
    if not jar:
        raise SystemExit("no jar: run ./gradlew build first or pass --jar")
    shutil.rmtree(a.workdir, ignore_errors=True)
    p = props()
    notes = setup(a.workdir, jar, p)
    for n in notes:
        print("  " + n, flush=True)

    with zipfile.ZipFile(jar) as z:
        has_repair = "com/k33bz/sanctuary/anchor/BaseRepair.class" in z.namelist()
    notes.append("System 12 base repair: " + ("present, tested" if has_repair else "not in this jar, skipped"))

    s = Server(a.workdir)
    results = []
    s.start()
    try:
        init = s.wait_for(r"\[sanctuary\] v\S+ initialized", a.boot_timeout)
        results.append(("boot: Sanctuary initialized", init is not None, init or ""))
        done = s.wait_for(r"Done \(\d", a.boot_timeout) if init else None
        results.append(("boot: server reached Done", done is not None, done or ""))
        before = None
        with zipfile.ZipFile(jar) as z:
            has_reseed = "com/k33bz/sanctuary/rift/RiftReseedPlan.class" in z.namelist()
        if done:
            run(s, results, has_repair)
            if has_reseed:
                before = reseed_request(s, results)
    finally:
        s.stop()
    s2 = reseed_verify(a.workdir, a.boot_timeout, before, results) if done and has_reseed else None
    fatal = s.fatal + (s2.fatal if s2 else [])
    results.append(("no mixin / tick / entrypoint errors in the log", len(fatal) == 0,
                    "; ".join(fatal[:3])))

    with open(os.path.join(a.workdir, "console.log"), "w") as f:
        f.write("\n".join(s.log + (["---- second boot (re-seed) ----"] + s2.log if s2 else [])))
    failed = [r for r in results if r[1] is False]
    ran = [r for r in results if r[1] is not None]
    # Machine-readable record of this run: versions compiled against, versions booted with, and
    # the verdict. build.yml turns it into README badges (scripts/publish_badges.py).
    with open(os.path.join(a.workdir, "versions.json"), "w") as f:
        json.dump({
            "mod": p.get("mod_version"), "minecraft": p.get("minecraft_version"),
            "loader": p.get("loader_version"), "fabric_api_compiled": p.get("fabric_api_version"),
            "fabric_api_tested": TESTED.get("fabric_api_tested"), "flan_tested": TESTED.get("flan_tested"),
            "passed": len(ran) - len(failed), "total": len(ran),
            "sha": os.environ.get("GITHUB_SHA"), "branch": os.environ.get("GITHUB_REF_NAME"),
        }, f, indent=2)
    if failed:
        # The job log is the first place anyone looks; don't make them download an artifact.
        print("---- last 80 console lines ----")
        print("\n".join((s2.log if s2 and s2.log else s.log)[-80:]))
        print("---- end ----", flush=True)
    md = [f"### Server test: Minecraft {p['minecraft_version']}, Sanctuary {p['mod_version']}", ""]
    md += [f"- {n}" for n in notes] + ["", "| Check | Result |", "|---|---|"]
    md += [f"| {n} | {'⏭️ ' + d if ok is None else '✅' if ok else '❌ ' + d.replace('|', '/')[:200]} |"
           for n, ok, d in results]
    ran = [r for r in results if r[1] is not None]
    md += ["", f"**{len(ran) - len(failed)}/{len(ran)} passed**"
           + (f", {len(results) - len(ran)} skipped" if len(ran) < len(results) else "")]
    print("\n".join(md))
    if os.environ.get("GITHUB_STEP_SUMMARY"):
        with open(os.environ["GITHUB_STEP_SUMMARY"], "a") as f:
            f.write("\n".join(md) + "\n")
    sys.exit(1 if failed else 0)


if __name__ == "__main__":
    main()
