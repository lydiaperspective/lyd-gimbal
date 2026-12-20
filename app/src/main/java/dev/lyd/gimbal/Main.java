package dev.lyd.gimbal;

import android.app.Activity;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.os.*;
import android.view.*;
import android.widget.*;
import static android.Manifest.permission.*;

public class Main extends Activity implements SurfaceHolder.Callback {
    private static final int MINT = 0xff82efd2, DARK = 0xff101619;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final Link link = new Link(this, ui);
    private Button connect, follow;
    private TextView connection, tracking;
    private CheckBox pan, tilt;
    private SurfaceView preview;
    private FrameLayout frame;
    private View marker;
    private Selfie camera;
    private boolean resumed, surface, following, seen;
    private float aspect = .75f;
    private long lastStep;
    private final Runnable stale = () -> lost("Waiting for camera");

    private int dp(int n) { return Math.round(n*getResources().getDisplayMetrics().density); }

    private LinearLayout row(LinearLayout parent) {
        LinearLayout r = new LinearLayout(this);
        r.setGravity(Gravity.CENTER);
        parent.addView(r,-1,-2);
        return r;
    }

    private TextView label(LinearLayout parent, String title, int size) {
        TextView t = new TextView(this);
        t.setText(title);
        t.setTextSize(size);
        t.setTextColor(Color.WHITE);
        t.setGravity(Gravity.CENTER);
        parent.addView(t,-1,dp(36));
        return t;
    }

    private Button button(LinearLayout parent, String title, Runnable action) {
        Button b = new Button(this);
        b.setAllCaps(false);
        b.setText(title);
        b.setTextSize(16);
        b.setPadding(0,0,0,0);
        b.setOnClickListener(v -> action.run());
        parent.addView(b,new LinearLayout.LayoutParams(0,dp(56),1));
        return b;
    }

    private CheckBox flip(LinearLayout parent, String title) {
        CheckBox box = new CheckBox(this);
        box.setText(title);
        box.setOnCheckedChangeListener((b,c) -> stop());
        parent.addView(box,new LinearLayout.LayoutParams(0,dp(44),1));
        return box;
    }

