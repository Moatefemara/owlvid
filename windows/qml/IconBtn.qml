import QtQuick
Item {
    id: b
    property string icon
    property string tip
    property int size: 40
    property int iconSize: 22
    property color color: T.text
    property bool on: false
    property bool dim: false
    property bool overVideo: false
    property alias hovered: m.containsMouse
    signal clicked()
    width: size
    height: size
    opacity: enabled ? 1 : 0.32
    Rectangle {
        anchors.fill: parent
        radius: width / 2
        color: b.overVideo ? "#FFFFFF" : T.leadLight
        opacity: m.pressed ? 0.34 : m.containsMouse ? 0.2 : b.on ? 0.16 : 0
        Behavior on opacity { NumberAnimation { duration: 110 } }
    }
    Icon {
        anchors.centerIn: parent
        name: b.icon
        size: b.iconSize
        color: b.dim && !m.containsMouse ? T.grey : b.color
        scale: m.pressed ? 0.9 : 1
        Behavior on scale { NumberAnimation { duration: 90 } }
    }
    Rectangle {
        visible: b.on
        width: 4; height: 4; radius: 2
        color: T.silver
        anchors.horizontalCenter: parent.horizontalCenter
        anchors.bottom: parent.bottom
        anchors.bottomMargin: 2
    }
    MouseArea {
        id: m
        anchors.fill: parent
        hoverEnabled: true
        cursorShape: Qt.PointingHandCursor
        onClicked: b.clicked()
    }
    Tip { on: m.containsMouse && !m.pressed; text: b.tip }
    Accessible.role: Accessible.Button
    Accessible.name: tip
    Accessible.onPressAction: clicked()
}
