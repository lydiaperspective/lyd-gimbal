package dev.lyd.gimbal

// Android can deliver the negotiated MTU before service discovery completes.
class Channel<T> {
    var writable: T? = null
    var mtu = 0
    val ready: T? get() = if (mtu >= 21 + 3) writable else null
}
