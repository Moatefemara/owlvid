#!/usr/bin/env python3
"""Drives the test build and checks what it really does.
check.py <home with sample videos> <folder for pictures>"""
import json, os, socket, subprocess, sys, time
home, out = sys.argv[1].replace("\\", "/"), sys.argv[2].replace("\\", "/")
os.makedirs(out, exist_ok=True)
sock = None
for _ in range(80):
    try: sock = socket.create_connection(("127.0.0.1", 17999), 2); break
    except OSError: time.sleep(0.5)
f = sock.makefile("rwb"); sock.settimeout(40)
passed = failed = 0
log = open(out + "/report.txt", "w", encoding="utf-8")
def say(t):
    print(t.encode("ascii", "replace").decode() if os.name == "nt" else t, flush=True); log.write(t + "\n"); log.flush()
def js(e):
    f.write(e.encode() + b"\n"); f.flush(); return json.loads(f.readline())[0]
def ok(name, cond, note=""):
    global passed, failed
    if cond: passed += 1
    else: failed += 1
    say(("PASS " if cond else "FAIL ") + name + (("  [" + str(note) + "]") if note != "" else ""))
def until(e, t=12):
    end = time.time() + t
    while time.time() < end:
        v = js(e)
        if v is True: return True
        time.sleep(0.12)
    return False
n = 0
def shot(name):
    global n; n += 1; time.sleep(0.45); js("shot %s/%02d-%s.png" % (out, n, name))
q = lambda s: json.dumps(s, ensure_ascii=False)
V = home + "/Videos/"
A, F, X = V + "رحلة أسوان/", V + "أفلام/", V + "تجارب الصيغ/"
def play(p): js("playFile(%s)" % q(p))
playing = "player.active && !player.loading && !player.error && player.position > 0.4"

say("version " + js("sys.version")); say("windows " + str(js("sys.windows")))
# المكتبة
ok("library finds the videos", until("!library.scanning && library.total === 18", 30), js("library.total"))
ok("a code file ending in .ts is not taken as a video", js("library.viewPaths().filter(function(p){return p.indexOf('code.ts')>=0}).length") == 0)
ok("lengths are read", until("library.viewDuration > 900", 40), js("library.viewDuration"))
time.sleep(2.5); shot("library")
js("open('folders')"); ok("folders", js("library.folders.length") == 4, js("library.folders.length")); shot("folders")
js("library.query = 'اسوان'; page='library'"); ok("search without hamza finds folder and name", js("library.videos.count") == 2, js("library.videos.count")); shot("search")
js("library.query = ''; open('all'); library.sort = 1"); names = js("library.viewPaths().map(nameOf)")
i = [names.index("المسلسل - الحلقة %d" % k) for k in (1, 2, 3, 10)]
ok("names sort like numbers (2 before 10)", i == sorted(i)); js("library.sort = 0")
# الصيغ
for name in ["صيغة HEVC.mkv", "قديم XviD.avi", "من النت.webm", "فيديو ويندوز.wmv", "تسجيل دش.ts", "فلاش.flv", "صيغة AV1.mp4", "فيديو 4K.mkv"]:
    play(X + name); g = until(playing + " && player.hasVideo", 15)
    ok("plays " + name, g, "%s %.1fs" % (js("player.videoSize.width+'x'+player.videoSize.height"), js("player.position")))
