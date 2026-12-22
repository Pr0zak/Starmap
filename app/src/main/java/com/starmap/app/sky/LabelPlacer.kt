package com.starmap.app.sky

/**
 * Greedy label placement for one frame: labels are offered in priority order and
 * each is drawn only if its box doesn't overlap one already placed. Boxes are kept
 * in a reusable pool so a frame allocates nothing once warmed up.
 */
internal class LabelPlacer {
    private val boxes = ArrayList<FloatArray>()
    private var used = 0

    /** Forget every placed box; call once at the start of each frame. */
    fun reset() {
        used = 0
    }

    fun fits(left: Float, top: Float, right: Float, bottom: Float): Boolean {
        for (i in 0 until used) {
            val b = boxes[i]
            if (left < b[2] && right > b[0] && top < b[3] && bottom > b[1]) return false
        }
        return true
    }

    /** Claim a box whether or not it overlaps (for labels that must always show). */
    fun reserve(left: Float, top: Float, right: Float, bottom: Float) {
        if (used == boxes.size) boxes.add(FloatArray(4))
        val b = boxes[used++]
        b[0] = left; b[1] = top; b[2] = right; b[3] = bottom
    }

    /** Where [placeBeside] put the label: its left edge and text baseline. */
    var placedX = 0f
        private set
    var placedY = 0f
        private set

    /**
     * Finds room for a [width] wide, [height] tall label next to a marker at ([x], [y]):
     * right above, right below, left above, then left below, [gap] away sideways. Claims
     * the first free spot that also keeps the label between 0 and [maxRight], and leaves it
     * in [placedX] and [placedY]; false if there is none.
     */
    fun placeBeside(x: Float, y: Float, width: Float, height: Float, gap: Float, maxRight: Float): Boolean {
        for (side in 0..3) {
            val left = if (side < 2) x + gap else x - gap - width
            if (left < 0f || left + width > maxRight) continue
            val baseline = if (side % 2 == 0) y - height * 0.3f else y + height * 1.1f
            // Text sits on its baseline, with a little of it hanging below.
            if (tryPlace(left, baseline - height * 0.8f, left + width, baseline + height * 0.2f)) {
                placedX = left
                placedY = baseline
                return true
            }
        }
        return false
    }

    /** Claim the box if it's free; returns whether the label should be drawn. */
    fun tryPlace(left: Float, top: Float, right: Float, bottom: Float): Boolean {
        if (!fits(left, top, right, bottom)) return false
        reserve(left, top, right, bottom)
        return true
    }
}
