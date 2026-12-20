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
    private var reversePan by mutableStateOf(false)
    private var reverseTilt by mutableStateOf(false)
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

    @Composable
    private fun Shutter() {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceEvenly) {
            if (timer.isNotEmpty()) {
                Text(timer, color = mint, fontSize = 20.sp)
                TextButton(onClick = {
                    timer = ""
                    ui.removeCallbacks(countdown)
                }) { Text("Cancel") }
                TextButton(onClick = { setPalmMode(false) }) { Text("Turn off") }
            } else if (video) {
                Text(if (sound) "● REC · Mic on" else "● REC · Silent", color = Color(0xffffac93))
                Button(onClick = { camera?.stopRecording() }) { Text("Stop video") }
            } else {
                FilledTonalButton(colors = overlayButtons(), onClick = { camera?.shoot() }, enabled = captureReady,
                    contentPadding = PaddingValues(10.dp)) { Text("Photo") }
                FilterChip(selected = palmEnabled, onClick = { setPalmMode(!palmEnabled) },
                    label = { Text(if (palmEnabled) "Palm on · 3s" else "Palm off") })
                FilledTonalButton(colors = overlayButtons(), onClick = { camera?.record(sound) }, enabled = captureReady,
                    contentPadding = PaddingValues(10.dp)) { Text("Video") }

            }
        }
    }

    private fun handleRemote(action: ButtonAction) {
        if (!resumed || !link.ready || !captureReady || timer.isNotEmpty()) return
        when (action) {
            ButtonAction.IN -> camera?.zoomBy(1.1f)
            ButtonAction.OUT -> camera?.zoomBy(1f/1.1f)
            ButtonAction.SHUTTER -> when {
                video -> camera?.stopRecording()
                remote.record -> camera?.record(sound)
                else -> camera?.shoot()
            }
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
                Column {
                    Text(remote.prompt)
                    ButtonAction.entries.forEach { action ->
                        TextButton(enabled = remote.learning == null, onClick = { remote.learn(action) }) {
                            Text(action.title + if (remote.mapped(action)) " ✓" else " · Learn")
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(remote.record, { remote.record = it })
                        Text("Record video instead of photo")
                    }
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
    private fun overlayButtons() = ButtonDefaults.filledTonalButtonColors(
        containerColor = Color.White.copy(alpha = .18f), contentColor = Color.White,
        disabledContainerColor = Color.Black.copy(alpha = .24f),
        disabledContentColor = Color.White.copy(alpha = .52f)
    )

    @Composable
    private fun Settings(dismiss: () -> Unit) {
        AlertDialog(onDismissRequest = dismiss, title = { Text("Settings") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text("Camera", color = mint)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(enabled = !video, onClick = {
                    if (sound) sound = false
                    else if (checkSelfPermission(RECORD_AUDIO) == 0) sound = true
                    else mic.launch(RECORD_AUDIO)
                }) { Text(if (sound) "Mic on" else "Mic off") }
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
                    Text("Manual arrows", color = mint)
                    AxisOptions(reversePan, reverseTilt, { stop(); reversePan = it }, { stop(); reverseTilt = it })
                }
            }, confirmButton = { TextButton(onClick = dismiss) { Text("Done") } })
    }

    @Composable
    private fun Toolbar(openSettings: () -> Unit) {
        Row(Modifier.fillMaxWidth().background(Color.Black.copy(alpha = .38f), RoundedCornerShape(28.dp)),
            horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = {
                when {
                    link.active -> link.close()
                    canConnect() -> link.search()
                    else -> bluetoothAccess.launch(arrayOf(BLUETOOTH_SCAN, BLUETOOTH_CONNECT))
                }
            }) { Text(if (link.active) "Disconnect" else "Connect") }
            var expanded by remember { mutableStateOf(false) }
            Box {
                TextButton(enabled = !video, onClick = {
                    if (lenses.isEmpty()) cameraAccess.launch(CAMERA)
                    else expanded = true
                }) { Text((selected?.label ?: "Camera") + " ▾") }
                DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                    lenses.forEach { lens ->
                        DropdownMenuItem(text = { Text(lens.label + " camera") }, onClick = {
                            expanded = false
                            endPreview()
                            mount.reset()
                            selected = lens
                            startPreview()
                        })
                    }
                }
            }

            TextButton(onClick = { openSettings() }) { Text("Settings") }
        }
        if (!link.ready && link.status != "Disconnected") {
            Text(link.status, Modifier.background(shade, RoundedCornerShape(12.dp)).padding(6.dp))
        }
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
        Text("$tracking  $zoomLabel", Modifier.background(Color.Black.copy(alpha = .55f),
            RoundedCornerShape(20.dp)).padding(horizontal = 12.dp, vertical = 5.dp), color = mint, fontSize = 13.sp)
        if (link.ready && !mount.armed) {
            Text("Clamp and balance · ${mount.balance}", fontSize = 13.sp)
            FilledTonalButton(colors = overlayButtons(), onClick = { mount.arm() }, enabled = mount.canArm) {
                Text("Phone mounted · Zero pan")
            }
        } else if (link.ready) {
            if (following) SpeedControl()
            if (!following && mount.result.isNotEmpty()) Text(mount.result, fontSize = 13.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("←" to (-20 to 0), "↑" to (0 to 20), "↓" to (0 to -20), "→" to (20 to 0))
                    .forEach { (arrow, axes) ->
                        FilledTonalButton(colors = overlayButtons(), onClick = { stop(); move(axes.first, axes.second) },
                            modifier = Modifier.weight(1f), enabled = link.ready && mount.armed && !mount.checking,
                            contentPadding = PaddingValues(8.dp)) { Text(arrow, fontSize = 24.sp) }
                    }
            }
            Row(Modifier.fillMaxWidth(),horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(colors = overlayButtons(), onClick = { mount.toggleHold() },
                    enabled = !following && !targeting && !mount.checking, modifier = Modifier.weight(1f)) {
                    Text(if (mount.holding) "Release" else "Hold")
                }
                Button(onClick = {
                    if (following || targeting) stop() else if (followReady) {
                        mount.release()
                        following = true
                    }
                }, enabled = following || targeting || followReady,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = (if (following) Color(0xffffac93) else mint).copy(alpha = .88f)),
                    modifier = Modifier.weight(1.5f)) {
                    Text(if (following || targeting) "Stop" else "Follow me")
                }
            }
        }
    }

    @Composable
    private fun Controls() {
        var settings by remember { mutableStateOf(false) }
        val watching = palmEnabled && captureReady && !video && !settings && !link.searching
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
                        .background(Color.Black.copy(alpha = .38f), RoundedCornerShape(22.dp))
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

    private fun move(x: Int, y: Int) {
        if (!mount.armed || mount.checking) return
        if (x == 0 && y == 0) return
        val now = SystemClock.elapsedRealtime()
        val timing = if (following) speed else FollowSpeed.ORIGINAL
        if (now-lastStep < timing.intervalMs) return
        val front = selected?.front ?: true
        val (yaw, pitch) = if (following) directions(x, y, front, flipX, flipY)
            else directions(x, y, front, reversePan, reverseTilt)
        if (!link.move(yaw, pitch, split, timing.travel)) return
        lastStep = now
        if (!following) mount.check(yaw, pitch)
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
