package dev.lyd.gimbal

import android.content.ContentValues
import android.content.Context
import android.media.MediaRecorder
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import android.util.Size

class Capture(context: Context, private val video: Boolean) {
    private val resolver = context.contentResolver
    private val uri = requireNotNull(resolver.insert(
        if (video) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
        ContentValues().apply {
            val ext = if (video) "mp4" else "jpg"
            put(MediaStore.MediaColumns.DISPLAY_NAME, "Lyd-${System.currentTimeMillis()}.$ext")
            put(MediaStore.MediaColumns.MIME_TYPE, if (video) "video/mp4" else "image/jpeg")
            put(MediaStore.MediaColumns.RELATIVE_PATH, "DCIM/Lyd Gimbal")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }))
    private var fd: ParcelFileDescriptor? = null
    private var recorder: MediaRecorder? = null
    private var active = false

    fun save(bytes: ByteArray): Boolean {
        val success = runCatching { requireNotNull(resolver.openOutputStream(uri)).use { it.write(bytes) } }
        return publish(success.isSuccess)
    }

    fun prepare(context: Context, size: Size, rotation: Int, audio: Boolean, error: () -> Unit): MediaRecorder {
        val output = requireNotNull(resolver.openFileDescriptor(uri, "rw"))
        fd = output
        val media = MediaRecorder(context)
        recorder = media
        media.apply {
            if (audio) setAudioSource(MediaRecorder.AudioSource.CAMCORDER)
            setVideoSource(MediaRecorder.VideoSource.SURFACE)
            setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            setOutputFile(output.fileDescriptor)
            setVideoEncodingBitRate(8_000_000)
            setVideoFrameRate(30)
            setVideoSize(size.width, size.height)
            setVideoEncoder(MediaRecorder.VideoEncoder.H264)
            if (audio) setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            setOrientationHint(rotation)
            setOnErrorListener { _, _, _ -> error() }
            prepare()
        }
        return media
    }

    fun start() {
        requireNotNull(recorder).start()
        active = true
    }

    fun finish(): Boolean {
        val saved = active && runCatching { recorder!!.stop() }.isSuccess
        runCatching { recorder?.release() }
        runCatching { fd?.close() }
        return publish(saved)
    }

    private fun publish(success: Boolean): Boolean {
        if (success && runCatching {
                resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING,0) },null,null)
            }.getOrDefault(0) == 1) return true
        runCatching { resolver.delete(uri,null,null) }
        return false
    }
}
