import QtQuick
Rectangle {
    id: b
    property string text
    property string icon
    property bool primary: false
    property bool small: false
    signal clicked()
    implicitWidth: row.width + (small ? 26 : 36)
    implicitHeight: small ? 34 : 42
    radius: height / 2
    color: primary ? (m.pressed ? "#BFC3C9" : m.containsMouse ? "#ECEDEF" : T.silver) : (m.pressed ? T.lead : m.containsMouse ? T.hover : T.surface2)
    border.width: primary ? 0 : 1
    border.color: T.lead
    opacity: enabled ? 1 : 0.4
    Behavior on color { ColorAnimation { duration: 110 } }
    Row {
        id: row
        anchors.centerIn: parent
        spacing: 8
        Icon { visible: b.icon; name: b.icon; size: b.small ? 17 : 20; color: b.primary ? T.bg : T.text; anchors.verticalCenter: parent.verticalCenter }
        Txt { text: b.text; color: b.primary ? T.bg : T.text; font.pixelSize: b.small ? 13 : 14; font.weight: Font.Medium; anchors.verticalCenter: parent.verticalCenter }
    }
    MouseArea { id: m; anchors.fill: parent; hoverEnabled: true; cursorShape: Qt.PointingHandCursor; onClicked: b.clicked() }
    Accessible.role: Accessible.Button
    Accessible.name: text
    Accessible.onPressAction: clicked()
}
