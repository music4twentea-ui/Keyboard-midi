package com.cts1.studio

import android.content.Context
import android.media.midi.*
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlin.math.*

// MARK: - Pastel Theme (Notion / Figma / Google Inspired)

object StudioTheme {
    val CanvasBg = Color(0xFFFAFAFA)
    val Surface = Color(0xFFFFFFFF)
    val SurfaceMuted = Color(0xFFF3F4F8)
    val Border = Color(0xFFE3E5ED)
    val Ink = Color(0xFF1F2638)
    val SubInk = Color(0xFF6B758A)

    val Lavender = Color(0xFF9473F5)
    val LavenderSoft = Color(0xFFEDE8FD)
    val Mint = Color(0xFF29B88A)
    val MintSoft = Color(0xFFDEF7EE)
    val Peach = Color(0xFFF5874D)
    val PeachSoft = Color(0xFFFFEDE0)
    val Sky = Color(0xFF3894F5)
    val SkySoft = Color(0xFFE0F2FF)
    val Rose = Color(0xFFED618A)
    val RoseSoft = Color(0xFFFFE6EE)

    fun velocityColor(v: Int): Color {
        val r = v.coerceIn(1, 127) / 127f
        return when {
            r < 0.35f -> Sky
            r < 0.65f -> Mint
            r < 0.85f -> Peach
            else -> Rose
        }
    }

    fun scoreColor(s: Int): Color = when {
        s >= 9 -> Mint
        s >= 7 -> Sky
        s >= 4 -> Peach
        else -> Rose
    }

    fun dynamicLabel(v: Int): String = when {
        v < 35 -> "pp"
        v < 55 -> "p"
        v < 75 -> "mp"
        v < 95 -> "mf"
        v < 115 -> "f"
        else -> "ff"
    }
}

// MARK: - Shared 61-Key Piano Geometry (Exact Alignment)

object PianoGeometry {
    val whiteNotes = (36..96).filter { !isBlackKey(it) } // 36 white keys
    val blackNotes = (36..96).filter { isBlackKey(it) }  // 25 black keys
    private val noteNames = listOf("C", "C#", "D", "Eb", "E", "F", "F#", "G", "Ab", "A", "Bb", "B")

    fun isBlackKey(midi: Int): Boolean = (midi % 12) in setOf(1, 3, 6, 8, 10)

    fun noteName(midi: Int): String = "${noteNames[midi % 12]}${(midi / 12) - 1}"

    fun keyFrame(midi: Int, totalWidth: Float): Pair<Float, Float> {
        val whiteW = totalWidth / whiteNotes.size
        val blackW = whiteW * 0.64f
        return if (isBlackKey(midi)) {
            val leftWhites = whiteNotes.count { it < midi }
            Pair(leftWhites * whiteW - blackW / 2f, blackW)
        } else {
            val idx = whiteNotes.indexOf(midi).coerceAtLeast(0)
            Pair(idx * whiteW, whiteW)
        }
    }

    fun suggestedFinger(midi: Int): String {
        return if (midi < 60) {
            val f = ((60 - midi) % 7 + 1).coerceIn(1, 5)
            "L$f"
        } else {
            val map = listOf(1, 2, 3, 1, 2, 3, 4)
            "R${map[(midi - 60) % map.size]}"
        }
    }
}

// MARK: - Models (61 CT-S1 Tones, Songs, Accuracy Feedback)

data class CTS1Tone(val program: Int, val keyName: String, val name: String, val category: String, val variation: String)

