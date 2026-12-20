package dev.lyd.gimbal

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.roundToInt

fun previewPoint(x: Float, y: Float, rotation: Int, front: Boolean): Pair<Float, Float> {
    // Camera2 mirrors only the front preview.
    val (u, v) = when (rotation) {
        90 -> 1-y to x
        270 -> y to 1-x
        180 -> 1-x to 1-y
        else -> x to y
    }
    return (if (front) 1-u else u) to v
}

// Keep tracking directions relative to the preview when the camera faces away.
fun panCommand(x: Int, front: Boolean, reversed: Boolean) =
    if (front == reversed) -x else x

// Keep each command bounded. DUML encodes the requested travel time in 100 ms units.
enum class FollowSpeed(val intervalMs: Long, val travel: Int, val gain: Int, val limit: Int) {
    SLOW(240, 3, 38, 14),
    ORIGINAL(165, 2, 55, 18),
    BRISK(130, 1, 65, 18),
    FAST(95, 1, 80, 20),
    MAX(75, 1, 100, 20)
}

fun correction(offset: Float, speed: FollowSpeed = FollowSpeed.ORIGINAL): Int {
    val error = abs(offset) - .065f
    if (error <= 0) return 0
    val amount = minOf(speed.limit, 2 + (error * speed.gain).roundToInt())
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
fun step(sequence: Int, yaw: Int, pitch: Int, travel: Int = 2): ByteArray {
    require(travel in 1..3)
    require(yaw in -20..20 && pitch in -20..20)
    return ByteBuffer.allocate(21).order(ByteOrder.LITTLE_ENDIAN).apply {
        put(byteArrayOf(0x55,21,4))
        put(crc(0x77,0x8c).toByte())
        put(2).put(4).putShort(sequence.toShort())
        put(byteArrayOf(0x40,4,0x14))
        putShort(yaw.toShort()).putShort(0).putShort(pitch.toShort())
        put(4).put(travel.toByte())
        putShort(crc(0x3692,0x8408).toShort())
    }.array()
}

// Match a complete, checksum-valid gimbal response to our movement sequence.
fun responseCode(bytes: ByteArray, sequence: Int): Int? {
    if (bytes.size < 14 || bytes[0].toInt() != 0x55 || bytes[2].toInt() != 4) return null
    val length = bytes[1].toInt() and 255
    if (length !in 14..bytes.size) return null
    val b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
    b.position(3)
    if (b.crc(0x77,0x8c).toByte() != bytes[3]) return null
    b.position(length-2)
    if (b.crc(0x3692,0x8408).toShort() != b.getShort(length-2)) return null
    if (bytes[4].toInt() != 4 || bytes[5].toInt() != 2 || b.getShort(6) != sequence.toShort()) return null
    if (bytes[8] >= 0 || bytes[9].toInt() != 4 || bytes[10].toInt() != 0x14) return null
    return bytes[11].toInt() and 255
}

fun canFollow(connected: Boolean, armed: Boolean, face: Boolean, measuring: Boolean) =
    connected && armed && face && !measuring

fun directions(x: Int, y: Int, front: Boolean, flipX: Boolean, flipY: Boolean) =
    panCommand(x, front, flipX) to (if (flipY) -y else y)

fun headerValid(bytes: ByteArray): Boolean {
    if (bytes.size < 4 || bytes[0].toInt() != 0x55 || (bytes[2].toInt() and 252) != 4) return false
    val b = ByteBuffer.wrap(bytes)
    b.position(3)
    return b.crc(0x77,0x8c).toByte() == bytes[3]
}

fun frameValid(bytes: ByteArray): Boolean {
    if (bytes.size < 13 || !headerValid(bytes)) return false
    val b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
    b.position(bytes.size-2)
    return b.crc(0x3692,0x8408).toShort() == b.getShort(bytes.size-2)
}

fun cameraRotation(sensor: Int, display: Int, front: Boolean) =
    (sensor + (if (front) display else -display) + 360) % 360
