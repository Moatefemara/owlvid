#!/usr/bin/env python3
"""Drives OWLVID on a connected Android emulator: pictures of every screen plus checks of what each feature really does.

Usage: python3 tools/emulator_check.py <OWLVID.apk> <folder with the sample library> <output folder> [older.apk]
With an older version it also checks that the new one installs over it and keeps the user's things.
"""
import io, os, re, subprocess, sys, time
import xml.etree.ElementTree as ET
from PIL import Image, ImageChops, ImageStat

APK, MEDIA, OUT = sys.argv[1:4]
OLD = sys.argv[4] if len(sys.argv) > 4 and os.path.exists(sys.argv[4]) else None
ONLY = os.environ.get("ONLY", "").split()
PKG = "com.owlvid.player"
MOON, SUNSET, SHOW = "ليلة القمر", "غروب على النيل", "المسلسل"
os.makedirs(OUT, exist_ok=True)
SDK = int(subprocess.run(["adb", "shell", "getprop ro.build.version.sdk"], capture_output=True).stdout)
report, failed = [], 0


def adb(*a, check=False, raw=False, timeout=90):
    r = subprocess.run(["adb", *a], capture_output=True, timeout=timeout)
    if check and r.returncode:
        raise RuntimeError(" ".join(a) + ": " + (r.stdout + r.stderr).decode("utf8", "replace"))
    return r.stdout if raw else r.stdout.decode("utf8", "replace").replace("\r", "")


def sh(cmd, **k): return adb("shell", cmd, **k)


def grab(): return Image.open(io.BytesIO(adb("exec-out", "screencap", "-p", raw=True))).convert("RGB")


def shot(name, im=None):
    live, im = im is None, im or grab()
    im.save(os.path.join(OUT, ("en-" if EN else "") + name + ".png"), optimize=True)
    if EN and live and not name.startswith("fail"):  # whatever the app itself wrote is in English
        left = arabic_left()
        LEFT.extend((name, t) for t in left)
        if left: print("   Arabic on %s: %s" % (name, left), flush=True)
    return im


def arrow(im, way):
    """The back arrow stands on one side of the screen and points out of it: which way does it point in the picture?"""
    b = find("رجوع", exact=True, wait=3)
    if not b: return check("the back arrow points %s" % way, False, "no arrow")
    g = im.crop(b).convert("L").point(lambda v: 255 if v > 150 else 0); x = g.getbbox()
    tall = lambda l, r: (lambda k: k[3] - k[1] if k else 0)(g.crop((l, 0, r, g.height)).getbbox())
    w = (x[2] - x[0]) // 3; left, right = tall(x[0], x[0] + w), tall(x[2] - w, x[2])
    side = "left" if (b[0] + b[2]) / 2 < im.width / 2 else "right"
    check("the back arrow points %s" % way, side == way and (left > right * 2 if way == "left" else right > left * 2), "at the %s, head %d on the left and %d on the right" % (side, left, right))


# ---------- the app in English ----------

EN, LEFT, DATA = False, [], []


def words():
    """The app's own table, so the same steps can read the screens in either language."""
    src = open(os.path.join(os.path.dirname(os.path.abspath(__file__)), "../app/src/main/java/com/owlvid/player/English.java"), encoding="utf8").read()
    a = [x.replace("\\n", "\n") for x in re.findall(r'"((?:[^"\\]|\\.)*)"', src[src.index("ALL = {"):])]
    return dict(zip(a[::2], a[1::2]))


WORDS = words()


def tr(t):
    if not EN or t in DATA: return t
    if t in WORDS: return WORDS[t]
    for a, b in ((r"(\d+) (?:حلقات|حلقة)", r"\1 episodes"), (r"اخترت فيديوهين", "2 videos selected"), (r"(\d+) دقيقة", r"\1 min"), (r"الحلقة (\d+)", r"Episode \1"),
                 (r"قايمة (\d+)", r"Playlist \1"), (r"شغّل الحلقة", "Play Episode"), (r"كمّل الحلقة", "Continue Episode"), (r"كمّل من", "Continue from"),
                 (r"تجارب الصيغ", r"تجارب الصيغ")):
        if re.fullmatch(a, t): return re.sub(a, b, t)
    return t


def arabic_left():
    out = []
    for t, d, p, b in nodes():
        for x in {t, d}:
            if p != PKG or x == "العربية": continue
            for n in DATA: x = x.replace(n, "")
            if re.search("[\u0600-\u06ff«»]", x): out.append(x)
    return out


def check(name, ok, detail=""):
    global failed
    failed += not ok
    report.append("%s  %s%s" % ("PASS" if ok else "FAIL", name, "  (%s)" % detail if detail else ""))
    print(report[-1], flush=True)
    if not ok:
        try: shot("fail-%02d" % failed)
        except Exception: pass
    return ok


# ---------- what is on the screen ----------

def nodes():
    for _ in range(4):
        r = sh("uiautomator dump /sdcard/ui.xml")
        x = adb("exec-out", "cat", "/sdcard/ui.xml") if "dumped" in r else ""
        try:
            root = ET.fromstring(x[x.index("<?xml"):])
        except (ValueError, ET.ParseError):
            time.sleep(1)
            continue
        return [(n.get("text") or "", n.get("content-desc") or "", n.get("package"),
                 [int(v) for v in re.findall(r"-?\d+", n.get("bounds"))]) for n in root.iter("node")]
    return []


def find(text, wait=10, exact=False, last=False):
    text = tr(text)
    end, tries = time.time() + wait, 0
    while time.time() < end or tries < (3 if wait > 2 else 1):  # a slow emulator can take seconds for one look
        tries += 1
        hits = [b for t, d, p, b in nodes() if ((text in (t, d)) if exact else (text in t or text in d)) and b[2] > b[0] and b[3] > b[1]]
        if hits:
            return hits[-1] if last else hits[0]
        time.sleep(.5)
    return None


def tap(b, hold=False, wait=1.1):
    x, y = (b[0] + b[2]) // 2, (b[1] + b[3]) // 2
    sh("input swipe %d %d %d %d 900" % (x, y, x, y) if hold else "input tap %d %d" % (x, y))
    time.sleep(wait)


def press(text, hold=False, wait=1.1, **k):
    b = find(text, **k)
    if b:
        tap(b, hold, wait)
    else:
        check("find on screen: " + text, False)
    return b


def back(n=1):
    for _ in range(n):
        sh("input keyevent 4")
        time.sleep(.9)


def size():
    s = re.findall(r"cur=(\d+)x(\d+)", sh("dumpsys window displays"))
    return tuple(map(int, s[0])) if s else (2400, 1080)


def media():
    d = sh("dumpsys media_session")
    i = d.find("package=" + PKG)
    m = re.search(r"state=PlaybackState \{state=(?:\w+\()?(\d+)\)?, position=(-?\d+)", d[i:]) if i >= 0 else None
    return (int(m.group(1)), int(m.group(2))) if m else (0, 0)


