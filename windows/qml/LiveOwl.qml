import QtQuick
import Owlvid

// البومة بترمش وعينيها ماشية ورا الماوس.
Owl {
    id: owl
    property point eyes: Qt.point(0, 0)
    property var pointer: win.pointer
    readonly property point at: visible ? mapFromItem(null, pointer.x, pointer.y) : Qt.point(0, 0)
    readonly property real dx: at.x - width / 2
    readonly property real dy: at.y - height * 0.46
    readonly property real len: Math.max(1, Math.sqrt(dx * dx + dy * dy))
    readonly property real reach: Math.min(1, len / (width * 1.6))
    lookX: visible ? dx / len * reach : 0
    lookY: visible ? dy / len * reach : 0
    Behavior on lookX { SmoothedAnimation { velocity: 5; duration: 160 } }
    Behavior on lookY { SmoothedAnimation { velocity: 5; duration: 160 } }
    SequentialAnimation {
        running: owl.visible && win.awake
        loops: Animation.Infinite
        PauseAnimation { duration: 3600 }
        NumberAnimation { target: owl; property: "blink"; to: 1; duration: 80 }
        NumberAnimation { target: owl; property: "blink"; to: 0; duration: 120 }
        PauseAnimation { duration: 2300 }
        NumberAnimation { target: owl; property: "blink"; to: 1; duration: 70 }
        NumberAnimation { target: owl; property: "blink"; to: 0; duration: 90 }
        NumberAnimation { target: owl; property: "blink"; to: 1; duration: 70 }
        NumberAnimation { target: owl; property: "blink"; to: 0; duration: 110 }
    }
}
