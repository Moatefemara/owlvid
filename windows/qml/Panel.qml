import QtQuick
import QtQuick.Controls

// الجزء اللي بيفتح من الجنب: القايمة أو الصوت والصورة أو الترجمة.
Rectangle {
    id: p
    property string kind: ""
    property string last: "queue"
    readonly property bool shown: kind !== ""
    signal close()
    onKindChanged: if (kind) last = kind
    width: 348
    color: "#F2141517"
    x: shown ? parent.width - width : parent.width + 4
    visible: x < parent.width
    Behavior on x { NumberAnimation { duration: 210; easing.type: Easing.OutCubic } }
    LayoutMirroring.enabled: true
    LayoutMirroring.childrenInherit: true
    MouseArea { anchors.fill: parent; acceptedButtons: Qt.AllButtons; hoverEnabled: true; onWheel: function(w) { w.accepted = true } }
    Rectangle { width: 1; height: parent.height; x: 0; color: T.surface2 }

    Item {
        id: hd
        anchors { left: parent.left; right: parent.right; top: parent.top; leftMargin: 20; rightMargin: 12; topMargin: 12 }
        height: 44
        Txt { anchors { left: parent.left; verticalCenter: parent.verticalCenter } font.pixelSize: 17; font.weight: Font.DemiBold; text: p.last === "queue" ? "بيتعرض دلوقتي" : p.last === "tune" ? "الصوت والصورة" : "الترجمة" }
        Row {
            anchors { right: parent.right; verticalCenter: parent.verticalCenter }
            IconBtn { visible: p.last === "queue"; size: 36; iconSize: 19; icon: "shuffle"; on: player.shuffle; dim: !player.shuffle; tip: player.shuffle ? "رجّع الترتيب" : "لخبط الترتيب"; onClicked: player.shuffle = !player.shuffle }
            IconBtn { visible: p.last === "queue"; size: 36; iconSize: 19; icon: player.repeat === 2 ? "repeat1" : "repeat"; on: player.repeat > 0; dim: player.repeat === 0; tip: win.repeatNames[player.repeat]; onClicked: win.act("repeat", 0) }
            IconBtn { visible: p.last === "tune"; size: 36; iconSize: 19; icon: "replay"; dim: true; tip: "رجّع الأصل"; onClicked: { player.resetAv(); win.hud("replay", "الصوت والصورة رجعوا للأصل") } }
            IconBtn { size: 36; iconSize: 18; icon: "close"; dim: true; tip: "اقفل"; onClicked: p.close() }
        }
    }

    ListView {
        id: ql
        visible: p.last === "queue"
        anchors { left: parent.left; right: parent.right; top: hd.bottom; bottom: parent.bottom; topMargin: 6 }
        clip: true
        model: player.queue
        boundsBehavior: Flickable.StopAtBounds
        ScrollBar.vertical: Bar { }
        WheelScroll { target: ql }
        onVisibleChanged: if (visible) positionViewAtIndex(player.index, ListView.Center)
        Connections { target: p; function onShownChanged() { if (p.shown) ql.positionViewAtIndex(player.index, ListView.Center) } }
        delegate: Item {
            id: q
            required property int index
            required property string modelData
            readonly property bool now: index === player.index
            width: ql.width
            height: 70
            Rectangle { anchors { fill: parent; leftMargin: 10; rightMargin: 10; topMargin: 2; bottomMargin: 2 } radius: 12; color: q.now ? T.surface2 : qm.containsMouse ? T.surface : "transparent" }
            Thumb { id: qt; path: q.modelData; radius: 8; width: 92; height: 52; anchors { left: parent.left; leftMargin: 18; verticalCenter: parent.verticalCenter }
                Rectangle { visible: q.now; anchors.fill: parent; radius: 8; color: "#90000000"; Icon { anchors.centerIn: parent; name: player.paused ? "pause" : "play"; size: 22 } } }
            Txt { text: win.nameOf(q.modelData); font.pixelSize: 13; font.weight: q.now ? Font.Medium : Font.Normal; color: q.now ? T.text : T.text2; wrapMode: Text.Wrap; maximumLineCount: 2; elide: Text.ElideRight
                anchors { left: qt.right; leftMargin: 12; right: rm.left; rightMargin: 4; verticalCenter: parent.verticalCenter } }
            MouseArea { id: qm; anchors.fill: parent; hoverEnabled: true; cursorShape: Qt.PointingHandCursor; onClicked: if (!q.now) player.playAt(q.index) }
            IconBtn { id: rm; size: 30; iconSize: 14; icon: "close"; dim: true; tip: "شيله من القايمة"; opacity: !q.now && (qm.containsMouse || hovered) ? 1 : 0; enabled: !q.now; anchors { right: parent.right; rightMargin: 16; verticalCenter: parent.verticalCenter } onClicked: player.removeAt(q.index) }
        }
    }

    Flickable {
        id: tf
        visible: p.last === "tune"
        anchors { left: parent.left; right: parent.right; top: hd.bottom; bottom: parent.bottom; topMargin: 4 }
        contentHeight: tc.height + 30
        clip: true
        boundsBehavior: Flickable.StopAtBounds
        ScrollBar.vertical: Bar { }
        WheelScroll { target: tf; z: -1 }
        Column {
            id: tc
            x: 20
            width: parent.width - 40
            spacing: 10
            Txt { anchors.left: parent.left; text: "المعادل"; color: T.text2; font.weight: Font.Medium; font.pixelSize: 13 }
            Flow {
                width: parent.width
                spacing: 6
                Repeater {
                    model: win.eqPresets
                    Rectangle {
                        id: chip
                        required property var modelData
                        readonly property bool sel: win.sameEq(player.av.eq, modelData.v)
                        width: ct.width + 22; height: 30; radius: 15
                        color: sel ? T.silver : cm.containsMouse ? T.hover : T.surface2
                        Txt { id: ct; anchors.centerIn: parent; text: chip.modelData.t; font.pixelSize: 13; color: chip.sel ? T.bg : T.text }
                        MouseArea { id: cm; anchors.fill: parent; hoverEnabled: true; cursorShape: Qt.PointingHandCursor; onClicked: player.setAv("eq", chip.modelData.v) }
                    }
                }
            }
            Row {
                id: bands
                LayoutMirroring.enabled: false
                LayoutMirroring.childrenInherit: true
                width: parent.width
                height: 142
                Repeater {
                    model: ["31", "62", "125", "250", "500", "1k", "2k", "4k", "8k", "16k"]
                    Item {
                        id: bd
                        required property int index
                        required property string modelData
                        readonly property real g: player.av.eq && player.av.eq.length > index ? player.av.eq[index] : 0
                        width: bands.width / 10
                        height: bands.height
                        Rectangle { id: bt; x: (parent.width - 4) / 2; width: 4; height: 104; y: 8; radius: 2; color: T.lead
                            Rectangle { width: 4; radius: 2; color: T.silver; y: bd.g >= 0 ? 52 - bd.g / 12 * 52 : 52; height: Math.abs(bd.g) / 12 * 52 } }
                        Rectangle { width: 14; height: 14; radius: 7; color: T.text; x: (parent.width - 14) / 2; y: 8 + 52 - bd.g / 12 * 52 - 7; scale: bm.pressed || bm.containsMouse ? 1.15 : 0.95 }
                        Txt { text: bd.modelData; color: bm.containsMouse ? T.text2 : T.text3; font.pixelSize: 10; anchors { horizontalCenter: parent.horizontalCenter; bottom: parent.bottom } }
                        MouseArea { id: bm; anchors.fill: parent; hoverEnabled: true; preventStealing: true; cursorShape: Qt.PointingHandCursor
                            function put(y) { var v = Math.max(-12, Math.min(12, (60 - y) / 52 * 12)); if (Math.abs(v) < 0.7) v = 0; win.setBand(bd.index, Math.round(v * 2) / 2) }
                            onPressed: function(e) { put(e.y) } onPositionChanged: function(e) { if (pressed) put(e.y) } onDoubleClicked: win.setBand(bd.index, 0) }
                    }
                }
            }
            Slide { label: "تعلية الصوت"; value: player.av.boost || 0; shown: Math.round(value) + "%"; onMoved: function(v) { player.setAv("boost", v) } }
            Slide { label: "تقوية البيس"; value: player.av.bass || 0; shown: Math.round(value) + "%"; onMoved: function(v) { player.setAv("bass", v) } }
            Slide { label: "توازن السماعات"; from: -100; value: player.av.balance || 0; shown: value === 0 ? "في النص" : (value < 0 ? "شمال " : "يمين ") + Math.abs(Math.round(value)) + "%"; onMoved: function(v) { player.setAv("balance", v) } }
            Rectangle { width: parent.width; height: 1; color: T.surface2 }
            Txt { anchors.left: parent.left; text: "الصورة"; color: T.text2; font.weight: Font.Medium; font.pixelSize: 13 }
            Repeater {
                model: [["السطوع", "brightness"], ["التباين", "contrast"], ["تشبّع الألوان", "saturation"], ["جاما", "gamma"]]
                Slide { required property var modelData; width: tc.width; label: modelData[0]; from: -100; value: player.av[modelData[1]] || 0; shown: (value > 0 ? "+" : "") + Math.round(value); onMoved: function(v) { player.setAv(modelData[1], v) } }
            }
            Slide { label: "عين البومة: تعتيم للمشاهدة بالليل"; value: win.dim * 100; to: 80; shown: Math.round(value) + "%"; onMoved: function(v) { win.dim = v / 100 } }
            Toggle { label: "اعكس الصورة زي المراية"; on: !!player.av.mirror; onToggled: function(v) { player.setAv("mirror", v) } }
        }
    }

    Flickable {
        id: sf
        visible: p.last === "subs"
        anchors { left: parent.left; right: parent.right; top: hd.bottom; bottom: parent.bottom; topMargin: 4 }
        contentHeight: sc.height + 30
        clip: true
        boundsBehavior: Flickable.StopAtBounds
        ScrollBar.vertical: Bar { }
        Column {
            id: sc
            x: 20
            width: parent.width - 40
            spacing: 10
            Column {
                width: parent.width
                spacing: 2
                Repeater {
                    model: [{id: 0, label: "من غير ترجمة", extra: "", selected: !player.subTracks.some(function(t) { return t.selected })}].concat(player.subTracks)
                    Item {
                        id: st
                        required property var modelData
                        width: sc.width; height: 42
                        Rectangle { anchors.fill: parent; anchors.leftMargin: -8; anchors.rightMargin: -8; radius: 10; color: st.modelData.selected ? T.surface2 : sm.containsMouse ? T.surface : "transparent" }
                        Icon { id: sk; name: "check"; size: 18; opacity: st.modelData.selected ? 1 : 0; anchors { left: parent.left; verticalCenter: parent.verticalCenter } }
                        Txt { text: st.modelData.label; elide: Text.ElideMiddle; font.weight: st.modelData.selected ? Font.Medium : Font.Normal; anchors { left: sk.right; leftMargin: 10; right: se.left; rightMargin: 8; verticalCenter: parent.verticalCenter } }
                        Txt { id: se; text: st.modelData.extra || ""; color: T.text3; font.pixelSize: 12; width: Math.min(implicitWidth, 130); elide: Text.ElideRight; anchors { right: parent.right; verticalCenter: parent.verticalCenter } }
                        MouseArea { id: sm; anchors.fill: parent; hoverEnabled: true; cursorShape: Qt.PointingHandCursor; onClicked: player.selectSub(st.modelData.id) }
                    }
                }
            }
            Btn { anchors.left: parent.left; text: "افتح ملف ترجمة"; icon: "folder"; small: true; onClicked: win.pickSub() }
            Rectangle { width: parent.width; height: 1; color: T.surface2 }
            Item {
                width: parent.width; height: 40
                Txt { text: "توقيت الترجمة"; anchors { left: parent.left; verticalCenter: parent.verticalCenter } font.pixelSize: 14 }
                Row {
                    LayoutMirroring.enabled: false
                    LayoutMirroring.childrenInherit: true
                    spacing: 2
                    anchors { left: parent.left; verticalCenter: parent.verticalCenter; leftMargin: -8 }
                    IconBtn { size: 34; iconSize: 17; icon: "minus"; tip: "الترجمة تظهر بدري"; onClicked: win.act("subdelay", -0.1) }
                    Txt { width: 62; horizontalAlignment: Text.AlignHCenter; text: (player.subDelay > 0 ? "+" : "") + player.subDelay.toFixed(1) + " ث"; anchors.verticalCenter: parent.verticalCenter; font.pixelSize: 14
                        MouseArea { anchors.fill: parent; onDoubleClicked: player.subDelay = 0 } }
                    IconBtn { size: 34; iconSize: 17; icon: "add"; tip: "الترجمة تظهر متأخر"; onClicked: win.act("subdelay", 0.1) }
                }
            }
            Slide { label: "حجم الخط"; from: 50; to: 220; def: 100; value: player.subSize; stepSize: 5; shown: Math.round(value) + "%"; onMoved: function(v) { player.subSize = v } }
            Slide { label: "مكان الترجمة"; from: 50; to: 100; def: 100; value: player.subPos; shown: value >= 99 ? "تحت" : value <= 55 ? "في النص" : Math.round(value) + "%"; onMoved: function(v) { player.subPos = v } }
            Toggle { label: "خلفية غامقة ورا الكلام"; on: player.subBox; onToggled: function(v) { player.subBox = v } }
        }
    }
}