    public void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(DARK);
        root.setOnApplyWindowInsetsListener((v,insets) -> {
            Insets i = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            v.setPadding(dp(14)+i.left,i.top,dp(14)+i.right,i.bottom+dp(8));
            return insets;
        });
        label(root,"LYD   /   GIMBAL",17).setLetterSpacing(.15f);
        connection = label(root,"Disconnected",14);
        frame = new FrameLayout(this);
        root.addView(frame,new LinearLayout.LayoutParams(-1,0,1));
        preview = new SurfaceView(this);
        frame.addView(preview,new FrameLayout.LayoutParams(1,1,Gravity.CENTER));
        frame.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob) -> aspect(aspect));
        preview.getHolder().addCallback(this);
        marker = new View(this);
        GradientDrawable circle = new GradientDrawable();
        circle.setShape(GradientDrawable.OVAL);
        circle.setStroke(dp(2),MINT);
        marker.setBackground(circle);
        marker.setVisibility(View.INVISIBLE);
        frame.addView(marker,dp(48),dp(48));
        tracking = label(root,"Front camera · On device",15);
        tracking.setTextColor(MINT);
        LinearLayout arrows = row(root);
        button(arrows,"←",() -> manual(-20,0));
        button(arrows,"↑",() -> manual(0,20));
        button(arrows,"↓",() -> manual(0,-20));
        button(arrows,"→",() -> manual(20,0));
        LinearLayout options = row(root);
        pan = flip(options,"Reverse pan");
        tilt = flip(options,"Reverse tilt");
        LinearLayout actions = row(root);
        connect = button(actions,"Connect",this::toggleLink);
        follow = button(actions,"Follow me",() -> {
            if (following) stop();
            else if (seen && link.ready()) {
                following = true;
                frame.setKeepScreenOn(true);
                follow.setText("Stop");
                follow.setBackgroundColor(0xffffac93);
            }
        });
        stop();
        setContentView(root);
        if (checkSelfPermission(CAMERA) != 0) requestPermissions(new String[]{CAMERA},1);
    }

    void aspect(float ratio) {
        aspect = ratio;
        int w = Math.min(frame.getWidth(),Math.round(frame.getHeight()*ratio));
        if (w > 0 && preview.getLayoutParams().width != w)
            preview.setLayoutParams(new FrameLayout.LayoutParams(w,Math.round(w/ratio),Gravity.CENTER));
    }

    private void toggleLink() {
        if (link.active()) link.close("Disconnected");
        else if (checkSelfPermission(BLUETOOTH_SCAN) != 0 || checkSelfPermission(BLUETOOTH_CONNECT) != 0)
            requestPermissions(new String[]{BLUETOOTH_SCAN,BLUETOOTH_CONNECT},2);
        else link.search();
    }

    public void onRequestPermissionsResult(int code, String[] names, int[] results) {
        super.onRequestPermissionsResult(code,names,results);
        if (code == 2 && results.length == 2 && results[0] == 0 && results[1] == 0)
            toggleLink();
        else if (code == 2) status("Allow Nearby devices to connect");
        else if (checkSelfPermission(CAMERA) != 0) cameraError("Enable Camera in Settings for Follow");
        else startPreview();
    }

    void status(String message) {
        connection.setText(message);
        connect.setText(link.active() ? "Disconnect" : "Connect");
        if (!link.ready()) stop();
        follow.setEnabled(following || (seen && link.ready()));
    }

    private void stop() {
        following = false;
        frame.setKeepScreenOn(false);
        follow.setText("Follow me");
        follow.setTextColor(DARK);
        follow.setBackgroundColor(MINT);
        follow.setEnabled(seen && link.ready());
    }

    private void manual(int x, int y) {
        stop();
        if (link.ready()) move(x,y);
        else connection.setText("Connect your Osmo first");
    }

    private void move(int x, int y) {
        long now = SystemClock.elapsedRealtime();
        if (now-lastStep < 165) return;
        lastStep = now;
        link.move(pan.isChecked() ? -x : x, tilt.isChecked() ? -y : y);
    }

    void found(float x,float y) {
        if (x<0 || x>1 || y<0 || y>1) { lost("Face out of view"); return; }
        seen = true;
        ui.removeCallbacks(stale);
        ui.postDelayed(stale,400);
        marker.setX(preview.getLeft()+preview.getWidth()*x-dp(24));
        marker.setY(preview.getTop()+preview.getHeight()*y-dp(24));
        marker.setVisibility(View.VISIBLE);
        follow.setEnabled(link.ready());
        tracking.setText(following ? "Following · On device" : "Face detected · On device");
        if (following) move(Motion.correction(x-.5f),Motion.correction(.5f-y));
    }

    void lost(String reason) {
        ui.removeCallbacks(stale);
        seen = false;
        marker.setVisibility(View.INVISIBLE);
        tracking.setText(following ? "Paused · "+reason : reason);
        follow.setEnabled(following);
    }

    void cameraError(String message) { lost(message); stop(); }

    private void startPreview() {
        if (surface && resumed && camera == null && checkSelfPermission(CAMERA) == 0) {
            camera = new Selfie(this,preview);
            camera.start();
        }
    }

    private void endPreview() {
        if (camera != null) camera.close();
        camera = null;
        cameraError(checkSelfPermission(CAMERA)==0 ? "Camera paused" : "Enable Camera in Settings for Follow");
    }

    public void surfaceCreated(SurfaceHolder h) { surface = true; startPreview(); }
    public void surfaceChanged(SurfaceHolder h,int f,int w,int height) {}
    public void surfaceDestroyed(SurfaceHolder h) { surface = false; endPreview(); }
    protected void onResume() { super.onResume(); resumed = true; startPreview(); }
    protected void onPause() {
        resumed = false;
        endPreview();
        link.close("Disconnected");
        super.onPause();
    }
}
