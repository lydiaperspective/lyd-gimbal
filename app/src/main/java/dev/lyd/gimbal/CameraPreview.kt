package dev.lyd.gimbal

import android.annotation.SuppressLint
import android.hardware.camera2.*
import android.hardware.camera2.params.MeteringRectangle
import android.view.SurfaceHolder
import android.view.SurfaceView
import kotlin.math.abs

data class Lens(val id: String, val front: Boolean, val label: String)

fun availableLenses(manager: CameraManager): List<Lens> {
    val cameras = manager.cameraIdList.mapNotNull { id ->
        val info = runCatching { manager.getCameraCharacteristics(id) }.getOrNull()
            ?: return@mapNotNull null
        val facing = info[CameraCharacteristics.LENS_FACING]
        val front = facing == CameraCharacteristics.LENS_FACING_FRONT
        if (!front && facing != CameraCharacteristics.LENS_FACING_BACK) return@mapNotNull null
        val streams = info[CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP]
        if (streams?.getOutputSizes(SurfaceHolder::class.java).isNullOrEmpty()) return@mapNotNull null
        Lens(id, front, if (front) "Front" else "Rear")
    }.sortedByDescending { it.front }
    return cameras.map { lens ->
        if (cameras.count { it.front == lens.front } > 1)
            lens.copy(label = "${lens.label} · ${lens.id}")
        else lens
    }
}

class CameraPreview(private val screen: Main, view: SurfaceView, private val lens: Lens, private val closeUp: Boolean) : CameraDevice.StateCallback() {
    private val holder = view.holder
    private var camera: CameraDevice? = null
    private var closed = false
    private var sensorOrientation = 0
    private val rotation get() = cameraRotation(sensorOrientation, screen.displayDegrees, lens.front)
    val rotationDegrees get() = rotation
    fun updateAspect() {
        screen.aspect = if (rotation % 180 == 0) ratio else 1/ratio
    }
    private var mode = 0
    private var ratio = 1f
    val bufferRatio get() = ratio
    private var focusMode: Int? = null
    private var region: MeteringRectangle? = null
    private var crop: android.graphics.Rect? = null
    private lateinit var sensor: android.graphics.Rect

    @SuppressLint("MissingPermission")
    fun start() = guarded {
        val manager = screen.getSystemService(CameraManager::class.java)
        val id = lens.id
        val info = manager.getCameraCharacteristics(id)
        sensorOrientation = info[CameraCharacteristics.SENSOR_ORIENTATION]!!
        sensor = info[CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE]!!
        mode = info[CameraCharacteristics.STATISTICS_INFO_AVAILABLE_FACE_DETECT_MODES]?.maxOrNull() ?: 0
        if ((info[CameraCharacteristics.CONTROL_MAX_REGIONS_AF] ?: 0) > 0) {
            val modes = info[CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES] ?: intArrayOf()
            focusMode = listOf(CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE,
                CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO).firstOrNull { it in modes }
        }
        val range = info[CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE]
        limits = range
        zoom = if (lens.front && range != null) {
            if (closeUp) range.clamp(if (range.lower < 1f) 1f else 1.4f) else range.lower
        } else 1f
        screen.canCrop = lens.front && range != null && range.upper > range.lower
        val streams = info[CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP]!!
        videoSize = streams.getOutputSizes(android.media.MediaRecorder::class.java)
            .minBy { abs(it.width-1280)+abs(it.height-720) }
        val jpeg = android.graphics.ImageFormat.JPEG
        val photo = streams.getOutputSizes(jpeg).minBy {
            abs(it.width-4000)+abs(it.height-3000)
        }
        reader = android.media.ImageReader.newInstance(photo.width,photo.height,jpeg,2).apply {
            setOnImageAvailableListener({ source ->
                if (!closed) source.acquireLatestImage()?.use { image ->
                    val buffer = image.planes[0].buffer
                    val bytes = ByteArray(buffer.remaining())
                    buffer.get(bytes)
                    Thread {
                        val saved = runCatching { Capture(screen,false).save(bytes) }.getOrDefault(false)
                        screen.runOnUiThread { screen.notice(if (saved) "Photo saved" else "Photo failed") }
                    }.start()
                }
            }, null)
        }
        val sizes = info[CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP]!!
            .getOutputSizes(SurfaceHolder::class.java)
        val size = sizes.minBy { abs(it.width-1280) + abs(it.width.toDouble()/it.height-4.0/3)*3000 }
        holder.setFixedSize(size.width, size.height)
        ratio = size.width.toFloat()/size.height
        updateAspect()
        manager.openCamera(id, this, null)
    }

