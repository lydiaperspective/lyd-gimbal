package dev.lyd.gimbal

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.compose.runtime.*

class RemoteControls(private val fire: (ButtonAction) -> Unit) {
    private val handler = Handler(Looper.getMainLooper())
    private var decoder = RemoteFrames()
    private var samples = Samples()
    private val bindings = mutableStateMapOf<ButtonAction, Set<String>>()
    private val last = mutableMapOf<ButtonAction,Long>()
    private val seen = mutableMapOf<ButtonAction,Long>()
    var learning by mutableStateOf<ButtonAction?>(null)
        private set
    var prompt by mutableStateOf("Keep the stand still during setup.")
        private set
    var enabled by mutableStateOf(false)
    var record by mutableStateOf(false)
    private var phase = 0
    fun mapped(action: ButtonAction) = bindings.containsKey(action)
    fun clear() {
        cancel()
        bindings.clear()
        decoder = RemoteFrames()
        enabled = false
        last.clear()
        seen.clear()
    }

    fun cancel() {
        handler.removeCallbacksAndMessages(null)
        learning = null
        prompt = "Keep the stand still during setup."
    }

    fun learn(action: ButtonAction) {
        cancel()
        enabled = false
        learning = action
        samples = Samples()
        phase = 0
        advance()
    }

    private fun advance() {
        val action = learning ?: return
        if (phase == 4) {
            learning = null
            val candidates = samples.candidates()
            bindings.remove(action)
            val conflict = bindings.values.any { it.intersect(candidates).isNotEmpty() }
            if (candidates.isEmpty() || conflict || candidates.size > 16) {
                prompt = "No distinct signal. Retry with the Osmo still."
            } else {
                bindings[action] = candidates
                prompt = "${action.title} learned. Enable controls when ready."
            }
            return
        }
        prompt = when (phase) {
            0 -> "Leave all controls untouched…"
            2 -> "Release and wait…"
            else -> "${action.title} · press and release now"
        }
        handler.postDelayed({ phase++; advance() }, 2000)
    }

    fun notification(bytes: ByteArray) {
        if (learning != null || enabled) decoder.feed(bytes).forEach { receive(it) }
    }

    fun key(code: Int): Boolean {
        val fields = mapOf("key.$code" to 1)
        if (learning == null && (!enabled || bindings.values.none { "key.$code=1" in it })) return false
        receive(fields)
        return true
    }

    private fun receive(fields: Map<String,Int>) {
        if (learning != null) return samples.add(phase,fields)
        if (!enabled) return
        val values = fields.map { "${it.key}=${it.value}" }.toSet()
        val action = bindings.entries.singleOrNull { (_,set) -> set.any { it in values } }?.key ?: return
        val now = SystemClock.elapsedRealtime()
        val elapsed = now - (seen.put(action,now) ?: 0L)
        val shutter = action == ButtonAction.SHUTTER
        if (shutter && elapsed < 500) return
        if (now - (last[action] ?: 0L) < (if (shutter) 900L else 140L)) return
        last[action] = now
        fire(action)
    }
}
