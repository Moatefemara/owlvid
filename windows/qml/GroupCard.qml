import QtQuick

// كارت فولدر أو قايمة تشغيل.
Item {
    id: c
    property string name
    property string note
    property string cover
    property string icon: "folder"
    property bool add: false
    property string action: ""
    property real done: 0 // جزء المسلسل اللي اتشاف
    signal go()
    signal open()
    signal menu(real x, real y)
    Rectangle {
        anchors.fill: parent
        anchors.margins: 6
        radius: 16
        color: m.containsMouse ? T.surface : "transparent"
        border.width: c.add ? 1 : 0
        border.color: T.lead
        Behavior on color { ColorAnimation { duration: 120 } }
        Item {
            id: pic
            visible: !c.add
            anchors { left: parent.left; right: parent.right; top: parent.top; margins: 8 }
            height: width * 9 / 16
            Rectangle { x: 14; width: parent.width - 28; height: 20; y: 0; radius: 10; color: T.lead; opacity: 0.55 }
            Rectangle { x: 7; width: parent.width - 14; height: 20; y: 4; radius: 11; color: T.lead }
            Thumb { anchors.fill: parent; anchors.topMargin: 8; path: c.cover; zoom: m.containsMouse ? 1.045 : 1 }
            Rectangle {
                anchors { right: parent.right; bottom: parent.bottom; margins: 8 }
                width: 34; height: 34; radius: 10; color: "#E00C0D0E"
                Icon { anchors.centerIn: parent; name: c.icon; size: 19; color: T.silver }
            }
        }
        Rectangle { visible: c.done > 0; LayoutMirroring.enabled: false; LayoutMirroring.childrenInherit: true; anchors { left: pic.left; right: pic.right; bottom: pic.bottom; margins: 8; bottomMargin: 5 } height: 3; radius: 2; color: "#66FFFFFF"
            Rectangle { height: 3; radius: 2; color: T.text; width: parent.width * c.done } }
        Column {
            visible: c.add
            anchors.centerIn: parent
            spacing: 10
            Rectangle { width: 54; height: 54; radius: 27; color: T.surface2; anchors.horizontalCenter: parent.horizontalCenter; Icon { anchors.centerIn: parent; name: "add"; size: 26 } }
            Txt { text: c.name; font.weight: Font.Medium; anchors.horizontalCenter: parent.horizontalCenter }
        }
        Txt {
            id: nm
            visible: !c.add
            anchors { left: parent.left; right: parent.right; top: pic.bottom; margins: 11; topMargin: 8 }
            text: c.name; font.pixelSize: 14; font.weight: Font.Medium; elide: Text.ElideRight
        }
        Txt {
            visible: !c.add
            anchors { left: nm.left; right: nm.right; top: nm.bottom; topMargin: 1 }
            text: c.note; color: T.text3; font.pixelSize: 12; elide: Text.ElideRight
        }
        MouseArea {
            id: m
            anchors.fill: parent
            hoverEnabled: true
            acceptedButtons: Qt.LeftButton | Qt.RightButton
            cursorShape: Qt.PointingHandCursor
            onClicked: function(e) {
                if (e.button === Qt.RightButton && !c.add) { var p = mapToItem(null, e.x, e.y); c.menu(p.x, p.y) }
                else c.open()
            }
        }
        Btn { visible: c.action !== ""; small: true; icon: "play"; text: c.action; anchors { left: nm.left; top: nm.bottom; topMargin: 25 } onClicked: c.go() }
    }
}
