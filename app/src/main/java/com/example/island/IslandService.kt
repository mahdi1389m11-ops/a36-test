package com.example.island

import android.accessibilityservice.AccessibilityService
import android.animation.ValueAnimator
import android.content.ComponentName
import android.widget.TextClock
import android.widget.ImageView
import android.view.View
import android.provider.Settings
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.KeyEvent
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.animation.OvershootInterpolator
import android.widget.LinearLayout
import android.widget.TextView

class IslandService : AccessibilityService() {
    // تنظیم ظاهر: top بر حسب dp، اندازه‌ها بر حسب میلی‌متر
    private val top = 5
    private val idleWmm = 13.5f
    private val idleHmm = 6f
    private val idleW get() = mm(idleWmm)
    private val idleH get() = mm(idleHmm)

    private lateinit var wm: WindowManager
    private lateinit var island: LinearLayout
    private lateinit var lp: WindowManager.LayoutParams
    private val handler = Handler(Looper.getMainLooper())
    private var anim: ValueAnimator? = null
    private val collapse = Runnable { showCompact() }

    private var mode = "compact"
    private fun mm(v: Float) = (v * 385f / 25.4f / resources.displayMetrics.density).toInt()
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onServiceConnected() {
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        island = SwipeLayout(this, dp(24), ::onSwipe).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = GradientDrawable().apply { setColor(Color.BLACK); cornerRadius = dp(40).toFloat() }
            clipToOutline = true
            setOnClickListener { if (mode == "compact") showPlayer() else showCompact() }
        }
        lp = WindowManager.LayoutParams(
            dp(idleW), dp(idleH),
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = dp(top)
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        wm.addView(island, lp)
        NotifService.onChange = { isNew ->
            handler.post { if (mode == "compact") showCompact() else if (mode == "player" && isNew) showPlayer() }
        }
        showCompact()
    }

    private fun resize(w: Int, h: Int) {
        anim?.cancel()
        val w0 = lp.width
        val h0 = lp.height
        anim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 350
            interpolator = OvershootInterpolator(0.8f)
            addUpdateListener {
                val f = it.animatedValue as Float
                lp.width = w0 + ((dp(w) - w0) * f).toInt()
                lp.height = h0 + ((dp(h) - h0) * f).toInt()
                if (island.isAttachedToWindow) wm.updateViewLayout(island, lp)
            }
            start()
        }
    }

    private fun label(t: String, size: Float, click: (() -> Unit)? = null) = TextView(this).apply {
        text = t
        textSize = size
        setTextColor(Color.WHITE)
        gravity = Gravity.CENTER
        maxLines = 1
        setPadding(dp(14), dp(6), dp(14), dp(6))
        click?.let { c -> setOnClickListener { c() } }
    }

    private fun showCompact() {
        mode = "compact"
        handler.removeCallbacks(collapse)
        island.removeAllViews()
        val n = NotifService.count
        if (n == 0) return resize(idleW, idleH)
        island.addView(row().apply {
            addView(label("💬", 12f).apply { setPadding(0, 0, 0, 0) }, LinearLayout.LayoutParams(0, -2, 1f))
            addView(View(context), dp(mm(6f)), 1)
            addView(label("$n", 13f).apply { setPadding(0, 0, 0, 0) }, LinearLayout.LayoutParams(0, -2, 1f))
        })
        resize(mm(28f), idleH)
    }

    private fun row() = LinearLayout(this).apply {
        layoutDirection = View.LAYOUT_DIRECTION_LTR
        gravity = Gravity.CENTER
    }

    private fun open(name: String, w: Int, h: Int, content: View) {
        mode = name
        island.removeAllViews()
        island.addView(content)
        resize(w, h)
        handler.removeCallbacks(collapse)
        handler.postDelayed(collapse, 6000)
    }

    private fun onSwipe(toRight: Boolean): Unit = when {
        !toRight -> showToggles()
        mode == "apps" -> showClock()
        else -> showApps()
    }

    private fun showApps() {
        val r = row()
        listOf(
            listOf("com.instagram.android"), listOf("com.whatsapp"),
            listOf("org.telegram.messenger", "org.telegram.messenger.web"),
            listOf("com.google.android.youtube")
        ).forEach { names ->
            val pkg = names.firstOrNull { packageManager.getLaunchIntentForPackage(it) != null } ?: return@forEach
            r.addView(ImageView(this).apply {
                setImageDrawable(packageManager.getApplicationIcon(pkg))
                setPadding(dp(12), 0, dp(12), 0)
                setOnClickListener { launch(packageManager.getLaunchIntentForPackage(pkg)!!) }
            }, dp(72), dp(48))
        }
        open("apps", 310, 84, r)
    }

    private fun showClock() = open("clock", 200, 70, TextClock(this).apply {
        format12Hour = "HH:mm"
        format24Hour = "HH:mm"
        textSize = 30f
        setTextColor(Color.WHITE)
        gravity = Gravity.CENTER
    })

    private fun showToggles() {
        val r = row()
        listOf(
            "📶\nWi-Fi" to Settings.Panel.ACTION_WIFI,
            "ᛒ\nبلوتوث" to Settings.ACTION_BLUETOOTH_SETTINGS,
            "✈\nپرواز" to Settings.ACTION_AIRPLANE_MODE_SETTINGS
        ).forEach { (title, action) ->
            r.addView(label(title, 15f) { launch(Intent(action)) }.apply { maxLines = 2 })
        }
        open("toggles", 310, 100, r)
    }

    private fun launch(i: Intent) {
        startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        showCompact()
    }

    private fun player(): MediaController? = try {
        val list = (getSystemService(MEDIA_SESSION_SERVICE) as MediaSessionManager)
            .getActiveSessions(ComponentName(this, NotifService::class.java))
        list.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING } ?: list.firstOrNull()
    } catch (e: SecurityException) { null }

    private fun key(code: Int) {
        val audio = getSystemService(AUDIO_SERVICE) as AudioManager
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
        handler.postDelayed({ if (mode == "player") showPlayer() }, 500)
    }

    private fun showPlayer() {
        mode = "player"
        island.removeAllViews()
        val c = player()
        val title = c?.metadata?.getString(MediaMetadata.METADATA_KEY_TITLE) ?: "آهنگی در حال پخش نیست"
        val playing = c?.playbackState?.state == PlaybackState.STATE_PLAYING
        island.addView(label("💬 ${NotifService.count} پیام", 13f))
        island.addView(label(title, 16f))
        island.addView(LinearLayout(this).apply {
            layoutDirection = LinearLayout.LAYOUT_DIRECTION_LTR
            gravity = Gravity.CENTER
            addView(label("⏮", 26f) { key(KeyEvent.KEYCODE_MEDIA_PREVIOUS) })
            addView(label(if (playing) "⏸" else "▶", 30f) { key(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE) })
            addView(label("⏭", 26f) { key(KeyEvent.KEYCODE_MEDIA_NEXT) })
        })
        resize(340, 170)
        handler.removeCallbacks(collapse)
        handler.postDelayed(collapse, 6000)
    }

    override fun onAccessibilityEvent(e: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    override fun onDestroy() {
        NotifService.onChange = null
        handler.removeCallbacksAndMessages(null)
        anim?.cancel()
        if (::island.isInitialized && island.isAttachedToWindow) wm.removeView(island)
        super.onDestroy()
    }
}
