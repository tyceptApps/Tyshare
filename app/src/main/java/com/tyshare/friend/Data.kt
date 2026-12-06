package com.tyshare.friend

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.compose.runtime.*
import androidx.core.content.ContextCompat
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.nearby.Nearby
import com.google.android.gms.nearby.connection.*
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject
import java.io.*
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

private const val SVC = "com.tyshare.friend"
private const val BATCH = 64
const val HINT = "Turn on Bluetooth and Wi‑Fi (they don’t need to be connected to anything)."
// Pa-gwapa sa numero sa size
fun fmt(b: Long) = when {
    b >= 1073741824L -> "%.2f GB".format(b / 1073741824.0)
    b >= 1048576L -> "%.1f MB".format(b / 1048576.0)
    b >= 1024L -> "${b / 1024} KB"
    else -> "$b B"
}
// Toast, pero dili kan-on
fun Context.say(m: String) = Toast.makeText(this, m, Toast.LENGTH_SHORT).show()

// Matag file, usa ka item
data class Item(val id: String, val name: String, val size: Long, val kind: String, val from: String, val t: Long, val link: String? = null)
// Pahina nga mo-slide pataas
data class Sheet(val key: String, val id: String = "")
/** Live numbers for the transfer screen: bytes done, total, bytes per second, and who we are talking to. */
// Kapaspas sa padala, tan-awa
class Tx(val sent: Long, val total: Long, val bps: Long, val peer: String)

// Bodega sa mga setting
class Store(ctx: Context) {
    private val p = ctx.getSharedPreferences("bs", 0)
    val dir = File(ctx.filesDir, "items").apply { mkdirs() }
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val items = mutableStateListOf<Item>()
    /** The phone's own name (what you set in Settings > About phone > Device name), or its model. */
    val defaultName: String = (try { android.provider.Settings.Global.getString(ctx.contentResolver, "device_name") } catch (e: Exception) { null })
        ?.takeIf { it.isNotBlank() }?.take(24) ?: Build.MODEL.take(24)
    // Adios Florian, salamat sa tanan
    var name by mutableStateOf(p.getString("name", null)?.takeIf { it.isNotBlank() && it != "Florian" }?.take(24) ?: defaultName)
    var onb by mutableStateOf(p.getBoolean("onb", false))
    var xfer by mutableStateOf<Pair<Float, String>?>(null)
    var tx by mutableStateOf<Tx?>(null)
    /** Name of the phone we just finished receiving from (null = nothing finished). Drives the "Received" screen. */
    var recvDone by mutableStateOf<String?>(null)
    var plan by mutableStateOf<List<Pair<String, Long>>>(emptyList())   // Mga pasahero sa transfer
    lateinit var node: Node
    var askPerms: () -> Unit = {}
    var fix: () -> Unit = {}
    var btOff by mutableStateOf(false)
    var wifiOff by mutableStateOf(false)
    val radiosOff get() = btOff || wifiOff
    var radioPrompt by mutableStateOf(false)
    fun file(id: String) = File(dir, id)
    fun save() {
        val a = JSONArray()
        items.forEach { a.put(JSONObject().put("id", it.id).put("name", it.name).put("size", it.size).put("kind", it.kind).put("from", it.from).put("t", it.t).put("link", it.link ?: "")) }
        p.edit().putString("items", a.toString()).putString("name", name).putBoolean("onb", onb).apply()
    }
    fun add(i: Item) { items.add(i); save() }
    fun remove(i: Item) { items.remove(i); file(i.id).delete(); try { File(AppIcons.dir, "${i.id}.png").delete() } catch (e: Exception) { }; save() }
    fun used() = items.filter { it.from == "Tyshare" }.sumOf { it.size }
    init {
        AppIcons.dir = File(ctx.filesDir, "icons").apply { mkdirs() }
        val a = JSONArray(p.getString("items", "[]"))
        for (n in 0 until a.length()) {
            val o = a.getJSONObject(n)
            items.add(Item(o.getString("id"), o.getString("name"), o.getLong("size"), o.getString("kind"), o.getString("from").let { f -> if (f == "Board" + "save") "Tyshare" else f }, o.getLong("t"), o.optString("link").ifEmpty { null }))
        }
    }
}

