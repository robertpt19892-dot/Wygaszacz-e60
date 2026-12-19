package com.example.bmwe60cockpit

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.*
import android.media.MediaPlayer
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.view.*
import android.widget.*
import java.io.File
import kotlin.math.abs

class BmwIDriveCrossView(c: Context, private val onAction: (Int) -> Unit) : View(c) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private var activeDir = -1
    private var downX = 0f
    private var downY = 0f
    var saverPaused: Boolean = false

    override fun onDraw(cv: Canvas) {
        val cx = width / 2f
        val cy = height / 2f
        val r = minOf(cx, cy) - 10f
        if (r <= 20f) return
        p.style = Paint.Style.FILL
        p.setShadowLayer(14f, 0f, 8f, Color.parseColor("#CC000000"))
        p.shader = RadialGradient(
            cx, cy, r,
            intArrayOf(Color.parseColor("#070A10"), Color.parseColor("#111927"), Color.parseColor("#2A3B54")),
            floatArrayOf(0.35f, 0.78f, 1f), Shader.TileMode.CLAMP
        )
        cv.drawCircle(cx, cy, r, p)
        p.shader = null
        p.clearShadowLayer()
        p.style = Paint.Style.STROKE
        p.strokeWidth = r * 0.06f
        p.shader = LinearGradient(
            cx - r, cy - r, cx + r, cy + r,
            intArrayOf(Color.parseColor("#94A3B8"), Color.parseColor("#1E293B"), Color.parseColor("#64748B")),
            null, Shader.TileMode.CLAMP
        )
        cv.drawCircle(cx, cy, r * 0.96f, p)
        p.shader = null

        val dirs = listOf(Triple(0, "▲", "TEL / BT"), Triple(1, "▶", "NAVI"), Triple(2, "◀", "MUZYKA"))
        dirs.forEach { (id, arrow, lbl) ->
            val isAct = activeDir == id
            p.style = Paint.Style.FILL
            p.textAlign = Paint.Align.CENTER
            p.typeface = Typeface.DEFAULT_BOLD
            p.color = if (isAct) Color.parseColor("#E21B22") else Color.WHITE
            when (id) {
                0 -> {
                    p.textSize = r * 0.16f
                    cv.drawText(arrow, cx, cy - r * 0.64f, p)
                    p.textSize = r * 0.11f
                    cv.drawText(lbl, cx, cy - r * 0.46f, p)
                }
                1 -> {
                    p.textSize = r * 0.16f
                    cv.drawText(arrow, cx + r * 0.68f, cy + 6f, p)
                    p.textSize = r * 0.10f
                    cv.drawText(lbl, cx + r * 0.58f, cy + r * 0.24f, p)
                }
                2 -> {
                    p.textSize = r * 0.16f
                    cv.drawText(arrow, cx - r * 0.68f, cy + 6f, p)
                    p.textSize = r * 0.10f
                    cv.drawText(lbl, cx - r * 0.56f, cy + r * 0.24f, p)
                }
            }
        }

        val lr = r * 0.30f
        p.style = Paint.Style.FILL
        p.setShadowLayer(10f, 0f, 4f, Color.BLACK)
        p.shader = LinearGradient(
            cx - lr, cy - lr, cx + lr, cy + lr,
            intArrayOf(Color.WHITE, Color.parseColor("#64748B"), Color.parseColor("#E2E8F0")),
            null, Shader.TileMode.CLAMP
        )
        cv.drawCircle(cx, cy, lr, p)
        p.shader = null
        p.clearShadowLayer()
        p.color = Color.parseColor("#090D16")
        cv.drawCircle(cx, cy, lr * 0.89f, p)
        val ir = lr * 0.62f
        val rc = RectF(cx - ir, cy - ir, cx + ir, cy + ir)
        p.color = Color.parseColor("#008AC9")
        cv.drawArc(rc, 180f, 90f, true, p)
        cv.drawArc(rc, 0f, 90f, true, p)
        p.color = Color.WHITE
        cv.drawArc(rc, 270f, 90f, true, p)
        cv.drawArc(rc, 90f, 90f, true, p)
        p.shader = LinearGradient(cx, cy - lr, cx, cy + lr * 0.2f, Color.parseColor("#55FFFFFF"), Color.TRANSPARENT, Shader.TileMode.CLAMP)
        cv.drawCircle(cx, cy, lr * 0.88f, p)
        p.shader = null
        if (saverPaused) {
            p.style = Paint.Style.STROKE
            p.strokeWidth = 3f
            p.color = Color.parseColor("#F59E0B")
            cv.drawCircle(cx, cy, lr * 1.08f, p)
            p.style = Paint.Style.FILL
            p.textAlign = Paint.Align.CENTER
            p.color = Color.parseColor("#F59E0B")
            p.textSize = r * 0.09f
            cv.drawText("PAUZA EKR.", cx, cy + r * 0.55f, p)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(ev: MotionEvent): Boolean {
        val cx = width / 2f
        val cy = height / 2f
        when (ev.action) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.x
                downY = ev.y
                activeDir = detectDir(ev.x - cx, ev.y - cy, cx * 0.34f)
                invalidate()
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = ev.x - downX
                val dy = ev.y - downY
                if (abs(dx) > 22 || abs(dy) > 22) {
                    activeDir = if (abs(dx) > abs(dy)) (if (dx > 0) 1 else 2) else (if (dy < 0) 0 else 3)
                    invalidate()
                }
                return true
            }
            MotionEvent.ACTION_UP -> {
                val dir = activeDir
                activeDir = -1
                invalidate()
                if (dir in 0..3) onAction(dir)
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                activeDir = -1
                invalidate()
                return true
            }
        }
        return super.onTouchEvent(ev)
    }

    private fun detectDir(dx: Float, dy: Float, centerR: Float): Int =
        if (abs(dx) < centerR && abs(dy) < centerR) 3
        else if (abs(dx) > abs(dy)) (if (dx > 0) 1 else 2)
        else (if (dy < 0) 0 else 3)
}

