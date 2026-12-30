pragma Singleton
import QtQuick

// الألوان: أسود ورمادي ورصاصي بس.
QtObject {
    readonly property color black: "#08090A"
    readonly property color bg: "#0E0F10"
    readonly property color side: "#0A0B0C"
    readonly property color surface: "#17191B"
    readonly property color surface2: "#1F2225"
    readonly property color hover: "#282C30"
    readonly property color lead: "#31353A"
    readonly property color leadLight: "#474C52"
    readonly property color grey: "#8E959D"
    readonly property color silver: "#D3D7DB"
    readonly property color text: "#F2F3F4"
    readonly property color text2: "#A5ABB2"
    readonly property color text3: "#7A818A"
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
    function episodes(n) { return n === 1 ? "حلقة واحدة" : n === 2 ? "حلقتين" : n + (n <= 10 ? " حلقات" : " حلقة") }
    function speed(s) { return parseFloat(s.toFixed(2)) + "×" }
    function thumb(p) { return p ? "image://thumb/" + encodeURIComponent(p) : "" }
    function hex(c) { return ("" + c).slice(-6) }
}
