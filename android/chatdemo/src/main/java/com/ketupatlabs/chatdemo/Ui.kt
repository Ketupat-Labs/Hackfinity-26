package com.ketupatlabs.chatdemo

import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

internal fun Context.dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

/** Circle with the first letter (or emoji-free initial) of the chat name. */
internal fun Context.avatarView(name: String, color: Int, sizeDp: Int): TextView = TextView(this).apply {
    val initial = name.firstOrNull { it.isLetter() }?.uppercaseChar()
        ?: if (name.startsWith("+")) '#' else '?'
    text = initial.toString()
    gravity = Gravity.CENTER
    setTextColor(0xFFFFFFFF.toInt())
    textSize = sizeDp * 0.42f
    typeface = Typeface.DEFAULT_BOLD
    background = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(color)
    }
    layoutParams = android.widget.FrameLayout.LayoutParams(dp(sizeDp), dp(sizeDp))
}

/** Pads the header for the status bar and the bottom view for the nav bar / keyboard (Android 15 edge-to-edge). */
internal fun applyInsets(root: View, top: View, bottom: View) {
    val baseTop = top.paddingTop
    val baseBottom = bottom.paddingBottom
    ViewCompat.setOnApplyWindowInsetsListener(root) { _, insets ->
        val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.ime())
        top.setPadding(top.paddingLeft, baseTop + bars.top, top.paddingRight, top.paddingBottom)
        bottom.setPadding(bottom.paddingLeft, bottom.paddingTop, bottom.paddingRight, baseBottom + bars.bottom)
        insets
    }
}
