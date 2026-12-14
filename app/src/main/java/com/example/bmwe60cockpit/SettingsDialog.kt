package com.example.bmwe60cockpit
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.*

fun makeGaugeStyleDrawable(corner: Float = 26f, accentStroke: String = "#64748B", strokeWidth: Int = 4): GradientDrawable {
    return GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(Color.parseColor("#24324A"), Color.parseColor("#070A10"), Color.parseColor("#1E293B"))).apply {
        cornerRadius = corner
        setStroke(strokeWidth, Color.parseColor(accentStroke))
    }
}

@SuppressLint("ClickableViewAccessibility")
fun make3dButton(ctx: Context, label: String, topHex: String, botHex: String, strokeHex: String, onClick: () -> Unit): Button {
    return Button(ctx).apply {
        text = label; setTextColor(Color.WHITE); typeface = Typeface.DEFAULT_BOLD; textSize = 14f; elevation = 14f
        setPadding(20, 18, 20, 18)
        background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(Color.parseColor(strokeHex), Color.parseColor("#070A10"), Color.parseColor(topHex))).apply {
            cornerRadius = 26f; setStroke(4, Color.parseColor(strokeHex))
        }
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = 6; bottomMargin = 6 }
        setOnTouchListener { v, ev ->
            when (ev.action) {
                MotionEvent.ACTION_DOWN -> v.animate().scaleX(0.95f).scaleY(0.95f).setDuration(90).start()
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> v.animate().scaleX(1f).scaleY(1f).setDuration(120).start()
            }; false
        }
        setOnClickListener { onClick() }
    }
}