// Tulay sa duha ka telepono
object Net {
    fun info(ctx: Context, u: Uri): Pair<String, Long> {
        var n = "file"; var sz = 0L
        ctx.contentResolver.query(u, null, null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                val a = c.getColumnIndex(OpenableColumns.DISPLAY_NAME); val b = c.getColumnIndex(OpenableColumns.SIZE)
                if (a >= 0) n = c.getString(a); if (b >= 0 && !c.isNull(b)) sz = c.getLong(b)
            }
        }
        if (sz <= 0) sz = try { ctx.contentResolver.openAssetFileDescriptor(u, "r")?.use { it.length } ?: 0L } catch (e: Exception) { 0L }
        return n to maxOf(sz, 0L)
    }
}

/** Runtime permissions Nearby Connections needs on this Android version. */
// Mga permiso, ayaw og reklamo
fun nearbyPerms(): Array<String> = when {
    Build.VERSION.SDK_INT >= 33 -> arrayOf(Manifest.permission.BLUETOOTH_ADVERTISE, Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.NEARBY_WIFI_DEVICES)
    Build.VERSION.SDK_INT >= 31 -> arrayOf(Manifest.permission.BLUETOOTH_ADVERTISE, Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.ACCESS_FINE_LOCATION)
    Build.VERSION.SDK_INT >= 29 -> arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
    else -> arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION)
}

// Ang kauban nga telepono
class Peer(val id: String, val alias: String, val tag: String = "")
// Dunay moabot, andam na?
class Incoming(val alias: String, val files: List<Pair<String, Long>>, val total: Long, val code: String = "") { val ok = CompletableDeferred<Boolean>() }

/**
 * Automatic nearby sharing on top of Google Nearby Connections.
 * - While the app is open the phone quietly advertises itself (Bluetooth LE), so nobody has to tap "Receive".
 * - The sender discovers it, connects, and Nearby upgrades the link to a direct Wi‑Fi connection by itself.
 *   No shared Wi‑Fi network, hotspot or internet is required.
 * - The receiver still has to tap Accept before any file is sent.
 *
 * Wire protocol (all JSON):  sender -> manifest (stream payload) ; receiver -> {"t":"r","ok":..} ;
 * then per batch of files: sender -> {"t":"b","a":firstIndex,"i":[payloadIds]} immediately followed by the file payloads (no ack; the receiver parks early finishers).
 * Files go in small batches so we never hold thousands of file descriptors open at once.
 */
// Mao ni ang utok
class Node(val ctx: Context, val st: Store) {
    private val conn = Nearby.getConnectionsClient(ctx.applicationContext)
    private val strat = Strategy.P2P_POINT_TO_POINT
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val peers = mutableStateMapOf<String, Peer>()
    var incoming by mutableStateOf<Incoming?>(null)
    var status by mutableStateOf("")

    private var running = false
    private var tries = 0

    // Tag para sa QR
    val pairTag = (100000 + java.security.SecureRandom().nextInt(900000)).toString()
    val qrPayload get() = "tyshare:$pairTag"
    private val tagRe = Regex("^(.*)#(\\d{6})$")
    private fun splitName(n: String): Pair<String, String> { val m = tagRe.find(n); return if (m != null) m.groupValues[1] to m.groupValues[2] else n to "" }
    private var want = false            // Single pa, nangita og match
    private val names = ConcurrentHashMap<String, String>()
    private val codes = ConcurrentHashMap<String, String>()
    private val filePayloads = ConcurrentHashMap<Long, Payload>()
    @Volatile private var incEp: String? = null
    @Volatile private var inn: In? = null
    @Volatile private var out: Out? = null
    @Volatile private var lingering: Out? = null

    fun hasPerms() = nearbyPerms().all { ContextCompat.checkSelfPermission(ctx, it) == PackageManager.PERMISSION_GRANTED }

    /** Call when the app is visible. Starts advertising (or discovering, if the Send screen is open). */
    fun start() {
        if (!hasPerms()) { status = "Allow Nearby access so Tyshare can find phones around you."; return }
        running = true; status = ""
        if (want) find() else advertise()
    }
    /** Call when the app goes to the background. Open connections are kept. */
    fun pause() { running = false; try { conn.stopAdvertising(); conn.stopDiscovery() } catch (e: Exception) { }; peers.clear() }
    fun stop() { pause(); try { conn.stopAllEndpoints() } catch (e: Exception) { }; scope.cancel() }