    private fun guarded(block: () -> Unit) {
        if (closed) return
        try { block() } catch (e: CameraAccessException) {
            fail("Camera unavailable")
        } catch (e: RuntimeException) {
            fail("Cannot start camera")
        }
    }

    fun close() {
        closed = true
        if (clip != null) stopRecording()
        screen.captureReady = false
        screen.cancelPalm()
        camera?.close()
        reader?.close()
    }

    private fun fail(message: String) {
        if (!closed) screen.cameraError(message)
        close()
    }

    override fun onDisconnected(d: CameraDevice) { d.close(); fail("Camera disconnected") }
    override fun onError(d: CameraDevice, error: Int) { d.close(); fail("Camera error $error") }

    private var reader: android.media.ImageReader? = null
    private var session: CameraCaptureSession? = null
    private var clip: Capture? = null
    private var generation = 0
    private lateinit var videoSize: android.util.Size
    private var zoom = 1f
    private var limits: android.util.Range<Float>? = null
    private var repeating: CaptureRequest.Builder? = null

    fun zoomBy(factor: Float) = guarded {
        val builder = repeating ?: return@guarded
        val current = session ?: return@guarded
        val next = limits?.clamp(zoom * factor) ?: return@guarded
        if (next == zoom) return@guarded
        screen.zoomChanged()
        zoom = next
        builder.configure()
        current.setRepeatingRequest(builder.build(), frames, null)
        screen.zoomLabel = "%.1f×".format(zoom)
    }

    fun focus(point: Pair<Float,Float>?) {
        if (closed || focusMode == null) return
        val bounds = crop ?: sensor
        val next = point?.let { (x,y) ->
            val w = minOf(bounds.width().toFloat(), bounds.height()*ratio)
            val h = minOf(bounds.height().toFloat(), bounds.width()/ratio)
            val r = (minOf(w,h)*.065f).toInt().coerceAtLeast(1)
            val u = (bounds.exactCenterX()+(x-.5f)*w).toInt().coerceIn(bounds.left+r,bounds.right-r)
            val v = (bounds.exactCenterY()+(y-.5f)*h).toInt().coerceIn(bounds.top+r,bounds.bottom-r)
            val old = region?.rect
            if (old != null && abs(u-old.centerX()) < r/2 && abs(v-old.centerY()) < r/2) return
            MeteringRectangle(u-r,v-r,2*r,2*r,MeteringRectangle.METERING_WEIGHT_MAX)
        }
        if (next == region) return
        region = next
        val builder = repeating ?: return
        val current = session ?: return
        try {
            builder.configure()
            current.setRepeatingRequest(builder.build(), frames, null)
        } catch (_: CameraAccessException) {
            screen.notice("Focus area unavailable")
        } catch (_: IllegalStateException) {
            // Session is changing between preview and recording.
        }
    }

    private fun CaptureRequest.Builder.configure() {
        focusMode?.let {
            set(CaptureRequest.CONTROL_AF_MODE, it)
            set(CaptureRequest.CONTROL_AF_REGIONS, region?.let { area -> arrayOf(area) })
        }
        set(CaptureRequest.STATISTICS_FACE_DETECT_MODE, mode)
        set(CaptureRequest.CONTROL_ZOOM_RATIO, zoom)
    }

