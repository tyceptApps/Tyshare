package com.tyshare.friend

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.wifi.WifiManager
import android.provider.Settings
import android.os.Bundle
import androidx.core.content.ContextCompat
import android.content.Intent
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import android.os.Environment
import android.os.StatFs
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.lerp as lerpColor
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.unit.offset as insetBy
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.util.lerp
import kotlin.math.roundToInt
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import java.util.*
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

// Mga kolor sa kinabuhi
val Navy = Color(0xFF161616); val Sky = Color(0xFF2B84D8); val Ink0 = Color.White
@Composable fun dk() = false   // Puti ra, ayaw og dark
@Composable fun bg() = Color.White
@Composable fun card() = Color(0xFFF1F1F3)
@Composable fun ink() = Color(0xFF151515)
val mute = Color(0xFF8E8E93)

// Ang pultahan sa app
class MainActivity : ComponentActivity() {
    private lateinit var st: Store
    private val askNearby = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { st.node.start(); if (st.node.hasPerms() && wantFix) fixNearby() }
    private val enableBt = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { refreshRadios(); st.node.start(); if (wantFix) fixNearby() }
    private var wantFix = false
    /**
     * "Fix and try again": walks through whatever is missing, one tap each.
     * Android doesn't let apps flip Bluetooth silently, but it does show a one-tap "Turn on Bluetooth?" prompt.
     * Wi-Fi and Location can't be switched by apps on new Android, so those open the matching settings panel.
     */
    private fun fixNearby() {
        wantFix = true
        if (!st.node.hasPerms()) { askNearby.launch(nearbyPerms()); return }
        val bt = try { (getSystemService(BLUETOOTH_SERVICE) as BluetoothManager).adapter } catch (e: Exception) { null }
        if (bt != null && !bt.isEnabled) { try { enableBt.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE)); return } catch (e: Exception) { } }
        val wm = applicationContext.getSystemService(WIFI_SERVICE) as? WifiManager
        if (wm != null && !wm.isWifiEnabled) {
            wantFix = false
            try { startActivity(Intent(if (android.os.Build.VERSION.SDK_INT >= 29) Settings.Panel.ACTION_INTERNET_CONNECTIVITY else Settings.ACTION_WIFI_SETTINGS)) } catch (e: Exception) { }
            return
        }
        if (android.os.Build.VERSION.SDK_INT < 31) {
            val lm = getSystemService(LOCATION_SERVICE) as? LocationManager
            if (lm != null && !(if (android.os.Build.VERSION.SDK_INT >= 28) lm.isLocationEnabled else true)) {
                wantFix = false
                try { startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)) } catch (e: Exception) { }
                return
            }
        }
        wantFix = false
        st.node.start()
    }
    /** Asks for the Bluetooth / nearby-devices permissions if needed, then starts finding phones automatically. */
    private fun requestNearby() {
        val need = nearbyPerms().filter { ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED }
        if (need.isEmpty()) st.node.start() else askNearby.launch(need.toTypedArray())
    }
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val clear = android.graphics.Color.TRANSPARENT
        enableEdgeToEdge(statusBarStyle = SystemBarStyle.light(clear, clear), navigationBarStyle = SystemBarStyle.light(clear, clear))
        st = Store(this); st.node = Node(this, st); st.askPerms = { requestNearby() }; st.fix = { fixNearby() }
        // Bantayi ang Bluetooth, bay
        ContextCompat.registerReceiver(this, btWatch, android.content.IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED).apply { addAction(WifiManager.WIFI_STATE_CHANGED_ACTION) }, ContextCompat.RECEIVER_NOT_EXPORTED)
        refreshRadios()
        setContent { App(st) }
    }
    // Ablihi lang, makit-an na ka
    // Naka-on ba o dili?
    private fun refreshRadios() {
        val bt = try { (getSystemService(BLUETOOTH_SERVICE) as BluetoothManager).adapter } catch (e: Exception) { null }
        st.btOff = bt != null && !bt.isEnabled
        val wm = try { applicationContext.getSystemService(WIFI_SERVICE) as? WifiManager } catch (e: Exception) { null }
        st.wifiOff = wm != null && !wm.isWifiEnabled
    }
    private val btWatch = object : android.content.BroadcastReceiver() {
        override fun onReceive(c: android.content.Context, i: Intent) { refreshRadios() }
    }
    override fun onResume() { super.onResume(); refreshRadios() }
    override fun onStart() { super.onStart(); if (st.onb) requestNearby() }
    override fun onStop() { super.onStop(); st.node.pause() }
    override fun onDestroy() { super.onDestroy(); try { unregisterReceiver(btWatch) } catch (e: Exception) { }; st.node.stop() }
}

/** Remembers where each tappable element is on screen, so its sheet can grow out of (and shrink back into) it. */
// Mapa sa mga kahon
class Mo(val reg: MutableMap<String, Rect>)

// Morph na, parang Transformers
@Composable fun Modifier.morph(m: Mo, key: String): Modifier =
    this.onGloballyPositioned { m.reg[key] = it.boundsInWindow() }

/**
 * iOS-style container transform, driven by ONE spring (Animatable, 0 = closed, 1 = open).
 * - The sheet's bounds, corner radius and colour are all derived from that single value, so they can never drift apart.
 * - Content is laid out at full size and only revealed/clipped (never squeezed), so there is no ghost text.
 * - Interruptible: reversing mid-flight keeps the current position and velocity.
 * - Nothing is read during composition while it runs: it only invalidates layout/draw, so the picker grid is not recomposed per frame.
 */
// Ang lawas sa app
@Composable fun Shell(st: Store) {
    val reg = remember { HashMap<String, Rect>() }
    val m = remember { Mo(reg) }
    var sheet by remember { mutableStateOf<Sheet?>(null) }
    var from by remember { mutableStateOf<Rect?>(null) }
    var shell by remember { mutableStateOf(Offset.Zero) }
    val p = remember { Animatable(0f) }
    var live by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val appCtx = LocalContext.current
    // Pa-init una ang litrato
    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(600)
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { warmPicker(appCtx) }
    }
    fun open(s: Sheet) {
        from = (reg["${s.key}:${s.id}"] ?: reg[s.key])?.translate(-shell.x, -shell.y)
        live = false
        sheet = s
        // Hulat, ayaw pagdali kaayo
        // Dati nag-lag, karon smooth
        scope.launch { p.animateTo(1f, spring(0.88f, 320f)) { if (!live && value > .97f) live = true }; live = true }
    }
    fun close() {
        scope.launch {
            p.animateTo(0f, spring(1f, 380f))
            if (p.value <= 0.001f) { sheet = null; live = false }
        }
    }
    Box(Modifier.fillMaxSize().onGloballyPositioned { shell = it.positionInWindow() }) {
        // Walay zoom, walay drama
        Box(Modifier.fillMaxSize()) {
            Main(st, m) { open(it) }
        }
        val s = sheet
        LaunchedEffect(s?.key, st.btOff, st.wifiOff) { if (st.radiosOff && (s?.key == "recv" || s?.key == "send")) st.radioPrompt = true }
        if (s != null) {
            val base = bg()
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val d = LocalDensity.current
                val w = constraints.maxWidth; val h = constraints.maxHeight
                val fr = from ?: Rect(w * .07f, h * .07f, w * .93f, h * .93f)
                val c0 = if (from == null) 28f * d.density else minOf(fr.width, fr.height) / 2f
                val tint0 = when {
                    from == null -> base
                    s.key == "send" && s.id == "files" -> FilesC
                    s.key == "send" -> SendC
                    s.key == "recv" -> HeroInk
                    else -> base
                }
                Box(Modifier
                    .layout { mea, _ ->
                        val q = p.value.coerceIn(0f, 1f)
                        val l = lerp(fr.left, 0f, q); val t = lerp(fr.top, 0f, q)
                        val r = lerp(fr.right, w.toFloat(), q); val b = lerp(fr.bottom, h.toFloat(), q)
                        val pl = mea.measure(Constraints.fixed((r - l).roundToInt().coerceAtLeast(1), (b - t).roundToInt().coerceAtLeast(1)))
                        layout(w, h) { pl.place(l.roundToInt(), t.roundToInt()) }
                    }
                    .graphicsLayer { shape = RoundedCornerShape(lerp(c0, 0f, p.value.coerceIn(0f, 1f))); clip = true }
                    .drawBehind { drawRect(lerpColor(tint0, base, (p.value / .3f).coerceIn(0f, 1f))) },
                    Alignment.Center) {
                    Box(Modifier.requiredSize(with(d) { w.toDp() }, with(d) { h.toDp() })
                        .graphicsLayer { alpha = ((p.value - .04f) / .3f).coerceIn(0f, 1f); compositingStrategy = CompositingStrategy.ModulateAlpha }) {
                        // Balud pud dinhi, parehas
                        if (s.key == "item") Box(Modifier.align(Alignment.BottomCenter)) { Wave() }
                        SheetUI(st, s, m, live) { close() }
                    }
                }
            }
        }
    }
}

