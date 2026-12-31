import QtQuick
import QtQuick.Window
import Owlvid

Item {
    id: p
    property string mode: "full" // full = مالي الشباك، dock = صغير فوق المكتبة، mini = شباك صغير لوحده
    property bool locked: false
    property alias panel: side.kind
    property bool held: false
    property real boost: 2
    property alias clipBar: clipBar
    Binding { target: player; property: "askNext"; value: p.mode === "full" && win.awake }
    property bool awake: true
    readonly property bool idle: !player.paused && !player.ended && !player.error && player.hasVideo
    readonly property bool controls: mode === "full" && !locked && (awake || !idle || seek.busy || menu.opened || side.shown || clipBar.on) && !next.shown
    LayoutMirroring.enabled: false
    LayoutMirroring.childrenInherit: true
    clip: true

    readonly property bool lift: controls
    onLiftChanged: player.liftSubs(lift)
    function poke() { awake = true; hide.restart() }
    function flashResume(sec) { chip.sec = sec; chip.on = true; chipT.restart() }
    onModeChanged: { side.kind = ""; locked = false; clipBar.stop(); if (mode !== "full" && player.upNext) player.goNext(); poke() }

    Timer { id: hide; interval: 2600; onTriggered: if (!barHover.hovered && !topHover.hovered) p.awake = false; else restart() }

    Rectangle { anchors.fill: parent; color: "black" }
    VideoItem { id: video; objectName: "video"; anchors.fill: parent; player: win.engine }
    Rectangle { anchors.fill: parent; color: "black"; visible: !player.hasVideo }

    // ملف صوت بس، أو صوت في الخلفية
    Column {
        visible: player.active && !player.hasVideo && !player.loading && !player.error && p.mode === "full"
        anchors.centerIn: parent
        spacing: 18
        LiveEye { width: 210; anchors.horizontalCenter: parent.horizontalCenter }
        Txt { text: player.name; font.pixelSize: 19; font.weight: Font.Medium; anchors.horizontalCenter: parent.horizontalCenter; width: Math.min(implicitWidth, p.width - 80); elide: Text.ElideRight }
    }
    LiveEye { visible: player.active && !player.hasVideo && p.mode !== "full"; anchors.centerIn: parent; width: 96 }
    Rectangle { anchors.fill: parent; color: "black"; opacity: win.dim; visible: win.dim > 0 }

    // تحميل: العين صاحية لحد ما الصورة تيجي
    LiveEye {
        anchors.centerIn: parent
        width: 110
        opacity: player.loading && slow.done && p.mode === "full" ? 1 : 0
        visible: opacity > 0
        Behavior on opacity { NumberAnimation { duration: 180 } }
        Timer { id: slow; property bool done: false; interval: 450; running: player.loading; onTriggered: done = true; onRunningChanged: if (running) done = false }
    }

    // الماوس على الصورة
    MouseArea {
        id: mouse
        anchors.fill: parent
        hoverEnabled: true
        acceptedButtons: Qt.LeftButton | Qt.RightButton | Qt.MiddleButton
        cursorShape: p.mode === "full" && !p.awake && p.idle ? Qt.BlankCursor : p.mode === "dock" ? Qt.PointingHandCursor : Qt.ArrowCursor
        property point start
        property bool moved: false
        property bool twice: false
        onPositionChanged: function(e) {
            p.poke()
            if (!(pressedButtons & Qt.LeftButton) || p.locked || p.mode === "dock") return
            var dx = e.x - start.x, dy = e.y - start.y
            if (!moved && Math.abs(dx) + Math.abs(dy) < 9) return
            hold.stop()
            if (p.held) { // وإنت ضاغط: يمين أسرع، وشمال أبطأ
                var want = Math.max(0.25, Math.min(4, Math.round((2 + dx / 90) * 4) / 4))
                if (want !== p.boost) { p.boost = want; player.speed = want }
                return
            }
            if (player.zoom > 1 && p.mode === "full") { moved = true; player.pan(dx / width, dy / height); start = Qt.point(e.x, e.y) }
            else if (!moved && win.visibility !== Window.FullScreen && win.visibility !== Window.Maximized) { moved = true; win.startSystemMove() }
            else moved = true
        }
        onPressed: function(e) { p.poke(); start = Qt.point(e.x, e.y); moved = false; if (e.button === Qt.LeftButton && !p.locked && p.mode === "full" && player.hasVideo) hold.restart() }
        onReleased: function(e) {
            hold.stop()
            if (p.held) { p.held = false; moved = true; player.holdSpeed(false) }
        }
        onClicked: function(e) {
            if (moved) return
            if (p.locked) { win.hud("lock", T.tr("المشغّل مقفول، دوس على القفل الأول")); return }
            if (e.button === Qt.RightButton) { if (p.mode !== "dock") win.playerMenu(e.x, e.y, p); return }
            if (e.button === Qt.MiddleButton) { win.act("mute", 0); return }
            if (p.mode === "dock") { win.showPlayer(); return }
            if (side.shown) { side.kind = ""; return }
            if (twice) { twice = false; return }
            single.restart()
        }
        onDoubleClicked: function(e) { if (e.button !== Qt.LeftButton || p.locked || p.mode === "dock") return; single.stop(); twice = true; p.mode === "mini" ? win.mini(false) : win.act("full", 0) }
        onWheel: function(w) {
            if (p.locked) return
            if (w.modifiers & Qt.ControlModifier) win.act("zoom", w.angleDelta.y > 0 ? 1.12 : 1 / 1.12)
            else win.act("volume", w.angleDelta.y > 0 ? 5 : -5)
        }
        Timer { id: single; interval: 210; onTriggered: win.act("toggle", 0) }
        Timer { id: hold; interval: 480; onTriggered: if (!player.paused) { p.boost = 2; p.held = true; player.holdSpeed(true) } }
    }

    Rectangle {
        visible: p.held
        anchors { horizontalCenter: parent.horizontalCenter; top: parent.top; topMargin: 26 }
        width: hr.width + 28; height: 34; radius: 17; color: T.silver
        Row { id: hr; anchors.centerIn: parent; spacing: 7; Icon { name: "speed"; size: 18; color: T.bg; anchors.verticalCenter: parent.verticalCenter } Txt { text: T.speed(p.boost); color: T.bg; font.weight: Font.Medium; font.pixelSize: 13; anchors.verticalCenter: parent.verticalCenter } }
    }

    // فوق
    Item {
        id: topBar
        LayoutMirroring.enabled: !T.ar // الرجوع ناحية أول الكلام
        LayoutMirroring.childrenInherit: true
        width: Math.min(parent.width, side.x); height: 84
        opacity: p.controls ? 1 : 0
        visible: opacity > 0
        Behavior on opacity { NumberAnimation { duration: 170 } }
        Rectangle { anchors.fill: parent; anchors.bottomMargin: -26; gradient: Gradient { GradientStop { position: 0; color: "#C8000000" } GradientStop { position: 1; color: "#00000000" } } }
        HoverHandler { id: topHover }
        IconBtn { id: bk; overVideo: true; icon: "back"; size: 44; iconSize: 25; tip: T.tr("رجوع للمكتبة"); anchors { right: parent.right; top: parent.top; margins: 12 } onClicked: win.act("back", 0) }
        Txt {
            text: player.name
            font.pixelSize: 17; font.weight: Font.Medium
            elide: Text.ElideRight
            horizontalAlignment: Text.AlignRight
            anchors { right: bk.left; left: tl.right; rightMargin: 8; leftMargin: 20; verticalCenter: bk.verticalCenter }
        }
        Row {
            id: tl
            anchors { left: parent.left; top: parent.top; margins: 12 }
            spacing: 2
            IconBtn { overVideo: true; size: 42; icon: "lock"; tip: T.tr("اقفل الأزرار والكيبورد"); onClicked: win.act("lock", 0) }
            IconBtn { overVideo: true; size: 42; icon: "pin"; on: win.onTop; tip: win.onTop ? T.tr("مبقاش فوق كل الشبابيك") : T.tr("خليه فوق كل الشبابيك"); onClicked: win.act("ontop", 0) }
            IconBtn { overVideo: true; size: 42; icon: "headphones"; tip: T.tr("صوت بس في الخلفية"); onClicked: win.goBackground() }
            Rectangle {
                id: slp
                visible: player.sleepLeft !== 0
                width: slr.width + 22; height: 30; radius: 15
                anchors.verticalCenter: parent.verticalCenter
                color: T.silver
                Row { id: slr; anchors.centerIn: parent; spacing: 6; Icon { name: "timer"; size: 16; color: T.bg; anchors.verticalCenter: parent.verticalCenter } Txt { text: player.sleepLeft < 0 ? T.tr("آخر الفيديو") : T.time(player.sleepLeft); color: T.bg; font.pixelSize: 13; font.weight: Font.Medium; anchors.verticalCenter: parent.verticalCenter } }
                MouseArea { id: slm; anchors.fill: parent; hoverEnabled: true; cursorShape: Qt.PointingHandCursor; onClicked: menu.at(slp, win.sleepItems(), 210) }
                Tip { on: slm.containsMouse; text: T.tr("مؤقت النوم") }
            }
        }
    }

    // تحت
    Item {
        id: bottomBar
        width: Math.min(parent.width, side.x); height: 104
        anchors.bottom: parent.bottom
        opacity: p.controls ? 1 : 0
        visible: opacity > 0
        Behavior on opacity { NumberAnimation { duration: 170 } }
        Rectangle { anchors.fill: parent; anchors.topMargin: -40; gradient: Gradient { GradientStop { position: 0; color: "#00000000" } GradientStop { position: 0.55; color: "#A0000000" } GradientStop { position: 1; color: "#E0000000" } } }
        MouseArea { anchors.fill: parent; anchors.topMargin: 24; hoverEnabled: true; onPositionChanged: p.poke(); onWheel: function(w) { win.act("volume", w.angleDelta.y > 0 ? 5 : -5) } }
        HoverHandler { id: barHover }
        SeekBar { id: seek; range: clipBar; anchors { left: parent.left; right: parent.right; top: parent.top; leftMargin: 22; rightMargin: 22; topMargin: 10 } }
        Row {
            anchors { left: parent.left; leftMargin: 14; bottom: parent.bottom; bottomMargin: 10 }
            spacing: 2
            IconBtn { overVideo: true; size: 46; iconSize: 29; icon: player.ended ? "replay" : player.paused ? "play" : "pause"; tip: player.ended ? T.tr("من الأول") : player.paused ? T.tr("تشغيل") : T.tr("إيقاف مؤقت"); onClicked: win.act("toggle", 0) }
            IconBtn { overVideo: true; size: 42; anchors.verticalCenter: parent.verticalCenter; icon: "prev"; enabled: player.active; tip: T.tr("السابق"); onClicked: win.act("prev", 0) }
            IconBtn { overVideo: true; size: 42; anchors.verticalCenter: parent.verticalCenter; icon: "next"; enabled: player.hasNext; tip: T.tr("التالي"); onClicked: win.act("next", 0) }
            IconBtn { visible: bottomBar.width > 740; overVideo: true; size: 42; iconSize: 25; anchors.verticalCenter: parent.verticalCenter; icon: "back10"; tip: T.tr("رجوع 10 ثواني"); onClicked: win.act("seek", -10) }
            IconBtn { visible: bottomBar.width > 740; overVideo: true; size: 42; iconSize: 25; anchors.verticalCenter: parent.verticalCenter; icon: "fwd10"; tip: T.tr("قدّام 10 ثواني"); onClicked: win.act("seek", 10) }
            Item {
                id: vol
                anchors.verticalCenter: parent.verticalCenter
                height: 42
                width: 42 + (open ? 104 : 0)
                readonly property bool open: vh.hovered || vm.pressed || bottomBar.width > 1000
                Behavior on width { NumberAnimation { duration: 150; easing.type: Easing.OutCubic } }
                clip: true
                HoverHandler { id: vh }
                IconBtn { overVideo: true; size: 42; icon: player.muted || player.volume === 0 ? "mute" : player.volume < 50 ? "volume1" : "volume"; tip: player.muted ? T.tr("رجّع الصوت") : T.tr("اكتم الصوت"); onClicked: win.act("mute", 0) }
                Item {
                    x: 46; width: 88; height: parent.height
                    Rectangle { anchors.verticalCenter: parent.verticalCenter; width: parent.width; height: 4; radius: 2; color: "#50FFFFFF"; Rectangle { height: 4; radius: 2; color: "white"; width: parent.width * (player.muted ? 0 : player.volume / 100) } }
                    Rectangle { width: 13; height: 13; radius: 7; color: "white"; anchors.verticalCenter: parent.verticalCenter; x: (player.muted ? 0 : player.volume / 100) * (parent.width - 13) }
                    MouseArea { id: vm; anchors { fill: parent; leftMargin: -4; rightMargin: -6 } cursorShape: Qt.PointingHandCursor; preventStealing: true
                        function put(x) { player.volume = Math.round(Math.max(0, Math.min(1, (x - 4) / 88)) * 100) }
                        onPressed: function(e) { put(e.x) } onPositionChanged: function(e) { if (pressed) put(e.x) } onWheel: function(w) { win.act("volume", w.angleDelta.y > 0 ? 5 : -5) } }
                }
            }
            Txt { anchors.verticalCenter: parent.verticalCenter; leftPadding: 8; font.pixelSize: 14; font.weight: Font.Medium
                property bool remain: false
                text: (remain ? "-" + T.time(player.duration - player.position) : T.time(seek.drag >= 0 ? seek.drag : player.position)) + "  /  " + T.time(player.duration)
                MouseArea { anchors.fill: parent; cursorShape: Qt.PointingHandCursor; onClicked: parent.remain = !parent.remain } }
        }
        Row {
            anchors { right: parent.right; rightMargin: 14; bottom: parent.bottom; bottomMargin: 12 }
            spacing: 2
            Rectangle {
                id: spd
                width: Math.max(46, stx.width + 20); height: 30; radius: 15
                anchors.verticalCenter: parent.verticalCenter
                color: player.speed !== 1 && !p.held ? T.silver : spm.containsMouse ? "#40FFFFFF" : "#22FFFFFF"
                Txt { id: stx; anchors.centerIn: parent; text: T.speed(p.held ? 1 : player.speed); font.pixelSize: 13; font.weight: Font.Medium; color: player.speed !== 1 && !p.held ? T.bg : T.text }
                MouseArea { id: spm; anchors.fill: parent; hoverEnabled: true; cursorShape: Qt.PointingHandCursor; onClicked: menu.at(spd, win.speedItems(), 170); onWheel: function(w) { win.act("speed", w.angleDelta.y > 0 ? 1 : -1) } }
                Tip { on: spm.containsMouse; text: T.tr("سرعة التشغيل") }
            }
            IconBtn { id: mkb; visible: bottomBar.width > 840; overVideo: true; size: 42; icon: "mark"; on: side.kind === "marks"; tip: T.tr("حط علامة هنا، وكليك يمين يفتح العلامات"); onClicked: win.act("mark", 0); TapHandler { acceptedButtons: Qt.RightButton; onTapped: side.kind = side.kind === "marks" ? "" : "marks" } }
            IconBtn { visible: bottomBar.width > 840; overVideo: true; size: 42; icon: "cut"; on: clipBar.on; tip: T.tr("قص مقطع"); onClicked: win.act("clip", 0) }
            IconBtn { visible: bottomBar.width > 480; overVideo: true; size: 42; icon: "subs"; on: side.kind === "subs"; tip: T.tr("الترجمة"); onClicked: side.kind = side.kind === "subs" ? "" : "subs" }
            IconBtn { id: aub; visible: player.audioTracks.length > 1; overVideo: true; size: 42; icon: "music"; tip: T.tr("لغة الصوت"); onClicked: menu.at(aub, win.audioItems(), 220) }
            IconBtn { id: asb; visible: bottomBar.width > 640; overVideo: true; size: 42; icon: "aspect"; on: player.aspect !== 0; tip: T.tr("أبعاد الصورة"); onClicked: menu.at(asb, win.aspectItems(), 190) }
            IconBtn { overVideo: true; size: 42; icon: "tune"; on: side.kind === "tune"; tip: T.tr("الصوت والصورة"); onClicked: side.kind = side.kind === "tune" ? "" : "tune" }
            IconBtn { overVideo: true; size: 42; icon: "queue"; on: side.kind === "queue"; tip: T.tr("القايمة"); onClicked: side.kind = side.kind === "queue" ? "" : "queue" }
            IconBtn { overVideo: true; size: 42; icon: "pip"; tip: T.tr("شباك صغير فوق شغلك"); onClicked: win.act("mini", 0) }
            IconBtn { overVideo: true; size: 42; icon: win.visibility === Window.FullScreen ? "unfull" : "full"; tip: win.visibility === Window.FullScreen ? T.tr("اخرج من ملء الشاشة") : T.tr("ملء الشاشة"); onClicked: win.act("full", 0) }
        }
    }

    ClipBar {
        id: clipBar
        visible: opacity > 0 && p.mode === "full"
        opacity: on ? 1 : 0
        Behavior on opacity { NumberAnimation { duration: 170 } }
        width: Math.min(700, topBar.width - 40)
        x: (topBar.width - width) / 2
        y: p.height - 186 + (on ? 0 : 18)
        Behavior on y { NumberAnimation { duration: 200; easing.type: Easing.OutCubic } }
    }

    // اللي بعده: كارت بعدّ خمس ثواني
    Rectangle {
        id: next
        readonly property bool shown: player.upNext !== "" && p.mode === "full"
        visible: opacity > 0
        opacity: shown ? 1 : 0
        Behavior on opacity { NumberAnimation { duration: 200 } }
        anchors { right: parent.right; bottom: parent.bottom; rightMargin: 34; bottomMargin: shown ? 38 : 14 }
        Behavior on anchors.bottomMargin { NumberAnimation { duration: 320; easing.type: Easing.OutBack } }
        width: 400; height: 176; radius: 22
        color: "#F2121415"; border.color: T.leadLight
        LayoutMirroring.enabled: T.ar
        LayoutMirroring.childrenInherit: true
        MouseArea { anchors.fill: parent; hoverEnabled: true }
        property string path: shown && player.index + 1 < player.queue.length ? player.queue[player.index + 1] : ""
        Thumb { id: nth; path: next.path; radius: 12; width: 144; height: 81; anchors { left: parent.left; top: parent.top; margins: 18 } }
        Txt { id: nl; text: T.tr("اللي بعده"); color: T.text2; font.pixelSize: 13; anchors { left: nth.right; leftMargin: 14; top: nth.top; topMargin: 4 } }
        Txt { text: player.upNext; font.pixelSize: 15; font.weight: Font.Medium; wrapMode: Text.Wrap; maximumLineCount: 2; elide: Text.ElideRight; anchors { left: nl.left; right: parent.right; rightMargin: 16; top: nl.bottom; topMargin: 3 } }
        Rectangle { LayoutMirroring.enabled: false; LayoutMirroring.childrenInherit: true; anchors { left: parent.left; right: parent.right; margins: 18; top: nth.bottom; topMargin: 11 } height: 4; radius: 2; color: T.lead
            Rectangle { id: nbar; height: 4; radius: 2; color: T.text; width: 0 } }
        NumberAnimation { target: nbar; property: "width"; from: 0; to: next.width - 36; duration: 5000; running: next.shown; onFinished: if (next.shown) player.goNext() }
        Row { anchors { left: parent.left; bottom: parent.bottom; margins: 16; bottomMargin: 14 } spacing: 9
            Btn { small: true; primary: true; icon: "play"; text: T.tr("شغّله دلوقتي"); onClicked: player.goNext() }
            Btn { small: true; text: T.tr("خليني هنا"); onClicked: { player.stayHere(); p.poke() } } }
    }

    // كمّلت من مكان ما وقفت
    Rectangle {
        id: chip
        property real sec: 0
        property bool on: false
        visible: opacity > 0 && p.mode === "full"
        opacity: on && !clipBar.on && !next.shown ? 1 : 0
        Behavior on opacity { NumberAnimation { duration: 180 } }
        anchors { right: parent.right; rightMargin: 26; bottom: parent.bottom; bottomMargin: 122 }
        width: cr.width + 34; height: 40; radius: 20
        color: cma.containsMouse ? "#F0282C30" : "#E617191B"; border.color: T.leadLight
        Row {
            id: cr
            LayoutMirroring.enabled: T.ar
            LayoutMirroring.childrenInherit: true
            anchors.centerIn: parent
            spacing: 10
            Txt { text: T.tr("كمّلت من ") + T.time(chip.sec); color: T.text2; font.pixelSize: 14; anchors.verticalCenter: parent.verticalCenter }
            Txt { text: T.tr("ابدأ من الأول"); font.weight: Font.Medium; font.pixelSize: 14; anchors.verticalCenter: parent.verticalCenter }
        }
        MouseArea { id: cma; anchors.fill: parent; hoverEnabled: true; cursorShape: Qt.PointingHandCursor; onClicked: { player.seek(0); chip.on = false } }
        Timer { id: chipT; interval: 6000; onTriggered: cma.containsMouse ? restart() : chip.on = false }
        Connections { target: player; function onFileChanged() { chip.on = false } }
    }

    // غلط
    Column {
        visible: player.error !== "" && p.mode === "full"
        anchors.centerIn: parent
        spacing: 16
        LiveEye { width: 150; wide: 0.34; anchors.horizontalCenter: parent.horizontalCenter }
        Txt { text: player.error; horizontalAlignment: Text.AlignHCenter; color: T.text2; font.pixelSize: 16; lineHeight: 1.25; anchors.horizontalCenter: parent.horizontalCenter }
        Row {
            anchors.horizontalCenter: parent.horizontalCenter
            spacing: 10
            Btn { visible: player.hasNext; text: T.tr("شغّل اللي بعده"); primary: true; onClicked: player.next() }
            Btn { text: T.tr("رجوع للمكتبة"); onClicked: win.closePlayer() }
        }
    }

    Panel { id: side; height: parent.height; onClose: kind = "" }

    // القفل
    Item {
        anchors.fill: parent
        visible: p.locked
        Rectangle {
            width: 56; height: 56; radius: 28
            anchors { right: parent.right; rightMargin: 26; bottom: parent.bottom; bottomMargin: 40 }
            color: lm.containsMouse ? T.silver : "#D90C0D0E"
            opacity: p.awake ? 1 : 0
            Behavior on opacity { NumberAnimation { duration: 170 } }
            Icon { anchors.centerIn: parent; name: "lock"; size: 26; color: lm.containsMouse ? T.bg : T.text }
            MouseArea { id: lm; anchors.fill: parent; hoverEnabled: true; cursorShape: Qt.PointingHandCursor; onPositionChanged: p.poke(); onClicked: win.act("lock", 0) }
            Tip { on: lm.containsMouse; text: T.tr("افتح القفل") }
        }
    }

    // الشباك الصغير، والمشغّل المركون فوق المكتبة
    Item {
        anchors.fill: parent
        visible: p.mode !== "full"
        HoverHandler { id: mh }
        Rectangle { anchors.fill: parent; color: "transparent"; border.color: T.lead; border.width: p.mode === "dock" ? 1 : 0 }
        Item {
            anchors.fill: parent
            opacity: mh.hovered || player.paused ? 1 : 0
            Behavior on opacity { NumberAnimation { duration: 140 } }
            Rectangle { anchors.fill: parent; color: "#59000000" }
            Row {
                anchors.centerIn: parent
                spacing: 8
                IconBtn { overVideo: true; size: 40; icon: "back10"; onClicked: player.seekBy(-10); anchors.verticalCenter: parent.verticalCenter }
                IconBtn { overVideo: true; size: 52; iconSize: 32; icon: player.ended ? "replay" : player.paused ? "play" : "pause"; onClicked: player.togglePause() }
                IconBtn { overVideo: true; size: 40; icon: "fwd10"; onClicked: player.seekBy(10); anchors.verticalCenter: parent.verticalCenter }
            }
            IconBtn { overVideo: true; size: 34; iconSize: 18; icon: "close"; tip: T.tr("اقفل الفيديو"); anchors { right: parent.right; top: parent.top; margins: 6 } onClicked: win.closePlayer() }
            IconBtn { overVideo: true; size: 34; iconSize: 19; icon: "full"; tip: T.tr("كبّره"); anchors { left: parent.left; top: parent.top; margins: 6 } onClicked: p.mode === "mini" ? win.mini(false) : win.showPlayer() }
        }
        Rectangle {
            anchors { left: parent.left; right: parent.right; bottom: parent.bottom }
            height: sm2.containsMouse ? 8 : 4
            color: "#50FFFFFF"
            Rectangle { height: parent.height; color: "white"; width: player.duration > 0 ? parent.width * player.position / player.duration : 0 }
            MouseArea { id: sm2; anchors { fill: parent; topMargin: -8 } hoverEnabled: true; cursorShape: Qt.PointingHandCursor; onClicked: function(e) { player.seek(e.x / width * player.duration) } }
        }
        MouseArea { visible: p.mode === "mini"; width: 18; height: 18; anchors { right: parent.right; bottom: parent.bottom } cursorShape: Qt.SizeFDiagCursor; onPressed: win.startSystemResize(Qt.RightEdge | Qt.BottomEdge) }
        MouseArea { visible: p.mode === "mini"; width: 18; height: 18; anchors { left: parent.left; bottom: parent.bottom } cursorShape: Qt.SizeBDiagCursor; onPressed: win.startSystemResize(Qt.LeftEdge | Qt.BottomEdge) }
    }
}
