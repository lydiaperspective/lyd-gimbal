package dev.lyd.gimbal

import kotlin.math.*

fun sensorPoint(x: Float, y: Float, rotation: Int, front: Boolean) =
    previewPoint(if (front) 1-x else x, y, (360-rotation)%360, false)

data class Subject(val x: Float, val y: Float, val w: Float, val h: Float, val id: Int?) {
    fun distance(u: Float, v: Float) = hypot(x-u, y-v)
    fun contains(u: Float, v: Float) =
        abs(x-u) <= max(.045f,w*.55f) && abs(y-v) <= max(.045f,h*.55f)

    fun match(faces: List<Subject>): Subject? {
        if (id != null) return faces.singleOrNull { it.id == id }
        // SIMPLE detection has no stable IDs. Refuse ambiguous handoffs.
        return faces.singleOrNull {
            it.distance(x,y) < min(.13f,max(.055f,w*.55f)) && it.w/w in .6f..1.6f
        }
    }
}

// Local zero-mean normalized correlation against the original selection.
// Keeping the template fixed prevents gradual drift onto background pixels.
class Patch(private val width: Int, private val height: Int, x: Float, y: Float) {
    private val radius = 10
    private var cx = (x*width).roundToInt()
    private var cy = (y*height).roundToInt()
    private val offsets = (-radius..radius step 2).flatMap { dy ->
        (-radius..radius step 2).map { dx -> dy*width+dx }
    }.toIntArray()
    private var template: IntArray? = null
    private var sum = 0
    private var energy = 0.0

    fun locate(gray: IntArray): Pair<Float,Float>? {
        if (cx !in radius until width-radius || cy !in radius until height-radius) return null
        val n = offsets.size.toDouble()
        val ref = template
        if (ref == null) {
            val values = IntArray(offsets.size) { gray[cy*width+cx+offsets[it]] }
            sum = values.sum()
            energy = values.sumOf { it*it } - sum*sum/n
            if (energy < 64*n) return null
            template = values
        } else {
            var best = .72
            var bx = -1
            var by = -1
            val scores = DoubleArray(41*41)
            for (v in max(radius,cy-20)..min(height-radius-1,cy+20)) {
                for (u in max(radius,cx-20)..min(width-radius-1,cx+20)) {
                    var dot = 0
                    var total = 0
                    var squared = 0
                    val base = v*width+u
                    for (i in offsets.indices) {
                        val value = gray[base+offsets[i]]
                        dot += value*ref[i]
                        total += value
                        squared += value*value
                    }
                    val variance = squared-total*total/n
                    if (variance < 25*n) continue
                    val score = (dot-sum*total/n)/sqrt(variance*energy)
                    scores[(v-cy+20)*41+u-cx+20] = score
                    if (score > best) { best = score; bx = u; by = v }
                }
            }
            if (bx < 0) return null
            for (i in scores.indices) {
                if (scores[i] > best-.035 &&
                    (abs(i%41+cx-20-bx)>5 || abs(i/41+cy-20-by)>5)) return null
            }
            cx = bx
            cy = by
        }
        return cx.toFloat()/width to cy.toFloat()/height
    }
}
