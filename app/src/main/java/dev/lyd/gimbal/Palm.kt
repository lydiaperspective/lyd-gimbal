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

// One recognizer per active preview. Never queue multiple frame copies.
class Palm(private val view: SurfaceView, private val rotation: Int, private val detected: (Boolean?) -> Unit) {
    private val thread = HandlerThread("Palm").apply { start() }
    private val worker = Handler(thread.looper)
    private var model: GestureRecognizer? = null
    @Volatile private var closed = false
    private val buffer = Bitmap.createBitmap(400,300,Bitmap.Config.ARGB_8888)
    private var copyFailures = 0

    fun start() {
        worker.post {
            if (closed) return@post
            try {
                val options = GestureRecognizer.GestureRecognizerOptions.builder()
                    .setBaseOptions(BaseOptions.builder().setModelAssetPath("gesture.task").build())
                    .build()
                model = GestureRecognizer.createFromOptions(view.context.applicationContext, options)
                sample()
            } catch (e: Exception) { report(null) }
            catch (e: LinkageError) { report(null) }
        }
    }

    private fun sample() {
        if (closed) return
        try {
            PixelCopy.request(view, buffer, { code ->
                if (!closed) {
                    try {
                        if (code != PixelCopy.SUCCESS) {
                            if (++copyFailures < 6) worker.postDelayed({ sample() }, 250)
                            else report(null)
                            return@request
                        }
                        copyFailures = 0
                        val upright = if (rotation == 0) buffer.copy(Bitmap.Config.ARGB_8888, false)
                        else Bitmap.createBitmap(buffer,0,0,400,300,
                            Matrix().apply { postRotate(rotation.toFloat()) },true)
                        val image = BitmapImageBuilder(upright).build()
                        val palm = try {
                            model!!.recognize(image).gestures().flatten().any {
                                it.categoryName() == "Open_Palm" && it.score() >= .7f
                            }
                        } finally { image.close() }
                        report(palm)
                        if (!closed) worker.postDelayed({ sample() }, 200)
                    } catch (e: Exception) { report(null) }
                }
            }, worker)
        } catch (e: Exception) { report(null) }
    }

    private fun report(ok: Boolean?) {
        view.post { if (!closed) detected(ok) }
    }

    fun close() {
        closed = true
        worker.post { model?.close(); thread.quitSafely() }
    }
}