object CTS1Catalog {
    val categories = listOf("PIANO", "E.PIANO 1", "E.PIANO 2", "ORGAN", "KEYBOARD", "SYNTH", "OTHERS")
    val tones = listOf(
        CTS1Tone(0, "C2", "STAGE PIANO", "PIANO", "STANDARD"),
        CTS1Tone(1, "C#2", "PIANO PAD", "PIANO", "ADVANCED"),
        CTS1Tone(2, "D2", "DYNAMIC PIANO", "PIANO", "MODERN"),
        CTS1Tone(3, "Eb2", "CLASSIC GRAND", "PIANO", "VINTAGE"),
        CTS1Tone(4, "E2", "ROCK PIANO", "PIANO", "STANDARD"),
        CTS1Tone(5, "F2", "BALLAD PIANO", "PIANO", "MODERN"),
        CTS1Tone(6, "F#2", "HONKY-TONK", "PIANO", "VINTAGE"),
        CTS1Tone(7, "G2", "MELLOW PIANO", "PIANO", "VINTAGE"),
        CTS1Tone(8, "Ab2", "BREEZING PIANO", "PIANO", "MODERN"),
        CTS1Tone(9, "A2", "BASS/PIANO", "PIANO", "STANDARD"),
        CTS1Tone(10, "Bb2", "STAGE E.PIANO", "E.PIANO 1", "STANDARD"),
        CTS1Tone(11, "B2", "PHASER E.PIANO", "E.PIANO 1", "ADVANCED"),
        CTS1Tone(12, "C3", "DYNO E.PIANO", "E.PIANO 1", "MODERN"),
        CTS1Tone(13, "C#3", "ELECTRIC GRAND", "E.PIANO 1", "VINTAGE"),
        CTS1Tone(14, "D3", "DIGITAL E.PIANO", "E.PIANO 2", "STANDARD"),
        CTS1Tone(15, "Eb3", "AMP 60's E.PIANO", "E.PIANO 2", "ADVANCED"),
        CTS1Tone(16, "E3", "GALAXIA E.PIANO", "E.PIANO 2", "MODERN"),
        CTS1Tone(17, "F3", "TREMOLO 60's E.PIANO", "E.PIANO 2", "VINTAGE"),
        CTS1Tone(22, "Bb3", "JAZZ ORGAN", "ORGAN", "STANDARD"),
        CTS1Tone(24, "C4", "ROCK ORGAN", "ORGAN", "MODERN"),
        CTS1Tone(25, "C#4", "PIPE ORGAN", "ORGAN", "VINTAGE"),
        CTS1Tone(31, "G4", "CATHEDRAL ORGAN", "ORGAN", "STANDARD"),
        CTS1Tone(32, "Ab4", "HARPSICHORD", "KEYBOARD", "STANDARD"),
        CTS1Tone(34, "Bb4", "CLAVI", "KEYBOARD", "MODERN"),
        CTS1Tone(36, "C5", "SYNTH-BRASS", "SYNTH", "STANDARD"),
        CTS1Tone(37, "C#5", "MAGNI SYNTH-PAD", "SYNTH", "ADVANCED"),
        CTS1Tone(38, "D5", "SYNTH-STRINGS", "SYNTH", "MODERN"),
        CTS1Tone(42, "F#5", "STRINGS", "OTHERS", "STANDARD"),
        CTS1Tone(44, "Ab5", "VIBRAPHONE", "OTHERS", "MODERN"),
        CTS1Tone(49, "C#6", "VL-TONE (Classic)", "OTHERS", "VINTAGE")
    )
}

data class SongNote(val midiNote: Int, val startTime: Double, val duration: Double, val velocity: Int, val finger: String)
data class PracticeSong(val title: String, val composer: String, val bpm: Int, val notes: List<SongNote>) {
    val totalDuration: Double get() = notes.maxOfOrNull { it.startTime + it.duration } ?: 4.0
}
data class HitFeedback(val score: Int, val label: String, val detail: String)

object BuiltInSongs {
    val list = listOf(
        make("Twinkle Twinkle Little Star", "Traditional", 100,
            "60:0.5:72:R1,60:0.5:75:R1,67:0.5:88:R5,67:0.5:88:R5,69:0.5:95:R5,69:0.5:92:R5,67:1.0:80:R4,65:0.5:78:R3,65:0.5:76:R3,64:0.5:74:R2,64:0.5:72:R2,62:0.5:70:R2,62:0.5:68:R2,60:1.0:65:R1"),
        make("Ode to Joy", "Beethoven", 112,
            "64:0.5:84:R3,64:0.5:86:R3,65:0.5:90:R4,67:0.5:96:R5,67:0.5:94:R5,65:0.5:88:R4,64:0.5:82:R3,62:0.5:78:R2,60:0.5:75:R1,60:0.5:78:R1,62:0.5:82:R2,64:0.5:88:R3,64:0.75:92:R3,62:0.25:76:R2,62:1.0:80:R2"),
        make("C Major Scale Drill", "Warmup", 96,
            "60:0.4:75:R1,62:0.4:78:R2,64:0.4:82:R3,65:0.4:85:R1,67:0.4:88:R2,69:0.4:92:R3,71:0.4:95:R4,72:0.6:100:R5,71:0.4:92:R4,69:0.4:88:R3,67:0.4:84:R2,65:0.4:80:R1,64:0.4:76:R3,62:0.4:72:R2,60:0.6:68:R1")
    )

