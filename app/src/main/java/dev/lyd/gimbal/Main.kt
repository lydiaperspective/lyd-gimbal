package dev.lyd.gimbal

import android.Manifest.permission.*
import kotlin.math.roundToInt
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import android.os.*
import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.draw.clipToBounds
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView

private val mint = Color(0xff82efd2)
private val ink = Color(0xff101619)
private val shade = Color.Black.copy(alpha = .78f)

class Main : ComponentActivity() {
    private val ui = Handler(Looper.getMainLooper())
    private val mount: Mount by lazy {
        Mount(this, { stop() }) { yaw, pitch ->
            !following && link.ready && link.move(yaw, pitch, split)
        }
    }
    private val remote = RemoteControls(::handleRemote)
    var zoomLabel by mutableStateOf("")
    private val link = Link(this, remote) { mount.reset() }
    private var split by mutableStateOf(false)
    private var camera: CameraPreview? = null
    private var lenses by mutableStateOf(emptyList<Lens>())
    private var selected by mutableStateOf<Lens?>(null)
    private var preview: SurfaceView? = null
    private var resumed = false
    private var lastStep = 0L
    private var tracking by mutableStateOf("Waiting for camera")
    private var point by mutableStateOf<Offset?>(null)
    private var following by mutableStateOf(false)
    private val followReady get() = canFollow(link.ready, mount.armed, point != null, mount.checking)
    private val prefs by lazy { getSharedPreferences("follow", MODE_PRIVATE) }
    private var speed by mutableStateOf(FollowSpeed.BRISK)
    private var flipX by mutableStateOf(false)
    private var flipY by mutableStateOf(false)
    var aspect by mutableFloatStateOf(.75f)
    private val stale = Runnable { candidates = emptyList(); lost("Waiting for camera") }

    var captureReady by mutableStateOf(false)
    var video by mutableStateOf(false)
        private set
    var displayDegrees by mutableIntStateOf(0)
        private set
    private val displays by lazy { getSystemService(android.hardware.display.DisplayManager::class.java) }
    private val rotationListener = object : android.hardware.display.DisplayManager.DisplayListener {
        override fun onDisplayAdded(id: Int) {}
        override fun onDisplayRemoved(id: Int) {}
        override fun onDisplayChanged(id: Int) { updateRotation() }
    }

    private fun updateRotation() {
        val degrees = (display?.rotation ?: 0) * 90
        if (degrees == displayDegrees) return
        candidates = emptyList()
        displayDegrees = degrees
        cancelPalm()
        mount.reset()
        mount.displayDegrees = degrees
        lost("Waiting for camera")
        camera?.updateAspect()
    }

    fun recording(active: Boolean) {
        if (active == video) return
        if (active) cancelPalm()
        if (active) recordStart = SystemClock.elapsedRealtime()
        video = active
        requestedOrientation = if (active) android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LOCKED
            else android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR
    }
    var canCrop by mutableStateOf(false)
    private var closeUp by mutableStateOf(false)
    private var palmEnabled by mutableStateOf(false)
    private var palm: Palm? = null
    private var timer by mutableStateOf("")
    private var sound by mutableStateOf(false)
    private val mic = registerForActivityResult(RequestPermission()) {
        sound = it
        if (!it) notice("Recording without sound")
    }

    fun notice(message: String) {
        android.widget.Toast.makeText(this, message, android.widget.Toast.LENGTH_SHORT).show()
    }

    fun cancelPalm() {
        palm?.close()
        palm = null
        timer = ""
        ui.removeCallbacks(countdown)
    }

    private fun setPalmMode(enabled: Boolean) {
        palmEnabled = enabled
        prefs.edit().putBoolean("palmEnabled", enabled).apply()
        if (!enabled) cancelPalm()
    }

    private val countdown = object : Runnable {
        override fun run() {
            val remaining = timer.toIntOrNull() ?: return
            if (remaining > 1) {
                timer = (remaining-1).toString()
                ui.postDelayed(this,1000)
            } else {
                timer = ""
                if (palmEnabled && resumed && captureReady && !video && palm != null) camera?.shoot()
            }
        }
    }

