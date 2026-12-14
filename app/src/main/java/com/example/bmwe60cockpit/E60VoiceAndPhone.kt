package com.example.bmwe60cockpit
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.content.Context
import android.content.Intent
import android.view.KeyEvent
import android.content.SharedPreferences
import android.graphics.Color
import android.graphics.Typeface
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

fun connectOrOpenBtDevice(ctx: Context, dev: android.bluetooth.BluetoothDevice) {
    try {
        dev.javaClass.getMethod("connect").invoke(dev)
        Toast.makeText(ctx, "Łączenie BT z: ${dev.name ?: dev.address}", Toast.LENGTH_SHORT).show()
    } catch (_: Throwable) {
        try { ctx.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) {}
    }
}

fun triggerBtAudioCommand(ctx: Context, keyCode: Int) {
    try {
        val am = ctx.getSystemService(Context.AUDIO_SERVICE) as? android.media.AudioManager
        am?.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
        am?.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
    } catch (_: Throwable) {}
    try {
        ctx.sendBroadcast(Intent("com.zq.bluetooth.action.AVRCP_CMD").putExtra("cmd", keyCode))
        ctx.sendBroadcast(Intent("com.dofun.bluetooth.AVRCP").putExtra("key", keyCode))
    } catch (_: Throwable) {}
}

fun loadPhoneContacts(ctx: Context): List<ContactItem> {
    val list = mutableListOf<ContactItem>(); val seen = mutableSetOf<String>()
    try {
        ctx.contentResolver.query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI, arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER), null, null, ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " ASC")?.use { c ->
            val nCol = c.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME); val pCol = c.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
            while (c.moveToNext()) {
                val name = c.getString(nCol) ?: continue; val num = (c.getString(pCol) ?: continue).replace(" ", "")
                if (seen.add(name + "_" + num)) list.add(ContactItem(name, num))
            }
        }
    } catch (_: Exception) {}
    return list
}

@SuppressLint("MissingPermission")
fun placeCallToNumber(ctx: Context, number: String) {
    val clean = number.replace(Regex("[^0-9+*#]"), ""); if (clean.isEmpty()) return
    try {
        ctx.sendBroadcast(Intent("com.zq.bluetooth.action.DIAL").putExtra("number", clean))
        ctx.sendBroadcast(Intent("com.dofun.bluetooth.CALL").putExtra("number", clean))
    } catch (_: Throwable) {}
    val btPkgs = listOf("com.zq.bluetooth", "com.dofun.bluetooth", "com.syu.bt", "com.tw.bt", "com.android.bt")
    for (pkg in btPkgs) {
        val it = ctx.packageManager.getLaunchIntentForPackage(pkg)
        if (it != null) {
            it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            it.putExtra("number", clean)
            try { ctx.startActivity(it); return } catch (_: Throwable) {}
        }
    }
    try { ctx.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(clean))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) {}
}

@SuppressLint("MissingPermission")
fun placeCallToNumber(ctx: Context, rawNum: String) {
    val clean = rawNum.replace(Regex("[^0-9+*#]"), ""); if (clean.isEmpty()) return
    try {
        ctx.sendBroadcast(Intent("com.zq.bluetooth.action.DIAL").putExtra("number", clean))
        ctx.sendBroadcast(Intent("com.dofun.bluetooth.CALL").putExtra("number", clean))
    } catch (_: Throwable) {}
    val btPkgs = listOf("com.zq.bluetooth", "com.dofun.bluetooth", "com.syu.bt", "com.tw.bt", "com.android.bt")
    for (pkg in btPkgs) {
        val it = ctx.packageManager.getLaunchIntentForPackage(pkg)
        if (it != null) {
            it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            it.putExtra("number", clean)
            try { ctx.startActivity(it); return } catch (_: Throwable) {}
        }
    }
    try { ctx.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(clean))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) {}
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

