import QtQuick
import QtQuick.Controls

Popup {
    id: d
    property string title
    property string message
    property string okText: T.tr("تمام")
    property bool ask: false
    property bool danger: false
    property string bad // سبب الرفض، تحت الخانة
    property var check: null // لو رجّعت كلام، اللوحة بتفضل مفتوحة وتقوله
    property var done
    parent: Overlay.overlay
    anchors.centerIn: parent
    width: 400
    padding: 24
    modal: true
    dim: true
    focus: true
    closePolicy: Popup.CloseOnEscape | Popup.CloseOnPressOutside
    background: Rectangle { color: T.surface; radius: 18; border.color: T.lead }
    Overlay.modal: Rectangle { color: "#A0000000" }
    enter: Transition { NumberAnimation { property: "opacity"; from: 0; to: 1; duration: 130 } }

    function text(t, value, ok, f, test, longest) { bad = ""; check = test || null; field.maximumLength = longest || 80; title = t; message = ""; ask = true; okText = ok; done = f; field.text = value; open(); field.forceActiveFocus(); field.selectAll() }
    function confirm(t, msg, ok, f) { bad = ""; check = null; title = t; message = msg; ask = false; okText = ok; done = f; open() }
    function accept() {
        var v = field.text.trim(), f = done
        if (ask && !v) return
        if (check) { bad = check(v) || ""; if (bad) return }
        close()
        if (f) f(v)
    }

    contentItem: Column {
        LayoutMirroring.enabled: T.ar
        LayoutMirroring.childrenInherit: true
        spacing: 14
        Txt { text: d.title; font.pixelSize: 18; font.weight: Font.DemiBold; width: parent.width; wrapMode: Text.WordWrap }
        Txt { visible: d.message; text: (T.ar ? "\u200f" : "\u200e") + d.message; color: T.text2; width: parent.width; wrapMode: Text.WordWrap; lineHeight: 1.2 }
        Rectangle {
            visible: d.ask
            width: parent.width; height: 44; radius: 12
            color: T.bg
            border.color: field.activeFocus ? T.leadLight : T.lead
            TextInput {
                id: field
                anchors { fill: parent; leftMargin: 14; rightMargin: 14 }
                verticalAlignment: TextInput.AlignVCenter
                horizontalAlignment: TextInput.AlignLeft // الواجهة معكوسة، فبتطلع يمين
                color: T.text
                selectionColor: T.leadLight
                font.family: T.font
                font.pixelSize: 15
                clip: true
                maximumLength: 80
                onTextChanged: d.bad = ""
                onAccepted: d.accept()
            }
        }
        Txt { visible: d.bad !== ""; text: d.bad; font.pixelSize: 13; width: parent.width; wrapMode: Text.WordWrap }
        Row {
            anchors.left: parent.left
            spacing: 10
            topPadding: 6
            Btn { text: d.okText; primary: true; onClicked: d.accept() }
            Btn { visible: !!d.done; text: T.tr("إلغاء"); onClicked: d.close() }
        }
    }
}