class Round3dMediaButton(
    c: Context,
    var symbolType: Int,
    private val holdSymbolType: Int = -1,
    private val onHoldStep: (() -> Unit)? = null,
    private val onTap: () -> Unit
) : View(c) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private var pressed = false
    private var didHold = false
    private val h = Handler(Looper.getMainLooper())
    private val holdRun = object : Runnable {
        override fun run() {
            if (pressed && onHoldStep != null) {
                didHold = true
                onHoldStep.invoke()
                invalidate()
                h.postDelayed(this, 260)
            }
        }
    }

    fun setIconType(t: Int) {
        if (symbolType != t) {
            symbolType = t
            invalidate()
        }
    }

    override fun onDraw(cv: Canvas) {
        val cx = width / 2f
        val cy = height / 2f
        val r = minOf(cx, cy) - 6f
        if (r <= 12f) return
        p.style = Paint.Style.FILL
        p.setShadowLayer(12f, 0f, 6f, Color.parseColor("#CC000000"))
        p.shader = RadialGradient(
            cx, cy, r,
            intArrayOf(Color.parseColor("#66070A10"), Color.parseColor("#99152033"), Color.parseColor("#CC334155")),
            floatArrayOf(0.3f, 0.75f, 1f), Shader.TileMode.CLAMP
        )
        cv.drawCircle(cx, cy, r, p)
        p.shader = null
        p.clearShadowLayer()
        p.style = Paint.Style.STROKE
        p.strokeWidth = r * 0.08f
        p.shader = LinearGradient(
            cx - r, cy - r, cx + r, cy + r,
            intArrayOf(Color.parseColor("#94A3B8"), Color.parseColor("#1E293B"), Color.parseColor("#64748B")),
            null, Shader.TileMode.CLAMP
        )
        cv.drawCircle(cx, cy, r * 0.94f, p)
        p.shader = null
        if (pressed) {
            p.color = Color.parseColor("#E21B22")
            cv.drawCircle(cx, cy, r * 0.94f, p)
        }
        p.style = Paint.Style.FILL
        p.color = Color.WHITE
        val s = r * 0.34f
        val activeSym = if (didHold && holdSymbolType >= 0) holdSymbolType else symbolType
        when (activeSym) {
            0 -> {
                cv.drawRect(cx - s * 0.85f, cy - s * 0.65f, cx - s * 0.55f, cy + s * 0.65f, p)
                val path = Path().apply { moveTo(cx + s * 0.7f, cy - s * 0.7f); lineTo(cx - s * 0.35f, cy); lineTo(cx + s * 0.7f, cy + s * 0.7f); close() }
                cv.drawPath(path, p)
            }
            1 -> {
                val path = Path().apply { moveTo(cx - s * 0.45f, cy - s * 0.75f); lineTo(cx + s * 0.8f, cy); lineTo(cx - s * 0.45f, cy + s * 0.75f); close() }
                cv.drawPath(path, p)
            }
            2 -> {
                cv.drawRect(cx - s * 0.6f, cy - s * 0.68f, cx - s * 0.18f, cy + s * 0.68f, p)
                cv.drawRect(cx + s * 0.18f, cy - s * 0.68f, cx + s * 0.6f, cy + s * 0.68f, p)
            }
            3 -> {
                cv.drawRect(cx + s * 0.55f, cy - s * 0.65f, cx + s * 0.85f, cy + s * 0.65f, p)
                val path = Path().apply { moveTo(cx - s * 0.7f, cy - s * 0.7f); lineTo(cx + s * 0.35f, cy); lineTo(cx - s * 0.7f, cy + s * 0.7f); close() }
                cv.drawPath(path, p)
            }
            4 -> {
                val p1 = Path().apply { moveTo(cx, cy - s * 0.65f); lineTo(cx - s * 0.85f, cy); lineTo(cx, cy + s * 0.65f); close() }
                val p2 = Path().apply { moveTo(cx + s * 0.8f, cy - s * 0.65f); lineTo(cx - s * 0.05f, cy); lineTo(cx + s * 0.8f, cy + s * 0.65f); close() }
                cv.drawPath(p1, p); cv.drawPath(p2, p)
            }
            5 -> {
                val p1 = Path().apply { moveTo(cx, cy - s * 0.65f); lineTo(cx + s * 0.85f, cy); lineTo(cx, cy + s * 0.65f); close() }
                val p2 = Path().apply { moveTo(cx - s * 0.8f, cy - s * 0.65f); lineTo(cx + s * 0.05f, cy); lineTo(cx - s * 0.8f, cy + s * 0.65f); close() }
                cv.drawPath(p1, p); cv.drawPath(p2, p)
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(ev: MotionEvent): Boolean {
        when (ev.action) {
            MotionEvent.ACTION_DOWN -> {
                pressed = true; didHold = false
                animate().scaleX(0.92f).scaleY(0.92f).setDuration(80).start()
                invalidate()
                if (onHoldStep != null) h.postDelayed(holdRun, 450)
                return true
            }
            MotionEvent.ACTION_UP -> {
                h.removeCallbacks(holdRun); val wasHold = didHold; pressed = false; didHold = false
                animate().scaleX(1f).scaleY(1f).setDuration(100).start()
                invalidate()
                if (!wasHold) onTap()
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                h.removeCallbacks(holdRun); pressed = false; didHold = false
                animate().scaleX(1f).scaleY(1f).setDuration(100).start()
                invalidate()
                return true
            }
        }
        return super.onTouchEvent(ev)
    }
}

class E60MusicEngine(private val ctx: Context, private val prefs: SharedPreferences) {
    data class Track(val title: String, val path: String, val uri: android.net.Uri? = null)

    val tracks = mutableListOf<Track>()
    private val mainHandler = Handler(Looper.getMainLooper())
    private var player: MediaPlayer? = null
    private var bassBoost: android.media.audiofx.BassBoost? = null
    private var equalizer: android.media.audiofx.Equalizer? = null
    var currentIdx = -1
    var selectedIdx = -1
    var isPlaying = false
    var onStateChanged: (() -> Unit)? = null
    private var mediaSession: android.media.session.MediaSession? = null
    private var loadGeneration = 0

    fun claimMediaControls(onKey: (Int) -> Unit) {
        try {
            val am = ctx.getSystemService(Context.AUDIO_SERVICE) as? android.media.AudioManager
            @Suppress("DEPRECATION")
            am?.requestAudioFocus(null, android.media.AudioManager.STREAM_MUSIC, android.media.AudioManager.AUDIOFOCUS_GAIN)
            if (mediaSession == null) {
                mediaSession = android.media.session.MediaSession(ctx, "CocpitE60Session").apply {
                    setCallback(object : android.media.session.MediaSession.Callback() {
                        override fun onPlay() { togglePlay() }
                        override fun onPause() { togglePlay() }
                        override fun onSkipToNext() { next() }
                        override fun onSkipToPrevious() { prev() }
                        override fun onFastForward() { seekBy(5000) }
                        override fun onRewind() { seekBy(-5000) }
                        override fun onMediaButtonEvent(mediaButtonIntent: Intent): Boolean {
                            return try {
                                @Suppress("DEPRECATION")
                                val ke = mediaButtonIntent.getParcelableExtra<KeyEvent>(Intent.EXTRA_KEY_EVENT)
                                if (ke != null && ke.action == KeyEvent.ACTION_DOWN) onKey(ke.keyCode)
                                true
                            } catch (_: Throwable) { false }
                        }
                    })
                    setPlaybackState(
                        android.media.session.PlaybackState.Builder()
                            .setActions(511L)
                            .setState(android.media.session.PlaybackState.STATE_PLAYING, 0L, 1f)
                            .build()
                    )
                    isActive = true
                }
            } else {
                mediaSession?.isActive = true
            }
        } catch (_: Throwable) {}
    }

    private var currentVol = 1.0f
    private var volAnim: Runnable? = null

    fun isShuffle(): Boolean = prefs.getBoolean("pl_shuffle", false)
    fun isRepeat(): Boolean = prefs.getBoolean("pl_repeat", true)
    fun isAutoNextFolder(): Boolean = prefs.getBoolean("pl_next_folder", true)
    fun getBassLevel(): Int = prefs.getInt("eq_bass", 50)
    fun getTrebleLevel(): Int = prefs.getInt("eq_treble", 50)
    fun setBassLevel(v: Int) { prefs.edit().putInt("eq_bass", v.coerceIn(0, 100)).apply(); applyAudioEffects() }
    fun setTrebleLevel(v: Int) { prefs.edit().putInt("eq_treble", v.coerceIn(0, 100)).apply(); applyAudioEffects() }

    fun savePlaybackState() {
        val pos = try { player?.currentPosition ?: prefs.getInt("last_track_pos", 0) } catch (_: Throwable) { 0 }
        val curPath = tracks.getOrNull(currentIdx)?.path ?: (prefs.getString("last_track_path", "") ?: "")
        prefs.edit().putString("last_track_path", curPath).putInt("last_track_pos", pos).putBoolean("was_playing", isPlaying).apply()
    }

    private fun applyAudioEffects() {
        val sid = try { player?.audioSessionId ?: 0 } catch (_: Throwable) { 0 }
        if (sid <= 0) return
        try {
            if (bassBoost == null) bassBoost = android.media.audiofx.BassBoost(0, sid).apply { enabled = true }
            bassBoost?.setStrength((getBassLevel() * 10).toShort())
        } catch (_: Throwable) {}
        try {
            if (equalizer == null) equalizer = android.media.audiofx.Equalizer(0, sid).apply { enabled = true }
            equalizer?.let { eq ->
                val bands = eq.numberOfBands.toInt()
                val range = eq.bandLevelRange
                if (bands > 0 && range.size >= 2) {
                    val lvl = (range[0] + ((range[1] - range[0]) * (getTrebleLevel() / 100f))).toInt().toShort()
                    eq.setBandLevel((bands - 1).toShort(), lvl)
                }
            }
        } catch (_: Throwable) {}
    }

    fun sortTracks(ascending: Boolean) {
        val curPath = tracks.getOrNull(currentIdx)?.path
        if (ascending) tracks.sortBy { it.title.lowercase() } else tracks.sortByDescending { it.title.lowercase() }
        if (curPath != null) {
            currentIdx = tracks.indexOfFirst { it.path == curPath }.coerceAtLeast(0)
            selectedIdx = currentIdx
        }
        onStateChanged?.invoke()
    }

    fun seekBy(deltaMs: Int) {
        player?.let { p ->
            try {
                val dur = p.duration
                if (dur > 0) {
                    p.seekTo((p.currentPosition + deltaMs).coerceIn(0, (dur - 200).coerceAtLeast(0)))
                    savePlaybackState()
                }
            } catch (_: Throwable) {}
        }
    }

    fun fadeToVolume(target: Float, durationMs: Long = 350) {
        volAnim?.let { mainHandler.removeCallbacks(it) }
        val start = currentVol
        val steps = 10
        val delay = (durationMs / steps).coerceAtLeast(15L)
        var s = 0
        val r = object : Runnable {
            override fun run() {
                s++
                currentVol = start + (target - start) * (s.toFloat() / steps).coerceIn(0f, 1f)
                try { player?.setVolume(currentVol, currentVol) } catch (_: Throwable) {}
                if (s < steps) mainHandler.postDelayed(this, delay)
            }
        }
        volAnim = r
        mainHandler.post(r)
    }

    fun getRootMusicDir(): File {
        val saved = prefs.getString("music_root_dir", "") ?: ""
        if (saved.isNotEmpty() && File(saved).exists()) return File(saved)
        return Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC)
    }

    fun listSubfolders(base: File): List<File> {
        val list = mutableListOf<File>()
        try {
            if (base.exists() && base.isDirectory) {
                list.add(base)
                base.listFiles()?.filter { it.isDirectory && !it.name.startsWith(".") }?.sortedBy { it.name }?.let { list.addAll(it) }
            }
        } catch (_: Throwable) {}
        return list
    }
    fun loadTreeUri(treeUri: android.net.Uri, autoRestoreTrack: Boolean = false) {
        val gen = ++loadGeneration
        prefs.edit().putString("active_tree_uri", treeUri.toString()).putString("active_playlist_dir", "").apply()
        Thread {
            val loaded = mutableListOf<Track>()
            val exts = setOf("mp3", "flac", "wav", "m4a", "ogg", "aac", "wma")
            try {
                val docId = android.provider.DocumentsContract.getTreeDocumentId(treeUri)
                val childrenUri = android.provider.DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, docId)
                ctx.contentResolver.query(
                    childrenUri,
                    arrayOf(
                        android.provider.DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                        android.provider.DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                        android.provider.DocumentsContract.Document.COLUMN_MIME_TYPE
                    ), null, null, null
                )?.use { c ->
                    while (c.moveToNext()) {
                        val id = c.getString(0) ?: continue
                        val name = c.getString(1) ?: continue
                        val mime = c.getString(2) ?: ""
                        if (mime.startsWith("audio/") || exts.contains(name.substringAfterLast('.', "").lowercase())) {
                            val fileUri = android.provider.DocumentsContract.buildDocumentUriUsingTree(treeUri, id)
                            loaded.add(Track(name.substringBeforeLast('.'), fileUri.toString(), fileUri))
                        }
                    }
                }
                loaded.sortBy { it.title.lowercase() }
            } catch (_: Throwable) {}
            mainHandler.post {
                if (gen != loadGeneration) return@post
                tracks.clear()
                tracks.addAll(loaded)
                finishLoad(autoRestoreTrack)
            }
        }.start()
    }

    fun loadFolder(dir: File, autoRestoreTrack: Boolean = false) {
        val gen = ++loadGeneration
        prefs.edit().putString("active_playlist_dir", dir.absolutePath).putString("active_tree_uri", "").apply()
        Thread {
            val loaded = mutableListOf<Track>()
            val exts = setOf("mp3", "flac", "wav", "m4a", "ogg", "aac", "wma")
            val seen = mutableSetOf<String>()
            try {
                if (dir.exists() && dir.isDirectory) {
                    dir.listFiles()
                        ?.filter { it.isFile && exts.contains(it.extension.lowercase()) }
                        ?.sortedBy { it.name.lowercase() }
                        ?.forEach { f ->
                            if (seen.add(f.absolutePath)) {
                                loaded.add(Track(f.nameWithoutExtension, f.absolutePath, null))
                            }
                        }
                }
            } catch (_: Throwable) {}

            if (loaded.isEmpty()) {
                try {
                    val colId = android.provider.MediaStore.Audio.Media._ID
                    val colTitle = android.provider.MediaStore.Audio.Media.TITLE
                    val colData = android.provider.MediaStore.Audio.Media.DATA
                    ctx.contentResolver.query(
                        android.provider.MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                        arrayOf(colId, colTitle, colData),
                        "$colData LIKE ?",
                        arrayOf("%/${dir.name}/%"),
                        "$colTitle ASC"
                    )?.use { c ->
                        val iId = c.getColumnIndex(colId)
                        val iT = c.getColumnIndex(colTitle)
                        val iD = c.getColumnIndex(colData)
                        while (c.moveToNext()) {
                            val p = if (iD >= 0) c.getString(iD) ?: "" else ""
                            if (p.isNotEmpty() && seen.add(p)) {
                                val id = if (iId >= 0) c.getLong(iId) else -1L
                                val u = if (id >= 0) android.content.ContentUris.withAppendedId(android.provider.MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id) else null
                                loaded.add(Track((if (iT >= 0) c.getString(iT) else null) ?: File(p).nameWithoutExtension, p, u))
                            }
                        }
                    }
                } catch (_: Throwable) {}
            }

            mainHandler.post {
                if (gen != loadGeneration) return@post
                tracks.clear()
                tracks.addAll(loaded)
                finishLoad(autoRestoreTrack)
            }
        }.start()
    }

    private fun finishLoad(autoRestoreTrack: Boolean) {
        if (autoRestoreTrack && tracks.isNotEmpty()) {
            val lastPath = prefs.getString("last_track_path", "") ?: ""
            val idx = tracks.indexOfFirst { it.path == lastPath }
            currentIdx = if (idx >= 0) idx else 0
            selectedIdx = currentIdx
            playIndex(currentIdx, prefs.getBoolean("was_playing", false), prefs.getInt("last_track_pos", 0))
            return
        }
        currentIdx = if (tracks.isNotEmpty()) 0 else -1
        selectedIdx = currentIdx
        onStateChanged?.invoke()
    }

    fun restoreLastSession() {
        val treeStr = prefs.getString("active_tree_uri", "") ?: ""
        if (treeStr.isNotEmpty()) {
            loadTreeUri(android.net.Uri.parse(treeStr), true)
            return
        }
        val savedDir = prefs.getString("active_playlist_dir", "") ?: ""
        val dir = if (savedDir.isNotEmpty() && File(savedDir).exists()) File(savedDir) else getRootMusicDir()
        loadFolder(dir, autoRestoreTrack = true)
    }

    fun copyCurrentToFavorites(): Boolean {
        val idx = if (selectedIdx in tracks.indices) selectedIdx else currentIdx
        if (idx !in tracks.indices) return false
        val tr = tracks[idx]
        val wasPlaying = isPlaying && idx == currentIdx
        val savedPos = try { if (wasPlaying) player?.currentPosition ?: 0 else 0 } catch (_: Throwable) { 0 }
        if (wasPlaying) { try { player?.pause() } catch (_: Throwable) {} }
        val ok = try {
            val fav = File(getRootMusicDir(), "Ulubione")
            if (!fav.exists()) fav.mkdirs()
            val name = if (tr.title.contains('.')) tr.title else tr.title + ".mp3"
            val dst = File(fav, name)
            if (tr.uri != null) {
                ctx.contentResolver.openInputStream(tr.uri)?.use { i -> dst.outputStream().use { o -> i.copyTo(o) } }
            } else {
                val src = File(tr.path)
                if (!src.exists()) false else { src.inputStream().use { i -> dst.outputStream().use { o -> i.copyTo(o) } }; true }
            }
            android.media.MediaScannerConnection.scanFile(ctx, arrayOf(dst.absolutePath), null, null)
            dst.exists() && dst.length() > 0L
        } catch (_: Throwable) { false }
        if (wasPlaying) { try { player?.seekTo(savedPos); player?.start() } catch (_: Throwable) {} }
        return ok
    }

    fun deleteCurrentFromDisk(): Boolean {
        val idx = if (selectedIdx in tracks.indices) selectedIdx else currentIdx
        if (idx !in tracks.indices) return false
        val tr = tracks[idx]
        val wasPlaying = isPlaying
        val isLoadedTrack = (idx == currentIdx)
        if (isLoadedTrack) {
            releasePlayerSafe()
            isPlaying = false
        }
        val ok = try {
            if (tr.uri != null) android.provider.DocumentsContract.deleteDocument(ctx.contentResolver, tr.uri)
            else { val f = File(tr.path); if (f.exists()) f.delete() else true }
        } catch (_: Throwable) { false }
        tracks.removeAt(idx)
        if (tracks.isEmpty()) {
            currentIdx = -1
            selectedIdx = -1
        } else {
            if (idx < currentIdx) currentIdx -= 1
            currentIdx = currentIdx.coerceIn(0, tracks.size - 1)
            selectedIdx = idx.coerceIn(0, tracks.size - 1)
            if (isLoadedTrack && wasPlaying) playIndex(currentIdx, true)
        }
        savePlaybackState()
        onStateChanged?.invoke()
        return ok
    }

    private fun releasePlayerSafe() {
        try { bassBoost?.release() } catch (_: Throwable) {}
        bassBoost = null
        try { equalizer?.release() } catch (_: Throwable) {}
        equalizer = null
        try { player?.stop() } catch (_: Throwable) {}
        try { player?.reset() } catch (_: Throwable) {}
        try { player?.release() } catch (_: Throwable) {}
        player = null
    }

    fun onTrackClicked(idx: Int) {
        if (idx !in tracks.indices) return
        if (idx == currentIdx) {
            selectedIdx = idx
            togglePlay()
        } else {
            playIndex(idx, true)
        }
    }

    fun playIndex(idx: Int, autoStart: Boolean = true, startPosMs: Int = 0) {
        if (tracks.isEmpty() || idx !in tracks.indices) return
        currentIdx = idx
        selectedIdx = idx
        prefs.edit()
            .putString("last_track_path", tracks[idx].path)
            .putInt("last_track_pos", startPosMs)
            .putBoolean("was_playing", autoStart)
            .apply()

        releasePlayerSafe()
        currentVol = 1.0f

        try {
            val tr = tracks[idx]
            val mp = MediaPlayer()
            mp.setOnErrorListener { _, _, _ ->
                isPlaying = false
                onStateChanged?.invoke()
                true
            }
            if (tr.uri != null) {
                mp.setDataSource(ctx, tr.uri)
            } else {
                val f = File(tr.path)
                if (!f.exists() || !f.canRead()) {
                    mp.release()
                    isPlaying = false
                    onStateChanged?.invoke()
                    return
                }
                mp.setDataSource(tr.path)
            }
            mp.prepare()
            val dur = mp.duration
            if (startPosMs > 0 && dur > 0 && startPosMs < dur) mp.seekTo(startPosMs)
            mp.setVolume(1.0f, 1.0f)
            mp.setOnCompletionListener { onTrackFinished() }
            if (autoStart) mp.start()
            player = mp
            isPlaying = autoStart
            applyAudioEffects()
        } catch (_: Throwable) {
            releasePlayerSafe()
            isPlaying = false
        }
        onStateChanged?.invoke()
    }

    private fun onTrackFinished() {
        if (tracks.isEmpty()) return
        if (isShuffle()) {
            playIndex(kotlin.random.Random.nextInt(tracks.size), true)
            return
        }
        if (currentIdx + 1 < tracks.size) {
            playIndex(currentIdx + 1, true)
            return
        }
        if (isAutoNextFolder()) {
            val savedDir = prefs.getString("active_playlist_dir", "") ?: ""
            val subs = listSubfolders(getRootMusicDir())
            val curPos = subs.indexOfFirst { it.absolutePath == savedDir }
            if (curPos >= 0 && subs.size > 1) {
                loadFolder(subs[(curPos + 1) % subs.size], false)
                return
            }
        }
        if (isRepeat()) {
            playIndex(0, true)
        } else {
            isPlaying = false
            onStateChanged?.invoke()
        }
    }

    fun togglePlay() {
        if (tracks.isEmpty()) return
        if (player == null) {
            playIndex(if (currentIdx >= 0) currentIdx else 0, true)
            return
        }
        try {
            player?.let { p ->
                if (p.isPlaying) {
                    p.pause()
                    isPlaying = false
                } else {
                    p.start()
                    isPlaying = true
                }
                savePlaybackState()
                onStateChanged?.invoke()
            }
        } catch (_: Throwable) {
            playIndex(if (currentIdx >= 0) currentIdx else 0, true)
        }
    }

    fun pauseOnBackground() {
        savePlaybackState()
        try {
            if (player?.isPlaying == true) {
                player?.pause()
                isPlaying = false
                onStateChanged?.invoke()
            }
        } catch (_: Throwable) {}
    }

    fun next() {
        if (tracks.isEmpty()) return
        if (isShuffle()) playIndex(kotlin.random.Random.nextInt(tracks.size), true)
        else playIndex((currentIdx + 1) % tracks.size, true)
    }

    fun prev() {
        if (tracks.isEmpty()) return
        playIndex(if (currentIdx - 1 < 0) tracks.size - 1 else currentIdx - 1, true)
    }

    fun currentTitle(): String =
        if (currentIdx in tracks.indices) tracks[currentIdx].title else "Brak utworów — otwórz playlistę"

    fun release() {
        try {
            mediaSession?.isActive = false
            mediaSession?.release()
            mediaSession = null
        } catch (_: Throwable) {}
        savePlaybackState()
        releasePlayerSafe()
    }
}

