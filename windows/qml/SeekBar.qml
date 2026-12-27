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
            visible: player.loopA >= 0
            x: parent.width * player.loopA / Math.max(1, player.duration)
            width: player.loopB > 0 ? parent.width * (player.loopB - player.loopA) / player.duration : 3
            height: 4; y: parent.height + 3; radius: 2
            color: T.grey
        }
    }
    Rectangle {
        x: s.k * s.width - width / 2
        anchors.verticalCenter: parent.verticalCenter
        width: 16; height: 16; radius: 8
        color: "white"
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
        onPressed: function(e) { s.drag = sec(e.x); player.seek(s.drag, false) }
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
    Timer { id: scrub; interval: 60; onTriggered: player.seek(s.drag, false) }
    Timer { id: ask; interval: 35; onTriggered: if (player.hasVideo && player.duration > 0) preview.request(player.path, s.hoverSec) }
    Item {
        visible: s.hot && player.duration > 0
        x: Math.max(0, Math.min(s.width - width, m.mouseX - width / 2))
        y: -height - 4
        width: Math.max(pic.visible ? pic.width + 6 : 0, tt.width + 18)
        height: (pic.visible ? pic.height + 6 : 0) + 24
        Rectangle { visible: pic.visible; width: pic.width + 6; height: pic.height + 6; color: "#101113"; border.color: T.lead; radius: 8; anchors.horizontalCenter: parent.horizontalCenter }
        Image { id: pic; visible: player.hasVideo && preview.source !== "" && status === Image.Ready; source: preview.source; cache: false; y: 3; anchors.horizontalCenter: parent.horizontalCenter }
        Rectangle { anchors { horizontalCenter: parent.horizontalCenter; bottom: parent.bottom } width: tt.width + 16; height: 20; radius: 6; color: "#E0101113"; Txt { id: tt; anchors.centerIn: parent; text: T.time(m.pressed ? s.drag : s.hoverSec); font.pixelSize: 12; font.weight: Font.Medium } }
    }
}