fun openStockDisplayMenu(ctx: Context) {
    ctx.getSharedPreferences("e60_cockpit_cfg", Context.MODE_PRIVATE).edit().putBoolean("auto_boot", false).apply()
    val pm = ctx.packageManager
    val flags = if (Build.VERSION.SDK_INT >= 23) PackageManager.MATCH_ALL else 0
    val launchers = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_HOME) }, flags)
    val stock = launchers.firstOrNull { it.activityInfo.packageName != ctx.packageName && !it.activityInfo.packageName.contains("settings") }
    if (stock != null) {
        pm.getLaunchIntentForPackage(stock.activityInfo.packageName)?.apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }?.let {
            try { ctx.startActivity(it); return } catch (_: Throwable) {}
        }
    }
    try { ctx.startActivity(Intent(Settings.ACTION_HOME_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) {}
}




fun buildMainSettingsOverlay(ctx: Context, prefs: SharedPreferences, onPickPhoto: ((Int) -> Unit)?, onPickAppSlot: (String, String) -> Unit, onOpenCanMenu: () -> Unit, onOpenSaverMenu: () -> Unit, onShowBootSplash: () -> Unit, onTestLight: (Int) -> Unit, onClose: () -> Unit): View {
    val bg = FrameLayout(ctx).apply { setBackgroundColor(Color.parseColor("#F5060911")); isClickable = true; isFocusable = true }
    val scroll = ScrollView(ctx)
    val box = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; setPadding(44, 32, 44, 44) }

    val topBar = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
    topBar.addView(TextView(ctx).apply { text = "USTAWIENIA PULPITU E60"; setTextColor(Color.WHITE); textSize = 18f; typeface = Typeface.DEFAULT_BOLD; layoutParams = LinearLayout.LayoutParams(0, -2, 1f) })
    topBar.addView(make3dButton(ctx, "✕ ZAMKNIJ", "#475569", "#1E293B", "#94A3B8") { onClose() }.apply { layoutParams = LinearLayout.LayoutParams(-2, -2) })
    box.addView(topBar)

    box.addView(make3dButton(ctx, "WYGASZACZ", "#0284C7", "#0369A1", "#38BDF8") { onClose(); onOpenSaverMenu() })
    box.addView(make3dButton(ctx, "USTAWIENIA CAN (iDRIVE / KIEROWNICA / ŚWIATŁA)", "#0284C7", "#0369A1", "#38BDF8") { onClose(); onOpenCanMenu() })

    val appsRow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
    appsRow.addView(make3dButton(ctx, "APLIKACJA RADIA INTERNETOWEGO", "#1E293B", "#070A10", "#64748B") { onClose(); onPickAppSlot("radio_pkg", "WYBIERZ RADIO INTERNETOWE") }.apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = 8 } })
    appsRow.addView(make3dButton(ctx, "PRZEGLĄDARKA INTERNETOWA", "#1E293B", "#070A10", "#64748B") { onClose(); onPickAppSlot("browser_pkg", "WYBIERZ PRZEGLĄDARKĘ INTERNETOWĄ") }.apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f) })
    box.addView(appsRow)

    box.addView(TextView(ctx).apply { text = "\nUSTAWIENIA TELEFONU, BLUETOOTH I GŁOSU"; setTextColor(Color.parseColor("#38BDF8")); typeface = Typeface.DEFAULT_BOLD })
    val phoneCfgRow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
    phoneCfgRow.addView(make3dButton(ctx, "USTAWIENIA BLUETOOTH", "#1E293B", "#070A10", "#64748B") {
        try { ctx.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) {}
    }.apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = 8 } })
    phoneCfgRow.addView(make3dButton(ctx, "JĘZYK POLSKI OFFLINE", "#1E293B", "#070A10", "#64748B") {
        try { ctx.startActivity(Intent("com.android.settings.VOICE_INPUT_SETTINGS").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        catch (_: Exception) { try { ctx.startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) {} }
    }.apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f) })
    box.addView(phoneCfgRow)
    box.addView(Switch(ctx).apply {
        text = "Czytaj na głos przychodzące SMS / WhatsApp"; setTextColor(Color.WHITE); isChecked = prefs.getBoolean("read_sms_tts", true); textSize = 15f; setPadding(0, 8, 0, 8)
        setOnCheckedChangeListener { _, chk ->
            prefs.edit().putBoolean("read_sms_tts", chk).apply(); E60SpeechBridge.readNotificationsEnabled = chk
            if (chk) { try { ctx.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) {} }
        }
    })

    box.addView(make3dButton(ctx, "WRÓĆ DO MENU WYŚWIETLACZA", "#E21B22", "#991B1B", "#FCA5A5") { openStockDisplayMenu(ctx) })
    box.addView(make3dButton(ctx, "USTAW JAKO DOMYŚLNY PULPIT (LAUNCHER)", "#2563EB", "#1E3A8A", "#60A5FA") {
        prefs.edit().putBoolean("auto_boot", true).apply()
        try { ctx.startActivity(Intent(Settings.ACTION_HOME_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) { ctx.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    })

    box.addView(Switch(ctx).apply { text = "Logo BMW 3D przy starcie / zapłonie"; setTextColor(Color.WHITE); isChecked = prefs.getBoolean("boot_logo", true); textSize = 15f; setPadding(0, 14, 0, 8); setOnCheckedChangeListener { _, chk -> prefs.edit().putBoolean("boot_logo", chk).apply() } })
    box.addView(make3dButton(ctx, "POKAŻ ANIMACJĘ STARTOWĄ BMW 3D", "#1E293B", "#0F172A", "#64748B") { onClose(); onShowBootSplash() })
    box.addView(Switch(ctx).apply { text = "Autostart po włączeniu radia / zapłonu"; setTextColor(Color.WHITE); isChecked = prefs.getBoolean("auto_boot", true); textSize = 15f; setPadding(0, 12, 0, 8); setOnCheckedChangeListener { _, chk -> prefs.edit().putBoolean("auto_boot", chk).apply(); if (chk && Build.VERSION.SDK_INT >= 23 && !Settings.canDrawOverlays(ctx)) { try { ctx.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + ctx.packageName)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) {} } } })

    box.addView(TextView(ctx).apply { text = "\nZDJĘCIA TŁA PULPITU (2 STANY ŚWIATEŁ CAN)"; setTextColor(Color.parseColor("#38BDF8")); typeface = Typeface.DEFAULT_BOLD })
    val photoRow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
    listOf("1: ŚWIATŁA WYŁĄCZONE", "2: ŚWIATŁA WŁĄCZONE").forEachIndexed { idx, txt -> photoRow.addView(make3dButton(ctx, txt, "#1E293B", "#0F172A", "#64748B") { onPickPhoto?.invoke(idx) }.apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = if (idx == 0) 8 else 0 } }) }
    box.addView(photoRow)
    val testRow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
    listOf("Test: WYŁĄCZONE", "Test: WŁĄCZONE").forEachIndexed { idx, txt -> testRow.addView(make3dButton(ctx, txt, "#334155", "#0F172A", "#64748B") { onTestLight(idx) }.apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = if (idx == 0) 8 else 0 } }) }
    box.addView(testRow)

    scroll.addView(box); bg.addView(scroll, FrameLayout.LayoutParams(-1, -1))
    return bg
}

