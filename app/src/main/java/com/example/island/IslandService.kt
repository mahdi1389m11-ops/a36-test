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