    private fun watchPalm() {
        val view = preview ?: return
        val current = camera ?: return
        val trigger = PalmTrigger()
        palm = Palm(view, current.rotationDegrees) { open ->
            if (open == null) {
                setPalmMode(false)
                notice("Palm detection unavailable")
            } else if (resumed && palmEnabled && current === camera && captureReady && !video &&
                trigger.sample(open, timer.isNotEmpty())) {
                timer = "3"
                ui.postDelayed(countdown,1000)
            }
        }.also { it.start() }
    }

    private var captureMode by mutableStateOf(CaptureMode.PHOTO)
    private var recordStart = 0L

    private fun capture() {
        when {
            timer.isNotEmpty() -> {
                timer = ""
                ui.removeCallbacks(countdown)
            }
            video -> camera?.stopRecording()
            !captureReady -> return
            captureMode == CaptureMode.VIDEO -> camera?.record(sound)
            else -> camera?.shoot()
        }
    }

    private fun toggleMic() {
        if (sound) sound = false
        else if (checkSelfPermission(RECORD_AUDIO) == 0) sound = true
        else mic.launch(RECORD_AUDIO)
    }

    private fun toggleFollow() {
        when {
            following || targeting -> stop()
            !link.ready -> notice("Connect your Osmo first")
            !mount.armed -> notice("Confirm the phone is mounted first")
            !followReady -> notice("Wait for one face in the preview")
            else -> {
                mount.release()
                following = true
            }
        }
    }