    private fun make(title: String, composer: String, bpm: Int, csv: String): PracticeSong {
        var t = 0.8
        val notes = csv.split(",").mapNotNull { tok ->
            val p = tok.split(":")
            if (p.size == 4) {
                val n = SongNote(p[0].toInt(), t, p[1].toDouble() * 0.88, p[2].toInt(), p[3])
                t += p[1].toDouble()
                n
            } else null
        }
        return PracticeSong(title, composer, bpm, notes)
    }
}

// MARK: - Android USB-MIDI Controller (With App Control MIDI Thru)

class CTS1MidiController(private val context: Context) {
    private val midiManager = context.getSystemService(Context.MIDI_SERVICE) as? MidiManager
    private val mainHandler = Handler(Looper.getMainLooper())
    private var inputPort: MidiInputPort? = null
    private var outputPort: MidiOutputPort? = null

    var connectedName by mutableStateOf<String?>(null)
    var appControlThru by mutableStateOf(true)
    var selectedProgram by mutableIntStateOf(0)
    var volume by mutableIntStateOf(115)
    var reverb by mutableIntStateOf(45)
    var cutoff by mutableIntStateOf(64)
    var sustainOn by mutableStateOf(false)
    var octaveShift by mutableIntStateOf(0)
    var transpose by mutableIntStateOf(0)

    val activeNotes = mutableStateMapOf<Int, Int>()
    var lastVelocity by mutableIntStateOf(0)
    var onNotePressed: ((Int, Int) -> Unit)? = null

    init {
        loadPrefs()
        scanDevices()
        midiManager?.registerDeviceCallback(object : MidiManager.DeviceCallback() {
            override fun onDeviceAdded(device: MidiDeviceInfo) { scanDevices() }
            override fun onDeviceRemoved(device: MidiDeviceInfo) {
                connectedName = null; inputPort = null; outputPort = null
            }
        }, mainHandler)
    }

    private fun loadPrefs() {
        val prefs = context.getSharedPreferences("cts1_studio", Context.MODE_PRIVATE)
        selectedProgram = prefs.getInt("program", 0)
        volume = prefs.getInt("volume", 115)
        reverb = prefs.getInt("reverb", 45)
        cutoff = prefs.getInt("cutoff", 64)
        appControlThru = prefs.getBoolean("thru", true)
    }

    fun savePrefs() {
        context.getSharedPreferences("cts1_studio", Context.MODE_PRIVATE).edit()
            .putInt("program", selectedProgram)
            .putInt("volume", volume)
            .putInt("reverb", reverb)
            .putInt("cutoff", cutoff)
            .putBoolean("thru", appControlThru)
            .apply()
    }

    fun scanDevices() {
        val devices = midiManager?.devices ?: return
        val target = devices.firstOrNull {
            it.properties.getString(MidiDeviceInfo.PROPERTY_NAME)?.contains("casio", true) == true
        } ?: devices.firstOrNull() ?: return

        val name = target.properties.getString(MidiDeviceInfo.PROPERTY_NAME) ?: "USB MIDI Keyboard"
        midiManager.openDevice(target, { device ->
            if (device == null) return@openDevice
            connectedName = name
            if (target.inputPortCount > 0) inputPort = device.openInputPort(0)
            if (target.outputPortCount > 0) {
                outputPort = device.openOutputPort(0)
                outputPort?.connect(object : MidiReceiver() {
                    override fun onSend(msg: ByteArray, offset: Int, count: Int, timestamp: Long) {
                        if (count < 3) return
                        val status = msg[offset].toInt() and 0xFF
                        val type = status and 0xF0
                        val d1 = msg[offset + 1].toInt() and 0x7F
                        val d2 = msg[offset + 2].toInt() and 0x7F
                        mainHandler.post {
                            if (type == 0x90 && d2 > 0) handleNoteOn(d1, d2, fromHardware = true)
                            else if (type == 0x80 || (type == 0x90 && d2 == 0)) handleNoteOff(d1, fromHardware = true)
                        }
                    }
                })
            }
            applyAllSettings()
        }, mainHandler)
    }

    private fun shifted(note: Int): Int = (note + octaveShift * 12 + transpose).coerceIn(0, 127)

