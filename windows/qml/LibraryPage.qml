import QtQuick
import QtQuick.Controls

Item {
    id: p
    readonly property string mode: win.page // library | folders | lists
    readonly property bool inList: mode === "library" && library.section === "list" && !library.query
    readonly property bool inFolder: mode === "library" && library.section === "folder" && !library.query
    readonly property string heading: library.query ? "نتيجة البحث" : mode === "folders" ? "المجلدات" : mode === "lists" ? "قوايم التشغيل"
        : inFolder ? win.leaf(library.key) : inList ? store.listName(library.key) : library.section === "recent" ? "شوفتها قريب" : "كل الفيديوهات"
    readonly property int cols: Math.max(1, Math.floor((width - 40) / 222))
    readonly property real cell: Math.floor((width - 40) / cols)

    function focusSearch() { field.forceActiveFocus(); field.selectAll() }
    function clearSearch() { field.text = ""; field.focus = false }
    function toTop() { grid.positionViewAtBeginning(); groups.contentY = 0 }

    Item {
        id: head
        anchors { left: parent.left; right: parent.right; top: parent.top; leftMargin: 28; rightMargin: 24; topMargin: 18 }
        height: 52
        IconBtn { id: bk; visible: p.inFolder || p.inList; icon: "back"; tip: "رجوع"; rotation: 0; anchors { left: parent.left; leftMargin: -8; verticalCenter: parent.verticalCenter } onClicked: win.up() }
        Column {
            anchors { left: bk.visible ? bk.right : parent.left; leftMargin: bk.visible ? 6 : 0; right: tools.left; rightMargin: 16; verticalCenter: parent.verticalCenter }
            Txt { text: p.heading; font.pixelSize: 23; font.weight: Font.DemiBold; width: parent.width; elide: Text.ElideRight }
            Txt {
                color: T.text3
                width: parent.width
                font.pixelSize: 13
                text: library.scanning && library.total === 0 ? "بدوّر على فيديوهاتك…"
                    : p.mode === "folders" ? "" : p.mode === "lists" ? ""
                    : T.videos(library.videos.count) + (library.viewDuration > 0 ? "  ·  " + win.span(library.viewDuration) : "")
                visible: text !== ""
            }
        }
        Row {
            id: tools
            anchors { right: parent.right; verticalCenter: parent.verticalCenter }
            spacing: 6
            Btn {
                visible: (p.inList || p.inFolder) && library.videos.count > 0
                small: true; icon: "play"; text: "شغّل الكل"
                anchors.verticalCenter: parent.verticalCenter
                onClicked: win.play(library.viewPaths(), 0)
            }
            Rectangle {
                width: Math.min(270, Math.max(150, p.width * 0.28)); height: 38; radius: 19
                color: T.surface
                border.color: field.activeFocus ? T.leadLight : T.lead
                anchors.verticalCenter: parent.verticalCenter
                Icon { id: si; name: "search"; size: 18; color: T.grey; anchors { left: parent.left; leftMargin: 13; verticalCenter: parent.verticalCenter } }
                TextInput {
                    id: field
                    anchors { left: si.right; right: clr.left; leftMargin: 9; rightMargin: 4; verticalCenter: parent.verticalCenter }
                    horizontalAlignment: TextInput.AlignRight
                    color: T.text
                    selectionColor: T.leadLight
                    font.family: T.font
                    font.pixelSize: 14
                    clip: true
                    onTextChanged: { if (text && win.page !== "library") win.page = "library"; library.query = text }
                    Keys.onReturnPressed: if (library.videos.count > 0 && text) win.play(library.viewPaths(), 0)
                    Txt { visible: !field.text; text: "دوّر على فيديو"; color: T.text3; anchors { left: parent.left; verticalCenter: parent.verticalCenter } }
                    Connections { target: library; function onViewChanged() { if (!library.query && field.text) field.text = "" } }
                }
                IconBtn { id: clr; size: 30; iconSize: 15; icon: "close"; visible: field.text !== ""; tip: "امسح البحث"; anchors { right: parent.right; rightMargin: 4; verticalCenter: parent.verticalCenter } onClicked: p.clearSearch() }
            }
            IconBtn {
                id: sortBtn
                visible: p.mode === "library" && (library.section !== "recent" || library.query)
                icon: "sort"; tip: "الترتيب"
                anchors.verticalCenter: parent.verticalCenter
                onClicked: p.inList ? menu.at(sortBtn, [
                    {title: "رتّب القايمة"},
                    {t: "بالاسم من الأول", act: function() { library.sortList(library.key, 0) }}, {t: "بالاسم من الآخر", act: function() { library.sortList(library.key, 1) }},
                    {t: "الأقصر الأول", act: function() { library.sortList(library.key, 2) }}, {t: "الأطول الأول", act: function() { library.sortList(library.key, 3) }},
                    {t: "اعكس الترتيب", act: function() { library.sortList(library.key, 4) }}, {t: "لخبط الترتيب", icon: "shuffle", act: function() { library.sortList(library.key, 5) }}
                ], 210) : menu.at(sortBtn, [{title: "رتّب حسب"}].concat(["الأحدث", "الاسم", "الحجم", "المدة"].map(function(t, i) { return {t: t, on: library.sort === i, act: function() { library.sort = i }} })), 180)
            }
            IconBtn { id: histBtn; visible: p.mode === "library" && library.section === "recent" && !library.query && library.videos.count > 0; icon: "trash"; tip: "امسح السجل"; anchors.verticalCenter: parent.verticalCenter
                onClicked: dialog.confirm("تمسح السجل؟", "هننسى إنت وقفت فين في كل فيديو. الفيديوهات نفسها مش هتتمسح.", "امسح", function() { store.clearHistory() }) }
        }
    }

    // كمّل المشاهدة
    Item {
        id: cont
        readonly property var last: store.last
        readonly property bool shown: p.mode === "library" && library.section === "all" && !library.query && !!last.path
        anchors { left: parent.left; right: parent.right; top: head.bottom; leftMargin: 28; rightMargin: 28 }
        height: shown ? 112 : 0
        visible: shown
        Rectangle {
            anchors { fill: parent; topMargin: 10; bottomMargin: 4 }
            radius: 18
            color: cm.containsMouse ? T.surface2 : T.surface
            border.color: T.lead
            Behavior on color { ColorAnimation { duration: 120 } }
            Thumb { id: cth; path: cont.last.path || ""; radius: 11; height: parent.height - 18; width: height * 16 / 9; anchors { left: parent.left; leftMargin: 9; verticalCenter: parent.verticalCenter } }
            Column {
                anchors { left: cth.right; right: cp.left; leftMargin: 16; rightMargin: 16; verticalCenter: parent.verticalCenter }
                spacing: 2
                Txt { anchors.left: parent.left; text: "كمّل المشاهدة"; color: T.text2; font.pixelSize: 12 }
                Txt { text: cont.last.name || ""; font.pixelSize: 15; font.weight: Font.Medium; width: parent.width; elide: Text.ElideRight }
                Item { width: 1; height: 5 }
                Row {
                    anchors.left: parent.left
                    spacing: 12
                    Rectangle {
                        LayoutMirroring.enabled: false; LayoutMirroring.childrenInherit: true
                        width: Math.min(320, cont.width * 0.3); height: 4; radius: 2; color: T.lead; anchors.verticalCenter: parent.verticalCenter
                        Rectangle { height: 4; radius: 2; color: T.silver; width: parent.width * Math.min(1, (cont.last.pos || 0) / Math.max(1, cont.last.dur || 1)) }
                    }
                    Txt { text: "فاضل " + win.span((cont.last.dur || 0) - (cont.last.pos || 0)); color: T.text3; font.pixelSize: 12; anchors.verticalCenter: parent.verticalCenter }
                }
            }
            Rectangle { id: cp; width: 46; height: 46; radius: 23; color: T.silver; anchors { right: parent.right; rightMargin: 20; verticalCenter: parent.verticalCenter } scale: cm.containsMouse ? 1.06 : 1
                Behavior on scale { NumberAnimation { duration: 130 } }
                Icon { anchors.centerIn: parent; name: "play"; size: 24; color: T.bg } }
            MouseArea { id: cm; anchors.fill: parent; hoverEnabled: true; cursorShape: Qt.PointingHandCursor; onClicked: win.playFile(cont.last.path) }
        }
    }

    GridView {
        id: grid
        visible: p.mode === "library"
        anchors { left: parent.left; right: parent.right; top: cont.bottom; bottom: parent.bottom; leftMargin: 20; rightMargin: 20; topMargin: 6 }
        model: library.videos
        cellWidth: p.cell
        cellHeight: Math.round((p.cell - 28) * 9 / 16 + 92)
        clip: true
        reuseItems: true
        cacheBuffer: 500
        boundsBehavior: Flickable.StopAtBounds
        bottomMargin: player.active ? 220 : 24
        ScrollBar.vertical: Bar { }
        WheelScroll { target: grid }
        delegate: VideoCard {
            width: grid.cellWidth
            height: grid.cellHeight
            editing: p.inList
            onOpen: win.play(library.viewPaths(), index)
            onMenu: function(x, y) { win.videoMenu(path, index, p.inList, x, y) }
            onMove: function(to) { store.moveInList(library.key, index, to) }
            onDrop: store.removeFromList(library.key, index)
        }
    }

    Flickable {
        id: groups
        visible: p.mode !== "library"
        anchors { left: parent.left; right: parent.right; top: head.bottom; bottom: parent.bottom; leftMargin: 20; rightMargin: 20; topMargin: 6 }
        contentHeight: flow.height + (player.active ? 220 : 24)
        clip: true
        boundsBehavior: Flickable.StopAtBounds
        ScrollBar.vertical: Bar { }
        WheelScroll { target: groups }
        Flow {
            id: flow
            width: parent.width
            GroupCard {
                visible: p.mode === "lists"
                width: p.cell; height: Math.round((p.cell - 28) * 9 / 16 + 78)
                add: true; name: "قايمة جديدة"
                onOpen: win.newList([])
            }
            Repeater {
                model: p.mode === "folders" ? library.folders : p.mode === "lists" ? store.lists : []
                GroupCard {
                    required property var modelData
                    width: p.cell; height: Math.round((p.cell - 28) * 9 / 16 + 78)
                    name: modelData.name
                    note: T.videos(modelData.count) + (modelData.size ? "  ·  " + T.size(modelData.size) : "")
                    cover: modelData.cover || modelData.first || ""
                    icon: p.mode === "lists" ? "list" : "folder"
                    onOpen: { library.show(p.mode === "lists" ? "list" : "folder", modelData.id || modelData.path); win.page = "library"; p.toTop() }
                    onMenu: function(x, y) { win.groupMenu(modelData, p.mode === "lists", x, y) }
                }
            }
        }
    }

    // مفيش حاجة تتعرض
    Column {
        id: empty
        visible: p.mode === "library" ? library.videos.count === 0 : p.mode === "folders" ? library.folders.length === 0 : false
        anchors.centerIn: parent
        anchors.verticalCenterOffset: 20
        spacing: 16
        LiveOwl { width: 150; height: 150; anchors.horizontalCenter: parent.horizontalCenter }
        Txt {
            anchors.horizontalCenter: parent.horizontalCenter
            horizontalAlignment: Text.AlignHCenter
            color: T.text2
            font.pixelSize: 15
            lineHeight: 1.25
            text: library.scanning ? "بدوّر على فيديوهاتك…" : library.query ? "مفيش فيديو بالاسم ده"
                : p.inList ? "القايمة فاضية\nكليك يمين على أي فيديو عشان تضيفه هنا، أو اسحبه وسيبه هنا"
                : library.section === "recent" ? "لسه مشوفتش حاجة هنا\nأي فيديو تشغّله هتلاقيه في المكان ده"
                : "مفيش فيديوهات في الفولدرات دي لسه\nزوّد فولدر، أو اسحب أي فيديو وسيبه هنا"
        }
        Btn { visible: !library.scanning && !library.query && library.section !== "recent" && !p.inList; anchors.horizontalCenter: parent.horizontalCenter; text: "زوّد فولدر"; icon: "folder"; primary: true; onClicked: win.addFolder() }
    }
}