/** Soft, wide drop shadow made of stacked translucent rounded rects: looks the same on every Android version (the built-in shadow colours get very faint on many phones). */
// Landong, para pang-gwapo
fun Modifier.softShadow(radius: Dp, color: Color = Color(0xFF0F1D33), spread: Dp = 20.dp, dy: Dp = 6.dp, strength: Float = .26f): Modifier = drawBehind {
    val n = 12
    for (i in 0 until n) {
        val t = (i + 1) / n.toFloat()
        val g = spread.toPx() * t
        drawRoundRect(color.copy(alpha = strength / n * (1.25f - t)), Offset(-g, -g + dy.toPx()),
            androidx.compose.ui.geometry.Size(size.width + 2 * g, size.height + 2 * g), androidx.compose.ui.geometry.CornerRadius(radius.toPx() + g))
    }
}

// Tap, tapos mo-bounce, sus
@Composable fun Modifier.bounce(onClick: () -> Unit): Modifier {
    val src = remember { MutableInteractionSource() }; val p by src.collectIsPressedAsState()
    val dn by animateFloatAsState(if (p) 1f else 0f, spring(.45f, 500f), label = "b")
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    return graphicsLayer { val k = 1f - .06f * dn; scaleX = k; scaleY = k; alpha = (1f - .2f * dn).coerceIn(0f, 1f) }.clickable(src, null) {
        haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
        onClick()
    }
}

/** Source Sans 3: Regular for body text, Bold for every bold weight (SemiBold and up resolve to Bold). */
// Letra nga gwapo kaayo
val AppFont = FontFamily(Font(R.font.sourcesans3_regular, FontWeight.Normal), Font(R.font.sourcesans3_bold, FontWeight.Bold))
fun appTypography(): Typography {
    val t = Typography()
    return t.copy(
        displayLarge = t.displayLarge.copy(fontFamily = AppFont), displayMedium = t.displayMedium.copy(fontFamily = AppFont), displaySmall = t.displaySmall.copy(fontFamily = AppFont),
        headlineLarge = t.headlineLarge.copy(fontFamily = AppFont), headlineMedium = t.headlineMedium.copy(fontFamily = AppFont), headlineSmall = t.headlineSmall.copy(fontFamily = AppFont),
        titleLarge = t.titleLarge.copy(fontFamily = AppFont), titleMedium = t.titleMedium.copy(fontFamily = AppFont), titleSmall = t.titleSmall.copy(fontFamily = AppFont),
        bodyLarge = t.bodyLarge.copy(fontFamily = AppFont), bodyMedium = t.bodyMedium.copy(fontFamily = AppFont), bodySmall = t.bodySmall.copy(fontFamily = AppFont),
        labelLarge = t.labelLarge.copy(fontFamily = AppFont), labelMedium = t.labelMedium.copy(fontFamily = AppFont), labelSmall = t.labelSmall.copy(fontFamily = AppFont))
}

// Dinhi nagsugod ang kabuang
@Composable fun App(st: Store) {
    MaterialTheme(colorScheme = lightColorScheme(primary = Sky), typography = appTypography()) {
        CompositionLocalProvider(LocalContentColor provides ink()) {
            val outer = animateColorAsState(if (pickerOn) pkBg() else bg(), tween(300), label = "outer")
            Box(Modifier.fillMaxSize().drawBehind { drawRect(outer.value) }.systemBarsPadding()) {
                AnimatedContent(st.onb, transitionSpec = { (fadeIn(tween(450, delayMillis = 150)) + scaleIn(tween(450, delayMillis = 150), .94f)) togetherWith fadeOut(tween(150)) }, label = "onb") { done ->
                    if (!done) Onboarding { st.onb = true; st.save(); st.askPerms() } else {
                        Shell(st)
                    }
                }
                st.node.incoming?.let { inc -> AcceptSheet(inc) }
                if (st.radioPrompt && st.radiosOff) RadioDialog(st)
            }
        }
    }
}

// Welcome, bag-o ka diri?
@Composable fun Onboarding(go: () -> Unit) {
    val t = rememberInfiniteTransition(label = "f")
    val y by t.animateFloat(-14f, 14f, infiniteRepeatable(tween(3200, easing = EaseInOut), RepeatMode.Reverse), label = "y")
    Column(Modifier.fillMaxSize().padding(24.dp)) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
            Image(painterResource(R.drawable.onboarding_share), "Two phones sharing files", Modifier.align(Alignment.Center).offset(y = y.dp).fillMaxSize().padding(vertical = 12.dp), contentScale = ContentScale.Fit)
        }
        Text("Send files to\nnearby phones,\nno internet needed.", fontSize = 30.sp, lineHeight = 33.sp, fontWeight = FontWeight.ExtraBold)
        Spacer(Modifier.height(22.dp))
        Btn("Get started", Navy, Color.White, go)
        Text("No account or shared Wi‑Fi needed. Keep Bluetooth and Wi‑Fi on, and phones with Tyshare open find each other automatically.", Modifier.padding(top = 12.dp).fillMaxWidth(), color = mute, fontSize = 12.sp, textAlign = TextAlign.Center)
    }
}

val tabs = listOf("Home", "Transfers", "Name")
val Line = Color(0xFFE7E7EA); val Gold = Color(0xFFFFD27A)
fun gb(b: Long) = "%.1f".format(b / 1073741824.0)
// Puno na ba imong phone?
fun storage(): Pair<Long, Long> = try { val s = StatFs(Environment.getDataDirectory().path); (s.totalBytes - s.availableBytes) to s.totalBytes } catch (e: Exception) { 0L to 1L }

// Bilog nga wala'y katapusan
@Composable fun Ring(f: Float) = Canvas(Modifier.size(22.dp)) {
    val st = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round); val i = 1.5.dp.toPx()
    val sz = androidx.compose.ui.geometry.Size(size.width - i * 2, size.height - i * 2)
    drawArc(Color(0xFFE6E6EA), 0f, 360f, false, Offset(i, i), sz, style = st)
    drawArc(Sky, -90f, 360f * f.coerceIn(0.03f, 1f), false, Offset(i, i), sz, style = st)
}

// Ulohan sa matag grupo
@Composable fun Section(t: String) = Text(t, Modifier.padding(start = 4.dp, top = 24.dp, bottom = 4.dp), color = ink().copy(alpha = .55f), fontSize = 14.sp, fontWeight = FontWeight.Bold)

// Laray sa setting, hapsay
@Composable fun SettingRow(ic: ImageVector, title: String, value: String, on: () -> Unit) =
    Row(Modifier.fillMaxWidth().bounce(on).padding(horizontal = 4.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(ic, null, Modifier.size(26.dp), tint = ink()); Spacer(Modifier.width(22.dp))
        Text(title, Modifier.weight(1f), fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
        Text(value, color = Sky, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 140.dp))
    }

// Papel nga eroplano, Telegram
@Composable fun TelegramIcon(s: Dp = 32.dp) = Canvas(Modifier.size(s)) {
    val w = size.width; val h = size.height
    drawCircle(Color(0xFF2AABEE))
    // Eroplanong papel, gihimo sa kamot
    fun x(v: Float) = v / 32f * w
    fun y(v: Float) = v / 32f * h
    val plane = androidx.compose.ui.graphics.Path().apply {
        moveTo(x(7.2f), y(15.4f)); lineTo(x(24.2f), y(8.6f))
        cubicTo(x(25f), y(8.3f), x(25.7f), y(8.8f), x(25.4f), y(9.9f))
        lineTo(x(22.5f), y(23.4f))
        cubicTo(x(22.3f), y(24.3f), x(21.7f), y(24.5f), x(21f), y(24.1f))
        lineTo(x(16.6f), y(20.8f)); lineTo(x(14.5f), y(22.9f))
        cubicTo(x(14.2f), y(23.2f), x(14f), y(23.4f), x(13.6f), y(23.4f))
        lineTo(x(13.9f), y(18.9f)); lineTo(x(22f), y(11.6f))
        cubicTo(x(22.3f), y(11.3f), x(21.9f), y(11.2f), x(21.5f), y(11.4f))
        lineTo(x(11.6f), y(17.6f)); lineTo(x(7.3f), y(16.3f))
        cubicTo(x(6.4f), y(16f), x(6.4f), y(15.7f), x(7.2f), y(15.4f)); close()
    }
    drawPath(plane, Color.White)
}

// Ang pangunang pahina, bay
@Composable fun Main(st: Store, m: Mo, open: (Sheet) -> Unit) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    BackHandler(enabled = tab != 0) { tab = 0 }
    val ctx = LocalContext.current
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            // Panimalay: ngalan ug mga icon
            Row(Modifier.fillMaxWidth().padding(start = if (tab == 0) 24.dp else 8.dp, end = 12.dp, top = 8.dp).height(52.dp), verticalAlignment = Alignment.CenterVertically) {
                if (tab != 0) {
                    Box(Modifier.size(44.dp).bounce { tab = 0 }, Alignment.Center) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                    Text(tabs[tab], Modifier.weight(1f).padding(start = 4.dp), fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.5).sp)
                } else {
                    Text("Tyshare", Modifier.weight(1f), fontSize = 25.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-1).sp)
                    Box(Modifier.size(44.dp).bounce {
                        try { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://t.me/tycept")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                        catch (e: Exception) { ctx.say("Couldn’t open the link") }
                    }, Alignment.Center) { TelegramIcon(28.dp) }
                    Box(Modifier.size(44.dp).bounce { tab = 1 }, Alignment.Center) { TransferIcon(ink(), 24.dp) }
                    Box(Modifier.size(44.dp).bounce { tab = 2 }, Alignment.Center) { Icon(Icons.Filled.Person, "Device name", Modifier.size(24.dp)) }
                    Box(Modifier.size(44.dp).morph(m, "help:hdr").bounce { open(Sheet("help", "hdr")) }, Alignment.Center) {
                        Box(Modifier.size(24.dp).border(2.dp, ink(), CircleShape), Alignment.Center) { Text("?", fontSize = 13.sp, fontWeight = FontWeight.ExtraBold) }
                    }
                }
            }
            AnimatedContent(tab, Modifier.weight(1f), transitionSpec = {
                val d = if (targetState > initialState) 1 else -1
                (slideInHorizontally(spring(1f, 450f)) { d * it / 5 } + fadeIn(tween(220, delayMillis = 40))) togetherWith
                    (slideOutHorizontally(spring(1f, 450f)) { -d * it / 5 } + fadeOut(tween(110)))
            }, label = "tab") { t ->
                when (t) { 0 -> Home(st, m, open) { tab = it }; 1 -> Xfer(st, m, open); else -> Acct(st) }
            }
        }
    }
}

