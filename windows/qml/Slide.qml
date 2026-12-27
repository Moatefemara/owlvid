import QtQuick

// سطر فيه اسم وقيمة وشريط سحب. دبل كليك بيرجّع الأصل.
Item {
    id: s
    property string label
    property real from: 0
    property real to: 100
    property real value: 0
    property real def: 0
    property real stepSize: 1
    property string shown: Math.round(value)
    signal moved(real v)
    width: parent ? parent.width : 200
    height: 50
    Txt { id: l; text: s.label; font.pixelSize: 14; anchors.left: parent.left; anchors.top: parent.top }
    Txt { text: s.shown; color: T.text2; font.pixelSize: 13; anchors.right: parent.right; anchors.top: parent.top }
    Item {
        id: track
        // الشمال أقل واليمين أكتر، زي أي شريط صوت
        LayoutMirroring.enabled: false
        anchors { left: parent.left; right: parent.right; bottom: parent.bottom }
        height: 26
        readonly property real k: (s.value - s.from) / (s.to - s.from)
        readonly property real k0: (Math.max(s.from, Math.min(s.to, s.from < 0 ? 0 : s.from)) - s.from) / (s.to - s.from)
        Rectangle { anchors.verticalCenter: parent.verticalCenter; width: parent.width; height: 4; radius: 2; color: T.lead }
        Rectangle {
            anchors.verticalCenter: parent.verticalCenter
            x: Math.min(track.k, track.k0) * track.width
            width: Math.abs(track.k - track.k0) * track.width
            height: 4; radius: 2; color: T.silver
        }
        Rectangle {
            x: track.k * (track.width - width)
            anchors.verticalCenter: parent.verticalCenter
            width: 16; height: 16; radius: 8
            color: T.text
            scale: m.pressed ? 1.15 : m.containsMouse ? 1.05 : 0.9
            Behavior on scale { NumberAnimation { duration: 90 } }
        }
        MouseArea {
            id: m
            anchors.fill: parent
            hoverEnabled: true
            preventStealing: true
            cursorShape: Qt.PointingHandCursor
            function put(x) {
                var v = s.from + Math.max(0, Math.min(1, (x - 8) / (width - 16))) * (s.to - s.from)
                v = Math.round(v / s.stepSize) * s.stepSize
                if (s.from < 0 && Math.abs(v) < (s.to - s.from) * 0.025) v = 0
                s.moved(v)
            }
            onPressed: function(e) { put(e.x) }
            onPositionChanged: function(e) { if (pressed) put(e.x) }
            onDoubleClicked: s.moved(s.def)
            onWheel: function(w) { s.moved(Math.max(s.from, Math.min(s.to, s.value + (w.angleDelta.y > 0 ? 1 : -1) * Math.max(s.stepSize, (s.to - s.from) / 40)))) }
        }
    }
}