    fun handleNoteOn(note: Int, velocity: Int, fromHardware: Boolean) {
        activeNotes[note] = velocity
        lastVelocity = velocity
        if (!fromHardware || appControlThru) {
            sendRaw(byteArrayOf(0x90.toByte(), shifted(note).toByte(), velocity.toByte()))
        }
        onNotePressed?.invoke(note, velocity)
    }

    fun handleNoteOff(note: Int, fromHardware: Boolean) {
        activeNotes.remove(note)
        if (!fromHardware || appControlThru) {
            sendRaw(byteArrayOf(0x80.toByte(), shifted(note).toByte(), 0))
        }
    }

    fun selectTone(program: Int) {
        selectedProgram = program
        sendCC(0, 2)   // Bank MSB 2
        sendCC(32, 64) // Bank LSB 64
        sendRaw(byteArrayOf(0xC0.toByte(), program.toByte()))
        savePrefs()
    }

    fun sendCC(cc: Int, value: Int) {
        sendRaw(byteArrayOf(0xB0.toByte(), cc.toByte(), value.coerceIn(0, 127).toByte()))
        savePrefs()
    }

    fun applyAllSettings() {
        sendCC(122, if (appControlThru) 0 else 127) // Local Control OFF for Group C routing
        selectTone(selectedProgram)
        sendCC(7, volume)
        sendCC(91, reverb)
        sendCC(74, cutoff)
        sendCC(64, if (sustainOn) 127 else 0)
    }

    private fun sendRaw(bytes: ByteArray) {
        try { inputPort?.send(bytes, 0, bytes.size) } catch (_: Exception) {}
    }
}

// MARK: - MainActivity & Compose UI

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                CTS1StudioScreen()
            }
        }
    }
}

