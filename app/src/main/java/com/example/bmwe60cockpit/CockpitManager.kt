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
import android.provider.Settings

class CockpitManager(private val ctx: Context, private val isScreensaver: Boolean, private val onPickFile: ((Int) -> Unit)? = null) {
    val rootLayout = FrameLayout(ctx)
    private val prefs = ctx.getSharedPreferences("e60_cockpit_cfg", Context.MODE_PRIVATE)
    private val handler = Handler(Looper.getMainLooper())
    private val musicEngine = E60MusicEngine(ctx, prefs)
    private var radioPlayer: MediaPlayer? = null
    private var voiceAssistant: E60VoiceAssistant? = null
    private lateinit var bgImage: ImageView; private lateinit var saverLayer: FrameLayout; private lateinit var freeLayer: FrameLayout
    private lateinit var leftPanel: LinearLayout; private lateinit var rightPanel: LinearLayout; private lateinit var dimOverlay: View
    private lateinit var logoView: Bmw3dLogoView; private lateinit var gEct: PerformanceGaugeView; private lateinit var gEot: PerformanceGaugeView; private lateinit var gVolt: PerformanceGaugeView
    private lateinit var gNm: PerformanceGaugeView; private lateinit var gKm: PerformanceGaugeView
    private lateinit var analogClock: MStyleAnalogClockView; private lateinit var digitalClock: DigitalClockView
    private var iDriveView: BmwIDriveCrossView? = null; private var topBtns: View? = null
    private var homePlayerBox: LinearLayout? = null; private var tvMarqueeTitle: TextView? = null
    private var btnPrevMedia: Round3dMediaButton? = null; private var btnPlayMedia: Round3dMediaButton? = null; private var btnNextMedia: Round3dMediaButton? = null
    private var playlistDrawer: LinearLayout? = null; private var playlistScroll: ScrollView? = null; private var playlistItemsBox: LinearLayout? = null
    private var phoneDrawer: LinearLayout? = null; private var phoneDrawerOpen = false
    private var embeddedRadioHost: FrameLayout? = null
    private var activeOverlay: View? = null; private var browserFrame: FrameLayout? = null; private var webViewRef: WebView? = null
    private var confirmOverlay: ViewGroup? = null; private var confirmYesSelected = false; private var confirmAction: (() -> Unit)? = null
    private var btnConfirmNo: Button? = null; private var btnConfirmYes: Button? = null
    private var incomingCallBanner: LinearLayout? = null; private var tvIncomingCaller: TextView? = null

    private var drawerOpen = false; private var drawerModeInDrawer = 0
    private var userScrolledPlaylist = false
    private var drawerZone = 0
    private var sideBtnIdx = 0; private var botBtnIdx = 0
    private val sideBtnsList = mutableListOf<Button>()
    private val botBtnsList = mutableListOf<Button>()

    private var saverPaused = false; var lastKnobKeyInfo = "Brak (obróć lub wciśnij pokrętło)"
    private var canIllActive = false; private var canLightInfo = "Oczekiwanie na CAN"; private var manualLightTest = false
    private var learningStep = -1; private var tvLearnPrompt: TextView? = null
    private var pendingBindKey: String = ""
    private var previewBar: LinearLayout? = null; private var splashOverlay: FrameLayout? = null
    private var previewMode = false; private var lightState = 0; private var demoMode = false; private var phase = 0.0; private var selectedItem = 0              
    private val colorPalette = listOf("#E21B22", "#00A3E0", "#FFFFFF", "#F59E0B", "#10B981", "#A855F7")

