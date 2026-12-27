#!/usr/bin/env python3
"""Drives OWLVID on a connected Android emulator: screenshots plus playback checks.

Usage: python3 tools/emulator_check.py <OWLVID.apk> <folder with the sample videos> <output folder>
"""
import os, re, subprocess, sys, time
import xml.etree.ElementTree as ET

APK, MEDIA, OUT = sys.argv[1:4]
PKG = "com.owlvid.player"
VIDEOS = {"sunset": ("طبيعة", "غروب على البحر"), "moon": ("طبيعة", "ليلة مقمرة"),
          "morning": ("طبيعة", "جبال الصبح"), "rain": ("مدينة", "مطر على المدينة")}
os.makedirs(OUT, exist_ok=True)
report, failed = [], 0


def adb(*a, check=False, raw=False, timeout=90):
    r = subprocess.run(["adb", *a], capture_output=True, timeout=timeout)
    if check and r.returncode:
        raise RuntimeError(" ".join(a) + ": " + (r.stdout + r.stderr).decode("utf8", "replace"))
    return r.stdout if raw else r.stdout.decode("utf8", "replace").replace("\r", "")


def sh(cmd, **k):
    return adb("shell", cmd, **k)


def shot(name):
    with open(os.path.join(OUT, name + ".png"), "wb") as f:
        f.write(adb("exec-out", "screencap", "-p", raw=True))


def check(name, ok, detail=""):
    global failed
    failed += not ok
    report.append("%s  %s%s" % ("PASS" if ok else "FAIL", name, "  (%s)" % detail if detail else ""))
    print(report[-1], flush=True)


# ---------- screens that stand still (uiautomator) ----------

def nodes():
    for _ in range(4):
        sh("uiautomator dump /sdcard/ui.xml")
        x = adb("exec-out", "cat", "/sdcard/ui.xml")
        try:
            root = ET.fromstring(x[x.index("<?xml"):])
        except (ValueError, ET.ParseError):
            time.sleep(1)
            continue
        return [(n.get("text") or "", n.get("content-desc") or "", n.get("package"),
                 [int(v) for v in re.findall(r"-?\d+", n.get("bounds"))]) for n in root.iter("node")]
    return []


def find(text, wait=12, exact=False, last=False, steady=False):
    end, seen = time.time() + wait, None
    while time.time() < end:
        hits = [b for t, d, p, b in nodes() if ((text in (t, d)) if exact else (text in t or text in d))]
        if hits:
            b = hits[-1] if last else hits[0]
            if not steady or b == seen:
                return b
            seen = b
        time.sleep(.7)
    return None


def tap(b, hold=False):
    x, y = (b[0] + b[2]) // 2, (b[1] + b[3]) // 2
    sh("input swipe %d %d %d %d 900" % (x, y, x, y) if hold else "input tap %d %d" % (x, y))
    time.sleep(1.3)


def tap_video(key, hold=False):
    return tap_text(VIDEOS[key][1], hold, last=True)  # the first hit can be the "continue" card


def tap_text(text, hold=False, **k):
    b = find(text, **k)
    if b:
        tap(b, hold)
    else:
        check("find on screen: " + text, False)
    return b


# ---------- the player moves all the time: read its views from the system ----------

def player_views():
    root, stack = None, []
    for line in sh("dumpsys activity %s/.PlayerActivity" % PKG).split("\n"):
        m = re.match(r"^(\s*)([\w.$]+)\{\w+ (\S+) \S+ (-?\d+),(-?\d+)-(-?\d+),(-?\d+)", line)
        if not m:
            continue
        ind = len(m.group(1))
        l, t, r, b = map(int, m.groups()[3:])
        while stack and stack[-1]["ind"] >= ind:
            stack.pop()
        px, py = (stack[-1]["b"][0], stack[-1]["b"][1]) if stack else (0, 0)
        n = {"ind": ind, "cls": m.group(2).split(".")[-1], "vis": m.group(3)[0] == "V",
             "b": [px + l, py + t, px + r, py + b], "kids": []}
        if stack:
            stack[-1]["kids"].append(n)
        elif root is None:
            root = n
        stack.append(n)
    return root


def bars():
    todo = [player_views()]
    while todo:
        n = todo.pop(0)
        if not n:
            return None
        if n["cls"] == "FrameLayout" and [k["cls"] for k in n["kids"]] == ["LinearLayout"] * 3:
            for k in n["kids"]:
                k["vis"] = k["vis"] and n["vis"]
            return n["kids"]
        todo += n["kids"]
    return None


def size():
    s = re.findall(r"cur=(\d+)x(\d+)", sh("dumpsys window displays"))
    return tuple(map(int, s[0])) if s else (2400, 1080)