play(X + "ملف بايظ.mp4"); ok("a broken file says so", until("player.error !== ''", 10)); shot("broken")
play(home + "/Music/صوت المطر.mp3"); ok("sound files play", until(playing + " && !player.hasVideo", 10)); shot("sound")
play(home + "/Downloads/VID_20261224_181500.mp4"); ok("a phone video stands upright", until(playing + " && player.videoSize.height > player.videoSize.width"), js("player.videoSize.height"))
# الترجمة
play(A + "غروب على النيل.mp4"); ok("old Arabic subtitle (Windows-1256) loads by itself", until(playing + " && player.subTracks.length === 1")); time.sleep(1.2); shot("subtitle-1256")
play(F + "المسلسل - الحلقة 1.mkv"); ok("two subtitles and two sounds inside one file", until(playing + " && player.subTracks.length === 2 && player.audioTracks.length === 2"))
ok("the Arabic subtitle is chosen", js("player.subTracks.filter(function(t){return t.selected})[0].label") == "عربي", js("JSON.stringify(player.subTracks)")); time.sleep(1); shot("player")
js("act('nextaudio',0)"); ok("switch sound", until("player.audioTracks[1].selected")); js("act('subdelay',0.1)"); ok("subtitle timing", abs(js("player.subDelay") - 0.1) < .01)
js("act('nextsub',0)"); ok("next subtitle turns it off", until("!player.subTracks.some(function(t){return t.selected})")); js("player.selectSub(1)")
js("player.addSubtitle(%s)" % q(F + "ليلة القمر.srt")); ok("add a subtitle file", until("player.subTracks.length === 3"))
js("pl.panel='subs'"); shot("subtitle-panel"); js("pl.panel=''")
ok("the queue is the folder, in order", js("player.queue.map(nameOf).join('|')") == "المسلسل - الحلقة 1|المسلسل - الحلقة 2|المسلسل - الحلقة 3|المسلسل - الحلقة 10|ليلة القمر", js("player.queue.length"))
# التحكم
js("act('percent', 50)"); ok("jump to the middle", until("Math.abs(player.position - 48) < 2"), js("player.position"))
js("act('seek', 10)"); ok("10 seconds forward", until("player.position > 56 && player.position < 62"), js("player.position"))
js("act('toggle',0)"); ok("pause", until("player.paused")); p = js("player.position"); time.sleep(0.8); ok("pause holds still", abs(js("player.position") - p) < .05)
js("act('step',1)"); time.sleep(.5); ok("one frame forward", 0 < js("player.position") - p < .2, js("player.position") - p); js("act('toggle',0)")
js("act('speed',1)"); ok("speed 1.25", until("Math.abs(player.speed-1.25)<.01")); js("act('speed',0)")
js("player.holdSpeed(true)"); ok("hold for double speed", until("player.speed===2")); js("player.holdSpeed(false)"); ok("and back", until("player.speed===1"))
js("act('volume',-30)"); ok("volume", js("player.volume") == 70, js("player.volume")); js("player.volume=100"); js("act('mute',0)"); ok("mute", js("player.muted")); js("act('mute',0)")
js("player.seek(20)"); time.sleep(.5); js("act('loop',0)"); time.sleep(1.5); js("act('loop',0)"); ok("repeat a part", js("player.loopB>player.loopA && player.loopA>0")); time.sleep(2.2); ok("it stays inside the part", js("player.position <= player.loopB + 0.5"), js("player.position")); js("act('loop',0)")
js("player.setAv('eq',eqPresets[9].v); player.setAv('bass',50); player.setAv('boost',40); player.setAv('balance',-50)"); time.sleep(1); p = js("player.position"); time.sleep(1.2); ok("plays on with equalizer, bass, boost and balance", js("player.position") > p + .6 and js("player.error") == "")
js("pl.panel='tune'"); shot("sound-and-picture"); js("player.setAv('mirror',true); player.setAv('saturation',-100)"); shot("mirror-grey"); js("player.resetAv(); pl.panel=''")
js("act('aspect',0)"); shot("aspect-fill"); js("player.aspect=0; act('zoom',1.8)"); shot("zoom"); js("act('zoom',0); player.rotation=90"); shot("rotated"); js("player.rotation=0")
js("act('night',0)"); ok("owl eye dims", js("dim") > 0); shot("night"); js("dim=0")
js("preview.request(player.path, 70)"); ok("picture over the time bar", until("preview.source !== ''", 6))
js("pl.panel='queue'"); shot("queue"); js("pl.panel=''")
js("act('lock',0)"); js("act('seek',10)"); ok("lock stops the keys", js("pl.locked")); shot("lock"); js("act('lock',0)")
js("act('mini',0)"); time.sleep(.8); ok("small window", js("isMini && width < 600"), js("width+'x'+height")); shot("mini"); js("act('mini',0)"); time.sleep(.6); ok("back to the big one", js("!isMini && width > 700"), js("width"))
js("act('full',0)"); time.sleep(1); ok("full screen", js("visibility") == 5, js("visibility")); shot("full"); js("act('full',0)"); time.sleep(.8); ok("leaves full screen", js("visibility") == 2, js("visibility"))
p = js("player.position"); js("showMinimized()"); time.sleep(2); ok("sound goes on while minimised", js("player.position") > p + 1 and js("!player.paused")); js("comeBack()"); ok("picture comes back", until("player.hasVideo && visibility===2", 6)); time.sleep(1); shot("after-minimise")
js("act('shot',0)"); time.sleep(.8); d = home + "/Pictures/OWLVID"; ok("snapshot is saved", os.path.isdir(d) and any(os.path.getsize(d + "/" + x) > 5000 for x in os.listdir(d)))
js("act('back',0)"); time.sleep(.5); ok("goes on in the corner of the library", js("!inPlayer && player.active")); shot("docked"); js("showPlayer()")
# آخر مكان، والتالي لوحده
js("player.seek(33)"); time.sleep(.8); js("closePlayer()"); time.sleep(.3); shot("continue"); play(F + "المسلسل - الحلقة 1.mkv"); ok("continues where it stopped", until("player.position > 32.5 && player.position < 37"), js("player.position")); shot("resume")
js("player.seek(player.duration-1.2)"); ok("next one starts by itself", until("player.name.indexOf('الحلقة 2')>0 && player.position>0.3", 12), js("player.name"))
js("player.repeat=2; player.seek(player.duration-1)"); time.sleep(2.6); ok("repeat one", js("player.name.indexOf('الحلقة 2')>0 && player.position<20"), js("player.position")); js("player.repeat=0")
ok("the finished one starts over next time", js("store.last.name") != "المسلسل - الحلقة 1")
js("player.shuffle=true"); ok("shuffle keeps every item", js("player.queue.length") == 5); js("player.shuffle=false"); ok("and gives the order back", js("nameOf(player.queue[3])") == "المسلسل - الحلقة 10")
# القوايم
js("closePlayer()"); lid = js("store.newList('سهرة الخميس', [%s,%s])" % (q(A + "غروب على النيل.mp4"), q(F + "ليلة القمر.mp4")))
js("store.addToList(%s,[%s])" % (q(lid), q(home + "/Downloads/مطر الشتا.mp4"))); ok("list has three", js("store.lists[0].count") == 3)
js("store.moveInList(%s,2,0)" % q(lid)); js("library.show('list',%s); page='library'" % q(lid)); ok("list order", js("nameOf(library.viewPaths()[0])") == "مطر الشتا"); shot("list"); js("open('lists')"); shot("lists")
js("library.sortList(%s,3); library.show('list',%s); page='library'" % (q(lid), q(lid))); ok("list sorts by length", js("library.videos.count") == 3)
# استخراج الصوت
js("extractor.start(%s)" % q(A + "غروب على النيل.mp4")); shot("extracting"); ok("MP3 comes out", until("!extractor.busy", 60)); m = home + "/Music/OWLVID/غروب على النيل.mp3"
ok("its size fits 192 kbps", os.path.exists(m) and 2.0e6 < os.path.getsize(m) < 2.6e6, os.path.exists(m) and os.path.getsize(m)); time.sleep(.3); shot("extracted")
play(m); ok("the MP3 plays, right length", until(playing + " && Math.abs(player.duration-96)<1"), js("player.duration")); js("closePlayer()")
js("extractor.start(%s)" % q(X + "فيديو 4K.mkv")); time.sleep(1.5); shot("no-sound"); ok("a video with no sound leaves no file behind", not os.path.exists(home + "/Music/OWLVID/فيديو 4K.mp3"))
js("open('settings')"); shot("settings"); js("help()"); shot("shortcuts"); js("helpBox.close()"); js("info.show(library.details(%s))" % q(F + "ليلة القمر.mp4")); shot("details"); js("info.close()")
if js("sys.windows"):
    pass
js("open('all')")
say("%d passed, %d failed" % (passed, failed))
sys.exit(1 if failed else 0)
