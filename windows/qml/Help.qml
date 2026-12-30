import QtQuick
import QtQuick.Controls

Popup {
    id: h
    parent: Overlay.overlay
    anchors.centerIn: parent
    width: Math.min(760, parent.width - 40)
    height: Math.min(body.height + 96, parent.height - 40)
    padding: 0
    modal: true
    dim: true
    focus: true
    closePolicy: Popup.CloseOnEscape | Popup.CloseOnPressOutside
    Overlay.modal: Rectangle { color: "#A0000000" }
    background: Rectangle { color: T.surface; radius: 20; border.color: T.lead }
    enter: Transition { NumberAnimation { property: "opacity"; from: 0; to: 1; duration: 130 } }
    readonly property var groups: [
        ["التشغيل", [["تشغيل وإيقاف", "Space"], ["5 ثواني لقدّام أو لورا", "← →"], ["10 ثواني", "J  L"], ["دقيقة", "Ctrl ← →"], ["فريم واحد", ",  ."], ["لمكان في الفيديو", "0 … 9"], ["التالي والسابق", "N  P"], ["السرعة", "[  ]"], ["السرعة العادية", "="], ["كرّر مقطع: أوله، آخره، إلغاء", "B"], ["التكرار", "R"], ["مؤقت النوم", "W"]]],
        ["الصوت والترجمة", [["الصوت", "↑ ↓"], ["كتم الصوت", "M"], ["لغة الصوت", "U"], ["إظهار الترجمة وإخفاؤها", "V"], ["الترجمة اللي بعدها", "C"], ["توقيت الترجمة", "G  H"], ["صوت الليل", "Y"]]],
        ["الشاشة", [["ملء الشاشة", "F"], ["شباك صغير", "I"], ["فوق كل الشبابيك", "T"], ["أبعاد الصورة", "A"], ["تكبير الصورة", "Ctrl +  -"], ["عين البومة", "D"], ["صورة من الفيديو", "S"], ["القفل", "Ctrl L"], ["علامة في الفيديو", "Z"], ["قص مقطع", "X"]]],
        ["عام", [["افتح فيديو", "Ctrl O"], ["بحث", "Ctrl F"], ["القايمة", "Q"], ["الصوت والصورة", "E"], ["رجوع للمكتبة", "Backspace"], ["غيّر اسم الفيديو", "F2"], ["امسحه", "Delete"], ["اختار كل الفيديوهات", "Ctrl A"]]],
        ["الماوس", [["تشغيل وإيقاف", "كليك"], ["ملء الشاشة", "دبل كليك"], ["الصوت", "العجلة"], ["تكبير الصورة", "Ctrl والعجلة"], ["سرعة مضاعفة، واسحب تغيّرها", "ضغطة طويلة"], ["كل الاختيارات", "كليك يمين"], ["اختار أكتر من فيديو", "Ctrl وكليك"]]]
    ]
    contentItem: Item {
        LayoutMirroring.enabled: true
        LayoutMirroring.childrenInherit: true
        Txt { id: tt; text: "الاختصارات"; font.pixelSize: 19; font.weight: Font.DemiBold; anchors { left: parent.left; top: parent.top; leftMargin: 26; topMargin: 20 } }
        IconBtn { icon: "close"; size: 36; iconSize: 18; dim: true; anchors { right: parent.right; top: parent.top; margins: 16 } onClicked: h.close() }
        Flickable {
            id: fl
            anchors { fill: parent; topMargin: 64; bottomMargin: 14 }
            contentHeight: body.height
            clip: true
            boundsBehavior: Flickable.StopAtBounds
            ScrollBar.vertical: Bar { }
            WheelScroll { target: fl }
            Row {
                id: body
                x: 26
                width: fl.width - 52
                spacing: 34
                Repeater {
                    model: [[0, 4], [1, 2, 3]]
                    Column {
                        id: cl
                        required property var modelData
                        width: (body.width - 34) / 2
                        spacing: 14
                        Repeater {
                            model: cl.modelData
                            Column {
                                id: gr
                                required property int modelData
                                width: cl.width
                                spacing: 1
                                Txt { anchors.left: parent.left; text: h.groups[gr.modelData][0]; color: T.text3; font.pixelSize: 13; font.weight: Font.Medium; bottomPadding: 3 }
                                Repeater {
                                    model: h.groups[gr.modelData][1]
                                    Item {
                                        id: ln
                                        required property var modelData
                                        width: gr.width; height: 30
                                        Txt { text: ln.modelData[0]; font.pixelSize: 14; color: T.text2; anchors { left: parent.left; verticalCenter: parent.verticalCenter } }
                                        Rectangle { anchors { right: parent.right; verticalCenter: parent.verticalCenter } width: kt.width + 16; height: 23; radius: 7; color: T.surface2; border.color: T.lead; Txt { id: kt; anchors.centerIn: parent; text: ln.modelData[1]; font.pixelSize: 12; font.weight: Font.Medium } }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
