package dev.lyd.gimbal

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.roundToInt

fun previewPoint(x: Float, y: Float, rotation: Int) = when (rotation) {
    90 -> y to x
    270 -> 1-y to 1-x
    180 -> x to 1-y
    else -> 1-x to y
}

fun correction(offset: Float): Int {
    val error = abs(offset) - .065f
    if (error <= 0) return 0
    val amount = minOf(18, 2 + (error * 55).roundToInt())
    return if (offset < 0) -amount else amount
}

private fun ByteBuffer.crc(seed: Int, polynomial: Int): Int {
    var value = seed
    repeat(position()) { i ->
        value = value xor (get(i).toInt() and 255)
        repeat(8) {
            value = (value ushr 1) xor (if (value and 1 == 0) 0 else polynomial)
        }
    }
    return value
}

// DUML 04/14 relative yaw, ignored roll and pitch in tenths of a degree.
fun step(sequence: Int, yaw: Int, pitch: Int): ByteArray {
    require(yaw in -20..20 && pitch in -20..20)
    return ByteBuffer.allocate(21).order(ByteOrder.LITTLE_ENDIAN).apply {
        put(byteArrayOf(0x55,21,4))
        put(crc(0x77,0x8c).toByte())
        put(2).put(4).putShort(sequence.toShort())
        put(byteArrayOf(0,4,0x14))
        putShort(yaw.toShort()).putShort(0).putShort(pitch.toShort())
        put(4).put(2)
        putShort(crc(0x3692,0x8408).toShort())
    }.array()
}