// Gamay nga litrato, cute
@Composable fun Thumb(n: String, s: Dp = 46.dp, id: String? = null) {
    val ctx = LocalContext.current
    val isApp = n.endsWith(".apk", true) || n.endsWith(".apks", true) || n.endsWith(".xapk", true)
    // Walay icon? Manghulam sa app
    val ic by produceState<androidx.compose.ui.graphics.ImageBitmap?>(if (isApp) AppIcons.forItem(ctx, n, id) else null, n, id) {
        if (isApp && value == null) value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { AppIcons.byLabel(ctx, n) }
    }
    val icon = ic
    if (icon != null) { Image(icon, null, Modifier.size(s).clip(RoundedCornerShape(14.dp))); return }
    val g = listOf(0xFFFF4D6D to 0xFF3A2A8C, 0xFFFFB36B to 0xFF6BB6FF, 0xFFFFD23F to 0xFFE8602C, 0xFFFF9A76 to 0xFF4FB286, 0xFF2A7DE1 to 0xFF0B2A5B)[(n.hashCode() and 0x7fffffff) % 5]
    Box(Modifier.size(s).clip(RoundedCornerShape(14.dp)).background(Brush.linearGradient(listOf(Color(g.first), Color(g.second)))), Alignment.Center) {
        Text(n.firstOrNull()?.uppercase() ?: "F", color = Color.White, fontWeight = FontWeight.ExtraBold)
    }
}

// Laray sa matag file
@Composable fun ItemRow(i: Item, mod: Modifier = Modifier, onClick: () -> Unit) = Row(mod.fillMaxWidth().bounce(onClick).padding(horizontal = 4.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
    Thumb(i.name, id = i.id); Spacer(Modifier.width(16.dp))
    Column(Modifier.weight(1f)) {
        Text(i.name, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(i.from, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = when (i.from) { "Sent" -> Sky; "Received" -> Color(0xFF12B886); else -> mute })
    }
    Spacer(Modifier.width(10.dp))
    Text(if (i.kind == "file") fmt(i.size) else i.kind, color = Sky, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
}

// Pahina nga blangko, pun-a
@Composable fun Page(content: @Composable ColumnScope.() -> Unit) = Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp, 6.dp, 20.dp, 120.dp), content = content)

// Walay sulod, tinuod gyud
@Composable fun Empty(t: String) = Text(t, Modifier.padding(horizontal = 4.dp, vertical = 14.dp), color = mute, fontSize = 13.sp)

// Lingin nga buton, pindota
@Composable fun Round(label: String, mod: Modifier, on: () -> Unit, icon: @Composable () -> Unit) =
    Column(Modifier.bounce(on), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(62.dp).then(mod).clip(CircleShape).background(Sky), Alignment.Center) { icon() }
        Text(label, Modifier.padding(top = 8.dp), fontSize = 14.sp)
    }

// Himan sa mga buluhaton
@Composable fun Tool(label: String, c1: Color, c2: Color, on: () -> Unit, mod: Modifier = Modifier, icon: @Composable () -> Unit) =
    Column(Modifier.bounce(on), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(mod.size(40.dp).clip(RoundedCornerShape(12.dp)).background(Brush.linearGradient(listOf(c1, c2))), Alignment.Center) { icon() }
        Text(label, Modifier.padding(top = 6.dp), fontSize = 12.sp)
    }

val HeroInk = Color(0xFF0F1D33); val Aqua = Color(0xFF7FD6FF)
val SendC = Color(0xFF1F6FBF); val FilesC = Color(0xFF0E8F9B)

/** Round action button inside two thin halo rings (a nearby-signal look). The morph source is the inner circle. */
// Dagkong buton, ayaw og hadlok
@Composable private fun ActBtn(label: String, c: Color, mod: Modifier, on: () -> Unit, icon: @Composable () -> Unit) =
    Column(Modifier.bounce(on), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(96.dp), Alignment.Center) {
            Canvas(Modifier.matchParentSize()) {
                drawCircle(c.copy(alpha = .14f), 46.dp.toPx(), style = Stroke(2.dp.toPx()))
                drawCircle(c.copy(alpha = .28f), 39.dp.toPx(), style = Stroke(2.dp.toPx()))
            }
            Box(Modifier.size(66.dp).then(mod).clip(CircleShape).background(c), Alignment.Center) { icon() }
        }
        Text(label, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
    }

// Singsing sa gigamit nga storage
@Composable private fun UsageRing(f: Float) = Box(Modifier.size(60.dp), Alignment.Center) {
    Canvas(Modifier.matchParentSize()) {
        val w = 6.dp.toPx(); val i = w / 2
        drawCircle(Color(0xFFD8EAFA), size.minDimension / 2 - i, style = Stroke(w))
        drawArc(SendC, -90f, 360f * f.coerceIn(0.02f, 1f), false, Offset(i, i), androidx.compose.ui.geometry.Size(size.width - w, size.height - w), style = Stroke(w, cap = StrokeCap.Round))
    }
    Text("${(f * 100).roundToInt()}%", fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
}

/** Layered wave across the bottom, with radar arcs in the front layer. */
// Balud nga dili basa
@Composable private fun Wave() = Box(Modifier.fillMaxWidth().height(190.dp)) {
    Canvas(Modifier.matchParentSize()) {
        val sx = size.width / 390f; val sy = size.height / 190f
        fun wave(y0: Float, a: FloatArray) = androidx.compose.ui.graphics.Path().apply {
            moveTo(0f, y0 * sy)
            cubicTo(a[0] * sx, a[1] * sy, a[2] * sx, a[3] * sy, a[4] * sx, a[5] * sy)
            cubicTo(a[6] * sx, a[7] * sy, a[8] * sx, a[9] * sy, 390f * sx, a[10] * sy)
            lineTo(390f * sx, 190f * sy); lineTo(0f, 190f * sy); close()
        }
        drawPath(wave(60f, floatArrayOf(80f, 20f, 150f, 20f, 220f, 55f, 290f, 90f, 340f, 85f, 40f)), Color(0xFFDCEEFB))
        drawPath(wave(95f, floatArrayOf(70f, 60f, 140f, 60f, 210f, 90f, 280f, 120f, 330f, 120f, 80f)), Color(0xFFA9DAF7))
        val front = wave(125f, floatArrayOf(80f, 95f, 160f, 95f, 230f, 120f, 300f, 145f, 340f, 140f, 112f))
        drawPath(front, HeroInk)
        clipPath(front) {
            listOf(50f to .5f, 90f to .38f, 130f to .28f, 170f to .2f, 210f to .12f).forEach { (r, a) ->
                drawCircle(Aqua.copy(alpha = a), r * sx, Offset(195f * sx, 190f * sy), style = Stroke(1.5.dp.toPx()))
            }
        }
    }
    Text("Send files to nearby phones", Modifier.align(Alignment.BottomCenter).padding(bottom = 14.dp), color = Color.White.copy(alpha = .78f), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
}

// Balay, matam-is nga balay
@Composable fun Home(st: Store, m: Mo, open: (Sheet) -> Unit, goTab: (Int) -> Unit) {
    val sto = remember { storage() }
    val frac = (sto.first.toFloat() / sto.second).coerceIn(0f, 1f)
    val x = st.xfer
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val minH = maxHeight
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            Column(Modifier.fillMaxWidth().heightIn(min = minH)) {
                Column(Modifier.padding(horizontal = 20.dp)) {
                    Spacer(Modifier.height(12.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        ActBtn("Send", SendC, Modifier.morph(m, "send"), { open(Sheet("send")) }) { Icon(Icons.AutoMirrored.Filled.Send, "Send", Modifier.size(28.dp), tint = Color.White) }
                        ActBtn("Receive", HeroInk, Modifier.morph(m, "recv"), { open(Sheet("recv")) }) { DownloadIcon(Color.White, 30.dp) }
                        ActBtn("Files", FilesC, Modifier.morph(m, "send:files"), { open(Sheet("send", "files")) }) { FolderIcon(Color.White, 28.dp) }
                    }
                    Spacer(Modifier.height(26.dp))
                    // Bodega, tan-awa kung puno
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(TxPanel).padding(18.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Storage", Modifier.weight(1f), fontSize = 13.sp, fontWeight = FontWeight.Bold, color = TxMute)
                            Text("${(frac * 100).roundToInt()}% used", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = SendC)
                        }
                        Text("${gb(sto.second - sto.first)} GB free", Modifier.padding(top = 4.dp), fontSize = 26.sp, fontWeight = FontWeight.ExtraBold, color = TxInk)
                        Box(Modifier.padding(top = 12.dp).fillMaxWidth().height(10.dp).clip(CircleShape).background(Color(0xFFD8EAFA))) {
                            Box(Modifier.fillMaxWidth(frac.coerceIn(0.02f, 1f)).fillMaxHeight().clip(CircleShape).background(Brush.horizontalGradient(listOf(Color(0xFF4C9BEA), SendC))))
                        }
                        Text("${gb(sto.first)} GB used of ${gb(sto.second)} GB", Modifier.padding(top = 8.dp), fontSize = 12.sp, color = TxMute)
                    }
                    if (x != null) {
                        Spacer(Modifier.height(16.dp))
                        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(card()).padding(16.dp)) {
                            Text(x.second, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                            LinearProgressIndicator({ x.first }, Modifier.fillMaxWidth().padding(top = 10.dp).height(6.dp).clip(CircleShape), color = Sky)
                        }
                    }
                    Text("Recent", Modifier.padding(start = 4.dp, top = 26.dp, bottom = 6.dp), fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, color = TxInk)
                    val l = st.items.sortedByDescending { it.t }.take(6)
                    if (l.isEmpty()) Empty("Nothing sent or received yet. Tap Send to share your first file.")
                    l.forEach { i -> ItemRow(i, Modifier.morph(m, "item:${i.id}")) { open(Sheet("item", i.id)) } }
                }
                Spacer(Modifier.weight(1f).heightIn(min = 28.dp))
                Wave()
            }
        }
    }
}