fun buildCanSettingsOverlay(ctx: Context, prefs: SharedPreferences, lastKeyInfo: String, canLightInfo: String, onStartKnobCalibration: (TextView) -> Unit, onStartKeyBind: (String, TextView) -> Unit, onClose: () -> Unit): View {
    val bg = FrameLayout(ctx).apply { setBackgroundColor(Color.parseColor("#F5060911")); isClickable = true; isFocusable = true }
    val scroll = ScrollView(ctx); val box = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; setPadding(44, 32, 44, 44) }

    val topBar = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
    topBar.addView(TextView(ctx).apply { text = "USTAWIENIA MAGISTRALI CAN E60"; setTextColor(Color.WHITE); textSize = 18f; typeface = Typeface.DEFAULT_BOLD; layoutParams = LinearLayout.LayoutParams(0, -2, 1f) })
    topBar.addView(make3dButton(ctx, "✕ ZAMKNIJ", "#475569", "#1E293B", "#94A3B8") { onClose() }.apply { layoutParams = LinearLayout.LayoutParams(-2, -2) })
    box.addView(topBar)

    box.addView(TextView(ctx).apply { text = "\nMONITOR CAN NA ŻYWO"; setTextColor(Color.parseColor("#38BDF8")); typeface = Typeface.DEFAULT_BOLD })
    val tvMonitor = TextView(ctx).apply { text = "Ostatni sygnał klawisza: " + lastKeyInfo + "\nStan świateł CAN: " + canLightInfo; setTextColor(Color.LTGRAY); textSize = 13f; setPadding(0, 6, 0, 10) }
    box.addView(tvMonitor)

    box.addView(TextView(ctx).apply { text = "\nKALIBRACJA POKRĘTŁA iDRIVE (7 KROKÓW)"; setTextColor(Color.parseColor("#38BDF8")); typeface = Typeface.DEFAULT_BOLD })
    val calibRow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
    calibRow.addView(make3dButton(ctx, "KALIBRUJ POKRĘTŁO iDRIVE", "#10B981", "#047857", "#6EE7B7") { onStartKnobCalibration(tvMonitor) }.apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = 8 } })
    calibRow.addView(make3dButton(ctx, "RESET KALIBRACJI", "#334155", "#0F172A", "#64748B") {
        prefs.edit().remove("map_rot_l").remove("map_rot_r").remove("map_clk").remove("map_up").remove("map_dn").remove("map_lt").remove("map_rt").remove("bind_next").remove("bind_prev").remove("bind_play").remove("bind_voice").apply()
        tvMonitor.text = "Zresetowano wszystkie przypisania CAN!"
    }.apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f) })
    box.addView(calibRow)

    box.addView(TextView(ctx).apply { text = "\nPRZYCISKI KIEROWNICY MFL I RADIA (KLIKNIJ I WCIŚNIJ PRZYCISK)"; setTextColor(Color.parseColor("#38BDF8")); typeface = Typeface.DEFAULT_BOLD })
    val swRow1 = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
    swRow1.addView(make3dButton(ctx, "NASTĘPNY UTWÓR", "#1E293B", "#070A10", "#64748B") { onStartKeyBind("bind_next", tvMonitor) }.apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = 8 } })
    swRow1.addView(make3dButton(ctx, "POPRZEDNI UTWÓR", "#1E293B", "#070A10", "#64748B") { onStartKeyBind("bind_prev", tvMonitor) }.apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f) })
    box.addView(swRow1)

    val swRow2 = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
    swRow2.addView(make3dButton(ctx, "PLAY / PAUZA", "#1E293B", "#070A10", "#64748B") { onStartKeyBind("bind_play", tvMonitor) }.apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = 8 } })
    swRow2.addView(make3dButton(ctx, "GŁOS (KIEROWNICA)", "#1E293B", "#070A10", "#38BDF8") { onStartKeyBind("bind_voice", tvMonitor) }.apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f) })
    box.addView(swRow2)

    box.addView(TextView(ctx).apply { text = "\nSYGNAŁ ŚWIATEŁ Z MAGISTRALI CAN (PIKANIE GDY WYŁĄCZONE)"; setTextColor(Color.parseColor("#38BDF8")); typeface = Typeface.DEFAULT_BOLD })
    box.addView(Switch(ctx).apply { text = "Aktywuj cykliczny sygnał braku świateł (gdy wyłączone)"; setTextColor(Color.WHITE); isChecked = prefs.getBoolean("beep_on", true); textSize = 15f; setPadding(0, 10, 0, 10); setOnCheckedChangeListener { _, chk -> prefs.edit().putBoolean("beep_on", chk).apply() } })
    box.addView(TextView(ctx).apply { text = "Głośność sygnału świateł:"; setTextColor(Color.WHITE) })
    box.addView(SeekBar(ctx).apply { max = 100; progress = prefs.getInt("beep_vol", 80); setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener { override fun onProgressChanged(s: SeekBar?, p: Int, f: Boolean) { prefs.edit().putInt("beep_vol", p).apply() }; override fun onStartTrackingTouch(s: SeekBar?) {}; override fun onStopTrackingTouch(s: SeekBar?) {} }) })

    scroll.addView(box); bg.addView(scroll, FrameLayout.LayoutParams(-1, -1))
    return bg
}

