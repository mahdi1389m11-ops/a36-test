package com.example.island

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.LinearLayout

class MainActivity : Activity() {
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 200, 48, 48)
        }
        fun button(title: String, action: String) = root.addView(Button(this).apply {
            text = title
            setOnClickListener { startActivity(Intent(action)) }
        })
        button("۱. دسترسی اعلان‌ها", Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
        button("۲. فعال کردن آیلند (دسترس‌پذیری)", Settings.ACTION_ACCESSIBILITY_SETTINGS)
        setContentView(root)
    }
}
