package com.example.bmwe60cockpit

import android.annotation.SuppressLint
import android.app.ActivityOptions
import android.content.Context
import android.content.Intent
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.ToneGenerator
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.telephony.PhoneStateListener
import android.telephony.TelephonyManager
import android.text.TextUtils
import android.view.*
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.*
import java.io.File
import java.io.FileOutputStream
import kotlin.math.sin
import kotlin.random.Random

class CockpitManager(private val ctx: Context, private val isScreensaver: Boolean, private val onPickFile: ((Int) -> Unit)? = null) {
    val rootLayout = FrameLayout(ctx)
    private val prefs = ctx.getSharedPreferences("e60_cockpit_cfg", Context.MODE_PRIVATE)
    private val handler = Handler(Looper.getMainLooper())
    private val musicEngine = E60MusicEngine(ctx, prefs)
    private var radioPlayer: MediaPlayer? = null
    private var voiceAssistant: E60VoiceAssistant? = null
    private lateinit var bgImage: ImageView
    private lateinit var saverLayer: FrameLayout
    private lateinit var freeLayer: FrameLayout
    private lateinit var leftPanel: LinearLayout
    private lateinit var rightPanel: LinearLayout
    private lateinit var dimOverlay: View
    private lateinit var logoView: Bmw3dLogoView
    private lateinit var gEct: PerformanceGaugeView
    private lateinit var gEot: PerformanceGaugeView
    private lateinit var gVolt: PerformanceGaugeView
    private lateinit var gNm: PerformanceGaugeView
    private lateinit var gKm: PerformanceGaugeView
    private lateinit var analogClock: MStyleAnalogClockView
    private lateinit var digitalClock: DigitalClockView
    private var iDriveView: BmwIDriveCrossView? = null
    private var topBtns: View? = null
    private var homePlayerBox: LinearLayout? = null
    private var tvMarqueeTitle: TextView? = null
    private var btnPrevMedia: Round3dMediaButton? = null
    private var btnPlayMedia: Round3dMediaButton? = null
    private var btnNextMedia: Round3dMediaButton? = null

    private var playlistDrawer: LinearLayout? = null
    private var playlistListView: ListView? = null
    private var playlistAdapter: BaseAdapter? = null
    private var playlistSubView: ScrollView? = null
    private var playlistSubBox: LinearLayout? = null

    private var phoneDrawer: LinearLayout? = null
    private var phoneDrawerOpen = false
    private var embeddedRadioHost: FrameLayout? = null
    private var activeOverlay: View? = null
    private var browserFrame: FrameLayout? = null
    private var webViewRef: WebView? = null
    private var confirmOverlay: ViewGroup? = null
    private var confirmYesSelected = false
    private var confirmAction: (() -> Unit)? = null
    private var btnConfirmNo: Button? = null
    private var btnConfirmYes: Button? = null
    private var incomingCallBanner: LinearLayout? = null
    private var tvIncomingCaller: TextView? = null

    private var drawerOpen = false
    private var drawerModeInDrawer = 0
    private var userScrolledPlaylist = false
    private var drawerZone = 0
    private var sideBtnIdx = 0
    private var botBtnIdx = 0
    private val sideBtnsList = mutableListOf<Button>()
    private val botBtnsList = mutableListOf<Button>()

    private var saverPaused = false
    var lastKnobKeyInfo = "Brak (obróć lub wciśnij pokrętło)"
    private var canIllActive = false
    private var canLightInfo = "Oczekiwanie na CAN"
    private var manualLightTest = false
    private var learningStep = -1
    private var tvLearnPrompt: TextView? = null
    private var pendingBindKey: String = ""
    private var previewBar: LinearLayout? = null
    private var splashOverlay: FrameLayout? = null
    private var previewMode = false
    private var lightState = 0
    private var demoMode = false
    private var phase = 0.0
    private var selectedItem = 0
    private val colorPalette = listOf("#E21B22", "#00A3E0", "#FFFFFF", "#F59E0B", "#10B981", "#A855F7")

    private var inCallActive = false
    private var lastUserInteractionMs = System.currentTimeMillis()
    private var playlistStage = 0
    private var btAudioActive = false
    private var logcatCanActive = false
    private var initialBrightness = -1
    private val activeFocusList = mutableListOf<View>()
    private var activeFocusIdx = 0
    private var editingSeekBar: SeekBar? = null
    private var lastAppliedOverlayTitle = ""

    private fun getScaledPlaylistRowHeight(): Int {
        val dm = ctx.resources.displayMetrics
        val fontScale = ctx.resources.configuration.fontScale.coerceAtLeast(1.0f)
        return (44f * dm.density * fontScale).toInt().coerceAtLeast(64)
    }

    private fun scanFocusableControls(root: View?): List<View> {
        val res = mutableListOf<View>()
        if (root == null || root.visibility != View.VISIBLE) return res
        fun walk(v: View) {
            if (v.visibility != View.VISIBLE) return
            if (v is Button || v is Switch || v is SeekBar || (v is EditText && v.isFocusable)) {
                res.add(v)
                return
            }
            if (v is ViewGroup) {
                for (i in 0 until v.childCount) walk(v.getChildAt(i))
            }
        }
        walk(root)
        return res
    }

    private fun refreshUniversalFocus(resetIndex: Boolean = false) {
        val targetRoot: View? = activeOverlay ?: (if (phoneDrawerOpen) phoneDrawer else null)
        if (targetRoot == null) {
            activeFocusList.clear()
            editingSeekBar = null
            return
        }
        val list = scanFocusableControls(targetRoot)
        activeFocusList.clear()
        activeFocusList.addAll(list)
        if (resetIndex || activeFocusIdx !in activeFocusList.indices) {
            activeFocusIdx = 0
            editingSeekBar = null
        }
        activeFocusList.forEachIndexed { idx, v ->
            val focused = (idx == activeFocusIdx)
            val isEditingThis = (editingSeekBar != null && v === editingSeekBar)
            when (v) {
                is Button -> {
                    val stroke = when {
                        isEditingThis -> "#E21B22"
                        focused -> "#38BDF8"
                        else -> "#64748B"
                    }
                    v.background = makePlaylistInnerDrawable(20f, stroke, if (focused) 6 else 3)
                }
                is Switch -> {
                    v.setTextColor(if (focused) Color.parseColor("#38BDF8") else Color.WHITE)
                }
                is SeekBar -> {
                    v.alpha = if (focused) 1.0f else 0.72f
                    v.scaleY = if (isEditingThis) 1.35f else if (focused) 1.15f else 1.0f
                }
            }
        }
        val cur = activeFocusList.getOrNull(activeFocusIdx) ?: return
        var p = cur.parent
        while (p is View) {
            if (p is ScrollView) {
                val rect = Rect(0, 0, cur.width, cur.height)
                p.requestChildRectangleOnScreen(cur, rect, false)
                break
            }
            p = p.parent
        }
    }

    private fun handleUniversalRotary(step: Int): Boolean {
        val sb = editingSeekBar
        if (sb != null) {
            val delta = (sb.max / 20).coerceAtLeast(1) * step
            sb.progress = (sb.progress + delta).coerceIn(0, sb.max)
            return true
        }
        if (activeFocusList.isEmpty()) refreshUniversalFocus(true)
        if (activeFocusList.isEmpty()) return true
        activeFocusIdx = (activeFocusIdx + step + activeFocusList.size) % activeFocusList.size
        refreshUniversalFocus(false)
        return true
    }

    private fun handleUniversalCenterClick(): Boolean {
        if (activeFocusList.isEmpty()) refreshUniversalFocus(true)
        val cur = activeFocusList.getOrNull(activeFocusIdx) ?: return false
        if (cur is SeekBar) {
            editingSeekBar = if (editingSeekBar === cur) null else cur
            refreshUniversalFocus(false)
            Toast.makeText(ctx, if (editingSeekBar != null) "Obróć pokrętłem, aby zmienić wartość" else "Zatwierdzono", Toast.LENGTH_SHORT).show()
            return true
        }
        cur.performClick()
        handler.postDelayed({ refreshUniversalFocus(false) }, 120)
        return true
    }

    private val beepRunnable = object : Runnable {
        override fun run() {
            if (!manualLightTest) {
                try {
                    val curBr = Settings.System.getInt(ctx.contentResolver, Settings.System.SCREEN_BRIGHTNESS, -1)
                    if (initialBrightness < 0 && curBr > 0) initialBrightness = curBr
                    val uiNight = (ctx.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES
                    val sysIll = listOf("zq_ill_state", "ill_state", "car_light_state", "illumination_state", "backlight_state").any { k ->
                        try { Settings.System.getInt(ctx.contentResolver, k, 0) > 0 } catch (_: Throwable) { false }
                    }
                    val dimmedByCan = (curBr in 1..75 && initialBrightness > 85)
                    val detected = if (uiNight || sysIll || canIllActive || dimmedByCan) 1 else 0
                    canLightInfo = "CAN=$canIllActive SYS=$sysIll BR=$curBr/$initialBrightness"
                    if (detected != lightState) { lightState = detected; updateBackgroundPhoto() }
                } catch (_: Throwable) {}
            }
            if (!isScreensaver && ActiveCockpitBridge.isForeground && !inCallActive && lightState == 0 && prefs.getBoolean("beep_on", true)) {
                try {
                    val vol = prefs.getInt("beep_vol", 80).coerceIn(10, 100)
                    ToneGenerator(AudioManager.STREAM_ALARM, vol).startTone(ToneGenerator.TONE_PROP_BEEP2, 220)
                } catch (_: Exception) {}
            }
            handler.postDelayed(this, 3000)
        }
    }

    private val idleSaverRunnable = object : Runnable {
        override fun run() {
            if (!isScreensaver && ActiveCockpitBridge.isForeground) {
                val timeoutMs = try { Settings.System.getInt(ctx.contentResolver, Settings.System.SCREEN_OFF_TIMEOUT, 60000).toLong().coerceAtLeast(15000L) } catch (_: Throwable) { 60000L }
                val canLaunchSaver = !saverPaused && !inCallActive && !previewMode && activeOverlay == null && browserFrame == null && confirmOverlay == null
                if (canLaunchSaver && (System.currentTimeMillis() - lastUserInteractionMs) >= timeoutMs) {
                    lastUserInteractionMs = System.currentTimeMillis()
                    launchIndependentScreensaver()
                }
            }
            handler.postDelayed(this, 1000)
        }
    }

    private val demoRunnable = object : Runnable {
        override fun run() {
            if (!demoMode) return
            phase += 0.07
            val w = (sin(phase) + 1.0).toFloat() / 2f
            val maxNm = prefs.getInt("max_nm", 400).toFloat()
            gEct.setValue(86f + w * 8f); gEot.setValue(90f + w * 14f); gVolt.setValue(13.9f + w * 0.5f)
            val nm = 50f + w * (maxNm - 50f); val rpm = 850f + w * 3200f + Random.nextInt(-20, 20)
            gNm.setValue(nm); gKm.setValue((nm * rpm) / 7023f)
            handler.postDelayed(this, 60)
        }
    }

    init {
        rootLayout.isFocusable = true; rootLayout.isFocusableInTouchMode = true; rootLayout.requestFocus()
        try { E60SpeechBridge.readNotificationsEnabled = prefs.getBoolean("read_sms_tts", true) } catch (_: Throwable) {}
        try { voiceAssistant = E60VoiceAssistant(ctx, { onPickFile?.invoke(40) }) { cmd -> handleAppVoiceCommand(cmd) } } catch (_: Throwable) {}
        musicEngine.claimMediaControls { code -> handleHardwareKey(code, null) }
        musicEngine.onStateChanged = { userScrolledPlaylist = false; refreshPlayerAndPlaylist() }
        buildUI()
        try { musicEngine.restoreLastSession() } catch (_: Throwable) {}
        applySettings()
        try { setupCallMonitor() } catch (_: Throwable) {}
        handler.postDelayed(beepRunnable, 2000)
        if (!isScreensaver) {
            triggerBootSplash()
            if (prefs.getBoolean("navi_was_active", false)) handler.postDelayed({ launchConfiguredNavi(ctx, prefs) {} }, 2500)
        }
        try {
            val filter = android.content.IntentFilter().apply {
                addAction("com.zq.canbus.action.KEY"); addAction("com.zq.action.KEY_EVENT"); addAction("com.dofun.carsetting.KEY")
                addAction("android.intent.action.MEDIA_BUTTON"); addAction("com.zq.canbus.action.LIGHT"); addAction("com.zq.action.ILL_STATE"); addAction("com.dofun.carsetting.ILL")
                addAction("com.zq.bluetooth.action.CALL_STATE"); addAction("com.zq.bluetooth.action.INCOMING_CALL"); addAction("com.dofun.bluetooth.STATE")
                addAction("com.goodocom.gocsdk.action.HFP_STATE"); addAction("com.syu.bt.CALL_STATE")
                addAction("com.android.music.metachanged"); addAction("com.zq.bluetooth.action.META_CHANGED")
            }
            val rcv = object : android.content.BroadcastReceiver() {
                override fun onReceive(c: Context?, i: Intent?) {
                    val act = i?.action ?: ""
                    if (act.contains("LIGHT", true) || act.contains("ILL", true)) {
                        val st = i?.getIntExtra("state", i.getIntExtra("ill", i.getIntExtra("light", 1))) ?: 1
                        canIllActive = st > 0; manualLightTest = false; lightState = if (canIllActive) 1 else 0; updateBackgroundPhoto(); return
                    }
                    if (act.contains("META", true)) {
                        val tr = i?.getStringExtra("track") ?: i?.getStringExtra("title") ?: ""
                        val ar = i?.getStringExtra("artist") ?: ""
                        if (btAudioActive && tr.isNotEmpty()) {
                            tvMarqueeTitle?.text = if (ar.isNotEmpty()) "BT: $ar — $tr" else "BT: $tr"
                        }
                        return
                    }
                    if (act.contains("CALL", true) || act.contains("HFP", true) || act.contains("BLUETOOTH.STATE", true)) {
                        val st = i?.getIntExtra("state", i.getIntExtra("status", -1)) ?: -1
                        val num = i?.getStringExtra("number") ?: i?.getStringExtra("num") ?: ""
                        if (st == 1 || act.contains("INCOMING", true)) {
                            handleIncomingBtCall(num)
                        } else if (st == 2 || st == 3) {
                            inCallActive = true
                            incomingCallBanner?.visibility = View.GONE
                        } else if (st == 0) {
                            inCallActive = false
                            incomingCallBanner?.visibility = View.GONE
                            if (musicEngine.isPlaying) musicEngine.fadeToVolume(1.0f, 600)
                        }
                        return
                    }
                    val code = i?.getIntExtra("key", i.getIntExtra("keycode", i.getIntExtra("cmd", -1))) ?: -1
                    lastKnobKeyInfo = "CAN ZQ9109: " + act + " [" + code + "]"
                    if (code > 0) handleHardwareKey(code, null)
                }
            }

            if (Build.VERSION.SDK_INT >= 33) ctx.registerReceiver(rcv, filter, Context.RECEIVER_EXPORTED) else ctx.registerReceiver(rcv, filter)
        } catch (_: Throwable) {}
        startZqCanLogWatcher()
        if (!isScreensaver) handler.postDelayed(idleSaverRunnable, 2000)
    }

    fun saveStateOnPause() { musicEngine.savePlaybackState() }
    fun onAppStopped() { musicEngine.pauseOnBackground(); stopRadio() }
    fun onAppResumed() {
        notifyUserActivity()
        prefs.edit().putBoolean("navi_was_active", false).apply()
        musicEngine.savePlaybackState()
        musicEngine.claimMediaControls { code -> handleHardwareKey(code, null) }
    }
    fun destroy() { logcatCanActive = false; musicEngine.savePlaybackState(); demoMode = false; voiceAssistant?.stop(); musicEngine.release() }
    fun notifyUserActivity() { lastUserInteractionMs = System.currentTimeMillis() }
    fun launchIndependentScreensaver() {
        try { ctx.startActivity(Intent(ctx, ScreensaverActivity::class.java).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }) } catch (_: Throwable) {}
    }
    fun shouldKeepScreenOn(): Boolean = isScreensaver || saverPaused || inCallActive || previewMode || activeOverlay != null || browserFrame != null
    fun isSaverPaused(): Boolean = saverPaused || inCallActive
    fun handleVoiceResultText(spoken: String) { voiceAssistant?.processExternalSpeechResult(spoken) }

