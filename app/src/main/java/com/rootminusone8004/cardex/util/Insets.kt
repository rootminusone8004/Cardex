package com.rootminusone8004.cardex.util

import android.view.View
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

/**
 * Pads [root] by the system bars (and the keyboard, when [includeIme] is set), since Android 15
 * draws every app edge to edge.
 */
fun applySystemBarInsets(root: View, includeIme: Boolean = false) {
    ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
        val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
        val bottom = if (includeIme) maxOf(bars.bottom, insets.getInsets(WindowInsetsCompat.Type.ime()).bottom) else bars.bottom
        v.setPadding(bars.left, bars.top, bars.right, bottom)
        WindowInsetsCompat.CONSUMED
    }
}