    /** The Send screen turns discovery on while it is showing the radar. */
    fun discover(on: Boolean) {
        want = on
        if (on) { if (running) find() }
        else { try { conn.stopDiscovery() } catch (e: Exception) { }; peers.clear(); if (running) advertise() }
    }

    private fun problem(e: Exception) {
        val c = (e as? ApiException)?.statusCode
        if (c == ConnectionsStatusCodes.STATUS_ALREADY_ADVERTISING || c == ConnectionsStatusCodes.STATUS_ALREADY_DISCOVERING) return
        status = HINT + (if (Build.VERSION.SDK_INT < 31) " Also turn on Location." else "")
    }

    private fun advertise() {
        conn.stopAdvertising()   // Bag-ong ngalan, bag-ong ako
        conn.startAdvertising(st.name.ifBlank { st.defaultName } + "#" + pairTag, SVC, life, AdvertisingOptions.Builder().setStrategy(strat).build())
            .addOnSuccessListener { tries = 0; status = "" }
            .addOnFailureListener { problem(it); if ((it as? ApiException)?.statusCode != ConnectionsStatusCodes.STATUS_ALREADY_ADVERTISING) retryAdvertise() }
    }

    // Sulayi balik, ayaw pag-undang
    private fun retryAdvertise() {
        if (tries++ >= 5) return
        scope.launch { delay(2000L * tries); if (running && !want && inn == null && incoming == null && out == null) advertise() }
    }

    // Ablihi balik ang pultahan
    private fun reAdvertiseLater() {
        scope.launch { delay(1200); if (running && !want && inn == null && incoming == null && out == null) advertise() }
    }

    private fun find() {
        conn.stopAdvertising()
        conn.startDiscovery(SVC, disc, DiscoveryOptions.Builder().setStrategy(strat).build())
            .addOnSuccessListener { status = "" }.addOnFailureListener { problem(it) }
    }

    private val disc = object : EndpointDiscoveryCallback() {
        override fun onEndpointFound(ep: String, i: DiscoveredEndpointInfo) { val (a, t) = splitName(i.endpointName); peers[ep] = Peer(ep, a, t) }
        override fun onEndpointLost(ep: String) { peers.remove(ep) }
    }

    private val life = object : ConnectionLifecycleCallback() {
        override fun onConnectionInitiated(ep: String, info: ConnectionInfo) {
            names[ep] = splitName(info.endpointName).first
            @Suppress("DEPRECATION") val code = info.authenticationToken
            codes[ep] = code
            out?.takeIf { it.peer.id == ep }?.code = code
            conn.acceptConnection(ep, pay)   // Hulat sa Accept, ayaw pugos
        }
        override fun onConnectionResult(ep: String, r: ConnectionResolution) {
            if (!r.status.isSuccess) { names.remove(ep); codes.remove(ep); reAdvertiseLater() }
            val o = out?.takeIf { it.peer.id == ep } ?: return
            if (r.status.isSuccess) o.connected.complete(true) else o.fail("${o.peer.alias} didn’t accept the connection")
        }
        override fun onDisconnected(ep: String) {
            out?.takeIf { it.peer.id == ep }?.let { it.fail("Connection to ${it.peer.alias} was lost"); it.closed.complete(Unit) }
            lingering?.takeIf { it.peer.id == ep }?.closed?.complete(Unit)
            if (incEp == ep) incoming?.ok?.complete(false)
            inn?.takeIf { it.ep == ep }?.let { inn = null; st.xfer = null }
            names.remove(ep); codes.remove(ep)
            reAdvertiseLater()
        }
    }

    private val pay = object : PayloadCallback() {
        override fun onPayloadReceived(ep: String, p: Payload) {
            when (p.type) {
                Payload.Type.BYTES -> p.asBytes()?.let { onMsg(ep, String(it)) }
                Payload.Type.STREAM -> scope.launch {
                    try { onManifest(ep, String(readCapped(p.asStream()!!.asInputStream()))) } catch (e: Exception) { conn.disconnectFromEndpoint(ep) }
                }
                Payload.Type.FILE -> filePayloads[p.id] = p
            }
        }
        override fun onPayloadTransferUpdate(ep: String, u: PayloadTransferUpdate) {
            out?.takeIf { it.peer.id == ep }?.let { it.update(u); return }
            inn?.takeIf { it.ep == ep }?.update(u)
        }
    }