    fun startVoiceCommand() {
        if (musicEngine.isPlaying) musicEngine.fadeToVolume(0.0f, 180)
        confirmOverlay?.let { rootLayout.removeView(it); confirmOverlay = null }
        val banner = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER; elevation = 90f
            background = makeGaugeStyleDrawable(28f, "#E21B22", 6); setPadding(28, 18, 28, 18)
        }
        val tvStat = TextView(ctx).apply {
            text = "🎤 SŁUCHAM POLECENIA (np. Zadzwoń do..., Muzyka, Nawigacja)..."; setTextColor(Color.WHITE)
            textSize = 16f; typeface = Typeface.DEFAULT_BOLD; setPadding(0, 0, 16, 0)
        }
        banner.addView(tvStat)
        banner.addView(make3dButton(ctx, "✕", "#1E293B", "#070A10", "#FCA5A5") {
            voiceAssistant?.stop(); rootLayout.removeView(banner); confirmOverlay = null
            if (musicEngine.isPlaying) musicEngine.fadeToVolume(1.0f, 500)
        }.apply { layoutParams = LinearLayout.LayoutParams(-2, -2) })
        confirmOverlay = banner
        rootLayout.addView(banner, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = 20 })

        voiceAssistant?.onStatus = { st -> tvStat.text = st }
        voiceAssistant?.startListening()
        handler.postDelayed({
            if (voiceAssistant?.isListening != true && confirmOverlay == banner) {
                rootLayout.removeView(banner); confirmOverlay = null
                if (musicEngine.isPlaying) musicEngine.fadeToVolume(1.0f, 500)
            }
        }, 6500)
    }

    private fun stopRadio() { try { radioPlayer?.stop(); radioPlayer?.release() } catch (_: Exception) {}; radioPlayer = null }

    private fun getPlaylistAlphaByte(): Int {
        val alphaPct = prefs.getInt("pl_alpha", 92).coerceIn(15, 100)
        return ((alphaPct / 100f) * 255).toInt().coerceIn(38, 255)
    }

    private fun makePlaylistInnerDrawable(corner: Float, strokeHex: String, strokeWidth: Int): GradientDrawable {
        val aByte = getPlaylistAlphaByte()
        val cTop = Color.argb(aByte, 0x24, 0x32, 0x4A)
        val cMid = Color.argb(aByte, 0x07, 0x0A, 0x10)
        val cBot = Color.argb(aByte, 0x1E, 0x29, 0x3B)
        return GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(cTop, cMid, cBot)).apply {
            cornerRadius = corner
            setStroke(strokeWidth, Color.parseColor(strokeHex))
        }
    }

    private fun applyPlaylistTransparency() {
        playlistDrawer?.background = if (playlistStage == 2) makePlaylistInnerDrawable(28f, "#64748B", 8) else null
        phoneDrawer?.background = makePlaylistInnerDrawable(28f, "#64748B", 8)
        updateDrawerFocusVisuals()
        if (drawerOpen && drawerModeInDrawer == 0) playlistAdapter?.notifyDataSetChanged()
    }

    private fun updateDrawerFocusVisuals() {
        sideBtnsList.forEachIndexed { i, b ->
            val sel = drawerZone == 1 && sideBtnIdx == i
            b.background = makePlaylistInnerDrawable(20f, if (sel) "#38BDF8" else "#64748B", if (sel) 6 else 4)
        }
        botBtnsList.forEachIndexed { i, b ->
            val sel = drawerZone == 2 && botBtnIdx == i
            b.background = makePlaylistInnerDrawable(20f, if (sel) "#38BDF8" else "#64748B", if (sel) 6 else 4)
        }
    }

    private fun mapLearnedCode(rawCode: Int): Int {
        if (rawCode == prefs.getInt("bind_next", -999)) return KeyEvent.KEYCODE_MEDIA_NEXT
        if (rawCode == prefs.getInt("bind_prev", -999)) return KeyEvent.KEYCODE_MEDIA_PREVIOUS
        if (rawCode == prefs.getInt("bind_play", -999)) return KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
        if (rawCode == prefs.getInt("bind_voice", -999)) return KeyEvent.KEYCODE_VOICE_ASSIST

        val lRotL = prefs.getInt("map_rot_l", -999); val lRotR = prefs.getInt("map_rot_r", -999)
        val lClk = prefs.getInt("map_clk", -999); val lUp = prefs.getInt("map_up", -999)
        val lDn = prefs.getInt("map_dn", -999); val lLt = prefs.getInt("map_lt", -999); val lRt = prefs.getInt("map_rt", -999)
        return when (rawCode) {
            lRotL -> -1001; lRotR -> -1002; lClk -> KeyEvent.KEYCODE_DPAD_CENTER
            lUp -> KeyEvent.KEYCODE_DPAD_UP; lDn -> KeyEvent.KEYCODE_DPAD_DOWN
            lLt -> KeyEvent.KEYCODE_DPAD_LEFT; lRt -> KeyEvent.KEYCODE_DPAD_RIGHT
            else -> rawCode
        }
    }

    private fun recordCalibrationSignal(sigCode: Int): Boolean {
        if (learningStep !in 0..6) return false
        val keys = listOf("map_rot_l", "map_rot_r", "map_clk", "map_up", "map_dn", "map_lt", "map_rt")
        val prompts = listOf(
            "1/7: Obróć pokrętłem iDrive w LEWO",
            "2/7: Obróć pokrętłem iDrive w PRAWO",
            "3/7: WCIŚNIJ środek pokrętła iDrive",
            "4/7: Przechyl pokrętło w GÓRĘ",
            "5/7: Przechyl pokrętło w DÓŁ",
            "6/7: Przechyl pokrętło w LEWO",
            "7/7: Przechyl pokrętło w PRAWO"
        )
        prefs.edit().putInt(keys[learningStep], sigCode).apply()
        learningStep++
        if (learningStep <= 6) tvLearnPrompt?.text = prompts[learningStep]
        else {
            learningStep = -1
            tvLearnPrompt?.text = "✓ Zapisano kalibrację pokrętła ZQ9109!"
            Toast.makeText(ctx, "Kalibracja pokrętła zakończona!", Toast.LENGTH_SHORT).show()
        }
        return true
    }

    private fun closeAllWindows(onDone: (() -> Unit)? = null) {
        var hadWindow = false
        confirmOverlay?.let { rootLayout.removeView(it); confirmOverlay = null; hadWindow = true }
        activeOverlay?.let { rootLayout.removeView(it); activeOverlay = null; hadWindow = true }
        browserFrame?.let { webViewRef?.destroy(); webViewRef = null; rootLayout.removeView(it); browserFrame = null; hadWindow = true }
        if (phoneDrawerOpen) { togglePhoneDrawer(false); hadWindow = true }
        if (drawerOpen) {
            setPlaylistStage(0)
            topBtns?.visibility = if (!isScreensaver && !previewMode && !phoneDrawerOpen) View.VISIBLE else View.GONE
            if (onDone != null) handler.postDelayed(onDone, 520)
            return
        }
        topBtns?.visibility = if (!isScreensaver && !previewMode && playlistStage == 0 && !phoneDrawerOpen) View.VISIBLE else View.GONE
        if (hadWindow && onDone != null) handler.postDelayed(onDone, 520) else onDone?.invoke()
    }

    private fun showConfirmDialog(question: String, onYes: () -> Unit) {
        confirmOverlay?.let { rootLayout.removeView(it); confirmOverlay = null }
        confirmYesSelected = false; confirmAction = onYes
        val ov = FrameLayout(ctx).apply { setBackgroundColor(Color.parseColor("#B3000000")); isClickable = true; elevation = 80f }
        val card = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; setPadding(40, 32, 40, 32); background = makeGaugeStyleDrawable(28f, "#38BDF8", 6) }
        card.addView(TextView(ctx).apply { text = question; setTextColor(Color.WHITE); textSize = 18f; typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER; setPadding(0, 0, 0, 24) })
        val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        val bNo = make3dButton(ctx, "NIE", "#1E293B", "#070A10", "#38BDF8") { closeConfirm(false) }
        val bYes = make3dButton(ctx, "TAK", "#1E293B", "#070A10", "#475569") { closeConfirm(true) }
        btnConfirmNo = bNo; btnConfirmYes = bYes
        row.addView(bNo, LinearLayout.LayoutParams(180, -2).apply { rightMargin = 24 }); row.addView(bYes, LinearLayout.LayoutParams(180, -2))
        card.addView(row); ov.addView(card, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
        confirmOverlay = ov; rootLayout.addView(ov, FrameLayout.LayoutParams(-1, -1)); updateConfirmHighlight()
    }

    private fun updateConfirmHighlight() {
        btnConfirmNo?.background = makeGaugeStyleDrawable(24f, if (!confirmYesSelected) "#38BDF8" else "#475569", if (!confirmYesSelected) 6 else 3)
        btnConfirmYes?.background = makeGaugeStyleDrawable(24f, if (confirmYesSelected) "#E21B22" else "#475569", if (confirmYesSelected) 6 else 3)
    }

    private fun closeConfirm(accepted: Boolean) {
        val act = confirmAction; confirmOverlay?.let { rootLayout.removeView(it) }; confirmOverlay = null; confirmAction = null
        if (accepted) act?.invoke()
    }
    private fun handleAppVoiceCommand(cmd: String) {
        when {
            cmd.contains("włącz muzykę") || cmd.contains("graj") || cmd.contains("odtwarzaj") -> { if (!musicEngine.isPlaying) musicEngine.togglePlay(); E60SpeechBridge.speak("Odtwarzam muzykę") }
            cmd.contains("pauza") || cmd.contains("zatrzymaj") || cmd.contains("stop") -> { if (musicEngine.isPlaying) musicEngine.togglePlay(); E60SpeechBridge.speak("Pauza") }
            cmd.contains("następny") || cmd.contains("kolejny") -> { musicEngine.next(); E60SpeechBridge.speak("Następny utwór") }
            cmd.contains("poprzedni") -> { musicEngine.prev(); E60SpeechBridge.speak("Poprzedni utwór") }
            cmd.contains("otwórz playlistę") || cmd.contains("pokaż playlistę") -> { closeAllWindows { togglePlaylistDrawer(true) }; E60SpeechBridge.speak("Otwieram playlistę") }
            cmd.contains("zamknij playlistę") || cmd.contains("ukryj playlistę") -> { togglePlaylistDrawer(false) }
            cmd.contains("radio") -> { closeAllWindows { drawerModeInDrawer = 1; togglePlaylistDrawer(true) }; E60SpeechBridge.speak("Radio internetowe") }
            cmd.contains("przeglądarka") || cmd.contains("internet") -> { openWebBrowserIn3dFrame(); E60SpeechBridge.speak("Otwieram przeglądarkę") }
            cmd.contains("nawigacja") || cmd.contains("mapa") -> { E60SpeechBridge.speak("Uruchamiam nawigację"); prefs.edit().putBoolean("navi_was_active", true).apply(); launchConfiguredNavi(ctx, prefs) { openNaviPicker() } }
            cmd.contains("wygaszacz") || cmd.contains("zegary") -> { closeAllWindows { previewMode = true; applySettings() }; E60SpeechBridge.speak("Włączam zegary") }
            cmd.contains("pulpit") || cmd.contains("ekran główny") -> { closeAllWindows { previewMode = false; applySettings() }; E60SpeechBridge.speak("Pulpit główny") }
            cmd.contains("wstrzymaj") -> { if (!saverPaused) toggleSaverPause() }
            cmd.contains("telefon") || cmd.contains("kontakty") -> { openPhoneBtOverlay(); E60SpeechBridge.speak("Otwieram telefon") }
            else -> E60SpeechBridge.speak("Nie rozpoznano polecenia: " + cmd)
        }
    }

    @Suppress("DEPRECATION")
    private fun setupCallMonitor() {
        try {
            val tm = ctx.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
            tm?.listen(object : PhoneStateListener() {
                override fun onCallStateChanged(state: Int, phoneNumber: String?) {
                    if (state == TelephonyManager.CALL_STATE_RINGING) {
                        inCallActive = true
                        ctx.sendBroadcast(Intent("com.example.bmwe60cockpit.CLOSE_SAVER"))
                        if (musicEngine.isPlaying) musicEngine.fadeToVolume(0.0f, 150)
                        val num = phoneNumber ?: ""
                        val contact = if (num.isNotEmpty()) loadPhoneContacts(ctx).firstOrNull { it.phone.endsWith(num.takeLast(7)) } else null
                        val label = contact?.name ?: if (num.isNotEmpty()) num else "Połączenie przychodzące"
                        E60SpeechBridge.speak("Połączenie przychodzące: " + label)
                        tvIncomingCaller?.text = "📞 POŁĄCZENIE: " + label
                        incomingCallBanner?.visibility = View.VISIBLE; incomingCallBanner?.bringToFront()
                    } else if (state == TelephonyManager.CALL_STATE_OFFHOOK) {
                        inCallActive = true
                        ctx.sendBroadcast(Intent("com.example.bmwe60cockpit.CLOSE_SAVER"))
                        if (musicEngine.isPlaying) musicEngine.fadeToVolume(0.0f, 150)
                        incomingCallBanner?.visibility = View.GONE
                    } else if (state == TelephonyManager.CALL_STATE_IDLE) {
                        inCallActive = false
                        notifyUserActivity()
                        incomingCallBanner?.visibility = View.GONE
                        if (musicEngine.isPlaying) musicEngine.fadeToVolume(1.0f, 600)
                    }
                }
            }, PhoneStateListener.LISTEN_CALL_STATE)
        } catch (_: Exception) {}
    }
    private fun handleIncomingBtCall(phoneNumber: String) {
        inCallActive = true
        ctx.sendBroadcast(Intent("com.example.bmwe60cockpit.CLOSE_SAVER"))
        if (musicEngine.isPlaying) musicEngine.fadeToVolume(0.0f, 150)
        val num = phoneNumber.trim()
        val contact = if (num.isNotEmpty()) loadPhoneContacts(ctx).firstOrNull { it.phone.endsWith(num.takeLast(7)) } else null
        val label = contact?.name ?: if (num.isNotEmpty()) num else "Połączenie Bluetooth"
        E60SpeechBridge.speak("Połączenie przychodzące: $label")
        tvIncomingCaller?.text = "📞 BT: $label"
        incomingCallBanner?.visibility = View.VISIBLE
        incomingCallBanner?.bringToFront()
    }

    private fun isPlaylistCenteredOnCurrent(): Boolean {
        if (musicEngine.tracks.isEmpty() || musicEngine.currentIdx !in musicEngine.tracks.indices) return true
        return !userScrolledPlaylist && musicEngine.selectedIdx == musicEngine.currentIdx
    }

    private fun handleLeftActionOnPlaylist() {
        if (drawerZone == 1) {
            drawerZone = 0
            updateDrawerFocusVisuals()
            playlistAdapter?.notifyDataSetChanged()
            return
        }
        if (drawerZone == 2) {
            botBtnIdx = (botBtnIdx + 2) % 3
            updateDrawerFocusVisuals()
            return
        }
        if (drawerModeInDrawer == 0 && !isPlaylistCenteredOnCurrent()) {
            userScrolledPlaylist = false
            musicEngine.selectedIdx = musicEngine.currentIdx
            refreshPlayerAndPlaylist()
            return
        }
        advancePlaylistStage()
    }


    fun handleHardwareKey(rawKeyCode: Int, event: KeyEvent?): Boolean {
        if (event != null && event.action != KeyEvent.ACTION_DOWN) return false
        if (isScreensaver) { ctx.sendBroadcast(Intent("com.example.bmwe60cockpit.CLOSE_SAVER")); return true }
        notifyUserActivity()
        lastKnobKeyInfo = KeyEvent.keyCodeToString(rawKeyCode) + " (" + rawKeyCode + ")"
        if (pendingBindKey.isNotEmpty()) {
            prefs.edit().putInt(pendingBindKey, rawKeyCode).apply()
            tvLearnPrompt?.text = "✓ Przypisano kod [" + rawKeyCode + "] do " + pendingBindKey
            pendingBindKey = ""
            return true
        }

        if (recordCalibrationSignal(rawKeyCode)) return true
        val mapped = mapLearnedCode(rawKeyCode)
        if (mapped == -1001) return handleRotaryScroll(-1f)
        if (mapped == -1002) return handleRotaryScroll(1f)
        val keyCode = mapped
        val isLong = (event?.repeatCount ?: 0) > 0
        val customVoiceKey = prefs.getInt("custom_voice_key", -1)
        if (keyCode == KeyEvent.KEYCODE_VOICE_ASSIST || keyCode == KeyEvent.KEYCODE_ASSIST || keyCode == KeyEvent.KEYCODE_HEADSETHOOK || (customVoiceKey > 0 && keyCode == customVoiceKey)) {
            startVoiceCommand(); return true
        }
        if (keyCode == KeyEvent.KEYCODE_TAB) {
            val dir = if (event?.isShiftPressed == true) -1 else 1
            return handleRotaryScroll(dir.toFloat())
        }
        if (keyCode == KeyEvent.KEYCODE_PAGE_DOWN || keyCode == KeyEvent.KEYCODE_NAVIGATE_NEXT) return handleRotaryScroll(1f)
        if (keyCode == KeyEvent.KEYCODE_PAGE_UP || keyCode == KeyEvent.KEYCODE_NAVIGATE_PREVIOUS) return handleRotaryScroll(-1f)
        if (confirmOverlay != null) {
            when (keyCode) {
                KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN -> { confirmYesSelected = !confirmYesSelected; updateConfirmHighlight(); return true }
                KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> { closeConfirm(confirmYesSelected); return true }
                KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_MENU -> { closeConfirm(false); return true }
            }
            return true
        }
        if (keyCode == KeyEvent.KEYCODE_MENU || keyCode == KeyEvent.KEYCODE_BACK) {
            if (editingSeekBar != null) { editingSeekBar = null; refreshUniversalFocus(false); return true }
            if (activeOverlay != null) {
                val closeBtn = activeFocusList.firstOrNull { it is Button && it.text.toString().contains("ZAMKNIJ") }
                if (closeBtn != null) closeBtn.performClick() else closeAllWindows()
                return true
            }
        if (confirmOverlay != null) { confirmYesSelected = !confirmYesSelected; updateConfirmHighlight(); return true }
        if (activeOverlay != null || phoneDrawerOpen) { return handleUniversalRotary(if (delta > 0) 1 else -1) }
        if (drawerOpen) { moveDrawerSelection(if (delta > 0) 1 else -1); return true }

            if (browserFrame != null) { closeAllWindows(); return true }
            if (previewMode) { previewMode = false; applySettings(); return true }
            return true
        }
        if (activeOverlay != null || phoneDrawerOpen) {
            when (keyCode) {
                KeyEvent.KEYCODE_DPAD_UP -> {
                    if (phoneDrawerOpen && activeOverlay == null && activeFocusIdx == 0) {
                        togglePhoneDrawer(false)
                    } else {
                        handleUniversalRotary(-1)
                    }
                    return true
                }
                KeyEvent.KEYCODE_DPAD_DOWN -> {
                    if (phoneDrawerOpen && activeOverlay == null && editingSeekBar == null) {
                        handleUniversalRotary(1)
                    } else {
                        handleUniversalRotary(1)
                    }
                    return true
                }
                KeyEvent.KEYCODE_DPAD_LEFT -> {
                    if (editingSeekBar != null) handleUniversalRotary(-1)
                    else handleUniversalRotary(-1)
                    return true
                }
                KeyEvent.KEYCODE_DPAD_RIGHT -> {
                    if (editingSeekBar != null) handleUniversalRotary(1)
                    else handleUniversalRotary(1)
                    return true
                }
                KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                    handleUniversalCenterClick()
                    return true
                }
            }
        }
        if (drawerOpen) {
            when (keyCode) {
                KeyEvent.KEYCODE_DPAD_UP -> { moveDrawerSelection(-1); return true }
                KeyEvent.KEYCODE_DPAD_DOWN -> { moveDrawerSelection(1); return true }
                KeyEvent.KEYCODE_DPAD_RIGHT -> {
                    if (playlistStage == 2) {
                        if (drawerZone == 0) { drawerZone = 1; sideBtnIdx = 0 }
                        else if (drawerZone == 2) { botBtnIdx = (botBtnIdx + 1) % 3 }
                        updateDrawerFocusVisuals()
                        playlistAdapter?.notifyDataSetChanged()
                    }
                    return true
                }
                KeyEvent.KEYCODE_DPAD_LEFT -> {
                    handleLeftActionOnPlaylist()
                    return true
                }
                KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> { executeDrawerSelection(); return true }
            }
        }
        val centerPlay = prefs.getBoolean("idrive_center_play", false)
        when (keyCode) {
            KeyEvent.KEYCODE_DPAD_UP -> { openPhoneBtOverlay(); return true }
            KeyEvent.KEYCODE_DPAD_DOWN -> { launchIndependentScreensaver(); return true }
            KeyEvent.KEYCODE_DPAD_RIGHT -> { prefs.edit().putBoolean("navi_was_active", true).apply(); launchConfiguredNavi(ctx, prefs) { openNaviPicker() }; return true }
            KeyEvent.KEYCODE_DPAD_LEFT -> { advancePlaylistStage(); return true }
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                if (centerPlay) {
                    if (btAudioActive) triggerBtAudioCommand(ctx, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE) else musicEngine.togglePlay()
                } else toggleSaverPause()
                return true
            }
            KeyEvent.KEYCODE_MEDIA_NEXT -> { if (isLong) musicEngine.seekBy(5000) else musicEngine.next(); return true }
            KeyEvent.KEYCODE_MEDIA_PREVIOUS -> { if (isLong) musicEngine.seekBy(-5000) else musicEngine.prev(); return true }
            KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> { musicEngine.seekBy(5000); return true }
            KeyEvent.KEYCODE_MEDIA_REWIND -> { musicEngine.seekBy(-5000); return true }
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_MEDIA_PLAY, KeyEvent.KEYCODE_MEDIA_PAUSE -> { musicEngine.togglePlay(); return true }
        }
        return false
    }

            when (keyCode) {
                KeyEvent.KEYCODE_DPAD_UP -> { moveDrawerSelection(-1); return true }
                KeyEvent.KEYCODE_DPAD_DOWN -> { moveDrawerSelection(1); return true }
                KeyEvent.KEYCODE_DPAD_RIGHT -> {
                    if (playlistStage == 2) {
                        if (drawerZone == 0) { drawerZone = 1; sideBtnIdx = 0 }
                        else if (drawerZone == 2) { botBtnIdx = (botBtnIdx + 1) % 3 }
                        updateDrawerFocusVisuals()
                        playlistAdapter?.notifyDataSetChanged()
                    }
                    return true
                }
                KeyEvent.KEYCODE_DPAD_LEFT -> {
                    handleLeftActionOnPlaylist()
                    return true
                }
                KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> { executeDrawerSelection(); return true }
                KeyEvent.KEYCODE_BACK -> { handleTwoStepPlaylistClose(); return true }
            }
        }
        val centerPlay = prefs.getBoolean("idrive_center_play", false)
        when (keyCode) {
            KeyEvent.KEYCODE_DPAD_UP -> { togglePhoneDrawer(true); return true }
            KeyEvent.KEYCODE_DPAD_DOWN -> { launchIndependentScreensaver(); return true }
            KeyEvent.KEYCODE_DPAD_RIGHT -> { prefs.edit().putBoolean("navi_was_active", true).apply(); launchConfiguredNavi(ctx, prefs) { openNaviPicker() }; return true }
            KeyEvent.KEYCODE_DPAD_LEFT -> { advancePlaylistStage(); return true }
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                if (centerPlay) {
                    if (btAudioActive) triggerBtAudioCommand(ctx, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE) else musicEngine.togglePlay()
                } else toggleSaverPause()
                return true
            }
            KeyEvent.KEYCODE_MEDIA_NEXT -> { if (isLong) musicEngine.seekBy(5000) else musicEngine.next(); return true }
            KeyEvent.KEYCODE_MEDIA_PREVIOUS -> { if (isLong) musicEngine.seekBy(-5000) else musicEngine.prev(); return true }
            KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> { musicEngine.seekBy(5000); return true }
            KeyEvent.KEYCODE_MEDIA_REWIND -> { musicEngine.seekBy(-5000); return true }
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_MEDIA_PLAY, KeyEvent.KEYCODE_MEDIA_PAUSE -> { musicEngine.togglePlay(); return true }
            KeyEvent.KEYCODE_BACK -> { if (phoneDrawerOpen || browserFrame != null || activeOverlay != null) { closeAllWindows(); return true }; if (previewMode) { previewMode = false; applySettings(); return true } }
        }
        return false
    }

    private fun handleTwoStepPlaylistClose() {
        if (!isPlaylistCenteredOnCurrent() || drawerZone != 0) {
            userScrolledPlaylist = false
            drawerZone = 0
            musicEngine.selectedIdx = musicEngine.currentIdx
            updateDrawerFocusVisuals()
            refreshPlayerAndPlaylist()
        } else {
            togglePlaylistDrawer(false)
        }
    }

    fun handleRotaryScroll(delta: Float): Boolean {
        if (delta == 0f) return false
        if (isScreensaver) { ctx.sendBroadcast(Intent("com.example.bmwe60cockpit.CLOSE_SAVER")); return true }
        notifyUserActivity()
        val sig = if (delta < 0) -2001 else -2002
        lastKnobKeyInfo = if (delta > 0) "OBRÓT W PRAWO (+)" else "OBRÓT W LEWO (-)"
        if (recordCalibrationSignal(sig)) return true
        if (confirmOverlay != null) { confirmYesSelected = !confirmYesSelected; updateConfirmHighlight(); return true }
        if (drawerOpen) { moveDrawerSelection(if (delta > 0) 1 else -1); return true }
        if (btAudioActive) {
            triggerBtAudioCommand(ctx, if (delta > 0) KeyEvent.KEYCODE_MEDIA_NEXT else KeyEvent.KEYCODE_MEDIA_PREVIOUS)
        } else {
            if (delta > 0) musicEngine.next() else musicEngine.prev()
        }
        return true
    }

    private fun moveDrawerSelection(step: Int) {
        if (drawerZone == 0) {
            if (musicEngine.tracks.isNotEmpty()) {
                userScrolledPlaylist = true
                val base = if (musicEngine.selectedIdx in musicEngine.tracks.indices) musicEngine.selectedIdx else musicEngine.currentIdx
                val nextSel = (base + step).coerceIn(0, musicEngine.tracks.size - 1)
                musicEngine.selectedIdx = nextSel
                playlistAdapter?.notifyDataSetChanged()
                playlistListView?.let { lv ->
                    val visPos = nextSel + 2
                    lv.smoothScrollToPositionFromTop(visPos, lv.height / 3, 180)
                }
            }
        } else if (drawerZone == 1) {
            val n = sideBtnIdx + step
            if (n < 0) sideBtnIdx = 0 else if (n >= 4) { drawerZone = 2; botBtnIdx = 0 } else sideBtnIdx = n
            updateDrawerFocusVisuals()
        } else if (drawerZone == 2) {
            if (step < 0) { drawerZone = 1; sideBtnIdx = 3 } else botBtnIdx = (botBtnIdx + 1) % 3
            updateDrawerFocusVisuals()
        }
    }

    private fun executeDrawerSelection() {
        if (drawerZone == 0) {
            val target = if (musicEngine.selectedIdx in musicEngine.tracks.indices) musicEngine.selectedIdx else musicEngine.currentIdx
            if (target in musicEngine.tracks.indices) {
                userScrolledPlaylist = false
                musicEngine.onTrackClicked(target)
            }
        } else if (drawerZone == 1) {
            sideBtnsList.getOrNull(sideBtnIdx)?.performClick()
        } else if (drawerZone == 2) {
            botBtnsList.getOrNull(botBtnIdx)?.performClick()
        }
    }

    private fun openPhoneBtOverlay() {
        if (phoneDrawerOpen) { togglePhoneDrawer(false); return }
        closeAllWindows { togglePhoneDrawer(true) }
    }

    private fun togglePhoneDrawer(open: Boolean) {
        val pd = phoneDrawer ?: return
        val h = (rootLayout.height * 0.86f).toInt().coerceAtLeast(360)
        if (open && !phoneDrawerOpen) {
            phoneDrawerOpen = true
            topBtns?.visibility = View.GONE
            pd.background = makePlaylistInnerDrawable(28f, "#64748B", 8)
            pd.translationY = -h.toFloat()
            pd.visibility = View.VISIBLE
            pd.bringToFront()
            pd.animate().translationY(0f).setDuration(500).start()
        } else if (!open && phoneDrawerOpen) {
            phoneDrawerOpen = false
            topBtns?.visibility = if (playlistStage == 0) View.VISIBLE else View.GONE
            pd.animate().translationY(-h.toFloat()).setDuration(500).withEndAction { if (!phoneDrawerOpen) pd.visibility = View.GONE }.start()
        }
    }

    private fun buildPhoneTopDrawer() {
        val pd = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL; visibility = View.GONE; elevation = 48f; isClickable = true
            background = makePlaylistInnerDrawable(28f, "#64748B", 8)
            setPadding(16, 16, 16, 16)
        }
        val sc = ScrollView(ctx).apply { layoutParams = LinearLayout.LayoutParams(-1, -1) }
        val box = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        val (btOk, btTxt) = getBtConnectionSummary(ctx)
        box.addView(TextView(ctx).apply {
            text = "📶 " + btTxt; setTextColor(if (btOk) Color.parseColor("#6EE7B7") else Color.parseColor("#38BDF8"))
            textSize = 13f; typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER; setPadding(0, 0, 0, 6)
        })
        val btDevList = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }
        val btRow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = 6 } }
        btRow.addView(make3dButton(ctx, "🎵 BT AUDIO", "#1E293B", "#070A10", "#38BDF8") {
            btAudioActive = !btAudioActive
            if (btAudioActive) {
                musicEngine.pauseOnBackground()
                tvMarqueeTitle?.text = "Bluetooth Audio (A2DP) — Sterowanie telefonem"
                setBtAudioMode(ctx, true)
            } else {
                setBtAudioMode(ctx, false)
                refreshPlayerAndPlaylist()
            }
            Toast.makeText(ctx, if (btAudioActive) "Tryb BT Audio WŁĄCZONY" else "Tryb lokalnej playlisty E60", Toast.LENGTH_SHORT).show()
        }.apply { textSize = 14f; setPadding(8, 10, 8, 10); background = makePlaylistInnerDrawable(20f, "#38BDF8", 5); layoutParams = LinearLayout.LayoutParams(0, -2, 1.3f).apply { leftMargin = 4 } })
        box.addView(btRow); box.addView(btDevList)

        box.addView(make3dButton(ctx, "🎤", "#1E293B", "#070A10", "#38BDF8") { startVoiceCommand() }.apply {
            textSize = 20f; setPadding(8, 12, 8, 12); background = makePlaylistInnerDrawable(20f, "#38BDF8", 4)
        })

        val callRow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        val bAns = make3dButton(ctx, "📞", "#1E293B", "#070A10", "#10B981") { answerOrEndCall(ctx, true) }.apply {
            textSize = 20f; setPadding(8, 12, 8, 12); background = makePlaylistInnerDrawable(20f, "#10B981", 4)
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = 6; topMargin = 4; bottomMargin = 4 }
        }
        val bRej = make3dButton(ctx, "📵", "#1E293B", "#070A10", "#E21B22") { answerOrEndCall(ctx, false) }.apply {
            textSize = 20f; setPadding(8, 12, 8, 12); background = makePlaylistInnerDrawable(20f, "#E21B22", 4)
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = 6; topMargin = 4; bottomMargin = 4 }
        }
        callRow.addView(bAns); callRow.addView(bRej)
        box.addView(callRow)

        box.addView(make3dButton(ctx, "🔢", "#1E293B", "#070A10", "#64748B") {
            closeAllWindows {
                val dp = buildE60DialpadOverlay(ctx) {
                    activeOverlay?.let { rootLayout.removeView(it); activeOverlay = null }
                    topBtns?.visibility = if (!isScreensaver && !previewMode && playlistStage == 0 && !phoneDrawerOpen) View.VISIBLE else View.GONE
                }
                activeOverlay = dp
                topBtns?.visibility = View.GONE
                rootLayout.addView(dp, FrameLayout.LayoutParams(-1, -1))
            }
        }.apply { textSize = 20f; setPadding(8, 12, 8, 12); background = makePlaylistInnerDrawable(20f, "#64748B", 4) })

        var ttsOn = prefs.getBoolean("read_sms_tts", true)
        val bTts = make3dButton(ctx, "🔊", "#1E293B", "#070A10", if (ttsOn) "#10B981" else "#64748B") {}.apply {
            textSize = 20f; setPadding(8, 12, 8, 12); background = makePlaylistInnerDrawable(20f, if (ttsOn) "#10B981" else "#64748B", 4)
        }
        bTts.setOnClickListener {
            ttsOn = !ttsOn; prefs.edit().putBoolean("read_sms_tts", ttsOn).apply(); E60SpeechBridge.readNotificationsEnabled = ttsOn
            bTts.background = makePlaylistInnerDrawable(20f, if (ttsOn) "#10B981" else "#64748B", 4)
            Toast.makeText(ctx, if (ttsOn) "Czytanie wiadomości: WŁ" else "Czytanie wiadomości: WYŁ", Toast.LENGTH_SHORT).show()
        }
        box.addView(bTts)

        val favGrid = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = 4; bottomMargin = 4 } }
        var contacts = if (false) loadPhoneContacts(ctx) else emptyList()

        fun renderFavs() {

            favGrid.removeAllViews()
            for (r in 0..1) {
                val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
                for (c in 0..2) {
                    val slot = r * 3 + c
                    val fName = prefs.getString("fav_name_" + slot, "") ?: ""
                    val fNum = prefs.getString("fav_num_" + slot, "") ?: ""
                    val lbl = if (fName.isNotEmpty()) "★ " + fName.take(8) else "★ " + (slot + 1)
                    val btn = make3dButton(ctx, lbl, "#1E293B", "#070A10", if (fName.isNotEmpty()) "#38BDF8" else "#475569") {
                        if (fNum.isNotEmpty()) { E60SpeechBridge.speak("Dzwonię do " + fName); placeCallToNumber(ctx, fNum) }
                    }.apply {
                        textSize = 12f; setPadding(4, 10, 4, 10)
                        background = makePlaylistInnerDrawable(16f, if (fName.isNotEmpty()) "#38BDF8" else "#475569", 3)
                        layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = if (c < 2) 4 else 0; topMargin = 3; bottomMargin = 3 }
                    }
                    row.addView(btn)
                }
                favGrid.addView(row)
            }
        }
        renderFavs(); box.addView(favGrid)
        var contactsExpanded = false
        val contactsContainer = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }
        val searchEt = EditText(ctx).apply { hint = "Szukaj kontaktu..."; setTextColor(Color.WHITE); setHintTextColor(Color.LTGRAY); textSize = 13f }
        val contactsList = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        fun renderContacts(filter: String) {
            contactsList.removeAllViews()
            val f = filter.lowercase(java.util.Locale("pl", "PL"))
            val filtered = if (f.isEmpty()) contacts.take(30) else contacts.filter { it.name.lowercase(java.util.Locale("pl", "PL")).contains(f) || it.phone.contains(f) }.take(30)
            filtered.forEach { item ->
                val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
                row.addView(make3dButton(ctx, "📞 " + item.name, "#1E293B", "#070A10", "#334155") {
                    E60SpeechBridge.speak("Dzwonię do " + item.name); placeCallToNumber(ctx, item.phone)
                }.apply { textSize = 13f; setPadding(8, 10, 8, 10); background = makePlaylistInnerDrawable(14f, "#334155", 2); layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = 4; topMargin = 3; bottomMargin = 3 } })
                row.addView(make3dButton(ctx, "★", "#1E293B", "#070A10", "#38BDF8") {
                    val s = prefs.getInt("assign_fav_slot", 0) % 6
                    prefs.edit().putString("fav_name_" + s, item.name).putString("fav_num_" + s, item.phone).putInt("assign_fav_slot", (s + 1) % 6).apply()
                    renderFavs(); Toast.makeText(ctx, "Ulubiony: " + item.name, Toast.LENGTH_SHORT).show()
                }.apply { textSize = 13f; setPadding(10, 10, 10, 10); background = makePlaylistInnerDrawable(14f, "#38BDF8", 2); layoutParams = LinearLayout.LayoutParams(-2, -2).apply { topMargin = 3; bottomMargin = 3 } })
                contactsList.addView(row)
            }
        }
         Thread {
            val loaded = try { loadPhoneContacts(ctx) } catch (_: Throwable) { emptyList() }
            handler.post {
                contacts = loaded
                renderContacts(searchEt.text?.toString() ?: "")
            }
        }.start()

        searchEt.addTextChangedListener(object : android.text.TextWatcher {
            override fun afterTextChanged(s: android.text.Editable?) { renderContacts(s?.toString() ?: "") }
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        })
        contactsContainer.addView(searchEt); contactsContainer.addView(contactsList)

        val bContacts = make3dButton(ctx, "📖 KONTAKTY ▾", "#1E293B", "#070A10", "#38BDF8") {}.apply {
            textSize = 15f; setPadding(8, 12, 8, 12); background = makePlaylistInnerDrawable(20f, "#38BDF8", 4)
        }
        bContacts.setOnClickListener {
            contactsExpanded = !contactsExpanded
            contactsContainer.visibility = if (contactsExpanded) View.VISIBLE else View.GONE
            bContacts.text = if (contactsExpanded) "📖 KONTAKTY ▴" else "📖 KONTAKTY ▾"
        }
        box.addView(bContacts); box.addView(contactsContainer)

        sc.addView(box); pd.addView(sc); phoneDrawer = pd
        rootLayout.addView(pd, FrameLayout.LayoutParams(420, -2, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = 8 })
    }

    private fun toggleSaverPause() {
        saverPaused = !saverPaused; iDriveView?.saverPaused = saverPaused; iDriveView?.invalidate()
        Toast.makeText(ctx, if (saverPaused) "Wygaszacz WSTRZYMANY" else "Wygaszacz AKTYWNY", Toast.LENGTH_SHORT).show()
    }

    fun triggerBootSplash() {
        if (!prefs.getBoolean("boot_logo", true)) return
        splashOverlay?.let { rootLayout.removeView(it) }
        val box = FrameLayout(ctx).apply { setBackgroundColor(Color.parseColor("#04060A")); isClickable = false; alpha = 1f }
        val bigLogo = Bmw3dLogoView(ctx).apply { scaleX = 0.78f; scaleY = 0.78f; alpha = 0f }
        box.addView(bigLogo, FrameLayout.LayoutParams(420, 420, Gravity.CENTER))
        rootLayout.addView(box, FrameLayout.LayoutParams(-1, -1)); splashOverlay = box
        bigLogo.animate().alpha(1f).scaleX(1.05f).scaleY(1.05f).setDuration(750).start()
        handler.postDelayed({ box.animate().alpha(0f).setDuration(600).withEndAction { rootLayout.removeView(box); if (splashOverlay == box) splashOverlay = null }.start() }, 2100)
    }

    fun handlePickedTreeUri(uri: Uri) {
        try { ctx.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION) } catch (_: Exception) {}
        musicEngine.loadTreeUri(uri, false); drawerModeInDrawer = 0; togglePlaylistDrawer(true)
        Toast.makeText(ctx, "Wczytano utwory: " + musicEngine.tracks.size, Toast.LENGTH_SHORT).show()
    }

    fun handlePickedUri(slot: Int, uri: Uri) {
        try {
            val name = if (slot == 10) "e60_saver_bg.jpg" else "e60_bg_" + slot + ".jpg"
            val file = File(ctx.filesDir, name)
            ctx.contentResolver.openInputStream(uri)?.use { inp -> FileOutputStream(file).use { out -> inp.copyTo(out) } }
            if (slot in 0..1) lightState = slot
            updateBackgroundPhoto(); Toast.makeText(ctx, "Zapisano tapetę!", Toast.LENGTH_SHORT).show()
        } catch (_: Exception) { Toast.makeText(ctx, "Błąd zapisu tapety", Toast.LENGTH_SHORT).show() }
    }

    private fun updateBackgroundPhoto() {
        val showSaver = isScreensaver || previewMode
        val target = if (showSaver) { val sf = File(ctx.filesDir, "e60_saver_bg.jpg"); if (sf.exists()) sf else null }
        else { val f = File(ctx.filesDir, "e60_bg_" + lightState + ".jpg"); val fb = File(ctx.filesDir, "e60_bg_0.jpg"); if (f.exists()) f else if (fb.exists()) fb else null }
        if (target != null && target.exists()) {
            val opts = BitmapFactory.Options().apply { inSampleSize = 2 }
            val bmp = BitmapFactory.decodeFile(target.absolutePath, opts) ?: BitmapFactory.decodeFile(target.absolutePath)
            if (bmp != null) { bgImage.setImageBitmap(bmp); bgImage.visibility = View.VISIBLE; return }
        }
        bgImage.visibility = View.GONE
    }

    private fun startZqCanLogWatcher() {
        logcatCanActive = true
        Thread {
            try {
                val proc = Runtime.getRuntime().exec("logcat -v brief WY-CanbusState:D launcherLogicManager:D *:S")
                val br = java.io.BufferedReader(java.io.InputStreamReader(proc.inputStream))
                while (logcatCanActive) {
                    val line = br.readLine() ?: break
                    when {
                        line.contains("headlightStatus -> 1") -> {
                            handler.post { manualLightTest = false; canIllActive = true; lightState = 1; canLightInfo = "WY-CanbusState: WŁĄCZONE (1)"; updateBackgroundPhoto() }
                        }
                        line.contains("headlightStatus -> 0") -> {
                            handler.post { manualLightTest = false; canIllActive = false; lightState = 0; canLightInfo = "WY-CanbusState: WYŁĄCZONE (0)"; updateBackgroundPhoto() }
                        }
                        line.contains("dire = left") || line.contains(",,left") -> {
                            handler.post { handleRotaryScroll(-1f) }
                        }
                        line.contains("dire = right") || line.contains(",,right") -> {
                            handler.post { handleRotaryScroll(1f) }
                        }
                    }
                }
            } catch (_: Throwable) {}
        }.start()
    }
    private fun buildUI() {
        rootLayout.setBackgroundColor(Color.parseColor("#05070B"))
        bgImage = ImageView(ctx).apply { scaleType = ImageView.ScaleType.CENTER_CROP; visibility = View.GONE }
        rootLayout.addView(bgImage, FrameLayout.LayoutParams(-1, -1))
        saverLayer = FrameLayout(ctx); rootLayout.addView(saverLayer, FrameLayout.LayoutParams(-1, -1))
        leftPanel = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; setPadding(18, 12, 18, 12) }
        logoView = Bmw3dLogoView(ctx); leftPanel.addView(logoView, LinearLayout.LayoutParams(90, 90).apply { bottomMargin = 6 })
        gEct = PerformanceGaugeView(ctx, "ECT", "°C", 50f, 130f, "#E21B22", 0).apply { setValue(90f) }
        gEot = PerformanceGaugeView(ctx, "EOT", "°C", 50f, 150f, "#F59E0B", 1).apply { setValue(95f) }
        gVolt = PerformanceGaugeView(ctx, "VOLT", "V", 10f, 16f, "#38BDF8", 2).apply { setValue(14.2f) }
        listOf(gEct, gEot, gVolt).forEach { leftPanel.addView(it, LinearLayout.LayoutParams(170, 0, 1f).apply { topMargin = 2; bottomMargin = 2 }) }
        saverLayer.addView(leftPanel, FrameLayout.LayoutParams(220, -1, Gravity.START).apply { leftMargin = 24; topMargin = 16; bottomMargin = 16 })
        freeLayer = FrameLayout(ctx); saverLayer.addView(freeLayer, FrameLayout.LayoutParams(-1, -1))
        rightPanel = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; setPadding(18, 14, 18, 14) }
        freeLayer.addView(rightPanel, FrameLayout.LayoutParams(420, 420))
        gNm = PerformanceGaugeView(ctx, "MOMENT", "Nm", 0f, 400f, "#E21B22", 3).apply { setValue(185f) }
        gKm = PerformanceGaugeView(ctx, "MOC", "KM", 0f, 250f, "#00A3E0", 4).apply { setValue(142f) }
        analogClock = MStyleAnalogClockView(ctx)
        digitalClock = DigitalClockView(ctx)
        listOf(gNm, gKm, analogClock, digitalClock).forEachIndexed { idx, v ->

            freeLayer.addView(v, FrameLayout.LayoutParams(200, 200))
            v.setOnTouchListener { view, ev ->
                if (!previewMode) return@setOnTouchListener false
                if (ev.action == MotionEvent.ACTION_DOWN) { selectedItem = idx; updatePreviewSelection(); view.tag = floatArrayOf(view.x - ev.rawX, view.y - ev.rawY) }
                else if (ev.action == MotionEvent.ACTION_MOVE) {
                    val d = view.tag as? FloatArray ?: return@setOnTouchListener true
                    view.x = (ev.rawX + d[0]).coerceIn(220f, (rootLayout.width - view.width).toFloat().coerceAtLeast(240f))
                    view.y = (ev.rawY + d[1]).coerceIn(10f, (rootLayout.height - view.height).toFloat().coerceAtLeast(50f))
                } else if (ev.action == MotionEvent.ACTION_UP) saveFreePositions()
                true
            }
        }
        dimOverlay = View(ctx).apply { setBackgroundColor(Color.BLACK); alpha = 0f; isClickable = false }
        rootLayout.addView(dimOverlay, FrameLayout.LayoutParams(-1, -1))
        if (!isScreensaver) {
            buildHomePlayerAndPlaylist()
            buildPhoneTopDrawer()
            val cross = BmwIDriveCrossView(ctx) { dir ->
                when (dir) {
                    0 -> openPhoneBtOverlay()
                    1 -> { prefs.edit().putBoolean("navi_was_active", true).apply(); launchConfiguredNavi(ctx, prefs) { openNaviPicker() } }
                    2 -> {
                        if (drawerOpen) handleLeftActionOnPlaylist()
                        else advancePlaylistStage()
                    }
                    3 -> toggleSaverPause()
                }
            }
            iDriveView = cross
            rootLayout.addView(cross, FrameLayout.LayoutParams(300, 300, Gravity.BOTTOM or Gravity.END).apply { rightMargin = 26; bottomMargin = 20 })
            val topBox = FrameLayout(ctx)
            val bSet = RoundIconButton(ctx, 0) { closeAllWindows { openSettingsOverlay() } }
            val bMic = RoundIconButton(ctx, 1) { startVoiceCommand() }
            topBox.addView(bSet, FrameLayout.LayoutParams(90, 90).apply { leftMargin = 22; topMargin = 78 })
            topBox.addView(bMic, FrameLayout.LayoutParams(90, 90).apply { leftMargin = 138; topMargin = 16 })
            topBtns = topBox
            rootLayout.addView(topBox, FrameLayout.LayoutParams(310, 185, Gravity.BOTTOM or Gravity.END).apply { rightMargin = 115; bottomMargin = 250 })

            val inc = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; visibility = View.GONE; elevation = 95f
                background = makeGaugeStyleDrawable(26f, "#10B981", 6); setPadding(22, 14, 22, 14)
            }
            val tvInc = TextView(ctx).apply { text = "📞 POŁĄCZENIE PRZYCHODZĄCE"; setTextColor(Color.WHITE); textSize = 15f; typeface = Typeface.DEFAULT_BOLD; setPadding(0, 0, 18, 0) }
            tvIncomingCaller = tvInc; inc.addView(tvInc)
            inc.addView(make3dButton(ctx, "📞 ODBIERZ", "#10B981", "#047857", "#6EE7B7") { answerOrEndCall(ctx, true); inc.visibility = View.GONE }.apply { layoutParams = LinearLayout.LayoutParams(-2, -2).apply { rightMargin = 12 } })
            inc.addView(make3dButton(ctx, "📵 ODRZUĆ", "#E21B22", "#7F1D1D", "#FCA5A5") { answerOrEndCall(ctx, false); inc.visibility = View.GONE }.apply { layoutParams = LinearLayout.LayoutParams(-2, -2) })
            incomingCallBanner = inc
            rootLayout.addView(inc, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = 16 })
        }
        buildPreviewToolbar()
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun openWebBrowserIn3dFrame() {
        closeAllWindows {
            val frame = FrameLayout(ctx).apply { background = makePlaylistInnerDrawable(28f, "#38BDF8", 8); elevation = 65f; setPadding(14, 14, 14, 14) }
            val box = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
            val topBar = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(6, 0, 6, 8) }
            topBar.addView(TextView(ctx).apply { text = "🌐 PRZEGLĄDARKA WWW (E60)"; setTextColor(Color.WHITE); textSize = 15f; typeface = Typeface.DEFAULT_BOLD; layoutParams = LinearLayout.LayoutParams(0, -2, 1f) })
            topBar.addView(make3dButton(ctx, "◀ WSTECZ", "#1E293B", "#070A10", "#64748B") { if (webViewRef?.canGoBack() == true) webViewRef?.goBack() }.apply { layoutParams = LinearLayout.LayoutParams(-2, -2).apply { rightMargin = 8 } })
            topBar.addView(make3dButton(ctx, "✕ ZAMKNIJ", "#E21B22", "#7F1D1D", "#FCA5A5") {
                webViewRef?.destroy(); webViewRef = null; rootLayout.removeView(frame); browserFrame = null
                topBtns?.visibility = if (!isScreensaver && !previewMode && playlistStage == 0 && !phoneDrawerOpen) View.VISIBLE else View.GONE
            }.apply { layoutParams = LinearLayout.LayoutParams(-2, -2) })
            box.addView(topBar)
            val wv = WebView(ctx).apply {
                settings.javaScriptEnabled = true; settings.domStorageEnabled = true
                webViewClient = WebViewClient(); webChromeClient = WebChromeClient()
                loadUrl("https://google.pl")
            }
            webViewRef = wv
            box.addView(wv, LinearLayout.LayoutParams(-1, 0, 1f))
            frame.addView(box, FrameLayout.LayoutParams(-1, -1))
            browserFrame = frame
            topBtns?.visibility = View.GONE
            rootLayout.addView(frame, FrameLayout.LayoutParams(-1, -1).apply { setMargins(26, 20, 26, 20) })
        }
    }

    private fun launchEmbeddedRadioApp() {
        val pkg = prefs.getString("radio_pkg", "") ?: ""
        val host = embeddedRadioHost ?: return
        if (pkg.isEmpty()) { drawerModeInDrawer = 1; refreshPlayerAndPlaylist(); return }
        val launch = ctx.packageManager.getLaunchIntentForPackage(pkg) ?: run { drawerModeInDrawer = 1; refreshPlayerAndPlaylist(); return }
        try {
            val loc = IntArray(2); host.getLocationOnScreen(loc)
            val w = host.width.coerceAtLeast(420); val h = host.height.coerceAtLeast(320)
            if (Build.VERSION.SDK_INT >= 24) {
                val opts = ActivityOptions.makeBasic()
                opts.launchBounds = Rect(loc[0], loc[1], loc[0] + w, loc[1] + h)
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT)
                ctx.startActivity(launch, opts.toBundle()); return
            }
        } catch (_: Exception) {}
        drawerModeInDrawer = 1; refreshPlayerAndPlaylist()
    }

    private fun buildHomePlayerAndPlaylist() {
        val pBox = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.START; elevation = 20f }
        val tvTitle = TextView(ctx).apply {
            text = musicEngine.currentTitle(); setTextColor(Color.WHITE); textSize = 15f; typeface = Typeface.DEFAULT_BOLD
            isSingleLine = true; ellipsize = TextUtils.TruncateAt.MARQUEE; marqueeRepeatLimit = -1; isSelected = true
            setShadowLayer(8f, 0f, 3f, Color.BLACK); setPadding(8, 0, 8, 8)
        }
        tvMarqueeTitle = tvTitle
        pBox.addView(tvTitle, LinearLayout.LayoutParams(430, -2))
        val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val bPrev = Round3dMediaButton(ctx, 0, 4, { musicEngine.seekBy(-5000) }) {
            if (btAudioActive) triggerBtAudioCommand(ctx, KeyEvent.KEYCODE_MEDIA_PREVIOUS) else musicEngine.prev()
        }
        val bPlay = Round3dMediaButton(ctx, 1) {
            if (btAudioActive) triggerBtAudioCommand(ctx, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE) else musicEngine.togglePlay()
        }
        val bNext = Round3dMediaButton(ctx, 3, 5, { musicEngine.seekBy(5000) }) {
            if (btAudioActive) triggerBtAudioCommand(ctx, KeyEvent.KEYCODE_MEDIA_NEXT) else musicEngine.next()
        }
        btnPrevMedia = bPrev; btnPlayMedia = bPlay; btnNextMedia = bNext
        row.addView(bPrev, LinearLayout.LayoutParams(82, 82).apply { rightMargin = 14 })
        row.addView(bPlay, LinearLayout.LayoutParams(92, 92).apply { rightMargin = 14 })
        row.addView(bNext, LinearLayout.LayoutParams(82, 82))
        pBox.addView(row); homePlayerBox = pBox
        rootLayout.addView(pBox, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.START).apply { leftMargin = 28; bottomMargin = 24 })

        val drawer = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL; visibility = View.GONE; elevation = 45f; isClickable = true
            background = null
            setPadding(12, 12, 12, 12)
        }
        val topArea = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; layoutParams = LinearLayout.LayoutParams(-1, 0, 1f) }
        val leftHost = FrameLayout(ctx).apply { layoutParams = LinearLayout.LayoutParams(0, -1, 1f) }

        val adapter = object : BaseAdapter() {
            override fun getCount(): Int = if (musicEngine.tracks.isEmpty()) 1 else musicEngine.tracks.size + 10
            override fun getItem(position: Int): Any = position
            override fun getItemId(position: Int): Long = position.toLong()
            override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
                val tv = (convertView as? TextView) ?: TextView(ctx).apply {
                    isSingleLine = true
                    ellipsize = TextUtils.TruncateAt.END
                    setPadding(14, 12, 14, 12)
                    layoutParams = AbsListView.LayoutParams(-1, 64)
                }
                if (musicEngine.tracks.isEmpty()) {
                    tv.text = "Brak utworów w folderze — kliknij w LEWO i wybierz folder"
                    tv.setTextColor(Color.LTGRAY)
                    tv.textSize = 14f
                    tv.background = null
                    return tv
                }
                val trackIdx = position - 2
                if (trackIdx !in musicEngine.tracks.indices) {
                    tv.text = ""
                    tv.textSize = 14f
                    tv.background = null
                    return tv
                }
                val tr = musicEngine.tracks[trackIdx]
                val isPlayingTrack = (trackIdx == musicEngine.currentIdx)
                val isCursorTrack = (drawerZone == 0 && trackIdx == musicEngine.selectedIdx && trackIdx != musicEngine.currentIdx)
                val prefix = when {
                    isPlayingTrack && musicEngine.isPlaying -> "▶ "
                    isPlayingTrack -> "❚❚ "
                    isCursorTrack -> "➤ "
                    else -> "${trackIdx + 1}. "
                }
                tv.text = prefix + tr.title
                tv.textSize = if (isPlayingTrack) 16f else 14f
                tv.typeface = if (isPlayingTrack || isCursorTrack) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                tv.setTextColor(
                    when {
                        isPlayingTrack -> Color.WHITE
                        isCursorTrack -> Color.parseColor("#38BDF8")
                        else -> Color.parseColor("#E2E8F0")
                    }
                )
                tv.background = when {
                    isPlayingTrack -> makePlaylistInnerDrawable(16f, "#E21B22", 5)
                    isCursorTrack -> makePlaylistInnerDrawable(16f, "#38BDF8", 4)
                    else -> makePlaylistInnerDrawable(16f, "#334155", 1)
                }
                return tv
            }
        }
        playlistAdapter = adapter

        val lv = ListView(ctx).apply {
            this.adapter = adapter
            divider = null
            dividerHeight = 6
            isVerticalScrollBarEnabled = false
            setBackgroundColor(Color.TRANSPARENT)
            setCacheColorHint(Color.TRANSPARENT)
            setOnItemClickListener { _, _, pos, _ ->
                if (musicEngine.tracks.isEmpty()) return@setOnItemClickListener
                val trackIdx = pos - 2
                if (trackIdx in musicEngine.tracks.indices) {
                    userScrolledPlaylist = false
                    musicEngine.onTrackClicked(trackIdx)
                }
            }
            setOnScrollListener(object : AbsListView.OnScrollListener {
                override fun onScrollStateChanged(view: AbsListView?, scrollState: Int) {
                    if (scrollState == AbsListView.OnScrollListener.SCROLL_STATE_TOUCH_SCROLL) {
                        userScrolledPlaylist = true
                    }
                }
                override fun onScroll(view: AbsListView?, firstVisibleItem: Int, visibleItemCount: Int, totalItemCount: Int) {}
            })
        }
        playlistListView = lv
        leftHost.addView(lv, FrameLayout.LayoutParams(-1, -1))

        val subScroll = ScrollView(ctx).apply { visibility = View.GONE }
        val subBox = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        subScroll.addView(subBox)
        playlistSubView = subScroll
        playlistSubBox = subBox
        leftHost.addView(subScroll, FrameLayout.LayoutParams(-1, -1))

        val radioHost = FrameLayout(ctx).apply { visibility = View.GONE }
        embeddedRadioHost = radioHost; leftHost.addView(radioHost, FrameLayout.LayoutParams(-1, -1))
        topArea.addView(leftHost)

        val sideCol = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; layoutParams = LinearLayout.LayoutParams(104, -1).apply { leftMargin = 10 } }
        val sideActions = listOf(
            "📁" to { drawerModeInDrawer = if (drawerModeInDrawer == 2) 0 else 2; refreshPlayerAndPlaylist() },
            "💾" to { onPickFile?.invoke(30) },
            "★" to { val ok = musicEngine.copyCurrentToFavorites(); Toast.makeText(ctx, if (ok) "Skopiowano do Ulubionych" else "Błąd kopiowania", Toast.LENGTH_SHORT).show() },
            "🗑" to {
                val idx = if (musicEngine.selectedIdx in musicEngine.tracks.indices) musicEngine.selectedIdx else musicEngine.currentIdx
                val name = musicEngine.tracks.getOrNull(idx)?.title ?: "utwór"
                showConfirmDialog("Czy usunąć plik z dysku?\n\"$name\"") {
                    val ok = musicEngine.deleteCurrentFromDisk()
                    Toast.makeText(ctx, if (ok) "Plik usunięty z dysku" else "Nie udało się usunąć", Toast.LENGTH_SHORT).show()
                }
            }
        )
        sideBtnsList.clear()
        sideActions.forEach { (ico, act) ->
            val b = make3dButton(ctx, ico, "#1E293B", "#070A10", "#64748B") { act() }.apply {
                textSize = 22f; setPadding(4, 4, 4, 4); background = makePlaylistInnerDrawable(20f, "#64748B", 4)
                layoutParams = LinearLayout.LayoutParams(-1, 0, 1f).apply { topMargin = 4; bottomMargin = 4 }
            }
            sideBtnsList.add(b); sideCol.addView(b)
        }
        topArea.addView(sideCol); drawer.addView(topArea)

        val botRow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; layoutParams = LinearLayout.LayoutParams(-1, 84).apply { topMargin = 8 } }
        val botActions = listOf(
            "📻" to { if (drawerModeInDrawer == 1) { drawerModeInDrawer = 0; refreshPlayerAndPlaylist() } else launchEmbeddedRadioApp() },
            "🌐" to {
                val bPkg = prefs.getString("browser_pkg", "") ?: ""
                if (bPkg.isNotEmpty()) ctx.packageManager.getLaunchIntentForPackage(bPkg)?.apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }?.let { ctx.startActivity(it) }
                else openWebBrowserIn3dFrame()
            },
            "⚙" to { drawerModeInDrawer = if (drawerModeInDrawer == 3) 0 else 3; refreshPlayerAndPlaylist() }
        )
        botBtnsList.clear()
        botActions.forEach { (ico, act) ->
            val b = make3dButton(ctx, ico, "#1E293B", "#070A10", "#64748B") { act() }.apply {
                textSize = 22f; setPadding(4, 4, 4, 4); background = makePlaylistInnerDrawable(20f, "#64748B", 4)
                layoutParams = LinearLayout.LayoutParams(0, -1, 1f).apply { leftMargin = 4; rightMargin = 4 }
            }
            botBtnsList.add(b); botRow.addView(b)
        }
        drawer.addView(botRow)
        playlistDrawer = drawer
        val stage1H = (rootLayout.height - 140).coerceAtLeast(320)
        rootLayout.addView(drawer, FrameLayout.LayoutParams(540, stage1H, Gravity.TOP or Gravity.START).apply { leftMargin = 20; topMargin = 14 })
    }

    private fun togglePlaylistDrawer(open: Boolean) {
        if (open) {
            if (playlistStage == 0) setPlaylistStage(1)
        } else {
            setPlaylistStage(0)
        }
    }

    private fun advancePlaylistStage() {
        val nextStage = when (playlistStage) {
            0 -> 1
            1 -> 2
            2 -> 3
            else -> 0
        }
        setPlaylistStage(nextStage)
    }

    private fun setPlaylistStage(stage: Int) {
        val dr = playlistDrawer ?: return
        val sideCol = (sideBtnsList.firstOrNull()?.parent as? View)
        val botRow = (botBtnsList.firstOrNull()?.parent as? View)
        val screenW = rootLayout.width.takeIf { it > 0 } ?: 1280
        val screenH = rootLayout.height.takeIf { it > 0 } ?: 720
        val lp = dr.layoutParams as? FrameLayout.LayoutParams ?: FrameLayout.LayoutParams(540, screenH - 140)
        val stage1Height = (screenH - 148).coerceAtLeast(240)
        val stage2Height = (screenH - 28).coerceAtLeast(360)

        when (stage) {
            1 -> {
                playlistStage = 1
                drawerOpen = true
                drawerZone = 0
                drawerModeInDrawer = 0
                userScrolledPlaylist = false
                musicEngine.selectedIdx = musicEngine.currentIdx
                tvMarqueeTitle?.visibility = View.GONE
                topBtns?.visibility = View.GONE
                sideCol?.visibility = View.GONE
                botRow?.visibility = View.GONE
                dr.background = null
                lp.width = (screenW * 0.44f).toInt().coerceIn(420, 620)
                lp.height = stage1Height
                dr.layoutParams = lp
                dr.translationX = -lp.width.toFloat()
                dr.visibility = View.VISIBLE
                dr.bringToFront()
                homePlayerBox?.bringToFront()
                dr.post { refreshPlayerAndPlaylist() }
                dr.animate().translationX(0f).setDuration(500).start()
            }
            2 -> {
                playlistStage = 2
                drawerOpen = true
                drawerZone = 0
                sideCol?.visibility = View.VISIBLE
                botRow?.visibility = View.VISIBLE
                dr.background = makePlaylistInnerDrawable(28f, "#64748B", 8)
                lp.width = (screenW * 0.72f).toInt().coerceIn(660, 1080)
                lp.height = stage2Height
                dr.layoutParams = lp
                dr.visibility = View.VISIBLE
                dr.bringToFront()
                refreshPlayerAndPlaylist()
            }
            3 -> {
                playlistStage = 3
                drawerOpen = true
                drawerZone = 0
                drawerModeInDrawer = 0
                userScrolledPlaylist = false
                musicEngine.selectedIdx = musicEngine.currentIdx
                sideCol?.visibility = View.GONE
                botRow?.visibility = View.GONE
                dr.background = null
                lp.width = (screenW * 0.44f).toInt().coerceIn(420, 620)
                lp.height = stage1Height
                dr.layoutParams = lp
                homePlayerBox?.bringToFront()
                dr.post { refreshPlayerAndPlaylist() }
            }
            else -> {
                playlistStage = 0
                drawerOpen = false
                drawerZone = 0
                drawerModeInDrawer = 0
                tvMarqueeTitle?.visibility = View.VISIBLE
                topBtns?.visibility = if (!isScreensaver && !previewMode && !phoneDrawerOpen) View.VISIBLE else View.GONE
                val hideW = lp.width.coerceAtLeast(540)
                dr.animate().translationX(-hideW.toFloat()).setDuration(500).withEndAction {
                    if (playlistStage == 0) {
                        dr.visibility = View.GONE
                        dr.background = null
                        sideCol?.visibility = View.GONE
                        botRow?.visibility = View.GONE
                    }
                }.start()
            }
        }
    }

    private fun refreshPlayerAndPlaylist() {
        btnPlayMedia?.setIconType(if (musicEngine.isPlaying) 2 else 1)
        if (!btAudioActive) tvMarqueeTitle?.text = musicEngine.currentTitle()
        updateDrawerFocusVisuals()

        val lv = playlistListView ?: return
        val subScroll = playlistSubView ?: return
        val subBox = playlistSubBox ?: return
        val radioHost = embeddedRadioHost ?: return

        if (drawerModeInDrawer == 0) {
            lv.visibility = View.VISIBLE
            subScroll.visibility = View.GONE
            radioHost.visibility = View.GONE
            playlistAdapter?.notifyDataSetChanged()
            if (!userScrolledPlaylist && musicEngine.tracks.isNotEmpty() && musicEngine.currentIdx in musicEngine.tracks.indices) {
                val targetPos = (musicEngine.currentIdx + 2).coerceIn(0, (playlistAdapter?.count ?: 1) - 1)
                val thirdRowOffsetPx = 2 * 70
                lv.setSelectionFromTop(targetPos, thirdRowOffsetPx)
                lv.post {
                    lv.setSelectionFromTop(targetPos, thirdRowOffsetPx)
                }
            }

            return
        }

        lv.visibility = View.GONE
        if (drawerModeInDrawer == 1) {
            subScroll.visibility = View.GONE
            radioHost.visibility = View.VISIBLE
            radioHost.removeAllViews()
            val rBox = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; setPadding(10, 10, 10, 10) }
            rBox.addView(TextView(ctx).apply { text = "📻 RADIO INTERNETOWE"; setTextColor(Color.WHITE); textSize = 15f; typeface = Typeface.DEFAULT_BOLD; setPadding(4, 0, 4, 8) })
            val stations = listOf(
                "RMF FM" to "https://rmfstream.pl",
                "Radio ZET" to "https://redcdn.pl",
                "Antyradio" to "https://eurozet.pl",
                "Eska Rock" to "https://smcdn.pl"
            )
            stations.forEach { (stName, url) ->
                rBox.addView(make3dButton(ctx, "▶  " + stName, "#1E293B", "#070A10", "#38BDF8") {
                    musicEngine.pauseOnBackground()
                    stopRadio()
                    try {
                        radioPlayer = MediaPlayer().apply {
                            setOnErrorListener { _, _, _ -> Toast.makeText(ctx, "Błąd strumienia: $stName", Toast.LENGTH_SHORT).show(); true }
                            setDataSource(url)
                            setOnPreparedListener { it.start(); tvMarqueeTitle?.text = "📻 $stName" }
                            prepareAsync()
                        }
                    } catch (_: Throwable) {}
                }.apply { background = makePlaylistInnerDrawable(16f, "#38BDF8", 3); layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = 6 } })
            }
            rBox.addView(make3dButton(ctx, "⏹ ZATRZYMAJ RADIO", "#7F1D1D", "#070A10", "#FCA5A5") {
                stopRadio(); refreshPlayerAndPlaylist()
            }.apply { layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = 4; bottomMargin = 8 } })
            rBox.addView(make3dButton(ctx, "⬅ WRÓĆ DO LISTY UTWORÓW", "#1E293B", "#070A10", "#64748B") {
                drawerModeInDrawer = 0; refreshPlayerAndPlaylist()
            })
            radioHost.addView(rBox)
            return
        }

        radioHost.visibility = View.GONE
        subScroll.visibility = View.VISIBLE
        subBox.removeAllViews()

        if (drawerModeInDrawer == 2) {
            subBox.addView(TextView(ctx).apply { text = "📁 WYBIERZ PODFOLDER"; setTextColor(Color.WHITE); textSize = 15f; typeface = Typeface.DEFAULT_BOLD; setPadding(6, 4, 6, 8) })
            val subs = musicEngine.listSubfolders(musicEngine.getRootMusicDir())
            subs.forEach { dir ->
                subBox.addView(make3dButton(ctx, "📂  " + dir.name, "#1E293B", "#070A10", "#38BDF8") {
                    musicEngine.loadFolder(dir, false)
                    drawerModeInDrawer = 0
                    refreshPlayerAndPlaylist()
                }.apply { background = makePlaylistInnerDrawable(16f, "#38BDF8", 3); layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = 6 } })
            }
            subBox.addView(make3dButton(ctx, "⬅ WRÓĆ DO LISTY", "#334155", "#070A10", "#64748B") { drawerModeInDrawer = 0; refreshPlayerAndPlaylist() })
        } else if (drawerModeInDrawer == 3) {
            subBox.addView(TextView(ctx).apply { text = "⚙ USTAWIENIA PLAYLISTY I DŹWIĘKU"; setTextColor(Color.WHITE); textSize = 15f; typeface = Typeface.DEFAULT_BOLD; setPadding(6, 4, 6, 8) })
            val rowSort = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
            rowSort.addView(make3dButton(ctx, "SORT A–Z", "#1E293B", "#070A10", "#38BDF8") { musicEngine.sortTracks(true); drawerModeInDrawer = 0; refreshPlayerAndPlaylist() }.apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = 4 } })
            rowSort.addView(make3dButton(ctx, "SORT Z–A", "#1E293B", "#070A10", "#38BDF8") { musicEngine.sortTracks(false); drawerModeInDrawer = 0; refreshPlayerAndPlaylist() }.apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = 4 } })
            subBox.addView(rowSort)

            subBox.addView(make3dButton(ctx, if (musicEngine.isShuffle()) "🔀 LOSOWO: WŁ" else "🔀 LOSOWO: WYŁ", "#1E293B", "#070A10", "#38BDF8") {
                prefs.edit().putBoolean("pl_shuffle", !musicEngine.isShuffle()).apply(); refreshPlayerAndPlaylist()
            }.apply { layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = 6 } })

            subBox.addView(make3dButton(ctx, if (musicEngine.isRepeat()) "🔁 POWTARZANIE: WŁ" else "🔁 POWTARZANIE: WYŁ", "#1E293B", "#070A10", "#38BDF8") {
                prefs.edit().putBoolean("pl_repeat", !musicEngine.isRepeat()).apply(); refreshPlayerAndPlaylist()
            }.apply { layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = 6 } })

            subBox.addView(make3dButton(ctx, if (musicEngine.isAutoNextFolder()) "📂 AUTO-KOLEJNY FOLDER: WŁ" else "📂 AUTO-KOLEJNY FOLDER: WYŁ", "#1E293B", "#070A10", "#38BDF8") {
                prefs.edit().putBoolean("pl_next_folder", !musicEngine.isAutoNextFolder()).apply(); refreshPlayerAndPlaylist()
            }.apply { layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = 6 } })

            subBox.addView(TextView(ctx).apply { text = "Bas: ${musicEngine.getBassLevel()}%"; setTextColor(Color.WHITE); textSize = 13f; setPadding(4, 10, 4, 2) })
            subBox.addView(SeekBar(ctx).apply {
                max = 100; progress = musicEngine.getBassLevel()
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(s: SeekBar?, p: Int, u: Boolean) { if (u) musicEngine.setBassLevel(p) }
                    override fun onStartTrackingTouch(s: SeekBar?) {}
                    override fun onStopTrackingTouch(s: SeekBar?) {}
                })
            })

            subBox.addView(TextView(ctx).apply { text = "Sopran: ${musicEngine.getTrebleLevel()}%"; setTextColor(Color.WHITE); textSize = 13f; setPadding(4, 8, 4, 2) })
            subBox.addView(SeekBar(ctx).apply {
                max = 100; progress = musicEngine.getTrebleLevel()
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(s: SeekBar?, p: Int, u: Boolean) { if (u) musicEngine.setTrebleLevel(p) }
                    override fun onStartTrackingTouch(s: SeekBar?) {}
                    override fun onStopTrackingTouch(s: SeekBar?) {}
                })
            })

            subBox.addView(TextView(ctx).apply { text = "Przezroczystość ramki playlisty: ${prefs.getInt("pl_alpha", 92)}%"; setTextColor(Color.WHITE); textSize = 13f; setPadding(4, 8, 4, 2) })
            subBox.addView(SeekBar(ctx).apply {
                max = 85; progress = (prefs.getInt("pl_alpha", 92) - 15).coerceIn(0, 85)
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(s: SeekBar?, p: Int, u: Boolean) {
                        if (u) { prefs.edit().putInt("pl_alpha", p + 15).apply(); applyPlaylistTransparency() }
                    }
                    override fun onStartTrackingTouch(s: SeekBar?) {}
                    override fun onStopTrackingTouch(s: SeekBar?) {}
                })
            })

            subBox.addView(make3dButton(ctx, "⬅ WRÓĆ DO LISTY", "#334155", "#070A10", "#64748B") {
                drawerModeInDrawer = 0; refreshPlayerAndPlaylist()
            }.apply { layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = 10 } })
        }
    }

    private fun buildPreviewToolbar() {
        val bar = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER; visibility = View.GONE; elevation = 70f
            background = makeGaugeStyleDrawable(24f, "#E21B22", 4); setPadding(14, 8, 14, 8)
        }
        bar.addView(make3dButton(ctx, "➖ MNIEJ", "#1E293B", "#070A10", "#64748B") { resizeSelectedItem(-22) }.apply { layoutParams = LinearLayout.LayoutParams(-2, -2).apply { rightMargin = 6 } })
        bar.addView(make3dButton(ctx, "➕ WIĘCEJ", "#1E293B", "#070A10", "#64748B") { resizeSelectedItem(22) }.apply { layoutParams = LinearLayout.LayoutParams(-2, -2).apply { rightMargin = 6 } })
        bar.addView(make3dButton(ctx, "🎨 KOLOR", "#1E293B", "#070A10", "#38BDF8") { cycleSelectedColor() }.apply { layoutParams = LinearLayout.LayoutParams(-2, -2).apply { rightMargin = 6 } })
        bar.addView(make3dButton(ctx, "✓ GOTOWE", "#10B981", "#047857", "#6EE7B7") { previewMode = false; applySettings() }.apply { layoutParams = LinearLayout.LayoutParams(-2, -2) })
        previewBar = bar
        rootLayout.addView(bar, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = 14 })
    }

    private fun resizeSelectedItem(delta: Int) {
        val items = listOf(gNm, gKm, analogClock, digitalClock)
        val v = items.getOrNull(selectedItem) ?: return
        val lp = v.layoutParams as? FrameLayout.LayoutParams ?: return
        val ns = (lp.width + delta).coerceIn(120, 380)
        lp.width = ns; lp.height = ns; v.layoutParams = lp
        prefs.edit().putInt("free_size_" + selectedItem, ns).apply()
    }

    private fun cycleSelectedColor() {
        val key = "item_color_" + selectedItem
        val cur = prefs.getString(key, "#E21B22") ?: "#E21B22"
        val next = colorPalette[(colorPalette.indexOf(cur) + 1) % colorPalette.size]
        prefs.edit().putString(key, next).apply()
        applySettings()
    }

    private fun updatePreviewSelection() {
        val items = listOf(gNm, gKm, analogClock, digitalClock)
        items.forEachIndexed { idx, v ->
            v.alpha = if (!previewMode || idx == selectedItem) 1.0f else 0.72f
        }
    }

    private fun saveFreePositions() {
        listOf(gNm, gKm, analogClock, digitalClock).forEachIndexed { idx, v ->
            prefs.edit().putFloat("free_x_" + idx, v.x).putFloat("free_y_" + idx, v.y).apply()
        }
    }

    fun applySettings() {
        val showSaver = isScreensaver || previewMode
        saverLayer.visibility = if (showSaver) View.VISIBLE else View.GONE
        previewBar?.visibility = if (!isScreensaver && previewMode) View.VISIBLE else View.GONE
        homePlayerBox?.visibility = if (!showSaver) View.VISIBLE else View.GONE
        iDriveView?.visibility = if (!showSaver) View.VISIBLE else View.GONE
        topBtns?.visibility = if (!showSaver && playlistStage == 0 && !phoneDrawerOpen && activeOverlay == null && browserFrame == null) View.VISIBLE else View.GONE

        val dimPct = prefs.getInt("saver_dim", 0).coerceIn(0, 85)
        dimOverlay.alpha = if (showSaver) (dimPct / 100f) else 0f

               val maxNm = prefs.getInt("max_nm", 400).toFloat()
        val maxKm = prefs.getInt("max_km", 200).toFloat()
        gNm.setMaxValue(maxNm)
        gKm.setMaxValue(maxKm)

        val lStyle = prefs.getInt("left_style", 1)
        leftPanel.background = when (lStyle) {
            1 -> makeGaugeStyleDrawable(26f, "#64748B", 5)
            2 -> makeGaugeStyleDrawable(26f, "#334155", 2)
            else -> null
        }

        val rFrame = prefs.getBoolean("right_frame_mode", false)
        rightPanel.visibility = if (rFrame && showSaver) View.VISIBLE else View.GONE
        val rStyle = prefs.getInt("right_style", 1)
        rightPanel.background = when (rStyle) {
            1 -> makeGaugeStyleDrawable(26f, "#64748B", 5)
            2 -> makeGaugeStyleDrawable(26f, "#334155", 2)
            else -> null
        }

        listOf(gNm, gKm, analogClock, digitalClock).forEachIndexed { idx, v ->
            val colHex = prefs.getString("item_color_" + idx, "#E21B22") ?: "#E21B22"
            when (v) {
                is PerformanceGaugeView -> v.setAccentHex(colHex)
                is MStyleAnalogClockView -> { v.accentColor = Color.parseColor(colHex); v.invalidate() }
                is DigitalClockView -> { v.textColor = Color.parseColor(colHex); v.invalidate() }
            }
            val sz = prefs.getInt("free_size_" + idx, 195)
            val lp = v.layoutParams as? FrameLayout.LayoutParams ?: FrameLayout.LayoutParams(sz, sz)
            lp.width = sz; lp.height = sz; v.layoutParams = lp
            v.x = prefs.getFloat("free_x_" + idx, 320f + (idx % 2) * 230f)
            v.y = prefs.getFloat("free_y_" + idx, 36f + (idx / 2) * 225f)
        }
        updatePreviewSelection()
        updateBackgroundPhoto()

        val wantDemo = showSaver && prefs.getBoolean("demo_mode", false)
        if (wantDemo && !demoMode) { demoMode = true; handler.post(demoRunnable) }
        else if (!wantDemo) { demoMode = false }
    }

    private fun openNaviPicker() {
        closeAllWindows {
            val ov = buildNaviPickerOverlay(ctx, prefs) {
                activeOverlay?.let { rootLayout.removeView(it); activeOverlay = null }
                topBtns?.visibility = if (!isScreensaver && !previewMode && playlistStage == 0 && !phoneDrawerOpen) View.VISIBLE else View.GONE
            }
            activeOverlay = ov
            topBtns?.visibility = View.GONE
            rootLayout.addView(ov, FrameLayout.LayoutParams(-1, -1))
        }
    }

    private fun openAppSlotPicker(prefKey: String, title: String) {
        val bg = FrameLayout(ctx).apply { setBackgroundColor(Color.parseColor("#F5060911")); isClickable = true }
        val scroll = ScrollView(ctx)
        val box = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; setPadding(44, 32, 44, 44) }
        val top = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        top.addView(TextView(ctx).apply { text = title; setTextColor(Color.WHITE); textSize = 17f; typeface = Typeface.DEFAULT_BOLD; layoutParams = LinearLayout.LayoutParams(0, -2, 1f) })
        top.addView(make3dButton(ctx, "✕ ZAMKNIJ", "#475569", "#1E293B", "#94A3B8") {
            activeOverlay?.let { rootLayout.removeView(it); activeOverlay = null }
            openSettingsOverlay()
        }.apply { layoutParams = LinearLayout.LayoutParams(-2, -2) })
        box.addView(top)
        val pm = ctx.packageManager
        pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) }, 0)
            .sortedBy { it.loadLabel(pm).toString() }
            .forEach { info ->
                val pkgName = info.activityInfo.packageName
                if (pkgName != ctx.packageName) {
                    box.addView(make3dButton(ctx, info.loadLabel(pm).toString(), "#1E293B", "#0F172A", "#64748B") {
                        prefs.edit().putString(prefKey, pkgName).apply()
                        activeOverlay?.let { rootLayout.removeView(it); activeOverlay = null }
                        openSettingsOverlay()
                    })
                }
            }
        scroll.addView(box); bg.addView(scroll, FrameLayout.LayoutParams(-1, -1))
        activeOverlay?.let { rootLayout.removeView(it) }
        activeOverlay = bg
        rootLayout.addView(bg, FrameLayout.LayoutParams(-1, -1))
    }

    private fun openSettingsOverlay() {
        val ov = buildMainSettingsOverlay(
            ctx = ctx,
            prefs = prefs,
            onPickPhoto = { slot -> onPickFile?.invoke(slot) },
            onPickAppSlot = { key, title -> openAppSlotPicker(key, title) },
            onOpenCanMenu = {
                val cm = buildCanSettingsOverlay(
                    ctx = ctx,
                    prefs = prefs,
                    lastKeyInfo = lastKnobKeyInfo,
                    canLightInfo = canLightInfo,
                    onStartKnobCalibration = { tv -> tvLearnPrompt = tv; learningStep = 0; tv.text = "1/7: Obróć pokrętłem iDrive w LEWO" },
                    onStartKeyBind = { k, tv -> tvLearnPrompt = tv; pendingBindKey = k; tv.text = "Naciśnij przycisk na kierownicy/iDrive..." }
                ) {
                    learningStep = -1; pendingBindKey = ""; tvLearnPrompt = null
                    activeOverlay?.let { rootLayout.removeView(it); activeOverlay = null }
                    openSettingsOverlay()
                }
                activeOverlay?.let { rootLayout.removeView(it) }
                activeOverlay = cm
                rootLayout.addView(cm, FrameLayout.LayoutParams(-1, -1))
            },
            onOpenSaverMenu = {
                val sm = buildSaverSettingsOverlay(
                    ctx = ctx,
                    prefs = prefs,
                    isDemo = demoMode,
                    onDemoToggle = { chk ->
                        prefs.edit().putBoolean("demo_mode", chk).apply()
                        if (chk && !demoMode) { demoMode = true; handler.post(demoRunnable) }
                        else if (!chk) { demoMode = false }
                    },
                    onPickSaverPhoto = { onPickFile?.invoke(10) },
                    onOpenPreview = {
                        activeOverlay?.let { rootLayout.removeView(it); activeOverlay = null }
                        previewMode = true
                        applySettings()
                    },
                    onRefresh = { applySettings() }
                ) {
                    activeOverlay?.let { rootLayout.removeView(it); activeOverlay = null }
                    openSettingsOverlay()
                }
                activeOverlay?.let { rootLayout.removeView(it) }
                activeOverlay = sm
                rootLayout.addView(sm, FrameLayout.LayoutParams(-1, -1))
            },
            onShowBootSplash = {
                activeOverlay?.let { rootLayout.removeView(it); activeOverlay = null }
                applySettings()
                triggerBootSplash()
            },
            onTestLight = { st -> manualLightTest = true; lightState = st; updateBackgroundPhoto() }
        ) {
            activeOverlay?.let { rootLayout.removeView(it); activeOverlay = null }
            applySettings()
        }
        activeOverlay = ov
        topBtns?.visibility = View.GONE
        rootLayout.addView(ov, FrameLayout.LayoutParams(-1, -1))
    }
}

class RoundIconButton(c: Context, private val type: Int, private val onClick: () -> Unit) : View(c) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private var pressed = false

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
        p.color = if (pressed) Color.parseColor("#E21B22") else Color.parseColor("#64748B")
        cv.drawCircle(cx, cy, r * 0.94f, p)
        p.style = Paint.Style.FILL
        p.color = Color.WHITE
        p.textAlign = Paint.Align.CENTER
        p.textSize = r * 0.72f
        cv.drawText(if (type == 0) "⚙" else "🎤", cx, cy + r * 0.25f, p)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(ev: MotionEvent): Boolean {
        when (ev.action) {
            MotionEvent.ACTION_DOWN -> { pressed = true; invalidate(); return true }
            MotionEvent.ACTION_UP -> { pressed = false; invalidate(); onClick(); return true }
            MotionEvent.ACTION_CANCEL -> { pressed = false; invalidate(); return true }
        }
        return super.onTouchEvent(ev)
    }
}
