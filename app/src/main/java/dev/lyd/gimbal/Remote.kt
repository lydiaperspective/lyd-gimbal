package dev.lyd.gimbal

enum class ButtonAction(val title: String) {
    SHUTTER("Record button"), IN("Zoom in"), OUT("Zoom out")
}

// Frame notifications can split one command across packets or batch several.
class RemoteFrames {
    private var buffer = byteArrayOf()
    fun feed(chunk: ByteArray): List<Map<String, Int>> {
        buffer += chunk
        val events = mutableListOf<Map<String, Int>>()
        while (buffer.size >= 4) {
            val length = (buffer[1].toInt() and 255) + ((buffer[2].toInt() and 3) shl 8)
            if (!headerValid(buffer) || length < 13) {
                buffer = buffer.copyOfRange(1, buffer.size)
                continue
            }
            if (buffer.size < length) break
            val frame = buffer.copyOf(length)
            buffer = buffer.copyOfRange(length, buffer.size)
            if (!frameValid(frame) || frame[8] < 0) continue
            val id = listOf(frame[4],frame[9],frame[10]).joinToString(".")
            // Ignore attitude, counter and header fields. For the gimbal pose push,
            // only inspect the trailing controls.
            val offset = if (frame[9].toInt() == 4 && frame[10].toInt() == 5) 11 else 0
            val fields = mutableMapOf<String,Int>()
            for (i in offset until minOf(length-13,32)) fields["$id.$i"] = frame[11+i].toInt() and 255
            if (fields.isNotEmpty()) events.add(fields)
        }
        return events
    }
}

// A candidate must occur in both press windows and never in either idle window.
class Samples {
    private val idle = mutableSetOf<String>()
    private val first = mutableSetOf<String>()
    private val second = mutableSetOf<String>()
    fun add(phase: Int, fields: Map<String,Int>) {
        val target = when (phase) { 1 -> first; 3 -> second; else -> idle }
        for ((key,value) in fields) {
            if (target.size < 4096) target.add("$key=$value")
        }
    }
    fun candidates() = first.intersect(second).minus(idle)
        .filter { !it.endsWith("=0") }.toSet()
}