// Tanang gipadala ug nadawat
@Composable fun Xfer(st: Store, m: Mo, open: (Sheet) -> Unit) = Page {
    val l = st.items.filter { it.from != "Tyshare" }.sortedByDescending { it.t }
    Section("Transfers")
    if (l.isEmpty()) Empty("Your sent and received files show up here.")
    l.forEach { i -> ItemRow(i, Modifier.morph(m, "item:${i.id}")) { open(Sheet("item", i.id)) } }
}

// Imong ngalan, ayaw ibaligya
@Composable fun Acct(st: Store) = Page {
    Section("Name")
    OutlinedTextField(st.name, { st.name = it.take(24); st.save() }, Modifier.fillMaxWidth(), label = { Text("Your name (shown to nearby devices)") }, singleLine = true, shape = RoundedCornerShape(16.dp))
    if (st.name != st.defaultName) Text("Use device name (${st.defaultName})", Modifier.padding(top = 8.dp).bounce { st.name = st.defaultName; st.save() }.padding(4.dp), color = Sky, fontWeight = FontWeight.Bold, fontSize = 14.sp)
    Text("Nearby devices see this name when you send or receive. Everything is free and stays between your devices.", Modifier.padding(start = 4.dp, top = 12.dp), color = mute, fontSize = 13.sp)
    Section("Storage")
    SettingRow(Icons.Filled.Star, "Tyshare files", fmt(st.used())) {}
    SettingRow(Icons.Filled.Info, "Items", "${st.items.size}") {}
}

// Usa ka lakang sa tabang
@Composable fun HelpStep(title: String, body: String) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 9.dp)) {
        Text(title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        Text(body, Modifier.padding(top = 2.dp), fontSize = 14.sp, color = mute)
    }
}

// Tabang! Nawala ko, bay
@Composable fun HelpTab() = Page {
    Section("How Tyshare works")
    Text("Tyshare sends files directly between nearby phones. You don’t need an account, internet or a shared Wi‑Fi network, just Bluetooth and Wi‑Fi turned on.", Modifier.padding(horizontal = 4.dp, vertical = 4.dp), fontSize = 15.sp)
    Section("Sending files")
    HelpStep("Open Tyshare on both phones", "The other phone must have Tyshare open so it can be found.")
    HelpStep("Tap Send and pick your files", "Choose one or more files, then continue.")
    HelpStep("Tap the other device", "Nearby phones appear on the radar. Tap one to start sending.")
    HelpStep("Wait for them to accept", "The other phone gets a prompt. Once they tap Accept, the transfer starts.")
    Section("Receiving files")
    HelpStep("Keep Tyshare open", "Tap Receive to see the ready screen. Your phone is visible to nearby devices while the app is open.")
    HelpStep("Accept the prompt", "When someone sends you files, tap Accept. You can also Decline.")
    HelpStep("Find your files", "Open the Transfers tab, tap a file, then choose Save to device.")
    Section("Troubleshooting")
    Text("No devices showing up?\nAllow the Nearby devices / Bluetooth permission and turn on Bluetooth, Wi‑Fi and (on older Android) Location on both phones. Tap “Fix and try again” on the Send or Receive screen and it will walk you through whatever is missing.", Modifier.padding(horizontal = 4.dp, vertical = 4.dp), fontSize = 14.sp, color = mute)
    Text("Transfer stopped?\nKeep the phones close together and keep Tyshare open on both until it finishes.", Modifier.padding(horizontal = 4.dp, vertical = 12.dp), fontSize = 14.sp, color = mute)
    Text("Need more help? Tap the Telegram icon at the top.", Modifier.padding(horizontal = 4.dp, vertical = 4.dp), fontSize = 14.sp, color = mute)
}

// Ang sheet nga mo-slide
@Composable fun SheetUI(st: Store, s: Sheet, m: Mo, live: Boolean, close: () -> Unit) {
    var picks by remember { mutableStateOf<List<Pick>>(emptyList()) }
    var ready by remember { mutableStateOf(false) }
    var target by remember { mutableStateOf<Peer?>(null) }
    val pk = remember { PkState().also { if (s.key == "send" && s.id == "files") it.tab = 0 } }
    // Usa-usa ra, ayaw og lukso
    // Back lang, ayaw og kabalaka
    val stepBack = s.key == "send" && ready && target == null
    val back: () -> Unit = { if (stepBack) { ready = false } else { close() } }
    BackHandler(onBack = back)
    val picking = s.key == "send" && !ready
    val title = mapOf("send" to "Send", "recv" to "Receive", "help" to "Help")[s.key] ?: "Details"
    val sbg = animateColorAsState(if (picking) pkBg() else bg(), tween(260), label = "sbg")
    val pad = animateDpAsState(if (picking) 0.dp else 16.dp, tween(260), label = "spad")
    // Ayaw na paghulat, gutom
    val bodyA = animateFloatAsState(if (live || s.key != "send") 1f else 0f, tween(200), label = "body")
    Column(Modifier.fillMaxSize().drawBehind { if (s.key == "send") drawRect(sbg.value) }.layout { mea, c ->
        val pp = pad.value.roundToPx()
        val pl = mea.measure(c.insetBy(-2 * pp, -2 * pp))
        layout(pl.width + 2 * pp, pl.height + 2 * pp) { pl.place(pp, pp) }
    }) {
        AnimatedVisibility(!picking, enter = fadeIn(tween(220)) + expandVertically(spring(1f, 400f)), exit = fadeOut(tween(120)) + shrinkVertically(spring(1f, 400f))) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(40.dp).bounce(back).clip(CircleShape).background(card()), Alignment.Center) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                    Text(title, Modifier.weight(1f), textAlign = TextAlign.Center, fontWeight = FontWeight.Bold); Spacer(Modifier.width(40.dp))
                }
                Spacer(Modifier.height(12.dp))
            }
        }
        Box(Modifier.weight(1f).graphicsLayer { alpha = bodyA.value; compositingStrategy = CompositingStrategy.ModulateAlpha }) {
            if (!live && s.key == "send") Unit
            else if (s.key == "send") SendS(st, picks, { picks = it }, ready, { ready = true }, close, target, { target = it }, pk, { target = null; ready = false; picks = emptyList() })
            else if (s.key == "help") HelpTab()
            else Column(Modifier.verticalScroll(rememberScrollState())) { when (s.key) { "recv" -> RecvS(st, close); else -> ItemS(st, s.id, close) } }
        }
    }
}

// Buton, pindota kung kaya
@Composable fun Btn(t: String, c: Color = Navy, f: Color = Color.White, on: () -> Unit, en: Boolean = true) =
    Box(Modifier.fillMaxWidth().height(50.dp).graphicsLayer { alpha = if (en) 1f else .4f }.then(if (en) Modifier.bounce(on) else Modifier).clip(RoundedCornerShape(25.dp)).background(c), Alignment.Center) {
        Text(t, fontWeight = FontWeight.Bold, color = f)
    }

