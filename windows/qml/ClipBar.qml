import QtQuick

// قص مقطع: حرّك الطرفين على شريط الوقت، واحفظه فيديو أو صوت.
Rectangle {
    id: c
    property bool on: false
    property real a: 0
    property real b: 0
    property bool looping: false
    readonly property real minimum: 0.5
    signal closed()
    height: 58
    radius: 18
    color: "#F0141517"
    border.color: T.leadLight
    LayoutMirroring.enabled: T.ar
    LayoutMirroring.childrenInherit: true
    MouseArea { anchors.fill: parent; hoverEnabled: true; onWheel: function(w) { w.accepted = true } }

    function start() {
        var len = Math.min(30, player.duration)
        a = Math.max(0, Math.min(player.position, player.duration - len)); b = Math.min(player.duration, a + len)
        looping = false
        on = true
    }
    function stop() { on = false; if (looping) player.setLoop(-1, -1); looping = false }
    function put(first, sec) {
        if (first) a = Math.max(0, Math.min(sec, b - minimum)); else b = Math.min(player.duration, Math.max(sec, a + minimum))
        if (looping) player.setLoop(a, b)
    }
    function loop() { looping = !looping; if (looping) { player.setLoop(a, b); player.seek(a); player.setPaused(false) } else player.setLoop(-1, -1) }
    function save(sound) { cutter.start(player.path, a, b, sound); stop() }
    Connections { target: player; function onFileChanged() { c.on = false; c.looping = false } }

    Row {
        anchors { left: parent.left; leftMargin: 12; verticalCenter: parent.verticalCenter }
        spacing: 6
        IconBtn { size: 38; iconSize: 20; icon: "edgea"; tip: T.tr("ابدأ من هنا"); onClicked: c.put(true, player.position) }
        IconBtn { size: 38; iconSize: 20; icon: "edgeb"; tip: T.tr("اقف هنا"); onClicked: c.put(false, player.position) }
        IconBtn { size: 38; iconSize: 20; icon: "repeat"; on: c.looping; tip: T.tr("كرّره عشان تسمعه"); onClicked: c.loop() }
        Txt { anchors.verticalCenter: parent.verticalCenter; leftPadding: 8; rightPadding: 8; font.pixelSize: 14; font.weight: Font.Medium; text: "\u200E" + T.time(c.a) + "  -  " + T.time(c.b) }
    }
    Row {
        anchors { right: parent.right; rightMargin: 12; verticalCenter: parent.verticalCenter }
        spacing: 8
        Btn { small: true; primary: true; icon: "save"; text: T.tr("احفظه فيديو"); anchors.verticalCenter: parent.verticalCenter; enabled: !cutter.busy; onClicked: c.save(false) }
        Btn { small: true; icon: "music"; text: T.tr("صوت بس"); anchors.verticalCenter: parent.verticalCenter; enabled: !cutter.busy; onClicked: c.save(true) }
        IconBtn { size: 36; iconSize: 17; icon: "close"; dim: true; tip: T.tr("اقفل القص"); anchors.verticalCenter: parent.verticalCenter; onClicked: c.stop() }
    }
}