fun buildFullPhoneAndVoiceOverlay(ctx: Context, prefs: SharedPreferences, voiceAssistant: E60VoiceAssistant?, onClose: () -> Unit): View {
    val bg = FrameLayout(ctx).apply { setBackgroundColor(Color.parseColor("#F5060911")); isClickable = true }
    val scroll = ScrollView(ctx); val box = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; setPadding(44, 32, 44, 44) }
    val top = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
    top.addView(TextView(ctx).apply { text = "TELEFON, BLUETOOTH I ASYSTENT GŁOSOWY E60"; setTextColor(Color.WHITE); textSize = 18f; typeface = Typeface.DEFAULT_BOLD; layoutParams = LinearLayout.LayoutParams(0, -2, 1f) })
    top.addView(make3dButton(ctx, "✕ ZAMKNIJ", "#475569", "#1E293B", "#94A3B8") { onClose() }.apply { layoutParams = LinearLayout.LayoutParams(-2, -2) })
    box.addView(top)

    val tvVoiceStatus = TextView(ctx).apply { text = "Gotowy — powiedz np. \"Zadzwoń do Marek\", \"Muzyka\", \"Nawigacja\", \"Wygaszacz\""; setTextColor(Color.parseColor("#38BDF8")); textSize = 13f; setPadding(0, 8, 0, 8) }
    voiceAssistant?.onStatus = { st -> tvVoiceStatus.text = st }
    box.addView(make3dButton(ctx, "🎤 POLECENIE GŁOSOWE OFFLINE (PO POLSKU)", "#E21B22", "#991B1B", "#FCA5A5") { voiceAssistant?.startListening() })
    box.addView(tvVoiceStatus)

    val cfgRow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
    cfgRow.addView(make3dButton(ctx, "POBIERZ JĘZYK POLSKI OFFLINE", "#0284C7", "#0369A1", "#38BDF8") {
        try { ctx.startActivity(Intent("com.android.settings.VOICE_INPUT_SETTINGS").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        catch (_: Exception) { try { ctx.startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) {} }
    }.apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = 8 } })
    cfgRow.addView(make3dButton(ctx, "USTAWIENIA BLUETOOTH", "#1E50A2", "#1E3A8A", "#60A5FA") {
        try { ctx.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) {}
    }.apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f) })
    box.addView(cfgRow)

    box.addView(Switch(ctx).apply {
        text = "Czytaj na głos przychodzące SMS / WhatsApp"; setTextColor(Color.WHITE); isChecked = prefs.getBoolean("read_sms_tts", true); textSize = 15f; setPadding(0, 10, 0, 6)
        setOnCheckedChangeListener { _, chk ->
            prefs.edit().putBoolean("read_sms_tts", chk).apply(); E60SpeechBridge.readNotificationsEnabled = chk
            if (chk) { try { ctx.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) {} }
        }
    })

    val callRow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
    callRow.addView(make3dButton(ctx, "📞 ODBIERZ POŁĄCZENIE", "#10B981", "#047857", "#6EE7B7") { answerOrEndCall(ctx, true) }.apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = 8 } })
    callRow.addView(make3dButton(ctx, "📵 ODRZUĆ / ROZŁĄCZ", "#E21B22", "#991B1B", "#FCA5A5") { answerOrEndCall(ctx, false) }.apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = 8 } })
    callRow.addView(make3dButton(ctx, "KLAWIATURA", "#1E293B", "#0F172A", "#64748B") { try { ctx.startActivity(Intent(Intent.ACTION_DIAL).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) {} }.apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f) })
    box.addView(callRow)

    box.addView(TextView(ctx).apply { text = "\nSZYBKIE WYBIERANIE (6 ULUBIONYCH — PRZYTRZYMAJ ABY ZMIENIĆ):"; setTextColor(Color.parseColor("#38BDF8")); typeface = Typeface.DEFAULT_BOLD })
    val favGrid = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
    val contacts = loadPhoneContacts(ctx)

    fun renderFavs() {
        favGrid.removeAllViews()
        for (r in 0..1) {
            val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
            for (c in 0..2) {
                val slot = r * 3 + c
                val fName = prefs.getString("fav_name_" + slot, "") ?: ""
                val fNum = prefs.getString("fav_num_" + slot, "") ?: ""
                val lbl = if (fName.isNotEmpty()) "★ " + fName else "+ Ulubiony " + (slot + 1)
                val btn = make3dButton(ctx, lbl, "#1E293B", "#0F172A", if (fName.isNotEmpty()) "#38BDF8" else "#475569") {
                    if (fNum.isNotEmpty()) { E60SpeechBridge.speak("Dzwonię do " + fName); placeCallToNumber(ctx, fNum) }
                    else Toast.makeText(ctx, "Przytrzymaj kafelek lub kliknij kontakt poniżej", Toast.LENGTH_SHORT).show()
                }
                btn.setOnLongClickListener { Toast.makeText(ctx, "Wybierz kontakt z listy poniżej dla slotu " + (slot + 1), Toast.LENGTH_SHORT).show(); prefs.edit().putInt("assign_fav_slot", slot).apply(); true }
                row.addView(btn.apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = 8 } })
            }
            favGrid.addView(row)
        }
    }
    renderFavs(); box.addView(favGrid)

    box.addView(TextView(ctx).apply { text = "\nKSIĄŻKA TELEFONICZNA (SZUKAJ LUB KLIKNIJ ABY ZADZWONIĆ):"; setTextColor(Color.parseColor("#38BDF8")); typeface = Typeface.DEFAULT_BOLD })
    val searchEt = EditText(ctx).apply { hint = "Wpisz imię lub numer..."; setTextColor(Color.WHITE); setHintTextColor(Color.GRAY) }
    box.addView(searchEt)

    val contactsBox = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
    fun renderContacts(filter: String) {
        contactsBox.removeAllViews()
        val f = filter.lowercase(Locale("pl", "PL"))
        val filtered = if (f.isEmpty()) contacts.take(40) else contacts.filter { it.name.lowercase(Locale("pl", "PL")).contains(f) || it.phone.contains(f) }.take(40)
        if (filtered.isEmpty()) contactsBox.addView(TextView(ctx).apply { text = "Brak kontaktów (sprawdź synchronizację Bluetooth PBAP)."; setTextColor(Color.GRAY) })
        filtered.forEach { item ->
            val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
            row.addView(make3dButton(ctx, "📞 " + item.name + " (" + item.phone + ")", "#0F172A", "#070B14", "#334155") {
                E60SpeechBridge.speak("Dzwonię do " + item.name); placeCallToNumber(ctx, item.phone)
            }.apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = 8 } })
            row.addView(make3dButton(ctx, "★", "#1E50A2", "#1E3A8A", "#60A5FA") {
                val s = prefs.getInt("assign_fav_slot", 0) % 6
                prefs.edit().putString("fav_name_" + s, item.name).putString("fav_num_" + s, item.phone).putInt("assign_fav_slot", (s + 1) % 6).apply()
                renderFavs(); Toast.makeText(ctx, "Dodano do Ulubionych: " + item.name, Toast.LENGTH_SHORT).show()
            }.apply { layoutParams = LinearLayout.LayoutParams(-2, -2) })
            contactsBox.addView(row)
        }
    }
    renderContacts("")
    searchEt.addTextChangedListener(object : TextWatcher {
        override fun afterTextChanged(s: Editable?) { renderContacts(s?.toString() ?: "") }
        override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
    })
    box.addView(contactsBox)

    try {
        @Suppress("DEPRECATION")
        val bt = BluetoothAdapter.getDefaultAdapter()
        @SuppressLint("MissingPermission")
        val devs = bt?.bondedDevices
        if (!devs.isNullOrEmpty()) {
            box.addView(TextView(ctx).apply { text = "\nSPAROWANE URZĄDZENIA BLUETOOTH:"; setTextColor(Color.parseColor("#38BDF8")); typeface = Typeface.DEFAULT_BOLD })
            devs.forEach { dev ->
                @Suppress("MissingPermission")
                val n = dev.name ?: dev.address
                box.addView(make3dButton(ctx, "📱 " + n, "#1E293B", "#0F172A", "#64748B") { try { ctx.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) {} })
            }
        }
    } catch (_: Exception) {}

    scroll.addView(box); bg.addView(scroll, FrameLayout.LayoutParams(-1, -1))
    return bg
}
