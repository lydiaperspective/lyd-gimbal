package dev.lyd.gimbal;

import android.graphics.Rect;
import android.hardware.camera2.*;
import android.hardware.camera2.params.Face;
import android.util.Size;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import java.util.Collections;

final class Selfie extends CameraDevice.StateCallback {
    private final Main screen;
    private final SurfaceHolder holder;
    private CameraDevice camera;
    private boolean closed;
    private int rotation, mode;
    private Rect sensor;
    private Size size;

    Selfie(Main screen, SurfaceView view) {
        this.screen = screen;
        holder = view.getHolder();
    }

    void start() {
        CameraManager manager = screen.getSystemService(CameraManager.class);
        try {
            for (String id : manager.getCameraIdList()) {
                CameraCharacteristics info = manager.getCameraCharacteristics(id);
                if (info.get(CameraCharacteristics.LENS_FACING) != CameraCharacteristics.LENS_FACING_FRONT) continue;
                rotation = info.get(CameraCharacteristics.SENSOR_ORIENTATION);
                sensor = info.get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE);
                for (int m : info.get(CameraCharacteristics.STATISTICS_INFO_AVAILABLE_FACE_DETECT_MODES))
                    mode = Math.max(mode, m);
                Size[] sizes = info.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
                    .getOutputSizes(SurfaceHolder.class);
                for (Size s : sizes)
                    if (size == null || cost(s) < cost(size)) size = s;
                holder.setFixedSize(size.getWidth(), size.getHeight());
                screen.aspect(rotation % 180 == 0 ? 1f*size.getWidth()/size.getHeight()
                    : 1f*size.getHeight()/size.getWidth());
                manager.openCamera(id, this, null);
                return;
            }
            fail("Front camera unavailable");
        } catch (CameraAccessException | RuntimeException e) { fail("Cannot open front camera"); }
    }

    private double cost(Size s) {
        return Math.abs(s.getWidth()-1280) + Math.abs(1.0*s.getWidth()/s.getHeight()-4.0/3)*3000;
    }

    void close() {
        closed = true;
        if (camera != null) camera.close();
    }

    private void fail(String message) {
        if (!closed) screen.cameraError(message);
        close();
    }

    public void onDisconnected(CameraDevice d) { d.close(); fail("Camera disconnected"); }
    public void onError(CameraDevice d, int error) { d.close(); fail("Camera error " + error); }

    public void onOpened(CameraDevice d) {
        if (closed) { d.close(); return; }
        camera = d;
        try {
            d.createCaptureSession(Collections.singletonList(holder.getSurface()),
                new CameraCaptureSession.StateCallback() {
                    public void onConfigureFailed(CameraCaptureSession s) { fail("Preview unavailable"); }
                    public void onConfigured(CameraCaptureSession s) {
                        if (closed) return;
                        try {
                            CaptureRequest.Builder request = d.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW);
                            request.addTarget(holder.getSurface());
                            request.set(CaptureRequest.STATISTICS_FACE_DETECT_MODE, mode);
                            s.setRepeatingRequest(request.build(), frames, null);
                            if (mode == 0) screen.cameraError("Camera has no face detection");
                        } catch (CameraAccessException | RuntimeException e) { fail("Preview failed"); }
                    }
                }, null);
        } catch (CameraAccessException | RuntimeException e) { fail("Camera busy"); }
    }

    private final CameraCaptureSession.CaptureCallback frames = new CameraCaptureSession.CaptureCallback() {
        public void onCaptureCompleted(CameraCaptureSession session, CaptureRequest request, TotalCaptureResult result) {
            if (closed || mode == 0) return;
            Face[] faces = result.get(CaptureResult.STATISTICS_FACES);
            if (faces == null || faces.length != 1 || faces[0].getScore() < 50) {
                screen.lost(faces != null && faces.length > 1 ? "Multiple faces" : "Looking for one face");
                return;
            }
            Rect crop = result.get(CaptureResult.SCALER_CROP_REGION);
            if (crop == null) crop = sensor;
            Rect face = faces[0].getBounds();
            float ratio = (float)size.getWidth()/size.getHeight();
            float w = Math.min(crop.width(), crop.height()*ratio);
            float h = Math.min(crop.height(), crop.width()/ratio);
            float[] point = Motion.preview(.5f+(face.exactCenterX()-crop.exactCenterX())/w,
                .5f+(face.exactCenterY()-crop.exactCenterY())/h, rotation);
            screen.found(point[0],point[1]);
        }
    };
}
