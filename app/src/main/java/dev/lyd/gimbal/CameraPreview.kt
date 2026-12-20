package dev.lyd.gimbal

import android.annotation.SuppressLint
import android.hardware.camera2.*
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

class CameraPreview(private val screen: Main, view: SurfaceView, private val lens: Lens) : CameraDevice.StateCallback() {
    private val holder = view.holder
    private var camera: CameraDevice? = null
    private var closed = false
    private var rotation = 0
    private var mode = 0
    private var ratio = 1f
    private lateinit var sensor: android.graphics.Rect

    @SuppressLint("MissingPermission")
    fun start() = guarded {
        val manager = screen.getSystemService(CameraManager::class.java)
        val id = lens.id
        val info = manager.getCameraCharacteristics(id)
        rotation = info[CameraCharacteristics.SENSOR_ORIENTATION]!!
        sensor = info[CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE]!!
        mode = info[CameraCharacteristics.STATISTICS_INFO_AVAILABLE_FACE_DETECT_MODES]?.maxOrNull() ?: 0
        val sizes = info[CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP]!!
            .getOutputSizes(SurfaceHolder::class.java)
        val size = sizes.minBy { abs(it.width-1280) + abs(it.width.toDouble()/it.height-4.0/3)*3000 }
        holder.setFixedSize(size.width, size.height)
        ratio = size.width.toFloat()/size.height
        screen.aspect = if (rotation % 180 == 0) ratio else 1/ratio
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
        camera?.close()
    }

    private fun fail(message: String) {
        if (!closed) screen.cameraError(message)
        close()
    }

    override fun onDisconnected(d: CameraDevice) { d.close(); fail("Camera disconnected") }
    override fun onError(d: CameraDevice, error: Int) { d.close(); fail("Camera error $error") }

    override fun onOpened(d: CameraDevice) {
        if (closed) return d.close()
        camera = d
        guarded {
            d.createCaptureSession(listOf(holder.surface), object : CameraCaptureSession.StateCallback() {
                override fun onConfigureFailed(s: CameraCaptureSession) = fail("Preview unavailable")
                override fun onConfigured(s: CameraCaptureSession) = guarded {
                    val request = d.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
                        addTarget(holder.surface)
                        set(CaptureRequest.STATISTICS_FACE_DETECT_MODE, mode)
                    }
                    s.setRepeatingRequest(request.build(), frames, null)
                    if (mode == 0) screen.cameraError("No camera face detection")
                }
            }, null)
        }
    }

    private val frames = object : CameraCaptureSession.CaptureCallback() {
        override fun onCaptureCompleted(session: CameraCaptureSession, request: CaptureRequest, result: TotalCaptureResult) {
            if (closed || mode == 0) return
            val faces = result[CaptureResult.STATISTICS_FACES].orEmpty()
            val face = faces.singleOrNull()?.takeIf { it.score >= 50 }?.bounds
                ?: return screen.lost(if (faces.size > 1) "Multiple faces" else "Looking for one face")
            val crop = result[CaptureResult.SCALER_CROP_REGION] ?: sensor
            val w = minOf(crop.width().toFloat(), crop.height()*ratio)
            val h = minOf(crop.height().toFloat(), crop.width()/ratio)
            val x = .5f + (face.exactCenterX()-crop.exactCenterX())/w
            val y = .5f + (face.exactCenterY()-crop.exactCenterY())/h
            val (px, py) = previewPoint(x,y,rotation,lens.front)
            screen.found(px,py)
        }
    }
}
