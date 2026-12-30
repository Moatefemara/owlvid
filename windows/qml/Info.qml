import QtQuick
import QtQuick.Controls

Popup {
    id: i
    property var d: ({})
    function show(x) { d = x; open() }
    parent: Overlay.overlay
    anchors.centerIn: parent
    width: 460
    padding: 24
    modal: true
    dim: true
    focus: true
    closePolicy: Popup.CloseOnEscape | Popup.CloseOnPressOutside
    Overlay.modal: Rectangle { color: "#A0000000" }
    background: Rectangle { color: T.surface; radius: 18; border.color: T.lead }
    contentItem: Column {
        LayoutMirroring.enabled: true
        LayoutMirroring.childrenInherit: true
        spacing: 10
        Txt { text: i.d.name || ""; font.pixelSize: 17; font.weight: Font.DemiBold; width: parent.width; wrapMode: Text.Wrap; maximumLineCount: 3; elide: Text.ElideRight; bottomPadding: 6 }
        Repeater {
            model: [["المدة", i.d.duration ? T.time(i.d.duration) : "مش معروفة"], ["المقاس", i.d.w ? "\u200e" + i.d.w + " × " + i.d.h : "مش معروف"], ["الحجم", T.size(i.d.size)], ["التاريخ", i.d.date || ""], ["اسم الملف", i.d.file || ""], ["المكان", i.d.folder || ""]]
            Item {
                id: r
                required property var modelData
                width: i.width - 48
                height: v.height
                Txt { id: k; anchors.left: parent.left; text: r.modelData[0]; color: T.text3; font.pixelSize: 13 }
                Txt { id: v; text: r.modelData[1]; font.pixelSize: 14; wrapMode: Text.WrapAnywhere; anchors { left: parent.left; leftMargin: 92; right: parent.right } }
            }
        }
        Row { anchors.left: parent.left; spacing: 10; topPadding: 8
            Btn { small: true; text: "تمام"; primary: true; onClicked: i.close() }
            Btn { small: true; text: "انسخ المكان"; onClicked: { sys.copy(i.d.path); i.close(); win.toast("المكان اتنسخ", "check") } }
        }
    }
}