def media():
    d = sh("dumpsys media_session")
    i = d.find("package=" + PKG)
    m = re.search(r"state=PlaybackState \{state=(?:\w+\()?(\d+)\)?, position=(-?\d+)", d[i:]) if i >= 0 else None
    return (int(m.group(1)), int(m.group(2))) if m else (0, 0)


def sounding():
    """What the audio system itself says: is the app's player started?"""
    uid = re.search(r"userId=(\d+)|appId=(\d+)", sh("dumpsys package " + PKG))
    uid = (uid.group(1) or uid.group(2)) if uid else "?"
    return any("state:started" in l and re.search(r"/pid:[^/]*|u/pid:" + uid, l) and uid in l
               for l in sh("dumpsys audio").split("\n") if "AudioPlaybackConfiguration" in l)


def top():
    return " ".join(re.findall(r"(?:topResumedActivity|mResumedActivity|ResumedActivity)[=:].*", sh("dumpsys activity activities")))


def pinned():
    return "mode=pinned" in sh("dumpsys activity activities") or "windowingMode=pinned" in sh("dumpsys activity activities")


def show_controls():
    w, h = size()
    b = bars()
    if not b or not b[0]["vis"]:
        sh("input tap %d %d" % (w // 2, int(h * .30)))
        time.sleep(1)
    return bars()


def held(name, x1, y1, x2, y2, wait=2.6):
    p = subprocess.Popen(["adb", "shell", "input swipe %d %d %d %d 3500" % (x1, y1, x2, y2)])
    time.sleep(wait)
    shot(name)
    p.wait()
    time.sleep(1.5)


def open_player():
    sh("cmd statusbar collapse")
    sh("am force-stop " + PKG)
    sh("am start -W -n %s/.MainActivity" % PKG)
    tap_text("كل الفيديوهات")
    tap_video("sunset")
    time.sleep(5)


def step(f):
    try:
        f()
    except Exception as e:  # keep going: every other picture and check still matters
        check(f.__name__, False, repr(e)[:300])


# ---------- steps ----------

def setup():
    adb("root"); time.sleep(3); adb("wait-for-device")
    sh("setprop persist.sys.locale ar-EG; stop; start"); time.sleep(8)
    for _ in range(100):
        if sh("getprop init.svc.bootanim").strip() == "stopped" and "package:" in sh("pm path android"):
            break
        time.sleep(3)
    time.sleep(15)
    sh("settings put global window_animation_scale 0; settings put global transition_animation_scale 0")
    sh("settings put system screen_off_timeout 1800000; svc power stayon true; input keyevent 82; wm dismiss-keyguard")
    sh("settings put global sysui_demo_allowed 1; settings put secure immersive_mode_confirmations confirmed")
    for c in ("enter", "clock -e hhmm 1000", "battery -e level 100 -e plugged false", "network -e wifi show -e level 4",
              "notifications -e visible false"):
        sh("am broadcast -a com.android.systemui.demo -e command " + c)
    adb("install", "-r", APK, check=True, timeout=180)
    v = re.search(r"versionName=(\S+)", sh("dumpsys package " + PKG))
    check("installs", bool(v), v.group(1) if v else "")
    sh("pm grant %s android.permission.READ_MEDIA_VIDEO" % PKG)
    for key, (folder, name) in VIDEOS.items():
        sh("mkdir -p '/sdcard/Movies/%s'" % folder)
        adb("push", os.path.join(MEDIA, key + ".mp4"), "/sdcard/Movies/%s/%s.mp4" % (folder, name), check=True)
    sh("content call --uri content://media --method scan_volume --arg external_primary"); time.sleep(6)
    sh("logcat -c")


def library():
    sh("am start -W -n %s/.MainActivity" % PKG)
    check("library shows the folders", bool(find("مدينة")))
    time.sleep(1); shot("01-library")
    tap_text("كل الفيديوهات"); time.sleep(3); shot("02-all-videos")
    for i, key in enumerate(("sunset", "moon", "morning")):
        tap_video(key, hold=True); tap_text("ضيف لقايمة تشغيل")
        if i == 0:
            tap_text("قايمة جديدة"); tap_text("اعمل", exact=True)
        else:
            tap_text("قايمة 1")
    tap_text("قوايم التشغيل"); tap_text("قايمة 1"); time.sleep(1); shot("03-playlist")
    check("playlist keeps its videos", bool(find(VIDEOS["moon"][1])))
    before = [find(VIDEOS[k][1])[1] for k in ("sunset", "moon")]
    b = find("لتحت", exact=True)
    if b:
        tap(b)
    after = [find(VIDEOS[k][1])[1] for k in ("sunset", "moon")]
    check("the down arrow moves a video down", bool(b) and before[0] < before[1] and after[0] > after[1])
    sh("input keyevent 4"); time.sleep(1)
    tap_text("المزيد", exact=True); tap_text("عن OWLVID"); shot("04-about"); sh("input keyevent 4")


def player():
    open_player()
    s = media(); time.sleep(2); e = media()
    check("video plays", e[0] == 3, "state %s, sound on: %s" % (e[0], sounding()))
    show_controls(); shot("05-player")
    time.sleep(5); w, h = size()
    held("06-brightness", int(w * .25), int(h * .7), int(w * .25), int(h * .4))
    held("07-volume", int(w * .75), int(h * .7), int(w * .75), int(h * .4))
    held("08-seek", int(w * .35), int(h * .5), int(w * .65), int(h * .5))
    held("09-owl-eye", int(w * .25), int(h * .12), int(w * .25), int(h * .98), 3.2)
    held("10-reset", int(w * .25), int(h * .9), int(w * .25), int(h * .15))
    b = show_controls(); more = [k for k in b[0]["kids"] if k["cls"] == "ImageView"][-4]
    tap(more["b"]); shot("11-more-menu")
    for _ in range(3):
        sh("input keyevent 20")
    sh("input keyevent 66"); time.sleep(2); shot("12-sound-picture"); sh("input keyevent 4"); sh("input keyevent 4")


def player_menus():
    open_player()
    b = show_controls()
    tap([k for k in b[0]["kids"] if k["cls"] == "ImageView"][-3]["b"]); time.sleep(1); shot("19-subtitles"); sh("input keyevent 4")
    b = show_controls()
    tap([k for k in b[2]["kids"][1]["kids"] if k["cls"] == "TextView"][0]["b"]); time.sleep(1); shot("20-speed"); sh("input keyevent 4")


def notification():
    open_player()
    sh("input keyevent 3"); time.sleep(4)
    a = media(); snd = sounding(); time.sleep(3); b = media()
    check("sound goes on after leaving", b[0] == 3 and snd, "state %s, sound on: %s" % (b[0], snd))
    sh("cmd statusbar expand-notifications"); time.sleep(3); shot("13-notification")
    check("notification shows the video name", VIDEOS["sunset"][1] in sh("dumpsys notification --noredact") + sh("dumpsys media_session"))
    # the card's wave never stops moving, so uiautomator can't read it: tap its title where the picture shows it
    w, h = size()
    sh("input tap %d %d" % (int(w * .80), int(h * .305))); time.sleep(5); shot("14-back-from-notification")
    check("tap returns to the player", "PlayerActivity" in top(), top()[:160])
    check("still playing after the tap", media()[0] == 3 and sounding(), "state %s" % media()[0])


def lock_screen():
    open_player()
    sh("svc power stayon false; input keyevent 223"); time.sleep(5)
    check("sound goes on with the screen locked", media()[0] == 3 and sounding(), "state %s" % media()[0])
    sh("input keyevent 224"); time.sleep(2); shot("15-lock-screen")
    sh("wm dismiss-keyguard; svc power stayon true"); time.sleep(2)


def pip():
    open_player()
    b = show_controls()
    tap([k for k in b[0]["kids"] if k["cls"] == "ImageView"][-1]["b"]); time.sleep(4); shot("16-pip")
    check("picture in picture opens", pinned())
    sh("svc power stayon false; input keyevent 223"); time.sleep(6)
    check("locking during picture in picture keeps the app and the sound", sounding() and PKG in sh("dumpsys activity activities"),
          "sound on: %s" % sounding())
    sh("input keyevent 224; wm dismiss-keyguard; svc power stayon true"); time.sleep(4); shot("17-pip-after-unlock")
    check("the small window is still there after unlocking", pinned())


def mp3():
    sh("cmd statusbar collapse")
    sh("am force-stop " + PKG); sh("am start -W -n %s/.MainActivity" % PKG)
    tap_text("كل الفيديوهات"); tap_video("sunset", hold=True); tap_text("استخرج الصوت MP3")
    ok = find("الصوت جاهز", wait=240); shot("18-mp3")
    f = sh("ls -l /sdcard/Music/OWLVID/").strip()
    check("MP3 is saved", bool(ok) and ".mp3" in f, f[-120:])
    adb("pull", "/sdcard/Music/OWLVID", os.path.join(OUT, "mp3"))


for s in (setup, library, player, player_menus, notification, lock_screen, pip, mp3):
    step(s)
log = sh("logcat -d -v time", timeout=120)
crash = [l for l in log.split("\n") if "FATAL EXCEPTION" in l or ("AndroidRuntime" in l and PKG in l)]
check("no crash", not crash, " | ".join(crash)[:300])
open(os.path.join(OUT, "app.log"), "w").write("\n".join(l for l in log.split("\n") if "owlvid" in l.lower() or "AndroidRuntime" in l)[-60000:])
open(os.path.join(OUT, "report.txt"), "w").write("\n".join(report) + "\n")
sys.exit(1 if failed else 0)
