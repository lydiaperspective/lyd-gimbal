package dev.lyd.gimbal

import android.graphics.Bitmap
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.view.PixelCopy
import android.view.SurfaceView

class PatchStream(
    private val view: SurfaceView, x: Float, y: Float, ratio: Float,
    private val result: (Pair<Float,Float>?) -> Unit
) {
    private val thread = HandlerThread("Target").apply { start() }
    private val worker = Handler(thread.looper)
    private val width = 288
    private val height = (width / ratio).toInt()
    private val bitmap = Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888)
    private val pixels = IntArray(width*height)
    private val patch = Patch(width,height,x,y)
    @Volatile private var closed = false

    fun start() { worker.post { sample() } }
    fun close() {
        closed = true
        thread.quitSafely()
    }

    private fun sample() {
        if (closed) return
        val start = SystemClock.elapsedRealtime()
        try {
            PixelCopy.request(view, bitmap, { code ->
                if (closed) return@request
                val point = if (code != PixelCopy.SUCCESS) null else {
                    bitmap.getPixels(pixels,0,width,0,0,width,height)
                    for (i in pixels.indices) {
                        val p = pixels[i]
                        pixels[i] = ((p shr 16 and 255) + 2*(p shr 8 and 255) + (p and 255))/4
                    }
                    patch.locate(pixels)
                }
                view.post {
                    if (!closed) result(point?.takeIf { SystemClock.elapsedRealtime()-start < 300 })
                }
                if (point != null && !closed) worker.postDelayed({ sample() },65)
            },worker)
        } catch (_: IllegalArgumentException) {
            view.post { if (!closed) result(null) }
        }
    }
}
