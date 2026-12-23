package com.sevenstudio.klok.ui.ringing.weather

import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput

/** When the screen was last touched, for a renderer that lives on another thread. */
internal object Finger {
    @Volatile
    var lastSeenNanos = 0L
}

/** Lets the weather behind this page step back while something is being moved on it. */
internal fun Modifier.weatherYieldsToTouch() = pointerInput(Unit) {
    awaitPointerEventScope {
        while (true) {
            awaitPointerEvent(PointerEventPass.Initial)
            Finger.lastSeenNanos = System.nanoTime()
        }
    }
}
