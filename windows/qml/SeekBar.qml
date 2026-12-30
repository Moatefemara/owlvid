import QtQuick

// شريط الوقت: معاينة للصورة وإنت واقف عليه، وعلامات تكرار المقطع.
Item {
    id: s
    height: 30
    LayoutMirroring.enabled: false
    LayoutMirroring.childrenInherit: true
    readonly property bool busy: m.pressed
    readonly property bool hot: m.containsMouse || m.pressed
    property real drag: -1
    property var range: null
    readonly property bool clipping: !!range && range.on
    function near(sec) { // اسم العلامة أو الفصل اللي الماوس واقف عليه
        var tol = 7 / Math.max(1, width) * player.duration, m = player.marks
        for (var i = 0; i < m.length; i++) if (Math.abs(m[i].t - sec) < tol) return m[i]
        return null
    }
    function chapterAt(sec) { var c = player.chapters, n = ""; for (var i = 0; i < c.length; i++) if (c[i].t <= sec + 0.01) n = c[i].n; return n }
    readonly property real k: player.duration > 0 ? Math.min(1, (drag >= 0 ? drag : player.position) / player.duration) : 0
    readonly property real hoverSec: Math.max(0, Math.min(1, m.mouseX / Math.max(1, width))) * player.duration

    Rectangle {
        id: tr
        anchors.verticalCenter: parent.verticalCenter
        width: parent.width
        height: s.hot ? 7 : 4
        radius: height / 2
        color: "#40FFFFFF"
        Behavior on height { NumberAnimation { duration: 110 } }
        Rectangle { visible: s.hot; height: parent.height; radius: parent.radius; width: Math.max(0, Math.min(parent.width, m.mouseX)); color: "#30FFFFFF" }
        Rectangle { height: parent.height; radius: parent.radius; width: parent.width * s.k; color: T.text }
        Rectangle {
            visible: player.loopA >= 0 && !s.clipping
            x: parent.width * player.loopA / Math.max(1, player.duration)
            width: player.loopB > 0 ? parent.width * (player.loopB - player.loopA) / player.duration : 3
            height: 4; y: parent.height + 3; radius: 2
            color: T.grey
        }
        Repeater { // الفصول
            model: player.duration > 0 ? player.chapters : []
            Rectangle { required property var modelData; visible: modelData.t > 0.5; x: tr.width * modelData.t / player.duration - 1; width: 2; height: tr.height; color: "#0E0F10" }
        }
        Rectangle { visible: s.clipping; color: "#66F2F3F4"; radius: 3; height: 16; y: (tr.height - 16) / 2; x: s.clipping ? tr.width * s.range.a / Math.max(1, player.duration) : 0; width: s.clipping ? tr.width * (s.range.b - s.range.a) / Math.max(1, player.duration) : 0 }
    }
    Repeater { // العلامات
        model: player.duration > 0 ? player.marks : []
        Rectangle { required property var modelData; x: s.width * modelData.t / player.duration - 4; y: s.height / 2 - 14; width: 8; height: 8; rotation: 45; color: T.text; border.color: "#0E0F10"; border.width: 1
            scale: 0; Component.onCompleted: scale = 1; Behavior on scale { NumberAnimation { duration: 260; easing.type: Easing.OutBack } } }
    }
    Rectangle {
        x: s.k * s.width - width / 2
        anchors.verticalCenter: parent.verticalCenter
        width: 16; height: 16; radius: 8
        color: "white"
        visible: !s.clipping
        scale: m.pressed ? 1.15 : s.hot ? 1 : 0
        Behavior on scale { NumberAnimation { duration: 110 } }
    }
    MouseArea {
        id: m
        anchors.fill: parent
        hoverEnabled: true
        cursorShape: Qt.PointingHandCursor
        preventStealing: true
        function sec(x) { return Math.max(0, Math.min(1, x / width)) * player.duration }
        onPressed: function(e) { var mk = s.near(sec(e.x)); s.drag = mk ? mk.t : sec(e.x); player.seek(s.drag, false) }
        onPositionChanged: function(e) {
            if (pressed) { s.drag = sec(e.x); scrub.restart() }
            ask.restart()
        }
        onReleased: { scrub.stop(); player.seek(s.drag, true); s.drag = -1 }
        onCanceled: s.drag = -1
        onEntered: ask.restart()
        onExited: { ask.stop(); preview.clear() }
        onWheel: function(w) { player.seekBy(w.angleDelta.y > 0 ? 5 : -5) }
    }
    Repeater { // طرفين المقطع
        model: s.clipping ? 2 : 0
        Rectangle {
            id: hnd
            required property int index
            readonly property real at: index ? s.range.b : s.range.a
            x: s.width * at / Math.max(1, player.duration) - width / 2
            anchors.verticalCenter: parent.verticalCenter
            width: 12; height: 28; radius: 5; color: "white"
            Rectangle { anchors.centerIn: parent; width: 2; height: 12; radius: 1; color: T.leadLight }
            MouseArea {
                anchors { fill: parent; margins: -8 }
                cursorShape: Qt.SizeHorCursor
                hoverEnabled: true
                preventStealing: true
                function sec(e) { return Math.max(0, Math.min(1, mapToItem(s, e.x, e.y).x / s.width)) * player.duration }
                onPositionChanged: function(e) { if (pressed) { s.range.put(hnd.index === 0, sec(e)); if (!hs.running) hs.start() } }
                onReleased: { hs.stop(); player.seek(hnd.at, true) }
            }
            Timer { id: hs; interval: 70; onTriggered: player.seek(hnd.at, false) }
        }
    }
    Timer { id: scrub; interval: 60; onTriggered: player.seek(s.drag, false) }
    Timer { id: ask; interval: 35; onTriggered: if (player.hasVideo && player.duration > 0) preview.request(player.path, s.hoverSec) }
    Item {
        id: bub
        visible: s.hot && player.duration > 0
        x: Math.max(0, Math.min(s.width - width, m.mouseX - width / 2))
        y: -height - 4
        readonly property var mk: s.hot ? s.near(s.hoverSec) : null
        readonly property string word: mk && mk.n ? mk.n : s.chapterAt(m.pressed ? s.drag : s.hoverSec)
        width: Math.max(pic.visible ? pic.width + 6 : 0, tt.width + 18)
        height: (pic.visible ? pic.height + 6 : 0) + 24
        Rectangle { visible: pic.visible; width: pic.width + 6; height: pic.height + 6; color: "#0C0D0E"; border.color: T.lead; radius: 8; anchors.horizontalCenter: parent.horizontalCenter }
        Image { id: pic; visible: player.hasVideo && preview.source !== "" && status === Image.Ready; source: preview.source; cache: false; y: 3; anchors.horizontalCenter: parent.horizontalCenter }
        Rectangle { anchors { horizontalCenter: parent.horizontalCenter; bottom: parent.bottom } width: tt.width + 16; height: 20; radius: 6; color: "#E00C0D0E"; Txt { id: tt; anchors.centerIn: parent; text: "\u200E" + T.time(m.pressed ? s.drag : s.hoverSec) + (bub.word ? "  " + bub.word : ""); elide: Text.ElideRight; width: Math.min(implicitWidth, 260); font.pixelSize: 12; font.weight: Font.Medium } }
    }
}
