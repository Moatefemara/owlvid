pragma Singleton
import QtQuick

// الألوان: أسود ورمادي ورصاصي بس.
QtObject {
    readonly property color black: "#0B0B0C"
    readonly property color bg: "#121315"
    readonly property color side: "#0E0F11"
    readonly property color surface: "#1B1C1F"
    readonly property color surface2: "#24262A"
    readonly property color hover: "#2C2F34"
    readonly property color lead: "#3A3D42"
    readonly property color leadLight: "#555A62"
    readonly property color grey: "#9AA0A6"
    readonly property color silver: "#D5D8DC"
    readonly property color text: "#ECEDEF"
    readonly property color text2: "#A4A9B0"
    readonly property color text3: "#7C818A"
    readonly property string font: "IBM Plex Sans Arabic"

    function time(s) {
        s = Math.max(0, Math.floor(s || 0))
        var h = Math.floor(s / 3600), m = Math.floor(s % 3600 / 60), x = s % 60
        return (h > 0 ? h + ":" + (m < 10 ? "0" : "") : "") + m + ":" + (x < 10 ? "0" : "") + x
    }
    function size(b) {
        if (!(b > 0)) return ""
        var mb = b / 1048576
        if (mb >= 1024) return (mb / 1024).toFixed(1).replace(/\.0$/, "") + " جيجا"
        if (mb >= 1) return Math.round(mb) + " ميجا"
        return Math.max(1, Math.round(b / 1024)) + " كيلو"
    }
    function videos(n) {
        if (n === 0) return "مفيش فيديوهات"
        if (n === 1) return "فيديو واحد"
        if (n === 2) return "فيديوهين"
        return n + (n <= 10 ? " فيديوهات" : " فيديو")
    }
    function speed(s) { return parseFloat(s.toFixed(2)) + "×" }
    function thumb(p) { return p ? "image://thumb/" + encodeURIComponent(p) : "" }
    function hex(c) { return ("" + c).slice(-6) }
}