@Composable
fun CTS1StudioScreen() {
    val context = LocalContext.current
    val midi = remember { CTS1MidiController(context) }
    var songs by remember { mutableStateOf(BuiltInSongs.list) }
    var selectedSong by remember { mutableStateOf(BuiltInSongs.list.first()) }
    var isPlaying by remember { mutableStateOf(false) }
    var waitMode by remember { mutableStateOf(true) }
    var playbackTime by remember { mutableDoubleStateOf(0.0) }
    var speed by remember { mutableFloatStateOf(1f) }
    var waitingFor by remember { mutableStateOf>(emptyMap()) }
    var lastFeedback by remember { mutableStateOf<HitFeedback?>(null) }
    var showSettings by remember { mutableStateOf(false) }

    // Dual Multi-Select Importers (Files + Photos)
    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { _: List<Uri> -> }
    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia()) { _: List<Uri> -> }

    // Score every key press 1–10 against target note & velocity
    LaunchedEffect(Unit) {
        midi.onNotePressed = { note, vel ->
            if (isPlaying) {
                val target = waitingFor[note]
                if (target != null) {
                    waitingFor = waitingFor - note
                    val diff = abs(vel - target.velocity)
                    val score = when {
                        diff <= 10 -> 10
                        diff <= 20 -> 9
                        diff <= 32 -> 8
                        diff <= 45 -> 7
                        else -> 6
                    }
                    lastFeedback = HitFeedback(score, "$score/10", "Target ${StudioTheme.dynamicLabel(target.velocity)} (${target.velocity}) • You: $vel")
                } else if (waitingFor.isNotEmpty()) {
                    lastFeedback = HitFeedback(1, "1/10 Wrong Key", "Expected ${waitingFor.keys.joinToString { PianoGeometry.noteName(it) }}")
                }
            }
        }
    }

    // 60 FPS Practice Loop
    LaunchedEffect(isPlaying, selectedSong, waitMode, speed) {
        while (isPlaying) {
            delay(16L)
            val prev = playbackTime
            val next = playbackTime + (0.016 * speed)
            if (waitMode) {
                if (waitingFor.isNotEmpty()) continue
                val arriving = selectedSong.notes.filter { it.startTime > prev && it.startTime <= next }
                if (arriving.isNotEmpty()) {
                    val needed = arriving.filter { !midi.activeNotes.containsKey(it.midiNote) }.associateBy { it.midiNote }
                    if (needed.isNotEmpty()) {
                        playbackTime = arriving.first().startTime
                        waitingFor = needed
                        continue
                    }
                }
            }
            playbackTime = next
            if (playbackTime > selectedSong.totalDuration + 1.0) isPlaying = false
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(StudioTheme.CanvasBg)
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        // Top Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(StudioTheme.Surface)
                .border(1.dp, StudioTheme.Border, RoundedCornerShape(12.dp))
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text("CT-S1 Studio", fontWeight = FontWeight.Bold, color = StudioTheme.Ink, fontSize = 15.sp)
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(if (midi.connectedName != null) StudioTheme.Mint else StudioTheme.Peach)
            )
            Text(midi.connectedName ?: "USB OTG Touch Mode", color = StudioTheme.SubInk, fontSize = 11.sp)
            Spacer(Modifier.weight(1f))

            lastFeedback?.let { fb ->
                Text(
                    "${fb.label} • ${fb.detail}",
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(20.dp))
                        .background(StudioTheme.scoreColor(fb.score))
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }

            FilterChip(
                selected = midi.appControlThru,
                onClick = { midi.appControlThru = !midi.appControlThru; midi.applyAllSettings() },
                label = { Text("App Control", fontSize = 11.sp) }
            )
            Button(
                onClick = { filePicker.launch(arrayOf("audio/midi", "audio/*")) },
                colors = ButtonDefaults.buttonColors(containerColor = StudioTheme.MintSoft, contentColor = StudioTheme.Mint),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
            ) { Text("+ MIDI", fontSize = 11.sp) }
            Button(
                onClick = { photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                colors = ButtonDefaults.buttonColors(containerColor = StudioTheme.SkySoft, contentColor = StudioTheme.Sky),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
            ) { Text("+ Sheet", fontSize = 11.sp) }
            Button(
                onClick = { showSettings = true },
                colors = ButtonDefaults.buttonColors(containerColor = StudioTheme.Lavender),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
            ) { Text("Settings", fontSize = 11.sp) }
        }

        // Practice Transport + Song Selector
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(StudioTheme.Surface)
                .border(1.dp, StudioTheme.Border, RoundedCornerShape(10.dp))
                .padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            IconButton(onClick = { isPlaying = !isPlaying }, modifier = Modifier.size(30.dp)) {
                Icon(if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow, null, tint = StudioTheme.Lavender)
            }
            IconButton(onClick = { isPlaying = false; playbackTime = 0.0; waitingFor = emptyMap() }, modifier = Modifier.size(30.dp)) {
                Icon(Icons.Default.Replay, null, tint = StudioTheme.Ink)
            }
            songs.forEach { song ->
                FilterChip(
                    selected = selectedSong.title == song.title,
                    onClick = { isPlaying = false; selectedSong = song; playbackTime = 0.0; waitingFor = emptyMap() },
                    label = { Text(song.title, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                )
            }
            Spacer(Modifier.weight(1f))
            FilterChip(selected = waitMode, onClick = { waitMode = !waitMode }, label = { Text("Wait", fontSize = 10.sp) })
            Text("Vel: ${midi.lastVelocity}", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = StudioTheme.velocityColor(midi.lastVelocity))
        }

        // Pixel-Aligned Falling Notes + 61-Key Piano
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .clip(RoundedCornerShape(12.dp))
                .border(1.5.dp, StudioTheme.Border, RoundedCornerShape(12.dp))
        ) {
            // Falling Notes Canvas
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .background(StudioTheme.SurfaceMuted)
            ) {
                val lookAhead = 3.0
                for (note in selectedSong.notes) {
                    val untilHit = note.startTime - playbackTime
                    val untilEnd = (note.startTime + note.duration) - playbackTime
                    if (untilEnd < -0.1 || untilHit > lookAhead) continue
                    val (x, w) = PianoGeometry.keyFrame(note.midiNote, size.width)
                    val yBot = size.height * (1f - (untilHit / lookAhead).toFloat())
                    val yTop = size.height * (1f - (untilEnd / lookAhead).toFloat())
                    val h = max(18f, yBot - yTop)
                    val color = if (waitingFor.containsKey(note.midiNote)) StudioTheme.Peach else StudioTheme.velocityColor(note.velocity)
                    drawRoundRect(color, Offset(x + 1f, yBot - h), Size(max(6f, w - 2f), h), CornerRadius(6f, 6f))
                }
                drawLine(StudioTheme.Mint, Offset(0f, size.height - 2f), Offset(size.width, size.height - 2f), strokeWidth = 5f)
            }

            // Connected 61-Key Piano
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(115.dp)
                    .background(StudioTheme.Surface)
            ) {
                val totalW = constraints.maxWidth.toFloat()
                val density = androidx.compose.ui.platform.LocalDensity.current
                val totalH = maxHeight

                PianoGeometry.whiteNotes.forEach { midiNote ->
                    val (xPx, wPx) = PianoGeometry.keyFrame(midiNote, totalW)
                    val vel = midi.activeNotes[midiNote] ?: 0
                    val target = waitingFor[midiNote]
                    val bg = when {
                        vel > 0 -> StudioTheme.velocityColor(vel)
                        target != null -> StudioTheme.Peach
                        else -> Color.White
                    }
                    Box(
                        modifier = Modifier
                            .offset(x = with(density) { xPx.toDp() })
                            .width(with(density) { wPx.toDp() })
                            .height(totalH)
                            .background(bg)
                            .border(0.5.dp, StudioTheme.Border)
                            .pointerInput(midiNote) {
                                detectTapGestures(onPress = {
                                    midi.handleNoteOn(midiNote, 96, fromHardware = false)
                                    tryAwaitRelease()
                                    midi.handleNoteOff(midiNote, fromHardware = false)
                                })
                            },
                        contentAlignment = Alignment.BottomCenter
                    ) {
                        val label = target?.finger ?: if (midiNote % 12 == 0) PianoGeometry.noteName(midiNote) else ""
                        if (label.isNotEmpty()) {
                            Text(label, fontSize = 7.sp, fontWeight = FontWeight.Bold, color = if (vel > 0 || target != null) Color.White else StudioTheme.Lavender)
                        }
                    }
                }

                PianoGeometry.blackNotes.forEach { midiNote ->
                    val (xPx, wPx) = PianoGeometry.keyFrame(midiNote, totalW)
                    val vel = midi.activeNotes[midiNote] ?: 0
                    val target = waitingFor[midiNote]
                    val bg = when {
                        vel > 0 -> StudioTheme.velocityColor(vel)
                        target != null -> StudioTheme.Peach
                        else -> Color(0xFF282E3D)
                    }
                    Box(
                        modifier = Modifier
                            .offset(x = with(density) { xPx.toDp() })
                            .width(with(density) { wPx.toDp() })
                            .height(totalH * 0.60f)
                            .background(bg)
                            .border(0.5.dp, Color.Black)
                            .pointerInput(midiNote) {
                                detectTapGestures(onPress = {
                                    midi.handleNoteOn(midiNote, 96, fromHardware = false)
                                    tryAwaitRelease()
                                    midi.handleNoteOff(midiNote, fromHardware = false)
                                })
                            },
                        contentAlignment = Alignment.BottomCenter
                    ) {
                        target?.let { Text(it.finger, fontSize = 7.sp, fontWeight = FontWeight.Bold, color = Color.White) }
                    }
                }
            }
        }
    }

    // Settings Dialog
    if (showSettings) {
        AlertDialog(
            onDismissRequest = { showSettings = false },
            title = { Text("Casio CT-S1 Settings", fontWeight = FontWeight.Bold) },
            text = {
                LazyColumn(modifier = Modifier.height(260.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        Text("Volume (CC 7): ${midi.volume}", fontSize = 12.sp)
                        Slider(value = midi.volume.toFloat(), onValueChange = { midi.volume = it.toInt(); midi.sendCC(7, midi.volume) }, valueRange = 0f..127f)
                        Text("Reverb (CC 91): ${midi.reverb}", fontSize = 12.sp)
                        Slider(value = midi.reverb.toFloat(), onValueChange = { midi.reverb = it.toInt(); midi.sendCC(91, midi.reverb) }, valueRange = 0f..127f)
                        Text("Filter Cutoff (CC 74): ${midi.cutoff}", fontSize = 12.sp)
                        Slider(value = midi.cutoff.toFloat(), onValueChange = { midi.cutoff = it.toInt(); midi.sendCC(74, midi.cutoff) }, valueRange = 0f..127f)
                        HorizontalDivider(Modifier.padding(vertical = 4.dp))
                        Text("Select Tone (Live USB-MIDI):", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                    items(CTS1Catalog.tones) { tone ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (midi.selectedProgram == tone.program) StudioTheme.LavenderSoft else StudioTheme.SurfaceMuted)
                                .clickable { midi.selectTone(tone.program) }
                                .padding(8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("${tone.name} (${tone.keyName})", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            Text(tone.variation, fontSize = 10.sp, color = StudioTheme.SubInk)
                        }
                    }
                }
            },
            confirmButton = { Button(onClick = { showSettings = false }) { Text("Done") } }
        )
    }
}