fun buildFolderChooserOverlay(ctx: Context, title: String, startDir: File, onFolderSelected: (File) -> Unit, onClose: () -> Unit): View {
    val bg = FrameLayout(ctx).apply { setBackgroundColor(Color.parseColor("#F5060911")); isClickable = true }
    var curDir = if (startDir.exists() && startDir.isDirectory) startDir else Environment.getExternalStorageDirectory()
    val mainBox = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; setPadding(40, 28, 40, 28) }
    val top = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
    top.addView(TextView(ctx).apply { text = title; setTextColor(Color.WHITE); textSize = 17f; typeface = Typeface.DEFAULT_BOLD; layoutParams = LinearLayout.LayoutParams(0, -2, 1f) })
    top.addView(make3dButton(ctx, "WYBIERZ TEN FOLDER", "#10B981", "#047857", "#6EE7B7") { onFolderSelected(curDir); onClose() }.apply { layoutParams = LinearLayout.LayoutParams(-2, -2).apply { rightMargin = 10 } })
    top.addView(make3dButton(ctx, "✕ ZAMKNIJ", "#475569", "#1E293B", "#94A3B8") { onClose() }.apply { layoutParams = LinearLayout.LayoutParams(-2, -2) })
    mainBox.addView(top)
    val tvPath = TextView(ctx).apply { text = curDir.absolutePath; setTextColor(Color.parseColor("#38BDF8")); textSize = 13f; setPadding(0, 8, 0, 10) }
    mainBox.addView(tvPath)
    val scroll = ScrollView(ctx).apply { layoutParams = LinearLayout.LayoutParams(-1, 0, 1f) }
    val listBox = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
    fun renderDir(dir: File) {
        curDir = dir
        tvPath.text = dir.absolutePath
        listBox.removeAllViews()
        dir.parentFile?.let { par -> if (par.canRead()) listBox.addView(make3dButton(ctx, "⬆  .. (Folder wyżej)", "#334155", "#1E293B", "#64748B") { renderDir(par) }) }
        dir.listFiles()?.filter { it.isDirectory && !it.name.startsWith(".") }?.sortedBy { it.name }?.forEach { sub ->
            listBox.addView(make3dButton(ctx, "📁  " + sub.name, "#1E293B", "#0F172A", "#64748B") { renderDir(sub) })
        }
    }
    renderDir(curDir)
    scroll.addView(listBox)
    mainBox.addView(scroll)
    bg.addView(mainBox, FrameLayout.LayoutParams(-1, -1))
    return bg
}

