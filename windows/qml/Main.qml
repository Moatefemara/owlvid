import QtQuick
import QtQuick.Window
import QtQuick.Controls

ApplicationWindow {
    id: win
    width: 1180
    height: 760
    minimumWidth: isMini ? 240 : 760
    minimumHeight: isMini ? 135 : 500
    visible: false
    color: T.bg
    title: player.active ? player.name : "OWLVID"
    font.family: T.font

    readonly property var engine: player
    property string page: "library" // library | folders | series | lists | settings
    property bool inPlayer: false
    property bool isMini: false
    property bool onTop: false
    property bool inTray: false
    property real dim: 0
    // اختيار أكتر من فيديو
    property bool picking: false
    property var picked: []
    property int pickedLast: -1
    onPageChanged: endPick()
    onInPlayerChanged: endPick()
    function endPick() { picking = false; picked = []; pickedLast = -1 }
    function pickOne(path, i, range) {
        var l = picked.slice()
        if (range && pickedLast >= 0) {
            var v = library.viewPaths()
            for (var k = Math.min(i, pickedLast); k <= Math.max(i, pickedLast); k++) if (v[k] && l.indexOf(v[k]) < 0) l.push(v[k])
        } else { var at = l.indexOf(path); if (at < 0) l.push(path); else l.splice(at, 1) }
        picked = l
        pickedLast = i
        picking = true
    }
    property point pointer: Qt.point(width / 2, height / 2)
    readonly property bool awake: visible && visibility !== Window.Minimized
    property var before: ({})
    property int fullBefore: Window.Windowed

    readonly property var speeds: [0.25, 0.5, 0.75, 1, 1.25, 1.5, 1.75, 2, 2.5, 3, 4]
    readonly property string fillName: T.ar ? "ملء الشاشة" : "Fill" // عربي بس
    readonly property var aspectNames: [T.tr("ملائمة"), fillName, T.tr("مط"), "16:9", "4:3", T.tr("الحجم الأصلي")]
    readonly property var repeatNames: [T.tr("التكرار مقفول"), T.tr("تكرار القايمة كلها"), T.tr("تكرار الفيديو ده")]
    readonly property var eqPresets: [
        {t: T.tr("من غير"), v: []}, {t: T.tr("كلام أوضح"), v: [-6, -4, -2, 0, 2, 4, 5, 4, 1, -1]},
        {t: T.tr("كلاسيك"), v: [4, 3, 2, 1, -1, -1, 0, 2, 3, 4]}, {t: T.tr("رقص"), v: [6, 5, 2, 0, 0, -2, -1, 1, 3, 4]},
        {t: T.tr("فولك"), v: [3, 2, 1, 1, 0, 0, 1, 2, 2, 1]}, {t: T.tr("ميتال"), v: [4, 3, 1, -1, -2, 0, 3, 5, 5, 4]},
        {t: T.tr("هيب هوب"), v: [6, 5, 3, 1, -1, -1, 1, 0, 2, 3]}, {t: T.tr("جاز"), v: [3, 2, 1, 2, -1, -1, 0, 1, 2, 3]},
        {t: T.tr("بوب"), v: [-1, 1, 3, 4, 3, 1, -1, -1, 0, 1]}, {t: T.tr("روك"), v: [5, 4, 2, 0, -1, -1, 1, 3, 4, 4]}]

    // ---------- أدوات صغيرة ----------
    function leaf(p) { var a = ("" + p).replace(/[\/\\]+$/, "").split(/[\/\\]/); return a[a.length - 1] || p }
    function nameOf(p) { return leaf(p).replace(/\.[^.]*$/, "") }
    function nativePath(p) { return sys.windows ? p.replace(/\//g, "\\") : p }
    function span(s) {
        s = Math.max(0, Math.round(s))
        if (s < 60) return T.tr("أقل من دقيقة")
        if (!T.ar) {
            var eh = Math.floor(s / 3600), em = Math.round(s % 3600 / 60)
            if (em === 60) { eh++; em = 0 }
            return (eh ? eh + " h" : "") + (eh && em ? " " : "") + (em ? em + " min" : "")
        }
        var h = Math.floor(s / 3600), m = Math.round(s % 3600 / 60)
        if (m === 60) { h++; m = 0 }
        var a = []
        if (h) a.push(h === 1 ? T.tr("ساعة") : h === 2 ? T.tr("ساعتين") : h + (h <= 10 ? T.tr(" ساعات") : T.tr(" ساعة")))
        if (m) a.push(m === 1 ? T.tr("دقيقة") : m === 2 ? T.tr("دقيقتين") : m + (m <= 10 ? T.tr(" دقايق") : T.tr(" دقيقة")))
        return a.join(T.tr(" و"))
    }
    function sameEq(a, b) {
        a = a || []
        for (var i = 0; i < 10; i++) if (Math.abs((a[i] || 0) - (b[i] || 0)) > 0.05) return false
        return true
    }
    function setBand(i, v) { var e = [], o = player.av.eq || []; for (var k = 0; k < 10; k++) e.push(o[k] || 0); e[i] = v; player.setAv("eq", e) }
    function hud(icon, text, level) { hudBox.show(icon, text, level) }
    function toast(text, icon, action, fn) { toasts.add(text, icon || "check", action || "", fn || null) }

    // ---------- التنقل ----------
    function open(where) {
        endPick()
        if (where === "all" || where === "recent") { library.show(where); page = "library"; lib.toTop() }
        else page = where
        lib.clearSearch()
    }
    function up() { page = library.section === "list" ? "lists" : library.section === "series" ? "series" : "folders" }
    function help() { helpBox.open() }
    function showPlayer() { if (isMini) mini(false); inPlayer = true; pl.poke() }
    function closePlayer() { if (isMini) mini(false); if (visibility === Window.FullScreen) full(false); player.stop(); inPlayer = false }

    function play(list, i, fromStart) { player.play(list, i, !!fromStart); showPlayer() }
    function playFile(path) {
        var s = library.siblings(path)
        play(s, Math.max(0, s.indexOf(path)))
    }
    function openPaths(files, append) {
        if (!files.length) return
        var subs = files.filter(function(f) { return library.isSubtitleFile(f) })
        if (subs.length === files.length) { if (player.active) player.addSubtitle(subs[0]); else toast(T.tr("شغّل فيديو الأول، وبعدين افتح الترجمة"), "info"); return }
        var list = library.expand(files)
        if (!list.length) { toast(T.tr("مفيش فيديوهات في اللي اخترته"), "info"); return }
        if (append && player.active) { player.enqueue(list); return }
        if (list.length === 1 && !library.isFolder(files[0])) playFile(list[0])
        else play(list, 0)
        if (subs.length) later.run(function() { player.addSubtitle(subs[0]) })
    }
    function pick() { openPaths(sys.pickFiles(), false) }
    function pickSub() { var f = sys.pickSubtitle(player.path); if (f) player.addSubtitle(f) }
    function addFolder() { var f = sys.pickFolder(); if (f) { library.addRoot(f); toast(T.tr("الفولدر اتضاف للمكتبة"), "folder") } }

    // ---------- الشباك ----------
    function full(on) {
        if (on) { if (isMini) mini(false); fullBefore = visibility; visibility = Window.FullScreen }
        else visibility = fullBefore === Window.Maximized ? Window.Maximized : Window.Windowed
    }
    function flagsNow() { return Qt.Window | (isMini ? Qt.FramelessWindowHint : 0) | (isMini || onTop ? Qt.WindowStaysOnTopHint : 0) }
    function mini(on) {
        if (on === isMini || (on && !player.active)) return
        if (on) {
            if (visibility === Window.FullScreen) full(false)
            var wasMax = visibility === Window.Maximized
            if (wasMax) visibility = Window.Windowed
            before = {x: x, y: y, w: width, h: height, max: wasMax}
            isMini = true
            inPlayer = true
            flags = flagsNow()
            var ratio = player.videoSize.width > 0 && player.videoSize.height > 0 ? player.videoSize.width / player.videoSize.height : 16 / 9
            var w = store.get("miniW", 400), h = Math.round(w / ratio)
            if (h > 420) { h = 420; w = Math.round(h * ratio) }
            w = Math.max(240, w)
            width = w; height = Math.max(135, h)
            x = Screen.virtualX + Screen.desktopAvailableWidth - width - 24
            y = Screen.virtualY + Screen.desktopAvailableHeight - height - 24
        } else {
            store.set("miniW", width)
            isMini = false
            flags = flagsNow()
            width = before.w; height = before.h; x = before.x; y = before.y
            if (before.max) visibility = Window.Maximized
        }
    }
    function goBackground() {
        if (!player.active) return
        sys.setTray(true)
        updateMedia()
        inTray = true
        if (isMini) mini(false)
        if (visibility === Window.FullScreen) full(false)
        hide()
    }
    function comeBack() {
        if (inTray) { inTray = false; sys.setTray(false) }
        if (visibility === Window.Minimized || !visible) before.max || visibility === Window.Maximized ? showMaximized() : showNormal()
        raise()
        requestActivate()
    }
    function saveWindow() {
        if (isMini || visibility === Window.FullScreen) return
        store.set("maximized", visibility === Window.Maximized)
        if (visibility === Window.Windowed) { store.set("winW", width); store.set("winH", height); store.set("winX", x); store.set("winY", y) }
    }
    function quit() { saveWindow(); player.stop(); Qt.quit() }

    function start(files) {
        width = Math.min(Math.max(760, store.get("winW", 1180)), Screen.desktopAvailableWidth)
        height = Math.min(Math.max(500, store.get("winH", 760)), Screen.desktopAvailableHeight - 40)
        // الشباك يفتح في مكانه القديم، ولو جزء منه برّه الشاشة نرجّعه جوّاها كله
        var sx = store.get("winX", -99999), sy = store.get("winY", -99999), cx = sx + width / 2, cy = sy + 60, home = null
        for (var i = 0; i < Qt.application.screens.length; i++) { var s = Qt.application.screens[i]; if (cx >= s.virtualX && cx < s.virtualX + s.width && cy >= s.virtualY && cy < s.virtualY + s.height) home = s }
        if (home) {
            x = Math.max(home.virtualX, Math.min(sx, home.virtualX + home.desktopAvailableWidth - width))
            y = Math.max(home.virtualY + 30, Math.min(sy, home.virtualY + home.desktopAvailableHeight - height))
        } else { x = Screen.virtualX + (Screen.desktopAvailableWidth - width) / 2; y = Screen.virtualY + Math.max(30, (Screen.desktopAvailableHeight - height) / 2) }
        if (store.get("maximized", false)) showMaximized()
        else show()
        requestActivate()
        if (files.length) { intro.on = false; openPaths(files, false) } else intro.start()
    }
    onClosing: function(e) {
        if (cutter.busy) {
            e.accepted = false
            dialog.confirm(T.tr("تقفل والمقطع لسه بيتحفظ؟"), T.tr("المقطع اللي بيتحفظ دلوقتي مش هيكمل."), T.tr("اقفل"), function() { cutter.cancel(); win.quit() })
            return
        }
        if (mover.busy) {
            e.accepted = false
            dialog.confirm(T.tr("تقفل والملفات لسه بتتنقل؟"), T.tr("اللي لسه مخلصش هيفضل مكانه سليم."), T.tr("اقفل"), function() { mover.cancel(); win.quit() })
            return
        }
        if (extractor.busy) {
            e.accepted = false
            dialog.confirm(T.tr("تقفل واستخراج الصوت شغّال؟"), T.tr("ملف الصوت اللي بيتعمل دلوقتي مش هيكمل."), T.tr("اقفل"), function() { extractor.cancel(); win.quit() })
            return
        }
        quit()
    }
    onVisibilityChanged: checkHidden()
    function checkHidden() {
        var hidden = visibility === Window.Minimized || visibility === Window.Hidden
        if (hidden && !inTray && player.active && !player.paused && !store.get("bgAudio", true)) { player.setPaused(true); resumeOnShow = true }
        if (!hidden && resumeOnShow) { resumeOnShow = false; player.setPaused(false) }
        if (hidden && player.upNext) player.goNext()
        player.setHidden(hidden)
        awakeness()
    }
    property bool resumeOnShow: false
    function awakeness() { sys.setAwake(!player.active || player.paused || player.ended ? 0 : player.hasVideo && awake ? 2 : 1) }
    function updateMedia() { sys.media(player.name, player.active, player.active && !player.paused && !player.ended, player.hasPrev, player.hasNext) }

    // ---------- كل الأوامر، من الكيبورد أو الأزرار ----------
    function act(name, v, repeated) {
        pl.poke()
        if (pl.locked && name !== "lock") { hud("lock", T.tr("المشغّل مقفول، دوس على القفل الأول")); return }
        switch (name) {
        case "open": pick(); return
        case "search": if (inPlayer) return; if (page === "settings") page = "library"; lib.focusSearch(); return
        case "help": help(); return
        case "rescan": library.rescan(); return
        case "rename": case "delete": if (repeated) return; { var on = inPlayer ? [player.path] : picked; if (!on.length || !on[0]) return; if (name === "delete") remove(on); else if (on.length === 1) rename(on[0]) } return
        case "pickall": if (inPlayer || page !== "library") return; picked = library.viewPaths(); picking = picked.length > 0; return
        case "escape":
            if (menu.opened) menu.close()
            else if (picking) endPick()
            else if (pl.panel) pl.panel = ""
            else if (pl.clipBar.on) pl.clipBar.stop()
            else if (visibility === Window.FullScreen) full(false)
            else if (isMini) mini(false)
            else if (!inPlayer) lib.clearSearch()
            return
        case "back":
            if (isMini) { mini(false); return }
            if (inPlayer) {
                if (visibility === Window.FullScreen) full(false)
                if (player.error || player.ended) closePlayer(); else inPlayer = false
            } else if (page === "library" && (library.section === "folder" || library.section === "list" || library.section === "series")) up()
            return
        }
        if (!player.active) return
        switch (name) {
        case "toggle": if (repeated) return; { var was = player.paused || player.ended; player.togglePause(); if (inPlayer) hud(was ? "play" : "pause", "") } break
        case "seek": player.seekBy(v); if (inPlayer) hud(v > 0 ? "fwd" : "rew", (v > 0 ? "+" : "-") + (Math.abs(v) >= 60 ? "1:00" : Math.abs(v) + T.tr(" ث")), player.duration > 0 ? player.position / player.duration : -1); break
        case "percent": player.seek(player.duration * v / 100); break
        case "volume": player.volume = player.volume + v; hud(player.volume === 0 ? "mute" : "volume", player.volume + "%", player.volume / 100); break
        case "mute": player.muted = !player.muted; hud(player.muted ? "mute" : "volume", player.muted ? T.tr("الصوت مكتوم") : player.volume + "%"); break
        case "speed":
            var s = 1
            if (v !== 0) { var i = 0; for (var k = 0; k < speeds.length; k++) if (Math.abs(speeds[k] - player.speed) < Math.abs(speeds[i] - player.speed)) i = k; s = speeds[Math.max(0, Math.min(speeds.length - 1, i + v))] }
            player.speed = s; hud("speed", T.tr("السرعة ") + T.speed(s)); break
        case "step": player.step(v); break
        case "next": if (player.hasNext) player.next(); break
        case "prev": player.prev(); break
        case "full": if (repeated) return; if (!inPlayer) { showPlayer(); return } full(visibility !== Window.FullScreen); break
        case "mini": mini(!isMini); break
        case "ontop": onTop = !onTop; flags = flagsNow(); hud("pin", onTop ? T.tr("فوق كل الشبابيك") : T.tr("رجع زي أي شباك")); break
        case "aspect": player.aspect = (player.aspect + 1) % 6; hud("aspect", aspectNames[player.aspect]); break
        case "repeat": player.repeat = player.repeat + 1; hud(player.repeat === 2 ? "repeat1" : "repeat", repeatNames[player.repeat]); break
        case "loop": player.markLoop(); hud("loop", player.loopB >= 0 ? T.tr("المقطع بيتكرر") : player.loopA >= 0 ? T.tr("دي بداية المقطع، دوس تاني عند آخره") : T.tr("التكرار اتلغى")); break
        case "night": var d = [0, 0.25, 0.45, 0.65], n = 0; for (var q = 0; q < 4; q++) if (dim >= d[q] - 0.01) n = q; dim = d[(n + 1) % 4]; hud("night", dim ? T.tr("عين البومة ") + Math.round(dim * 100) + "%" : T.tr("عين البومة مقفولة"), dim ? dim : -1); break
        case "queue": if (!inPlayer) showPlayer(); pl.panel = pl.panel === "queue" ? "" : "queue"; break
        case "tune": if (!inPlayer) showPlayer(); pl.panel = pl.panel === "tune" ? "" : "tune"; break
        case "zoom": v === 0 ? player.resetView() : player.zoomBy(v); hud("zoom", Math.round(player.zoom * 100) + "%"); break
        case "subs": if (!player.subTracks.length) { hud("subs", T.tr("مفيش ترجمة للفيديو ده")); break } player.subVisible = !player.subVisible; hud("subs", player.subVisible ? T.tr("الترجمة ظاهرة") : T.tr("الترجمة مخفية")); break
        case "subdelay": player.subDelay = player.subDelay + v; hud("subs", T.tr("توقيت الترجمة ") + (player.subDelay > 0 ? "+" : "") + player.subDelay.toFixed(1) + T.tr(" ث")); break
        case "nextsub": cycle(player.subTracks, true); break
        case "nextaudio": cycle(player.audioTracks, false); break
        case "shot": if (repeated || !player.hasVideo) return; var f = player.screenshot(); f ? toast(T.tr("الصورة اتحفظت في فولدر الصور"), "camera", T.tr("افتح مكانها"), function() { sys.reveal(f) }) : toast(T.tr("مقدرتش أحفظ الصورة"), "warn"); break
        case "mark": if (repeated) return; var put = player.toggleMark(); hud("mark", put ? T.tr("علامة عند ") + T.time(player.position) : T.tr("العلامة اتشالت")); break
        case "clip": if (repeated || player.duration < 1) return; if (!inPlayer) showPlayer(); if (pl.clipBar.on) pl.clipBar.stop(); else { pl.panel = ""; pl.clipBar.start() } break
        case "nightsound": if (repeated) return; var nt = !player.av.night; player.setAv("night", nt); hud("voice", nt ? T.tr("صوت الليل شغّال: الكلام أعلى والدوشة أهدى") : T.tr("صوت الليل اتقفل")); break
        case "sleep": if (repeated) return; var st = [0, 15, 30, 60, -1], at = player.sleepLeft === 0 ? 0 : player.sleepLeft < 0 ? 4 : player.sleepLeft <= 900 ? 1 : player.sleepLeft <= 1800 ? 2 : 3; sleepIn(st[(at + 1) % 5]); break
        case "lock": pl.locked = !pl.locked; if (pl.locked) { pl.panel = ""; hud("lock", T.tr("الأزرار والكيبورد اتقفلوا")) } else hud("unlock", T.tr("اتفتح القفل")); break
        }
    }
    function sleepIn(m) { player.sleepIn(m); hud("timer", m > 0 ? T.tr("هيقف بعد ") + span(m * 60) : m < 0 ? T.tr("هيقف مع آخر الفيديو") : T.tr("مؤقت النوم اتلغى")) }
    function sleepItems() {
        return [{title: T.tr("مؤقت النوم")}].concat([10, 20, 30, 45, 60, 90].map(function(m) { return {t: T.tr("بعد ") + span(m * 60), act: function() { sleepIn(m) }} }),
            [{t: T.tr("مع آخر الفيديو ده"), on: player.sleepLeft < 0, act: function() { sleepIn(-1) }}], player.sleepLeft !== 0 ? [{sep: true}, {t: T.tr("الغي المؤقت"), icon: "close", act: function() { sleepIn(0) }}] : [])
    }
    function cycle(tracks, sub) {
        if (!tracks.length || (!sub && tracks.length < 2)) { hud(sub ? "subs" : "music", sub ? T.tr("مفيش ترجمة للفيديو ده") : T.tr("الفيديو ده فيه صوت واحد بس")); return }
        var i = -1
        for (var k = 0; k < tracks.length; k++) if (tracks[k].selected) i = k
        i++
        if (sub) { if (i >= tracks.length) { player.selectSub(0); hud("subs", T.tr("من غير ترجمة")) } else { player.selectSub(tracks[i].id); hud("subs", tracks[i].label) } }
        else { i = i % tracks.length; player.selectAudio(tracks[i].id); hud("music", tracks[i].label) }
    }

    // ---------- القوايم ----------
    function speedItems() { return speeds.slice().reverse().map(function(s) { return {t: s === 1 ? T.tr("العادية") : T.speed(s), note: s === 1 ? "1×" : "", on: Math.abs(player.speed - s) < 0.01, act: function() { player.speed = s; hud("speed", T.tr("السرعة ") + T.speed(s)) }} }) }
    function aspectItems() {
        return aspectNames.map(function(n, i) { return {t: n, on: player.aspect === i, act: function() { player.aspect = i }} })
            .concat([{sep: true}, {t: T.tr("لِف الصورة"), icon: "rotate", act: function() { player.rotation = player.rotation + 90 }}])
    }
    function audioItems() { return player.audioTracks.map(function(t) { return {t: t.label, note: t.extra, on: t.selected, act: function() { player.selectAudio(t.id) }} }) }
    function playerMenu(x, y, from) {
        var g = from.mapToItem(null, x, y)
        menu.show([
            {t: player.paused ? T.tr("تشغيل") : T.tr("إيقاف مؤقت"), icon: player.paused ? "play" : "pause", note: "Space", act: function() { act("toggle", 0) }},
            {t: T.tr("التالي"), icon: "next", note: "N", off: !player.hasNext, act: function() { act("next", 0) }},
            {sep: true},
            {t: T.tr("الترجمة"), icon: "subs", act: function() { showPlayer(); pl.panel = "subs" }},
            {t: T.tr("الصوت والصورة"), icon: "tune", note: "E", act: function() { act("tune", 0) }},
            {t: T.tr("أبعاد الصورة"), icon: "aspect", act: function() { menu.show(aspectItems(), g.x, g.y, 190) }},
            {t: T.tr("السرعة"), icon: "speed", act: function() { menu.show(speedItems(), g.x, g.y, 170) }},
            {t: repeatNames[player.repeat], icon: player.repeat === 2 ? "repeat1" : "repeat", note: "R", act: function() { act("repeat", 0) }},
            {t: player.loopA < 0 ? T.tr("كرّر مقطع من هنا") : player.loopB < 0 ? T.tr("آخر المقطع هنا") : T.tr("الغي تكرار المقطع"), icon: "loop", note: "B", act: function() { act("loop", 0) }},
            {sep: true},
            {t: T.tr("حط علامة هنا"), icon: "mark", note: "Z", act: function() { act("mark", 0) }},
            {t: T.tr("العلامات والفصول"), icon: "list", act: function() { showPlayer(); pl.panel = "marks" }},
            {t: T.tr("قص مقطع واحفظه"), icon: "cut", note: "X", act: function() { act("clip", 0) }},
            {t: T.tr("صوت الليل"), icon: "voice", note: "Y", on: !!player.av.night, act: function() { act("nightsound", 0) }},
            {t: T.tr("مؤقت النوم"), icon: "timer", note: "W", act: function() { menu.show(sleepItems(), g.x, g.y, 210) }},
            {sep: true},
            {t: T.tr("خد صورة من الفيديو"), icon: "camera", note: "S", off: !player.hasVideo, act: function() { act("shot", 0) }},
            {t: T.tr("استخرج الصوت"), icon: "music", act: function() { extract(player.path) }},
            {t: T.tr("ضيف لقايمة تشغيل"), icon: "list", act: function() { listMenu([player.path], g.x, g.y) }},
            {t: T.tr("صوت بس في الخلفية"), icon: "headphones", act: goBackground},
            {t: T.tr("الاسم والمكان"), icon: "edit", act: function() { menu.show([{title: player.name}].concat(fileItems([player.path], g.x, g.y), [{sep: true}, {t: T.tr("امسحه"), icon: "trash", note: "Delete", act: function() { remove([player.path]) }}]), g.x, g.y, 250) }},
            {t: T.tr("افتح مكان الملف"), icon: "folder", act: function() { sys.reveal(player.path) }}
        ], g.x, g.y, 250)
    }
    function videoMenu(path, index, inList, x, y) {
        var d = library.details(path)
        if (!d.exists) { menu.show([{title: d.name}, {t: T.tr("شيله من القايمة"), icon: "close", act: function() { inList ? store.removeFromList(library.key, index) : store.forget(path) }}], x, y); return }
        var l = [{title: d.name},
            {t: T.tr("شغّل"), icon: "play", act: function() { inList ? play(library.viewPaths(), index) : playFile(path) }}]
        if (player.active) l.push({t: T.tr("ضيفه للقايمة الشغّالة"), icon: "queue", act: function() { player.enqueue([path]); toast(T.tr("اتضاف لآخر القايمة"), "queue") }})
        l.push({t: T.tr("ضيف لقايمة تشغيل"), icon: "list", act: function() { listMenu([path], x, y) }})
        l.push(store.seen(path) ? {t: T.tr("علّم إنك لسه مشوفتوش"), icon: "hide", act: function() { store.setSeen(path, false) }} : {t: T.tr("علّم إنك شفته"), icon: "check", act: function() { store.setSeen(path, true) }})
        if (inList) l.push({t: T.tr("شيله من القايمة"), icon: "close", act: function() { store.removeFromList(library.key, index) }})
        l = l.concat([{sep: true}], fileItems([path], x, y))
        l.push({t: T.tr("اختار معاه فيديوهات تانية"), icon: "select", act: function() { pickOne(path, index, false) }})
        l.push({sep: true}, {t: T.tr("استخرج الصوت"), icon: "music", act: function() { extract(path) }},
            {t: T.tr("افتح مكان الملف"), icon: "folder", act: function() { sys.reveal(path) }},
            {t: T.tr("تفاصيل"), icon: "info", act: function() { info.show(d) }})
        if (library.section === "recent") l.push({t: T.tr("شيله من السجل"), icon: "clock", act: function() { store.forget(path) }})
        l.push({sep: true}, {t: T.tr("امسح الفيديو"), icon: "trash", note: "Delete", act: function() { remove([path]) }})
        menu.show(l, x, y)
    }
    // ---------- الملفات نفسها ----------
    function rename(path) {
        if (mover.busy) { toast(T.tr("استنى اللي شغّال يخلص الأول"), "info"); return }
        var was = nameOf(path)
        dialog.text(T.tr("غيّر اسم الفيديو"), was, T.tr("احفظ الاسم"), function(n) { if (n !== was) mover.rename(path, n) }, function(n) {
            var c = mover.cleanName(n), dir = path.slice(0, path.length - leaf(path).length - 1), ext = leaf(path).slice(was.length)
            if (!c) return T.tr("اكتب اسم للفيديو")
            return c.toLowerCase() !== was.toLowerCase() && library.exists(dir + "/" + c + ext) ? T.tr("فيه فيديو تاني بالاسم ده في نفس الفولدر") : ""
        }, 180)
    }
    // المكان: فولدرات المكتبة، وفولدر جديد، وأي مكان تاني
    function placesMenu(paths, move, x, y) {
        if (mover.busy) { toast(T.tr("استنى اللي شغّال يخلص الأول"), "info"); return }
        var from = paths[0].slice(0, paths[0].length - leaf(paths[0]).length - 1), one = paths.every(function(p) { return p.slice(0, p.length - leaf(p).length - 1) === from })
        var home = library.roots.length ? library.roots[0] : from
        var l = [{title: move ? T.tr("انقله لفين؟") : T.tr("انسخه لفين؟")},
            {t: T.tr("فولدر جديد"), icon: "add", act: function() { dialog.text(T.tr("فولدر جديد"), "", T.tr("اعمله وكمّل"), function(n) { mover.transfer(paths, home + "/" + mover.cleanName(n), move) }, function(n) { return !mover.cleanName(n) ? T.tr("اكتب اسم للفولدر") : mover.folderFree(home, mover.cleanName(n)) ? "" : T.tr("فيه فولدر بالاسم ده") }, 100) }},
            {t: T.tr("اختار مكان تاني"), icon: "screen", act: function() { later.run(function() { var d = sys.pickTarget(from); if (d) mover.transfer(paths, d, move) }) }}, {sep: true}]
        library.folders.slice(0, 40).forEach(function(f) { if (!(move && one && f.path === from)) l.push({t: f.name, icon: "folder", note: "" + f.count, act: function() { mover.transfer(paths, f.path, move) }}) })
        menu.show(l, x, y, 260)
    }
    function remove(paths) {
        var many = paths.length > 1
        dialog.confirm(many ? T.tr("تمسح ") + T.videos(paths.length) + T.tr("؟") : T.tr("تمسح الفيديو ده؟"), (many ? "" : nameOf(paths[0]) + "\n\n") + (many ? T.tr("هيروحوا سلة المحذوفات، وتقدر ترجّعهم منها.") : T.tr("هيروح سلة المحذوفات، وتقدر ترجّعه منها.")), T.tr("امسح"), function() {
            if (paths.indexOf(player.path) >= 0) closePlayer()
            preview.clear()
            later.run(function() {
                var left = paths.filter(function(p) { if (!sys.trash(p) && library.exists(p)) return true; forgetFile(p); return false }), n = paths.length - left.length
                endPick()
                if (n) toast(n === 1 ? T.tr("الفيديو راح سلة المحذوفات") : T.videos(n) + T.tr(" راحوا سلة المحذوفات"), "trash")
                if (left.length) dialog.confirm(T.tr("مش هينفع يروح السلة"), (left.length === 1 ? nameOf(left[0]) : T.videos(left.length)) + T.tr("\n\nالمكان ده مفيهوش سلة محذوفات، أو الملف مفتوح في برنامج تاني. لو مسحته دلوقتي المسح هيبقى نهائي ومش هيرجع."), T.tr("امسح نهائي"), function() {
                    var bad = left.filter(function(p) { if (!sys.erase(p) && library.exists(p)) return true; forgetFile(p); return false })
                    if (bad.length) toast(T.tr("ويندوز رفض المسح، ممكن الملف يكون مفتوح في برنامج تاني"), "warn")
                    else toast(T.tr("اتمسح نهائي"), "trash")
                })
            })
        })
    }
    function forgetFile(p) { library.dropFile(p); store.forget(p) }
    function fileItems(paths, x, y) {
        return [{t: T.tr("غيّر الاسم"), icon: "edit", note: "F2", act: function() { rename(paths[0]) }},
            {t: T.tr("انقله لفولدر تاني"), icon: "move", act: function() { placesMenu(paths, true, x, y) }},
            {t: T.tr("انسخه لفولدر تاني"), icon: "copy", act: function() { placesMenu(paths, false, x, y) }}]
    }
    function listMenu(paths, x, y) {
        menu.show([{title: T.tr("ضيف لقايمة تشغيل")}, {t: T.tr("قايمة جديدة"), icon: "add", act: function() { newList(paths) }}].concat(store.lists.map(function(l) {
            return {t: l.name, icon: "list", note: "" + l.count, act: function() { var n = store.addToList(l.id, paths); toast(n ? T.tr("اتضاف في: ") + l.name : T.tr("موجود في القايمة دي أصلًا"), "list") }}
        })), x, y)
    }
    function newList(paths) {
        dialog.text(T.tr("قايمة تشغيل جديدة"), T.tr("قايمة ") + (store.lists.length + 1), T.tr("اعمل"), function(n) {
            store.newList(n, paths)
            toast(paths.length ? T.tr("اتعملت القايمة والفيديو اتضاف فيها") : T.tr("اتعملت القايمة"), "list")
        })
    }
    function groupMenu(g, isList, x, y) {
        menu.show(isList ? [{title: g.name},
            {t: T.tr("شغّل القايمة"), icon: "play", off: !g.count, act: function() { library.show("list", g.id); page = "library"; play(library.viewPaths(), 0) }},
            {t: T.tr("غيّر الاسم"), icon: "edit", act: function() { dialog.text(T.tr("غيّر اسم القايمة"), g.name, T.tr("حفظ"), function(n) { store.renameList(g.id, n) }) }},
            {t: T.tr("امسح القايمة"), icon: "trash", act: function() { dialog.confirm(T.tr("تمسح القايمة دي؟"), g.name + T.tr("\n\nالفيديوهات نفسها مش هتتمسح."), T.tr("امسح"), function() { store.removeList(g.id) }) }}
        ] : [{title: g.name},
            {t: T.tr("شغّل الفولدر"), icon: "play", act: function() { library.show("folder", g.path); page = "library"; play(library.viewPaths(), 0) }},
            {t: T.tr("افتحه في ويندوز"), icon: "folder", act: function() { sys.reveal(g.cover) }}], x, y, 210)
    }
    function extract(path) { extractor.start(path); if (extractor.waiting > 0) toast(T.tr("هستخرج الصوت بعد اللي شغّال دلوقتي"), "music") }

    // ---------- الشاشة ----------
    HoverHandler { onPointChanged: win.pointer = point.position }

    Item {
        id: shell
        anchors.fill: parent
        visible: !win.inPlayer
        LayoutMirroring.enabled: T.ar
        LayoutMirroring.childrenInherit: true
        Sidebar { id: sideBar; anchors { left: parent.left; top: parent.top; bottom: parent.bottom } }
        LibraryPage { id: lib; visible: win.page !== "settings"; anchors { left: sideBar.right; right: parent.right; top: parent.top; bottom: parent.bottom } }
        SettingsPage { visible: win.page === "settings"; anchors { left: sideBar.right; right: parent.right; top: parent.top; bottom: parent.bottom } }
    }

    PlayerPage {
        id: pl
        mode: win.isMini ? "mini" : win.inPlayer ? "full" : "dock"
        visible: mode !== "dock" || player.active
        x: mode !== "dock" ? 0 : T.ar ? 20 : parent.width - width - 20
        y: mode === "dock" ? parent.height - height - 20 : 0
        width: mode === "dock" ? 320 : parent.width
        height: mode === "dock" ? 180 : parent.height
        z: 2
    }

    // رسالة سريعة في النص فوق
    Rectangle {
        id: hudBox
        property string icon
        property string text
        property real level: -1
        function show(i, t, l) { icon = i === "fwd" ? "fwd10" : i === "rew" ? "back10" : i; text = t; level = l === undefined ? -1 : l; opacity = 1; ht.restart() }
        readonly property bool bare: text === ""
        z: 6
        opacity: 0
        visible: opacity > 0 && !win.isMini
        Behavior on opacity { NumberAnimation { duration: 140 } }
        anchors.horizontalCenter: parent.horizontalCenter
        y: bare ? (parent.height - height) / 2 : 70
        width: bare ? 84 : Math.max(level >= 0 ? 190 : 0, hrow.width + 40)
        height: bare ? 84 : level >= 0 ? 62 : 46
        radius: bare ? 42 : 18
        color: "#D90C0D0E"
        Row {
            id: hrow
            LayoutMirroring.enabled: T.ar
            LayoutMirroring.childrenInherit: true
            anchors.horizontalCenter: parent.horizontalCenter
            y: hudBox.bare ? 22 : 12
            spacing: 10
            Icon { visible: ["fwd10", "back10"].indexOf(hudBox.icon) < 0; name: hudBox.icon; size: hudBox.bare ? 40 : 22; anchors.verticalCenter: parent.verticalCenter }
            Txt { visible: !hudBox.bare; text: hudBox.text; font.pixelSize: 15; font.weight: Font.Medium; anchors.verticalCenter: parent.verticalCenter }
        }
        Rectangle { visible: hudBox.level >= 0; anchors { left: parent.left; right: parent.right; bottom: parent.bottom; margins: 16; bottomMargin: 13 } height: 4; radius: 2; color: "#40FFFFFF"; Rectangle { height: 4; radius: 2; color: "white"; width: parent.width * Math.max(0, Math.min(1, hudBox.level)) } }
        Timer { id: ht; interval: hudBox.bare ? 420 : 1100; onTriggered: hudBox.opacity = 0 }
    }

    // اللي متختار، والحاجات اللي تتعمل فيه
    Rectangle {
        id: pickBar
        readonly property bool on: win.picking && !win.inPlayer && win.page === "library"
        z: 5
        visible: opacity > 0
        opacity: on ? 1 : 0
        width: pr.width + 28; height: 58; radius: 20
        color: "#1F2225"; border.color: T.leadLight
        x: (parent.width - sideBar.width - width) / 2 + (T.ar ? 0 : sideBar.width)
        y: parent.height - (on ? height + (player.active ? 214 : 20) : 0)
        Behavior on opacity { NumberAnimation { duration: 140 } }
        Behavior on y { NumberAnimation { duration: 240; easing.type: Easing.OutBack } }
        Row {
            id: pr
            LayoutMirroring.enabled: T.ar
            LayoutMirroring.childrenInherit: true
            anchors.centerIn: parent
            spacing: 8
            Txt { text: win.picked.length ? T.picked(win.picked.length) : T.tr("اختار الفيديوهات"); font.weight: Font.Medium; anchors.verticalCenter: parent.verticalCenter; rightPadding: 6; leftPadding: 6 }
            Btn { small: true; text: win.picked.length === library.videos.count ? T.tr("ولا واحد") : T.tr("الكل"); anchors.verticalCenter: parent.verticalCenter; onClicked: win.picked = win.picked.length === library.videos.count ? [] : library.viewPaths() }
            Btn { id: pm; small: true; enabled: win.picked.length > 0; icon: "move"; text: T.tr("انقل"); anchors.verticalCenter: parent.verticalCenter; onClicked: { var q = mapToItem(null, 0, 0); win.placesMenu(win.picked, true, q.x, q.y - 8) } }
            Btn { small: true; enabled: win.picked.length > 0; icon: "copy"; text: T.tr("انسخ"); anchors.verticalCenter: parent.verticalCenter; onClicked: { var q = mapToItem(null, 0, 0); win.placesMenu(win.picked, false, q.x, q.y - 8) } }
            Btn { small: true; enabled: win.picked.length > 0; icon: "list"; text: T.tr("ضيف لقايمة"); anchors.verticalCenter: parent.verticalCenter; onClicked: { var q = mapToItem(null, 0, 0); win.listMenu(win.picked, q.x, q.y - 8) } }
            Btn { small: true; enabled: win.picked.length > 0; icon: "trash"; text: T.tr("امسح"); anchors.verticalCenter: parent.verticalCenter; onClicked: win.remove(win.picked) }
            IconBtn { size: 36; iconSize: 17; icon: "close"; dim: true; tip: T.tr("اقفل الاختيار"); anchors.verticalCenter: parent.verticalCenter; onClicked: win.endPick() }
        }
    }

    // إشعارات تحت على الشمال، ومعاها استخراج الصوت
    Column {
        id: toasts
        function add(t, i, a, f) { model.append({text: t, icon: i, action: a, uid: ++n}); fns[n] = f; if (model.count > 3) model.remove(0) }
        property int n: 0
        property var fns: ({})
        Connections { target: T; function onArChanged() { model.clear() } } // الكلام القديم بلغته القديمة
        z: 7
        visible: !win.isMini
        LayoutMirroring.enabled: !T.ar // دايمًا بعيد عن القايمة الجانبية
        spacing: 8
        anchors { left: parent.left; bottom: parent.bottom; leftMargin: !win.inPlayer && player.active ? 356 : 20; bottomMargin: !win.inPlayer ? (pickBar.on ? player.active ? 286 : 92 : 20) : player.upNext ? 232 : pl.clipBar.on ? 186 : 122 }
        Behavior on anchors.bottomMargin { NumberAnimation { duration: 180 } }
        Repeater {
            model: ListModel { id: model }
            Rectangle {
                id: ts
                required property string text
                required property string icon
                required property string action
                required property int uid
                required property int index
                width: tr.width + 32; height: 46; radius: 14; color: "#1F2225"; border.color: T.leadLight
                Row {
                    id: tr
                    LayoutMirroring.enabled: T.ar
                    LayoutMirroring.childrenInherit: true
                    anchors.centerIn: parent
                    spacing: 11
                    Icon { name: ts.icon; size: 20; color: T.silver; anchors.verticalCenter: parent.verticalCenter }
                    Txt { text: ts.text; font.pixelSize: 14; anchors.verticalCenter: parent.verticalCenter }
                    Btn { visible: ts.action !== ""; text: ts.action; small: true; height: 30; anchors.verticalCenter: parent.verticalCenter; onClicked: { var f = toasts.fns[ts.uid]; model.remove(ts.index); if (f) f() } }
                }
                Timer { running: true; interval: ts.action ? 7000 : 3200; onTriggered: model.remove(ts.index) }
                NumberAnimation on opacity { from: 0; to: 1; duration: 160 }
            }
        }
        Rectangle {
            visible: cutter.busy
            width: 330; height: 66; radius: 14; color: "#1F2225"; border.color: T.leadLight
            LayoutMirroring.enabled: T.ar
            LayoutMirroring.childrenInherit: true
            Icon { id: ci; name: "cut"; size: 20; color: T.silver; anchors { left: parent.left; leftMargin: 16; top: parent.top; topMargin: 14 } }
            Txt { text: T.tr("بحفظ المقطع"); font.pixelSize: 14; anchors { left: ci.right; leftMargin: 10; verticalCenter: ci.verticalCenter } }
            IconBtn { size: 30; iconSize: 14; icon: "close"; dim: true; tip: T.tr("الغي"); anchors { right: parent.right; rightMargin: 9; verticalCenter: ci.verticalCenter } onClicked: cutter.cancel() }
            Rectangle { LayoutMirroring.enabled: false; LayoutMirroring.childrenInherit: true; anchors { left: parent.left; right: parent.right; bottom: parent.bottom; margins: 16; bottomMargin: 14 } height: 4; radius: 2; color: T.lead; Rectangle { height: 4; radius: 2; color: T.silver; width: parent.width * cutter.progress } }
        }
        Rectangle {
            visible: mover.showing
            width: 330; height: 66; radius: 14; color: "#1F2225"; border.color: T.leadLight
            LayoutMirroring.enabled: T.ar
            LayoutMirroring.childrenInherit: true
            Icon { id: mi; name: "move"; size: 20; color: T.silver; anchors { left: parent.left; leftMargin: 16; top: parent.top; topMargin: 14 } }
            Txt { text: mover.label; elide: Text.ElideRight; font.pixelSize: 14; anchors { left: mi.right; leftMargin: 10; right: mc.left; rightMargin: 6; verticalCenter: mi.verticalCenter } }
            IconBtn { id: mc; size: 30; iconSize: 14; icon: "close"; dim: true; tip: T.tr("وقّف"); anchors { right: parent.right; rightMargin: 9; verticalCenter: mi.verticalCenter } onClicked: mover.cancel() }
            Rectangle { LayoutMirroring.enabled: false; LayoutMirroring.childrenInherit: true; anchors { left: parent.left; right: parent.right; bottom: parent.bottom; margins: 16; bottomMargin: 14 } height: 4; radius: 2; color: T.lead; Rectangle { height: 4; radius: 2; color: T.silver; width: parent.width * mover.progress } }
        }
        Rectangle {
            visible: extractor.busy
            width: 330; height: 66; radius: 14; color: "#1F2225"; border.color: T.leadLight
            LayoutMirroring.enabled: T.ar
            LayoutMirroring.childrenInherit: true
            Icon { id: xi; name: "music"; size: 20; color: T.silver; anchors { left: parent.left; leftMargin: 16; top: parent.top; topMargin: 14 } }
            Txt { text: T.tr("بستخرج الصوت: ") + extractor.name; elide: Text.ElideRight; font.pixelSize: 14; anchors { left: xi.right; leftMargin: 10; right: xc.left; rightMargin: 6; verticalCenter: xi.verticalCenter } }
            IconBtn { id: xc; size: 30; iconSize: 14; icon: "close"; dim: true; tip: T.tr("الغي"); anchors { right: parent.right; rightMargin: 9; verticalCenter: xi.verticalCenter } onClicked: extractor.cancel() }
            Rectangle { LayoutMirroring.enabled: false; LayoutMirroring.childrenInherit: true; anchors { left: parent.left; right: parent.right; bottom: parent.bottom; margins: 16; bottomMargin: 14 } height: 4; radius: 2; color: T.lead; Rectangle { height: 4; radius: 2; color: T.silver; width: parent.width * extractor.progress } }
        }
    }

    // السحب والإفلات
    DropArea {
        id: drop
        anchors.fill: parent
        z: 8
        onDropped: function(d) {
            var f = sys.localFiles(d.urls)
            d.accept(Qt.CopyAction)
            if (!f.length) return
            if (!win.inPlayer && win.page === "library" && library.section === "list") {
                var l = library.expand(f), n = store.addToList(library.key, l)
                toast(n ? T.tr("اتضاف للقايمة: ") + T.videos(n) : T.tr("الفيديوهات دي في القايمة أصلًا"), "list")
            } else later.run(function() { win.openPaths(f, false) })
        }
        Rectangle {
            anchors.fill: parent
            visible: drop.containsDrag
            color: "#CC0B0B0C"
            Rectangle { anchors { fill: parent; margins: 18 } color: "transparent"; radius: 22; border.width: 2; border.color: T.grey }
            Column { anchors.centerIn: parent; spacing: 16
                LiveEye { width: 150; anchors.horizontalCenter: parent.horizontalCenter; pointer: Qt.point(drop.drag.x, drop.drag.y) }
                Txt { anchors.horizontalCenter: parent.horizontalCenter; font.pixelSize: 19; font.weight: Font.Medium; text: !win.inPlayer && win.page === "library" && library.section === "list" ? T.tr("سيبه هنا عشان يتضاف للقايمة") : T.tr("سيبه هنا وأنا أشغّله") }
            }
        }
    }

    OMenu { id: menu }
    Dlg { id: dialog }
    Help { id: helpBox }
    Info { id: info }
    Timer { id: later; property var f; interval: 60; function run(g) { f = g; restart() } onTriggered: if (f) f() }

    Connections {
        target: sys
        function onKey(action, value, repeated) { if (dialog.opened || info.opened || helpBox.opened) { if (action === "escape") { dialog.close(); info.close(); helpBox.close() } return } win.act(action, value, repeated) }
        function onOpened(files, append) { win.openPaths(files, append) }
        function onRaise() { win.comeBack() }
        function onMediaButton(a) {
            if (a === "quit") win.quit()
            else if (a === "play") { if (player.ended) player.togglePause(); else player.setPaused(false) }
            else if (a === "pause") player.setPaused(true)
            else if (a === "toggle") player.togglePause()
            else if (a === "next") player.next()
            else if (a === "prev") player.prev()
        }
    }
    Connections {
        target: player
        function onStateChanged() { win.awakeness(); win.updateMedia() }
        function onSlept() { win.hud("timer", T.tr("مؤقت النوم وقف الفيديو")) }
        function onFileChanged() { win.updateMedia(); if (!player.active) { win.dim = 0; if (win.inTray) win.comeBack() } }
        function onQueueChanged() { win.updateMedia() }
        function onResumed(from) { pl.flashResume(from) }
        function onAutoNext(name) { win.hud("next", T.tr("التالي: ") + name) }
        function onSubtitleLoaded(name) { win.hud("subs", T.tr("الترجمة اتفتحت")) }
        function onSubtitleFailed() { win.toast(T.tr("الملف ده مش ترجمة أقدر أقراها"), "warn") }
    }
    Connections {
        target: mover
        function onFinished(r) {
            win.endPick()
            var many = r.asked > 1, back = function() { mover.putBack(r.done) }
            if (r.kind === "rename") { if (r.same) return; if (r.why) dialog.confirm(T.tr("الاسم متغيّرش"), r.why, T.tr("تمام"), null); else toast(T.tr("الاسم اتغيّر"), "edit", T.tr("رجّعه"), back); return }
            if (r.kind === "back") { r.failed ? toast(r.why, "warn") : toast(T.tr("رجع زي ما كان"), "check"); return }
            var move = r.kind === "move", done = (move ? T.tr("اتنقل ") : T.tr("اتنسخ ")) + (many ? T.videos(r.count) + " " : "") + T.tr("لـ ") + r.leaf
            if (r.failed) { dialog.confirm(r.count ? (move ? T.tr("مش كله اتنقل") : T.tr("مش كله اتنسخ")) : T.tr("متكمّلش"), (r.count ? done + "\n\n" : "") + r.why, T.tr("تمام"), null); return }
            if (r.stopped) { toast(r.count ? done + T.tr("، والباقي فضل مكانه") : move ? T.tr("وقفت، والفيديو فضل مكانه") : T.tr("وقفت، ومفيش حاجة اتنسخت"), "info"); return }
            if (r.renamed) done += T.tr("، باسم مختلف لأن الاسم كان موجود")
            if (move && !r.crossed && r.done.length) toast(done, "move", T.tr("رجّعه"), back)
            else toast(done, move ? "move" : "copy", T.tr("افتح مكانه"), function() { sys.reveal(r.dir) })
        }
    }
    Connections {
        target: extractor
        function onFinished(file, error) {
            if (error) win.toast(error, "warn")
            else win.toast(T.tr("الصوت اتحفظ في فولدر الموسيقى"), "music", T.tr("افتح مكانه"), function() { sys.reveal(file) })
        }
    }
    Connections {
        target: cutter
        function onFinished(file, error) {
            if (error) win.toast(error, "warn")
            else win.toast(/\.mp3$/.test(file) ? T.tr("صوت المقطع اتحفظ في فولدر الموسيقى") : T.tr("المقطع اتحفظ في فولدر الفيديوهات"), "cut", T.tr("افتح مكانه"), function() { sys.reveal(file) })
        }
    }
    Intro { id: intro; anchors.fill: parent; z: 9 }
}