fun buildSaverSettingsOverlay(ctx: Context, prefs: SharedPreferences, isDemo: Boolean, onDemoToggle: (Boolean) -> Unit, onPickSaverPhoto: (() -> Unit)?, onOpenPreview: () -> Unit, onRefresh: () -> Unit, onClose: () -> Unit): View {
    val bg = FrameLayout(ctx).apply { setBackgroundColor(Color.parseColor("#F5060911")); isClickable = true; isFocusable = true }
    val scroll = ScrollView(ctx); val box = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; setPadding(44, 32, 44, 44) }
    val topBar = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
    topBar.addView(TextView(ctx).apply { text = "USTAWIENIA WYGASZACZA E60"; setTextColor(Color.WHITE); textSize = 18f; typeface = Typeface.DEFAULT_BOLD; layoutParams = LinearLayout.LayoutParams(0, -2, 1f) })
    topBar.addView(make3dButton(ctx, "✕ ZAMKNIJ", "#475569", "#1E293B", "#94A3B8") { onClose() }.apply { layoutParams = LinearLayout.LayoutParams(-2, -2) })
    box.addView(topBar)

    box.addView(make3dButton(ctx, "WYBIERZ ZDJĘCIE TŁA WYGASZACZA", "#2563EB", "#1E3A8A", "#60A5FA") { onPickSaverPhoto?.invoke() })
    box.addView(TextView(ctx).apply { text = "\nJASNOŚĆ WYGASZACZA (10% - 100%)"; setTextColor(Color.parseColor("#38BDF8")); typeface = Typeface.DEFAULT_BOLD })
    box.addView(SeekBar(ctx).apply { max = 90; progress = (prefs.getInt("saver_bright", 100) - 10).coerceIn(0, 90); setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener { override fun onProgressChanged(s: SeekBar?, p: Int, f: Boolean) { prefs.edit().putInt("saver_bright", p + 10).apply(); onRefresh() }; override fun onStartTrackingTouch(s: SeekBar?) {}; override fun onStopTrackingTouch(s: SeekBar?) {} }) })

    fun addSwitch(label: String, key: String, def: Boolean) { box.addView(Switch(ctx).apply { text = label; setTextColor(Color.WHITE); isChecked = prefs.getBoolean(key, def); textSize = 15f; setPadding(0, 10, 0, 10); setOnCheckedChangeListener { _, chk -> prefs.edit().putBoolean(key, chk).apply(); onRefresh() } }) }
    box.addView(Switch(ctx).apply { text = "Symulacja jazdy (Test zegarów 3D)"; setTextColor(Color.WHITE); isChecked = isDemo; setOnCheckedChangeListener { _, chk -> onDemoToggle(chk) } })
    box.addView(TextView(ctx).apply { text = "\nZEGARY GODZINY W WYGASZACZU"; setTextColor(Color.parseColor("#38BDF8")); typeface = Typeface.DEFAULT_BOLD })
    addSwitch("Zegar wskazówkowy (Styl BMW M)", "show_analog_clk", true); addSwitch("Zegar cyfrowy (Godzina 24h)", "show_digital_clk", false)
    box.addView(TextView(ctx).apply { text = "\nLEWY PANEL I ZEGARY SILNIKA"; setTextColor(Color.parseColor("#38BDF8")); typeface = Typeface.DEFAULT_BOLD })
    addSwitch("Znaczek BMW 3D na górze", "show_logo", true); addSwitch("Zegar: Temperatura płynu (ECT)", "show_ect", true); addSwitch("Zegar: Temperatura oleju (EOT)", "show_eot", true); addSwitch("Zegar: Napięcie ładowania (V)", "show_volt", true)
    val lStyleRow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
    listOf("Ramka 3D", "Zwykła", "Brak ramki").forEachIndexed { idx, txt -> lStyleRow.addView(make3dButton(ctx, txt, "#1E293B", "#0F172A", "#64748B") { prefs.edit().putInt("left_style", idx + 1).apply(); onRefresh() }.apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = 8 } }) }
    box.addView(lStyleRow)

    box.addView(TextView(ctx).apply { text = "\nZEGARY MOCY (Nm / KM) I SKALA (12:00 = POŁOWA)"; setTextColor(Color.parseColor("#38BDF8")); typeface = Typeface.DEFAULT_BOLD })
    addSwitch("Zegar: Niutonometry (Nm)", "show_nm", true); addSwitch("Zegar: Konie mechaniczne (KM)", "show_km", true)
    val scaleRow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
    val etMaxNm = EditText(ctx).apply { hint = "Max Nm"; setTextColor(Color.WHITE); inputType = InputType.TYPE_CLASS_NUMBER; setText(prefs.getInt("max_nm", 400).toString()); layoutParams = LinearLayout.LayoutParams(0, -2, 1f) }
    val etMaxKm = EditText(ctx).apply { hint = "Max KM"; setTextColor(Color.WHITE); inputType = InputType.TYPE_CLASS_NUMBER; setText(prefs.getInt("max_km", 200).toString()); layoutParams = LinearLayout.LayoutParams(0, -2, 1f) }
    scaleRow.addView(etMaxNm); scaleRow.addView(etMaxKm)
    scaleRow.addView(make3dButton(ctx, "USTAW", "#0284C7", "#0369A1", "#38BDF8") { val n = etMaxNm.text.toString().toIntOrNull()?.coerceIn(100, 1500) ?: 400; val k = etMaxKm.text.toString().toIntOrNull()?.coerceIn(50, 1000) ?: 200; prefs.edit().putInt("max_nm", n).putInt("max_km", k).apply(); onRefresh(); Toast.makeText(ctx, "Max: " + n + " Nm / " + k + " KM", Toast.LENGTH_SHORT).show() }.apply { layoutParams = LinearLayout.LayoutParams(-2, -2) })
    box.addView(scaleRow)
    addSwitch("Umieść Nm i KM w prawej ramce", "right_frame_mode", false)
    val rStyleRow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
    listOf("Prawa: 3D", "Prawa: Zwykła", "Prawa: Brak").forEachIndexed { idx, txt -> rStyleRow.addView(make3dButton(ctx, txt, "#1E293B", "#0F172A", "#64748B") { prefs.edit().putInt("right_style", idx + 1).apply(); onRefresh() }.apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = 8 } }) }
    box.addView(rStyleRow)

    box.addView(TextView(ctx).apply { text = "\n"; textSize = 6f })
    box.addView(make3dButton(ctx, "PODGLĄD WYGASZACZA (EDYCJA UKŁADU I KOLORÓW)", "#10B981", "#047857", "#6EE7B7") { onClose(); onOpenPreview() })
    box.addView(make3dButton(ctx, "AKTYWUJ W SYSTEMIE ANDROID", "#0284C7", "#0369A1", "#38BDF8") {
        try { ctx.startActivity(Intent(Settings.ACTION_DREAM_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) { ctx.startActivity(Intent(Settings.ACTION_DISPLAY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    })
    scroll.addView(box); bg.addView(scroll, FrameLayout.LayoutParams(-1, -1))
    return bg
}
