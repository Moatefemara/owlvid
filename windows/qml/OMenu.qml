import QtQuick
import QtQuick.Controls

// قايمة واحدة لكل الاختيارات. كل سطر: {t, icon, on, note, sep, title, act}
Popup {
    id: pop
    property var items: []
    parent: Overlay.overlay
    padding: 6
    margins: 8
    width: 236
    modal: false
    focus: false
    closePolicy: Popup.CloseOnPressOutside | Popup.CloseOnEscape
    background: Rectangle { color: "#F5191A1D"; radius: 14; border.color: T.lead }
    enter: Transition { ParallelAnimation { NumberAnimation { property: "opacity"; from: 0; to: 1; duration: 110 } NumberAnimation { property: "scale"; from: 0.96; to: 1; duration: 110; easing.type: Easing.OutCubic } } }
    exit: Transition { NumberAnimation { property: "opacity"; to: 0; duration: 90 } }

    function show(list, px, py, w) {
        items = list
        width = w || 236
        flick.contentY = 0
        var h = Math.min(col.height, pop.parent.height - 40) + 12
        x = Math.max(8, Math.min(px, pop.parent.width - width - 8))
        y = py + h > pop.parent.height - 8 ? Math.max(8, py - h) : py
        open()
    }
    // فوق الزرار أو تحته، حسب المكان
    function at(item, list, w) {
        var p = item.mapToItem(null, 0, 0), wd = w || 236
        items = list
        var h = Math.min(col.height, pop.parent.height - 40) + 12
        var below = p.y + item.height + 8 + h < pop.parent.height
        show(list, p.x + item.width / 2 - wd / 2, below ? p.y + item.height + 8 : p.y - h - 8, wd)
    }

    contentItem: Flickable {
        id: flick
        implicitHeight: Math.min(col.height, pop.parent ? pop.parent.height - 40 : 400)
        contentHeight: col.height
        clip: true
        boundsBehavior: Flickable.StopAtBounds
        LayoutMirroring.enabled: true
        LayoutMirroring.childrenInherit: true
        ScrollBar.vertical: Bar { }
        Column {
            id: col
            width: flick.width
            Repeater {
                model: pop.items
                Item {
                    id: row
                    required property var modelData
                    width: col.width
                    height: modelData.sep ? 9 : modelData.title ? 30 : 38
                    Rectangle { visible: !!row.modelData.sep; anchors.centerIn: parent; width: parent.width - 20; height: 1; color: T.lead }
                    Txt {
                        visible: !!row.modelData.title
                        text: row.modelData.title || ""
                        color: T.text3
                        font.pixelSize: 12
                        font.weight: Font.Medium
                        elide: Text.ElideMiddle
                        anchors { left: parent.left; right: parent.right; margins: 12; verticalCenter: parent.verticalCenter }
                    }
                    Rectangle {
                        visible: !row.modelData.sep && !row.modelData.title
                        anchors.fill: parent
                        radius: 9
                        color: m.containsMouse && !row.modelData.off ? T.hover : "transparent"
                        opacity: row.modelData.off ? 0.4 : 1
                        Icon {
                            id: ic
                            name: row.modelData.icon || (row.modelData.on !== undefined ? (row.modelData.on ? "check" : "") : "")
                            visible: !!row.modelData.icon || row.modelData.on !== undefined
                            size: 18
                            color: row.modelData.on ? T.text : T.grey
                            anchors { left: parent.left; leftMargin: 11; verticalCenter: parent.verticalCenter }
                        }
                        Txt {
                            text: row.modelData.t || ""
                            elide: Text.ElideRight
                            font.pixelSize: 14
                            font.weight: row.modelData.on ? Font.Medium : Font.Normal
                            anchors { left: parent.left; leftMargin: ic.visible ? 38 : 13; right: note.left; rightMargin: 8; verticalCenter: parent.verticalCenter }
                        }
                        Txt {
                            id: note
                            text: row.modelData.note || ""
                            color: T.text3
                            font.pixelSize: 12
                            anchors { right: parent.right; rightMargin: 12; verticalCenter: parent.verticalCenter }
                        }
                        MouseArea {
                            id: m
                            anchors.fill: parent
                            hoverEnabled: true
                            cursorShape: Qt.PointingHandCursor
                            enabled: !row.modelData.off
                            onClicked: {
                                var a = row.modelData.act, keep = row.modelData.keep
                                if (!keep) pop.close()
                                if (a) a()
                            }
                        }
                    }
                }
            }
        }
    }
}
