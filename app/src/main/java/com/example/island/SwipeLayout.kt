package com.example.island

import android.content.Context
import android.view.MotionEvent
import android.widget.LinearLayout
import kotlin.math.abs

/** کشیدن افقی را حتی روی دکمه‌های داخل آیلند تشخیص می‌دهد */
class SwipeLayout(c: Context, private val min: Int, private val onSwipe: (Boolean) -> Unit) : LinearLayout(c) {
    private var startX = 0f
    override fun dispatchTouchEvent(e: MotionEvent): Boolean {
        if (e.actionMasked == MotionEvent.ACTION_DOWN) startX = e.rawX
        val dx = e.rawX - startX
        if (e.actionMasked == MotionEvent.ACTION_UP && abs(dx) > min) {
            val cancel = MotionEvent.obtain(e).apply { action = MotionEvent.ACTION_CANCEL }
            super.dispatchTouchEvent(cancel)
            cancel.recycle()
            onSwipe(dx > 0)
            return true
        }
        return super.dispatchTouchEvent(e)
    }
}