/** Nearby phones as a floating avatar on the radar. Pops in when found, bobs gently, taps like a button. */
// Bula sa kauban, pop!
@Composable private fun PeerBubble(p: Peer, n: Int, cnt: Int, onPick: ((Peer) -> Unit)?) {
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    val sc by animateFloatAsState(if (shown) 1f else 0f, spring(.5f, 280f), label = "pop")
    val bob by rememberInfiniteTransition(label = "bob").animateFloat(-3f, 3f, infiniteRepeatable(tween(1800 + n * 300, easing = EaseInOut), RepeatMode.Reverse), label = "bob")
    val jitter = ((p.id.hashCode() and 0x7fffffff) % 21 - 10) * PI / 180
    val a = 2 * PI * n / maxOf(cnt, 1) - PI / 2 + jitter
    val r = if (n % 2 == 0) 104 else 134
    Column(Modifier.offset((r * cos(a)).dp, (r * sin(a)).dp).graphicsLayer { scaleX = sc; scaleY = sc; translationY = bob.dp.toPx() }
        .then(if (onPick != null) Modifier.bounce { onPick(p) } else Modifier), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(54.dp).shadow(6.dp, CircleShape).clip(CircleShape).background(Color.White), Alignment.Center) {
            Text(p.alias.take(1).uppercase(), fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, color = TxBlue)
        }
        Text(p.alias, Modifier.padding(top = 4.dp).clip(CircleShape).background(Color.White.copy(alpha = .9f)).padding(horizontal = 8.dp, vertical = 2.dp).widthIn(max = 90.dp),
            fontSize = 11.sp, fontWeight = FontWeight.Bold, color = TxInk, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Radar: dashed orbits, a slow ping and a rotating sweep, you in the middle, nearby phones floating around you. */
// Radar, pangita og higala
@Composable fun Radar(label: String, peers: List<Peer>, onPick: ((Peer) -> Unit)?, ht: Dp = 330.dp) {
    val t = rememberInfiniteTransition(label = "r")
    val k by t.animateFloat(0f, 1f, infiniteRepeatable(tween(3000, easing = LinearEasing)), label = "k")
    val sw by t.animateFloat(0f, 360f, infiniteRepeatable(tween(4200, easing = LinearEasing)), label = "sw")
    Box(Modifier.fillMaxWidth().height(ht), Alignment.Center) {
        Spacer(Modifier.fillMaxSize().drawWithCache {
            val c = Offset(size.width / 2f, size.height / 2f); val maxR = minOf(size.width, size.height) / 2f
            val ring = Stroke(1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 8.dp.toPx())))
            val sweep = Brush.sweepGradient(0f to Color.Transparent, .78f to Color.Transparent, 1f to Sky.copy(alpha = .38f), center = c)
            val lw = 2.dp.toPx()
            onDrawBehind {
                drawCircle(Sky.copy(alpha = .3f), maxR * .36f, c, style = ring)
                drawCircle(Sky.copy(alpha = .3f), maxR * .64f, c, style = ring)
                drawCircle(Sky.copy(alpha = .3f), maxR * .92f, c, style = ring)
                drawCircle(Sky.copy(alpha = .22f * (1 - k)), maxR * (.2f + .72f * k), c)
                rotate(sw, c) {
                    drawCircle(sweep, maxR * .92f, c)
                    drawLine(Sky.copy(alpha = .7f), c, Offset(c.x + maxR * .92f, c.y), lw, StrokeCap.Round)
                }
            }
        })
        Box(Modifier.size(72.dp).shadow(8.dp, CircleShape).clip(CircleShape).background(Color.White).padding(4.dp).clip(CircleShape).background(TxBlue), Alignment.Center) {
            Text(label.take(1).uppercase(), color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 26.sp)
        }
        peers.forEachIndexed { n, p -> key(p.id) { PeerBubble(p, n, peers.size, onPick) } }
    }
}

val IosBlue = Color(0xFF007AFF); val IosFill = Color(0xFFF2F2F7); val IosSep = Color(0xFFC6C6C8); val IosGray = Color(0xFF8E8E93)

private val TxDeep = Color(0xFF1B5FB8)
private val TxLight = Color(0xFF4A9DEB)
private val TxBlue = Color(0xFF1F6FC0)
private val TxPanel = Color(0xFFF3F6FB)
private val TxInk = Color(0xFF14233D)
private val TxMute = Color(0xFF5B6880)

/** Soft tinted tile with the file's extension, so every row is recognisable at a glance. */
// Unsa kining klase nga file?
private fun kindOf(n: String): Triple<String, Color, Color> {
    val e = n.substringAfterLast('.', "").lowercase()
    val (fg, bg) = when (e) {
        "apk", "apks", "xapk" -> Color(0xFF0F6B6B) to Color(0xFFD9F0EF)
        "mp4", "mkv", "mov", "avi", "webm", "3gp" -> Color(0xFF6B3FD0) to Color(0xFFECE5FB)
        "jpg", "jpeg", "png", "gif", "webp", "heic" -> Color(0xFF0B6E8A) to Color(0xFFD8EEF6)
        "mp3", "m4a", "wav", "flac", "ogg", "aac" -> Color(0xFFB4540F) to Color(0xFFFCE6D6)
        "pdf", "doc", "docx", "txt", "xls", "xlsx", "ppt", "pptx" -> Color(0xFFC0262D) to Color(0xFFFCE1E2)
        "zip", "rar", "7z" -> Color(0xFF8A6200) to Color(0xFFFBEFCB)
        else -> Color(0xFF4A5568) to Color(0xFFE6EAF0)
    }
    return Triple(if (e.isEmpty()) "FILE" else e.take(4).uppercase(), fg, bg)
}

// Numero ug yunit, simple
@Composable private fun Stat(value: String, unit: String, label: String) = Row(verticalAlignment = Alignment.CenterVertically) {
    Text(value, fontSize = 36.sp, fontWeight = FontWeight.ExtraBold, color = Color.White, maxLines = 1)
    Spacer(Modifier.width(6.dp))
    Column {
        Text(unit, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1)
        Text(label, fontSize = 12.sp, color = Color.White, maxLines = 1)
    }
}

// Tile sa file, gwapo
@Composable private fun FileTile(name: String) {
    val (tag, fg, bg) = kindOf(name)
    val ctx = LocalContext.current
    val ic = if (tag == "APK" || tag == "APKS" || tag == "XAPK") remember(name) { AppIcons.forName(ctx, name) } else null
    if (ic != null) { Image(ic, null, Modifier.size(44.dp).clip(RoundedCornerShape(13.dp))); return }
    Box(Modifier.size(44.dp).clip(RoundedCornerShape(13.dp)).background(bg), Alignment.Center) {
        Text(tag, fontSize = if (tag.length > 3) 10.sp else 12.sp, fontWeight = FontWeight.ExtraBold, color = fg, maxLines = 1)
    }
}

/**
 * Live transfer screen, soft-card style:
 *  1. a blue banner that fills as the transfer goes, with MB sent and seconds left,
 *  2. "<device> is online" with the live speed,
 *  3. the files as white cards: finished ones get a blue check, the running one its own progress bar and percent, the rest a queue marker.
 * Only the files around the current one are drawn, so a transfer with thousands of files stays smooth.
 */
