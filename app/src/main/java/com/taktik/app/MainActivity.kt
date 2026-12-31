package com.taktik.app

import android.content.Intent
import android.content.pm.ActivityInfo
import android.os.Bundle
import android.os.Environment
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.taktik.app.data.DraftRepository
import com.taktik.app.media.VideoExportEngine
import com.taktik.app.model.*
import com.taktik.app.ui.CoordinateMapper
import com.taktik.app.ui.LoupeSide
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                AppRoot()
            }
        }
    }
}

private fun mmSsToMs(s: String): Long? {
    val p = s.trim().split(":")
    if (p.size != 2) return null
    val m = p[0].toLongOrNull() ?: return null
    val sec = p[1].toLongOrNull() ?: return null
    return if (m >= 0 && sec in 0..59) (m * 60 + sec) * 1000L else null
}
@Composable
private fun AppRoot() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val repo = remember { DraftRepository(ctx) }
    val exporter = remember { VideoExportEngine(ctx) }
    var drafts by remember { mutableStateOf(repo.loadAllDrafts()) }
    var active by remember { mutableStateOf<AnalysisDraft?>(null) }
    var evIdx by remember { mutableIntStateOf(0) }
    var msg by remember { mutableStateOf<String?>(null) }

    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                ctx.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            val next = active?.copy(sourceVideoUri = uri.toString())
                ?: AnalysisDraft(
                    id = UUID.randomUUID().toString().take(8),
                    name = "Draf ${drafts.size + 1}",
                    sourceVideoUri = uri.toString()
                )
            repo.saveDraft(next)
            active = next
            drafts = repo.loadAllDrafts()
        }
    }
    val draft = active
    if (draft == null) {
        Column(
            Modifier.fillMaxSize().background(Color(0xFF0E1116)).padding(14.dp)
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Draf Saya — VideoAnalysis (ABZ)", fontWeight = FontWeight.Bold, fontSize = 17.sp)
                Button(onClick = { picker.launch(arrayOf("video/*")) }) {
                    Text("+ Pilih Video")
                }
            }
            Spacer(Modifier.height(8.dp))
            LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(drafts, key = { it.id }) { d ->
                    Row(
                        Modifier.fillMaxWidth().background(Color(0xFF1A1F28)).clickable {
                            active = d
                            evIdx = 0
                            if (!repo.isSourceVideoAccessible(d.sourceVideoUri)) {
                                msg = "Video asli tidak ditemukan"
                            }
                        }.padding(10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("${d.name} (${d.events.size} kejadian)")
                        TextButton(onClick = {
                            repo.deleteDraft(d.id)
                            drafts = repo.loadAllDrafts()
                        }) {
                            Text("Hapus", color = Color(0xFFFF453A))
                        }
                    }
                }
            }
        }
    } else {
        EditorView(
            draft = draft,
            evIdx = evIdx,
            msg = msg,
            onBack = {
                repo.saveDraft(draft)
                drafts = repo.loadAllDrafts()
                active = null
            },
            onSelectEv = { evIdx = it },
            onUpdate = {
                active = it
                repo.saveDraft(it)
                drafts = repo.loadAllDrafts()
            },
            onSaveVideo = {
                scope.launch {
                    msg = "Menyimpan..."
                    val dir = ctx.getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: ctx.filesDir
                    val out = File(dir, "VA_${System.currentTimeMillis()}.mp4")
                    val res = withContext(Dispatchers.IO) {
                        exporter.exportSilentSequence(draft, out, repo.bakeTempDir)
                    }
                    repo.clearTempFiles()
                    msg = res.fold({ "Tersimpan: ${it.name}" }, { "Gagal: ${it.message}" })
                }
            }
        )
    }
}
@Composable
private fun EditorView(
    draft: AnalysisDraft,
    evIdx: Int,
    msg: String?,
    onBack: () -> Unit,
    onSelectEv: (Int) -> Unit,
    onUpdate: (AnalysisDraft) -> Unit,
    onSaveVideo: () -> Unit
) {
    var subMenu by remember { mutableStateOf("MAIN") }
    var shape by remember { mutableStateOf(TacticalShapeType.ARROW_STRAIGHT) }
    var color by remember { mutableStateOf(PresetColor.YELLOW) }
    var touch by remember { mutableStateOf<RelPoint?>(null) }
    var playMs by remember { mutableLongStateOf(0L) }
    var addDlg by remember { mutableStateOf(draft.events.isEmpty()) }
    var inTxt by remember { mutableStateOf("00:05") }
    var outTxt by remember { mutableStateOf("00:13") }
    val ev = draft.events.getOrNull(evIdx)

    fun editEv(fn: (EventClip) -> EventClip) {
        val c = ev ?: return
        onUpdate(draft.copy(events = draft.events.toMutableList().apply { set(evIdx, fn(c)) }))
    }

    Column(Modifier.fillMaxSize().background(Color.Black)) {
        Row(
            Modifier.fillMaxWidth().height(34.dp).background(Color(0xFF12161D)).padding(horizontal = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onBack) { Text("< Draf", fontSize = 11.sp) }
                draft.events.forEachIndexed { i, _ ->
                    TextButton(onClick = { onSelectEv(i) }) {
                        Text("#${i + 1}", fontSize = 11.sp, color = if (i == evIdx) Color(0xFFFFD60A) else Color.White)
                    }
                }
                TextButton(onClick = { addDlg = true }) { Text("+ Kejadian", fontSize = 11.sp) }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (msg != null) Text(msg, fontSize = 10.sp, color = Color(0xFFFFD60A))
                Spacer(Modifier.width(6.dp))
                Button(
                    onClick = onSaveVideo,
                    modifier = Modifier.height(26.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp)
                ) { Text("Simpan", fontSize = 11.sp) }
            }
        }
        BoxWithConstraints(Modifier.fillMaxWidth().weight(0.56f).background(Color.Black)) {
            val vp = CoordinateMapper.computeCenteredViewport(
                constraints.maxWidth.toFloat(),
                constraints.maxHeight.toFloat(),
                draft.sourceWidth,
                draft.sourceHeight
            )
            Canvas(
                Modifier.fillMaxSize().pointerInput(evIdx, shape, color) {
                    detectTapGestures { o ->
                        val r = CoordinateMapper.screenToRelative(o.x, o.y, vp)
                        touch = r
                        if (r != null && ev != null) {
                            val r2 = RelPoint((r.x + 0.14f).coerceIn(0f, 1f), (r.y - 0.04f).coerceIn(0f, 1f))
                            editEv {
                                it.copy(
                                    layers = it.layers + TacticalLayer(
                                        id = UUID.randomUUID().toString().take(6),
                                        type = shape,
                                        underPlayer = it.chromaKey.enabled,
                                        startMs = playMs,
                                        endMs = playMs + 2500L,
                                        revealDelayMs = it.layers.size * 300L,
                                        colorHex = color.argbHex,
                                        points = listOf(r, r2)
                                    )
                                )
                            }
                        }
                    }
                }
            ) {
                drawRect(Color(0xFF1F5E34), Offset(vp.leftPx, vp.topPx), Size(vp.widthPx, vp.heightPx))
                ev?.layers?.forEach { l ->
                    if (l.points.size >= 2) {
                        val a = CoordinateMapper.relativeToScreen(l.points.first(), vp)
                        val b = CoordinateMapper.relativeToScreen(l.points.last(), vp)
                        drawLine(Color(l.colorHex), Offset(a.first, a.second), Offset(b.first, b.second), 5f)
                    }
                }
            }
            touch?.let { t ->
                val side = CoordinateMapper.pickLoupeSide(t.x)
                val align = if (side == LoupeSide.LEFT_MARGIN) Alignment.CenterStart else Alignment.CenterEnd
                Box(
                    Modifier.align(align).padding(6.dp).size(48.dp).background(Color(0xFF202630)),
                    contentAlignment = Alignment.Center
                ) {
                    Text("${(t.x * 100).toInt()},${(t.y * 100).toInt()}", fontSize = 9.sp, color = Color(0xFFFFD60A))
                }
            }
        }
        Column(
            Modifier.fillMaxWidth().weight(0.28f).background(Color(0xFF0F131A)).padding(horizontal = 8.dp),
            verticalArrangement = Arrangement.SpaceEvenly
        ) {
            Text("1. Video (${ev?.durationMs?.div(1000) ?: 0} dtk) • 2. Freeze (${ev?.freezes?.size ?: 0})", fontSize = 10.sp, color = Color(0xFF8AB4F8))
            Text("3. Gambar (${ev?.layers?.size ?: 0}) • 4. Lacak 1 Pemain (${ev?.playerTrack?.keyframes?.size ?: 0})", fontSize = 10.sp, color = Color(0xFFFFD60A))
        }
        Row(
            Modifier.fillMaxWidth().height(40.dp).background(Color(0xFF181E29)).horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (subMenu == "MAIN") {
                TextButton(onClick = {
                    editEv { it.copy(freezes = it.freezes + FreezeMoment(UUID.randomUUID().toString().take(6), playMs)) }
                }) { Text("Freeze", fontSize = 11.sp) }
                TextButton(onClick = {
                    editEv { it.copy(chromaKey = it.chromaKey.copy(enabled = !it.chromaKey.enabled)) }
                }) { Text("Rumput HSV", fontSize = 11.sp) }
                TextButton(onClick = { subMenu = "SHAPE" }) { Text("Gambar", fontSize = 11.sp) }
                TextButton(onClick = {
                    val r = touch ?: RelPoint(0.5f, 0.5f)
                    editEv { it.copy(playerTrack = it.playerTrack.copy(keyframes = it.playerTrack.keyframes + PlayerTrackKeyframe(playMs, r.x, r.y))) }
                }) { Text("Lacak 1", fontSize = 11.sp) }
            } else {
                TextButton(onClick = { subMenu = "MAIN" }) { Text("< Kembali", fontSize = 11.sp) }
                PresetColor.values().forEach { p ->
                    TextButton(onClick = { color = p }) { Text(p.label, fontSize = 10.sp, color = Color(p.argbHex)) }
                }
            }
        }
    }
    if (addDlg) {
        AlertDialog(
            onDismissRequest = { if (draft.events.isNotEmpty()) addDlg = false },
            title = { Text("Potongan Kejadian (5–15 dtk)") },
            text = {
                Column {
                    OutlinedTextField(inTxt, { inTxt = it }, label = { Text("Mulai (mm:ss)") })
                    OutlinedTextField(outTxt, { outTxt = it }, label = { Text("Selesai (mm:ss)") })
                }
            },
            confirmButton = {
                Button(onClick = {
                    val s = mmSsToMs(inTxt) ?: 0L
                    val e = (mmSsToMs(outTxt) ?: (s + 8_000L)).coerceIn(s + 5_000L, s + 15_000L)
                    val up = draft.copy(events = draft.events + EventClip(UUID.randomUUID().toString().take(6), "Kejadian", s, e))
                    onUpdate(up)
                    onSelectEv(up.events.lastIndex)
                    addDlg = false
                }) { Text("Tambah") }
            }
        )
    }
}
