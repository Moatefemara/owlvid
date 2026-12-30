import QtQuick
import Owlvid

// علامة OWLVID عايشة: بترمش، والبؤبؤ ماشي ورا الماوس، والبرج بيلف.
Eye {
    id: eye
    height: width * 402 / 417
    property var pointer: win.pointer
    property bool turning: width > 70
    property real wide: 1 // مفتوحة قد إيه وهي مش بترمش
    property real lid: 1
    readonly property point at: visible ? mapFromItem(null, pointer.x, pointer.y) : Qt.point(0, 0)
    readonly property real dx: at.x - width * 0.4
    readonly property real dy: at.y - height * 0.5
    readonly property real len: Math.max(1, Math.sqrt(dx * dx + dy * dy))
    readonly property real reach: Math.min(1, len / (width * 1.6))
    open: wide * lid
    lookX: visible ? dx / len * reach : 0
    lookY: visible ? dy / len * reach : 0
    Behavior on lookX { SmoothedAnimation { velocity: 5; duration: 160 } }
    Behavior on lookY { SmoothedAnimation { velocity: 5; duration: 160 } }
    Behavior on wide { NumberAnimation { duration: 620; easing.type: Easing.OutBack; easing.overshoot: 1.2 } }
    function push() { kick.restart() }
    NumberAnimation { id: kick; target: eye; property: "spin"; from: eye.spin % 360; to: eye.spin % 360 + 200; duration: 1100; easing.type: Easing.OutCubic }
    NumberAnimation on spin { running: eye.turning && eye.visible && win.awake && !kick.running; from: 0; to: 360; duration: 16000; loops: Animation.Infinite }
    SequentialAnimation {
        running: eye.visible && win.awake
        loops: Animation.Infinite
        PauseAnimation { duration: 3600 }
        NumberAnimation { target: eye; property: "lid"; to: 0; duration: 90; easing.type: Easing.InQuad }
        NumberAnimation { target: eye; property: "lid"; to: 1; duration: 150; easing.type: Easing.OutQuad }
        PauseAnimation { duration: 2300 }
        NumberAnimation { target: eye; property: "lid"; to: 0; duration: 80 }
        NumberAnimation { target: eye; property: "lid"; to: 1; duration: 100 }
        NumberAnimation { target: eye; property: "lid"; to: 0; duration: 80 }
        NumberAnimation { target: eye; property: "lid"; to: 1; duration: 140 }
    }
}
