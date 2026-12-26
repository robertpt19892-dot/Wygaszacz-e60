package com.example.bmwe60cockpit

import android.Manifest
import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.os.Build
import android.os.Bundle
import android.service.dreams.DreamService
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity

object ActiveCockpitBridge {
    var currentManager: CockpitManager? = null
    var isForeground: Boolean = false
}

class MediaButtonReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (!ActiveCockpitBridge.isForeground) return
        if (intent.action == Intent.ACTION_MEDIA_BUTTON) {
            @Suppress("DEPRECATION")
            val ke = intent.getParcelableExtra<KeyEvent>(Intent.EXTRA_KEY_EVENT)
            if (ke != null && ke.action == KeyEvent.ACTION_DOWN) {
                ActiveCockpitBridge.currentManager?.handleHardwareKey(ke.keyCode, ke)
            }
            try { abortBroadcast() } catch (_: Throwable) {}
        }
    }
}

class MainActivity : AppCompatActivity() {
    private var manager: CockpitManager? = null
    private var pendingSlot = 0
    private var firstStart = true
    private var dynMediaRcv: MediaButtonReceiver? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Thread.setDefaultUncaughtExceptionHandler { _, e ->
            getSharedPreferences("e60_cockpit_cfg", Context.MODE_PRIVATE).edit()
                .putString("last_crash", e.stackTraceToString().take(800)).apply()
        }
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
        if (Build.VERSION.SDK_INT >= 23) {
            try {
                requestPermissions(
                    arrayOf(
                        Manifest.permission.RECORD_AUDIO,
                        Manifest.permission.READ_CONTACTS,
                        Manifest.permission.CALL_PHONE,
                        Manifest.permission.READ_PHONE_STATE,
                        Manifest.permission.SEND_SMS,
                        Manifest.permission.READ_EXTERNAL_STORAGE,
                        "android.permission.READ_MEDIA_AUDIO"
                    ), 3001
                )
            } catch (_: Throwable) {}
        }
        manager = CockpitManager(this, isScreensaver = false) { slot ->
            pendingSlot = slot
            if (slot == 40) {
                try {
                    startActivityForResult(Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                        putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                        putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE, "pl-PL")
                        putExtra(android.speech.RecognizerIntent.EXTRA_PROMPT, "Powiedz polecenie (np. Zadzwoń do...)")
                    }, 2003)
                } catch (_: Throwable) {
                    Toast.makeText(this, "Brak silnika mowy offline w systemie", Toast.LENGTH_SHORT).show()
                }
            } else if (slot == 30 && Build.VERSION.SDK_INT >= 21) {
                startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
                }, 2002)
            } else {
                startActivityForResult(Intent.createChooser(Intent(Intent.ACTION_GET_CONTENT).apply { type = "image/*" }, "Wybierz zdjęcie"), 2001)
            }
        }
        ActiveCockpitBridge.currentManager = manager
        setContentView(manager!!.rootLayout)
        manager?.rootLayout?.requestFocus()
        updateScreenOnFlag()
        handleVoiceIntent(intent)
    }

    private fun updateScreenOnFlag() {
        if (manager?.shouldKeepScreenOn() == true) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent?.hasCategory(Intent.CATEGORY_HOME) == true && ActiveCockpitBridge.isForeground) {
            manager?.handleHardwareKey(KeyEvent.KEYCODE_MENU, null)
            return
        }
        handleVoiceIntent(intent)
    }

    private fun handleVoiceIntent(i: Intent?) {
        val act = i?.action ?: return
        if (act.contains("VOICE", true) || act.contains("ASSIST", true) || act.contains("SEARCH", true)) {
            manager?.rootLayout?.postDelayed({ manager?.startVoiceCommand() }, 200)
        }
    }

    override fun onPause() {
        ActiveCockpitBridge.isForeground = false
        try { dynMediaRcv?.let { unregisterReceiver(it) }; dynMediaRcv = null } catch (_: Throwable) {}
        manager?.saveStateOnPause()
        super.onPause()
    }

    override fun onStop() {
        ActiveCockpitBridge.isForeground = false
        manager?.onAppStopped()
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        ActiveCockpitBridge.isForeground = true
        ActiveCockpitBridge.currentManager = manager
        try {
            val r = MediaButtonReceiver()
            val f = IntentFilter(Intent.ACTION_MEDIA_BUTTON).apply { priority = 2147483647 }
            if (Build.VERSION.SDK_INT >= 33) registerReceiver(r, f, Context.RECEIVER_EXPORTED) else registerReceiver(r, f)
            dynMediaRcv = r
        } catch (_: Throwable) {}
        manager?.onAppResumed()
        manager?.rootLayout?.requestFocus()
        updateScreenOnFlag()
        if (!firstStart) manager?.triggerBootSplash()
        firstStart = false
    }

    override fun onUserInteraction() {
        super.onUserInteraction()
        manager?.notifyUserActivity()
        updateScreenOnFlag()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN) {
            if (manager?.handleHardwareKey(event.keyCode, event) == true) return true
        }
        return super.dispatchKeyEvent(event)
    }

    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
        val v = event.getAxisValue(MotionEvent.AXIS_VSCROLL)
        val h = event.getAxisValue(MotionEvent.AXIS_HSCROLL)
        val w = event.getAxisValue(MotionEvent.AXIS_WHEEL)
        val rz = event.getAxisValue(MotionEvent.AXIS_RZ)
        val delta = when { v != 0f -> v; h != 0f -> h; w != 0f -> w; rz != 0f -> rz; else -> 0f }
        if (delta != 0f && manager?.handleRotaryScroll(delta) == true) return true
        return super.dispatchGenericMotionEvent(event)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode == Activity.RESULT_OK) {
            if (requestCode == 2001) data?.data?.let { manager?.handlePickedUri(pendingSlot, it) }
            if (requestCode == 2002) data?.data?.let { manager?.handlePickedTreeUri(it) }
            if (requestCode == 2003) {
                val list = data?.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS)
                list?.firstOrNull()?.let { manager?.handleVoiceResultText(it) }
            }
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        manager?.handleHardwareKey(KeyEvent.KEYCODE_BACK, null)
    }

    override fun onDestroy() {
        if (ActiveCockpitBridge.currentManager == manager) ActiveCockpitBridge.currentManager = null
        manager?.destroy()
        super.onDestroy()
    }
}

