package com.kerymov.ui_core.components

import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider

@Composable
fun CenterDialogWindow() {
    val view = LocalView.current
    LaunchedEffect(view) {
        var current: Any? = view
        var provider: DialogWindowProvider? = null
        while (current != null && provider == null) {
            if (current is DialogWindowProvider) {
                provider = current
            } else {
                current = (current as? View)?.parent
            }
        }

        val dialogProvider = provider ?: return@LaunchedEffect
        val window = dialogProvider.window
        val params = window.attributes
        if (params.gravity != Gravity.CENTER || params.y != 0) {
            window.setGravity(Gravity.CENTER)
            params.gravity = Gravity.CENTER
            params.y = 0
            window.attributes = params
        }

        val providerView = dialogProvider as? View
        val frameParams = providerView?.layoutParams as? FrameLayout.LayoutParams
        if (frameParams != null && frameParams.gravity != Gravity.CENTER) {
            frameParams.gravity = Gravity.CENTER
            providerView.layoutParams = frameParams
        }
    }
}
