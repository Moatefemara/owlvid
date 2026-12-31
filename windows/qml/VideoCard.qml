import QtQuick

Item {
    id: c
    required property int index
    required property string path
    required property string name
    required property string folder
    required property double size
    required property double duration
    required property string quality
    required property double progress
    required property bool missing
    required property bool seen
    required property string label
    property bool editing: false
    property bool picking: false // في وضع الاختيار
    property bool picked: false
    signal open()
    signal menu(real x, real y)
    signal move(int to)
    signal drop()
    signal pick(bool range)

    Rectangle {
        anchors.fill: parent
        anchors.margins: 6
        radius: 16
        color: c.picked ? T.surface2 : m.containsMouse || dots.hovered || tick.containsMouse ? T.surface : "transparent"
        border.width: c.picked ? 1.5 : 0
        border.color: T.silver
        Behavior on color { ColorAnimation { duration: 120 } }
        Thumb {
            id: th
            anchors { left: parent.left; right: parent.right; top: parent.top; margins: 8 }
            height: width * 9 / 16
            path: c.missing ? "" : c.path
            opacity: c.missing ? 0.4 : c.seen && c.progress === 0 && !m.containsMouse ? 0.6 : 1
            zoom: m.containsMouse ? 1.045 : 1
            Rectangle {
                anchors.centerIn: parent
                width: 48; height: 48; radius: 24
                color: "#D90C0D0E"
                opacity: m.containsMouse && !c.missing && !c.picking ? 1 : 0
                scale: m.containsMouse ? 1 : 0.85
                Behavior on opacity { NumberAnimation { duration: 130 } }
                Behavior on scale { NumberAnimation { duration: 160; easing.type: Easing.OutBack } }
                Icon { anchors.centerIn: parent; name: "play"; size: 24 }
            }
            Row {
                LayoutMirroring.enabled: false
                anchors { left: parent.left; bottom: parent.bottom; margins: 8; bottomMargin: c.progress > 0 ? 13 : 8 }
                spacing: 5
                Repeater {
                    model: [c.duration > 0 ? T.time(c.duration) : "", c.quality]
                    Rectangle {
                        required property string modelData
                        visible: modelData !== ""
                        width: tx.width + 12; height: 20; radius: 6
                        color: "#CC0B0B0C"
                        Txt { id: tx; anchors.centerIn: parent; text: parent.modelData; font.pixelSize: 11; font.weight: Font.Medium }
                    }
                }
            }
            Rectangle { visible: c.seen && c.progress === 0 && !c.missing && !c.picking && !(c.editing && m.containsMouse); width: 24; height: 24; radius: 12; color: T.silver; anchors { right: parent.right; top: parent.top; margins: 8 } Icon { anchors.centerIn: parent; name: "check"; size: 16; color: T.bg } }
            Rectangle {
                LayoutMirroring.enabled: false
                LayoutMirroring.childrenInherit: true
                visible: c.progress > 0
                anchors { left: parent.left; right: parent.right; bottom: parent.bottom; margins: 7; bottomMargin: 5 }
                height: 3; radius: 2; color: "#66FFFFFF"
                Rectangle { width: Math.max(4, parent.width * c.progress); height: 3; radius: 2; color: T.text }
            }
        }
        Txt {
            id: nm
            anchors { left: parent.left; right: dots.left; top: th.bottom; leftMargin: 11; rightMargin: 4; topMargin: 8 }
            text: c.label
            font.pixelSize: 14
            font.weight: Font.Medium
            wrapMode: Text.Wrap
            maximumLineCount: 2
            elide: Text.ElideRight
            lineHeight: 1.05
        }
        Txt {
            anchors { left: nm.left; right: nm.right; top: nm.bottom; topMargin: 1 }
            text: c.missing ? T.tr("الملف مش في مكانه") : c.editing || library.section === "folder" ? T.size(c.size) : c.folder
            color: T.text3
            font.pixelSize: 12
            elide: Text.ElideRight
        }
        MouseArea {
            id: m
            anchors.fill: parent
            hoverEnabled: true
            acceptedButtons: Qt.LeftButton | Qt.RightButton
            cursorShape: Qt.PointingHandCursor
            onClicked: function(e) {
                if (e.button === Qt.RightButton) { var p = mapToItem(null, e.x, e.y); c.menu(p.x, p.y) }
                else if (c.picking || e.modifiers & (Qt.ControlModifier | Qt.ShiftModifier)) c.pick(!!(e.modifiers & Qt.ShiftModifier))
                else if (!c.missing) c.open()
            }
        }
        IconBtn {
            id: dots
            anchors { right: parent.right; rightMargin: 4; top: th.bottom; topMargin: 5 }
            visible: !c.picking
            icon: "more"; size: 32; iconSize: 18; dim: true
            tip: T.tr("المزيد")
            onClicked: { var p = mapToItem(null, 0, height); c.menu(p.x, p.y) }
        }
        // خانة الاختيار: بتبان لما تقف على الفيديو
        Rectangle {
            LayoutMirroring.enabled: false
            anchors { left: th.left; top: th.top; margins: 8 }
            width: 28; height: 28; radius: 14
            opacity: c.picking || m.containsMouse || tick.containsMouse ? 1 : 0
            Behavior on opacity { NumberAnimation { duration: 110 } }
            color: c.picked ? T.silver : "#B30B0B0C"
            border.width: c.picked ? 0 : 1.6
            border.color: tick.containsMouse ? T.text : T.grey
            scale: c.picked ? 1.06 : 1
            Behavior on scale { NumberAnimation { duration: 160; easing.type: Easing.OutBack } }
            Icon { visible: c.picked; anchors.centerIn: parent; name: "check"; size: 18; color: T.bg }
            MouseArea { id: tick; anchors { fill: parent; margins: -5 } hoverEnabled: true; cursorShape: Qt.PointingHandCursor; onClicked: function(e) { c.pick(!!(e.modifiers & Qt.ShiftModifier)) } Accessible.role: Accessible.CheckBox; Accessible.name: T.tr("اختار ") + c.name; Accessible.checked: c.picked }
            Tip { on: tick.containsMouse; text: c.picked ? T.tr("شيله من الاختيار") : T.tr("اختاره") }
        }
        Row {
            visible: c.editing && !c.picking && (m.containsMouse || up.hovered || down.hovered || del.hovered)
            anchors { right: th.right; top: th.top; margins: 6 }
            spacing: 4
            Rectangle { width: 32; height: 32; radius: 16; color: "#D90C0D0E"; IconBtn { id: up; size: 32; iconSize: 17; icon: "up"; tip: T.tr("طلّعه لفوق"); onClicked: c.move(c.index - 1) } }
            Rectangle { width: 32; height: 32; radius: 16; color: "#D90C0D0E"; IconBtn { id: down; size: 32; iconSize: 17; icon: "down"; tip: T.tr("نزّله لتحت"); onClicked: c.move(c.index + 1) } }
            Rectangle { width: 32; height: 32; radius: 16; color: "#D90C0D0E"; IconBtn { id: del; size: 32; iconSize: 17; icon: "close"; tip: T.tr("شيله من القايمة"); onClicked: c.drop() } }
        }
    }
}