// Naglupad ang mga file
@Composable fun TransferView(st: Store, sending: Boolean, peerName: String? = null, complete: Boolean = false) {
    val view = androidx.compose.ui.platform.LocalView.current
    DisposableEffect(Unit) { view.keepScreenOn = true; onDispose { view.keepScreenOn = false } }   // Ayaw og tulog, bay
    val tx = st.tx
    val files = st.plan
    val total = (tx?.total ?: files.sumOf { it.second }).coerceAtLeast(1L)
    val sent = if (complete) total else tx?.sent ?: 0L
    val left = if (complete) 0L else if (tx != null && tx.bps > 0) ((total - sent) / tx.bps).coerceAtLeast(0L) else -1L
    val f by animateFloatAsState((sent.toFloat() / total).coerceIn(0f, 1f), tween(250), label = "banner")
    val peer = tx?.peer ?: peerName ?: "device"
    val sp = fmt(sent).split(" ")
    val bannerShape = RoundedCornerShape(24.dp)
    val cardShape = RoundedCornerShape(18.dp)

    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(TxPanel).padding(14.dp)) {
        // Una: ang banner, gwapo
        Box(Modifier.fillMaxWidth().height(88.dp).shadow(6.dp, bannerShape).clip(bannerShape).background(TxDeep)) {
            Box(Modifier.fillMaxSize().drawBehind {
                val w = (size.width * f).coerceAtLeast(0f)
                if (w > 0f) drawRect(Brush.horizontalGradient(listOf(Sky, TxLight), 0f, maxOf(w, 1f)), size = androidx.compose.ui.geometry.Size(w, size.height))
            })
            Row(Modifier.fillMaxSize().padding(horizontal = 24.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { Stat(sp[0], sp.getOrElse(1) { "B" }, if (sending) "Sent" else "Received") }
                Box(Modifier.width(1.dp).height(36.dp).background(Color.White.copy(alpha = .35f)))
                Box(Modifier.weight(1f), Alignment.CenterEnd) {
                    when {
                        left < 0 -> Stat("–", "", "Left")
                        left >= 90 -> Stat("${(left + 30) / 60}", "min", "Left")
                        else -> Stat("$left", "s", "Left")
                    }
                }
            }
        }
        // Ikaduha: unsa'y online karon
        Row(Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 18.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
            Text(if (complete) (if (sending) "Sent to $peer" else "Received from $peer") else if (tx != null) "$peer is online" else (st.xfer?.second ?: "Connecting to $peer"), fontSize = 13.sp, color = TxMute, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
            if (!complete && tx != null && tx.bps > 0) {
                Spacer(Modifier.width(10.dp))
                Text("${fmt(tx.bps)}/s", Modifier.clip(CircleShape).background(Color(0xFFE3EEFB)).padding(horizontal = 10.dp, vertical = 3.dp), fontSize = 12.sp, fontWeight = FontWeight.Bold, color = TxBlue)
            }
        }
        if (files.isNotEmpty()) {
            var acc = 0L
            val starts = LongArray(files.size) { val s = acc; acc += files[it].second; s }
            val doneCount = files.indices.count { sent >= starts[it] + files[it].second && sent > 0 }
            val first = doneCount.coerceAtMost(files.size - 1)
            val from = (first - 1).coerceAtLeast(0)
            val to = minOf(files.size, from + 14)
            // Ikatulo: ang magpadala ug cards
            Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(26.dp).clip(CircleShape).background(TxBlue), Alignment.Center) {
                    Text((if (sending) st.name else peer).take(1).uppercase(), fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.White)
                }
                Spacer(Modifier.width(8.dp))
                Text(if (sending) "Your phone" else peer, Modifier.weight(1f), fontSize = 13.sp, fontWeight = FontWeight.Bold, color = TxMute, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("$doneCount of ${files.size} done", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = TxBlue)
            }
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                for (n in from until to) {
                    val fl = files[n]
                    val done = sent > 0 && sent >= starts[n] + fl.second
                    val fr = if (fl.second <= 0) 0f else ((sent - starts[n]).toFloat() / fl.second).coerceIn(0f, 1f)
                    val active = !done && fr > 0f
                    Row(Modifier.fillMaxWidth().shadow(2.dp, cardShape).clip(cardShape).background(Color.White).padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        FileTile(fl.first)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(fl.first.substringAfterLast('/'), fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, color = if (done || active) TxInk else TxInk.copy(alpha = .7f))
                            if (active) {
                                Text("${fmt((sent - starts[n]).coerceAtLeast(0))} / ${fmt(fl.second)}", fontSize = 12.sp, color = TxMute)
                                LinearProgressIndicator({ fr }, Modifier.fillMaxWidth().padding(top = 8.dp).height(5.dp).clip(CircleShape), color = Sky, trackColor = Color(0xFFE3E8F1))
                            } else Text(fmt(fl.second), fontSize = 12.sp, color = TxMute)
                        }
                        Spacer(Modifier.width(10.dp))
                        when {
                            done -> Box(Modifier.size(24.dp).clip(CircleShape).background(TxBlue), Alignment.Center) { Icon(Icons.Filled.Check, "Done", Modifier.size(15.dp), tint = Color.White) }
                            active -> Text("${(fr * 100).toInt()}%", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = TxBlue)
                            else -> Box(Modifier.size(24.dp).clip(CircleShape).background(Color(0xFFEEF1F6)), Alignment.Center) { Box(Modifier.size(10.dp).border(2.dp, TxMute, CircleShape)) }
                        }
                    }
                }
                if (to < files.size) Text("+ ${files.size - to} more in the queue", Modifier.fillMaxWidth().padding(top = 2.dp), textAlign = TextAlign.Center, fontSize = 12.sp, color = TxMute)
            }
        }
    }
}

// Pagpadala, hinay-hinay lang, bay
@Composable fun SendS(st: Store, picks: List<Pick>, setPicks: (List<Pick>) -> Unit, ready: Boolean, go: () -> Unit, close: () -> Unit, target: Peer?, setTarget: (Peer?) -> Unit, pk: PkState, again: () -> Unit) {
    val ctx = LocalContext.current
    var status by remember { mutableStateOf("") }
    var finished by remember { mutableStateOf(false) }
    var scanTag by remember { mutableStateOf("") }
    // Scan lang, ayaw og huna-huna
    val scan: () -> Unit = {
        try {
            com.google.mlkit.vision.codescanner.GmsBarcodeScanning.getClient(ctx).startScan()
                .addOnSuccessListener { b -> val v = b.rawValue ?: ""; if (v.startsWith("tyshare:")) scanTag = v.removePrefix("tyshare:") else ctx.say("That isn’t a Tyshare QR code") }
                .addOnFailureListener { e -> ctx.say("Couldn’t scan: ${e.message}") }
        } catch (e: Exception) { ctx.say("Scanner isn’t available on this phone") }
    }
    LaunchedEffect(target) {
        val p = target ?: return@LaunchedEffect
        status = "Preparing files…"
        st.tx = null
        val ex = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { expandPicks(ctx, picks) }
        val infos = ex.infos
        st.plan = infos
        val e = try { st.node.send(ex.uris, infos, p) { f, l -> st.xfer = f to l; status = l } } finally { ex.temp.forEach { it.delete() } }
        st.xfer = null
        if (e == null) { infos.forEach { val nid = UUID.randomUUID().toString(); AppIcons.saveFor(ctx, nid, it.first); st.add(Item(nid, it.first.substringAfterLast('/'), it.second, "file", "Sent", System.currentTimeMillis())) }; finished = true } else { ctx.say(e); status = e; setTarget(null) }
    }
    DisposableEffect(Unit) { onDispose { if (st.xfer?.second?.startsWith("Receiving") != true) st.xfer = null } }
    // Radar lang, wala'y stalker
    DisposableEffect(ready) { if (ready) st.node.discover(true); onDispose { if (ready) st.node.discover(false) } }
    // Usa, duha, tulo, lakaw!
    val stage = if (!ready) 0 else if (target == null) 1 else 2
    AnimatedContent(stage, Modifier.fillMaxSize(), transitionSpec = {
        val fwd = targetState > initialState
        (slideInHorizontally(spring(1f, 380f)) { if (fwd) it / 4 else -it / 4 } + fadeIn(tween(240, delayMillis = 50))) togetherWith
            (slideOutHorizontally(spring(1f, 380f)) { if (fwd) -it / 4 else it / 4 } + fadeOut(tween(130)))
    }, label = "send") { sg ->
    if (sg == 0) { PickerS(picks, setPicks, go, close, pk) } else {
    val peers = st.node.peers.values.sortedBy { it.alias }
    val pickPeer: ((Peer) -> Unit)? = if (target == null) ({ p: Peer -> setTarget(p) }) else null
    val match = if (scanTag.isNotEmpty()) peers.firstOrNull { it.tag == scanTag } else null
    LaunchedEffect(match?.id) { if (match != null && target == null) { scanTag = ""; setTarget(match) } }
    Box(Modifier.fillMaxSize()) {
    Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = if (sg == 1) 104.dp else 0.dp)) {
        if (sg == 2) {
            TransferView(st, true, target?.alias, finished)
            if (finished) {
                Spacer(Modifier.height(16.dp))
                Btn("Send more", Sky, Color.White, { finished = false; again() })
                Spacer(Modifier.height(10.dp))
                Btn("Done", card(), ink(), { close() })
            }
        } else {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                // Mga file, hugpong-hugpong
                val shown = picks.take(3)
                Box(Modifier.fillMaxWidth().height(110.dp), Alignment.Center) {
                    shown.indices.reversed().forEach { n ->
                        val k = n - (shown.size - 1) / 2f
                        Box(Modifier.offset(x = (k * 30f).dp).graphicsLayer { rotationZ = k * 9f }.size(70.dp).shadow(8.dp, RoundedCornerShape(19.dp)).clip(RoundedCornerShape(19.dp)).background(Color.White).padding(3.dp)) { Media(shown[n], Modifier.fillMaxSize(), 16.dp) }
                    }
                }
                Text("${picks.size} file${if (picks.size == 1) "" else "s"} · ${fmt(picks.sumOf { it.size })}", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = TxInk)
                Text("Choose a phone to send to", fontSize = 13.sp, color = TxMute)
                Spacer(Modifier.height(28.dp))
                val pulse by rememberInfiniteTransition(label = "dot").animateFloat(0.3f, 1f, infiniteRepeatable(tween(800), RepeatMode.Reverse), label = "d")
                Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Nearby phones", Modifier.weight(1f), fontSize = 16.sp, fontWeight = FontWeight.Bold, color = TxInk)
                    Box(Modifier.size(8.dp).graphicsLayer { alpha = pulse }.clip(CircleShape).background(TxBlue))
                    Spacer(Modifier.width(6.dp))
                    Text(if (peers.isEmpty()) "Searching" else "${peers.size} found", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = TxBlue)
                }
                Spacer(Modifier.height(18.dp))
                if (peers.isEmpty()) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) { repeat(3) { PhoneSkeleton(it) } }
                    Text("Open Tyshare on the other phone and keep Bluetooth and Wi‑Fi on.", Modifier.padding(top = 20.dp, start = 24.dp, end = 24.dp), fontSize = 13.sp, color = TxMute, textAlign = TextAlign.Center)
                } else peers.chunked(3).forEach { row ->
                    Row(Modifier.fillMaxWidth().padding(bottom = 18.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                        row.forEach { PhoneTile(it, pickPeer) }
                        repeat(3 - row.size) { Spacer(Modifier.width(86.dp)) }
                    }
                }
                if (st.node.status.isNotEmpty() && !st.radiosOff) {
                    Text(st.node.status, Modifier.padding(vertical = 12.dp).fillMaxWidth(), fontSize = 13.sp, color = Color(0xFFC0262D), textAlign = TextAlign.Center)
                    Btn("Fix and try again", Sky, Color.White, { st.fix() })
                }
            }
        }
    }
    // Pirmi sa ubos, bay
    if (sg == 1) Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Transparent, bg()))).padding(top = 30.dp, bottom = 6.dp)) {
        Row(Modifier.fillMaxWidth().height(62.dp).clip(RoundedCornerShape(31.dp)).background(Brush.horizontalGradient(listOf(Color(0xFF2B84D8), Color(0xFF1F6FC1)))).bounce { scan() }.padding(horizontal = 9.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(44.dp).clip(CircleShape).background(Color.White.copy(alpha = .2f)), Alignment.Center) {
                // Tulo ka kuwadrado, QR na
                Canvas(Modifier.size(22.dp)) {
                    val u = size.width / 3f
                    listOf(Offset(0f, 0f), Offset(2f * u, 0f), Offset(0f, 2f * u)).forEach { drawRoundRect(Color.White, it, androidx.compose.ui.geometry.Size(u * .9f, u * .9f), androidx.compose.ui.geometry.CornerRadius(u * .25f)) }
                    drawRect(Color.White, Offset(2f * u, 2f * u), androidx.compose.ui.geometry.Size(u * .9f, u * .9f))
                }
            }
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text("Scan QR code", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Color.White)
                Text(if (scanTag.isNotEmpty()) "Looking for the phone you scanned…" else "Fastest way to connect", fontSize = 11.sp, color = Color.White.copy(alpha = .78f))
            }
        }
    }
    }
    }
    }
}

