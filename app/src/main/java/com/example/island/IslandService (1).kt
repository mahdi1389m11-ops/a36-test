package com.example.island

import android.accessibilityservice.AccessibilityService
import android.animation.ValueAnimator
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.*
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.media.AudioRecordingConfiguration
import android.media.MediaMetadata
import android.media.MediaRecorder
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.animation.DecelerateInterpolator
import android.widget.Chronometer
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

class IslandService : AccessibilityService() {
    private val top = 5              // فاصله از بالا (dp)
    private val panelW = 310         // عرض صفحهٔ موزیک و برنامه‌ها (dp)
    private val idleW get() = mm(13.5f)
    private val idleH get() = mm(6f)

    private lateinit var wm: WindowManager
    private lateinit var root: FrameLayout
    private lateinit var island: LinearLayout
    private lateinit var lp: WindowManager.LayoutParams
    private val handler = Handler(Looper.getMainLooper())
    private var anim: ValueAnimator? = null
    private var mode = "idle"
    private var w = 0
    private var h = 0
    private var recording = false
    private var recStart = 0L
    private val busyCameras = mutableSetOf<String>()
    private var audioConfigs: List<AudioRecordingConfiguration> = emptyList()
    private val collapse = Runnable { showCompact() }

    private fun mm(v: Float) = (v * 385f / 25.4f / resources.displayMetrics.density).toInt()
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun locked() = (getSystemService(KEYGUARD_SERVICE) as KeyguardManager).isKeyguardLocked