    private fun readCapped(i: InputStream): ByteArray = i.use { s ->
        val o = ByteArrayOutputStream(); val b = ByteArray(8192)
        while (true) { val n = s.read(b); if (n < 0) break; o.write(b, 0, n); if (o.size() > 4_000_000) throw IOException("too big") }
        o.toByteArray()
    }

    private fun msg(ep: String, s: String) { conn.sendPayload(ep, Payload.fromBytes(s.toByteArray())) }

    private fun onMsg(ep: String, text: String) {
        val j = try { JSONObject(text) } catch (e: Exception) { return }
        when (j.optString("t")) {
            "r" -> { out?.takeIf { it.peer.id == ep }?.reply?.complete(j.optBoolean("ok")) }
            "b" -> inn?.takeIf { it.ep == ep }?.let { r ->
                val a = j.getInt("a"); val ids = j.getJSONArray("i")
                for (k in 0 until ids.length()) {
                    val id = ids.getLong(k); r.map[id] = a + k
                    if (r.parked.remove(id)) scope.launch { save(r, id) }   // Nauna ang file, wala'y ngalan
                }
            }
        }
    }

    // ---- Dawata na, libre ----

    private suspend fun onManifest(ep: String, text: String) {
        val a = JSONArray(text)
        val files = List(a.length()) { val o = a.getJSONObject(it); o.getString("n") to o.getLong("s") }
        for (k in 0 until a.length()) AppIcons.learn(a.getJSONObject(k).getString("n"), a.getJSONObject(k).optString("i"))
        // Patay na, limpyohi na
        inn?.let { if (System.currentTimeMillis() - it.seen > 45000) { try { conn.disconnectFromEndpoint(it.ep) } catch (e: Exception) { }; inn = null; st.xfer = null } }
        if (incoming != null || inn != null || files.isEmpty()) { msg(ep, """{"t":"r","ok":false}"""); return }
        val alias = names[ep] ?: "Someone nearby"
        val inc = Incoming(alias, files, files.sumOf { it.second }.coerceAtLeast(1), codes[ep] ?: "")
        incEp = ep; incoming = inc
        val ok = withTimeoutOrNull(60000) { inc.ok.await() } ?: false
        incoming = null; incEp = null
        if (ok) { inn = In(ep, alias, files, inc.total); st.recvDone = null; st.tx = null; st.plan = files; st.xfer = 0f to "Receiving from $alias" }
        msg(ep, """{"t":"r","ok":$ok}""")
        if (!ok) conn.disconnectFromEndpoint(ep)
    }

    private inner class In(val ep: String, val alias: String, val files: List<Pair<String, Long>>, val total: Long) {
        val map = ConcurrentHashMap<Long, Int>()
        val parked = ConcurrentHashMap.newKeySet<Long>()
        val got = ConcurrentHashMap<Long, Long>()
        @Volatile var seen = System.currentTimeMillis()
        private val t0 = System.currentTimeMillis()
        private var finished = 0
        private var last = 0L
        private fun progress() {
            val now = System.currentTimeMillis(); if (now - last < 150) return; last = now
            val g = got.values.sum()
            st.tx = Tx(g, total, g * 1000 / maxOf(now - t0, 1), alias)
            st.xfer = (g.toFloat() / total).coerceIn(0f, 1f) to "Receiving from $alias • ${fmt(g * 1000 / maxOf(System.currentTimeMillis() - t0, 1))}/s"
        }
        fun update(u: PayloadTransferUpdate) {
            seen = System.currentTimeMillis()
            if (!map.containsKey(u.payloadId) && !filePayloads.containsKey(u.payloadId)) return
            when (u.status) {
                PayloadTransferUpdate.Status.IN_PROGRESS -> { got[u.payloadId] = u.bytesTransferred; progress() }
                PayloadTransferUpdate.Status.SUCCESS -> {
                    got[u.payloadId] = u.bytesTransferred; progress()
                    if (map.containsKey(u.payloadId)) scope.launch { save(this@In, u.payloadId) } else parked.add(u.payloadId)
                    if (map.containsKey(u.payloadId) && parked.remove(u.payloadId)) scope.launch { save(this@In, u.payloadId) }   // Ulahi ang ngalan, nakaabot gihapon
                }
                PayloadTransferUpdate.Status.FAILURE, PayloadTransferUpdate.Status.CANCELED -> { if (inn === this) inn = null; st.xfer = null; conn.disconnectFromEndpoint(ep) }
            }
        }
        @Synchronized fun oneDone(): Boolean { finished++; return finished >= files.size }
    }

