package com.tyshare.friend

import androidx.activity.compose.BackHandler
import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.os.Environment
import android.provider.Settings
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Size
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size as CSize
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream

val TABS = listOf("Files", "Videos", "Apps", "Photos", "Music")
data class Pick(val key: String, val uri: Uri, val name: String, val size: Long, val tab: Int, val pkg: String = "", val game: Boolean = false)

fun perms(tab: Int): Array<String> = if (Build.VERSION.SDK_INT >= 33)
    arrayOf(when (tab) { 1 -> Manifest.permission.READ_MEDIA_VIDEO; 3 -> Manifest.permission.READ_MEDIA_IMAGES; else -> Manifest.permission.READ_MEDIA_AUDIO })
else arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)

/** Game data (OBB) files of an app, if this phone lets us read them. */
fun obbFiles(pkg: String): List<File> = try {
    File(Environment.getExternalStorageDirectory(), "Android/obb/$pkg").listFiles()?.filter { it.isFile && it.canRead() } ?: emptyList()
} catch (e: Exception) { emptyList() }

class Expanded(val uris: List<Uri>, val infos: List<Pair<String, Long>>, val temp: List<File>)

/**
 * Turns the picked items into the real list of files to send.
 * An app with split APKs becomes one .apks bundle (base + splits), and its OBB game data goes along as "obb/<package>/<file>".
 */
fun expandPicks(ctx: Context, picks: List<Pick>): Expanded {
    val uris = ArrayList<Uri>(); val infos = ArrayList<Pair<String, Long>>(); val temp = ArrayList<File>()
    for (p in picks) {
        if (p.tab != 2) { uris.add(p.uri); infos.add(p.name to p.size); continue }
        val ai = try { ctx.packageManager.getApplicationInfo(p.pkg, 0) } catch (e: Exception) { null }
        val base = ai?.let { File(it.sourceDir) }
        val splits = ai?.splitSourceDirs?.map { File(it) }?.filter { it.exists() } ?: emptyList()
        val label = p.name.removeSuffix(".apk").replace(Regex("[^\\p{L}\\p{N} ._-]"), "").ifBlank { p.pkg }
        if (base == null) { uris.add(p.uri); infos.add(p.name to p.size); AppIcons.pkg[p.name] = p.pkg }
        else if (splits.isEmpty()) { uris.add(Uri.fromFile(base)); infos.add("$label.apk" to base.length()); AppIcons.pkg["$label.apk"] = p.pkg }
        else {
            val z = File(ctx.cacheDir, "$label.apks")
            ZipOutputStream(BufferedOutputStream(FileOutputStream(z))).use { zo ->
                zo.setLevel(0)
                for (f in listOf(base) + splits) { zo.putNextEntry(ZipEntry(f.name)); f.inputStream().use { it.copyTo(zo, 256 * 1024) }; zo.closeEntry() }
            }
            temp.add(z); uris.add(Uri.fromFile(z)); infos.add("$label.apks" to z.length()); AppIcons.pkg["$label.apks"] = p.pkg
        }
        for (o in obbFiles(p.pkg)) { uris.add(Uri.fromFile(o)); infos.add("obb/${p.pkg}/${o.name}" to o.length()) }
    }
    return Expanded(uris, infos, temp)
}

var askedAllFiles = false
fun wantsAllFiles(picks: List<Pick>) = Build.VERSION.SDK_INT >= 30 && !Environment.isExternalStorageManager() && picks.any { it.game }