    fun shoot() = guarded {
        val d = camera ?: return@guarded
        val request = d.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE).apply {
            addTarget(reader!!.surface)
            configure()
            set(CaptureRequest.JPEG_ORIENTATION, rotation)
        }
        session?.capture(request.build(), object : CameraCaptureSession.CaptureCallback() {
            override fun onCaptureFailed(s: CameraCaptureSession, r: CaptureRequest, failure: CaptureFailure) {
                if (!closed) screen.notice("Photo failed")
            }
        }, null)
    }

    fun record(audio: Boolean) {
        if (clip != null) return
        try {
            val next = Capture(screen,true)
            clip = next
            val recorder = next.prepare(screen,videoSize,rotation,audio) {
                if (!closed && clip === next) stopRecording()
            }
            screen.recording(true)
            bind(recorder.surface)
        } catch (e: Exception) {
            stopRecording()
        }
    }

    fun stopRecording() {
        val old = clip
        clip = null
        generation++
        runCatching { session?.stopRepeating() }
        screen.recording(false)
        screen.notice(if (old?.finish() == true) "Video saved" else "Video could not be saved")
        if (!closed) bind(null)
    }

    override fun onOpened(d: CameraDevice) {
        if (closed) return d.close()
        camera = d
        bind(null)
    }

    private fun bind(movie: android.view.Surface?) = guarded {
        val d = camera ?: return@guarded
        val version = ++generation
        screen.captureReady = false
        session = null
        val target = movie ?: reader!!.surface
        d.createCaptureSession(listOf(holder.surface,target), object : CameraCaptureSession.StateCallback() {
            override fun onConfigureFailed(s: CameraCaptureSession) {
                if (closed || version != generation) return
                if (movie != null) stopRecording() else fail("Preview unavailable")
            }

            override fun onConfigured(s: CameraCaptureSession) = guarded {
                if (version != generation) return@guarded
                session = s
                val template = if (movie == null) CameraDevice.TEMPLATE_PREVIEW else CameraDevice.TEMPLATE_RECORD
                val request = d.createCaptureRequest(template).apply {
                    addTarget(holder.surface)
                    if (movie != null) addTarget(movie)
                    configure()
                }
                repeating = request
                screen.zoomLabel = "%.1f×".format(zoom)
                s.setRepeatingRequest(request.build(), frames, null)
                if (movie != null) {
                    try { clip!!.start() } catch (e: RuntimeException) {
                        stopRecording()
                        return@guarded
                    }
                }
                screen.captureReady = true
                if (mode == 0) screen.lost("No camera face detection")
            }
        }, null)
    }

    private val frames = object : CameraCaptureSession.CaptureCallback() {
        override fun onCaptureCompleted(session: CameraCaptureSession, request: CaptureRequest, result: TotalCaptureResult) {
            if (closed || session !== this@CameraPreview.session) return
            val bounds = result[CaptureResult.SCALER_CROP_REGION] ?: sensor
            crop = bounds
            if (mode == 0) return
            val w = minOf(bounds.width().toFloat(), bounds.height()*ratio)
            val h = minOf(bounds.height().toFloat(), bounds.width()/ratio)
            val sideways = rotation % 180 != 0
            val faces = result[CaptureResult.STATISTICS_FACES].orEmpty().filter { it.score >= 50 }.map { face ->
                val box = face.bounds
                val x = .5f + (box.exactCenterX()-bounds.exactCenterX())/w
                val y = .5f + (box.exactCenterY()-bounds.exactCenterY())/h
                val (px, py) = previewPoint(x,y,rotation,lens.front)
                Subject(px,py, if (sideways) box.height()/h else box.width()/w,
                    if (sideways) box.width()/w else box.height()/h, face.id.takeIf { it >= 0 })
            }
            screen.faces(faces)
        }
    }
}