    private var inCallActive = false
    private var lastUserInteractionMs = System.currentTimeMillis()
    private var playlistStage = 0
    private var subMenuFocusIdx = 0
    private var subMenuEditActive = false
    private val subMenuWidgets = mutableListOf<View>()
    private var phoneFocusIdx = 0
    private var phoneEditActive = false
    private val phoneFocusWidgets = mutableListOf<View>()
    private var overlayFocusIdx = 0
    private var overlayEditActive = false
    private val overlayWidgets = mutableListOf<View>()
    private var btAudioActive = false
    private var logcatCanActive = false
    private var initialBrightness = -1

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
            phase += 0.07; val w = (sin(phase) + 1.0).toFloat() / 2f; val maxNm = prefs.getInt("max_nm", 400).toFloat()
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
        buildUI(); try { musicEngine.restoreLastSession() } catch (_: Throwable) {}; applySettings(); try { setupCallMonitor() } catch (_: Throwable) {}
        handler.postDelayed(beepRunnable, 2000)
        if (!isScreensaver) {
            triggerBootSplash()
            if (prefs.getBoolean("navi_was_active", false)) handler.postDelayed({ launchConfiguredNavi(ctx, prefs) {} }, 2500)
        }
        try {
            val filter = android.content.IntentFilter().apply {
                addAction("com.zq.canbus.action.KEY"); addAction("com.zq.action.KEY_EVENT"); addAction("com.dofun.carsetting.KEY")
                addAction("android.intent.action.MEDIA_BUTTON"); addAction("com.zq.canbus.action.LIGHT"); addAction("com.zq.action.ILL_STATE"); addAction("com.dofun.carsetting.ILL")
            }
            val rcv = object : android.content.BroadcastReceiver() {
                override fun onReceive(c: Context?, i: Intent?) {
                    val act = i?.action ?: ""
                    if (act.contains("LIGHT", true) || act.contains("ILL", true)) {
                        val st = i?.getIntExtra("state", i.getIntExtra("ill", i.getIntExtra("light", 1))) ?: 1
                        canIllActive = st > 0; manualLightTest = false; lightState = if (canIllActive) 2 else 0; updateBackgroundPhoto(); return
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
        playlistDrawer?.background = makePlaylistInnerDrawable(28f, "#64748B", 8)
        phoneDrawer?.background = makePlaylistInnerDrawable(28f, "#64748B", 8)
        updateDrawerFocusVisuals()
        if (drawerOpen && drawerModeInDrawer == 0) refreshPlayerAndPlaylist()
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
        if (keyCode == KeyEvent.KEYCODE_MENU) {
            if (phoneDrawerOpen) { togglePhoneDrawer(false); return true }
            if (drawerOpen) { handleTwoStepPlaylistClose(); return true }
            closeAllWindows(); return true
        }
        if (drawerOpen) {
            when (keyCode) {
                KeyEvent.KEYCODE_DPAD_UP -> { moveDrawerSelection(-1); return true }
                KeyEvent.KEYCODE_DPAD_DOWN -> { moveDrawerSelection(1); return true }
                KeyEvent.KEYCODE_DPAD_RIGHT -> {
                    if (drawerZone == 0) { drawerZone = 1; sideBtnIdx = 0 }
                    else if (drawerZone == 2) { botBtnIdx = (botBtnIdx + 1) % 3 }
                    updateDrawerFocusVisuals(); return true
                }
                KeyEvent.KEYCODE_DPAD_LEFT -> {
                    if (drawerZone == 1) { drawerZone = 0 }
                    else if (drawerZone == 2) { botBtnIdx = (botBtnIdx + 2) % 3 }
                    else { advancePlaylistStage()}
                    updateDrawerFocusVisuals(); return true
                }
                KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> { executeDrawerSelection(); return true }
                KeyEvent.KEYCODE_BACK -> { handleTwoStepPlaylistClose(); return true }
            }
        }
        val mode = prefs.getInt("idrive_knob_mode", 0)
        val centerPlay = prefs.getBoolean("idrive_center_play", false)
        when (keyCode) {
            KeyEvent.KEYCODE_DPAD_UP -> { togglePhoneDrawer(true); return true }
            KeyEvent.KEYCODE_DPAD_DOWN -> { launchIndependentScreensaver(); return true }
            KeyEvent.KEYCODE_DPAD_RIGHT -> { prefs.edit().putBoolean("navi_was_active", true).apply(); launchConfiguredNavi(ctx, prefs) { openNaviPicker() }; return true }
            KeyEvent.KEYCODE_DPAD_LEFT -> { advancePlaylistStage(); return true }
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> { if (centerPlay) { if (btAudioActive) triggerBtAudioCommand(ctx, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE) else musicEngine.togglePlay() } else toggleSaverPause(); return true }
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
        if (userScrolledPlaylist || musicEngine.selectedIdx != musicEngine.currentIdx || drawerZone != 0) {
            userScrolledPlaylist = false; drawerZone = 0; musicEngine.selectedIdx = musicEngine.currentIdx
            updateDrawerFocusVisuals(); refreshPlayerAndPlaylist()
        } else togglePlaylistDrawer(false)
    }

    fun handleRotaryScroll(delta: Float): Boolean {
        if (delta == 0f) return false
        if (isScreensaver) { ctx.sendBroadcast(Intent("com.example.bmwe60cockpit.CLOSE_SAVER")); return true }
        notifyUserActivity()                  
        val sig = if (delta < 0) -2001 else -2002
        lastKnobKeyInfo = if (delta > 0) "OBRÓT W PRAWO (+)" else "OBRÓT W LEWO (-)"
        if (recordCalibrationSignal(sig)) return true
        if (btAudioActive) triggerBtAudioCommand(ctx, if (delta > 0) KeyEvent.KEYCODE_MEDIA_NEXT else KeyEvent.KEYCODE_MEDIA_PREVIOUS) else if (delta > 0) musicEngine.next() else musicEngine.prev()                  
        if (confirmOverlay != null) { confirmYesSelected = !confirmYesSelected; updateConfirmHighlight(); return true }
        if (drawerOpen) { moveDrawerSelection(if (delta > 0) 1 else -1); return true }
        if (delta > 0) musicEngine.next() else musicEngine.prev()
        return true
    }

    private fun moveDrawerSelection(step: Int) {
        if (drawerZone == 0) {
            if (musicEngine.tracks.isNotEmpty()) {
                userScrolledPlaylist = false
                val base = if (musicEngine.selectedIdx in musicEngine.tracks.indices) musicEngine.selectedIdx else musicEngine.currentIdx
                musicEngine.selectedIdx = (base + step).coerceIn(0, musicEngine.tracks.size - 1)
                refreshPlayerAndPlaylist()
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
            if (target in musicEngine.tracks.indices) musicEngine.playIndex(target, true)
        } else if (drawerZone == 1) sideBtnsList.getOrNull(sideBtnIdx)?.performClick()
        else if (drawerZone == 2) botBtnsList.getOrNull(botBtnIdx)?.performClick()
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
        btRow.addView(make3dButton(ctx, "🔗 BT", "#1E293B", "#070A10", "#38BDF8") {
            btDevList.visibility = if (btDevList.visibility == View.VISIBLE) View.GONE else View.VISIBLE
            if (btDevList.visibility == View.VISIBLE) {
                btDevList.removeAllViews()
                val devs = getPairedBtDevices(ctx)
                if (devs.isEmpty()) btDevList.addView(make3dButton(ctx, "PARUJ BLUETOOTH", "#2563EB", "#1E3A8A", "#60A5FA") { try { ctx.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) {} })
                else devs.forEach { d -> @SuppressLint("MissingPermission") val n = try { d.name ?: d.address } catch (_: Throwable) { d.address }; btDevList.addView(make3dButton(ctx, "📱 Połącz: $n", "#1E293B", "#070A10", "#38BDF8") { connectOrOpenBtDevice(ctx, d) }) }
            }
        }.apply { textSize = 14f; setPadding(8, 10, 8, 10); background = makePlaylistInnerDrawable(20f, "#38BDF8", 5); layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = 4 } })
        btRow.addView(make3dButton(ctx, "🎵 BT AUDIO", "#1E293B", "#070A10", "#38BDF8") {
            btAudioActive = !btAudioActive
            if (btAudioActive) { musicEngine.pauseOnBackground(); tvMarqueeTitle?.text = "Bluetooth Audio (A2DP) — Sterowanie telefonem"; triggerBtAudioCommand(ctx, KeyEvent.KEYCODE_MEDIA_PLAY) }
            else refreshPlayerAndPlaylist()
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
            try { ctx.startActivity(Intent(Intent.ACTION_DIAL).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) {}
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
        val contacts = loadPhoneContacts(ctx)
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
        renderContacts("")
        searchEt.addTextChangedListener(object : android.text.TextWatcher {
            override fun afterTextChanged(s: android.text.Editable?) { renderContacts(s?.toString() ?: "") }
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        })
        contactsContainer.addView(searchEt); contactsContainer.addView(contactsList)

        val bContacts = make3dButton(ctx, "📖 KONTAKTY ▼", "#1E293B", "#070A10", "#38BDF8") {}.apply {
            textSize = 15f; setPadding(8, 12, 8, 12); background = makePlaylistInnerDrawable(20f, "#38BDF8", 4)
        }
        bContacts.setOnClickListener {
            contactsExpanded = !contactsExpanded
            contactsContainer.visibility = if (contactsExpanded) View.VISIBLE else View.GONE
            bContacts.text = if (contactsExpanded) "📖 KONTAKTY ▲" else "📖 KONTAKTY ▼"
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
        val box = FrameLayout(ctx).apply { setBackgroundColor(Color.parseColor("#04060A")); isClickable = true; alpha = 1f }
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
                    if (line.contains("headlightStatus -> 1")) {
                        handler.post { manualLightTest = false; lightState = 1; canLightInfo = "WY-CanbusState: WŁĄCZONE (1)"; updateBackgroundPhoto() }
                    } else if (line.contains("headlightStatus -> 0")) {
                        handler.post { manualLightTest = false; lightState = 0; canLightInfo = "WY-CanbusState: WYŁĄCZONE (0)"; updateBackgroundPhoto() }
                    } else if (line.contains("dire = left")) {
                        handler.post { handleRotaryScroll(-1f) }
                    } else if (line.contains("dire = right")) {
                        handler.post { handleRotaryScroll(1f) }
                    }
                }
            } catch (_: Throwable) {}
        }.start()
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun buildUI() {
        rootLayout.setBackgroundColor(Color.parseColor("#05070B"))
        bgImage = ImageView(ctx).apply { scaleType = ImageView.ScaleType.CENTER_CROP }; rootLayout.addView(bgImage, FrameLayout.LayoutParams(-1, -1))
        saverLayer = FrameLayout(ctx); rootLayout.addView(saverLayer, FrameLayout.LayoutParams(-1, -1))
        freeLayer = FrameLayout(ctx); saverLayer.addView(freeLayer, FrameLayout.LayoutParams(-1, -1))

        leftPanel = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; setPadding(12, 18, 12, 18) }
        logoView = Bmw3dLogoView(ctx); leftPanel.addView(logoView)
        val leftGaugesBox = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; layoutParams = LinearLayout.LayoutParams(-1, 0, 1f) }
        gEct = PerformanceGaugeView(ctx, "ECT", "°C", 40f, 120f, "#00A3E0", 1); gEot = PerformanceGaugeView(ctx, "EOT", "°C", 40f, 150f, "#F59E0B", 2); gVolt = PerformanceGaugeView(ctx, "VOLT", "V", 10f, 16f, "#10B981", 3)
        leftGaugesBox.addView(gEct); leftGaugesBox.addView(gEot); leftGaugesBox.addView(gVolt); leftPanel.addView(leftGaugesBox)
        saverLayer.addView(leftPanel, FrameLayout.LayoutParams(240, -1, Gravity.START))

        rightPanel = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; setPadding(12, 18, 12, 18) }
        saverLayer.addView(rightPanel, FrameLayout.LayoutParams(260, -1, Gravity.END))

        gNm = PerformanceGaugeView(ctx, "Nm", "Nm", 0f, 400f, "#E21B22", 4); gKm = PerformanceGaugeView(ctx, "KM", "KM", 0f, 200f, "#00A3E0", 5)
        analogClock = MStyleAnalogClockView(ctx); digitalClock = DigitalClockView(ctx)
        setupDragAndSelect(gNm, "nm_x", "nm_y", 0); setupDragAndSelect(gKm, "km_x", "km_y", 1)
        setupDragAndSelect(analogClock, "aclk_x", "aclk_y", 2); setupDragAndSelect(digitalClock, "dclk_x", "dclk_y", 3)

        dimOverlay = View(ctx).apply { setBackgroundColor(Color.BLACK); alpha = 0f; isClickable = false }
        saverLayer.addView(dimOverlay, FrameLayout.LayoutParams(-1, -1))

        if (!isScreensaver) {
            buildHomePlayerAndDrawer()
            iDriveView = BmwIDriveCrossView(ctx) { dir ->
                when (dir) {
                    0 -> togglePhoneDrawer(true)
                    1 -> { prefs.edit().putBoolean("navi_was_active", true).apply(); launchConfiguredNavi(ctx, prefs) { openNaviPicker() } }
                    2 -> { if (playlistStage > 0) advancePlaylistStage() else closeAllWindows { advancePlaylistStage() } }
                    3 -> toggleSaverPause()
                }
            }
            rootLayout.addView(iDriveView, FrameLayout.LayoutParams(220, 220, Gravity.BOTTOM or Gravity.END).apply { rightMargin = 28; bottomMargin = 28 })

            // Tylko 2 przyciski: Ustawienia (godz. 14) oraz Asystent Glosowy (kolejny po luku nad iDrive), powiekszone o 50% (114x114), widoczne tylko w glownym menu
            val btnSize = 114
            val ringR = 110f + 16f + (btnSize / 2f)
            val cxDrive = 28f + 110f
            val cyDrive = 28f + 110f

            val btnGear = makeGaugeCircleIconButton("⚙") { openMainSettings() }
            val btnMic = makeGaugeCircleIconButton("🎤") { startVoiceCommand() }
            val boxBtns = FrameLayout(ctx).apply { elevation = 40f }

            val r1 = Math.toRadians(-45.0)
            val rMargin1 = (cxDrive - ringR * kotlin.math.cos(r1) - btnSize / 2f).toInt().coerceAtLeast(10)
            val bMargin1 = (cyDrive - ringR * kotlin.math.sin(r1) - btnSize / 2f).toInt().coerceAtLeast(10)
            boxBtns.addView(btnGear, FrameLayout.LayoutParams(btnSize, btnSize, Gravity.BOTTOM or Gravity.END).apply { rightMargin = rMargin1; bottomMargin = bMargin1 })

            val r2 = Math.toRadians(-92.0)
            val rMargin2 = (cxDrive - ringR * kotlin.math.cos(r2) - btnSize / 2f).toInt().coerceAtLeast(10)
            val bMargin2 = (cyDrive - ringR * kotlin.math.sin(r2) - btnSize / 2f).toInt().coerceAtLeast(10)
            boxBtns.addView(btnMic, FrameLayout.LayoutParams(btnSize, btnSize, Gravity.BOTTOM or Gravity.END).apply { rightMargin = rMargin2; bottomMargin = bMargin2 })

            topBtns = boxBtns
            rootLayout.addView(boxBtns, FrameLayout.LayoutParams(-1, -1))

            val callBan = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER; visibility = View.GONE; elevation = 60f; background = makeGaugeStyleDrawable(26f, "#10B981"); setPadding(22, 16, 22, 16) }
            val tvCall = TextView(ctx).apply { text = "📞 POŁĄCZENIE"; setTextColor(Color.WHITE); textSize = 16f; typeface = Typeface.DEFAULT_BOLD; setPadding(0, 0, 18, 0) }
            tvIncomingCaller = tvCall; callBan.addView(tvCall)
            callBan.addView(make3dButton(ctx, "ODBIERZ", "#10B981", "#047857", "#6EE7B7") { answerOrEndCall(ctx, true); callBan.visibility = View.GONE }.apply { layoutParams = LinearLayout.LayoutParams(-2, -2).apply { rightMargin = 10 } })
            callBan.addView(make3dButton(ctx, "ODRZUĆ", "#E21B22", "#991B1B", "#FCA5A5") { answerOrEndCall(ctx, false); callBan.visibility = View.GONE }.apply { layoutParams = LinearLayout.LayoutParams(-2, -2) })
            incomingCallBanner = callBan
            rootLayout.addView(callBan, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = 24 })

            buildPreviewBar()
        }
        gEct.setValue(89f); gEot.setValue(94f); gVolt.setValue(14.2f); gNm.setValue(120f); gKm.setValue(65f)
    }
      private fun makeGaugeCircleIconButton(symbol: String, onClick: () -> Unit): Button {
        return Button(ctx).apply {
            text = symbol; setTextColor(Color.WHITE); textSize = 32f; typeface = Typeface.DEFAULT_BOLD
            setShadowLayer(10f, 0f, 4f, Color.BLACK)
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(Color.parseColor("#24334D"), Color.parseColor("#0B0F19"), Color.parseColor("#04060A"))).apply {
                shape = GradientDrawable.OVAL; setStroke(5, Color.parseColor("#64748B"))
            }
            elevation = 24f; setPadding(0, 0, 0, 0)
            setOnClickListener { notifyUserActivity(); onClick() }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun buildHomePlayerAndDrawer() {
        val pBox = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL }
        val titleTv = TextView(ctx).apply {
            text = musicEngine.currentTitle(); setTextColor(Color.WHITE); textSize = 16f; typeface = Typeface.DEFAULT_BOLD
            isSingleLine = true; ellipsize = TextUtils.TruncateAt.MARQUEE; marqueeRepeatLimit = -1; isSelected = true
            gravity = Gravity.CENTER; setShadowLayer(8f, 0f, 3f, Color.BLACK)
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = 14 }
        }
        tvMarqueeTitle = titleTv; pBox.addView(titleTv)

        val btnRow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        val bPrev = Round3dMediaButton(ctx, 0, holdSymbolType = 4, onHoldStep = { musicEngine.seekBy(-5000) }) { musicEngine.prev() }
        val bPlay = Round3dMediaButton(ctx, 1) { musicEngine.togglePlay() }
        val bNext = Round3dMediaButton(ctx, 3, holdSymbolType = 5, onHoldStep = { musicEngine.seekBy(5000) }) { musicEngine.next() }
        btnPrevMedia = bPrev; btnPlayMedia = bPlay; btnNextMedia = bNext
        btnRow.addView(bPrev, LinearLayout.LayoutParams(0, 96, 1f))
        btnRow.addView(bPlay, LinearLayout.LayoutParams(0, 96, 1f))
        btnRow.addView(bNext, LinearLayout.LayoutParams(0, 96, 1f))
        pBox.addView(btnRow, LinearLayout.LayoutParams(-1, -2))
        homePlayerBox = pBox
        rootLayout.addView(pBox, FrameLayout.LayoutParams(340, 180, Gravity.BOTTOM or Gravity.START))

        val drawer = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL; visibility = View.GONE; elevation = 45f; isClickable = true
            setPadding(18, 18, 18, 18)
        }
        playlistDrawer = drawer
        applyPlaylistTransparency()

