import QtQuick
import QtQuick.Window
Image {
    property string name
    property color color: T.text
    property real size: 22
    width: size
    height: size
    sourceSize: Qt.size(Math.ceil(size * Screen.devicePixelRatio), Math.ceil(size * Screen.devicePixelRatio))
    source: name ? "image://icon/" + name + "/" + T.hex(color) : ""
    mirror: name === "back" && !T.ar
    smooth: true
}
