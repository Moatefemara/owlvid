import QtQuick

Rectangle {
    id: s
    color: T.side
    width: 224
    Rectangle { anchors { top: parent.top; bottom: parent.bottom; right: parent.right } width: 1; color: T.surface2 }

    component Nav: Item {
        id: n
        property string label
        property string icon
        property string count
        property bool sel: false
        signal go()
        width: s.width - 24
        height: 42
        Rectangle {
            anchors.fill: parent
            radius: 12
            color: n.sel ? T.surface2 : nm.containsMouse ? T.surface : "transparent"
            Behavior on color { ColorAnimation { duration: 110 } }
        }
        Icon { id: ic; name: n.icon; size: 20; color: n.sel ? T.text : T.grey; anchors { left: parent.left; leftMargin: 13; verticalCenter: parent.verticalCenter } }
        Txt { text: n.label; color: n.sel ? T.text : T.text2; font.weight: n.sel ? Font.Medium : Font.Normal; anchors { left: ic.right; leftMargin: 12; verticalCenter: parent.verticalCenter } }
        Txt { text: n.count; color: T.text3; font.pixelSize: 12; anchors { right: parent.right; rightMargin: 14; verticalCenter: parent.verticalCenter } }
        MouseArea { id: nm; anchors.fill: parent; hoverEnabled: true; cursorShape: Qt.PointingHandCursor; onClicked: n.go() }
    }

    Row {
        id: brand
        anchors { left: parent.left; leftMargin: 18; top: parent.top; topMargin: 18 }
        spacing: 11
        LiveEye { id: brandEye; width: 50; HoverHandler { onHoveredChanged: if (hovered) brandEye.push() } TapHandler { onTapped: { brandEye.push(); win.open("settings") } } }
        Image { source: "qrc:/wordmark.png"; width: 112; fillMode: Image.PreserveAspectFit; mipmap: true; anchors.verticalCenter: parent.verticalCenter }
    }
    Column {
        anchors { top: brand.bottom; topMargin: 22; horizontalCenter: parent.horizontalCenter }
        spacing: 3
        Nav { label: T.tr("كل الفيديوهات"); icon: "grid"; count: library.total || ""; sel: win.page === "library" && library.section === "all"; onGo: win.open("all") }
        Nav { label: T.tr("المجلدات"); icon: "folder"; count: library.folders.length || ""; sel: win.page === "folders" || win.page === "library" && library.section === "folder"; onGo: win.open("folders") }
        Nav { label: T.tr("المسلسلات"); icon: "series"; count: library.series.length || ""; sel: win.page === "series" || win.page === "library" && library.section === "series"; onGo: win.open("series") }
        Nav { label: T.tr("قوايم التشغيل"); icon: "list"; count: store.lists.length || ""; sel: win.page === "lists" || win.page === "library" && library.section === "list"; onGo: win.open("lists") }
        Nav { label: T.tr("شوفتها قريب"); icon: "clock"; sel: win.page === "library" && library.section === "recent"; onGo: win.open("recent") }
        Item { width: 1; height: 10 }
        Nav { label: T.tr("الإعدادات"); icon: "tune"; sel: win.page === "settings"; onGo: win.open("settings") }
        Nav { label: T.tr("الاختصارات"); icon: "keyboard"; onGo: win.help() }
    }
    Column {
        anchors { bottom: parent.bottom; bottomMargin: 16; horizontalCenter: parent.horizontalCenter }
        spacing: 12
        Btn { width: s.width - 24; text: T.tr("افتح فيديو"); icon: "add"; primary: true; onClicked: win.pick() }
        Image { source: "qrc:/by.png"; width: 132; fillMode: Image.PreserveAspectFit; mipmap: true; opacity: 0.8; anchors.horizontalCenter: parent.horizontalCenter }
    }
}
