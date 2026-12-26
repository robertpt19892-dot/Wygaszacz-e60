package com.example.bmwe60cockpit

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Color
import android.graphics.Typeface
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.ContactsContract
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.telecom.TelecomManager
import android.telephony.SmsManager
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.widget.*
import java.util.Locale

object E60SpeechBridge {
    var tts: TextToSpeech? = null
    var readNotificationsEnabled = true
    fun initTts(ctx: Context) {
        if (tts != null) return
        tts = TextToSpeech(ctx.applicationContext) { st -> if (st == TextToSpeech.SUCCESS) tts?.language = Locale("pl", "PL") }
    }
    fun speak(text: String) { try { tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "e60_tts") } catch (_: Exception) {} }
}

class E60NotificationReader : NotificationListenerService() {
    override fun onCreate() { super.onCreate(); E60SpeechBridge.initTts(this) }
    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (!E60SpeechBridge.readNotificationsEnabled || sbn == null) return
        val pkg = sbn.packageName ?: return
        if (!(pkg.contains("mms") || pkg.contains("sms") || pkg.contains("whatsapp") || pkg.contains("messenger") || pkg.contains("orca") || pkg.contains("telegram"))) return
        val extras = sbn.notification?.extras ?: return
        val title = extras.getCharSequence("android.title")?.toString() ?: return
        val body = extras.getCharSequence("android.text")?.toString() ?: return
        if (body.isNotBlank()) E60SpeechBridge.speak("Wiadomość od " + title + ": " + body)
    }
}

data class ContactItem(val name: String, val phone: String)

@SuppressLint("MissingPermission")
fun getBtConnectionSummary(ctx: Context): Pair<Boolean, String> {
    return try {
        val bm = ctx.getSystemService(Context.BLUETOOTH_SERVICE) as? android.bluetooth.BluetoothManager
        val ad = bm?.adapter ?: android.bluetooth.BluetoothAdapter.getDefaultAdapter()
        if (ad == null || !ad.isEnabled) return false to "Bluetooth WYŁĄCZONY"
        val bonded = ad.bondedDevices ?: emptySet()
        val connectedDev = bonded.firstOrNull { dev ->
            try { (dev.javaClass.getMethod("isConnected").invoke(dev) as? Boolean) == true } catch (_: Throwable) { false }
        }
        if (connectedDev != null) true to "Połączono: ${connectedDev.name ?: connectedDev.address}"
        else if (bonded.isNotEmpty()) false to "Gotowy (Sparowane: ${bonded.size})"
        else false to "Bluetooth WŁ — brak urządzeń"
    } catch (_: Throwable) { false to "Moduł BT radia" }
}

@SuppressLint("MissingPermission")
fun getPairedBtDevices(ctx: Context): List<android.bluetooth.BluetoothDevice> {
    return try {
        val bm = ctx.getSystemService(Context.BLUETOOTH_SERVICE) as? android.bluetooth.BluetoothManager
        val ad = bm?.adapter ?: android.bluetooth.BluetoothAdapter.getDefaultAdapter()
        ad?.bondedDevices?.toList() ?: emptyList()
    } catch (_: Throwable) { emptyList() }
}

@SuppressLint("MissingPermission")
fun connectOrOpenBtDevice(ctx: Context, dev: android.bluetooth.BluetoothDevice) {
    try {
        dev.javaClass.getMethod("connect").invoke(dev)
        ctx.sendBroadcast(Intent("com.zq.bluetooth.action.CONNECT").putExtra("address", dev.address))
        ctx.sendBroadcast(Intent("com.dofun.bluetooth.CONNECT").putExtra("address", dev.address))
        Toast.makeText(ctx, "Łączenie BT z: ${dev.name ?: dev.address}", Toast.LENGTH_SHORT).show()
    } catch (_: Throwable) {
        try { ctx.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) {}
    }
}

fun setBtAudioMode(ctx: Context, enable: Boolean) {
    try {
        val am = ctx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        if (enable) {
            am?.mode = AudioManager.MODE_NORMAL
            ctx.sendBroadcast(Intent("com.zq.bluetooth.action.A2DP_OPEN"))
            ctx.sendBroadcast(Intent("com.zq.canbus.action.SOURCE").putExtra("source", "BTMUSIC"))
            ctx.sendBroadcast(Intent("com.dofun.bluetooth.A2DP_PLAY"))
            triggerBtAudioCommand(ctx, KeyEvent.KEYCODE_MEDIA_PLAY)
        } else {
            triggerBtAudioCommand(ctx, KeyEvent.KEYCODE_MEDIA_PAUSE)
            ctx.sendBroadcast(Intent("com.zq.bluetooth.action.A2DP_CLOSE"))
            ctx.sendBroadcast(Intent("com.dofun.bluetooth.A2DP_PAUSE"))
        }
    } catch (_: Throwable) {}
}