fun load(ctx: Context, tab: Int): List<Pick> {
    if (tab == 2) {
        val pm = ctx.packageManager
        return pm.getInstalledApplications(0).filter { pm.getLaunchIntentForPackage(it.packageName) != null && it.packageName != ctx.packageName }
            .map { ai ->
                val f = File(ai.sourceDir)
                val extra = (ai.splitSourceDirs?.sumOf { File(it).length() } ?: 0L) + obbFiles(ai.packageName).sumOf { it.length() }
                Pick("a" + ai.packageName, Uri.fromFile(f), pm.getApplicationLabel(ai).toString() + ".apk", f.length() + extra, 2, ai.packageName,
                    Build.VERSION.SDK_INT >= 26 && ai.category == ApplicationInfo.CATEGORY_GAME)
            }.sortedBy { it.name.lowercase() }
    }
    val base = when (tab) { 1 -> MediaStore.Video.Media.EXTERNAL_CONTENT_URI; 3 -> MediaStore.Images.Media.EXTERNAL_CONTENT_URI; else -> MediaStore.Audio.Media.EXTERNAL_CONTENT_URI }
    val out = ArrayList<Pick>()
    ctx.contentResolver.query(base, arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.MediaColumns.SIZE), null, null, MediaStore.MediaColumns.DATE_ADDED + " DESC")?.use { c ->
        while (c.moveToNext() && out.size < 3000) {
            val id = c.getLong(0)
            out.add(Pick("m$tab-$id", ContentUris.withAppendedId(base, id), c.getString(1) ?: "file", c.getLong(2), tab))
        }
    }
    return out
}

val PkBlue = Color(0xFF2B84D8)

/** Loads the photo list and the first screen of thumbnails ahead of time, so opening Send has nothing heavy left to do. */
fun warmPicker(ctx: Context) {
    try {
        val l = load(ctx, 3)
        if (l.isEmpty()) return
        PkCache.lists[3] = l
        if (Build.VERSION.SDK_INT >= 29) for (p in l.take(48)) {
            if (PkCache.thumbs.get(p.key) != null) continue
            try { PkCache.thumbs.put(p.key, ctx.contentResolver.loadThumbnail(p.uri, Size(200, 200), null).asImageBitmap()) } catch (e: Exception) { }
        }
    } catch (e: Exception) { }
}

/** Remembers file lists and thumbnails so reopening the picker or scrolling back is instant, and caps parallel thumbnail decoding so scrolling stays smooth. */
object PkCache {
    val lists = HashMap<Int, List<Pick>>()
    val thumbs = android.util.LruCache<String, ImageBitmap>(160)
    val gate = Semaphore(3)
}
var pickerOn by mutableStateOf(false)
@Composable fun pkBg() = if (dk()) Color(0xFF121212) else Color.White
@Composable fun pkStrip() = if (dk()) Color(0xFF1E1E1E) else Color(0xFFF1F1F1)
@Composable fun pkText() = if (dk()) Color(0xFFECECEC) else Color(0xFF1B1B1B)
@Composable fun pkMute() = if (dk()) Color(0xFF8C8C8C) else Color(0xFF777777)

@Composable fun Media(p: Pick, mod: Modifier, r: Dp = 15.dp) {
    val ctx = LocalContext.current
    val bmp by produceState<ImageBitmap?>(PkCache.thumbs.get(p.key), p.key) {
        if (value == null) {
            val r = withContext(Dispatchers.IO) {
                PkCache.gate.withPermit {
                    try {
                        when {
                            p.tab == 2 -> ctx.packageManager.getApplicationIcon(p.pkg).toBitmap(128, 128).asImageBitmap()
                            (p.tab == 1 || p.tab == 3) && Build.VERSION.SDK_INT >= 29 -> ctx.contentResolver.loadThumbnail(p.uri, Size(200, 200), null).asImageBitmap()
                            else -> null
                        }
                    } catch (e: Exception) { null }
                }
            }
            if (r != null) PkCache.thumbs.put(p.key, r)
            value = r
        }
    }
    val b = bmp
    if (b != null) Image(b, null, mod.clip(RoundedCornerShape(r)), contentScale = ContentScale.Crop)
    else Box(mod.clip(RoundedCornerShape(r)).background(Brush.linearGradient(listOf(Navy, Sky))), Alignment.Center) {
        Text(p.name.firstOrNull()?.uppercase() ?: "F", color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 20.sp)
    }
}