    @Composable
    private fun Shutter() {
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                var expanded by remember { mutableStateOf(false) }
                IconButton(enabled = !video && timer.isEmpty(), onClick = {
                    if (lenses.isEmpty()) cameraAccess.launch(CAMERA)
                    else if (lenses.size == 2) switchLens(lenses.first { it != selected })
                    else expanded = true
                }, modifier = Modifier.background(shade, CircleShape)) {
                    Icon(Icons.Default.Refresh, "Switch camera", tint = Color.White)
                }
                DropdownMenu(expanded, { expanded = false }) {
                    lenses.forEach { lens ->
                        DropdownMenuItem(text = { Text(lens.label) }, onClick = {
                            expanded = false
                            switchLens(lens)
                        })
                    }
                }
            }
            CaptureButton(captureMode, video, captureReady, timer.isNotEmpty(), ::capture)
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                val active = following || targeting
                Button(onClick = ::toggleFollow, contentPadding = PaddingValues(horizontal = 12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (active) mint else shade,
                        contentColor = if (active) ink else Color.White
                    )) { Text(if (active) "Stop" else "Follow") }
            }
        }
        if (!video && timer.isEmpty()) {
            ModeSelector(captureMode) { captureMode = it }
        }
    }

    private fun switchLens(lens: Lens) {
        if (lens == selected || video) return
        endPreview()
        mount.reset()
        selected = lens
        startPreview()
    }

    private fun handleRemote(action: ButtonAction) {
        if (!resumed || !link.ready || !captureReady || timer.isNotEmpty()) return
        when (action) {
            ButtonAction.IN -> camera?.zoomBy(1.1f)
            ButtonAction.OUT -> camera?.zoomBy(1f/1.1f)
            ButtonAction.SHUTTER -> capture()
        }
    }

    override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean {
        if (event.device?.isExternal == true && event.keyCode in setOf(
                android.view.KeyEvent.KEYCODE_VOLUME_UP, android.view.KeyEvent.KEYCODE_VOLUME_DOWN,
                android.view.KeyEvent.KEYCODE_CAMERA, android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
                android.view.KeyEvent.KEYCODE_ZOOM_IN, android.view.KeyEvent.KEYCODE_ZOOM_OUT,
                android.view.KeyEvent.KEYCODE_MEDIA_RECORD, android.view.KeyEvent.KEYCODE_ENTER)) {
            if (event.action == android.view.KeyEvent.ACTION_DOWN && remote.key(event.keyCode)) return true
        }
        return super.dispatchKeyEvent(event)
    }

    @Composable
    private fun RemoteSetup() {
        var open by remember { mutableStateOf(false) }
        TextButton(onClick = { stop(); remote.enabled = false; open = true }, enabled = !video && timer.isEmpty()) {
            Text(if (remote.enabled) "Remote on" else "Remote")
        }
        if (open) AlertDialog(
            onDismissRequest = { remote.cancel(); open = false },
            title = { Text("Osmo buttons") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(remote.prompt)
                    ButtonAction.entries.forEach { action ->
                        TextButton(enabled = remote.learning == null, onClick = { remote.learn(action) }) {
                            Text(action.title + if (remote.mapped(action)) " ✓" else " · Learn")
                        }
                    }
                    Text("The shutter uses the current Photo or Video mode.")
                    Text("Mappings last until disconnect. Check each button before use.", fontSize = 13.sp)
                }
            },
            dismissButton = {
                TextButton(onClick = { remote.cancel(); open = false }) { Text("Off") }
            },
            confirmButton = {
                TextButton(enabled = remote.learning == null && ButtonAction.entries.any(remote::mapped),
                    onClick = { remote.enabled = true; open = false }) { Text("Enable") }
            })
    }

    private val cameraAccess = registerForActivityResult(RequestPermission()) {
        if (it) startPreview() else cameraError("Enable Camera in Settings for Follow")
    }
    private val bluetoothAccess = registerForActivityResult(RequestMultiplePermissions()) {
        if (canConnect()) link.search() else link.close("Allow Nearby devices to connect")
    }

    private fun canConnect() = checkSelfPermission(BLUETOOTH_CONNECT) == 0 &&
        checkSelfPermission(BLUETOOTH_SCAN) == 0

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        speed = FollowSpeed.entries.getOrNull(prefs.getInt("followSpeed", FollowSpeed.BRISK.ordinal))
            ?: FollowSpeed.BRISK
        palmEnabled = prefs.getBoolean("palmEnabled", false)
        enableEdgeToEdge()
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = mint, onPrimary = ink, background = ink)) {
                Surface(Modifier.fillMaxSize()) { Controls() }
            }
        }
        if (checkSelfPermission(CAMERA) != 0) cameraAccess.launch(CAMERA)
    }

    @Composable
    private fun Settings(dismiss: () -> Unit) {
        AlertDialog(onDismissRequest = dismiss, title = { Text("Settings") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text("Camera", color = mint)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(enabled = !video, onClick = ::toggleMic) {
                            Text(if (sound) "Mic on" else "Mic off")
                        }
                        if (canCrop && selected?.front == true) {
                            TextButton(enabled = !video && captureReady, onClick = {
                                closeUp = !closeUp
                                endPreview()
                                startPreview()
                            }) { Text(if (closeUp) "Use wide" else "Use close") }
                        }
                    }
                    HorizontalDivider()
                    Text("Gimbal", Modifier.padding(top = 12.dp), color = mint)
                    Text(link.status)
                    if (link.ready) {
                        Text(mount.label)
                        Text(mount.result)
                        Text(link.feedback)
                        RemoteSetup()
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(split, { split = it; mount.reset() },
                                enabled = !mount.checking && !following)
                            Text("Split writes")
                        }
                        if (mount.armed && !following && !targeting) {
                            Text("Position hold", color = mint)
                            if (!mount.holding) {
                                Text("On a stand, run each test once. Each moves the phone by up to 2°.", fontSize = 13.sp)
                                Row {
                                    TextButton(onClick = { calibrate(20,0) }, enabled = !mount.checking && mount.canArm) { Text("Test pan") }
                                    TextButton(onClick = { calibrate(0,20) }, enabled = !mount.checking && mount.canArm) { Text("Test tilt") }
                                }
                            }
                            TextButton(onClick = { mount.toggleHold() }, enabled = !mount.checking) {
                                Text(if (mount.holding) "Release hold" else "Hold position")
                            }
                        }
                        if (mount.armed) TextButton(onClick = { mount.reset() }) { Text("Disarm") }
                    }
                    HorizontalDivider()
                    SpeedControl()
                    Text("Follow me · ${selected?.label ?: "Camera"}", Modifier.padding(top = 12.dp), color = mint)
                    AxisOptions(flipX, flipY, {
                        stop()
                        flipX = it
                        prefs.edit().putBoolean("x-${selected?.id}", it).apply()
                    }, {
                        stop()
                        flipY = it
                        prefs.edit().putBoolean("y-${selected?.id}", it).apply()
                    })
                }
            }, confirmButton = { TextButton(onClick = dismiss) { Text("Done") } })
    }

    @Composable
    private fun Toolbar(openSettings: () -> Unit) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically) {
            IconButton(openSettings, Modifier.background(shade, CircleShape)) {
                Icon(Icons.Default.Settings, "Settings", tint = Color.White)
            }
            TextButton(onClick = {
                when {
                    link.active -> link.close()
                    canConnect() -> link.search()
                    else -> bluetoothAccess.launch(arrayOf(BLUETOOTH_SCAN, BLUETOOTH_CONNECT))
                }
            }, colors = ButtonDefaults.textButtonColors(containerColor = shade,
                contentColor = if (link.ready) mint else Color.White)) {
                Text(when {
                    link.ready -> "Disconnect"
                    link.active -> "Cancel"
                    else -> "Connect"
                })
            }
            if (captureMode == CaptureMode.PHOTO) {
                TextButton(onClick = { setPalmMode(!palmEnabled) },
                    colors = ButtonDefaults.textButtonColors(
                        containerColor = if (palmEnabled) mint else shade,
                        contentColor = if (palmEnabled) ink else Color.White
                    )) { Text(if (palmEnabled) "Palm 3s" else "Palm off") }
            } else {
                TextButton(onClick = ::toggleMic, enabled = !video,
                    colors = ButtonDefaults.textButtonColors(containerColor = shade, contentColor = Color.White)) {
                    Text(if (sound) "Mic on" else "Mic off")
                }
            }
        }
        if (!link.ready && link.status != "Disconnected") Status(link.status)
    }

    @Composable
    private fun Status(message: String) {
        Text(message, Modifier.background(shade, CircleShape).padding(horizontal=14.dp,vertical=6.dp),
            color = Color.White, fontSize = 13.sp)
    }

    @Composable
    private fun SpeedControl() {
        Row(Modifier.fillMaxWidth().background(shade, RoundedCornerShape(20.dp))
            .padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Follow speed  ${speed.ordinal + 1}/5", fontSize = 13.sp)
            Slider(
                value = speed.ordinal.toFloat() + 1f,
                onValueChange = {
                    val next = FollowSpeed.entries[it.roundToInt() - 1]
                    if (next != speed) {
                        speed = next
                        prefs.edit().putInt("followSpeed", next.ordinal).apply()
                    }
                },
                valueRange = 1f..5f,
                steps = 3,
                modifier = Modifier.weight(1f).padding(start = 10.dp)
                    .semantics { contentDescription = "Follow speed" }
            )
        }
    }

    @Composable
    private fun Movement() {
        if (video) RecordingClock(recordStart,sound)
        if (timer.isNotEmpty()) Status("$timer · Tap shutter to cancel")
        if (link.ready && !mount.armed) {
            TextButton(onClick = { releaseTarget("Tap to track"); mount.arm() },
                enabled = mount.canArm, colors = ButtonDefaults.textButtonColors(
                    containerColor = shade, disabledContainerColor = shade, disabledContentColor = Color.White)) {
                Text(if (mount.canArm) "Confirm phone mounted" else mount.balance)
            }
        }
        if (mount.holding) TextButton(onClick = { mount.release() }) { Text("Release hold") }
        if (following) SpeedControl()
        val message = when {
            following || targeting || !captureReady -> tracking
            candidates.size > 1 -> "Tap a face"
            else -> ""
        }
        Status(listOf(message, zoomLabel).filter { it.isNotBlank() }.joinToString("  ·  "))
    }

    @Composable
    private fun Controls() {
        var settings by remember { mutableStateOf(false) }
        val watching = palmEnabled && captureMode == CaptureMode.PHOTO && captureReady && !video && !settings && !link.searching
        DisposableEffect(watching, displayDegrees, camera) {
            if (watching) watchPalm()
            onDispose { cancelPalm() }
        }
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            // Measure preview and marker together, then crop the overflow equally on both sides.
            BoxWithConstraints(Modifier.fillMaxSize().clipToBounds(), contentAlignment = Alignment.Center) {
                val width = maxOf(maxWidth, maxHeight * aspect)
                Box(Modifier.requiredSize(width, width / aspect)) {
                    AndroidView(factory = { ctx ->
                        SurfaceView(ctx).also { view ->
                            view.holder.addCallback(object : SurfaceHolder.Callback {
                                override fun surfaceCreated(h: SurfaceHolder) {
                                    preview = view
                                    startPreview()
                                }
                                override fun surfaceChanged(h: SurfaceHolder, f: Int, w: Int, height: Int) {}
                                override fun surfaceDestroyed(h: SurfaceHolder) {
                                    preview = null
                                    endPreview()
                                }
                            })
                        }
                    }, modifier = Modifier.fillMaxSize())
                    Canvas(Modifier.matchParentSize()
                        .pointerInput(displayDegrees, selected?.id) {
                            detectTransformGestures { _, _, scale, _ ->
                                if (captureReady && scale.isFinite() && scale > 0f && scale != 1f)
                                    camera?.zoomBy(scale)
                            }
                        }
                        .pointerInput(displayDegrees, selected?.id) {
                            detectTapGestures(
                                onDoubleTap = { stop() },
                                onTap = { select(it.x / size.width, it.y / size.height) }
                            )
                        }) {
                        if (!targeting && candidates.size > 1) candidates.forEach {
                            drawCircle(Color.White.copy(alpha = .8f), 20.dp.toPx(),
                                Offset(it.x*size.width,it.y*size.height), style = Stroke(1.dp.toPx()))
                        }
                        drawCircle(Color.White.copy(alpha = .55f), 4.dp.toPx(), style = Stroke(1.dp.toPx()))
                        point?.let {
                            drawCircle(if (targeting) Color(0xffffce69) else mint, 24.dp.toPx(), Offset(it.x*size.width,it.y*size.height),
                                style = Stroke(2.dp.toPx()))
                        }
                    }
                }
            }
            val rootView = androidx.compose.ui.platform.LocalView.current
            val keepAwake = watching || mount.holding || targeting || following || video || timer.isNotEmpty()
            DisposableEffect(rootView, keepAwake) {
                rootView.keepScreenOn = keepAwake
                onDispose { rootView.keepScreenOn = false }
            }
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(
                0f to shade, .22f to Color.Transparent, .61f to Color.Transparent, 1f to shade
            )))
            BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding().padding(10.dp)) {
                if (maxWidth > maxHeight) {
                    val panel = minOf(316.dp, maxWidth * .46f)
                    Column(Modifier.align(Alignment.TopStart).width(panel),
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        Toolbar { settings = true }
                    }
                    Column(Modifier.align(Alignment.CenterEnd).width(panel)

                        .verticalScroll(rememberScrollState()).padding(8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        Movement()
                        Shutter()
                    }
                } else {
                    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                        Toolbar { settings = true }
                        Spacer(Modifier.weight(1f))
                        Movement()
                        Shutter()
                    }
                }
            }
        }
        if (settings) Settings { settings = false }
        if (link.searching) AlertDialog(onDismissRequest = { link.close() },
            title = { Text("Select your Osmo") },
            text = {
                LazyColumn {
                    if (link.devices.isEmpty()) item { Text("Searching nearby…") }
                    items(link.devices.toList()) { (device, name) ->
                        TextButton(onClick = { link.connect(device) }) { Text(name) }
                    }
                }
            }, confirmButton = { TextButton(onClick = { link.close() }) { Text("Cancel") } })
    }

    @Composable
    private fun AxisOptions(pan: Boolean, tilt: Boolean, onPan: (Boolean) -> Unit, onTilt: (Boolean) -> Unit) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(pan, onPan)
            Text("Reverse left / right")
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(tilt, onTilt)
            Text("Reverse up / down")
        }
    }

    private var candidates by mutableStateOf(emptyList<Subject>())
    private var selectedFace: Subject? = null
    private var stream: PatchStream? = null
    private var targeting by mutableStateOf(false)
    private val timeout = Runnable { if (targeting) releaseTarget("Target lost") }

    private fun select(x: Float, y: Float) {
        if (!captureReady || mount.checking) return
        val view = preview ?: return
        val current = camera ?: return
        val front = selected?.front ?: return
        val face = candidates.filter { it.contains(x,y) }.minByOrNull { it.distance(x,y) }
        stop()
        ui.removeCallbacks(stale)
        targeting = true
        following = link.ready && mount.armed
        selectedFace = face
        val angle = current.rotationDegrees
        val raw = sensorPoint(face?.x ?: x, face?.y ?: y,angle,front)
        point = Offset(x,y)
        tracking = "Selecting target…"
        ui.postDelayed(timeout,650)
        if (face != null) {
            aim(face.x,face.y)
        } else {
            current.focus(raw)
            stream = PatchStream(view,raw.first,raw.second,current.bufferRatio) { match ->
                if (match == null) releaseTarget("Target lost · Tap a distinct detail")
                else if (targeting) {
                    val (px,py) = previewPoint(match.first,match.second,angle,front)
                    aim(px,py)
                }
            }.also { it.start() }
        }
    }

    fun faces(visible: List<Subject>) {
        if (candidates != visible) candidates = visible
        if (targeting) {
            val prior = selectedFace ?: return
            val match = prior.match(visible) ?: return releaseTarget("Face lost · Tap again")
            selectedFace = match
            aim(match.x,match.y)
            return
        }
        val face = visible.singleOrNull()
        if (face != null) found(face.x,face.y)
        else lost(if (visible.size > 1) "Tap a face" else "Tap a subject")
    }

    private fun aim(x: Float, y: Float) {
        if (x !in 0f..1f || y !in 0f..1f) return releaseTarget("Target left frame")
        ui.removeCallbacks(timeout)
        ui.postDelayed(timeout,450)
        point = Offset(x,y)
        tracking = when {
            !following -> "Focus only · Double tap to release"
            selectedFace != null -> "Tracking selected face"
            else -> "Tracking detail"
        }
        camera?.let { it.focus(sensorPoint(x,y,it.rotationDegrees,selected?.front == true)) }
        if (following) followPoint(x,y)
    }

    private fun releaseTarget(message: String) {
        if (!targeting) return
        targeting = false
        following = false
        stream?.close()
        stream = null
        selectedFace = null
        ui.removeCallbacks(timeout)
        camera?.focus(null)
        point = null
        tracking = message
    }

    fun zoomChanged() {
        // A scale change invalidates a fixed-size template. Face IDs can survive zoom.
        if (stream != null) releaseTarget("Zoom changed · Tap again")
    }

    private fun stop() {
        releaseTarget("Target released")
        mount.release()
        following = false
    }

    private fun followPoint(x: Float, y: Float) {
        move(correction(x-.5f, speed), correction(.5f-y, speed))
    }

    private fun calibrate(yaw: Int, pitch: Int) {
        if (!mount.armed || mount.holding || mount.checking || following || targeting || !mount.canArm) return
        if (link.move(yaw, pitch, split)) mount.check(yaw, pitch)
    }

    private fun move(x: Int, y: Int) {
        if (!following || !mount.armed || mount.checking || (x == 0 && y == 0)) return
        val now = SystemClock.elapsedRealtime()
        if (now-lastStep < speed.intervalMs) return
        val (yaw, pitch) = directions(x, y, selected?.front ?: true, flipX, flipY)
        if (link.move(yaw, pitch, split, speed.travel)) lastStep = now
    }

    fun found(x: Float, y: Float) {
        if (x !in 0f..1f || y !in 0f..1f) return lost("Face out of view")
        point = Offset(x,y)
        ui.removeCallbacks(stale)
        ui.postDelayed(stale,400)
        tracking = if (following) "Following · On device" else "Face detected · On device"
        if (following) followPoint(x,y)
    }

    fun lost(reason: String) {
        ui.removeCallbacks(stale)
        point = null
        tracking = if (following) "Paused · $reason" else reason
    }

    fun cameraError(message: String) { stop(); lost(message) }

    private fun startPreview() {
        val view = preview ?: return
        if (!resumed || camera != null || checkSelfPermission(CAMERA) != 0) return
        lenses = runCatching {
            availableLenses(getSystemService(android.hardware.camera2.CameraManager::class.java))
        }.getOrDefault(emptyList())
        val lens = lenses.firstOrNull { it.id == selected?.id } ?: lenses.firstOrNull()
            ?: return cameraError("No camera available")
        selected = lens
        lost("Opening camera…")
        flipX = prefs.getBoolean("x-${lens.id}", lens.front)
        flipY = prefs.getBoolean("y-${lens.id}", false)
        camera = CameraPreview(this, view, lens, closeUp).also { it.start() }
    }

    private fun endPreview() {
        cancelPalm()
        candidates = emptyList()
        camera?.close()
        camera = null
        cameraError(if (checkSelfPermission(CAMERA) == 0) "Camera paused" else "Enable Camera in Settings for Follow")
    }

    override fun onResume() {
        super.onResume()
        resumed = true
        displays.registerDisplayListener(rotationListener, ui)
        updateRotation()
        mount.start()
        startPreview()
    }
    override fun onPause() {
        displays.unregisterDisplayListener(rotationListener)
        resumed = false
        endPreview()
        link.close()
        mount.close()
        super.onPause()
    }
}