fun launchConfiguredNavi(ctx: Context, prefs: SharedPreferences, onPickNavi: () -> Unit) {
    val pkg = prefs.getString("navi_pkg", "") ?: ""
    if (pkg.isNotEmpty()) {
        ctx.packageManager.getLaunchIntentForPackage(pkg)?.apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }?.let {
            ctx.startActivity(it)
            return
        }
    }
    onPickNavi()
}

fun buildNaviPickerOverlay(ctx: Context, prefs: SharedPreferences, onClose: () -> Unit): View {
    val bg = FrameLayout(ctx).apply { setBackgroundColor(Color.parseColor("#F5060911")); isClickable = true }
    val scroll = ScrollView(ctx)
    val box = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; setPadding(44, 32, 44, 44) }
    val top = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
    top.addView(TextView(ctx).apply { text = "WYBIERZ PROGRAM NAWIGACJI (▶ PRAWO)"; setTextColor(Color.WHITE); textSize = 17f; typeface = Typeface.DEFAULT_BOLD; layoutParams = LinearLayout.LayoutParams(0, -2, 1f) })
    top.addView(make3dButton(ctx, "✕ ZAMKNIJ", "#475569", "#1E293B", "#94A3B8") { onClose() }.apply { layoutParams = LinearLayout.LayoutParams(-2, -2) })
    box.addView(top)
    val pm = ctx.packageManager
    pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) }, 0)
        .sortedBy { it.loadLabel(pm).toString() }
        .forEach { info ->
            val pkgName = info.activityInfo.packageName
            if (pkgName != ctx.packageName) {
                box.addView(make3dButton(ctx, info.loadLabel(pm).toString(), "#1E293B", "#0F172A", "#64748B") {
                    prefs.edit().putString("navi_pkg", pkgName).apply()
                    onClose()
                    pm.getLaunchIntentForPackage(pkgName)?.apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }?.let { ctx.startActivity(it) }
                })
            }
        }
    scroll.addView(box)
    bg.addView(scroll, FrameLayout.LayoutParams(-1, -1))
    return bg
}