fun triggerBtAudioCommand(ctx: Context, keyCode: Int) {
    try {
        val am = ctx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        am?.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
        am?.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
    } catch (_: Throwable) {}
    val zqCmd = when (keyCode) {
        KeyEvent.KEYCODE_MEDIA_PLAY -> "PLAY"
        KeyEvent.KEYCODE_MEDIA_PAUSE -> "PAUSE"
        KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> "PP"
        KeyEvent.KEYCODE_MEDIA_NEXT -> "NEXT"
        KeyEvent.KEYCODE_MEDIA_PREVIOUS -> "PREV"
        else -> ""
    }
    try {
        ctx.sendBroadcast(Intent("com.zq.bluetooth.action.AVRCP_CMD").putExtra("cmd", keyCode).putExtra("action", zqCmd))
        ctx.sendBroadcast(Intent("com.dofun.bluetooth.AVRCP").putExtra("key", keyCode).putExtra("cmd", zqCmd))
        ctx.sendBroadcast(Intent("com.goodocom.gocsdk.action.AVRCP").putExtra("cmd", zqCmd))
        ctx.sendBroadcast(Intent("com.syu.bt.AVRCP").putExtra("key", keyCode))
    } catch (_: Throwable) {}
}

fun loadPhoneContacts(ctx: Context): List<ContactItem> {
    val list = mutableListOf<ContactItem>(); val seen = mutableSetOf<String>()
    try {
        ctx.contentResolver.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER),
            null, null, ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " ASC"
        )?.use { c ->
            val nCol = c.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
            val pCol = c.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
            while (c.moveToNext()) {
                val name = c.getString(nCol) ?: continue
                val num = (c.getString(pCol) ?: continue).replace(" ", "")
                if (seen.add(name + "_" + num)) list.add(ContactItem(name, num))
            }
        }
    } catch (_: Exception) {}
    return list
}