    private val screen = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            when {
                i.action == Intent.ACTION_SCREEN_OFF -> root.visibility = View.GONE
                !locked() -> bubbleIn()
            }
        }
    }

    private val camera = object : CameraManager.AvailabilityCallback() {
        override fun onCameraUnavailable(id: String) { busyCameras.add(id); checkRecording() }
        override fun onCameraAvailable(id: String) { busyCameras.remove(id); checkRecording() }
    }

    private val mic = object : AudioManager.AudioRecordingCallback() {
        override fun onRecordingConfigChanged(configs: MutableList<AudioRecordingConfiguration>) {
            audioConfigs = configs
            checkRecording()
        }
    }

    override fun onServiceConnected() {
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        w = idleW; h = idleH
        island = SwipeLayout(this, dp(24), ::onSwipe).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = GradientDrawable().apply { setColor(Color.BLACK); cornerRadius = dp(40).toFloat() }
            clipToOutline = true
            setOnClickListener { if (mode == "idle" || mode == "message" || mode == "record") showPlayer() else showCompact() }
        }
        root = FrameLayout(this)
        root.addView(island, FrameLayout.LayoutParams(dp(w), dp(h), Gravity.TOP or Gravity.CENTER_HORIZONTAL))
        lp = WindowManager.LayoutParams(
            dp(w), dp(h),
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
        wm.addView(root, lp)
        NotifService.onChange = { isNew ->
            handler.post { if (isNew && (mode == "idle" || mode == "message")) showMessage() }
        }
        registerReceiver(screen, IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        })
        (getSystemService(CAMERA_SERVICE) as CameraManager).registerAvailabilityCallback(camera, handler)
        (getSystemService(AUDIO_SERVICE) as AudioManager).registerAudioRecordingCallback(mic, handler)
        if (locked()) root.visibility = View.GONE
    }

    // ظاهر شدن حبابی بعد از باز شدن قفل
    private fun bubbleIn() {
        showCompact()
        root.visibility = View.VISIBLE
        island.apply {
            scaleX = 0f; scaleY = 0f
            animate().scaleX(1f).scaleY(1f).setStartDelay(100).setDuration(350)
                .setInterpolator(DecelerateInterpolator(2f)).start()
        }
    }

    // برای حذف لرزش: پنجره فقط یک بار اول و یک بار آخر تغییر اندازه می‌دهد
    private fun resize(toW: Int, toH: Int) {
        anim?.cancel()
        val params = island.layoutParams
        val w0 = params.width
        val h0 = params.height
        val w1 = dp(toW)
        val h1 = dp(toH)
        w = toW; h = toH
        window(maxOf(w0, w1), maxOf(h0, h1))
        anim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 280
            interpolator = DecelerateInterpolator(1.5f)
            addUpdateListener {
                val f = it.animatedValue as Float
                params.width = w0 + ((w1 - w0) * f).toInt()
                params.height = h0 + ((h1 - h0) * f).toInt()
                island.layoutParams = params
                if (f == 1f) window(w1, h1)
            }
            start()
        }
    }

    private fun window(width: Int, height: Int) {
        if (lp.width == width && lp.height == height) return
        lp.width = width
        lp.height = height
        if (root.isAttachedToWindow) wm.updateViewLayout(root, lp)
    }

    private fun open(name: String, toW: Int, toH: Int, content: View?, timeout: Long) {
        mode = name
        handler.removeCallbacks(collapse)
        island.removeAllViews()
        content?.let {
            island.addView(it, LinearLayout.LayoutParams(dp(toW), dp(toH)))
            it.alpha = 0f
            it.animate().alpha(1f).setStartDelay(80).setDuration(180).start()
        }
        resize(toW, toH)
        if (timeout > 0) handler.postDelayed(collapse, timeout)
    }

    private fun showCompact() {
        if (recording) showRecording() else open("idle", idleW, idleH, null, 0)
    }

    private fun showMessage() {
        val n = NotifService.count
        if (n == 0) return
        open("message", mm(28f), idleH, sides(label("💬", 12f), label("$n", 13f)), 3000)
    }

    private fun showRecording() {
        val dot = label("●", 14f).apply { setTextColor(Color.RED) }
        val time = Chronometer(this).apply {
            base = recStart
            textSize = 12f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            start()
        }
        open("record", mm(34f), idleH, sides(dot, time), 0)
    }

    private fun checkRecording() {
        val now = busyCameras.isNotEmpty() &&
            audioConfigs.any { it.clientAudioSource == MediaRecorder.AudioSource.CAMCORDER }
        if (now == recording) return
        recording = now
        if (now) recStart = SystemClock.elapsedRealtime()
        showCompact()
    }

    private fun row() = LinearLayout(this).apply {
        layoutDirection = View.LAYOUT_DIRECTION_LTR
        gravity = Gravity.CENTER
    }

    // دو بخش در دو طرف دوربین
    private fun sides(left: View, right: View) = row().apply {
        addView(left, LinearLayout.LayoutParams(0, -2, 1f))
        addView(View(context), dp(mm(6f)), 1)
        addView(right, LinearLayout.LayoutParams(0, -2, 1f))
    }

    private fun label(t: String, size: Float, click: (() -> Unit)? = null) = TextView(this).apply {
        text = t
        textSize = size
        setTextColor(Color.WHITE)
        gravity = Gravity.CENTER
        maxLines = 1
        includeFontPadding = false
        if (click != null) {
            setPadding(dp(18), dp(6), dp(18), dp(6))
            setOnClickListener { click() }
        }
    }

    private fun onSwipe(toRight: Boolean) {
        if (toRight) showApps() else showToggles()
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
        open("apps", panelW, 84, r, 6000)
    }

    private fun showToggles() {
        val r = row()
        listOf(
            Icon("wifi") to Settings.Panel.ACTION_WIFI,
            getDrawable(android.R.drawable.stat_sys_data_bluetooth)!!.mutate().apply { setTint(Color.WHITE) }
                to Settings.ACTION_BLUETOOTH_SETTINGS,
            Icon("plane") to Settings.ACTION_AIRPLANE_MODE_SETTINGS
        ).forEach { (icon, action) ->
            val button = ImageView(this).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(Color.rgb(56, 126, 246))
                }
                setImageDrawable(icon)
                scaleType = ImageView.ScaleType.FIT_CENTER
                setPadding(dp(12), dp(12), dp(12), dp(12))
                setOnClickListener { launch(Intent(action)) }
            }
            r.addView(button, LinearLayout.LayoutParams(dp(52), dp(52)).apply { setMargins(dp(18), 0, dp(18), 0) })
        }
        open("toggles", panelW, 84, r, 6000)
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
        val c = player()
        val title = c?.metadata?.getString(MediaMetadata.METADATA_KEY_TITLE) ?: "No music playing"
        val playing = c?.playbackState?.state == PlaybackState.STATE_PLAYING
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(20), dp(12), dp(20), dp(8))
        }
        box.addView(label(title, 15f))
        box.addView(row().apply {
            addView(label("⏮", 26f) { key(KeyEvent.KEYCODE_MEDIA_PREVIOUS) })
            addView(label(if (playing) "⏸" else "▶", 30f) { key(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE) })
            addView(label("⏭", 26f) { key(KeyEvent.KEYCODE_MEDIA_NEXT) })
        })
        open("player", panelW, 124, box, 6000)
    }

    // آیکن‌های وای‌فای و هواپیما
    private class Icon(private val kind: String) : Drawable() {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }

        override fun draw(c: Canvas) {
            c.save()
            c.translate(bounds.left.toFloat(), bounds.top.toFloat())
            c.scale(bounds.width() / 24f, bounds.height() / 24f)
            if (kind == "wifi") {
                p.style = Paint.Style.STROKE
                p.strokeWidth = 2.4f
                p.strokeCap = Paint.Cap.ROUND
                for (r in listOf(6f, 11f, 16f)) c.drawArc(12f - r, 19f - r, 12f + r, 19f + r, 225f, 90f, false, p)
                p.style = Paint.Style.FILL
                c.drawCircle(12f, 19f, 1.8f, p)
            } else {
                p.style = Paint.Style.FILL
                val points = floatArrayOf(
                    12f, 2f, 13.6f, 4f, 13.6f, 9f, 22f, 14f, 22f, 16f, 13.6f, 13.5f, 13.6f, 18.5f, 16f, 20.3f,
                    16f, 22f, 12f, 21f, 8f, 22f, 8f, 20.3f, 10.4f, 18.5f, 10.4f, 13.5f, 2f, 16f, 2f, 14f,
                    10.4f, 9f, 10.4f, 4f
                )
                val path = Path().apply {
                    moveTo(points[0], points[1])
                    for (i in 2 until points.size step 2) lineTo(points[i], points[i + 1])
                    close()
                }
                c.drawPath(path, p)
            }
            c.restore()
        }

        override fun getIntrinsicWidth() = 72
        override fun getIntrinsicHeight() = 72
        override fun setAlpha(alpha: Int) { p.alpha = alpha }
        override fun setColorFilter(filter: ColorFilter?) { p.colorFilter = filter }
        @Deprecated("Deprecated in Java")
        override fun getOpacity() = PixelFormat.TRANSLUCENT
    }

    override fun onAccessibilityEvent(e: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    override fun onDestroy() {
        NotifService.onChange = null
        handler.removeCallbacksAndMessages(null)
        anim?.cancel()
        if (::root.isInitialized) {
            unregisterReceiver(screen)
            (getSystemService(CAMERA_SERVICE) as CameraManager).unregisterAvailabilityCallback(camera)
            (getSystemService(AUDIO_SERVICE) as AudioManager).unregisterAudioRecordingCallback(mic)
            if (root.isAttachedToWindow) wm.removeView(root)
        }
        super.onDestroy()
    }
}
