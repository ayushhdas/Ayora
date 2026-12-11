package com.example.lab

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.util.Log
import com.example.data.db.DualSyncDatabase
import com.example.data.library.TrackArtworkFetcher
import com.example.service.DualSyncController
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.ByteArrayOutputStream
import java.io.InputStreamReader
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder

data class PhoneRemoteStatus(
    val running: Boolean = false,
    val url: String = "",
    val connectedClients: Int = 0
)

/**
 * Embedded lightweight local-Wi-Fi HTTP controller + ZXing QR generator.
 * Allows any phone on the same Wi-Fi network to view live cover art, search the tablet's library,
 * jump into the queue, control Play/Pause/Prev/Next, adjust separate Tablet Speaker vs Bluetooth Soundbar
 * volumes, and fine-tune Bluetooth Sync Delay from a responsive mobile web UI.
 */
class PhoneRemoteServer(
    private val context: Context,
    private val controller: DualSyncController,
    private val db: DualSyncDatabase,
    private val port: Int = 8787
) {
    companion object {
        private const val TAG = "PhoneRemoteServer"
        private const val MAX_SEARCH_LEN = 64
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var serverSocket: ServerSocket? = null
    private var acceptJob: Job? = null

    @Volatile private var cachedArtTrackId: String? = null
    @Volatile private var cachedArtJpeg: ByteArray? = null

    private val _status = MutableStateFlow(PhoneRemoteStatus())
    val status: StateFlow<PhoneRemoteStatus> = _status.asStateFlow()

    fun start() {
        if (_status.value.running) return
        val ip = resolveLocalWifiIpv4() ?: "127.0.0.1"
        val url = "http://$ip:$port/"

        acceptJob = scope.launch {
            runCatching {
                val ss = ServerSocket(port)
                serverSocket = ss
                _status.value = PhoneRemoteStatus(running = true, url = url, connectedClients = 0)
                while (isActive && !ss.isClosed) {
                    val client = ss.accept()
                    launch { handleClient(client) }
                }
            }.onFailure {
                Log.w(TAG, "Remote server stopped: ${it.message}")
                _status.value = PhoneRemoteStatus(running = false, url = "", connectedClients = 0)
            }
        }
    }

    fun stop() {
        acceptJob?.cancel()
        runCatching { serverSocket?.close() }
        serverSocket = null
        cachedArtTrackId = null
        cachedArtJpeg = null
        _status.value = PhoneRemoteStatus(running = false, url = "", connectedClients = 0)
    }

    private suspend fun handleClient(socket: Socket) {
        try {
            socket.soTimeout = 4000
            val reader = BufferedReader(InputStreamReader(socket.getInputStream()))
            val reqLine = reader.readLine() ?: return
            val parts = reqLine.split(" ")
            val rawPath = parts.getOrNull(1) ?: "/"

            // Drain HTTP headers
            while (true) {
                val line = reader.readLine()
                if (line.isNullOrEmpty()) break
            }

            if (rawPath.startsWith("/api/art")) {
                val jpeg = loadCurrentArtworkJpeg()
                if (jpeg != null) {
                    writeResponse(socket, "200 OK", "image/jpeg", jpeg, cacheControl = "no-cache")
                } else {
                    writeResponse(socket, "404 Not Found", "text/plain; charset=utf-8", ByteArray(0))
                }
                return
            }

            val (contentType, body) = when {
                rawPath.startsWith("/api/state") -> "application/json" to buildStateJson()
                rawPath.startsWith("/api/toggle") -> {
                    controller.togglePlayPause()
                    "application/json" to buildStateJson()
                }
                rawPath.startsWith("/api/next") -> {
                    controller.skipNext()
                    "application/json" to buildStateJson()
                }
                rawPath.startsWith("/api/prev") -> {
                    controller.skipPrevious()
                    "application/json" to buildStateJson()
                }
                rawPath.startsWith("/api/queue/") -> {
                    val idx = rawPath.removePrefix("/api/queue/").substringBefore("?").toIntOrNull()
                    val queueSize = controller.playbackState.value.queue.size
                    if (idx != null && idx in 0 until queueSize) {
                        controller.playQueueIndex(idx)
                    }
                    "application/json" to buildStateJson()
                }
                rawPath.startsWith("/api/delay/") -> {
                    val ms = rawPath.removePrefix("/api/delay/").substringBefore("?").toIntOrNull()
                    if (ms != null) controller.setDelayMs(ms.coerceIn(0, 550))
                    "application/json" to buildStateJson()
                }
                rawPath.startsWith("/api/vol/spk/") -> {
                    val v = rawPath.removePrefix("/api/vol/spk/").substringBefore("?").toFloatOrNull()
                    if (v != null && v.isFinite()) controller.setSpeakerVolume((v / 100f).coerceIn(0f, 1.5f))
                    "application/json" to buildStateJson()
                }
                rawPath.startsWith("/api/vol/bt/") -> {
                    val v = rawPath.removePrefix("/api/vol/bt/").substringBefore("?").toFloatOrNull()
                    if (v != null && v.isFinite()) controller.setSoundbarVolume((v / 100f).coerceIn(0f, 1.5f))
                    "application/json" to buildStateJson()
                }
                rawPath.startsWith("/api/search") -> {
                    val queryParam = rawPath.substringAfter("?q=", "")
                        .substringBefore("&")
                        .let { runCatching { URLDecoder.decode(it, "UTF-8") }.getOrDefault("") }
                        .trim()
                        .take(MAX_SEARCH_LEN)
                    "application/json" to buildSearchJson(queryParam)
                }
                rawPath.startsWith("/api/play/") -> {
                    val encodedId = rawPath.removePrefix("/api/play/").substringBefore("?")
                    val trackId = runCatching { URLDecoder.decode(encodedId, "UTF-8") }.getOrDefault("").trim()
                    if (trackId.isNotEmpty() && trackId.length <= 160) {
                        val all = db.trackDao().getAllTracksOnce()
                        val idx = all.indexOfFirst { it.id == trackId }
                        if (idx >= 0) {
                            controller.playTrackList(all, idx)
                        }
                    }
                    "application/json" to buildStateJson()
                }
                else -> "text/html; charset=utf-8" to REMOTE_HTML_PAGE
            }

            writeResponse(socket, "200 OK", contentType, body.toByteArray(Charsets.UTF_8))
        } catch (_: Exception) {
        } finally {
            runCatching { socket.close() }
        }
    }

    private fun writeResponse(
        socket: Socket,
        status: String,
        contentType: String,
        bytes: ByteArray,
        cacheControl: String = "no-store"
    ) {
        val header = "HTTP/1.1 $status\r\n" +
            "Content-Type: $contentType\r\n" +
            "Content-Length: ${bytes.size}\r\n" +
            "Cache-Control: $cacheControl\r\n" +
            "X-Content-Type-Options: nosniff\r\n" +
            "Connection: close\r\n\r\n"
        socket.getOutputStream().apply {
            write(header.toByteArray(Charsets.UTF_8))
            if (bytes.isNotEmpty()) write(bytes)
            flush()
        }
    }

    private fun loadCurrentArtworkJpeg(): ByteArray? {
        val cur = controller.playbackState.value.currentTrack ?: return null
        if (cachedArtTrackId == cur.id && cachedArtJpeg != null) {
            return cachedArtJpeg
        }
        val bmp = TrackArtworkFetcher.loadBestBitmapSync(context, cur, targetPx = 240) ?: return null
        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.JPEG, 85, out)
        val bytes = out.toByteArray()
        cachedArtTrackId = cur.id
        cachedArtJpeg = bytes
        return bytes
    }

    private suspend fun buildSearchJson(query: String): String {
        val q = query.trim().lowercase()
        val all = db.trackDao().getAllTracksOnce()
        val matches = if (q.isEmpty()) {
            all.take(20)
        } else {
            all.filter { tr ->
                tr.title.lowercase().contains(q) ||
                    tr.artist.lowercase().contains(q) ||
                    tr.album.lowercase().contains(q)
            }.take(25)
        }
        return JSONObject().apply {
            put("results", JSONArray().apply {
                matches.forEach { t ->
                    put(JSONObject().apply {
                        put("id", t.id)
                        put("title", t.title)
                        put("artist", t.artist)
                        put("album", t.album)
                        put("isOnline", t.isOnline)
                    })
                }
            })
        }.toString()
    }

    private fun buildStateJson(): String {
        val pb = controller.playbackState.value
        val cfg = controller.audioConfig.value
        val cur = pb.currentTrack
        return JSONObject().apply {
            put("trackId", cur?.id ?: "")
            put("title", cur?.title ?: "Ayora")
            put("artist", cur?.artist ?: "Ready")
            put("album", cur?.album ?: "")
            put("isPlaying", pb.isPlaying)
            put("delayMs", cfg.delayMs)
            put("spkVol", (cfg.speakerVolume * 100).toInt())
            put("btVol", (cfg.soundbarVolume * 100).toInt())
            put("queueIndex", pb.queueIndex)
            put("queue", JSONArray().apply {
                pb.queue.take(25).forEachIndexed { idx, t ->
                    put(JSONObject().apply {
                        put("index", idx)
                        put("title", t.title)
                        put("artist", t.artist)
                    })
                }
            })
        }.toString()
    }

    fun generateQrBitmap(content: String, sizePx: Int = 512): Bitmap? {
        if (content.isBlank()) return null
        return runCatching {
            val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx)
            val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
            for (x in 0 until sizePx) {
                for (y in 0 until sizePx) {
                    bmp.setPixel(x, y, if (matrix[x, y]) Color.parseColor("#121316") else Color.WHITE)
                }
            }
            bmp
        }.getOrNull()
    }

    private fun resolveLocalWifiIpv4(): String? {
        return runCatching {
            NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
                .filter { it.isUp && !it.isLoopback }
                .flatMap { it.inetAddresses.toList() }
                .firstOrNull { it is Inet4Address && !it.isLoopbackAddress }
                ?.hostAddress
        }.getOrNull()
    }

    private val REMOTE_HTML_PAGE = """
        <!doctype html>
        <html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
        <title>Ayora Studio Remote</title>
        <style>
          :root{color-scheme:dark}
          body{margin:0;background:#0b0c10;color:#f1f5f9;font-family:system-ui,-apple-system,sans-serif;padding:16px;max-width:520px;margin-inline:auto}
          .card{background:#14161d;border:1px solid rgba(255,255,255,0.08);border-radius:20px;padding:16px;margin-bottom:14px}
          .hero{display:flex;gap:14px;align-items:center}
          #art{width:84px;height:84px;border-radius:14px;object-fit:cover;background:#1e222d;flex-shrink:0;border:1px solid rgba(255,255,255,0.10)}
          .meta{min-width:0;flex:1}
          h2{margin:0 0 4px;font-size:18px;white-space:nowrap;overflow:hidden;text-overflow:ellipsis}
          .sub{color:#94a3b8;font-size:13px;white-space:nowrap;overflow:hidden;text-overflow:ellipsis}
          .row{display:flex;gap:10px;align-items:center;justify-content:center;margin-top:14px}
          button{background:#1e222d;color:#f1f5f9;border:1px solid rgba(255,255,255,0.08);border-radius:14px;padding:11px 18px;font-size:14px;font-weight:600;cursor:pointer}
          button.primary{background:#38bdf8;color:#05141c;border-color:transparent;flex:1}
          .slider-label{display:flex;justify-content:space-between;font-size:13px;margin-top:10px;color:#cbd5e1}
          .mono{font-variant-numeric:tabular-nums;font-family:ui-monospace,SFMono-Regular,monospace;font-weight:700}
          input[type=range]{width:100%;margin-top:4px;accent-color:#38bdf8}
          input.bt{accent-color:#fb923c}
          .search-row{display:flex;gap:8px}
          input[type=search]{flex:1;background:#0f1117;color:#f1f5f9;border:1px solid rgba(255,255,255,0.12);border-radius:12px;padding:10px 12px;font-size:14px}
          .list{margin-top:8px;display:flex;flex-direction:column;gap:6px;max-height:240px;overflow-y:auto}
          .item{padding:10px 12px;border-radius:12px;background:#1a1e29;cursor:pointer;display:flex;flex-direction:column;gap:2px}
          .item.active{border:1px solid rgba(56,189,248,0.5);background:rgba(56,189,248,0.12)}
          .ititle{font-size:14px;font-weight:600;white-space:nowrap;overflow:hidden;text-overflow:ellipsis}
          .isub{font-size:12px;color:#94a3b8;white-space:nowrap;overflow:hidden;text-overflow:ellipsis}
        </style></head>
        <body>
          <div class="card">
            <div class="hero">
              <img id="art" alt="Album artwork" src="/api/art">
              <div class="meta">
                <h2 id="title">Ayora</h2>
                <div class="sub" id="artist">Connecting...</div>
                <div class="sub" id="album" style="margin-top:2px;font-size:11px;opacity:.75"></div>
              </div>
            </div>
            <div class="row">
              <button id="prevBtn">Prev</button>
              <button class="primary" id="playBtn">Play / Pause</button>
              <button id="nextBtn">Next</button>
            </div>
          </div>

          <div class="card">
            <div class="slider-label"><span>Tablet Speaker</span><span class="mono" style="color:#38bdf8" id="spkVal">100%</span></div>
            <input type="range" id="spk" min="0" max="150">
            <div class="slider-label"><span>Bluetooth Soundbar</span><span class="mono" style="color:#fb923c" id="btVal">100%</span></div>
            <input type="range" class="bt" id="bt" min="0" max="150">
            <div class="slider-label"><span>Bluetooth Sync Delay</span><span class="mono" style="color:#38bdf8" id="delVal">220 ms</span></div>
            <input type="range" id="del" min="0" max="550">
          </div>

          <div class="card">
            <div style="font-weight:700;margin-bottom:8px">Search Tablet Library</div>
            <div class="search-row">
              <input type="search" id="searchInput" placeholder="Search song, artist, or album..." maxlength="64">
              <button id="searchBtn">Go</button>
            </div>
            <div class="list" id="searchResults"></div>
          </div>

          <div class="card">
            <div style="font-weight:700;margin-bottom:6px">Up Next Queue</div>
            <div class="list" id="queue"></div>
          </div>

          <script>
            let lastTrackId = '';
            const titleEl = document.getElementById('title');
            const artistEl = document.getElementById('artist');
            const albumEl = document.getElementById('album');
            const artEl = document.getElementById('art');
            const playBtn = document.getElementById('playBtn');
            const spk = document.getElementById('spk');
            const bt = document.getElementById('bt');
            const del = document.getElementById('del');
            const spkVal = document.getElementById('spkVal');
            const btVal = document.getElementById('btVal');
            const delVal = document.getElementById('delVal');
            const queueEl = document.getElementById('queue');
            const searchInput = document.getElementById('searchInput');
            const searchResultsEl = document.getElementById('searchResults');

            async function cmd(u){
              const r = await fetch(u);
              if(r.ok) render(await r.json());
            }

            async function runSearch(){
              const q = searchInput.value.trim();
              const r = await fetch('/api/search?q=' + encodeURIComponent(q));
              if(!r.ok) return;
              const data = await r.json();
              searchResultsEl.replaceChildren();
              (data.results || []).forEach(item => {
                const row = document.createElement('div');
                row.className = 'item';
                const t = document.createElement('div');
                t.className = 'ititle';
                t.textContent = item.title;
                const s = document.createElement('div');
                s.className = 'isub';
                s.textContent = item.artist + (item.album ? ' • ' + item.album : '');
                row.appendChild(t);
                row.appendChild(s);
                row.addEventListener('click', () => cmd('/api/play/' + encodeURIComponent(item.id)));
                searchResultsEl.appendChild(row);
              });
            }

            function render(s){
              titleEl.textContent = s.title || 'Ayora';
              artistEl.textContent = s.artist || 'Ready';
              albumEl.textContent = s.album || '';
              playBtn.textContent = s.isPlaying ? 'Pause' : 'Play';
              if(s.trackId && s.trackId !== lastTrackId){
                lastTrackId = s.trackId;
                artEl.src = '/api/art?t=' + encodeURIComponent(s.trackId);
              }
              spk.value = s.spkVol; spkVal.textContent = s.spkVol + '%';
              bt.value = s.btVol; btVal.textContent = s.btVol + '%';
              del.value = s.delayMs; delVal.textContent = s.delayMs + ' ms';

              queueEl.replaceChildren();
              (s.queue || []).forEach(q => {
                const row = document.createElement('div');
                row.className = q.index === s.queueIndex ? 'item active' : 'item';
                const t = document.createElement('div');
                t.className = 'ititle';
                t.textContent = (q.index === s.queueIndex ? '▶ ' : '') + q.title;
                const sub = document.createElement('div');
                sub.className = 'isub';
                sub.textContent = q.artist;
                row.appendChild(t);
                row.appendChild(sub);
                row.addEventListener('click', () => cmd('/api/queue/' + q.index));
                queueEl.appendChild(row);
              });
            }

            document.getElementById('prevBtn').addEventListener('click', () => cmd('/api/prev'));
            playBtn.addEventListener('click', () => cmd('/api/toggle'));
            document.getElementById('nextBtn').addEventListener('click', () => cmd('/api/next'));
            spk.addEventListener('input', e => cmd('/api/vol/spk/' + e.target.value));
            bt.addEventListener('input', e => cmd('/api/vol/bt/' + e.target.value));
            del.addEventListener('input', e => cmd('/api/delay/' + e.target.value));
            document.getElementById('searchBtn').addEventListener('click', runSearch);
            searchInput.addEventListener('keydown', e => { if(e.key === 'Enter') runSearch(); });

            setInterval(() => cmd('/api/state'), 2000);
            cmd('/api/state');
          </script>
        </body></html>
    """.trimIndent()
}