    private fun save(r: In, pid: Long) {
        val idx = r.map[pid] ?: return
        val full = r.files[idx].first
        val parts = full.split('/')
        val isObb = parts.size == 3 && parts[0] == "obb" && Regex("[A-Za-z0-9_.]+").matches(parts[1]) && parts[2].isNotBlank() && parts[2] != "." && parts[2] != ".."
        val name = if (isObb) parts[2] else full.replace('/', '_')
        val p = filePayloads.remove(pid)
        if (p != null) try {
            val f = p.asFile()!!
            val fid = UUID.randomUUID().toString()
            AppIcons.saveFor(ctx, fid, full)
            // Game data, padung sa obb
            val pub = if (isObb) obbOut(parts[1], name) else publicOut(name)
            val keep = !isObb || pub == null    // Ayaw i-duplicate, dako kaayo
            try {
                ParcelFileDescriptor.AutoCloseInputStream(f.asParcelFileDescriptor()).use { i ->
                    val o = if (keep) FileOutputStream(st.file(fid)) else null
                    try {
                        val buf = ByteArray(256 * 1024)
                        while (true) { val n = i.read(buf); if (n < 0) break; o?.write(buf, 0, n); pub?.write(buf, 0, n) }
                    } finally { o?.close() }
                }
            } finally { try { pub?.close() } catch (e: Exception) { } }
            st.add(Item(fid, name, if (keep) st.file(fid).length() else r.files[idx].second, "file", "Received", System.currentTimeMillis()))
            // Limpyohi ang kalat sa Nearby
            try { f.asUri()?.let { ctx.contentResolver.delete(it, null, null) } } catch (e: Exception) { }
            try { f.asJavaFile()?.delete() } catch (e: Exception) { }
        } catch (e: Exception) { status = "Couldn’t save $name: ${e.message}" }
        if (r.oneDone()) { if (inn === r) { inn = null; st.xfer = null; st.recvDone = r.alias }; conn.disconnectFromEndpoint(r.ep) }
    }

    /** Stream into Download/Tyshare so received files also show up in the Files app (Android 10+). */
    private fun obbOut(pkg: String, name: String): OutputStream? {
        try {
            val d = File(Environment.getExternalStorageDirectory(), "Android/obb/$pkg")
            if (d.isDirectory || d.mkdirs()) return FileOutputStream(File(d, name)).buffered(256 * 1024)
        } catch (e: Exception) { }
        return publicOut(name, "Download/Tyshare/$pkg")
    }

