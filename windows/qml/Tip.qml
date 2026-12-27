import QtQuick
import QtQuick.Controls
ToolTip {
    id: tip
    property bool on: false
    visible: on && text !== ""
    delay: 450
    padding: 0
    contentItem: Txt {
        text: tip.text
        font.pixelSize: 12
        leftPadding: 10; rightPadding: 10; topPadding: 5; bottomPadding: 6
    }
    background: Rectangle { color: "#F0101113"; radius: 8; border.color: T.lead }
    enter: Transition { NumberAnimation { property: "opacity"; from: 0; to: 1; duration: 120 } }
}
