import QtQuick

// تمرير بالعجلة بخطوات واضحة وحركة ناعمة، بدل زحليقة اللمس.
MouseArea {
    id: w
    property Flickable target
    property real goal: 0
    parent: target
    anchors.fill: parent
    acceptedButtons: Qt.NoButton
    z: 5
    onWheel: function(e) {
        var lo = target.originY, hi = Math.max(lo, target.originY + target.contentHeight + target.bottomMargin - target.height)
        var from = a.running ? goal : target.contentY
        if (e.pixelDelta.y && !e.angleDelta.y) { target.contentY = Math.max(lo, Math.min(hi, from - e.pixelDelta.y)); return }
        goal = Math.max(lo, Math.min(hi, from - e.angleDelta.y * 1.15))
        a.to = goal
        a.restart()
    }
    NumberAnimation { id: a; target: w.target; property: "contentY"; duration: 190; easing.type: Easing.OutCubic }
}
