import QtQuick

// صورة الفيديو بحواف مدوّرة، ومكانها علامة فيديو لحد ما الصورة تجهز.
Item {
    id: t
    property string path
    property real radius: 12
    property real zoom: 1
    Rectangle {
        anchors.fill: parent
        radius: t.radius
        color: T.surface2
        Icon { anchors.centerIn: parent; name: "video"; size: Math.min(40, t.height * 0.34); color: T.leadLight; visible: img.status !== Image.Ready }
    }
    Item {
        id: box
        anchors.fill: parent
        visible: false
        clip: true
        layer.enabled: true
        layer.smooth: true
        Image {
            id: img
            anchors.fill: parent
            source: T.thumb(t.path)
            asynchronous: true
            fillMode: Image.PreserveAspectCrop
            sourceSize: Qt.size(480, 270)
            scale: t.zoom
            Behavior on scale { NumberAnimation { duration: 220; easing.type: Easing.OutCubic } }
        }
    }
    ShaderEffect {
        anchors.fill: parent
        property variant source: box
        property real radius: t.radius
        property size size: Qt.size(width, height)
        fragmentShader: "qrc:/qml/rounded.frag.qsb"
        opacity: img.status === Image.Ready ? 1 : 0
        Behavior on opacity { NumberAnimation { duration: 200 } }
    }
}
