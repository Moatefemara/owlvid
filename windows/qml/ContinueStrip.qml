import QtQuick
import QtQuick.Controls

// «كمّل المشاهدة»: كل اللي لسه مخلصش، جنب بعضه.
Item {
    id: c
    property var items: store.unfinished
    Txt { id: tt; text: T.tr("كمّل المشاهدة"); color: T.text2; font.pixelSize: 13; font.weight: Font.Medium; anchors { left: parent.left; top: parent.top; topMargin: 18 } }
    ListView {
        id: l
        anchors { left: parent.left; right: parent.right; top: tt.bottom; bottom: parent.bottom; topMargin: 8 }
        orientation: ListView.Horizontal
        layoutDirection: Qt.LeftToRight // الشاشة نفسها معكوسة، فأول واحد بيبقى على اليمين
        spacing: 14
        clip: true
        model: c.items
        boundsBehavior: Flickable.StopAtBounds
        MouseArea { anchors.fill: parent; acceptedButtons: Qt.NoButton; z: -1; onWheel: function(w) { l.contentX = Math.max(l.originX, Math.min(l.originX + l.contentWidth - l.width, l.contentX + w.angleDelta.y)) } }
        delegate: Item {
            id: d
            required property var modelData
            required property int index
            width: 210; height: l.height
            Thumb {
                id: th
                path: d.modelData.path
                width: parent.width; height: width * 9 / 16
                radius: 13
                zoom: m.containsMouse ? 1.045 : 1
                Rectangle { anchors.centerIn: parent; width: 44; height: 44; radius: 22; color: m.containsMouse ? T.silver : "#B0101113"
                    Behavior on color { ColorAnimation { duration: 120 } }
                    Icon { anchors.centerIn: parent; name: "play"; size: 23; color: m.containsMouse ? T.bg : T.text } }
                Rectangle { LayoutMirroring.enabled: false; anchors { left: parent.left; bottom: parent.bottom; margins: 9; bottomMargin: 14 } width: lt.width + 12; height: 20; radius: 6; color: "#CC0B0B0C"
                    Txt { id: lt; anchors.centerIn: parent; text: T.left(d.modelData.dur - d.modelData.pos); font.pixelSize: 11; font.weight: Font.Medium } }
                Rectangle { LayoutMirroring.enabled: false; LayoutMirroring.childrenInherit: true; anchors { left: parent.left; right: parent.right; bottom: parent.bottom; margins: 8; bottomMargin: 6 } height: 3; radius: 2; color: "#66FFFFFF"
                    Rectangle { height: 3; radius: 2; color: T.text; width: parent.width * Math.min(1, d.modelData.pos / Math.max(1, d.modelData.dur)) } }
            }
            Txt { text: d.modelData.name; font.pixelSize: 13; font.weight: Font.Medium; elide: Text.ElideRight; anchors { left: parent.left; right: parent.right; top: th.bottom; topMargin: 7; leftMargin: 3; rightMargin: 3 } }
            MouseArea {
                id: m
                anchors.fill: parent
                hoverEnabled: true
                acceptedButtons: Qt.LeftButton | Qt.RightButton
                cursorShape: Qt.PointingHandCursor
                onClicked: function(e) {
                    if (e.button === Qt.RightButton) { var p = mapToItem(null, e.x, e.y); menu.show([{title: d.modelData.name}, {t: T.tr("كمّل"), icon: "play", act: function() { win.playFile(d.modelData.path) }}, {t: T.tr("شيله من هنا"), icon: "close", act: function() { store.forget(d.modelData.path) }}], p.x, p.y) }
                    else win.playFile(d.modelData.path)
                }
            }
        }
    }
}