// Buhi-a ang Bluetooth, palihug
@Composable fun BoxScope.RadioDialog(st: Store) {
    val bt = st.btOff; val wf = st.wifiOff
    val enter = remember { Animatable(0f) }
    LaunchedEffect(Unit) { enter.animateTo(1f, spring(0.75f, 380f)) }
    BackHandler { st.radioPrompt = false }
    Box(Modifier.fillMaxSize().graphicsLayer { alpha = enter.value.coerceIn(0f, 1f) * 0.45f }.background(Color.Black).clickable(remember { MutableInteractionSource() }, null) { st.radioPrompt = false })
    val sh = RoundedCornerShape(30.dp)
    val title = if (bt && wf) "Bluetooth and Wi‑Fi are off" else if (bt) "Bluetooth is off" else "Wi‑Fi is off"
    val body = if (bt && wf) "Tyshare needs both. Android will ask about Bluetooth first, then open the Wi‑Fi switch. Wi‑Fi doesn’t need to connect to any network."
        else if (bt) "Turn it on so nearby phones can find each other. Wi‑Fi doesn’t need to be connected to anything."
        else "Tap the Wi‑Fi switch in the panel Android opens. It doesn’t need to connect to any network."
    val go = if (bt && wf) "Turn them on" else if (bt) "Turn on Bluetooth" else "Turn on Wi‑Fi"
    Column(Modifier.align(Alignment.Center).padding(horizontal = 28.dp).fillMaxWidth().graphicsLayer { val k = 0.9f + 0.1f * enter.value; scaleX = k; scaleY = k; alpha = enter.value.coerceIn(0f, 1f) }.shadow(24.dp, sh).clip(sh).background(Color.White).padding(22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(68.dp).clip(CircleShape).background(Brush.linearGradient(listOf(Color(0xFF2B84D8), Color(0xFF1F6FC1)))), Alignment.Center) {
            Canvas(Modifier.size(30.dp)) {
                val w = size.width; val h = size.height
                val st2 = androidx.compose.ui.graphics.drawscope.Stroke(width = w * .11f, cap = androidx.compose.ui.graphics.StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round)
                if (bt) {
                    val path = androidx.compose.ui.graphics.Path().apply {
                        moveTo(w * .2f, h * .3f); lineTo(w * .8f, h * .7f); lineTo(w * .5f, h * .95f); lineTo(w * .5f, h * .05f); lineTo(w * .8f, h * .3f); lineTo(w * .2f, h * .7f)
                    }
                    drawPath(path, Color.White, style = st2)
                } else {
                    val cx = w * .5f; val cy = h * .84f
                    listOf(.26f, .5f, .74f).forEach { r -> drawArc(Color.White, 225f, 90f, false, Offset(cx - r * w, cy - r * w), androidx.compose.ui.geometry.Size(2f * r * w, 2f * r * w), style = st2) }
                    drawCircle(Color.White, w * .07f, Offset(cx, cy))
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        Text(title, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, color = TxInk, textAlign = TextAlign.Center)
        Text(body, Modifier.padding(top = 6.dp), fontSize = 14.sp, color = TxMute, textAlign = TextAlign.Center)
        Spacer(Modifier.height(20.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.weight(1f).height(52.dp).clip(CircleShape).background(Color(0xFFF1F1F3)).bounce { st.radioPrompt = false }, Alignment.Center) { Text("Not now", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = TxInk) }
            Box(Modifier.weight(1.7f).height(52.dp).clip(CircleShape).background(Brush.horizontalGradient(listOf(Color(0xFF2B84D8), Color(0xFF1F6FC1)))).bounce { st.radioPrompt = false; st.fix() }, Alignment.Center) { Text(go, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1) }
        }
    }
}

// Dunay moabot, ablihi ang pultahan
@Composable fun BoxScope.AcceptSheet(inc: Incoming) {
    val enter = remember { Animatable(0f) }
    LaunchedEffect(Unit) { enter.animateTo(1f, spring(0.8f, 320f)) }
    BackHandler { inc.ok.complete(false) }
    Box(Modifier.fillMaxSize().graphicsLayer { alpha = enter.value.coerceIn(0f, 1f) * 0.45f }.background(Color.Black).clickable(remember { MutableInteractionSource() }, null) { inc.ok.complete(false) })
    val sh = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp)
    Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().graphicsLayer { translationY = (1f - enter.value) * size.height }.shadow(24.dp, sh).clip(sh).background(Color.White).padding(start = 20.dp, end = 20.dp, top = 22.dp, bottom = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(64.dp).clip(CircleShape).background(Brush.linearGradient(listOf(Color(0xFF2B84D8), Color(0xFF1F6FC1)))), Alignment.Center) {
            Text(inc.alias.take(1).uppercase(), fontSize = 26.sp, fontWeight = FontWeight.ExtraBold, color = Color.White)
        }
        Spacer(Modifier.height(12.dp))
        Text(inc.alias, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, color = TxInk, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text("wants to send you ${inc.files.size} file${if (inc.files.size == 1) "" else "s"} · ${fmt(inc.total)}", fontSize = 14.sp, color = TxMute, textAlign = TextAlign.Center)
        Spacer(Modifier.height(16.dp))
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(TxPanel).padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            inc.files.take(3).forEach { (path, size) ->
                val fn = path.substringAfterLast('/')
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(38.dp).clip(RoundedCornerShape(12.dp)).background(Color.White), Alignment.Center) { Text(fn.substringAfterLast('.', "").take(4).uppercase().ifEmpty { "FILE" }, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, color = TxBlue) }
                    Spacer(Modifier.width(10.dp))
                    Text(fn, Modifier.weight(1f), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = TxInk, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.width(8.dp))
                    Text(fmt(size), fontSize = 12.sp, color = TxMute)
                }
            }
            if (inc.files.size > 3) Text("+${inc.files.size - 3} more", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = TxBlue)
        }
        if (inc.code.isNotEmpty()) Text("Code ${inc.code} · same as on their screen", Modifier.padding(top = 12.dp), fontSize = 12.sp, color = TxMute)
        Spacer(Modifier.height(18.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.weight(1f).height(54.dp).clip(CircleShape).background(Color(0xFFF1F1F3)).bounce { inc.ok.complete(false) }, Alignment.Center) { Text("Decline", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = TxInk) }
            Box(Modifier.weight(1.4f).height(54.dp).clip(CircleShape).background(Brush.horizontalGradient(listOf(Color(0xFF2B84D8), Color(0xFF1F6FC1)))).bounce { inc.ok.complete(true) }, Alignment.Center) { Text("Accept", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Color.White) }
        }
    }
}

