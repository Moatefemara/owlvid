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
        [T.tr("التشغيل"), [[T.tr("تشغيل وإيقاف"), "Space"], [T.tr("5 ثواني لقدّام أو لورا"), "← →"], [T.tr("10 ثواني"), "J  L"], [T.tr("دقيقة"), "Ctrl ← →"], [T.tr("فريم واحد"), ",  ."], [T.tr("لمكان في الفيديو"), "0 … 9"], [T.tr("التالي والسابق"), "N  P"], [T.tr("السرعة"), "[  ]"], [T.tr("السرعة العادية"), "="], [T.tr("كرّر مقطع: أوله، آخره، إلغاء"), "B"], [T.tr("التكرار"), "R"], [T.tr("مؤقت النوم"), "W"]]],
        [T.tr("الصوت والترجمة"), [[T.tr("الصوت"), "↑ ↓"], [T.tr("كتم الصوت"), "M"], [T.tr("لغة الصوت"), "U"], [T.tr("إظهار الترجمة وإخفاؤها"), "V"], [T.tr("الترجمة اللي بعدها"), "C"], [T.tr("توقيت الترجمة"), "G  H"], [T.tr("صوت الليل"), "Y"]]],
        [T.tr("الشاشة"), [[T.tr("ملء الشاشة"), "F"], [T.tr("شباك صغير"), "I"], [T.tr("فوق كل الشبابيك"), "T"], [T.tr("أبعاد الصورة"), "A"], [T.tr("تكبير الصورة"), "Ctrl +  -"], [T.tr("عين البومة"), "D"], [T.tr("صورة من الفيديو"), "S"], [T.tr("القفل"), "Ctrl L"], [T.tr("علامة في الفيديو"), "Z"], [T.tr("قص مقطع"), "X"]]],
        [T.tr("عام"), [[T.tr("افتح فيديو"), "Ctrl O"], [T.tr("بحث"), "Ctrl F"], [T.tr("القايمة"), "Q"], [T.tr("الصوت والصورة"), "E"], [T.tr("رجوع للمكتبة"), "Backspace"], [T.tr("غيّر اسم الفيديو"), "F2"], [T.tr("امسحه"), "Delete"], [T.tr("اختار كل الفيديوهات"), "Ctrl A"]]],
        [T.tr("الماوس"), [[T.tr("تشغيل وإيقاف"), T.tr("كليك")], [T.tr("ملء الشاشة"), T.tr("دبل كليك")], [T.tr("الصوت"), T.tr("العجلة")], [T.tr("تكبير الصورة"), T.tr("Ctrl والعجلة")], [T.tr("سرعة مضاعفة، واسحب تغيّرها"), T.tr("ضغطة طويلة")], [T.tr("كل الاختيارات"), T.tr("كليك يمين")], [T.tr("اختار أكتر من فيديو"), T.tr("Ctrl وكليك")]]]
    ]
    contentItem: Item {
        LayoutMirroring.enabled: T.ar
        LayoutMirroring.childrenInherit: true
        Txt { id: tt; text: T.tr("الاختصارات"); font.pixelSize: 19; font.weight: Font.DemiBold; anchors { left: parent.left; top: parent.top; leftMargin: 26; topMargin: 20 } }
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