    private fun publicOut(name: String, folder: String = "Download/Tyshare"): OutputStream? {
        if (Build.VERSION.SDK_INT < 29) return null
        return try {
            val v = ContentValues().apply { put(MediaStore.Downloads.DISPLAY_NAME, name); put(MediaStore.Downloads.RELATIVE_PATH, folder) }
            val u = ctx.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v) ?: return null
            ctx.contentResolver.openOutputStream(u)?.buffered(256 * 1024)
        } catch (e: Exception) { null }
    }

    // ---- Ipadala na, dali ----

    private inner class Out(val peer: Peer, val count: Int, val total: Long, val on: (Float, String) -> Unit) {
        val connected = CompletableDeferred<Boolean>()
        val reply = CompletableDeferred<Boolean>()
        val closed = CompletableDeferred<Unit>()
        val all = CompletableDeferred<String?>()          // Null: swerte, nakaabot tanan
        @Volatile var error: String? = null
        @Volatile var code = ""
        @Volatile var t0 = System.currentTimeMillis()
        private val ids = ConcurrentHashMap.newKeySet<Long>()
        private val okIds = ConcurrentHashMap.newKeySet<Long>()
        private val sent = ConcurrentHashMap<Long, Long>()

        fun register(p: List<Payload>) { p.forEach { ids.add(it.id) } }
        fun inflight() = ids.size - okIds.size
        fun fail(m: String) {
            if (error == null) error = m
            connected.complete(false); reply.complete(false); all.complete(m)
        }
        private var last = 0L
        private fun report() {
            val now = System.currentTimeMillis(); if (now - last < 150) return; last = now
            val s = sent.values.sum()
            st.tx = Tx(s, total, s * 1000 / maxOf(System.currentTimeMillis() - t0, 1), peer.alias)
            on((s.toFloat() / total).coerceIn(0f, 1f), "Sending to ${peer.alias} • ${fmt(s * 1000 / maxOf(System.currentTimeMillis() - t0, 1))}/s")
        }
        fun update(u: PayloadTransferUpdate) {
            if (u.payloadId !in ids) return
            when (u.status) {
                PayloadTransferUpdate.Status.IN_PROGRESS -> { sent[u.payloadId] = u.bytesTransferred; report() }
                PayloadTransferUpdate.Status.SUCCESS -> {
                    sent[u.payloadId] = u.bytesTransferred; report()
                    okIds.add(u.payloadId)
                    if (okIds.size >= count) all.complete(null)
                }
                PayloadTransferUpdate.Status.FAILURE, PayloadTransferUpdate.Status.CANCELED -> fail("Sending to ${peer.alias} failed")
            }
        }
    }

    suspend fun send(u: List<Uri>, inf: List<Pair<String, Long>>, p: Peer, on: (Float, String) -> Unit): String? = withContext(Dispatchers.IO) {
        if (out != null) return@withContext "Another transfer is still running"
        val o = Out(p, u.size, inf.sumOf { it.second }.coerceAtLeast(1), on); out = o
        var good = false
        try {
            try { conn.disconnectFromEndpoint(p.id) } catch (e: Exception) { }
            on(0f, "Connecting to ${p.alias}")
            conn.requestConnection(st.name.ifBlank { st.defaultName }, p.id, life).addOnFailureListener { o.fail("Couldn’t reach ${p.alias}. $HINT") }
            if (withTimeoutOrNull(30000) { o.connected.await() } != true) return@withContext o.error ?: "Couldn’t reach ${p.alias}. $HINT"
            try { conn.stopDiscovery() } catch (e: Exception) { }

            val man = JSONArray(); var icons = 0
            inf.forEach { f -> val o = JSONObject().put("n", f.first).put("s", f.second); if (icons < 80) AppIcons.b64(ctx, f.first)?.let { o.put("i", it); icons++ }; man.put(o) }
            conn.sendPayload(p.id, Payload.fromStream(ByteArrayInputStream(man.toString().toByteArray())))
            on(0f, "Waiting for ${p.alias} to accept" + (if (o.code.isNotEmpty()) " • code ${o.code}" else ""))
            val ok = withTimeoutOrNull(75000) { o.reply.await() }
            if (ok != true) return@withContext o.error ?: (if (ok == null) "${p.alias} didn’t answer" else "${p.alias} declined")

            o.t0 = System.currentTimeMillis()
            // Pipeline: walay hulat-hulat, bay
            // Duha ra ka batch, tipid
            val held = ArrayDeque<List<ParcelFileDescriptor>>()
            try {
                var a = 0
                while (a < u.size) {
                    while (o.inflight() > BATCH && o.error == null) delay(10)
                    o.error?.let { return@withContext it }
                    val b = minOf(a + BATCH, u.size)
                    val fds = ArrayList<ParcelFileDescriptor>(); held.addLast(fds)
                    val pays = ArrayList<Payload>()
                    for (k in a until b) {
                        val fd = ctx.contentResolver.openFileDescriptor(u[k], "r") ?: return@withContext "Couldn’t open ${inf[k].first}"
                        fds.add(fd); pays.add(Payload.fromFile(fd))
                    }
                    o.register(pays)
                    msg(p.id, JSONObject().put("t", "b").put("a", a).put("i", JSONArray(pays.map { it.id })).toString())
                    pays.forEach { conn.sendPayload(p.id, it) }
                    while (held.size > 3) held.removeFirst().forEach { try { it.close() } catch (e: Exception) { } }
                    a = b
                }
                val r = o.all.await()
                if (r != null) return@withContext r
            } finally { held.forEach { l -> l.forEach { try { it.close() } catch (e: Exception) { } } } }
            good = true
            null
        } catch (e: CancellationException) { throw e
        } catch (e: Exception) { "Sending failed. ${e.message ?: ""}".trim()
        } finally {
            out = null
            if (good) {
                // Hulat usa, dayon pugos
                lingering = o
                scope.launch {
                    withTimeoutOrNull(60000) { o.closed.await() }
                    if (lingering === o) lingering = null
                    try { conn.disconnectFromEndpoint(p.id) } catch (e: Exception) { }
                }
            } else try { conn.disconnectFromEndpoint(p.id) } catch (e: Exception) { }
        }
    }
}
