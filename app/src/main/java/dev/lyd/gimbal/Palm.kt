package dev.lyd.gimbal

import android.graphics.Bitmap
import android.graphics.Matrix
import android.os.Handler
import android.os.HandlerThread
import android.view.PixelCopy
import android.view.SurfaceView
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.gesturerecognizer.GestureRecognizer

// Only run while the user has armed a one-shot selfie.
class Palm(private val view: SurfaceView, private val rotation: Int, private val detected: (Boolean) -> Unit) {
    private val thread = HandlerThread("Palm").apply { start() }
    private val worker = Handler(thread.looper)
    private var model: GestureRecognizer? = null
    @Volatile private var closed = false
    private var hits = 0

    fun start() {
        worker.post {
            if (closed) return@post
            try {
                val options = GestureRecognizer.GestureRecognizerOptions.builder()
                    .setBaseOptions(BaseOptions.builder().setModelAssetPath("gesture.task").build())
                    .build()
                model = GestureRecognizer.createFromOptions(view.context.applicationContext, options)
                sample()
            } catch (e: Exception) { finish(false) }
            catch (e: LinkageError) { finish(false) }
        }
    }

    private fun sample() {
        if (closed) return
        val buffer = Bitmap.createBitmap(400,300,Bitmap.Config.ARGB_8888)
        try {
            PixelCopy.request(view, buffer, { code ->
                if (!closed) {
                    try {
                        if (code != PixelCopy.SUCCESS) error("Preview unavailable")
                        val upright = Bitmap.createBitmap(buffer,0,0,400,300,
                            Matrix().apply { postRotate(rotation.toFloat()) },true)
                        val image = BitmapImageBuilder(upright).build()
                        val palm = try {
                            model!!.recognize(image).gestures().flatten().any {
                                it.categoryName() == "Open_Palm" && it.score() >= .7f
                            }
                        } finally { image.close() }
                        hits = if (palm) hits+1 else 0
                        if (hits >= 2) finish(true) else worker.postDelayed({ sample() }, 180)
                    } catch (e: Exception) { finish(false) }
                }
            }, worker)
        } catch (e: Exception) { finish(false) }
    }

    private fun finish(ok: Boolean) {
        view.post { if (!closed) detected(ok) }
    }

    fun close() {
        closed = true
        worker.post { model?.close(); thread.quitSafely() }
    }
}
