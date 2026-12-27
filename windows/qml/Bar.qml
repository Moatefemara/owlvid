import QtQuick
import QtQuick.Controls
ScrollBar {
    id: s
    policy: size < 1 ? ScrollBar.AsNeeded : ScrollBar.AlwaysOff
    minimumSize: 0.08
    contentItem: Rectangle {
        implicitWidth: 7
        radius: 4
        color: s.pressed ? T.grey : s.hovered ? T.leadLight : T.lead
        opacity: s.active || s.hovered ? 1 : 0.6
    }
    background: null
}
