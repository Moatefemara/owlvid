import QtQuick
import QtQuick.Controls

Item {
    id: p
    readonly property string mode: win.page // library | folders | series | lists
    readonly property bool inList: mode === "library" && library.section === "list" && !library.query
    readonly property bool inFolder: mode === "library" && library.section === "folder" && !library.query
    readonly property bool inSeries: mode === "library" && library.section === "series" && !library.query
    readonly property var show: inSeries ? library.series.filter(function(s) { return s.id === library.key })[0] : null
    readonly property string heading: library.query ? T.tr("نتيجة البحث") : mode === "folders" ? T.tr("المجلدات") : mode === "lists" ? T.tr("قوايم التشغيل") : mode === "series" ? T.tr("المسلسلات") : inSeries ? (show ? show.name : "")
        : inFolder ? win.leaf(library.key) : inList ? store.listName(library.key) : library.section === "recent" ? T.tr("شوفتها قريب") : T.tr("كل الفيديوهات")
    readonly property int cols: Math.max(1, Math.floor((width - 40) / 222))
    readonly property real cell: Math.floor((width - 40) / cols)

    function focusSearch() { field.forceActiveFocus(); field.selectAll() }
    function clearSearch() { field.text = ""; field.focus = false }
    function toTop() { grid.positionViewAtBeginning(); groups.contentY = 0 }

    Item {
        id: head
        anchors { left: parent.left; right: parent.right; top: parent.top; leftMargin: 28; rightMargin: 24; topMargin: 18 }
        height: 52
        IconBtn { id: bk; visible: p.inFolder || p.inList || p.inSeries; icon: "back"; tip: T.tr("رجوع"); rotation: 0; anchors { left: parent.left; leftMargin: -8; verticalCenter: parent.verticalCenter } onClicked: win.up() }
        Column {
            anchors { left: bk.visible ? bk.right : parent.left; leftMargin: bk.visible ? 6 : 0; right: tools.left; rightMargin: 16; verticalCenter: parent.verticalCenter }
            Txt { text: p.heading; font.pixelSize: 23; font.weight: Font.DemiBold; width: parent.width; elide: Text.ElideRight }
            Txt {
                color: T.text3
                width: parent.width
                font.pixelSize: 13
                text: library.scanning && library.total === 0 ? T.tr("بدوّر على فيديوهاتك…")
                    : p.mode !== "library" ? ""
                    : p.inSeries && p.show ? T.episodes(p.show.count) + (p.show.seen ? "  ·  " + T.watched(p.show.seen) : "")
                    : T.videos(library.videos.count) + (library.viewDuration > 0 ? "  ·  " + win.span(library.viewDuration) : "")
                visible: text !== ""
            }
        }
        Row {
            id: tools
            anchors { right: parent.right; verticalCenter: parent.verticalCenter }
            spacing: 6
            Btn {
                visible: p.inSeries && !!p.show
                small: true; primary: true; icon: "play"; text: p.show ? p.show.label : ""
                anchors.verticalCenter: parent.verticalCenter
                onClicked: win.play(library.viewPaths(), p.show.index)
            }
            Btn {
                visible: (p.inList || p.inFolder) && library.videos.count > 0
                small: true; icon: "play"; text: T.tr("شغّل الكل")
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
                    horizontalAlignment: TextInput.AlignLeft // الواجهة معكوسة، فبتطلع يمين
                    color: T.text
                    selectionColor: T.leadLight
                    font.family: T.font
                    font.pixelSize: 14
                    clip: true
                    onTextChanged: { if (text && win.page !== "library") win.page = "library"; library.query = text }
                    Keys.onReturnPressed: if (library.videos.count > 0 && text) win.play(library.viewPaths(), 0)
                    Txt { visible: !field.text; text: T.tr("دوّر على فيديو"); color: T.text3; anchors { left: parent.left; verticalCenter: parent.verticalCenter } }
                    Connections { target: library; function onViewChanged() { if (!library.query && field.text) field.text = "" } }
                }
                IconBtn { id: clr; size: 30; iconSize: 15; icon: "close"; visible: field.text !== ""; tip: T.tr("امسح البحث"); anchors { right: parent.right; rightMargin: 4; verticalCenter: parent.verticalCenter } onClicked: p.clearSearch() }
            }
            IconBtn {
                visible: p.mode === "library" && library.videos.count > 0
                icon: "select"; tip: T.tr("اختار أكتر من فيديو"); on: win.picking
                anchors.verticalCenter: parent.verticalCenter
                onClicked: win.picking ? win.endPick() : win.picking = true
            }
            IconBtn {
                id: sortBtn
                visible: p.mode === "library" && !p.inSeries && (library.section !== "recent" || library.query)
                icon: "sort"; tip: T.tr("الترتيب")
                anchors.verticalCenter: parent.verticalCenter
                onClicked: p.inList ? menu.at(sortBtn, [
                    {title: T.tr("رتّب القايمة")},
                    {t: T.tr("بالاسم من الأول"), act: function() { library.sortList(library.key, 0) }}, {t: T.tr("بالاسم من الآخر"), act: function() { library.sortList(library.key, 1) }},
                    {t: T.tr("الأقصر الأول"), act: function() { library.sortList(library.key, 2) }}, {t: T.tr("الأطول الأول"), act: function() { library.sortList(library.key, 3) }},
                    {t: T.tr("اعكس الترتيب"), act: function() { library.sortList(library.key, 4) }}, {t: T.tr("لخبط الترتيب"), icon: "shuffle", act: function() { library.sortList(library.key, 5) }}
                ], 210) : menu.at(sortBtn, [{title: T.tr("رتّب حسب")}].concat([T.tr("الأحدث"), T.tr("الاسم"), T.tr("الحجم"), T.tr("المدة")].map(function(t, i) { return {t: t, on: library.sort === i, act: function() { library.sort = i }} })), 180)
            }
            IconBtn { id: histBtn; visible: p.mode === "library" && library.section === "recent" && !library.query && library.videos.count > 0; icon: "trash"; tip: T.tr("امسح السجل"); anchors.verticalCenter: parent.verticalCenter
                onClicked: dialog.confirm(T.tr("تمسح السجل؟"), T.tr("هننسى إنت وقفت فين في كل فيديو. الفيديوهات نفسها مش هتتمسح."), T.tr("امسح"), function() { store.clearHistory() }) }
        }
    }

    // كمّل المشاهدة
    ContinueStrip {
        id: cont
        readonly property bool shown: p.mode === "library" && library.section === "all" && !library.query && items.length > 0
        anchors { left: parent.left; right: parent.right; top: head.bottom; leftMargin: 28; rightMargin: 28 }
        height: shown ? 200 : 0
        visible: shown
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
        bottomMargin: player.active ? 220 : win.picking ? 110 : 24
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
            picking: win.picking
            picked: win.picked.indexOf(path) >= 0
            onPick: function(range) { win.pickOne(path, index, range) }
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
                add: true; name: T.tr("قايمة جديدة")
                onOpen: win.newList([])
            }
            Repeater {
                model: p.mode === "folders" ? library.folders : p.mode === "lists" ? store.lists : p.mode === "series" ? library.series : []
                GroupCard {
                    required property var modelData
                    width: p.cell; height: Math.round((p.cell - 28) * 9 / 16 + (p.mode === "series" ? 120 : 78))
                    name: modelData.name
                    note: p.mode === "series" ? T.episodes(modelData.count) + (modelData.seen ? "  ·  " + T.watched(modelData.seen) : "") : T.videos(modelData.count) + (modelData.size ? "  ·  " + T.size(modelData.size) : "")
                    action: p.mode === "series" ? modelData.label : ""
                    done: p.mode === "series" ? modelData.seen / modelData.count : 0
                    onGo: { library.show("series", modelData.id); win.play(library.viewPaths(), modelData.index) }
                    cover: modelData.cover || modelData.first || ""
                    icon: p.mode === "lists" ? "list" : p.mode === "series" ? "series" : "folder"
                    onOpen: { library.show(p.mode === "lists" ? "list" : p.mode === "series" ? "series" : "folder", modelData.id || modelData.path); win.page = "library"; p.toTop() }
                    onMenu: function(x, y) { if (p.mode !== "series") win.groupMenu(modelData, p.mode === "lists", x, y) }
                }
            }
        }
    }

    // مفيش حاجة تتعرض
    Column {
        id: empty
        visible: p.mode === "library" ? library.videos.count === 0 : p.mode === "folders" ? library.folders.length === 0 : p.mode === "series" ? library.series.length === 0 : false
        anchors.centerIn: parent
        anchors.verticalCenterOffset: 20
        spacing: 16
        LiveEye { width: 168; anchors.horizontalCenter: parent.horizontalCenter }
        Txt {
            anchors.horizontalCenter: parent.horizontalCenter
            horizontalAlignment: Text.AlignHCenter
            color: T.text2
            font.pixelSize: 15
            lineHeight: 1.25
            text: library.scanning ? T.tr("بدوّر على فيديوهاتك…") : p.mode === "series" ? T.tr("لسه مفيش مسلسلات\nأول ما يكون عندك حلقتين من نفس المسلسل هيتجمّعوا هنا لوحدهم") : library.query ? T.tr("مفيش فيديو بالاسم ده")
                : p.inList ? T.tr("القايمة فاضية\nكليك يمين على أي فيديو عشان تضيفه هنا، أو اسحبه وسيبه هنا")
                : library.section === "recent" ? T.tr("لسه مشوفتش حاجة هنا\nأي فيديو تشغّله هتلاقيه في المكان ده")
                : p.inFolder ? T.tr("مفيش فيديوهات في الفولدر ده")
                : T.tr("مفيش فيديوهات في الفولدرات دي لسه\nزوّد فولدر، أو اسحب أي فيديو وسيبه هنا")
        }
        Btn { visible: !library.scanning && !library.query && library.section !== "recent" && !p.inList && !p.inFolder && p.mode !== "series"; anchors.horizontalCenter: parent.horizontalCenter; text: T.tr("زوّد فولدر"); icon: "folder"; primary: true; onClicked: win.addFolder() }
    }
}