@Composable fun Chev(rot: Float, c: Color) = Canvas(Modifier.size(22.dp).graphicsLayer { rotationZ = rot }) {
    val w = size.width; val h = size.height
    val p = Path().apply { moveTo(w * .22f, h * .64f); lineTo(w * .5f, h * .36f); lineTo(w * .78f, h * .64f) }
    drawPath(p, c, style = Stroke(2.4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
}

@Composable fun FolderBadge(mod: Modifier) = Box(mod.size(22.dp).clip(RoundedCornerShape(7.dp)).background(Color(0xFFF2643B)), Alignment.Center) {
    Canvas(Modifier.size(13.dp)) {
        val w = size.width; val h = size.height
        drawRoundRect(Color.White, Offset(0f, h * .12f), CSize(w * .5f, h * .3f), CornerRadius(w * .08f))
        drawRoundRect(Color.White, Offset(0f, h * .28f), CSize(w, h * .62f), CornerRadius(w * .12f))
    }
}

@Composable fun RobotIcon(c: Color, eye: Color) = Canvas(Modifier.size(22.dp)) {
    val w = size.width; val h = size.height
    drawArc(c, 180f, 180f, true, Offset(w * .1f, h * .32f), CSize(w * .8f, h * .8f))
    drawCircle(eye, w * .045f, Offset(w * .36f, h * .52f)); drawCircle(eye, w * .045f, Offset(w * .64f, h * .52f))
    val s = Stroke(1.6.dp.toPx(), cap = StrokeCap.Round)
    drawLine(c, Offset(w * .3f, h * .34f), Offset(w * .2f, h * .14f), s.width, StrokeCap.Round)
    drawLine(c, Offset(w * .7f, h * .34f), Offset(w * .8f, h * .14f), s.width, StrokeCap.Round)
}

@Composable fun DownloadIcon(c: Color, s: Dp = 22.dp) = Canvas(Modifier.size(s)) {
    val w = size.width; val h = size.height; val sw = size.width * 0.1f
    drawLine(c, Offset(w * .5f, h * .12f), Offset(w * .5f, h * .62f), sw, StrokeCap.Round)
    val p = Path().apply { moveTo(w * .28f, h * .42f); lineTo(w * .5f, h * .64f); lineTo(w * .72f, h * .42f) }
    drawPath(p, c, style = Stroke(sw, cap = StrokeCap.Round, join = StrokeJoin.Round))
    drawLine(c, Offset(w * .2f, h * .82f), Offset(w * .8f, h * .82f), sw, StrokeCap.Round)
}

@Composable fun Cell(p: Pick, on: Boolean, tog: (Pick) -> Unit) {
    val app = p.tab == 2
    val sizeTxt = remember(p.size) { fmt(p.size).replace(" ", "") }
    val label = remember(p.name, app) { if (app) p.name.removeSuffix(".apk") else p.name }
    // One spring drives the dim overlay and the check badge, both drawn (not composed), so selecting never builds extra nodes.
    val sel = animateFloatAsState(if (on) 1f else 0f, spring(.6f, 500f), label = "sel")
    val corner = if (app) 15.dp else 8.dp
    Column(Modifier.padding(vertical = 8.dp, horizontal = 2.dp).bounce { tog(p) }, horizontalAlignment = Alignment.CenterHorizontally) {
        Box((if (app) Modifier.size(60.dp) else Modifier.fillMaxWidth().padding(horizontal = 3.dp).aspectRatio(1f)).drawWithContent {
            drawContent()
            val a = sel.value
            if (a > 0.01f) {
                drawRoundRect(Color.Black.copy(alpha = (.45f * a).coerceIn(0f, 1f)), cornerRadius = CornerRadius(corner.toPx()))
                val c = Offset(size.width - 15.dp.toPx(), 15.dp.toPx())
                drawCircle(PkBlue, 11.dp.toPx() * a, c)
                val u = a * 1.dp.toPx(); val w = 2.dp.toPx()
                drawLine(Color.White, Offset(c.x - 4.5f * u, c.y + .5f * u), Offset(c.x - 1.5f * u, c.y + 3.5f * u), w, StrokeCap.Round)
                drawLine(Color.White, Offset(c.x - 1.5f * u, c.y + 3.5f * u), Offset(c.x + 4.5f * u, c.y - 3.5f * u), w, StrokeCap.Round)
            }
        }) {
            Media(p, Modifier.fillMaxSize(), if (app) 15.dp else 8.dp)
            if (p.game) FolderBadge(Modifier.align(Alignment.TopEnd))
        }
        Text(label, Modifier.fillMaxWidth().padding(top = 6.dp), fontSize = 13.sp, color = pkText(), maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
        Text(sizeTxt, fontSize = 12.sp, color = pkMute())
    }
}

/** Picker UI state, owned by the parent screen so it survives going Next -> Back (tab, search, collapsed groups). */
class PkState {
    var tab by mutableIntStateOf(3)
    var q by mutableStateOf("")
    var searching by mutableStateOf(false)
    val collapsed = mutableStateListOf<String>()
}

@Composable fun PickerS(picks: List<Pick>, setPicks: (List<Pick>) -> Unit, next: () -> Unit, close: () -> Unit, ps: PkState = remember { PkState() }) {
    val ctx = LocalContext.current
    DisposableEffect(Unit) { pickerOn = true; onDispose { pickerOn = false } }
    val txt = pkText(); val mt = pkMute(); val strip = pkStrip()
    var tab by ps::tab; var q by ps::q; var searching by ps::searching
    var tick by remember { mutableIntStateOf(0) }
    val collapsed = ps.collapsed
    // Back closes the search box first, then leaves the picker.
    BackHandler(enabled = searching) { searching = false; q = "" }
    val fr = remember { FocusRequester() }
    LaunchedEffect(searching) { if (searching) fr.requestFocus() }
    val t = tick
    // Let the open animation finish before loading thousands of items; otherwise the first frames stutter.
    var settled by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { delay(380); settled = true }
    // Header, tabs and buttons appear first; the grid is composed a couple of frames later so no single frame has to do it all.
    var gridOn by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { withFrameNanos { }; withFrameNanos { }; gridOn = true }
    val ok = tab !in listOf(1, 3, 4) || perms(tab).all { ContextCompat.checkSelfPermission(ctx, it) == PackageManager.PERMISSION_GRANTED }
    val askP = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { tick++ }
    val sys = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { l ->
        setPicks(picks + l.map { u -> val i = Net.info(ctx, u); Pick(u.toString(), u, i.first, i.second, 0) }.filter { n -> picks.none { it.key == n.key } })
    }
    // null = still loading (show the spinner), empty = loaded but nothing there
    // Cached list shows instantly; a fresh load runs after the animation and only changes the screen if something is different.
    // The result is tagged with its tab, so switching tabs can never show the previous tab's list (or "Nothing here yet") while the new one loads.
    val res by produceState<Pair<Int, List<Pick>>?>(null, tab, ok, t, settled) {
        if (!ok || tab == 0) return@produceState
        if (PkCache.lists[tab] == null && !settled) return@produceState
        val old = PkCache.lists[tab]
        val l = withContext(Dispatchers.IO) { val n = load(ctx, tab); if (old != null && old == n) old else n }
        if (l === old) return@produceState
        if (l.isNotEmpty()) PkCache.lists[tab] = l
        value = tab to l
    }
    val loaded: List<Pick>? = if (!ok || tab == 0) emptyList() else (res?.takeIf { it.first == tab }?.second ?: PkCache.lists[tab])
    val items = loaded ?: emptyList()
    val shown = remember(items, q) { items.filter { q.isBlank() || it.name.contains(q, true) } }
    val sel = remember(picks) { picks.mapTo(HashSet()) { it.key } }
    val picksNow by rememberUpdatedState(picks)
    val setNow by rememberUpdatedState(setPicks)
    val toggle = remember { { p: Pick -> val cur = picksNow; setNow(if (cur.any { it.key == p.key }) cur.filter { it.key != p.key } else cur + p) } }
    val allShown = shown.isNotEmpty() && shown.all { it.key in sel }

    Column(Modifier.fillMaxSize()) {
        // Header: back, title (or search field), search
        Row(Modifier.fillMaxWidth().height(56.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(56.dp).bounce(close), Alignment.Center) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = txt) }
            if (searching) TextField(q, { q = it }, Modifier.weight(1f).focusRequester(fr), singleLine = true, placeholder = { Text("Search", color = mt) },
                colors = TextFieldDefaults.colors(focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
                    focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                    focusedTextColor = txt, unfocusedTextColor = txt, cursorColor = PkBlue))
            else Text("Select Files", Modifier.weight(1f).padding(start = 2.dp), fontSize = 20.sp, fontWeight = FontWeight.Medium, color = txt)
            Box(Modifier.size(56.dp).bounce { searching = !searching; if (!searching) q = "" }, Alignment.Center) { Icon(Icons.Filled.Search, "Search", tint = txt) }
        }
        // Tabs: 80dp each, scrollable, blue underline on the selected one
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
            TABS.forEachIndexed { i, l ->
                val sel = tab == i
                val c by animateColorAsState(if (sel) PkBlue else txt.copy(alpha = .8f), spring(stiffness = 400f), label = "tc")
                Box(Modifier.width(80.dp).height(48.dp).bounce { tab = i }, Alignment.Center) {
                    Text(l, fontSize = 16.sp, color = c, fontWeight = if (sel) FontWeight.Medium else FontWeight.Normal)
                    Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(3.dp).background(if (sel) PkBlue else Color.Transparent))
                }
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(txt.copy(alpha = .1f)))

        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                tab == 0 -> Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp)) {
                    Btn("Choose files from storage", PkBlue, Color.White, { sys.launch("*/*") })
                    picks.filter { it.tab == 0 }.forEach { p ->
                        Row(Modifier.fillMaxWidth().bounce { toggle(p) }.padding(vertical = 10.dp)) {
                            Text(p.name, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 14.sp, color = txt)
                            Text(fmt(p.size) + "  ×", fontSize = 12.sp, color = mt)
                        }
                    }
                }
                !ok -> Column(Modifier.fillMaxSize().padding(24.dp), Arrangement.Center, Alignment.CenterHorizontally) {
                    Text("Allow access to your ${TABS[tab].lowercase()} to pick them.", color = mt, fontSize = 14.sp, modifier = Modifier.padding(bottom = 14.dp))
                    Btn("Allow access", PkBlue, Color.White, { askP.launch(perms(tab)) })
                }
                else -> if (!gridOn) Box(Modifier.fillMaxSize())
                else if (loaded == null) Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator(Modifier.size(32.dp), color = PkBlue, strokeWidth = 3.dp) }
                else if (shown.isEmpty()) Box(Modifier.fillMaxSize(), Alignment.Center) { Text(if (q.isBlank()) "Nothing here yet" else "No matches", color = mt, fontSize = 14.sp) }
                else LazyVerticalGrid(GridCells.Fixed(4), Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 64.dp)) {
                    val groups = if (tab == 2) listOf("Game apps" to shown.filter { it.game }, "Apps" to shown.filter { !it.game }) else listOf(TABS[tab] to shown)
                    groups.forEach { (title, list) ->
                        if (list.isNotEmpty()) {
                            item(key = "h:$title", span = { GridItemSpan(maxLineSpan) }) {
                                val all = list.all { it.key in sel }
                                val shut = title in collapsed
                                val rot by animateFloatAsState(if (shut) 180f else 0f, spring(.7f, 300f), label = "chev")
                                Row(Modifier.fillMaxWidth().background(strip).padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Row(Modifier.weight(1f).bounce { if (shut) collapsed.remove(title) else collapsed.add(title) }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Chev(rot, txt); Spacer(Modifier.width(12.dp))
                                        Text("$title (${list.size})", fontSize = 16.sp, color = txt.copy(alpha = .85f))
                                    }
                                    Box(Modifier.size(24.dp).bounce { setPicks(if (all) picks.filter { a -> list.none { it.key == a.key } } else picks + list.filter { p -> picks.none { it.key == p.key } }) }
                                        .clip(CircleShape).background(if (all) PkBlue else Color.Transparent).border(2.dp, if (all) PkBlue else mt, CircleShape), Alignment.Center) {
                                        if (all) Icon(Icons.Filled.Check, "All selected", Modifier.size(14.dp), tint = Color.White)
                                    }
                                }
                            }
                            if (title !in collapsed) items(list, key = { it.key }) { p -> Cell(p, p.key in sel, toggle) }
                        }
                    }
                }
            }
            // Floating count pill: robot + count on the blue half, tap the dark half to select / clear everything shown
            val showPill = ok && tab != 0 && shown.isNotEmpty()
            val ps by animateFloatAsState(if (showPill) 1f else 0f, spring(.6f, 300f), label = "pill")
            if (ps > 0.01f) {
                Row(Modifier.align(Alignment.BottomCenter).padding(bottom = 10.dp)
                    .graphicsLayer { val k = 0.8f + 0.2f * ps; scaleX = k; scaleY = k; alpha = ps.coerceIn(0f, 1f) }
                    .width(228.dp).height(36.dp).shadow(6.dp, RoundedCornerShape(10.dp)).clip(RoundedCornerShape(10.dp))) {
                    Row(Modifier.weight(1f).fillMaxHeight().background(PkBlue), Arrangement.Center, Alignment.CenterVertically) {
                        RobotIcon(Color.White, PkBlue); Spacer(Modifier.width(10.dp))
                        Text("${shown.size}", fontSize = 18.sp, color = Color.White)
                    }
                    Box(Modifier.weight(1f).fillMaxHeight().background(Color(0xFF2A2A2A)).bounce {
                        setPicks(if (allShown) picks.filter { a -> shown.none { it.key == a.key } } else picks + shown.filter { p -> picks.none { it.key == p.key } })
                    }, Alignment.Center) { DownloadIcon(if (allShown) Color.White else PkBlue) }
                }
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(txt.copy(alpha = .1f)))
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Box(Modifier.weight(1f).height(44.dp).clip(RoundedCornerShape(6.dp)).border(1.5.dp, PkBlue, RoundedCornerShape(6.dp)), Alignment.Center) {
                Text("SELECTED(${picks.size})", color = PkBlue, fontSize = 16.sp, fontWeight = FontWeight.Medium)
            }
            Box(Modifier.weight(1f).height(44.dp).bounce {
                if (picks.isEmpty()) ctx.say("Select at least one file")
                else if (!askedAllFiles && wantsAllFiles(picks)) {
                    askedAllFiles = true
                    ctx.say("Allow “All files access” so game data can be included, then tap Next again.")
                    try { ctx.startActivity(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:" + ctx.packageName))) }
                    catch (e: Exception) { try { ctx.startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)) } catch (e2: Exception) { } }
                } else next()
            }
                .clip(RoundedCornerShape(6.dp)).background(PkBlue), Alignment.Center) {
                Text("NEXT", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Medium)
            }
        }
    }
}

/** Two opposite arrows (up on the left, down on the right): sent and received files. */
@Composable fun TransferIcon(c: Color, s: Dp = 24.dp) = Canvas(Modifier.size(s)) {
    val w = size.width; val h = size.height; val sw = w * 0.1f
    fun line(x1: Float, y1: Float, x2: Float, y2: Float) = drawLine(c, Offset(w * x1, h * y1), Offset(w * x2, h * y2), sw, StrokeCap.Round)
    line(.31f, .84f, .31f, .16f); line(.31f, .16f, .13f, .34f); line(.31f, .16f, .49f, .34f)
    line(.69f, .16f, .69f, .84f); line(.69f, .84f, .51f, .66f); line(.69f, .84f, .87f, .66f)
}

@Composable fun FolderIcon(c: Color, s: Dp = 24.dp) = Canvas(Modifier.size(s)) {
    val w = size.width; val h = size.height
    drawRoundRect(c, Offset(w * .08f, h * .16f), CSize(w * .4f, h * .22f), CornerRadius(w * .06f))
    drawRoundRect(c, Offset(w * .08f, h * .27f), CSize(w * .84f, h * .58f), CornerRadius(w * .1f))
}