class ScreensaverActivity : AppCompatActivity() {
    private var saverManager: CockpitManager? = null
    private var closeRcv: BroadcastReceiver? = null
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
        saverManager = CockpitManager(this, isScreensaver = true)
        setContentView(saverManager!!.rootLayout)
        closeRcv = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, i: Intent?) { finish() }
        }
        val f = IntentFilter("com.example.bmwe60cockpit.CLOSE_SAVER")
        try { if (Build.VERSION.SDK_INT >= 33) registerReceiver(closeRcv, f, Context.RECEIVER_EXPORTED) else registerReceiver(closeRcv, f) } catch (_: Throwable) {}
    }
    override fun dispatchTouchEvent(ev: MotionEvent): Boolean { if (ev.action == MotionEvent.ACTION_DOWN) { finish(); return true }; return super.dispatchTouchEvent(ev) }
    override fun dispatchKeyEvent(event: KeyEvent): Boolean { if (event.action == KeyEvent.ACTION_DOWN) { finish(); return true }; return super.dispatchKeyEvent(event) }
    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean { finish(); return true }
    override fun onDestroy() {
        try { closeRcv?.let { unregisterReceiver(it) } } catch (_: Throwable) {}
        saverManager?.destroy()
        super.onDestroy()
    }
}

class E60DreamService : DreamService() {
    private var manager: CockpitManager? = null
    private var closeRcv: BroadcastReceiver? = null
    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        isInteractive = true
        isFullscreen = true
        manager = CockpitManager(this, isScreensaver = true)
        setContentView(manager!!.rootLayout)
        closeRcv = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, i: Intent?) { finish() }
        }
        val f = IntentFilter("com.example.bmwe60cockpit.CLOSE_SAVER")
        try { if (Build.VERSION.SDK_INT >= 33) registerReceiver(closeRcv, f, Context.RECEIVER_EXPORTED) else registerReceiver(closeRcv, f) } catch (_: Throwable) {}
    }
    override fun dispatchTouchEvent(ev: MotionEvent): Boolean { if (ev.action == MotionEvent.ACTION_DOWN) { finish(); return true }; return super.dispatchTouchEvent(ev) }
    override fun dispatchKeyEvent(event: KeyEvent): Boolean { if (event.action == KeyEvent.ACTION_DOWN) { finish(); return true }; return super.dispatchKeyEvent(event) }
    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean { finish(); return true }
    override fun onDetachedFromWindow() {
        try { closeRcv?.let { unregisterReceiver(it) } } catch (_: Throwable) {}
        manager?.destroy()
        super.onDetachedFromWindow()
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val prefs = context.getSharedPreferences("e60_cockpit_cfg", Context.MODE_PRIVATE)
        if (!prefs.getBoolean("auto_boot", true)) return
        val homeIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val res = context.packageManager.resolveActivity(homeIntent, 0)
        if (res?.activityInfo?.packageName != context.packageName) return
        if (intent.action == Intent.ACTION_BOOT_COMPLETED || intent.action == "android.intent.action.QUICKBOOT_POWERON") {
            context.startActivity(Intent(context, MainActivity::class.java).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) })
        }
    }
}
