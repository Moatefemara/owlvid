import QtQuick

// أول ما البرنامج يفتح: العين بتفتح، والاسم يبان، وبعدها المكتبة.
Rectangle {
    id: i
    color: T.bg
    visible: opacity > 0
    property bool on: true
    opacity: on ? 1 : 0
    Behavior on opacity { NumberAnimation { duration: 320; easing.type: Easing.InOutQuad } }
    function start() { eye.wide = 1; eye.push(); show.start(); done.start() }
    MouseArea { anchors.fill: parent; enabled: i.on; hoverEnabled: true; onClicked: i.on = false }
    LiveEye { id: eye; width: 190; wide: 0; turning: false; anchors { horizontalCenter: parent.horizontalCenter; horizontalCenterOffset: 8; verticalCenter: parent.verticalCenter; verticalCenterOffset: -34 } }
    Image { id: word; source: "qrc:/wordmark.png"; width: 210; fillMode: Image.PreserveAspectFit; mipmap: true; opacity: 0; anchors { horizontalCenter: parent.horizontalCenter; top: eye.bottom; topMargin: 30 } }
    Image { id: by; source: "qrc:/by.png"; width: 168; fillMode: Image.PreserveAspectFit; mipmap: true; opacity: 0; anchors { horizontalCenter: parent.horizontalCenter; bottom: parent.bottom; bottomMargin: 40 } }
    SequentialAnimation {
        id: show
        PauseAnimation { duration: 260 }
        ParallelAnimation {
            NumberAnimation { target: word; property: "opacity"; to: 1; duration: 420; easing.type: Easing.OutCubic }
            NumberAnimation { target: word; property: "anchors.topMargin"; from: 46; to: 26; duration: 420; easing.type: Easing.OutCubic }
            NumberAnimation { target: by; property: "opacity"; to: 1; duration: 700 }
        }
    }
    Timer { id: done; interval: 1500; onTriggered: i.on = false }
}
