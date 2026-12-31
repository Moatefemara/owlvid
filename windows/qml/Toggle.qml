import QtQuick
Item {
    id: t
    property string label
    property string note
    property bool on: false
    signal toggled(bool v)
    width: parent ? parent.width : 200
    height: Math.max(44, texts.height + 14)
    Column {
        id: texts
        anchors { left: parent.left; right: sw.left; rightMargin: 14; verticalCenter: parent.verticalCenter }
        Txt { text: t.label; font.pixelSize: 14; width: parent.width; wrapMode: Text.WordWrap }
        Txt { visible: t.note; text: t.note; color: T.text3; font.pixelSize: 12; width: parent.width; wrapMode: Text.WordWrap }
    }
    Rectangle {
        id: sw
        anchors { right: parent.right; verticalCenter: parent.verticalCenter }
        width: 42; height: 24; radius: 12
        color: t.on ? T.silver : T.surface2
        border.color: t.on ? T.silver : T.leadLight
        Behavior on color { ColorAnimation { duration: 130 } }
        Rectangle {
            width: 16; height: 16; radius: 8
            y: 4
            x: t.on === T.ar ? 4 : 22 // شغّال: ناحية آخر السطر
            color: t.on ? T.bg : T.grey
            Behavior on x { NumberAnimation { duration: 130; easing.type: Easing.OutCubic } }
        }
    }
    MouseArea { anchors.fill: parent; cursorShape: Qt.PointingHandCursor; onClicked: t.toggled(!t.on) }
}
