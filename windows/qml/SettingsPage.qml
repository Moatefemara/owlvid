import QtQuick
import QtQuick.Controls

Flickable {
    id: f
    contentHeight: col.height + 60
    clip: true
    boundsBehavior: Flickable.StopAtBounds
    ScrollBar.vertical: Bar { }
    WheelScroll { target: f }

    // الإعدادات بتتقرا من ملف محفوظ، فبنعدّ التغييرات عشان الشاشة تتحدّث
    property int rev: 0
    Connections { target: store; function onChanged() { f.rev++ } }
    function val(k, d) { var r = f.rev; var v = store.get(k, d); return v }

    component Box: Rectangle {
        id: bx
        property string title
        property string icon
        default property alias items: inner.data
        width: col.width
        height: inner.height + 74
        radius: 18
        color: T.surface
        Icon { id: bi; name: bx.icon; size: 20; color: T.grey; anchors { left: parent.left; leftMargin: 20; top: parent.top; topMargin: 19 } }
        Txt { text: bx.title; font.pixelSize: 16; font.weight: Font.DemiBold; anchors { left: bi.right; leftMargin: 10; verticalCenter: bi.verticalCenter } }
        Column { id: inner; spacing: 4; anchors { left: parent.left; right: parent.right; top: parent.top; leftMargin: 20; rightMargin: 20; topMargin: 54 } }
    }

    Column {
        id: col
        width: Math.min(680, f.width - 56)
        anchors.left: parent.left
        anchors.leftMargin: 28
        y: 22
        spacing: 14
        Txt { anchors.left: parent.left; text: T.tr("الإعدادات"); font.pixelSize: 23; font.weight: Font.DemiBold; bottomPadding: 4 }

        Box {
            title: T.tr("اللغة"); icon: "language"
            Row { anchors.left: parent.left; spacing: 10
                Btn { small: true; text: "العربية"; primary: T.ar; onClicked: lang.set(true) } // عربي بس
                Btn { small: true; text: "English"; primary: !T.ar; onClicked: lang.set(false) }
            }
        }
        Box {
            title: T.tr("فولدرات المكتبة"); icon: "folder"
            Repeater {
                model: library.roots
                Item {
                    id: r
                    required property string modelData
                    width: parent.width; height: 40
                    Txt { text: win.leaf(r.modelData); font.pixelSize: 14; id: rn; anchors { left: parent.left; verticalCenter: parent.verticalCenter } }
                    Txt { text: win.nativePath(r.modelData); color: T.text3; font.pixelSize: 12; elide: Text.ElideMiddle; horizontalAlignment: Text.AlignLeft; anchors { left: rn.right; leftMargin: 12; right: rx.left; rightMargin: 8; verticalCenter: parent.verticalCenter } }
                    IconBtn { id: rx; size: 32; iconSize: 15; icon: "close"; dim: true; tip: T.tr("شيله من المكتبة، والملفات هتفضل زي ما هي"); anchors { right: parent.right; verticalCenter: parent.verticalCenter } onClicked: library.removeRoot(r.modelData) }
                }
            }
            Item { width: 1; height: 4 }
            Row { anchors.left: parent.left; spacing: 10
                Btn { small: true; icon: "add"; text: T.tr("زوّد فولدر"); onClicked: win.addFolder() }
                Btn { small: true; icon: "replay"; text: library.scanning ? T.tr("بدوّر…") : T.tr("دوّر تاني"); enabled: !library.scanning; onClicked: library.rescan() }
            }
        }
        Box {
            title: T.tr("التشغيل"); icon: "play"
            Toggle { label: T.tr("كمّل كل فيديو من آخر مكان وقفت عنده"); on: f.val("resume", true); onToggled: function(v) { store.set("resume", v) } }
            Toggle { label: T.tr("شغّل اللي بعده لوحده لما الفيديو يخلص"); note: T.tr("بعد عدّ خمس ثواني تقدر توقفه فيها"); on: f.val("autoNext", true); onToggled: function(v) { store.set("autoNext", v) } }
            Toggle { label: T.tr("كمّل الصوت لما أصغّر الشباك"); note: T.tr("لو مقفولة، الفيديو بيقف مؤقتًا لحد ما ترجعله"); on: f.val("bgAudio", true); onToggled: function(v) { store.set("bgAudio", v) } }
            Toggle { label: T.tr("استخدم كارت الشاشة في التشغيل"); note: T.tr("بيخلّي الفيديوهات الكبيرة أخف على الجهاز. اقفلها لو الصورة فيها مشكلة"); on: f.val("hardware", true); onToggled: function(v) { player.useHardware(v) } }
        }
        Box {
            visible: sys.windows
            title: T.tr("فتح الفيديوهات من ويندوز"); icon: "screen"
            Txt { text: T.tr("خلّي أي فيديو يفتح هنا لما تدوس عليه دبل كليك. ويندوز هيفتحلك صفحة، اختار منها التطبيق ده لأنواع الفيديو اللي عاوزها."); color: T.text2; font.pixelSize: 14; width: parent.width; wrapMode: Text.WordWrap; lineHeight: 1.2 }
            Item { width: 1; height: 6 }
            Btn { anchors.left: parent.left; small: true; text: T.tr("افتح صفحة ويندوز"); onClicked: sys.openDefaultApps() }
        }
        Rectangle {
            width: col.width; height: ab.height + 44; radius: 18; color: T.surface
            Column {
                id: ab
                anchors { horizontalCenter: parent.horizontalCenter; top: parent.top; topMargin: 24 }
                spacing: 3
                LiveEye { width: 132; anchors.horizontalCenter: parent.horizontalCenter }
                Item { width: 1; height: 12 }
                Image { source: "qrc:/wordmark.png"; width: 158; fillMode: Image.PreserveAspectFit; mipmap: true; anchors.horizontalCenter: parent.horizontalCenter }
                Item { width: 1; height: 4 }
                Txt { text: T.tr("الإصدار ") + sys.version; color: T.text3; font.pixelSize: 13; anchors.horizontalCenter: parent.horizontalCenter }
                Item { width: 1; height: 8 }
                Txt { text: "Mohamed Atef Emara"; font.pixelSize: 15; font.weight: Font.Medium; color: T.silver; anchors.horizontalCenter: parent.horizontalCenter }
                Image { source: "qrc:/by.png"; width: 168; fillMode: Image.PreserveAspectFit; mipmap: true; anchors.horizontalCenter: parent.horizontalCenter }
                Txt { text: "© 2026 OWLEMAR"; color: T.text3; font.pixelSize: 12; anchors.horizontalCenter: parent.horizontalCenter }
                Item { width: 1; height: 10 }
                Txt { text: T.tr("محرّك التشغيل"); color: T.text3; font.pixelSize: 12; anchors.horizontalCenter: parent.horizontalCenter }
                Txt { text: "mpv  ·  FFmpeg  ·  Qt"; color: T.text3; font.pixelSize: 12; anchors.horizontalCenter: parent.horizontalCenter }
                Item { width: 1; height: 6 }
                Btn { small: true; text: T.tr("رخص المكتبات المستخدمة"); anchors.horizontalCenter: parent.horizontalCenter; onClicked: sys.openLicenses() }
            }
        }
    }
}