// Telepono nga mo-pop, tap
@Composable fun PhoneTile(p: Peer, onPick: ((Peer) -> Unit)?) {
    val a = remember { Animatable(0f) }
    LaunchedEffect(p.id) { a.animateTo(1f, spring(0.55f, 320f)) }
    val pal = listOf(Color(0xFF2B84D8) to Color(0xFF1F6FC1), Color(0xFF14B8A6) to Color(0xFF0E8A98), Color(0xFFF59E4B) to Color(0xFFE2703A), Color(0xFF8B7CF6) to Color(0xFF5B49D6))
    val c = pal[(p.alias.hashCode() and 0x7fffffff) % pal.size]
    Column(Modifier.width(86.dp).graphicsLayer { scaleX = a.value; scaleY = a.value; alpha = a.value.coerceIn(0f, 1f) }.then(if (onPick != null) Modifier.bounce { onPick(p) } else Modifier), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(76.dp).shadow(8.dp, CircleShape).clip(CircleShape).background(Brush.linearGradient(listOf(c.first, c.second))), Alignment.Center) {
            Text(p.alias.take(1).uppercase(), fontSize = 30.sp, fontWeight = FontWeight.ExtraBold, color = Color.White)
        }
        Spacer(Modifier.height(8.dp))
        Text(p.alias, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = TxInk, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text("Tap to send", fontSize = 11.sp, color = TxMute)
    }
}

// Anino sa telepono, hulat
@Composable fun PhoneSkeleton(i: Int) {
    val a by rememberInfiniteTransition(label = "sk").animateFloat(0.25f, 0.7f, infiniteRepeatable(tween(900, delayMillis = i * 180), RepeatMode.Reverse), label = "a")
    Column(Modifier.width(86.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(76.dp).graphicsLayer { alpha = a }.clip(CircleShape).background(Color(0xFFDCE8F6)))
        Spacer(Modifier.height(8.dp))
        Box(Modifier.width(52.dp).height(10.dp).graphicsLayer { alpha = a }.clip(CircleShape).background(Color(0xFFDCE8F6)))
    }
}

// Kuwadrado nga misteryo, i-scan
@Composable fun QrCode(text: String, side: Dp = 180.dp) {
    val bits = remember(text) { try { com.google.zxing.qrcode.QRCodeWriter().encode(text, com.google.zxing.BarcodeFormat.QR_CODE, 0, 0, mapOf(com.google.zxing.EncodeHintType.MARGIN to 0)) } catch (e: Exception) { null } }
    Box(Modifier.clip(RoundedCornerShape(16.dp)).background(Color.White).border(1.dp, Line, RoundedCornerShape(16.dp)).padding(14.dp)) {
        Canvas(Modifier.size(side)) {
            if (bits != null) {
                val cell = size.width / bits.width
                for (y in 0 until bits.height) for (x in 0 until bits.width) if (bits.get(x, y)) drawRect(Color(0xFF14233D), Offset(x * cell, y * cell), androidx.compose.ui.geometry.Size(cell + 0.6f, cell + 0.6f))
            }
        }
    }
}

// Pagdawat, ablihi ang kamot
@Composable fun RecvS(st: Store, close: () -> Unit) {
    val view = androidx.compose.ui.platform.LocalView.current
    DisposableEffect(Unit) { view.keepScreenOn = true; onDispose { view.keepScreenOn = false } }   // Ayaw og tulog, bay
    val x = st.xfer?.takeIf { it.second.startsWith("Receiving") }
    // Dinhi ra ang celebration, bay
    LaunchedEffect(Unit) { st.recvDone = null }
    val who = st.recvDone
    if (x != null) TransferView(st, false)
    else if (who != null) {
        TransferView(st, false, who, true)
        Spacer(Modifier.height(16.dp))
        Btn("Receive more", Sky, Color.White, { st.recvDone = null })
        Spacer(Modifier.height(10.dp))
        Btn("Done", card(), ink(), { close() })
    } else {
        // Beacon nga naghulat, kalma
        val me = st.name.ifBlank { st.defaultName }
        val ph = rememberInfiniteTransition(label = "beacon").animateFloat(0f, 1f, infiniteRepeatable(tween(2600, easing = LinearEasing)), label = "ph")
        Box(Modifier.fillMaxWidth().height(170.dp), Alignment.Center) {
            for (k in 0..2) Box(Modifier.size(92.dp).graphicsLayer {
                val f = (ph.value + k / 3f) % 1f
                scaleX = 1f + 1.1f * f; scaleY = 1f + 1.1f * f; alpha = (1f - f) * 0.2f
            }.clip(CircleShape).background(TxBlue))
            Box(Modifier.size(92.dp).shadow(14.dp, CircleShape).clip(CircleShape).background(Brush.linearGradient(listOf(Color(0xFF2B84D8), Color(0xFF1F6FC1)))), Alignment.Center) {
                Text(me.take(1).uppercase(), fontSize = 38.sp, fontWeight = FontWeight.ExtraBold, color = Color.White)
            }
        }
        Box(Modifier.fillMaxWidth(), Alignment.Center) {
            Row(Modifier.clip(CircleShape).background(Color(0xFFE9F6EF)).padding(horizontal = 14.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Visible as $me", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color(0xFF138A5B), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Text("Ready to receive", Modifier.padding(top = 10.dp).fillMaxWidth(), fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center)
        Text("Keep Tyshare open. You’ll get a prompt to accept.", Modifier.padding(top = 4.dp).fillMaxWidth(), color = mute, fontSize = 13.sp, textAlign = TextAlign.Center)
        // Tiket sa koneksyon, i-scan
        Column(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 8.dp).clip(RoundedCornerShape(28.dp)).background(TxPanel).padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Scan to connect", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = TxBlue)
            Spacer(Modifier.height(8.dp))
            QrCode(st.node.qrPayload, 124.dp)
            Text("Tap Scan QR code on the sender’s phone.", Modifier.padding(top = 8.dp), color = TxMute, fontSize = 12.sp, textAlign = TextAlign.Center)
        }
    }
    if (st.node.status.isNotEmpty() && !st.radiosOff) {
        Text(st.node.status, Modifier.padding(bottom = 10.dp).fillMaxWidth(), fontSize = 13.sp, color = Color(0xFFD64545), textAlign = TextAlign.Center)
        Btn("Fix and try again", Sky, Color.White, { st.fix() })
    }
}

// Chismis sa usa ka file
@Composable fun ItemS(st: Store, id: String, close: () -> Unit) {
    val ctx = LocalContext.current; val f = st.file(id)
    val i = st.items.firstOrNull { it.id == id }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("*/*")) { u ->
        if (u != null) { ctx.contentResolver.openOutputStream(u)?.use { o -> f.inputStream().use { it.copyTo(o) } }; ctx.say("Saved to device") }
    }
    if (i == null) return
    Box(Modifier.fillMaxWidth(), Alignment.Center) { Thumb(i.name, 84.dp, i.id) }
    Text(i.name, Modifier.fillMaxWidth().padding(top = 14.dp), fontWeight = FontWeight.ExtraBold, fontSize = 16.sp, textAlign = TextAlign.Center)
    Text((if (i.kind == "file") fmt(i.size) else i.kind) + " • " + i.from + " • " + java.text.DateFormat.getDateTimeInstance().format(Date(i.t)), Modifier.padding(vertical = 8.dp).fillMaxWidth(), color = mute, fontSize = 12.sp, textAlign = TextAlign.Center)
    if (i.kind == "note") Text(i.name, Modifier.padding(bottom = 12.dp))
    val scope = rememberCoroutineScope()
    val isApp = i.name.endsWith(".apk", true) || i.name.endsWith(".apks", true) || i.name.endsWith(".xapk", true)
    if (isApp && f.exists()) {
        var busy by remember { mutableStateOf(false) }   // Ayaw og doble-tap
        Btn(if (busy) "Preparing…" else "Install", Sky, Ink0, {
            if (!Installer.canInstall(ctx)) { ctx.say("Allow installs from Tyshare, then tap Install again"); Installer.askAllow(ctx) }
            else scope.launch {
                if (!busy) {
                    busy = true
                    val r = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { try { Installer.install(ctx, f, i.name); null } catch (e: Exception) { e.message ?: "unknown error" } }
                    busy = false
                    if (r != null) ctx.say("Couldn’t install: $r")
                }
            }
        }, !busy)
        if (Installer.status.isNotBlank()) Text(Installer.status, Modifier.fillMaxWidth().padding(top = 8.dp), color = mute, fontSize = 12.sp, textAlign = TextAlign.Center)
        Spacer(Modifier.height(10.dp))
    }
    if (f.exists()) { Btn("Save to device", Sky, Ink0, { save.launch(i.name) }); Spacer(Modifier.height(10.dp)) }
    if (i.link != null) { Btn("Open link", Sky, Ink0, { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(i.link))) }); Spacer(Modifier.height(10.dp)) }
    Btn("Delete", card(), ink(), { st.remove(i); ctx.say("Deleted"); close() })
}