        val leftCol = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; layoutParams = LinearLayout.LayoutParams(0, -1, 1f) }
        val sc = ScrollView(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(-1, 0, 1f)
            setOnTouchListener { _, ev -> if (ev.action == MotionEvent.ACTION_MOVE) userScrolledPlaylist = true; false }
        }
        val itemsBox = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        sc.addView(itemsBox); playlistScroll = sc; playlistItemsBox = itemsBox; leftCol.addView(sc)

        val botBar = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER; layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = 10 } }
        botBtnsList.clear()
        val bRadio = make3dButton(ctx, "📻", "#1E293B", "#070A10", "#64748B") {
            drawerModeInDrawer = if (drawerModeInDrawer == 1) 0 else 1; refreshPlayerAndPlaylist()
        }.apply { textSize = 18f; setPadding(8, 10, 8, 10); layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = 6 } }
        val bWeb = make3dButton(ctx, "🌐", "#1E293B", "#070A10", "#64748B") { openWebBrowserIn3dFrame() }.apply { textSize = 18f; setPadding(8, 10, 8, 10); layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = 6 } }
        val bPlCfg = make3dButton(ctx, "⚙", "#1E293B", "#070A10", "#64748B") {
            drawerModeInDrawer = if (drawerModeInDrawer == 2) 0 else 2; refreshPlayerAndPlaylist()
        }.apply { textSize = 18f; setPadding(8, 10, 8, 10); layoutParams = LinearLayout.LayoutParams(0, -2, 1f) }
        botBtnsList.addAll(listOf(bRadio, bWeb, bPlCfg))
        botBar.addView(bRadio); botBar.addView(bWeb); botBar.addView(bPlCfg)
        leftCol.addView(botBar); drawer.addView(leftCol)

        val sideBtns = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; layoutParams = LinearLayout.LayoutParams(104, -1).apply { leftMargin = 12 } }
        sideBtnsList.clear()
        val sbFolder = make3dButton(ctx, "📁", "#1E293B", "#070A10", "#64748B") { openSubfolderPicker() }.apply { textSize = 18f; setPadding(4, 8, 4, 8); layoutParams = LinearLayout.LayoutParams(-1, 0, 1f).apply { bottomMargin = 6 } }
        val sbUsb = make3dButton(ctx, "💾", "#1E293B", "#070A10", "#64748B") { openUsbPicker() }.apply { textSize = 18f; setPadding(4, 8, 4, 8); layoutParams = LinearLayout.LayoutParams(-1, 0, 1f).apply { bottomMargin = 6 } }
        val sbFav = make3dButton(ctx, "★", "#1E293B", "#070A10", "#64748B") {
            showConfirmDialog("Skopiować utwór do Ulubionych?") {
                val ok = musicEngine.copyCurrentToFavorites()
                Toast.makeText(ctx, if (ok) "Skopiowano do Ulubione!" else "Błąd kopiowania", Toast.LENGTH_SHORT).show()
            }
        }.apply { textSize = 18f; setPadding(4, 8, 4, 8); layoutParams = LinearLayout.LayoutParams(-1, 0, 1f).apply { bottomMargin = 6 } }
        val sbDel = make3dButton(ctx, "🗑", "#1E293B", "#070A10", "#64748B") {
            showConfirmDialog("Usunąć plik całkowicie z dysku?") {
                val ok = musicEngine.deleteCurrentFromDisk()
                Toast.makeText(ctx, if (ok) "Usunięto plik z dysku" else "Nie udało się usunąć", Toast.LENGTH_SHORT).show()
            }
        }.apply { textSize = 18f; setPadding(4, 8, 4, 8); layoutParams = LinearLayout.LayoutParams(-1, 0, 1f) }
        sideBtnsList.addAll(listOf(sbFolder, sbUsb, sbFav, sbDel))
        sideBtns.addView(sbFolder); sideBtns.addView(sbUsb); sideBtns.addView(sbFav); sideBtns.addView(sbDel)
        drawer.addView(sideBtns)
        rootLayout.addView(drawer, FrameLayout.LayoutParams(520, -1, Gravity.START).apply { leftMargin = 8; topMargin = 8; bottomMargin = 8 })
        buildPhoneTopDrawer()
    }

     private fun advancePlaylistStage() {
        when (playlistStage) {
            0 -> setPlaylistStage(1)
            1 -> setPlaylistStage(2)
            2 -> setPlaylistStage(3)
            3 -> setPlaylistStage(0)
        }
    }

    private fun setPlaylistStage(newStage: Int) {
        val dr = playlistDrawer ?: return
        val wFull = (rootLayout.width / 2).coerceAtLeast(420)
        val wListOnly = (wFull - 90).coerceAtLeast(310)
        dr.animate().cancel()
        when (newStage) {
            0 -> {
                playlistStage = 0; drawerOpen = false
                topBtns?.visibility = if (!phoneDrawerOpen) View.VISIBLE else View.GONE
                tvMarqueeTitle?.visibility = View.VISIBLE
                sideBtnsList.forEach { it.visibility = View.GONE; it.alpha = 0f }
                botBtnsList.forEach { it.visibility = View.GONE; it.alpha = 0f }
                dr.animate().translationX(-wFull.toFloat()).setDuration(500).withEndAction { dr.visibility = View.GONE }.start()
            }
            1 -> {
                playlistStage = 1; drawerOpen = true; drawerZone = 0; drawerModeInDrawer = 0; userScrolledPlaylist = false
                topBtns?.visibility = View.GONE
                tvMarqueeTitle?.visibility = View.INVISIBLE
                sideBtnsList.forEach { it.visibility = View.GONE; it.alpha = 0f }
                botBtnsList.forEach { it.visibility = View.GONE; it.alpha = 0f }
                dr.layoutParams = (dr.layoutParams as FrameLayout.LayoutParams).apply { width = wListOnly }
                if (dr.visibility != View.VISIBLE) {
                    dr.translationX = -wListOnly.toFloat(); dr.visibility = View.VISIBLE; dr.bringToFront()
                    dr.animate().translationX(0f).setDuration(500).start()
                }
                handler.post { refreshPlayerAndPlaylist(); updateDrawerFocusVisuals() }
            }
            2 -> {
                playlistStage = 2; drawerOpen = true; drawerZone = 0
                topBtns?.visibility = View.GONE
                tvMarqueeTitle?.visibility = View.INVISIBLE
                dr.layoutParams = (dr.layoutParams as FrameLayout.LayoutParams).apply { width = wFull }
                if (dr.visibility != View.VISIBLE) { dr.translationX = 0f; dr.visibility = View.VISIBLE; dr.bringToFront() }
                sideBtnsList.forEach { it.visibility = View.VISIBLE; it.alpha = 0f; it.animate().alpha(1f).setDuration(500).start() }
                botBtnsList.forEach { it.visibility = View.VISIBLE; it.alpha = 0f; it.animate().alpha(1f).setDuration(500).start() }
                handler.post { refreshPlayerAndPlaylist(); updateDrawerFocusVisuals() }
            }
            3 -> {
                playlistStage = 3; drawerOpen = true; drawerZone = 0; drawerModeInDrawer = 0
                sideBtnsList.forEach { b -> b.animate().alpha(0f).setDuration(500).withEndAction { b.visibility = View.GONE; dr.layoutParams = (dr.layoutParams as FrameLayout.LayoutParams).apply { width = wListOnly } }.start() }
                botBtnsList.forEach { b -> b.animate().alpha(0f).setDuration(500).withEndAction { b.visibility = View.GONE }.start() }
                handler.post { refreshPlayerAndPlaylist(); updateDrawerFocusVisuals() }
            }
        }
    }


    private fun togglePlaylistDrawer(open: Boolean) {
        if (open) advancePlaylistStage() else setPlaylistStage(0)
    }


    private fun refreshPlayerAndPlaylist() {
        tvMarqueeTitle?.text = musicEngine.currentTitle(); tvMarqueeTitle?.isSelected = true
        btnPlayMedia?.setIconType(if (musicEngine.isPlaying) 2 else 1)
        val box = playlistItemsBox ?: return; box.removeAllViews(); var targetRow: View? = null

        if (drawerModeInDrawer == 1) {
            val host = FrameLayout(ctx).apply { layoutParams = LinearLayout.LayoutParams(-1, 160).apply { bottomMargin = 8 } }
            embeddedRadioHost = host; box.addView(host)
            val rPkg = prefs.getString("radio_pkg", "") ?: ""
            if (rPkg.isNotEmpty()) {
                box.addView(make3dButton(ctx, "📻 URUCHOM RADIO W OKNIE PLAYLISTY", "#0284C7", "#070A10", "#38BDF8") { launchRadioInsidePlaylist() })
                launchRadioInsidePlaylist()
            }
            val stations = listOf("RMF FM" to "http://interia.pl", "Radio ZET" to "https://redcdn.pl", "Antyradio" to "https://eurozet.pl", "Eska Rock" to "https://smcdn.pl")
            stations.forEach { (name, url) -> box.addView(make3dButton(ctx, "📡  " + name, "#1E293B", "#070A10", "#64748B") { playInternetRadio(name, url) }) }
            box.addView(make3dButton(ctx, "⏹ ZATRZYMAJ RADIO", "#E21B22", "#070A10", "#FCA5A5") { stopRadio() })
            return
        }

        if (drawerModeInDrawer == 2) {
            box.addView(TextView(ctx).apply { text = "USTAWIENIA PLAYLISTY I DŹWIĘKU"; setTextColor(Color.parseColor("#38BDF8")); textSize = 15f; typeface = Typeface.DEFAULT_BOLD; setPadding(4, 4, 4, 8) })
            val btnPickDir = make3dButton(ctx, "📁 WYBIERZ GŁÓWNY FOLDER Z MUZYKĄ", "#1E293B", "#070A10", "#38BDF8") { openMainMusicFolderPicker() }.apply { background = makePlaylistInnerDrawable(22f, "#38BDF8", 4) }
            box.addView(btnPickDir)

            box.addView(TextView(ctx).apply { text = "Przezroczystość wnętrza playlisty (ramka stała):"; setTextColor(Color.WHITE); textSize = 13f; setPadding(4, 8, 4, 2) })
            box.addView(SeekBar(ctx).apply {
                max = 80; progress = (prefs.getInt("pl_alpha", 92) - 20).coerceIn(0, 80)
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(s: SeekBar?, p: Int, f: Boolean) { prefs.edit().putInt("pl_alpha", p + 20).apply(); applyPlaylistTransparency(); btnPickDir.background = makePlaylistInnerDrawable(22f, "#38BDF8", 4) }
                    override fun onStartTrackingTouch(s: SeekBar?) {}; override fun onStopTrackingTouch(s: SeekBar?) {}
                })
            })

            val sortRow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
            sortRow.addView(make3dButton(ctx, "SORTUJ A → Z", "#1E293B", "#070A10", "#64748B") { musicEngine.sortTracks(true); drawerModeInDrawer = 0; refreshPlayerAndPlaylist() }.apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = 6 } })
            sortRow.addView(make3dButton(ctx, "SORTUJ Z → A", "#1E293B", "#070A10", "#64748B") { musicEngine.sortTracks(false); drawerModeInDrawer = 0; refreshPlayerAndPlaylist() }.apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f) })
            box.addView(sortRow)

            box.addView(Switch(ctx).apply { text = "Odtwarzanie losowe (Shuffle)"; setTextColor(Color.WHITE); isChecked = musicEngine.isShuffle(); setOnCheckedChangeListener { _, chk -> prefs.edit().putBoolean("pl_shuffle", chk).apply() } })
            box.addView(Switch(ctx).apply { text = "Odtwarzanie w kółko playlisty"; setTextColor(Color.WHITE); isChecked = musicEngine.isRepeat(); setOnCheckedChangeListener { _, chk -> prefs.edit().putBoolean("pl_repeat", chk).apply() } })
            box.addView(Switch(ctx).apply { text = "Automatycznie kolejny folder"; setTextColor(Color.WHITE); isChecked = musicEngine.isAutoNextFolder(); setOnCheckedChangeListener { _, chk -> prefs.edit().putBoolean("pl_next_folder", chk).apply() } })

            box.addView(TextView(ctx).apply { text = "Korektor — BAS:"; setTextColor(Color.parseColor("#38BDF8")); textSize = 13f; setPadding(4, 8, 4, 2) })
            box.addView(SeekBar(ctx).apply { max = 100; progress = musicEngine.getBassLevel(); setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener { override fun onProgressChanged(s: SeekBar?, p: Int, f: Boolean) { musicEngine.setBassLevel(p) }; override fun onStartTrackingTouch(s: SeekBar?) {}; override fun onStopTrackingTouch(s: SeekBar?) {} }) })
            box.addView(TextView(ctx).apply { text = "Korektor — SOPRAN:"; setTextColor(Color.parseColor("#38BDF8")); textSize = 13f; setPadding(4, 6, 4, 2) })
            box.addView(SeekBar(ctx).apply { max = 100; progress = musicEngine.getTrebleLevel(); setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener { override fun onProgressChanged(s: SeekBar?, p: Int, f: Boolean) { musicEngine.setTrebleLevel(p) }; override fun onStartTrackingTouch(s: SeekBar?) {}; override fun onStopTrackingTouch(s: SeekBar?) {} }) })
            box.addView(make3dButton(ctx, "◀ WRÓĆ DO LISTY UTWORÓW", "#0284C7", "#070A10", "#38BDF8") { drawerModeInDrawer = 0; refreshPlayerAndPlaylist() })
            return
        }

        if (musicEngine.tracks.isEmpty()) {
            box.addView(TextView(ctx).apply { text = "Brak plików audio w folderze.\nWybierz 📁 lub 💾 po prawej."; setTextColor(Color.LTGRAY); setPadding(12, 24, 12, 12) })
        } else {
            musicEngine.tracks.forEachIndexed { idx, tr ->
                val isCur = idx == musicEngine.currentIdx
                val isSel = idx == musicEngine.selectedIdx
                val strokeHex = if (isSel && drawerZone == 0) "#38BDF8" else if (isCur) "#E21B22" else "#334155"
                val row = TextView(ctx).apply {
                    text = (if (isCur) "▶  " else if (isSel) "▸  " else "♪  ") + tr.title
                    setTextColor(if (isCur || isSel) Color.WHITE else Color.parseColor("#CBD5E1"))
                    textSize = if (isCur || isSel) 15f else 13f; typeface = if (isCur || isSel) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                    setPadding(16, 15, 16, 15); background = makePlaylistInnerDrawable(16f, strokeHex, if (isCur || isSel) 5 else 2)
                    layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = 8 }
                    setOnClickListener { userScrolledPlaylist = false; musicEngine.playIndex(idx, true) }
                }
                if (isSel) targetRow = row
                box.addView(row)
            }
        }
        if (!userScrolledPlaylist) {
            targetRow?.let { target ->
                playlistScroll?.post {
                    val twoRowsOffset = (target.height + 8) * 2
                    val y = (target.top - twoRowsOffset).coerceAtLeast(0)
                    playlistScroll?.smoothScrollTo(0, y)
                }
            }
        }
    }

    private fun launchRadioInsidePlaylist() {
        val rPkg = prefs.getString("radio_pkg", "") ?: ""
        if (rPkg.isEmpty()) return
        val launchIntent = ctx.packageManager.getLaunchIntentForPackage(rPkg) ?: return
        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT)
        val host = embeddedRadioHost ?: return
        host.post {
            val loc = IntArray(2); host.getLocationOnScreen(loc)
            val rect = Rect(loc[0], loc[1], loc[0] + host.width.coerceAtLeast(300), loc[1] + host.height.coerceAtLeast(240))
            try {
                if (Build.VERSION.SDK_INT >= 24) ctx.startActivity(launchIntent, ActivityOptions.makeBasic().setLaunchBounds(rect).toBundle())
                else ctx.startActivity(launchIntent)
            } catch (_: Exception) { try { ctx.startActivity(launchIntent) } catch (_: Exception) {} }
        }
    }

    private fun playInternetRadio(name: String, url: String) {
        try {
            if (musicEngine.isPlaying) musicEngine.togglePlay()
            stopRadio(); tvMarqueeTitle?.text = "📻 " + name
            radioPlayer = MediaPlayer().apply { setDataSource(url); prepareAsync(); setOnPreparedListener { start() } }
            Toast.makeText(ctx, "Łączenie: " + name, Toast.LENGTH_SHORT).show()
        } catch (_: Exception) { Toast.makeText(ctx, "Błąd strumienia radia", Toast.LENGTH_SHORT).show() }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun openWebBrowserIn3dFrame() {
        closeAllWindows {
            val bPkg = prefs.getString("browser_pkg", "") ?: ""
            if (bPkg.isNotEmpty()) { ctx.packageManager.getLaunchIntentForPackage(bPkg)?.apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }?.let { ctx.startActivity(it); return@closeAllWindows } }
            val frame = FrameLayout(ctx).apply { background = makeGaugeStyleDrawable(28f, "#64748B", 8); setPadding(12, 12, 12, 12); elevation = 70f; isClickable = true }
            val box = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
            val bar = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            val wv = WebView(ctx).apply { settings.javaScriptEnabled = true; settings.domStorageEnabled = true; webViewClient = WebViewClient(); webChromeClient = WebChromeClient(); loadUrl("https://google.pl") }
            webViewRef = wv
            val etUrl = EditText(ctx).apply { setText("https://google.pl"); setTextColor(Color.WHITE); textSize = 13f; isSingleLine = true; layoutParams = LinearLayout.LayoutParams(0, -2, 1f) }
            bar.addView(make3dButton(ctx, "◀", "#1E293B", "#070A10", "#64748B") { if (wv.canGoBack()) wv.goBack() }.apply { layoutParams = LinearLayout.LayoutParams(-2, -2).apply { rightMargin = 6 } })
            bar.addView(etUrl)
            bar.addView(make3dButton(ctx, "IDŹ", "#0284C7", "#070A10", "#38BDF8") { var u = etUrl.text.toString().trim(); if (!u.startsWith("http")) u = "https://" + u; wv.loadUrl(u) }.apply { layoutParams = LinearLayout.LayoutParams(-2, -2).apply { leftMargin = 6; rightMargin = 6 } })
            bar.addView(make3dButton(ctx, "✕", "#E21B22", "#070A10", "#FCA5A5") { closeAllWindows() }.apply { layoutParams = LinearLayout.LayoutParams(-2, -2) })
            box.addView(bar); box.addView(wv, LinearLayout.LayoutParams(-1, 0, 1f)); frame.addView(box, FrameLayout.LayoutParams(-1, -1))
            browserFrame = frame; rootLayout.addView(frame, FrameLayout.LayoutParams(-1, -1).apply { leftMargin = 8; topMargin = 8; rightMargin = 8; bottomMargin = 8 })
        }
    }

    private fun openSubfolderPicker() {
        closeAllWindows {
            val base = musicEngine.getRootMusicDir(); val folders = musicEngine.listSubfolders(base)
            if (folders.size <= 1) { musicEngine.loadFolder(base, false); drawerModeInDrawer = 0; togglePlaylistDrawer(true); return@closeAllWindows }
            val bg = FrameLayout(ctx).apply { setBackgroundColor(Color.parseColor("#F5060911")); isClickable = true }
            val sc = ScrollView(ctx); val box = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; setPadding(44, 32, 44, 44) }
            val top = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            top.addView(TextView(ctx).apply { text = "WYBIERZ PLAYLISTĘ (FOLDER)"; setTextColor(Color.WHITE); textSize = 18f; typeface = Typeface.DEFAULT_BOLD; layoutParams = LinearLayout.LayoutParams(0, -2, 1f) })
            top.addView(make3dButton(ctx, "✕ ZAMKNIJ", "#475569", "#1E293B", "#94A3B8") { closeAllWindows() }.apply { layoutParams = LinearLayout.LayoutParams(-2, -2) })
            box.addView(top)
            folders.forEach { dir -> box.addView(make3dButton(ctx, "📁  " + dir.name, "#1E293B", "#0F172A", "#64748B") { musicEngine.loadFolder(dir, false); drawerModeInDrawer = 0; closeAllWindows { togglePlaylistDrawer(true) } }) }
            sc.addView(box); bg.addView(sc, FrameLayout.LayoutParams(-1, -1)); activeOverlay = bg; rootLayout.addView(bg, FrameLayout.LayoutParams(-1, -1))
        }
    }

    private fun openUsbPicker() { closeAllWindows { onPickFile?.invoke(30) } }

    private fun openMainMusicFolderPicker() {
        closeAllWindows {
            var ov: View? = null
            ov = buildFolderChooserOverlay(ctx, "WYBIERZ GŁÓWNY FOLDER Z MUZYKĄ", musicEngine.getRootMusicDir(), { dir ->
                prefs.edit().putString("music_root_dir", dir.absolutePath).apply(); musicEngine.loadFolder(dir, false); Toast.makeText(ctx, "Folder muzyki: " + dir.name, Toast.LENGTH_SHORT).show()
            }) { closeAllWindows() }
            activeOverlay = ov; rootLayout.addView(ov, FrameLayout.LayoutParams(-1, -1))
        }
    }

    private fun openAppSlotPicker(prefKey: String, title: String) {
        closeAllWindows {
            val bg = FrameLayout(ctx).apply { setBackgroundColor(Color.parseColor("#F5060911")); isClickable = true }
            val sc = ScrollView(ctx); val box = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; setPadding(44, 32, 44, 44) }
            val top = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            top.addView(TextView(ctx).apply { text = title; setTextColor(Color.WHITE); textSize = 17f; typeface = Typeface.DEFAULT_BOLD; layoutParams = LinearLayout.LayoutParams(0, -2, 1f) })
            top.addView(make3dButton(ctx, "✕ ZAMKNIJ", "#475569", "#1E293B", "#94A3B8") { closeAllWindows() }.apply { layoutParams = LinearLayout.LayoutParams(-2, -2) })
            box.addView(top)
            box.addView(make3dButton(ctx, "WBUDOWANY (W RAMCE 3D E60)", "#10B981", "#070A10", "#6EE7B7") { prefs.edit().putString(prefKey, "").apply(); closeAllWindows() })
            val pm = ctx.packageManager
            pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) }, 0).sortedBy { it.loadLabel(pm).toString() }.forEach { info ->
                val pkg = info.activityInfo.packageName
                if (pkg != ctx.packageName) box.addView(make3dButton(ctx, info.loadLabel(pm).toString(), "#1E293B", "#070A10", "#64748B") { prefs.edit().putString(prefKey, pkg).apply(); closeAllWindows() })
            }
            sc.addView(box); bg.addView(sc, FrameLayout.LayoutParams(-1, -1)); activeOverlay = bg; rootLayout.addView(bg, FrameLayout.LayoutParams(-1, -1))
        }
    }

    private fun openNaviPicker() { closeAllWindows { var ov: View? = null; ov = buildNaviPickerOverlay(ctx, prefs) { closeAllWindows() }; activeOverlay = ov; rootLayout.addView(ov, FrameLayout.LayoutParams(-1, -1)) } }
    private fun openMainSettings() {
        closeAllWindows {
            var ov: View? = null
            ov = buildMainSettingsOverlay(ctx, prefs, onPickFile, { k, t -> openAppSlotPicker(k, t) }, { openCanSettings() }, { openSaverSettings() }, { triggerBootSplash() }, { manualLightTest = true; lightState = it; updateBackgroundPhoto() }, { closeAllWindows() })
            activeOverlay = ov; rootLayout.addView(ov, FrameLayout.LayoutParams(-1, -1))
        }
    }

    private fun openCanSettings() {
        closeAllWindows {
            var ov: View? = null
            ov = buildCanSettingsOverlay(ctx, prefs, lastKnobKeyInfo, canLightInfo, { tv ->
                pendingBindKey = ""; learningStep = 0; tvLearnPrompt = tv; tv.text = "1/7: Obróć pokrętłem iDrive w LEWO"
            }, { key, tv ->
                learningStep = -1; pendingBindKey = key; tvLearnPrompt = tv; tv.text = "Wciśnij teraz przycisk na kierownicy / radiu..."
            }) { learningStep = -1; pendingBindKey = ""; closeAllWindows() }
            activeOverlay = ov; rootLayout.addView(ov, FrameLayout.LayoutParams(-1, -1))
        }
    }

    private fun openSaverSettings() { closeAllWindows { var ov: View? = null; ov = buildSaverSettingsOverlay(ctx, prefs, demoMode, { demoMode = it; if (demoMode) handler.post(demoRunnable) }, { onPickFile?.invoke(10) }, { previewMode = true; applySettings() }, { applySettings() }, { closeAllWindows() }); activeOverlay = ov; rootLayout.addView(ov, FrameLayout.LayoutParams(-1, -1)) } }

    private fun buildPreviewBar() {
        val bar = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER; background = makeGaugeStyleDrawable(22f, "#64748B"); setPadding(16, 12, 16, 12); elevation = 50f }
        val items = listOf("Nm", "KM", "Zegar M", "Cyfrowy", "Lewy")
        val btnTarget = Button(ctx).apply { text = "Edytujesz: Nm"; textSize = 11f; setTextColor(Color.WHITE); setBackgroundColor(Color.parseColor("#1E50A2")); setOnClickListener { selectedItem = (selectedItem + 1) % 5; text = "Edytujesz: " + items[selectedItem] } }
        val btnMinus = Button(ctx).apply { text = " - "; textSize = 14f; setTextColor(Color.WHITE); setOnClickListener { adjustSelectedSize(-20) } }
        val btnPlus = Button(ctx).apply { text = " + "; textSize = 14f; setTextColor(Color.WHITE); setOnClickListener { adjustSelectedSize(20) } }
        val btnColor = Button(ctx).apply { text = "KOLOR"; textSize = 11f; setTextColor(Color.WHITE); setOnClickListener { cycleSelectedColor() } }
        val btnExit = Button(ctx).apply { text = "ZAKOŃCZ PODGLĄD"; textSize = 11f; setTextColor(Color.WHITE); setBackgroundColor(Color.parseColor("#E21B22")); setOnClickListener { previewMode = false; applySettings() } }
        bar.addView(btnTarget); bar.addView(btnMinus); bar.addView(btnPlus); bar.addView(btnColor); bar.addView(btnExit)
        rootLayout.addView(bar, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = 16 }); previewBar = bar
    }

    private fun adjustSelectedSize(delta: Int) { val keys = listOf("nm_size", "km_size", "aclk_size", "dclk_size", "left_w"); val k = keys[selectedItem]; val def = if (selectedItem == 3) 110 else 230; prefs.edit().putInt(k, (prefs.getInt(k, def) + delta).coerceIn(80, 480)).apply(); applySettings() }
    private fun cycleSelectedColor() { val keys = listOf("nm_col", "km_col", "aclk_col", "dclk_col", "ect_col"); val k = keys[selectedItem]; prefs.edit().putInt(k, (prefs.getInt(k, 0) + 1) % colorPalette.size).apply(); applySettings() }

    @SuppressLint("ClickableViewAccessibility")
    private fun setupDragAndSelect(v: View, keyX: String, keyY: String, itemIdx: Int) {
        var dX = 0f; var dY = 0f
        v.setOnTouchListener { view, ev ->
            if (!previewMode) return@setOnTouchListener false
            when (ev.action) {
                MotionEvent.ACTION_DOWN -> { selectedItem = itemIdx; dX = view.x - ev.rawX; dY = view.y - ev.rawY }
                MotionEvent.ACTION_MOVE -> { view.x = (ev.rawX + dX).coerceIn(0f, (rootLayout.width - view.width).toFloat().coerceAtLeast(0f)); view.y = (ev.rawY + dY).coerceIn(0f, (rootLayout.height - view.height).toFloat().coerceAtLeast(0f)) }
                MotionEvent.ACTION_UP -> prefs.edit().putFloat(keyX, view.x).putFloat(keyY, view.y).apply()
            }; true
        }
    }

    fun applySettings() {
        val showSaver = isScreensaver || previewMode
        saverLayer.visibility = if (showSaver) View.VISIBLE else View.GONE
        iDriveView?.visibility = if (!showSaver && !isScreensaver) View.VISIBLE else View.GONE
        homePlayerBox?.visibility = if (!showSaver && !isScreensaver) View.VISIBLE else View.GONE
        if (showSaver) { drawerOpen = false; playlistDrawer?.visibility = View.GONE; phoneDrawerOpen = false; phoneDrawer?.visibility = View.GONE }
        previewBar?.visibility = if (previewMode && !isScreensaver) View.VISIBLE else View.GONE
        updateBackgroundPhoto()
        val isCleanHome = !showSaver && !isScreensaver && activeOverlay == null && browserFrame == null && confirmOverlay == null && playlistStage == 0 && !phoneDrawerOpen
        topBtns?.visibility = if (isCleanHome) View.VISIBLE else View.GONE
        if (isCleanHome) topBtns?.bringToFront()

        rootLayout.post {
            val w = rootLayout.width; val h = rootLayout.height
            if (w > 0 && h > 0) {
                val thirdW = w / 3
                val idriveSize = (thirdW * 0.80f).toInt().coerceAtMost((h * 0.62f).toInt())
            val rMarginDrive = (w * 0.03f).toInt()
            val bMarginDrive = (h * 0.04f).toInt()
            iDriveView?.layoutParams = FrameLayout.LayoutParams(idriveSize, idriveSize, Gravity.BOTTOM or Gravity.END).apply { rightMargin = rMarginDrive; bottomMargin = bMarginDrive }

            val isCleanHome = !showSaver && !isScreensaver && activeOverlay == null && browserFrame == null && confirmOverlay == null && playlistStage == 0 && !phoneDrawerOpen
            topBtns?.visibility = if (isCleanHome) View.VISIBLE else View.GONE
            if (isCleanHome) topBtns?.bringToFront()

            val btnSize = 114
            val ringR = (idriveSize / 2f) + 18f + (btnSize / 2f)
            val cxFromRight = rMarginDrive + (idriveSize / 2f)
            val cyFromBottom = bMarginDrive + (idriveSize / 2f)
            (topBtns as? ViewGroup)?.let { vg ->
                if (vg.childCount >= 2) {
                    val a1 = Math.toRadians(60.0)
                    val rm1 = (cxFromRight - ringR * kotlin.math.cos(a1) - btnSize / 2f).toInt().coerceAtLeast(12)
                    val bm1 = (cyFromBottom + ringR * kotlin.math.sin(a1) - btnSize / 2f).toInt().coerceAtLeast(12)
                    vg.getChildAt(0).layoutParams = FrameLayout.LayoutParams(btnSize, btnSize, Gravity.BOTTOM or Gravity.END).apply { rightMargin = rm1; bottomMargin = bm1 }

                    val a2 = Math.toRadians(108.0)
                    val rm2 = (cxFromRight - ringR * kotlin.math.cos(a2) - btnSize / 2f).toInt().coerceAtLeast(12)
                    val bm2 = (cyFromBottom + ringR * kotlin.math.sin(a2) - btnSize / 2f).toInt().coerceAtLeast(12)
                    vg.getChildAt(1).layoutParams = FrameLayout.LayoutParams(btnSize, btnSize, Gravity.BOTTOM or Gravity.END).apply { rightMargin = rm2; bottomMargin = bm2 }
                }
            }

            val thirdW = w / 3; val mX = (w * 0.20f).toInt(); val mBot = (h * 0.08f).toInt()
            homePlayerBox?.layoutParams = FrameLayout.LayoutParams(thirdW, 180, Gravity.BOTTOM or Gravity.START).apply { leftMargin = mX; bottomMargin = mBot }
                playlistDrawer?.layoutParams = FrameLayout.LayoutParams(w / 2, h - 16, Gravity.START).apply { leftMargin = 8; topMargin = 8; bottomMargin = 8 }
                phoneDrawer?.layoutParams = FrameLayout.LayoutParams(thirdW, (h * 0.86f).toInt(), Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = 8 }
            }
        }
        if (!showSaver) return

        val bright = prefs.getInt("saver_bright", 100).coerceIn(10, 100); dimOverlay.alpha = (100 - bright) / 100f
        gNm.setMaxValue(prefs.getInt("max_nm", 400).toFloat()); gKm.setMaxValue(prefs.getInt("max_km", 200).toFloat())
        gNm.setAccentHex(colorPalette[prefs.getInt("nm_col", 0) % colorPalette.size]); gKm.setAccentHex(colorPalette[prefs.getInt("km_col", 1) % colorPalette.size]); gEct.setAccentHex(colorPalette[prefs.getInt("ect_col", 1) % colorPalette.size])
        analogClock.accentColor = Color.parseColor(colorPalette[prefs.getInt("aclk_col", 0) % colorPalette.size]); digitalClock.textColor = Color.parseColor(colorPalette[prefs.getInt("dclk_col", 2) % colorPalette.size])

        val leftW = prefs.getInt("left_w", 240); leftPanel.layoutParams = (leftPanel.layoutParams as FrameLayout.LayoutParams).apply { width = leftW }; leftPanel.background = buildFrameDrawable(prefs.getInt("left_style", 1))
        val lSize = (leftW - 32).coerceIn(90, 230); logoView.visibility = if (prefs.getBoolean("show_logo", true)) View.VISIBLE else View.GONE
        logoView.layoutParams = LinearLayout.LayoutParams((lSize * 0.72f).toInt(), (lSize * 0.72f).toInt()).apply { bottomMargin = 10 }
        listOf(gEct to "show_ect", gEot to "show_eot", gVolt to "show_volt").forEach { (g, k) -> g.visibility = if (prefs.getBoolean(k, true)) View.VISIBLE else View.GONE; g.layoutParams = LinearLayout.LayoutParams(lSize, lSize).apply { topMargin = 6; bottomMargin = 6 } }

        val rightFrameMode = prefs.getBoolean("right_frame_mode", false); val rightW = prefs.getInt("right_w", 260)
        listOf(gNm, gKm, analogClock, digitalClock).forEach { (it.parent as? ViewGroup)?.removeView(it) }
        gNm.visibility = if (prefs.getBoolean("show_nm", true)) View.VISIBLE else View.GONE; gKm.visibility = if (prefs.getBoolean("show_km", true)) View.VISIBLE else View.GONE
        analogClock.visibility = if (prefs.getBoolean("show_analog_clk", true)) View.VISIBLE else View.GONE; digitalClock.visibility = if (prefs.getBoolean("show_digital_clk", false)) View.VISIBLE else View.GONE

        val aSize = prefs.getInt("aclk_size", 240); val dSize = prefs.getInt("dclk_size", 110)
        freeLayer.addView(analogClock, FrameLayout.LayoutParams(aSize, aSize)); freeLayer.addView(digitalClock, FrameLayout.LayoutParams((dSize * 2.5f).toInt(), dSize))

        if (rightFrameMode) {
            rightPanel.visibility = View.VISIBLE; rightPanel.layoutParams = (rightPanel.layoutParams as FrameLayout.LayoutParams).apply { width = rightW }; rightPanel.background = buildFrameDrawable(prefs.getInt("right_style", 1))
            val rSize = (rightW - 32).coerceIn(100, 300); gNm.layoutParams = LinearLayout.LayoutParams(rSize, rSize).apply { bottomMargin = 14 }; gKm.layoutParams = LinearLayout.LayoutParams(rSize, rSize).apply { topMargin = 14 }
            rightPanel.addView(gNm); rightPanel.addView(gKm)
        } else {
            rightPanel.visibility = View.GONE
            val nmS = prefs.getInt("nm_size", 230); val kmS = prefs.getInt("km_size", 230)
            freeLayer.addView(gNm, FrameLayout.LayoutParams(nmS, nmS)); freeLayer.addView(gKm, FrameLayout.LayoutParams(kmS, kmS))
            rootLayout.post {
                val maxW = (rootLayout.width - nmS - 20).toFloat().coerceAtLeast((leftW + 12).toFloat()); val maxH = (rootLayout.height - nmS - 10).toFloat().coerceAtLeast(10f)
                gNm.x = prefs.getFloat("nm_x", maxW).coerceIn(0f, maxW); gNm.y = prefs.getFloat("nm_y", 95f).coerceIn(0f, maxH)
                gKm.x = prefs.getFloat("km_x", maxW).coerceIn(0f, maxW); gKm.y = prefs.getFloat("km_y", (nmS + 115).toFloat()).coerceIn(0f, maxH)
            }
        }
        rootLayout.post {
            val cx = ((rootLayout.width - aSize) / 2f).coerceAtLeast(10f); val cy = ((rootLayout.height - aSize) / 2f).coerceAtLeast(10f)
            analogClock.x = prefs.getFloat("aclk_x", cx).coerceIn(0f, (rootLayout.width - aSize).toFloat().coerceAtLeast(0f))
            analogClock.y = prefs.getFloat("aclk_y", cy).coerceIn(0f, (rootLayout.height - aSize).toFloat().coerceAtLeast(0f))
            digitalClock.x = prefs.getFloat("dclk_x", cx).coerceIn(0f, (rootLayout.width - dSize * 2).toFloat().coerceAtLeast(0f))
            digitalClock.y = prefs.getFloat("dclk_y", 30f).coerceIn(0f, (rootLayout.height - dSize).toFloat().coerceAtLeast(0f))
        }
    }

    private fun buildFrameDrawable(style: Int): GradientDrawable? = when (style) {
        1 -> makeGaugeStyleDrawable(24f, "#64748B")
        2 -> GradientDrawable().apply { setColor(Color.parseColor("#B30B0F19")); setStroke(2, Color.parseColor("#475569")); cornerRadius = 16f }
        else -> null
    }
}