@SuppressLint("MissingPermission")
fun placeCallToNumber(ctx: Context, rawNum: String) {
    val clean = rawNum.replace(Regex("[^0-9+*#]"), "")
    if (clean.isEmpty()) return
    try {
        val am = ctx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        am?.mode = AudioManager.MODE_IN_COMMUNICATION
        @Suppress("DEPRECATION")
        am?.isBluetoothScoOn = true
        am?.startBluetoothSco()
    } catch (_: Throwable) {}

    try {
        ctx.sendBroadcast(Intent("com.zq.bluetooth.action.DIAL").putExtra("number", clean).putExtra("num", clean))
        ctx.sendBroadcast(Intent("com.dofun.bluetooth.CALL").putExtra("number", clean))
        ctx.sendBroadcast(Intent("com.goodocom.gocsdk.action.DIAL").putExtra("number", clean))
        ctx.sendBroadcast(Intent("com.syu.bt.DIAL").putExtra("number", clean))
    } catch (_: Throwable) {}

    if (Build.VERSION.SDK_INT >= 23) {
        try {
            val tm = ctx.getSystemService(Context.TELECOM_SERVICE) as? TelecomManager
            val uri = Uri.fromParts("tel", clean, null)
            tm?.placeCall(uri, Bundle())
            Toast.makeText(ctx, "📞 Wybieranie BT: $clean", Toast.LENGTH_SHORT).show()
            return
        } catch (_: Throwable) {}
    }
    try {
        ctx.startActivity(Intent(Intent.ACTION_CALL, Uri.parse("tel:" + Uri.encode(clean))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: Throwable) {
        Toast.makeText(ctx, "📞 Wysłano numer do modułu BT: $clean", Toast.LENGTH_SHORT).show()
    }
}

@SuppressLint("MissingPermission")
fun answerOrEndCall(ctx: Context, answer: Boolean) {
    try {
        val am = ctx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        if (answer) {
            am?.mode = AudioManager.MODE_IN_COMMUNICATION
            @Suppress("DEPRECATION")
            am?.isBluetoothScoOn = true
            am?.startBluetoothSco()
        } else {
            @Suppress("DEPRECATION")
            am?.isBluetoothScoOn = false
            am?.stopBluetoothSco()
            am?.mode = AudioManager.MODE_NORMAL
        }
    } catch (_: Throwable) {}

    try {
        ctx.sendBroadcast(Intent(if (answer) "com.zq.bluetooth.action.ANSWER" else "com.zq.bluetooth.action.HANGUP"))
        ctx.sendBroadcast(Intent(if (answer) "com.dofun.bluetooth.ANSWER" else "com.dofun.bluetooth.HANGUP"))
        ctx.sendBroadcast(Intent(if (answer) "com.goodocom.gocsdk.action.ANSWER" else "com.goodocom.gocsdk.action.HANGUP"))
        ctx.sendBroadcast(Intent(if (answer) "com.syu.bt.ANSWER" else "com.syu.bt.HANGUP"))
    } catch (_: Throwable) {}

    if (Build.VERSION.SDK_INT >= 26) {
        val tm = ctx.getSystemService(Context.TELECOM_SERVICE) as? TelecomManager
        try {
            if (answer) @Suppress("DEPRECATION") tm?.acceptRingingCall()
            else if (Build.VERSION.SDK_INT >= 28) tm?.endCall()
        } catch (_: Exception) {}
    }
}

fun buildE60DialpadOverlay(ctx: Context, onClose: () -> Unit): View {
    val bg = FrameLayout(ctx).apply {
        setBackgroundColor(Color.parseColor("#E6060911"))
        isClickable = true
        elevation = 85f
    }
    val card = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        setPadding(28, 22, 28, 22)
        background = makeGaugeStyleDrawable(28f, "#38BDF8", 6)
    }

    val topRow = LinearLayout(ctx).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = 10 }
    }
    topRow.addView(TextView(ctx).apply {
        text = "📞 KLAWIATURA TELEFONU BT E60"
        setTextColor(Color.parseColor("#38BDF8"))
        textSize = 16f
        typeface = Typeface.DEFAULT_BOLD
        layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
    })
    topRow.addView(make3dButton(ctx, "✕", "#475569", "#1E293B", "#94A3B8") { onClose() }.apply {
        textSize = 16f
        setPadding(18, 8, 18, 8)
        layoutParams = LinearLayout.LayoutParams(-2, -2)
    })
    card.addView(topRow)

    var dialed = ""
    val tvNumber = TextView(ctx).apply {
        text = "Wpisz numer..."
        setTextColor(Color.LTGRAY)
        textSize = 24f
        typeface = Typeface.DEFAULT_BOLD
        gravity = Gravity.CENTER
        setPadding(16, 14, 16, 14)
        background = makeGaugeStyleDrawable(18f, "#64748B", 3)
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = 12 }
    }
    card.addView(tvNumber)

    fun updateDisplay() {
        if (dialed.isEmpty()) {
            tvNumber.text = "Wpisz numer..."
            tvNumber.setTextColor(Color.LTGRAY)
        } else {
            tvNumber.text = dialed
            tvNumber.setTextColor(Color.WHITE)
        }
    }

    val rows = listOf(
        listOf("1", "2", "3"),
        listOf("4", "5", "6"),
        listOf("7", "8", "9"),
        listOf("*", "0", "#")
    )
    rows.forEach { keys ->
        val r = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        keys.forEachIndexed { idx, digit ->
            val btn = make3dButton(ctx, digit, "#1E293B", "#070A10", "#64748B") {
                if (dialed.length < 20) {
                    dialed += digit
                    updateDisplay()
                }
            }.apply {
                textSize = 20f
                setPadding(8, 12, 8, 12)
                layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply {
                    rightMargin = if (idx < 2) 8 else 0
                    topMargin = 4
                    bottomMargin = 4
                }
            }
            if (digit == "0") {
                btn.setOnLongClickListener {
                    if (dialed.length < 20) {
                        dialed += "+"
                        updateDisplay()
                    }
                    true
                }
            }
            r.addView(btn)
        }
        card.addView(r)
    }

    val actRow = LinearLayout(ctx).apply {
        orientation = LinearLayout.HORIZONTAL
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = 10 }
    }
    actRow.addView(make3dButton(ctx, "⌫ USUŃ", "#334155", "#0F172A", "#94A3B8") {
        if (dialed.isNotEmpty()) {
            dialed = dialed.dropLast(1)
            updateDisplay()
        }
    }.apply {
        textSize = 15f
        layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = 8 }
    })
    actRow.addView(make3dButton(ctx, "📞 ZADZWOŃ", "#10B981", "#047857", "#6EE7B7") {
        if (dialed.isNotEmpty()) {
            E60SpeechBridge.speak("Wybieram numer")
            placeCallToNumber(ctx, dialed)
            onClose()
        }
    }.apply {
        textSize = 15f
        layoutParams = LinearLayout.LayoutParams(0, -2, 1.3f).apply { rightMargin = 8 }
    })
    actRow.addView(make3dButton(ctx, "📵 ROZŁĄCZ", "#E21B22", "#7F1D1D", "#FCA5A5") {
        answerOrEndCall(ctx, false)
        onClose()
    }.apply {
        textSize = 15f
        layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
    })
    card.addView(actRow)

    bg.addView(card, FrameLayout.LayoutParams(540, -2, Gravity.CENTER))
    return bg
}

