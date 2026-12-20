package dev.lyd.gimbal

// Count consecutive frames. A held hand must leave the frame before another shot.
class PalmTrigger {
    private var latched = false
    private var count = 0

    fun sample(open: Boolean, countingDown: Boolean): Boolean {
        if (countingDown || open == latched) {
            count = 0
            return false
        }
        count++
        if (count < (if (latched) 4 else 2)) return false
        latched = open
        count = 0
        return latched
    }
}