def sounding():
    uid = re.search(r"userId=(\d+)|appId=(\d+)", sh("dumpsys package " + PKG))
    uid = (uid.group(1) or uid.group(2)) if uid else "?"
    return any("state:started" in l and uid in l for l in sh("dumpsys audio").split("\n") if "AudioPlaybackConfiguration" in l)


def top():
    return " ".join(re.findall(r"(?:topResumedActivity|mResumedActivity|ResumedActivity)[=:].*", sh("dumpsys activity activities")))


def pinned():
    d = sh("dumpsys activity activities")
    return "mode=pinned" in d or "windowingMode=pinned" in d


def picture(im):
    """How bright and how varied the middle of the screen is: a black or blank picture has neither."""
    w, h = im.size
    c = im.crop((w // 4, h // 6, w * 3 // 4, h * 3 // 5)).convert("L")
    s = ImageStat.Stat(c)
    return s.mean[0], s.stddev[0]


def moving():
    a = grab(); time.sleep(1.6); b = grab()
    w, h = a.size
    box = (w // 4, h // 6, w * 3 // 4, h * 3 // 5)
    return ImageStat.Stat(ImageChops.difference(a.crop(box), b.crop(box)).convert("L")).mean[0], a


def ids():
    out = {}
    for l in sh("content query --uri content://media/external/video/media --projection _id:_display_name").split("\n"):
        m = re.search(r"_id=(\d+), _display_name=(.*)", l)
        if m: out[m.group(2).strip()] = m.group(1)
    return out


def home(tab=None):
    sh("cmd statusbar collapse; am force-stop " + PKG)
    sh("am start -W -n %s/.MainActivity" % PKG)
    time.sleep(3.5)
    if tab: press(tab, exact=True)


def paths():
    """What Android knows about, by the file's place: {path: id}"""
    out = {}
    for l in sh("content query --uri content://media/external/video/media --projection _id:_data").split("\n"):
        m = re.search(r"_id=(\d+), _data=(.*)", l)
        if m: out[m.group(2).strip()] = m.group(1)
    return out


def there(f): return "yes" in sh("[ -f '%s' ] && echo yes" % f)


def md5(f): return sh("md5sum '%s'" % f, timeout=200).split(" ")[0].strip()


def prefs():
    f = "/data/data/%s/shared_prefs/owlvid.xml" % PKG
    x = sh("cat " + f)
    return x if "<map" in x else sh("su 0 cat " + f)


def write(text, wait=1.0):
    """Types over the selected text of the open sheet."""
    time.sleep(.8)
    sh("input text '%s'" % text.replace(" ", "%s")); time.sleep(wait)


def seek_out(text, wait=1.5, **k):
    """Slides the list or the sheet up until the text shows."""
    w, h = size()
    for _ in range(7):
        b = find(text, wait=wait, **k)
        if b: return b
        x = w // 2 if w < h else int(w * .86)
        sh("input swipe %d %d %d %d 500" % (x, h * .72, x, h * .4)); time.sleep(1)
    return None


def scan():
    if SDK >= 30:
        sh("content call --uri content://media --method scan_volume --arg external_primary"); time.sleep(8)
        return
    from urllib.parse import quote
    for f in sh("find /sdcard/Movies /sdcard/Download -type f").split("\n"):
        if f: sh("am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d 'file://%s'" % quote(f.replace("/sdcard", "/storage/emulated/0")))
    time.sleep(10)


def allow_reading():
    sh("pm grant %s android.permission.%s" % (PKG, "READ_MEDIA_VIDEO" if SDK >= 33 else "READ_EXTERNAL_STORAGE"))


def play(name, wait=4.0, keep=False):
    """Straight into the player, the way another app opens a video."""
    k = next((i for n, i in paths().items() if n.replace("/sdcard", "/storage/emulated/0") == name), None) or next(i for n, i in ids().items() if name in n)
    sh("am force-stop " + PKG)
    if not keep: sh("sed -i '/\"pos:/d;/\"last\\./d' /data/data/%s/shared_prefs/owlvid.xml; restorecon -R /data/data/%s/shared_prefs" % (PKG, PKG))  # from its beginning
    sh("am start -W -a android.intent.action.VIEW -t video/mp4 -d content://media/external/video/media/%s -n %s/.PlayerActivity" % (k, PKG))
    if wait > 8:  # as long as it takes to start, and then the asked time
        for _ in range(20):
            if media()[0] == 3 and media()[1] > 200: break
            time.sleep(1)
    time.sleep(wait)


def pause():
    """Stops the video and leaves the controls on the screen, where they can be read."""
    if media()[0] == 3: sh("input keyevent 127")
    time.sleep(1.2)
    if not find("المزيد", wait=2, exact=True):
        w, h = size(); sh("input tap %d %d" % (w // 2, int(h * .28))); time.sleep(1)


def resume(): sh("input keyevent 126"); time.sleep(1.5)


def held(name, x1, y1, x2, y2, wait=2.4, ms=3300):
    p = subprocess.Popen(["adb", "shell", "input swipe %d %d %d %d %d" % (x1, y1, x2, y2, ms)])
    time.sleep(wait)
    im = shot(name)
    p.wait()
    time.sleep(1.2)
    return im


# ---------- steps ----------

def setup():
    adb("root"); time.sleep(3); adb("wait-for-device")
    sh("setprop persist.sys.locale ar-EG; stop; start"); time.sleep(8)
    for _ in range(100):
        if sh("getprop init.svc.bootanim").strip() == "stopped" and "package:" in sh("pm path android"): break
        time.sleep(3)
    time.sleep(15)
    sh("settings put system screen_off_timeout 1800000; svc power stayon true; input keyevent 82; wm dismiss-keyguard")
    sh("settings put global sysui_demo_allowed 1; settings put secure immersive_mode_confirmations confirmed")
    sh("cmd overlay enable com.android.internal.systemui.navbar.gestural")
    for c in ("enter", "clock -e hhmm 1000", "battery -e level 100 -e plugged false", "network -e wifi show -e level 4", "notifications -e visible false"):
        sh("am broadcast -a com.android.systemui.demo -e command " + c)
    lib = os.path.join(MEDIA, "Videos")
    for d in os.listdir(lib):
        sh("mkdir -p '/sdcard/Movies/%s'" % d)
        for f in os.listdir(os.path.join(lib, d)):
            adb("push", os.path.join(lib, d, f), "/sdcard/Movies/%s/%s" % (d, f), check=True)
    for f in os.listdir(os.path.join(MEDIA, "Downloads")):
        adb("push", os.path.join(MEDIA, "Downloads", f), "/sdcard/Download/" + f, check=True)
    want = {f for _, _, fs in os.walk(lib) for f in fs if f.endswith((".mp4", ".mkv"))}
    for _ in range(4):  # Android sometimes passes over a file the first time
        scan()
        if not want - set(ids()): break
        print("not listed yet:", want - set(ids()))
    print("\n".join(sorted(ids())), flush=True)


def upgrade():
    if not OLD: return
    adb("install", "-r", OLD, check=True, timeout=180)
    allow_reading()
    sh("am start -W -n %s/.MainActivity" % PKG); time.sleep(5)
    press("كل الفيديوهات")
    b = seek_out(MOON, last=True); tap(b, hold=True) if b else None; press("ضيف لقايمة تشغيل")
    if find("قايمة جديدة", wait=2): press("قايمة جديدة")
    press("اعملها" if find("اعملها", wait=2, exact=True) else "اعمل", exact=True)
    press(MOON, last=True); time.sleep(9); sh("input keyevent 4"); time.sleep(4); sh("am force-stop " + PKG); time.sleep(1)
    before = sh("cat /data/data/%s/shared_prefs/owlvid.xml" % PKG)
    open(os.path.join(OUT, "before.xml"), "w").write(before)
    check("the old version has a list and a place to go back to", "lists" in before and "pos:" in before)
    r = adb("install", "-r", APK, timeout=180)
    check("installs over the version he has", "Success" in r, r[-160:])
    after = sh("cat /data/data/%s/shared_prefs/owlvid.xml" % PKG)
    keep = lambda x: sorted(l for l in x.split("\n") if re.search(r'"(lists|pos:|last\.)', l))
    check("his things are still there", keep(before) == keep(after) and len(keep(before)) > 2, str([x for x in keep(before) if x not in keep(after)])[:300])
    home(); shot("00-after-upgrade")
    check("the update does not ask for the videos again", not find("هل تريد", wait=2) and not find("هل توافق", wait=1))
    check("he can go on from where he stopped", bool(find("كمّل المشاهدة")))
    press("قوايم التشغيل", exact=True)
    check("his list is there", bool(find("قايمة 1")))
    check("the app is still in Arabic after the update", setting("lang") != "en")


def install():
    if not OLD: adb("install", "-r", APK, check=True, timeout=180)
    v = sh("dumpsys package " + PKG)
    check("the version installed", "versionName=2" in v, " ".join(re.findall(r"version(?:Name|Code)=\S+", v)[:2]))
    if not OLD:
        sh("logcat -c; am start -n %s/.MainActivity" % PKG); time.sleep(6); shot("01-permission")
        for w in ("عدم السماح", "رفض"):  # first no: the app's own first page, with the other language on it
            b = find(w, wait=2, exact=True)
            if b: tap(b); break
        time.sleep(1); shot("01-first"); press("English", exact=True); time.sleep(.6); shot("01-first-english")
        check("the first page has English one tap away", bool(find("Allow access", wait=3, exact=True)))
        press("العربية", exact=True); press("اسمح بالوصول", exact=True); time.sleep(1.5)
        for w in ("السماح بالكل", "السماح", "سماح"):
            b = find(w, wait=2, exact=True)
            if b: tap(b); break
        time.sleep(3); check("allowing opens the library", bool(find("أفلام", wait=6)))
        sh("am force-stop " + PKG)
    allow_reading()


def opening():
    sh("am force-stop " + PKG)
    sh("am start -n %s/.MainActivity" % PKG)
    for i in range(7): shot("02-opening-%d" % i)
    time.sleep(3); shot("03-folders")


def library():
    home("المجلدات")
    check("folders", bool(find("تجارب الصيغ")))
    press("كل الفيديوهات", exact=True); time.sleep(3); shot("04-all")
    check("a code file is not taken for a video", not find("code", wait=1, exact=True))
    press("الترتيب والشكل"); shot("05-view-sheet"); press("شبكة صور"); time.sleep(3); shot("06-grid")
    press("الترتيب والشكل"); press("صفوف"); time.sleep(1)
    w, h = size()
    x, z = (.85, .2) if EN else (.2, .85)  # the pages follow the language
    sh("input swipe %d %d %d %d 250" % (w * x, h * .6, w * z, h * .6)); time.sleep(1.5); shot("07-series")
    check("sliding moves to the series", bool(find(SHOW)))
    check("episodes are counted", bool(find("4 حلقات", wait=2)))
    press(SHOW, exact=True); time.sleep(1.5); arrow(shot("08-episodes"), "left" if EN else "right")
    e = [find("الحلقة %d" % n, exact=True) for n in (1, 2, 3, 10)]
    check("episodes in order", all(e) and [x[1] for x in e] == sorted(x[1] for x in e))
    b = find("الحلقة 2", exact=True)
    if b:
        y = (b[1] + b[3]) // 2
        sh("input swipe %d %d %d %d 400" % (w * .3, y, w * .85, y)); time.sleep(1.5)
        check("sliding a row marks it as seen", bool(find("اتشاف", wait=3)))
        shot("09-seen")
    back()


def video_sheet():
    home("كل الفيديوهات")
    sheet_of(MOON); time.sleep(1); shot("10-video-sheet")
    check("the video's sheet", bool(find("استخرج الصوت MP3")) and bool(find("ابعته لحد", wait=2)))
    press("ضيف لقايمة تشغيل")
    if find("قايمة جديدة", wait=3, exact=True): press("قايمة جديدة", exact=True)
    time.sleep(1); shot("11-new-list"); press("اعملها", exact=True)
    for v in ("تسجيل دش", SUNSET):
        home("كل الفيديوهات"); sheet_of(v); press("ضيف لقايمة تشغيل"); press("قايمة %d" % (2 if OLD else 1), exact=True)
    press("قوايم التشغيل", exact=True) if find("قوايم التشغيل", wait=2, exact=True) else home("قوايم التشغيل")
    shot("12-lists"); press("قايمة %d" % (2 if OLD else 1), exact=True); time.sleep(1); shot("13-list")
    y = lambda t: find(t, last=True)[1]
    a = y(MOON), y("تسجيل دش")
    hs = sorted(b for t, d, p, b in nodes() if d == tr("امسك وحرّك"))
    hs.sort(key=lambda b: b[1])
    if len(hs) >= 2:
        x = (hs[0][0] + hs[0][2]) // 2
        sh("input swipe %d %d %d %d 1500" % (x, (hs[0][1] + hs[0][3]) // 2, x, (hs[1][1] + hs[1][3]) // 2 + 60)); time.sleep(1.5)
        check("dragging a row changes the order", a[0] < a[1] and y(MOON) > y("تسجيل دش")); shot("14-list-moved")
    else: check("the handles in a list", False)


def formats():
    names = [n for n in ids() if any(k in n for k in ("AV1", "HEVC", "فلاش", "4K", "ويندوز", "XviD", "النت", "تسجيل دش", "الحلقة 1.", MOON))]
    for n in sorted(names):
        play(n, 4.5)
        move, im = moving()
        light, var = picture(im)
        s = media()
        err = find("مش قادر أشغّل", wait=1) if s[0] != 3 else None
        ok = s[0] == 3 and var > 6 and move > .25 and not err
        check("plays " + n, ok, "state %s, light %.0f, detail %.0f, movement %.1f" % (s[0], light, var, move))
        shot("20-" + re.sub(r"[^A-Za-z0-9]+", "", n.split(".")[-1]) + ("-av1" if "AV1" in n else "-hevc" if "HEVC" in n else ""), im)
    play("ملف بايظ", 5); shot("21-broken")
    check("a broken file says so", bool(find("مش قادر أشغّل")))


def player():
    play(MOON, 5)
    check("sound comes out", sounding())
    w, h = size()
    held("30-brightness", int(w * .25), int(h * .75), int(w * .25), int(h * .4))
    held("31-volume", int(w * .75), int(h * .75), int(w * .75), int(h * .4))
    held("32-slide-seek", int(w * .4), int(h * .5), int(w * .65), int(h * .5))
    held("33-night-eye", int(w * .25), int(h * .15), int(w * .25), int(h * .9), 3.0)
    held("34-reset", int(w * .25), int(h * .85), int(w * .25), int(h * .2))
    held("35-boost", int(w * .5), int(h * .45), int(w * .5) + 2, int(h * .45), 1.6, 2600)
    x, y = int(w * .85), int(h * .5)
    a = media()[1]
    subprocess.run(["adb", "shell", "input tap %d %d; input tap %d %d; input tap %d %d" % (x, y, x, y, x, y)]); shot("36-double-tap"); time.sleep(1.5)
    pause(); arrow(shot("37-player"), "left")  # the player is laid out from the left in both
    b = find("حط علامة", exact=True)
    if b: tap(b); time.sleep(1.4)
    press("المزيد", exact=True); time.sleep(.8); shot("38-more")
    press("العلامات", exact=True); time.sleep(.8); shot("39-marks"); check("the mark is kept", bool(find("علاماتك"))); back()
    bar = seek_bar()
    if bar:
        y = (bar[1] + bar[3]) // 2
        im = held("40-preview", bar[0] + 60, y, int(bar[0] + (bar[2] - bar[0]) * .6), y, 2.6, 3400)


def seek_bar():
    n = [b for t, d, p, b in nodes() if d.startswith(tr("شريط الوقت"))]
    if n: return n[0]
    a, z = [b for t, d, p, b in nodes() if re.fullmatch(r"\d\d:\d\d", t)][:2] if len([1 for t, d, p, b in nodes() if re.fullmatch(r"\d\d:\d\d", t)]) >= 2 else (None, None)
    return [a[2], a[1] - 20, z[0], a[3] + 20] if a else None


def more():
    w, h = size(); sh("input swipe %d %d %d %d 300" % (w * .86, h * .75, w * .86, h * .25)); time.sleep(1)


def tracks():
    play("الحلقة 1.", 5); pause()
    press("الترجمة", exact=True); time.sleep(1); shot("41-subtitles")
    check("the file's own subtitles are listed", bool(find("عربي", wait=3)) and bool(find("إنجليزي", wait=3)))
    w, h = size(); sh("input swipe %d %d %d %d 400" % (w * .86, h * .72, w * .86, h * .3)); time.sleep(1)
    press("إنجليزي", last=True); time.sleep(1); back() if find("من غير ترجمة", wait=1) else None; resume(); time.sleep(3); shot("42-two-subtitles"); pause(); shot("42b-two-subtitles-buttons")
    press("المزيد", exact=True); press("لغة الصوت", exact=True); time.sleep(1); shot("43-audio-tracks"); back()
    press("المزيد", exact=True); press("الصوت والصورة", exact=True); time.sleep(1); shot("44-av"); back()
    press("سرعة التشغيل", exact=True); time.sleep(1); shot("45-speed"); back()
    press("المزيد", exact=True); more(); press("طريقة التشغيل"); time.sleep(1); shot("46-engine"); back()
    press("المزيد", exact=True); more(); more(); press("معلومات الفيديو"); time.sleep(1); shot("47-info"); back()


def night():
    play(MOON, 4); pause(); press("المزيد", exact=True); press("صوت الليل", exact=True); time.sleep(.3); shot("48-night-sound"); resume()
    time.sleep(2); check("still sounding with night sound", media()[0] == 3 and sounding())
    pause(); press("المزيد", exact=True); press("صوت الليل", exact=True)


def sleep_timer():
    play(MOON, 4); pause(); press("المزيد", exact=True); press("مؤقت النوم", exact=True); time.sleep(.8); shot("49-sleep")
    press("10 دقيقة", exact=True); time.sleep(1.2); check("the timer shows", bool(find("09:5", wait=4))); shot("50-sleep-on")


def next_episode():
    play("الحلقة 1.", 4)  # alone: nothing comes after it
    home("المسلسلات"); press("شغّل الحلقة", wait=5) if find("شغّل الحلقة", wait=2) else press("كمّل الحلقة", wait=5)
    w, h = size(); pause(); bar = seek_bar()
    if not check("the time bar", bool(bar)): return
    t = [t for t, d, p, b in nodes() if re.fullmatch(r"\d\d:\d\d", t)]
    sh("input tap %d %d" % (bar[2] - max(6, (bar[2] - bar[0]) // 45), (bar[1] + bar[3]) // 2)); time.sleep(1); resume()
    for _ in range(12):
        time.sleep(1)
        if media()[0] != 3: break
    shot("51-next-card")
    time.sleep(7); s = media(); pause()
    check("the next episode starts by itself", s[0] == 3 and bool(find("الحلقة", wait=3)), "state %s" % s[0]); shot("52-next-playing")


def clip():
    play(MOON, 6); pause(); press("قص مقطع", exact=True); time.sleep(1.2); shot("53-clip")
    press("احفظه فيديو", exact=True); ok = find("تمام، اتحفظ", wait=60); shot("54-clip-saved")
    f = sh("ls -l /sdcard/Movies/OWLVID/").strip()
    check("the clip is saved", bool(ok) and (".mp4" in f or ".mkv" in f), f[-120:])
    adb("pull", "/sdcard/Movies/OWLVID", os.path.join(OUT, "clip"))
    back()


def snapshot():
    play(MOON, 5); pause(); press("المزيد", exact=True); press("صورة من الفيديو", exact=True); time.sleep(3)
    f = sh("ls -l /sdcard/Pictures/OWLVID/").strip(); check("a picture from the video is saved", ".png" in f, f[-120:])
    adb("pull", "/sdcard/Pictures/OWLVID", os.path.join(OUT, "picture"))


def mp3():
    home("كل الفيديوهات"); sheet_of(MOON); press("استخرج الصوت MP3")
    ok = find("تمام، اتحفظ", wait=120); shot("55-mp3")
    f = sh("ls -l /sdcard/Music/OWLVID/").strip(); check("MP3 is saved", bool(ok) and ".mp3" in f, f[-120:])
    adb("pull", "/sdcard/Music/OWLVID", os.path.join(OUT, "mp3"))


def notification():
    play(MOON, 5); sh("input keyevent 3"); time.sleep(4)
    a = media(); snd = sounding()
    check("sound goes on after leaving", a[0] == 3 and snd, "state %s, sound on: %s" % (a[0], snd))
    sh("cmd statusbar expand-notifications"); time.sleep(3); shot("56-notification")
    check("the notification shows the video's name", MOON in sh("dumpsys notification --noredact") + sh("dumpsys media_session"))
    w, h = size(); sh("input tap %d %d" % (int(w * .80), int(h * .305))); time.sleep(5); im = shot("57-back")
    check("tapping it returns to the player", "PlayerActivity" in top(), top()[:160])
    check("the picture is back and still playing", media()[0] == 3 and picture(im)[1] > 5, "state %s" % media()[0])


def lock_screen():
    play(MOON, 5); sh("svc power stayon false; input keyevent 223"); time.sleep(5)
    check("sound goes on with the screen locked", media()[0] == 3 and sounding(), "state %s" % media()[0])
    sh("input keyevent 224"); time.sleep(2); shot("58-lock-screen"); sh("wm dismiss-keyguard; svc power stayon true"); time.sleep(3)
    check("the picture is back after unlocking", picture(shot("59-unlocked"))[1] > 5)


def pip():
    play(MOON, 5); pause(); resume(); w, h = size(); sh("input tap %d %d" % (w // 2, int(h * .28)))
    pause(); b = find("صورة داخل صورة", exact=True); resume()
    if not check("the small window's button", bool(b)): return
    sh("input tap %d %d" % (w // 2, int(h * .28))); time.sleep(.7); tap(b); time.sleep(4); shot("60-pip")
    if not pinned(): pause(); tap(b); time.sleep(3)
    check("picture in picture opens", pinned())
    sh("svc power stayon false; input keyevent 223"); time.sleep(6)
    check("locking during picture in picture keeps the app", PKG in sh("dumpsys activity activities"))
    sh("input keyevent 224; wm dismiss-keyguard; svc power stayon true"); time.sleep(4); shot("61-pip-after")
    check("the small window is still there after unlocking", pinned())


def open_settings():
    home(); press("المزيد", exact=True); press("الإعدادات", exact=True); time.sleep(1.2)


def setting(name):
    m = re.search(r'name="%s"(?: value="([^"]*)"|>([^<]*))' % re.escape(name), prefs())
    return (m.group(1) or m.group(2)) if m else None


def down(n=1):
    w, h = size()
    for _ in range(n): sh("input swipe %d %d %d %d 500" % (w // 2, h * .8, w // 2, h * .35)); time.sleep(.9)


def settings():
    """Every setting on its page does what it says, and is still so after closing."""
    play(MOON, 9); sh("input keyevent 4"); time.sleep(3)
    open_settings(); arrow(shot("140-settings"), "right"); down(); shot("141-settings"); down(); shot("142-settings"); down(); shot("143-settings")
    check("the settings page", (SDK < 30 or bool(find("سلة المحذوفات", wait=2))) and bool(find("عن OWLVID", wait=1)))
    open_settings(); press("شكل الفيديوهات في المكتبة"); time.sleep(.6); shot("144-settings-view"); press("شبكة صور", exact=True)
    check("the page shows the new choice", bool(find("شبكة صور", wait=3, exact=True)) and setting("grid") == "true", str(setting("grid")))
    press("الترتيب", exact=True); press("الاسم", exact=True); back(); time.sleep(1.5); press("كل الفيديوهات", exact=True); time.sleep(2); shot("145-grid-by-name")
    check("sorting from the settings", setting("sort") == "1", str(setting("sort")))
    open_settings(); press("شكل الفيديوهات في المكتبة"); press("صفوف", exact=True); press("الترتيب", exact=True); press("الأحدث", exact=True)
    press("المعادل وصوت الليل والسطوع والألوان", exact=True); time.sleep(.6); shot("146-settings-sound"); press("صوت الليل", exact=True); time.sleep(.6); back(); time.sleep(.6)
    check("sound is kept, and the page says it changed", setting("av.night") == "true" and bool(find("متغيّرين عن أصلهم", wait=3)))
    press("المعادل وصوت الليل والسطوع والألوان", exact=True); b = seek_out("رجّع الصوت والصورة لأصلهم", exact=True); tap(b) if b else None; time.sleep(1)
    check("back to how they were", setting("av.night") == "false" and bool(find("زي أصلهم", wait=3, exact=True)))
    b = seek_out("خلفية سودا ورا الكلام", exact=True); tap(b) if b else None; shot("147-subtitle-box"); check("the subtitles' background", setting("sub.box") == "true")
    tap(b) if b else None
    open_settings(); b = seek_out("طريقة التشغيل", exact=True); tap(b); time.sleep(.6); shot("148-settings-engine"); press("بالمعالج", exact=True); check("the way of playing", setting("hw") == "false")
    play(MOON, 6, True); m, im = moving(); check("it plays that way", media()[0] == 3 and m > .25); time.sleep(4); sh("input keyevent 4"); time.sleep(3)
    open_settings(); b = seek_out("طريقة التشغيل", exact=True); tap(b); press("تلقائي", exact=True)
    press("كمّل كل فيديو من آخر مكان وقفت عنده", exact=True); check("going on is off", setting("resume") == "false")
    home("كل الفيديوهات"); w, h = size(); sh("input swipe %d %d %d %d 500" % (w // 2, h * .7, w // 2, h * .35)); time.sleep(1)  # past "go on watching", which always goes on
    b = seek_out(MOON, exact=True, last=True); tap(b); time.sleep(3.5); a = media()[1]
    check("a video starts from its beginning when it is off", media()[0] == 3 and a < 7500, "at %s" % a); time.sleep(5); sh("input keyevent 4"); time.sleep(3)
    home("كل الفيديوهات"); sheet_of(MOON); press("كمّل من"); time.sleep(3); b = media()[1]; check("and still goes on when asked to", b > 8000, "at %s" % b)
    sh("input keyevent 4"); time.sleep(2); open_settings(); press("كمّل كل فيديو من آخر مكان وقفت عنده", exact=True); check("and on again", setting("resume") == "true")
    sh("settings put system accelerometer_rotation 0; settings put system user_rotation 1"); time.sleep(3); shot("149-settings-wide")
    check("the page turns with the phone", bool(find("الإعدادات", wait=4, exact=True))); sh("settings put system user_rotation 0; settings put system accelerometer_rotation 1"); time.sleep(2)


def english():
    """The whole app in English. Every step after this one reads it in English, and no Arabic of the app's own may be left."""
    global EN, DATA
    names = {SHOW}
    for f in paths():
        names |= {x[:x.rfind(".")] if i == len(f.split("/")) - 1 and "." in x else x for i, x in enumerate(f.split("/")) if re.search("[\u0600-\u06ff]", x)}
    DATA = sorted(names, key=len, reverse=True)
    play(MOON, 5); pause(); sh("input keyevent 3"); time.sleep(1)
    sh("am start -n %s/.MainActivity" % PKG); time.sleep(3)
    open_settings(); x = find("English", exact=True)[0]; a = find("رجوع", exact=True)[0]; press("English", exact=True); EN = True; time.sleep(1.5); arrow(shot("150-settings"), "left"); b = find("رجوع", exact=True)[0]
    check("the page changes at once and turns around", bool(find("الإعدادات", wait=3, exact=True)) and a > size()[0] // 2 > b, "back button at %s, then %s" % (a, b))
    down(); shot("151-settings"); down(); shot("152-settings"); down(); shot("153-settings"); back(); time.sleep(1.5); shot("154-library")
    check("and the library behind it", bool(find("المجلدات", wait=4, exact=True)) and bool(find("المزيد", exact=True, wait=2)))
    home(); check("still English after closing", bool(find("المجلدات", wait=5, exact=True)) and setting("lang") == "en")
    press("المزيد", exact=True); time.sleep(.6); shot("155-more"); back()
    w, h = size(); a = find("كل الفيديوهات", exact=True); sh("input swipe %d %d %d %d 250" % (w * .85, h * .6, w * .2, h * .6)); time.sleep(1.5); shot("156-slid")
    press("كل الفيديوهات", exact=True); sheet_of(MOON); b = seek_out("التفاصيل", exact=True); tap(b); time.sleep(1); shot("157-details"); back()
    sheet_of(MOON); press("غيّر الاسم", exact=True); time.sleep(1); shot("158-rename"); back(2); time.sleep(1)
    if SDK >= 30: sh("appops set %s MANAGE_EXTERNAL_STORAGE allow" % PKG)
    home("كل الفيديوهات"); sheet_of(MOON); press("انقله", exact=True); time.sleep(2); shot("159-places"); back()
    sheet_of(SUNSET); press("امسحه", exact=True); time.sleep(1); shot("160-delete"); press("امسح" if SDK >= 30 else "سيبه", exact=True); time.sleep(1.5); shot("161-deleted"); time.sleep(3)
    if SDK >= 30:
        home(); press("المزيد", exact=True); press("سلة المحذوفات", exact=True); time.sleep(1.5); shot("162-bin"); press("رجّع الكل" if find("رجّع الكل", wait=1, exact=True) else SUNSET); time.sleep(.8)
        if find("رجّعه مكانه", wait=1, exact=True): press("رجّعه مكانه", exact=True)
        time.sleep(3); check("the bin in English gives it back", SUNSET + ".mp4" in ids())
    if any("بايظ" in n for n in list(paths()) + list(ids())): play("ملف بايظ", 5); shot("163-broken")
    play(MOON, 5); sh("input keyevent 3"); time.sleep(3); sh("cmd statusbar expand-notifications"); time.sleep(3); shot("164-notification")
    n = sh("dumpsys notification --noredact"); check("the notification is in English", "Playing in the background" in n and "Background playback" in n); sh("cmd statusbar collapse")


def arabic_again():
    """The last one: no Arabic was left on the English screens, and going back is one tap."""
    global EN
    check("nothing of the app's own is left in Arabic", not LEFT, str(sorted(set(LEFT)))[:600])
    open_settings(); press("العربية", exact=True); EN = False; time.sleep(1.2); arrow(shot("170-arabic-again"), "right")
    check("back to Arabic", bool(find("الإعدادات", wait=3, exact=True)) and setting("lang") == "ar"); home(); check("and it stays", bool(find("المجلدات", wait=5, exact=True)))


def about():
    home(); press("المزيد", exact=True); time.sleep(.8); shot("62-library-more"); press("عن OWLVID"); time.sleep(1.6); shot("63-about")
    b = seek_out("رخص المكتبات المستخدمة"); check("the licenses", bool(b)); tap(b) if b else None; time.sleep(1.2); shot("64-licenses"); back(2)
    sh("input keyevent 3"); time.sleep(1); sh("input swipe 540 1900 540 500 300"); time.sleep(2); shot("65-app-icon")


def gallery():
    """the pages with something in them, for the pictures"""
    sh("rm '%s'" % next((n for n in paths() if "بايظ" in n), "/sdcard/none")); scan()
    play(MOON, 14)
    for n in (SUNSET, "الحلقة 2.", "صباح"): play(n, 11, True)
    for i, tab in enumerate(("كل الفيديوهات", "المجلدات", "المسلسلات", "قوايم التشغيل")): home(tab); time.sleep(3); shot("%d-gallery" % (70 + i))
    home("كل الفيديوهات"); sheet_of(MOON); time.sleep(1); shot("74-gallery"); check("going on is offered", bool(find("كمّل من", wait=3)))
    if SDK >= 30: sh("appops set %s MANAGE_EXTERNAL_STORAGE allow" % PKG)
    press("انقله", exact=True); time.sleep(2); shot("75-gallery"); back()
    home("كل الفيديوهات"); press("المزيد", exact=True); press("اختار أكتر من فيديو", exact=True); time.sleep(1)
    for b in [b for t, d, p, b in nodes() if t.startswith(("المسلسل - ", "مطر", "غروب", "صباح", "من النت", "تسجيل", MOON)) and size()[1] * .2 < b[1] and b[3] < size()[1] * .8][:3]: tap(b)
    time.sleep(1); shot("76-gallery"); back()


# ---------- the files themselves ----------

FILMS = "/storage/emulated/0/Movies/أفلام/"


def sheet_of(name):
    b = seek_out(name, last=True, exact=True)
    if b: tap(b, hold=True)
    time.sleep(1.5)
    b = find("خيارات الفيديو", wait=1, exact=True)  # it was held in "go on watching"
    if b: tap(b); time.sleep(1)
    return bool(b)


def yes():
    b = find("السماح", wait=5, exact=True) or find("سماح", wait=2, exact=True)
    tap(b) if b else check("Android's own question", False)
    time.sleep(2.5)


def files_ask():
    """Without the special permission: Android itself asks about each file."""
    sh("appops set %s MANAGE_EXTERNAL_STORAGE default" % PKG)
    f, was = FILMS + MOON + ".mp4", ids()
    home("كل الفيديوهات"); sheet_of(MOON); shot("80-file-sheet")
    press("غيّر الاسم", exact=True); write("Moon night"); shot("81-rename"); press("احفظ الاسم", exact=True); time.sleep(1.5); shot("82-android-asks")
    yes(); shot("83-renamed")
    check("rename, with Android asking", there(FILMS + "Moon night.mp4") and not there(f), sh("ls " + FILMS))
    press("رجّعه", exact=True); yes(); check("the old name comes back", there(f) and not there(FILMS + "Moon night.mp4"))
    time.sleep(3); sheet_of(MOON); press("امسحه", exact=True); time.sleep(1.5); shot("84-android-asks-delete"); yes(); shot("85-deleted")
    check("delete goes to the bin", not there(f) and MOON + ".mp4" not in ids())
    press("رجّعه", exact=True); yes(); check("and comes back from the bar", there(f))
    time.sleep(3); sheet_of(MOON); press("امسحه", exact=True); time.sleep(1.5); yes(); time.sleep(5)
    press("المزيد", exact=True); time.sleep(.8); shot("86-more"); press("سلة المحذوفات", exact=True); time.sleep(1.5); shot("87-bin")
    press(MOON); time.sleep(.8); shot("88-bin-item"); press("رجّعه مكانه", exact=True); yes()
    check("and comes back from the bin", there(f) and ids().get(MOON + ".mp4") == was.get(MOON + ".mp4"))
    sheet_of(MOON); press("انقله", exact=True); shot("89-permission-sheet"); press("افتح الشاشة", exact=True); time.sleep(3); shot("90-permission-screen")
    b = find("السماح", wait=4)
    if b: tap(b, wait=1.5)
    back(); time.sleep(2); shot("91-places")
    check("the move goes on after allowing", bool(find("انقله لفين؟", wait=5)))
    back()


def files():
    """With it, or on older Android: everything is done by the app."""
    final = SDK < 30
    if not final: sh("appops set %s MANAGE_EXTERNAL_STORAGE allow" % PKG)
    f = FILMS + MOON + ".mp4"
    play(MOON, 9); sh("input keyevent 4"); time.sleep(4)
    home("كل الفيديوهات"); sheet_of(MOON); press("ضيف لقايمة تشغيل", exact=True)
    if find("قايمة جديدة", wait=2, exact=True): press("قايمة جديدة", exact=True)
    press("اعملها", exact=True); time.sleep(1.5)
    i = ids()[MOON + ".mp4"]; place = lambda: re.findall(r'"pos:content://media/external/video/media/(\d+)" value="(\d+)"', prefs())
    pos = dict(place()).get(i); check("there is a place to keep", bool(pos), "%s %s %s" % (place(), sh("id")[:60], prefs()[:200]))
    # name
    sheet_of(MOON); press("غيّر الاسم", exact=True); write("Moon night"); press("احفظ الاسم", exact=True); time.sleep(3); shot("100-renamed")
    n = FILMS + "Moon night"
    check("rename", there(n + ".mp4") and not there(f), sh("ls " + FILMS))
    check("its subtitles are renamed with it", there(n + ".srt") and not there(FILMS + MOON + ".srt"))
    j = paths().get(n + ".mp4")
    check("the place is kept after renaming", dict(place()).get(j) == pos, "%s %s %s" % (j, pos, place()))
    lists = lambda: "".join(re.findall(r'name="lists">([^<]*)', prefs())); check("the playlist follows the new name", "Moon night" in lists() and MOON not in lists(), lists()[:300])
    # a name that is taken
    sh("cp '%s.mp4' '%sTaken.mp4'" % (n, FILMS)); taken = md5(FILMS + "Taken.mp4"); scan(); home("كل الفيديوهات")
    sheet_of("Moon night"); press("غيّر الاسم", exact=True); write("Taken"); press("احفظ الاسم", exact=True); time.sleep(1.5); shot("101-taken")
    check("a taken name is refused", bool(find("فيه فيديو تاني بالاسم ده في نفس المجلد", wait=3)) and there(n + ".mp4") and md5(FILMS + "Taken.mp4") == taken)
    back(2); time.sleep(1)
    # move to a new folder, then back
    home("كل الفيديوهات"); sheet_of("Moon night"); press("انقله", exact=True); time.sleep(2); shot("102-places"); press("مجلد جديد", exact=True); write("Trips"); shot("103-new-folder")
    press("اعمله وكمّل", exact=True); time.sleep(1.2); undo = find("رجّعه", exact=True); shot("104-moved")
    t = "/storage/emulated/0/Movies/Trips/Moon night"
    check("move to a new folder, subtitles too", there(t + ".mp4") and there(t + ".srt") and not there(n + ".mp4") and not there(n + ".srt"))
    check("the place is kept after moving", dict(place()).get(paths().get(t + ".mp4")) == pos)
    tap(undo) if undo else check("the undo bar", False); time.sleep(6); check("undo brings it back", there(n + ".mp4") and there(n + ".srt") and not there(t + ".mp4"), sh("ls " + FILMS + " /sdcard/Movies/Trips"))
    # several at once
    home(); press("المزيد", exact=True); press("اختار أكتر من فيديو", exact=True); time.sleep(1); shot("105-pick")
    for v in ("Taken", "Moon night"):
        b = seek_out(v, last=True); w, h = size()
        if b[3] > h * .78:  # behind the bar of buttons
            sh("input swipe %d %d %d %d 500" % (w // 2, h * .7, w // 2, h * .4)); time.sleep(1); b = find(v, last=True)
        tap(b)
    shot("106-picked"); check("two are picked", bool(find("اخترت فيديوهين", wait=2)))
    press("نسخ", exact=True); time.sleep(2); b = seek_out("Trips", exact=True); tap(b) if b else None; time.sleep(6); shot("107-copied")
    check("copy several", there(t + ".mp4") and there(n + ".mp4") and there(FILMS + "Taken.mp4") and md5(t + ".mp4") == md5(n + ".mp4") == md5("/sdcard/Movies/Trips/Taken.mp4"))
    # the same name again
    home("كل الفيديوهات"); sheet_of("Taken"); press("انسخه", exact=True); time.sleep(2); b = seek_out("Trips", exact=True); tap(b) if b else None; time.sleep(5)
    check("a copy never replaces a file", there("/sdcard/Movies/Trips/Taken (2).mp4") and there("/sdcard/Movies/Trips/Taken.mp4"), sh("ls /sdcard/Movies/Trips"))
    # delete
    home("كل الفيديوهات"); sheet_of("Taken (2)"); press("امسحه", exact=True); time.sleep(1); shot("108-delete")
    check("deleting says what happens", bool(find("المسح هنا نهائي، ومش هينفع يرجع تاني." if final else "هيروح سلة المحذوفات. تقدر ترجّعه منها خلال 30 يوم، وبعدها بيتمسح نهائي.", wait=3)))
    press("امسح نهائي" if final else "امسح", exact=True); time.sleep(1.2); undo = None if final else find("رجّعه", exact=True); shot("109-deleted")
    check("delete", not there("/sdcard/Movies/Trips/Taken (2).mp4") and "Taken (2).mp4" not in ids())
    if not final:
        tap(undo) if undo else check("the undo bar", False); time.sleep(3); check("undo a delete", there("/sdcard/Movies/Trips/Taken (2).mp4"))
        home(); press("المزيد", exact=True); press("اختار أكتر من فيديو", exact=True)
        b = seek_out("Taken (2)", last=True); tap(b); press("مسح", exact=True); press("امسح", exact=True); time.sleep(4)
        home(); press("المزيد", exact=True); press("سلة المحذوفات", exact=True); time.sleep(1.5); press("فضّي السلة", exact=True); time.sleep(1); shot("110-empty-bin")
        press("امسح نهائي", exact=True); time.sleep(3); check("emptying the bin", "Taken (2)" not in sh("ls -a /sdcard/Movies/Trips"))
    press("كل الفيديوهات", exact=True)


def files_playing():
    """The file is changed while it plays."""
    if SDK >= 30: sh("appops set %s MANAGE_EXTERNAL_STORAGE allow" % PKG)
    def buttons():  # they hide by themselves
        for _ in range(5):
            b = find("المزيد", wait=1, exact=True)
            if b: return b
            w, h = size(); sh("input tap %d %d" % (w // 4, h // 3)); time.sleep(.4)
    def menu(what):
        pause(); b = buttons()
        if b: tap(b)
        more(); more(); press("الاسم والمكان"); time.sleep(1); shot("120-playing-sheet"); press(what, exact=True); time.sleep(1)
    play(FILMS + "Taken.mp4", 5); menu("غيّر الاسم"); write("Playing"); shot("121-playing-rename"); press("احفظ", exact=True); time.sleep(3); resume(); time.sleep(2)
    a = media()[1]; m, im = moving(); shot("122-playing-renamed", im)
    check("goes on after renaming", media()[0] == 3 and m > .2, "state %s movement %.2f" % (media()[0], m)); pause(); buttons(); check("the player shows the new name", bool(find("Playing", wait=4)))
    menu("انقله"); time.sleep(1); shot("123-playing-places"); b = seek_out("Trips", exact=True); tap(b) if b else None; time.sleep(4); resume(); time.sleep(2); m, im = moving()
    check("goes on after moving", media()[0] == 3 and m > .2 and there("/sdcard/Movies/Trips/Playing.mp4"), "state %s movement %.2f" % (media()[0], m))
    menu("امسحه"); press("امسح نهائي" if SDK < 30 else "امسح", exact=True); time.sleep(3)
    check("deleting it closes the player", "PlayerActivity" not in top() and not there("/sdcard/Movies/Trips/Playing.mp4"), top()[:120])


def files_card():
    """To a memory card and back: another disk, so it is a real copy that is read again before the first one goes."""
    if SDK >= 30: sh("appops set %s MANAGE_EXTERNAL_STORAGE allow" % PKG)
    cards = lambda: [l.split() for l in sh("sm list-volumes public").split("\n") if "mounted" in l]
    vol, disk = cards(), ""
    if not vol:
        sh("sm set-virtual-disk true")
        for _ in range(8):
            time.sleep(3); disk = (sh("sm list-disks").split() or [""])[0]
            if disk: break
        sh("sm partition %s public" % disk, timeout=120); time.sleep(8); vol = cards()
    if not check("a memory card in the emulator", bool(vol), disk + " " + sh("sm list-volumes all")): return
    card = "/storage/" + vol[0][2]
    if there("/sdcard/Movies/Trips/Moon night.mp4"): sh("rm -rf /sdcard/Movies/Trips"); scan()
    f = FILMS + "Moon night.mp4"
    if not there(f): f = FILMS + MOON + ".mp4"
    name = f.split("/")[-1][:-4]; sub = there(f[:-4] + ".srt"); sum0 = md5(f)
    play(name, 9); sh("input keyevent 4"); time.sleep(4); pos = re.findall(r'"pos:[^"]*/(\d+)" value="(\d+)"', prefs())
    home("كل الفيديوهات"); sheet_of(name); press("انقله", exact=True); time.sleep(2); shot("130-places-card")
    if SDK < 30:
        check("the card is not offered where Android forbids it", not find("كارت الذاكرة", wait=2)); back(); return
    b = find("في كارت الذاكرة", wait=4, exact=True); check("the card is offered", bool(b)); tap(b); write("Card films"); press("اعمله وكمّل", exact=True); time.sleep(8); shot("131-on-card")
    g = card + "/Movies/Card films/" + name + ".mp4"
    check("moved to the card, byte for byte", there(g) and md5(g) == sum0 and not there(f), sh("ls -laR %s/Movies" % card)[-300:])
    check("subtitles went along", there(g[:-4] + ".srt") == sub)
    now = re.findall(r'"pos:[^"]*/(\d+)" value="(\d+)"', prefs())
    check("the place followed to the card", bool(pos) and paths().get(g) in dict(now) and dict(now)[paths()[g]] == dict(pos).get(pos[0][0]), "%s -> %s %s" % (pos, now, paths().get(g)))
    play(name, 5, True); check("plays from the card", media()[0] == 3)
    # stopping, and dying, in the middle of a big one
    sh("cp '%s' /sdcard/Movies/Big.mp4; dd if=/dev/zero bs=1048576 count=800 >> /sdcard/Movies/Big.mp4" % g, timeout=200); scan(); big = md5("/sdcard/Movies/Big.mp4")
    def go():
        home("كل الفيديوهات"); sheet_of("Big"); press("انقله", exact=True); time.sleep(2); b = seek_out("Card films", exact=True); tap(b, wait=0)
    w, h = sorted(size()); go(); sh("sleep .5; for i in 1 2 3 4; do input tap %d %d; done" % (w // 2, h * .925)); b = True  # «وقّف»; looking for it would take longer than the move
    time.sleep(3); left = sh("ls -a '%s/Movies/Card films'" % card)
    check("stopping leaves the video whole where it was", bool(b) and there("/sdcard/Movies/Big.mp4") and md5("/sdcard/Movies/Big.mp4") == big and "Big" not in left and ".part" not in left, left)
    go(); sh("sleep .4; am force-stop " + PKG); left = sh("ls -a '%s/Movies/Card films'" % card); home(); time.sleep(3); after = sh("ls -a '%s/Movies/Card films'" % card)
    check("the app dying in the middle loses nothing", ".part" in left and ".part" not in after and md5("/sdcard/Movies/Big.mp4") == big, left + " / " + after)
    sh("dd if=/dev/zero bs=1048576 count=700 >> /sdcard/Movies/Big.mp4", timeout=200); scan(); go(); time.sleep(3); shot("133-full")
    check("a full card says so", bool(find("المساحة الفاضية هناك مش كفاية", wait=4)) and there("/sdcard/Movies/Big.mp4"))
    press("تمام", exact=True); home("كل الفيديوهات"); sheet_of(name); press("انقله", exact=True); time.sleep(2); b = seek_out("رحلة أسوان", exact=True); tap(b) if b else None; time.sleep(6)
    check("and back to the phone", there("/sdcard/Movies/رحلة أسوان/%s.mp4" % name) and md5("/sdcard/Movies/رحلة أسوان/%s.mp4" % name) == sum0 and not there(g))
    sh("rm /sdcard/Movies/Big.mp4")


STEPS = (setup, upgrade, install, settings, english, opening, library, video_sheet, formats, player, tracks, night, sleep_timer, next_episode,
         clip, snapshot, mp3, notification, lock_screen, pip, files_ask, files, files_playing, files_card, about, gallery, arabic_again)
sh("logcat -G 8M; setprop debug.owlvid v")
for s in STEPS:
    if ONLY and s.__name__ not in ONLY + ["setup", "install"]: continue
    t = time.time()
    try:
        s()
    except Exception as e:  # keep going: every other picture and check still matters
        check(s.__name__, False, repr(e)[:300])
    print("-- %s %.0fs" % (s.__name__, time.time() - t), flush=True)
log = sh("logcat -d -v time", timeout=120)
crash = [l for l in log.split("\n") if ("Fatal signal" in l and "owlvid" in l) or ("AndroidRuntime" in l and PKG in l)]
check("no crash", not crash, " | ".join(crash)[:300])
lines = log.split("\n")
open(os.path.join(OUT, "app.log"), "w").write("\n".join(l for l in lines if re.search(r"owl|mpv|AndroidRuntime|DEBUG|FATAL|AudioTrack|AudioFlinger", l, re.I) and not re.search("AccessibilityNodeInfoDumper|uiautomator|RuntimeInit|Shutting down VM", l))[-400000:])
open(os.path.join(OUT, "report.txt"), "w").write("\n".join(report) + "\n")
sys.exit(1 if failed else 0)