class E60VoiceAssistant(private val ctx: Context, private val onFallbackDialog: (() -> Unit)? = null, private val onCommand: (String) -> Unit) {
    private var recognizer: SpeechRecognizer? = null; var isListening = false; var onStatus: ((String) -> Unit)? = null
    init { E60SpeechBridge.initTts(ctx) }
    fun startListening() {
        if (!SpeechRecognizer.isRecognitionAvailable(ctx)) { onFallbackDialog?.invoke(); return }
        stop()
        try {
            recognizer = SpeechRecognizer.createSpeechRecognizer(ctx).apply {
                setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(p: Bundle?) { isListening = true; onStatus?.invoke("🎤 Słucham polecenia...") }
                    override fun onBeginningOfSpeech() {}
                    override fun onRmsChanged(v: Float) {}
                    override fun onBufferReceived(b: ByteArray?) {}
                    override fun onEndOfSpeech() { isListening = false }
                    override fun onError(err: Int) { isListening = false; onFallbackDialog?.invoke() }
                    override fun onResults(res: Bundle?) {
                        isListening = false; val spoken = res?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull() ?: ""
                        if (spoken.isNotBlank()) handleSpokenText(spoken)
                    }
                    override fun onPartialResults(p: Bundle?) {}
                    override fun onEvent(t: Int, p: Bundle?) {}
                })
            }
            recognizer?.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM); putExtra(RecognizerIntent.EXTRA_LANGUAGE, "pl-PL")
            })
        } catch (_: Exception) { isListening = false; onFallbackDialog?.invoke() }
    }
    fun processExternalSpeechResult(spoken: String) { if (spoken.isNotBlank()) handleSpokenText(spoken) }
    private fun handleSpokenText(raw: String) {
        val cmd = raw.lowercase(Locale("pl", "PL")).trim()
        Toast.makeText(ctx, "Głos: " + raw, Toast.LENGTH_SHORT).show()
        when {
            cmd.startsWith("zadzwoń do ") || cmd.startsWith("połącz z ") -> {
                val target = cmd.removePrefix("zadzwoń do ").removePrefix("połącz z ").trim()
                val found = loadPhoneContacts(ctx).firstOrNull { it.name.lowercase(Locale("pl", "PL")).contains(target) }
                if (found != null) { E60SpeechBridge.speak("Łączę z " + found.name); placeCallToNumber(ctx, found.phone) } else E60SpeechBridge.speak("Nie znaleziono kontaktu " + target)
            }
            cmd.startsWith("wybierz numer ") || cmd.startsWith("zadzwoń pod ") -> {
                val digits = cmd.replace(Regex("[^0-9]"), ""); if (digits.length >= 3) { E60SpeechBridge.speak("Wybieram numer"); placeCallToNumber(ctx, digits) }
            }
            cmd.startsWith("wyślij sms do ") -> {
                val parts = cmd.removePrefix("wyślij sms do ").trim().split(" ", limit = 2)
                if (parts.size == 2) {
                    val found = loadPhoneContacts(ctx).firstOrNull { it.name.lowercase(Locale("pl", "PL")).contains(parts[0]) }
                    if (found != null) { try { @Suppress("DEPRECATION") SmsManager.getDefault().sendTextMessage(found.phone, null, parts[1], null, null); E60SpeechBridge.speak("Wysłano SMS do " + found.name) } catch (_: Exception) {} }
                }
            }
            cmd.contains("odbierz") -> { E60SpeechBridge.speak("Odbieram"); answerOrEndCall(ctx, true) }
            cmd.contains("odrzuć") || cmd.contains("rozłącz") -> { E60SpeechBridge.speak("Rozłączam"); answerOrEndCall(ctx, false) }
            else -> onCommand(cmd)
        }
    }
    fun stop() { try { recognizer?.destroy() } catch (_: Exception) {}; recognizer = null; isListening = false }
}
